package br.com.astralprime;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Player nativo em tela cheia: HLS, MPEG-TS ao vivo e MP4/MKV.
 * Ao vivo: programa atual e faixa de canais; cima e baixo (ou deslizar o dedo) trocam de canal; se o canal
 * falhar, tenta a mesma emissora em outra qualidade.
 * Filmes e séries: OK (ou um toque) abre os controles, esquerda e direita avançam sem parar o vídeo, retoma
 * de onde parou e toca o próximo da fila.
 */
@OptIn(markerClass = UnstableApi.class)
public class VideoActivity extends StageActivity implements VodControls.Host, LiveOverlay.Host {

    private final Handler ui = new Handler(Looper.getMainLooper());

    // Camadas, de baixo para cima
    private FrameLayout root;
    private PlayerView view;
    private ProgressBar waiting;
    private TextView waitingText;
    private LinearLayout intro;
    private LiveOverlay overlay;
    private VodControls vod;
    private FrameLayout jumpBox;
    private SeekLine jumpLine;
    private LinearLayout error;
    private TextView errorText, retry;
    private NumberZap zapPad;
    private StandbyView standby;

    // Vídeo
    private ExoPlayer player;
    private DefaultHttpDataSource.Factory http;
    private ChunkedDataSource.Factory chunked;
    private List<PlayQueue.Entry> queue;
    private int idx;
    private boolean live, awaitingMedia;
    private boolean resumeAfterPause, parked; // saiu da tela: estava tocando? soltou a conexão?

    // Rotas e tentativas
    private final List<String> routes = new ArrayList<>();
    private final Set<String> triedIds = new HashSet<>();
    private String format;
    private int routeIdx, token, retries;
    private String direct; // endereço da origem desta reprodução, sem passar pelo nosso servidor
    private boolean onDirect; // a rota aberta agora é ela
    // Origem que não abriu direto fica 30 min sem ser tentada (canal e filme em separado).
    private static final long DIRECT_REST_MS = 30 * 60_000L;
    private static long liveRestUntil, fileRestUntil;
    private boolean fromCache, skipCache, liveWindowRecovered;
    private volatile boolean stocked; // há vídeo guardado para mostrar
    private volatile boolean opening, unusable; // canal ainda sem a primeira imagem; versão fora do ar ou em formato que o aparelho não abre

    // Quedas: o que já tocava volta sozinho por até 5 min. Depois de 1 min tocando bem, a próxima conta do zero.
    private static final long INSIST_MS = 5 * 60_000L, STEADY_MS = 60_000;
    private long playingAt, lostAt; // imagem na tela desde…, caiu em… (0 = não)
    private PlayQueue.Entry wanted; // o canal na qualidade escolhida, antes de procurar outras

    // Fim do episódio
    private boolean autoplayNext, ending, counting, creditsChosen, creditsPreview;

