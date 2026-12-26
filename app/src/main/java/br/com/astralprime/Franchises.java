package br.com.astralprime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Franquias: as "Coletâneas de filmes" do Início e a série ligada a um filme, na ficha. Mesma lista e
 * mesmas regras do site e do app das Smart TVs (public/shared/catalog.js).
 */
final class Franchises {
    private Franchises() { }

    /**
     * Na ordem da fileira: Marvel, DC e depois as mais conhecidas. Cada linha: nome mostrado | começos do
     * título, sem acento, separados por ";" ("+x": só o título exato ou seguido de número) | ano mínimo.
     */
    private static final String[] LIST = {
            "Vingadores|vingadores;os vingadores|2012", "Homem de Ferro|homem de ferro", "Capitão América|capitao america", "Thor|thor",
            "Homem-Aranha|homem aranha;o espetacular homem aranha", "Guardiões da Galáxia|guardioes da galaxia", "Pantera Negra|pantera negra",
            "Doutor Estranho|doutor estranho", "Homem-Formiga|homem formiga", "X-Men|x men", "Wolverine|wolverine;logan", "Deadpool|deadpool",
            "Venom|venom", "Quarteto Fantástico|quarteto fantastico", "Blade|+blade;blade o cacador de vampiros;blade trinity",
            "Motoqueiro Fantasma|motoqueiro fantasma", "Batman|batman;o cavaleiro das trevas", "Superman|superman;o homem de aco",
            "Liga da Justiça|liga da justica", "Mulher-Maravilha|mulher maravilha", "Aquaman|aquaman", "Shazam|shazam",
            "Esquadrão Suicida|esquadrao suicida", "Harry Potter|harry potter;animais fantasticos",
            "Velozes e Furiosos|velozes e furiosos;+velozes furiosos;hobbs shaw", "O Senhor dos Anéis|o senhor dos aneis", "O Hobbit|o hobbit",
            "Star Wars|star wars", "Jurassic Park e World|jurassic park;jurassic world;o mundo perdido jurassic",
            "Missão Impossível|missao impossivel", "Piratas do Caribe|piratas do caribe", "John Wick|john wick", "Jogos Vorazes|jogos vorazes",
            "Matrix|matrix", "Transformers|transformers", "007 James Bond|007", "Indiana Jones|indiana jones",
            "De Volta para o Futuro|de volta para o futuro", "Toy Story|toy story", "Shrek|shrek", "Meu Malvado Favorito|meu malvado favorito",
            "Minions|minions", "Kung Fu Panda|kung fu panda", "A Era do Gelo|a era do gelo", "Rocky|rocky", "Creed|creed", "Rambo|rambo",
            "O Exterminador do Futuro|o exterminador do futuro", "Duro de Matar|duro de matar", "Invocação do Mal|invocacao do mal",
            "A Saga Crepúsculo|a saga crepusculo;crepusculo", "Avatar|avatar", "Godzilla e Kong|godzilla;kong",
            "Planeta dos Macacos|planeta dos macacos", "Máquina Mortífera|maquina mortifera", "Alien|alien", "Predador|predador;o predador",
            "Os Mercenários|os mercenarios", "Busca Implacável|busca implacavel", "Bad Boys|bad boys", "Homens de Preto|mib;homens de preto",
            "Carga Explosiva|carga explosiva", "Top Gun|top gun", "Madagascar|madagascar", "Carros|carros", "Os Incríveis|os incriveis",
            "Frozen|frozen", "Como Treinar o Seu Dragão|como treinar o seu dragao", "Hotel Transilvânia|hotel transilvania", "Pets|pets",
            "Procurando Nemo e Dory|procurando nemo;procurando dory", "Monstros S.A.|monstros s a;universidade monstros",
            "Divertida Mente|divertida mente", "Detona Ralph|detona ralph;wifi ralph", "Rio|+rio;rio 2",
            "Uma Noite no Museu|uma noite no museu", "Esqueceram de Mim|esqueceram de mim", "Jumanji|jumanji", "Gente Grande|gente grande",
            "Todo Mundo em Pânico|todo mundo em panico", "American Pie|american pie", "Se Beber, Não Case!|se beber nao case",
            "Entrando numa Fria|entrando numa fria", "Annabelle|annabelle", "Jogos Mortais|jogos mortais",
            "Atividade Paranormal|atividade paranormal", "Premonição|premonicao",
            "Pânico|+panico;panico 2;panico 3;panico 4;panico 5;panico vi", "Halloween|halloween", "A Hora do Pesadelo|a hora do pesadelo",
            "Sexta-Feira 13|sexta feira 13", "O Chamado|o chamado", "Sobrenatural|sobrenatural", "Uma Noite de Crime|uma noite de crime",
            "It: A Coisa|it a coisa;+it capitulo dois", "Resident Evil|resident evil", "Anjos da Noite|anjos da noite",
            "Divergente|divergente;a serie divergente", "Maze Runner|maze runner", "Mad Max|mad max", "Duna|duna", "Kill Bill|kill bill",
            "O Poderoso Chefão|o poderoso chefao", "Sherlock Holmes|sherlock holmes", "Truque de Mestre|truque de mestre",
            "Onze Homens e um Segredo|onze homens;doze homens;treze homens;oito mulheres", "Karatê Kid|karate kid",
            "Need for Speed e Corrida|+a corrida mortal", "Tropa de Elite|tropa de elite", "Minha Mãe é uma Peça|minha mae e uma peca",
            "De Pernas pro Ar|de pernas pro ar", "Os Smurfs|os smurfs", "Alvin e os Esquilos|alvin e os esquilos", "Scooby-Doo|scooby doo",
            "Barbie|barbie", "Sonic|sonic", "Os Croods|os croods", "Hellboy|hellboy", "Kingsman|kingsman", "Equalizer|o protetor",
            "Invasão|invasao a casa branca;invasao a londres;invasao ao servico secreto", "Rua do Medo|rua do medo", "A Freira|a freira",
            "Bird Box|bird box", "Um Lugar Silencioso|um lugar silencioso", "Os Pinguins|os pinguins de madagascar"
    };

