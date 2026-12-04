package br.com.astralprime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Pattern;

/**
 * Astral Kids: área só para crianças, com fundo roxo estrelado, letras arredondadas e abas
 * Início / Desenhos / Filmes / Canais (Músicas aparece quando a origem tem conteúdo musical).
 * Tudo vem das categorias infantis reais do catálogo e da faixa Infantil dos canais.
 */
public class KidsScreen implements Screen {

    private static final Typeface FUN = Typeface.create("casual", Typeface.BOLD);
    private static final int[] TILE = {0xFFFF6B9A, 0xFFFFB443, 0xFF35C9B5, 0xFF6C8CFF, 0xFFB66DFF, 0xFFFF7A59, 0xFF46C46E, 0xFF5B5FD6};

    /** Temas da aba Desenhos: palavras procuradas no título, gênero e categoria. */
    private static final String[][] THEMES = {
            {"🐾", "Animais", "animal|bicho|dino|cachorr|gat[oa]s?\\b|leao|urso|zoo|pinguim|peppa|patrulha canina|madagascar|panda|coelh|macac|elefante|tubarao|baleia|passaro|fazenda"},
            {"🗺️", "Aventura", "aventur|adventure|explor|viage|tesouro|pirata|jornada"},
            {"🎵", "Música e dança", "music|musica|cancao|cancoes|danc|cantad|galinha pintadinha|sing\\b|karaok|mundo bita|bita\\b"},
            {"✏️", "Aprender brincando", "aprend|educa|escola|abc|alfabet|numeros|ciencia|learn|cocomelon|blippi|sesamo|baby einstein|descobr"},
            {"🦸", "Super-heróis", "heroi|hero|super|liga da justica|vingador|aranha|batman|spider|marvel|pj masks|miraculous|ben 10|power rangers|tartaruga"},
            {"👑", "Princesas e fadas", "princes|fada|frozen|barbie|sereia|unicornio|cinderela|rapunzel|encant|sofia|magia"},
            {"🚗", "Carros e máquinas", "carro|cars\\b|caminh|trem|thomas|robo|robot|transform|maquin|veiculo|trator|blaze|hot wheels|aviao|planes"},
            {"🌙", "Para dormir", "dormir|ninar|sono|noite|lullab|sleep|\\blua\\b|soninho"},
    };
    private static final int MUSIC = 2;

    private final HomeActivity a;
    private final FrameLayout root;
    private final LinearLayout tabs;
    private final ScrollView scroll;
    private final LinearLayout body;
    private final ProgressBar progress;
    private final TextView status;
    private final List<TextView> tabViews = new ArrayList<>();
    private final List<String> tabKeys = new ArrayList<>();
    private String tab = "home";
    private boolean loaded, loading;
    private int token;

    private final List<Item> series = new ArrayList<>(), movies = new ArrayList<>();
    private final List<Item> channels = new ArrayList<>();
    private final Map<String, String> catOf = new java.util.HashMap<>();

