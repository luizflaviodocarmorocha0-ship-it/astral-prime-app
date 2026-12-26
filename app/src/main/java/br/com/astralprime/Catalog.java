package br.com.astralprime;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * O catálogo do cliente organizado para as telas: categorias, obras (cada filme uma vez, com as versões
 * juntas), Top 10, lançamentos e busca. Nada é inventado: só reagrupa o que o servidor manda, com as
 * mesmas regras do site e do app das Smart TVs (public/shared/catalog.js). As fileiras ficam em Shelves.
 */
final class Catalog {
    private Catalog() { }

    /**
     * Uma obra. O painel repete o mesmo filme por categoria e por versão (dublado, legendado, 4K, gravado
     * no cinema): cada obra aparece uma vez, na melhor versão. Mesmo nome em outro ano (refilmagem) é outra.
     */
    static final class Work {
        final List<Item> items = new ArrayList<>(2);
        Item best;
        private int year, flaws;
        private volatile int genres = -1;

        private Work(Item first, int year) { best = first; this.year = year; flaws = Titles.demerit(first); }

        private boolean matches(int other) { return other == 0 || year == 0 || Math.abs(year - other) < 2; }

        private void add(Item it, int itemYear) {
            if (it != best && flaws > 0) {
                int own = Titles.demerit(it);
                if (own < flaws) { best = it; flaws = own; }
            }
            if (year == 0) year = itemYear;
            items.add(it);
            it.work = this;
        }
    }

    /** Filmes, séries ou canais, já separados por categoria. */
    static final class Section {
        final String type;
        final List<Category> categories = new ArrayList<>(), adult = new ArrayList<>(); // só as que têm itens
        final List<Item> all = new ArrayList<>();                                       // sem adultos
        /** Gêneros descobertos na ficha de títulos que a origem não classifica. */
        final Map<String, Integer> detailGenres = new ConcurrentHashMap<>();
        volatile Map<String, List<Item>> collections; // Franchises
        private final Map<String, Category> byId = new HashMap<>();
        private final Map<String, List<Item>> items = new HashMap<>();
        private final Map<String, List<Item>> rankings = new ConcurrentHashMap<>(), titles = new ConcurrentHashMap<>();
        private final List<Item> everything = new ArrayList<>();                        // com os adultos, só para a busca
        private final Object todayLock = new Object();
        private List<String> names;
        private List<Item> today;
        private long todayAskedAt;
        private volatile boolean trending;

        Section(String type, List<Category> source, List<Item> rows) {
            this.type = type;
            for (Category c : source) byId.put(c.id, c);
            for (Item it : rows) {
                Category c = byId.get(it.categoryId);
                if (c == null) continue; // sem categoria conhecida não dá para saber se é adulto
                everything.add(it);
                List<Item> own = items.get(c.id);
                if (own == null) items.put(c.id, own = new ArrayList<>());
                own.add(it);
                if (c.adult) it.adult = true; else all.add(it);
            }
            for (Category c : source) if (items.containsKey(c.id)) (c.adult ? adult : categories).add(c);
            if (!"live".equals(type)) groupWorks();
        }

        private void groupWorks() {
            Map<String, List<Work>> byTitle = new HashMap<>(all.size() * 2);
            for (Category c : categories) for (Item it : items(c)) {
                String key = Titles.key(it);
                int year = Titles.year(it);
                List<Work> same = byTitle.get(key);
                if (same == null) byTitle.put(key, same = new ArrayList<>(1));
                Work work = null;
                for (Work w : same) if (w.matches(year)) { work = w; break; }
                if (work == null) same.add(work = new Work(it, year));
                work.add(it, year);
            }
        }

        boolean series() { return "series".equals(type); }

        List<Item> items(Category c) {
            List<Item> own = items.get(c.id);
            return own == null ? Collections.<Item>emptyList() : own;
        }

        Category category(Item it) { return it.categoryId == null ? null : byId.get(it.categoryId); }

