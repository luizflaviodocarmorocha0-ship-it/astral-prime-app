package br.com.astralprime;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Destaque do Início, Filmes e Séries: a arte do título em foco no canto superior direito; nome (ou logo),
 * ficha e botões à esquerda; as fileiras por cima da parte de baixo. A arte e a ficha só são buscadas quando
 * o foco para num título, para não consultar a origem a cada passo do controle.
 */
final class Hero extends FrameLayout {
    private static final int ART_DELAY = 220, INFO_DELAY = 380;
    private static final float ART_WIDTH = .704f, ART_HEIGHT = .654f;

    private final HomeActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor loader = new ThreadPoolExecutor(2, 2, 15, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(1), new ThreadPoolExecutor.DiscardOldestPolicy());
    private final ImageView backdrop, cover;
    private final TitlePreview preview;
    private final View side, foot, floor;
    private final LinearLayout col, actions;
    private final TextView badge, kicker, age, meta, play, favorite;
    private final TitleArt name;
    private Rows.TopExit upExit;
    private Platform platform;
    private boolean seriesPage, chips;
    /** O cartão em foco e o título dele: a própria série, quando o cartão é um episódio em andamento. */
    private Item current, title;
    private JSONObject info; // a ficha dele; null enquanto não chega

    Hero(HomeActivity a, Rows rows) {
        super(a);
        this.a = a;
        loader.allowCoreThreadTimeOut(true);
        floor = new View(a); // cor lisa atrás das fileiras
        addView(floor);
        backdrop = new ImageView(a);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(backdrop);
        preview = new TitlePreview(a);
        addView(preview);
        side = new View(a);
        addView(side);
        foot = new View(a);
        addView(foot);
        cover = new ImageView(a);
        cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(cover);

        col = Ui.column(a);
        col.setClipToPadding(false); // o anel do botão passa da margem
        col.setClipChildren(false);
        LinearLayout head = Ui.row(a);
        badge = Ui.text(a, "", 11, Ui.TEXT, Ui.BOLD);
        badge.setPadding(Ui.dp(a, 7), Ui.dp(a, 2), Ui.dp(a, 7), Ui.dp(a, 2));
        head.addView(badge, Ui.lp(Ui.WRAP, Ui.WRAP));
        Ui.margins(badge, 0, 0, Ui.dp(a, 9), 0);
        kicker = Ui.kicker(a, "");
        kicker.setSingleLine(true);
        kicker.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(kicker, Ui.lp(Ui.WRAP, Ui.WRAP));
        col.addView(head, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(head, 0, 0, 0, Ui.dp(a, 6));
        name = new TitleArt(a);
        col.addView(name, Ui.lp(Ui.MATCH, Ui.WRAP));
        LinearLayout facts = Ui.row(a);
        age = AgeBadge.create(a);
        facts.addView(age, AgeBadge.size(a));
        meta = Ui.text(a, "", 13.5f, Ui.SOFT, Ui.SEMI);
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        facts.addView(meta, Ui.lp(Ui.WRAP, Ui.WRAP));
        facts.setMinimumHeight(Ui.dp(a, 19)); // o selo da idade chega depois e não empurra os botões
        col.addView(facts, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(facts, 0, Ui.dp(a, 7), 0, 0);
        actions = Ui.row(a);
        actions.setClipChildren(false);
        play = action(rows, "", true, () -> { preview.stop(); Nav.play(a, current, rows.items()); });
        favorite = action(rows, "", false, () -> { Store.toggleFavorite(a, title); syncActions(); });
        col.addView(actions, Ui.lp(Ui.MATCH, Ui.WRAP));
        col.setVisibility(INVISIBLE); // sem título ainda: nada de botões vazios
        addView(col);
        setChips(false);
        setPlatform(null, false);
    }

    private TextView action(Rows rows, String label, boolean primary, Runnable run) {
        TextView button = Ui.pill(a, label, primary);
        button.setOnClickListener(v -> { if (current != null) run.run(); });
        button.setOnKeyListener((v, key, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (key == KeyEvent.KEYCODE_DPAD_DOWN) { rows.focusCurrent(); return true; }
            return key == KeyEvent.KEYCODE_DPAD_UP && upExit != null && upExit.up();
        });
        actions.addView(button);
        return button;
    }

    /** Para onde vai o "para cima" nos botões (menu ou plataformas). */
    void setUpExit(Rows.TopExit exit) { upExit = exit; }

    boolean focusActions() { return getVisibility() == VISIBLE && current != null && play.requestFocus(); }

    /** Volta do player ou da ficha: o ponto salvo e a Minha lista podem ter mudado. */
    void refresh() { if (current != null) syncActions(); }

    /** Largura em que a arte é aberta; quem adianta a imagem usa a mesma. */
    static int artworkWidth(Context c) { return Ui.dp(c, 960 * ART_WIDTH); }

    /** A faixa das plataformas acima do texto empurra o destaque para baixo e diminui as letras. */
    void setChips(boolean visible) {
        chips = visible;
        if (visible) name.measures(270, 70, 35, 29, 23, 20);
        else name.measures(320, 82, 48, 35, 28, 23);
        col.setPadding(a.sideInset(), visible ? Ui.dp(a, 86) + Ui.tap(a, 36) : Ui.dp(a, 103), 0, 0);
        // O anel do foco faz parte do botão: recua para o dourado alinhar com o texto.
        Ui.margins(actions, -Ui.dp(a, Ui.RING), Ui.dp(a, visible ? 4 : 14), 0, 0);
        place(getWidth(), getHeight());
    }

    /** Fundo, selo e cor do texto pequeno na página de uma plataforma; null volta ao padrão Astral Prime. */
    void setPlatform(Platform page, boolean series) {
        platform = page;
        seriesPage = series;
        PlatformTheme theme = PlatformTheme.of(page);
        int top = theme.bgTop, bottom = theme.bgBottom;
        setBackgroundColor(top);
        floor.setBackgroundColor(bottom);
        side.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, top, Ui.alpha(top, .6f), Ui.alpha(top, 0f), Ui.alpha(top, 0f)));
        foot.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, Ui.alpha(bottom, 0f), bottom));
        boolean pale = page != null && (page.accent == 0xFFF2F2F2 || page.accent == 0xFFD8DAE6);
        kicker.setTextColor(pale ? Ui.MUTED : theme.accent);
        badge.setBackground(Ui.round(theme.accent, Ui.dp(a, 4)));
        badge.setTextColor(page == null ? 0xFF211606 : Ui.isLight(theme.accent) ? 0xFF15110A : Ui.TEXT);
    }

    // ---------- Título em foco ----------

    /** `rank` = posição no Top 10 de hoje, ou 0. */
    void show(Item it, Category category, int rank) {
        boolean first = current == null;
        current = it;
        col.setVisibility(VISIBLE);
        title = Nav.title(it);
        ui.removeCallbacksAndMessages(null);
        preview.show(it);
        syncActions();
        boolean live = "live".equals(it.type), collection = "collection".equals(it.type), series = "series".equals(it.type);
        String mark = platform != null ? platform.badge(seriesPage) : rank > 0 ? "Nº " + rank + " HOJE" : null;
        badge.setText(mark);
        badge.setVisibility(mark == null ? GONE : VISIBLE);
        String kind = live ? "Canal ao vivo" : collection ? "Coletânea de filmes" : series ? "Série" : "Filme";
        String origin = live || category == null ? "" : CategoryNames.origin(category);
        kicker.setText((origin.isEmpty() ? kind : kind + " · " + origin).toUpperCase(Locale.ROOT));
        String[] parts = live || collection ? new String[]{it.name == null ? "" : it.name, ""} : Titles.split(it.name);
        name.show(parts[0], parts[1]);
        JSONObject known = live || collection ? null : TitleInfo.cached(title);
        info = known == null ? null : known.optJSONObject("info");
        AgeBadge.show(age, TitleInfo.pick(info, "age"));
        meta.setText(live || collection ? it.subtitle : TitleInfo.line(it, info));
        name.logo(TitleInfo.pick(info, "logo"));
        fit();
        if (first) artwork(); else ui.postDelayed(this::artwork, ART_DELAY);
        if (live) ui.postDelayed(this::guide, INFO_DELAY);
        else if (!collection && info == null) ui.postDelayed(this::details, INFO_DELAY);
    }

    private void syncActions() {
        boolean live = "live".equals(current.type), collection = "collection".equals(current.type);
        Ui.label(play, R.drawable.ic_play, collection ? "Ver filmes" : !live && Store.resumes(a, current) ? "Continuar" : "Assistir");
        favorite.setVisibility(live || collection ? GONE : VISIBLE);
        if (!live && !collection) Ui.label(favorite, Store.isFavorite(a, title.type, title.id) ? R.drawable.ic_check : R.drawable.ic_add, "Minha lista");
    }

    /** O que o canal está passando agora. */
    private void guide() {
        Item asked = current;
        Epg.load(asked.id, (id, programs) -> {
            Epg.Program now = Epg.now(programs, System.currentTimeMillis());
            if (asked == current && now != null) meta.setText(now.title + "  ·  até " + Epg.hhmm(now.end));
        });
    }

    private void details() {
        Item asked = current, of = title;
        loader.execute(() -> {
            try {
                JSONObject loaded = TitleInfo.load(of).optJSONObject("info");
                ui.post(() -> fill(asked, loaded));
            } catch (Api.ApiException ignored) { /* fica o que a lista já trouxe */ }
        });
    }

    private void fill(Item asked, JSONObject loaded) {
        if (asked != current || loaded == null) return;
        info = loaded;
        AgeBadge.show(age, TitleInfo.pick(info, "age"));
        meta.setText(TitleInfo.line(asked, info));
        name.logo(TitleInfo.pick(info, "logo"));
        String landscape = TitleInfo.backdrop(info);
        if (landscape != null && !landscape.equals(asked.backdrop)) reveal(backdrop, landscape, artworkWidth(a));
    }

    // ---------- Arte ----------

    /** Imagem horizontal da ficha ou da lista; sem ela, a capa (ou o logo do canal), que só sai quando a horizontal chega. */
    private void artwork() {
        String landscape = TitleInfo.backdrop(info);
        if (landscape == null) landscape = current.backdrop;
        backdrop.setVisibility(GONE);
        cover.setVisibility(GONE);
        if (TextUtils.isEmpty(landscape)) poster(); else reveal(backdrop, landscape, artworkWidth(a));
    }

    private void poster() { if (!TextUtils.isEmpty(current.image)) reveal(cover, current.image, Ui.dp(a, 190)); }

    private void reveal(ImageView view, String url, int width) {
        view.animate().cancel();
        view.setAlpha(0f);
        view.setVisibility(VISIBLE);
        view.setTag(R.id.img_failed, view == backdrop ? (Runnable) this::poster : null);
        ImageLoader.load(view, url, width, android.R.color.transparent, false, image -> {
            view.animate().alpha(1f).setDuration(240).start();
            if (view == backdrop) cover.setVisibility(GONE);
        });
    }

    // ---------- Medidas: desenho de 960 × 540 ----------

    /** Nome comprido diminui mais um passo enquanto os botões encostarem nas fileiras. */
    private void fit() {
        if (current == null || getHeight() == 0) return;
        name.reset();
        int width = MeasureSpec.makeMeasureSpec(a.sideInset() + Ui.dp(a, 420), MeasureSpec.EXACTLY);
        int limit = Math.round(getHeight() * BrowseScreen.SHELF_TOP);
        do col.measure(width, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        while (col.getMeasuredHeight() > limit && name.smaller());
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        place(width, height);
        // Medidas trocadas no meio da passada de layout só valem na próxima.
        post(() -> { fit(); requestLayout(); });
    }

    private void place(int width, int height) {
        if (width == 0) return;
        int artWidth = Math.round(width * ART_WIDTH), artHeight = Math.round(height * ART_HEIGHT), shade = Math.round(height * .375f);
        backdrop.setLayoutParams(Ui.flp(artWidth, artHeight, Gravity.TOP | Gravity.END));
        preview.setLayoutParams(Ui.flp(artWidth, artHeight, Gravity.TOP | Gravity.END));
        side.setLayoutParams(Ui.flp(artWidth + Ui.dp(a, 2), artHeight, Gravity.TOP | Gravity.END));
        FrameLayout.LayoutParams at = Ui.flp(Ui.MATCH, artHeight - shade + 1, Gravity.TOP);
        at.topMargin = shade;
        foot.setLayoutParams(at);
        floor.setLayoutParams(Ui.flp(Ui.MATCH, height - artHeight, Gravity.BOTTOM));
        int tall = Math.round(height * (chips ? .365f : .42f));
        at = Ui.flp(tall, tall, Gravity.TOP | Gravity.END);
        at.setMargins(0, chips ? Ui.dp(a, 80) + Ui.tap(a, 36) : Ui.dp(a, 78), Ui.dp(a, 34), 0);
        cover.setLayoutParams(at);
        col.setLayoutParams(Ui.flp(a.sideInset() + Ui.dp(a, 420), Ui.MATCH, Gravity.TOP | Gravity.START));
    }

    void release() {
        ui.removeCallbacksAndMessages(null);
        loader.shutdownNow();
        preview.dispose();
    }
}