    public KidsScreen(HomeActivity a) {
        this.a = a;
        root = new FrameLayout(a);
        root.addView(new StarSky(a), new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        LinearLayout col = Ui.column(a);
        col.setPadding(Ui.dp(a, 30), Ui.dp(a, 20), 0, 0);
        LinearLayout head = Ui.row(a);
        TextView brand = Ui.text(a, "Astral", 26, Ui.TEXT, FUN);
        TextView kids = Ui.text(a, "Kids", 26, 0xFFFFD23F, FUN);
        head.addView(brand);
        head.addView(kids);
        Ui.margins(kids, Ui.dp(a, 6), 0, Ui.dp(a, 30), 0);
        tabs = Ui.row(a);
        head.addView(tabs);
        col.addView(head, Ui.lp(Ui.MATCH, Ui.dp(a, 48)));

        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 60));
        body = Ui.column(a);
        scroll.addView(body, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        col.addView(scroll, Ui.lp(Ui.MATCH, 0, 1f));
        root.addView(col, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        progress = new ProgressBar(a);
        root.addView(progress, Ui.flp(Ui.dp(a, 44), Ui.dp(a, 44), Gravity.CENTER));
        status = Ui.text(a, "", 18, Ui.TEXT, FUN);
        status.setGravity(Gravity.CENTER);
        status.setVisibility(View.GONE);
        root.addView(status, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
    }

    @Override public View view() { return root; }

    @Override
    public void onShow() { if (!loaded && !loading) load(); }

    private void load() {
        loading = true;
        progress.setVisibility(View.VISIBLE);
        status.setVisibility(View.GONE);
        final int t = ++token;
        new Thread(() -> {
            List<Item> s = new ArrayList<>(), m = new ArrayList<>(), ch = new ArrayList<>();
            Map<String, String> cats = new java.util.HashMap<>();
            Api.ApiException err = null;
            try { collect(Catalog.load("series"), s, cats); } catch (Api.ApiException e) { err = e; }
            try { collect(Catalog.load("movie"), m, cats); } catch (Api.ApiException e) { err = e; }
            try {
                Channels.Lineup l = Channels.load(a);
                for (Channels.Channel c : l.bucket("infantil")) ch.add(Channels.asItem(a, c));
            } catch (Api.ApiException e) { err = e; }
            final Api.ApiException fe = err;
            a.runOnUiThread(() -> {
                if (t != token || a.isFinishing()) return;
                loading = false;
                progress.setVisibility(View.GONE);
                if (s.isEmpty() && m.isEmpty() && ch.isEmpty()) {
                    if (fe != null) a.handleApiError(fe, status);
                    else { status.setText("Ainda não encontramos conteúdo infantil no catálogo."); status.setVisibility(View.VISIBLE); }
                    return;
                }
                loaded = true;
                series.clear(); series.addAll(s);
                movies.clear(); movies.addAll(m);
                channels.clear(); channels.addAll(ch);
                catOf.clear(); catOf.putAll(cats);
                buildTabs();
                select("home", false);
            });
        }).start();
    }

    /** Itens das categorias infantis da seção, sem repetir títulos. */
    private static void collect(Catalog.Section sec, List<Item> out, Map<String, String> cats) {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Category c : sec.categories) {
            if (!Catalog.isKids(c.name)) continue;
            for (Item it : sec.items(c.id)) {
                if (!seen.add(Ui.norm(it.name == null ? it.id : it.name))) continue;
                out.add(it);
                cats.put(it.key(), c.name);
            }
        }
    }

    private void buildTabs() {
        tabs.removeAllViews();
        tabViews.clear();
        tabKeys.clear();
        addTab("home", "Início");
        if (!series.isEmpty()) addTab("cartoons", "Desenhos");
        if (!movies.isEmpty()) addTab("movies", "Filmes");
        if (!channels.isEmpty()) addTab("live", "Canais");
        if (!themed(MUSIC).isEmpty()) addTab("music", "Músicas");
    }

    private void addTab(String key, String label) {
        TextView t = Ui.text(a, label, 16, Ui.TEXT, FUN);
        float r = Ui.dp(a, 20);
        t.setBackground(Ui.states(Ui.round(0xFFFFD23F, r, Ui.TEXT, Ui.dp(a, 2)), Ui.round(0x33FFFFFF, r), Ui.round(0x00000000, r)));
        t.setTextColor(Ui.textStates(0xFF2A1260, Ui.TEXT, 0xFFD8CCFF));
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(v -> select(key, true));
        t.setOnFocusChangeListener((v, has) -> { if (has && !key.equals(tab)) select(key, false); });
        LinearLayout.LayoutParams lp = Ui.lp(Ui.WRAP, Ui.dp(a, 38));
        lp.rightMargin = Ui.dp(a, 6);
        tabs.addView(t, lp);
        tabViews.add(t);
        tabKeys.add(key);
    }

    private void select(String key, boolean focusBody) {
        tab = key;
        for (int i = 0; i < tabViews.size(); i++) tabViews.get(i).setActivated(tabKeys.get(i).equals(key));
        body.removeAllViews();
        scroll.scrollTo(0, 0);
        switch (key) {
            case "cartoons": buildCartoons(); break;
            case "movies": grid("Filmes para a família", movies, false); break;
            case "live": grid("Canais ao vivo", channels, true); break;
            case "music": grid("Músicas e cantigas", themed(MUSIC), false); break;
            default: buildHome();
        }
        if (focusBody) focusBody();
    }

    // ------------------------------------------------------------ abas

    private void buildHome() {
        if (!series.isEmpty()) {
            title("Seus amigos", "🌟");
            HorizontalScrollView hs = hrow();
            LinearLayout line = (LinearLayout) hs.getChildAt(0);
            List<Item> friends = series.subList(0, Math.min(14, series.size()));
            for (int i = 0; i < friends.size(); i++) line.addView(friend(friends.get(i), friends, i));
            body.addView(hs);
        }
        if (!series.isEmpty()) {
            title("Desenhos favoritos", "📺");
            List<Item> fav = series.size() > 14 ? series.subList(14, Math.min(40, series.size())) : series;
            body.addView(wideRow(fav));
        }
        if (!channels.isEmpty()) {
            title("Canais ao vivo", "🔴");
            HorizontalScrollView hs = hrow();
            LinearLayout line = (LinearLayout) hs.getChildAt(0);
            for (int i = 0; i < Math.min(channels.size(), 20); i++) line.addView(channelCard(channels.get(i), i));
            body.addView(hs);
        }
        if (!movies.isEmpty()) {
            title("Filmes para a família", "🍿");
            HorizontalScrollView hs = hrow();
            LinearLayout line = (LinearLayout) hs.getChildAt(0);
            List<Item> l = movies.subList(0, Math.min(30, movies.size()));
            for (int i = 0; i < l.size(); i++) line.addView(poster(l.get(i), l, i, 120));
            body.addView(hs);
        }
    }

    private String pickedTheme;

    private void buildCartoons() {
        title("Escolha um tema", "🎨");
        LinearLayout grid = Ui.column(a);
        LinearLayout line = null;
        int shown = 0;
        for (int i = 0; i < THEMES.length; i++) {
            List<Item> l = themed(i);
            if (l.isEmpty()) continue;
            if (shown % 4 == 0) { line = Ui.row(a); grid.addView(line); }
            line.addView(themeTile(i, l.size()));
            shown++;
        }
        if (shown > 0) body.addView(grid);
        List<Item> list = series;
        String label = "Todos os desenhos";
        if (pickedTheme != null) {
            for (int i = 0; i < THEMES.length; i++) if (THEMES[i][1].equals(pickedTheme)) { list = themed(i); label = pickedTheme; }
        }
        grid(label, list, false);
    }

    private List<Item> themed(int theme) {
        Pattern p = Pattern.compile(THEMES[theme][2]);
        List<Item> out = new ArrayList<>();
        for (List<Item> src : java.util.Arrays.asList(series, movies)) {
            for (Item it : src) {
                String hay = Ui.norm(it.name) + " " + Ui.norm(it.genre) + " " + Ui.norm(catOf.get(it.key()));
                if (p.matcher(hay).find()) out.add(it);
            }
        }
        return out;
    }

    // ------------------------------------------------------------ peças

    private void title(String text, String emoji) {
        TextView t = Ui.text(a, emoji + "  " + text, 20, Ui.TEXT, FUN);
        t.setPadding(Ui.dp(a, 4), Ui.dp(a, 14), 0, Ui.dp(a, 8));
        body.addView(t);
    }

    private HorizontalScrollView hrow() {
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        LinearLayout line = Ui.row(a);
        line.setClipChildren(false);
        line.setPadding(Ui.dp(a, 6), Ui.dp(a, 8), Ui.dp(a, 60), Ui.dp(a, 8));
        hs.addView(line);
        return hs;
    }

    /** "Seus amigos": círculo com o pôster e o nome embaixo. */
    private View friend(Item it, List<Item> row, int index) {
        int size = Ui.dp(a, 96);
        LinearLayout box = Ui.column(a);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout ring = new FrameLayout(a);
        GradientDrawable on = new GradientDrawable(); on.setShape(GradientDrawable.OVAL); on.setColor(0xFFFFD23F);
        GradientDrawable off = new GradientDrawable(); off.setShape(GradientDrawable.OVAL); off.setColor(TILE[index % TILE.length]);
        ring.setBackground(Ui.states(on, null, off));
        int p = Ui.dp(a, 4);
        ring.setPadding(p, p, p, p);
        ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable clip = new GradientDrawable(); clip.setShape(GradientDrawable.OVAL); clip.setColor(0xFF2A1260);
        img.setBackground(clip);
        img.setClipToOutline(true);
        ring.addView(img, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        ImageLoader.load(img, it.image, size, R.drawable.placeholder_poster);
        box.addView(ring, Ui.lp(size, size));
        TextView name = Ui.text(a, it.name, 13, Ui.TEXT, FUN);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams np = Ui.lp(size + Ui.dp(a, 12), Ui.WRAP);
        np.topMargin = Ui.dp(a, 6);
        box.addView(name, np);
        clickable(ring, it, row, index, 1.1f);
        LinearLayout.LayoutParams lp = Ui.lp(Ui.WRAP, Ui.WRAP);
        lp.rightMargin = Ui.dp(a, 14);
        box.setLayoutParams(lp);
        return box;
    }

    /** "Desenhos favoritos": cartões largos e arredondados com o nome. */
    private View wideRow(List<Item> l) {
        HorizontalScrollView hs = hrow();
        LinearLayout line = (LinearLayout) hs.getChildAt(0);
        for (int i = 0; i < l.size(); i++) {
            Item it = l.get(i);
            FrameLayout card = new FrameLayout(a);
            float r = Ui.dp(a, 18);
            card.setBackground(Ui.states(Ui.round(TILE[i % TILE.length], r, 0xFFFFD23F, Ui.dp(a, 4)), null, Ui.round(TILE[i % TILE.length], r)));
            card.setClipToOutline(true);
            ImageView img = new ImageView(a);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(img, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            ImageLoader.load(img, it.backdrop != null ? it.backdrop : it.image, Ui.dp(a, 230), R.drawable.placeholder_poster);
            View shade = new View(a);
            shade.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, 0x00000000, 0x00000000, 0xDD1A0B45));
            card.addView(shade, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            TextView name = Ui.text(a, it.name, 15, Ui.TEXT, FUN);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            int pad = Ui.dp(a, 10);
            name.setPadding(pad, pad, pad, pad);
            card.addView(name, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
            String cat = catOf.get(it.key());
            if (cat != null) {
                TextView tag = Ui.text(a, Hero.clean(cat), 11, 0xFF2A1260, FUN);
                tag.setBackground(Ui.round(0xFFFFD23F, Ui.dp(a, 10)));
                tag.setPadding(Ui.dp(a, 8), Ui.dp(a, 3), Ui.dp(a, 8), Ui.dp(a, 3));
                tag.setSingleLine(true);
                FrameLayout.LayoutParams tp = Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.START);
                tp.setMargins(pad, pad, pad, 0);
                card.addView(tag, tp);
            }
            clickable(card, it, l, i, 1.06f);
            LinearLayout.LayoutParams lp = Ui.lp(Ui.dp(a, 230), Ui.dp(a, 136));
            lp.rightMargin = Ui.dp(a, 14);
            line.addView(card, lp);
        }
        return hs;
    }

    private View channelCard(Item it, int index) {
        FrameLayout card = new FrameLayout(a);
        float r = Ui.dp(a, 16);
        card.setBackground(Ui.states(Ui.round(0xFFFFFFFF, r, 0xFFFFD23F, Ui.dp(a, 4)), null, Ui.round(0xF2FFFFFF, r)));
        ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = Ui.dp(a, 14);
        img.setPadding(p, p, p, Ui.dp(a, 24));
        card.addView(img, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        ImageLoader.load(img, it.image, Ui.dp(a, 120), android.R.color.transparent, true);
        TextView name = Ui.text(a, it.name, 12, 0xFF2A1260, FUN);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams np = Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM);
        np.bottomMargin = Ui.dp(a, 7);
        card.addView(name, np);
        TextView live = Ui.text(a, "AO VIVO", 9, Ui.TEXT, Ui.BOLD);
        live.setBackground(Ui.round(Ui.LIVE, Ui.dp(a, 6)));
        live.setPadding(Ui.dp(a, 5), Ui.dp(a, 2), Ui.dp(a, 5), Ui.dp(a, 2));
        FrameLayout.LayoutParams lpL = Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.END);
        lpL.setMargins(0, Ui.dp(a, 6), Ui.dp(a, 6), 0);
        card.addView(live, lpL);
        clickable(card, it, channels, index, 1.08f);
        LinearLayout.LayoutParams lp = Ui.lp(Ui.dp(a, 160), Ui.dp(a, 100));
        lp.rightMargin = Ui.dp(a, 14);
        card.setLayoutParams(lp);
        return card;
    }

    private View poster(Item it, List<Item> row, int index, int widthDp) {
        FrameLayout card = new FrameLayout(a);
        float r = Ui.dp(a, 14);
        card.setBackground(Ui.states(Ui.round(0xFF2A1260, r, 0xFFFFD23F, Ui.dp(a, 4)), null, Ui.round(0xFF2A1260, r)));
        card.setClipToOutline(true);
        ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(img, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        ImageLoader.load(img, it.image, Ui.dp(a, widthDp), R.drawable.placeholder_poster);
        if (it.image == null) {
            TextView name = Ui.text(a, it.name, 13, Ui.TEXT, FUN);
            name.setMaxLines(3);
            name.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), Ui.dp(a, 8));
            card.addView(name, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
        }
        clickable(card, it, row, index, 1.08f);
        LinearLayout.LayoutParams lp = Ui.lp(Ui.dp(a, widthDp), Ui.dp(a, widthDp * 1.5f));
        lp.rightMargin = Ui.dp(a, 14);
        lp.bottomMargin = Ui.dp(a, 14);
        card.setLayoutParams(lp);
        return card;
    }

    private View themeTile(int i, int count) {
        LinearLayout tile = Ui.column(a);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        float r = Ui.dp(a, 18);
        boolean picked = THEMES[i][1].equals(pickedTheme);
        int color = TILE[i % TILE.length];
        tile.setBackground(Ui.states(Ui.round(color, r, 0xFFFFD23F, Ui.dp(a, 4)), Ui.round(color, r, Ui.TEXT, Ui.dp(a, 3)), Ui.round(color, r)));
        tile.setActivated(picked);
        tile.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 12), 0);
        tile.setFocusable(true);
        tile.setClickable(true);
        TextView emoji = Ui.text(a, THEMES[i][0], 26, Ui.TEXT, Ui.BOLD);
        TextView name = Ui.text(a, THEMES[i][1], 16, Ui.TEXT, FUN);
        name.setSingleLine(true);
        TextView n = Ui.text(a, count + (count == 1 ? " título" : " títulos"), 12, 0xEEFFFFFF, Ui.MEDIUM);
        tile.addView(emoji);
        tile.addView(name);
        tile.addView(n);
        Ui.margins(name, 0, Ui.dp(a, 4), 0, Ui.dp(a, 2));
        Ui.focusZoom(tile, 1.06f);
        final String label = THEMES[i][1];
        tile.setOnClickListener(v -> {
            pickedTheme = label.equals(pickedTheme) ? null : label;
            select("cartoons", false);
            focusTheme(label);
        });
        tile.setContentDescription(label + ", " + count + " títulos");
        LinearLayout.LayoutParams lp = Ui.lp(Ui.dp(a, 190), Ui.dp(a, 104));
        lp.rightMargin = Ui.dp(a, 14);
        lp.bottomMargin = Ui.dp(a, 14);
        tile.setLayoutParams(lp);
        return tile;
    }

    private void focusTheme(String label) {
        body.post(() -> {
            View v = findByDescription(body, label + ",");
            if (v != null) v.requestFocus();
        });
    }

    private static View findByDescription(View v, String prefix) {
        CharSequence d = v.getContentDescription();
        if (d != null && d.toString().startsWith(prefix)) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { View f = findByDescription(g.getChildAt(i), prefix); if (f != null) return f; }
        }
        return null;
    }

    /** Grade de pôsteres (ou de canais), 6 por linha, até 72 itens. */
    private void grid(String label, List<Item> items, boolean live) {
        title(label + "  ·  " + items.size(), live ? "📡" : "✨");
        int per = live ? 5 : 7;
        List<Item> l = items.size() > 72 ? items.subList(0, 72) : items;
        LinearLayout line = null;
        for (int i = 0; i < l.size(); i++) {
            if (i % per == 0) { line = Ui.row(a); line.setClipChildren(false); line.setPadding(Ui.dp(a, 6), Ui.dp(a, 4), 0, 0); body.addView(line); }
            line.addView(live ? channelCard(l.get(i), i) : poster(l.get(i), l, i, 112));
        }
    }

    private void clickable(View v, Item it, List<Item> row, int index, float zoom) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setContentDescription(it.name);
        Ui.focusZoom(v, zoom);
        v.setOnClickListener(x -> Nav.open(a, it, row, index));
    }

    private void focusBody() {
        body.post(() -> {
            View f = firstFocusable(body);
            if (f != null) f.requestFocus();
        });
    }

    private static View firstFocusable(View v) {
        if (v.isFocusable() && v.getVisibility() == View.VISIBLE) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { View f = firstFocusable(g.getChildAt(i)); if (f != null) return f; }
        }
        return null;
    }

    @Override
    public void focusDefault() {
        for (int i = 0; i < tabViews.size(); i++) if (tabKeys.get(i).equals(tab)) { tabViews.get(i).requestFocus(); return; }
        if (!tabViews.isEmpty()) tabViews.get(0).requestFocus();
    }

    @Override
    public boolean onBack() {
        View f = a.getCurrentFocus();
        if (f != null && HomeActivity.isInside(f, body)) {
            if (pickedTheme != null && "cartoons".equals(tab)) { String p = pickedTheme; pickedTheme = null; select("cartoons", false); focusTheme(p); return true; }
            focusDefault();
            return true;
        }
        return false;
    }

    @Override public void onResume() { }

    @Override public void onDestroy() { token++; }

    /** Céu roxo com estrelas e bolinhas coloridas (desenhado uma vez, sem imagens). */
    static final class StarSky extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float[] stars;
        StarSky(Context c) {
            super(c);
            setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF4A22A8, 0xFF2B1373, 0xFF170A45}));
        }
        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            if (stars == null) {
                Random r = new Random(7);
                stars = new float[90 * 3];
                for (int i = 0; i < 90; i++) { stars[i * 3] = r.nextFloat(); stars[i * 3 + 1] = r.nextFloat(); stars[i * 3 + 2] = 0.6f + r.nextFloat() * 1.8f; }
            }
            float d = getResources().getDisplayMetrics().density;
            paint.setColor(0x14FFFFFF);
            canvas.drawCircle(w * 0.92f, h * 0.12f, 160 * d, paint);
            paint.setColor(0x10FF6B9A);
            canvas.drawCircle(w * 0.08f, h * 0.95f, 200 * d, paint);
            paint.setColor(0x1235C9B5);
            canvas.drawCircle(w * 0.6f, h * 1.05f, 140 * d, paint);
            for (int i = 0; i < 90; i++) {
                paint.setColor(i % 9 == 0 ? 0xCCFFD23F : 0x99FFFFFF);
                canvas.drawCircle(stars[i * 3] * w, stars[i * 3 + 1] * h, stars[i * 3 + 2] * d, paint);
            }
            // Lua no canto.
            paint.setColor(0xFFFFE9A8);
            canvas.drawCircle(w - 70 * d, 54 * d, 22 * d, paint);
            paint.setColor(0xFF34188A);
            canvas.drawCircle(w - 60 * d, 47 * d, 20 * d, paint);
        }
    }
}
