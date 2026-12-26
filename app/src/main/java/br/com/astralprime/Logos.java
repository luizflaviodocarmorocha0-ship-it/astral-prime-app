package br.com.astralprime;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Logos embutidos no app (assets/): canais reconhecidos pelo nome e plataformas de streaming.
 * Mesmas regras do site e das Smart TVs (public/shared/channels.js → channelLogo).
 */
public final class Logos {
    private Logos() { }

    private static final class Rule {
        final Pattern p; final String file; // file com "$1" usa o grupo 1
        Rule(String regex, String file) { p = Pattern.compile(regex); this.file = file; }
    }

    private static final Rule[] RULES = {
            new Rule("\\bDISNEY ?\\+(?: TENIS)? ?\\d", "platforms/disney-plus"), new Rule("^(?:HBO )?MAX (?:\\d|MOSAICO)", "platforms/max"), new Rule("^PRIME VIDEO \\d", "platforms/prime-video"),
            new Rule("^APPLE TV ?\\+? ?\\d", "platforms/apple-tv"), new Rule("^PARAMOUNT ?\\+? ?\\d", "platforms/paramount-plus"), new Rule("^NETFLIX \\d", "platforms/netflix"),
            new Rule("\\bGLOBO\\s*NEWS\\b", "GloboNews"), new Rule("\\bGLOBOPLAY\\s*NOVELAS\\b", "Globoplay Novelas"),
            new Rule("\\b(?:RBS(?:TV)?|NSC|RPC|EPTV|INTER\\s*TV|REDE\\s*AMAZONICA|TV\\s*(?:ANHANGUERA|MORENA|CENTRO\\s*AMERICA|INTEGRACAO|LIBERAL|BAHIA|VERDES\\s*MARES|CABO\\s*BRANCO|PARAIBA|SERGIPE|MIRANTE|RIO\\s*SUL|VANGUARDA|FRONTEIRA|TEM))\\b", "Globo"),
            new Rule("\\bGLOBO\\b", "Globo"),
            new Rule("\\bSBT\\s*NEWS\\b", "SBT-NEWS"), new Rule("\\bSBT\\b", "SBT"), new Rule("\\bRECORD\\s*NEWS\\b", "Record News"), new Rule("\\bRECORD\\b(?! OF\\b)", "Record"),
            new Rule("\\bBAND\\s*NEWS\\b", "Band News TV"), new Rule("\\bBAND\\s*SPORTS?\\b", "Band Sports"), new Rule("\\bBAND\\b", "Band"),
            new Rule("\\bSPOR\\s*T\\s*V\\s*0?3\\b", "SporTV3"), new Rule("\\bSPOR\\s*T\\s*V\\s*0?2\\b", "SporTV2"), new Rule("\\bSPOR\\s*T\\s*V\\b", "SporTV"),
            new Rule("\\bESPN\\s*0?([2-6])\\b", "ESPN $1"), new Rule("\\bESPN\\b", "ESPN"), new Rule("\\bCNN\\s*BRASIL\\b", "CNN Brasil"),
            new Rule("\\bTV\\s*BRASIL\\b", "TV Brasil"), new Rule("\\b(?:TV\\s*)?CULTURA\\b", "Cultura"), new Rule("\\bREDE\\s*TV\\b", "RedeTV"),
            new Rule("\\bGLOOBINHO\\b", "Gloobinho"), new Rule("\\bGLOOB\\b", "Gloob"), new Rule("\\bGNT\\b", "GNT"), new Rule("\\bMULTISHOW\\b", "Multishow"), new Rule("\\bVIVA\\b", "Viva"), new Rule("\\bFUTURA\\b", "Futura"),
            new Rule("\\bAMC\\b", "AMC"), new Rule("\\bA\\s*E\\b", "A&E"), new Rule("\\bANIMAL\\s*PLANET\\b", "Animal Planet"), new Rule("\\bBABY\\s*TV\\b", "Baby TV"), new Rule("\\bBBC\\b", "BBC"), new Rule("\\bBOOMERANG\\b", "Boomerang"), new Rule("\\bCARTOONITO\\b", "Cartoonito"), new Rule("\\bCINECANAL\\b", "Cinecanal"), new Rule("\\bCINEMAX\\b", "Cinemax"), new Rule("\\bCOMEDY\\s*CENTRAL\\b", "Comedy Central"), new Rule("\\bDISNEY\\b", "Disney Channel"), new Rule("\\bFX\\b", "FX"), new Rule("\\bFOOD\\s*NETWORK\\b", "Food Network"),
            new Rule("\\bHISTORY\\s*2\\b|\\bH2\\b", "History 2"), new Rule("\\bHISTORY\\b", "History"), new Rule("\\bINVESTIGATION\\s*DISCOVERY\\b|\\bID\\b", "Investigation Discovery"), new Rule("\\bLIFETIME\\b", "Lifetime"), new Rule("\\bMEGA ?PIX\\b", "Megapix"), new Rule("\\bMTV\\s*LIVE\\b", "MTV Live"), new Rule("\\bMTV\\b", "MTV"), new Rule("\\bN\\s*SPORTS\\b|\\bNSPORTS\\b", "NSports"), new Rule("\\bNICK\\s*JR\\b", "Nick Jr"), new Rule("\\bNICKELODEON\\b|\\bNICK\\b", "Nickelodeon"),
            new Rule("\\bPARAMOUNT\\b", "Paramount Network"), new Rule("\\bPLAYBOY\\s*TV\\b", "Playboy TV"), new Rule("\\bSONY\\s*MOVIES\\b", "Sony Movies"), new Rule("\\bSONY\\s*CHANNEL\\b|\\bSONY\\b", "Sony Channel"), new Rule("\\bSPACE\\b", "Space"), new Rule("\\bSPORTY\\s*NET\\b", "SportyNet"), new Rule("\\bSTUDIO\\s*UNIVERSAL\\b", "Studio Universal"), new Rule("\\bTOONCAST\\b", "Tooncast"), new Rule("\\bTRU\\s*TV\\b", "TruTV"), new Rule("\\bUSA\\b", "USA"), new Rule("\\bX\\s*SPORTS\\b|\\bXSPORTS\\b", "Xsports"),
            new Rule("\\bDISCOVERY\\s*KIDS\\b", "Discovery Kids"), new Rule("\\bDISCOVERY\\s*TURBO\\b", "Discovery Turbo Logo"), new Rule("\\bDISCOVERY\\b", "Discovery Channel"),
            new Rule("\\bHBO\\s*FAMILY\\b", "HBO Family"), new Rule("\\bHBO\\s*MUNDI\\b", "HBO Mundi"), new Rule("\\bHBO\\s*SIGNATURE\\b", "HBO Signature"), new Rule("\\bHBO\\s*(?:XTREME|EXTREME|XTREAM)\\b", "HBO XTREME"), new Rule("\\bHBO\\s*(?:PLUS|\\+)", "HBO+"), new Rule("\\bHBO\\s*2\\b", "HBO2"), new Rule("\\bHBO\\b", "HBO"),
            new Rule("\\b(?:TELECINE|TC) ACTION\\b", "Telecine Action"), new Rule("\\b(?:TELECINE|TC) CULT\\b", "Telecine Cult"), new Rule("\\b(?:TELECINE|TC) FUN\\b", "Telecine Fun"), new Rule("\\b(?:TELECINE|TC) PIPOCA\\b", "Telecine Pipoca"), new Rule("\\b(?:TELECINE|TC) PREMIU[MN]\\b", "Telecine Premium"), new Rule("\\b(?:TELECINE|TC) TOUCH\\b", "Telecine Touch"),
            new Rule("\\bTNT\\s*SERIES\\b", "TNT Series"), new Rule("\\bTNT\\b", "TNT"), new Rule("\\bCARTOON\\s*NETWORK\\b|\\bCARTOON\\b", "Cartoon Network"), new Rule("\\bWARNER\\b", "Warner"), new Rule("\\bUNIVERSAL\\b", "Universal TV"), new Rule("\\bAXN\\b", "AXN"),
            new Rule("\\bPREMIERE\\s*MOSAICO\\b", "Premiere Mosaico"), new Rule("\\bPREMIERE\\s*CLUBES\\b", "Premiere Clubes"), new Rule("\\bPREMIERE\\s*0?([2-9])\\b", "Premiere $1"), new Rule("\\bPREMIERE\\b", "Premiere Clubes"),
    };

