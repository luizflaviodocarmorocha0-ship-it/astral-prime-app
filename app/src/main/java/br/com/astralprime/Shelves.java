package br.com.astralprime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * As fileiras do Início, das abas Filmes e Séries, de cada plataforma e do Kids: os mesmos nomes e a mesma
 * ordem do site e do app das Smart TVs (public/shared/catalog.js). Contas sobre o catálogo inteiro: chamar
 * fora da thread principal.
 */
final class Shelves {
    private Shelves() { }

    // ---------- Filmes, Séries e plataformas ----------

    /** Fileiras de uma aba ({@code p} null) ou da página de uma plataforma. */
    static List<Shelf> page(Catalog.Section s, Platform p, boolean adult) {
        List<Shelf> rows = new ArrayList<>();
        if (p == null) {
            Shelf lead = new Shelf(s.series() ? "Top 10 séries de hoje" : "Top 10 filmes de hoje", Catalog.today(s)).ranked();
            rows.add(s.trending() ? lead.note("em alta nesta semana") : lead);
        } else {
            List<Item> news = Catalog.recent(s, p, 30);
            Shelf lead = new Shelf(p.title(s.series()), p.fresh && news.size() > 1 ? Catalog.first(news, 10) : Catalog.top(s, p, 10));
            rows.add(lead.note(p.note(s.series())));
            lead.ranked = p.ranked;
            if (!p.fresh) rows.add(new Shelf(p.newsTitle(), news));
        }
        Categories own = new Categories(s, p);
        rows.addAll(own.hot);
        rows.addAll(own.cinema);
        rows.addAll(own.loved);
        rows.addAll(genres(s, p, adult));
        rows.addAll(own.rest);
        rows.addAll(own.extra);
        return withoutLonely(s, p, rows, own.all());
    }

    /**
     * Fileira de um título só fica feia: esses títulos vão juntos para "Mais títulos". Na plataforma, o
     * título sozinho num gênero já está na fileira da categoria dele.
     */
    private static List<Shelf> withoutLonely(Catalog.Section s, Platform p, List<Shelf> rows, Collection<Shelf> categories) {
        List<Shelf> out = new ArrayList<>();
        List<Item> few = new ArrayList<>();
        Set<Object> seen = new HashSet<>();
        for (Shelf row : rows) {
            if (row.items.size() > 1 || row == rows.get(0) && !row.items.isEmpty()) out.add(row);
            else if (p == null || categories.contains(row)) for (Item it : row.items) if (seen.add(Catalog.identity(it))) few.add(it);
        }
        if (few.size() == 1) for (Item it : Catalog.first(Catalog.titles(s, p), 5)) if (seen.add(Catalog.identity(it))) few.add(it);
        if (!few.isEmpty()) out.add(new Shelf("Mais títulos", few));
        return out;
    }

    private static final Pattern SECONDARY = Pattern.compile("\\b(power rangers|audio ?books?|audio ?livros?|cursos?|novelas? sbt internacional)\\b|\\bsbt internacional\\b");
    private static final Pattern LOVED = Pattern.compile("novela|dorama|turc|mexican|indian|\\banimes?\\b|infanti|\\bnaciona(?:l|is)\\b|desenho");

    /** Categorias que os gêneros não alcançam (Lançamentos, Novelas, Doramas, Shows…). Mesmo nome vira uma fileira só. */
    private static final class Categories {
        final List<Shelf> hot = new ArrayList<>(), cinema = new ArrayList<>(), loved = new ArrayList<>(), rest = new ArrayList<>(), extra = new ArrayList<>();
        private final Map<String, Shelf> byTitle = new LinkedHashMap<>();
        private final Map<Shelf, Set<Object>> seen = new HashMap<>();

        Categories(Catalog.Section s, Platform p) {
            for (Category c : Catalog.categoriesOf(s, p)) {
                boolean secondary = CategoryNames.isSubtitled(c) || SECONDARY.matcher(c.norm).find();
                if (p == null && (Platform.in(c.norm) != null || !secondary && Catalog.genres(c) != 0)) continue;
                String title = CategoryNames.shelf(c, s.series(), p);
                Shelf row = byTitle.get(title);
                if (row == null) {
                    byTitle.put(title, row = new Shelf(title, new ArrayList<>()));
                    seen.put(row, new HashSet<>());
                    group(c, p, secondary).add(row);
                }
                for (Item it : s.items(c)) if (seen.get(row).add(Catalog.identity(it))) row.items.add(it);
            }
        }

        private List<Shelf> group(Category c, Platform p, boolean secondary) {
            if (secondary) return extra;
            if (p != null) return rest;
            if (c.norm.contains("cinema")) return cinema;
            return Catalog.isHot(c) ? hot : LOVED.matcher(c.norm).find() ? loved : rest;
        }

        Collection<Shelf> all() { return byTitle.values(); }
    }

    /** Uma fileira por gênero. Sem nenhum gênero informado pelo painel, as categorias viram fileiras. */
    static List<Shelf> genres(Catalog.Section s, Platform p, boolean adult) {
        List<List<Item>> groups = new ArrayList<>();
        for (int i = 0; i < Genres.COUNT; i++) groups.add(new ArrayList<>());
        List<Item> titles = Catalog.titles(s, p), erotic = new ArrayList<>();
        for (Item it : titles) {
            int mask = Catalog.genres(s, it);
            if (Genres.erotic(mask)) { erotic.add(it); continue; }
            for (; mask != 0; mask &= mask - 1) groups.get(Integer.numberOfTrailingZeros(mask)).add(it);
        }
        List<Shelf> out = new ArrayList<>();
        for (int i = 0; i < Genres.COUNT; i++) {
            List<Item> own = groups.get(i);
            if (Genres.isErotic(i)) {
                if (!adult) continue;
                for (Category c : s.adult) if (p == null || p.matches(c.norm)) own.addAll(s.items(c));
                own.addAll(erotic);
            } else if (p == null) own = mixed(s, own);
            if (!own.isEmpty()) out.add(new Shelf(Genres.label(i), own).genre());
        }
        if (out.isEmpty()) for (Category c : Catalog.categoriesOf(s, p)) {
            List<Item> own = new ArrayList<>();
            for (Item it : titles) if (c.id.equals(it.categoryId)) own.add(it);
            if (!own.isEmpty()) out.add(new Shelf(CategoryNames.clean(c.name), own));
        }
        return out;
    }

