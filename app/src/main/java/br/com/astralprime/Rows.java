package br.com.astralprime;

import android.content.Context;
import android.graphics.Rect;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lista vertical de prateleiras horizontais (estilo TV). A linha focada sobe para o topo da área
 * e cada prateleira lembra o último cartão focado.
 */
public class Rows extends RecyclerView {

    public interface Listener {
        void onFocus(Item it);
        void onClick(Item it, List<Item> row, int index);
    }

    public static final class Row {
        public final String title;
        public final List<Item> items;
        public final boolean wide; // canais: cartão largo com logo
        public String logo;        // logo da plataforma antes do título
        public boolean ranked;     // Top 10: número grande ao lado do pôster
        public String kicker;      // texto pequeno acima do título
        boolean subtitled;
        public Row(String title, List<Item> items, boolean wide) { this.title = title; this.items = items; this.wide = wide; }
        public Row logo(String l) { logo = l; return this; }
        public Row ranked() { ranked = true; return this; }
        Row subtitled() { subtitled = true; return this; }
    }

    private final List<Row> rows = new ArrayList<>();
    private final Map<Integer, Integer> memory = new HashMap<>();
    private Listener listener;
    private final Adapter adapter = new Adapter();
    private PlatformTheme theme = PlatformTheme.ASTRAL;
    private boolean compact;

