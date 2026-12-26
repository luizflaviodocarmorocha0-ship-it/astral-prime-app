package br.com.astralprime;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fileiras de cartões, uma embaixo da outra. Pelo controle, a fileira em foco encosta no alto da área e
 * cada uma lembra o último cartão; no toque, o destaque acompanha a fileira em que a rolagem parou.
 */
final class Rows extends RecyclerView {

    interface Listener {
        void onFocus(Item it);
        void onClick(Item it, List<Item> row);
    }

    /** Para onde vai o "para cima" na primeira fileira (botões do destaque, plataformas, menu). */
    interface TopExit { boolean up(); }

    private final List<Shelf> shelves = new ArrayList<>();
    /** Número fixo de cada fileira, pelo título: a memória e o foco sobrevivem à troca das outras. */
    private final List<Long> ids = new ArrayList<>();
    private final Map<String, Long> knownIds = new HashMap<>();
    private final Map<Long, Integer> memory = new HashMap<>();
    private final LinearLayoutManager lines;
    private final Lines adapter = new Lines();
    private PlatformTheme theme = PlatformTheme.ASTRAL;
    private Listener listener;
    private TopExit topExit;
    private int focusedRow = -1, pendingRow = -1;
    private boolean paged;
    private int rowHeight, cardHeight;