        /** Título ou canal de mesmo número neste catálogo, ou null. */
        Item find(String id) {
            for (Item it : all) if (it.id.equals(id)) return it;
            return null;
        }

        /** O Top 10 veio dos títulos em alta da semana, e não só do catálogo. */
        boolean trending() { return trending; }

        /** Nomes que a busca compara, na ordem de {@link #everything}. */
        synchronized List<String> searchNames() {
            if (names == null) {
                List<String> index = new ArrayList<>(everything.size());
                for (Item it : everything) index.add(searchName(it));
                names = index;
            }
            return names;
        }
    }

    // ---------- Carregar ----------

    private static final Map<String, Section> sections = new HashMap<>();
    private static final Map<String, Object> locks = new HashMap<>();
    private static int generation;

    static synchronized void clear() { sections.clear(); generation++; }

    /** Seção já carregada (sem rede) ou null. */
    static synchronized Section peek(String type) { return sections.get(type); }

    private static synchronized Object lock(String type) {
        Object lock = locks.get(type);
        if (lock == null) locks.put(type, lock = new Object());
        return lock;
    }

    /** Carrega (com cache) e organiza uma seção. Rodar fora da thread principal. */
    static Section load(String type) throws Api.ApiException {
        synchronized (lock(type)) {
            int request;
            String account = Api.user();
            synchronized (Catalog.class) {
                Section hit = sections.get(type);
                if (hit != null) return hit;
                request = generation;
            }
            Section fresh = new Section(type, Api.categories(type), Api.items(type));
            synchronized (Catalog.class) {
                if (request != generation || !Objects.equals(account, Api.user()))
                    throw new Api.ApiException(0, "O acesso mudou durante o carregamento.");
                sections.put(type, fresh);
            }
            return fresh;
        }
    }

    // ---------- Obras e versões ----------

    /** Item guardado (Minha lista, Continuar assistindo) é uma cópia: a obra vem do título de mesmo número no catálogo. */
    static Work work(Section s, Item it) {
        if (it.work != null || s == null) return it.work;
        Item own = s.find(it.id);
        return own == null ? null : own.work;
    }

    static Item best(Item it) { return it.work == null ? it : it.work.best; }

    /** O que identifica o título nas listas: a obra ou, fora dela (adultos), o próprio item. */
    static Object identity(Item it) { return it.work == null ? it.key() : it.work; }

    /** Versão que a pessoa pode escolher na ficha. */
    static final class Version {
        final String label;
        final Item item;
        final boolean current;
        Version(String label, Item item, boolean current) { this.label = label; this.item = item; this.current = current; }
    }

    /** Versões da obra, da melhor para a pior; uma só não precisa de escolha e volta vazia. */
    static List<Version> versions(Section s, Item it) {
        Work work = work(s, it);
        List<Version> out = new ArrayList<>();
        if (work == null || work.items.size() < 2) return out;
        boolean mixed = false;
        for (Item v : work.items) mixed |= Titles.isSubtitled(v.name);
        List<Item> ordered = new ArrayList<>(work.items);
        Collections.sort(ordered, (a, b) -> Integer.compare(Titles.demerit(a), Titles.demerit(b)));
        String mine = versionLabel(it, mixed);
        Set<String> seen = new HashSet<>();
        for (Item v : ordered) {
            String label = versionLabel(v, mixed);
            if (seen.add(label)) out.add(new Version(label, label.equals(mine) ? it : v, label.equals(mine)));
        }
        return out.size() > 1 ? out : new ArrayList<>();
    }

    private static String versionLabel(Item it, boolean mixed) {
        String audio = !mixed ? "" : Titles.isSubtitled(it.name) ? "Legendado" : "Dublado";
        String copy = Titles.isUhd(it.name) ? "4K" : Titles.isCinema(it.name) ? "Cinema" : "";
        String label = (audio + " " + copy).trim();
        return label.isEmpty() ? "HD" : label;
    }

    // ---------- Gêneros ----------

    private static final Pattern SHORTS = Pattern.compile("\\bshorts?\\b");

