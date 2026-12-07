package br.com.astralprime;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Canais reorganizados para a TV:
 *  - um cartão por canal: "Globo SD/HD/FHD" e as afiliadas regionais viram um só canal com versões;
 *  - categorias por assunto montadas a partir das categorias que o servidor envia (com o nome do
 *    canal como reforço), e as categorias originais viram filtros dentro de cada assunto;
 *  - região é filtro (escolhe a afiliada da sua cidade); qualidade automática com fallback;
 *  - número fixo por canal, para zapear pelo controle.
 * Regras de região/qualidade seguem o player web (public/channel-guide.js).
 */
public final class Channels {
    private Channels() { }

    // ---------------------------------------------------------------- assuntos (categorias)

    public static final class Bucket {
        public final String id, label;
        public final int color, base;
        final Pattern category, name;
        Bucket(String id, String label, int color, int base, String category, String name) {
            this.id = id; this.label = label; this.color = color; this.base = base;
            this.category = category == null ? null : Pattern.compile(category);
            this.name = name == null ? null : Pattern.compile(name);
        }
    }

    public static final String ADULT = "adulto", OTHER = "outros";

    /** Ordem padrão (o usuário pode reordenar em Organizar canais). */
    public static final Bucket[] BUCKETS = {
            new Bucket("abertos", "Abertos", 0xFF8FB1FF, 100,
                    "abert|regiona|nacional|estadua|\\blocal|afiliad|globo|\\bsbt\\b|record|\\bband\\b|rede ?tv|cultura",
                    "^(tv )?(globo|sbt|record|band|rede ?tv|redetv|cultura|tv brasil|gazeta|aparecida|cancao nova|rede vida|futura|tv escola|tv camara|tv senado|tv justica|rbs|nsc|rpc|eptv|inter tv)\\b"),
            new Bucket("esportes", "Esportes", 0xFF6EE7A0, 600,
                    "esport|sport|futebol|premiere|\\bppv\\b|luta|\\bufc\\b|\\bnba\\b|\\bnfl\\b|campeonato|copa|brasileir",
                    "espn|sportv|premiere|combate|tnt sports|band ?sports?|xsports|x sports|sportynet|nsports|n sports|dazn|\\bufc\\b|\\bnba\\b|\\bnfl\\b|fox sports|esporte|futebol|\\bgolf|canal off|elevensports|eleven sports|paramount sports|cazetv|caze tv|goat"),
            new Bucket("noticias", "Notícias", 0xFFFF8F8F, 200,
                    "noticia|news|jornal",
                    "news|\\bcnn\\b|jovem pan|globonews|bandnews|bloomberg|cnbc|times brasil|euronews|record news|sbt news"),
            new Bucket("filmes", "Filmes e séries", 0xFFFFB86B, 300,
                    "filme|cinema|serie|movie|telecine|\\bhbo\\b|premium|cine\\b",
                    "telecine|\\bhbo\\b|cinemax|megapix|\\btnt\\b|\\bspace\\b|warner|universal|\\bsony\\b|\\baxn\\b|\\bfx\\b|\\bamc\\b|\\ba e\\b|paramount|cinecanal|star channel|\\btcm\\b|\\busa\\b|canal brasil|prime box|\\bcine|studio universal|lifetime|\\bwarner"),
            new Bucket("infantil", "Infantil", 0xFF7EDCFF, 400,
                    "infantil|kids|desenho|crianca|anime|kid\\b",
                    "kids|cartoon|\\bnick|gloob|disney|boomerang|tooncast|baby ?tv|cartoonito|zoomoo|ra ?tim ?bum|dreamworks|nat geo kids|discovery kids|gloobinho"),
            new Bucket("documentarios", "Documentários", 0xFFD6B4FF, 500,
                    "document|ciencia|natureza|conhecimento|historia",
                    "discovery|history|nat ?geo|national geographic|animal planet|investigation|\\bid\\b|smithsonian|curiosity|\\bh2\\b|love nature|discovery turbo"),
            new Bucket("variedades", "Variedades", 0xFFFFD86B, 700,
                    "variedad|entreten|musica|religi|lifestyle|culinaria|gospel|catolic|evangel",
                    "\\bgnt\\b|multishow|\\bviva\\b|\\be\\b|comedy|\\bmtv\\b|food network|hgtv|\\btlc\\b|\\bbis\\b|\\boff\\b|woohoo|music|vh1|arte 1|sesc|rede vida|aparecida|cancao nova|globoplay novelas|travel|discovery home|home ?health"),
            new Bucket("reality", "Reality e 24h", 0xFFFF9BD2, 800,
                    "reality|\\bbbb\\b|24 ?h|24 horas|camera|cameras",
                    "\\bbbb\\b|big brother|a fazenda|reality|power couple|estrela da casa|24 ?h\\b|24 horas"),
            new Bucket(OTHER, "Outros canais", 0xFFA7A2C8, 900, null, null),
            new Bucket(ADULT, "Adulto", 0xFFFF6B8B, 1000, null, null),
    };

    public static Bucket bucket(String id) {
        for (Bucket b : BUCKETS) if (b.id.equals(id)) return b;
        return BUCKETS[BUCKETS.length - 2];
    }

