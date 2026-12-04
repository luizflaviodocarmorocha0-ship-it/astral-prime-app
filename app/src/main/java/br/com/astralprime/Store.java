package br.com.astralprime;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Dados locais do aparelho: Minha lista (favoritos), progresso de filmes/episódios e o último
 * episódio visto de cada série. Fica só no aparelho (SharedPreferences privado), sem senha.
 */
public final class Store {
    private Store() { }

    private static final String PREFS = "astral_prime_library";
    private static final String K_FAV = "favorites";
    private static final String K_PROGRESS = "progress";
    private static final String K_SERIES = "series_last";
    private static final int MAX_PROGRESS = 60;

    private static SharedPreferences p(Context c) { return c.getApplicationContext().getSharedPreferences(PREFS+"_"+(Api.user()==null?"signed_out":Api.user()), Context.MODE_PRIVATE); }

    private static JSONObject obj(Context c, String k) {
        try { return new JSONObject(p(c).getString(k, "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    private static void put(Context c, String k, JSONObject o) { p(c).edit().putString(k, o.toString()).apply(); }

    // ---------- Minha lista ----------

    public static boolean isFavorite(Context c, String type, String id) { return obj(c, K_FAV).has(type + ":" + id); }

    /** Alterna o item na Minha lista; devolve o novo estado. */
    public static boolean toggleFavorite(Context c, Item it) {
        JSONObject o = obj(c, K_FAV);
        String k = it.key();
        boolean now;
        if (o.has(k)) { o.remove(k); now = false; }
        else {
            try {
                JSONObject v = new JSONObject();
                v.put("type", it.type); v.put("id", it.id); v.put("name", it.name);
                v.put("image", it.image == null ? "" : it.image); v.put("ext", it.ext == null ? "" : it.ext);
                v.put("num", it.num == null ? "" : it.num); v.put("cat", it.categoryId == null ? "" : it.categoryId);
                v.put("at", System.currentTimeMillis());
                o.put(k, v);
            } catch (Exception ignore) { }
            now = true;
        }
        put(c, K_FAV, o);
        return now;
    }

    public static List<Item> favorites(Context c, String type) {
        List<Item> out = new ArrayList<>();
        List<JSONObject> rows = sortedByAt(obj(c, K_FAV));
        for (JSONObject v : rows) {
            if (type != null && !type.equals(v.optString("type"))) continue;
            Item it = new Item();
            it.type = v.optString("type"); it.id = v.optString("id"); it.name = v.optString("name");
            it.image = emptyToNull(v.optString("image")); it.ext = emptyToNull(v.optString("ext"));
            it.num = emptyToNull(v.optString("num")); it.categoryId = v.optString("cat", "");
            out.add(it);
        }
        return out;
    }

    // ---------- Progresso ----------

    public static final class Progress {
        public String type, id, title, subtitle, image, ext, seriesId;
        public long pos, dur, at;
        public float fraction() { return dur > 0 ? Math.max(0f, Math.min(1f, pos / (float) dur)) : 0f; }
        public boolean finished() { return dur > 0 && pos >= dur * 0.92f; }
    }

    public static void saveProgress(Context c, PlayQueue.Entry e, long pos, long dur) {
        if (e == null || "live".equals(e.type) || dur <= 0 || pos < 0) return;
        JSONObject o = obj(c, K_PROGRESS);
        try {
            JSONObject v = new JSONObject();
            v.put("type", e.type); v.put("id", e.id); v.put("title", e.title == null ? "" : e.title);
            v.put("subtitle", e.subtitle == null ? "" : e.subtitle); v.put("image", e.image == null ? "" : e.image);
            v.put("ext", e.ext == null ? "" : e.ext); v.put("series", e.seriesId == null ? "" : e.seriesId);
            v.put("pos", pos); v.put("dur", dur); v.put("at", System.currentTimeMillis());
            o.put(e.type + ":" + e.id, v);
            trim(o, MAX_PROGRESS);
        } catch (Exception ignore) { }
        put(c, K_PROGRESS, o);
        if (e.seriesId != null) {
            JSONObject s = obj(c, K_SERIES);
            try { s.put(e.seriesId, e.id); } catch (Exception ignore) { }
            put(c, K_SERIES, s);
        }
    }

    public static Progress progress(Context c, String type, String id) {
        JSONObject v = obj(c, K_PROGRESS).optJSONObject(type + ":" + id);
        return v == null ? null : toProgress(v);
    }

    /** Último episódio assistido da série (id do episódio) ou null. */
    public static String lastEpisode(Context c, String seriesId) {
        String v = obj(c, K_SERIES).optString(seriesId, "");
        return v.isEmpty() ? null : v;
    }

    /** Continuar assistindo: itens começados e não terminados, do mais recente ao mais antigo. */
    public static List<Progress> continueWatching(Context c) {
        List<Progress> out = new ArrayList<>();
        for (JSONObject v : sortedByAt(obj(c, K_PROGRESS))) {
            Progress pr = toProgress(v);
            if (pr.pos > 60000 && !pr.finished()) out.add(pr);
        }
        return out;
    }

    /** Histórico local: tudo que foi assistido neste aparelho, do mais recente ao mais antigo. */
    public static List<Progress> history(Context c) {
        List<Progress> out = new ArrayList<>();
        for (JSONObject v : sortedByAt(obj(c, K_PROGRESS))) out.add(toProgress(v));
        return out;
    }

    public static void clearHistory(Context c) { p(c).edit().remove(K_PROGRESS).remove(K_SERIES).apply(); }

    private static Progress toProgress(JSONObject v) {
        Progress pr = new Progress();
        pr.type = v.optString("type"); pr.id = v.optString("id"); pr.title = v.optString("title");
        pr.subtitle = emptyToNull(v.optString("subtitle")); pr.image = emptyToNull(v.optString("image"));
        pr.ext = emptyToNull(v.optString("ext")); pr.seriesId = emptyToNull(v.optString("series"));
        pr.pos = v.optLong("pos"); pr.dur = v.optLong("dur"); pr.at = v.optLong("at");
        return pr;
    }

    private static List<JSONObject> sortedByAt(JSONObject o) {
        List<JSONObject> rows = new ArrayList<>();
        Iterator<String> it = o.keys();
        while (it.hasNext()) { JSONObject v = o.optJSONObject(it.next()); if (v != null) rows.add(v); }
        java.util.Collections.sort(rows, (a, b) -> Long.compare(b.optLong("at"), a.optLong("at")));
        return rows;
    }

    private static void trim(JSONObject o, int max) {
        List<JSONObject> rows = sortedByAt(o);
        for (int i = max; i < rows.size(); i++) {
            JSONObject v = rows.get(i);
            o.remove(v.optString("type") + ":" + v.optString("id"));
        }
    }

    private static String emptyToNull(String s) { return s == null || s.isEmpty() ? null : s; }

    // ---------- Conteúdo adulto (desbloqueio só enquanto o app está aberto) ----------

    private static volatile boolean adultUnlocked = false;
    public static boolean adultUnlocked() { return adultUnlocked; }
    public static void setAdultUnlocked(boolean b) { adultUnlocked = b; }
}
