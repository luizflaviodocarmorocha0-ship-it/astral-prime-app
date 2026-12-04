package br.com.astralprime;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Logos embutidos no app (assets/): canais reconhecidos pelo nome e plataformas de streaming.
 * Mesmas regras do player web (public/app.js → channelLogo) e mesma origem dos arquivos
 * (assets/logos/README.md e assets/platforms/README.md).
 */
public final class Logos {
    private Logos() { }

    private static final class Rule {
        final Pattern p; final String file; // file com "$1" usa o grupo 1
        Rule(String regex, String file) { p = Pattern.compile(regex); this.file = file; }
    }

    private static final Rule[] RULES = {
            new Rule("\\bGLOBO\\s*NEWS\\b", "GloboNews"), new Rule("\\bGLOBOPLAY\\s*NOVELAS\\b", "Globoplay Novelas"),
            new Rule("\\b(?:RBS|NSC|RPC|EPTV|INTER\\s*TV|REDE\\s*AMAZONICA|TV\\s*(?:ANHANGUERA|MORENA|CENTRO\\s*AMERICA|INTEGRACAO|LIBERAL|BAHIA|VERDES\\s*MARES|CABO\\s*BRANCO|PARAIBA|SERGIPE|MIRANTE|RIO\\s*SUL|VANGUARDA|FRONTEIRA|TEM))\\b", "Globo"),
            new Rule("\\bGLOBO\\b", "Globo"),
            new Rule("\\bSBT\\s*NEWS\\b", "SBT-NEWS"), new Rule("\\bSBT\\b", "SBT"), new Rule("\\bRECORD\\s*NEWS\\b", "Record News"), new Rule("\\bRECORD\\b", "Record"),
            new Rule("\\bBAND\\s*NEWS\\b", "Band News TV"), new Rule("\\bBAND\\s*SPORTS?\\b", "Band Sports"), new Rule("\\bBAND\\b", "Band"),
            new Rule("\\bSPOR\\s*T\\s*V\\s*3\\b", "SporTV3"), new Rule("\\bSPOR\\s*T\\s*V\\s*2\\b", "SporTV2"), new Rule("\\bSPOR\\s*T\\s*V\\b", "SporTV"),
            new Rule("\\bESPN\\s*([2-6])\\b", "ESPN $1"), new Rule("\\bESPN\\b", "ESPN"), new Rule("\\bCNN\\s*BRASIL\\b", "CNN Brasil"),
            new Rule("\\bTV\\s*BRASIL\\b", "TV Brasil"), new Rule("\\b(?:TV\\s*)?CULTURA\\b", "Cultura"), new Rule("\\bREDE\\s*TV\\b", "RedeTV"),
            new Rule("\\bGLOOBINHO\\b", "Gloobinho"), new Rule("\\bGLOOB\\b", "Gloob"), new Rule("\\bGNT\\b", "GNT"), new Rule("\\bMULTISHOW\\b", "Multishow"), new Rule("\\bVIVA\\b", "Viva"), new Rule("\\bFUTURA\\b", "Futura"),
            new Rule("\\bAMC\\b", "AMC"), new Rule("\\bA\\s*E\\b", "A&E"), new Rule("\\bANIMAL\\s*PLANET\\b", "Animal Planet"), new Rule("\\bBABY\\s*TV\\b", "Baby TV"), new Rule("\\bBBC\\b", "BBC"), new Rule("\\bBOOMERANG\\b", "Boomerang"), new Rule("\\bCARTOONITO\\b", "Cartoonito"), new Rule("\\bCINECANAL\\b", "Cinecanal"), new Rule("\\bCINEMAX\\b", "Cinemax"), new Rule("\\bCOMEDY\\s*CENTRAL\\b", "Comedy Central"), new Rule("\\bDISNEY\\b", "Disney Channel"), new Rule("\\bFX\\b", "FX"), new Rule("\\bFOOD\\s*NETWORK\\b", "Food Network"),
            new Rule("\\bHISTORY\\s*2\\b|\\bH2\\b", "History 2"), new Rule("\\bHISTORY\\b", "History"), new Rule("\\bINVESTIGATION\\s*DISCOVERY\\b|\\bID\\b", "Investigation Discovery"), new Rule("\\bLIFETIME\\b", "Lifetime"), new Rule("\\bMEGAPIX\\b", "Megapix"), new Rule("\\bMTV\\s*LIVE\\b", "MTV Live"), new Rule("\\bMTV\\b", "MTV"), new Rule("\\bN\\s*SPORTS\\b|\\bNSPORTS\\b", "NSports"), new Rule("\\bNICK\\s*JR\\b", "Nick Jr"), new Rule("\\bNICKELODEON\\b|\\bNICK\\b", "Nickelodeon"),
            new Rule("\\bPARAMOUNT\\b", "Paramount Network"), new Rule("\\bPLAYBOY\\s*TV\\b", "Playboy TV"), new Rule("\\bSONY\\s*MOVIES\\b", "Sony Movies"), new Rule("\\bSONY\\s*CHANNEL\\b|\\bSONY\\b", "Sony Channel"), new Rule("\\bSPACE\\b", "Space"), new Rule("\\bSPORTY\\s*NET\\b", "SportyNet"), new Rule("\\bSTUDIO\\s*UNIVERSAL\\b", "Studio Universal"), new Rule("\\bTOONCAST\\b", "Tooncast"), new Rule("\\bTRU\\s*TV\\b", "TruTV"), new Rule("\\bUSA\\b", "USA"), new Rule("\\bX\\s*SPORTS\\b|\\bXSPORTS\\b", "Xsports"),
            new Rule("\\bDISCOVERY\\s*KIDS\\b", "Discovery Kids"), new Rule("\\bDISCOVERY\\s*TURBO\\b", "Discovery Turbo Logo"), new Rule("\\bDISCOVERY\\b", "Discovery Channel"),
            new Rule("\\bHBO\\s*FAMILY\\b", "HBO Family"), new Rule("\\bHBO\\s*MUNDI\\b", "HBO Mundi"), new Rule("\\bHBO\\s*SIGNATURE\\b", "HBO Signature"), new Rule("\\bHBO\\s*XTREME\\b", "HBO XTREME"), new Rule("\\bHBO\\s*(?:PLUS|\\+)", "HBO+"), new Rule("\\bHBO\\s*2\\b", "HBO2"), new Rule("\\bHBO\\b", "HBO"),
            new Rule("\\bTELECINE\\s*ACTION\\b", "Telecine Action"), new Rule("\\bTELECINE\\s*CULT\\b", "Telecine Cult"), new Rule("\\bTELECINE\\s*FUN\\b", "Telecine Fun"), new Rule("\\bTELECINE\\s*PIPOCA\\b", "Telecine Pipoca"), new Rule("\\bTELECINE\\s*PREMIUM\\b", "Telecine Premium"), new Rule("\\bTELECINE\\s*TOUCH\\b", "Telecine Touch"),
            new Rule("\\bTNT\\s*SERIES\\b", "TNT Series"), new Rule("\\bTNT\\b", "TNT"), new Rule("\\bCARTOON\\s*NETWORK\\b|\\bCARTOON\\b", "Cartoon Network"), new Rule("\\bWARNER\\b", "Warner"), new Rule("\\bUNIVERSAL\\b", "Universal TV"), new Rule("\\bAXN\\b", "AXN"),
            new Rule("\\bPREMIERE\\s*MOSAICO\\b", "Premiere Mosaico"), new Rule("\\bPREMIERE\\s*CLUBES\\b", "Premiere Clubes"), new Rule("\\bPREMIERE\\s*([2-9])\\b", "Premiere $1"), new Rule("\\bPREMIERE\\b", "Premiere Clubes"),
    };