    /** Categorias do servidor que são só "tipo de lista", não assunto (ex.: "CANAIS HD"). */
    private static final Pattern GENERIC = Pattern.compile("^(canais?|tv|todos|geral|lista|ao vivo|live|hd|fhd|sd|4k|uhd|h265|hevc|premium|vip|brasil|br)( (canais?|hd|fhd|sd|4k|uhd|h265|hevc|br|brasil|vip|premium|\\d+))*$");

    private static String bucketOf(String categoryName, boolean adult, String channelName) {
        if (adult) return ADULT;
        String cat = fold(categoryName), name = fold(channelName);
        if (has(name, "copinha")) return "esportes";
        String byCat = null, byName = null;
        if (!cat.isEmpty() && !GENERIC.matcher(cat).matches())
            for (Bucket b : BUCKETS) if (b.category != null && b.category.matcher(cat).find()) { byCat = b.id; break; }
        for (Bucket b : BUCKETS) if (b.name != null && b.name.matcher(name).find()) { byName = b.id; break; }
        // Esporte, notícia e infantil pelo nome valem mais que uma categoria ampla (SporTV dentro de "GLOBO").
        if (byName != null && (byName.equals("esportes") || byName.equals("noticias") || byName.equals("infantil"))
                && (byCat == null || byCat.equals("abertos") || byCat.equals("variedades") || byCat.equals("filmes")))
            return byName;
        if ("esportes".equals(byCat) && "filmes".equals(byName)) return "filmes";
        if (byCat != null) return byCat;
        return byName != null ? byName : OTHER;
    }

    static boolean showCategoryFilter(String bucket, String sourceCategory) {
        return !"esportes".equals(bucket) || !"filmes".equals(bucketOf(sourceCategory, false, ""));
    }

    static String fallbackLogo(String channelKey, String title) {
        if (channelKey != null && channelKey.startsWith("b:"))
            return Logos.channel(broadcasterLabel(channelKey.substring(2)));
        return Logos.channel(title);
    }

    // ---------------------------------------------------------------- região e qualidade

    public static final class State {
        public final String uf, name; final String[] aliases; final String[][] cities;
        State(String uf, String name, String aliases, String... cities) {
            this.uf = uf; this.name = name; this.aliases = aliases.split(",");
            this.cities = new String[cities.length][];
            for (int i = 0; i < cities.length; i++) this.cities[i] = cities[i].split("=");
        }
    }

    /** Estados e cidades (nome exibido = apelidos), igual ao guia do player web. */
    public static final State[] STATES = {
            new State("AM", "Amazonas", "amazonas,am", "Manaus=manaus"),
            new State("PA", "Pará", "para,pa,tapajos", "Belém=belem"),
            new State("AC", "Acre", "acre,ac", "Rio Branco=rio branco"),
            new State("RO", "Rondônia", "rondonia,ro", "Porto Velho=porto velho", "Ji-Paraná=ji parana"),
            new State("RR", "Roraima", "roraima,rr", "Boa Vista=boa vista"),
            new State("AP", "Amapá", "amapa,ap", "Macapá=macapa"),
            new State("TO", "Tocantins", "tocantins,to", "Palmas=palmas", "Gurupi=gurupi", "Araguaína=araguaina"),
            new State("BA", "Bahia", "bahia,ba,subae,tv sudoeste", "Salvador=salvador", "Itabuna=itabuna", "Vitória da Conquista=vitoria da conquista"),
            new State("PE", "Pernambuco", "pernambuco,pe", "Recife=recife"),
            new State("CE", "Ceará", "ceara,ce", "Fortaleza=fortaleza"),
            new State("MA", "Maranhão", "maranhao,ma", "São Luís=sao luis"),
            new State("PI", "Piauí", "piaui,pi", "Teresina=teresina"),
            new State("RN", "Rio Grande do Norte", "rio grande do norte,rn", "Natal=natal"),
            new State("PB", "Paraíba", "paraiba,pb,tv tambau,arapuan", "João Pessoa=joao pessoa"),
            new State("AL", "Alagoas", "alagoas,al", "Maceió=maceio"),
            new State("SE", "Sergipe", "sergipe,se", "Aracaju=aracaju"),
            new State("GO", "Goiás", "goias,go", "Goiânia=goiania", "Anápolis=anapolis", "Catalão=catalao", "Itumbiara=itumbiara", "Jataí=jatai", "Luziânia=luziania"),
            new State("MT", "Mato Grosso", "mato grosso,mt", "Cuiabá=cuiaba", "Juara=juara", "Juína=juina"),
            new State("MS", "Mato Grosso do Sul", "mato grosso do sul,ms,morena", "Campo Grande=campo grande"),
            new State("DF", "Distrito Federal", "distrito federal,df", "Brasília=brasilia"),
            new State("SP", "São Paulo", "sao paulo,sp,paulista,vanguarda,interior sp", "São Paulo=sao paulo", "Campinas=campinas", "Santos=santos", "Ribeirão Preto=ribeirao preto", "São José do Rio Preto=rio preto", "Bauru=bauru", "São Carlos=sao carlos", "Mogi das Cruzes=mogi", "São José dos Campos=sjc"),
            new State("RJ", "Rio de Janeiro", "rio de janeiro,rj,rio", "Rio de Janeiro=rio de janeiro", "Campos dos Goytacazes=campos dos goytacazes"),
            new State("MG", "Minas Gerais", "minas gerais,minas,mg,alterosa,vitoriosa", "Belo Horizonte=belo horizonte"),
            new State("ES", "Espírito Santo", "espirito santo,es", "Vitória=vitoria"),
            new State("PR", "Paraná", "parana,pr", "Curitiba=curitiba", "Cascavel=cascavel", "Maringá=maringa"),
            new State("SC", "Santa Catarina", "santa catarina,sc,floripa,barriga verde,scc", "Florianópolis=florianopolis"),
            new State("RS", "Rio Grande do Sul", "rio grande do sul,rs", "Porto Alegre=porto alegre"),
    };

