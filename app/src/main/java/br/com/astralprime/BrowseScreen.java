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
    static final float HOME_SHELF_TOP = 0.6f;
    /** Nas salas a capa desce um pouco para dar lugar aos chips das plataformas. */
    static final float SALA_SHELF_TOP = 0.6f;

    private final HomeActivity a;
    private final String mode; // home | movie | series
    private final LinearLayout root;
    private final LinearLayout chips;
    private final HorizontalScrollView chipScroll;
    /** Capa em tela cheia do título em foco (Início, Filmes e Séries). */
    private final Hero hero;
    /** Sala atual (Filmes e Séries): selo e cores da plataforma; null no Início. */
    private Sala sala;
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
        boolean home = HOME.equals(mode);
        root = Ui.column(a);
        root.setPadding(0, 0, 0, 0);
        int inset = a.sideInset();

        chips = Ui.row(a);
        chipScroll = new HorizontalScrollView(a);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setClipToPadding(false);
        chipScroll.addView(chips);
        // Chips abaixo do relógio do teste grátis, começando depois do menu: a faixa rola só dentro
        // dessa área (antes rolava por baixo do logo e o "Todos" ficava atrás do menu).
        chipScroll.setPadding(Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 24), Ui.dp(a, 6));
        if (home) chipScroll.setVisibility(View.GONE);
        FrameLayout heroBox = new FrameLayout(a);
        rows = new Rows(a);
        // Mesma tela do Início: capa do título em foco de ponta a ponta (com a prévia) e as
        // prateleiras na parte de baixo, uma categoria por vez.
        hero = new Hero(a, rows);
        hero.setFullBleed(inset);
        if (!home) hero.setSala(SALA_SHELF_TOP);
        heroBox.addView(hero, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
        progress = new ProgressBar(a);
        heroBox.addView(progress, Ui.flp(Ui.dp(a, 40), Ui.dp(a, 40), Gravity.CENTER));
        status = Ui.text(a, "", 16, Ui.MUTED, Ui.MEDIUM);
        status.setVisibility(View.GONE);
        heroBox.addView(status, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        rows.setCompact(true);
        rows.setFitPosters(true);
        rows.setFitRows(1);
        float shelfTop = home ? HOME_SHELF_TOP : SALA_SHELF_TOP;
        FrameLayout stage = new FrameLayout(a);
        stage.addView(heroBox, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
        LinearLayout overlay = Ui.column(a);
        overlay.addView(new View(a), Ui.lp(Ui.MATCH, 0, shelfTop));
        overlay.addView(rows, Ui.lp(Ui.MATCH, 0, 1f - shelfTop));
        rows.setPadding(inset - Ui.dp(a, 4), 0, 0, 0);
        stage.addView(overlay, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
        FrameLayout.LayoutParams chipsAt = Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.TOP);
        chipsAt.leftMargin = inset - Ui.dp(a, 6);
        chipsAt.topMargin = Ui.dp(a, 70);
        stage.addView(chipScroll, chipsAt);
        rows.setTopExit(() -> hero.focusActions() || focusActiveChip() || a.focusMenu());
        hero.setUpExit(() -> focusActiveChip() || a.focusMenu());
        root.addView(stage, Ui.lp(Ui.MATCH, 0, 1f));
        rows.setListener(new Rows.Listener() {
            @Override public void onFocus(Item it) {
                browsed = true;
                hero.show(it, categoryName(it));
                hero.setBadge(badgeOf(it));
            }
            @Override public void onClick(Item it, List<Item> row, int index) { Nav.open(a, it, row, index); }
        });
    }

    /** Selo da capa: "Nº 3 HOJE" no Top 10; nas salas, "SÓ NA NETFLIX" etc. */
    private String badgeOf(Item it) {
        if (it == null) return null;
        if (sala == null) return rankBadge.get(it.key());
        if (it.rank > 0 && platform == null) return "Nº " + it.rank + " HOJE";
        return platform == null ? null : sala.badge;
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
        // Só "Todos" (origem sem categorias de plataforma): a faixa não ajuda em nada.
        boolean useful = chips.getChildCount() > 1;
        chipScroll.setVisibility(useful ? View.VISIBLE : View.GONE);
        hero.setChips(useful);
    }

    private void addChip(String label, Catalog.Platform p) {
        String logo = p == null ? null : Logos.platform(p.label);
        View c = logo != null ? Ui.logoChip(a, logo, label, true) : Ui.chip(a, label);
        Ui.toGlass(c); // chips flutuantes de vidro sobre a capa
        c.setOnClickListener(v -> showPlatform(p));
        c.setTag(p);
        c.setOnKeyListener((v, key, event) -> {
            if (event.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
            if (key == android.view.KeyEvent.KEYCODE_DPAD_UP) return a.focusMenu();
            if (key != android.view.KeyEvent.KEYCODE_DPAD_DOWN || rows.rowCount() == 0) return false;
            if (!hero.focusActions()) rows.focusCurrent();
            return true;
        });
        chips.addView(c);
    }

    private void showPlatform(Catalog.Platform p) {
        platform = p;
        rows.setPlatformBadges(false); // salas já mostram a plataforma; Todos não cita a origem
        for (int i = 0; i < chips.getChildCount(); i++) chips.getChildAt(i).setActivated(chips.getChildAt(i).getTag() == p);
        applyTheme(PlatformTheme.of(p == null ? null : p.label));
        sala = Sala.of(p == null ? null : p.label, "series".equals(mode));
        if (p == null) hero.setBadgeStyle(Ui.GOLD, 0xFF211606);
        else hero.setBadgeStyle(sala.accent, sala.onAccent);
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
                if (!seen.add(Sala.cleanTitle(it.name))) continue;
                Item copy = it.copy();
                copy.rank = out.size() + 1;
                out.add(copy);
            }
            if (!any) break;
        }
        return out;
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
        hero.setTheme(t);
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
        Item first = null;
        for (Rows.Row row : list) if (!row.items.isEmpty()) { first = row.items.get(0); break; }
        hero.setVisibility(first == null ? View.INVISIBLE : View.VISIBLE);
        if (first != null) { hero.show(first, categoryName(first)); hero.setBadge(badgeOf(first)); }
        takePendingFocus();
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
            it.categoryId = pr.categoryId;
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
    static final String COLLECTIONS_ROW = "Coletâneas de filmes";

    private void buildHome() {
        if (homeLoading) return;
        homeLoading = true;
        final int t = ++token;
        // Cada origem pode preencher a Home assim que ficar pronta.
        int[] pending = {homeSections.size()};
        Api.ApiException[] failure = {null};
        if (rows.rowCount() == 0 && !personalRows().isEmpty()) publishHome();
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
                    if (!ready.isEmpty() || pending[0] == 0) publishHome();
                    if (pending[0] == 0) {
                        homeLoading = false;
                        progress.setVisibility(View.GONE);
                        if (rows.rowCount() == 0 && failure[0] != null) a.handleApiError(failure[0], status);
                    }
                });
            });
        }
    }

    /** Lido na hora de mostrar: a sincronização pode chegar enquanto o catálogo carrega. */
    private List<Rows.Row> personalRows() {
        List<Rows.Row> personal = new ArrayList<>();
        // Ordem do Início: Top 10 → Coletâneas de filmes → Continuar assistindo → Minha lista → demais.
        List<Item> cont = continueFor(HOME);
        if (!cont.isEmpty()) personal.add(new Rows.Row("Continuar assistindo", cont, false));
        List<Item> favs = new ArrayList<>(Store.favorites(a, "movie"));
        favs.addAll(Store.favorites(a, "series"));
        if (!favs.isEmpty()) personal.add(new Rows.Row("Minha lista", favs, false));
        return personal;
    }

    private void publishHome() {
        List<Rows.Row> list = new ArrayList<>();
        for (List<Rows.Row> section : homeSections) for (Rows.Row row : section) if (row.ranked) list.add(row);
        for (List<Rows.Row> section : homeSections) for (Rows.Row row : section) if (COLLECTIONS_ROW.equals(row.title)) list.add(row);
        list.addAll(personalRows());
        for (List<Rows.Row> section : homeSections) for (Rows.Row row : section) if (!row.ranked && !COLLECTIONS_ROW.equals(row.title)) list.add(row);
        if (list.isEmpty()) return;
        boolean firstLoad = rows.rowCount() == 0;
        progress.setVisibility(View.GONE);
        rows.updateHome(list);
        // Com o foco nos botões, o destaque só troca enquanto a pessoa ainda não escolheu um título.
        if (firstLoad || !rows.hasFocus() && (!hero.hasFocus() || !browsed)) {
            Item featured = list.get(0).items.get(0);
            hero.show(featured, categoryName(featured));
            hero.setBadge(badgeOf(featured));
        }
        takePendingFocus();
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
        if (movies) {
            List<Item> collections = Catalog.movieCollectionCards(section);
            if (!collections.isEmpty()) list.add(new Rows.Row(COLLECTIONS_ROW, collections, false));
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
        if (rows.rowCount() > 0 && hero.focusActions()) return;
        if (rows.rowCount() > 0) rows.focusFirst();
        else wantFocus = true; // catálogo ainda carregando: o foco entra quando o destaque aparecer
    }

    /** ▼ no menu: em Filmes e Séries passa primeiro pelas plataformas. */
    @Override public void enter() { if (!focusActiveChip()) focusDefault(); }

    private boolean wantFocus, browsed;
    private void takePendingFocus() {
        if (!wantFocus || rows.rowCount() == 0) return;
        wantFocus = false;
        root.post(() -> { if (root.isShown() && a.menuOrNothingFocused()) focusDefault(); });
    }

    @Override
    public boolean onBack() {
        View f = a.getCurrentFocus();
        if (f != null && HomeActivity.isInside(f, rows) && HOME.equals(mode)) return hero.focusActions();
        if (f != null && HomeActivity.isInside(f, rows) && chipScroll.getVisibility() == View.VISIBLE && chips.getChildCount() > 0) {
            for (int i = 0; i < chips.getChildCount(); i++) if (chips.getChildAt(i).isActivated()) { chips.getChildAt(i).requestFocus(); return true; }
            chips.getChildAt(0).requestFocus();
            return true;
        }
        return false;
    }

    @Override
    public void onResume() {
        // Atualiza "Continuar assistindo" e Minha lista ao voltar do player/detalhe.
        hero.refresh();
        if (HOME.equals(mode)) { buildHome(); return; }
        if (loaded && !rows.hasFocus() && !hero.hasFocus()) showPlatform(platform);
    }

    @Override public void onDestroy() { token++; homeLoader.shutdownNow(); shelves.shutdownNow(); genreWorker.shutdownNow(); platformRows.clear(); hero.release(); }
}