    public Rows(Context c) {
        super(c);
        setLayoutManager(new LinearLayoutManager(c) {
            @Override
            public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child, @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
                int dy = child.getTop() - parent.getPaddingTop();
                if (dy == 0) return false;
                if (immediate) parent.scrollBy(0, dy); else parent.smoothScrollBy(0, dy);
                return true;
            }
        });
        setItemAnimator(null);
        setClipToPadding(false);
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        setAdapter(adapter);
    }

    public void setListener(Listener l) { listener = l; }
    void setCompact(boolean compact) { this.compact = compact; }

    /** Troca o visual dos cartões (cantos, foco, Top 10) e recria as prateleiras com ele. */
    public void setTheme(PlatformTheme t) {
        PlatformTheme n = t == null ? PlatformTheme.ASTRAL : t;
        if (n == theme) return;
        theme = n;
        setAdapter(null);
        getRecycledViewPool().clear();
        setAdapter(adapter);
    }

    public void setRows(List<Row> list) {
        rows.clear();
        for (Row r : list) if (r.items != null && !r.items.isEmpty()) rows.add(r);
        memory.clear();
        adapter.notifyDataSetChanged();
        scrollToPosition(0);
    }

    public int rowCount() { return rows.size(); }

    void appendNewRows(List<Row> additions) {
        java.util.Set<String> titles = new java.util.HashSet<>();
        for (Row row : rows) titles.add(row.title);
        List<Row> newRows = new ArrayList<>();
        for (Row row : additions) if (!row.items.isEmpty() && titles.add(row.title)) newRows.add(row);
        if (newRows.isEmpty()) return;
        int start = 0;
        while (start < rows.size() && !rows.get(start).subtitled) start++;
        for (int i = rows.size() - 1; i >= start; i--) {
            Integer remembered = memory.remove(i);
            if (remembered != null) memory.put(i + newRows.size(), remembered);
        }
        rows.addAll(start, newRows);
        adapter.notifyItemRangeInserted(start, newRows.size());
        adapter.notifyItemRangeChanged(start + newRows.size(), rows.size() - start - newRows.size());
    }

    /** Foca o primeiro cartão da primeira linha (ou da linha lembrada). */
    public void focusFirst() {
        if (rows.isEmpty()) return;
        scrollToPosition(0);
        post(() -> {
            ViewHolder vh = findViewHolderForAdapterPosition(0);
            if (vh instanceof Adapter.RowVH) ((Adapter.RowVH) vh).list.focusPosition(memoryOf(0));
            else requestFocus();
        });
    }

    private int memoryOf(int row) { Integer m = memory.get(row); return m == null ? 0 : m; }

    class Adapter extends RecyclerView.Adapter<Adapter.RowVH> {
        class RowVH extends ViewHolder {
            final TextView title;
            final ImageView logo;
            final TvRecyclerView list;
            final Cards cards = new Cards();
            RowVH(LinearLayout v, TextView t, ImageView lg, TvRecyclerView l) { super(v); title = t; logo = lg; list = l; }
        }

        @NonNull @Override
        public RowVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            LinearLayout v = Ui.column(c);
            v.setLayoutParams(new RecyclerView.LayoutParams(Ui.MATCH, Ui.WRAP));
            v.setPadding(0, 0, 0, Ui.dp(c, 14));
            LinearLayout head = Ui.row(c);
            head.setPadding(Ui.dp(c, 4), 0, 0, Ui.dp(c, 8));
            ImageView lg = new ImageView(c);
            lg.setScaleType(ImageView.ScaleType.FIT_START);
            lg.setAdjustViewBounds(true);
            head.addView(lg, Ui.lp(Ui.WRAP, Ui.dp(c, 20)));
            Ui.margins(lg, 0, 0, Ui.dp(c, 10), 0);
            TextView t = Ui.display(c, "", 17);
            t.setSingleLine(true);
            head.addView(t);
            v.addView(head);
            TvRecyclerView l = new TvRecyclerView(c);
            l.setLayoutManager(new LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false));
            l.setAllowVerticalExit(true);
            l.setClipToPadding(false);
            l.setClipChildren(false);
            l.setPadding(Ui.dp(c, 4), Ui.dp(c, 6), Ui.dp(c, 40), Ui.dp(c, 6));
            v.addView(l, Ui.lp(Ui.MATCH, Ui.WRAP));
            RowVH vh = new RowVH(v, t, lg, l);
            l.setAdapter(vh.cards);
            return vh;
        }

        @Override
        public void onBindViewHolder(@NonNull RowVH h, int position) {
            Row r = rows.get(position);
            h.title.setText(theme.upper ? r.title.toUpperCase(java.util.Locale.ROOT) : r.title);
            h.title.setTypeface(theme.titleFace);
            h.title.setTextSize(theme.upper ? 17 : 18);
            h.title.setTextColor(r.ranked && theme.isDefault() ? Ui.GOLD : theme.title);
            h.logo.setVisibility(r.logo == null ? View.GONE : View.VISIBLE);
            if (r.logo != null) ImageLoader.load(h.logo, r.logo, Ui.dp(h.itemView.getContext(), 100), android.R.color.transparent, true);
            h.cards.bind(r, position);
            h.list.setFocusMemory(memoryOf(position));
            h.list.scrollToPosition(memoryOf(position));
        }

        @Override public int getItemCount() { return rows.size(); }
    }

    /** Cartões de uma prateleira. */
    class Cards extends RecyclerView.Adapter<Cards.VH> {
        Row row;
        int rowIndex;

        void bind(Row r, int index) { row = r; rowIndex = index; notifyDataSetChanged(); }

        class VH extends ViewHolder {
            final ImageView image, badge;
            final TextView label, rank;
            final View bar;
            final FrameLayout barTrack;
            VH(FrameLayout v, ImageView i, TextView l, FrameLayout track, View b, ImageView bd, TextView rk) { super(v); image = i; label = l; barTrack = track; bar = b; badge = bd; rank = rk; }
        }

        @Override public int getItemViewType(int position) { return row != null && row.wide ? 1 : row != null && row.ranked ? 3 : 2; }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            boolean wide = viewType == 1, ranked = viewType == 3;
            float sc = wide ? 1f : compact ? 0.78f : theme.scale;
            int w = Ui.dp(c, (wide ? 176 : 118) * sc), h = Ui.dp(c, (wide ? 100 : 177) * sc);
            FrameLayout outer = null;
            TextView rank = null;
            float r = Ui.dp(c, theme.radiusDp);
            if (ranked) {
                // Top 10: número vazado à esquerda e o pôster por cima da borda dele.
                outer = new FrameLayout(c);
                RecyclerView.LayoutParams op = new RecyclerView.LayoutParams(w + Ui.dp(c, compact ? 27 : 62), h);
                op.rightMargin = Ui.dp(c, 8);
                outer.setLayoutParams(op);
                outer.setFocusable(true);
                outer.setClickable(true);
                outer.setClipChildren(false);
                rank = new Ui.OutlineText(c, theme.rankStroke, theme.isDefault() ? Ui.BG : theme.rankFill);
                rank.setTypeface(Ui.DISPLAY);
                rank.setTextSize((compact ? 62 : 118) * sc);
                rank.setIncludeFontPadding(false);
                rank.setGravity(Gravity.BOTTOM | Gravity.START);
                rank.setLetterSpacing(-0.08f);
                outer.addView(rank, Ui.flp(Ui.WRAP, Ui.MATCH, Gravity.START | Gravity.BOTTOM));
            }
            FrameLayout card = new FrameLayout(c);
            if (ranked) {
                outer.addView(card, Ui.flp(w, h, Gravity.END));
                card.setDuplicateParentStateEnabled(true);
            } else {
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(w, h);
                lp.rightMargin = Ui.dp(c, compact ? 9 : 12);
                card.setLayoutParams(lp);
                card.setFocusable(true);
                card.setClickable(true);
            }
            int cardBg = theme.isDefault() ? Ui.SURFACE2 : 0xFF202026;
            int ring = theme.isDefault() ? Ui.GOLD : "Netflix".equals(theme.label) ? Ui.TEXT : theme.accent;
            card.setBackground(Ui.states(Ui.round(cardBg, r, ring, Ui.dp(c, 3)), null,
                    theme.isDefault() ? Ui.round(cardBg, r, Ui.STROKE, Ui.dp(c, 1)) : Ui.round(cardBg, r)));
            int pad = Ui.dp(c, 3);
            card.setPadding(pad, pad, pad, pad);
            card.setClipToOutline(true);

            ImageView img = new ImageView(c);
            img.setScaleType(wide ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
            int ip = wide ? Ui.dp(c, 16) : 0;
            img.setPadding(ip, ip, ip, Ui.dp(c, wide ? 26 : 0));
            card.addView(img, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));

            TextView label = Ui.text(c, "", wide ? 12 : 13, Ui.TEXT, Ui.BOLD);
            label.setMaxLines(wide ? 1 : 3);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(wide ? Gravity.CENTER : Gravity.BOTTOM | Gravity.START);
            int lpad = Ui.dp(c, 8);
            label.setPadding(lpad, lpad, lpad, lpad);
            card.addView(label, Ui.flp(Ui.MATCH, wide ? Ui.WRAP : Ui.MATCH, Gravity.BOTTOM));

            FrameLayout track = new FrameLayout(c);
            track.setBackgroundColor(0x66FFFFFF);
            View bar = new View(c);
            bar.setBackgroundColor(theme.accent);
            track.addView(bar, new FrameLayout.LayoutParams(0, Ui.MATCH));
            card.addView(track, Ui.flp(Ui.MATCH, Ui.dp(c, 4), Gravity.BOTTOM));

            ImageView badge = new ImageView(c);
            badge.setScaleType(ImageView.ScaleType.FIT_START);
            badge.setAdjustViewBounds(true);
            badge.setBackground(Ui.round(0xCC0A0918, Ui.dp(c, 4)));
            int bp = Ui.dp(c, 3);
            badge.setPadding(Ui.dp(c, 5), bp, Ui.dp(c, 5), bp);
            FrameLayout.LayoutParams blp = Ui.flp(Ui.WRAP, Ui.dp(c, compact ? 15 : 18), Gravity.TOP | Gravity.START);
            blp.setMargins(Ui.dp(c, 5), Ui.dp(c, 5), 0, 0);
            card.addView(badge, blp);

            View focusable = ranked ? outer : card;
            VH vh = new VH(ranked ? outer : card, img, label, track, bar, badge, rank);
            focusable.setOnFocusChangeListener((view, has) -> {
                view.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(120).start();
                view.setTranslationZ(has ? 12f : 0f);
                int p = vh.getBindingAdapterPosition();
                if (!has || p == NO_POSITION || row == null) return;
                memory.put(rowIndex, p);
                if (listener != null) listener.onFocus(row.items.get(p));
            });
            focusable.setOnClickListener(view -> {
                int p = vh.getBindingAdapterPosition();
                if (p != NO_POSITION && listener != null) listener.onClick(row.items.get(p), row.items, p);
            });
            return vh;
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Item it = row.items.get(position);
            Context c = h.itemView.getContext();
            boolean wide = row.wide;
            String name = it.subtitle != null ? it.name + " · " + it.subtitle : it.name;
            h.itemView.setContentDescription(it.rank > 0 ? "Top " + it.rank + ", " + name : name);
            if (h.rank != null) h.rank.setText(String.valueOf(it.rank > 0 ? it.rank : position + 1));
            h.badge.setVisibility(it.badge == null ? View.GONE : View.VISIBLE);
            if (it.badge != null) ImageLoader.load(h.badge, it.badge, Ui.dp(c, 60), android.R.color.transparent, true);
            h.label.setText(wide ? name : (it.image == null ? name : ""));
            ImageLoader.load(h.image, it.image, Ui.dp(c, wide ? 120 : compact ? 94 : 118 * theme.scale), R.drawable.placeholder_poster, wide);
            if (it.progress >= 0f) {
                h.barTrack.setVisibility(View.VISIBLE);
                h.barTrack.post(() -> {
                    ViewGroup.LayoutParams p = h.bar.getLayoutParams();
                    p.width = Math.round(h.barTrack.getWidth() * it.progress);
                    h.bar.setLayoutParams(p);
                });
            } else h.barTrack.setVisibility(View.GONE);
        }

        @Override public int getItemCount() { return row == null ? 0 : row.items.size(); }
    }
}
