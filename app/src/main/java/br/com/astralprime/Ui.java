package br.com.astralprime;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Cores, letra e peças da interface: tudo em código, nas medidas do desenho de TV (960 × 540). */
final class Ui {
    private Ui() { }

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    // ---------- Cores ----------

    static final int BG = 0xFF0A0918, STAGE = 0xFF0A0916, PANEL = 0xFF15132A, SURFACE2 = 0xFF1E1A3D, STROKE = 0xFF2D2955;
    static final int TEXT = 0xFFFFFFFF, SOFT = 0xFFD6D2EA, MUTED = 0xFFA7A2C8;
    static final int GOLD = 0xFFF5C45E, INK = 0xFF17120A, PURPLE = 0xFFB9A2FF, LIVE = 0xFFE8395F, ERROR = 0xFFFF8FA3;

    static int alpha(int color, float a) { return Color.argb(Math.round(a * 255), Color.red(color), Color.green(color), Color.blue(color)); }

    /** Fundo escuro no tom de uma cor (quadro do logo dos canais). */
    static int darker(int color) { return Color.rgb(Color.red(color) / 6 + 14, Color.green(color) / 6 + 12, Color.blue(color) / 6 + 30); }

    /** Cor clara pede texto escuro por cima. */
    static boolean isLight(int color) { return (Color.red(color) * .299f + Color.green(color) * .587f + Color.blue(color) * .114f) / 255 > .55f; }

    // ---------- Medidas ----------

    private static volatile Boolean touch;

    /** Celular ou tablet: sem controle remoto, a navegação é com o dedo. */
    static boolean touch(Context c) {
        Boolean known = touch;
        if (known != null) return known;
        PackageManager device = c.getPackageManager();
        boolean tv = device.hasSystemFeature("android.software.leanback") || device.hasSystemFeature("android.hardware.type.television")
                || device.hasSystemFeature("amazon.hardware.fire_tv");
        // TV Box com sistema de celular diz ter tela de toque; a configuração só confirma quando ela existe mesmo.
        return touch = !tv && c.getResources().getConfiguration().touchscreen == Configuration.TOUCHSCREEN_FINGER;
    }

