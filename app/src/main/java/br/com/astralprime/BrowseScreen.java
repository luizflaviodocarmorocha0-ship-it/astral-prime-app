package br.com.astralprime;

import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Início, Filmes e Séries: o destaque do título em foco em cima e as fileiras embaixo, uma por vez. Filmes e
 * Séries têm a faixa das plataformas; o Início junta o Top 10 de hoje, as coletâneas, o que é da conta e as
 * novidades de cada plataforma.
 */
final class BrowseScreen implements Screen {
    static final String HOME = "home";
    /** Fração da altura em que as fileiras começam; acima delas fica o destaque. */
    static final float SHELF_TOP = .6f;

    private final HomeActivity a;
    private final String mode; // home | movie | series
    private final boolean home;
    private final FrameLayout root;
    private final Hero hero;
    private final Rows rows;
    private final LinearLayout chips;
    private final HorizontalScrollView chipBar;
    private final ProgressBar progress;
    private final TextView status;

    private final ExecutorService loader = Executors.newFixedThreadPool(2);
    private final ExecutorService genres = Executors.newSingleThreadExecutor();
    private boolean loading, wantFocus, browsed;
    /** Muda a cada página aberta: o que ainda estava sendo montado para a anterior é descartado. */
    private volatile int task;

    BrowseScreen(HomeActivity a, String mode) {
        this.a = a;
        this.mode = mode;
        home = HOME.equals(mode);
        int inset = a.sideInset();
        root = new FrameLayout(a);
        rows = new Rows(a);
        hero = new Hero(a, rows);
        root.addView(hero, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));

