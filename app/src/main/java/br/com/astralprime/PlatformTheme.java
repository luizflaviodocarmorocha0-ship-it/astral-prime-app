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

    private static final Typeface SANS_BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    private static final Typeface SANS_MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    public static PlatformTheme of(String platform) {
        if (platform == null) return ASTRAL;
        switch (platform) {
            case "Netflix":
                return new PlatformTheme(platform, 0xFF381319, 0xFF09070A, 0xFFE50914, 0xFFE5E5E5,
                        0xFF8C8C8C, 0xFF000000, 4, 1f, false, SANS_BOLD, "Top 10 %s hoje", "Novidades na Netflix");
            case "HBO Max":
                return new PlatformTheme(platform, 0xFF2B0E5C, 0xFF07041A, 0xFF9B5CFF, 0xFFFFFFFF,
                        0xFFB794FF, 0xFF0B0620, 10, 1.22f, false, SANS_BOLD, "Top 10 %s na Max", "Novidades na Max");
            case "Globoplay":
                return new PlatformTheme(platform, 0xFF3C1828, 0xFF110914, 0xFFFF3D50, 0xFFFFFFFF,
                        0xFFFF3D50, 0xFF0B0B0E, 6, 1f, false, SANS_MED, "Top 10 %s no Globoplay", "Novidades no Globoplay");
            case "Prime Video":
                return new PlatformTheme(platform, 0xFF1B2530, 0xFF0F171E, 0xFF1A98FF, 0xFFFFFFFF,
                        0xFF1A98FF, 0xFF0F171E, 8, 1f, false, SANS_BOLD, "Top 10 %s no Brasil", "Novidades no Prime Video");
            case "Disney+":
                return new PlatformTheme(platform, 0xFF12334F, 0xFF040714, 0xFF64C6FB, 0xFFF9F9F9,
                        0xFF6FA8FF, 0xFF040714, 10, 1f, false, SANS_BOLD, "Top 10 %s no Disney+", "Novidades no Disney+");
            case "Crunchyroll":
                return new PlatformTheme(platform, 0xFF62311A, 0xFF130D13, 0xFFFF8C48, 0xFFFFEFDC,
                        0xFFFF8C48, 0xFF100C18, 8, 1f, false, SANS_BOLD, "Top 10 %s na Crunchyroll", "Novidades na Crunchyroll");
            case "Looke":
                return new PlatformTheme(platform, 0xFF29275A, 0xFF101025, 0xFFA9A6FF, 0xFFFAF9FF,
                        0xFFA9A6FF, 0xFF101025, 8, 1f, false, SANS_BOLD, "Top 10 %s no Looke", "Novidades no Looke");
            case "Telecine":
                return new PlatformTheme(platform, 0xFF422039, 0xFF130C1A, 0xFFFF8CB5, 0xFFFFF5FA,
                        0xFFFF8CB5, 0xFF130C1A, 8, 1f, false, SANS_BOLD, "Top 10 %s no Telecine", "Novidades no Telecine");
            case "Universal+":
                return new PlatformTheme(platform, 0xFF343244, 0xFF100F18, 0xFFF0DAA1, 0xFFFFFCF4,
                        0xFFF0DAA1, 0xFF100F18, 8, 1f, false, SANS_BOLD, "Top 10 %s no Universal+", "Novidades no Universal+");
            case "Apple TV+":
                return new PlatformTheme(platform, 0xFF1C1C1E, 0xFF000000, 0xFFFFFFFF, 0xFFFFFFFF,
                        0xFF8E8E93, 0xFF000000, 12, 1f, false, SANS_BOLD, "Top 10 %s no Apple TV+", "Novidades no Apple TV+");
            case "Paramount+":
                return new PlatformTheme(platform, 0xFF0A2A6B, 0xFF050B1F, 0xFF0064FF, 0xFFFFFFFF,
                        0xFF4D8DFF, 0xFF050B1F, 8, 1f, false, SANS_BOLD, "Top 10 %s no Paramount+", "Novidades no Paramount+");
            case "Star+":
                return new PlatformTheme(platform, 0xFF2A1238, 0xFF0D0712, 0xFFFF4F8B, 0xFFFFFFFF,
                        0xFFFF4F8B, 0xFF0D0712, 8, 1f, false, SANS_BOLD, "Top 10 %s no Star+", "Novidades no Star+");
            default:
                return ASTRAL;
        }
    }

    public boolean isDefault() { return label == null; }

    public String top(String kind) { return topLabel.contains("%s") ? String.format(topLabel, kind) : topLabel + " " + kind; }
}