    /** O desenho encolhe ou cresce com a tela deitada; em pé (login e janelas) fica no tamanho natural. */
    static float screenScale(Context c) {
        Configuration screen = c.getResources().getConfiguration();
        if (screen.screenWidthDp < screen.screenHeightDp) return 1f;
        return Math.max(.72f, Math.min(1.4f, Math.min(screen.screenWidthDp / 960f, screen.screenHeightDp / 540f)));
    }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density * screenScale(c)); }

    /** Altura do que se toca: no celular o desenho encolhe, e o dedo pede perto de 40 dp. */
    static int tap(Context c, float v) {
        int height = dp(c, v), finger = Math.round(40 * c.getResources().getDisplayMetrics().density);
        return touch(c) ? Math.max(height, Math.min(Math.round(height * 1.35f), finger)) : height;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
    static FrameLayout.LayoutParams flp(int w, int h, int gravity) { return new FrameLayout.LayoutParams(w, h, gravity); }

    static void margins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) ((ViewGroup.MarginLayoutParams) p).setMargins(l, t, r, b);
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    // ---------- Letra ----------

    /** Pesos da Manrope, a letra do app inteiro. */
    static final int MEDIUM = 500, SEMI = 600, BOLD = 700, HEAVY = 800;

    private static final Map<Integer, Typeface> FACES = new ConcurrentHashMap<>();
    private static volatile boolean manrope;

    /** Arquivo variável: os pesos exigem Android 8. Nos aparelhos mais antigos vale a letra do sistema. */
    static Typeface face(Context c, int weight) {
        Typeface face = FACES.get(weight);
        if (face != null) return face;
        face = weight >= SEMI ? Typeface.create("sans-serif", Typeface.BOLD) : Typeface.create("sans-serif-medium", Typeface.NORMAL);
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Typeface own = new Typeface.Builder(c.getApplicationContext().getAssets(), "fonts/Manrope.ttf")
                        .setFontVariationSettings("'wght' " + weight).setWeight(weight).build();
                if (own != null) { face = own; manrope = true; }
            } catch (RuntimeException ignored) { /* pacote sem a letra */ }
        }
        FACES.put(weight, face);
        return face;
    }

    /** Entrelinha do desenho (em "em") convertida para a altura natural da letra em uso. */
    static float lead(Context c, float em) { face(c, HEAVY); return em / (manrope ? 1.366f : 1.172f); }

    /** A Manrope reserva espaço extra acima e abaixo; em título grande ele abre um vão. */
    static int slack(Context c, float size) { face(c, HEAVY); return manrope ? dp(c, size * .11f) : 0; }

    static TextView text(Context c, String s, float size, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        // Letra grande nas configurações do aparelho: vale até 15%, o que o desenho comporta.
        float system = Math.min(1.15f, c.getResources().getConfiguration().fontScale);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, Math.max(size < 12 ? 9 : 11, size * screenScale(c)) * system);
        t.setTextColor(color);
        t.setTypeface(face(c, weight));
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Título de tela, janela ou seção: até duas linhas. */
    static TextView heading(Context c, String s, float size) {
        TextView t = text(c, s, size, TEXT, HEAVY);
        t.setLetterSpacing(-.02f);
        t.setLineSpacing(0, lead(c, 1.05f));
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /**
     * Texto com ícone antes. Os símbolos ▶ ✓ ★ não existem na Manrope: cada aparelho usaria a fonte
     * (ou o emoji) que tivesse.
     */
    static void label(TextView t, int icon, String text) {
        t.setText(text);
        icon(t, icon, t.getTextColors(), false);
    }

    /** Ícone do tamanho da letra, antes ou depois do texto; 0 tira. */
    static void icon(TextView t, int icon, ColorStateList tint, boolean after) {
        Drawable mark = null;
        if (icon != 0) {
            int size = Math.round(t.getTextSize() * 1.3f);
            mark = t.getResources().getDrawable(icon, null).mutate();
            mark.setTintList(tint);
            mark.setBounds(0, 0, size, size);
        }
        t.setCompoundDrawablePadding(dp(t.getContext(), 6));
        t.setCompoundDrawablesRelative(after ? null : mark, null, after ? mark : null, null);
    }

    /** Linha pequena e dourada, em maiúsculas, acima de um título. */
    static TextView kicker(Context c, String s) {
        TextView t = text(c, s.toUpperCase(Locale.ROOT), 10.5f, GOLD, HEAVY);
        t.setLetterSpacing(.12f);
        return t;
    }

    // ---------- Fundos ----------

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable round(int color, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable g = round(color, radiusPx);
        if (strokePx > 0) g.setStroke(strokePx, strokeColor);
        return g;
    }

    static GradientDrawable fade(GradientDrawable.Orientation o, int... colors) { return new GradientDrawable(o, colors); }

    /** Fundo com estados: focado (ou tocado), ativado (selecionado) e normal. */
    static StateListDrawable states(Drawable focused, Drawable activated, Drawable normal) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{android.R.attr.state_pressed}, focused);
        if (activated != null) s.addState(new int[]{android.R.attr.state_activated}, activated);
        s.addState(new int[]{}, normal);
        return s;
    }

    static ColorStateList textStates(int focused, int activated, int normal) {
        return new ColorStateList(new int[][]{
                {android.R.attr.state_focused}, {android.R.attr.state_pressed}, {android.R.attr.state_activated}, {}
        }, new int[]{focused, focused, activated, normal});
    }

    private static final int[] COVER_TONES = {0xFF3B1D72, 0xFF5B1338, 0xFF143A6B, 0xFF0F4B4D, 0xFF5A3A0C};

    /** Título sem capa oficial: capa Astral Prime, em cinco tons fixos por título. */
    static GradientDrawable astralCover(String name, float radiusPx) {
        int n = 0;
        for (int i = 0; name != null && i < name.length(); i++) n = (n * 31 + name.charAt(i)) % 9973;
        GradientDrawable g = fade(GradientDrawable.Orientation.TL_BR, COVER_TONES[n % 5], 0xFF170B30, 0xFF0B0714);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static CharSequence astralLabel(String name) {
        String title = Titles.display(name);
        SpannableStringBuilder text = new SpannableStringBuilder(title.length() > 60 ? title.substring(0, 59).trim() + "…" : title);
        int from = text.append("\n\n").length();
        text.append("ASTRAL PRIME");
        text.setSpan(new ForegroundColorSpan(GOLD), from, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new RelativeSizeSpan(.62f), from, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    // ---------- Peças ----------

    private static TextView pressable(TextView t, float side, float height, float gap) {
        Context c = t.getContext();
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, side), 0, dp(c, side), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setSingleLine(true);
        LinearLayout.LayoutParams lp = lp(WRAP, tap(c, height));
        lp.rightMargin = dp(c, gap);
        t.setLayoutParams(lp);
        return t;
    }

    /** Botão do destaque e das fichas: anel branco afastado no foco. A altura já inclui o espaço do anel. */
    static final float RING = 4.5f;
    static TextView pill(Context c, String label, boolean primary) {
        TextView t = text(c, label, 13.5f, primary ? INK : TEXT, HEAVY);
        float r = dp(c, 10.5f);
        int gap = dp(c, RING);
        t.setBackground(states(new LayerDrawable(new Drawable[]{round(0, r + gap, TEXT, dp(c, 2.2f)), new InsetDrawable(round(primary ? GOLD : 0x3DFFFFFF, r), gap)}),
                null, new InsetDrawable(round(primary ? GOLD : 0x24FFFFFF, r), gap)));
        return pressable(t, 24.5f, 39 + 2 * RING, 1);
    }

    /** Botão das outras telas: principal (dourado, com anel no foco) ou secundário (vidro, que fica dourado no foco). */
    static TextView button(Context c, String label, boolean primary) {
        TextView t = text(c, label, 13.5f, primary ? INK : TEXT, BOLD);
        float r = dp(c, 10);
        int ring = dp(c, 3);
        t.setBackground(primary ? states(round(0xFFFFD984, r, TEXT, ring), null, round(GOLD, r)) : glass(c, r));
        if (!primary) t.setTextColor(textStates(INK, TEXT, TEXT));
        return pressable(t, 18, 42, 10);
    }

    private static Drawable glass(Context c, float r) {
        return states(round(GOLD, r, 0xFFFFE5A6, dp(c, 1)), null, round(0x14FFFFFF, r, 0x29FFFFFF, dp(c, 1)));
    }

    /** Campo de texto: fundo escuro, com contorno dourado no foco. */
    static EditText field(Context c, String hint) {
        EditText field = new EditText(c);
        field.setHint(hint);
        field.setHintTextColor(MUTED);
        field.setTextColor(TEXT);
        field.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(c, 16));
        field.setTypeface(face(c, MEDIUM));
        float corner = dp(c, 10);
        field.setBackground(states(round(BG, corner, GOLD, dp(c, 2)), null, round(BG, corner, STROKE, dp(c, 1))));
        field.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        return field;
    }

    static void hideKeyboard(View field) {
        InputMethodManager keyboard = (InputMethodManager) field.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    /** Botão só com o ícone, como o de voltar no celular; `description` é lido em voz alta pelo aparelho. */
    static ImageView iconButton(Context c, int icon, String description, Runnable action) {
        ImageView b = new ImageView(c);
        int inset = dp(c, 12);
        b.setPadding(inset, inset, inset, inset);
        b.setImageResource(icon);
        b.setImageTintList(textStates(INK, TEXT, TEXT));
        b.setBackground(glass(c, dp(c, 12)));
        b.setContentDescription(description);
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = lp(tap(c, 48), tap(c, 48));
        lp.rightMargin = dp(c, 16);
        b.setLayoutParams(lp);
        return b;
    }

    /** Filtro: dourado no foco, contorno dourado quando é o escolhido. */
    static TextView chip(Context c, String label) {
        TextView t = text(c, label, 12, TEXT, BOLD);
        float r = dp(c, 9);
        t.setBackground(states(round(GOLD, r), round(SURFACE2, r, GOLD, dp(c, 1.5f)), round(SURFACE2, r, STROKE, dp(c, 1))));
        t.setTextColor(textStates(INK, GOLD, TEXT));
        return pressable(t, 15, 36, 8);
    }

    /** Filtro com o logo da plataforma (Netflix, Max…). */
    static View logoChip(Context c, String asset, String label) {
        FrameLayout f = new FrameLayout(c);
        float r = dp(c, 9);
        f.setBackground(states(round(0xFF2A2452, r, GOLD, dp(c, 2)), round(0xFF3A3370, r, alpha(GOLD, .8f), dp(c, 2)), round(SURFACE2, r, STROKE, dp(c, 1))));
        f.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        f.setFocusable(true);
        f.setClickable(true);
        f.setContentDescription(label);
        ImageView logo = new ImageView(c);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setAdjustViewBounds(true);
        f.addView(logo, flp(WRAP, MATCH, Gravity.CENTER));
        ImageLoader.load(logo, asset, dp(c, 90), android.R.color.transparent, true);
        LinearLayout.LayoutParams lp = lp(WRAP, tap(c, 36));
        lp.rightMargin = dp(c, 8);
        f.setLayoutParams(lp);
        f.setMinimumWidth(dp(c, 70));
        return f;
    }

    /** Selo pequeno (qualidade, situação do plano). */
    static TextView badge(Context c, String label, boolean gold) {
        TextView t = text(c, label, 11, gold ? INK : TEXT, BOLD);
        t.setBackground(round(gold ? GOLD : SURFACE2, dp(c, 6)));
        t.setPadding(dp(c, 8), dp(c, 3), dp(c, 8), dp(c, 3));
        LinearLayout.LayoutParams lp = lp(WRAP, WRAP);
        lp.rightMargin = dp(c, 8);
        t.setLayoutParams(lp);
        return t;
    }
}