    private static final class Franchise {
        final String name;
        final int since;   // os Vingadores da Marvel, não os homônimos mais antigos
        final List<String> starts = new ArrayList<>(), exact = new ArrayList<>();

        Franchise(String line) {
            String[] parts = line.split("\\|");
            name = parts[0];
            since = parts.length > 2 ? Integer.parseInt(parts[2]) : 0;
            for (String start : parts[1].split(";")) (start.startsWith("+") ? exact : starts).add(start.replace("+", ""));
        }

        boolean owns(String title, int year) {
            if (year < since) return false;
            for (String start : starts) if (begins(title, start)) return true;
            for (String start : exact)
                if (title.equals(start) || begins(title, start) && number(title.substring(start.length() + 1).split(" ")[0]) > 0) return true;
            return false;
        }
    }

    private static final List<Franchise> ALL = new ArrayList<>();
    /** Pela primeira palavra: cada título só é comparado com as franquias que começam igual. */
    private static final Map<String, List<Franchise>> byWord = new HashMap<>();
    static {
        for (String line : LIST) {
            Franchise f = new Franchise(line);
            ALL.add(f);
            for (List<String> starts : Arrays.asList(f.starts, f.exact)) for (String start : starts) {
                String word = start.split(" ")[0];
                List<Franchise> same = byWord.get(word);
                if (same == null) byWord.put(word, same = new ArrayList<>(1));
                if (!same.contains(f)) same.add(f);
            }
        }
    }

    private static boolean begins(String title, String start) {
        return title.startsWith(start) && (title.length() == start.length() || title.charAt(start.length()) == ' ');
    }

    // ---------- Continuações ----------

    private static final List<String> ROMAN = Arrays.asList("ii", "iii", "iv", "v", "vi", "vii", "viii");

    /** 2 para "2" e "ii"; 0 quando a palavra não é um número de continuação. */
    private static int number(String word) {
        int roman = ROMAN.indexOf(word);
        if (roman >= 0) return roman + 2;
        for (int i = 0; i < word.length(); i++) if (word.charAt(i) < '0' || word.charAt(i) > '9') return 0;
        return word.isEmpty() || word.length() > 2 ? 0 : Math.max(1, Integer.parseInt(word));
    }

    /** Onde começa o número em "rocky 2" e "duna parte 2"; -1 sem número. */
    private static int numberAt(String[] words) {
        for (int i = 1; i < words.length; i++)
            if (number(words[i]) > 0 || words[i].equals("parte") && i + 1 < words.length && number(words[i + 1]) > 0) return i;
        return -1;
    }

    /** "duna parte 2" → "duna". */
    private static String base(String title) {
        String[] words = title.split(" ");
        int at = numberAt(words);
        if (at < 0) return title;
        StringBuilder out = new StringBuilder(words[0]);
        for (int i = 1; i < at; i++) out.append(' ').append(words[i]);
        return out.toString();
    }

    /** Posição do filme na série; sem número, é o primeiro. */
    private static int position(Item it) {
        String[] words = Titles.key(it).split(" ");
        int at = numberAt(words);
        return at < 0 ? 1 : Math.max(number(words[at]), at + 1 < words.length && words[at].equals("parte") ? number(words[at + 1]) : 0);
    }

