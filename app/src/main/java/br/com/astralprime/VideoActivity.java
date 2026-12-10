package br.com.astralprime;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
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
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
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
 * Player nativo em tela cheia (sem WebView): HLS, MPEG-TS ao vivo e MP4/MKV.
 * Ao vivo: barra de informações com programa atual/a seguir e faixa de canais; ▲/▼ (CH+/CH-) troca
 * de canal; OK abre a faixa; se o canal falhar, tenta a mesma emissora em outra qualidade.
 * Filmes/séries: ◀/▶ ±10 s, OK pausa, retoma de onde parou e toca o próximo episódio.
 */
@OptIn(markerClass = UnstableApi.class)
public class VideoActivity extends Activity {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private PlayerView view;
    private DefaultHttpDataSource.Factory http;
    private View infoBox, errorBox;
    private TextView infoTitle, infoSub, errorText;
    private LiveOverlay overlay;
    private VodControls vod;
    private boolean ending, creditsChosen, awaitingMedia, resumeAfterPause;
    private boolean autoplayNext;
    private TextView countdown;
    private boolean creditsPreview;
    private int videoDescendants;
    private boolean videoFocusable;
    private final Runnable vodTick = new Runnable() {
        @Override public void run() {
            if (player == null || live || awaitingMedia || isFinishing()) return;
            if (vod.getVisibility() == View.VISIBLE && !ending) vod.update();
            long duration = player.getDuration();
            long remaining = duration - player.getCurrentPosition();
            if (!ending && !creditsChosen && player.isPlaying() && duration >= 120000
                    && remaining > 0 && remaining <= 12000 && autoplayNext && nextInSeason()) showEnd(false);
            if (ending && countdown != null)
                countdown.setText("▶ Próximo episódio · " + Math.max(1, (remaining + 999) / 1000) + " s");
            ui.postDelayed(this, 500);
        }
    };
    private NumberZap zapPad;
    private TuneScreen tune;
    private int tuneToken = -1;
    private int swallowUp = -1;

