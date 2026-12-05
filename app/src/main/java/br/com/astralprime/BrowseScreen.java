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

    private final HomeActivity a;
    private final String mode; // home | movie | series
    private final LinearLayout root;
    private final LinearLayout chips;
    private final HorizontalScrollView chipScroll;
    private final LinearLayout genreChips;
    private final Hero hero;
    private final Rows rows;
    private final ProgressBar progress;
    private final TextView status;
    private Catalog.Section section;
    private final Map<String, String> categoryOfItem = new java.util.HashMap<>();
    private Catalog.Platform platform;
    private int selectedGenre = -1;
    private List<Item> top10 = new ArrayList<>();
    private boolean loaded, loading;
    private volatile int token;
    private final java.util.concurrent.ExecutorService shelves=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService genreWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Map<String,List<Rows.Row>> platformRows=new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<String> enrichedPlatforms = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    public BrowseScreen(HomeActivity a, String mode) {
        this.a = a;
        this.mode = mode;
        root = Ui.column(a);
        int pad = Ui.dp(a, 28);
        root.setPadding(pad, Ui.dp(a, 22), 0, 0);

        chips = Ui.row(a);
        chipScroll = new HorizontalScrollView(a);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setClipToPadding(false);
        chipScroll.addView(chips);
        root.addView(chipScroll, Ui.lp(Ui.MATCH, Ui.WRAP));
        if (HOME.equals(mode)) chipScroll.setVisibility(View.GONE);
        genreChips = Ui.row(a);
        if (!HOME.equals(mode)) {
            HorizontalScrollView genres = new HorizontalScrollView(a);
            genres.setHorizontalScrollBarEnabled(false);
            genres.addView(genreChips);
            root.addView(genres, Ui.lp(Ui.MATCH, Ui.WRAP));
            Ui.margins(genres, 0, Ui.dp(a, 8), 0, 0);
            addGenreChip(-1, "Todos os gêneros");
            for (int i = 0; i < Catalog.genreCount(); i++) addGenreChip(i, Catalog.genreLabel(i));
        }

        FrameLayout heroBox = new FrameLayout(a);
        hero = HOME.equals(mode) ? new Hero(a) : null;
        if (hero != null) heroBox.addView(hero, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
        progress = new ProgressBar(a);
        heroBox.addView(progress, Ui.flp(Ui.dp(a, 40), Ui.dp(a, 40), Gravity.CENTER));
        status = Ui.text(a, "", 16, Ui.MUTED, Ui.MEDIUM);
        status.setVisibility(View.GONE);
        heroBox.addView(status, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        LinearLayout.LayoutParams hp = hero == null ? Ui.lp(Ui.MATCH, Ui.MATCH) : Ui.lp(Ui.MATCH, 0, 0.52f);
        hp.topMargin = Ui.dp(a, 6);
        rows = new Rows(a);
        rows.setCompact(hero == null);
        rows.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, hero == null ? 16 : 120));
        if (hero == null) {
            FrameLayout content = new FrameLayout(a);
            content.addView(rows, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
            content.addView(heroBox, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
            root.addView(content, Ui.lp(Ui.MATCH, 0, 1f));
        } else {
            root.addView(heroBox, hp);
            root.addView(rows, Ui.lp(Ui.MATCH, 0, 0.53f));
        }
        rows.setListener(new Rows.Listener() {
            @Override public void onFocus(Item it) { if (hero != null) hero.show(it, categoryName(it)); }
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
                List<Item> top = Catalog.top(s, 10);
                a.runOnUiThread(() -> {
                    if (t != token || a.isFinishing()) return;
                    loading = false; loaded = true;
                    section = s;
                    top10 = top;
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
        c.setOnClickListener(v -> {
            selectGenre(-1);
            showPlatform(p);
        });
        c.setTag(p);
        chips.addView(c);
    }

    private void addGenreChip(int genre, String label) {
        View chip = Ui.chip(a, label);
        chip.setActivated(genre == selectedGenre);
        chip.setOnClickListener(v -> {
            if (section == null) return;
            if (genre == Catalog.EROTIC && !Store.adultUnlocked())
                ParentalPin.unlock(a, () -> { selectGenre(genre); showPlatform(platform); });
            else { selectGenre(genre); showPlatform(platform); }
        });
        chip.setTag(genre);
        genreChips.addView(chip);
    }

    private void selectGenre(int genre) {
        selectedGenre = genre;
        for (int i = 0; i < genreChips.getChildCount(); i++) genreChips.getChildAt(i).setActivated(i == genre + 1);
    }

    private void showPlatform(Catalog.Platform p) {
        platform = p;
        for (int i = 0; i < chips.getChildCount(); i++) chips.getChildAt(i).setActivated(chips.getChildAt(i).getTag() == p);
        applyTheme(PlatformTheme.of(p == null ? null : p.label));
        status.setVisibility(View.GONE);
        if (selectedGenre >= 0) { showGenreAsync(p, selectedGenre); return; }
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

    private void showGenreAsync(Catalog.Platform platform, int genre) {
        final int task = ++token;
        final boolean unlocked = Store.adultUnlocked();
        progress.setVisibility(View.VISIBLE);
        rows.setRows(java.util.Collections.emptyList());
        shelves.execute(() -> {
            if (task != token) return;
            List<Item> matches = Catalog.filterGenre(section, platform, genre, unlocked);
            List<Rows.Row> result = matches.isEmpty() ? java.util.Collections.emptyList()
                    : java.util.Collections.singletonList(new Rows.Row(Catalog.genreLabel(genre), matches, false));
            a.runOnUiThread(() -> { if (task == token && !a.isFinishing()) bindImmersive(result); });
            if (genre != Catalog.EROTIC && task == token && !genreWorker.isShutdown())
                genreWorker.execute(() -> enrichGenres(platform, task, null));
        });
    }

    private List<Rows.Row> buildAll(boolean unlocked) {
        List<Rows.Row> list = new ArrayList<>();
        {
            List<Item> cont = continueFor(mode);
            if (!cont.isEmpty()) list.add(new Rows.Row("Continuar assistindo", cont, false));
            if (!top10.isEmpty()) list.add(new Rows.Row("Top 10 " + ("series".equals(mode) ? "séries" : "filmes"), top10, false).ranked());
            List<Item> fav = Store.favorites(a, mode);
            if (!fav.isEmpty()) list.add(new Rows.Row("Minha lista", fav, false));
        }
        list.addAll(genreRows(Catalog.itemsOf(section, null)));
        LinkedHashMap<String, List<Item>> r = Catalog.rows(section, null, unlocked);
        List<Item> releases = new ArrayList<>();
        List<Item> more = new ArrayList<>();
        java.util.Set<String> adultCategories = new java.util.HashSet<>();
        for (Category category : section.adult) adultCategories.add(category.name);
        for (Map.Entry<String, List<Item>> e : r.entrySet()) {
            if (Catalog.isSubtitled(e.getKey())) {
                String logo = Logos.platform(Catalog.platformOf(e.getKey()));
                list.add(new Rows.Row(Hero.clean(e.getKey()), e.getValue(), false).logo(logo).subtitled());
                continue;
            }
            if (e.getValue().size() == 1 && !adultCategories.contains(e.getKey())) {
                (Ui.norm(e.getKey()).contains("lancament") ? releases : more).addAll(e.getValue());
                continue;
            }
            String logo = Logos.platform(Catalog.platformOf(e.getKey()));
            list.add(new Rows.Row(logo != null ? stripPlatform(Hero.clean(e.getKey())) : Hero.clean(e.getKey()), e.getValue(), false).logo(logo));
        }
        if (!releases.isEmpty()) {
            int i = 0;
            while (i < list.size() && !Ui.norm(list.get(i).title).contains("lancament")) i++;
            if (i < list.size()) {
                Rows.Row existing = list.remove(i);
                releases.addAll(existing.items);
            }
            list.add(i, new Rows.Row("Lançamentos", releases, false));
        }
        if (!more.isEmpty()) {
            if (more.size() == 1 && !list.isEmpty()) {
                Item item = more.get(0);
                list.add(new Rows.Row("Mais títulos", Catalog.withCompanions(more, section.all, item), false));
            } else list.add(new Rows.Row("Mais títulos", more, false));
        }
        java.util.Collections.sort(list, (left, right) -> Boolean.compare(left.subtitled, right.subtitled));
        return list;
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
        status.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        if(list.isEmpty()) status.setText("Nenhum título identificado neste gênero ou seleção.");
    }

    private static List<Item> preview(List<Item> items) {
        return items.size()<=40?items:new ArrayList<>(items.subList(0,40));
    }

    private List<Rows.Row> buildImmersive(Catalog.Platform p) {
        PlatformTheme t = PlatformTheme.of(p.label);
        boolean series = "series".equals(mode);
        List<Item> all = Catalog.itemsOf(section, p);
        List<Rows.Row> list = new ArrayList<>();
        List<Item> top = Catalog.top(section, p, 10);
        List<Item> fresh = Catalog.recent(all, 30);
        Rows.Row topRow = top.size() >= 2 ? new Rows.Row((top.size() == 10 ? "Top 10" : "Em destaque")
                + " · Seleção Astral", top, false).ranked() : null;
        Rows.Row newRow = fresh.isEmpty() ? null : new Rows.Row(t.newLabel, fresh, false);
        if ("Netflix".equals(p.label)) { if (newRow != null) list.add(newRow); if (topRow != null) list.add(topRow); }
        else { if (topRow != null) list.add(topRow); if (newRow != null) list.add(newRow); }
        list.addAll(genreRows(all));
        List<Item> sparse = new ArrayList<>();
        for (Category c : section.categories) {
            if (!p.matches(c.name)) continue;
            String name = stripPlatform(Hero.clean(c.name));
            if ("Destaques".equals(name)) name = series ? "Séries em destaque" : "Filmes em destaque";
            List<Item> items = section.items(c.id);
            if (Catalog.isSubtitled(c.name)) list.add(new Rows.Row(name, preview(items), false).subtitled());
            else if (items.size() == 1) sparse.addAll(items);
            else list.add(new Rows.Row(name, preview(items), false));
        }
        if (!sparse.isEmpty()) list.add(new Rows.Row("Mais títulos", preview(Catalog.withCompanions(sparse, all, sparse.get(0))), false));
        java.util.Collections.sort(list, (left, right) -> Boolean.compare(left.subtitled, right.subtitled));
        return list;
    }

    private List<Rows.Row> genreRows(List<Item> items) {
        List<Rows.Row> list = new ArrayList<>();
        for (Map.Entry<String, List<Item>> entry : Catalog.byGenre(section, items).entrySet())
            list.add(new Rows.Row(entry.getKey(), entry.getValue(), false));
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
            if ((i + 1) % 8 == 0) publishGenres(platform, task, initial, all);
        }
        if (task == token) {
            if (max > 0) publishGenres(platform, task, initial, all);
            if (failures == 0) enrichedPlatforms.add(scope);
        }
    }

    private void publishGenres(Catalog.Platform platform, int task, List<Rows.Row> initial, List<Item> all) {
        if (task != token) return;
        if (initial == null) {
            a.runOnUiThread(() -> {
                if (task != token || selectedGenre < 0 || a.isFinishing()) return;
                if (platform != null) platformRows.remove(platform.label);
                if (rows.rowCount() > 0 || selectedGenre == Catalog.EROTIC) return;
                showEnrichedGenre(platform, selectedGenre, task);
            });
            return;
        }
        List<Rows.Row> additions = genreRows(all);
        java.util.Set<String> titles = new java.util.HashSet<>();
        List<Rows.Row> updated = new ArrayList<>(initial);
        for (Rows.Row row : initial) titles.add(row.title);
        for (Rows.Row row : additions) if (titles.add(row.title)) updated.add(row);
        if (updated.size() == initial.size()) return;
        java.util.Collections.sort(updated, (left, right) -> Boolean.compare(left.subtitled, right.subtitled));
        a.runOnUiThread(() -> {
            if (task != token || a.isFinishing()) return;
            if (platform != null) platformRows.put(platform.label, updated);
            rows.appendNewRows(additions);
        });
    }

    private void showEnrichedGenre(Catalog.Platform platform, int genre, int task) {
        shelves.execute(() -> {
            List<Item> items = Catalog.filterGenre(section, platform, genre, false);
            if (items.isEmpty()) return;
            a.runOnUiThread(() -> {
                if (task == token && rows.rowCount() == 0 && !a.isFinishing())
                    bindImmersive(java.util.Collections.singletonList(new Rows.Row(Catalog.genreLabel(genre), items, false)));
            });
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
        final int t = ++token;
        List<Rows.Row> first = new ArrayList<>();
        List<Item> cont = continueFor(HOME);
        if (!cont.isEmpty()) first.add(new Rows.Row("Continuar assistindo", cont, false));
        if (!first.isEmpty()) { rows.setRows(first); hero.show(first.get(0).items.get(0), null); }
        progress.setVisibility(first.isEmpty() ? View.VISIBLE : View.GONE);
        new Thread(() -> {
            List<Rows.Row> more = new ArrayList<>();
            Api.ApiException err = null;
            Catalog.Section movies = null, series = null;
            try { movies = Catalog.load("movie"); Catalog.markPlatforms(movies); } catch (Api.ApiException e) { err = e; }
            try { series = Catalog.load("series"); Catalog.markPlatforms(series); } catch (Api.ApiException e) { err = e; }
            if (movies != null) { List<Item> top = Catalog.top(movies, 10); if (!top.isEmpty()) more.add(new Rows.Row("Top 10 filmes", top, false).ranked()); }
            if (series != null) { List<Item> top = Catalog.top(series, 10); if (!top.isEmpty()) more.add(new Rows.Row("Top 10 séries", top, false).ranked()); }
            try {
                Channels.Lineup l = Channels.load(a);
                List<Item> open = new ArrayList<>();
                for (Channels.Channel ch : l.bucket("abertos")) { open.add(Channels.asItem(a, ch)); if (open.size() >= 24) break; }
                if (!open.isEmpty()) more.add(new Rows.Row("Canais abertos · " + Channels.regionLabel(Channels.effectiveRegion(a, l)), open, true));
                List<Item> favLive = new ArrayList<>();
                for (String k : Channels.prefs(a).favorites()) { Channels.Channel ch = l.byKey.get(k); if (ch != null && !Channels.ADULT.equals(ch.bucket)) favLive.add(Channels.asItem(a, ch)); }
                if (!favLive.isEmpty()) more.add(new Rows.Row("Seus canais", favLive, true));
                List<Item> sports = new ArrayList<>();
                for (Channels.Channel ch : l.bucket("esportes")) { sports.add(Channels.asItem(a, ch)); if (sports.size() >= 16) break; }
                if (!sports.isEmpty()) more.add(new Rows.Row("Esportes ao vivo", sports, true));
            } catch (Api.ApiException e) { err = e; }
            List<Item> favs = new ArrayList<>(Store.favorites(a, "movie"));
            favs.addAll(Store.favorites(a, "series"));
            if (!favs.isEmpty()) more.add(new Rows.Row("Minha lista", favs, false));
            for (Catalog.Platform p : Catalog.PLATFORMS) {
                String logo = Logos.platform(p.label);
                if (logo == null) continue;
                addPlatformRow(more, movies, p, logo, "Filmes");
                addPlatformRow(more, series, p, logo, "Séries");
            }
            final Api.ApiException fe = err;
            a.runOnUiThread(() -> {
                if (t != token || a.isFinishing()) return;
                progress.setVisibility(View.GONE);
                List<Rows.Row> all = new ArrayList<>(first);
                all.addAll(more);
                if (all.isEmpty()) { if (fe != null) a.handleApiError(fe, status); return; }
                boolean hadFocus = rows.hasFocus();
                rows.setRows(all);
                if (first.isEmpty()) hero.show(all.get(0).items.get(0), categoryName(all.get(0).items.get(0)));
                if (hadFocus) rows.focusFirst();
            });
        }).start();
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
            out.add(new Rows.Row(label, slice, false).logo(logo));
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
            if (selectedGenre >= 0) {
                genreChips.getChildAt(selectedGenre + 1).requestFocus();
                return true;
            }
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

    @Override public void onDestroy() { token++; shelves.shutdownNow(); genreWorker.shutdownNow(); platformRows.clear(); if (hero != null) hero.release(); }
}
