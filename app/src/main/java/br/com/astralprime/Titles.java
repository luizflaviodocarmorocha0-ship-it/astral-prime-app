package br.com.astralprime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Nome de filme/série para mostrar na tela (título grande e subtítulo) e a série "da mesma
 * franquia" de um filme. Mesmas regras do app de TV do Media Station X (tv-app/app.js).
 */
final class Titles {
    private Titles() { }

    private static final Pattern MARK = Pattern.compile("(?i)^\\s*[\\[(]\\s*(l|leg|legendado|d|dub|dublado)\\s*[\\])]\\s*");
    private static final Pattern SUBTITLED = Pattern.compile("(?i)[\\[(]\\s*(l|leg|legendado)\\s*[\\])]|\\blegendado\\b");
    private static final Pattern DASH_YEAR = Pattern.compile("\\s+-\\s+(19|20)\\d{2}\\s*(\\((19|20)\\d{2}\\))?\\s*$");
    private static final Pattern TWICE_YEAR = Pattern.compile("\\s+((?:19|20)\\d{2})\\s*\\(\\1\\)\\s*$");
    private static final Pattern QUALITY = Pattern.compile("(?i)\\s*\\b(4k|uhd|fhd|hd)\\b\\s*$");
    private static final Pattern SPLIT = Pattern.compile("^(\\S.*?)\\s*(?::\\s|\\s[-–—]\\s)\\s*(\\S.*)$");
    private static final Pattern SEQUEL = Pattern.compile("\\s(?:parte\\s)?(?:\\d{1,2}|ii|iii|iv|v|vi|vii|viii)$");

    /** "O Jogo do Medo - 2022", "Dark 2017 (2017)" e "(L) Dark" viram só o título. */
    static String display(String name) {
        if (name == null) return "";
        String t = MARK.matcher(name).replaceFirst("");
        t = DASH_YEAR.matcher(t).replaceFirst("");
        t = TWICE_YEAR.matcher(t).replaceFirst("");
        t = QUALITY.matcher(Catalog.displayTitle(t)).replaceFirst("").trim();
        return t.isEmpty() ? name.trim() : t;
    }

    static boolean subtitled(String name) { return name != null && SUBTITLED.matcher(name).find(); }

    /** {"Demon Slayer", "Kimetsu no Yaiba"}; sem dois-pontos nem travessão, o segundo vem vazio. */
    static String[] split(String name) {
        String t = display(name);
        Matcher m = SPLIT.matcher(t);
        return m.matches() && m.group(1).length() > 1 ? new String[]{m.group(1), m.group(2)} : new String[]{t, ""};
    }

    static String stars(String rating) {
        String r = Hero.rating(rating);
        return r == null ? null : "★ " + r.replace('.', ',');
    }

    // ---------- Gêneros ----------
    private static final Map<String, String> GENRES = new HashMap<>();
    static {
        String[] pairs = {"action & adventure", "Ação e Aventura", "sci-fi & fantasy", "Ficção e Fantasia", "war & politics", "Guerra e Política",
                "action", "Ação", "adventure", "Aventura", "animation", "Animação", "comedy", "Comédia", "documentary", "Documentário",
                "family", "Família", "fantasy", "Fantasia", "history", "História", "horror", "Terror", "music", "Música", "mystery", "Mistério",
                "science fiction", "Ficção científica", "thriller", "Suspense", "war", "Guerra", "western", "Faroeste", "kids", "Infantil",
                "tv movie", "Filme de TV", "soap", "Novela"};
        for (int i = 0; i < pairs.length; i += 2) GENRES.put(pairs[i], pairs[i + 1]);
    }

    /** A origem mistura gêneros em inglês e em português; aqui saem todos em português, sem repetir. */
    static String genres(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        Set<String> seen = new LinkedHashSet<>();
        StringBuilder out = new StringBuilder();
        for (String part : raw.split("\\s*[,/]\\s*")) {
            String g = part.trim();
            String pt = GENRES.get(g.toLowerCase(Locale.ROOT));
            if (pt != null) g = pt;
            if (g.isEmpty() || !seen.add(Ui.norm(g))) continue;
            if (out.length() > 0) out.append(", ");
            out.append(g);
        }
        return out.toString();
    }

