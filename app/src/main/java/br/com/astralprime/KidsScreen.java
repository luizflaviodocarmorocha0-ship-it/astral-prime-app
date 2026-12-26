package br.com.astralprime;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Astral Kids: canais infantis ao vivo e fileiras por tema, num céu próprio. */
final class KidsScreen implements Screen {

    private static final int GOLD = 0xFFFFD23F;

    private final HomeActivity a;
    private final FrameLayout root;
    private final Rows rows;
    private final LinearLayout card;
    private final ProgressBar progress;
    private final TextView status, retry;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean loading, loaded, wantFocus;

    /** A letra divertida dos títulos das fileiras do Kids. */
    private TextView fun(String text, float size, int color) {
        TextView t = Ui.text(a, text, size, color, Ui.BOLD);
        t.setTypeface(PlatformTheme.KIDS.titleFace);
        return t;
    }

    KidsScreen(HomeActivity a) {
        this.a = a;
        root = new FrameLayout(a);
        root.addView(new StarSky(a), new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        LinearLayout page = Ui.column(a);
        page.setPadding(a.sideInset() - Ui.dp(a, 4), a.menuInset(), 0, 0);
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(a, 4), 0, 0, 0);
        head.addView(fun("Astral", 26, Ui.TEXT));
        TextView brand = fun("Kids", 26, GOLD);
        head.addView(brand);
        Ui.margins(brand, Ui.dp(a, 6), 0, 0, 0);
        page.addView(head, Ui.lp(Ui.MATCH, Ui.dp(a, 48)));

        rows = new Rows(a);
        rows.setTheme(PlatformTheme.KIDS);
        rows.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 28));
        rows.setTopExit(a::focusMenu);
        rows.setListener(new Rows.Listener() {
            @Override public void onFocus(Item it) { }
            @Override public void onClick(Item it, List<Item> row) { Nav.open(a, it, row); }
        });
        page.addView(rows, Ui.lp(Ui.MATCH, 0, 1));
        root.addView(page, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        card = Ui.column(a);
        card.setGravity(Gravity.CENTER);
        int inset = Ui.dp(a, 20);
        card.setPadding(inset, inset, inset, inset);
        card.setBackground(Ui.round(0xF0211550, Ui.dp(a, 18), 0xFF6D56B0, Ui.dp(a, 1)));
        progress = new ProgressBar(a);
        progress.setIndeterminateTintList(ColorStateList.valueOf(GOLD));
        card.addView(progress, Ui.lp(Ui.dp(a, 32), Ui.dp(a, 32)));
        status = fun("", 17, Ui.TEXT);
        status.setGravity(Gravity.CENTER);
        card.addView(status, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(status, 0, Ui.dp(a, 10), 0, 0);
        retry = Ui.button(a, "Tentar novamente", false);
        retry.setOnClickListener(v -> { wantFocus = true; load(); });
        card.addView(retry, Ui.lp(Ui.WRAP, Ui.tap(a, 40)));
        Ui.margins(retry, 0, Ui.dp(a, 10), 0, 0);
        root.addView(card, Ui.flp(Ui.dp(a, 300), Ui.WRAP, Gravity.CENTER));
        card.setVisibility(View.GONE);
    }

    // ---------- Conteúdo ----------

    /** Fileiras já montadas (na tela de carregamento ou aqui): valem enquanto os catálogos forem os mesmos. */
    private static final class Ready {
        final Catalog.Section movies, series;
        final List<Shelf> shelves;
        Ready(Catalog.Section movies, Catalog.Section series) {
            this.movies = movies;
            this.series = series;
            shelves = Shelves.kids(movies, series);
        }
    }

    private static volatile Ready ready;

    static List<Shelf> shelves(Catalog.Section movies, Catalog.Section series) {
        Ready known = ready;
        if (known == null || known.movies != movies || known.series != series) ready = known = new Ready(movies, series);
        return known.shelves;
    }

    private void load() {
        if (loading) return;
        loading = true;
        // Com tudo pronto desde o carregamento, o aviso nem chega a piscar.
        root.postDelayed(() -> { if (loading) say("Carregando Astral Kids…", true, false); }, 250);
        worker.execute(() -> {
            List<Shelf> list = new ArrayList<>();
            Catalog.Section movies = null, series = null;
            Api.ApiException problem = null;
            try {
                list.add(new Shelf("Canais infantis ao vivo", Channels.asItems(a, Channels.load(a).bucket("infantil"))).wide());
            } catch (Api.ApiException error) { problem = error; }
            try { movies = Catalog.load("movie"); } catch (Api.ApiException error) { problem = error; }
            try { series = Catalog.load("series"); } catch (Api.ApiException error) { problem = error; }
            list.addAll(shelves(movies, series));
            Api.ApiException failure = problem;
            a.runOnUiThread(() -> { if (!worker.isShutdown() && !a.isFinishing()) show(list, failure); });
        });
    }

    private void show(List<Shelf> list, Api.ApiException failure) {
        loading = false;
        loaded = failure == null;
        rows.show(list);
        card.setVisibility(View.GONE);
        if (failure != null && (failure.code == 401 || failure.code == 403)) { a.handleApiError(failure, null); return; }
        if (rows.isEmpty()) say(loaded ? "Nenhum conteúdo infantil disponível." : "Não foi possível carregar o Kids.", false, !loaded);
        if (!wantFocus) return;
        wantFocus = false;
        root.post(() -> { if (root.isShown() && a.menuOrNothingFocused()) focusDefault(); });
    }

    private void say(String message, boolean busy, boolean canRetry) {
        card.setVisibility(View.VISIBLE);
        status.setText(message);
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        retry.setVisibility(canRetry ? View.VISIBLE : View.GONE);
    }

    // ---------- Tela ----------

    @Override public View view() { return root; }
    @Override public void onShow() { if (!loaded) load(); }
    @Override public void onResume() { }
    @Override public boolean onBack() { return false; }
    @Override public void onDestroy() { worker.shutdownNow(); }

    @Override public void focusDefault() {
        if (loading) wantFocus = true;
        else if (retry.isShown()) retry.requestFocus();
        else rows.focusFirst();
    }

    /** Céu roxo com estrelas, bolinhas coloridas e lua, desenhado sem imagens. */
    private static final class StarSky extends View {
        private static final int STARS = 90;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] stars = new float[STARS * 3]; // posição (0 a 1) e raio em dp

        StarSky(Context c) {
            super(c);
            setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF4A22A8, 0xFF2B1373, 0xFF170A45}));
            Random random = new Random(7);
            for (int i = 0; i < stars.length; i += 3) {
                stars[i] = random.nextFloat();
                stars[i + 1] = random.nextFloat();
                stars[i + 2] = .6f + random.nextFloat() * 1.8f;
            }
        }

        private void circle(Canvas canvas, float x, float y, float radius, int color) {
            paint.setColor(color);
            canvas.drawCircle(x, y, radius, paint);
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            float d = getResources().getDisplayMetrics().density;
            circle(canvas, w * .92f, h * .12f, 160 * d, 0x14FFFFFF);
            circle(canvas, w * .08f, h * .95f, 200 * d, 0x10FF6B9A);
            circle(canvas, w * .6f, h * 1.05f, 140 * d, 0x1235C9B5);
            for (int i = 0; i < stars.length; i += 3)
                circle(canvas, stars[i] * w, stars[i + 1] * h, stars[i + 2] * d, i % 27 == 0 ? 0xCCFFD23F : 0x99FFFFFF);
            circle(canvas, w - 70 * d, 54 * d, 22 * d, 0xFFFFE9A8);
            circle(canvas, w - 60 * d, 47 * d, 20 * d, 0xFF34188A); // a sombra que faz a lua minguante
        }
    }
}