    public static State state(String uf) {
        if (uf == null) return null;
        for (State s : STATES) if (s.uf.equals(uf)) return s;
        return null;
    }

    public static String regionLabel(String uf) {
        if (uf == null || uf.isEmpty()) return "Nacional";
        State s = state(uf);
        return s == null ? uf : s.name;
    }

    private static final Pattern IDENTITY = Pattern.compile("^(.*?)(?:\\s+(uhd|4k|fhd|hd|sd)(?:\\s*(?:h26[45][0-9]*|hevc|[0-9]+(?:fps)?|fps))*)$");
    private static final Pattern AFFILIATE = Pattern.compile("^(rbs|nsc|rpc|eptv|inter tv|rede amazonica|anhanguera|(?:tv|tva) anhanguera|(?:tv )?(?:grande rio|sao francisco)|tv (subae|sudoeste|tapajos|anhanguera|morena|centro america|integracao|liberal|bahia|verdes mares|cabo branco|paraiba|sergipe|mirante|rio sul|vanguarda|fronteira|tem|gazeta es|tribuna))\\b");

    static String fold(String s) {
        return Rx.all(Ui.norm(s).replace("&", " e "), "[^a-z0-9+]+", " ").trim();
    }

    static String[] identity(String name) {
        String text = fold(name).replace("anhaguera", "anhanguera");
        text = Rx.first(Rx.first(Rx.first(text, "^(?:br|brasil) +", ""), "^(?:tv )?record *tv\\b", "record"), "^(?:tv )?globo *tv\\b", "globo");
        Matcher m = IDENTITY.matcher(text);
        String q = "", fam = text;
        if (m.matches()) { fam = m.group(1); q = "4k".equals(m.group(2)) ? "4K" : m.group(2).toUpperCase(Locale.ROOT); if (q.equals("UHD")) q = "4K"; }
        fam = Rx.all(Rx.all(fam, "\\b(h26[45][0-9]*|hevc|\\d+fps|fps|alt|backup|bkp|op[0-9]+|o[0-9])\\b", " "), "\\s+", " ").trim();
        fam = Rx.first(Rx.first(Rx.first(Rx.first(Rx.first(fam, "^tv globo\\b", "globo"), "^globo tv\\b", "globo"), "^record tv\\b", "record"), "^band tv\\b", "band"), "^sbt tv\\b", "sbt");
        return new String[]{fam, q};
    }

    static int rank(String q) {
        if (q == null) return 0;
        switch (q) { case "4K": return 4; case "FHD": return 3; case "HD": return 2; case "SD": return 1; default: return 0; }
    }

    private static boolean has(String text, String alias) { return (" " + text + " ").contains(" " + alias + " "); }

    // Afiliadas da lista oficial da Record que podem vir sem a marca no título.
    private static final String[][] RECORD_AFFILIATES = {
            {"thathi", "SP"}, {"correio", "PB"}, {"guararapes", "PE"}, {"pajucara", "AL"},
            {"atalaia", "SE"}, {"antena 10", "PI"}, {"tropical", "RN"}, {"cidade fortaleza", "CE"},
            {"cidade sao luis", "MA"}, {"vitoria", "ES"}, {"equinocio", "AP"},
            {"sic tv", "RO"}, {"imperial", "RR"}, {"ric", "PR"}, {"ndtv", "SC"}
    };

    private static String recordAffiliateState(String name) {
        String label = name.startsWith("tv ") ? name.substring(3) : name;
        for (String[] affiliate : RECORD_AFFILIATES)
            if (label.equals(affiliate[0]) || label.startsWith(affiliate[0] + " ")) return affiliate[1];
        return null;
    }

    static boolean premium(String name) { return has(fold(name), "premium"); }

    static boolean premium(Channel channel) {
        if (premium(channel.name)) return true;
        for (String category : channel.serverCategories) if (premium(category)) return true;
        return false;
    }

