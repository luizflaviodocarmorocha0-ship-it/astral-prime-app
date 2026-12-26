package br.com.astralprime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Organiza o catálogo da origem para as telas de TV: categorias agrupadas, filtros de canais
 * (abertos, esportes, notícias), plataformas de streaming e família de qualidade dos canais.
 * Nada é inventado: só reagrupa o que a origem devolve.
 */
public final class Catalog {
    private Catalog() { }

    public static final class Section {
        public final String type;
        private boolean platformsMarked;
        public final List<Category> categories = new ArrayList<>();   // não adultas, com itens
        public final List<Category> adult = new ArrayList<>();
        public final Map<String, List<Item>> byCategory = new HashMap<>();
        public final List<Item> all = new ArrayList<>();               // sem adultos
        public final Map<String, String> categoryName = new HashMap<>();
        final Map<String,List<Item>> rankings=new java.util.concurrent.ConcurrentHashMap<>();
        final Map<String,List<Item>> platformItems=new java.util.concurrent.ConcurrentHashMap<>();
        final Map<String, Integer> detailGenres = new java.util.concurrent.ConcurrentHashMap<>();
        private final Map<String, Integer> categoryGenres = new java.util.concurrent.ConcurrentHashMap<>();
        private Map<String, Integer> genresByTitle;
        private List<String> normalizedNames;
        volatile LinkedHashMap<String, List<Item>> collections;
        volatile List<Item> collectionCards;
        Section(String type) { this.type = type; }

        public List<Item> items(String categoryId) {
            List<Item> l = byCategory.get(categoryId);
            return l == null ? new ArrayList<>() : l;
        }

        List<Item> search(String needle, int limit) {
            List<String> names = searchNames();
            List<Item> results = new ArrayList<>(limit);
            List<Item> partial = new ArrayList<>(limit);
            for (int i = 0; i < names.size() && results.size() < limit; i++) {
                String name = names.get(i);
                if (name.startsWith(needle)) results.add(all.get(i));
                else if (partial.size() < limit && name.contains(needle)) partial.add(all.get(i));
            }
            results.addAll(partial.subList(0, Math.min(partial.size(), limit - results.size())));
            return results;
        }

        synchronized List<String> searchNames() {
            if (normalizedNames == null) {
                List<String> names = new ArrayList<>(all.size());
                for (Item item : all) names.add(Ui.norm(item.name));
                normalizedNames = names;
            }
            return normalizedNames;
        }

        synchronized Map<String, Integer> genresByTitle() {
            if (genresByTitle != null) return genresByTitle;
            Map<String, Integer> index = new HashMap<>();
            for (Category category : categories) {
                int categoryGenres = categoryMask(category.id);
                for (Item item : items(category.id)) {
                    int evidence = categoryGenres | metadataMask(item);
                    if (evidence == 0) continue;
                    int year = year(item);
                    if (year == 0) continue;
                    String key = normalizedTitle(item);
                    if (key.isEmpty()) continue;
                    key += ":" + year;
                    Integer current = index.get(key);
                    index.put(key, current == null ? evidence : current | evidence);
                }
            }
            genresByTitle = index;
            return index;
        }

        int categoryMask(String id) {
            if (id == null) return 0;
            Integer hit = categoryGenres.get(id);
            if (hit != null) return hit;
            int mask = genreMask(categoryName.get(id));
            categoryGenres.put(id, mask);
            return mask;
        }
    }

    private static final Map<String, Section> sections = new HashMap<>();
    private static final Object MOVIES = new Object(), SERIES = new Object(), LIVE = new Object();
    private static int generation;

    public static synchronized void clear() { sections.clear(); generation++; }

    /** Seção já carregada (sem rede) ou null. */
    public static synchronized Section peek(String type) { return sections.get(type); }

    /** Nome da plataforma do item pela categoria dele, se a seção já estiver carregada. */
    public static String platformOfItem(Item it) {
        Section s = it == null ? null : peek(it.type);
        return s == null || it.categoryId == null ? null : platformOf(s.categoryName.get(it.categoryId));
    }

    /** Carrega (com cache) e organiza uma seção. Rodar fora da thread principal. */
    public static Section load(String type) throws Api.ApiException {
        Object lock = "movie".equals(type) ? MOVIES : "series".equals(type) ? SERIES : LIVE;
        synchronized (lock) { return loadSection(type); }
    }

