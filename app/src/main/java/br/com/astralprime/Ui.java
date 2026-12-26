package br.com.astralprime;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.Normalizer;
import java.util.Locale;

/** Paleta, tipografia e construtores de views da interface de TV (tudo em código, sem XML extra). */
public final class Ui {
    private Ui() { }

    public static final int BG = 0xFF0A0918;
    public static final int SURFACE = 0xFF15132B;
    public static final int SURFACE2 = 0xFF1E1A3D;
    public static final int STROKE = 0xFF2D2955;
    public static final int TEXT = 0xFFFFFFFF;
    public static final int MUTED = 0xFFA7A2C8;
    public static final int GOLD = 0xFFF2C35B;
    public static final int INK = 0xFF1B1404;
    public static final int PURPLE = 0xFFB9A2FF;
    public static final int LIVE = 0xFFE8395F;
    public static final int FOCUS_RING = 0xFFF2C35B;

    /** Títulos grandes em fonte condensada do sistema (lembra o estilo "cartaz" do mockup). */
    public static final Typeface DISPLAY = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    public static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    public static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    // Desenho novo (Início e fichas): dourado do botão, texto claro, cartão e fundo.
    static final int CTA = 0xFFF5C45E, CTA_INK = 0xFF17120A, SOFT = 0xFFD6D2EA, PANEL = 0xFF15132A, STAGE = 0xFF0A0916;

    private static final java.util.Map<Integer, Typeface> FACES = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile boolean manrope;