    private static String upper(String name) {
        String n = Rx.all(Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFD), "\\p{M}+", "");
        return Rx.all(n.toUpperCase(Locale.ROOT).replace("&", " "), "[^A-Z0-9+]+", " ").trim();
    }

    /** Rádio e maratona ("24h Space Ghost") levam no nome a marca de uma emissora que não é a delas. */
    private static final Pattern OWN_ART = Pattern.compile("\\b(?:24 ?H(?:S|RS?|ORAS)?|RADIO|FM)\\b");

    /** Logo embutido do canal ("asset://logos/...") ou null quando não reconhecido. */
    public static String channel(String name) {
        String n = upper(Channels.unglued(name));
        if (n.isEmpty() || OWN_ART.matcher(n).find()) return null;
        for (Rule r : RULES) {
            Matcher m = r.p.matcher(n);
            if (m.find()) return "asset://" + (r.file.indexOf('/') > 0 ? r.file : "logos/" + (r.file.contains("$1") ? r.file.replace("$1", m.group(1)) : r.file)) + ".png";
        }
        return null;
    }

    private static final String[][] PLATFORMS = {
            {"Netflix", "netflix"}, {"HBO Max", "max"}, {"Globoplay", "globoplay"}, {"Prime Video", "prime-video"}, {"Disney+", "disney-plus"}, {"Apple TV+", "apple-tv"},
            {"Paramount+", "paramount-plus"}, {"Looke", "looke"}, {"Telecine", "telecine"}, {"Universal+", "universal-plus"}, {"Crunchyroll", "crunchyroll"}, {"Star+", "star-plus"},
    };

    /** Logo da plataforma pelo nome (Platform), ou null. */
    public static String platform(String label) {
        for (String[] p : PLATFORMS) if (p[0].equals(label)) return "asset://platforms/" + p[1] + ".png";
        return null;
    }

    /** Nome da plataforma dona do logo, ou null se o logo é de uma emissora. */
    static String platformOf(String logo) {
        for (String[] p : PLATFORMS) if (logo.equals("asset://platforms/" + p[1] + ".png")) return p[0];
        return null;
    }

    /** Iniciais para o quadrado colorido quando não há logo (ex.: "SporTV 2" → "S2"). */
    public static String initials(String name) {
        String n = upper(name);
        if (n.isEmpty()) return "?";
        String[] w = n.split(" ");
        if (w.length == 1) return w[0].substring(0, Math.min(2, w[0].length()));
        String second = w[1];
        return "" + w[0].charAt(0) + second.charAt(0);
    }
}