    private static Section loadSection(String type) throws Api.ApiException {
        int request;
        String account = Api.user();
        synchronized (Catalog.class) {
            Section hit = sections.get(type);
            if (hit != null) return hit;
            request = generation;
        }
        List<Category> cats = Api.categories(type);
        List<Item> items = Api.items(type);
        Section s = new Section(type);
        Map<String, List<Item>> g = new HashMap<>();
        for (Item it : items) {
            List<Item> l = g.get(it.categoryId);
            if (l == null) { l = new ArrayList<>(); g.put(it.categoryId, l); }
            l.add(it);
        }
        Set<String> adultIds = new HashSet<>();
        for (Category c : cats) {
            List<Item> l = g.get(c.id);
            if (l == null || l.isEmpty()) continue;
            s.categoryName.put(c.id, c.name);
            s.byCategory.put(c.id, l);
            if (c.adult) { s.adult.add(c); adultIds.add(c.id); } else s.categories.add(c);
        }
        // O mesmo filme pode vir em duas categorias (gênero e plataforma): na lista geral (busca) entra uma vez.
        Set<String> once = new HashSet<>();
        for (Item it : items) if (!adultIds.contains(it.categoryId) && s.categoryName.containsKey(it.categoryId)
                && ("live".equals(type) || once.add(it.id))) s.all.add(it);
        synchronized (Catalog.class) {
            if (request != generation || !java.util.Objects.equals(account, Api.user()))
                throw new Api.ApiException(0, "O acesso mudou durante o carregamento.");
            sections.put(type, s);
        }
        return s;
    }

    // ---------- Canais ----------

    private static final Pattern OPEN = Pattern.compile("\\b(abert|globo|sbt|record|band\\b|rede tv|redetv|cultura|tv brasil|gazeta|aparecida|cancao nova)");
    private static final Pattern SPORTS = Pattern.compile("(esport|sport|espn|premiere|combate|futebol|ufc|nba|dazn|tnt sports|band sports|xsports)");
    private static final Pattern NEWS = Pattern.compile("(noticia|news|jornal|cnn|globonews|band news|jovem pan|record news)");

    public static final String F_ALL = "todos", F_FAV = "favoritos", F_OPEN = "abertos", F_SPORTS = "esportes", F_NEWS = "noticias";

    /** Filtra canais por chip. Usa nome da categoria e do canal; favoritos vêm do aparelho. */
    public static List<Item> filterLive(Section s, String filter, Set<String> favoriteKeys) {
        List<Item> out = new ArrayList<>();
        for (Item it : s.all) {
            if (F_ALL.equals(filter)) { out.add(it); continue; }
            if (F_FAV.equals(filter)) { if (favoriteKeys.contains(it.key())) out.add(it); continue; }
            String hay = Ui.norm(s.categoryName.get(it.categoryId)) + " " + Ui.norm(it.name);
            Pattern p = F_OPEN.equals(filter) ? OPEN : F_SPORTS.equals(filter) ? SPORTS : NEWS;
            if (p.matcher(hay).find()) out.add(it);
        }
        return out;
    }

    private static final Pattern QUALITY = Pattern.compile("(?i)\\b(4k|uhd|fhd|full ?hd|hd|sd)\\b");

    /** Selo de qualidade presente no nome do canal (FHD, HD, 4K...) ou null. */
    public static String quality(String name) {
        if (name == null) return null;
        Matcher m = QUALITY.matcher(name);
        String found = null;
        while (m.find()) found = m.group(1);
        if (found == null) return null;
        String q = found.toUpperCase().replace(" ", "");
        if (q.equals("FULLHD")) return "FHD";
        if (q.equals("UHD")) return "4K";
        return q;
    }

    private static int qualityRank(String name) {
        String q = quality(name);
        if (q == null) return 2;
        switch (q) { case "4K": return 4; case "FHD": return 3; case "HD": return 2; default: return 1; }
    }

    /** Nome do canal sem marcas de qualidade/codec, para achar a mesma emissora em outra qualidade. */
    public static String family(String name) {
        String n = Rx.all(Ui.norm(name), "\\b(4k|uhd|fhd|full ?hd|hd|sd|h26[45]|hevc|\\d+fps|fps)\\b", " ");
        return Rx.all(n, "[^a-z0-9]+", " ").trim();
    }

    /** Outras qualidades da mesma emissora, da melhor para a pior, menores que a atual primeiro. */
    public static List<Integer> siblings(List<PlayQueue.Entry> queue, int index) {
        List<Integer> out = new ArrayList<>();
        if (queue == null || index < 0 || index >= queue.size()) return out;
        String fam = family(queue.get(index).title);
        int rank = qualityRank(queue.get(index).title);
        if (fam.isEmpty()) return out;
        List<Integer> lower = new ArrayList<>(), other = new ArrayList<>();
        for (int i = 0; i < queue.size(); i++) {
            if (i == index) continue;
            if (!fam.equals(family(queue.get(i).title))) continue;
            if (qualityRank(queue.get(i).title) < rank) lower.add(i); else other.add(i);
        }
        java.util.Collections.sort(lower, (a, b) -> qualityRank(queue.get(b).title) - qualityRank(queue.get(a).title));
        out.addAll(lower);
        out.addAll(other);
        return out;
    }

    // ---------- Plataformas (filmes e séries) ----------

    public static final class Platform {
        public final String label; final Pattern pattern;
        Platform(String label, String regex) { this.label = label; this.pattern = Pattern.compile(regex); }
        public boolean matches(String categoryName) { return pattern.matcher(Ui.norm(categoryName)).find(); }
    }

