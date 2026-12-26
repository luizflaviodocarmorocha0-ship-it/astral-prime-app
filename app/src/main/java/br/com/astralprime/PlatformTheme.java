package br.com.astralprime;

import android.graphics.Typeface;

/** Cores e cantos das fileiras e do destaque: padrão Astral Prime, Kids ou a página de uma plataforma. */
final class PlatformTheme {
    final int bgTop, bgBottom;      // degradê do fundo da tela
    final int accent;               // anel de foco, barra de progresso e número do Top 10 em foco
    final int rankStroke, rankFill; // contorno e miolo do número do Top 10
    final float radius;             // canto dos cartões, em dp
    final Typeface titleFace;       // letra dos títulos das fileiras; null = a do app

    private PlatformTheme(int bgTop, int bgBottom, int accent, int rankStroke, int rankFill, float radius, Typeface titleFace) {
        this.bgTop = bgTop; this.bgBottom = bgBottom; this.accent = accent;
        this.rankStroke = rankStroke; this.rankFill = rankFill; this.radius = radius; this.titleFace = titleFace;
    }

    static final PlatformTheme ASTRAL = new PlatformTheme(Ui.STAGE, Ui.STAGE, Ui.GOLD, Ui.GOLD, Ui.STAGE, 9, null);
    static final PlatformTheme KIDS = new PlatformTheme(0xFF4A22A8, 0xFF170A45, 0xFFFFD23F, 0xFFFFD23F, 0xFF170A45, 13,
            Typeface.create("casual", Typeface.BOLD));

    /** Na página da plataforma os números do Top 10 são cinza e acendem na cor dela com o foco. */
    static PlatformTheme of(Platform p) {
        return p == null ? ASTRAL : new PlatformTheme(p.glow, p.base, p.accent, 0xFF55535F, p.base, p.radius, null);
    }

    boolean isDefault() { return this == ASTRAL; }
}
