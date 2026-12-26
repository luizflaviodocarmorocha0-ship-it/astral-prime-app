package br.com.astralprime;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;

/** Uma temporada com os episódios em ordem. Na coletânea, os filmes fazem o papel dos episódios. */
final class Season {

    static final class Episode {
        final String id, ext, number, title, plot, image, duration;
        final Item film; // só na coletânea

        /** "Dark 2017 - S01E03 - Passado e presente" → "Passado e presente". */
        private static final Pattern PREFIX = Rx.ci("^.*?\\bS\\d+\\s*E\\d+\\s*[-–:]?\\s*");

        private Episode(JSONObject data, int position) {
            JSONObject info = data.optJSONObject("info");
            film = null;
            id = TitleInfo.pick(data, "id");
            String format = TitleInfo.pick(data, "container_extension"), order = TitleInfo.pick(data, "episode_num");
            ext = format.isEmpty() ? "mp4" : format;
            number = order.isEmpty() ? String.valueOf(position) : order;
            String name = PREFIX.matcher(TitleInfo.pick(data, "title")).replaceFirst("").trim();
            title = name.isEmpty() ? "Episódio " + number : name;
            plot = either(info, data, "plot", "overview", "description", "synopsis");
            image = either(info, data, "movie_image", "cover_big", "still_path", "thumbnail", "cover");
            String time = TitleInfo.duration(info);
            duration = time == null ? TitleInfo.duration(data) : time;
        }

        private Episode(Item film, int position) {
            this.film = film;
            id = film.id;
            ext = film.ext;
            number = String.valueOf(position);
            title = Titles.display(film.name);
            plot = film.plot == null ? "" : film.plot;
            image = film.image == null ? "" : film.image;
            duration = null;
        }

        private static String either(JSONObject info, JSONObject data, String... keys) {
            String own = TitleInfo.pick(info, keys);
            return own.isEmpty() ? TitleInfo.pick(data, keys) : own;
        }
    }

    final String key; // "1", "2"… ou "0" para os especiais
    final List<Episode> episodes = new ArrayList<>();

    private Season(String key) { this.key = key; }

    static String label(String key) { return "0".equals(key) ? "Especiais" : "Temporada " + key; }
    String label() { return label(key); }

    /** "T1 · E2" */
    String code(Episode e) { return ("0".equals(key) ? "Especial" : "T" + key) + " · E" + e.number; }

    // ---------- Montagem ----------

    private static int number(String text) { try { return Integer.parseInt(text); } catch (NumberFormatException e) { return Integer.MAX_VALUE; } }

    /** Temporadas que têm episódios, em ordem. */
    static List<Season> read(JSONObject data) {
        List<Season> out = new ArrayList<>();
        JSONObject all = data.optJSONObject("episodes");
        if (all != null) for (Iterator<String> keys = all.keys(); keys.hasNext(); ) {
            Season season = new Season(keys.next());
            JSONArray list = all.optJSONArray(season.key);
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject e = list.optJSONObject(i);
                if (!TitleInfo.pick(e, "id").isEmpty()) season.episodes.add(new Episode(e, i + 1));
            }
            Collections.sort(season.episodes, (a, b) -> Integer.compare(number(a.number), number(b.number)));
            if (!season.episodes.isEmpty()) out.add(season);
        }
        Collections.sort(out, (a, b) -> Integer.compare(number(a.key), number(b.key)));
        return out;
    }

    static List<Season> ofFilms(List<Item> films) {
        Season only = new Season("1");
        for (Item film : films) only.episodes.add(new Episode(film, only.episodes.size() + 1));
        return Collections.singletonList(only);
    }

    // ---------- Posições: {temporada, episódio} ----------

    static Episode at(List<Season> all, int[] place) { return all.get(place[0]).episodes.get(place[1]); }

    static int[] find(List<Season> all, String episodeId) {
        if (episodeId != null) for (int s = 0; s < all.size(); s++)
            for (int e = 0; e < all.get(s).episodes.size(); e++) if (episodeId.equals(all.get(s).episodes.get(e).id)) return new int[]{s, e};
        return null;
    }

    /** O começo da série: os especiais só quando não há outra temporada. */
    static int[] first(List<Season> all) { return new int[]{all.size() > 1 && "0".equals(all.get(0).key) ? 1 : 0, 0}; }

    /** O episódio seguinte, mesmo que na outra temporada, ou null. */
    static int[] after(List<Season> all, int[] place) {
        if (place[1] + 1 < all.get(place[0]).episodes.size()) return new int[]{place[0], place[1] + 1};
        return place[0] + 1 < all.size() ? new int[]{place[0] + 1, 0} : null;
    }

    /** "3 temporadas", sem contar os especiais; vazio quando só há especiais. */
    static String count(List<Season> all) {
        int count = 0;
        for (Season season : all) if (!"0".equals(season.key)) count++;
        return count == 0 ? "" : count + (count == 1 ? " temporada" : " temporadas");
    }
}
