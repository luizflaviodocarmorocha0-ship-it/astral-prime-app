package br.com.astralprime;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Faixa no pé da ficha: temporadas e episódios de uma série, ou os filmes de uma coletânea. */
final class EpisodeStrip extends LinearLayout {

    interface OnPlay { void play(int season, int episode); }

    private static final Object PROGRESS = new Object();

    private final OnPlay onPlay;
    private final Runnable leaveUp;
    private final TvRecyclerView chips, cards;
    private final Chips chipAdapter = new Chips();
    private final Cards cardAdapter = new Cards();
    private List<Season> seasons = Collections.emptyList();
    private String cover;
    private int open;

    EpisodeStrip(Context c, OnPlay onPlay, Runnable leaveUp) {
        super(c);
        this.onPlay = onPlay;
        this.leaveUp = leaveUp;
        setOrientation(VERTICAL);
        setClipChildren(false);
        chips = list(chipAdapter, 3, 3);
        addView(chips, Ui.lp(Ui.MATCH, Ui.tap(c, 32) + Ui.dp(c, 6)));
        cards = list(cardAdapter, 8, 6);
        cards.setClipChildren(false);
        addView(cards, Ui.lp(Ui.MATCH, 0, 1));
    }

    private TvRecyclerView list(RecyclerView.Adapter<?> adapter, int top, int bottom) {
        Context c = getContext();
        TvRecyclerView list = new TvRecyclerView(c, RecyclerView.HORIZONTAL);
        list.setClipToPadding(false);
        list.setPadding(Ui.dp(c, 4), Ui.dp(c, top), Ui.dp(c, 16), Ui.dp(c, bottom));
        list.setAdapter(adapter);
        return list;
    }

    /** `image`: capa usada pelos episódios sem imagem própria. */
    void show(List<Season> all, String image, int start) {
        seasons = all;
        cover = image;
        open = start;
        chips.setVisibility(all.get(0).episodes.get(0).film == null ? VISIBLE : GONE);
        chipAdapter.notifyDataSetChanged();
        openSeason(start);
    }

    void openSeason(int season) {
        int before = open;
        open = season;
        chipAdapter.notifyItemChanged(before);
        chipAdapter.notifyItemChanged(season);
        chips.setFocusMemory(season);
        chips.scrollToPosition(season);
        cardAdapter.notifyDataSetChanged();
        cards.setFocusMemory(0);
        cards.scrollToPosition(0);
    }

    int season() { return open; }

    /** Os pontos salvos mudaram: atualiza as marcas sem tirar o foco. */
    void refresh() { cardAdapter.notifyItemRangeChanged(0, cardAdapter.getItemCount(), PROGRESS); }

    /** Chegada pelo "para baixo" dos botões. */
    void enter() { if (chips.getVisibility() == VISIBLE) chips.focusPosition(open); else focusCards(); }

