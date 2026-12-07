package br.com.astralprime;

import android.graphics.Typeface;

/**
 * Visual "imersivo" de cada plataforma: ao escolher Netflix, HBO Max, Globoplay... a tela de
 * Filmes/Séries troca fundo, cor de destaque, cantos dos cartões e textos das prateleiras para
 * lembrar o app nativo daquela plataforma. null = visual padrão Astral Prime.
 */
public final class PlatformTheme {

    public final String label;
    public final int bgTop, bgBottom;   // degradê do fundo da tela
    public final int accent;            // anel de foco, chips, número do Top 10
    public final int title;             // cor dos títulos das prateleiras
    public final int rankStroke, rankFill;
    public final float radiusDp;        // canto dos cartões
    public final float scale;           // tamanho dos pôsteres (HBO Max usa pôsteres maiores)
    public final boolean upper;         // títulos em caixa alta?
    public final Typeface titleFace;
    public final String topLabel, newLabel; // "Top 10 ... hoje", "Novidades na ..."

    private PlatformTheme(String label, int bgTop, int bgBottom, int accent, int title, int rankStroke, int rankFill,
                          float radiusDp, float scale, boolean upper, Typeface face, String topLabel, String newLabel) {
        this.label = label; this.bgTop = bgTop; this.bgBottom = bgBottom; this.accent = accent; this.title = title;
        this.rankStroke = rankStroke; this.rankFill = rankFill; this.radiusDp = radiusDp; this.scale = scale;
        this.upper = upper; this.titleFace = face; this.topLabel = topLabel; this.newLabel = newLabel;
    }

    /** Visual padrão Astral Prime (roxo escuro e dourado). */
    public static final PlatformTheme ASTRAL = new PlatformTheme(null, 0x00000000, 0x00000000, Ui.GOLD, Ui.TEXT,
            Ui.GOLD, Ui.BG, 9, 1f, true, Ui.DISPLAY, "Top 10", "Novidades");

    static final PlatformTheme KIDS = new PlatformTheme("Kids", 0xFF4A22A8, 0xFF170A45, 0xFFFFD23F, Ui.TEXT,
            0xFFFFD23F, 0xFF170A45, 13, 1f, false, Typeface.create("casual", Typeface.BOLD), "Top 10", "Novidades");


    /**
     * Cores das salas (Sala.kt): fundo, destaque e números do Top 10 em contorno cinza, que
     * acendem na cor da plataforma no título em foco. Títulos das prateleiras em caixa alta condensada.
     */
    public static PlatformTheme of(String platform) {
        if (platform == null) return ASTRAL;
        switch (platform) {
            case "Netflix": return sala(platform, 0xFF6E0A12, 0xFF0A0607, 0xFFE50914, 4, 1f, "Novidades na Netflix");
            case "HBO Max": return sala(platform, 0xFF1B2A86, 0xFF060A1D, 0xFF4D62FF, 10, 1.22f, "Novidades na Max");
            case "Globoplay": return sala(platform, 0xFF6A2410, 0xFF0E0807, 0xFFFF4A2B, 8, 1f, "Novidades no Globoplay");
            case "Prime Video": return sala(platform, 0xFF0B4A6B, 0xFF07121B, 0xFF1A98FF, 8, 1f, "Novidades no Prime Video");
            case "Disney+": return sala(platform, 0xFF16307A, 0xFF060A1C, 0xFF3D7BFF, 10, 1f, "Novidades no Disney+");
            case "Apple TV+": return sala(platform, 0xFF3A3A42, 0xFF0C0C0E, 0xFFF2F2F2, 12, 1f, "Novidades no Apple TV+");
            case "Paramount+": return sala(platform, 0xFF0E3A8A, 0xFF050B1F, 0xFF2F7BFF, 8, 1f, "Novidades no Paramount+");
            case "Looke": return sala(platform, 0xFF0D4D6E, 0xFF071219, 0xFF2FA8FF, 8, 1f, "Novidades no Looke");
            case "Telecine": return sala(platform, 0xFF5E0E1B, 0xFF0D0608, 0xFFE52A3A, 8, 1f, "Novidades no Telecine");
            case "Universal+": return sala(platform, 0xFF3A3C4A, 0xFF0D0D12, 0xFFD8DAE6, 8, 1f, "Novidades no Universal+");
            case "Crunchyroll": return sala(platform, 0xFF6A2E08, 0xFF100A06, 0xFFFF7A1A, 8, 1f, "Novidades na Crunchyroll");
            case "Star+": return sala(platform, 0xFF5E1634, 0xFF0D0712, 0xFFFF4F8B, 8, 1f, "Novidades no Star+");
            default: return ASTRAL;
        }
    }

    private static PlatformTheme sala(String label, int glow, int base, int accent, float radius, float scale, String fresh) {
        return new PlatformTheme(label, glow, base, accent, 0xFFFFFFFF, 0xFF55535F, base, radius, scale, true,
                Ui.DISPLAY, "Top 10 %s", fresh);
    }

    public boolean isDefault() { return label == null; }

    public String top(String kind) { return topLabel.contains("%s") ? String.format(topLabel, kind) : topLabel + " " + kind; }
}
