package br.com.astralprime;

import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Canais por categoria: lista de assuntos à esquerda (Favoritos, Recentes e as categorias do
 * servidor agrupadas), filtros com as categorias originais e grade de cartões com logo, número,
 * qualidade e programa atual. Guia completo e Organizar ficam no topo.
 */
public class ChannelsScreen implements Screen {

    private static final String FAV = "favoritos", RECENT = "recentes";
    private static boolean openedLast;

    private final HomeActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final FrameLayout root;
    private final LinearLayout main, cats;
    private final TextView title, count, regionBtn, status, footer;
    private final LinearLayout chips;
    private final HorizontalScrollView chipScroll;
    private final RecyclerView grid;
    private final ProgressBar progress;
    private final Grid adapter = new Grid();
    private final FrameLayout guideBox;
    private GuideScreen guide;
    private Channels.Lineup lineup;
    private String bucket = FAV, filter;
    private List<Channels.Channel> shown = new ArrayList<>();
    private Runnable pendingSelect;
    private boolean loading;
    private int token;

    public ChannelsScreen(HomeActivity a) {
        this.a = a;
        root = new FrameLayout(a);
        main = Ui.column(a);
        main.setPadding(Ui.dp(a, 26), Ui.dp(a, 20), Ui.dp(a, 22), Ui.dp(a, 10));
        root.addView(main, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        // Topo: título e ações.
        LinearLayout head = Ui.row(a);
        head.addView(Ui.display(a, "Canais", 38), Ui.lp(0, Ui.WRAP, 1f));
        regionBtn = pill("Região", "…");
        regionBtn.setOnClickListener(v -> { if (lineup != null) ChannelDialogs.region(a, lineup, this::refresh); });
        head.addView(regionBtn);
        TextView number = pill("0–9", "Digite o número");
        number.setOnClickListener(v -> Toast.makeText(a, "Use os números do controle para ir direto ao canal", Toast.LENGTH_SHORT).show());
        head.addView(number);
        TextView guideBtn = pill("▦", "Guia");
        guideBtn.setOnClickListener(v -> showGuide(true));
        head.addView(guideBtn);
        TextView organize = pill("⚙", "Organizar");
        organize.setOnClickListener(v -> { if (lineup != null) ChannelDialogs.organize(a, lineup, this::reload); });
        head.addView(organize);
        main.addView(head, Ui.lp(Ui.MATCH, Ui.WRAP));

        LinearLayout body = Ui.row(a);
        body.setGravity(Gravity.TOP);
        main.addView(body, Ui.lp(Ui.MATCH, 0, 1f));
        Ui.margins(body, 0, Ui.dp(a, 14), 0, 0);

        // Esquerda: categorias.
        ScrollView catScroll = new ScrollView(a);
        catScroll.setVerticalScrollBarEnabled(false);
        cats = Ui.column(a);
        cats.setPadding(0, 0, Ui.dp(a, 6), Ui.dp(a, 20));
        catScroll.addView(cats);
        body.addView(catScroll, Ui.lp(Ui.dp(a, 196), Ui.MATCH));

        // Direita: título da categoria, filtros e grade.
        LinearLayout right = Ui.column(a);
        LinearLayout.LayoutParams rp = Ui.lp(0, Ui.MATCH, 1f);
        rp.leftMargin = Ui.dp(a, 18);
        body.addView(right, rp);
        LinearLayout th = Ui.row(a);
        title = Ui.display(a, "", 24);
        title.setSingleLine(true);
        th.addView(title);
        count = Ui.text(a, "", 13, Ui.MUTED, Ui.MEDIUM);
        th.addView(count);
        Ui.margins(count, Ui.dp(a, 10), Ui.dp(a, 4), 0, 0);
        th.addView(new View(a), Ui.lp(0, 1, 1f));
        chips = Ui.row(a);
        chipScroll = new HorizontalScrollView(a);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.addView(chips);
        right.addView(th, Ui.lp(Ui.MATCH, Ui.dp(a, 35)));
        chipScroll.setFillViewport(false);
        chipScroll.setClipToPadding(false);
        right.addView(chipScroll, Ui.lp(Ui.MATCH, Ui.dp(a, 47)));

        FrameLayout gridBox = new FrameLayout(a);
        grid = new RecyclerView(a);
        grid.setLayoutManager(new GridLayoutManager(a, 4));
        grid.setItemAnimator(null);
        grid.setClipToPadding(false);
        grid.setClipChildren(false);
        grid.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 40));
        grid.setAdapter(adapter);
        gridBox.addView(grid, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        progress = new ProgressBar(a);
        gridBox.addView(progress, Ui.flp(Ui.dp(a, 40), Ui.dp(a, 40), Gravity.CENTER));
        status = Ui.text(a, "", 15, Ui.MUTED, Ui.MEDIUM);
        status.setGravity(Gravity.CENTER);
        status.setVisibility(View.GONE);
        gridBox.addView(status, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        right.addView(gridBox, Ui.lp(Ui.MATCH, 0, 1f));
        footer = Ui.text(a, "OK assistir     Segure OK · versões do canal     ☰ favoritar     0–9 número do canal", 11, Ui.MUTED, Ui.BOLD);
        right.addView(footer);
        Ui.margins(footer, Ui.dp(a, 4), Ui.dp(a, 4), 0, 0);

        guideBox = new FrameLayout(a);
        guideBox.setBackgroundColor(Ui.BG);
        guideBox.setVisibility(View.GONE);
        root.addView(guideBox, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
    }

    private TextView pill(String key, String label) {
        TextView t = Ui.text(a, "", 13, Ui.TEXT, Ui.BOLD);
        setPill(t, key, label);
        float r = Ui.dp(a, 10);
        t.setBackground(Ui.states(Ui.round(0xFF2A2452, r, Ui.GOLD, Ui.dp(a, 2)), null, Ui.round(0xFF15122C, r, 0xFF2D2955, Ui.dp(a, 1))));
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setSingleLine(true);
        LinearLayout.LayoutParams lp = Ui.lp(Ui.WRAP, Ui.dp(a, 38));
        lp.leftMargin = Ui.dp(a, 10);
        t.setLayoutParams(lp);
        return t;
    }

    private static void setPill(TextView t, String key, String label) {
        t.setText(android.text.Html.fromHtml("<font color='#A7A2C8'>" + android.text.TextUtils.htmlEncode(key) + "</font>&nbsp;&nbsp;" + android.text.TextUtils.htmlEncode(label)));
    }

    @Override public View view() { return root; }

    @Override
    public void onShow() {
        if (lineup == null && !loading) load();
    }

    private void load() {
        loading = true;
        progress.setVisibility(View.VISIBLE);
        status.setVisibility(View.GONE);
        final int t = ++token;
        new Thread(() -> {
            try {
                Channels.Lineup l = Channels.load(a);
                a.runOnUiThread(() -> {
                    if (t != token || a.isFinishing()) return;
                    loading = false;
                    lineup = l;
                    progress.setVisibility(View.GONE);
                    Channels.Prefs p = Channels.prefs(a);
                    bucket = !p.favorites().isEmpty() ? FAV : firstBucket();
                    buildCategories();
                    select(bucket, true);
                    maybeOpenLast();
                });
            } catch (Api.ApiException e) {
                a.runOnUiThread(() -> {
                    if (t != token) return;
                    loading = false;
                    progress.setVisibility(View.GONE);
                    a.handleApiError(e, status);
                });
            }
        }).start();
    }

    private String firstBucket() {
        for (String id : Channels.prefs(a).order()) if (!lineup.bucket(id).isEmpty() && !Channels.ADULT.equals(id)) return id;
        return Channels.OTHER;
    }

    private void maybeOpenLast() {
        Channels.Prefs p = Channels.prefs(a);
        if (openedLast || !p.openLast() || p.last() == null) return;
        openedLast = true;
        Channels.Channel ch = lineup.byKey.get(p.last());
        if (ch != null) play(java.util.Collections.singletonList(ch), 0, null);
    }

    /** Recarrega o lineup (ex.: Organizar mudou o agrupamento) mantendo a categoria. */
    private void reload() {
        String keep = bucket;
        lineup = null;
        loading = true;
        final int t = ++token;
        new Thread(() -> {
            try {
                Channels.Lineup l = Channels.load(a);
                a.runOnUiThread(() -> {
                    if (t != token) return;
                    loading = false;
                    lineup = l;
                    buildCategories();
                    select(keep, true);
                });
            } catch (Api.ApiException e) { a.runOnUiThread(() -> { loading = false; a.handleApiError(e, status); }); }
        }).start();
    }

    /** Região/qualidade mudaram: só redesenha (o lineup é o mesmo). */
    private void refresh() {
        if (lineup == null) return;
        setPill(regionBtn, "Região", Channels.regionLabel(Channels.effectiveRegion(a, lineup)));
        adapter.notifyDataSetChanged();
    }

    // ---------------------------------------------------------------- categorias

    private List<Channels.Channel> channelsOf(String id) {
        List<Channels.Channel> out = new ArrayList<>();
        Channels.Prefs p = Channels.prefs(a);
        if (FAV.equals(id) || RECENT.equals(id)) {
            for (String k : FAV.equals(id) ? p.favorites() : p.recents()) {
                Channels.Channel ch = lineup.byKey.get(k);
                if (ch != null && (!Channels.ADULT.equals(ch.bucket) || Store.adultUnlocked())) out.add(ch);
            }
            return out;
        }
        return lineup.bucket(id);
    }

    private void buildCategories() {
        cats.removeAllViews();
        setPill(regionBtn, "Região", Channels.regionLabel(Channels.effectiveRegion(a, lineup)));
        Channels.Prefs p = Channels.prefs(a);
        addCategory(FAV, "Favoritos", Ui.GOLD, String.valueOf(channelsOf(FAV).size()));
        addCategory(RECENT, "Recentes", Ui.PURPLE, String.valueOf(channelsOf(RECENT).size()));
        for (String id : p.order()) {
            if (Channels.ADULT.equals(id) && !p.showAdult()) continue;
            List<Channels.Channel> l = lineup.bucket(id);
            if (l.isEmpty()) continue;
            Channels.Bucket b = Channels.bucket(id);
            addCategory(id, b.label, b.color, Channels.ADULT.equals(id) && !Store.adultUnlocked() ? "PIN" : String.valueOf(l.size()));
        }
    }

    private void addCategory(String id, String label, int color, String n) {
        LinearLayout row = Ui.row(a);
        row.setTag(id);
        float r = Ui.dp(a, 10);
        row.setBackground(Ui.states(Ui.round(0xFF2A2452, r, Ui.GOLD, Ui.dp(a, 2)),
                Ui.round(0x2EF2C35B, r, Ui.alpha(Ui.GOLD, 0.55f), Ui.dp(a, 1)), Ui.round(0x00000000, r)));
        row.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), 0);
        row.setFocusable(true);
        row.setClickable(true);
        View dot = new View(a);
        dot.setBackground(Ui.round(color, Ui.dp(a, 4)));
        row.addView(dot, Ui.lp(Ui.dp(a, 8), Ui.dp(a, 8)));
        TextView t = Ui.text(a, label, 14, Ui.TEXT, Ui.BOLD);
        t.setTextColor(Ui.textStates(Ui.TEXT, Ui.GOLD, Ui.TEXT));
        t.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams tp = Ui.lp(0, Ui.WRAP, 1f);
        tp.leftMargin = Ui.dp(a, 10);
        row.addView(t, tp);
        row.addView(Ui.text(a, n, 12, Ui.MUTED, Ui.BOLD));
        LinearLayout.LayoutParams lp = Ui.lp(Ui.MATCH, Ui.dp(a, 38));
        lp.bottomMargin = Ui.dp(a, 4);
        row.setOnFocusChangeListener((v, has) -> {
            ui.removeCallbacks(pendingSelect);
            if (!has || id.equals(bucket) || Channels.ADULT.equals(id)) return;
            pendingSelect = () -> select(id, false);
            ui.postDelayed(pendingSelect, 220);
        });
        row.setOnClickListener(v -> {
            ui.removeCallbacks(pendingSelect);
            Runnable go = () -> { select(id, false); focusGrid(); };
            if (Channels.ADULT.equals(id)) ChannelDialogs.pin(a, () -> { buildCategories(); go.run(); });
            else go.run();
        });
        row.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN || code != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (!id.equals(bucket)) { v.performClick(); return true; }
            focusGrid();
            return true;
        });
        cats.addView(row, lp);
    }

    private void select(String id, boolean force) {
        if (lineup == null) return;
        if (Channels.ADULT.equals(id) && !Store.adultUnlocked()) id = firstBucket();
        if (!force && id.equals(bucket)) return;
        bucket = id;
        filter = null;
        for (int i = 0; i < cats.getChildCount(); i++) cats.getChildAt(i).setActivated(id.equals(cats.getChildAt(i).getTag()));
        String label = FAV.equals(id) ? "Favoritos" : RECENT.equals(id) ? "Recentes" : Channels.bucket(id).label;
        title.setText(label.toUpperCase(Locale.ROOT));
        buildChips();
        showList();
    }

    /** Filtros: as categorias originais do servidor que caíram neste assunto. */
    private void buildChips() {
        chips.removeAllViews();
        chipScroll.scrollTo(0,0);
        List<String> names = new ArrayList<>();
        for (Channels.Channel ch : channelsOf(bucket)) for (String s : ch.serverCategories) if (!names.contains(s)) names.add(s);
        if (names.size() < 2 || FAV.equals(bucket) || RECENT.equals(bucket)) { chipScroll.setVisibility(View.GONE); return; }
        chipScroll.setVisibility(View.VISIBLE);
        addChip("Todos", null);
        for (String n : names) addChip(n, n);
    }

    private void addChip(String label, String value) {
        TextView c = Ui.chip(a, label);
        c.setTag(value);
        c.setActivated(value == null ? filter == null : value.equals(filter));
        c.getLayoutParams().height = Ui.dp(a, 40);
        c.setTextSize(12);
        c.setOnClickListener(v -> {
            filter = value;
            for (int i = 0; i < chips.getChildCount(); i++) {
                Object tag = chips.getChildAt(i).getTag();
                chips.getChildAt(i).setActivated(tag == null ? filter == null : tag.equals(filter));
            }
            showList();
        });
        c.setOnFocusChangeListener((v,hasFocus) -> {
            if(hasFocus)chipScroll.requestChildFocus(chips,v);
        });
        c.setOnKeyListener((v,key,event) -> {
            if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
            if(key==KeyEvent.KEYCODE_DPAD_DOWN&&!shown.isEmpty()){ focusGrid(); return true; }
            if(key==KeyEvent.KEYCODE_DPAD_LEFT&&chips.indexOfChild(v)==0){ focusActiveCategory(); return true; }
            return false;
        });
        chips.addView(c);
    }

    private void showList() {
        List<Channels.Channel> list = new ArrayList<>();
        for (Channels.Channel ch : channelsOf(bucket)) {
            Channels.Channel filtered = ch.inCategory(filter);
            if (filtered != null) list.add(filtered);
        }
        if ("abertos".equals(bucket)) {
            List<String> major = java.util.Arrays.asList("b:globo", "b:sbt", "b:band", "b:record");
            java.util.Collections.sort(list, (left, right) -> {
                int l = major.indexOf(left.key), r = major.indexOf(right.key);
                return Integer.compare(l < 0 ? major.size() : l, r < 0 ? major.size() : r);
            });
        }
        shown = list;
        count.setText(list.size() + (list.size() == 1 ? " canal" : " canais"));
        adapter.notifyDataSetChanged();
        grid.scrollToPosition(0);
        if (list.isEmpty()) {
            status.setText(FAV.equals(bucket) ? "Nenhum favorito ainda.\nNo cartão do canal, aperte ☰ (menu) para favoritar."
                    : RECENT.equals(bucket) ? "Os canais que você assistir aparecem aqui." : "Nenhum canal nesta categoria.");
            status.setVisibility(View.VISIBLE);
        } else status.setVisibility(View.GONE);
    }

    private void focusGrid() {
        if (shown.isEmpty()) return;
        grid.post(() -> {
            RecyclerView.ViewHolder vh = grid.findViewHolderForAdapterPosition(0);
            if (vh != null) vh.itemView.requestFocus();
        });
    }

    // ---------------------------------------------------------------- reprodução

    void play(List<Channels.Channel> list, int index, Item forced) {
        List<PlayQueue.Entry> q = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Item it = i == index && forced != null ? forced : Channels.asItem(a, list.get(i));
            q.add(PlayQueue.Entry.live(it));
        }
        PlayQueue.set(q, index);
        a.startActivity(new Intent(a, VideoActivity.class));
    }

    private void toggleFavorite(Channels.Channel ch) {
        boolean on = Channels.prefs(a).toggleFavorite(ch.key);
        Toast.makeText(a, on ? ch.name + " nos favoritos" : ch.name + " saiu dos favoritos", Toast.LENGTH_SHORT).show();
        int pos = shown.indexOf(ch);
        updateCategoryCounts();
        if (FAV.equals(bucket) && !on) { showList(); focusGrid(); }
        else if (pos >= 0) adapter.notifyItemChanged(pos);
    }

    private void updateCategoryCounts() {
        for (int i = 0; i < cats.getChildCount(); i++) {
            LinearLayout row = (LinearLayout) cats.getChildAt(i);
            Object tag = row.getTag();
            if (FAV.equals(tag) || RECENT.equals(tag)) ((TextView) row.getChildAt(2)).setText(String.valueOf(channelsOf((String) tag).size()));
        }
    }

    class Grid extends RecyclerView.Adapter<Grid.VH> {
        class VH extends RecyclerView.ViewHolder { final ChannelCard card; VH(ChannelCard c) { super(c); card = c; } }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ChannelCard card = new ChannelCard(a);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(Ui.MATCH, Ui.dp(a, 108));
            int m = Ui.dp(a, 5);
            lp.setMargins(m, m, m, m);
            card.setLayoutParams(lp);
            VH vh = new VH(card);
            card.setOnClickListener(v -> {
                int position = vh.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return;
                List<Channels.Channel> active = shown;
                Channels.Channel channel = active.get(position);
                if ("abertos".equals(bucket) && channel.broadcaster)
                    ChannelDialogs.affiliates(a, channel, item -> play(active, position, item));
                else play(active, position, null);
            });
            card.setOnLongClickListener(v -> {
                int p = vh.getBindingAdapterPosition();
                if (p == RecyclerView.NO_POSITION) return true;
                ChannelDialogs.versions(a, shown.get(p), () -> notifyItemChanged(p), it -> play(shown, p, it));
                return true;
            });
            card.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                int p = vh.getBindingAdapterPosition();
                if (p == RecyclerView.NO_POSITION) return false;
                if (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_BOOKMARK || code == KeyEvent.KEYCODE_PROG_YELLOW) { toggleFavorite(shown.get(p)); return true; }
                if (code == KeyEvent.KEYCODE_INFO || code == KeyEvent.KEYCODE_PROG_BLUE) { v.performLongClick(); return true; }
                if(code==KeyEvent.KEYCODE_DPAD_UP&&p<4&&focusActiveChip())return true;
                if (code == KeyEvent.KEYCODE_DPAD_LEFT && p % 4 == 0) { focusActiveCategory(); return true; }
                return false;
            });
            return vh;
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Channels.Channel ch = shown.get(position);
            h.card.bind(ch, Channels.asItem(a, ch), Channels.prefs(a).isFavorite(ch.key));
        }

        @Override public int getItemCount() { return shown.size(); }
    }

    private boolean focusActiveChip() {
        if(chipScroll.getVisibility()!=View.VISIBLE)return false;
        for(int i=0;i<chips.getChildCount();i++){
            View chip=chips.getChildAt(i);
            if(chip.isActivated())return chip.requestFocus();
        }
        return chips.getChildCount()>0&&chips.getChildAt(0).requestFocus();
    }

    private void focusActiveCategory() {
        for (int i = 0; i < cats.getChildCount(); i++) if (cats.getChildAt(i).isActivated()) { cats.getChildAt(i).requestFocus(); return; }
        if (cats.getChildCount() > 0) cats.getChildAt(0).requestFocus();
    }

    // ---------------------------------------------------------------- guia completo

    private void showGuide(boolean show) {
        if (show) {
            if (guide == null) { guide = new GuideScreen(a); guideBox.addView(guide.view(), new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)); }
            guideBox.setVisibility(View.VISIBLE);
            main.setVisibility(View.GONE);
            guide.onShow();
            guideBox.post(guide::focusDefault);
        } else {
            guideBox.setVisibility(View.GONE);
            main.setVisibility(View.VISIBLE);
            focusDefault();
        }
    }

    @Override
    public void focusDefault() {
        if (guideBox.getVisibility() == View.VISIBLE && guide != null) { guide.focusDefault(); return; }
        if (!shown.isEmpty()) focusGrid();
        else focusActiveCategory();
    }

    @Override
    public boolean onBack() {
        if (guideBox.getVisibility() == View.VISIBLE) {
            if (guide != null && guide.onBack()) return true;
            showGuide(false);
            return true;
        }
        View f = a.getCurrentFocus();
        if (f != null && HomeActivity.isInside(f, grid)) { focusActiveCategory(); return true; }
        return false;
    }

    @Override
    public void onResume() {
        if (guide != null && guideBox.getVisibility() == View.VISIBLE) guide.onResume();
        if (lineup == null) return;
        // Recentes e favoritos mudam depois de assistir.
        updateCategoryCounts();
        if (RECENT.equals(bucket) || FAV.equals(bucket)) { boolean had = grid.hasFocus(); showList(); if (had) focusGrid(); }
        else adapter.notifyDataSetChanged();
    }

    @Override
    public void onDestroy() {
        token++;
        ui.removeCallbacksAndMessages(null);
        if (guide != null) guide.onDestroy();
    }
}
