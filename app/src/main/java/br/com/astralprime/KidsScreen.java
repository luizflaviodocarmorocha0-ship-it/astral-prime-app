package br.com.astralprime;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Prateleiras infantis do catálogo e canais ao vivo, com cartões reciclados. */
public class KidsScreen implements Screen {

    private static final int GOLD = 0xFFFFD23F;
    private static final Theme[] THEMES = {
            new Theme("Animais", "animal|bicho|dino|cachorr|gat[oa]s?\\b|leao|urso|zoo|pinguim|peppa|patrulha canina|madagascar|panda|coelh|macac|elefante|tubarao|baleia|passaro|fazenda"),
            new Theme("Aventura", "aventur|adventure|explor|viage|tesouro|pirata|jornada"),
            new Theme("Super-heróis", "heroi|hero|super|liga da justica|vingador|aranha|batman|spider|marvel|pj masks|miraculous|ben 10|power rangers|tartaruga"),
            new Theme("Princesas e fadas", "princes|fada|frozen|barbie|sereia|unicornio|cinderela|rapunzel|encant|sofia|magia"),
            new Theme("Carros e máquinas", "carro|cars\\b|caminh|trem|thomas|robo|robot|transform|maquin|veiculo|trator|blaze|hot wheels|aviao|planes"),
            new Theme("Música e dança", "music|musica|cancao|cancoes|danc|cantad|galinha pintadinha|sing\\b|karaok|mundo bita|bita\\b"),
            new Theme("Aprender brincando", "aprend|educa|escola|abc|alfabet|numeros|ciencia|learn|cocomelon|blippi|sesamo|baby einstein|descobr"),
            new Theme("Para dormir", "dormir|ninar|sono|noite|lullab|sleep|\\blua\\b|soninho"),
    };

    private static final class Theme {
        final String label;
        final Pattern pattern;

        Theme(String label, String pattern) {
            this.label = label;
            this.pattern = Pattern.compile(pattern);
        }
    }

    private final HomeActivity a;
    private final FrameLayout root;
    private final Rows rows;
    private final View loadingCard;
    private final ProgressBar progress;
    private final TextView status, retry;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean loaded, loading, destroyed;