    public static final Platform[] PLATFORMS = {
            new Platform("Netflix", "netflix"),
            new Platform("HBO Max", "\\bhbo|\\bmax\\b"),
            new Platform("Globoplay", "globo ?play"),
            new Platform("Prime Video", "prime|amazon"),
            new Platform("Disney+", "disney"),
            new Platform("Apple TV+", "apple"),
            new Platform("Paramount+", "paramount"),
            new Platform("Looke", "look(e)?"),
            new Platform("Telecine", "telecine"),
            new Platform("Universal+", "universal"),
            new Platform("Crunchyroll", "crunchyroll"),
            new Platform("Star+", "star ?\\+|star plus"),
    };

    /** Categorias infantis (seção Kids própria, fora dos chips de plataforma). */
    public static final Pattern KIDS = Pattern.compile("kids|infanti[ls]|desenho|crianca|cartoon|disney junior|nick ?jr|discovery kids|gloob");

    public static boolean isKids(String categoryName) { return categoryName != null && KIDS.matcher(Ui.norm(categoryName)).find(); }

    static List<Item> withCompanions(List<Item> items, List<Item> candidates, Item first) {
        if (items.size() != 1) return items;
        List<Item> result = new ArrayList<>(items);
        for (Item item : candidates) {
            if (!normalizedTitle(first).equals(normalizedTitle(item))) result.add(item);
            if (result.size() >= 5) break;
        }
        return result;
    }

    /** Plataformas que realmente existem nas categorias desta seção, na ordem da lista acima. */
    public static List<Platform> platformsIn(Section s) {
        List<Platform> out = new ArrayList<>();
        for (Platform p : PLATFORMS) {
            for (Category c : s.categories) if (p.matches(c.name)) { out.add(p); break; }
        }
        return out;
    }

    /** Linhas (categoria → itens) para o filtro escolhido; platform null = todas. */
    public static LinkedHashMap<String, List<Item>> rows(Section s, Platform platform, boolean includeAdult) {
        LinkedHashMap<String, List<Item>> out = new LinkedHashMap<>();
        for (Category c : s.categories) {
            if (platform != null && !platform.matches(c.name)) continue;
            out.put(c.name, s.items(c.id));
        }
        if (includeAdult && platform == null) for (Category c : s.adult) out.put(c.name, s.items(c.id));
        return out;
    }

    // ---------- Top 10 ----------

    private static final Pattern HOT = Pattern.compile("lancament|novidad|em alta|\\btop\\b|popular|cinema|estreia|recente|mais vist|destaque");
    private static final Pattern YEAR = Pattern.compile("\\b(19|20)\\d{2}\\b");

    static int year(Item it) {
        for (String v : new String[]{it.year, it.name}) {
            if (v == null) continue;
            Matcher m = YEAR.matcher(v);
            if (m.find()) return Integer.parseInt(m.group());
        }
        return 0;
    }

    static String normalizedTitle(Item item) {
        String key=item.titleKey;
        if(key==null) item.titleKey=key=titleKey(item.name==null?item.id:item.name);
        return key;
    }

    static String titleKey(String name) {
        return Rx.all(Rx.all(Rx.all(Ui.norm(name), "\\(.*?\\)|\\[.*?\\]", " "), "\\b(4k|uhd|fhd|hd|sd|dublado|legendado|dual|dub|leg|nacional|(19|20)\\d{2})\\b", " "), "[^a-z0-9]+", " ").trim();
    }

    /**
     * Top 10 montado só com o que o catálogo informa (o servidor não envia audiência de filmes e
     * séries): categorias de lançamentos/em alta pesam mais, depois ano recente e nota.
     */
    public static List<Item> top(Section s, int n) { return top(s, null, n); }

    /** Top 10 só com as categorias de uma plataforma (null = todas). */
    public static List<Item> top(Section s, Platform platform, int n) {
        String key=(platform==null?"all":platform.label)+":"+n;
        List<Item> hit=s.rankings.get(key);
        if(hit!=null)return hit;
        List<Item> result=rank(s,platform,n);
        s.rankings.put(key,result);
        return result;
    }

