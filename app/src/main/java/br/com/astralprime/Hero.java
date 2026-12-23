package br.com.astralprime;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Destaque do título em foco: imagem de fundo com degradê, título grande, ficha (ano · nota ·
 * duração · gêneros · plataforma) e sinopse. Os detalhes vêm de /api/info com atraso curto, para não
 * consultar a origem a cada passo do controle.
 */
public class Hero extends FrameLayout {

    private static final LruCache<String, JSONObject> infoCache = new LruCache<>(120);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ImageView backdrop, poster;
    private final TextView kicker, title, subtitle, meta, plot;
    private final ImageView platLogo;
    private final TitlePreview preview;
    private final LinearLayout actions;
    private final TextView play, details, favorite;
    private Item current;
    private Runnable pending;
    private String platform;
    private final View fadeX, fadeY;
    private final LinearLayout col;
    private final TextView badge;
    private final View floor;
    private Rows.TopExit upExit;
    private boolean fullBleed;
    /** Filmes e Séries: sem logo acima do título (os chips já mostram a plataforma), sinopse em 2 linhas. */
    private boolean sala;
    private float shelfTop = BrowseScreen.HOME_SHELF_TOP;
    private int insetLeft;
    private int ambientBase=Ui.STAGE, ambientEnd=Ui.STAGE;