    /** Emissora aberta com afiliadas regionais (globo, sbt, record, band) ou null. */
    static String broadcaster(String family) {
        if (has(family, "copinha")) return null;
        if (has(family, "redetv") || has(family, "rede tv")) return "redetv";
        // Atalho do guia para sinais com o nome Gazeta, que podem ter redes distintas.
        if (Rx.m(family, "^(?:tv )?gazeta\\b.*")) return "gazeta";
        if (Rx.m(family, "^(?:tv )?(aratu|jangadeiro|tambau)\\b.*")
                || (has(family, "sbt") && !Rx.m(family, ".*\\b(news|novelas|kids|show)\\b.*"))) return "sbt";
        if (!has(family, "news") && (recordAffiliateState(family) != null
                || has(family, "record") || has(family, "recordtv") || has(family, "tvrecord"))) return "record";
        if (Rx.m(family, "^(?:tv )?(?:cultura|miramar cultura)\\b.*") || family.endsWith(" cultura")) return "cultura";
        if (AFFILIATE.matcher(family).find()) return "globo";
        if (Rx.m(family, "^(tv )?globo\\b.*") && !has(family, "news") && !has(family, "now") && !family.contains("globoplay")) return "globo";
        if (Rx.m(family, "^tv brasil\\b.*")) return "tvbrasil";
        if (Rx.m(family, "^band\\b.*") && !Rx.m(family, ".*\\b(news|sports?)\\b.*")) return "band";
        return null;
    }

    private static final String[] BROADCASTER_LABEL = {"globo", "TV Globo", "sbt", "SBT", "record", "Record TV", "band", "Band", "redetv", "RedeTV!", "cultura", "TV Cultura", "tvbrasil", "TV Brasil", "gazeta", "TV Gazeta"};

    static String broadcasterLabel(String id) {
        for (int i = 0; i < BROADCASTER_LABEL.length; i += 2) if (BROADCASTER_LABEL[i].equals(id)) return BROADCASTER_LABEL[i + 1];
        return id;
    }

    /** {uf, cidade} encontrados no nome, ou null (localidade incerta fica "Nacional"). */
    static String[] location(String family) {
        if (Rx.m(family, "^(?:tv )?grande rio\\b.*")) return new String[]{"PE", "Petrolina"};
        String bestUf = null, bestCity = ""; int bestLen = 0;
        for (State s : STATES) {
            for (String[] c : s.cities) for (int i = 1; i < c.length; i++)
                if (c[i].length() > bestLen && has(family, c[i])) { bestUf = s.uf; bestCity = c[0]; bestLen = c[i].length(); }
            for (String a : s.aliases)
                if (a.length() > 3 && a.length() > bestLen && has(family, a)) { bestUf = s.uf; bestCity = ""; bestLen = a.length(); }
        }
        if (bestUf != null) return new String[]{bestUf, bestCity};
        for (State s : STATES) for (String a : s.aliases) if (a.length() <= 3 && has(family, a)) return new String[]{s.uf, ""};
        if (Rx.m(family, "^(?:tv )?gazeta (?:sul|norte|noroeste|vitoria)\\b.*")) return new String[]{"ES", ""};
        if (Rx.m(family, "^(?:tv )?aratu\\b.*") || Rx.m(family, "^(?:tv )?sao francisco\\b.*")) return new String[]{"BA", ""};
        if (Rx.m(family, "^(?:tv )?jangadeiro\\b.*")) return new String[]{"CE", ""};
        if (Rx.m(family, "^(?:tv )?(?:tambau|miramar cultura)\\b.*")) return new String[]{"PB", ""};
        String recordState = recordAffiliateState(family);
        return recordState == null ? null : new String[]{recordState, ""};
    }

    // ---------------------------------------------------------------- modelo

    public static final class Variant {
        public final Item item;
        public final String quality; // 4K, FHD, HD, SD ou ""
        public final int rank;
        public final String uf, city; // uf null = nacional
        final String category;
        final boolean hevc;
        Variant(Item item, String quality, String uf, String city, String category) {
            this.item = item; this.quality = quality; this.rank = rank(quality); this.uf = uf; this.city = city;
            this.category = category;
            this.hevc = Rx.m(fold(item.name), ".*\\b(h265|hevc)\\b.*");
        }
    }

    public static final class Channel {
        public final String key, name, bucket;
        public final boolean broadcaster;
        public final List<Variant> variants = new ArrayList<>();
        public final Set<String> serverCategories = new LinkedHashSet<>();
        public String logo;     // asset:// ou imagem do servidor
        public int number;
        Channel(String key, String name, String bucket, boolean broadcaster) { this.key = key; this.name = name; this.bucket = bucket; this.broadcaster = broadcaster; }

        Channel inCategory(String category) {
            if (category == null) return this;
            if (!serverCategories.contains(category)) return null;
            Channel filtered = new Channel(key, name, bucket, broadcaster);
            filtered.number = number;
            filtered.logo = logo;
            filtered.serverCategories.add(category);
            for (Variant variant : variants) if (category.equals(variant.category)) filtered.variants.add(variant);
            return filtered.variants.isEmpty() ? null : filtered;
        }

        public List<String> regions() {
            List<String> out = new ArrayList<>();
            for (Variant v : variants) { String r = v.uf == null ? "" : v.uf; if (!out.contains(r)) out.add(r); }
            return out;
        }

