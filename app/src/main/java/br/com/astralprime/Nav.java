package br.com.astralprime;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/** Abre conteúdo: canal toca direto, com a lista para trocar de canal; filme, série e coletânea abrem a ficha. */
final class Nav {
    private Nav() { }

    /** `row` = os itens da fileira ou lista em que o cartão está. */
    static void open(Activity a, Item it, List<Item> row) {
        if (it == null) return;
        if ("live".equals(it.type)) watch(a, it, row);
        else if ("collection".equals(it.type)) {
            Intent i = new Intent(a, DetailActivity.class);
            i.putExtra("type", "collection").putExtra("id", it.id).putExtra("name", it.name)
                    .putExtra("image", it.backdrop != null && !it.backdrop.isEmpty() ? it.backdrop : it.image);
            a.startActivity(i);
        }
        // Continuar assistindo: o episódio abre na ficha da série e o filme volta direto ao ponto salvo.
        else if (it.resumeMs > 0 && it.seriesId != null) detail(a, title(it), it.id, false);
        else if (it.resumeMs > 0) {
            PlayQueue.Entry e = PlayQueue.Entry.movie(it);
            e.startPosMs = it.resumeMs;
            List<PlayQueue.Entry> queue = new ArrayList<>();
            queue.add(e);
            PlayQueue.set(queue, 0);
            a.startActivity(new Intent(a, VideoActivity.class));
        }
        else detail(a, it);
    }

    /** Botão Assistir do destaque: começa a tocar, ou continua, sem parar na ficha. */
    static void play(Activity a, Item it, List<Item> row) {
        boolean title = "movie".equals(it.type) || "series".equals(it.type);
        if (title && it.resumeMs == 0) detail(a, it, null, true); else open(a, it, row);
    }

    private static void watch(Activity a, Item it, List<Item> row) {
        List<PlayQueue.Entry> queue = new ArrayList<>();
        int start = -1;
        for (Item other : row) {
            if (!"live".equals(other.type)) continue;
            if (other == it) start = queue.size();
            queue.add(PlayQueue.Entry.live(other));
        }
        if (start < 0) { start = 0; queue.clear(); queue.add(PlayQueue.Entry.live(it)); }
        PlayQueue.set(queue, start);
        a.startActivity(new Intent(a, VideoActivity.class));
    }

    /** A série de um episódio em andamento; nos outros casos, o próprio item. */
    static Item title(Item it) {
        if (it.seriesId == null) return it;
        Catalog.Section catalog = Catalog.peek("series");
        Item series = catalog == null ? null : catalog.find(it.seriesId);
        if (series != null) return series;
        series = it.ranked(0);
        series.id = it.seriesId;
        series.seriesId = series.subtitle = null;
        series.resumeMs = 0;
        series.progress = -1;
        return series;
    }

    static void detail(Activity a, Item it) { detail(a, it, null, false); }

    private static void detail(Activity a, Item it, String episode, boolean playNow) {
        Intent i = new Intent(a, DetailActivity.class);
        if (episode != null) i.putExtra("resume_episode", episode);
        if (playNow) i.putExtra("play_now", true);
        a.startActivity(i.putExtra("type", it.type).putExtra("id", it.id).putExtra("name", it.name)
                .putExtra("image", it.image).putExtra("ext", it.ext).putExtra("cat", it.categoryId));
    }

    /** Abre um endereço fora do app: o pagamento no navegador ou o trailer no YouTube. */
    static boolean browse(Activity a, String url) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); return true; }
        catch (ActivityNotFoundException e) { return false; }
    }

    static void login(Activity a) {
        a.startActivity(new Intent(a, LoginActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK));
        a.finish();
    }
}
