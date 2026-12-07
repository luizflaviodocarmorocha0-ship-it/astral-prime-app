package br.com.astralprime;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Início, Filmes e Séries: chips de plataforma no topo, destaque do título em foco e prateleiras
 * por categoria da origem.
 */
public class BrowseScreen implements Screen {

    public static final String HOME = "home";
    /** Fração da altura em que as prateleiras do Início começam (o resto de cima é a capa). */
    static final float HOME_SHELF_TOP = 0.53f;

    private final HomeActivity a;
    private final String mode; // home | movie | series
    private final LinearLayout root;
    private final LinearLayout chips;
    private final HorizontalScrollView chipScroll;
    private final Hero hero;
    /** Destaque das salas (Filmes e Séries); null no Início. */
    private final SalaHeader header;
    /** Destaque recolhido enquanto se navega da 2ª prateleira para baixo (2 categorias por tela). */
    private boolean headerCollapsed;
    private int headerHeight;
    private static final float ROWS_TOP = 6;
    private Item headerItem;
    private final Rows rows;
    private final ProgressBar progress;
    private final TextView status;
    private Catalog.Section section;
    private final Map<String, String> categoryOfItem = new java.util.concurrent.ConcurrentHashMap<>();
    private Catalog.Platform platform;
    private boolean loaded, loading, homeLoading;
    private volatile int token;
    private final List<List<Rows.Row>> homeSections = new ArrayList<>(java.util.Arrays.asList(
            java.util.Collections.emptyList(), java.util.Collections.emptyList()));
    private final java.util.concurrent.ExecutorService homeLoader = java.util.concurrent.Executors.newFixedThreadPool(2);
    private final java.util.concurrent.ExecutorService shelves=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService genreWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Map<String,List<Rows.Row>> platformRows=new java.util.concurrent.ConcurrentHashMap<>();
    /** "Nº 3 HOJE" dos títulos do Top 10, mostrado na capa do Início. */
    private final Map<String, String> rankBadge = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<String> enrichedPlatforms = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    public BrowseScreen(HomeActivity a, String mode) {
        this.a = a;
        this.mode = mode;
        root = Ui.column(a);
        int pad = Ui.dp(a, 28);
        if (HOME.equals(mode)) root.setPadding(0, 0, 0, 0);
        else root.setPadding(pad, Ui.dp(a, 22), 0, 0);

        chips = Ui.row(a);
        chipScroll = new HorizontalScrollView(a);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setClipToPadding(false);
        chipScroll.addView(chips);
        root.addView(chipScroll, Ui.lp(Ui.MATCH, Ui.WRAP));
        if (HOME.equals(mode)) chipScroll.setVisibility(View.GONE);
        FrameLayout heroBox = new FrameLayout(a);
        rows = new Rows(a);
        hero = HOME.equals(mode) ? new Hero(a, rows) : null;
        if (hero != null) {
            hero.setFullBleed(a.railInset() + Ui.dp(a, 22));
            heroBox.addView(hero, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
        }
        progress = new ProgressBar(a);
        heroBox.addView(progress, Ui.flp(Ui.dp(a, 40), Ui.dp(a, 40), Gravity.CENTER));
        status = Ui.text(a, "", 16, Ui.MUTED, Ui.MEDIUM);
        status.setVisibility(View.GONE);
        heroBox.addView(status, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        LinearLayout.LayoutParams hp = hero == null ? Ui.lp(Ui.MATCH, Ui.MATCH) : Ui.lp(Ui.MATCH, 0, 0.46f);
        hp.topMargin = Ui.dp(a, 6);
        rows.setCompact(true);
        rows.setFitPosters(hero != null);
        rows.setPadding(0, Ui.dp(a, 9), 0, Ui.dp(a, 12));
        if (hero == null) {
            // Sala: o destaque (selo, título, botões e capa) fica POR CIMA da metade de cima das
            // prateleiras. As prateleiras têm sempre a mesma altura (pôsteres calculados para caber
            // 2 categorias inteiras); recolher o destaque só muda o recuo do topo, sem recriar nada.
            header = new SalaHeader(a, "series".equals(mode));
            header.setVisibility(View.INVISIBLE);
            header.setExits(new SalaHeader.Exits() {
                @Override public void down() { rows.focusFirst(); }
                @Override public boolean up() { return focusActiveChip(); }
            });
            FrameLayout content = new FrameLayout(a);
            content.addView(rows, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
            content.addView(heroBox, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
            content.addView(header, Ui.flp(Ui.MATCH, 0, Gravity.TOP));
            root.addView(content, Ui.lp(Ui.MATCH, 0, 1f));
            rows.setFitRows(2, Ui.dp(a, ROWS_TOP));
            content.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                int height = b - t;
                if (height <= 0 || height == ob - ot) return;
                headerHeight = Math.round(height * 0.5f);
                android.view.ViewGroup.LayoutParams hp2 = header.getLayoutParams();
                hp2.height = headerHeight;
                header.setLayoutParams(hp2);
                applyRowsTop();
            });
            rows.setRowFocus(row -> setHeaderCollapsed(row >= 1));
        } else {
            header = null;
            // Capa ocupa a tela; Top 10 e coletâneas ficam na metade de baixo, sobre o degradê.
            FrameLayout stage = new FrameLayout(a);
            stage.addView(heroBox, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
            LinearLayout overlay = Ui.column(a);
            overlay.addView(new View(a), Ui.lp(Ui.MATCH, 0, HOME_SHELF_TOP));
            overlay.addView(rows, Ui.lp(Ui.MATCH, 0, 1f - HOME_SHELF_TOP));
            rows.setPadding(a.railInset() + Ui.dp(a, 22), Ui.dp(a, 4), 0, Ui.dp(a, 12));
            stage.addView(overlay, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
            root.addView(stage, Ui.lp(Ui.MATCH, 0, 1f));
        }
        rows.setListener(new Rows.Listener() {
            @Override public void onFocus(Item it) {
                if (header != null) {
                    headerItem = it;
                    if (!headerCollapsed) header.show(it); // recolhido: nada de imagem ou /api/info à toa
                }
                if (hero == null) return;
                hero.show(it, categoryName(it));
                hero.setBadge(rankBadge.get(it.key()));
            }
            @Override public void onClick(Item it, List<Item> row, int index) { Nav.open(a, it, row, index); }
        });
    }

    private String categoryName(Item it) {
        if (section != null && it.categoryId != null && section.type.equals(it.type)) return section.categoryName.get(it.categoryId);
        return categoryOfItem.get(it.key());
    }

    @Override public View view() { return root; }

    @Override
    public void onShow() {
        if (HOME.equals(mode)) { buildHome(); return; }
        if (!loaded && !loading) load();
    }

    private void load() {
        loading = true;
        progress.setVisibility(View.VISIBLE);
        status.setVisibility(View.GONE);
        final int t = ++token;
        new Thread(() -> {
            try {
                Catalog.Section s = Catalog.load(mode);
                Catalog.markPlatforms(s);
                a.runOnUiThread(() -> {
                    if (t != token || a.isFinishing()) return;
                    loading = false; loaded = true;
                    section = s;
                    progress.setVisibility(View.GONE);
                    buildChips();
                    showPlatform(null);
                });
            } catch (Api.ApiException e) {
                a.runOnUiThread(() -> {
                    loading = false;
                    progress.setVisibility(View.GONE);
                    a.handleApiError(e, status);
                });
            }
        }).start();
    }

    private void buildChips() {
        chips.removeAllViews();
        addChip("Todos", null);
        for (Catalog.Platform p : Catalog.platformsIn(section)) addChip(p.label, p);
    }

    private void addChip(String label, Catalog.Platform p) {
        String logo = p == null ? null : Logos.platform(p.label);
        View c = logo != null ? Ui.logoChip(a, logo, label, true) : Ui.chip(a, label);
        c.setOnClickListener(v -> showPlatform(p));
        c.setTag(p);
        c.setOnKeyListener((v, key, event) -> {
            if (event.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
            if (key != android.view.KeyEvent.KEYCODE_DPAD_DOWN || rows.rowCount() == 0) return false;
            if (header != null && header.focusPlay()) return true;
            rows.focusFirst();
            return true;
        });
        chips.addView(c);
    }

    private void showPlatform(Catalog.Platform p) {
        platform = p;
        rows.setPlatformBadges(false); // salas já mostram a plataforma; Todos não cita a origem
        for (int i = 0; i < chips.getChildCount(); i++) chips.getChildAt(i).setActivated(chips.getChildAt(i).getTag() == p);
        applyTheme(PlatformTheme.of(p == null ? null : p.label));
        if (header != null) {
            Sala sala = Sala.of(p == null ? null : p.label, "series".equals(mode));
            header.setSala(sala);
            root.setBackground(sala.background());
        }
        status.setVisibility(View.GONE);
        if (p != null) { showImmersiveAsync(p); return; }
        final int task = ++token;
        final boolean unlocked = Store.adultUnlocked();
        progress.setVisibility(View.VISIBLE);
        rows.setRows(java.util.Collections.emptyList());
        shelves.execute(() -> {
            if (task != token) return;
            List<Rows.Row> result = buildAll(unlocked);
            a.runOnUiThread(() -> { if (task == token && !a.isFinishing()) bindImmersive(result); });
            if (task == token && !genreWorker.isShutdown())
                genreWorker.execute(() -> enrichGenres(null, task, result));
        });
    }

    private List<Rows.Row> buildAll(boolean unlocked) {
        List<Rows.Row> list = new ArrayList<>();
        Sala sala = Sala.of(null, "series".equals(mode));
        List<Item> today = todayTop();
        if (today.size() >= 2) list.add(new Rows.Row(sala.rowTitle, today, false).ranked().note(sala.rowNote));
        list.addAll(genreRows(Catalog.itemsOf(section, null), null, unlocked));
        for (Category category : section.categories) {
            if (!Catalog.isSecondaryCategory(category.name)
                    && !(Catalog.isSubtitled(category.name) && Catalog.platformOf(category.name) == null)) continue;
            list.add(new Rows.Row(Hero.clean(category.name), section.items(category.id), false).subtitled());
        }
        java.util.Collections.sort(list, (left, right) ->
                Boolean.compare(Catalog.isSubtitled(left.title), Catalog.isSubtitled(right.title)));
        return list;
    }

    /**
     * Top 10 da aba Todos: o melhor de cada plataforma, em rodízio (um de cada), completado pelo
     * ranking geral. Sem selo de plataforma — a aba Todos não cita a origem.
     */
    private List<Item> todayTop() {
        List<List<Item>> perPlatform = new ArrayList<>();
        for (Catalog.Platform p : Catalog.platformsIn(section)) perPlatform.add(Catalog.top(section, p, 10));
        perPlatform.add(Catalog.top(section, 20));
        List<Item> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int round = 0; round < 20 && out.size() < 10; round++) {
            boolean any = false;
            for (List<Item> list : perPlatform) {
                if (round >= list.size() || out.size() >= 10) continue;
                any = true;
                Item it = list.get(round);
                if (!seen.add(SalaHeader.cleanTitle(it.name))) continue;
                Item copy = it.copy();
                copy.rank = out.size() + 1;
                out.add(copy);
            }
            if (!any) break;
        }
        return out;
    }

    private void setHeaderCollapsed(boolean collapse) {
        if (header == null || collapse == headerCollapsed) return;
        headerCollapsed = collapse;
        if (collapse) {
            header.stopPreview();
            header.setVisibility(View.GONE);
        } else {
            header.setVisibility(header.hasItem() || headerItem != null ? View.VISIBLE : View.INVISIBLE);
            if (headerItem != null) header.show(headerItem);
        }
        applyRowsTop();
    }

    /** Recuo do topo das prateleiras: abaixo do destaque, ou quase no topo quando recolhido. */
    private void applyRowsTop() {
        if (header == null) return;
        int top = headerCollapsed || headerHeight == 0 ? Ui.dp(a, ROWS_TOP) : headerHeight + Ui.dp(a, 2);
        if (rows.getPaddingTop() == top) return;
        rows.setPadding(0, top, 0, Ui.dp(a, 10));
        rows.alignFocusedRow();
    }

    private boolean focusActiveChip() {
        if (chipScroll.getVisibility() != View.VISIBLE) return false;
        for (int i = 0; i < chips.getChildCount(); i++)
            if (chips.getChildAt(i).isActivated()) return chips.getChildAt(i).requestFocus();
        return chips.getChildCount() > 0 && chips.getChildAt(0).requestFocus();
    }

    /** Fundo, destaque e cartões no visual da plataforma (ou o padrão Astral Prime). */
    private void applyTheme(PlatformTheme t) {
        root.setBackground(t.isDefault() ? null
                : Ui.fade(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, t.bgTop, t.bgBottom, t.bgBottom));
        rows.setTheme(t);
    }

    /**
     * Modo imersivo da plataforma: Top 10 e novidades dela, as categorias da própria origem
     * (sem repetir o nome da plataforma) e prateleiras por gênero (Séries de drama, Novelas...).
     */
    private void showImmersiveAsync(Catalog.Platform p) {
        final int task=++token;
        List<Rows.Row> saved=platformRows.get(p.label);
        if(saved!=null){
            bindImmersive(saved);
            genreWorker.execute(() -> enrichGenres(p, task, saved));
            return;
        }
        progress.setVisibility(View.VISIBLE);
        rows.setRows(java.util.Collections.emptyList());
        shelves.execute(() -> {
            if(task!=token) return;
            List<Rows.Row> result=buildImmersive(p);
            platformRows.put(p.label,result);
            a.runOnUiThread(() -> { if(task==token && !a.isFinishing()) bindImmersive(result); });
            if (task == token && !genreWorker.isShutdown())
                genreWorker.execute(() -> enrichGenres(p, task, result));
        });
    }

    private void bindImmersive(List<Rows.Row> list) {
        progress.setVisibility(View.GONE);
        rows.setRows(list);
        status.setVisibility(rows.rowCount() == 0 ? View.VISIBLE : View.GONE);
        if (rows.rowCount() == 0) status.setText("Nenhum título disponível nesta seleção.");
        if (header != null) {
            headerCollapsed = false;
            applyRowsTop();
            Item first = null;
            for (Rows.Row row : list) if (!row.items.isEmpty()) { first = row.items.get(0); break; }
            header.show(first);
            header.setVisibility(header.hasItem() && rows.rowCount() > 0 ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private static List<Item> preview(List<Item> items) {
        return items.size()<=40?items:new ArrayList<>(items.subList(0,40));
    }

    private List<Rows.Row> buildImmersive(Catalog.Platform p) {
        PlatformTheme t = PlatformTheme.of(p.label);
        boolean series = "series".equals(mode);
        List<Item> all = Catalog.itemsOf(section, p);
        List<Rows.Row> list = new ArrayList<>();
        // Primeira prateleira da sala (referências): Top 10 na Netflix, Estreias Telecine, Destaques Max...
        Sala sala = Sala.of(p.label, series);
        List<Item> lead = sala.fresh ? Catalog.recent(all, 10) : Catalog.top(section, p, 10);
        if (lead.size() < 2) lead = Catalog.top(section, p, 10);
        if (lead.size() >= 2) {
            Rows.Row first = new Rows.Row(sala.rowTitle, lead, false).note(sala.rowNote);
            list.add(sala.ranked ? first.ranked() : first);
        }
        List<Item> fresh = Catalog.recent(all, 30);
        if (!sala.fresh && !fresh.isEmpty()) list.add(new Rows.Row(t.newLabel, fresh, false));
        list.addAll(genreRows(all, p, Store.adultUnlocked()));
        List<Item> sparse = new ArrayList<>();
        for (Category c : section.categories) {
            if (!p.matches(c.name)) continue;
            String name = stripPlatform(Hero.clean(c.name));
            if ("Destaques".equals(name)) name = series ? "Séries em destaque" : "Filmes em destaque";
            List<Item> items = section.items(c.id);
            if (Catalog.isSubtitled(c.name) || Catalog.isSecondaryCategory(c.name))
                list.add(new Rows.Row(name, preview(items), false).subtitled());
            else if (items.size() == 1) sparse.addAll(items);
            else list.add(new Rows.Row(name, preview(items), false));
        }
        if (!sparse.isEmpty()) list.add(new Rows.Row("Mais títulos", preview(Catalog.withCompanions(sparse, all, sparse.get(0))), false));
        java.util.Collections.sort(list, (left, right) -> Boolean.compare(left.subtitled, right.subtitled));
        return list;
    }

    private List<Rows.Row> genreRows(List<Item> items, Catalog.Platform platform, boolean unlocked) {
        List<Rows.Row> list = new ArrayList<>();
        Map<String, List<Item>> groups = Catalog.byGenre(section, items, platform == null);
        for (int i = 0; i < Catalog.genreCount(); i++) {
            if (i == Catalog.EROTIC && !unlocked) continue;
            String label = Catalog.genreLabel(i);
            List<Item> group = i == Catalog.EROTIC ? Catalog.filterGenre(section, platform, i, true)
                    : groups.get(label);
            if (group == null) group = java.util.Collections.emptyList();
            list.add(new Rows.Row(label, group, false).genre());
        }
        return list;
    }

    private void enrichGenres(Catalog.Platform platform, int task, List<Rows.Row> initial) {
        String scope = platform == null ? "all" : platform.label;
        if (task != token || enrichedPlatforms.contains(scope)) return;
        List<Item> all = Catalog.itemsOf(section, platform);
        List<Item> missing = new ArrayList<>();
        for (Item item : all)
            if (Catalog.genresOf(section, item) == 0 && !section.detailGenres.containsKey(item.key())) missing.add(item);

        // Limita as chamadas e distribui a amostra entre títulos de toda a plataforma.
        int max = Math.min(24, missing.size());
        int failures = 0;
        for (int i = 0; i < max && task == token; i++) {
            Item item = missing.get(i * missing.size() / max);
            if (item.id == null || !item.id.matches("[0-9]{1,12}")) continue;
            try {
                org.json.JSONObject data = Api.info(item.type, item.id);
                org.json.JSONObject info = data.optJSONObject("info");
                int mask = Catalog.genreMask(Hero.s(info, "genre", "genres"))
                        | Catalog.genreMask(Hero.s(data.optJSONObject("movie_data"), "genre", "genres"))
                        | Catalog.genreMask(Hero.s(data, "genre", "genres"));
                section.detailGenres.put(item.key(), mask);
                failures = 0;
            } catch (Api.ApiException error) {
                failures++;
                if (error.code == 401 || error.code == 403 || error.code == 429 || failures == 3) break;
            }
            // Publica uma vez só, no fim: menos redesenho enquanto a pessoa navega.
        }
        if (task == token) {
            if (max > 0) publishGenres(platform, task, initial, all);
            if (failures == 0) enrichedPlatforms.add(scope);
        }
    }

    private void publishGenres(Catalog.Platform platform, int task, List<Rows.Row> initial, List<Item> all) {
        if (task != token) return;
        Map<String, Rows.Row> fresh = new java.util.HashMap<>();
        for (Rows.Row row : genreRows(all, platform, Store.adultUnlocked())) fresh.put(row.title, row);
        List<Rows.Row> updated = new ArrayList<>();
        for (Rows.Row row : initial) {
            Rows.Row replacement = row.genre ? fresh.get(row.title) : null;
            updated.add(replacement == null ? row : replacement);
        }
        a.runOnUiThread(() -> {
            if (task != token || a.isFinishing()) return;
            if (platform != null) platformRows.put(platform.label, updated);
            rows.updateHome(updated);
            status.setVisibility(rows.rowCount() == 0 ? View.VISIBLE : View.GONE);
        });
    }

    /** Itens de "Continuar assistindo" (filmes ou episódios) como cartões. */
    private List<Item> continueFor(String type) {
        List<Item> out = new ArrayList<>();
        for (Store.Progress pr : Store.continueWatching(a)) {
            boolean episode = pr.seriesId != null;
            if (type != null && !HOME.equals(type) && !(episode ? "series".equals(type) : type.equals(pr.type))) continue;
            Item it = new Item();
            it.type = episode ? "series" : pr.type;
            it.id = pr.id;
            it.name = pr.title;
            it.subtitle = pr.subtitle;
            it.image = pr.image;
            it.ext = pr.ext;
            it.seriesId = pr.seriesId;
            it.resumeMs = pr.pos;
            it.progress = pr.fraction();
            out.add(it);
        }
        return out;
    }

    /**
     * Início: continuar assistindo, Top 10 filmes e séries, canais abertos (com logo e região),
     * favoritos e uma prateleira por plataforma (Netflix, Max, Globoplay...).
     */
    private void buildHome() {
        if (homeLoading) return;
        homeLoading = true;
        final int t = ++token;
        List<Rows.Row> personal = new ArrayList<>();
        List<Item> cont = continueFor(HOME);
        if (!cont.isEmpty()) personal.add(new Rows.Row("Continuar assistindo", cont, false));
        List<Item> favs = new ArrayList<>(Store.favorites(a, "movie"));
        favs.addAll(Store.favorites(a, "series"));
        if (!favs.isEmpty()) personal.add(new Rows.Row("Minha lista", favs, false));

        // Cada origem pode preencher a Home assim que ficar pronta.
        int[] pending = {homeSections.size()};
        Api.ApiException[] failure = {null};
        if (!personal.isEmpty() && rows.rowCount() == 0) publishHome(personal);
        progress.setVisibility(rows.rowCount() == 0 ? View.VISIBLE : View.GONE);
        status.setVisibility(View.GONE);
        for (int i = 0; i < homeSections.size(); i++) {
            final int source = i;
            homeLoader.execute(() -> {
                List<Rows.Row> result = java.util.Collections.emptyList();
                Api.ApiException problem = null;
                try {
                    result = vodHomeRows(source == 0 ? "movie" : "series");
                } catch (Api.ApiException error) {
                    problem = error;
                }
                List<Rows.Row> ready = result;
                Api.ApiException error = problem;
                a.runOnUiThread(() -> {
                    if (t != token || a.isFinishing()) return;
                    if (error != null && error.code == 401 && root.isShown()) {
                        token++;
                        homeLoading = false;
                        progress.setVisibility(View.GONE);
                        a.handleApiError(error, status);
                        return;
                    }
                    if (error != null) failure[0] = error;
                    if (error == null) homeSections.set(source, ready);
                    pending[0]--;
                    if (!ready.isEmpty() || pending[0] == 0) publishHome(personal);
                    if (pending[0] == 0) {
                        homeLoading = false;
                        progress.setVisibility(View.GONE);
                        if (rows.rowCount() == 0 && failure[0] != null) a.handleApiError(failure[0], status);
                    }
                });
            });
        }
    }

    private void publishHome(List<Rows.Row> personal) {
        List<Rows.Row> list = new ArrayList<>();
        for (List<Rows.Row> section : homeSections) for (Rows.Row row : section) if (row.ranked) list.add(row);
        list.addAll(personal);
        for (List<Rows.Row> section : homeSections) for (Rows.Row row : section) if (!row.ranked) list.add(row);
        if (list.isEmpty()) return;
        boolean firstLoad = rows.rowCount() == 0;
        progress.setVisibility(View.GONE);
        rows.updateHome(list);
        if (firstLoad || !rows.hasFocus()) {
            Item featured = list.get(0).items.get(0);
            hero.show(featured, categoryName(featured));
            hero.setBadge(rankBadge.get(featured.key()));
        }
    }

    private List<Rows.Row> vodHomeRows(String type) throws Api.ApiException {
        Catalog.Section section = Catalog.load(type);
        Catalog.markPlatforms(section);
        boolean movies = "movie".equals(type);
        String label = movies ? "Filmes" : "Séries";
        List<Rows.Row> list = new ArrayList<>();
        List<Item> top = Catalog.top(section, 10);
        for (int i = 0; i < top.size(); i++) rankBadge.put(top.get(i).key(), "Nº " + (i + 1) + " HOJE");
        if (!top.isEmpty()) list.add(new Rows.Row(movies ? "Top 10 filmes hoje" : "Top 10 séries hoje", top, false).ranked());
        for (Map.Entry<String, List<Item>> collection : Catalog.collections(section).entrySet()) {
            Rows.Row row = new Rows.Row(Hero.clean(collection.getKey()), collection.getValue(), false);
            row.kicker = movies ? "Coletânea de filmes" : "Coletânea de séries";
            list.add(row);
        }
        return list;
    }

    private List<Rows.Row> liveHomeRows() throws Api.ApiException {
        Channels.Lineup lineup = Channels.load(a);
        List<Rows.Row> list = new ArrayList<>();
        List<Item> open = new ArrayList<>();
        for (Channels.Channel channel : lineup.bucket("abertos")) {
            open.add(Channels.asItem(a, channel));
            if (open.size() == 24) break;
        }
        if (!open.isEmpty()) list.add(new Rows.Row("Canais abertos · " + Channels.regionLabel(Channels.effectiveRegion(a, lineup)), open, true));
        List<Item> favorites = new ArrayList<>();
        for (String key : Channels.prefs(a).favorites()) {
            Channels.Channel channel = lineup.byKey.get(key);
            if (channel != null && !Channels.ADULT.equals(channel.bucket)) favorites.add(Channels.asItem(a, channel));
        }
        if (!favorites.isEmpty()) list.add(new Rows.Row("Seus canais", favorites, true));
        List<Item> sports = new ArrayList<>();
        for (Channels.Channel channel : lineup.bucket("esportes")) {
            sports.add(Channels.asItem(a, channel));
            if (sports.size() == 16) break;
        }
        if (!sports.isEmpty()) list.add(new Rows.Row("Esportes ao vivo", sports, true));
        return list;
    }

    /** Primeira categoria da plataforma nesta seção, como prateleira com o logo. */
    private void addPlatformRow(List<Rows.Row> out, Catalog.Section s, Catalog.Platform p, String logo, String label) {
        if (s == null) return;
        for (Category c : s.categories) {
            if (!p.matches(c.name)) continue;
            List<Item> l = s.items(c.id);
            if (l.isEmpty()) continue;
            List<Item> slice = l.size() > 30 ? new ArrayList<>(l.subList(0, 30)) : l;
            for (Item it : slice) categoryOfItem.put(it.key(), c.name);
            out.add(new Rows.Row(label + " · " + p.label, slice, false).logo(logo));
            return;
        }
    }

    /** "Netflix · Lançamentos" → "Lançamentos" quando o logo já mostra a plataforma. */
    private static String stripPlatform(String name) {
        String n = name.replaceAll("(?i)\\b(netflix|hbo ?max|hbo|max|globo ?play|prime video|amazon prime|amazon|disney ?\\+?|disney plus|apple ?tv ?\\+?|paramount ?\\+?|star ?\\+|star plus)\\b", "")
                .replaceAll("^[\\s\\-:|·]+|[\\s\\-:|·]+$", "").trim();
        return n.isEmpty() ? "Destaques" : n;
    }

    @Override
    public void focusDefault() {
        if (rows.rowCount() > 0) rows.focusFirst();
        else if (chips.getChildCount() > 0) chips.getChildAt(0).requestFocus();
    }

    @Override
    public boolean onBack() {
        View f = a.getCurrentFocus();
        if (f != null && HomeActivity.isInside(f, rows) && chipScroll.getVisibility() == View.VISIBLE && chips.getChildCount() > 0) {
            setHeaderCollapsed(false);
            for (int i = 0; i < chips.getChildCount(); i++) if (chips.getChildAt(i).isActivated()) { chips.getChildAt(i).requestFocus(); return true; }
            chips.getChildAt(0).requestFocus();
            return true;
        }
        return false;
    }

    @Override
    public void onResume() {
        // Atualiza "Continuar assistindo" e Minha lista ao voltar do player/detalhe.
        if (HOME.equals(mode)) { buildHome(); return; }
        if (loaded && !rows.hasFocus()) showPlatform(platform);
    }

    @Override public void onDestroy() { token++; homeLoader.shutdownNow(); shelves.shutdownNow(); genreWorker.shutdownNow(); platformRows.clear(); if (hero != null) hero.release(); if (header != null) header.release(); }
}