    private static List<Item> rank(Section s, Platform platform, int n) {
        int now = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR);
        Map<String, Item> best = new LinkedHashMap<>();
        Map<String, Double> score = new HashMap<>();
        for (Category c : s.categories) {
            if (platform != null && !platform.matches(c.name)) continue;
            boolean hot = HOT.matcher(Ui.norm(c.name)).find();
            List<Item> l = s.items(c.id);
            for (int i = 0; i < l.size(); i++) {
                Item it = l.get(i);
                if (it.image == null || it.name == null) continue;
                int y = year(it);
                double r = 0;
                try { r = it.rating == null ? 0 : Double.parseDouble(it.rating.replace(',', '.')); } catch (NumberFormatException ignore) { }
                if (r > 10) r = 10;
                double sc = (hot ? 3 - Math.min(1.5, i * 0.01) : 0) + (y >= now - 1 ? 2 : y == now - 2 ? 1 : 0) + r / 5.0;
                String k = normalizedTitle(it);
                if (k.isEmpty()) continue;
                Double prev = score.get(k);
                if (prev == null || sc > prev) { score.put(k, sc); best.put(k, it); }
            }
        }
        List<String> keys = new ArrayList<>(best.keySet());
        java.util.Collections.sort(keys, (a, b) -> Double.compare(score.get(b), score.get(a)));
        List<Item> out = new ArrayList<>();
        for (String k : keys) {
            Item c = best.get(k).copy();
            c.rank = out.size() + 1;
            out.add(c);
            if (out.size() >= n) break;
        }
        return out;
    }

    /** Marca nos itens o logo da plataforma da categoria (selo no canto do pôster). */
    public static void markPlatforms(Section s) {
        synchronized (s) {
            if (s.platformsMarked) return;
            for (Category c : s.categories) {
                String logo = Logos.platform(platformOf(c.name));
                if (logo == null) continue;
                for (Item it : s.items(c.id)) it.badge = logo;
            }
            s.platformsMarked = true;
        }
    }

    /** Todos os itens das categorias de uma plataforma, sem repetir títulos. */
    public static List<Item> itemsOf(Section s, Platform platform) {
        String key=platform==null?"all":platform.label;
        List<Item> hit=s.platformItems.get(key);
        if(hit!=null)return hit;
        List<Item> result=uniqueItems(s,platform);
        s.platformItems.put(key,result);
        return result;
    }

    private static List<Item> uniqueItems(Section s, Platform platform) {
        List<Item> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Category c : s.categories) {
            if (platform != null && !platform.matches(c.name)) continue;
            for (Item it : s.items(c.id)) if (seen.add(normalizedTitle(it))) out.add(it);
        }
        return out;
    }

    /** Lançamentos (ano atual e anterior), mais novos primeiro. Vazio se o catálogo não informa ano. */
    public static List<Item> recent(List<Item> items, int n) {
        int now = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR);
        List<Item> out = new ArrayList<>();
        for (Item it : items) if (it.image != null && year(it) >= now - 1) out.add(it);
        java.util.Collections.sort(out, (a, b) -> Integer.compare(year(b), year(a)));
        return out.size() > n ? new ArrayList<>(out.subList(0, n)) : out;
    }

    private static final String[][] GENRES = {
            {"\\bacao\\b|\\baction\\b", "Ação"},
            {"\\banimacao\\b|\\banimacoes\\b|\\banimation\\b", "Animação"},
            {"aventura|adventure", "Aventura"},
            {"biografi|biopic|biograph", "Biografia"},
            {"comedia|comedy", "Comédia"},
            {"crime|policial|policiais", "Crime e policial"},
            {"document", "Documentário"},
            {"\\bdramas?\\b", "Drama"},
            {"eroti", "Erótico"},
            {"esport[es]|\\bsports?\\b", "Esporte"},
            {"familia|family", "Família"},
            {"fantasia|fantasy", "Fantasia"},
            {"faroeste|western", "Faroeste"},
            {"ficcao cientifica|sci[- ]?fi|science fiction", "Ficção científica"},
            {"guerra|\\bwar\\b", "Guerra"},
            {"histori[ca]|\\bhistory\\b|historical", "Histórico"},
            {"musica[il]|\\bmusic\\b", "Musical"},
            {"misterio|mystery", "Mistério"},
            {"romance|romantic", "Romance"},
            {"suspense|thriller", "Suspense"},
            {"terror|horror", "Terror"}
    };
    static final int EROTIC = 8;
    private static final Pattern SUBTITLED = Pattern.compile(
            "(?:^|[^a-z0-9])l(?:$|[^a-z0-9])|\\blegendad[oa]s?\\b");

    static boolean isSubtitled(String label) { return SUBTITLED.matcher(Ui.norm(label)).find(); }
    private static final Pattern SECONDARY_CATEGORY = Pattern.compile(
            "\\b(power rangers|audio ?books?|audio ?livros?|cursos?|novelas? sbt internacional)\\b|\\bsbt internacional\\b");
    private static final Pattern COLLECTION = Pattern.compile("\\b(coletaneas?|colecao|colecoes|franquias?|sagas?)\\b");
    // Franquias procuradas pelo começo do título quando a origem não tem categoria de coletânea.
    private static final String[] MOVIE_COLLECTIONS = {
            "Harry Potter", "Velozes e Furiosos", "Missão Impossível", "O Senhor dos Anéis",
            "Star Wars", "John Wick", "Jogos Vorazes", "Jurassic", "Toy Story", "Shrek",
            "Piratas do Caribe", "Homem-Aranha", "Vingadores", "Transformers", "Rocky", "Matrix",
            "O Exterminador do Futuro", "Invocação do Mal", "Jogos Mortais", "Madagascar",
            "Meu Malvado Favorito", "Carros", "A Saga Crepúsculo", "Indiana Jones", "Creed", "Duna"
    };
    private static final String[] SERIES_COLLECTIONS = {
            "CSI", "NCIS", "Chicago", "Law & Order", "Lei e Ordem", "Star Trek", "The Walking Dead",
            "Dragon Ball", "Naruto", "Pokémon", "Power Rangers", "Grey's Anatomy", "Arquivo X",
            "American Horror Story", "Gossip Girl", "Os Simpsons", "Bob Esponja"
    };

    // Franquias de filmes na ordem da fileira "Coletâneas": Marvel, DC, depois as mais conhecidas.
    // Cada linha: nome mostrado | prefixos do título (normalizado) separados por ";" | ano mínimo (opcional).
    static final String[] FRANCHISES = {
            "Vingadores|vingadores;os vingadores|2012", "Homem de Ferro|homem de ferro", "Capitão América|capitao america",
            "Thor|thor", "Homem-Aranha|homem aranha;o espetacular homem aranha", "Guardiões da Galáxia|guardioes da galaxia",
            "Pantera Negra|pantera negra", "Doutor Estranho|doutor estranho", "Homem-Formiga|homem formiga", "X-Men|x men",
            "Wolverine|wolverine;logan", "Deadpool|deadpool", "Venom|venom", "Quarteto Fantástico|quarteto fantastico",
            "Blade|+blade;blade o cacador de vampiros;blade trinity", "Motoqueiro Fantasma|motoqueiro fantasma",
            "Batman|batman;o cavaleiro das trevas", "Superman|superman;o homem de aco", "Liga da Justiça|liga da justica",
            "Mulher-Maravilha|mulher maravilha", "Aquaman|aquaman", "Shazam|shazam", "Esquadrão Suicida|esquadrao suicida",
            "Harry Potter|harry potter;animais fantasticos", "Velozes e Furiosos|velozes e furiosos;+velozes furiosos;hobbs shaw",
            "O Senhor dos Anéis|o senhor dos aneis", "O Hobbit|o hobbit", "Star Wars|star wars",
            "Jurassic Park e World|jurassic park;jurassic world;o mundo perdido jurassic", "Missão Impossível|missao impossivel",
            "Piratas do Caribe|piratas do caribe", "John Wick|john wick", "Jogos Vorazes|jogos vorazes", "Matrix|matrix",
            "Transformers|transformers", "007 James Bond|007", "Indiana Jones|indiana jones",
            "De Volta para o Futuro|de volta para o futuro", "Toy Story|toy story", "Shrek|shrek",
            "Meu Malvado Favorito|meu malvado favorito", "Minions|minions", "Kung Fu Panda|kung fu panda",
            "A Era do Gelo|a era do gelo", "Rocky|rocky", "Creed|creed", "Rambo|rambo",
            "O Exterminador do Futuro|o exterminador do futuro", "Duro de Matar|duro de matar",
            "Invocação do Mal|invocacao do mal", "A Saga Crepúsculo|a saga crepusculo;crepusculo", "Avatar|avatar",
            "Godzilla e Kong|godzilla;kong", "Planeta dos Macacos|planeta dos macacos", "Máquina Mortífera|maquina mortifera",
            "Alien|alien", "Predador|predador;o predador", "Os Mercenários|os mercenarios", "Busca Implacável|busca implacavel",
            "Bad Boys|bad boys", "Homens de Preto|mib;homens de preto", "Carga Explosiva|carga explosiva", "Top Gun|top gun",
            "Madagascar|madagascar", "Carros|carros", "Os Incríveis|os incriveis", "Frozen|frozen",
            "Como Treinar o Seu Dragão|como treinar o seu dragao", "Hotel Transilvânia|hotel transilvania", "Pets|pets",
            "Procurando Nemo e Dory|procurando nemo;procurando dory", "Monstros S.A.|monstros s a;universidade monstros",
            "Divertida Mente|divertida mente", "Detona Ralph|detona ralph;wifi ralph", "Rio|+rio;rio 2",
            "Uma Noite no Museu|uma noite no museu", "Esqueceram de Mim|esqueceram de mim", "Jumanji|jumanji",
            "Gente Grande|gente grande", "Todo Mundo em Pânico|todo mundo em panico", "American Pie|american pie",
            "Se Beber, Não Case!|se beber nao case", "Entrando numa Fria|entrando numa fria", "Annabelle|annabelle",
            "Jogos Mortais|jogos mortais", "Atividade Paranormal|atividade paranormal", "Premonição|premonicao",
            "Pânico|+panico;panico 2;panico 3;panico 4;panico 5;panico vi", "Halloween|halloween",
            "A Hora do Pesadelo|a hora do pesadelo", "Sexta-Feira 13|sexta feira 13", "O Chamado|o chamado",
            "Sobrenatural|sobrenatural", "Uma Noite de Crime|uma noite de crime", "It: A Coisa|it a coisa;+it capitulo dois",
            "Resident Evil|resident evil", "Anjos da Noite|anjos da noite", "Divergente|divergente;a serie divergente",
            "Maze Runner|maze runner", "Mad Max|mad max", "Duna|duna", "Kill Bill|kill bill",
            "O Poderoso Chefão|o poderoso chefao", "Sherlock Holmes|sherlock holmes", "Truque de Mestre|truque de mestre",
            "Onze Homens e um Segredo|onze homens;doze homens;treze homens;oito mulheres", "Karatê Kid|karate kid",
            "Need for Speed e Corrida|+a corrida mortal", "Tropa de Elite|tropa de elite",
            "Minha Mãe é uma Peça|minha mae e uma peca", "De Pernas pro Ar|de pernas pro ar", "Os Smurfs|os smurfs",
            "Alvin e os Esquilos|alvin e os esquilos", "Scooby-Doo|scooby doo", "Barbie|barbie", "Sonic|sonic",
            "Os Croods|os croods", "Hellboy|hellboy", "Kingsman|kingsman", "Equalizer|o protetor",
            "Invasão|invasao a casa branca;invasao a londres;invasao ao servico secreto", "Rua do Medo|rua do medo",
            "A Freira|a freira", "Bird Box|bird box", "Um Lugar Silencioso|um lugar silencioso",
            "Os Pinguins|os pinguins de madagascar"
    };
    private static final Pattern NUMBER_TAIL = Pattern.compile("\\d{1,2}( .*)?");
    private static final Pattern SEQUEL = Pattern.compile("^(.*?\\S)\\s+(?:parte\\s+)?(\\d{1,2}|ii|iii|iv|v|vi|vii|viii)(?:\\s.*)?$");

    /**
     * Fileira "Coletâneas de filmes" do Início: uma capa por franquia (type "collection"), da mais
     * conhecida para a menos; dentro, os filmes em ordem de lançamento. Calculado uma vez por seção.
     */
    static List<Item> movieCollectionCards(Section section) {
        List<Item> cached = section.collectionCards;
        if (cached != null) return cached;
        List<Item> all = itemsOf(section, null);
        String[] names = new String[FRANCHISES.length];
        int[] since = new int[FRANCHISES.length];
        List<List<Item>> found = new ArrayList<>();
        // Índice pela primeira palavra: cada título só é comparado com as franquias que começam igual.
        Map<String, List<Object[]>> byWord = new HashMap<>();
        for (int i = 0; i < FRANCHISES.length; i++) {
            String[] parts = FRANCHISES[i].split("\\|");
            names[i] = parts[0];
            since[i] = parts.length > 2 ? Integer.parseInt(parts[2]) : 0;
            found.add(new ArrayList<>());
            for (String raw : parts[1].split(";")) {
                boolean exact = raw.startsWith("+");
                String p = exact ? raw.substring(1) : raw;
                int sp = p.indexOf(' ');
                String w = sp < 0 ? p : p.substring(0, sp);
                List<Object[]> l = byWord.get(w);
                if (l == null) { l = new ArrayList<>(); byWord.put(w, l); }
                l.add(new Object[]{i, p, exact});
            }
        }
        // Prefixo "+x": só o título exato ou seguido de número (evita "rio" pegar "rio bravo").
        Map<String, List<Item>> sequels = new LinkedHashMap<>();
        for (Item item : all) {
            if ((metadataMask(item) & (1 << EROTIC)) != 0) continue;
            String title = normalizedTitle(item);
            if (title.isEmpty()) continue;
            int space = title.indexOf(' ');
            List<Object[]> cands = byWord.get(space < 0 ? title : title.substring(0, space));
            int best = -1;
            if (cands != null) for (Object[] c : cands) {
                String p = (String) c[1];
                boolean exact = (Boolean) c[2];
                int idx = (Integer) c[0];
                // Ano mínimo (Vingadores da Marvel) recusa homônimos antigos ou sem ano.
                if (since[idx] > 0 && year(item) < since[idx]) continue;
                boolean hit = title.equals(p) || (title.startsWith(p + " ") && (!exact || NUMBER_TAIL.matcher(title.substring(p.length() + 1)).matches()));
                if (hit && (best < 0 || idx < best)) best = idx;
            }
            if (best >= 0) { found.get(best).add(item); continue; }
            Matcher m = SEQUEL.matcher(title);
            String base = m.matches() ? m.group(1) : title;
            List<Item> group = sequels.get(base);
            if (group == null) { group = new ArrayList<>(); sequels.put(base, group); }
            group.add(item);
        }
        List<Item> cards = new ArrayList<>();
        Map<String, List<Item>> registry = new LinkedHashMap<>();
        for (int i = 0; i < names.length; i++) addCollection(cards, registry, names[i], found.get(i));
        // Depois das conhecidas: outras sequências do catálogo ("Título 2", "Título III"), maiores primeiro.
        List<Map.Entry<String, List<Item>>> auto = new ArrayList<>();
        for (Map.Entry<String, List<Item>> e : sequels.entrySet()) {
            // Só sequências de verdade: existe a parte 2 e o grupo é pequeno ("Apollo 13" e "Apollo 18" não entram).
            if (e.getKey().length() < 4 || e.getValue().size() < 2 || e.getValue().size() > 12) continue;
            boolean numbered = false;
            for (Item it : e.getValue()) if (sequelNumber(it) == 2 && SEQUEL.matcher(normalizedTitle(it)).matches()) { numbered = true; break; }
            if (numbered) auto.add(e);
        }
        java.util.Collections.sort(auto, (a, b) -> Integer.compare(b.getValue().size(), a.getValue().size()));
        for (Map.Entry<String, List<Item>> e : auto) {
            if (cards.size() >= 60) break;
            // Nome: o título do primeiro filme (sem número de sequência), como aparece no catálogo.
            Item first = e.getValue().get(0);
            for (Item it : e.getValue()) if (normalizedTitle(it).equals(e.getKey())) { first = it; break; }
            String label = displayTitle(first.name == null ? e.getKey() : first.name)
                    .replaceAll("(?i)\\s*[-:–]?\\s*(?:parte\\s+)?\\b(\\d{1,2}|ii|iii|iv|v|vi|vii|viii)\\b.*$", "")
                    .replaceAll("\\s*\\((19|20)\\d{2}\\)", "").replaceAll("[\\s:–-]+$", "").trim();
            if (label.length() < 3) continue;
            addCollection(cards, registry, label, e.getValue());
        }
        synchronized (COLLECTION_FILMS) { COLLECTION_FILMS.putAll(registry); }
        section.collectionCards = cards;
        return cards;
    }

    private static final Map<String, List<Item>> COLLECTION_FILMS = new HashMap<>();

    /** Nome do filme para mostrar: sem selos entre colchetes nem o ano entre parênteses no fim. */
    static String displayTitle(String name) {
        if (name == null) return "";
        String t = name.replaceAll("\\s*\\[[^\\]]*\\]", "").replaceAll("\\s*\\((19|20)\\d{2}\\)\\s*$", "").trim();
        return t.isEmpty() ? name.trim() : t;
    }

    /** Filmes de uma coletânea já montada (ordem de lançamento). */
    static List<Item> collectionFilms(String name) {
        synchronized (COLLECTION_FILMS) { List<Item> l = COLLECTION_FILMS.get(name); return l == null ? new ArrayList<>() : l; }
    }

    private static void addCollection(List<Item> cards, Map<String, List<Item>> registry, String name, List<Item> candidates) {
        if (candidates.size() < 2 || registry.containsKey(name)) return;
        List<Item> films = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Item item : candidates) if (seen.add(normalizedTitle(item))) films.add(item);
        if (films.size() < 2) return;
        java.util.Collections.sort(films, (a, b) -> {
            int ya = year(a), yb = year(b);
            if (ya != 0 && yb != 0 && ya != yb) return Integer.compare(ya, yb);
            int sa = sequelNumber(a), sb = sequelNumber(b);
            if (sa != sb) return Integer.compare(sa, sb);
            return normalizedTitle(a).compareTo(normalizedTitle(b));
        });
        registry.put(name, films);
        Item card = new Item();
        card.type = "collection";
        card.id = name;
        card.name = name;
        Item cover = films.get(0);
        for (Item f : films) if (f.image != null) { cover = f; break; }
        card.image = cover.image;
        card.backdrop = cover.backdrop;
        int from = 0, to = 0;
        for (Item f : films) { int y = year(f); if (y == 0) continue; if (from == 0 || y < from) from = y; if (y > to) to = y; }
        card.subtitle = films.size() + " filmes" + (from > 0 ? " · " + (from == to ? String.valueOf(from) : from + "–" + to) : "");
        card.plot = "Todos os filmes de " + name + " em ordem de lançamento.";
        cards.add(card);
    }

    private static int sequelNumber(Item item) {
        Matcher m = SEQUEL.matcher(normalizedTitle(item));
        if (!m.matches()) return 1;
        String n = m.group(2);
        switch (n) {
            case "ii": return 2; case "iii": return 3; case "iv": return 4; case "v": return 5;
            case "vi": return 6; case "vii": return 7; case "viii": return 8;
            default: try { return Integer.parseInt(n); } catch (NumberFormatException e) { return 1; }
        }
    }

    static boolean isSecondaryCategory(String label) { return SECONDARY_CATEGORY.matcher(Ui.norm(label)).find(); }

    /**
     * Coletâneas da seção (filmes ou séries): primeiro as categorias de coletânea/saga da origem,
     * depois franquias conhecidas pelo começo do título. Calculado uma vez por seção.
     */
    static LinkedHashMap<String, List<Item>> collections(Section section) {
        LinkedHashMap<String, List<Item>> cached = section.collections;
        if (cached != null) return cached;
        LinkedHashMap<String, List<Item>> result = new LinkedHashMap<>();
        for (Category category : section.categories) {
            if (!COLLECTION.matcher(Ui.norm(category.name)).find() || isSubtitled(category.name)) continue;
            List<Item> titles = distinctCollection(section.items(category.id));
            if (titles.size() >= 2) result.put(category.name, titles);
            if (result.size() == 8) break;
        }
        if (result.size() < 8) {
            String[] franchises = "series".equals(section.type) ? SERIES_COLLECTIONS : MOVIE_COLLECTIONS;
            String[] prefixes = new String[franchises.length];
            List<List<Item>> found = new ArrayList<>(franchises.length);
            for (int i = 0; i < franchises.length; i++) {
                prefixes[i] = titleKey(franchises[i]);
                found.add(new ArrayList<>());
            }
            // Um título normalizado por item (antes: uma passada inteira no catálogo por franquia).
            for (Item item : itemsOf(section, null)) {
                String title = normalizedTitle(item);
                for (int i = 0; i < prefixes.length; i++)
                    if (title.equals(prefixes[i]) || title.startsWith(prefixes[i] + " ")) { found.get(i).add(item); break; }
            }
            for (int i = 0; i < franchises.length && result.size() < 8; i++) {
                if (found.get(i).size() < 2 || result.containsKey(franchises[i])) continue;
                List<Item> titles = distinctCollection(found.get(i));
                if (titles.size() >= 2) result.put(franchises[i], titles);
            }
        }
        section.collections = result;
        return result;
    }

    private static List<Item> distinctCollection(List<Item> candidates) {
        List<Item> titles = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Item item : candidates) {
            if ((metadataMask(item) & (1 << EROTIC)) != 0) continue;
            if (seen.add(normalizedTitle(item))) titles.add(item);
            if (titles.size() == 24) break;
        }
        return titles;
    }
    static int genreCount() { return GENRES.length; }
    static String genreLabel(int index) { return GENRES[index][1]; }

    private static final Pattern[] GENRE_PATTERNS = new Pattern[GENRES.length];
    static {
        for (int i = 0; i < GENRES.length; i++) GENRE_PATTERNS[i] = Pattern.compile(GENRES[i][0]);
    }

    static int genreMask(String label) {
        if (label == null || label.isEmpty()) return 0;
        String normalized = Ui.norm(label);
        int mask = 0;
        for (int i = 0; i < GENRE_PATTERNS.length; i++)
            if (GENRE_PATTERNS[i].matcher(normalized).find()) mask |= 1 << i;
        return mask;
    }

    static int genresOf(Section section, Item item) {
        int mask = metadataMask(item) | section.categoryMask(item.categoryId);
        Integer detailed = section.detailGenres.get(item.key());
        if (detailed != null) mask |= detailed;
        if (mask != 0) return mask;
        int year = year(item);
        if (year == 0) return 0;
        Integer related = section.genresByTitle().get(normalizedTitle(item) + ":" + year);
        return related == null ? 0 : related;
    }

    private static int metadataMask(Item item) {
        if (item.metadataGenres < 0) item.metadataGenres = genreMask(item.genre);
        return item.metadataGenres;
    }

    static LinkedHashMap<String, List<Item>> byGenre(Section section, List<Item> items, boolean mixPlatforms) {
        LinkedHashMap<String, List<Item>> out = new LinkedHashMap<>();
        List<List<Item>> groups = new ArrayList<>();
        for (String[] genre : GENRES) groups.add(new ArrayList<>());
        for (Item item : items) {
            int mask = genresOf(section, item);
            if ((mask & (1 << EROTIC)) != 0) continue;
            while (mask != 0) {
                int index = Integer.numberOfTrailingZeros(mask);
                groups.get(index).add(item);
                mask &= mask - 1;
            }
        }
        Map<String, String> platformByCategory = new HashMap<>();
        for (int i = 0; i < groups.size(); i++) {
            List<Item> group = groups.get(i);
            if (group.isEmpty()) continue;
            out.put(genreLabel(i), mixPlatforms ? interleavePlatforms(section, group, platformByCategory) : group);
        }
        return out;
    }

    /** Distribui as origens dentro de cada gênero sem descartar títulos nem reordenar cada origem. */
    private static List<Item> interleavePlatforms(Section section, List<Item> group, Map<String, String> platformByCategory) {
        Map<String, List<Item>> origins = new LinkedHashMap<>();
        for (Item item : group) {
            String platform = platformByCategory.get(item.categoryId);
            if (platform == null) {
                String known = platformOf(section.categoryName.get(item.categoryId));
                platform = known == null ? "" : known;
                platformByCategory.put(item.categoryId, platform);
            }
            List<Item> titles = origins.get(platform);
            if (titles == null) {
                titles = new ArrayList<>();
                origins.put(platform, titles);
            }
            titles.add(item);
        }
        if (origins.size() < 2) return group;
        ArrayDeque<Iterator<Item>> active = new ArrayDeque<>();
        for (List<Item> titles : origins.values()) active.addLast(titles.iterator());
        List<Item> mixed = new ArrayList<>(group.size());
        while (!active.isEmpty()) {
            Iterator<Item> origin = active.removeFirst();
            mixed.add(origin.next());
            if (origin.hasNext()) active.addLast(origin);
        }
        return mixed;
    }

    static List<Item> filterGenre(Section section, Platform platform, int genre, boolean unlocked) {
        List<Item> result = new ArrayList<>();
        if (genre == EROTIC) {
            if (!unlocked) return result;
            for (Category category : section.adult)
                if (platform == null || platform.matches(category.name)) result.addAll(section.items(category.id));
        }
        for (Item item : itemsOf(section, platform)) {
            int mask = genresOf(section, item);
            if ((mask & (1 << EROTIC)) != 0 && genre != EROTIC) continue;
            if ((mask & (1 << genre)) != 0) result.add(item);
        }
        return result;
    }

    /** Plataforma de uma categoria (para mostrar no texto do destaque) ou null. */
    public static String platformOf(String categoryName) {
        if (categoryName == null) return null;
        for (Platform p : PLATFORMS) if (p.matches(categoryName)) return p.label;
        return null;
    }
}