    public Hero(HomeActivity c, Rows rows) {
        super(c);
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline out) {
                out.setRoundRect(0, 0, view.getWidth(), view.getHeight(), Ui.dp(c, 19));
            }
        });
        setClipToOutline(true);
        backdrop = new ImageView(c);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setAlpha(0.79f);
        FrameLayout.LayoutParams bp = Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.END);
        addView(backdrop, bp);
        preview = new TitlePreview(c);
        addView(preview, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.END));
        fadeX = new View(c);
        fadeX.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, Ui.BG, Ui.alpha(Ui.BG, 0.85f), Ui.alpha(Ui.BG, 0.15f)));
        addView(fadeX, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.START));
        // Base da tela, abaixo da arte: cor lisa atrás das prateleiras.
        floor = new View(c);
        floor.setVisibility(GONE);
        addView(floor, Ui.flp(Ui.MATCH, 0, Gravity.BOTTOM));
        fadeY = new View(c);
        fadeY.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, 0x00000000, Ui.BG));
        addView(fadeY, Ui.flp(Ui.MATCH, Ui.dp(c, 112), Gravity.BOTTOM));
        poster = new ImageView(c);
        poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        poster.setVisibility(GONE);
        FrameLayout.LayoutParams posterParams=Ui.flp(Ui.dp(c,160),Ui.MATCH,Gravity.END);
        posterParams.setMargins(0,Ui.dp(c,8),Ui.dp(c,18),Ui.dp(c,8));
        addView(poster,posterParams);

        col = Ui.column(c);
        col.setGravity(Gravity.BOTTOM);
        col.setPadding(Ui.dp(c,24), 0, Ui.dp(c,12), Ui.dp(c,19));
        kicker = Ui.kicker(c, "");
        platLogo = new ImageView(c);
        platLogo.setScaleType(ImageView.ScaleType.FIT_START);
        platLogo.setAdjustViewBounds(true);
        platLogo.setVisibility(GONE);
        title = Ui.heading(c, "", 48);
        title.setMaxLines(2);
        subtitle = Ui.text(c, "", 18, Ui.SOFT, Ui.heavy(c));
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        subtitle.setVisibility(GONE);
        meta = Ui.text(c, "", 13.5f, Ui.SOFT, Ui.face(c, 600));
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        plot = Ui.text(c, "", 14, 0xFFD9D5F2, Ui.MEDIUM);
        plot.setMaxLines(2);
        plot.setEllipsize(TextUtils.TruncateAt.END);
        plot.setLineSpacing(Ui.dp(c, 3), 1f);
        col.addView(platLogo, Ui.lp(Ui.WRAP, Ui.dp(c, 24)));
        Ui.margins(platLogo, 0, 0, 0, Ui.dp(c, 8));
        // Selo "Nº 3 HOJE" (Top 10) ao lado do tipo/categoria.
        LinearLayout kickerRow = Ui.row(c);
        kickerRow.setGravity(Gravity.CENTER_VERTICAL);
        badge = Ui.text(c, "", 11, 0xFF211606, Ui.BOLD);
        badge.setBackground(Ui.round(Ui.GOLD, Ui.dp(c, 4)));
        badge.setPadding(Ui.dp(c, 7), Ui.dp(c, 2), Ui.dp(c, 7), Ui.dp(c, 2));
        badge.setVisibility(GONE);
        kickerRow.addView(badge, Ui.lp(Ui.WRAP, Ui.WRAP));
        Ui.margins(badge, 0, 0, Ui.dp(c, 9), 0);
        kickerRow.addView(kicker, Ui.lp(Ui.WRAP, Ui.WRAP));
        col.addView(kickerRow, Ui.lp(Ui.MATCH, Ui.WRAP));
        col.addView(title, Ui.lp(Ui.MATCH, Ui.WRAP));
        col.addView(subtitle, Ui.lp(Ui.MATCH, Ui.WRAP));
        col.addView(meta, Ui.lp(Ui.MATCH, Ui.WRAP));
        col.addView(plot, Ui.lp(Ui.MATCH, Ui.WRAP));
        actions = Ui.row(c);
        actions.setVisibility(GONE);
        col.addView(actions, Ui.lp(Ui.MATCH, Ui.WRAP));
        play = action(c, "▶  Assistir", true, () -> {
            if (current == null) return;
            preview.stop();
            if ("collection".equals(current.type)) Nav.open(c, current, java.util.Collections.singletonList(current), 0);
            else Nav.playTitle(c, current);
        });
        details = action(c, "Detalhes", false, () -> {
            if (current == null) return;
            preview.stop();
            Nav.detail(c, current);
        });
        favorite = action(c, "+ Minha lista", false, () -> {
            if (current == null) return;
            Store.toggleFavorite(c, current);
            updateFavorite();
        });
        for (TextView button : new TextView[]{play, details, favorite}) {
            button.setOnKeyListener((v, key, event) -> {
                if (event.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
                if (key == android.view.KeyEvent.KEYCODE_DPAD_DOWN) { rows.focusCurrent(); return true; }
                if (key == android.view.KeyEvent.KEYCODE_DPAD_UP) return upExit != null && upExit.up();
                return false;
            });
        }
        Ui.margins(kickerRow, 0, 0, 0, Ui.dp(c, 6));
        Ui.margins(meta, 0, Ui.dp(c, 8), 0, 0);
        Ui.margins(plot, 0, Ui.dp(c, 10), 0, 0);
        FrameLayout.LayoutParams cp = Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.BOTTOM | Gravity.START);
        cp.rightMargin = Ui.dp(c, 195);
        addView(col, cp);
    }

    public void setPlatform(String p) { platform = p; }

    /**
     * Destaque do Início (e das salas de Filmes e Séries): arte no canto superior direito, texto e
     * botões à esquerda, prateleira embaixo. Medidas do desenho 1280×720 convertidas para 960×540.
     */
    public void setFullBleed(int left) {
        fullBleed = true;
        insetLeft = left;
        setClipToOutline(false);
        backdrop.setAlpha(1f);
        plot.setVisibility(GONE);
        details.setVisibility(GONE);
        platLogo.setVisibility(GONE);
        floor.setVisibility(VISIBLE);
        col.setGravity(Gravity.TOP);
        col.setClipToPadding(false); // o anel do botão passa da margem
        col.setClipChildren(false);
        actions.setClipChildren(false);
        Ui.margins(subtitle, 0, Ui.dp(getContext(), 2), 0, 0);
        Ui.margins(meta, 0, Ui.dp(getContext(), 9), 0, 0);
        // O anel do foco faz parte do botão: recua para o dourado alinhar com o texto.
        Ui.margins(actions, -Ui.dp(getContext(), Ui.RING), Ui.dp(getContext(), 14), 0, 0);
        requestLayout();
    }

    /** Para onde vai o "para cima" nos botões (menu ou chips das plataformas). */
    void setUpExit(Rows.TopExit exit) { upExit = exit; }

    boolean focusActions() {
        return getVisibility() == VISIBLE && current != null && actions.getVisibility() == VISIBLE && play.requestFocus();
    }

    /** Volta do player/ficha: "Minha lista" pode ter mudado. */
    void refresh() { if (current != null) syncActions(); }

    private void syncActions() {
        boolean collectionItem = "collection".equals(current.type), episode = current.seriesId != null;
        boolean vod = "movie".equals(current.type) || "series".equals(current.type);
        actions.setVisibility(vod || collectionItem ? VISIBLE : GONE);
        play.setText(collectionItem ? "▶  Ver filmes" : current.resumeMs > 0 ? "▶  Continuar" : "▶  Assistir");
        details.setVisibility(fullBleed || episode || collectionItem ? GONE : VISIBLE);
        favorite.setVisibility(episode || collectionItem || !vod ? GONE : VISIBLE);
        if (favorite.getVisibility() == VISIBLE) updateFavorite();
    }

    /** Chips das plataformas acima do texto empurram o destaque para baixo. */
    void setChips(boolean visible) {
        if (chips == visible) return;
        chips = visible;
        placeText();
    }
    private boolean chips;

    private void placeText() {
        Context c = getContext();
        col.setPadding(insetLeft, Ui.dp(c, chips ? 122 : 103), 0, 0);
        Ui.margins(actions, -Ui.dp(c, Ui.RING), Ui.dp(c, chips ? 4 : 14), 0, 0);
    }

    /**
     * Capa das salas de Filmes e Séries: igual à do Início, com as prateleiras a partir de
     * `shelfTop` (fração da altura) e espaço em cima para os chips das plataformas.
     */
    public void setSala(float shelfTop) {
        sala = true;
        this.shelfTop = shelfTop;
        requestLayout();
    }

    /** Cores do selo (padrão dourado; nas salas, a cor da plataforma). */
    public void setBadgeStyle(int background, int text) {
        badge.setBackground(Ui.round(background, Ui.dp(getContext(), 4)));
        badge.setTextColor(text);
    }

    /** Selo do Top 10 ("Nº 3 HOJE") ou null para esconder. */
    public void setBadge(String text) {
        badge.setVisibility(text == null ? GONE : VISIBLE);
        if (text != null) badge.setText(text);
    }

    private TextView action(Context context, String label, boolean primary, Runnable start) {
        TextView button = Ui.pill(context, label, primary);
        actions.addView(button);
        button.setOnClickListener(v -> start.run());
        return button;
    }

    private void updateFavorite() {
        favorite.setText(Store.isFavorite(getContext(), current.type, current.id) ? "✓ Minha lista" : "+ Minha lista");
    }

    /** Ajusta as sombras e a cor do texto pequeno ao visual da plataforma escolhida. */
    public void setTheme(PlatformTheme t) {
        boolean def = t == null || t.isDefault();
        ambientBase=def?Ui.STAGE:t.bgTop;
        ambientEnd=def?Ui.STAGE:t.bgBottom;
        tintArtwork(null);
        kicker.setTextColor(def ? Ui.GOLD : t.accent == Ui.TEXT ? Ui.MUTED : t.accent);
    }

    /** Logo da plataforma acima do título (Netflix, Max, Globoplay...). */
    private void showLogo(String plat) {
        String logo = sala || fullBleed ? null : Logos.platform(plat);
        platLogo.setVisibility(logo == null ? GONE : VISIBLE);
        if (logo != null) ImageLoader.load(platLogo, logo, Ui.dp(getContext(), 120), android.R.color.transparent, true);
    }

    public void show(Item it, String categoryName) {
        if (it == null) return;
        current = it;
        syncActions();
        preview.show(it);
        tintArtwork(null);
        String kind = "live".equals(it.type) ? "Canal ao vivo" : "series".equals(it.type) ? "Série" : "collection".equals(it.type) ? "Coletânea de filmes" : "Filme";
        String plat = platform != null ? platform : Catalog.platformOf(categoryName);
        showLogo(plat);
        if (Logos.platform(plat) != null) plat = null;
        kicker.setText((kind + (categoryName != null && !"live".equals(it.type) ? " · " + clean(categoryName) : "")).toUpperCase(java.util.Locale.ROOT));
        String[] name = "live".equals(it.type) || "collection".equals(it.type) ? new String[]{it.name == null ? "" : it.name, ""} : Titles.split(it.name);
        title.setText(name[0]);
        float size = name[0].length() > 34 ? (chips ? 23 : 28) : name[0].length() > 19 ? (chips ? 29 : 35) : (chips ? 35 : 48);
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(getContext(), size));
        int slack = Ui.slack(getContext(), size);
        Ui.margins(title, 0, -slack, 0, -slack);
        subtitle.setText(name[1]);
        subtitle.setVisibility(name[1].isEmpty() ? GONE : VISIBLE);
        List<String> m = new ArrayList<>();
        if (yearOf(it) != null) m.add(yearOf(it));
        if (Titles.stars(it.rating) != null) m.add(Titles.stars(it.rating));
        if (it.genre != null && !it.genre.isEmpty()) m.add(Titles.genres(it.genre));
        if (plat != null) m.add(plat);
        if (it.subtitle != null) m.add(it.subtitle);
        meta.setText(TextUtils.join("  ·  ", m));
        plot.setText(it.plot == null ? "" : it.plot);
        showArtwork(it.backdrop,it.image);
        if (pending != null) ui.removeCallbacks(pending);
        if ("movie".equals(it.type) || "series".equals(it.type)) {
            final Item target = it;
            pending = () -> fetch(target, categoryName);
            ui.postDelayed(pending, 380);
        }
    }

    private void fetch(Item it, String categoryName) {
        String key = Api.user()+":"+it.key();
        JSONObject hit = infoCache.get(key);
        if (hit != null) { apply(it, hit, categoryName); return; }
        new Thread(() -> {
            try {
                JSONObject j = Api.info(it.type, it.id);
                infoCache.put(key, j);
                ui.post(() -> apply(it, j, categoryName));
            } catch (Exception ignore) { }
        }).start();
    }

    private void apply(Item it, JSONObject j, String categoryName) {
        if (it != current) return;
        preview.details(it, j);
        JSONObject info = j.optJSONObject("info");
        if (info == null) return;
        List<String> m = new ArrayList<>();
        String year = s(info, "releasedate", "releaseDate", "year");
        if (year.length() >= 4) m.add(year.substring(0, 4)); else if (yearOf(it) != null) m.add(yearOf(it));
        String r = Titles.stars(s(info, "rating"));
        if (r == null) r = Titles.stars(it.rating);
        if (r != null) m.add(r);
        String dur = duration(info);
        if (dur != null) m.add(dur);
        String genre = Titles.genres(s(info, "genre"));
        if (!genre.isEmpty()) m.add(genre);
        String plat = platform != null ? platform : Catalog.platformOf(categoryName);
        if (plat != null && Logos.platform(plat) == null) m.add(plat);
        meta.setText(TextUtils.join("  ·  ", m));
        String p = s(info, "plot", "description");
        if (!p.isEmpty()) plot.setText(p);
        String bd = backdropOf(info);
        if (bd != null) showArtwork(bd,it.image);
    }

    private void showArtwork(String landscape,String cover) {
        Item selected=current;
        if (landscape != null && !landscape.isEmpty() && !landscape.startsWith(ImageLoader.ASSET)) {
            backdrop.setVisibility(VISIBLE);
            poster.setVisibility(GONE);
            ImageLoader.load(backdrop,landscape,Ui.dp(getContext(),fullBleed?960:600),0,false,
                    bitmap -> { if(selected==current)tintArtwork(bitmap); });
            return;
        }
        backdrop.setVisibility(GONE);
        poster.setVisibility(cover==null || cover.startsWith(ImageLoader.ASSET) ? GONE : VISIBLE);
        if(poster.getVisibility()==VISIBLE) ImageLoader.load(poster,cover,Ui.dp(getContext(),190),0,false,
                bitmap -> { if(selected==current)tintArtwork(bitmap); });
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (width <= 0 || width == oldWidth) return;
        FrameLayout.LayoutParams artwork = (FrameLayout.LayoutParams) backdrop.getLayoutParams();
        int artHeight = Math.round(height * .654f);
        artwork.width = fullBleed ? Math.round(width * .704f) : width * 3 / 4;
        if (fullBleed) { artwork.height = artHeight; artwork.gravity = Gravity.TOP | Gravity.END; }
        backdrop.setLayoutParams(artwork);
        FrameLayout.LayoutParams video = (FrameLayout.LayoutParams) preview.getLayoutParams();
        video.width = artwork.width;
        if (fullBleed) { video.height = artwork.height; video.gravity = artwork.gravity; }
        preview.setLayoutParams(video);
        if (fullBleed) {
            FrameLayout.LayoutParams side = (FrameLayout.LayoutParams) fadeX.getLayoutParams();
            side.width = artwork.width + Ui.dp(getContext(), 2); side.height = artHeight; side.gravity = Gravity.TOP | Gravity.END;
            fadeX.setLayoutParams(side);
            FrameLayout.LayoutParams shade = (FrameLayout.LayoutParams) fadeY.getLayoutParams();
            shade.topMargin = Math.round(height * .375f); shade.height = artHeight - shade.topMargin + 1; shade.gravity = Gravity.TOP;
            fadeY.setLayoutParams(shade);
            FrameLayout.LayoutParams base = (FrameLayout.LayoutParams) floor.getLayoutParams();
            base.height = height - artHeight;
            floor.setLayoutParams(base);
            placeText();
            FrameLayout.LayoutParams text = (FrameLayout.LayoutParams) col.getLayoutParams();
            text.rightMargin = 0;
            text.width = insetLeft + Ui.dp(getContext(), 420);
            col.setLayoutParams(text);
            FrameLayout.LayoutParams cover = (FrameLayout.LayoutParams) poster.getLayoutParams();
            cover.height = Math.round(height * .42f);
            cover.width = cover.height * 2 / 3;
            cover.gravity = Gravity.TOP | Gravity.END;
            cover.setMargins(0, Ui.dp(getContext(), chips ? 116 : 78), Ui.dp(getContext(), 60), 0);
            poster.setLayoutParams(cover);
            // Medidas trocadas no meio da passada de layout só valem na próxima.
            post(this::requestLayout);
        }
    }

    private void tintArtwork(android.graphics.Bitmap bitmap) {
        if (fullBleed) {
            // Fundo liso: o degradê fica só sobre a arte, como no desenho.
            setBackgroundColor(ambientBase);
            floor.setBackgroundColor(ambientEnd);
            fadeX.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, ambientBase, Ui.alpha(ambientBase, .6f), Ui.alpha(ambientBase, 0f), Ui.alpha(ambientBase, 0f)));
            fadeY.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, Ui.alpha(ambientEnd, 0f), ambientEnd));
            return;
        }
        int tone=ambientBase;
        if(bitmap!=null&&!bitmap.isRecycled()){
            float[] hsv=new float[3];
            float best=0;
            int picked=0;
            for(int row=1;row<8;row++)for(int col=1;col<8;col++){
                int color=bitmap.getPixel(col*(bitmap.getWidth()-1)/8,row*(bitmap.getHeight()-1)/8);
                android.graphics.Color.colorToHSV(color,hsv);
                float value=hsv[1]*hsv[2]*(1.25f-hsv[2]);
                if(value>best){ best=value; picked=color; }
            }
            if(best>0.1f){
                android.graphics.Color.colorToHSV(picked,hsv);
                hsv[1]=Math.min(.65f,hsv[1]);
                hsv[2]=.28f;
                tone=android.graphics.Color.HSVToColor(hsv);
            }
        }
        setBackground(Ui.fade(GradientDrawable.Orientation.TR_BL,tone,ambientBase,ambientEnd));
        fadeX.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT,Ui.alpha(tone,.9f),Ui.alpha(ambientBase,.48f),0x00000000));
        fadeY.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM,0x00000000,Ui.alpha(ambientEnd,.54f),ambientEnd));
    }

    /** Ano informado pela origem ou, na falta dele, o que vem no nome do catálogo. */
    private static String yearOf(Item it) {
        if (it.year != null && !it.year.isEmpty()) return it.year.length() > 4 ? it.year.substring(0, 4) : it.year;
        int y = "movie".equals(it.type) || "series".equals(it.type) ? Catalog.year(it) : 0;
        return y > 0 ? String.valueOf(y) : null;
    }

    public static String backdropOf(JSONObject info) {
        JSONArray arr = info.optJSONArray("backdrop_path");
        if (arr != null && arr.length() > 0) { String b = arr.optString(0, ""); if (!b.isEmpty()) return b; }
        String b = info.optString("backdrop_path", "");
        if (!b.isEmpty() && !b.startsWith("[")) return b;
        return null;
    }

    public static String duration(JSONObject info) {
        if (info == null) return null;
        long secs = info.optLong("duration_secs", 0);
        if (secs > 0) return formatDuration(secs);
        String d = s(info, "duration", "runtime");
        if (d.matches("(?:\\d{1,3}:)?[0-5]?\\d:[0-5]\\d")) {
            String[] p = d.split(":");
            secs = 0;
            for (String part : p) secs = secs * 60 + Integer.parseInt(part);
            return formatDuration(secs);
        }
        return d.isEmpty() || d.matches("(?i)0+(?:\\s*(?:min|m|s))?") ? null : d;
    }

    static String formatDuration(long seconds) {
        if (seconds <= 0) return null;
        if (seconds < 60) return "<1 min";
        long h = seconds / 3600, min = seconds % 3600 / 60;
        return h > 0 ? h + "h" + String.format(java.util.Locale.ROOT, "%02d", min) : min + " min";
    }

    public static String rating(String r) {
        if (r == null) return null;
        try {
            double v = Double.parseDouble(r.replace(',', '.'));
            if (v <= 0) return null;
            return String.format(java.util.Locale.ROOT, "%.1f", v);
        } catch (Exception e) { return null; }
    }

    static String s(JSONObject o, String... keys) {
        if (o == null) return "";
        for (String k : keys) {
            String v = o.optString(k, "");
            if (v != null && !v.trim().isEmpty() && !"null".equals(v.trim())) return v.trim();
        }
        return "";
    }

    /** Tira prefixos técnicos comuns dos nomes de categoria ("FILMES | AÇÃO" → "Ação"). */
    static String clean(String category) {
        if (category == null) return "";
        String c = category.replaceAll("^[^|:]*[|:]\\s*", "").replaceAll("(?i)^(filmes?|s[eé]ries?)\\s*-\\s*(?=\\S)", "").replaceAll("[\\s*]+$", "").trim();
        return c.isEmpty() ? category.trim() : c;
    }

    public void release() {
        if (pending != null) ui.removeCallbacks(pending);
        preview.dispose();
    }
}
