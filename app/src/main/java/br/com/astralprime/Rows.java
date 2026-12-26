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
        public String note;        // texto discreto ao lado do título ("séries da plataforma")
        boolean subtitled, genre;
        public Row(String title, List<Item> items, boolean wide) { this.title = title; this.items = items; this.wide = wide; }
        public Row logo(String l) { logo = l; return this; }
        public Row ranked() { ranked = true; return this; }
        public Row note(String n) { note = n; return this; }
        Row subtitled() { subtitled = true; return this; }
        Row genre() { genre = true; return this; }
    }

    private final List<Row> rows = new ArrayList<>();
    private final Map<Integer, Integer> memory = new HashMap<>();
    private Listener listener;
    private final Adapter adapter = new Adapter();
    private PlatformTheme theme = PlatformTheme.ASTRAL;
    private boolean compact;
    private boolean fitPosters;
    private boolean platformBadges = true;
    private final Map<String, Long> rowIds = new HashMap<>();
    private long nextRowId;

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
        adapter.setHasStableIds(true);
        setAdapter(adapter);
    }

    /** Sem prateleiras (busca sem resultado) não recebe foco: ele sumia da tela. */
    @Override public void addFocusables(ArrayList<View> views, int direction, int focusableMode) {
        if (!rows.isEmpty()) super.addFocusables(views, direction, focusableMode);
    }

    static int compactArtworkWidth(Context context, boolean channel) {
        return Ui.dp(context, channel ? 120 : 94);
    }

    public void setListener(Listener l) { listener = l; }

    /** Avisa qual prateleira recebeu o foco (as salas recolhem o destaque abaixo da primeira). */
    public interface RowFocus { void onRow(int row); }
    private RowFocus rowFocus;
    private int focusedRow = -1;
    public void setRowFocus(RowFocus f) { rowFocus = f; }

    /** Para onde vai o "para cima" na primeira prateleira (chips das plataformas, relógio do teste). */
    public interface TopExit { boolean up(); }
    private TopExit topExit;
    private int pendingRow = -1;
    void setTopExit(TopExit exit) { topExit = exit; }

    /**
     * Cima/baixo sempre trocam de prateleira, uma por vez. Sem isso o Android procurava o "vizinho
     * de cima" pela geometria da tela: com uma prateleira por tela a anterior não está desenhada, e
     * ele escolhia o menu lateral (mais perto na diagonal) em vez dos chips ou da prateleira de cima.
     */
    @Override public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        int key = event.getKeyCode();
        boolean vertical = key == android.view.KeyEvent.KEYCODE_DPAD_UP || key == android.view.KeyEvent.KEYCODE_DPAD_DOWN;
        if (!vertical || !hasFocus() || focusedRow < 0 || rows.isEmpty()) return super.dispatchKeyEvent(event);
        if (event.getAction() != android.view.KeyEvent.ACTION_DOWN) return true;
        int from = pendingRow >= 0 ? pendingRow : focusedRow;
        int target = from + (key == android.view.KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
        if (target < 0) {
            if (topExit != null && topExit.up()) pendingRow = -1;
        } else if (target < rows.size()) {
            pendingRow = target;
            focusAt(target, memoryOf(target));
        }
        return true;
    }

    /** Volta à prateleira em que se estava (ou à primeira), no último cartão focado nela. */
    void focusCurrent() {
        if (rows.isEmpty()) return;
        int row = Math.max(0, Math.min(focusedRow, rows.size() - 1));
        focusAt(row, memoryOf(row));
    }

    /**
     * Prateleiras "uma por tela" (ou `count` por tela): cada prateleira ocupa exatamente a altura
     * disponível dividida por `count`, e a próxima começa rente à borda de baixo — nenhum título
     * da seguinte aparece. Os pôsteres são calculados para caber nessa altura.
     */
    private int fitRows, fitRowHeight, fitCardHeight;
    void setFitRows(int count) { fitRows = count; }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (fitRows <= 0 || h <= 0) return;
        Context c = getContext();
        int perRow = (h - getPaddingTop() - getPaddingBottom()) / fitRows;
        // Por prateleira: título (~28) + margem da lista (6) + sobra do número abaixo da capa (20).
        int card = Math.max(Ui.dp(c, 92), Math.min(Ui.dp(c, 162), perRow - Ui.dp(c, 54)));
        if (card == fitCardHeight && perRow == fitRowHeight) return;
        fitCardHeight = card;
        fitRowHeight = perRow;
        if (adapter.getItemCount() == 0) return; // ainda sem prateleiras: os cartões já nascem no tamanho novo
        // Fora da passada de layout: recria as prateleiras no tamanho novo e devolve o foco.
        post(() -> {
            boolean hadFocus = hasFocus();
            int row = focusedRow, pos = row >= 0 ? memoryOf(row) : 0;
            setAdapter(null);
            getRecycledViewPool().clear();
            setAdapter(adapter);
            if (hadFocus && row >= 0) focusAt(row, pos);
        });
    }

    /** Depois de mudar o recuo do topo, encosta a prateleira em foco no novo topo. */
    void alignFocusedRow() {
        if (focusedRow < 0 || !hasFocus()) return;
        LayoutManager lm = getLayoutManager();
        if (lm instanceof LinearLayoutManager) ((LinearLayoutManager) lm).scrollToPositionWithOffset(focusedRow, 0);
    }
    void setCompact(boolean compact) { this.compact = compact; }
    void setFitPosters(boolean fit) { fitPosters = fit; }
    void setPlatformBadges(boolean visible) { platformBadges = visible; }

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
        focusedRow = -1;
        pendingRow = -1;
        adapter.notifyDataSetChanged();
        scrollToPosition(0);
    }

    public int rowCount() { return rows.size(); }

    /**
     * Troca as prateleiras sem tirar o foco de quem está navegando: só as linhas que mudaram são
     * redesenhadas, e o cartão em foco volta ao lugar se o Android o tiver perdido no meio da troca
     * (antes o foco caía no primeiro item da tela, o chip "Todos").
     */
    void updateHome(List<Row> list) {
        int previous = rows.size();
        boolean hadFocus = hasFocus();
        int keepRow = hadFocus ? focusedRow : -1;
        int keepCard = keepRow >= 0 ? memoryOf(keepRow) : 0;
        List<Row> old = new ArrayList<>(rows);
        Map<String, Integer> remembered = new HashMap<>();
        for (int i = 0; i < rows.size(); i++) remembered.put(rows.get(i).title, memoryOf(i));
        rows.clear();
        memory.clear();
        for (Row row : list) if (!row.items.isEmpty()) {
            Integer position = remembered.get(row.title);
            if (position != null) memory.put(rows.size(), Math.min(position, row.items.size() - 1));
            rows.add(row);
        }
        if (old.size() == rows.size()) {
            for (int i = 0; i < rows.size(); i++) {
                Row before = old.get(i), now = rows.get(i);
                if (before == now || (i == keepRow && sameItems(before, now))) continue;
                adapter.notifyItemChanged(i);
            }
        } else adapter.notifyDataSetChanged();
        if (previous == 0) scrollToPosition(0);
        if (keepRow >= 0 && keepRow < rows.size()) {
            final int row = keepRow, card = Math.min(keepCard, rows.get(keepRow).items.size() - 1);
            post(() -> { if (!hasFocus() && isShown()) focusAt(row, card); });
        }
    }

    private static boolean sameItems(Row a, Row b) {
        if (a.items.size() != b.items.size() || !a.title.equals(b.title)) return false;
        for (int i = 0; i < a.items.size(); i++) if (!a.items.get(i).key().equals(b.items.get(i).key())) return false;
        return true;
    }

    /** Foca um cartão específico (linha, posição); a prateleira encosta no topo da área. */
    void focusAt(int row, int card) {
        if (row < 0 || row >= rows.size()) return;
        memory.put(row, Math.max(0, card));
        LayoutManager lm = getLayoutManager();
        if (lm instanceof LinearLayoutManager) ((LinearLayoutManager) lm).scrollToPositionWithOffset(row, 0);
        else scrollToPosition(row);
        focusWhenLaid(row, 3);
    }

    private void focusWhenLaid(int row, int tries) {
        post(() -> {
            ViewHolder vh = findViewHolderForAdapterPosition(row);
            if (vh instanceof Adapter.RowVH) ((Adapter.RowVH) vh).list.focusPosition(memoryOf(row));
            else if (tries > 0) focusWhenLaid(row, tries - 1);
            else pendingRow = -1;
        });
    }

    /** Foca o primeiro cartão da primeira linha (ou da linha lembrada). */
    public void focusFirst() {
        if (rows.isEmpty()) return;
        int first = 0;
        while (first < rows.size() && rows.get(first).items.isEmpty()) first++;
        if (first == rows.size()) return;
        final int position = first;
        scrollToPosition(position);
        post(() -> {
            ViewHolder vh = findViewHolderForAdapterPosition(position);
            if (vh instanceof Adapter.RowVH) ((Adapter.RowVH) vh).list.focusPosition(memoryOf(position));
            else requestFocus();
        });
    }

    private int memoryOf(int row) { Integer m = memory.get(row); return m == null ? 0 : m; }

    class Adapter extends RecyclerView.Adapter<Adapter.RowVH> {
        class RowVH extends ViewHolder {
            final TextView title, note;
            final ImageView logo;
            final TvRecyclerView list;
            final Cards cards = new Cards();
            RowVH(LinearLayout v, TextView t, TextView n, ImageView lg, TvRecyclerView l) {
                super(v); title = t; note = n; logo = lg; list = l;
            }
        }

        @NonNull @Override
        public RowVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            LinearLayout v = Ui.column(c);
            v.setLayoutParams(new RecyclerView.LayoutParams(Ui.MATCH, fitRowHeight > 0 ? fitRowHeight : Ui.WRAP));
            v.setPadding(0, 0, 0, fitRowHeight > 0 ? 0 : Ui.dp(c, 14));
            LinearLayout head = Ui.row(c);
            head.setPadding(Ui.dp(c, 4), 0, 0, Ui.dp(c, 8));
            ImageView lg = new ImageView(c);
            lg.setScaleType(ImageView.ScaleType.FIT_START);
            lg.setAdjustViewBounds(true);
            head.addView(lg, Ui.lp(Ui.WRAP, Ui.dp(c, 20)));
            Ui.margins(lg, 0, 0, Ui.dp(c, 10), 0);
            TextView t = Ui.heading(c, "", 16.5f);
            t.setLetterSpacing(0f);
            t.setSingleLine(true);
            head.setGravity(Gravity.BOTTOM);
            head.addView(t);
            TextView n = Ui.text(c, "", 13, Ui.MUTED, Ui.MEDIUM);
            n.setSingleLine(true);
            head.addView(n);
            Ui.margins(n, Ui.dp(c, 10), 0, 0, Ui.dp(c, 2));
            v.addView(head);
            TvRecyclerView l = new TvRecyclerView(c);
            l.setLayoutManager(new LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false));
            l.setAllowVerticalExit(true);
            l.setClipToPadding(false);
            l.setClipChildren(false);
            l.setPadding(Ui.dp(c, 4), Ui.dp(c, 6), Ui.dp(c, 40), Ui.dp(c, fitRowHeight > 0 ? 20 : 6));
            v.addView(l, Ui.lp(Ui.MATCH, Ui.WRAP));
            RowVH vh = new RowVH(v, t, n, lg, l);
            l.setAdapter(vh.cards);
            return vh;
        }

        @Override
        public void onBindViewHolder(@NonNull RowVH h, int position) {
            Row r = rows.get(position);
            h.title.setText(r.title);
            if (theme == PlatformTheme.KIDS) h.title.setTypeface(theme.titleFace);
            h.note.setVisibility(r.note == null ? View.GONE : View.VISIBLE);
            h.note.setText(r.note == null ? "" : r.note);
            h.note.setTextColor(theme.isDefault() ? Ui.MUTED : 0xB3FFFFFF);
            h.title.setTextColor(theme.title);
            h.logo.setVisibility(r.logo == null ? View.GONE : View.VISIBLE);
            if (r.logo != null) ImageLoader.load(h.logo, r.logo, Ui.dp(h.itemView.getContext(), 100), android.R.color.transparent, true);
            h.cards.bind(r, position);
            h.list.setFocusMemory(memoryOf(position));
            h.list.scrollToPosition(memoryOf(position));
        }

        @Override public long getItemId(int position) {
            Row row = rows.get(position);
            String key = row.title + (row.genre ? ":genre" : ":other");
            int occurrence = 0;
            for (int i = 0; i < position; i++) {
                Row before = rows.get(i);
                if (before.genre == row.genre && before.title.equals(row.title)) occurrence++;
            }
            key += ":" + occurrence;
            Long id = rowIds.get(key);
            if (id == null) {
                id = nextRowId++;
                rowIds.put(key, id);
            }
            return id;
        }

        @Override public int getItemCount() { return rows.size(); }
    }

    /** Cartões de uma prateleira. */
    class Cards extends RecyclerView.Adapter<Cards.VH> {
        Row row;
        int rowIndex;

        void bind(Row r, int index) {
            // Mesma prateleira no mesmo lugar: nada a redesenhar (e o foco do cartão fica onde está).
            if (r == row && index == rowIndex) return;
            row = r; rowIndex = index; notifyDataSetChanged();
        }

        class VH extends ViewHolder {
            final ImageView image, badge;
            final TextView label;
            final Ui.RankView rank;
            final View bar;
            final FrameLayout barTrack;
            VH(FrameLayout v, ImageView i, TextView l, FrameLayout track, View b, ImageView bd, Ui.RankView rk) { super(v); image = i; label = l; barTrack = track; bar = b; badge = bd; rank = rk; }
        }

        @Override public int getItemViewType(int position) { if (row == null || !row.wide && !row.ranked) return 2;
            if (row.wide) return 1;
            Item it = row.items.get(position);
            return (it.rank > 0 ? it.rank : position + 1) > 9 ? 4 : 3;
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            boolean wide = viewType == 1, ranked = viewType >= 3;
            float sc = wide ? 1f : compact ? 0.78f : theme.scale;
            int w = Ui.dp(c, (wide ? 176 : 118) * sc), h = Ui.dp(c, (wide ? 100 : 177) * sc);
            if (fitCardHeight > 0 && !wide) { h = fitCardHeight; w = Math.round(h * 2f / 3f); }
            FrameLayout outer = null;
            Ui.RankView rank = null;
            float r = Ui.dp(c, theme.radiusDp);
            if (ranked) {
                // Top 10: número vazado à esquerda e o pôster por cima da borda dele.
                outer = new FrameLayout(c);
                boolean two = viewType == 4; // o "10" precisa de mais espaço
                RecyclerView.LayoutParams op = new RecyclerView.LayoutParams(Math.round(h * (two ? 1.5f : 1.056f)), h);
                op.rightMargin = Ui.dp(c, 6);
                outer.setLayoutParams(op);
                outer.setFocusable(true);
                outer.setClickable(true);
                outer.setClipChildren(false);
                rank = new Ui.RankView(c, h, theme.rankStroke, theme.isDefault() ? Ui.STAGE : theme.rankFill);
                FrameLayout.LayoutParams rp = Ui.flp(Math.round(h * 1.4f), Math.round(h * 1.1f), Gravity.TOP | Gravity.END);
                rp.rightMargin = Math.round(h * .537f);
                outer.addView(rank, rp);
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
            int ring = theme.isDefault() ? Ui.GOLD : theme.accent;
            card.setBackground(Ui.round(cardBg, r));
            // Capa de ponta a ponta; o contorno do foco é desenhado por cima dela.
            android.graphics.drawable.Drawable focusRing = Ui.round(0x00000000, r, ring, Ui.dp(c, 3));
            card.setClipToOutline(true);

            ImageView img = new ImageView(c);
            img.setScaleType(wide ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
            int ip = wide ? Ui.dp(c, 16) : 0;
            img.setPadding(ip, ip, ip, Ui.dp(c, wide ? 26 : 0));
            card.addView(img, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));

            TextView label = Ui.text(c, "", wide ? 12 : 13, Ui.TEXT, Ui.BOLD);
            label.setMaxLines(wide ? 1 : 8);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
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
                float size = has ? (fitPosters ? 1.035f : 1.08f) : 1f;
                view.animate().scaleX(size).scaleY(size).setDuration(120).start();
                view.setTranslationZ(has ? 12f : 0f);
                card.setForeground(has ? focusRing : null);
                if (vh.rank != null) vh.rank.setStroke(has ? theme.accent : theme.rankStroke);
                int p = vh.getBindingAdapterPosition();
                if (!has || p == NO_POSITION || row == null) return;
                memory.put(rowIndex, p);
                pendingRow = -1;
                if (focusedRow != rowIndex) {
                    focusedRow = rowIndex;
                    if (rowFocus != null) rowFocus.onRow(rowIndex);
                }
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
            boolean showBadge = platformBadges && it.badge != null;
            h.badge.setVisibility(showBadge ? View.VISIBLE : View.GONE);
            if (showBadge) ImageLoader.load(h.badge, it.badge, Ui.dp(c, 60), android.R.color.transparent, true);
            boolean bare = !wide && it.image == null;
            View box = (View) h.image.getParent();
            float corner = Ui.dp(c, theme.radiusDp);
            Runnable astral = () -> { h.image.setImageDrawable(null); h.label.setText(Ui.astralLabel(it.name)); box.setBackground(Ui.astralCover(it.name, corner)); };
            h.image.setTag(R.id.img_failed, wide ? null : astral);
            box.setBackground(Ui.round(theme.isDefault() ? Ui.SURFACE2 : 0xFF202026, corner));
            h.label.setText(wide ? name : "");
            int imageWidth = wide || compact ? compactArtworkWidth(c, wide) : Ui.dp(c, 118 * theme.scale);
            ImageLoader.load(h.image, it.image, imageWidth, R.drawable.placeholder_poster, wide);
            if (bare) astral.run();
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
