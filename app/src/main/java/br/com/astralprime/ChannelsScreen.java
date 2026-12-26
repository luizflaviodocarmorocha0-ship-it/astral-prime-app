package br.com.astralprime;

import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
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
import androidx.core.view.OneShotPreDrawListener;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Canais em três colunas: categorias, lista navegável e prévia com programação.
 * Emissora, região e afiliada usam a mesma coluna central.
 */
public class ChannelsScreen implements Screen {

    private static final String FAV = "favoritos", RECENT = "recentes";
    private static boolean openedLast;

    private final HomeActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final FrameLayout root;
    private final LinearLayout main, catPane, cats;
    private final TextView title, count, status, footer, breadcrumb, backButton;
    private final ScrollView catScroll;
    private final LinearLayout chips;
    private final HorizontalScrollView chipScroll;
    private final TvRecyclerView channelList;
    private final ChannelPreview preview;
    private final ProgressBar progress;
    private final ChannelAdapter adapter = new ChannelAdapter();
    private Channels.Lineup lineup;
    private String bucket = FAV, filter;
    private Channels.Channel network;
    private String networkRegion;
    private Map<String, List<String>> regionStates = Collections.emptyMap();
    private List<String> regions = Collections.emptyList();
    private final Map<String, List<Channels.Channel>> affiliates = new HashMap<>();
    private int rememberedChannel;
    private int rememberedNetwork;
    private int rememberedRegion;
    private List<Channels.Channel> shown = new ArrayList<>();
    private Runnable pendingSelect;
    private boolean requestingAdultPin;
    private boolean loading;
    private int token;