    // ---------- Coletâneas de filmes ----------

    private static final Pattern NUMBER_ON = Rx.ci("\\s*[-:–]?\\s*(?:parte\\s+)?\\b(\\d{1,2}|ii|iii|iv|v|vi|vii|viii)\\b.*$");
    private static final Pattern TAIL = Pattern.compile("[\\s:–-]+$");

    /** Nome da coletânea → filmes em ordem de lançamento. Percorre a seção inteira: fora da thread principal. */
    static Map<String, List<Item>> collections(Catalog.Section s) {
        if (s.collections != null) return s.collections;
        Map<Franchise, List<Item>> known = new HashMap<>();
        Map<String, List<Item>> sequels = new LinkedHashMap<>();
        for (Item it : Catalog.titles(s, null)) {
            String title = Titles.key(it);
            Franchise owner = null;
            List<Franchise> candidates = byWord.get(title.split(" ")[0]);
            if (candidates != null) for (Franchise f : candidates) if (f.owns(title, Titles.year(it))) { owner = f; break; }
            if (owner != null) put(known, owner, it); else put(sequels, base(title), it);
        }
        Map<String, List<Item>> out = new LinkedHashMap<>();
        for (Franchise f : ALL) add(out, f.name, known.get(f));
        // Depois das conhecidas, as outras sequências do catálogo, das maiores para as menores.
        List<Map.Entry<String, List<Item>>> others = new ArrayList<>();
        for (Map.Entry<String, List<Item>> e : sequels.entrySet()) if (isSequel(e.getKey(), e.getValue())) others.add(e);
        Collections.sort(others, (a, b) -> Integer.compare(b.getValue().size(), a.getValue().size()));
        for (Map.Entry<String, List<Item>> e : others) {
            if (out.size() >= 60) break;
            Item first = e.getValue().get(0);
            for (Item it : e.getValue()) if (Titles.key(it).equals(e.getKey())) { first = it; break; }
            String name = TAIL.matcher(NUMBER_ON.matcher(Titles.display(first.name)).replaceFirst("")).replaceFirst("").trim();
            if (name.length() >= 3) add(out, name, e.getValue());
        }
        return s.collections = out;
    }

    private static <K> void put(Map<K, List<Item>> groups, K key, Item it) {
        List<Item> own = groups.get(key);
        if (own == null) groups.put(key, own = new ArrayList<>());
        own.add(it);
    }

    /** Tem a parte 2 e é um grupo pequeno: "Apollo 13" e "Apollo 18" não são continuações. */
    private static boolean isSequel(String base, List<Item> films) {
        if (base.length() < 4 || films.size() < 2 || films.size() > 12) return false;
        for (Item it : films) if (position(it) == 2) return true;
        return false;
    }

    private static void add(Map<String, List<Item>> out, String name, List<Item> films) {
        if (films == null || films.size() < 2 || out.containsKey(name)) return;
        out.put(name, chronological(films));
    }

    /**
     * Ordem de lançamento. Filme sem ano: o que dá nome à série e as continuações numeradas entram na posição
     * do número; os outros vão para o fim.
     */
    private static List<Item> chronological(List<Item> films) {
        List<Item> main = new ArrayList<>(), out = new ArrayList<>(), undated = new ArrayList<>(), late = new ArrayList<>();
        for (Item it : films) {
            if (position(it) > 1 || namesOthers(it, films)) main.add(it);
            (Titles.year(it) > 0 ? out : undated).add(it);
        }
        Comparator<Item> order = (a, b) -> {
            int year = Integer.compare(Titles.year(a), Titles.year(b)), position = Integer.compare(position(a), position(b));
            return year != 0 ? year : position != 0 ? position : Titles.key(a).compareTo(Titles.key(b));
        };
        Collections.sort(out, order);
        Collections.sort(undated, order);
        for (Item it : undated) {
            if (!main.contains(it)) { late.add(it); continue; }
            int at = 0, position = position(it);
            for (int i = 0; i < out.size(); i++) {
                Item x = out.get(i);
                if (main.contains(x) && (position(x) < position || position(x) == position && Titles.year(x) == 0)) at = i + 1;
            }
            out.add(at, it);
        }
        out.addAll(late);
        return out;
    }

    private static boolean namesOthers(Item it, List<Item> films) {
        for (Item x : films) if (Titles.key(x).startsWith(Titles.key(it) + " ")) return true;
        return false;
    }

