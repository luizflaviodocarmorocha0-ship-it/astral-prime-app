package br.com.astralprime;

import android.text.TextUtils;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Leitura da ficha de um título (/api/info) e a memória das que já foram consultadas. */
final class TitleInfo {
    private TitleInfo() { }

    private static final LruCache<String, JSONObject> cache = new LruCache<>(60);

    private static String key(Item title) { return Api.user() + ":" + title.key(); }

    /** Ficha já consultada nesta sessão, ou null. */
    static JSONObject cached(Item title) { return cache.get(key(title)); }

    /** Consulta a rede quando ainda não há ficha: nunca na linha da tela. */
    static JSONObject load(Item title) throws Api.ApiException {
        String key = key(title);
        JSONObject data = cache.get(key);
        if (data != null) return data;
        data = Api.info(title.type, title.id);
        if (data.optJSONObject("info") != null) cache.put(key, data);
        return data;
    }

    /** Primeiro campo preenchido entre `keys`, ou vazio. */
    static String pick(JSONObject data, String... keys) {
        if (data != null) for (String key : keys) {
            String value = data.optString(key, "").trim();
            if (!value.isEmpty() && !"null".equals(value)) return value;
        }
        return "";
    }

    /** "2007  ·  ★ 8,1  ·  2h07  ·  Ação, Ficção"; sem a ficha, vale o que a lista já trouxe. */
    static String line(Item title, JSONObject info) {
        List<String> parts = new ArrayList<>();
        if (title.subtitle != null) parts.add(title.subtitle);
        String date = pick(info, "releasedate", "releaseDate", "year");
        if (date.length() >= 4) parts.add(date.substring(0, 4));
        else if (Titles.year(title) > 0) parts.add(String.valueOf(Titles.year(title)));
        String stars = Titles.stars(pick(info, "rating"));
        if (stars == null) stars = Titles.stars(title.rating);
        if (stars != null) parts.add(stars);
        String time = "series".equals(title.type) ? null : duration(info);
        if (time != null) parts.add(time);
        String genre = pick(info, "genre", "genres");
        genre = Genres.portuguese(genre.isEmpty() ? title.genre : genre);
        if (!genre.isEmpty()) parts.add(genre);
        return TextUtils.join("  ·  ", parts);
    }

    /** "Fulana, Beltrano…": até cinco nomes do elenco. */
    static String cast(JSONObject info) {
        List<String> names = new ArrayList<>();
        JSONArray people = info == null ? null : info.optJSONArray("people");
        if (people != null) for (int i = 0; i < people.length() && names.size() < 5; i++) add(names, pick(people.optJSONObject(i), "name"));
        else for (String name : pick(info, "cast", "actors").split(",")) if (names.size() < 5) add(names, name.trim());
        return TextUtils.join(", ", names);
    }

    private static void add(List<String> names, String name) { if (!name.isEmpty()) names.add(name); }

    /** Imagem horizontal da ficha, ou null. */
    static String backdrop(JSONObject info) {
        JSONArray all = info == null ? null : info.optJSONArray("backdrop_path");
        String url = all == null ? pick(info, "backdrop_path") : all.isNull(0) ? "" : all.optString(0, "");
        return url.isEmpty() || url.startsWith("[") ? null : url;
    }

    private static final Pattern CLOCK = Pattern.compile("(?:\\d{1,3}:)?[0-5]?\\d:[0-5]\\d");
    private static final Pattern NO_TIME = Rx.ci("[0:\\s]+(?:min|m|s)?");

    /** "2h07" ou "45 min"; null quando a origem não informa. */
    static String duration(JSONObject info) {
        long seconds = info == null ? 0 : info.optLong("duration_secs", 0);
        String text = pick(info, "duration", "runtime");
        if (seconds <= 0 && CLOCK.matcher(text).matches()) {
            seconds = 0;
            for (String part : text.split(":")) seconds = seconds * 60 + Integer.parseInt(part);
        }
        if (seconds > 0) return clock(seconds);
        return text.isEmpty() || NO_TIME.matcher(text).matches() ? null : text;
    }

    static String clock(long seconds) {
        if (seconds < 60) return "<1 min";
        long hours = seconds / 3600, minutes = seconds % 3600 / 60;
        return hours > 0 ? hours + "h" + String.format(Locale.ROOT, "%02d", minutes) : minutes + " min";
    }
}