    // ---------- Mesma franquia ----------
    static final class Match {
        final Item series;
        final boolean curated;
        Match(Item series, boolean curated) { this.series = series; this.curated = curated; }
    }

    /** Obras diferentes com o mesmo nome (o filme "Avatar" não é a série "Avatar: A Lenda de Aang"). */
    private static final Set<String> HOMONYMS = new HashSet<>(Arrays.asList(
            "avatar", "sobrenatural", "carros", "pets", "rocky", "creed", "logan", "blade", "frozen", "halloween",
            "o chamado", "o protetor", "a freira", "predador", "o predador"));

    private static String base(String name) {
        String b = Ui.norm(split(name)[0]).replaceAll("[^a-z0-9]+", " ").trim();
        return SEQUEL.matcher(b).replaceFirst("");
    }

    /** Duas palavras de verdade: evita casar "A Casa" com qualquer "A Casa de…". */
    private static boolean strong(String t) {
        if (t.length() < 8) return false;
        int words = 0;
        for (String w : t.split(" ")) if (w.length() > 2) words++;
        return words >= 2;
    }

    private static boolean starts(String text, String prefix) { return text.equals(prefix) || text.startsWith(prefix + " "); }

    private static List<String> curatedPrefixes(String key, int year) {
        List<String> out = new ArrayList<>();
        for (String line : Catalog.FRANCHISES) {
            String[] parts = line.split("\\|");
            if (parts.length > 2 && year < Integer.parseInt(parts[2])) continue;
            boolean hit = false;
            List<String> prefixes = new ArrayList<>();
            for (String raw : parts[1].split(";")) {
                if (raw.startsWith("+") || HOMONYMS.contains(raw)) continue;
                prefixes.add(raw);
                hit |= starts(key, raw);
            }
            if (hit) out.addAll(prefixes);
        }
        return out;
    }

    /** Série do catálogo ligada ao filme, ou null. Percorre a lista toda: chamar fora da tela. */
    static Match franchise(String movieName, Catalog.Section series) {
        Item probe = new Item();
        probe.name = movieName;
        String key = Catalog.titleKey(movieName), base = base(movieName);
        if (key.isEmpty() || HOMONYMS.contains(base)) return null;
        List<String> curated = curatedPrefixes(key, Catalog.year(probe));
        int cut = key.indexOf(' ');
        String head = cut < 0 ? key : key.substring(0, cut);
        boolean subtitled = subtitled(movieName);
        Item best = null;
        boolean bestCurated = false;
        int score = Integer.MAX_VALUE;
        for (Item it : series.all) {
            if (it.name == null) continue;
            String t = Catalog.normalizedTitle(it);
            boolean known = false;
            for (String p : curated) if (starts(t, p)) { known = true; break; }
            if (!known && !t.startsWith(head)) continue;
            String b = base(it.name);
            if (!known && !(base.length() >= 3 && b.equals(base) || strong(base) && t.startsWith(base + " ")
                    || strong(t) && key.startsWith(t + " ") || strong(b) && key.startsWith(b + " "))) continue;
            // Prefere o mesmo título-base, o mesmo áudio, com capa e o nome mais curto.
            int v = (b.equals(base) ? 0 : 400) + (subtitled(it.name) == subtitled ? 0 : 100)
                    + (it.image == null || it.image.isEmpty() ? 50 : 0) + t.length();
            if (v < score) { score = v; best = it; bestCurated = known; }
        }
        return best == null ? null : new Match(best, bestCurated);
    }

    /**
     * Confere os gêneros. Quando o filme não tem subtítulo e a série tem o mesmo nome (ou só o
     * continua, como "A Última Noite" e "A Última Noite em…"), a coincidência é comum: aí os
     * gêneros precisam ser bem parecidos.
     */
    static boolean fits(String movieName, String movieGenre, Match match, String seriesGenre) {
        int a = Catalog.genreMask(movieGenre);
        int b = Catalog.genreMask(seriesGenre == null || seriesGenre.isEmpty() ? match.series.genre : seriesGenre);
        boolean overlap = a == 0 || b == 0 || (a & b) != 0;
        String movie = Catalog.titleKey(movieName);
        boolean loose = !match.curated && split(movieName)[1].isEmpty() && starts(Catalog.titleKey(match.series.name), movie);
        return loose ? Integer.bitCount(a & b) >= 2 || (a != 0 && a == b) : overlap;
    }
}