    /** Manrope no peso pedido (arquivo variável, Android 8+); nos aparelhos mais antigos, a fonte do sistema. */
    static Typeface face(Context c, int weight) {
        Typeface t = FACES.get(weight);
        if (t != null) return t;
        t = weight >= 600 ? BOLD : MEDIUM;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            try {
                Typeface own = new Typeface.Builder(c.getApplicationContext().getAssets(), "fonts/Manrope.ttf")
                        .setFontVariationSettings("'wght' " + weight).setWeight(weight).build();
                if (own != null) { t = own; manrope = true; }
            } catch (RuntimeException ignored) { /* pacote sem a fonte */ }
        }
        FACES.put(weight, t);
        return t;
    }

    static Typeface heavy(Context c) { return face(c, 800); }

    /** Entrelinha do desenho (em "em") convertida para a altura natural da fonte em uso. */
    static float lead(Context c, float em) { heavy(c); return em / (manrope ? 1.366f : 1.172f); }

    /** A Manrope reserva espaço extra acima e abaixo das letras; em título grande ele abre um vão. */
    static int slack(Context c, float size) { heavy(c); return manrope ? dp(c, size * .11f) : 0; }

    /** Título em caixa normal (o `display` é o antigo, condensado e em maiúsculas). */
    static TextView heading(Context c, String s, float sp) {
        TextView t = text(c, s, sp, TEXT, heavy(c));
        t.setLetterSpacing(-0.02f);
        t.setLineSpacing(0, lead(c, 1.05f));
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** Botão do desenho novo: anel branco afastado no foco. A altura já inclui o espaço do anel. */
    static final float RING = 4.5f;
    static TextView pill(Context c, String label, boolean primary) {
        TextView t = text(c, label, 13.5f, primary ? CTA_INK : TEXT, heavy(c));
        float r = dp(c, 10.5f);
        int gap = dp(c, RING);
        android.graphics.drawable.InsetDrawable rest = new android.graphics.drawable.InsetDrawable(round(primary ? CTA : 0x24FFFFFF, r), gap);
        android.graphics.drawable.LayerDrawable focus = new android.graphics.drawable.LayerDrawable(new Drawable[]{
                round(0x00000000, r + gap, TEXT, dp(c, 2.2f)),
                new android.graphics.drawable.InsetDrawable(round(primary ? CTA : 0x3DFFFFFF, r), gap)});
        t.setBackground(states(focus, null, rest));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 24.5f), 0, dp(c, 24.5f), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 39 + 2 * RING));
        lp.rightMargin = dp(c, 1);
        t.setLayoutParams(lp);
        return t;
    }

    /** Número gigante vazado atrás da capa do Top 10 (proporções do desenho: capa 216 → número 208, traço 9). */
    static final class RankView extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int fill, poster;
        private int stroke;
        private String text = "";
        RankView(Context c, int posterHeight, int stroke, int fill) {
            super(c);
            this.poster = posterHeight; this.stroke = stroke; this.fill = fill;
            paint.setTypeface(heavy(c));
            paint.setTextSize(posterHeight * .963f);
            paint.setTextAlign(android.graphics.Paint.Align.RIGHT);
            paint.setStrokeWidth(Math.max(2f, posterHeight * .042f));
            paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            paint.setLetterSpacing(-0.06f);
        }
        void setText(String t) { if (!text.equals(t)) { text = t; invalidate(); } }
        void setStroke(int color) { if (stroke != color) { stroke = color; invalidate(); } }
        @Override protected void onDraw(android.graphics.Canvas canvas) {
            float x = getWidth() - poster * .03f, y = poster * .985f;
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setColor(stroke);
            canvas.drawText(text, x, y, paint);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setColor(fill);
            canvas.drawText(text, x, y, paint);
        }
    }

    private static float screenScale(Context c) {
        android.content.res.Configuration bounds = c.getResources().getConfiguration();
        if (bounds.screenWidthDp < bounds.screenHeightDp) return 1f;
        float fit = Math.min(bounds.screenWidthDp / 960f, bounds.screenHeightDp / 540f);
        return Math.max(.72f, Math.min(1.4f, fit));
    }

    public static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density * screenScale(c)); }

    public static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static GradientDrawable round(int color, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable g = round(color, radiusPx);
        if (strokePx > 0) g.setStroke(strokePx, strokeColor);
        return g;
    }

    private static final int[] COVER_TONES = {0xFF3B1D72, 0xFF5B1338, 0xFF143A6B, 0xFF0F4B4D, 0xFF5A3A0C};

    /** Título sem capa oficial: capa Astral Prime, em cinco tons fixos por título. */
    static GradientDrawable astralCover(String name, float radiusPx) {
        int n = 0;
        for (int i = 0; name != null && i < name.length(); i++) n = (n * 31 + name.charAt(i)) % 9973;
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{COVER_TONES[n % 5], 0xFF170B30, 0xFF0B0714});
        g.setCornerRadius(radiusPx);
        return g;
    }

    static CharSequence astralLabel(String name) {
        String brand = "ASTRAL PRIME";
        if (name != null) name = name.replaceAll("\\s*\\[[^\\]]*\\]", "").trim(); // "[L]" e "[DUB]" não vão para a capa
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(name == null ? "" : name.length() > 60 ? name.substring(0, 59).trim() + "…" : name);
        int from = text.append("\n\n").length();
        text.append(brand);
        text.setSpan(new android.text.style.ForegroundColorSpan(GOLD), from, text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new android.text.style.RelativeSizeSpan(.62f), from, text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /** Fundo com estados: focado, ativado (selecionado) e normal. */
    public static StateListDrawable states(Drawable focused, Drawable activated, Drawable normal) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{android.R.attr.state_pressed}, focused);
        if (activated != null) s.addState(new int[]{android.R.attr.state_activated}, activated);
        s.addState(new int[]{}, normal);
        return s;
    }

    public static ColorStateList textStates(int focused, int activated, int normal) {
        return new ColorStateList(new int[][]{
                {android.R.attr.state_focused}, {android.R.attr.state_pressed}, {android.R.attr.state_activated}, {}
        }, new int[]{focused, focused, activated, normal});
    }

    /**
     * "Vidro" (estilo iOS) sem desfoque real — o desfoque custa caro em TV Box e só existe no
     * Android 12+. Um degradê branco translúcido com borda clara dá o efeito sobre a capa.
     */
    public static GradientDrawable glassPane(float radiusPx, int topAlpha, int bottomAlpha, int strokeColor, int strokePx) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(topAlpha << 24) | 0xFFFFFF, (bottomAlpha << 24) | 0xFFFFFF});
        g.setCornerRadius(radiusPx);
        g.setStroke(strokePx, strokeColor);
        return g;
    }

    /** Fundo de vidro com estados: focado (borda dourada), escolhido (vidro mais claro) e normal. */
    public static StateListDrawable glass(Context c, float radiusPx) {
        return states(
                glassPane(radiusPx, 0x66, 0x33, GOLD, dp(c, 2)),
                glassPane(radiusPx, 0x52, 0x2B, 0x99FFFFFF, dp(c, 1)),
                glassPane(radiusPx, 0x2B, 0x10, 0x47FFFFFF, dp(c, 1)));
    }

    /** Aplica o vidro a um chip (texto sempre claro). */
    public static void toGlass(View chip) {
        Context c = chip.getContext();
        chip.setBackground(glass(c, dp(c, 18)));
        if (chip instanceof TextView) ((TextView) chip).setTextColor(textStates(TEXT, TEXT, TEXT));
    }

    /** Chip de filtro: dourado quando selecionado, contorno dourado quando focado. */
    public static TextView chip(Context c, String label) {
        TextView t = text(c, label, 13, TEXT, BOLD);
        float r = dp(c, 9);
        int stroke = dp(c, 2);
        t.setBackground(states(
                round(SURFACE2, r, GOLD, stroke),
                round(GOLD, r),
                round(SURFACE2, r, STROKE, dp(c, 1))));
        t.setTextColor(textStates(TEXT, INK, TEXT));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 16), 0, dp(c, 16), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 36));
        lp.rightMargin = dp(c, 8);
        t.setLayoutParams(lp);
        return t;
    }

    /** Chip com o logo da plataforma (Netflix, Max...): anel dourado no foco, fundo claro quando escolhido. */
    public static View logoChip(Context c, String asset, String label) {
        return logoChip(c, asset, label, false);
    }

    static View logoChip(Context c, String asset, String label, boolean compact) {
        FrameLayout f = new FrameLayout(c);
        float r = dp(c, 9);
        f.setBackground(states(round(0xFF2A2452, r, GOLD, dp(c, 2)), round(0xFF3A3370, r, alpha(GOLD, 0.8f), dp(c, 2)), round(SURFACE2, r, STROKE, dp(c, 1))));
        int side = dp(c, compact ? 9 : 14);
        f.setPadding(side, dp(c, compact ? 9 : 8), side, dp(c, compact ? 9 : 8));
        f.setFocusable(true);
        f.setClickable(true);
        f.setContentDescription(label);
        android.widget.ImageView img = new android.widget.ImageView(c);
        img.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        img.setAdjustViewBounds(true);
        f.addView(img, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        ImageLoader.load(img, asset, dp(c, 90), android.R.color.transparent, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 36));
        lp.rightMargin = dp(c, 8);
        f.setLayoutParams(lp);
        f.setMinimumWidth(dp(c, compact ? 54 : 70));
        return f;
    }

    /** Botão principal (dourado) ou secundário (roxo escuro); ambos ganham anel dourado no foco. */
    public static TextView button(Context c, String label, boolean primary) {
        TextView t = text(c, label, 15, primary ? INK : TEXT, BOLD);
        float r = dp(c, 10);
        int ring = dp(c, 3);
        if (primary) {
            t.setBackground(states(round(0xFFFFD77A, r, TEXT, ring), null, round(GOLD, r)));
            t.setTextColor(INK);
        } else {
            t.setBackground(states(round(SURFACE2, r, GOLD, ring), null, round(SURFACE2, r, STROKE, dp(c, 1))));
        }
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 22), 0, dp(c, 22), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 46));
        lp.rightMargin = dp(c, 12);
        t.setLayoutParams(lp);
        return t;
    }

    /** Selo pequeno (ano, nota, duração, 4K...). */
    public static TextView badge(Context c, String label, boolean gold) {
        TextView t = text(c, label, 12, gold ? INK : TEXT, BOLD);
        t.setBackground(round(gold ? GOLD : SURFACE2, dp(c, 6)));
        t.setPadding(dp(c, 9), dp(c, 4), dp(c, 9), dp(c, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(c, 8);
        t.setLayoutParams(lp);
        return t;
    }

    public static TextView text(Context c, String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(Math.max(sp < 12 ? 9 : 11, sp * screenScale(c)));
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static TextView display(Context c, String s, float sp) {
        TextView t = text(c, s == null ? "" : s.toUpperCase(Locale.ROOT), sp, TEXT, DISPLAY);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setLetterSpacing(0.01f);
        return t;
    }

    public static TextView kicker(Context c, String s) {
        TextView t = text(c, s == null ? "" : s.toUpperCase(Locale.ROOT), 12, GOLD, BOLD);
        t.setLetterSpacing(0.12f);
        return t;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    public static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
    public static FrameLayout.LayoutParams flp(int w, int h, int gravity) { return new FrameLayout.LayoutParams(w, h, gravity); }

    public static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    public static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    public static void margins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) ((ViewGroup.MarginLayoutParams) p).setMargins(l, t, r, b);
    }

    /** Pequeno zoom no foco, como nas interfaces de TV. */
    public static void focusZoom(View v, float scale) {
        v.setOnFocusChangeListener((view, has) -> {
            view.animate().scaleX(has ? scale : 1f).scaleY(has ? scale : 1f).setDuration(120).start();
            view.setTranslationZ(has ? 10f : 0f);
        });
    }

    /** Degradê horizontal ou vertical para escurecer imagens de fundo. */
    public static GradientDrawable fade(GradientDrawable.Orientation o, int... colors) {
        return new GradientDrawable(o, colors);
    }

    public static String norm(String s) {
        if (s == null) return "";
        return Rx.all(Normalizer.normalize(s, Normalizer.Form.NFD), "\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    public static int alpha(int color, float a) {
        return Color.argb(Math.round(a * 255), Color.red(color), Color.green(color), Color.blue(color));
    }
}