        /** Qualidades disponíveis na região, da melhor para a pior. */
        public List<String> qualities(String uf) {
            List<String> out = new ArrayList<>();
            for (Variant v : inRegion(uf)) { String q = v.quality.isEmpty() ? "HD" : v.quality; if (!out.contains(q)) out.add(q); }
            Collections.sort(out, (a, b) -> rank(b) - rank(a));
            return out;
        }

        List<Variant> inRegion(String uf) {
            if (!broadcaster) return variants;
            List<Variant> out = new ArrayList<>();
            for (Variant v : variants) if (eq(v.uf, uf)) out.add(v);
            if (out.isEmpty()) for (Variant v : variants) if (v.uf == null) out.add(v);
            if (out.isEmpty()) {
                String first = variants.get(0).uf;
                for (Variant v : variants) if (eq(v.uf, first)) out.add(v);
            }
            return out;
        }
    }

    static String macroRegion(String uf) {
        if (uf == null || uf.isEmpty()) return "Nacional";
        if ("SP RJ MG ES".contains(uf) && uf.length() == 2) return "Sudeste";
        if ("PR SC RS".contains(uf) && uf.length() == 2) return "Sul";
        if ("MA PI CE RN PB PE AL SE BA".contains(uf) && uf.length() == 2) return "Nordeste";
        if ("AC AP AM PA RO RR TO".contains(uf) && uf.length() == 2) return "Norte";
        if ("GO MT MS DF".contains(uf) && uf.length() == 2) return "Centro-Oeste";
        return "Sem região informada";
    }

    static Map<String, List<String>> macroRegions(Channel network) {
        Map<String, List<String>> regions = new LinkedHashMap<>();
        List<String> ufs = network.regions();
        for (String region : new String[]{"Sudeste", "Sul", "Nordeste", "Norte", "Centro-Oeste", "Nacional", "Sem região informada"}) {
            List<String> available = new ArrayList<>();
            for (String uf : ufs) if (region.equals(macroRegion(uf))) available.add(uf);
            if (!available.isEmpty()) regions.put(region, available);
        }
        return regions;
    }

    /** Filtra somente versões da UF escolhida e agrupa as qualidades da mesma afiliada. */
    static List<Channel> regionalAffiliates(Channel network, String uf) {
        Map<String, Channel> matches = new LinkedHashMap<>();
        for (Variant variant : network.variants) {
            if (!eq(variant.uf, uf)) continue;
            String family = identity(variant.item.name)[0];
            if ("b:gazeta".equals(network.key)) {
                family = Rx.first(Rx.first(Rx.first(family, "^tv ", ""), " (?:espirito santo )?es$", ""), " espirito santo$", "");
            }
            Channel affiliate = matches.get(family);
            if (affiliate == null) {
                affiliate = new Channel(network.key, cleanName(variant.item.name), network.bucket, true);
                affiliate.number = network.number;
                matches.put(family, affiliate);
            }
            if (missingLogo(affiliate.logo) && !missingLogo(variant.item.image)) affiliate.logo = variant.item.image;
            affiliate.variants.add(variant);
        }
        List<Channel> channels = new ArrayList<>(matches.values());
        for (Channel affiliate : channels)
            if (missingLogo(affiliate.logo)) affiliate.logo = network.logo;
        Collections.sort(channels, (a, b) -> {
            int artwork = compareArtwork(a, b);
            return artwork != 0 ? artwork : a.name.compareToIgnoreCase(b.name);
        });
        return channels;
    }

    private static boolean missingLogo(String logo) { return logo == null || logo.trim().isEmpty(); }

    static int compareArtwork(Channel left, Channel right) {
        return Boolean.compare(missingLogo(left.logo), missingLogo(right.logo));
    }

    static boolean eq(String a, String b) { return a == null ? b == null || b.isEmpty() : a.equals(b); }

    public static final class Lineup {
        public final List<Channel> all = new ArrayList<>();               // por número
        public final Map<String, List<Channel>> byBucket = new LinkedHashMap<>();
        public final Map<String, Channel> byKey = new HashMap<>();
        public final List<String> regions = new ArrayList<>();           // UFs presentes (+ "" nacional)

        public Channel byNumber(int n) {
            for (Channel c : all) if (c.number == n) return c;
            return null;
        }

        /** Canais cujo número começa com os dígitos digitados. */
        public List<Channel> startingWith(String digits) {
            List<Channel> out = new ArrayList<>();
            for (Channel c : all) if (String.valueOf(c.number).startsWith(digits)) out.add(c);
            return out;
        }

        public List<Channel> bucket(String id) {
            List<Channel> l = byBucket.get(id);
            return l == null ? new ArrayList<>() : l;
        }
    }

    private static volatile Lineup current;
    private static volatile int builtFor;

    /** Último lineup montado (pode ser null antes do primeiro carregamento). */
    public static Lineup current() { return current; }

    public static void invalidate() { current = null; }

    /** Monta (com cache) o lineup a partir do catálogo ao vivo. Rodar fora da thread principal. */
    public static Lineup load(Context c) throws Api.ApiException {
        Catalog.Section s = Catalog.load("live");
        Prefs p = prefs(c);
        int sig = System.identityHashCode(s) * 31 + (p.group() ? 1 : 0);
        Lineup l = current;
        if (l != null && builtFor == sig) return l;
        l = build(s, p.group());
        current = l;
        builtFor = sig;
        return l;
    }

