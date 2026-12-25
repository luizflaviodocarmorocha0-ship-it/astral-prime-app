package br.com.astralprime;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.widget.FrameLayout;

import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Um único vídeo silencioso para o título em foco. A arte cobre o player até o primeiro quadro. */
@OptIn(markerClass = UnstableApi.class)
final class TitlePreview extends FrameLayout {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor work = new ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(1), new ThreadPoolExecutor.DiscardOldestPolicy());
    private final PlayerView surface;
    private ExoPlayer player;
    private Item current;
    private JSONObject details;
    private int generation;

    TitlePreview(Context context) {
        super(context);
        work.allowCoreThreadTimeOut(true);
        surface = (PlayerView) LayoutInflater.from(context).inflate(R.layout.home_preview, this, false);
        surface.setFocusable(false);
        surface.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        surface.setAlpha(0f);
        addView(surface, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
    }

    void show(Item item) {
        if (current != null && current.key().equals(item.key())) return;
        stop();
        current = item;
        details = null;
        if (!"movie".equals(item.type) && !"series".equals(item.type)) return;
        if (!DevicePerformance.allowsVideoPreview(getContext())) return;
        schedule();
    }

    void details(Item item, JSONObject info) {
        if (current != null && current.key().equals(item.key())) details = info;
    }

    private void schedule() {
        Item item = current;
        if (item == null || item.id == null || !item.id.matches("[0-9]{1,12}") || work.isShutdown()
                || !DevicePerformance.allowsVideoPreview(getContext())
                || (!"movie".equals(item.type) && !"series".equals(item.type))) return;
        int request = generation;
        ui.postDelayed(() -> {
            if (!isShown() || !hasWindowFocus()) return;
            JSONObject cached = details;
            work.execute(() -> {
                try {
                    String id = item.id;
                    String ext = item.ext;
                    if ("series".equals(item.type) && item.seriesId == null) {
                        JSONObject metadata = cached != null ? cached : Api.info("series", id);
                        JSONObject episode = firstEpisode(metadata.optJSONObject("episodes"));
                        if (episode == null) return;
                        id = episode.optString("id");
                        ext = episode.optString("container_extension");
                    }
                    if (!id.matches("[0-9]{1,12}")) return;
                    MediaItem media = PreviewMedia.media(Api.play(item.type, id, ext));
                    if (media != null) ui.post(() -> {
                        if (request == generation && isShown() && hasWindowFocus()) prepare(media, request);
                    });
                } catch (Api.ApiException ignored) { }
            });
        }, 3000);
    }

    private static JSONObject firstEpisode(JSONObject seasons) {
        if (seasons == null) return null;
        int best = Integer.MAX_VALUE;
        JSONObject episode = null;
        for (Iterator<String> it = seasons.keys(); it.hasNext();) {
            String key = it.next();
            int number;
            try { number = Integer.parseInt(key); }
            catch (NumberFormatException ignored) { continue; }
            if (number == 0) number = Integer.MAX_VALUE - 1;
            if (number >= best) continue;
            JSONArray list = seasons.optJSONArray(key);
            if (list != null && list.optJSONObject(0) != null) {
                episode = list.optJSONObject(0);
                best = number;
            }
        }
        return episode;
    }

    private void prepare(MediaItem media, int request) {
        player = PreviewMedia.create(getContext(), media.localConfiguration != null && media.localConfiguration.mimeType == null);
        Runnable timeout = () -> { if (request == generation) stop(); };
        ui.postDelayed(timeout, 9000);
        player.addListener(new Player.Listener() {
            @Override public void onRenderedFirstFrame() {
                if (request != generation) return;
                ui.removeCallbacks(timeout);
                // Vídeo opaco, preenchendo a área (resize "zoom"): antes ficava a 82% e a arte
                // anterior aparecia através dele e nas faixas pretas do trailer.
                surface.animate().alpha(1f).setDuration(250).start();
                ui.postDelayed(timeout, 18000);
            }
            @Override public void onPlayerError(PlaybackException error) { ui.post(timeout); }
        });
        surface.setPlayer(player);
        player.setMediaItem(media);
        player.prepare();
        player.play();
    }

    void stop() {
        generation++;
        ui.removeCallbacksAndMessages(null);
        work.getQueue().clear();
        surface.animate().cancel();
        surface.setAlpha(0f);
        surface.setPlayer(null);
        if (player != null) { player.release(); player = null; }
    }

    void dispose() { stop(); work.shutdownNow(); }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (hasWindowFocus()) schedule();
    }

    @Override protected void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) schedule();
        else stop();
    }
}