    public ChannelsScreen(HomeActivity a) {
        this.a = a;
        root = new FrameLayout(a);
        main = Ui.column(a);
        main.setPadding(a.sideInset() - Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 30), Ui.dp(a, 8));
        root.addView(main, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        LinearLayout body = Ui.row(a);
        body.setGravity(Gravity.TOP);
        main.addView(body, Ui.lp(Ui.MATCH, 0, 1f));

        // Canais, categoria selecionada e prévia partem da mesma linha.
        catPane = Ui.column(a);
        TextView heading = Ui.heading(a, "Canais", 24);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(Ui.dp(a, 10), 0, 0, 0);
        catPane.addView(heading, Ui.lp(Ui.MATCH, Ui.dp(a, 35)));
        body.addView(catPane, Ui.lp(Ui.dp(a, 200), Ui.MATCH));
        catScroll = new ScrollView(a);
        catScroll.setVerticalScrollBarEnabled(false);
        catScroll.setFocusable(false); // refazer as linhas não pode deixar o foco parado na área de rolagem
        cats = Ui.column(a);
        cats.setPadding(0, Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 10));
        catScroll.addView(cats);
        catPane.addView(catScroll, Ui.lp(Ui.MATCH, 0, 1f));
        catScroll.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (bottom - top != oldBottom - oldTop) fitCategoryRows();
        });

        // Centro: título, filtros e uma única lista.
        LinearLayout right = Ui.column(a);
        LinearLayout.LayoutParams rp = Ui.lp(0, Ui.MATCH, 1f);
        rp.leftMargin = Ui.dp(a, 16);
        body.addView(right, rp);
        LinearLayout th = Ui.row(a);
        title = Ui.heading(a, "", 24);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout named = Ui.row(a);
        named.addView(title, Ui.lp(Ui.WRAP, Ui.WRAP, 1f));
        count = Ui.text(a, "", 13, Ui.MUTED, Ui.MEDIUM);
        named.addView(count);
        FrameLayout left = new FrameLayout(a);
        left.addView(named, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.START | Gravity.CENTER_VERTICAL));
        th.addView(left, Ui.lp(0, Ui.MATCH, 1f));
        backButton = Ui.button(a, "‹ Voltar", false);
        backButton.setTextSize(11);
        backButton.setOnClickListener(v -> backInList());
        th.addView(backButton, Ui.lp(Ui.WRAP, Ui.tap(a, 30)));
        Ui.margins(backButton, Ui.dp(a, 14), 0, 0, 0);
        breadcrumb = Ui.text(a, "", 11, Ui.MUTED, Ui.MEDIUM);
        breadcrumb.setSingleLine(true);
        breadcrumb.setEllipsize(TextUtils.TruncateAt.END);
        right.addView(breadcrumb);
        Ui.margins(count, Ui.dp(a, 10), 0, 0, 0);

        chips = Ui.row(a);
        chipScroll = new HorizontalScrollView(a);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setFocusable(false);
        chipScroll.addView(chips);
        right.addView(th, Ui.lp(Ui.MATCH, Ui.tap(a, 35)));
        chipScroll.setFillViewport(false);
        chipScroll.setClipToPadding(false);
        right.addView(chipScroll, Ui.lp(Ui.MATCH, Ui.tap(a, 36) + Ui.dp(a, 11)));

        FrameLayout listBox = new FrameLayout(a);
        channelList = new TvRecyclerView(a, RecyclerView.VERTICAL);
        channelList.setAllowUpExit(true);
        channelList.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
        channelList.setAdapter(adapter);
        listBox.addView(channelList, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        progress = new ProgressBar(a);
        listBox.addView(progress, Ui.flp(Ui.dp(a, 40), Ui.dp(a, 40), Gravity.CENTER));
        status = Ui.text(a, "", 15, Ui.MUTED, Ui.MEDIUM);
        status.setGravity(Gravity.CENTER);
        status.setVisibility(View.GONE);
        listBox.addView(status, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        right.addView(listBox, Ui.lp(Ui.MATCH, 0, 1f));
        footer = Ui.text(a, "", 11, Ui.MUTED, Ui.MEDIUM);
        footer.setSingleLine(true);
        right.addView(footer);
        Ui.margins(footer, Ui.dp(a, 4), Ui.dp(a, 4), 0, 0);

        preview = new ChannelPreview(a);
        LinearLayout.LayoutParams previewParams = Ui.lp(0, Ui.MATCH, 0.98f);
        previewParams.leftMargin = Ui.dp(a, 16);
        preview.setPadding(0, Ui.dp(a, 4), 0, 0);
        body.addView(preview, previewParams);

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
                    bucket = channelsOf(FAV).isEmpty() ? firstBucket() : FAV;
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
        if (ch != null && !Channels.ADULT.equals(ch.bucket)) play(Collections.singletonList(ch), 0, null);
    }

    // ---------------------------------------------------------------- categorias

    private List<Channels.Channel> channelsOf(String id) {
        Channels.Prefs p = Channels.prefs(a);
        if (FAV.equals(id)) return lineup.favorites(a, p.showAdult() && Store.adultUnlocked());
        if (!RECENT.equals(id)) return lineup.bucket(id);
        List<Channels.Channel> out = new ArrayList<>();
        for (String key : p.recents(lineup)) {
            Channels.Channel ch = lineup.byKey.get(key);
            if (ch != null) out.add(ch);
        }
        return out;
    }

    private void buildCategories() {
        cats.removeAllViews();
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
        fitCategoryRows();
    }

    private void fitCategoryRows() {
        int entries = cats.getChildCount();
        int available = catScroll.getHeight() - cats.getPaddingTop() - cats.getPaddingBottom();
        if (entries == 0 || available <= 0) return;
        int slot = available / entries, least = Ui.touch(a) ? Ui.tap(a, 37) : Ui.dp(a, 29); // com o dedo, a lista rola
        int gap = Math.max(Ui.dp(a, 2), Math.min(Ui.dp(a, 8), slot - Ui.dp(a, 36)));
        int height = Math.max(least, Math.min(Ui.dp(a, 44), slot - gap));
        for (int i = 0; i < entries; i++) {
            View row = cats.getChildAt(i);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
            if (lp.height == height && lp.bottomMargin == gap) continue;
            lp.height = height;
            lp.bottomMargin = gap;
            row.setLayoutParams(lp);
        }
    }

    private void addCategory(String id, String label, int color, String n) {
        LinearLayout row = Ui.row(a);
        row.setTag(id);
        float r = Ui.dp(a, 10);
        row.setBackground(Ui.states(Ui.round(0xFF2A2452, r, Ui.GOLD, Ui.dp(a, 2)),
                Ui.round(0x2EF5C45E, r, Ui.alpha(Ui.GOLD, 0.55f), Ui.dp(a, 1)), Ui.round(0x00000000, r)));
        row.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 10), 0);
        row.setFocusable(true);
        row.setClickable(true);
        View dot = new View(a);
        dot.setBackground(Ui.round(color, Ui.dp(a, 4)));
        row.addView(dot, Ui.lp(Ui.dp(a, 8), Ui.dp(a, 8)));
        TextView t = Ui.text(a, label, 14, Ui.TEXT, Ui.BOLD);
        t.setTextColor(Ui.textStates(Ui.TEXT, Ui.GOLD, Ui.TEXT));
        t.setDuplicateParentStateEnabled(true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tp = Ui.lp(0, Ui.WRAP, 1f);
        tp.leftMargin = Ui.dp(a, 10);
        row.addView(t, tp);
        TextView total = Ui.text(a, n, 12, Ui.MUTED, Ui.BOLD);
        total.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        total.setSingleLine(true);
        LinearLayout.LayoutParams totalParams = Ui.lp(Ui.dp(a, 33), Ui.WRAP);
        totalParams.leftMargin = Ui.dp(a, 7);
        row.addView(total, totalParams);
        LinearLayout.LayoutParams lp = Ui.lp(Ui.MATCH, Ui.dp(a, 37));
        lp.bottomMargin = Ui.dp(a, 2);
        row.setOnFocusChangeListener((v, has) -> {
            ui.removeCallbacks(pendingSelect);
            if (!has || requestingAdultPin || id.equals(bucket) || Channels.ADULT.equals(id)) return;
            pendingSelect = () -> select(id, false);
            ui.postDelayed(pendingSelect, 80);
        });
        row.setOnClickListener(v -> {
            ui.removeCallbacks(pendingSelect);
            Runnable go = () -> { select(id, false); focusChannels(); };
            if (Channels.ADULT.equals(id)) openAdult();
            else go.run();
        });
        row.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN || code != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (Channels.ADULT.equals(id) || !id.equals(bucket)) { v.performClick(); return true; }
            focusChannels();
            return true;
        });
        cats.addView(row, lp);
    }

    private void openAdult() {
        if (requestingAdultPin) return;
        requestingAdultPin = true;
        ParentalPin.unlock(a, () -> {
            if (!root.isShown() || !Channels.prefs(a).showAdult()) return;
            ui.removeCallbacks(pendingSelect);
            Store.setAdultUnlocked(true);
            select(Channels.ADULT, true);
            OneShotPreDrawListener.add(channelList, () -> {
                if (root.isShown() && Channels.ADULT.equals(bucket)) focusChannels();
            });
        }, () -> requestingAdultPin = false);
    }

    private void select(String id, boolean force) {
        if (lineup == null) return;
        if (Channels.ADULT.equals(id) && !Store.adultUnlocked()) id = firstBucket();
        if (!force && id.equals(bucket)) return;
        if (Channels.ADULT.equals(bucket) && !Channels.ADULT.equals(id)) Store.setAdultUnlocked(false);
        bucket = id;
        filter = null;
        network = null;
        networkRegion = null;
        rememberedChannel = rememberedNetwork = rememberedRegion = 0;
        affiliates.clear();
        for (int i = 0; i < cats.getChildCount(); i++) cats.getChildAt(i).setActivated(id.equals(cats.getChildAt(i).getTag()));
        String label = FAV.equals(id) ? "Favoritos" : RECENT.equals(id) ? "Recentes" : Channels.bucket(id).label;
        title.setText(label);
        buildChips();
        showList();
    }

    /** Filtros: as categorias originais do servidor que caíram neste assunto. */
    private void buildChips() {
        chips.removeAllViews();
        chipScroll.scrollTo(0,0);
        if ("abertos".equals(bucket)) { chipScroll.setVisibility(View.GONE); return; }
        Set<String> categories = new LinkedHashSet<>();
        for (Channels.Channel ch : channelsOf(bucket)) for (String name : ch.serverCategories)
            if (Channels.showCategoryFilter(bucket, name)) categories.add(name);
        List<String> names = new ArrayList<>(categories);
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
            rememberedChannel = 0;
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
            if(key==KeyEvent.KEYCODE_DPAD_DOWN&&!shown.isEmpty()){ focusChannels(); return true; }
            if(key==KeyEvent.KEYCODE_DPAD_LEFT&&chips.indexOfChild(v)==0){ focusActiveCategory(); return true; }
            return false;
        });
        chips.addView(c);
    }

    private void showList() {
        preview.clear();
        catPane.setVisibility(network == null ? View.VISIBLE : View.GONE);
        breadcrumb.setVisibility(network == null ? View.GONE : View.VISIBLE);
        backButton.setVisibility(network == null ? View.GONE : View.VISIBLE);
        boolean touch = Ui.touch(a);
        String trail = "Canais";
        if (network != null) trail += "  ›  Abertos  ›  " + network.name;
        if (networkRegion != null) trail += "  ›  " + networkRegion;
        breadcrumb.setText(trail);
        if (network != null) {
            if (networkRegion == null) {
                shown = Collections.emptyList();
                title.setText(network.name);
                count.setText(regions.size() + (regions.size() == 1 ? " região" : " regiões"));
                footer.setText(touch ? "" : "OK escolhe a região    ·    VOLTAR retorna aos canais");
            } else {
                shown = affiliates.get(networkRegion);
                title.setText(networkRegion);
                count.setText(shown.size() + (shown.size() == 1 ? " canal" : " canais"));
                footer.setText(touch ? "Segure o canal para favoritar e ver versões" : "OK assiste    ·    Segure OK para favoritar e ver versões    ·    VOLTAR retorna às regiões");
            }
            status.setVisibility(View.GONE);
            adapter.notifyDataSetChanged();
            channelList.scrollToPosition(rememberedChannel);
            return;
        }

        List<Channels.Channel> list = new ArrayList<>();
        for (Channels.Channel ch : channelsOf(bucket)) {
            Channels.Channel filtered = ch.inCategory(filter);
            if (filtered != null) list.add(filtered);
        }
        shown = list;
        String category = FAV.equals(bucket) ? "Favoritos" : RECENT.equals(bucket) ? "Recentes" : Channels.bucket(bucket).label;
        title.setText(category);
        count.setText(list.size() + (list.size() == 1 ? " canal" : " canais"));
        boolean open = "abertos".equals(bucket);
        footer.setText(touch ? open ? "" : "Segure o canal para favoritar e ver versões"
                : open ? "OK abre a emissora    ·    0–9 vai ao canal" : "OK assiste    ·    Segure OK para favoritar e ver versões");
        adapter.notifyDataSetChanged();
        channelList.scrollToPosition(Math.max(0, Math.min(rememberedChannel, list.size() - 1)));
        if (list.isEmpty()) {
            status.setText(FAV.equals(bucket) ? (touch ? "Nenhum favorito ainda.\nSegure um canal e escolha Adicionar aos favoritos." : "Nenhum favorito ainda.\nNa linha do canal, segure OK e escolha Adicionar aos favoritos.")
                    : RECENT.equals(bucket) ? "Os canais que você assistir aparecem aqui." : "Nenhum canal nesta categoria.");
            status.setVisibility(View.VISIBLE);
        } else {
            status.setVisibility(View.GONE);
            int position = Math.max(0, Math.min(rememberedChannel, list.size() - 1));
            Channels.Channel ch = list.get(position);
            preview.show(playable(ch), ch.logo, false, null);
        }
    }

    private int entryCount() { return network != null && networkRegion == null ? regions.size() : shown.size(); }

    private void focusChannels() {
        if (entryCount() > 0) channelList.focusPosition(rememberedChannel);
    }

    private void openNetwork(Channels.Channel channel, int position) {
        network = channel;
        networkRegion = null;
        rememberedNetwork = position;
        rememberedChannel = 0;
        regionStates = Channels.macroRegions(channel);
        regions = new ArrayList<>(regionStates.keySet());
        affiliates.clear();
        String preferred = Channels.region(a);
        for (int i = 0; i < regions.size(); i++) {
            if (regions.get(i).equals(Channels.macroRegion(preferred))) { rememberedChannel = i; break; }
        }
        showList();
        focusChannels();
    }

    private List<Channels.Channel> inRegion(String region) {
        List<Channels.Channel> list = affiliates.get(region);
        if (list == null) {
            list = new ArrayList<>();
            for (String uf : regionStates.get(region)) list.addAll(Channels.regionalAffiliates(network, uf));
            affiliates.put(region, list);
        }
        return list;
    }

    /** A região abre já na afiliada do estado escolhido em Organizar canais. */
    private void openRegion(int position) {
        rememberedRegion = position;
        networkRegion = regions.get(position);
        String home = Channels.region(a);
        List<Channels.Channel> list = inRegion(networkRegion);
        rememberedChannel = 0;
        for (int i = list.size() - 1; i > 0; i--) if (TextUtils.equals(list.get(i).variants.get(0).uf, home)) rememberedChannel = i;
        showList();
        focusChannels();
    }

    boolean backFromList(View focus) {
        return HomeActivity.isInside(focus, channelList) && backInList();
    }

    private boolean backInList() {
        if (network == null) return false;
        if (networkRegion != null) { networkRegion = null; rememberedChannel = rememberedRegion; }
        else { network = null; rememberedChannel = rememberedNetwork; }
        showList();
        focusChannels();
        return true;
    }

    private Item playable(Channels.Channel channel) {
        return networkRegion == null ? Channels.asItem(a, channel) : Channels.asItem(channel, Channels.pick(a, channel, channel.variants.get(0).uf));
    }

    // ---------------------------------------------------------------- reprodução

    void play(List<Channels.Channel> list, int index, Item forced) {
        preview.clear();
        List<PlayQueue.Entry> q = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Item it = i == index && forced != null ? forced : playable(list.get(i));
            q.add(PlayQueue.Entry.live(it));
        }
        PlayQueue.set(q, index);
        a.startActivity(new Intent(a, VideoActivity.class));
    }

    private void toggleFavorite(Channels.Channel ch) {
        boolean on = Channels.toggleFavorite(a, ch);
        Toast.makeText(a, on ? ch.name + " nos favoritos" : ch.name + " saiu dos favoritos", Toast.LENGTH_SHORT).show();
        int pos = shown.indexOf(ch);
        updateCategoryCounts();
        if (FAV.equals(bucket) && !on) { showList(); focusChannels(); }
        else if (pos >= 0) adapter.notifyItemChanged(pos);
    }

    private void updateCategoryCounts() {
        for (int i = 0; i < cats.getChildCount(); i++) {
            LinearLayout row = (LinearLayout) cats.getChildAt(i);
            Object tag = row.getTag();
            if (FAV.equals(tag) || RECENT.equals(tag)) ((TextView) row.getChildAt(2)).setText(String.valueOf(channelsOf((String) tag).size()));
        }
    }

    private final class ChannelAdapter extends RecyclerView.Adapter<ChannelAdapter.Holder> {
        ChannelAdapter() { setHasStableIds(true); } // refazer a lista na volta do player mantém o foco na mesma linha

        @Override public long getItemId(int position) {
            return (network != null && networkRegion == null ? regions.get(position) : shown.get(position).variants.get(0).item.id).hashCode();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ChannelListRow row;
            Holder(ChannelListRow row) { super(row); this.row = row; }
        }

        @NonNull @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ChannelListRow row = new ChannelListRow(a);
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(Ui.MATCH, Ui.tap(a, 50));
            params.bottomMargin = Ui.dp(a, 6);
            row.setLayoutParams(params);
            Holder holder = new Holder(row);
            row.setOnClickListener(v -> {
                int position = holder.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return;
                if (network != null && networkRegion == null) { openRegion(position); return; }
                Channels.Channel channel = shown.get(position);
                if (network == null && "abertos".equals(bucket) && channel.broadcaster)
                    openNetwork(channel, position);
                else play(shown, position, null);
            });
            row.setOnLongClickListener(v -> {
                int p = holder.getBindingAdapterPosition();
                if (p == RecyclerView.NO_POSITION || (network != null && networkRegion == null)) return false;
                List<Channels.Channel> active = shown;
                Channels.Channel target = active.get(p);
                List<Channels.Variant> versions = networkRegion == null ? target.inRegion(Channels.region(a)) : target.variants;
                ChannelDialogs.versions(a, target, versions, playable(target).id, () -> toggleFavorite(target), version -> {
                    Channels.prefs(a).setChannelQuality(target.key, version.quality.isEmpty() ? "HD" : version.quality);
                    notifyItemChanged(p);
                    play(active, p, Channels.asItem(target, version));
                });
                return true;
            });
            row.setOnFocusChangeListener((v, focused) -> {
                if (focused) showFocused(holder, holder.getBindingAdapterPosition());
                else preview.clearFor(holder.row);
            });
            row.setOnKeyListener((v, code, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                int p = holder.getBindingAdapterPosition();
                if (p == RecyclerView.NO_POSITION) return false;
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                    if (!backInList()) focusActiveCategory();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_UP && p == 0 && focusActiveChip()) return true;
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT && network != null && networkRegion == null) {
                    openRegion(p);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT && network == null && "abertos".equals(bucket) && shown.get(p).broadcaster) {
                    openNetwork(shown.get(p), p);
                    return true;
                }
                if (network != null && networkRegion == null) return false;
                if (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_BOOKMARK || code == KeyEvent.KEYCODE_PROG_YELLOW) {
                    toggleFavorite(shown.get(p));
                    return true;
                }
                if (code == KeyEvent.KEYCODE_INFO || code == KeyEvent.KEYCODE_PROG_BLUE) return row.performLongClick();
                return false;
            });
            return holder;
        }

        private void showFocused(Holder holder, int position) {
            if (position == RecyclerView.NO_POSITION || position >= entryCount()) return;
            rememberedChannel = position;
            if (network != null && networkRegion == null) {
                String region = regions.get(position);
                preview.region(network.name, region, regionStates.get(region), inRegion(region), network.logo, holder.row);
            } else {
                Channels.Channel ch = shown.get(position);
                preview.show(playable(ch), ch.logo, !Channels.ADULT.equals(ch.bucket), holder.row);
            }
        }

        @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
            if (network != null && networkRegion == null) {
                String region = regions.get(position);
                holder.row.bindRegion(region, TextUtils.join(" · ", regionStates.get(region)),
                        inRegion(region).size(), Channels.bucket(network.bucket).color, network);
            } else {
                Channels.Channel ch = shown.get(position);
                Item item = playable(ch);
                int regionCount = network == null && "abertos".equals(bucket) && ch.broadcaster
                        ? Channels.macroRegions(ch).size() : 0;
                String subtitle = regionCount > 0
                        ? regionCount + (regionCount == 1 ? " região ›" : " regiões ›")
                        : (item.subtitle == null ? "Ao vivo" : item.subtitle);
                holder.row.bind(ch, item, Channels.isFavorite(a, ch), subtitle);
            }
            if (holder.row.hasFocus()) showFocused(holder, position);
        }

        @Override public int getItemCount() { return entryCount(); }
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

    @Override
    public void focusDefault() {
        if (entryCount() > 0) focusChannels();
        else focusActiveCategory();
    }

    @Override
    public boolean onBack() {
        if (backInList()) return true;
        View f = a.getCurrentFocus();
        if (f != null && HomeActivity.isInside(f, channelList)) { focusActiveCategory(); return true; }
        return false;
    }

    @Override
    public void onResume() {
        if (lineup == null) return;
        // Recentes e favoritos mudam depois de assistir.
        updateCategoryCounts();
        if (RECENT.equals(bucket) || FAV.equals(bucket)) { boolean had = channelList.hasFocus(); showList(); if (had) focusChannels(); }
        else adapter.notifyDataSetChanged();
    }

    void onHide() {
        ui.removeCallbacks(pendingSelect);
        if (Channels.ADULT.equals(bucket)) select(firstBucket(), true);
        preview.clear();
    }

    @Override
    public void onDestroy() {
        if (Channels.ADULT.equals(bucket)) Store.setAdultUnlocked(false);
        token++;
        ui.removeCallbacksAndMessages(null);
        preview.dispose();
    }
}