    private final PlaybackTelemetry telemetry = new PlaybackTelemetry();
    private PlayQueue.Entry trackedEntry;
    private int swallowUp = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        queue = PlayQueue.entries;
        idx = PlayQueue.index;
        if (queue == null || queue.isEmpty()) { finish(); return; }
        autoplayNext = PlayerPrefs.autoplay(this);
        if (Channels.current() == null) new Thread(() -> { try { Channels.load(this); } catch (Api.ApiException ignored) { } }).start();
        buildPlayer();
        buildScreen();
        wanted = queue.get(idx);
        playIndex(idx);
        ui.postDelayed(saveTick, 10000);
    }

    // ---------- Montagem ----------

    private void buildPlayer() {
        http = new DefaultHttpDataSource.Factory()
                .setUserAgent(Api.UA)
                .setAllowCrossProtocolRedirects(false)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(25000);
        DefaultExtractorsFactory extractors = new DefaultExtractorsFactory()
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
                        | DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS);
        // Começa a tocar com 1 s guardado (abre na hora) e segue baixando em segundo plano até 2 min à
        // frente (50 s em TV Box modesta), com teto de memória para não pesar no aparelho.
        boolean economy = DevicePerformance.isEconomy(this);
        DefaultLoadControl load = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(20000, economy ? 50000 : 120000, 1000, 2500)
                .setTargetBufferBytes(economy ? 32 * 1024 * 1024 : 80 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build();
        DefaultRenderersFactory renderers = (PlayerPrefs.surround(this) ? new DefaultRenderersFactory(this) : new DefaultRenderersFactory(this) {
            @Override protected AudioSink buildAudioSink(@NonNull Context context, boolean floatOutput, boolean playbackParams) {
                return new DefaultAudioSink.Builder(context).setEnableAudioTrackPlaybackParams(playbackParams)
                        .setAudioProcessors(StereoMix.processors()).build();
            }
        }).setEnableDecoderFallback(true);
        // Queda curta da rede: insiste enquanto há vídeo guardado. Sem ele, ou se o servidor recusar, passa logo adiante.
        DefaultLoadErrorHandlingPolicy patience = new DefaultLoadErrorHandlingPolicy(12) {
            @Override public long getRetryDelayMsFor(@NonNull LoadErrorInfo info) {
                int code = info.exception instanceof HttpDataSource.InvalidResponseCodeException
                        ? ((HttpDataSource.InvalidResponseCodeException) info.exception).responseCode : 0;
                // Direto da origem não insiste: na primeira falha antes da imagem, o nosso servidor assume.
                if (onDirect && playingAt == 0) return C.TIME_UNSET;
                // Canal que nem chegou a abrir: a segunda recusa basta, e sem os blocos do vídeo a versão está fora do ar.
                if (opening && code >= 400 && info.errorCount > 1) {
                    unusable = info.mediaLoadData.dataType == C.DATA_TYPE_MEDIA;
                    return C.TIME_UNSET;
                }
                boolean refused = code > 0 && code < 500;
                return info.errorCount <= 3 || stocked && !refused ? super.getRetryDelayMsFor(info) : C.TIME_UNSET;
            }
        };
        player = new ExoPlayer.Builder(this, renderers)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(chunked = new ChunkedDataSource.Factory(http), extractors).setLoadErrorHandlingPolicy(patience))
                .setLoadControl(load)
                .build();
        player.setAudioAttributes(AudioAttributes.DEFAULT, true);
        PlayerPrefs.apply(this, player);
        player.addListener(new Player.Listener() {
            @Override public void onPlayerError(@NonNull PlaybackException error) { handleError(error); }
            @Override public void onRenderedFirstFrame() { firstFrame(); }
            @Override public void onTracksChanged(@NonNull Tracks tracks) {
                if (!tracks.containsType(C.TRACK_TYPE_VIDEO) || tracks.isTypeSupported(C.TRACK_TYPE_VIDEO, true)) return;
                // Sem decodificador para a imagem (H.265 em aparelho antigo), o player seguiria só com o som.
                player.stop();
                unusable = true;
                if (live) dropped("source"); else showError("Este aparelho não reproduz o formato deste vídeo.");
            }
            @Override public void onPlaybackStateChanged(int state) {
                stocked = state == Player.STATE_READY;
                if (stocked) ready();
                else if (state == Player.STATE_ENDED && !awaitingMedia) {
                    if (live) dropped("source"); else ended(); // canal não tem fim: a conexão é que fechou
                }
                showWaiting();
            }
            @Override public void onPlayWhenReadyChanged(boolean playing, int reason) {
                armStandby();
                if (Ui.touch(VideoActivity.this)) keepScreenOn(playing); // celular pausado pode apagar a tela
            }
        });
    }

    private void buildScreen() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        view = new PlayerView(this);
        view.setUseController(false);
        view.setPlayer(player);
        view.setFocusable(true); // com tudo fechado, o foco descansa no vídeo
        view.setClickable(false); // o toque fica com os gestos da tela
        layer(view);
        waiting = new ProgressBar(this);
        root.addView(waiting, Ui.flp(Ui.dp(this, 46), Ui.dp(this, 46), Gravity.CENTER));

        intro = Ui.column(this);
        intro.setPadding(Ui.dp(this, 42), Ui.dp(this, 28), Ui.dp(this, 42), Ui.dp(this, 70));
        intro.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, 0xE00A0918, 0x8A0A0918, 0x000A0918));
        intro.setVisibility(View.GONE);
        root.addView(intro, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.TOP));

        overlay = new LiveOverlay(this, this);
        overlay.setVisibility(View.GONE);
        layer(overlay);
        vod = new VodControls(this, player, this);
        layer(vod);
        buildJumpLine();
        buildWaitingText();
        buildError();
        zapPad = new NumberZap(this, this::jumpTo);
        layer(zapPad);
        standby = new StandbyView(this);
        standby.setOnClickListener(v -> leaveStandby());
        layer(standby);

        GestureDetector gestures = new GestureDetector(this, new Finger());
        root.setOnTouchListener((v, e) -> gestures.onTouchEvent(e));
        setContentView(root);
        keepScreenOn(true);
    }

    private void layer(View v) { root.addView(v, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER)); }

    private void buildJumpLine() {
        jumpBox = new FrameLayout(this);
        jumpBox.setPadding(Ui.dp(this, 42), Ui.dp(this, 50), Ui.dp(this, 42), Ui.dp(this, 24));
        jumpBox.setBackground(Ui.fade(GradientDrawable.Orientation.BOTTOM_TOP, 0xE00A0918, 0x000A0918));
        jumpBox.setVisibility(View.GONE);
        jumpLine = new SeekLine(this, null);
        jumpBox.addView(jumpLine, Ui.flp(Ui.MATCH, Ui.dp(this, 36), Gravity.BOTTOM));
        root.addView(jumpBox, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
    }

    /** O que está acontecendo, logo abaixo do anel, legível sobre qualquer imagem. */
    private void buildWaitingText() {
        waitingText = Ui.text(this, "", 14, Color.WHITE, Ui.MEDIUM);
        waitingText.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 9));
        waitingText.setBackground(Ui.round(0xE60F0D24, Ui.dp(this, 19), 0xFF2D2955, Ui.dp(this, 1)));
        FrameLayout.LayoutParams below = Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.CENTER);
        below.topMargin = Ui.dp(this, 56);
        root.addView(waitingText, below);
    }

    private void buildError() {
        error = Dialogs.panel(this, "Não foi possível reproduzir", null);
        errorText = Ui.text(this, "", 14, Ui.SOFT, Ui.MEDIUM);
        errorText.setLineSpacing(0, Ui.lead(this, 1.45f));
        error.addView(errorText);
        Ui.margins(errorText, 0, Ui.dp(this, 8), 0, 0);
        retry = Ui.button(this, "Tentar de novo", true);
        retry.setOnClickListener(v -> { startOver(); backToWanted(); playIndex(idx); });
        TextView leave = Ui.button(this, "Voltar", false);
        leave.setOnClickListener(v -> finish());
        Dialogs.actions(error, retry, leave);
        error.setVisibility(View.GONE);
        root.addView(error, Ui.flp(Ui.dp(this, 420), Ui.WRAP, Gravity.CENTER));
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && player != null) armControls();
    }

    private void keepScreenOn(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view.setKeepScreenOn(on);
    }

    private static boolean shown(View v) { return v.getVisibility() == View.VISIBLE; }

    /** O anel aparece enquanto a rota é pedida ao servidor e sempre que faltar vídeo para mostrar. */
    private void showWaiting() {
        boolean wait = (awaitingMedia || player.getPlaybackState() == Player.STATE_BUFFERING) && !ending && !shown(error) && !inStandby();
        waiting.setVisibility(wait ? View.VISIBLE : View.GONE);
        waitingText.setVisibility(wait && waitingText.length() > 0 ? View.VISIBLE : View.GONE);
    }

    // ---------- Reprodução ----------

    /** Vai para outro item da fila; filme ou episódio já começado continua de onde parou. */
    private void open(int i) {
        PlayQueue.Entry e = queue.get(i);
        if (!"live".equals(e.type)) e.startPosMs = Store.savedPoint(this, e.type, e.id);
        wanted = e;
        startOver();
        playIndex(i);
    }

    /** Outro item, ou a pessoa mandou tentar de novo: as tentativas contam do zero. */
    private void startOver() {
        triedIds.clear();
        retries = 0;
        lostAt = playingAt = 0;
        waitingText.setText("");
    }

    /** De volta depois de sair da tela ou da pausa longa: o que tocava merece a mesma insistência de uma queda. */
    private void comeBack() {
        startOver();
        lostAt = SystemClock.elapsedRealtime();
        playIndex(idx);
    }

    private void playIndex(int i) {
        saveProgress(true);
        ui.removeCallbacks(enterStandby);
        if (inStandby()) { standby.hide(); keepScreenOn(true); }
        boolean again = retries > 0 || waitingText.length() > 0; // reabrindo sozinho
        playingAt = 0;
        if (!again || !live) { // no canal que caiu, a lista aberta continua com quem está escolhendo outro
            closeControls();
            closeJump();
        }
        creditsChosen = false;
        awaitingMedia = true;
        ui.removeCallbacks(vodTick);
        idx = i;
        PlayQueue.Entry e = queue.get(i);
        if (trackedEntry != e) {
            if (trackedEntry != null) telemetry.stopped(trackedEntry);
            trackedEntry = e;
            telemetry.begin();
            liveWindowRecovered = false;
        }
        live = "live".equals(e.type);
        opening = live && lostAt == 0;
        unusable = false;
        if (!again) view.requestFocus();
        if (live) Channels.prefs(this).touch(e);
        else {
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO).clearOverridesOfType(C.TRACK_TYPE_TEXT).build());
            PlayerPrefs.apply(this, player);
        }
        error.setVisibility(View.GONE);
        if (!again) showIntro(e);
        player.stop();
        showWaiting();
        routes.clear();
        int request = ++token;
        Api.Play known = skipCache ? null : Api.cachedPlay(e.type, e.id, e.ext);
        skipCache = false;
        fromCache = known != null;
        if (known != null) {
            // Rota já conhecida: toca na hora e confirma no servidor em paralelo.
            PlaybackTelemetry.confirm(() -> { try { Api.play(e.type, e.id, e.ext); } catch (Exception ignored) { } });
            usePlay(known, e);
            return;
        }
        new Thread(() -> {
            try {
                Api.Play fresh = Api.play(e.type, e.id, e.ext);
                ui.post(() -> { if (request == token && !isFinishing()) usePlay(fresh, e); });
            } catch (Api.ApiException failure) {
                ui.post(() -> { if (request == token && !isFinishing()) refused(failure); });
            }
        }).start();
    }

    private void refused(Api.ApiException failure) {
        if (failure.code == 401) { Nav.login(this); return; }
        boolean away = failure.code != 403 && failure.code != 404;
        // O servidor ou a internet ainda não voltou: pede de novo, no mesmo ponto. Sem conexão, trocar de qualidade não ajuda.
        if (away && (insist("Sem conexão. Tentando de novo…", 4000) || (live || retries > 0) && retryLater())) return;
        if (live && failure.code != 0 && failure.code != 403 && trySibling()) return;
        showError(failure.getMessage());
    }

    private void usePlay(Api.Play play, PlayQueue.Entry e) {
        routes.clear();
        // Primeiro direto da origem; depois o /media do nosso servidor, que assume se ela recusar este aparelho.
        direct = SystemClock.elapsedRealtime() < (live ? liveRestUntil : fileRestUntil) ? null : play.direct;
        if (direct != null && safeMedia(direct)) routes.add(direct);
        for (String route : new String[]{play.fallback, play.url}) if (safeMedia(route) && !routes.contains(route)) routes.add(route);
        if (routes.isEmpty()) {
            showError("Não foi possível obter uma rota segura de reprodução.");
            return;
        }
        format = play.format;
        routeIdx = 0;
        startRoute(e.startPosMs);
        e.startPosMs = 0;
    }

    private void rest() {
        long until = SystemClock.elapsedRealtime() + DIRECT_REST_MS;
        if (live) liveRestUntil = until; else fileRestUntil = until;
    }

    private static boolean safeMedia(String address) {
        if (address == null) return false;
        if (Api.trustedSite(address)) return true;
        Uri uri = Uri.parse(address);
        return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null;
    }

    private void startRoute(long from) {
        String route = routes.get(routeIdx);
        Map<String, String> headers = new HashMap<>();
        if (Api.trustedSite(route) && Api.cookie() != null) {
            // O cookie de sessão só vai para o próprio site, nunca para a CDN de terceiros.
            headers.put("Cookie", Api.cookie());
            headers.put("Referer", Api.BASE + "/assistir");
        }
        http.setDefaultRequestProperties(headers);
        // A origem redireciona para endereços sem HTTPS; o nosso servidor, nunca.
        onDirect = route.equals(direct);
        http.setAllowCrossProtocolRedirects(onDirect).setConnectTimeoutMs(onDirect ? 5000 : 15000).setReadTimeoutMs(onDirect ? 8000 : 25000);
        // Filme e série (arquivo único) em pedaços de 8 MB; ao vivo e HLS seguem com pedido normal.
        chunked.enabled = !onDirect && !live && !"hls".equals(format) && !"ts".equals(format);
        MediaItem.Builder media = new MediaItem.Builder().setUri(route);
        if ("hls".equals(format)) media.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if ("ts".equals(format)) media.setMimeType(MimeTypes.VIDEO_MP2T);
        if (from > 0 && !live) player.setMediaItem(media.build(), from);
        else player.setMediaItem(media.build());
        player.prepare();
        player.setPlayWhenReady(true);
    }

    private void ready() {
        error.setVisibility(View.GONE);
        waitingText.setText("");
        awaitingMedia = false;
        armStandby();
        if (live) return;
        ui.removeCallbacks(vodTick);
        ui.post(vodTick);
    }

    private void firstFrame() {
        if (trackedEntry == null) return;
        telemetry.rendered(trackedEntry);
        fromCache = opening = false;
        if (playingAt == 0) playingAt = SystemClock.elapsedRealtime();
        liveWindowRecovered = false;
        warmNeighbors();
    }

    /** Prepara os canais de cima e de baixo para a próxima troca. */
    private void warmNeighbors() {
        int n = queue.size();
        if (!live || n < 2) return;
        for (int side : new int[]{1, -1}) {
            PlayQueue.Entry next = queue.get((idx + side + n) % n);
            Api.warmPlay(next.type, next.id, next.ext);
        }
    }

    // ---------- Falhas ----------

    private void handleError(PlaybackException failure) {
        if (failure.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && !liveWindowRecovered) {
            liveWindowRecovered = true;
            player.seekToDefaultPosition();
            player.prepare();
            return;
        }
        dropped(failure.errorCode == PlaybackException.ERROR_CODE_TIMEOUT ? "timeout" : "source");
    }

    /** Parou antes da hora: outra rota, a mesma de novo, outra qualidade e, se já tocava, insiste até voltar. */
    private void dropped(String stage) {
        saveProgress(true);
        long now = SystemClock.elapsedRealtime();
        if (playingAt > 0 && (lostAt == 0 || now - playingAt > STEADY_MS)) {
            startOver();
            lostAt = now;
            wanted = queue.get(idx);
        }
        boolean opened = playingAt > 0;
        playingAt = 0;
        if (onDirect && !unusable && routeIdx + 1 < routes.size()) {
            if (!opened) rest();
            long point = live ? 0 : Math.max(0, player.getCurrentPosition());
            if (point > 0) queue.get(idx).startPosMs = point;
            routeIdx++;
            startRoute(point);
            return;
        }
        if (live && unusable && trySibling()) return;
        if (fromCache) {
            // A rota guardada falhou (sessão renovada, por exemplo): pede uma nova ao servidor.
            skipCache = true;
            PlayQueue.Entry e = queue.get(idx);
            Api.forgetPlay(e.type, e.id, e.ext);
            playIndex(idx);
            return;
        }
        long at = live ? 0 : Math.max(0, player.getCurrentPosition());
        if (at > 0) queue.get(idx).startPosMs = at; // vale também para "Tentar de novo"
        if (!unusable && routeIdx + 1 < routes.size()) { routeIdx++; startRoute(at); return; }
        if (retryLater()) return;
        if (live && trySibling()) return;
        if (live && insist("O canal caiu. Tentando de novo…", 10000)) { triedIds.clear(); backToWanted(); return; }
        if (trackedEntry != null) telemetry.failed(trackedEntry, stage);
        showError(!live ? "O vídeo pode estar fora do ar. Tente de novo em alguns minutos."
                : "O canal pode estar fora do ar agora. " + (Ui.touch(this) ? "Deslize para cima ou para baixo para trocar de canal." : "Cima e baixo trocam de canal."));
    }

    /**
     * Pede a rota de novo (renova a sessão, se expirou) antes de desistir. Filme e série insistem mais:
     * a internet da TV ou o servidor podem levar meio minuto para voltar, e o ponto é mantido.
     */
    private boolean retryLater() {
        if (retries >= (live ? 2 : 6)) return false;
        retries++;
        reopen(live ? 1200 : Math.min(10000, 1200L << (retries - 1)));
        return true;
    }

    /** O que já tocava continua tentando sozinho, com aviso na tela, até INSIST_MS depois da queda. */
    private boolean insist(String message, long wait) {
        if (lostAt == 0 || SystemClock.elapsedRealtime() - lostAt > INSIST_MS) return false;
        waitingText.setText(message);
        reopen(wait);
        return true;
    }

    private void reopen(long wait) {
        awaitingMedia = true;
        showWaiting();
        int request = token;
        ui.postDelayed(() -> { if (request == token && !isFinishing()) playIndex(idx); }, wait);
    }

    /** Volta à qualidade em que o canal estava antes de procurar outras. */
    private void backToWanted() {
        if (live && wanted.channelKey != null && wanted.channelKey.equals(queue.get(idx).channelKey)) queue.set(idx, wanted);
    }

    /** Canal falhou: tenta a mesma emissora em outra qualidade (FHD → HD → SD). */
    private boolean trySibling() {
        PlayQueue.Entry current = queue.get(idx);
        triedIds.add(current.id);
        for (Item other : Channels.fallbacks(this, current.channelKey, current.id)) {
            if (!triedIds.add(other.id)) continue;
            PlayQueue.Entry e = new PlayQueue.Entry("live", other.id, null, current.title);
            e.image = current.image; e.num = current.num; e.channelKey = current.channelKey; e.adult = current.adult;
            e.quality = Channels.identity(other.name)[1];
            queue.set(idx, e);
            if (lostAt == 0) {
                retries = 0;
                Toast.makeText(this, "Tentando " + current.title + (e.quality.isEmpty() ? "" : " " + e.quality), Toast.LENGTH_SHORT).show();
            }
            playIndex(idx);
            return true;
        }
        return false;
    }

    private void showError(String message) {
        closeControls();
        closeJump();
        intro.setVisibility(View.GONE);
        errorText.setText(message);
        error.setVisibility(View.VISIBLE);
        error.setTranslationY(live ? -Ui.dp(this, 48) : 0); // a barra do canal continua legível embaixo
        showWaiting();
        retry.requestFocus();
    }

    // ---------- Ao vivo ----------

    private final Runnable hideOverlay = () -> {
        overlay.setVisibility(View.GONE);
        if (!shown(error)) view.requestFocus();
    };

    /** Barra do canal; `list` abre a faixa de canais para escolher. */
    private void showOverlay(boolean list) {
        PlayQueue.Entry e = queue.get(idx);
        List<Epg.Program> programs = Epg.cached(e.id);
        overlay.bind(e, programs);
        overlay.bindStrip(queue, idx);
        overlay.setVisibility(View.VISIBLE);
        if (programs == null) Epg.load(e.id, (id, loaded) -> { if (id.equals(queue.get(idx).id)) overlay.bind(queue.get(idx), loaded); });
        if (list) overlay.post(overlay::focusCurrent);
        keepOverlay(list ? 9000 : 5500);
    }

    private void keepOverlay(long time) {
        ui.removeCallbacks(hideOverlay);
        ui.postDelayed(hideOverlay, time);
    }

    @Override public void pick(int index) {
        if (index == idx) hideOverlay.run(); else open(index);
    }

    /** Troca de canal: dá para apertar várias vezes seguidas e só o último canal carrega. */
    private void zap(int step) {
        int n = queue.size();
        if (n < 2) return;
        idx = (idx + step + n) % n;
        showOverlay(false);
        view.requestFocus();
        token++; // cancela carregamentos em andamento
        ui.removeCallbacks(openZapped);
        ui.postDelayed(openZapped, 150);
    }
    private final Runnable openZapped = () -> open(idx);

    /** Número digitado: canal da fila atual ou, se não estiver nela, a categoria dele. */
    private void jumpTo(Channels.Channel channel) {
        for (int i = 0; i < queue.size(); i++) if (channel.key.equals(queue.get(i).channelKey)) {
            if (i == idx) showOverlay(false); else open(i);
            return;
        }
        int start = PlayQueue.channels(this, channel);
        queue = PlayQueue.entries;
        open(start);
    }

    // ---------- Filmes e séries ----------

    private final Runnable hideIntro = () -> intro.setVisibility(View.GONE);

    /** Nome do que vai tocar, enquanto carrega e nos primeiros segundos. */
    private void showIntro(PlayQueue.Entry e) {
        ui.removeCallbacks(hideIntro);
        intro.setVisibility(live ? View.GONE : View.VISIBLE);
        if (live) { showOverlay(false); return; }
        overlay.setVisibility(View.GONE);
        intro.removeAllViews();
        intro.addView(VodControls.heading(this, e.place(), e.name(), null));
        ui.postDelayed(hideIntro, 4500);
    }

    private final Runnable vodTick = new Runnable() {
        @Override public void run() {
            if (player == null || live || awaitingMedia || isFinishing()) return;
            if (shown(vod) && !ending) vod.update();
            long duration = player.getDuration(), left = duration - player.getCurrentPosition();
            if (!ending && !creditsChosen && jumpAt < 0 && autoplayNext && hasNext() && player.isPlaying() && duration >= 120000 && left > 0 && left <= 12000) showNext(false);
            if (counting) vod.countdown(Math.max(1, (left + 999) / 1000));
            ui.postDelayed(this, 500);
        }
    };

    private void showControls() {
        intro.setVisibility(View.GONE);
        if (jumpAt >= 0) player.seekTo(jumpAt); // OK logo depois do avanço: vale o ponto escolhido
        closeJump();
        PlayQueue.Entry e = queue.get(idx);
        vod.showPlayback(e, listName());
        armControls();
    }

    /** Nome da lista que a fila oferece, ou null para um filme sozinho. */
    private String listName() { return queue.size() < 2 ? null : queue.get(idx).seriesId == null ? "Filmes" : "Episódios"; }

    private final Runnable idleControls = () -> {
        if (shown(vod) && !ending && !vod.choosing() && player.isPlaying() && hasWindowFocus()) closeControls();
    };

    /** Com o vídeo rodando, os controles somem sozinhos depois de alguns segundos sem uso. */
    private void armControls() {
        ui.removeCallbacks(idleControls);
        ui.postDelayed(idleControls, 6000);
    }

    @Override public void closeControls() {
        creditsChosen |= ending; // preferiu ver os créditos: não pergunta de novo
        ending = counting = false;
        restoreVideo();
        vod.clear();
        view.requestFocus();
    }

    @Override public void leave() { finish(); }

    /** Filmes da coletânea ou episódios da temporada que está tocando. */
    @Override public void openList() {
        PlayQueue.Entry current = queue.get(idx);
        int first = idx, last = idx;
        while (first > 0 && current.sameSeason(queue.get(first - 1))) first--;
        while (last + 1 < queue.size() && current.sameSeason(queue.get(last + 1))) last++;
        List<String> labels = new ArrayList<>();
        for (PlayQueue.Entry e : queue.subList(first, last + 1)) labels.add(e.seriesId == null ? e.name() : e.episode + " · " + e.title);
        int start = first;
        Dialogs.choose(this, listName(), current.seriesId == null ? null : Titles.display(current.seriesName) + " · " + Season.label(current.season), labels,
                which -> { if (start + which != idx) open(start + which); }, idx - first);
    }

    // ---------- Avanço rápido ----------

    private long jumpAt = -1;
    private final Runnable hideJump = this::closeJump;
    private final Runnable jump = () -> {
        if (jumpAt < 0) return;
        player.seekTo(jumpAt);
        jumpAt = -1;
        ui.postDelayed(hideJump, 2500);
    };

    /** Avança ou volta sem parar o vídeo; os toques seguidos somam e só o último ponto é carregado. */
    private void jumpBy(long amount) {
        if (shown(vod)) { vod.skip(amount); return; }
        long duration = player.getDuration();
        if (duration <= 0 || !player.isCurrentMediaItemSeekable()) return;
        jumpAt = Math.max(0, Math.min(duration - 1000, (jumpAt < 0 ? player.getCurrentPosition() : jumpAt) + amount));
        jumpLine.show(jumpAt, duration, true);
        jumpBox.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideJump);
        ui.removeCallbacks(jump);
        ui.postDelayed(jump, 450);
    }

    private void closeJump() {
        ui.removeCallbacks(hideJump);
        ui.removeCallbacks(jump);
        jumpAt = -1;
        jumpBox.setVisibility(View.GONE);
    }

    /** Segurar a tecla anda cada vez mais rápido. */
    private static long step(int repeats) { return repeats >= 9 ? 80000 : repeats >= 4 ? 40000 : 10000; }

    // ---------- Fim ----------

    private void ended() {
        saveProgress(true);
        if (!hasNext()) finish();
        else if (counting || autoplayNext && !creditsChosen) playNext();
        else showNext(true);
    }

    /** O próximo episódio (a temporada seguinte emenda) ou o próximo filme da coletânea. */
    private boolean hasNext() { return idx + 1 < queue.size(); }

    @Override public void playNext() { open(idx + 1); }

    /** O que vem depois: com contagem durante os créditos, ou esperando a escolha depois do fim. */
    private void showNext(boolean finished) {
        intro.setVisibility(View.GONE);
        closeJump();
        ending = true;
        counting = !finished;
        showWaiting();
        vod.showNext(queue.get(idx), queue.get(idx + 1), listName(), finished);
        if (finished) restoreVideo(); else showCreditsPreview();
    }

    /** Os créditos continuam em uma janela pequena enquanto o próximo é oferecido. */
    private void showCreditsPreview() {
        int width = Math.min(root.getWidth() / 4, Ui.dp(this, 240));
        if (width < Ui.dp(this, 112)) return;
        FrameLayout.LayoutParams corner = Ui.flp(width, width * 9 / 16, Gravity.TOP | Gravity.END);
        corner.setMargins(0, Ui.dp(this, 32), Ui.dp(this, 44), 0);
        creditsPreview = true;
        view.setLayoutParams(corner);
        view.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        view.setFocusable(false);
        view.setTranslationZ(Ui.dp(this, 1));
    }

    private void restoreVideo() {
        if (!creditsPreview) return;
        creditsPreview = false;
        view.setTranslationZ(0);
        view.setLayoutParams(Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        view.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        view.setFocusable(true);
    }

    // ---------- Modo de espera ----------

    /** Pausado e sem uso por este tempo, o player entra em modo de espera. */
    private static final long STANDBY_MS = 10 * 60 * 1000L;
    private final Runnable enterStandby = this::enterStandby;
    private long standbyAt;

    private boolean inStandby() { return shown(standby); }

    /** Recomeça a contagem a cada pausa e a cada tecla; tocando (ou ao vivo) não há contagem. */
    private void armStandby() {
        ui.removeCallbacks(enterStandby);
        if (player != null && !live && !awaitingMedia && !inStandby() && !player.getPlayWhenReady()) ui.postDelayed(enterStandby, STANDBY_MS);
    }

    /** Guarda o ponto, solta a conexão e o decodificador e deixa a TV usar o próprio descanso de tela. */
    private void enterStandby() {
        if (player == null || live || awaitingMedia || ending || isFinishing() || player.getPlayWhenReady() || shown(error)) return;
        saveProgress(true);
        standbyAt = Math.max(0, player.getCurrentPosition());
        ui.removeCallbacks(vodTick);
        closeControls();
        closeJump();
        intro.setVisibility(View.GONE);
        player.stop();
        if (trackedEntry != null) telemetry.stopped(trackedEntry);
        keepScreenOn(false);
        standby.show(queue.get(idx), standbyAt);
        showWaiting();
    }

    private void leaveStandby() {
        if (!inStandby()) return;
        queue.get(idx).startPosMs = standbyAt;
        comeBack();
    }

    // ---------- Controle remoto ----------

    private static boolean isOk(int key) { return key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER; }

    @Override
    public boolean dispatchKeyEvent(KeyEvent ev) {
        if (player == null) return super.dispatchKeyEvent(ev);
        int key = ev.getKeyCode();
        boolean down = ev.getAction() == KeyEvent.ACTION_DOWN;
        // A tecla que abriu ou fechou uma camada não vale também para a que ficou embaixo.
        if (!down && key == swallowUp) { swallowUp = -1; return true; }
        if (inStandby()) return onStandbyKey(ev, key, down) || super.dispatchKeyEvent(ev);
        if (!down) return super.dispatchKeyEvent(ev);
        armStandby();
        armControls();
        boolean used = live && onNumberKey(key) || (shown(error) ? live && onZapKey(key) : live ? onLiveKey(key) : onFilmKey(key, ev.getRepeatCount()));
        return used || super.dispatchKeyEvent(ev);
    }

    private boolean onStandbyKey(KeyEvent ev, int key, boolean down) {
        if (key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN || key == KeyEvent.KEYCODE_VOLUME_MUTE) return false;
        if (down && ev.getRepeatCount() == 0) {
            if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) finish();
            else { swallowUp = key; leaveStandby(); }
        }
        return true;
    }

    private boolean onNumberKey(int key) {
        if (key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9) {
            overlay.setVisibility(View.GONE);
            zapPad.digit(key - KeyEvent.KEYCODE_0);
        } else if (!zapPad.active()) return false;
        else if (isOk(key)) zapPad.commit();
        else {
            zapPad.cancel();
            if (key != KeyEvent.KEYCODE_BACK) return false;
        }
        swallowUp = key;
        return true;
    }

    private boolean onZapKey(int key) {
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_CHANNEL_UP: zap(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_CHANNEL_DOWN: zap(1); return true;
            case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_GUIDE: showOverlay(true); return true;
            default: return false;
        }
    }

    private boolean onLiveKey(int key) {
        if (shown(overlay) && overlay.stripHasFocus()) {
            // Faixa de canais aberta: esquerda, direita e OK ficam com os cartões.
            keepOverlay(9000);
            if (key == KeyEvent.KEYCODE_BACK) { hideOverlay.run(); return true; }
            return key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN;
        }
        if (onZapKey(key)) return true;
        boolean ok = isOk(key), info = key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT || key == KeyEvent.KEYCODE_INFO;
        if (ok || info) showOverlay(ok);
        return ok || info;
    }

    private boolean onFilmKey(int key, int repeats) {
        if (awaitingMedia) return false;
        boolean open = shown(vod), left = key == KeyEvent.KEYCODE_DPAD_LEFT, right = key == KeyEvent.KEYCODE_DPAD_RIGHT;
        if (key == KeyEvent.KEYCODE_BACK && open) {
            swallowUp = key;
            if (vod.cancelSeek()) return true;
            if (ending && !counting) finish(); else closeControls();
            return true;
        }
        if (ending) return false;
        if (vod.isTimelineFocused() && (left || right)) { vod.preview(left ? -step(repeats) : step(repeats)); return true; }
        if (key == KeyEvent.KEYCODE_MEDIA_REWIND || left && !open) { jumpBy(-step(repeats)); return true; }
        if (key == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || right && !open) { jumpBy(step(repeats)); return true; }
        boolean toggle = key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        if (key == KeyEvent.KEYCODE_MEDIA_PLAY || toggle && !player.getPlayWhenReady()) { player.play(); closeControls(); return true; }
        if (key == KeyEvent.KEYCODE_MEDIA_PAUSE || toggle) { player.pause(); showControls(); return true; }
        if (open) return false;
        if (isOk(key)) {
            player.pause();
            swallowUp = key;
        } else if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN && key != KeyEvent.KEYCODE_INFO && key != KeyEvent.KEYCODE_MENU) return false;
        showControls();
        return true;
    }

    // ---------- Toque ----------

    /** Um toque mostra ou esconde os controles; dois avançam ou voltam 10 s; deslizar troca de canal. */
    private final class Finger extends GestureDetector.SimpleOnGestureListener {
        @Override public boolean onDown(@NonNull MotionEvent e) { return true; }

        @Override public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
            if (shown(error) || ending) return true;
            if (live) { if (shown(overlay)) hideOverlay.run(); else showOverlay(true); }
            else if (shown(vod)) closeControls();
            else showControls();
            return true;
        }

        @Override public boolean onDoubleTap(@NonNull MotionEvent e) {
            if (live || awaitingMedia || ending || shown(error)) return false;
            jumpBy(e.getX() < root.getWidth() / 2f ? -10000 : 10000);
            return true;
        }

        @Override public boolean onFling(MotionEvent from, @NonNull MotionEvent to, float speedX, float speedY) {
            if (!live || Math.abs(speedY) < Math.abs(speedX) * 1.5f) return false;
            zap(speedY < 0 ? 1 : -1);
            return true;
        }
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        if (player == null) return;
        armStandby();
        armControls();
        if (Ui.touch(this) && shown(overlay)) keepOverlay(9000);
    }

    // ---------- Continuar assistindo, teste e vida da tela ----------

    private final Runnable saveTick = new Runnable() {
        @Override public void run() {
            saveProgress(false);
            if (trackedEntry != null && player.isPlaying()) telemetry.heartbeat(trackedEntry);
            ui.postDelayed(this, 10000);
        }
    };

    private void saveProgress(boolean force) {
        if (player == null || live || awaitingMedia) return; // esperando o vídeo, o player ainda tem o ponto do anterior
        long duration = player.getDuration(), at = player.getCurrentPosition();
        if (duration > 0 && at > 0) Store.saveProgress(this, queue.get(idx), at, duration, force);
    }

    /** O tempo do teste acabou: volta para a tela inicial, que mostra os planos. */
    private final Runnable expireTrial = () -> {
        if (Api.trialEndsAt <= 0 || System.currentTimeMillis() < Api.trialEndsAt) return;
        player.pause();
        finish();
    };

    @Override
    protected void onStart() {
        super.onStart();
        if (!parked) return;
        parked = false;
        comeBack();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (player == null) return;
        if (Api.trialEndsAt > 0) {
            long left = Api.trialEndsAt - System.currentTimeMillis();
            if (left <= 0) { expireTrial.run(); return; }
            ui.postDelayed(expireTrial, left);
        }
        if (player.getPlaybackState() == Player.STATE_IDLE) return;
        if (live) player.seekToDefaultPosition();
        if (resumeAfterPause) player.play();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(expireTrial);
        if (player == null) return;
        saveProgress(true);
        resumeAfterPause = player.getPlayWhenReady();
        player.pause();
    }

    /** Fora da tela, solta a conexão da conta e o decodificador; na volta continua do mesmo ponto. */
    @Override
    protected void onStop() {
        super.onStop();
        if (player == null || isFinishing() || inStandby() || shown(error) || player.getPlaybackState() == Player.STATE_ENDED) return;
        if (!live && !awaitingMedia && !resumeAfterPause) { enterStandby(); return; }
        if (!live && !routes.isEmpty()) queue.get(idx).startPosMs = player.getCurrentPosition();
        parked = true;
        token++;
        player.stop();
        if (trackedEntry != null) telemetry.stopped(trackedEntry);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        token++;
        if (player == null) return;
        if (trackedEntry != null) telemetry.stopped(trackedEntry);
        player.release();
        player = null;
    }
}