    public KidsScreen(HomeActivity a) {
        this.a = a;
        Typeface fun = Typeface.create("casual", Typeface.BOLD);
        root = new FrameLayout(a);
        root.addView(new StarSky(a), new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        LinearLayout col = Ui.column(a);
        col.setPadding(a.sideInset() - Ui.dp(a, 4), a.menuInset(), 0, 0);
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(a, 4), 0, 0, 0);
        head.addView(Ui.text(a, "Astral", 26, Ui.TEXT, fun));
        TextView brand = Ui.text(a, "Kids", 26, GOLD, fun);
        head.addView(brand);
        Ui.margins(brand, Ui.dp(a, 6), 0, 0, 0);
        col.addView(head, Ui.lp(Ui.MATCH, Ui.dp(a, 48)));

        rows = new Rows(a);
        rows.setCompact(true);
        rows.setFitPosters(true);
        rows.setTheme(PlatformTheme.KIDS);
        rows.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 28));
        rows.setTopExit(a::focusMenu);
        rows.setListener(new Rows.Listener() {
            @Override public void onFocus(Item item) { }
            @Override public void onClick(Item item, List<Item> row, int index) { Nav.open(a, item, row, index); }
        });
        col.addView(rows, Ui.lp(Ui.MATCH, 0, 1f));
        root.addView(col, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        LinearLayout panel = Ui.column(a);
        loadingCard = panel;
        panel.setGravity(Gravity.CENTER);
        int inset = Ui.dp(a, 20);
        panel.setPadding(inset, inset, inset, inset);
        panel.setBackground(Ui.round(0xF0211550, Ui.dp(a, 18), 0xFF6D56B0, Ui.dp(a, 1)));
        progress = new ProgressBar(a);
        progress.setIndeterminateTintList(ColorStateList.valueOf(GOLD));
        panel.addView(progress, Ui.lp(Ui.dp(a, 32), Ui.dp(a, 32)));
        status = Ui.text(a, "", 17, Ui.TEXT, fun);
        status.setGravity(Gravity.CENTER);
        panel.addView(status, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(status, 0, Ui.dp(a, 10), 0, 0);
        retry = Ui.button(a, "Tentar novamente", false);
        retry.setOnClickListener(v -> load());
        panel.addView(retry, Ui.lp(Ui.WRAP, Ui.dp(a, 37)));
        Ui.margins(retry, 0, Ui.dp(a, 10), 0, 0);
        root.addView(panel, Ui.flp(Ui.dp(a, 300), Ui.WRAP, Gravity.CENTER));
        panel.setVisibility(View.GONE);
    }

    @Override public View view() { return root; }

    @Override public void onShow() { if (!loaded && !loading) load(); }

    // Prateleiras montadas no pré-carregamento do login (CatalogPreload), por conta.
    private static volatile List<Rows.Row> prepared;
    private static volatile String preparedFor;

    /** Monta canais infantis e prateleiras temáticas fora da tela; chamado no login. */
    static void prepare(android.content.Context context) throws Api.ApiException {
        String account = Api.user();
        List<Rows.Row> list = new ArrayList<>();
        List<Item> items = new ArrayList<>();
        for (Channels.Channel channel : Channels.load(context).bucket("infantil"))
            items.add(Channels.asItem(context, channel));
        if (!items.isEmpty()) list.add(new Rows.Row("Canais infantis ao vivo", items, true));
        list.addAll(buildShelves(Catalog.load("movie"), Catalog.load("series")));
        if (java.util.Objects.equals(account, Api.user())) { prepared = list; preparedFor = account; }
    }

    private void load() {
        if (loading || destroyed) return;
        List<Rows.Row> ready = prepared;
        if (ready != null && java.util.Objects.equals(preparedFor, Api.user()) && !ready.isEmpty()) {
            loaded = true;
            rows.setRows(new ArrayList<>(ready));
            loadingCard.setVisibility(View.GONE);
            return;
        }
        loading = true;
        showStatus("Carregando Astral Kids…", true, false);
        worker.execute(() -> {
            Catalog.Section movies = null, series = null;
            List<Rows.Row> channels = new ArrayList<>();
            Api.ApiException error = null;
            try {
                movies = Catalog.load("movie");
            } catch (Api.ApiException failure) {
                error = failure;
            }
            if (!accessError(error)) {
                try {
                    series = Catalog.load("series");
                } catch (Api.ApiException failure) {
                    if (error == null || accessError(failure)) error = failure;
                }
            }
            if (!accessError(error)) {
                try {
                    List<Item> items = new ArrayList<>();
                    for (Channels.Channel channel : Channels.load(a).bucket("infantil"))
                        items.add(Channels.asItem(a, channel));
                    if (!items.isEmpty()) channels.add(new Rows.Row("Canais infantis ao vivo", items, true));
                } catch (Api.ApiException failure) {
                    if (error == null || accessError(failure)) error = failure;
                }
            }
            List<Rows.Row> home = accessError(error) ? Collections.emptyList() : buildShelves(movies, series);
            if (!accessError(error)) {
                try {
                    prefetch(home.isEmpty() ? channels : home);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            Api.ApiException failure = error;
            a.runOnUiThread(() -> {
                if (destroyed || a.isFinishing()) return;
                loading = false;
                if (accessError(failure)) {
                    loadingCard.setVisibility(View.GONE);
                    a.handleApiError(failure, null);
                    return;
                }
                loaded = failure == null;
                channels.addAll(home);
                rows.setRows(channels);
                if (rows.rowCount() == 0) {
                    showStatus(loaded ? "Nenhum conteúdo infantil disponível." : "Não foi possível carregar o Kids.",
                            false, !loaded);
                } else loadingCard.setVisibility(View.GONE);
            });
        });
    }

    private static boolean accessError(Api.ApiException error) {
        return error != null && (error.code == 401 || error.code == 403);
    }

    private void prefetch(List<Rows.Row> shelves) throws InterruptedException {
        if (shelves.isEmpty()) return;
        Context app = a.getApplicationContext();
        Rows.Row first = shelves.get(0);
        int count = Math.min(first.items.size(), DevicePerformance.isEconomy(app) ? 3 : 5);
        CountDownLatch ready = new CountDownLatch(count);
        for (int i = count - 1; i >= 0; i--) {
            ImageLoader.prefetch(app, first.items.get(i).image, Rows.compactArtworkWidth(app, first.wide),
                    first.wide, ready::countDown);
        }
        ready.await(350, TimeUnit.MILLISECONDS);
    }

    private void showStatus(String message, boolean busy, boolean canRetry) {
        loadingCard.setVisibility(View.VISIBLE);
        status.setText(message);
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        retry.setVisibility(canRetry ? View.VISIBLE : View.GONE);
    }

    static List<Rows.Row> buildShelves(Catalog.Section movies, Catalog.Section series) {
        List<List<Item>> themes = new ArrayList<>(THEMES.length);
        for (Theme theme : THEMES) themes.add(new ArrayList<>());
        List<Item> otherMovies = collect(movies, themes);
        List<Item> otherSeries = collect(series, themes);
        List<Rows.Row> shelves = new ArrayList<>();
        for (int i = 0; i < THEMES.length; i++)
            if (!themes.get(i).isEmpty()) shelves.add(new Rows.Row(THEMES[i].label, themes.get(i), false));
        if (!otherMovies.isEmpty()) shelves.add(new Rows.Row("Mais filmes infantis", otherMovies, false));
        if (!otherSeries.isEmpty()) shelves.add(new Rows.Row("Mais desenhos", otherSeries, false));
        return shelves;
    }

    private static List<Item> collect(Catalog.Section section, List<List<Item>> themes) {
        if (section == null) return Collections.emptyList();
        List<Item> other = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Category category : section.categories) {
            if (category.adult || !Catalog.isKids(category.name)) continue;
            String topic = Ui.norm(category.name);
            for (Item item : section.items(category.id)) {
                String title = Ui.norm(item.name);
                if (!seen.add(title.isEmpty() ? item.key() : title)) continue;
                String description = title + " " + Ui.norm(item.genre) + " " + topic;
                boolean matched = false;
                for (int i = 0; i < THEMES.length; i++) if (THEMES[i].pattern.matcher(description).find()) {
                    themes.get(i).add(item);
                    matched = true;
                }
                if (!matched) other.add(item);
            }
        }
        return other;
    }

    @Override public void focusDefault() {
        if (retry.isShown()) retry.requestFocus();
        else rows.focusFirst();
    }

    @Override public boolean onBack() { return false; }

    @Override public void onResume() { }

    @Override public void onDestroy() {
        destroyed = true;
        worker.shutdownNow();
    }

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
