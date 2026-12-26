package br.com.astralprime;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Gêneros de filmes e séries, guardados como bits: a mesma lista do site (public/shared/catalog.js). */
final class Genres {
    private Genres() { }

    private static final String[][] LIST = {
            {"Ação", "\\bacao\\b|\\baction\\b"},
            {"Animação", "\\banimacao\\b|\\banimacoes\\b|\\banimation\\b"},
            {"Aventura", "aventura|adventure"},
            {"Biografia", "biografi|biopic|biograph"},
            {"Comédia", "comedia|comedy"},
            {"Crime e policial", "crime|policial|policiais"},
            {"Documentário", "document"},
            {"Drama", "\\bdramas?\\b"},
            {"Erótico", "eroti"},
            {"Esporte", "esport[es]|\\bsports?\\b"},
            {"Família", "familia|family"},
            {"Fantasia", "fantasia|fantasy"},
            {"Faroeste", "faroeste|western"},
            {"Ficção científica", "\\bficcao\\b|sci[- ]?fi|science fiction"},
            {"Guerra", "guerra|\\bwar\\b"},
            {"Histórico", "histori[ca]|\\bhistory\\b|historical"},
            {"Musical", "musica[il]|\\bmusic\\b"},
            {"Mistério", "misterio|mystery"},
            {"Romance", "romance|romantic"},
            {"Suspense", "suspense|thr?iller"},
            {"Terror", "terror|horror"},
    };
    static final int COUNT = LIST.length;
    private static final int EROTIC = 8;
    private static final Pattern[] PATTERNS = new Pattern[COUNT];
    static { for (int i = 0; i < COUNT; i++) PATTERNS[i] = Pattern.compile(LIST[i][1]); }

    // Milhares de títulos repetem os mesmos textos de gênero: cada texto é lido uma vez.
    private static final Map<String, Integer> masks = new ConcurrentHashMap<>();

    static String label(int genre) { return LIST[genre][0]; }

    static int mask(String text) {
        if (text == null || text.isEmpty()) return 0;
        Integer known = masks.get(text);
        if (known != null) return known;
        String n = Titles.norm(text);
        int mask = 0;
        for (int i = 0; i < COUNT; i++) if (PATTERNS[i].matcher(n).find()) mask |= 1 << i;
        masks.put(text, mask);
        return mask;
    }

    static boolean erotic(int mask) { return (mask & 1 << EROTIC) != 0; }
    static boolean isErotic(int genre) { return genre == EROTIC; }

    private static final Map<String, String> PORTUGUESE = new HashMap<>();
    static {
        String[] pairs = {"action & adventure", "Ação e Aventura", "sci-fi & fantasy", "Ficção e Fantasia", "war & politics", "Guerra e Política",
                "action", "Ação", "adventure", "Aventura", "animation", "Animação", "comedy", "Comédia", "documentary", "Documentário",
                "family", "Família", "fantasy", "Fantasia", "history", "História", "horror", "Terror", "music", "Música", "mystery", "Mistério",
                "science fiction", "Ficção científica", "thriller", "Suspense", "war", "Guerra", "western", "Faroeste", "kids", "Infantil",
                "tv movie", "Filme de TV", "soap", "Novela"};
        for (int i = 0; i < pairs.length; i += 2) PORTUGUESE.put(pairs[i], pairs[i + 1]);
    }

    /** A origem mistura gêneros em inglês e em português; aqui saem os três primeiros, em português e sem repetir. */
    static String portuguese(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        Set<String> seen = new HashSet<>();
        StringBuilder out = new StringBuilder();
        for (String part : raw.split("\\s*[,/]\\s*")) {
            String genre = part.trim(), known = PORTUGUESE.get(genre.toLowerCase(Locale.ROOT));
            if (known != null) genre = known;
            if (genre.isEmpty() || seen.size() == 3 || !seen.add(Titles.norm(genre))) continue;
            if (out.length() > 0) out.append(", ");
            out.append(genre);
        }
        return out.toString();
    }
}