    private void focusCards() { cards.focusPosition(cards.lastFocusedPosition()); }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        boolean up = key == KeyEvent.KEYCODE_DPAD_UP;
        if (event.getAction() != KeyEvent.ACTION_DOWN || !up && key != KeyEvent.KEYCODE_DPAD_DOWN) return super.dispatchKeyEvent(event);
        if (chips.hasFocus()) { if (up) leaveUp.run(); else focusCards(); }
        else if (up) { if (chips.getVisibility() == VISIBLE) chips.focusPosition(open); else leaveUp.run(); }
        return true;
    }

    // ---------- Temporadas ----------

    private final class Chips extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = getContext();
            TextView chip = Ui.text(c, "", 12, Ui.SOFT, Ui.HEAVY);
            float corner = Ui.dp(c, 16);
            int ring = Ui.dp(c, 2.2f);
            StateListDrawable look = new StateListDrawable();
            look.addState(new int[]{android.R.attr.state_focused, android.R.attr.state_activated}, Ui.round(Ui.TEXT, corner, Ui.GOLD, ring));
            look.addState(new int[]{android.R.attr.state_focused}, Ui.round(0xFF2C2752, corner, Ui.GOLD, ring));
            look.addState(new int[]{android.R.attr.state_activated}, Ui.round(Ui.TEXT, corner));
            look.addState(new int[]{}, Ui.round(0xFF1B1834, corner));
            chip.setBackground(look);
            chip.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_activated}, {}}, new int[]{Ui.STAGE, Ui.SOFT}));
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dp(c, 13.5f), 0, Ui.dp(c, 13.5f), 0);
            chip.setSingleLine(true);
            chip.setFocusable(true);
            chip.setClickable(true);
            RecyclerView.LayoutParams size = new RecyclerView.LayoutParams(Ui.WRAP, Ui.MATCH);
            size.rightMargin = Ui.dp(c, 6);
            chip.setLayoutParams(size);
            RecyclerView.ViewHolder holder = new RecyclerView.ViewHolder(chip) { };
            chip.setOnClickListener(v -> {
                int season = holder.getBindingAdapterPosition();
                if (season == RecyclerView.NO_POSITION) return;
                if (season != open) openSeason(season);
                focusCards();
            });
            return holder;
        }

        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Season season = seasons.get(position);
            TextView chip = (TextView) holder.itemView;
            chip.setText(season.label());
            chip.setActivated(position == open);
            int size = season.episodes.size();
            chip.setContentDescription(season.label() + ", " + size + (size == 1 ? " episódio" : " episódios"));
        }

        @Override public int getItemCount() { return seasons.size(); }
    }

    // ---------- Episódios ----------

    private final class Cards extends RecyclerView.Adapter<Card> {
        @NonNull @Override public Card onCreateViewHolder(@NonNull ViewGroup parent, int viewType) { return new Card(new LinearLayout(getContext())); }
        @Override public void onBindViewHolder(@NonNull Card card, int position) { card.bind(seasons.get(open).episodes.get(position)); }
        @Override public int getItemCount() { return seasons.isEmpty() ? 0 : seasons.get(open).episodes.size(); }
    }

    private final class Card extends RecyclerView.ViewHolder {
        private final ImageView art;
        private final TextView time, state, name, about;
        private final WatchedBar watched;

        Card(LinearLayout card) {
            super(card);
            Context c = getContext();
            card.setOrientation(VERTICAL);
            RecyclerView.LayoutParams size = new RecyclerView.LayoutParams(Ui.dp(c, 276), Ui.MATCH);
            size.rightMargin = Ui.dp(c, 15);
            card.setLayoutParams(size);
            float corner = Ui.dp(c, 12);
            card.setBackground(Ui.states(Ui.round(0xFF1F1B3D, corner, Ui.TEXT, Ui.dp(c, 2.5f)), null, Ui.round(Ui.PANEL, corner)));
            int edge = Ui.dp(c, 2.5f);
            card.setPadding(edge, edge, edge, edge);
            card.setClipToOutline(true);
            card.setFocusable(true);
            card.setClickable(true);

            FrameLayout picture = new FrameLayout(c);
            art = new ImageView(c);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.setBackground(Ui.round(0xFF24305A, Ui.dp(c, 8)));
            picture.addView(art, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
            time = Ui.text(c, "", 11, Ui.TEXT, Ui.BOLD);
            time.setBackground(Ui.round(0xCC000000, Ui.dp(c, 5)));
            time.setPadding(Ui.dp(c, 6), Ui.dp(c, 3), Ui.dp(c, 6), Ui.dp(c, 3));
            FrameLayout.LayoutParams corners = Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.END);
            corners.setMargins(0, Ui.dp(c, 8), Ui.dp(c, 8), 0);
            picture.addView(time, corners);
            watched = new WatchedBar(c);
            picture.addView(watched, Ui.flp(Ui.MATCH, Ui.dp(c, 4), Gravity.BOTTOM));
            card.addView(picture, Ui.lp(Ui.MATCH, 0, 1));

            LinearLayout text = Ui.column(c);
            text.setPadding(Ui.dp(c, 11), Ui.dp(c, 7), Ui.dp(c, 11), Ui.dp(c, 9));
            state = Ui.text(c, "", 9.8f, Ui.GOLD, Ui.HEAVY);
            state.setLetterSpacing(.1f);
            text.addView(state);
            name = Ui.text(c, "", 14.2f, Ui.TEXT, Ui.HEAVY);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            text.addView(name);
            Ui.margins(name, 0, Ui.dp(c, 4), 0, 0);
            about = Ui.text(c, "", 10.6f, 0xFFB7B2D0, Ui.MEDIUM);
            about.setLines(2);
            about.setEllipsize(TextUtils.TruncateAt.END);
            about.setLineSpacing(0, Ui.lead(c, 1.5f));
            text.addView(about);
            Ui.margins(about, 0, Ui.dp(c, 5), 0, 0);
            card.addView(text, Ui.lp(Ui.MATCH, Ui.WRAP));

            card.setOnFocusChangeListener((v, focused) -> {
                v.animate().scaleX(focused ? 1.04f : 1).scaleY(focused ? 1.04f : 1).setDuration(120).start();
                v.setTranslationZ(focused ? 10 : 0);
            });
            card.setOnClickListener(v -> {
                int episode = getBindingAdapterPosition();
                if (episode != RecyclerView.NO_POSITION) onPlay.play(open, episode);
            });
        }

        void bind(Season.Episode e) {
            Item film = e.film;
            Store.Progress saved = Store.progress(getContext(), film == null ? "series" : "movie", e.id);
            boolean seen = saved != null && saved.finished(), going = saved != null && saved.unfinished();
            String kind = (film == null ? "EPISÓDIO " : "FILME ") + e.number;
            if (film != null && Titles.year(film) > 0) kind += " · " + Titles.year(film);
            state.setText(seen ? kind + " · ASSISTIDO" : going ? kind + " · CONTINUAR" : kind);
            state.setTextColor(seen ? Ui.MUTED : Ui.GOLD);
            name.setText(e.title);
            String stars = film == null ? null : Titles.stars(film.rating);
            about.setText(e.plot.isEmpty() && stars != null ? stars : e.plot);
            // A duração real, medida pelo player, vale mais que a informada pela origem.
            String length = saved != null && saved.dur > 0 ? TitleInfo.clock(saved.dur / 1000) : e.duration;
            time.setText(length);
            time.setVisibility(length == null ? GONE : VISIBLE);
            watched.show(seen ? 1 : going ? saved.fraction() : 0);
            ImageLoader.load(art, e.image.isEmpty() ? cover : e.image, Ui.dp(getContext(), 250), R.drawable.placeholder_poster);
            itemView.setContentDescription(state.getText().toString().toLowerCase(Locale.ROOT) + ", " + e.title
                    + (length == null ? "" : ", " + length) + (e.plot.isEmpty() ? "" : ". " + e.plot));
        }
    }
}
