package br.com.astralprime;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Nomes de filmes e séries: chave para comparar, nome limpo para a tela, ano, marcas de versão
 * (legendado, 4K, gravado no cinema) e nota. Mesmas regras do site e do app das Smart TVs
 * (public/shared/catalog.js); o catálogo tem dezenas de milhares de nomes, então o que roda em todos
 * eles evita expressão regular.
 */
final class Titles {
    private Titles() { }

    private static final Pattern ACCENTS = Pattern.compile("[\\u0300-\\u036f]+");
    private static final Pattern PART = Rx.ci("[\\[(]\\s*((?:parte?|vol(?:ume)?\\.?)\\s*\\d+)\\s*[\\])]");
    private static final Pattern BRACKETS = Pattern.compile("\\(.*?\\)|\\[.*?\\]");
    private static final Pattern MARKS = Rx.ci("\\s*[\\[({]\\s*(?:l|leg|legendad[oa]|d|dub|dublad[oa]|dual(?: audio)?|nacional|4k|uhd|fhd|hd|sd|hdr|dv|hybrid|cam|hdcam|camrip|cinema)\\s*[\\])}\\[]\\s*");
    private static final Pattern DASH_YEAR = Pattern.compile("\\s+-\\s*(?:(?:19|20)\\d{2}\\s*(?:\\((?:19|20)\\d{2}\\))?|0)\\s*$");
    private static final Pattern TWICE_YEAR = Pattern.compile("\\s+\\(?((?:19|20)\\d{2})\\)?\\s*\\(\\1\\)\\s*$");
    private static final Pattern SQUARE = Pattern.compile("\\s*\\[[^\\]]*\\]");
    private static final Pattern LAST_YEAR = Pattern.compile("\\s*\\((19|20)\\d{2}\\)\\s*$");
    private static final Pattern LAST_QUALITY = Rx.ci("\\s*\\b(4k|uhd|fhd|hd)\\b\\s*$");
    private static final Pattern INITIALS = Pattern.compile("(?:^|\\s)(?:[A-Z]_)+[A-Z]_?(?=\\s|$)");
    private static final Pattern SHORT_WORD = Rx.ci("\\b(dra?|mrs?|ms|sra?|vs)_(?=\\s)");
    private static final Pattern COLON = Pattern.compile("([^\\s_])_\\s");
    private static final Pattern POSSESSIVE = Pattern.compile("([a-z])_s\\b");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern SPLIT = Pattern.compile("^(\\S.*?)\\s*(?::\\s|\\s[-–—]\\s)\\s*(\\S.*)$");

    private static final Pattern MARKED = Rx.ci("[\\[(]|4k|uhd|legendado");
    private static final Pattern SUBTITLED = Rx.ci("[\\[(]\\s*(l|leg|legendado)\\s*[\\])]|\\blegendado\\b");
    private static final Pattern CINEMA = Rx.ci("[\\[(]\\s*(?:cam|hdcam|camrip|cinema)\\s*[\\])]");
    private static final Pattern UHD = Rx.ci("[\\[(]\\s*(?:4k|uhd)\\s*[\\])]|\\b(?:4k|uhd)\\s*$");

    /** Palavras que mudam de uma cópia para outra do mesmo título. */
    private static final Set<String> NOISE = new HashSet<>(Arrays.asList(
            "4k", "uhd", "fhd", "hd", "sd", "dublado", "legendado", "dual", "dub", "leg", "nacional"));

    /** Minúsculas e sem acento. */
    static String norm(String s) {
        if (s == null || s.isEmpty()) return "";
        String low = s.toLowerCase(Locale.ROOT);
        for (int i = 0; i < low.length(); i++)
            if (low.charAt(i) > 0x7f) return ACCENTS.matcher(Normalizer.normalize(low, Normalizer.Form.NFD)).replaceAll("");
        return low;
    }

    private static boolean plain(char c) { return c >= 'a' && c <= 'z' || c >= '0' && c <= '9'; }

    // ---------- Comparar ----------

    /** Chave do título: "Duna: Parte 2 (2024) [4K]" → "duna parte 2". */
    static String key(Item it) {
        String key = it.titleKey;
        if (key == null) it.titleKey = key = key(it.name == null ? it.id : it.name);
        return key;
    }

    static String key(String name) {
        String n = norm(name);
        if (n.endsWith(" - 0")) n = n.substring(0, n.length() - 4);
        String bare = n;
        if (n.indexOf('(') >= 0 || n.indexOf('[') >= 0) {
            n = PART.matcher(n).replaceAll(" $1 ");
            bare = BRACKETS.matcher(n).replaceAll(" ");
        }
        StringBuilder out = new StringBuilder(bare.length());
        for (int i = 0; i < bare.length(); ) {
            if (!plain(bare.charAt(i))) { i++; continue; }
            int from = i;
            while (i < bare.length() && plain(bare.charAt(i))) i++;
            String word = bare.substring(from, i);
            boolean glued = from > 0 && bare.charAt(from - 1) == '_' || i < bare.length() && bare.charAt(i) == '_';
            if (!glued && (NOISE.contains(word) || word.length() == 4 && yearIn(word) > 0)) continue;
            if (out.length() > 0) out.append(' ');
            out.append(word);
        }
        // Nome escrito em outro alfabeto ficaria vazio sem as letras latinas: nesse caso vale o nome inteiro.
        return out.length() > 0 ? out.toString() : n.trim();
    }

