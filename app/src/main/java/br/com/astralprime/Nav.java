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
        if (it.resumeMs > 0 && (it.seriesId != null || "movie".equals(it.type))) {
            // Continuar assistindo: volta direto ao ponto salvo.
            String playType = it.seriesId != null ? "series" : "movie";
            PlayQueue.Entry e = new PlayQueue.Entry(playType, it.id, it.ext == null ? "mp4" : it.ext, it.name, it.subtitle);
            e.image = it.image; e.seriesId = it.seriesId; e.startPosMs = it.resumeMs;
            List<PlayQueue.Entry> q = new ArrayList<>();
            q.add(e);
            PlayQueue.set(q, 0);
            a.startActivity(new Intent(a, VideoActivity.class));
            return;
        }
        detail(a, it);
    }

    public static void detail(Activity a, Item it) {
        Intent i = new Intent(a, DetailActivity.class);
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