    /** Séries verticais curtas ("Dramas Shorts") têm fileira própria e não entram no gênero Drama. */
    static int genres(Category c) { return c == null || SHORTS.matcher(c.norm).find() ? 0 : Genres.mask(c.name); }

    private static int ownGenres(Item it) {
        if (it.metadataGenres < 0) it.metadataGenres = Genres.mask(it.genre);
        return it.metadataGenres;
    }

    /** A mesma obra em outra categoria (ex.: "Ação" e "Netflix") empresta o gênero. */
    static int genres(Section s, Item it) {
        int mask;
        Work work = it.work;
        if (work == null) mask = ownGenres(it) | genres(s.category(it));
        else {
            mask = work.genres;
            if (mask < 0) {
                mask = 0;
                for (Item v : work.items) mask |= ownGenres(v) | genres(s.category(v));
                work.genres = mask;
            }
        }
        Integer detailed = s.detailGenres.get(it.key());
        return detailed == null ? mask : mask | detailed;
    }

    // ---------- Listas ----------

    private static final Pattern HOT = Pattern.compile("lancament|novidad|em alta|\\btop\\b|popular|cinema|estreia|recente|mais vist|destaque");

    static boolean isHot(Category c) { return c != null && HOT.matcher(c.norm).find(); }

    /** Categorias de uma plataforma; null = todas. */
    static List<Category> categoriesOf(Section s, Platform p) {
        if (p == null) return s.categories;
        List<Category> out = new ArrayList<>();
        for (Category c : s.categories) if (p.matches(c.norm)) out.add(c);
        return out;
    }

    /** Plataformas que existem nesta seção, na ordem dos filtros. */
    static List<Platform> platformsIn(Section s) {
        List<Platform> out = new ArrayList<>();
        for (Platform p : Platform.all()) if (!categoriesOf(s, p).isEmpty()) out.add(p);
        return out;
    }

    /** Todos os títulos da seção ou de uma plataforma, cada obra uma vez, na melhor versão. */
    static List<Item> titles(Section s, Platform p) {
        String key = p == null ? "" : p.label;
        List<Item> hit = s.titles.get(key);
        if (hit != null) return hit;
        List<Item> out = new ArrayList<>();
        Set<Object> seen = new HashSet<>();
        for (Category c : categoriesOf(s, p)) for (Item it : s.items(c)) if (seen.add(identity(it))) out.add(best(it));
        s.titles.put(key, out);
        return out;
    }

    static List<Item> first(List<Item> items, int n) { return items.size() <= n ? items : new ArrayList<>(items.subList(0, n)); }

    private static int thisYear() { return Calendar.getInstance().get(Calendar.YEAR); }

    /** Lançamentos: deste ano e do anterior. Sem ano informado, vale a categoria em que o título está. */
    static List<Item> recent(Section s, Platform p, int n) {
        int now = thisYear();
        Map<Item, Integer> since = new HashMap<>();
        List<Item> out = new ArrayList<>();
        for (Item it : first(titles(s, p), 4000)) {
            int year = Titles.year(it);
            if (year == 0 && isHot(s.category(it))) year = now;
            if (it.image == null || year < now - 1) continue;
            since.put(it, year);
            out.add(it);
        }
        Collections.sort(out, (a, b) -> Integer.compare(since.get(b), since.get(a)));
        return first(out, n);
    }

    // ---------- Kids ----------