    /** Alterna as plataformas dentro do gênero, sem descartar títulos nem mudar a ordem de cada uma. */
    private static List<Item> mixed(Catalog.Section s, List<Item> group) {
        Map<Platform, List<Item>> origins = new LinkedHashMap<>();
        Map<Category, Platform> known = new HashMap<>();
        for (Item it : group) {
            Category c = s.category(it);
            Platform origin = known.get(c);
            if (origin == null && !known.containsKey(c)) known.put(c, origin = Platform.in(c.norm));
            List<Item> own = origins.get(origin);
            if (own == null) origins.put(origin, own = new ArrayList<>());
            own.add(it);
        }
        if (origins.size() < 2) return group;
        ArrayDeque<Iterator<Item>> turns = new ArrayDeque<>();
        for (List<Item> own : origins.values()) turns.add(own.iterator());
        List<Item> out = new ArrayList<>(group.size());
        while (!turns.isEmpty()) {
            Iterator<Item> origin = turns.remove();
            out.add(origin.next());
            if (origin.hasNext()) turns.add(origin);
        }
        return out;
    }

    // ---------- Kids ----------

    private static final String[][] KIDS = {
            {"Animais", "animal|bicho|dino|cachorr|gat[oa]s?\\b|leao|urso|zoo|pingui[mn]|peppa|patrulha canina|madagascar|panda|coelh|macac|elefante|tubarao|baleia|passaro|fazenda"},
            {"Aventura", "aventur|adventure|explor|viage|tesouro|pirata|jornada"},
            {"Super-heróis", "heroi|hero|super|liga da justica|vingador|aranha|batman|spider|marvel|pj masks|miraculous|ben 10|power rangers|tartaruga"},
            {"Princesas e fadas", "princes|fada|frozen|barbie|sereia|unicornio|cinderela|rapunzel|encant|sofia|magia"},
            {"Carros e máquinas", "carro|cars\\b|caminh|trem|thomas|robo|robot|transform|maquin|veiculo|trator|blaze|hot wheels|aviao|planes"},
            {"Música e dança", "music|musica|cancao|cancoes|danc|cantad|galinha pintadinha|sing\\b|karaok|mundo bita|bita\\b"},
            {"Aprender brincando", "aprend|educa|escola|abc|alfabet|numeros|ciencia|learn|cocomelon|blippi|sesamo|baby einstein|descobr"},
            {"Para dormir", "dormir|ninar|sono|noite|lullab|sleep|\\blua\\b|soninho"},
    };

    /** Um desenho pode estar em mais de um tema; sem tema, ou num tema de poucos títulos, vai para o fim. */
    static List<Shelf> kids(Catalog.Section movies, Catalog.Section series) {
        List<Item> films = movies == null ? new ArrayList<>() : Catalog.kids(movies), all = new ArrayList<>(films);
        if (series != null) all.addAll(Catalog.kids(series));
        List<String> about = new ArrayList<>(all.size());
        for (Item it : all) about.add(Titles.norm(it.name) + " " + Titles.norm(it.genre));
        boolean[] placed = new boolean[all.size()];
        List<Shelf> out = new ArrayList<>();
        for (String[] theme : KIDS) {
            Pattern words = Pattern.compile(theme[1]);
            List<Integer> own = new ArrayList<>();
            for (int i = 0; i < about.size(); i++) if (words.matcher(about.get(i)).find()) own.add(i);
            if (own.size() < 4) continue;
            Shelf row = new Shelf(theme[0], new ArrayList<>());
            for (int i : own) { row.items.add(all.get(i)); placed[i] = true; }
            out.add(row);
        }
        Shelf moreFilms = new Shelf("Mais filmes infantis", new ArrayList<>()), moreSeries = new Shelf("Mais desenhos", new ArrayList<>());
        for (int i = 0; i < placed.length; i++) if (!placed[i]) (i < films.size() ? moreFilms : moreSeries).items.add(all.get(i));
        for (Shelf row : new Shelf[]{moreFilms, moreSeries}) if (!row.items.isEmpty()) out.add(row);
        return out;
    }

    // ---------- Início ----------

    /** Depois do Top 10, das coletâneas e do que é da pessoa: lançamentos e uma fileira por plataforma. */
    static List<Shelf> news(Catalog.Section s) {
        List<Shelf> out = new ArrayList<>();
        List<Item> recent = Catalog.recent(s, null, 30);
        if (recent.size() > 3) out.add(new Shelf(s.series() ? "Séries novas" : "Lançamentos", recent));
        return out;
    }

    static List<Shelf> platforms(Catalog.Section s) {
        List<Shelf> out = new ArrayList<>();
        for (Platform p : Catalog.platformsIn(s)) {
            List<Item> own = Catalog.first(Catalog.titles(s, p), 30);
            if (own.size() > 3) out.add(new Shelf((s.series() ? "Séries · " : "Filmes · ") + p.label, own).logo(p.logo()));
        }
        return out;
    }
}