    /** Ano informado pela origem ou escrito no nome; 0 quando não há. */
    static int year(Item it) {
        int year = it.knownYear;
        if (year < 0) {
            year = yearIn(it.year);
            it.knownYear = year = year > 0 ? year : yearIn(it.name);
        }
        return year;
    }

    static int yearIn(String s) {
        if (s == null) return 0;
        for (int i = 0; i + 4 <= s.length(); i++) {
            char a = s.charAt(i), b = s.charAt(i + 1);
            if (!(a == '1' && b == '9' || a == '2' && b == '0') || !digit(s, i + 2) || !digit(s, i + 3)) continue;
            if (!wordAt(s, i - 1) && !wordAt(s, i + 4)) return Integer.parseInt(s.substring(i, i + 4));
        }
        return 0;
    }

    private static boolean digit(String s, int i) { return s.charAt(i) >= '0' && s.charAt(i) <= '9'; }

    private static boolean wordAt(String s, int i) {
        return i >= 0 && i < s.length() && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_');
    }

    /** Palavras da busca e dos nomes, com um espaço antes de cada uma: " duna parte 2". */
    static String words(String text) {
        String n = norm(text);
        StringBuilder out = new StringBuilder(n.length() + 1);
        boolean gap = true;
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (!plain(c) && c != '+') { gap = true; continue; }
            if (gap) out.append(' ');
            out.append(c);
            gap = false;
        }
        return out.toString();
    }

    // ---------- Versões ----------

    static boolean isSubtitled(String name) { return name != null && SUBTITLED.matcher(name).find(); }
    static boolean isCinema(String name) { return name != null && CINEMA.matcher(name).find(); }
    static boolean isUhd(String name) { return name != null && UHD.matcher(name).find(); }

    /** Quanto pior a cópia, maior o número: sem capa, gravada no cinema, legendada, 4K. */
    static int demerit(Item it) {
        int flaws = it.image == null || it.image.isEmpty() ? 4 : 0;
        if (it.name == null || !MARKED.matcher(it.name).find()) return flaws;
        return flaws + (isCinema(it.name) ? 8 : 0) + (isSubtitled(it.name) ? 2 : 0) + (isUhd(it.name) ? 1 : 0);
    }

    // ---------- Mostrar ----------

    /** O Kayros troca a pontuação por "_": "Star Wars_ Andor", "Austin _ Ally", "S_H_I_E_L_D_", "It_s a Sin". */
    private static String punctuated(String name) {
        Matcher initials = INITIALS.matcher(name);
        StringBuffer out = new StringBuffer();
        while (initials.find()) initials.appendReplacement(out, initials.group().replace('_', '.'));
        String dotted = SHORT_WORD.matcher(initials.appendTail(out)).replaceAll("$1.");
        dotted = COLON.matcher(dotted.replace(" _ ", " & ")).replaceAll("$1: ");
        return POSSESSIVE.matcher(dotted).replaceAll("$1's");
    }

    /** "Filme - 2022", "Filme - 0", "Série 2026 (2026)" e "Título (L) [4K]" viram só o título. */
    static String display(String name) {
        if (name == null) return "";
        if (name.indexOf('_') >= 0) name = punctuated(name);
        String bare = MARKS.matcher(PART.matcher(name).replaceAll(" $1 ")).replaceAll(" ");
        bare = TWICE_YEAR.matcher(DASH_YEAR.matcher(bare).replaceFirst("")).replaceFirst("");
        bare = plainName(SPACES.matcher(bare).replaceAll(" ").trim());
        return bare.isEmpty() ? LAST_YEAR.matcher(name).replaceFirst("").trim() : bare;
    }

    private static String plainName(String name) {
        String t = LAST_YEAR.matcher(SQUARE.matcher(name).replaceAll("")).replaceFirst("");
        return LAST_QUALITY.matcher(t).replaceFirst("").trim();
    }

    /** {"Demon Slayer", "Kimetsu no Yaiba"}; sem dois-pontos nem travessão, o segundo vem vazio. */
    static String[] split(String name) {
        String t = display(name);
        Matcher m = SPLIT.matcher(t);
        return m.matches() && m.group(1).length() > 1 ? new String[]{m.group(1), m.group(2)} : new String[]{t, ""};
    }

    /** Nota da origem como número de 0 a 10. */
    static double score(String rating) {
        if (rating == null) return 0;
        try { return Math.max(0, Math.min(10, Double.parseDouble(rating.trim().replace(',', '.')))); }
        catch (NumberFormatException error) { return 0; }
    }

    /** "★ 8,1", ou null sem nota. */
    static String stars(String rating) {
        double score = score(rating);
        return score > 0 ? "★ " + String.format(Locale.ROOT, "%.1f", score).replace('.', ',') : null;
    }
}