    private static final String[] PRIORITY = {
            "^(tv )?globo\\b(?!.*\\bnews\\b)", "^sbt\\b(?!.*\\bnews\\b)", "^record\\b(?!.*\\bnews\\b)", "^band\\b(?!.*\\b(sports?|news)\\b)", "^rede ?tv", "^(tv )?cultura", "^tv brasil",
            "^espn", "^sportv", "^premiere", "^combate", "^tnt sports", "^band ?sports",
            "^globonews", "^cnn", "^bandnews", "^record news", "^sbt news", "^jovem pan",
            "^telecine", "^hbo", "^warner", "^tnt\\b", "^megapix", "^universal", "^sony", "^axn", "^space",
            "^discovery kids", "^cartoon", "^gloob", "^nick", "^disney", "^discovery", "^history", "^nat ?geo", "^animal planet",
            "^gnt", "^multishow", "^viva", "^bbb", "^big brother", "^a fazenda",
    };

    // Compilados uma vez: antes cada comparação da ordenação recompilava ~40 expressões, o que
    // travava a aba Canais por dezenas de segundos em TV Box e Fire Stick.
    private static final Pattern[] PRIORITY_RX = new Pattern[PRIORITY.length];
    static { for (int i = 0; i < PRIORITY.length; i++) PRIORITY_RX[i] = Pattern.compile(PRIORITY[i]); }
    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private static int priority(String fam) {
        if (fam == null) return PRIORITY.length;
        for (int i = 0; i < PRIORITY_RX.length; i++) if (PRIORITY_RX[i].matcher(fam).lookingAt()) return i;
        return PRIORITY.length;
    }

