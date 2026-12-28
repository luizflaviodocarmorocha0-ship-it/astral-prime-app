package br.com.astralprime;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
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
 * As mesmas regras do site e das Smart TVs (public/shared/channels.js): o que mudar lá muda aqui.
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
                    "^(tv )?(globo|sbt|record(?! of\\b)|band|rede ?tv|redetv|cultura|tv brasil|gazeta|aparecida|cancao nova|rede vida|futura|tv escola|tv camara|tv senado|tv justica|rbs|nsc|rpc|eptv|inter tv)\\b(?! (?:news|sports?)\\b)"),
            new Bucket("esportes", "Esportes", 0xFF6EE7A0, 600,
                    "esport|sport|futebol|premiere|\\bppv\\b|luta|\\bufc\\b|\\bnba\\b|\\bnfl\\b|\\bf1\\b|\\bjogos?\\b|campeonato|champions|copa|brasileir",
                    "espn|sportv|^premiere|combate|tnt sports|band ?sports?|xsports|x sports|sportynet|nsports|n sports|dazn|\\bufc\\b|\\bnba\\b|\\bnfl\\b|fox sports|esporte|futebol|\\bgolf|canal off|elevensports|eleven sports|paramount sports|cazetv|caze tv|goat"),
            new Bucket("noticias", "Notícias", 0xFFFF8F8F, 200,
                    "noticia|news|jornal",
                    "news|\\bcnn\\b|jovem pan|globonews|bandnews|bloomberg|cnbc|times brasil|euronews|record news|sbt news"),
            new Bucket("filmes", "Filmes e séries", 0xFFFFB86B, 300,
                    "filme|cinema|serie|seriado|movie|telecine|\\bhbo\\b|premium|cine\\b",
                    "telecine|\\bhbo\\b|cinemax|mega ?pix|\\btnt\\b|\\bspace\\b|warner|universal|\\bsony\\b|\\baxn\\b|\\bfx\\b|\\bamc\\b|\\ba e\\b|paramount|cinecanal|star channel|\\btcm\\b|\\busa\\b|canal brasil|prime box|\\bcine|studio universal|lifetime|\\bwarner|^tc (?:action|cult|fun|pipoca|premiu|touch)|^runtime\\b|\\bmovies\\b|\\bseries\\b"),
            new Bucket("infantil", "Infantil", 0xFF7EDCFF, 400,
                    "infant|kids|desenho|crianca|kid\\b",
                    "kids|cartoon|\\bnick|gloob|disney|boomerang|tooncast|baby ?tv|cartoonito|zoomoo|ra ?tim ?bum|dreamworks|nat geo kids|discovery kids|gloobinho"),
            new Bucket("animes", "Animes", 0xFF7FF0DC, 850, "\\banimes?\\b", "\\banimes?\\b"),
            new Bucket("documentarios", "Documentários", 0xFFD6B4FF, 500,
                    "document|ciencia|natureza|conhecimento|historia",
                    "discovery|history|nat ?geo|national geographic|animal planet|investigation|\\bid\\b|smithsonian|curiosity|\\bh2\\b|love nature|discovery turbo|\\bdocs?\\b"),
            new Bucket("variedades", "Variedades", 0xFFFFD86B, 700,
                    "variedad|entreten|musica|relig|lifestyle|culinaria|gospel|catolic|evangel",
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

    /** "Disney+ 01", "Max 03", "Prime Video 02": sinais que os serviços de streaming abrem para jogos ao vivo. */
    private static final Pattern EVENTS = Pattern.compile("^(?:disney|(?:hbo )?max|prime video|apple tv|paramount|netflix) ?\\+?(?: mosaico$| tenis| ?\\d)");
    private static final Pattern LOOPS = Pattern.compile("^24 ?h");
    private static final List<String> BY_NAME = Arrays.asList("esportes", "noticias", "infantil", "documentarios"), WIDE = Arrays.asList("abertos", "variedades", "filmes");

    private static String bucketOf(String categoryName, boolean adult, String channelName) {
        if (adult) return ADULT;
        String cat = fold(categoryName), name = fold(channelName);
        if (has(name, "copinha") || EVENTS.matcher(name).find() && !LOOPS.matcher(cat).find()) return "esportes";
        String byCat = null, byName = null;
        if (!cat.isEmpty() && !GENERIC.matcher(cat).matches())
            for (Bucket b : BUCKETS) if (b.category != null && b.category.matcher(cat).find()) { byCat = b.id; break; }
        for (Bucket b : BUCKETS) if (b.name != null && b.name.matcher(name).find()) { byName = b.id; break; }
        if ("infantil".equals(byName) && has(name, "radio")) byName = null;
        // O nome vale mais que uma categoria ampla (SporTV dentro de "GLOBO", Central Kids dentro de "24 HORAS - COLEÇÃO").
        boolean byChannel = BY_NAME.contains(byName) && (byCat == null || WIDE.contains(byCat))
                || "esportes".equals(byCat) && "filmes".equals(byName) || "reality".equals(byCat) && "infantil".equals(byName);
        String found = byChannel ? byName : byCat != null ? byCat : byName != null ? byName : OTHER;
        // Os painéis põem desenho adulto e seriado na categoria infantil.
        return "infantil".equals(found) && !Catalog.forKids(name) ? "reality" : found;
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

    /** "Cidade=apelidos:marcas da afiliada". */
    private static final class City {
        final String name; final String[] aliases, brands;
        City(String text) {
            String[] parts = text.split(":"), own = parts[0].split("=");
            name = own[0]; aliases = Arrays.copyOfRange(own, 1, own.length); brands = Arrays.copyOfRange(parts, 1, parts.length);
        }
    }

    private static final class State {
        final String uf, name; final String[] names; final City[] cities;
        /** A primeira cidade é a capital. */
        State(String uf, String name, String names, String... cities) {
            this.uf = uf; this.name = name; this.names = (names + "," + uf.toLowerCase(Locale.ROOT)).split(",");
            this.cities = new City[cities.length];
            for (int i = 0; i < cities.length; i++) this.cities[i] = new City(cities[i]);
        }
    }

    /** Estados e cidades das afiliadas, igual a public/shared/channels.js. */
    private static final State[] STATES = {
            new State("AM", "Amazonas", "amazonas", "Manaus=manaus:rede amazonica:acritica:a critica", "Coari=coari", "Humaitá=humaita", "Itacoatiara=itacoatiara", "Manacapuru=manacapuru", "Parintins=parintins"),
            new State("PA", "Pará", "para", "Belém=belem:liberal", "Altamira=altamira", "Castanhal=castanhal", "Marabá=maraba", "Paragominas=paragominas", "Parauapebas=parauapebas", "Redenção=redencao", "Santarém=santarem:tapajos"),
            new State("AC", "Acre", "acre", "Rio Branco=rio branco:rede amazonica", "Cruzeiro do Sul=cruzeiro do sul"),
            new State("RO", "Rondônia", "rondonia", "Porto Velho=porto velho:rede amazonica:sic", "Ji-Paraná=ji parana", "Ariquemes=ariquemes", "Cacoal=cacoal", "Guajará-Mirim=guajara mirim", "Vilhena=vilhena"),
            new State("RR", "Roraima", "roraima", "Boa Vista=boa vista:rede amazonica:imperial", "Rorainópolis=rorainopolis"),
            new State("AP", "Amapá", "amapa", "Macapá=macapa:rede amazonica:equinocio"),
            new State("TO", "Tocantins", "tocantins", "Palmas=palmas", "Gurupi=gurupi", "Araguaína=araguaina"),
            new State("BA", "Bahia", "bahia", "Salvador=salvador:aratu:itapoan", "Itabuna=itabuna:santa cruz:cabralia", "Vitória da Conquista=vitoria da conquista:tv sudoeste", "Feira de Santana=feira de santana:subae", "Juazeiro=juazeiro:sao francisco", "Barreiras=barreiras:tv oeste"),
            new State("PE", "Pernambuco", "pernambuco", "Recife=recife:globo nordeste:guararapes", "Petrolina=petrolina=grande rio", "Caruaru=caruaru:asa branca"),
            new State("CE", "Ceará", "ceara", "Fortaleza=fortaleza:verdes mares:verde mares:jangadeiro", "Juazeiro do Norte=juazeiro do norte=cariri"),
            new State("MA", "Maranhão", "maranhao", "São Luís=sao luis=sao luiz:mirante:difusora:imperial", "Imperatriz=imperatriz", "Balsas=balsas", "Caxias=caxias=cocais"),
            new State("PI", "Piauí", "piaui", "Teresina=teresina:antena 10:clube:cidade verde", "Floriano=floriano:alvorada"),
            new State("RN", "Rio Grande do Norte", "rio grande do norte", "Natal=natal:inter tv cabugi:tropical:ponta negra", "Mossoró=mossoro=costa branca"),
            new State("PB", "Paraíba", "paraiba", "João Pessoa=joao pessoa:cabo branco:tambau:miramar:arapuan:correio", "Campina Grande=campina grande:tv paraiba"),
            new State("AL", "Alagoas", "alagoas", "Maceió=maceio:pajucara:ponta verde"),
            new State("SE", "Sergipe", "sergipe", "Aracaju=aracaju:atalaia"),
            new State("GO", "Goiás", "goias", "Goiânia=goiania:anhanguera", "Anápolis=anapolis", "Catalão=catalao", "Itumbiara=itumbiara", "Jataí=jatai", "Luziânia=luziania", "Rio Verde=rio verde", "Porangatu=porangatu"),
            new State("MT", "Mato Grosso", "mato grosso", "Cuiabá=cuiaba=cuaiba:centro america:cidade verde", "Juara=juara", "Juína=juina", "Rondonópolis=rondonopolis", "Sinop=sinop", "Tangará da Serra=tangara"),
            new State("MS", "Mato Grosso do Sul", "mato grosso do sul", "Campo Grande=campo grande:morena", "Corumbá=corumba", "Ponta Porã=ponta pora"),
            new State("DF", "Distrito Federal", "distrito federal", "Brasília=brasilia"),
            new State("SP", "São Paulo", "sao paulo", "São Paulo=sao paulo", "Campinas=campinas", "Santos=santos=vale do paraiba:tribuna:vtv", "Ribeirão Preto=ribeirao:sbt rp:thathi", "São José do Rio Preto=rio preto=sjrp:tem sao jose", "Bauru=bauru", "São Carlos=sao carlos:eptv central", "Mogi das Cruzes=mogi:diario", "São José dos Campos=sao jose dos campos=sjc=s jose:vanguarda", "Taubaté=taubate", "Sorocaba=sorocaba", "Itapetininga=itapetininga", "Araçatuba=aracatuba", "Presidente Prudente=presidente prudente=fronteira", "Jaú=jau:sbt central", "Interior=paulista=interior sp"),
            new State("RJ", "Rio de Janeiro", "rio de janeiro,rio", "Rio de Janeiro=rio de janeiro", "Resende=resende=rio sul", "Cabo Frio=cabo frio=alto litoral=inter litoral", "Nova Friburgo=nova friburgo=serra mar", "Campos dos Goytacazes=campos dos goytacazes=planicie=planice"),
            new State("MG", "Minas Gerais", "minas gerais,minas", "Belo Horizonte=belo horizonte=bh:alterosa", "Uberlândia=uberlandia:vitoriosa:paranaiba:integracao", "Uberaba=uberaba", "Araxá=araxa", "Ituiutaba=ituiutaba", "Juiz de Fora=juiz de", "Divinópolis=divinopolis", "Varginha=varginha=sul de minas=sul minas", "Governador Valadares=governador valadares:inter tv dos vales", "Montes Claros=montes claros=grande minas"),
            new State("ES", "Espírito Santo", "espirito santo", "Vitória=vitoria", "Cachoeiro de Itapemirim=cachoeiro=gazeta sul", "Linhares=linhares=gazeta norte", "Colatina=colatina=gazeta noroeste"),
            new State("PR", "Paraná", "parana", "Curitiba=curitiba:rpc:ric:rede massa", "Cascavel=cascavel", "Maringá=maringa", "Londrina=londrina", "Foz do Iguaçu=foz", "Guarapuava=guarapuava", "Paranavaí=paranavai", "Ponta Grossa=ponta grossa:sbt pg"),
            new State("SC", "Santa Catarina", "santa catarina", "Florianópolis=florianopolis=floripa:nsc:ndtv:scc:barriga verde", "Blumenau=blumenau", "Chapecó=chapeco", "Criciúma=criciuma", "Joinville=joinville"),
            new State("RS", "Rio Grande do Sul", "rio grande do sul", "Porto Alegre=porto alegre:rbs", "Rio Grande=rio grande", "Caxias do Sul=caxias do sul", "Pelotas=pelotas", "Bagé=bage", "Cruz Alta=cruz alta", "Passo Fundo=passo fundo", "Santa Maria=santa maria", "Santa Rosa=santa rosa", "Uruguaiana=uruguaiana", "Santa Cruz do Sul=santa cruz do sul=rbs tv santa cruz=rbs tv dos vales"),
    };

    private static State state(String uf) {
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
    private static final Pattern AFFILIATE = Pattern.compile("^(rbs|nsc|rpc|eptv|inter tv|rede amazonica|anhanguera|(?:tv|tva) anhanguera|(?:tv )?(?:grande rio|sao francisco)|tv (subae|sudoeste|tapajos|anhanguera|morena|centro america|integracao|liberal|bahia|verdes? mares|cabo branco|paraiba|sergipe|mirante|rio sul|vanguarda|fronteira|tem|gazeta es|tribuna|asa branca|alvorada|clube|oeste|santa cruz)|diario$)\\b");

    static String fold(String s) {
        return Rx.all(Titles.norm(s).replace("&", " e "), "[^a-z0-9+]+", " ").trim();
    }

    /** Maratona de um programa só: "24h Bob Esponja bx", "Bob Esponja 24HRS" e "[24H] Bob Esponja" são o mesmo canal. */
    private static final Pattern LOOP_MARK = Rx.ci("[\\[(]?\\b24 ?(?:h(?:s|rs?|oras)?)\\b[\\])]?(?: ?-)?");

    private static boolean isLoop(String name, String category) {
        return LOOP_MARK.matcher(name).find() || LOOPS.matcher(fold(category)).find() && Logos.channel(name) == null;
    }

    /** Lugar reservado para jogo, ainda sem transmissão: "(08)", "SEM EVENTO". */
    private static final Pattern EMPTY_SLOT = Rx.ci("^\\s*(?:\\(\\d+\\)[\\s*]*|sem evento.*)$");

    /** "LifetimeFHD" → "Lifetime FHD" */
    static String unglued(String name) {
        if (name == null) return "";
        name = Rx.first(Rx.first(Rx.first(name, "ANHAGUERA", "ANHANGUERA"), "(?i)anhaguera", "Anhanguera"), "(?i)portugall", "Portugal").replace("CineMA", "Cinema");
        return Rx.first(Rx.first(name, "(?i)\\b(inter)(tv)\\b", "$1 $2"), "([a-z])(?=(?:FHD|UHD|HD)\\b)", "$1 ");
    }

    /** "Globo Rio HD * (RJ)" → "Globo Rio (RJ) HD" */
    private static String qualityLast(String name) {
        return Rx.first(name, "(?i)\\b((?:UHD|4K|FHD|HD|SD)\\d?)\\b[\\s*]*((?:[\\[(][^\\])]*[\\])][\\s*]*)+)$", "$2 $1");
    }

    /** Fim do nome, com ou sem a qualidade. */
    private static final String END = "(?= (?:4k|uhd|fhd|hd|sd)\\b|$)";
    /** O mesmo canal com nomes diferentes: "TC ACTION 4K" é o Telecine Action, "ESPN 01" é a ESPN. */
    private static final String[][] SAME = {
            {"^(?:br|brasil) +", ""}, {"^(?:tv )?record *tv\\b", "record"}, {"^(?:tv )?globo *tv\\b", "globo"}, {"^rbstv\\b", "rbs tv"}, {"^inter (?=cabugi|dos vales)", "inter tv "}, {"^tem (?=bauru|sorocaba)", "tv tem "}, {"^tv vaguarda\\b", "tv vanguarda"}, {"^(?:mg|rd) (?=tv )", ""}, {"^(?:canal|tv) futura\\b", "futura"},
            {"^(espn|sportv) 0?1\\b", "$1"}, {"^premiere 0?1(?: clubes)?\\b", "premiere clubes"}, {"^jp news\\b", "jovem pan news"},
            {"^tc (?=action|cult|fun|pipoca|premiu|touch)", "telecine "}, {"^telecine premiun\\b", "telecine premium"}, {"^mega pix\\b", "megapix"}, {"^hbo (?:extreme|xtream)\\b", "hbo xtreme"}, {"^hbo plus\\b", "hbo+"},
            {"^warner channel\\b", "warner"}, {"^universal channel\\b", "universal tv"}, {"^(?:canal sony|sony channel)\\b", "sony"}, {"^history channel\\b", "history"}, {"^discovery h e h\\b", "discovery home e health"},
            {"^canal goat\\b", "goat"}, {"^(meio norte|furacao)" + END, "rede $1"}, {"^fish" + END, "fish tv"}, {"^agro ?brasil" + END, "agro brasil tv"},
    };

    static String[] identity(String name) {
        String text = Rx.first(fold(qualityLast(unglued(name))), " ?\\+ ?(?=\\d)", "+ ");
        text = Rx.first(Rx.all(text, "\\bh 26(?=[45])", "h26"), " (?:alt|bkp|backup)$", "");
        for (String[] alias : SAME) text = Rx.first(text, alias[0], alias[1]);
        Matcher m = IDENTITY.matcher(text);
        String q = "", fam = text;
        if (m.matches()) { fam = m.group(1); q = "4k".equals(m.group(2)) ? "4K" : m.group(2).toUpperCase(Locale.ROOT); if (q.equals("UHD")) q = "4K"; }
        fam = Rx.all(Rx.all(fam, "\\b(h26[45][0-9]*|hevc|\\d+fps|fps|1080p|720p|alt|backup|bkp|bx|op[0-9]+|o[0-9])\\b", " "), "\\s+", " ");
        fam = Rx.all(fam, "\\b0(?=\\d\\b)", "").trim();
        fam = Rx.first(Rx.first(Rx.first(Rx.first(Rx.first(fam, "^tv globo\\b", "globo"), "^globo tv\\b", "globo"), "^record tv\\b", "record"), "^band tv\\b", "band"), "^sbt tv\\b", "sbt");
        return new String[]{fam, q};
    }

    static int rank(String q) {
        if (q == null) return 0;
        switch (q) { case "4K": return 4; case "FHD": return 3; case "HD": return 2; case "SD": return 1; default: return 0; }
    }

    private static boolean has(String text, String alias) { return (" " + text + " ").contains(" " + alias + " "); }

    /** Afiliadas da Record que podem vir sem a marca no título. */
    private static final Pattern RECORD_AFFILIATE = Pattern.compile("^(?:tv )?(?:thathi|correio|guararapes|pajucara|atalaia|antena 10|tropical|cidade fortaleza|cidade sao luis|vitoria|equinocio|sic tv|imperial|ric|ndtv)\\b");

    static boolean premium(String name) { return has(fold(name), "premium"); }

    static boolean premium(Channel channel) {
        if (premium(channel.name)) return true;
        for (String category : channel.serverCategories) if (premium(category)) return true;
        return false;
    }

    private static final Pattern THEMES = Pattern.compile("\\b(news|novelas|kids|show|cinema|crianca|informacao|saudade|series|silvio santos|tvzyn)\\b");

    /** "SBT Cinema" e "SBT Novelas" são outros canais da emissora e aparecem dentro dela; a SBT News fica em Notícias. */
    private static String themedBy(String family) { return Rx.m(family, "^sbt\\b.*") && !has(family, "news") ? "b:sbt" : null; }

    /** Emissora aberta com afiliadas regionais (globo, sbt, record, band) ou null. */
    static String broadcaster(String family) {
        if (has(family, "copinha") || has(family, "ragnarok") || has(family, "radio") || has(family, "portugal")) return null;
        if (has(family, "redetv") || has(family, "rede tv")) return "redetv";
        // A TV Gazeta do Espírito Santo é da Globo; a de São Paulo é uma rede própria.
        if (Rx.m(family, "^(?:tv )?gazeta\\b.*")) return Rx.m(family, ".*\\b(?:es|espirito santo|vitoria|sul|norte|noroeste)\\b.*") ? "globo" : "gazeta";
        if (Rx.m(family, "^(?:tv )?(aratu|jangadeiro|tambau|cidade verde|ponta verde)\\b.*") || has(family, "sbt") && !THEMES.matcher(family).find()) return "sbt";
        if (!has(family, "news") && !has(family, "ilha") && (RECORD_AFFILIATE.matcher(family).find()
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

    /** O que sobra sem a rede e o estado: "tv globo minas" → "", "inter tv interior rj" → "inter interior". */
    private static String bare(String family, State st) {
        String text = " " + family + " ";
        if (st != null) for (String name : st.names) text = Rx.first(text, " " + name + " ", " ");
        text = Rx.all(text, "\\b(?:globo|sbt|record(?:tv)?|band|redetv|rede|tva?|cultura|brasil|gazeta|nacional|capital|local|d[aeo]s?)\\b", " ");
        return Rx.all(text, " +", " ").trim();
    }

    /** Tamanho da maior destas palavras que aparece no nome, se passar de `best`. */
    private static int longest(String family, String[] words, int best) {
        for (String word : words) if (word.length() > best && has(family, word)) best = word.length();
        return best;
    }

    /** Estado, cidade e estação de uma afiliada; `main` = a da capital (ou o sinal nacional). */
    static final class Place {
        final String uf, city, station; final boolean main;
        private Place(String uf, City city, String station, boolean main) {
            this.uf = uf; this.city = city == null ? "" : city.name; this.station = city == null ? station : city.name; this.main = main;
        }
    }

    static Place place(String family) {
        State st = null; int best = 0;
        for (State s : STATES) {
            for (String name : s.names) if (name.length() > 3 && name.length() > best && has(family, name)) { best = name.length(); st = s; }
            for (City c : s.cities) { int size = longest(family, c.aliases, best); if (size > best) { best = size; st = s; } }
        }
        for (int i = 0; st == null && i < STATES.length; i++) if (longest(family, STATES[i].names, 0) > 0) st = STATES[i];
        if (st == null) for (State s : STATES) for (City c : s.cities) { int size = longest(family, c.brands, best); if (size > best) { best = size; st = s; } }
        String rest = bare(family, st);
        if (st == null) return new Place(null, null, rest, rest.isEmpty());
        City city = null; best = 0;
        for (City c : st.cities) { int size = longest(family, c.aliases, best); if (size > best) { best = size; city = c; } }
        // Só a marca, sem mais nada: "TV Tribuna" é a de Santos; "NSC TV Centro-Oeste" não é a de Florianópolis.
        if (city == null) for (City c : st.cities) for (String brand : c.brands) if (has(family, brand) && bare(brand, st).equals(rest)) city = c;
        if (city == null && rest.isEmpty()) city = st.cities[0];
        return new Place(st.uf, city, rest, city == st.cities[0]);
    }

    private static final Place NOWHERE = new Place(null, null, "", false);

    /** "Santos · SP"; só o estado quando a cidade não é conhecida ou tem o nome dele. */
    static String placeLabel(Variant v) {
        String region = v.at.uf == null ? "" : regionLabel(v.at.uf);
        return v.at.city.isEmpty() || v.at.city.equals(region) ? region : v.at.city + " · " + v.at.uf;
    }

    // ---------------------------------------------------------------- modelo

    public static final class Variant {
        public final Item item;
        public final String quality; // 4K, FHD, HD, SD ou ""
        public final int rank;
        final Place at;               // estado e cidade da afiliada
        public final String uf;       // null = nacional
        final String category;
        final boolean hevc;
        Variant(Item item, String quality, Place at, String category) {
            this.item = item; this.quality = quality; this.rank = rank(quality); this.at = at; this.uf = at.uf;
            this.category = category;
            this.hevc = Rx.m(fold(item.name), ".*\\b(h ?265|hevc)\\b.*");
        }
    }

    public static final class Channel {
        public final String key;
        public String name, bucket;
        public final boolean broadcaster;
        boolean loop;           // maratona de um programa só
        String network;         // canal temático: a emissora em que ele aparece
        final List<Channel> themes = new ArrayList<>(); // canais temáticos desta emissora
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
            filtered.loop = loop;
            filtered.serverCategories.add(category);
            for (Variant variant : variants) if (category.equals(variant.category)) filtered.variants.add(variant);
            return filtered.variants.isEmpty() ? null : filtered;
        }

        public List<String> regions() {
            List<String> out = new ArrayList<>();
            for (Variant v : variants) { String r = v.uf == null ? "" : v.uf; if (!out.contains(r)) out.add(r); }
            return out;
        }

        /** Versões do sinal principal da região (o da capital); as outras afiliadas ficam em regionalAffiliates. */
        List<Variant> inRegion(String uf) {
            if (!broadcaster) return variants;
            List<String> regions = regions();
            String want = variants.get(0).uf;
            for (String r : new String[]{uf == null ? "" : uf, "", "SP", "RJ"}) if (regions.contains(r)) { want = r; break; }
            List<Variant> all = new ArrayList<>(), out = new ArrayList<>();
            for (Variant v : variants) if (eq(v.uf, want)) { all.add(v); if (v.at.main) out.add(v); }
            if (out.isEmpty()) for (Variant v : all) if (v.at.station.equals(all.get(0).at.station)) out.add(v);
            return out;
        }
    }

    /** Ordem alfabética do português: "Pará" vem antes de "Paraíba". */
    private static final Collator BY_LETTER = Collator.getInstance(new Locale("pt", "BR"));

    static String macroRegion(String uf) {
        if (uf == null || uf.isEmpty()) return "Nacional";
        if ("SP RJ MG ES".contains(uf) && uf.length() == 2) return "Sudeste";
        if ("PR SC RS".contains(uf) && uf.length() == 2) return "Sul";
        if ("MA PI CE RN PB PE AL SE BA".contains(uf) && uf.length() == 2) return "Nordeste";
        if ("AC AP AM PA RO RR TO".contains(uf) && uf.length() == 2) return "Norte";
        if ("GO MT MS DF".contains(uf) && uf.length() == 2) return "Centro-Oeste";
        return "Sem região informada";
    }

    /** Linha da aba de regiões de uma emissora: uma região com as afiliadas dela ou os canais temáticos. */
    static final class Group {
        final String name;
        final List<String> states = new ArrayList<>();
        final List<Channel> channels = new ArrayList<>();
        Group(String name) { this.name = name; }

        String total() { return channels.size() + (channels.size() == 1 ? " canal" : " canais"); }
    }

    static List<Group> groups(Channel network) {
        List<Group> out = new ArrayList<>();
        for (String region : new String[]{"Sudeste", "Sul", "Nordeste", "Norte", "Centro-Oeste", "Nacional", "Sem região informada"}) {
            Group group = new Group(region);
            for (String uf : network.regions()) if (region.equals(macroRegion(uf))) {
                if (!uf.isEmpty()) group.states.add(uf);
                group.channels.addAll(regionalAffiliates(network, uf));
            }
            if (!group.channels.isEmpty()) out.add(group);
        }
        if (!network.themes.isEmpty()) {
            Group themed = new Group("Canais temáticos");
            themed.channels.addAll(network.themes);
            out.add(themed);
        }
        return out;
    }

    /** "6 regiões · 8 canais temáticos" */
    static String reach(Channel network) {
        Set<String> regions = new HashSet<>();
        for (String uf : network.regions()) regions.add(macroRegion(uf));
        int n = regions.size(), themes = network.themes.size();
        return n + (n == 1 ? " região" : " regiões") + (themes == 0 ? "" : " · " + themes + (themes == 1 ? " canal temático" : " canais temáticos"));
    }

    private static final String[] PLACE_WORDS = {"TV", "São", "Rio", "Cidade", "Amazônica", "América", "Integração", "Planície", "Tapajós", "Tambaú"};
    private static final Pattern OWN_NAME = Pattern.compile("^(?:TV|RBS TV|NSC TV|RPC|EPTV|Inter TV|Rede) (?!Globo$)");
    private static final Pattern ANY_CASE_CODE = Pattern.compile(" ([A-Za-z]{2})$"), JUST_NETWORK = Rx.ci("^(?:TV )?(?:Globo|SBT|Band|Record(?: ?TV)?|Rede ?TV!?|Cultura|Gazeta)$");

    /** "Globo RJ - TV Rio Sul" → "TV Rio Sul"; "Globo Florianopolis" → "Globo Florianópolis" */
    private static String stationName(Variant v) {
        String name = Rx.all(cleanName(v.item.name), "(?i)\\s*[\\[(](?:[^()\\[\\]]*-)?(?:[a-z]{1,2}|local)[\\])]", "");
        name = Rx.first(name, "(?i)^((?:TV )?(?:Globo|SBT|Band|Record(?: TV)?)) (?!TV\\b)[a-z]{2} (?:- )?(?=\\S)", "$1 ");
        name = Rx.first(name, "(?i)^(?:TV )?Globo (?=(?:TV|RBS|RPC|NSC|EPTV|Inter TV|Rede)\\b)", "");
        for (String word : PLACE_WORDS) name = spelled(name, word);
        if (!v.at.city.isEmpty()) name = spelled(name, v.at.city);
        if (v.uf == null) return name;
        name = spelled(name, regionLabel(v.uf));
        Matcher code = ANY_CASE_CODE.matcher(name);
        if (!code.find() || !code.group(1).equalsIgnoreCase(v.uf)) return name;
        String bare = name.substring(0, code.start());
        return JUST_NETWORK.matcher(bare).find() ? bare + " " + v.uf : bare;
    }

    /** Escreve a palavra do jeito certo onde ela aparece sem acento ou com outra caixa. */
    private static String spelled(String name, String word) {
        String plain = Titles.norm(name);
        if (plain.length() != name.length()) return name;
        Matcher m = Rx.p("(^|[^a-z])" + Titles.norm(word) + "(?![a-z])").matcher(plain);
        return m.find() ? name.substring(0, m.end(1)) + word + name.substring(m.end()) : name;
    }

    /** Entre os nomes do mesmo sinal, vale o da própria afiliada com a cidade: "TV Tribuna Santos" antes de "Globo Tribuna". */
    private static int nameScore(String name, Variant v) {
        return (OWN_NAME.matcher(name).find() ? 2 : 0) + (!v.at.city.isEmpty() && name.contains(v.at.city) ? 1 : 0);
    }

    /** Uma entrada por afiliada do estado, com as qualidades dela; a da capital vem primeiro. */
    static List<Channel> regionalAffiliates(Channel network, String uf) {
        Map<String, Channel> stations = new LinkedHashMap<>();
        for (Variant v : network.variants) {
            if (!eq(v.uf, uf)) continue;
            Channel station = stations.get(v.at.station);
            String name = stationName(v);
            if (station == null) {
                station = new Channel(network.key, name, network.bucket, true);
                station.number = network.number;
                stations.put(v.at.station, station);
            } else if (nameScore(name, v) > nameScore(station.name, v)) station.name = name;
            if (missingLogo(station.logo) && !missingLogo(v.item.image)) station.logo = v.item.image;
            station.variants.add(v);
        }
        List<Channel> out = new ArrayList<>(stations.values());
        for (Channel station : out) if (missingLogo(station.logo)) station.logo = network.logo;
        Collections.sort(out, (a, b) -> {
            int main = Boolean.compare(b.variants.get(0).at.main, a.variants.get(0).at.main);
            return main != 0 ? main : BY_LETTER.compare(a.name, b.name);
        });
        return out;
    }

    private static boolean missingLogo(String logo) { return logo == null || logo.trim().isEmpty(); }

    /** O painel guarda a TV Gazeta de São Paulo na pasta da Globo, com o logo da Globo. */
    private static boolean borrowedLogo(Channel ch, Variant v) { return ch.broadcaster && !"b:globo".equals(ch.key) && has(fold(v.category), "globo"); }

    static boolean eq(String a, String b) { return a == null ? b == null || b.isEmpty() : a.equals(b); }

    public static final class Lineup {
        public final List<Channel> all = new ArrayList<>();               // por número
        public final Map<String, List<Channel>> byBucket = new LinkedHashMap<>();
        public final Map<String, Channel> byKey = new HashMap<>();
        private final Map<String, Channel> byItem = new HashMap<>();     // cada versão → o canal dela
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

        /** A lista em que o canal aparece, para trocar com cima e baixo. */
        List<Channel> around(Channel ch) {
            Channel host = byKey.get(ch.network);
            return host == null ? bucket(ch.bucket) : host.themes;
        }

        /** Canais favoritos da conta, o mais recente primeiro: qualquer versão guardada marca o canal inteiro. */
        List<Channel> favorites(Context c, boolean adult) {
            Set<Channel> out = new LinkedHashSet<>();
            for (Item saved : Store.favorites(c, true)) {
                Channel ch = byItem.get(saved.id);
                if (ch != null && (adult || !ADULT.equals(ch.bucket))) out.add(ch);
            }
            return new ArrayList<>(out);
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
        Lineup ready = l;
        new Handler(Looper.getMainLooper()).post(() -> adoptOldFavorites(c, ready));
        return l;
    }

    // ---------------------------------------------------------------- favoritos (na conta: valem no site e nas TVs)

    /** Filtro e afiliada regional mostram só parte das versões: o favorito vale para o canal inteiro. */
    private static List<Variant> allVersions(Channel ch) {
        Lineup l = current;
        Channel whole = l == null ? null : l.byKey.get(ch.key);
        return whole == null ? ch.variants : whole.variants;
    }

    static boolean isFavorite(Context c, Channel ch) {
        for (Variant v : allVersions(ch)) if (Store.isFavorite(c, "live", v.item.id)) return true;
        return false;
    }

    /** Guarda a versão que toca agora ou, se o canal já é favorito, tira todas as guardadas. Devolve o novo estado. */
    static boolean toggleFavorite(Context c, Channel ch) {
        boolean saved = isFavorite(c, ch);
        if (saved) for (Variant v : allVersions(ch)) Store.removeFavorite(c, "live:" + v.item.id);
        else {
            Item it = asItem(c, ch);
            if (it.image != null && it.image.startsWith(ImageLoader.ASSET)) it.image = null; // logo embutido só existe neste app
            Store.addFavorite(c, it);
        }
        return !saved;
    }

    /** Até a versão 4.8 os favoritos ficavam só no aparelho: passam uma vez para a conta. */
    private static void adoptOldFavorites(Context c, Lineup l) {
        Prefs p = prefs(c);
        List<String> keys = p.list("fav");
        if (keys.isEmpty() || Api.user() == null) return;
        Collections.reverse(keys);
        for (String key : keys) {
            Channel ch = l.byKey.get(key);
            if (ch != null && !isFavorite(c, ch)) toggleFavorite(c, ch);
        }
        p.putList("fav", Collections.emptyList());
    }

    private static final String[] PRIORITY = {
            "^(tv )?globo\\b(?!.*\\b(news|portugal)\\b)", "^sbt\\b(?!.*\\bnews\\b)", "^record\\b(?!.*\\b(news|ragnarok)\\b)", "^band\\b(?!.*\\b(sports?|news)\\b)", "^rede ?tv", "^(tv )?cultura", "^tv brasil", "^(tv )?gazeta",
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
        Map<String, String> famOf = new HashMap<>(), joined = new HashMap<>();
        List<Object[]> sources = new ArrayList<>();
        for (Category cat : s.adult) for (Item it : s.items(cat)) sources.add(new Object[]{it, cat, true});
        for (Category cat : s.categories) for (Item it : s.items(cat)) sources.add(new Object[]{it, cat, false});
        Set<String> seenIds = new HashSet<>();
        for (Object[] src : sources) {
            Item it = (Item) src[0]; Category cat = (Category) src[1]; boolean adult = (Boolean) src[2];
            if (EMPTY_SLOT.matcher(it.name).find() || !seenIds.add(it.id)) continue;
            boolean loop = !adult && isLoop(it.name, cat.name);
            String[] id = identity(loop ? LOOP_MARK.matcher(it.name).replaceFirst(" ") : it.name);
            String fam = id[0], q = id[1];
            String bucket = bucketOf(cat.name, adult, it.name);
            String brand = adult || loop || "esportes".equals(bucket) || "noticias".equals(bucket)
                    || "infantil".equals(bucket) ? null : broadcaster(fam);
            Place at = brand == null ? NOWHERE : place(fam);
            String key;
            String display;
            if (brand != null) { key = "b:" + brand; display = broadcasterLabel(brand); bucket = "abertos"; }
            else if (!group) { key = "i:" + it.id; display = cleanName(it.name); }
            else {
                // "Bey Blade" e "Beyblade" são o mesmo canal: vale a primeira grafia.
                key = (adult ? "a:" : loop ? "h:" : "c:") + fam;
                String tight = key.replace(" ", ""), first = joined.get(tight);
                if (first == null) joined.put(tight, key); else key = first;
                display = adult ? cleanName(it.name) : loop ? prettyName(it.name, fam) : plainNumber(prettyName(it.name, fam));
            }
            Channel ch = map.get(key);
            if (ch == null) {
                ch = new Channel(key, display, bucket, brand != null);
                ch.loop = loop;
                ch.network = brand == null && !loop && "abertos".equals(bucket) ? themedBy(fam) : null;
                map.put(key, ch);
                famOf.put(key, fam);
            } else if ("reality".equals(ch.bucket)) ch.bucket = bucket; // a mesma maratona também vem em "24 Horas - Coleção", sem assunto
            String category = CategoryNames.clean(cat.name);
            ch.variants.add(new Variant(it, q, at, category));
            ch.serverCategories.add(category);
            if (at.uf != null && !out.regions.contains(at.uf)) out.regions.add(at.uf);
        }
        // Logo, ordem das versões e número fixo.
        Map<String, List<Channel>> buckets = new LinkedHashMap<>();
        Map<String, String> sortName = new HashMap<>(map.size() * 2); // calculado uma vez por canal, não a cada comparação
        Comparator<Channel> byName = (x, y) -> sortName.get(x.key).compareTo(sortName.get(y.key));
        for (Bucket b : BUCKETS) buckets.put(b.id, new ArrayList<>());
        for (Channel ch : map.values()) {
            Collections.sort(ch.variants, (a, b) -> b.rank != a.rank ? b.rank - a.rank : (a.hevc == b.hevc ? 0 : a.hevc ? 1 : -1));
            String logo = ADULT.equals(ch.bucket) ? null : Logos.channel(ch.broadcaster ? ch.name : ch.variants.get(0).item.name);
            if (logo == null) for (Variant v : ch.variants) if (!missingLogo(v.item.image) && !borrowedLogo(ch, v)) { logo = v.item.image; break; }
            ch.logo = logo;
            sortName.put(ch.key, natural(fold(ch.name)));
            Channel host = map.get(ch.network);
            (host == null ? buckets.get(ch.bucket) : host.themes).add(ch);
        }
        int next = 1;
        // Numeração na ordem das faixas (Abertos 101, Notícias 201... Esportes 601), não na ordem da lista.
        List<Bucket> byBase = new ArrayList<>(Arrays.asList(BUCKETS));
        Collections.sort(byBase, (x, y) -> x.base - y.base);
        for (Bucket b : byBase) {
            List<Channel> l = buckets.get(b.id);
            Map<String, Integer> rankOf = new HashMap<>(l.size() * 2);
            for (Channel ch : l) rankOf.put(ch.key, ADULT.equals(b.id) ? (premium(ch) ? 0 : 1) : priority(famOf.get(ch.key)));
            Collections.sort(l, (x, y) -> {
                int px = rankOf.get(x.key), py = rankOf.get(y.key);
                return px != py ? px - py : byName.compare(x, y);
            });
            // Os temáticos ficam fora da lista do assunto, com número, busca e favorito próprios.
            List<Channel> every = new ArrayList<>(l);
            for (Channel ch : l) { Collections.sort(ch.themes, byName); every.addAll(ch.themes); }
            int number = Math.max(b.base + 1, next);
            for (Channel ch : every) {
                ch.number = number++;
                out.byKey.put(ch.key, ch);
                for (Variant v : ch.variants) out.byItem.put(v.item.id, ch);
            }
            if (!every.isEmpty()) next = number;
            out.all.addAll(every);
        }
        for (Bucket b : BUCKETS) out.byBucket.put(b.id, buckets.get(b.id));
        Collections.sort(out.regions, (a, b) -> BY_LETTER.compare(regionLabel(a), regionLabel(b)));
        return out;
    }

    /**
     * Nome com a grafia da marca quando o logo é exatamente deste canal ("CARTOON NETWORK" →
     * "Cartoon Network"; "SPORTV 4" continua como veio, pois o logo é do SporTV).
     */
    static String prettyName(String raw, String family) {
        String logo = Logos.channel(raw);
        if (logo == null) return cleanName(raw);
        String service = Logos.platformOf(logo);
        if (service != null) return service + " " + SERVICE.matcher(cleanName(raw)).replaceFirst("");
        String file = Rx.all(logo.substring(logo.lastIndexOf('/') + 1).replace(".png", "").replace(" Logo", "")
                .replace("SBT-NEWS", "SBT News").replace("HBO2", "HBO 2").replace(" Series", " Séries"), "^SporTV(\\d)$", "SporTV $1");
        String a = fold(file).replace(" ", ""), b = family.replace(" ", "");
        return a.equals(b) ? file : cleanName(raw);
    }

    private static final Pattern SERVICE = Rx.ci("^(?:disney|(?:hbo )?max|prime video|apple tv|paramount|netflix) ?\\+? ?");

    /** "ESPN 02" → "ESPN 2" (nas maratonas fica: "T01 a 04") */
    private static String plainNumber(String name) { return Rx.first(name, " 0(?=[1-9](?: |$))", " "); }

    /** Os painéis mandam nomes sem acento e siglas em minúsculas: "Sbt Crianca" → "SBT Criança". */
    private static final Map<String, String> ACCENTED = new HashMap<>();
    static {
        for (String word : ("AMC BTV CMTV CNBC CNN DAZN MCM MTV PFC RTP SBT SIC TLC TV TVE TVI Açores África agrícolas além alguém alienígena alienígenas amanhã América área ascensão ausência bárbaros bíblicos caça café câmara capitão Cazé Cecília cérebro Cícero ciência clássico clássicos comédia criança diário "
                + "extraordinária família fantástico férias força fúria galáxia Galvão heróis histórias império incrível informação invencível justiça maldição mercenários mistério notícias pânico pirâmide Pokémon prédio século série séries sítio tênis Timão titãs três vítimas vôlei Zodíaco").split(" ")) ACCENTED.put(fold(word), word);
    }
    private static final Pattern NAME_WORD = Pattern.compile("[A-Za-z\u00C0-\u00FF]{2,}");

    private static String accented(String name) {
        Matcher m = NAME_WORD.matcher(name);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String word = m.group(), right = ACCENTED.get(word.toLowerCase(Locale.ROOT));
            if (right == null) right = word;
            else if (word.equals(word.toUpperCase(Locale.ROOT))) right = right.toUpperCase(Locale.ROOT);
            else if (Character.isUpperCase(word.charAt(0))) right = Character.toUpperCase(right.charAt(0)) + right.substring(1);
            m.appendReplacement(out, right);
        }
        return m.appendTail(out).toString();
    }

    /** Nome do canal sem selos de qualidade/codec ("SporTV FHD H265" → "SporTV"). */
    static String cleanName(String name) {
        if (name == null) return "";
        name = Rx.all(unglued(name), "(?i)\\b(4K|UHD|FHD|HD|SD)[0-9]+\\b", "$1");
        String n = Rx.first(LOOP_MARK.matcher(name).replaceFirst(" "), "(?i)\\[alt\\]", " ");
        n = Rx.all(n, "(?i)[\\[(]?\\b(UHD|4K|FHD|FULL ?HD|HD|SD|H\\.?26[45]\\d*|HEVC|\\d+ ?FPS|FPS|1080p|720p|bx)\\b[\\])]?", " ");
        n = Rx.all(Rx.all(n, "[²³¹*|]+", " "), "\\s+", " ").trim();
        // "(01) ⏰ 09h30 • Aston Villa x Leeds •": o número é só a posição na lista do painel.
        n = Rx.first(Rx.first(n, "^\\(\\d+\\)[^0-9A-Za-z\u00C0-\u00FF]*(?=\\S)", ""), "[\\s\\-:|•]+$", "");
        n = Rx.first(n, " ?\\+ ?(?=\\d)", "+ ").trim();
        return settleCase(accented(n.isEmpty() ? name.trim() : n));
    }

    private static final Pattern SHOUTED = Pattern.compile("[A-Z\u00C0-\u00DE]{4}"), CAPITALS = Pattern.compile("[A-Z\u00C0-\u00DE]+");
    private static final Pattern SMALL_WORDS = Pattern.compile("A|AS|O|OS|E|DE|DA|DAS|DO|DOS|EM|NO|NA|NOS|NAS|COM");
    private static final Pattern ACRONYM = Pattern.compile("[^AEIOU\u00C0-\u00DC]{2,6}|HBO|ESPN|EPTV|ISTV|TVE|TVI|NBA|AMC|AXN|UFC|USA|ENG|SIC|RAI|ID|DAZN|FIFA");

    /** "CANAL DO BOI" → "Canal do Boi": só nomes inteiros em maiúsculas; siglas continuam como são. */
    private static String settleCase(String name) {
        if (!name.equals(name.toUpperCase(Locale.ROOT)) || !SHOUTED.matcher(name).find()) return name;
        Matcher word = CAPITALS.matcher(name);
        StringBuffer out = new StringBuffer();
        boolean first = true;
        while (word.find()) {
            boolean glued = word.start() > 0 && name.charAt(word.start() - 1) != ' ', opening = first;
            if (!glued) first = false;
            word.appendReplacement(out, settled(word.group(), glued, opening));
        }
        return word.appendTail(out).toString();
    }

    private static String settled(String word, boolean glued, boolean opening) {
        if (word.equals("SPORTV")) return "SporTV";
        if (glued && word.length() < 3 || ACRONYM.matcher(word).matches()) return word;
        if (!opening && !glued && SMALL_WORDS.matcher(word).matches()) return word.toLowerCase(Locale.ROOT);
        int end = word.length() - (word.length() > 5 && word.endsWith("TV") ? 2 : 0);
        return word.charAt(0) + word.substring(1, end).toLowerCase(Locale.ROOT) + word.substring(end);
    }

    // ---------------------------------------------------------------- escolha da versão

    /** Versão que toca agora: região escolhida + qualidade lembrada/padrão (automática = melhor). */
    static Variant pick(Context c, Channel ch, String uf) {
        Prefs p = prefs(c);
        String wanted = p.channelQuality(ch.key);
        if (wanted == null) wanted = p.quality();
        // No automático, 4K só no aparelho que mostra 4K: nos outros gasta internet e trava à toa.
        if ("auto".equals(wanted) && !DevicePerformance.shows4k(c)) wanted = "FHD";
        return pick(ch, uf, wanted);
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
        List<Variant> same = new ArrayList<>(); // emissora: só a mesma afiliada
        for (Variant v : ch.variants)
            if (v != failed && eq(v.uf, failed.uf) && v.at.station.equals(failed.at.station)) same.add(v);
        for (Variant v : same) if (v.rank < failed.rank) out.add(v.item);
        for (Variant v : same) if (v.rank >= failed.rank) out.add(v.item);
        return out;
    }

    /** Cartão/entrada pronto para tocar: a versão escolhida com nome, número e logo do canal. */
    public static Item asItem(Context c, Channel ch) {
        return asItem(ch, pick(c, ch, region(c)));
    }

    static List<Item> asItems(Context c, List<Channel> channels) {
        List<Item> out = new ArrayList<>(channels.size());
        for (Channel ch : channels) out.add(asItem(c, ch));
        return out;
    }

    static Item asItem(Channel ch, Variant v) {
        Item it = new Item();
        it.type = "live";
        it.id = v.item.id;
        it.name = ch.name;
        it.image = ch.logo != null ? ch.logo : borrowedLogo(ch, v) ? "" : v.item.image;
        it.categoryId = v.item.categoryId;
        it.num = String.valueOf(ch.number);
        it.channelKey = ch.key;
        it.adult = ADULT.equals(ch.bucket);
        it.quality = v.quality;
        if (ch.broadcaster && v.uf != null) it.subtitle = placeLabel(v);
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
            // Assunto que não estava na ordem salva entra depois do vizinho dele, e não no fim, depois de Adulto.
            for (int i = 0; i < BUCKETS.length; i++)
                if (!out.contains(BUCKETS[i].id)) out.add(i == 0 ? 0 : out.indexOf(BUCKETS[i - 1].id) + 1, BUCKETS[i].id);
            return out;
        }
        public void setOrder(List<String> ids) { sp.edit().putString("order", TextUtils.join(",", ids)).apply(); }

        private List<String> list(String k) {
            List<String> out = new ArrayList<>();
            for (String s : sp.getString(k, "").split("\n")) if (!s.isEmpty()) out.add(s);
            return out;
        }
        private void putList(String k, List<String> l) { sp.edit().putString(k, TextUtils.join("\n", l)).apply(); }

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

    /** Região padrão: a salva; senão Rio, São Paulo ou a primeira disponível. */
    public static String effectiveRegion(Context c, Lineup l) {
        String r = prefs(c).region();
        if (r != null && (r.isEmpty() || l.regions.contains(r))) return r;
        for (String uf : new String[]{"RJ", "SP"}) if (l.regions.contains(uf)) return uf;
        return l.regions.isEmpty() ? "" : l.regions.get(0);
    }

    /** Região em uso (salva ou padrão do lineup atual). */
    public static String region(Context c) {
        Lineup l = current;
        return l != null ? effectiveRegion(c, l) : prefs(c).region();
    }

    /** "FHD · 1080p  —  10 Mb+", "FHD · 1080p · opção 2  —  10 Mb+"… na ordem das versões. */
    static List<String> versionNames(List<Variant> versions) {
        List<String> names = new ArrayList<>(), seen = new ArrayList<>();
        for (Variant v : versions) {
            String q = v.quality.isEmpty() ? "HD" : v.quality;
            seen.add(q);
            int copy = Collections.frequency(seen, q);
            names.add(q + " · " + qualityLabel(q) + (copy > 1 ? " · opção " + copy : "") + "  —  " + bandwidth(q));
        }
        return names;
    }

    static String bandwidth(String q) {
        switch (q) { case "4K": return "Internet de 25 Mb+"; case "FHD": return "10 Mb+"; case "HD": return "5 Mb+"; default: return "2 Mb+"; }
    }

    static String qualityLabel(String q) {
        switch (q) { case "4K": return "Ultra HD"; case "FHD": return "1080p"; case "HD": return "720p"; default: return "Internet fraca"; }
    }
}
