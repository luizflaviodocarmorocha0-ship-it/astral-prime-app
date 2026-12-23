package br.com.astralprime;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dados locais do aparelho: Minha lista (favoritos), progresso de filmes/episódios e o último
 * episódio visto de cada série. Cópia local (SharedPreferences privado, sem senha) da lista que
 * LibrarySync mantém igual em todos os aparelhos da conta; "s" marca o que o servidor já tem.
 */
public final class Store {
    private Store() { }

    private static final String PREFS = "astral_prime_library";
    private static final String K_FAV = "favorites";
    private static final String K_PROGRESS = "progress";
    private static final String K_SERIES = "series_last";
    private static final int MAX_PROGRESS = 100;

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
        JSONObject changed = o.optJSONObject(k);
        if (o.has(k)) { o.remove(k); now = false; }
        else {
            try {
                JSONObject v = new JSONObject();
                v.put("type", it.type); v.put("id", it.id); v.put("name", it.name);
                v.put("image", it.image == null ? "" : it.image); v.put("ext", it.ext == null ? "" : it.ext);
                v.put("num", it.num == null ? "" : it.num); v.put("cat", it.categoryId == null ? "" : it.categoryId);
                v.put("at", System.currentTimeMillis());
                o.put(k, v);
                changed = v;
            } catch (Exception ignore) { }
            now = true;
        }
        put(c, K_FAV, o);
        LibrarySync.pushFavorite(c, changed == null ? null : favoritePayload(changed), now);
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
        public String type, id, title, subtitle, image, ext, seriesId, categoryId;
        public long pos, dur, at;
        public float fraction() { return dur > 0 ? Math.max(0f, Math.min(1f, pos / (float) dur)) : 0f; }
        public boolean finished() { return dur > 0 && pos >= dur * 0.92f; }
    }

    public static void saveProgress(Context c, PlayQueue.Entry e, long pos, long dur, boolean force) {
        if (e == null || "live".equals(e.type) || dur <= 0 || pos < 0) return;
        JSONObject o = obj(c, K_PROGRESS);
        try {
            JSONObject v = new JSONObject();
            v.put("type", e.type); v.put("id", e.id); v.put("title", e.title == null ? "" : e.title);
            v.put("subtitle", e.subtitle == null ? "" : e.subtitle); v.put("image", e.image == null ? "" : e.image);
            v.put("ext", e.ext == null ? "" : e.ext); v.put("series", e.seriesId == null ? "" : e.seriesId);
            v.put("cat", e.categoryId == null ? "" : e.categoryId);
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
        LibrarySync.pushProgress(c, e.type + ":" + e.id, force);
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

    /** Tudo que foi assistido na conta, do mais recente ao mais antigo. */
    public static List<Progress> history(Context c) {
        List<Progress> out = new ArrayList<>();
        for (JSONObject v : sortedByAt(obj(c, K_PROGRESS))) out.add(toProgress(v));
        return out;
    }

    public static void clearHistory(Context c) { p(c).edit().remove(K_PROGRESS).remove(K_SERIES).apply(); LibrarySync.clearHistory(c); }

    private static Progress toProgress(JSONObject v) {
        Progress pr = new Progress();
        pr.type = v.optString("type"); pr.id = v.optString("id"); pr.title = v.optString("title");
        pr.subtitle = emptyToNull(v.optString("subtitle")); pr.image = emptyToNull(v.optString("image"));
        pr.ext = emptyToNull(v.optString("ext")); pr.seriesId = emptyToNull(v.optString("series")); pr.categoryId = v.optString("cat", "");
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

    // ---------- Sincronização entre aparelhos (chamada por LibrarySync) ----------

    // Episódio neste app: título + "Série · T1 · E2". No servidor: "T1 E2 · título" e o nome da série à parte.
    private static final Pattern LOCAL_EPISODE = Pattern.compile("^(.*) · (T\\d+|Especial)(?: · (E\\S+))?$");
    private static final Pattern SHARED_EPISODE = Pattern.compile("^(T\\d+|Especial)(?: (E\\S+))? · (.+)$");

    private static JSONObject favoritePayload(JSONObject v) {
        try {
            return new JSONObject().put("type", v.optString("type")).put("id", v.optString("id")).put("name", v.optString("name"))
                    .put("image", v.optString("image")).put("ext", v.optString("ext")).put("category_id", v.optString("cat"));
        } catch (JSONException e) { return null; }
    }

    private static JSONObject progressPayload(JSONObject v) {
        try {
            JSONObject o = favoritePayload(v);
            String title = v.optString("title"), series = v.optString("series");
            if (o == null) return null;
            o.put("name", title).put("position", v.optLong("pos") / 1000).put("duration", v.optLong("dur") / 1000);
            if (series.isEmpty()) return o;
            String subtitle = v.optString("subtitle");
            Matcher m = LOCAL_EPISODE.matcher(subtitle);
            o.put("id", series).put("episodeId", v.optString("id"));
            if (m.matches()) o.put("seriesName", m.group(1)).put("name", m.group(2) + (m.group(3) == null ? "" : " " + m.group(3)) + " · " + title);
            else o.put("seriesName", subtitle.isEmpty() ? title : subtitle);
            return o;
        } catch (JSONException e) { return null; }
    }

    static JSONObject progressPayload(Context c, String key) {
        JSONObject v = obj(c, K_PROGRESS).optJSONObject(key);
        return v == null ? null : progressPayload(v);
    }

    /** O servidor confirmou este ponto (se ele não mudou desde o envio). */
    static void markSynced(Context c, String key, long sentAt) {
        JSONObject all = obj(c, K_PROGRESS), v = all.optJSONObject(key);
        if (v == null || v.optLong("at") > sentAt) return;
        try { v.put("s", 1); } catch (JSONException e) { return; }
        put(c, K_PROGRESS, all);
    }

    /** O que este aparelho ainda não enviou, com a idade de cada item (o relógio da TV pode estar errado). */
    static JSONObject pending(Context c, long now) {
        JSONObject out = new JSONObject();
        JSONArray history = new JSONArray(), favorites = new JSONArray();
        try {
            for (JSONObject v : sortedByAt(obj(c, K_PROGRESS))) add(history, v, progressPayload(v), now);
            for (JSONObject v : sortedByAt(obj(c, K_FAV))) add(favorites, v, favoritePayload(v), now);
            out.put("action", "sync").put("history", history).put("favorites", favorites);
        } catch (JSONException ignored) { }
        return out;
    }

    private static void add(JSONArray out, JSONObject local, JSONObject payload, long now) throws JSONException {
        if (local.has("s") || payload == null) return;
        out.put(payload.put("age", Math.max(0, now - local.optLong("at"))));
    }

    /** Troca a cópia local pela lista única do servidor. Devolve true se algo mudou. */
    static boolean merge(Context c, JSONObject remote, long started) {
        JSONArray history = remote.optJSONArray("history"), favorites = remote.optJSONArray("favorites");
        if (history == null || favorites == null) return false;
        long skew = System.currentTimeMillis() - remote.optLong("now");
        JSONObject oldProgress = obj(c, K_PROGRESS), oldFavorites = obj(c, K_FAV);
        JSONObject progress = new JSONObject(), favs = new JSONObject(), series = obj(c, K_SERIES), last = new JSONObject();
        try {
            for (int i = 0; i < history.length(); i++) {
                JSONObject r = history.optJSONObject(i);
                if (r == null || r.optDouble("duration", 0) <= 0 || !r.optString("type").matches("movie|series")) continue;
                boolean episode = !r.optString("episodeId").isEmpty();
                String id = episode ? r.optString("episodeId") : r.optString("id"), key = r.optString("type") + ":" + id;
                JSONObject v = oldProgress.optJSONObject(key);
                if (v == null) {
                    // Título adulto visto em outro aparelho não aparece na TV da sala.
                    if (r.optBoolean("adult")) continue;
                    String name = r.optString("name"), title = name, subtitle = "";
                    if (episode) {
                        Matcher m = SHARED_EPISODE.matcher(name);
                        subtitle = r.optString("seriesName", name);
                        if (m.matches()) { title = m.group(3); subtitle += " · " + m.group(1) + (m.group(2) == null ? "" : " · " + m.group(2)); }
                    }
                    v = new JSONObject().put("type", r.optString("type")).put("id", id).put("title", title).put("subtitle", subtitle)
                            .put("image", r.optString("image")).put("ext", r.optString("ext")).put("series", episode ? r.optString("id") : "");
                }
                if (!r.optString("category_id").isEmpty()) v.put("cat", r.optString("category_id"));
                long at = r.optLong("at") + skew;
                v.put("pos", Math.round(r.optDouble("position", 0) * 1000)).put("dur", Math.round(r.optDouble("duration") * 1000)).put("at", at).put("s", 1);
                progress.put(key, v);
                if (episode && at >= last.optLong(r.optString("id"))) { last.put(r.optString("id"), at); series.put(r.optString("id"), id); }
            }
            for (int i = 0; i < favorites.length(); i++) {
                JSONObject r = favorites.optJSONObject(i);
                if (r == null) continue;
                String key = r.optString("type") + ":" + r.optString("id");
                JSONObject v = oldFavorites.optJSONObject(key);
                if (v == null) {
                    if (r.optBoolean("adult")) continue;
                    v = new JSONObject().put("type", r.optString("type")).put("id", r.optString("id")).put("name", r.optString("name"))
                            .put("image", r.optString("image")).put("ext", r.optString("ext")).put("num", "").put("cat", r.optString("category_id"));
                }
                favs.put(key, v.put("at", r.optLong("at") + skew).put("s", 1));
            }
            keepNewer(oldProgress, progress, started);
            keepNewer(oldFavorites, favs, started);
        } catch (JSONException e) { return false; }
        trim(progress, MAX_PROGRESS);
        String before = mark(obj(c, K_PROGRESS), obj(c, K_FAV));
        p(c).edit().putString(K_PROGRESS, progress.toString()).putString(K_FAV, favs.toString()).putString(K_SERIES, series.toString()).apply();
        return !before.equals(mark(progress, favs));
    }

    /** Só o que foi salvo durante a consulta ainda não está na resposta. */
    private static void keepNewer(JSONObject local, JSONObject merged, long started) throws JSONException {
        Iterator<String> it = local.keys();
        while (it.hasNext()) {
            String key = it.next();
            JSONObject v = local.optJSONObject(key);
            if (v != null && !v.has("s") && v.optLong("at") >= started) merged.put(key, v);
        }
    }

    private static String mark(JSONObject progress, JSONObject favorites) {
        StringBuilder out = new StringBuilder();
        for (JSONObject v : sortedByAt(progress)) out.append(v.optString("type")).append(v.optString("id")).append(':').append(v.optLong("pos") / 1000).append(' ');
        out.append('|');
        for (JSONObject v : sortedByAt(favorites)) out.append(v.optString("type")).append(v.optString("id")).append(' ');
        return out.toString();
    }

    // ---------- Conteúdo adulto (desbloqueio só enquanto o app está aberto) ----------

    private static volatile boolean adultUnlocked = false;
    public static boolean adultUnlocked() { return adultUnlocked; }
    public static void setAdultUnlocked(boolean b) { adultUnlocked = b; }
}
