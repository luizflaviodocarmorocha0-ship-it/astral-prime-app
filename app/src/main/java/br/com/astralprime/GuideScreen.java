package br.com.astralprime;

import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Canais com guia de programação: filtros (Todos, Favoritos, Abertos, Esportes, Notícias e
 * categorias), canal à esquerda e programas posicionados pelo horário, com a linha do "agora".
 */
public class GuideScreen implements Screen {

    private final HomeActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final LinearLayout root, chips;
    private final TextView subtitle, status;
    private final TvRecyclerView list;
    private final GuideViews.Ruler ruler;
    private final GuideViews.NowLine nowLine;
    private final ProgressBar progress;
    private final Adapter adapter = new Adapter();
    private final int cellW, gapW, rowH;

    private Catalog.Section section;
    private List<Item> channels = new ArrayList<>();
    private final Map<String, Integer> positionOf = new HashMap<>();
    private String filter = Catalog.F_ALL;
    private String categoryFilter; // id de categoria escolhida no seletor
    private long winStart;
    private boolean loading;
    private int token;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            updateClock();
            long ws = GuideViews.windowStart(System.currentTimeMillis());
            if (ws != winStart && !list.hasFocus()) { winStart = ws; applyWindow(); adapter.notifyDataSetChanged(); }
            nowLine.invalidate();
            ui.postDelayed(this, 30000);
        }
    };

    public GuideScreen(HomeActivity a) {
        this.a = a;
        cellW = Ui.dp(a, 176);
        gapW = Ui.dp(a, 6);
        rowH = Ui.dp(a, 54);

        root = Ui.column(a);
        root.setPadding(Ui.dp(a, 28), Ui.dp(a, 20), Ui.dp(a, 24), 0);

        LinearLayout header = Ui.row(a);
        LinearLayout titles = Ui.column(a);
        titles.addView(Ui.display(a, "Canais", 34));
        subtitle = Ui.text(a, "", 13, Ui.MUTED, Ui.MEDIUM);
        titles.addView(subtitle);
        Ui.margins(subtitle, 0, Ui.dp(a, 4), 0, 0);
        header.addView(titles, Ui.lp(0, Ui.WRAP, 1f));
        chips = Ui.row(a);
        header.addView(chips, Ui.lp(Ui.WRAP, Ui.WRAP));
        root.addView(header, Ui.lp(Ui.MATCH, Ui.WRAP));

        FrameLayout body = new FrameLayout(a);
        LinearLayout grid = Ui.column(a);
        LinearLayout rulerRow = Ui.row(a);
        rulerRow.addView(new View(a), Ui.lp(cellW + gapW, Ui.dp(a, 26)));
        ruler = new GuideViews.Ruler(a);
        rulerRow.addView(ruler, Ui.lp(0, Ui.dp(a, 26), 1f));
        grid.addView(rulerRow, Ui.lp(Ui.MATCH, Ui.WRAP));
        list = new TvRecyclerView(a);
        list.setLayoutManager(new LinearLayoutManager(a));
        list.setAllowUpExit(true);
        list.setBlockRight(true);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(a, 24));
        list.setAdapter(adapter);
        grid.addView(list, Ui.lp(Ui.MATCH, 0, 1f));
        body.addView(grid, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));

        nowLine = new GuideViews.NowLine(a);
        FrameLayout.LayoutParams np = Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP);
        np.leftMargin = cellW + gapW;
        np.topMargin = Ui.dp(a, 12);
        body.addView(nowLine, np);

        progress = new ProgressBar(a);
        body.addView(progress, Ui.flp(Ui.dp(a, 40), Ui.dp(a, 40), Gravity.CENTER));
        status = Ui.text(a, "", 16, Ui.MUTED, Ui.MEDIUM);
        status.setGravity(Gravity.CENTER);
        status.setVisibility(View.GONE);
        body.addView(status, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        LinearLayout.LayoutParams bp = Ui.lp(Ui.MATCH, 0, 1f);
        bp.topMargin = Ui.dp(a, 14);
        root.addView(body, bp);

        String[][] f = {{"Todos", Catalog.F_ALL}, {"Favoritos", Catalog.F_FAV}, {"Abertos", Catalog.F_OPEN}, {"Esportes", Catalog.F_SPORTS}, {"Notícias", Catalog.F_NEWS}, {"Categorias ▾", "cat"}};
        for (String[] x : f) {
            TextView c = Ui.chip(a, x[0]);
            c.setTag(x[1]);
            c.setOnClickListener(v -> {
                if ("cat".equals(x[1])) pickCategory(); else { categoryFilter = null; setFilter(x[1], true); }
            });
            chips.addView(c);
        }
        winStart = GuideViews.windowStart(System.currentTimeMillis());
        applyWindow();
    }

    private void applyWindow() {
        ruler.start = winStart;
        nowLine.start = winStart;
        ruler.invalidate();
        nowLine.invalidate();
    }

    private void updateClock() {
        String hora = new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date());
        subtitle.setText(channels.size() + " canais · Hoje, " + hora);
    }

    @Override public View view() { return root; }

    @Override
    public void onShow() {
        ui.removeCallbacks(tick);
        ui.post(tick);
        if (section == null && !loading) load();
    }

    private void load() {
        loading = true;
        progress.setVisibility(View.VISIBLE);
        status.setVisibility(View.GONE);
        final int t = ++token;
        new Thread(() -> {
            try {
                Catalog.Section s = Catalog.load("live");
                a.runOnUiThread(() -> {
                    if (t != token || a.isFinishing()) return;
                    loading = false;
                    section = s;
                    progress.setVisibility(View.GONE);
                    setFilter(Catalog.F_ALL, false);
                });
            } catch (Api.ApiException e) {
                a.runOnUiThread(() -> { loading = false; progress.setVisibility(View.GONE); a.handleApiError(e, status); });
            }
        }).start();
    }

    private Set<String> favoriteKeys() {
        Set<String> out = new HashSet<>();
        for (Item it : Store.favorites(a, "live")) out.add(it.key());
        return out;
    }

    private void setFilter(String f, boolean focusList) {
        if (section == null) return;
        filter = f;
        List<Item> l;
        if (categoryFilter != null) l = section.items(categoryFilter);
        else l = Catalog.filterLive(section, f, favoriteKeys());
        for (int i = 0; i < chips.getChildCount(); i++) {
            Object tag = chips.getChildAt(i).getTag();
            chips.getChildAt(i).setActivated(categoryFilter != null ? "cat".equals(tag) : f.equals(tag));
        }
        channels = l;
        positionOf.clear();
        for (int i = 0; i < l.size(); i++) positionOf.put(l.get(i).id, i);
        list.resetFocusMemory();
        adapter.notifyDataSetChanged();
        list.scrollToPosition(0);
        updateClock();
        if (l.isEmpty()) {
            status.setText(Catalog.F_FAV.equals(f) && categoryFilter == null
                    ? "Nenhum favorito ainda.\nNo guia, aperte MENU (ou segure OK) num canal para favoritar."
                    : "Nenhum canal neste filtro.");
            status.setVisibility(View.VISIBLE);
        } else {
            status.setVisibility(View.GONE);
            if (focusList) list.post(() -> list.focusPosition(0));
        }
    }

    private void pickCategory() {
        if (section == null) return;
        List<Category> cats = new ArrayList<>(section.categories);
        if (Store.adultUnlocked()) cats.addAll(section.adult);
        String[] names = new String[cats.size()];
        for (int i = 0; i < cats.size(); i++) names[i] = cats.get(i).name + "  (" + section.items(cats.get(i).id).size() + ")";
        new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Categorias de canais")
                .setItems(names, (d, w) -> { categoryFilter = cats.get(w).id; setFilter(filter, true); })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void play(int pos) {
        if (pos < 0 || pos >= channels.size()) return;
        Nav.open(a, channels.get(pos), channels, pos);
    }

    private void toggleFavorite(int pos) {
        if (pos < 0 || pos >= channels.size()) return;
        Item it = channels.get(pos);
        boolean on = Store.toggleFavorite(a, it);
        Toast.makeText(a, on ? "★ " + it.name + " nos favoritos" : it.name + " saiu dos favoritos", Toast.LENGTH_SHORT).show();
        adapter.notifyItemChanged(pos);
    }

    @Override
    public void focusDefault() {
        if (!channels.isEmpty()) list.focusPosition(list.lastFocusedPosition());
        else if (chips.getChildCount() > 0) chips.getChildAt(0).requestFocus();
    }

    @Override
    public boolean onBack() {
        View f = a.getCurrentFocus();
        if (f != null && HomeActivity.isInside(f, list)) {
            for (int i = 0; i < chips.getChildCount(); i++) if (chips.getChildAt(i).isActivated()) { chips.getChildAt(i).requestFocus(); return true; }
        }
        return false;
    }

    @Override public void onResume() { if (section != null && Catalog.F_FAV.equals(filter) && categoryFilter == null && !list.hasFocus()) setFilter(filter, false); }

    @Override public void onDestroy() { ui.removeCallbacksAndMessages(null); token++; }

    // ---------- Linhas ----------

    class Adapter extends RecyclerView.Adapter<Adapter.VH> {
        class VH extends RecyclerView.ViewHolder {
            final LinearLayout cell;
            final TextView num, name, star;
            final ImageView logo;
            final GuideViews.ProgramRow programs;
            String boundId;
            VH(LinearLayout v, LinearLayout cell, TextView num, TextView name, TextView star, ImageView logo, GuideViews.ProgramRow programs) {
                super(v); this.cell = cell; this.num = num; this.name = name; this.star = star; this.logo = logo; this.programs = programs;
            }
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout row = Ui.row(a);
            RecyclerView.LayoutParams rp = new RecyclerView.LayoutParams(Ui.MATCH, rowH);
            rp.bottomMargin = Ui.dp(a, 6);
            row.setLayoutParams(rp);
            row.setClipChildren(false);

            LinearLayout cell = Ui.row(a);
            float r = Ui.dp(a, 8);
            cell.setBackground(Ui.states(Ui.round(0xFF2A2350, r, Ui.GOLD, Ui.dp(a, 2)), Ui.round(0xFF2A2350, r, 0xFF6C5BD0, Ui.dp(a, 2)), Ui.round(Ui.SURFACE, r)));
            cell.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), 0);
            cell.setFocusable(true);
            cell.setClickable(true);
            cell.setLongClickable(true);
            ImageView logo = new ImageView(a);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logo.setBackground(Ui.round(0xFF24305A, Ui.dp(a, 6)));
            int lp = Ui.dp(a, 3);
            logo.setPadding(lp, lp, lp, lp);
            cell.addView(logo, Ui.lp(Ui.dp(a, 38), Ui.dp(a, 38)));
            LinearLayout txt = Ui.column(a);
            TextView num = Ui.text(a, "", 10, Ui.MUTED, Ui.BOLD);
            TextView name = Ui.text(a, "", 13, Ui.TEXT, Ui.BOLD);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            txt.addView(num);
            txt.addView(name);
            Ui.margins(name, 0, Ui.dp(a, 2), 0, 0);
            LinearLayout.LayoutParams tp = Ui.lp(0, Ui.WRAP, 1f);
            tp.leftMargin = Ui.dp(a, 8);
            cell.addView(txt, tp);
            TextView star = Ui.text(a, "★", 13, Ui.GOLD, Ui.BOLD);
            cell.addView(star);
            row.addView(cell, Ui.lp(cellW, Ui.MATCH));

            GuideViews.ProgramRow programs = new GuideViews.ProgramRow(a);
            LinearLayout.LayoutParams pp = Ui.lp(0, Ui.MATCH, 1f);
            pp.leftMargin = gapW;
            row.addView(programs, pp);

            VH vh = new VH(row, cell, num, name, star, logo, programs);
            cell.setOnClickListener(v -> play(vh.getBindingAdapterPosition()));
            cell.setOnLongClickListener(v -> { toggleFavorite(vh.getBindingAdapterPosition()); return true; });
            cell.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_MENU) { toggleFavorite(vh.getBindingAdapterPosition()); return true; }
                return false;
            });
            return vh;
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Item it = channels.get(position);
            h.boundId = it.id;
            h.num.setText(it.num != null ? it.num : String.valueOf(position + 1));
            h.name.setText(it.name);
            h.cell.setContentDescription("Canal " + h.num.getText() + ", " + it.name);
            h.star.setVisibility(Store.isFavorite(a, "live", it.id) ? View.VISIBLE : View.GONE);
            h.cell.setActivated(false);
            ImageLoader.load(h.logo, it.image, Ui.dp(a, 38), R.drawable.placeholder_poster, true);
            h.programs.start = winStart;
            List<Epg.Program> cached = Epg.cached(it.id);
            if (cached != null) fill(h, it, cached);
            else {
                fill(h, it, null);
                Epg.load(it.id, (id, programs) -> { if (id.equals(h.boundId)) fill(h, it, programs); });
            }
        }

        /** Monta os blocos; null = carregando, lista vazia = origem sem grade. */
        private void fill(VH h, Item it, List<Epg.Program> programs) {
            boolean hadFocus = h.programs.hasFocus();
            h.programs.removeAllViews();
            long now = System.currentTimeMillis();
            long end = winStart + GuideViews.SPAN;
            int added = 0;
            if (programs != null) {
                for (Epg.Program p : programs) {
                    if (p.end <= winStart || p.start >= end) continue;
                    h.programs.addView(block(h, p.title, Epg.hhmm(p.start) + " – " + Epg.hhmm(p.end), p.start, p.end, p.isNow(now)));
                    added++;
                }
            }
            if (added == 0) {
                String label = programs == null ? "Carregando programação…" : "Programação não informada pelo canal";
                h.programs.addView(block(h, it.name, label, winStart, end, false));
            }
            h.programs.requestLayout();
            if (hadFocus) {
                // A grade chegou com o foco no bloco provisório: mantém o foco no programa de agora.
                View target = h.programs.getChildAt(0);
                for (int i = 0; i < h.programs.getChildCount(); i++) {
                    long[] t = (long[]) h.programs.getChildAt(i).getTag();
                    if (t[0] <= now && now < t[1]) { target = h.programs.getChildAt(i); break; }
                }
                if (target != null) target.requestFocus();
            }
        }

        private View block(VH h, String title, String time, long start, long end, boolean now) {
            LinearLayout b = Ui.column(a);
            b.setGravity(Gravity.CENTER_VERTICAL);
            float r = Ui.dp(a, 7);
            b.setBackground(Ui.states(Ui.round(Ui.GOLD, r, 0xFFFFE6A6, Ui.dp(a, 2)), null, Ui.round(now ? 0xFF2B2557 : Ui.SURFACE2, r)));
            b.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 8), 0);
            b.setFocusable(true);
            b.setClickable(true);
            b.setLongClickable(true);
            b.setTag(new long[]{start, end});
            TextView t = Ui.text(a, title, 13, Ui.TEXT, Ui.BOLD);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setTextColor(Ui.textStates(Ui.INK, Ui.TEXT, Ui.TEXT));
            t.setDuplicateParentStateEnabled(true);
            TextView s = Ui.text(a, time, 11, Ui.MUTED, Ui.MEDIUM);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            s.setTextColor(Ui.textStates(0xFF5A4512, Ui.MUTED, Ui.MUTED));
            s.setDuplicateParentStateEnabled(true);
            b.addView(t);
            b.addView(s);
            Ui.margins(s, 0, Ui.dp(a, 3), 0, 0);
            b.setContentDescription(title + ", " + time);
            b.setOnFocusChangeListener((v, has) -> h.cell.setActivated(has));
            b.setOnClickListener(v -> play(h.getBindingAdapterPosition()));
            b.setOnLongClickListener(v -> { toggleFavorite(h.getBindingAdapterPosition()); return true; });
            b.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_MENU) { toggleFavorite(h.getBindingAdapterPosition()); return true; }
                return false;
            });
            return b;
        }

        @Override public int getItemCount() { return channels.size(); }
    }
}