    private static final Pattern KIDS = Pattern.compile("kids|infant|desenho|crianca|cartoon|disney junior|nick ?jr|discovery kids|gloob");
    private static final Pattern ANIMATION = Pattern.compile("anima[cg]"), KIDS_GENRE = Rx.ci("\\bkids\\b");
    /** Os painéis põem na categoria infantil desenho adulto, anime violento e até terror. */
    private static final Pattern NOT_KIDS = Pattern.compile("south park|rick (?:and|e) morty|american dad|familia da pesada|bojack|futurama|\\bsimpsons|beavis|aqua teen|the motion picture|digman|supermansion|cryptozoo|entergalactic|heavy metal|congresso futurista"
            + "|big bang|dois homens e meio|two and a half|smallville|supernatural|largados e pelados|area restrita|visto de cima|truques da mente|irmaos a obra|vai que cola|to de graca|escolinha do professor|\\b4 amigos|filmes (?:acao|comedia|drama|lancamentos|romance|suspense|terror)"
            + "|mortal kombat|street fight|fatal fury|hellboy|constantine|justica sombria|deuses e monstros|arkham|cavaleiro de gotham|alma do dragao|longo dia das bruxas|batman\\W+silencio|batman vs\\W+robin|contrato de judas|(?:morte|reino) do superman|superman \\S+ batman|sociedade da justica|mulher.gato|marvel z[ou]mb|m\\W?o\\W?d\\W?o\\W?k\\b"
            + "|^(?:24 ?h\\S* )?invencivel$|witcher|resident evil|beowulf|evangelion|jujutsu|demon slayer|gundam|\\bbleach\\b|fire force|paprika|ragna crimson|overlord|konosuba|slime datta|eterno 831|alma de samurai|bombay rose"
            + "|cidade de deus|tribos da europa|tick\\W+tick|voltando do inferno|lado escuro da lua|^(?:together|resurrection|rupture|mortal|dente por dente)$");

    static boolean forKids(String name) { return !NOT_KIDS.matcher(Titles.norm(name)).find(); }

    /** A categoria infantil, as séries do gênero Kids e o filme que o painel lista em Animação e em Família. */
    static List<Item> kids(Section s) {
        Map<String, Integer> kind = new HashMap<>();
        for (Category c : s.categories) kind.put(c.id, KIDS.matcher(c.norm).find() ? 3 : ANIMATION.matcher(c.norm).find() ? 1 : c.norm.contains("famil") ? 2 : 0);
        List<Item> out = new ArrayList<>();
        for (Item best : titles(s, null)) {
            int signs = 0;
            for (Item it : best.work.items) signs |= it.genre != null && KIDS_GENRE.matcher(it.genre).find() ? 3 : kind.get(it.categoryId);
            if (signs == 3 && forKids(best.name)) out.add(best);
        }
        return out;
    }

    // ---------- Top 10 ----------

    /**
     * Ranking feito só com o que o catálogo informa: categorias de lançamentos e em alta pesam mais, depois
     * o ano e a nota. {@code p} null = todas as plataformas.
     */
    static List<Item> top(Section s, Platform p, int n) {
        String key = (p == null ? "" : p.label) + ":" + n;
        List<Item> hit = s.rankings.get(key);
        if (hit != null) return hit;
        int now = thisYear();
        Map<Object, Double> score = new HashMap<>();
        List<Item> found = new ArrayList<>();
        for (Category c : categoriesOf(s, p)) {
            boolean hot = isHot(c);
            List<Item> own = s.items(c);
            for (int i = 0; i < own.size(); i++) {
                Item it = own.get(i);
                if (it.image == null) continue;
                int year = Titles.year(it);
                double points = (hot ? 3 - Math.min(1.5, i * .01) : 0) + (year >= now - 1 ? 2 : year == now - 2 ? 1 : 0) + Titles.score(it.rating) / 5;
                Object id = identity(it);
                Double known = score.get(id);
                if (known == null) found.add(best(it));
                if (known == null || points > known) score.put(id, points);
            }
        }
        Collections.sort(found, (a, b) -> Double.compare(score.get(identity(b)), score.get(identity(a))));
        List<Item> out = numbered(first(found, n));
        s.rankings.put(key, out);
        return out;
    }

    private static List<Item> numbered(List<Item> items) {
        List<Item> out = new ArrayList<>(items.size());
        for (Item it : items) out.add(it.ranked(out.size() + 1));
        return out;
    }

