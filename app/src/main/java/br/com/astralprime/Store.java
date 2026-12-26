package br.com.astralprime;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * O que a pessoa guarda na conta: Minha lista (títulos e canais), onde parou e o último episódio de cada série.
 * É a cópia deste aparelho, sem senha; LibrarySync a mantém igual em todos. "s" marca o que o servidor já tem.
 */
final class Store {
    private Store() { }

    private static final String FAVORITES = "favorites", PROGRESS = "progress", LAST_EPISODES = "series_last";
    private static final int MAX_PROGRESS = 100;

    /** Listas já lidas do aparelho: as telas consultam a cada passo do foco. */
    private static final Map<String, JSONObject> loaded = new HashMap<>();

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("astral_prime_library_" + (Api.user() == null ? "signed_out" : Api.user()), Context.MODE_PRIVATE);
    }

    private static JSONObject read(Context c, String list) {
        String place = Api.user() + "|" + list;
        JSONObject all = loaded.get(place);
        if (all != null) return all;
        try { all = new JSONObject(prefs(c).getString(list, "{}")); } catch (JSONException e) { all = new JSONObject(); }
        loaded.put(place, all);
        return all;
    }

    private static void write(Context c, String list, JSONObject all) {
        loaded.put(Api.user() + "|" + list, all);
        prefs(c).edit().putString(list, all.toString()).apply();
    }

    private static List<JSONObject> newestFirst(JSONObject all) {
        List<JSONObject> rows = new ArrayList<>();
        for (Iterator<String> it = all.keys(); it.hasNext(); ) { JSONObject v = all.optJSONObject(it.next()); if (v != null) rows.add(v); }
        Collections.sort(rows, (a, b) -> Long.compare(b.optLong("at"), a.optLong("at")));
        return rows;
    }

    private static String text(String s) { return s == null ? "" : s; }
    private static String orNull(String s) { return s == null || s.isEmpty() ? null : s; }

    // ---------- Minha lista ----------

    static synchronized boolean isFavorite(Context c, String type, String id) { return read(c, FAVORITES).has(type + ":" + id); }

    /** Títulos ou canais guardados, do mais recente ao mais antigo. */
    static synchronized List<Item> favorites(Context c, boolean channels) {
        List<Item> out = new ArrayList<>();
        for (JSONObject v : newestFirst(read(c, FAVORITES))) {
            if ("live".equals(v.optString("type")) != channels) continue;
            Item it = new Item();
            it.type = v.optString("type"); it.id = v.optString("id"); it.name = v.optString("name");
            it.image = orNull(v.optString("image")); it.ext = orNull(v.optString("ext")); it.categoryId = v.optString("cat");
            out.add(it);
        }
        return out;
    }

    static void toggleFavorite(Context c, Item it) {
        if (isFavorite(c, it.type, it.id)) removeFavorite(c, it.key()); else addFavorite(c, it);
    }

    private static long lastAdded;

    static synchronized void addFavorite(Context c, Item it) {
        JSONObject all = read(c, FAVORITES), v = new JSONObject();
        long now = lastAdded = Math.max(System.currentTimeMillis(), lastAdded + 1); // a hora também guarda a ordem
        try {
            v.put("type", it.type).put("id", it.id).put("name", text(it.name)).put("image", text(it.image)).put("ext", text(it.ext))
                    .put("cat", text(it.categoryId)).put("at", now);
            all.put(it.key(), v);
        } catch (JSONException e) { return; }
        write(c, FAVORITES, all);
        LibrarySync.saveFavorite(c, it.key(), payload(v), now);
    }

    static synchronized void removeFavorite(Context c, String key) {
        JSONObject all = read(c, FAVORITES), v = all.optJSONObject(key);
        if (v == null) return;
        all.remove(key);
        write(c, FAVORITES, all);
        LibrarySync.removeFavorite(payload(v));
    }

    // ---------- Onde parou ----------

    static final class Progress {
        final String type, id, title, image, ext, seriesId, categoryId;
        /** Nome da série e "T1 E2"; null nos filmes. */
        final String series, episode;
        final long pos, dur;

        private Progress(JSONObject v) {
            type = v.optString("type"); id = v.optString("id"); title = v.optString("title");
            image = orNull(v.optString("image")); ext = orNull(v.optString("ext"));
            seriesId = orNull(v.optString("series")); categoryId = v.optString("cat");
            pos = v.optLong("pos"); dur = v.optLong("dur");
            String place = v.optString("subtitle");
            Matcher m = LOCAL_EPISODE.matcher(place);
            boolean known = seriesId != null && m.matches();
            series = seriesId == null ? null : known ? m.group(1) : place.isEmpty() ? title : place;
            episode = seriesId == null ? null : known ? m.group(2) + (m.group(3) == null ? "" : " " + m.group(3)) : "";
        }

        float fraction() { return dur > 0 ? Math.max(0f, Math.min(1f, pos / (float) dur)) : 0f; }
        /** Os créditos contam como visto; a regra é a mesma no site e na TV. */
        boolean finished() { return dur > 0 && (dur - pos < 60000 || pos >= dur * .95f); }
        /** Começado de verdade e ainda não terminado. */
        boolean unfinished() { return pos >= 30000 && !finished(); }

        /** "T1 E2 · Batatinha frita 1, 2, 3", ou null nos filmes. */
        private String place() {
            if (seriesId == null) return null;
            if (episode.isEmpty()) return title;
            return title.isEmpty() || title.equals(series) ? episode : episode + " · " + title;
        }

        /** "Round 6 · T1 E2 · Batatinha frita 1, 2, 3", ou o nome do filme. */
        String label() { return seriesId == null ? Titles.display(title) : Titles.display(series) + " · " + place(); }

        /** Cartão de Continuar assistindo. */
        Item item() {
            Item it = new Item();
            it.type = type; it.id = id; it.name = seriesId == null ? title : series; it.subtitle = place();
            it.image = image; it.ext = ext; it.seriesId = seriesId; it.categoryId = categoryId;
            it.resumeMs = pos; it.progress = fraction();
            return it;
        }
    }

    static synchronized void saveProgress(Context c, PlayQueue.Entry e, long pos, long dur, boolean force) {
        if (e == null || "live".equals(e.type) || dur <= 0 || pos < 0) return;
        String key = e.type + ":" + e.id;
        JSONObject all = read(c, PROGRESS);
        try {
            all.put(key, new JSONObject().put("type", e.type).put("id", e.id).put("title", text(e.title))
                    .put("subtitle", e.seriesId == null ? "" : e.seriesName + " · " + e.episode)
                    .put("image", text(e.image)).put("ext", text(e.ext)).put("series", text(e.seriesId)).put("cat", text(e.categoryId))
                    .put("pos", pos).put("dur", dur).put("at", System.currentTimeMillis()));
            if (e.seriesId != null) write(c, LAST_EPISODES, read(c, LAST_EPISODES).put(e.seriesId, e.id));
        } catch (JSONException error) { return; }
        trim(all);
        write(c, PROGRESS, all);
        LibrarySync.saveProgress(c, key, force);
    }

    static synchronized Progress progress(Context c, String type, String id) {
        JSONObject v = read(c, PROGRESS).optJSONObject(type + ":" + id);
        return v == null ? null : new Progress(v);
    }

    /** Onde retomar um filme ou episódio; 0 = do começo. */
    static long savedPoint(Context c, String type, String id) {
        Progress saved = progress(c, type, id);
        return saved != null && saved.unfinished() ? saved.pos : 0;
    }

    /** Assistir continua de onde parou: cartão de Continuar assistindo, filme pela metade ou série já começada. */
    static boolean resumes(Context c, Item it) {
        if (it.resumeMs > 0) return true;
        if ("series".equals(it.type)) return lastEpisode(c, it.id) != null;
        return savedPoint(c, it.type, it.id) > 0;
    }

    /** Último episódio assistido da série, ou null. */
    static synchronized String lastEpisode(Context c, String seriesId) { return orNull(read(c, LAST_EPISODES).optString(seriesId)); }

    /** Continuar assistindo: do mais recente ao mais antigo, uma vez por filme ou série. */
    static List<Item> resumable(Context c) {
        List<Item> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Progress saved : history(c))
            if (saved.unfinished() && out.size() < 20 && seen.add(saved.type + ":" + (saved.seriesId == null ? saved.id : saved.seriesId))) out.add(saved.item());
        return out;
    }

    /** Tudo que foi assistido na conta, do mais recente ao mais antigo. */
    static synchronized List<Progress> history(Context c) {
        List<Progress> out = new ArrayList<>();
        for (JSONObject v : newestFirst(read(c, PROGRESS))) out.add(new Progress(v));
        return out;
    }

    static synchronized void clearHistory(Context c) {
        write(c, PROGRESS, new JSONObject());
        write(c, LAST_EPISODES, new JSONObject());
        LibrarySync.clearHistory();
    }

    private static void trim(JSONObject all) {
        if (all.length() <= MAX_PROGRESS) return;
        List<JSONObject> rows = newestFirst(all);
        for (JSONObject v : rows.subList(MAX_PROGRESS, rows.size())) all.remove(v.optString("type") + ":" + v.optString("id"));
    }

    // ---------- Sincronização entre aparelhos (chamada por LibrarySync) ----------

    // Episódio neste app: título + "Série · T1 · E2". No servidor: "T1 E2 · título" e o nome da série à parte.
    private static final Pattern LOCAL_EPISODE = Pattern.compile("^(.*) · (T\\d+|Especial)(?: · (E\\S+))?$");
    private static final Pattern SHARED_EPISODE = Pattern.compile("^(T\\d+|Especial)(?: (E\\S+))? · (.+)$");

    private static JSONObject payload(JSONObject v) {
        try {
            return new JSONObject().put("type", v.optString("type")).put("id", v.optString("id")).put("name", v.optString("name"))
                    .put("image", v.optString("image")).put("ext", v.optString("ext")).put("category_id", v.optString("cat"));
        } catch (JSONException e) { return null; }
    }

    private static JSONObject progressPayload(JSONObject v) {
        JSONObject out = payload(v);
        if (out == null) return null;
        try {
            String title = v.optString("title"), series = v.optString("series"), subtitle = v.optString("subtitle");
            out.put("name", title).put("position", v.optLong("pos") / 1000).put("duration", v.optLong("dur") / 1000);
            if (series.isEmpty()) return out;
            Matcher m = LOCAL_EPISODE.matcher(subtitle);
            out.put("id", series).put("episodeId", v.optString("id"));
            if (m.matches()) return out.put("seriesName", m.group(1)).put("name", m.group(2) + (m.group(3) == null ? "" : " " + m.group(3)) + " · " + title);
            return out.put("seriesName", subtitle.isEmpty() ? title : subtitle);
        } catch (JSONException e) { return null; }
    }

    static synchronized JSONObject progressPayload(Context c, String key) {
        JSONObject v = read(c, PROGRESS).optJSONObject(key);
        return v == null ? null : progressPayload(v);
    }

    static void progressSynced(Context c, String key, long sentAt) { synced(c, PROGRESS, key, sentAt); }
    static void favoriteSynced(Context c, String key, long sentAt) { synced(c, FAVORITES, key, sentAt); }

    /**
     * O servidor confirmou o que foi enviado, se não mudou desde então. Sem essa marca, um favorito tirado em
     * outro aparelho seria mandado de novo por este e voltaria para a lista.
     */
    private static synchronized void synced(Context c, String list, String key, long sentAt) {
        JSONObject all = read(c, list), v = all.optJSONObject(key);
        if (v == null || v.optLong("at") > sentAt) return;
        try { v.put("s", 1); } catch (JSONException e) { return; }
        write(c, list, all);
    }

    /** O que este aparelho ainda não enviou, com a idade de cada item (o relógio da TV pode estar errado). */
    static synchronized JSONObject pending(Context c, long now) {
        JSONObject out = new JSONObject();
        JSONArray history = new JSONArray(), favorites = new JSONArray();
        try {
            for (JSONObject v : newestFirst(read(c, PROGRESS))) add(history, v, progressPayload(v), now);
            for (JSONObject v : newestFirst(read(c, FAVORITES))) add(favorites, v, payload(v), now);
            out.put("action", "sync").put("history", history).put("favorites", favorites);
        } catch (JSONException ignored) { /* vai na próxima */ }
        return out;
    }

    private static void add(JSONArray out, JSONObject local, JSONObject payload, long now) throws JSONException {
        if (local.has("s") || payload == null) return;
        out.put(payload.put("age", Math.max(0, now - local.optLong("at"))));
    }

    /** Troca a cópia local pela lista única do servidor. Devolve true se algo mudou. */
    static synchronized boolean merge(Context c, JSONObject remote, long started) {
        JSONArray history = remote.optJSONArray("history"), favorites = remote.optJSONArray("favorites");
        if (history == null || favorites == null) return false;
        JSONObject oldProgress = read(c, PROGRESS), oldFavorites = read(c, FAVORITES);
        String before = mark(oldProgress, oldFavorites);
        long skew = System.currentTimeMillis() - remote.optLong("now");
        JSONObject progress = new JSONObject(), saved = new JSONObject(), episodes = read(c, LAST_EPISODES), newest = new JSONObject();
        try {
            for (int i = 0; i < history.length(); i++) {
                JSONObject r = history.optJSONObject(i);
                if (r == null || r.optDouble("duration", 0) <= 0 || !r.optString("type").matches("movie|series")) continue;
                boolean episode = !r.optString("episodeId").isEmpty();
                String title = r.optString("id"), id = episode ? r.optString("episodeId") : title, key = r.optString("type") + ":" + id;
                JSONObject v = oldProgress.optJSONObject(key);
                if (v == null) {
                    // Título adulto visto em outro aparelho não aparece na TV da sala.
                    if (r.optBoolean("adult")) continue;
                    v = arrived(r, id, episode);
                }
                if (!r.optString("category_id").isEmpty()) v.put("cat", r.optString("category_id"));
                long at = r.optLong("at") + skew;
                progress.put(key, v.put("pos", Math.round(r.optDouble("position", 0) * 1000)).put("dur", Math.round(r.optDouble("duration") * 1000)).put("at", at).put("s", 1));
                if (episode && at >= newest.optLong(title)) { newest.put(title, at); episodes.put(title, id); }
            }
            for (int i = 0; i < favorites.length(); i++) {
                JSONObject r = favorites.optJSONObject(i);
                if (r == null) continue;
                String key = r.optString("type") + ":" + r.optString("id");
                JSONObject v = oldFavorites.optJSONObject(key);
                if (v == null) {
                    if (r.optBoolean("adult")) continue;
                    v = new JSONObject().put("type", r.optString("type")).put("id", r.optString("id")).put("name", r.optString("name"))
                            .put("image", r.optString("image")).put("ext", r.optString("ext")).put("cat", r.optString("category_id"));
                }
                saved.put(key, v.put("at", r.optLong("at") + skew).put("s", 1));
            }
            keepNewer(oldProgress, progress, started);
            keepNewer(oldFavorites, saved, started);
        } catch (JSONException e) {
            loaded.clear(); // volta ao que está gravado
            return false;
        }
        trim(progress);
        write(c, PROGRESS, progress);
        write(c, FAVORITES, saved);
        write(c, LAST_EPISODES, episodes);
        return !before.equals(mark(progress, saved));
    }

    /** Ponto que veio de outro aparelho, no formato deste app. */
    private static JSONObject arrived(JSONObject r, String id, boolean episode) throws JSONException {
        String title = r.optString("name"), subtitle = "";
        if (episode) {
            Matcher m = SHARED_EPISODE.matcher(title);
            subtitle = r.optString("seriesName", title);
            if (m.matches()) { title = m.group(3); subtitle += " · " + m.group(1) + (m.group(2) == null ? "" : " · " + m.group(2)); }
        }
        return new JSONObject().put("type", r.optString("type")).put("id", id).put("title", title).put("subtitle", subtitle)
                .put("image", r.optString("image")).put("ext", r.optString("ext")).put("series", episode ? r.optString("id") : "");
    }

    /** Só o que foi salvo durante a consulta ainda não está na resposta. */
    private static void keepNewer(JSONObject local, JSONObject merged, long started) throws JSONException {
        for (Iterator<String> it = local.keys(); it.hasNext(); ) {
            String key = it.next();
            JSONObject v = local.optJSONObject(key);
            if (v != null && !v.has("s") && v.optLong("at") >= started) merged.put(key, v);
        }
    }

    private static String mark(JSONObject progress, JSONObject favorites) {
        StringBuilder out = new StringBuilder();
        for (JSONObject v : newestFirst(progress)) out.append(v.optString("type")).append(v.optString("id")).append(':').append(v.optLong("pos") / 1000).append(' ');
        out.append('|');
        for (JSONObject v : newestFirst(favorites)) out.append(v.optString("type")).append(v.optString("id")).append(' ');
        return out.toString();
    }

    // ---------- Conteúdo adulto (desbloqueio só enquanto o app está aberto) ----------

    private static volatile boolean adultUnlocked;
    static boolean adultUnlocked() { return adultUnlocked; }
    static void setAdultUnlocked(boolean unlocked) { adultUnlocked = unlocked; }
}