    private List<PlayQueue.Entry> queue;
    private int idx;
    private boolean live;
    private final List<String> routes = new ArrayList<>();
    private int routeIdx;
    private String format;
    private int token;
    private int retries;
    private boolean liveWindowRecovered;
    private final PlaybackTelemetry telemetry = new PlaybackTelemetry();
    private PlayQueue.Entry trackedEntry;
    private Runnable pendingZap;
    private final Set<Integer> triedSiblings = new HashSet<>();
    private final Runnable hideInfo = () -> infoBox.setVisibility(View.GONE);
    private final Runnable hideOverlay = () -> { if (overlay != null) overlay.setVisibility(View.GONE); view.requestFocus(); };
    private final Runnable saveTick = new Runnable() {
        @Override public void run() {
            saveProgress();
            if (trackedEntry != null && player != null && player.isPlaying()) telemetry.heartbeat(trackedEntry);
            ui.postDelayed(this, 10000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Api.init(this);
        autoplayNext = PlayerPrefs.autoplay(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_video);
        immersive();

        view = findViewById(R.id.player_view);
        infoBox = findViewById(R.id.info_box);
        errorBox = findViewById(R.id.error_box);
        infoTitle = findViewById(R.id.info_title);
        infoSub = findViewById(R.id.info_sub);
        errorText = findViewById(R.id.error_text);

        overlay = new LiveOverlay(this);
        overlay.setVisibility(View.GONE);
        overlay.setOnPick(i -> { if (i != idx) { triedSiblings.clear(); triedIds.clear(); retries = 0; playIndex(i); } else showOverlay(false); });
        ((FrameLayout) view.getParent()).addView(overlay, ((FrameLayout) view.getParent()).indexOfChild(errorBox),
                new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        zapPad = new NumberZap(this, this::jumpTo);
        ((FrameLayout) view.getParent()).addView(zapPad, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        if (Channels.current() == null) new Thread(() -> { try { Channels.load(this); } catch (Api.ApiException ignored) { } }).start();
        queue = PlayQueue.entries;
        idx = PlayQueue.index;
        if (queue == null || queue.isEmpty()) { finish(); return; }

        http = new DefaultHttpDataSource.Factory()
                .setUserAgent(Api.UA)
                .setAllowCrossProtocolRedirects(false)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(25000);
        DefaultExtractorsFactory ext = new DefaultExtractorsFactory()
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
                        | DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS);
        // Buffer menor para começar rápido (zapping de canais) sem travar em TV Box modesta.
        DefaultLoadControl load = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, DevicePerformance.isEconomy(this) ? 25000 : 40000, 1500, 3000)
                .build();
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this).setEnableDecoderFallback(true);
        player = new ExoPlayer.Builder(this, renderers)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(http, ext))
                .setLoadControl(load)
                .build();
        player.setAudioAttributes(AudioAttributes.DEFAULT, true);
        PlayerPrefs.apply(this, player);
        player.addListener(new Player.Listener() {
            @Override public void onPlayerError(@NonNull PlaybackException error) { handleError(error); }
            @Override public void onRenderedFirstFrame() {
                if (trackedEntry == null) return;
                telemetry.rendered(trackedEntry);
                retries = 0;
                liveWindowRecovered = false;
            }
            @Override public void onTracksChanged(@NonNull androidx.media3.common.Tracks tracks) {
                if (tune.isOpen() && !tracks.isEmpty()) tune.stage(2, 0);
            }
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY && tune.isOpen() && tuneToken != token) prebuffer();
                if (state == Player.STATE_READY) {
                    errorBox.setVisibility(View.GONE);
                    awaitingMedia = false;
                    if (!live) {
                        ui.removeCallbacks(vodTick);
                        ui.post(vodTick);
                    }
                }
                if (state == Player.STATE_ENDED && !live && !awaitingMedia) {
                    saveProgress();
                    if (ending && countdown != null) playIndex(idx + 1);
                    else showEnd(true);
                }
            }
        });
        view.setPlayer(player);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        vod = new VodControls(this, player);
        FrameLayout root = (FrameLayout) view.getParent();
        root.addView(vod, root.indexOfChild(errorBox), new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        tune = new TuneScreen(this);
        root.addView(tune, root.indexOfChild(errorBox), new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        view.setKeepScreenOn(true);

        playIndex(idx);
        ui.postDelayed(saveTick, 10000);
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) immersive();
    }

    private void playIndex(int i) {
        saveProgress();
        closeVod();
        awaitingMedia = true;
        creditsChosen = false;
        ui.removeCallbacks(vodTick);
        idx = i;
        final PlayQueue.Entry e = queue.get(i);
        if (trackedEntry != e) {
            if (trackedEntry != null) telemetry.stopped(trackedEntry);
            trackedEntry = e;
            telemetry.begin();
            liveWindowRecovered = false;
        }
        live = "live".equals(e.type);
        view.setUseController(false);
        view.requestFocus();
        if (!live) {
            var selection = player.getTrackSelectionParameters().buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO).clearOverridesOfType(C.TRACK_TYPE_TEXT);
            player.setTrackSelectionParameters(selection.build());
            PlayerPrefs.apply(this, player);
        }
        if (live) Channels.prefs(this).touch(e);
        errorBox.setVisibility(View.GONE);
        // Tela de carregamento no lugar da barra/infos: elas aparecem quando a imagem for liberada.
        infoBox.setVisibility(View.GONE);
        overlay.setVisibility(View.GONE);
        tune.open(e, live);
        tuneToken = -1;
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);
        player.stop();
        routes.clear();
        final int t = ++token;
        new Thread(() -> {
            try {
                Api.Play p = Api.play(e.type, e.id, e.ext);
                ui.post(() -> {
                    if (t != token || isFinishing()) return;
                    routes.clear();
                    // Rota preferida: proxy /media do próprio site (a CDN direta pode bloquear o IP).
                    if (isHttpsMedia(p.fallback)) routes.add(p.fallback);
                    if (isHttpsMedia(p.url) && !routes.contains(p.url)) routes.add(p.url);
                    if (routes.isEmpty()) {
                        showError("Não foi possível obter uma rota segura de reprodução.");
                        return;
                    }
                    format = p.format;
                    routeIdx = 0;
                    tune.stage(1, 0);
                    startRoute(e.startPosMs);
                    e.startPosMs = 0;
                });
            } catch (Api.ApiException ex) {
                ui.post(() -> {
                    if (t != token || isFinishing()) return;
                    if (ex.code == 401) { Nav.login(this); return; }
                    if (ex.code != 403 && live && trySibling()) return;
                    showError(ex.getMessage());
                });
            }
        }).start();
    }

    private static boolean isHttpsMedia(String value) {
        if (value == null) return false;
        android.net.Uri uri = android.net.Uri.parse(value);
        return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null;
    }

    private void startRoute(long startPos) {
        String u = routes.get(routeIdx);
        Map<String, String> headers = new HashMap<>();
        if (Api.trustedSite(u) && Api.cookie() != null) {
            // O cookie de sessão só vai para o próprio site, nunca para a CDN de terceiros.
            headers.put("Cookie", Api.cookie());
            headers.put("Referer", Api.BASE + "/assistir");
        }
        http.setDefaultRequestProperties(headers);
        MediaItem.Builder b = new MediaItem.Builder().setUri(u);
        if ("hls".equals(format)) b.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if ("ts".equals(format)) b.setMimeType(MimeTypes.VIDEO_MP2T);
        if (startPos > 0 && !live) player.setMediaItem(b.build(), startPos);
        else player.setMediaItem(b.build());
        player.prepare();
        // Com a tela de carregamento aberta o vídeo prepara pausado e enche o buffer antes de tocar.
        player.setPlayWhenReady(!tune.isOpen());
    }

    /** Segura a imagem até ter alguns segundos guardados (2,5 s ao vivo, 8 s filme/série), com teto de espera. */
    private void prebuffer() {
        final int t = token;
        tuneToken = t;
        final long need = live ? 2500 : 8000, max = live ? 2500 : 6000, t0 = android.os.SystemClock.uptimeMillis();
        tune.stage(3, 0);
        ui.post(new Runnable() {
            @Override public void run() {
                if (t != token || player == null || isFinishing() || !tune.isOpen()) return;
                long ahead = player.getTotalBufferedDuration(), el = android.os.SystemClock.uptimeMillis() - t0;
                tune.stage(3, Math.max(ahead / (float) need, el / (float) max * 0.9f));
                if (ahead < need && el < max) { ui.postDelayed(this, 150); return; }
                tune.done(() -> {
                    if (t != token || player == null || isFinishing()) return;
                    view.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
                    player.setPlayWhenReady(true);
                    showInfo(queue.get(idx));
                });
            }
        });
    }

    private void handleError(PlaybackException err) {
        if (err.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && !liveWindowRecovered) {
            liveWindowRecovered = true;
            player.seekToDefaultPosition();
            player.prepare();
            return;
        }
        long pos = live ? 0 : Math.max(0, player.getCurrentPosition());
        if (routeIdx + 1 < routes.size()) { routeIdx++; startRoute(pos); return; }
        if (retries < 2) {
            // Pede a URL de novo (renova a sessão se expirou) antes de desistir.
            retries++;
            final int t = token;
            if (!live && pos > 0) queue.get(idx).startPosMs = pos;
            ui.postDelayed(() -> { if (t == token && !isFinishing()) playIndex(idx); }, 1200);
            return;
        }
        if (live && trySibling()) return;
        if (trackedEntry != null) telemetry.failed(trackedEntry, err.errorCode == PlaybackException.ERROR_CODE_TIMEOUT
                ? "timeout" : "source");
        showError("Não foi possível reproduzir este conteúdo agora. A fonte pode estar fora do ar.");
    }

    private final Set<String> triedIds = new HashSet<>();

    /** Canal falhou: tenta a mesma emissora em outra qualidade (FHD → HD → SD). */
    private boolean trySibling() {
        PlayQueue.Entry cur = queue.get(idx);
        if (cur.channelKey != null) {
            // Canal agrupado: as outras versões ficam no próprio cartão, não na fila.
            triedIds.add(cur.id);
            for (Item alt : Channels.fallbacks(this, cur.channelKey, cur.id)) {
                if (triedIds.contains(alt.id)) continue;
                triedIds.add(alt.id);
                String q = Channels.identity(alt.name)[1];
                PlayQueue.Entry e = new PlayQueue.Entry("live", alt.id, null, cur.title, cur.subtitle);
                e.image = cur.image; e.num = cur.num; e.channelKey = cur.channelKey; e.adult = cur.adult; e.quality = q;
                queue.set(idx, e);
                retries = 0;
                Toast.makeText(this, "Tentando " + cur.title + (q.isEmpty() ? "" : " " + q), Toast.LENGTH_SHORT).show();
                playIndex(idx);
                return true;
            }
            return false;
        }
        triedSiblings.add(idx);
        for (int s : Catalog.siblings(queue, idx)) {
            if (triedSiblings.contains(s)) continue;
            triedSiblings.add(s);
            retries = 0;
            Toast.makeText(this, "Tentando " + queue.get(s).title, Toast.LENGTH_SHORT).show();
            playIndex(s);
            return true;
        }
        return false;
    }

    private void showError(String msg) {
        closeVod();
        tune.close();
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        errorText.setText(msg);
        errorBox.setVisibility(View.VISIBLE);
    }

    private void showInfo(PlayQueue.Entry e) {
        if (live) {
            infoBox.setVisibility(View.GONE);
            showOverlay(false);
            return;
        }
        overlay.setVisibility(View.GONE);
        infoTitle.setText(e.title);
        infoSub.setText(e.subtitle != null ? e.subtitle : "");
        infoBox.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideInfo);
        ui.postDelayed(hideInfo, 4500);
    }

    /** Mostra a barra do canal; focusStrip = abre a faixa de canais para escolher com ◀▶ e OK. */
    private void showOverlay(boolean focusStrip) {
        final PlayQueue.Entry e = queue.get(idx);
        overlay.bind(e, Epg.cached(e.id));
        overlay.bindStrip(queue, idx);
        overlay.setVisibility(View.VISIBLE);
        if (Epg.cached(e.id) == null) {
            Epg.load(e.id, (id, programs) -> { if (id.equals(queue.get(idx).id)) overlay.bind(queue.get(idx), programs); });
        }
        if (focusStrip) overlay.post(overlay::focusCurrent);
        ui.removeCallbacks(hideOverlay);
        ui.postDelayed(hideOverlay, focusStrip ? 9000 : 5500);
    }

    /** Troca de canal com debounce: dá para apertar ▲▼ várias vezes e só o último canal carrega. */
    private void zap(int delta) {
        int n = queue.size();
        if (n <= 1) return;
        idx = ((idx + delta) % n + n) % n;
        triedSiblings.clear();
        triedIds.clear();
        showOverlay(false);
        view.requestFocus();
        token++; // cancela carregamentos em andamento
        if (pendingZap != null) ui.removeCallbacks(pendingZap);
        final int target = idx;
        pendingZap = () -> { retries = 0; playIndex(target); };
        ui.postDelayed(pendingZap, 450);
    }

    /** Número digitado: canal da fila atual ou, se não estiver nela, a categoria dele. */
    private void jumpTo(Channels.Channel ch) {
        for (int i = 0; i < queue.size(); i++) if (ch.key.equals(queue.get(i).channelKey)) {
            if (i != idx) { triedSiblings.clear(); triedIds.clear(); retries = 0; playIndex(i); }
            else showOverlay(false);
            return;
        }
        Channels.Lineup l = Channels.current();
        List<Channels.Channel> list = l == null ? java.util.Collections.singletonList(ch) : l.bucket(ch.bucket);
        List<PlayQueue.Entry> q = new ArrayList<>();
        int start = 0;
        for (Channels.Channel c : list) { if (c == ch) start = q.size(); q.add(Channels.entry(this, c)); }
        if (q.isEmpty()) q.add(Channels.entry(this, ch));
        saveProgress();
        queue = q;
        PlayQueue.set(q, start);
        triedSiblings.clear(); triedIds.clear(); retries = 0;
        playIndex(start);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent ev) {
        int kc = ev.getKeyCode();
        boolean digit = kc >= KeyEvent.KEYCODE_0 && kc <= KeyEvent.KEYCODE_9;
        if (ev.getAction() == KeyEvent.ACTION_UP && kc == swallowUp) { swallowUp = -1; return true; }
        if (live && ev.getAction() == KeyEvent.ACTION_DOWN) {
            if (digit) { zapPad.digit(kc - KeyEvent.KEYCODE_0); swallowUp = kc; return true; }
            if (zapPad.active()) {
                if (kc == KeyEvent.KEYCODE_DPAD_CENTER || kc == KeyEvent.KEYCODE_ENTER || kc == KeyEvent.KEYCODE_NUMPAD_ENTER) { zapPad.commit(); swallowUp = kc; return true; }
                if (kc == KeyEvent.KEYCODE_BACK) { zapPad.cancel(); swallowUp = kc; return true; }
                zapPad.cancel();
            }
        }
        if (ev.getAction() == KeyEvent.ACTION_DOWN && tune.isOpen() && kc != KeyEvent.KEYCODE_BACK
                && !(live && (kc == KeyEvent.KEYCODE_DPAD_UP || kc == KeyEvent.KEYCODE_DPAD_DOWN
                || kc == KeyEvent.KEYCODE_CHANNEL_UP || kc == KeyEvent.KEYCODE_CHANNEL_DOWN))) return true;
        if (ev.getAction() == KeyEvent.ACTION_DOWN) {
            int k = ev.getKeyCode();
            boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
            if (errorBox.getVisibility() == View.VISIBLE && ok) {
                retries = 0;
                triedSiblings.clear();
                playIndex(idx);
                return true;
            }
            if (live) {
                boolean stripOpen = overlay.getVisibility() == View.VISIBLE && overlay.stripHasFocus();
                if (stripOpen) {
                    // Faixa de canais aberta: ◀▶ e OK ficam com o foco dos cartões.
                    ui.removeCallbacks(hideOverlay);
                    ui.postDelayed(hideOverlay, 9000);
                    if (k == KeyEvent.KEYCODE_BACK) { hideOverlay.run(); return true; }
                    if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) return true;
                    return super.dispatchKeyEvent(ev);
                }
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_CHANNEL_UP: zap(-1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_CHANNEL_DOWN: zap(1); return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_INFO:
                        showOverlay(false); return true;
                    default:
                        if (ok || k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_GUIDE) { showOverlay(true); return true; }
                }
            } else if (!awaitingMedia && errorBox.getVisibility() != View.VISIBLE) {
                if (k == KeyEvent.KEYCODE_BACK && vod.getVisibility() == View.VISIBLE) {
                    if (!vod.cancelSeek()) {
                        if (ending) cancelEnding(); else closeVod();
                    }
                    swallowUp = k;
                    return true;
                }
                if (vod.isTimelineFocused() && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                    long step = ev.getRepeatCount() >= 9 ? 80000 : ev.getRepeatCount() >= 4 ? 40000 : 10000;
                    vod.preview(k == KeyEvent.KEYCODE_DPAD_LEFT ? -step : step);
                    return true;
                }
                if (k == KeyEvent.KEYCODE_MEDIA_PLAY && !ending) { player.play(); closeVod(); return true; }
                if ((k == KeyEvent.KEYCODE_MEDIA_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) && !ending) {
                    if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && !player.getPlayWhenReady()) {
                        player.play(); closeVod();
                    } else { player.pause(); showVod(); }
                    return true;
                }
                if (vod.getVisibility() != View.VISIBLE) {
                    if (ok) {
                        player.pause();
                        showVod();
                        swallowUp = k;
                        return true;
                    }
                    switch (k) {
                        case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_MEDIA_REWIND:
                            seekBy(-10000); return true;
                        case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                            seekBy(10000); return true;
                        case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                        case KeyEvent.KEYCODE_INFO: case KeyEvent.KEYCODE_MENU:
                            showVod(); return true;
                    }
                }
            }
        }
        return super.dispatchKeyEvent(ev);
    }

    private void seekBy(long ms) {
        if (!player.isCurrentMediaItemSeekable()) return;
        long dur = player.getDuration();
        long pos = player.getCurrentPosition() + ms;
        if (pos < 0) pos = 0;
        if (dur != C.TIME_UNSET && pos > dur - 1000) pos = Math.max(0, dur - 1000);
        player.seekTo(pos);
        showVod();
    }

    private void closeVod() {
        if (vod == null) return;
        ending = false;
        countdown = null;
        restoreVideo();
        vod.clear();
        view.requestFocus();
    }

    private void showVod() {
        infoBox.setVisibility(View.GONE);
        PlayQueue.Entry entry = queue.get(idx);
        vod.showPlayback(entry, this::closeVod, entry.seriesId == null ? null : this::listEpisodes);
    }

    private boolean nextInSeason() {
        PlayQueue.Entry entry = queue.get(idx);
        return entry.season != null && idx + 1 < queue.size() && entry.season.equals(queue.get(idx + 1).season);
    }

    private void showEnd(boolean finished) {
        PlayQueue.Entry current = queue.get(idx);
        if (current.season == null || current.seriesName == null) { if (finished) finish(); return; }
        PlayQueue.Entry next = idx + 1 < queue.size() ? queue.get(idx + 1) : null;
        boolean seasonEnd = !nextInSeason();
        if (!finished && seasonEnd) return;
        infoBox.setVisibility(View.GONE);
        ending = true;
        TextView button = vod.showEnd(current, next, seasonEnd, () -> playIndex(idx + 1),
                this::cancelEnding, this::listEpisodes);
        countdown = !finished && !seasonEnd ? button : null;
        if (countdown != null) showCreditsPreview();
        else restoreVideo();
    }

    private void showCreditsPreview() {
        FrameLayout root = (FrameLayout) view.getParent();
        int width = Math.min(root.getWidth() / 4, Ui.dp(this, 240));
        if (width < Ui.dp(this, 112)) return;
        FrameLayout.LayoutParams panel = Ui.flp(width, width * 9 / 16, android.view.Gravity.TOP | android.view.Gravity.END);
        panel.topMargin = Ui.dp(this, 32);
        panel.rightMargin = Ui.dp(this, 44);
        creditsPreview = true;
        videoDescendants = view.getDescendantFocusability();
        videoFocusable = view.isFocusable();
        view.setLayoutParams(panel);
        view.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        view.setFocusable(false);
        view.setTranslationZ(Ui.dp(this, 1));
    }

    private void restoreVideo() {
        if (!creditsPreview) return;
        view.setTranslationZ(0);
        view.setLayoutParams(new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        view.setDescendantFocusability(videoDescendants);
        view.setFocusable(videoFocusable);
        creditsPreview = false;
    }

    private void cancelEnding() {
        creditsChosen = true;
        if (player.getPlaybackState() == Player.STATE_ENDED) { finish(); return; }
        closeVod();
    }

    private void listEpisodes() {
        List<String> labels = new ArrayList<>(queue.size());
        for (PlayQueue.Entry entry : queue) labels.add(entry.subtitle + " · " + entry.title);
        new android.app.AlertDialog.Builder(this).setTitle("Episódios")
                .setSingleChoiceItems(labels.toArray(new String[0]), idx, (dialog, which) -> {
                    dialog.dismiss();
                    if (idx != which) playIndex(which);
                }).show();
    }

    /** Guarda o ponto de filmes/episódios (Continuar assistindo). */
    private void saveProgress() {
        if (player == null || live || queue == null || idx < 0 || idx >= queue.size()) return;
        long dur = player.getDuration();
        long pos = player.getCurrentPosition();
        if (dur == C.TIME_UNSET || dur <= 0 || pos <= 0) return;
        Store.saveProgress(this, queue.get(idx), pos, dur);
    }

    private final Runnable expireTrial=() -> {
        if(Api.trialEndsAt>0&&System.currentTimeMillis()>=Api.trialEndsAt) {
            if(player!=null)player.pause();
            finish();
        }
    };

    @Override
    protected void onPause() {
        ui.removeCallbacks(expireTrial);
        super.onPause();
        saveProgress();
        if (player != null) {
            resumeAfterPause = player.getPlayWhenReady();
            player.pause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if(Api.trialEndsAt>0){
            long delay=Api.trialEndsAt-System.currentTimeMillis();
            if(delay<=0){ expireTrial.run(); return; }
            ui.postDelayed(expireTrial,delay);
        }
        immersive();
        if (player != null && player.getPlaybackState() != Player.STATE_IDLE) {
            if (live) player.seekToDefaultPosition();
            if (resumeAfterPause) player.play();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        token++;
        if (trackedEntry != null) telemetry.stopped(trackedEntry);
        if (player != null) { player.release(); player = null; }
    }
}