    /**
     * Top 10 de hoje, igual em todos os aparelhos: o servidor cruza os títulos em alta da semana com este
     * catálogo. Rodar fora da thread principal; sem resposta, vale o ranking do próprio catálogo e a
     * pergunta se repete no máximo uma vez por minuto.
     */
    static List<Item> today(Section s) {
        synchronized (s.todayLock) {
            if (s.today != null) return s.today;
            if (s.todayAskedAt == 0 || System.nanoTime() - s.todayAskedAt > 60_000_000_000L) {
                try {
                    List<String> ids = Api.top(s.type);
                    s.trending = !ids.isEmpty();
                    return s.today = topTen(s, ids);
                } catch (Api.ApiException offline) { s.todayAskedAt = System.nanoTime(); }
            }
            return topTen(s, Collections.<String>emptyList());
        }
    }

    /** Menos de 10 casados: completa com o ranking do catálogo; nenhum: o melhor de cada plataforma. */
    static List<Item> topTen(Section s, List<String> ids) {
        Map<String, Item> found = new HashMap<>();
        Set<String> wanted = new HashSet<>(ids);
        if (!wanted.isEmpty()) for (Item it : s.all) if (wanted.contains(it.id) && !found.containsKey(it.id)) found.put(it.id, best(it));
        List<Item> out = new ArrayList<>();
        Set<Object> seen = new HashSet<>();
        for (String id : ids) {
            Item it = found.get(id);
            if (it != null && it.image != null && out.size() < 10 && seen.add(it.work)) out.add(it);
        }
        if (out.isEmpty()) return onePerPlatform(s);
        for (Item it : top(s, null, 20)) if (out.size() < 10 && seen.add(it.work)) out.add(it);
        return numbered(out);
    }

    /** O melhor de cada plataforma, em rodízio, completado pelo ranking geral. */
    private static List<Item> onePerPlatform(Section s) {
        List<List<Item>> lists = new ArrayList<>();
        for (Platform p : platformsIn(s)) lists.add(top(s, p, 10));
        lists.add(top(s, null, 20));
        List<Item> out = new ArrayList<>();
        Set<Object> seen = new HashSet<>();
        for (int round = 0; round < 20; round++)
            for (List<Item> list : lists)
                if (round < list.size() && out.size() < 10 && seen.add(list.get(round).work)) out.add(list.get(round));
        return numbered(out);
    }

    // ---------- Busca ----------

    private static String searchName(Item it) {
        int year = Titles.year(it);
        return Titles.words(year > 0 ? Titles.display(it.name) + " " + year : Titles.display(it.name));
    }

    /** Cada obra uma vez, na melhor versão. {@code adult}: inclui os adultos, já liberados pelo PIN. */
    static List<Item> search(Section s, String query, boolean adult, int limit) {
        List<Item> out = new ArrayList<>();
        Set<Object> seen = new HashSet<>();
        for (int i : matches(s.searchNames(), query)) {
            Item it = s.everything.get(i);
            if (out.size() == limit) break;
            if ((adult || !it.adult) && seen.add(identity(it))) out.add(best(it));
        }
        return out;
    }

    /**
     * Posições dos nomes que têm todas as palavras procuradas, das mais parecidas para as menos: começo de
     * palavra vale mais do que o meio dela. Os nomes chegam como {@link Titles#words} os escreve.
     */
    static List<Integer> matches(List<String> names, String query) {
        List<Integer> found = new ArrayList<>();
        String[] parts = Titles.words(query).trim().split(" ");
        if (parts[0].isEmpty()) return found;
        Map<Integer, Integer> score = new HashMap<>();
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            int points = 0;
            for (String part : parts) {
                int at = name.indexOf(" " + part);
                if (at < 0 && (part.length() < 3 || !name.contains(part))) { points = -1; break; }
                points += at < 0 ? 1 : at > 0 ? 2 : 3;
            }
            if (points < 0) continue;
            score.put(i, points * 100 - name.length());
            found.add(i);
        }
        Collections.sort(found, (a, b) -> Integer.compare(score.get(b), score.get(a)));
        return found;
    }
}
