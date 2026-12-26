package br.com.astralprime;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Nomes das categorias do painel, que chegam em maiúsculas, sem acento e com erros ("THILLER", "DISNEY +
 * PLUS"), arrumados para a tela. Mesmas regras do site e do app das Smart TVs (public/shared/catalog.js).
 */
final class CategoryNames {
    private CategoryNames() { }

    private static final Map<String, String> SPELL = new HashMap<>();
    static {
        String[] pairs = {"acao", "Ação", "animacao", "Animação", "animacoes", "Animações", "cientifica", "Científica", "classico", "Clássico",
                "classicos", "Clássicos", "colecao", "Coleção", "colecoes", "Coleções", "coletanea", "Coletânea", "coletaneas", "Coletâneas",
                "comedia", "Comédia", "comedias", "Comédias", "documentario", "Documentário", "documentarios", "Documentários",
                "familia", "Família", "ficcao", "Ficção", "historia", "História", "historias", "Histórias", "lancamento", "Lançamento",
                "lancamentos", "Lançamentos", "livros", "Livros", "misterio", "Mistério", "musica", "Música", "musicas", "Músicas",
                "serie", "Série", "series", "Séries", "shorts", "Shorts", "thiller", "Thriller", "directv", "DirecTV", "noticias", "Notícias",
                "radio", "Rádio", "radios", "Rádios", "religosos", "Religiosos", "infantl", "Infantil", "flmes", "Filmes", "leagues", "League", "janero", "Janeiro",
                "caze", "Cazé", "dazn", "DAZN", "espn", "ESPN", "goat", "GOAT", "ppv", "PPV", "sportv", "SporTV", "sportynet", "SportyNet", "tnt", "TNT"};
        for (int i = 0; i < pairs.length; i += 2) SPELL.put(pairs[i], pairs[i + 1]);
    }
    private static final Pattern PREFIX = Pattern.compile("^[^|:]*[|:]\\s*"), MARK = Pattern.compile("^[^0-9A-Za-z\u00C0-\u00FF(\\[+]+");
    private static final Pattern KIND_DASH = Rx.ci("^(filmes?|s[eé]ries?)\\s*-\\s*(?=\\S)");
    private static final Pattern TAIL = Pattern.compile("[\\s*]+$");
    private static final Pattern PLUS = Rx.ci("\\s*(?:\\+\\s*)?\\bplus\\b|\\s+\\+(?!\\s*\\d)");
    private static final Pattern GLOBOPLAY = Rx.ci("\\bglobo play\\b"), RIO_GRANDE = Pattern.compile("\\bRO GRANDE\\b"), GLOBO_PARA = Pattern.compile("^Globo para$");
    private static final Pattern LOOSE_K = Pattern.compile("\\b(\\d) K\\b");
    private static final Pattern WORD = Pattern.compile("[a-zA-Zà-úÀ-Ú]+");
    private static final Pattern SMALL = Pattern.compile("[a-zà-ú]");
    private static final Pattern INITIALS = Pattern.compile("4?K|AB|BBC|DC|F|HBO|HD|FHD|UHD|MMA|NBA|NFL|SBT|TV|UFC|VOD|WWE|X+");
    private static final Pattern LINK = Pattern.compile("A|E|O|D[AEO]S?|EM|N[AO]S?|PARA|POR|COM");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    /** "FILMES | FICCAO CIENTIFICA" → "Ficção Científica". */
    static String clean(String name) {
        String c = MARK.matcher(PREFIX.matcher(name).replaceFirst("")).replaceFirst("");
        c = KIND_DASH.matcher(c).replaceFirst("");
        c = TAIL.matcher(c).replaceFirst("").trim();
        return polish(c.isEmpty() ? name.trim() : c);
    }

    private static String polish(String name) {
        boolean shout = !SMALL.matcher(name).find();
        name = GLOBOPLAY.matcher(PLUS.matcher(name).replaceFirst("+")).replaceFirst("Globoplay");
        Matcher word = WORD.matcher(LOOSE_K.matcher(RIO_GRANDE.matcher(name).replaceFirst("RIO GRANDE")).replaceAll("$1K"));
        StringBuffer out = new StringBuffer();
        while (word.find()) word.appendReplacement(out, spelled(word.group(), word.start() > 0, shout));
        word.appendTail(out);
        return SPACES.matcher(GLOBO_PARA.matcher(out).replaceFirst("Globo Pará")).replaceAll(" ");
    }

    private static String spelled(String w, boolean inside, boolean shout) {
        String fix = SPELL.get(Titles.norm(w));
        if (fix != null) return w.charAt(0) >= 'a' && w.charAt(0) <= 'z' ? fix.toLowerCase(Locale.ROOT) : fix;
        if (!shout || INITIALS.matcher(w).matches()) return w;
        if (inside && LINK.matcher(w).matches()) return w.toLowerCase(Locale.ROOT);
        return w.charAt(0) + w.substring(1).toLowerCase(Locale.ROOT);
    }

    // ---------- De onde o título vem, na etiqueta do destaque ----------

    private static final Pattern SUBTITLE_MARK = Rx.ci("^[\\[(]\\s*l\\s*[\\])]\\s*");
    /** "Séries Dorama" vira "Dorama"; "Séries Turcas" e "Filmes no Cinema" só fazem sentido inteiros. */
    private static final Pattern KIND = Rx.ci("^s[eé]ries?\\s+(?!n[oa]s?\\s|em\\s|d[aeo]s?\\s|com\\s|\\S+as(?:\\s|$))");

    /** "Netflix", "Lançamentos 2026", "Dorama"; vazio quando a categoria não é conhecida. */
    static String origin(Category c) {
        if (c == null) return "";
        Platform p = Platform.in(c.norm);
        return p != null ? p.label : KIND.matcher(SUBTITLE_MARK.matcher(clean(c.name)).replaceFirst("")).replaceFirst("");
    }

    // ---------- Título da fileira ----------

    private static final Pattern SUBTITLED = Pattern.compile("(?:^|[^a-z0-9])l(?:$|[^a-z0-9])|\\blegendad[oa]s?\\b");
    private static final Pattern BRANDS = Rx.ci("\\b(?:netflix|hbo ?max|hbo|max|globo ?play|(?:amazon )?prime video|amazon prime|amazon|disney|discovery|apple ?tv|apple|paramount|star|looke|telecine|universal|crunchyroll)\\b\\+?");
    private static final Pattern ANY_KIND = Rx.ci("^\\s*(?:filmes?|s[eé]ries?)(?=\\s|$)");
    private static final Pattern DASH = Pattern.compile("\\s+-\\s+");
    private static final Pattern EDGES = Pattern.compile("^[\\s\\-:|·]+|[\\s\\-:|·]+$");
    private static final Pattern YEAR = Pattern.compile("\\b20\\d\\d\\b");
    private static final Pattern IN_4K = Rx.ci("^(?:filmes? em )?4k$");
    private static final Pattern FROM = Rx.ci("^(?:turc|mexican|indian|corean|japones|chines)as$");
    private static final Pattern AUDIOBOOK = Pattern.compile("audio ?(?:book|livro)");

    static boolean isSubtitled(Category c) { return SUBTITLED.matcher(c.norm).find(); }

    /** Sem a plataforma (já é a página aberta) e sem as marcas do painel. */
    static String shelf(Category c, boolean series, Platform page) {
        String name = SUBTITLE_MARK.matcher(clean(c.name)).replaceFirst("");
        String many = series ? "Séries" : "Filmes";
        Matcher year = YEAR.matcher(name);
        String since = year.find() ? " " + year.group() : "";
        if (page != null) name = ANY_KIND.matcher(BRANDS.matcher(name).replaceAll(" ")).replaceFirst(" ");
        name = DASH.matcher(KIND.matcher(name).replaceFirst("")).replaceAll(" ");
        name = SPACES.matcher(EDGES.matcher(name).replaceAll("")).replaceAll(" ");
        String plain = Titles.norm(name);
        if (plain.contains("lancament")) name = "Lançamentos" + since;
        else if (plain.equals("imagem cinema")) name = "Nos cinemas";
        else if (IN_4K.matcher(name).find()) name = many + " em 4K";
        else if (FROM.matcher(name).find()) name = many + " " + name;
        else if (AUDIOBOOK.matcher(plain).find()) name = "Audiolivros";
        boolean subtitled = isSubtitled(c);
        if (subtitled && (name.isEmpty() || Titles.norm(name).startsWith("legendad"))) return "Legendados";
        return name.isEmpty() ? many + " em destaque" : subtitled ? name + " com legenda" : name;
    }
}
