package br.com.astralprime;

import java.util.regex.Pattern;

/**
 * Plataformas de streaming reconhecidas no nome das categorias, com o visual da página de cada uma em
 * Filmes e Séries: selo do destaque, cores e a primeira fileira. Mesma lista e mesmos textos do site e
 * do app das Smart TVs (public/shared/catalog.js).
 */
final class Platform {
    /** Nos textos, {tipo} vira "filmes" ou "séries". */
    private static final Platform[] ALL = {
            new Platform("Netflix", "netflix", 0xFFE50914, 0xFF6E0A12, 0xFF0A0607, 4, "SÓ NA NETFLIX", "Top 10 na Netflix").ranked(),
            new Platform("HBO Max", "\\bhbo|\\bmax\\b", 0xFF4D62FF, 0xFF1B2A86, 0xFF060A1D, 10, "SÓ NA MAX", "Destaques Max").called("Max").note("{tipo} em alta"),
            new Platform("Globoplay", "globo ?play", 0xFFFF4A2B, 0xFF6A2410, 0xFF0E0807, 8, "GLOBOPLAY", "Em alta no Globoplay").series("NOVELAS E SÉRIES", "novelas e séries"),
            new Platform("Prime Video", "prime|amazon", 0xFF1A98FF, 0xFF0B4A6B, 0xFF07121B, 8, "PRIME ORIGINAL", "Originais Prime"),
            new Platform("Disney+", "disney", 0xFF3D7BFF, 0xFF16307A, 0xFF060A1C, 10, "DISNEY+", "Para toda a família").note("animações, Marvel e Star Wars"),
            new Platform("Apple TV+", "apple", 0xFFF2F2F2, 0xFF3A3A42, 0xFF0C0C0E, 12, "ORIGINAL", "Originais Apple TV").called("Apple TV").note("só títulos da plataforma"),
            new Platform("Paramount+", "paramount", 0xFF2F7BFF, 0xFF0E3A8A, 0xFF050B1F, 8, "PARAMOUNT+", "Em alta na Paramount+"),
            new Platform("Looke", "look(e)?", 0xFF2FA8FF, 0xFF0D4D6E, 0xFF071219, 8, "CINEMA", "Coleção Looke"),
            new Platform("Telecine", "telecine", 0xFFE52A3A, 0xFF5E0E1B, 0xFF0D0608, 8, "ESTREIA", "Estreias Telecine").note("{tipo} recém-chegados").ranked().fresh(),
            new Platform("Universal+", "universal", 0xFFD8DAE6, 0xFF3A3C4A, 0xFF0D0D12, 8, "UNIVERSAL+", "{Tipo} Universal+"),
            new Platform("Crunchyroll", "crunchyroll", 0xFFFF7A1A, 0xFF6A2E08, 0xFF100A06, 8, "SIMULCAST", "Animes em alta").note("dublados e legendados"),
            new Platform("Star+", "star ?\\+|star plus", 0xFFFF4F8B, 0xFF5E1634, 0xFF0D0712, 8, "STAR+", "Destaques Star+"),
    };

    final String label;            // nos filtros: "HBO Max"
    String name;                   // nos textos: "Max"
    final int accent, glow, base;  // cor de destaque, brilho do alto e fundo
    final float radius;            // canto dos cartões, em dp
    boolean ranked, fresh;         // primeira fileira numerada; primeira fileira só de recém-chegados
    private final Pattern pattern;
    private final String badge, title;
    private String note = "{tipo} da plataforma", seriesBadge, seriesNote;

    private Platform(String label, String pattern, int accent, int glow, int base, float radius, String badge, String title) {
        this.label = this.name = label;
        this.pattern = Pattern.compile(pattern);
        this.accent = accent; this.glow = glow; this.base = base; this.radius = radius;
        this.badge = badge; this.title = title;
    }

    private Platform called(String name) { this.name = name; return this; }
    private Platform note(String note) { this.note = note; return this; }
    private Platform series(String badge, String note) { seriesBadge = badge; seriesNote = note; return this; }
    private Platform ranked() { ranked = true; return this; }
    private Platform fresh() { fresh = true; return this; }

    static Platform[] all() { return ALL; }

    /** Plataforma citada no nome da categoria (já sem acentos), ou null. */
    static Platform in(String category) {
        if (category != null) for (Platform p : ALL) if (p.matches(category)) return p;
        return null;
    }

    boolean matches(String category) { return pattern.matcher(category).find(); }

    String logo() { return Logos.platform(label); }
    String badge(boolean series) { return series && seriesBadge != null ? seriesBadge : badge; }
    String title(boolean series) { return title.replace("{Tipo}", series ? "Séries" : "Filmes"); }
    String note(boolean series) { return series && seriesNote != null ? seriesNote : note.replace("{tipo}", series ? "séries" : "filmes"); }

    /** "Novidades na Netflix", "Novidades no Globoplay". */
    String newsTitle() {
        boolean feminine = name.equals("Netflix") || name.equals("Max") || name.equals("Crunchyroll") || name.equals("Paramount+");
        return "Novidades " + (feminine ? "na " : "no ") + name;
    }
}