    /** Fileira do Início: uma capa por coletânea. */
    static List<Item> cards(Catalog.Section s) {
        List<Item> out = new ArrayList<>();
        for (Map.Entry<String, List<Item>> e : collections(s).entrySet()) {
            Item card = new Item();
            card.type = "collection";
            card.id = card.name = e.getKey();
            int from = 0, to = 0;
            for (Item film : e.getValue()) {
                if (card.image == null) { card.image = film.image; card.backdrop = film.backdrop; }
                int year = Titles.year(film);
                if (year > 0 && (from == 0 || year < from)) from = year;
                to = Math.max(to, year);
            }
            card.subtitle = e.getValue().size() + " filmes" + (from == 0 ? "" : " · " + (from == to ? "" + from : from + "–" + to));
            card.plot = "Todos os filmes de " + card.name + " em ordem de lançamento.";
            out.add(card);
        }
        return out;
    }

    // ---------- Série da mesma franquia de um filme ----------

    /** Obras diferentes com o mesmo nome: o filme "Avatar" não é a série "Avatar: A Lenda de Aang". */
    private static final Set<String> HOMONYMS = new HashSet<>(Arrays.asList(
            "avatar", "sobrenatural", "carros", "pets", "rocky", "creed", "logan", "blade", "frozen", "halloween",
            "o chamado", "o protetor", "a freira", "predador", "o predador"));
    private static final Pattern LAST_NUMBER = Pattern.compile("\\s(?:parte\\s)?(?:\\d{1,2}|ii|iii|iv|v|vi|vii|viii)$");

    static final class Match {
        final Item series;
        final boolean curated;   // está na lista de franquias
        private Match(Item series, boolean curated) { this.series = series; this.curated = curated; }
    }

    /** O título antes dos dois-pontos, sem o número da continuação. */
    private static String root(String name) {
        return LAST_NUMBER.matcher(Titles.words(Titles.split(name)[0]).replace("+", " ").trim()).replaceFirst("");
    }

    /** Duas palavras de verdade: evita casar "A Casa" com qualquer "A Casa de…". */
    private static boolean strong(String title) {
        int words = 0;
        for (String word : title.split(" ")) if (word.length() > 2) words++;
        return title.length() >= 8 && words >= 2;
    }

    private static boolean continues(String title, String start) { return strong(start) && title.startsWith(start + " "); }

    /** Série do catálogo ligada ao filme, ou null. Percorre a seção inteira: fora da thread principal. */
    static Match seriesOf(Catalog.Section s, Item movie) {
        String title = Titles.key(movie), root = root(movie.name), head = title.split(" ")[0];
        List<String> curated = new ArrayList<>();
        for (Franchise f : ALL) {
            List<String> starts = new ArrayList<>(f.starts);
            starts.removeAll(HOMONYMS);
            if (Titles.year(movie) >= f.since && beginsAny(title, starts)) curated.addAll(starts);
        }
        if (HOMONYMS.contains(root) || root.length() < 3 && curated.isEmpty()) return null;
        boolean subtitled = Titles.isSubtitled(movie.name);
        Match best = null;
        int distance = Integer.MAX_VALUE;
        for (Item it : s.all) {
            String own = Titles.key(it);
            boolean known = beginsAny(own, curated);
            if (!known && !own.startsWith(head)) continue;
            String ownRoot = root(it.name);
            if (!known && !(root.length() >= 3 && ownRoot.equals(root) || continues(own, root) || continues(title, own) || continues(title, ownRoot))) continue;
            // Prefere o mesmo título antes dos dois-pontos, o mesmo áudio, com capa e o nome mais curto.
            int far = (ownRoot.equals(root) ? 0 : 400) + (Titles.isSubtitled(it.name) == subtitled ? 0 : 100) + (it.image == null ? 50 : 0) + own.length();
            if (far < distance) { distance = far; best = new Match(it, known); }
        }
        return best;
    }

    private static boolean beginsAny(String title, List<String> starts) {
        for (String start : starts) if (begins(title, start)) return true;
        return false;
    }

    /**
     * Confere os gêneros das duas fichas. Filme sem subtítulo e série de mesmo nome (ou que só o continua)
     * são coincidência comum: aí os gêneros precisam ser bem parecidos.
     */
    static boolean fits(Item movie, String movieGenre, Match match, String seriesGenre) {
        int a = Genres.mask(movieGenre), b = Genres.mask(seriesGenre);
        if (a == 0) a = Genres.mask(movie.genre);
        if (b == 0) b = Genres.mask(match.series.genre);
        boolean loose = !match.curated && Titles.split(movie.name)[1].isEmpty() && begins(Titles.key(match.series), Titles.key(movie));
        return loose ? Integer.bitCount(a & b) >= 2 || a != 0 && a == b : a == 0 || b == 0 || (a & b) != 0;
    }
}
