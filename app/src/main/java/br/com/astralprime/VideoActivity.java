package br.com.astralprime;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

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
import java.util.List;
import java.util.Map;

/**
 * Player nativo em tela cheia (sem WebView): HLS, MPEG-TS ao vivo e MP4/MKV.
 * Canais: ▲/▼ (ou CH+/CH-) trocam de canal; OK mostra o nome. Filmes/séries: controles do
 * Media3 pelo D-pad, ◀/▶ voltam/avançam 10s, OK pausa; séries tocam o próximo episódio sozinhas.
 */
@OptIn(markerClass = UnstableApi.class)
public class VideoActivity extends Activity {

    private final Handler ui = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private PlayerView view;
    private DefaultHttpDataSource.Factory http;
    private View infoBox, errorBox;
    private TextView infoTitle, infoSub, errorText;

    private List<PlayQueue.Entry> queue;
    private int idx;
    private boolean live;
    private final List<String> routes = new ArrayList<>();
    private int routeIdx;
    private String format;
    private int token;
    private int retries;
    private Runnable pendingZap;
    private final Runnable hideInfo = () -> infoBox.setVisibility(View.GONE);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Api.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_video);
        immersive();

        view = findViewById(R.id.player_view);
        infoBox = findViewById(R.id.info_box);
        errorBox = findViewById(R.id.error_box);
        infoTitle = findViewById(R.id.info_title);
        infoSub = findViewById(R.id.info_sub);
        errorText = findViewById(R.id.error_text);

        queue = PlayQueue.entries;
        idx = PlayQueue.index;
        if (queue == null || queue.isEmpty()) { finish(); return; }

        http = new DefaultHttpDataSource.Factory()
                .setUserAgent(Api.UA)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(25000);
        DefaultExtractorsFactory ext = new DefaultExtractorsFactory()
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
                        | DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS);
        // Buffer menor para começar rápido (zapping de canais) sem travar em TV Box modesta.
        DefaultLoadControl load = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, 40000, 1500, 3000)
                .build();
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this).setEnableDecoderFallback(true);
        player = new ExoPlayer.Builder(this, renderers)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(http, ext))
                .setLoadControl(load)
                .build();
        player.setAudioAttributes(AudioAttributes.DEFAULT, true);
        player.addListener(new Player.Listener() {
            @Override public void onPlayerError(@NonNull PlaybackException error) { handleError(error); }
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) { retries = 0; errorBox.setVisibility(View.GONE); }
                if (state == Player.STATE_ENDED && !live) {
                    PlaybackMemory.forget(VideoActivity.this,queue.get(idx));
                    if (idx + 1 < queue.size()) playIndex(idx + 1); else finish();
                }
            }
        });
        view.setPlayer(player);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        view.setControllerShowTimeoutMs(4000);
        view.setKeepScreenOn(true);

        playIndex(idx);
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

    private PlayQueue.Entry activeEntry;
    private boolean searchingQuality;
    private final java.util.Set<String> attemptedQuality = new java.util.HashSet<>();

    private void playIndex(int i) {
        attemptedQuality.clear();
        searchingQuality=false;
        retries=0;
        loadEntry(i,queue.get(i));
    }

    private void loadEntry(int i,PlayQueue.Entry e) {
        idx = i;
        activeEntry=e;
        attemptedQuality.add(e.id);
        live = "live".equals(e.type);
        view.setUseController(!live);
        errorBox.setVisibility(View.GONE);
        showInfo(e);
        routes.clear();
        routeIdx=0;
        player.stop();
        final int t = ++token;
        new Thread(() -> {
            try {
                Api.Play p = Api.play(e.type, e.id, e.ext);
                ui.post(() -> {
                    if (t != token || isFinishing()) return;
                    routes.clear();
                    // Rota preferida: proxy /media do próprio site (a CDN direta pode bloquear o IP).
                    if (p.fallback != null) routes.add(p.fallback);
                    if (p.url != null && !p.url.equals(p.fallback)) routes.add(p.url);
                    format = p.format;
                    routeIdx = 0;
                    startRoute();
                });
            } catch (Api.ApiException ex) {
                ui.post(() -> { if (t == token && !isFinishing()) {
                    if(live&&ex.code!=401&&ex.code!=403)tryLowerQuality(ex.getMessage());else showError(ex.getMessage());
                } });
            }
        }).start();
    }

    private void startRoute() {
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
        long resume=live?0:PlaybackMemory.position(this,queue.get(idx));
        player.setMediaItem(b.build(),resume);
        player.prepare();
        player.setPlayWhenReady(true);
    }

    private void handleError(PlaybackException err) {
        if (err.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition();
            player.prepare();
            return;
        }
        if (routeIdx + 1 < routes.size()) { routeIdx++; startRoute(); return; }
        if (retries < 2) {
            // Pede a URL de novo (renova a sessão se expirou) antes de desistir.
            retries++;
            final int t = token;
            ui.postDelayed(() -> { if (t == token && !isFinishing()) loadEntry(idx,activeEntry); }, 1200);
            return;
        }
        if(live)tryLowerQuality("Não foi possível reproduzir este canal agora.");
        else showError("Não foi possível reproduzir este conteúdo agora.");
    }

    private void tryLowerQuality(String error){
        if(searchingQuality)return;
        searchingQuality=true;
        final int pending=token;
        final PlayQueue.Entry active=activeEntry;
        new Thread(()->{
            java.util.List<Item> options;
            try{options=QualityVariants.lower(active.id,active.title,Api.items("live"));}
            catch(Api.ApiException ignored){options=java.util.Collections.emptyList();}
            final java.util.List<Item> candidates=options;
            ui.post(()->{
                if(pending!=token||isFinishing())return;
                searchingQuality=false;
                for(Item item:candidates)if(!attemptedQuality.contains(item.id)){
                    retries=0;
                    loadEntry(idx,new PlayQueue.Entry("live",item.id,item.ext,item.name,null));
                    infoSub.setText("Tentando outra qualidade disponível");
                    return;
                }
                showError(error);
            });
        }).start();
    }

    private void showError(String msg) {
        errorText.setText(msg);
        errorBox.setVisibility(View.VISIBLE);
    }

    private void showInfo(PlayQueue.Entry e) {
        infoTitle.setText(e.title);
        if (live) infoSub.setText("Canal " + (idx + 1) + " de " + queue.size() + "   •   ▲▼ troca de canal");
        else infoSub.setText(e.subtitle != null ? e.subtitle : "");
        infoBox.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideInfo);
        ui.postDelayed(hideInfo, 4500);
    }

    /** Troca de canal com debounce: dá para apertar ▲▼ várias vezes e só o último canal carrega. */
    private void zap(int delta) {
        int n = queue.size();
        if (n <= 1) return;
        idx = ((idx + delta) % n + n) % n;
        showInfo(queue.get(idx));
        token++; // cancela carregamentos em andamento
        if (pendingZap != null) ui.removeCallbacks(pendingZap);
        final int target = idx;
        pendingZap = () -> { retries = 0; playIndex(target); };
        ui.postDelayed(pendingZap, 450);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent ev) {
        if (ev.getAction() == KeyEvent.ACTION_DOWN) {
            int k = ev.getKeyCode();
            boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
            if (errorBox.getVisibility() == View.VISIBLE && ok) {
                retries = 0;
                playIndex(idx);
                return true;
            }
            if (live) {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_CHANNEL_UP: zap(-1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_CHANNEL_DOWN: zap(1); return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                        showInfo(queue.get(idx)); return true;
                    default:
                        if (ok) { if(ev.getRepeatCount()==0) ChannelGuide.show(this,activeEntry.id,activeEntry.title); return true; }
                }
            } else if (!view.isControllerFullyVisible()) {
                switch (k) {
                    case KeyEvent.KEYCODE_DPAD_LEFT: seekBy(-10000); return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: seekBy(10000); return true;
                    case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                        view.showController(); return true;
                    default:
                        if (ok) {
                            player.setPlayWhenReady(!player.getPlayWhenReady());
                            view.showController();
                            return true;
                        }
                }
            }
        }
        return super.dispatchKeyEvent(ev);
    }

    private void seekBy(long ms) {
        long dur = player.getDuration();
        long pos = player.getCurrentPosition() + ms;
        if (pos < 0) pos = 0;
        if (dur != C.TIME_UNSET && pos > dur - 1000) pos = Math.max(0, dur - 1000);
        player.seekTo(pos);
        view.showController();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null) {
            if(!live&&queue!=null&&!queue.isEmpty()&&player.getPlaybackState()!=Player.STATE_ENDED)
                PlaybackMemory.save(this,queue.get(idx),player.getCurrentPosition(),player.getDuration());
            player.setPlayWhenReady(false);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        immersive();
        if (player != null && player.getPlaybackState() != Player.STATE_IDLE) {
            if (live) player.seekToDefaultPosition();
            player.setPlayWhenReady(true);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        token++;
        if (player != null) { player.release(); player = null; }
    }
}