    private static String upper(String name) {
        String n = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.toUpperCase(Locale.ROOT).replace("&", " ").replaceAll("[^A-Z0-9+]+", " ").trim();
    }

    /** Logo embutido do canal ("asset://logos/...") ou null quando não reconhecido. */
    public static String channel(String name) {
        String n = upper(name);
        if (n.isEmpty()) return null;
        for (Rule r : RULES) {
            Matcher m = r.p.matcher(n);
            if (m.find()) return "asset://logos/" + (r.file.contains("$1") ? r.file.replace("$1", m.group(1)) : r.file) + ".png";
        }
        return null;
    }

    /** Logo da plataforma pelo rótulo de Catalog.PLATFORMS, ou null. */
    public static String platform(String label) {
        if (label == null) return null;
        switch (label) {
            case "Netflix": return "asset://platforms/netflix.png";
            case "HBO Max": return "asset://platforms/max.png";
            case "Globoplay": return "asset://platforms/globoplay.png";
            case "Prime Video": return "asset://platforms/prime-video.png";
            case "Disney+": return "asset://platforms/disney-plus.png";
            case "Apple TV+": return "asset://platforms/apple-tv.png";
            case "Paramount+": return "asset://platforms/paramount-plus.png";
            case "Looke": return "asset://platforms/looke.png";
            case "Telecine": return "asset://platforms/telecine.png";
            case "Universal+": return "asset://platforms/universal-plus.png";
            case "Crunchyroll": return "asset://platforms/crunchyroll.png";
            case "Star+": return "asset://platforms/star-plus.png";
            default: return null;
        }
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