        LinearLayout below = Ui.column(a);
        below.addView(new View(a), Ui.lp(Ui.MATCH, 0, SHELF_TOP));
        below.addView(rows, Ui.lp(Ui.MATCH, 0, 1 - SHELF_TOP));
        rows.setPadding(inset - Ui.dp(a, 4), 0, 0, 0);
        rows.setPaged();
        root.addView(below, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));

        chips = Ui.row(a);
        chipBar = new HorizontalScrollView(a);
        chipBar.setHorizontalScrollBarEnabled(false);
        chipBar.setFocusable(false);
        chipBar.setClipToPadding(false);
        chipBar.setPadding(Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 24), Ui.dp(a, 6));
        chipBar.addView(chips);
        chipBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams bar = Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.TOP);
        bar.leftMargin = inset - Ui.dp(a, 6);
        bar.topMargin = Ui.dp(a, 70);
        root.addView(chipBar, bar);

        progress = new ProgressBar(a);
        progress.setVisibility(View.GONE);
        root.addView(progress, Ui.flp(Ui.dp(a, 40), Ui.dp(a, 40), Gravity.CENTER));
        status = Ui.text(a, "", 16, Ui.MUTED, Ui.MEDIUM);
        status.setGravity(Gravity.CENTER);
        status.setVisibility(View.GONE);
        root.addView(status, Ui.flp(Ui.dp(a, 520), Ui.WRAP, Gravity.CENTER));

        hero.setUpExit(() -> focusActiveChip() || a.focusMenu());
        rows.setTopExit(() -> hero.focusActions() || focusActiveChip() || a.focusMenu());
        rows.setListener(new Rows.Listener() {
            @Override public void onFocus(Item it) { browsed = true; feature(it); }
            @Override public void onClick(Item it, List<Item> row) { Nav.open(a, it, row); }
        });
    }

    @Override public View view() { return root; }

    @Override public void onShow() {
        if (home) buildHome();
        else if (section == null) load();
        else if (adult != Store.adultUnlocked()) open(platform); // a senha foi digitada, ou voltou a valer
    }

    /** Voltou do player ou da ficha. */
    @Override public void onResume() {
        hero.refresh();
        onShow();
    }

    private void feature(Item it) {
        Catalog.Section from = home ? Catalog.peek(it.type) : section;
        Integer rank = today.get(it.key());
        hero.show(it, from == null ? null : from.category(it), it.rank > 0 ? it.rank : rank == null ? 0 : rank);
    }

    private void say(String text) {
        status.setText(text);
        status.setVisibility(text == null ? View.GONE : View.VISIBLE);
    }

    private void failed(Api.ApiException error) {
        progress.setVisibility(View.GONE);
        a.handleApiError(error, status);
    }

    // ---------- Filmes e Séries ----------

    private Catalog.Section section;
    private Platform platform; // página aberta; null = Todos
    private boolean adult;     // a página aberta mostra o conteúdo adulto
    private final Map<String, List<Shelf>> pages = new HashMap<>();
    private final Set<String> enriched = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private void load() {
        if (loading) return;
        loading = true;
        progress.setVisibility(View.VISIBLE);
        say(null);
        loader.execute(() -> {
            try {
                Catalog.Section ready = Catalog.load(mode);
                List<Platform> platforms = Catalog.platformsIn(ready);
                a.runOnUiThread(() -> {
                    loading = false;
                    if (a.isFinishing()) return;
                    section = ready;
                    buildChips(platforms);
                    open(null);
                });
            } catch (Api.ApiException error) {
                a.runOnUiThread(() -> { loading = false; if (!a.isFinishing()) failed(error); });
            }
        });
    }

    private void buildChips(List<Platform> platforms) {
        chips.removeAllViews();
        addChip(null);
        for (Platform p : platforms) addChip(p);
        // Origem sem categorias de plataforma: uma faixa só com "Todos" não ajuda em nada.
        chipBar.setVisibility(platforms.isEmpty() ? View.GONE : View.VISIBLE);
        hero.setChips(!platforms.isEmpty());
    }

    private void addChip(Platform p) {
        View chip = p != null && p.logo() != null ? Ui.logoChip(a, p.logo(), p.label) : Ui.chip(a, p == null ? "Todos" : p.label);
        chip.setTag(p);
        chip.setOnClickListener(v -> open(p));
        chip.setOnKeyListener((v, key, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (key == KeyEvent.KEYCODE_DPAD_UP) return a.focusMenu();
            if (key != KeyEvent.KEYCODE_DPAD_DOWN || rows.isEmpty()) return false;
            if (!hero.focusActions()) rows.focusCurrent();
            return true;
        });
        chips.addView(chip);
    }

    private boolean focusActiveChip() {
        if (chipBar.getVisibility() != View.VISIBLE) return false;
        for (int i = 0; i < chips.getChildCount(); i++) if (chips.getChildAt(i).isActivated()) return chips.getChildAt(i).requestFocus();
        return false;
    }

    /** Abre a página de uma plataforma, ou a de todas (null), no visual dela. */
    private void open(Platform p) {
        platform = p;
        adult = Store.adultUnlocked();
        for (int i = 0; i < chips.getChildCount(); i++) chips.getChildAt(i).setActivated(chips.getChildAt(i).getTag() == p);
        rows.setTheme(PlatformTheme.of(p));
        hero.setPlatform(p, section.series());
        say(null);
        int mine = ++task;
        boolean unlocked = adult;
        String page = (p == null ? "" : p.label) + unlocked;
        List<Shelf> ready = pages.get(page);
        if (ready != null) { bind(ready); enrichLater(p, unlocked, page, mine); return; }
        progress.setVisibility(View.VISIBLE);
        rows.show(Collections.emptyList());
        loader.execute(() -> {
            if (mine != task) return;
            List<Shelf> built = Shelves.page(section, p, unlocked);
            a.runOnUiThread(() -> {
                if (a.isFinishing()) return;
                pages.put(page, built);
                if (mine != task) return;
                bind(built);
                enrichLater(p, unlocked, page, mine);
            });
        });
    }

    private void bind(List<Shelf> page) {
        progress.setVisibility(View.GONE);
        rows.show(page);
        Item first = rows.first();
        hero.setVisibility(first == null ? View.INVISIBLE : View.VISIBLE);
        if (first == null) say("Nenhum título disponível nesta seleção.");
        else feature(first);
        takePendingFocus();
    }

    /** Parte dos títulos vem sem gênero: a ficha de alguns é consultada com calma e a página é refeita uma vez. */
    private void enrichLater(Platform p, boolean unlocked, String page, int mine) {
        String scope = p == null ? "" : p.label;
        if (genres.isShutdown() || enriched.contains(scope)) return;
        genres.execute(() -> {
            try {
                Thread.sleep(3000);
                if (mine != task || !enrich(p, scope, mine)) return;
            } catch (InterruptedException closed) { return; }
            List<Shelf> built = Shelves.page(section, p, unlocked);
            a.runOnUiThread(() -> {
                if (a.isFinishing()) return;
                pages.put(page, built);
                if (mine == task) rows.update(built);
            });
        });
    }

    /** true quando algum gênero novo apareceu. */
    private boolean enrich(Platform p, String scope, int mine) throws InterruptedException {
        List<Item> missing = new ArrayList<>();
        for (Item it : Catalog.titles(section, p))
            if (Catalog.genres(section, it) == 0 && !section.detailGenres.containsKey(it.key()) && it.id.matches("[0-9]{1,12}")) missing.add(it);
        int count = Math.min(24, missing.size()), failures = 0;
        boolean found = false;
        for (int i = 0; i < count; i++) {
            if (mine != task) return found;
            Item it = missing.get(i * missing.size() / count); // amostra espalhada pela lista toda
            try {
                JSONObject data = Api.info(it.type, it.id);
                int mask = Genres.mask(TitleInfo.pick(data.optJSONObject("info"), "genre", "genres"))
                        | Genres.mask(TitleInfo.pick(data.optJSONObject("movie_data"), "genre", "genres"));
                section.detailGenres.put(it.key(), mask);
                found |= mask != 0;
                failures = 0;
            } catch (Api.ApiException error) {
                if (error.code == 401 || error.code == 403 || error.code == 429 || ++failures == 3) return found;
            }
            Thread.sleep(400);
        }
        enriched.add(scope);
        return found;
    }

    // ---------- Início ----------

    private final Map<String, Integer> today = new HashMap<>(); // posição no Top 10, para o selo do destaque
    private Part movies, series;
    private Channels.Lineup lineup;

    /** O que um catálogo entrega ao Início; vale enquanto o catálogo for o mesmo. */
    private static final class Part {
        final Catalog.Section section;
        final Shelf top, collections;
        final List<Shelf> news, platforms;

        Part(Catalog.Section s) {
            section = s;
            top = new Shelf(s.series() ? "Top 10 séries hoje" : "Top 10 filmes hoje", Catalog.today(s)).ranked();
            collections = new Shelf("Coletâneas de filmes", s.series() ? Collections.emptyList() : Franchises.cards(s));
            news = Shelves.news(s);
            platforms = Shelves.platforms(s);
        }
    }

    /** Cada parte aparece assim que fica pronta. */
    private void buildHome() {
        publish();
        if (loading) return;
        loading = true;
        if (rows.isEmpty()) progress.setVisibility(View.VISIBLE);
        say(null);
        int mine = ++task;
        int[] waiting = {3};
        Api.ApiException[] failure = {null};
        for (String type : new String[]{"movie", "series", "live"}) {
            Part known = "movie".equals(type) ? movies : series;
            loader.execute(() -> {
                Part part = null;
                Channels.Lineup channels = null;
                Api.ApiException problem = null;
                try {
                    if ("live".equals(type)) channels = Store.favorites(a, true).isEmpty() ? null : Channels.load(a);
                    else {
                        Catalog.Section s = Catalog.load(type);
                        part = known != null && known.section == s ? known : new Part(s);
                    }
                } catch (Api.ApiException error) { problem = error; }
                arrived(mine, type, part, channels, problem, waiting, failure);
            });
        }
    }

    private void arrived(int mine, String type, Part part, Channels.Lineup channels, Api.ApiException problem, int[] waiting, Api.ApiException[] failure) {
        a.runOnUiThread(() -> {
            if (mine != task || a.isFinishing()) return;
            if (part != null && "movie".equals(type)) movies = part;
            if (part != null && "series".equals(type)) series = part;
            if (channels != null) lineup = channels;
            if (problem != null) failure[0] = problem;
            boolean last = --waiting[0] == 0, expired = problem != null && problem.code == 401 && root.isShown();
            if (expired) { task++; loading = false; failed(problem); return; }
            if (part != null || channels != null) publish();
            if (!last) return;
            loading = false;
            progress.setVisibility(View.GONE);
            if (rows.isEmpty() && failure[0] != null) failed(failure[0]);
        });
    }

    /** O que é da conta é lido na hora de mostrar: a sincronização pode chegar enquanto o catálogo carrega. */
    private void publish() {
        List<Shelf> list = new ArrayList<>();
        Part[] parts = {movies, series};
        today.clear();
        for (Part part : parts) if (part != null) {
            list.add(part.top);
            for (int i = 0; i < part.top.items.size(); i++) today.put(part.top.items.get(i).key(), i + 1);
        }
        if (movies != null) list.add(movies.collections);
        list.add(new Shelf("Continuar assistindo", Store.resumable(a)));
        list.add(new Shelf("Minha lista", Store.favorites(a, false)));
        if (lineup != null) list.add(new Shelf("Seus canais", Channels.asItems(a, lineup.favorites(a, false))).wide());
        for (Part part : parts) if (part != null) list.addAll(part.news);
        for (Part part : parts) if (part != null) list.addAll(part.platforms);
        rows.update(list);
        Item first = rows.first();
        if (first == null) return;
        progress.setVisibility(View.GONE);
        // O destaque só acompanha a primeira fileira enquanto a pessoa ainda não escolheu um título.
        if (!browsed) feature(first);
        takePendingFocus();
    }

    // ---------- Foco ----------

    @Override public void focusDefault() {
        if (rows.isEmpty()) wantFocus = true; // o catálogo ainda está carregando: o foco entra com o destaque
        else if (!hero.focusActions()) rows.focusFirst();
    }

    /** Em Filmes e Séries, o "para baixo" do menu passa primeiro pelas plataformas. */
    @Override public void enter() { if (!focusActiveChip()) focusDefault(); }

    private void takePendingFocus() {
        if (!wantFocus || rows.isEmpty()) return;
        wantFocus = false;
        root.post(() -> { if (root.isShown() && a.menuOrNothingFocused()) focusDefault(); });
    }

    @Override public boolean onBack() {
        View focused = a.getCurrentFocus();
        if (focused == null || !HomeActivity.isInside(focused, rows)) return false;
        return home ? hero.focusActions() : focusActiveChip();
    }

    @Override public void onDestroy() {
        task++;
        loader.shutdownNow();
        genres.shutdownNow();
        hero.release();
    }
}