    Rows(Context c) {
        super(c);
        lines = new LinearLayoutManager(c) {
            @Override
            public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child, @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
                int dy = child.getTop() - parent.getPaddingTop();
                if (dy == 0) return false;
                if (immediate) parent.scrollBy(0, dy); else parent.smoothScrollBy(0, dy);
                return true;
            }
        };
        setLayoutManager(lines);
        setItemAnimator(null);
        setClipToPadding(false);
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        adapter.setHasStableIds(true);
        setAdapter(adapter);
    }

    void setListener(Listener l) { listener = l; }
    void setTopExit(TopExit exit) { topExit = exit; }

    /** Uma fileira por vez, ocupando a altura toda: o título da próxima não aparece. Usar antes de mostrar. */
    void setPaged() {
        paged = true;
        if (Ui.touch(getContext())) new PagerSnapHelper().attachToRecyclerView(this);
    }

    /** Cantos, foco e números no visual da plataforma. */
    void setTheme(PlatformTheme next) {
        if (next == theme) return;
        theme = next;
        rebuild();
    }

    /** Largura em que as capas (ou os logos dos canais) são abertas; quem adianta imagens usa a mesma. */
    static int artworkWidth(Context c, boolean channel) { return Ui.dp(c, channel ? 120 : 94); }

    // ---------- Conteúdo ----------

    /** Troca tudo e volta ao começo. */
    void show(List<Shelf> list) {
        fill(list);
        memory.clear();
        focusedRow = pendingRow = -1;
        adapter.notifyDataSetChanged();
        scrollToPosition(0);
    }

    /** Atualiza sem tirar a pessoa do lugar: fileiras iguais não são redesenhadas e o foco continua no cartão. */
    void update(List<Shelf> list) {
        boolean focused = hasFocus();
        int row = focusedRow;
        long current = row < 0 ? -1 : ids.get(row);
        List<Shelf> before = new ArrayList<>(shelves);
        List<Long> places = new ArrayList<>(ids);
        fill(list);
        if (places.equals(ids)) {
            for (int i = 0; i < before.size(); i++) if (before.get(i) != shelves.get(i)) adapter.notifyItemChanged(i);
        } else {
            focusedRow = ids.indexOf(current);
            adapter.notifyDataSetChanged();
            // Com ninguém nas fileiras, a que chega por último entra no lugar dela: a página segue no começo.
            lines.scrollToPositionWithOffset(Math.max(0, focusedRow), 0);
        }
        if (!focused || shelves.isEmpty()) return;
        // A fileira em foco pode ter saído (última da Minha lista): fica a que ocupou o lugar dela.
        int target = pendingRow = focusedRow >= 0 ? focusedRow : Math.min(row, shelves.size() - 1);
        post(() -> { if (isShown() && pendingRow == target) focusAt(target); });
    }

    private void fill(List<Shelf> list) {
        shelves.clear();
        ids.clear();
        Map<String, Integer> repeated = new HashMap<>();
        for (Shelf shelf : list) {
            if (shelf.items.isEmpty()) continue;
            String name = shelf.title + (shelf.genre ? ":genre" : "");
            Integer times = repeated.get(name);
            repeated.put(name, times == null ? 1 : times + 1);
            if (times != null) name += ":" + times;
            Long id = knownIds.get(name);
            if (id == null) knownIds.put(name, id = (long) knownIds.size());
            shelves.add(shelf);
            ids.add(id);
        }
    }

    boolean isEmpty() { return shelves.isEmpty(); }

    /** Primeiro título da primeira fileira, ou null. */
    Item first() { return shelves.isEmpty() ? null : shelves.get(0).items.get(0); }

    /** Itens da fileira em que se está. */
    List<Item> items() { return shelves.isEmpty() ? Collections.emptyList() : shelves.get(Math.max(0, focusedRow)).items; }

    // ---------- Foco ----------

    private int memoryOf(int row) {
        Integer card = memory.get(ids.get(row));
        return card == null ? 0 : Math.min(card, shelves.get(row).items.size() - 1);
    }

    void focusFirst() { focusAt(0); }

    /** Volta à fileira em que se estava (ou à primeira), no último cartão dela. */
    void focusCurrent() { focusAt(Math.max(0, Math.min(focusedRow, shelves.size() - 1))); }

    private void focusAt(int row) {
        if (row < 0 || row >= shelves.size()) return;
        pendingRow = row;
        lines.scrollToPositionWithOffset(row, 0);
        focusWhenLaid(row, 3);
    }

    private void focusWhenLaid(int row, int tries) {
        post(() -> {
            ViewHolder line = findViewHolderForAdapterPosition(row);
            if (line instanceof Line && row < shelves.size()) ((Line) line).list.focusPosition(memoryOf(row));
            else if (tries > 0) focusWhenLaid(row, tries - 1);
            else pendingRow = -1;
        });
    }

    /** Sem fileiras (busca sem resultado) não recebe foco: ele sumia da tela. */
    @Override public void addFocusables(ArrayList<View> views, int direction, int focusableMode) {
        if (!shelves.isEmpty()) super.addFocusables(views, direction, focusableMode);
    }

    /**
     * Cima e baixo trocam de fileira, uma por vez. Pela geometria da tela, com uma fileira por vez a de cima
     * não está desenhada e o Android pulava para o menu.
     */
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        boolean vertical = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN;
        if (!vertical || !hasFocus() || focusedRow < 0) return super.dispatchKeyEvent(event);
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        int target = (pendingRow >= 0 ? pendingRow : focusedRow) + (key == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
        if (target >= 0) focusAt(target);
        else if (topExit != null && topExit.up()) pendingRow = -1;
        return true;
    }

    @Override public void onScrollStateChanged(int state) {
        if (state == SCROLL_STATE_IDLE && paged) touched(lines.findFirstCompletelyVisibleItemPosition());
    }

    /** No toque não há foco: vale a fileira que parou na tela e o primeiro cartão visível dela. */
    private void touched(int row) {
        if (row < 0 || row >= shelves.size() || hasFocus()) return;
        focusedRow = row;
        if (listener != null) listener.onFocus(shelves.get(row).items.get(memoryOf(row)));
    }

    // ---------- Tamanho ----------

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (!paged || h <= 0) return;
        Context c = getContext();
        int height = h - getPaddingTop() - getPaddingBottom();
        // Fora do cartão ficam o título (28), a margem da lista (6) e o pé do número do Top 10 (20).
        int card = Math.max(Ui.dp(c, 92), Math.min(Ui.dp(c, 162), height - Ui.dp(c, 54)));
        if (height == rowHeight && card == cardHeight) return;
        rowHeight = height;
        cardHeight = card;
        if (getChildCount() > 0) post(this::rebuild); // fora da passada de layout
    }

    /** O cartão nasce com o tamanho e o tema: quando um deles muda, todos são recriados e o foco volta. */
    private void rebuild() {
        boolean focused = hasFocus();
        int row = focusedRow;
        setAdapter(null);
        getRecycledViewPool().clear();
        setAdapter(adapter);
        if (focused) focusAt(row);
    }

    // ---------- Fileiras ----------

    private static final class Line extends ViewHolder {
        final TextView title, note;
        final ImageView logo;
        final TvRecyclerView list;
        Line(View box, ImageView logo, TextView title, TextView note, TvRecyclerView list) {
            super(box);
            this.logo = logo; this.title = title; this.note = note; this.list = list;
        }
    }

    private final class Lines extends Adapter<Line> {
        @NonNull @Override public Line onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            LinearLayout box = Ui.column(c);
            box.setLayoutParams(new RecyclerView.LayoutParams(Ui.MATCH, paged ? rowHeight : Ui.WRAP));
            box.setPadding(0, 0, 0, paged ? 0 : Ui.dp(c, 14));
            box.setClipChildren(false);
            LinearLayout head = Ui.row(c);
            head.setGravity(Gravity.BOTTOM);
            head.setPadding(Ui.dp(c, 4), 0, 0, Ui.dp(c, 8));
            ImageView logo = new ImageView(c);
            logo.setScaleType(ImageView.ScaleType.FIT_START);
            logo.setAdjustViewBounds(true);
            head.addView(logo, Ui.lp(Ui.WRAP, Ui.dp(c, 20)));
            Ui.margins(logo, 0, 0, Ui.dp(c, 10), 0);
            TextView title = Ui.heading(c, "", 16.5f);
            title.setLetterSpacing(0f);
            title.setSingleLine(true);
            if (theme.titleFace != null) title.setTypeface(theme.titleFace);
            head.addView(title, Ui.lp(Ui.WRAP, Ui.WRAP));
            TextView note = Ui.text(c, "", 13, theme.isDefault() ? Ui.MUTED : 0xB3FFFFFF, Ui.MEDIUM);
            note.setSingleLine(true);
            head.addView(note, Ui.lp(Ui.WRAP, Ui.WRAP));
            Ui.margins(note, Ui.dp(c, 10), 0, 0, Ui.dp(c, 2));
            box.addView(head, Ui.lp(Ui.MATCH, Ui.WRAP));
            TvRecyclerView list = new TvRecyclerView(c, HORIZONTAL);
            list.setHasFixedSize(false); // fileira de canais e de capas têm alturas diferentes
            list.setAllowVerticalExit(true);
            list.setClipToPadding(false);
            list.setClipChildren(false);
            list.setPadding(Ui.dp(c, 4), Ui.dp(c, 6), Ui.dp(c, 40), Ui.dp(c, paged ? 20 : 6));
            box.addView(list, Ui.lp(Ui.MATCH, Ui.WRAP));
            Line line = new Line(box, logo, title, note, list);
            list.setAdapter(new Cards(line));
            if (paged) list.addOnScrollListener(new OnScrollListener() {
                @Override public void onScrollStateChanged(@NonNull RecyclerView view, int state) {
                    int row = line.getBindingAdapterPosition();
                    if (state != SCROLL_STATE_IDLE || row == NO_POSITION || Rows.this.hasFocus()) return;
                    int card = ((LinearLayoutManager) list.getLayoutManager()).findFirstCompletelyVisibleItemPosition();
                    if (card < 0) return;
                    memory.put(ids.get(row), card);
                    touched(row);
                }
            });
            return line;
        }

        @Override public void onBindViewHolder(@NonNull Line line, int position) {
            Shelf shelf = shelves.get(position);
            line.title.setText(shelf.title);
            line.note.setText(shelf.note);
            line.note.setVisibility(shelf.note == null ? GONE : VISIBLE);
            line.logo.setVisibility(shelf.logo == null ? GONE : VISIBLE);
            if (shelf.logo != null) ImageLoader.load(line.logo, shelf.logo, Ui.dp(getContext(), 100), android.R.color.transparent, true);
            ((Cards) line.list.getAdapter()).bind(shelf);
            line.list.setFocusMemory(memoryOf(position));
            line.list.scrollToPosition(memoryOf(position));
        }

        @Override public long getItemId(int position) { return ids.get(position); }
        @Override public int getItemCount() { return shelves.size(); }
    }

    // ---------- Cartões ----------

    private static final int POSTER = 1, CHANNEL = 2, RANKED = 3, RANKED_TEN = 4;

    private static final class Card extends ViewHolder {
        final FrameLayout box;
        final ImageView image;
        final TextView label;
        final View track, bar;
        final RankView rank;
        Card(View cell, FrameLayout box, ImageView image, TextView label, View track, View bar, RankView rank) {
            super(cell);
            this.box = box; this.image = image; this.label = label; this.track = track; this.bar = bar; this.rank = rank;
        }
    }

    private final class Cards extends Adapter<Card> {
        private final Line line;
        private Shelf shelf;

        Cards(Line line) { this.line = line; }

        void bind(Shelf next) {
            Shelf before = shelf;
            if (before == next) return;
            shelf = next;
            if (before == null || !sameTitles(before, next)) { notifyDataSetChanged(); return; }
            // Mesmos títulos: só muda o cartão que andou (progresso), sem mexer no foco.
            for (int i = 0; i < next.items.size(); i++) if (changed(before.items.get(i), next.items.get(i))) notifyItemChanged(i);
        }

        private boolean sameTitles(Shelf a, Shelf b) {
            if (a.items.size() != b.items.size() || a.wide != b.wide || a.ranked != b.ranked) return false;
            for (int i = 0; i < a.items.size(); i++) if (!a.items.get(i).key().equals(b.items.get(i).key())) return false;
            return true;
        }

        private boolean changed(Item a, Item b) {
            return a != b && (a.progress != b.progress || !TextUtils.equals(a.image, b.image) || !TextUtils.equals(a.name, b.name) || !TextUtils.equals(a.subtitle, b.subtitle));
        }

        /** Posição no Top 10. */
        private int place(int position) {
            int rank = shelf.items.get(position).rank;
            return rank > 0 ? rank : position + 1;
        }

        @Override public int getItemCount() { return shelf == null ? 0 : shelf.items.size(); }

        @Override public int getItemViewType(int position) {
            if (shelf.wide) return CHANNEL;
            return !shelf.ranked ? POSTER : place(position) < 10 ? RANKED : RANKED_TEN;
        }

        @NonNull @Override public Card onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Context c = parent.getContext();
            boolean channel = type == CHANNEL, ranked = type >= RANKED;
            int height = channel ? Ui.dp(c, 100) : paged ? cardHeight : Ui.dp(c, 138);
            int width = channel ? Ui.dp(c, 176) : Math.round(height * 2f / 3);

            FrameLayout box = new FrameLayout(c);
            box.setClipToOutline(true);
            ImageView image = new ImageView(c);
            image.setScaleType(channel ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
            if (channel) image.setPadding(Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 26));
            box.addView(image, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
            TextView label = Ui.text(c, "", channel ? 12 : 13, Ui.TEXT, Ui.BOLD);
            label.setMaxLines(channel ? 1 : 8);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            int pad = Ui.dp(c, 8);
            label.setPadding(pad, pad, pad, pad);
            box.addView(label, Ui.flp(Ui.MATCH, channel ? Ui.WRAP : Ui.MATCH, Gravity.BOTTOM));
            FrameLayout track = new FrameLayout(c);
            track.setBackgroundColor(0x66FFFFFF);
            View bar = new View(c);
            bar.setBackgroundColor(theme.accent);
            bar.setPivotX(0);
            track.addView(bar, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.START));
            box.addView(track, Ui.flp(Ui.MATCH, Ui.dp(c, 4), Gravity.BOTTOM));

            FrameLayout cell = box;
            RankView rank = null;
            if (ranked) {
                // Número vazado atrás e a capa por cima da borda dele; o "10" precisa de mais espaço.
                cell = new FrameLayout(c);
                cell.setClipChildren(false);
                rank = new RankView(c, height, theme.rankStroke, theme.rankFill);
                FrameLayout.LayoutParams at = Ui.flp(Math.round(height * 1.4f), Math.round(height * 1.1f), Gravity.TOP | Gravity.END);
                at.rightMargin = Math.round(height * .537f);
                cell.addView(rank, at);
                cell.addView(box, Ui.flp(width, height, Gravity.END));
                width = Math.round(height * (type == RANKED ? 1.056f : 1.5f));
            }
            RecyclerView.LayoutParams size = new RecyclerView.LayoutParams(width, height);
            size.rightMargin = Ui.dp(c, ranked ? 6 : channel ? 12 : 9);
            cell.setLayoutParams(size);
            cell.setFocusable(true);
            cell.setClickable(true);

            Card card = new Card(cell, box, image, label, track, bar, rank);
            Drawable ring = Ui.round(0x00000000, Ui.dp(c, theme.radius), theme.accent, Ui.dp(c, 3));
            cell.setOnFocusChangeListener((view, focused) -> {
                float zoom = focused ? 1.035f : 1f;
                view.animate().scaleX(zoom).scaleY(zoom).setDuration(120).start();
                view.setTranslationZ(focused ? 12f : 0f);
                box.setForeground(focused ? ring : null);
                if (card.rank != null) card.rank.setStroke(focused ? theme.accent : theme.rankStroke);
                int position = card.getBindingAdapterPosition(), row = line.getBindingAdapterPosition();
                if (!focused || position == NO_POSITION || row == NO_POSITION) return;
                // Na troca de fileira o foco passa por cartões da antiga, enquanto ela é reciclada: não contam.
                if (pendingRow >= 0 && row != pendingRow) return;
                memory.put(ids.get(row), position);
                focusedRow = row;
                pendingRow = -1;
                if (listener != null) listener.onFocus(shelf.items.get(position));
            });
            cell.setOnClickListener(view -> {
                int position = card.getBindingAdapterPosition();
                if (position != NO_POSITION && listener != null) listener.onClick(shelf.items.get(position), shelf.items);
            });
            return card;
        }

        @Override public void onBindViewHolder(@NonNull Card card, int position) {
            Item it = shelf.items.get(position);
            Context c = card.itemView.getContext();
            float corner = Ui.dp(c, theme.radius);
            String name = label(it);
            if (card.rank != null) card.rank.setText(String.valueOf(place(position)));
            card.itemView.setContentDescription(card.rank == null ? name : "Top " + place(position) + ", " + name);
            card.label.setText(shelf.wide ? name : "");
            card.box.setBackground(Ui.round(theme.isDefault() ? Ui.SURFACE2 : 0xFF202026, corner));
            card.track.setVisibility(it.progress < 0 ? GONE : VISIBLE);
            card.bar.setScaleX(Math.max(0, Math.min(1, it.progress)));
            Runnable noCover = shelf.wide ? null : () -> {
                card.image.setImageDrawable(null);
                card.label.setText(Ui.astralLabel(name));
                card.box.setBackground(Ui.astralCover(it.name, corner));
            };
            card.image.setTag(R.id.img_failed, noCover);
            ImageLoader.load(card.image, it.image, artworkWidth(c, shelf.wide), R.drawable.placeholder_poster, shelf.wide);
            if (noCover != null && TextUtils.isEmpty(it.image)) noCover.run();
        }
    }

    /** Nome limpo para a tela; canais e coletâneas já chegam prontos. */
    private static String label(Item it) {
        String name = "movie".equals(it.type) || "series".equals(it.type) ? Titles.display(it.name) : it.name;
        return it.subtitle == null ? name : name + " · " + it.subtitle;
    }
}
