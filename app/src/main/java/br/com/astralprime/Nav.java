package br.com.astralprime;

import android.app.Activity;
import android.content.Intent;

import java.util.ArrayList;
import java.util.List;

/** Abre conteúdo: canal toca direto com a lista para zapping; filme/série abre o detalhe. */
public final class Nav {
    private Nav() { }

    public static void open(Activity a, Item it, List<Item> row, int index) {
        if (it == null) return;
        if ("live".equals(it.type)) {
            List<PlayQueue.Entry> q = new ArrayList<>();
            int start = 0;
            for (int i = 0; i < row.size(); i++) {
                Item x = row.get(i);
                if (!"live".equals(x.type)) continue;
                if (x == it) start = q.size();
                q.add(PlayQueue.Entry.live(x));
            }
            PlayQueue.set(q, start);
            a.startActivity(new Intent(a, VideoActivity.class));
            return;
        }
        if ("collection".equals(it.type)) {
            Intent i = new Intent(a, DetailActivity.class);
            i.putExtra("type", "collection");
            i.putExtra("id", it.id);
            i.putExtra("name", it.name);
            i.putExtra("image", it.backdrop != null && !it.backdrop.isEmpty() ? it.backdrop : it.image);
            a.startActivity(i);
            return;
        }
        if (it.resumeMs > 0 && it.seriesId != null) {
            Catalog.Section catalog = Catalog.peek("series");
            Item series = null;
            if (catalog != null) for (Item candidate : catalog.all) {
                if (it.seriesId.equals(candidate.id)) { series = candidate; break; }
            }
            if (series == null) {
                series = it.copy();
                series.id = it.seriesId;
                if (it.subtitle != null && it.subtitle.contains(" · "))
                    series.name = it.subtitle.substring(0, it.subtitle.indexOf(" · "));
            }
            openDetail(a, series, it.id, false);
            return;
        }
        if (it.resumeMs > 0 && "movie".equals(it.type)) {
            // Continuar assistindo: volta direto ao ponto salvo.
            String playType = it.seriesId != null ? "series" : "movie";
            PlayQueue.Entry e = new PlayQueue.Entry(playType, it.id, it.ext == null ? "mp4" : it.ext, it.name, it.subtitle);
            e.image = it.image; e.seriesId = it.seriesId; e.plot = it.plot; e.startPosMs = it.resumeMs;
            e.platform = Catalog.platformOfItem(it);
            List<PlayQueue.Entry> q = new ArrayList<>();
            q.add(e);
            PlayQueue.set(q, 0);
            a.startActivity(new Intent(a, VideoActivity.class));
            return;
        }
        detail(a, it);
    }

    public static void detail(Activity a, Item it) {
        openDetail(a, it, null, false);
    }

    static void playTitle(Activity a, Item item) {
        if (item.resumeMs > 0) open(a, item, java.util.Collections.singletonList(item), 0);
        else openDetail(a, item, null, true);
    }

    private static void openDetail(Activity a, Item it, String resumeEpisode, boolean playNow) {
        Intent i = new Intent(a, DetailActivity.class);
        if (resumeEpisode != null) i.putExtra("resume_episode", resumeEpisode);
        if (playNow) i.putExtra("play_now", true);
        i.putExtra("type", it.type);
        i.putExtra("id", it.id);
        i.putExtra("name", it.name);
        i.putExtra("image", it.image);
        i.putExtra("ext", it.ext);
        i.putExtra("cat", it.categoryId);
        a.startActivity(i);
    }

    public static void login(Activity a) {
        a.startActivity(new Intent(a, LoginActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK));
        a.finish();
    }
}