    /** Ordenação natural: "ESPN 2" antes de "ESPN 10". */
    private static String natural(String s) {
        Matcher m = DIGITS.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) m.appendReplacement(sb, String.format(Locale.ROOT, "%06d", Long.parseLong(m.group().length() > 9 ? m.group().substring(0, 9) : m.group())));
        m.appendTail(sb);
        return sb.toString();
    }

    static Lineup build(Catalog.Section s, boolean group) {
        Lineup out = new Lineup();
        Map<String, Channel> map = new LinkedHashMap<>();
        Map<String, String> famOf = new HashMap<>();
        List<Object[]> sources = new ArrayList<>();
        for (Category cat : s.adult) for (Item it : s.items(cat.id)) sources.add(new Object[]{it, cat, true});
        for (Category cat : s.categories) for (Item it : s.items(cat.id)) sources.add(new Object[]{it, cat, false});
        Set<String> seenIds = new java.util.HashSet<>();
        for (Object[] src : sources) {
            Item it = (Item) src[0]; Category cat = (Category) src[1]; boolean adult = (Boolean) src[2];
            if (!seenIds.add(it.id)) continue;
            String[] id = identity(it.name);
            String fam = id[0], q = id[1];
            String bucket = bucketOf(cat.name, adult, it.name);
            String brand = adult || "esportes".equals(bucket) || "noticias".equals(bucket)
                    || "infantil".equals(bucket) ? null : broadcaster(fam);
            String uf = null, city = "";
            if (brand != null) {
                String[] loc = location(fam);
                if (loc != null) { uf = loc[0]; city = loc[1]; }
            }
            String key;
            String display;
            if (brand != null) { key = "b:" + brand; display = broadcasterLabel(brand); bucket = "abertos"; }
            else if (!group) { key = "i:" + it.id; display = cleanName(it.name); }
            else { key = (adult ? "a:" : "c:") + fam; display = adult ? cleanName(it.name) : prettyName(it.name, fam); }
            Channel ch = map.get(key);
            if (ch == null) {
                ch = new Channel(key, display, bucket, brand != null);
                map.put(key, ch);
                famOf.put(key, fam);
            }
            String category = Hero.clean(cat.name);
            ch.variants.add(new Variant(it, q, uf, city, category));
            ch.serverCategories.add(category);
            if (uf != null && !out.regions.contains(uf)) out.regions.add(uf);
        }
        // Logo, ordem das versões e número fixo.
        Map<String, List<Channel>> buckets = new LinkedHashMap<>();
        for (Bucket b : BUCKETS) buckets.put(b.id, new ArrayList<>());
        for (Channel ch : map.values()) {
            Collections.sort(ch.variants, (a, b) -> b.rank != a.rank ? b.rank - a.rank : (a.hevc == b.hevc ? 0 : a.hevc ? 1 : -1));
            String logo = ADULT.equals(ch.bucket) ? null : Logos.channel(ch.broadcaster ? ch.name : ch.variants.get(0).item.name);
            if (logo == null) for (Variant v : ch.variants) if (!missingLogo(v.item.image)) { logo = v.item.image; break; }
            ch.logo = logo;
            buckets.get(ch.bucket).add(ch);
        }
        int next = 1;
        // Numeração na ordem das faixas (Abertos 101, Notícias 201... Esportes 601), não na ordem da lista.
        List<Bucket> byBase = new ArrayList<>(java.util.Arrays.asList(BUCKETS));
        Collections.sort(byBase, (x, y) -> x.base - y.base);
        for (Bucket b : byBase) {
            List<Channel> l = buckets.get(b.id);
            // Chave de ordenação calculada uma vez por canal (não a cada comparação).
            Map<String, Integer> rankOf = new HashMap<>(l.size() * 2);
            Map<String, String> sortName = new HashMap<>(l.size() * 2);
            for (Channel ch : l) {
                rankOf.put(ch.key, priority(famOf.get(ch.key)));
                sortName.put(ch.key, natural(fold(ch.name)));
            }
            Collections.sort(l, (x, y) -> {
                int px = rankOf.get(x.key), py = rankOf.get(y.key);
                if (px != py) return px - py;
                return sortName.get(x.key).compareTo(sortName.get(y.key));
            });
            int base = Math.max(b.base + 1, next);
            for (int i = 0; i < l.size(); i++) l.get(i).number = base + i;
            if (!l.isEmpty()) next = base + l.size();
            out.all.addAll(l);
            for (Channel ch : l) out.byKey.put(ch.key, ch);
        }
        for (Bucket b : BUCKETS) out.byBucket.put(b.id, buckets.get(b.id));
        Collections.sort(out.regions, (a, b) -> regionLabel(a).compareTo(regionLabel(b)));
        return out;
    }

    /**
     * Nome com a grafia da marca quando o logo é exatamente deste canal ("CARTOON NETWORK" →
     * "Cartoon Network"; "SPORTV 4" continua como veio, pois o logo é do SporTV).
     */
    static String prettyName(String raw, String family) {
        String logo = Logos.channel(raw);
        if (logo == null) return cleanName(raw);
        String file = Rx.all(logo.substring(logo.lastIndexOf('/') + 1).replace(".png", "").replace(" Logo", "")
                .replace("SBT-NEWS", "SBT News").replace("HBO2", "HBO 2"), "^SporTV(\\d)$", "SporTV $1");
        String a = fold(file).replace(" ", ""), b = family.replace(" ", "");
        return a.equals(b) ? file : cleanName(raw);
    }

    /** Nome do canal sem selos de qualidade/codec ("SporTV FHD H265" → "SporTV"). */
    static String cleanName(String name) {
        if (name == null) return "";
        name = Rx.all(name, "(?i)\\b(4K|UHD|FHD|HD|SD)[0-9]+\\b", "$1");
        String n = Rx.all(Rx.all(Rx.all(name, "(?i)[\\[(]?\\b(UHD|4K|FHD|FULL ?HD|HD|SD|H\\.?26[45]\\d*|HEVC|\\d+ ?FPS|FPS)\\b[\\])]?", " "), "[²³¹*|]+", " "), "\\s+", " ").trim();
        n = Rx.all(n, "[\\s\\-:|]+$", "").trim();
        return n.isEmpty() ? name.trim() : n;
    }

    // ---------------------------------------------------------------- escolha da versão

    /** Versão que toca agora: região escolhida + qualidade lembrada/padrão (automática = melhor). */
    public static Variant pick(Context c, Channel ch) {
        Prefs p = prefs(c);
        String remembered = p.channelQuality(ch.key);
        return pick(ch, region(c), remembered != null ? remembered : p.quality());
    }

    public static Variant pick(Channel ch, String uf, String quality) {
        List<Variant> l = ch.inRegion(uf);
        if (quality == null || "auto".equals(quality)) return l.get(0);
        int want = rank(quality);
        Variant best = null;
        for (Variant v : l) if (v.rank <= want && (best == null || v.rank > best.rank)) best = v;
        return best != null ? best : l.get(l.size() - 1);
    }

    /** Ordem de tentativa quando a versão escolhida falha: qualidades menores, depois maiores. */
    public static List<Item> fallbacks(Context c, String channelKey, String failedId) {
        List<Item> out = new ArrayList<>();
        Lineup l = current;
        Channel ch = l == null ? null : l.byKey.get(channelKey);
        if (ch == null) return out;
        Variant failed = null;
        for (Variant v : ch.variants) if (v.item.id.equals(failedId)) { failed = v; break; }
        if (failed == null) return out;
        List<Variant> region = new ArrayList<>();
        for (Variant v : ch.variants) {
            if (v.category.equals(failed.category) && eq(v.uf, failed.uf)
                    && (!ch.broadcaster || identity(v.item.name)[0].equals(identity(failed.item.name)[0]))) region.add(v);
        }
        int failedRank = failed.rank;
        for (Variant v : region) if (v.rank < failedRank && !v.item.id.equals(failedId)) out.add(v.item);
        for (Variant v : region) if (v.rank >= failedRank && !v.item.id.equals(failedId)) out.add(v.item);
        return out;
    }

    /** Cartão/entrada pronto para tocar: a versão escolhida com nome, número e logo do canal. */
    public static Item asItem(Context c, Channel ch) {
        return asItem(ch, pick(c, ch));
    }

    static Item asItem(Channel ch, Variant v) {
        Item it = new Item();
        it.type = "live";
        it.id = v.item.id;
        it.name = ch.name;
        it.image = ch.logo != null ? ch.logo : v.item.image;
        it.categoryId = v.item.categoryId;
        it.num = String.valueOf(ch.number);
        it.channelKey = ch.key;
        it.adult = ADULT.equals(ch.bucket);
        it.quality = v.quality;
        if (ch.broadcaster) it.subtitle = v.city != null && !v.city.isEmpty() ? v.city : (v.uf == null ? null : regionLabel(v.uf));
        return it;
    }

    public static PlayQueue.Entry entry(Context c, Channel ch) {
        return PlayQueue.Entry.live(asItem(c, ch));
    }

    // ---------------------------------------------------------------- preferências

    public static final class Prefs {
        private final SharedPreferences sp;
        Prefs(SharedPreferences sp) { this.sp = sp; }

        public String region() { return sp.getString("region", null); }
        public void setRegion(String uf) { sp.edit().putString("region", uf == null ? "" : uf).apply(); }
        public String quality() { return sp.getString("quality", "auto"); }
        public void setQuality(String q) { sp.edit().putString("quality", q).apply(); }
        public boolean group() { return sp.getBoolean("group", true); }
        public void setGroup(boolean b) { sp.edit().putBoolean("group", b).apply(); }
        public boolean showAdult() { return sp.getBoolean("adult", true); }
        public void setShowAdult(boolean b) { sp.edit().putBoolean("adult", b).apply(); }
        public boolean openLast() { return sp.getBoolean("open_last", false); }
        public void setOpenLast(boolean b) { sp.edit().putBoolean("open_last", b).apply(); }
        public String last() { return sp.getString("last", null); }

        public String channelQuality(String key) { return sp.getString("q:" + key, null); }
        public void setChannelQuality(String key, String q) {
            if (q == null) sp.edit().remove("q:" + key).apply(); else sp.edit().putString("q:" + key, q).apply();
        }

        public List<String> order() {
            List<String> out = new ArrayList<>();
            for (String s : sp.getString("order", "").split(",")) if (!s.isEmpty()) out.add(s);
            for (Bucket b : BUCKETS) if (!out.contains(b.id)) out.add(b.id);
            return out;
        }
        public void setOrder(List<String> ids) { sp.edit().putString("order", android.text.TextUtils.join(",", ids)).apply(); }

        private List<String> list(String k) {
            List<String> out = new ArrayList<>();
            for (String s : sp.getString(k, "").split("\n")) if (!s.isEmpty()) out.add(s);
            return out;
        }
        private void putList(String k, List<String> l) { sp.edit().putString(k, android.text.TextUtils.join("\n", l)).apply(); }

        public List<String> favorites() { return list("fav"); }
        public boolean isFavorite(String key) { return favorites().contains(key); }
        public boolean toggleFavorite(String key) {
            List<String> l = favorites();
            boolean now = !l.remove(key);
            if (now) l.add(0, key);
            putList("fav", l);
            return now;
        }

        public List<String> recents(Lineup lineup) {
            List<String> visible = new ArrayList<>();
            for (String key : list("recent"))
                if (!key.startsWith("a:") && !isAdultChannel(lineup, key)) visible.add(key);
            return visible;
        }

        public void touch(PlayQueue.Entry entry) {
            String key = entry.channelKey;
            if (key == null || entry.adult || key.startsWith("a:") || isAdultChannel(current, key)) return;
            List<String> l = recents(current);
            l.remove(key);
            l.add(0, key);
            while (l.size() > 20) l.remove(l.size() - 1);
            putList("recent", l);
            sp.edit().putString("last", key).apply();
        }
    }

    private static boolean isAdultChannel(Lineup lineup, String key) {
        Channel channel = lineup == null ? null : lineup.byKey.get(key);
        return channel != null && ADULT.equals(channel.bucket);
    }

    public static Prefs prefs(Context c) {
        return new Prefs(c.getApplicationContext().getSharedPreferences("astral_prime_channels", Context.MODE_PRIVATE));
    }

    /** Região padrão: a salva; senão São Paulo, Rio ou a primeira disponível. */
    public static String effectiveRegion(Context c, Lineup l) {
        String r = prefs(c).region();
        if (r != null && (r.isEmpty() || l.regions.contains(r))) return r;
        for (String uf : new String[]{"SP", "RJ"}) if (l.regions.contains(uf)) return uf;
        return l.regions.isEmpty() ? "" : l.regions.get(0);
    }

    /** Região em uso (salva ou padrão do lineup atual). */
    public static String region(Context c) {
        Lineup l = current;
        return l != null ? effectiveRegion(c, l) : prefs(c).region();
    }

    /** Banda sugerida para cada qualidade (texto da tela "Versões do canal"). */
    public static String bandwidth(String q) {
        switch (q) { case "4K": return "Internet de 25 Mb+"; case "FHD": return "10 Mb+"; case "HD": return "5 Mb+"; default: return "2 Mb+"; }
    }

    public static String qualityLabel(String q) {
        switch (q) { case "4K": return "Ultra HD"; case "FHD": return "1080p"; case "HD": return "720p"; case "SD": return "Internet fraca"; default: return ""; }
    }
}
