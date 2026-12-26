package br.com.astralprime;

import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Layout;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Ficha de um filme, de uma série ou de uma coletânea: arte, nome (ou logo), sinopse, elenco e botões. Embaixo
 * ficam os episódios, os filmes da coletânea ou a série da mesma franquia. O que a lista já sabia aparece na
 * hora e o resto chega da ficha; nada é inventado quando a origem não informa.
 */
public final class DetailActivity extends StageActivity {

    private Item item;
    private boolean movie, collection;
    private String resumeEpisode;    // Continuar assistindo: já abre tocando este episódio
    private boolean playNow;         // Assistir do destaque: toca assim que der

    private FrameLayout root;
    private ImageView backdrop;
    private View side, foot, franchise;
    private LinearLayout page, tags, buttons;
    private TitleArt name;
    private TextView kicker, age, meta, plot, cast, error;
    private TextView play, restart, favorite, trailer, version;
    private ProgressBar progress;
    private EpisodeStrip strip;

    private List<Season> seasons = Collections.emptyList();
    private int[] next;              // temporada e episódio do botão principal
    private String ext, trailerUrl = "";
    private boolean failed;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Intent from = getIntent();
        Item it = new Item();
        it.type = from.getStringExtra("type");
        it.id = from.getStringExtra("id");
        it.name = from.getStringExtra("name");
        it.image = from.getStringExtra("image");
        it.ext = from.getStringExtra("ext");
        it.categoryId = from.getStringExtra("cat");
        if (saved == null) {
            resumeEpisode = from.getStringExtra("resume_episode");
            playNow = from.getBooleanExtra("play_now", false) || resumeEpisode != null;
        }
        movie = "movie".equals(it.type);
        collection = "collection".equals(it.type);
        build();
        // O item do catálogo sabe mais que a cópia que veio de Minha lista: nota, ano, gênero e versões.
        Catalog.Section catalog = catalog();
        Item listed = catalog == null || collection ? null : catalog.find(it.id);
        open(listed == null ? it : listed);
    }

    private Catalog.Section catalog() { return Catalog.peek(collection || movie ? "movie" : "series"); }

    // ---------- Desenho: 960 × 540 ----------

    private void build() {
        root = new FrameLayout(this) {
            @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
                super.onSizeChanged(w, h, oldW, oldH);
                place(w, h);
                post(() -> { fit(); requestLayout(); });
            }
        };
        root.setBackgroundColor(Ui.STAGE);
        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(backdrop);
        side = new View(this);
        side.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, Ui.STAGE, Ui.alpha(Ui.STAGE, .45f), Ui.alpha(Ui.STAGE, 0f), Ui.alpha(Ui.STAGE, 0f)));
        root.addView(side);
        foot = new View(this);
        foot.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, Ui.alpha(Ui.STAGE, 0f), Ui.STAGE));
        root.addView(foot);

        page = Ui.column(this);
        // O anel do foco faz parte do botão: a linha deles recua para o dourado alinhar com o texto.
        page.setPadding(Ui.dp(this, Ui.RING), 0, 0, 0);
        page.setClipToPadding(false); // o contorno do foco passa da margem
        page.setClipChildren(false);
        LinearLayout head = Ui.row(this);
        kicker = Ui.text(this, "", 10.5f, Ui.GOLD, Ui.HEAVY);
        kicker.setLetterSpacing(.14f);
        head.addView(kicker);
        tags = Ui.row(this);
        head.addView(tags);
        page.addView(head, Ui.lp(Ui.WRAP, Ui.dp(this, 20)));
        name = new TitleArt(this);
        if (movie) name.measures(320, 92, 45, 35, 28, 24); else name.measures(320, 76, 42, 32, 26, 22);
        line(name, 495, movie ? 9 : 6);
        LinearLayout facts = Ui.row(this);
        age = AgeBadge.create(this);
        facts.addView(age, AgeBadge.size(this));
        meta = Ui.text(this, "", 12.8f, Ui.SOFT, Ui.SEMI);
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        facts.addView(meta, Ui.lp(Ui.WRAP, Ui.WRAP));
        facts.setMinimumHeight(Ui.dp(this, 19));
        line(facts, 495, movie ? 12 : 8);
        plot = Ui.text(this, "", movie ? 13.5f : 12.8f, Ui.SOFT, Ui.MEDIUM);
        plot.setEllipsize(TextUtils.TruncateAt.END);
        plot.setLineSpacing(0, Ui.lead(this, movie ? 1.6f : 1.5f));
        plot.setOnClickListener(v -> Dialogs.read(this, Titles.display(item.name), plot.getText().toString()));
        plot.setBackground(Ui.states(new InsetDrawable(Ui.round(0x1FFFFFFF, Ui.dp(this, 8), Ui.GOLD, Ui.dp(this, 1.5f)), -Ui.dp(this, Ui.RING)), null, new ColorDrawable(0)));
        plot.setPadding(0, 0, 0, 0); // o contorno do foco fica por fora do texto
        // Só recebe o foco quando não coube inteira: OK ou um toque abre o texto completo.
        plot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            Layout text = plot.getLayout();
            boolean cut = text != null && text.getLineCount() > 0 && text.getEllipsisCount(text.getLineCount() - 1) > 0;
            plot.setFocusable(cut);
            plot.setClickable(cut);
        });
        line(plot, 450, movie ? 10 : 7);
        cast = Ui.text(this, "", 12, Ui.MUTED, Ui.MEDIUM);
        cast.setSingleLine(true);
        cast.setEllipsize(TextUtils.TruncateAt.END);
        line(cast, 450, movie ? 9 : 5);
        buttons = Ui.row(this);
        buttons.setClipChildren(false);
        play = button("", true, () -> start(true));
        restart = button("Do início", false, () -> start(false));
        favorite = button("", false, () -> { Store.toggleFavorite(this, item); sync(); });
        version = button("", false, this::chooseVersion);
        Ui.icon(version, R.drawable.ic_expand, version.getTextColors(), true);
        trailer = button("Trailer", false, this::openTrailer);
        page.addView(buttons, Ui.lp(Ui.WRAP, Ui.WRAP));
        Ui.margins(buttons, -Ui.dp(this, Ui.RING), Ui.dp(this, movie ? 14 : 6), 0, 0);
        error = Ui.text(this, "", 14, Ui.ERROR, Ui.MEDIUM);
        line(error, 495, 10);
        FrameLayout.LayoutParams at = Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.TOP);
        at.setMargins(Ui.dp(this, 42 - Ui.RING), Ui.dp(this, movie ? 48 : 30), 0, 0);
        root.addView(page, at);

        strip = new EpisodeStrip(this, this::playEpisode, play::requestFocus);
        strip.setVisibility(View.GONE);
        at = Ui.flp(Ui.MATCH, Ui.dp(this, stripHeight()), Gravity.BOTTOM);
        at.setMargins(Ui.dp(this, 38), 0, 0, Ui.dp(this, 12));
        root.addView(strip, at);
        progress = new ProgressBar(this);
        at = Ui.flp(Ui.dp(this, 34), Ui.dp(this, 34), Gravity.BOTTOM | Gravity.START);
        at.setMargins(Ui.dp(this, 42), 0, 0, Ui.dp(this, movie ? 60 : 100));
        root.addView(progress, at);
        setContentView(root);
    }

    private void line(View view, int width, int gap) {
        page.addView(view, Ui.lp(Ui.dp(this, width), Ui.WRAP));
        Ui.margins(view, 0, Ui.dp(this, gap), 0, 0);
    }

    private TextView button(String label, boolean primary, Runnable run) {
        TextView button = Ui.pill(this, label, primary);
        button.setOnClickListener(v -> run.run());
        buttons.addView(button);
        return button;
    }

    private void place(int width, int height) {
        int artWidth = Math.round(width * (movie ? .5f : .485f)), artHeight = movie ? Ui.MATCH : Math.round(height * .695f);
        backdrop.setLayoutParams(Ui.flp(artWidth, artHeight, Gravity.TOP | Gravity.END));
        side.setLayoutParams(Ui.flp(artWidth + Ui.dp(this, 3), artHeight, Gravity.TOP | Gravity.END));
        FrameLayout.LayoutParams at = Ui.flp(Ui.MATCH, Math.round(height * (movie ? .306f : .28f)), Gravity.TOP);
        at.topMargin = Math.round(height * (movie ? .695f : .416f));
        foot.setLayoutParams(at);
    }

    /** Texto demais para a tela: diminui o nome e depois a sinopse, até os botões não encostarem no que vem embaixo. */
    private void fit() {
        int height = root.getHeight(), lines = movie ? 4 : 3;
        if (height == 0) return;
        int below = strip.getVisibility() == View.VISIBLE ? stripHeight() + 12 : franchise != null ? 130 : 24;
        int limit = height - Ui.dp(this, (movie ? 48 : 30) + below);
        int any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        name.reset();
        plot.setMaxLines(lines);
        for (page.measure(any, any); page.getMeasuredHeight() > limit; page.measure(any, any))
            if (!name.smaller()) { if (lines == 1) break; plot.setMaxLines(--lines); }
    }

    /** No celular a letra não encolhe tanto quanto o desenho: a fileira cresce para sobrar altura para a imagem. */
    private int stripHeight() { return Ui.touch(this) ? 246 : 214; }

    private void show(TextView view, String text) {
        view.setText(text);
        view.setVisibility(TextUtils.isEmpty(text) ? View.GONE : View.VISIBLE);
    }

    private void tag(String label) {
        TextView tag = Ui.text(this, label, 10.5f, Ui.SOFT, Ui.HEAVY);
        tag.setLetterSpacing(.06f);
        tag.setPadding(Ui.dp(this, 7), Ui.dp(this, 3), Ui.dp(this, 7), Ui.dp(this, 3));
        tag.setBackground(Ui.round(0, Ui.dp(this, 4.5f), 0xFF7C769C, Ui.dp(this, 1)));
        tags.addView(tag);
        Ui.margins(tag, Ui.dp(this, 9), 0, 0, 0);
    }

    private void art(String url) { if (!TextUtils.isEmpty(url)) ImageLoader.load(backdrop, url, Ui.dp(this, 480), 0); }

    // ---------- Título ----------

    /** Mostra um título: o primeiro da tela ou outra versão escolhida no botão. */
    private void open(Item it) {
        item = it;
        ext = it.ext;
        trailerUrl = "";
        seasons = Collections.emptyList();
        next = null;
        String[] parts = collection ? new String[]{it.name, ""} : Titles.split(it.name);
        name.show(parts[0], parts[1]);
        tags.removeAllViews();
        if (!collection) {
            if (Titles.isCinema(it.name)) tag("GRAVADO NO CINEMA");
            if (Titles.isSubtitled(it.name)) tag("LEGENDADO");
            if (Titles.isUhd(it.name)) tag("4K");
        }
        if (franchise != null) { root.removeView(franchise); franchise = null; }
        strip.setVisibility(View.GONE);
        show(error, null);
        show(cast, null);
        AgeBadge.show(age, null);
        art(TextUtils.isEmpty(it.backdrop) ? it.image : it.backdrop);
        restart.setVisibility(View.GONE);
        trailer.setVisibility(View.GONE);
        version.setVisibility(View.GONE);
        Ui.label(play, R.drawable.ic_play, "Assistir");
        if (collection) { openCollection(); return; }

        kicker.setText(movie ? "FILME" : "SÉRIE");
        meta.setText(TitleInfo.line(it, null));
        show(plot, it.plot);
        for (Catalog.Version v : versions()) if (v.current) show(version, v.label);
        sync();
        fit();
        play.requestFocus();
        if (playNow && movie && ext != null) start(true);
        load();
    }

    private List<Catalog.Version> versions() {
        Catalog.Section catalog = catalog();
        return catalog == null ? Collections.emptyList() : Catalog.versions(catalog, item);
    }

    private void chooseVersion() {
        List<Catalog.Version> all = versions();
        List<String> labels = new ArrayList<>();
        int current = -1;
        for (Catalog.Version v : all) { if (v.current) current = labels.size(); labels.add(v.label); }
        int now = current;
        Dialogs.choose(this, "Versão", Titles.display(item.name), labels, index -> { if (index != now) open(all.get(index).item); }, now);
    }

    private void load() {
        Item asked = item;
        failed = false;
        show(error, null);
        progress.setVisibility(View.VISIBLE);
        new Thread(() -> {
            try {
                JSONObject data = TitleInfo.load(asked);
                List<Season> found = movie ? null : Season.read(data);
                runOnUiThread(() -> { if (asked == item && !isFinishing()) fill(data, found); });
            } catch (Api.ApiException problem) {
                runOnUiThread(() -> { if (asked == item && !isFinishing()) fail(problem); });
            }
        }).start();
    }

    private void fill(JSONObject data, List<Season> found) {
        progress.setVisibility(View.GONE);
        JSONObject info = data.optJSONObject("info");
        String format = TitleInfo.pick(data.optJSONObject("movie_data"), "container_extension");
        if (!format.isEmpty()) ext = format;
        name.logo(TitleInfo.pick(info, "logo"));
        AgeBadge.show(age, TitleInfo.pick(info, "age"));
        meta.setText(TitleInfo.line(item, info));
        String synopsis = TitleInfo.pick(info, "plot", "overview", "description", "synopsis"), people = TitleInfo.cast(info);
        if (!synopsis.isEmpty()) show(plot, synopsis);
        show(cast, people.isEmpty() ? null : "Com " + people);
        String cover = TitleInfo.pick(info, "cover", "movie_image"), landscape = TitleInfo.backdrop(info);
        art(landscape == null ? cover : landscape);
        trailerUrl = TitleInfo.pick(info, "youtube_trailer", "trailer");
        trailer.setVisibility(trailerUrl.isEmpty() ? View.GONE : View.VISIBLE);
        if (movie) findFranchise(TitleInfo.pick(info, "genre", "genres")); else openSeries(found, cover.isEmpty() ? item.image : cover);
        fit();
        if (playNow) start(true);
    }

    private void fail(Api.ApiException problem) {
        progress.setVisibility(View.GONE);
        if (problem.code == 401) { Nav.login(this); return; }
        if (movie) { if (playNow) start(true); return; } // a ficha do filme abre com o que a lista trouxe
        failed = true;
        playNow = false;
        show(error, problem.getMessage());
        play.setText("Tentar de novo");
    }

    // ---------- Série e coletânea ----------

    private void openSeries(List<Season> found, String cover) {
        if (found.isEmpty()) {
            show(error, "Esta série ainda não tem episódios disponíveis.");
            playNow = false;
            return;
        }
        String count = Season.count(found);
        kicker.setText((count.isEmpty() ? "Série" : "Série · " + count).toUpperCase(Locale.ROOT));
        openStrip(found, cover);
    }

    private void openCollection() {
        progress.setVisibility(View.GONE);
        favorite.setVisibility(View.GONE);
        Catalog.Section catalog = catalog();
        List<Item> films = catalog == null ? null : Franchises.collections(catalog).get(item.id);
        if (films == null) { show(error, "Esta coletânea não está disponível agora."); play.setVisibility(View.GONE); return; }
        kicker.setText("COLETÂNEA · " + films.size() + " FILMES");
        int from = 0, to = 0;
        for (Item film : films) {
            int year = Titles.year(film);
            if (year > 0) { from = from == 0 ? year : Math.min(from, year); to = Math.max(to, year); }
        }
        meta.setText(from == 0 ? "" : from == to ? String.valueOf(from) : from + " – " + to);
        show(plot, "Todos os filmes de " + item.name + " em ordem de lançamento.");
        openStrip(Season.ofFilms(films), item.image);
        fit();
        play.requestFocus();
    }

    private void openStrip(List<Season> found, String cover) {
        seasons = found;
        strip.setVisibility(View.VISIBLE);
        sync();
        strip.show(found, cover, next[0]);
    }

    /** O filme que está pela metade; senão, o seguinte ao último terminado. */
    private String nextFilm() {
        List<Season.Episode> films = seasons.get(0).episodes;
        int pick = 0;
        boolean going = false;
        for (int i = 0; i < films.size() && !going; i++) {
            Store.Progress saved = Store.progress(this, "movie", films.get(i).id);
            if (saved == null) continue;
            going = saved.unfinished();
            if (going) pick = i;
            else if (saved.finished()) pick = Math.min(i + 1, films.size() - 1);
        }
        next = new int[]{0, pick};
        return (going ? "Continuar Filme " : "Assistir Filme ") + (pick + 1);
    }

    /** O último episódio visto; se já terminou, o seguinte. Série nova começa pela primeira temporada. */
    private String nextEpisode() {
        int[] last = Season.find(seasons, Store.lastEpisode(this, item.id)), after = null;
        Store.Progress saved = last == null ? null : Store.progress(this, "series", Season.at(seasons, last).id);
        boolean finished = saved != null && saved.finished();
        if (finished) after = Season.after(seasons, last);
        next = after != null ? after : last != null ? last : Season.first(seasons);
        String code = seasons.get(next[0]).code(Season.at(seasons, next));
        return (after != null ? "Próximo " : last != null && !finished ? "Continuar " : "Assistir ") + code;
    }

    /** Botões e marcas conforme o ponto salvo, neste ou em outro aparelho. */
    private void sync() {
        Ui.label(favorite, Store.isFavorite(this, item.type, item.id) ? R.drawable.ic_check : R.drawable.ic_add, "Minha lista");
        if (movie) {
            long point = Store.savedPoint(this, "movie", item.id);
            play.setText(point > 0 ? "Continuar de " + SeekLine.clock(point) : "Assistir");
            restart.setVisibility(point > 0 ? View.VISIBLE : View.GONE);
        } else if (!seasons.isEmpty()) {
            play.setText(collection ? nextFilm() : nextEpisode());
            strip.refresh();
        }
    }

    // ---------- Assistir ----------

    /** Botão principal. Série ainda carregando: começa sozinha quando os episódios chegarem. */
    private void start(boolean resume) {
        if (failed) { load(); return; }
        if (!movie && seasons.isEmpty()) { playNow = true; return; }
        playNow = false;
        if (movie) {
            PlayQueue.Entry e = PlayQueue.Entry.movie(item);
            if (ext != null && !ext.equals(e.ext)) e = PlayQueue.Entry.movie(withFormat());
            e.plot = plot.getText().toString();
            e.startPosMs = resume ? Store.savedPoint(this, "movie", item.id) : 0;
            List<PlayQueue.Entry> queue = new ArrayList<>();
            queue.add(e);
            launch(queue, 0);
            return;
        }
        int[] asked = Season.find(seasons, resumeEpisode);
        resumeEpisode = null;
        if (asked == null) asked = next;
        if (asked[0] != strip.season()) strip.openSeason(asked[0]);
        playEpisode(asked[0], asked[1]);
    }

    private Item withFormat() {
        Item copy = item.ranked(item.rank);
        copy.ext = ext;
        return copy;
    }

    /** A fila leva a série inteira: no fim de cada episódio vem o próximo, também na virada da temporada. */
    private void playEpisode(int season, int episode) {
        List<PlayQueue.Entry> queue = new ArrayList<>();
        int start = 0;
        for (int s = 0; s < seasons.size(); s++) for (int e = 0; e < seasons.get(s).episodes.size(); e++) {
            if (s == season && e == episode) start = queue.size();
            queue.add(entry(seasons.get(s), seasons.get(s).episodes.get(e)));
        }
        PlayQueue.Entry first = queue.get(start);
        first.startPosMs = Store.savedPoint(this, first.type, first.id);
        launch(queue, start);
    }

    private PlayQueue.Entry entry(Season season, Season.Episode e) {
        if (e.film != null) return PlayQueue.Entry.movie(e.film);
        PlayQueue.Entry entry = new PlayQueue.Entry("series", e.id, e.ext, e.title);
        entry.image = item.image;
        entry.art = e.image;
        entry.plot = e.plot;
        entry.categoryId = item.categoryId;
        entry.adult = item.adult;
        entry.seriesId = item.id;
        entry.seriesName = item.name;
        entry.season = season.key;
        entry.episode = season.code(e);
        return entry;
    }

    private void launch(List<PlayQueue.Entry> queue, int start) {
        PlayQueue.set(queue, start);
        startActivity(new Intent(this, VideoActivity.class));
    }

    private void openTrailer() {
        String url = trailerUrl.startsWith("http") ? trailerUrl : "https://www.youtube.com/watch?v=" + trailerUrl;
        if (!Nav.browse(this, url)) Toast.makeText(this, "Nenhum app do YouTube neste aparelho.", Toast.LENGTH_LONG).show();
    }

    // ---------- Da mesma franquia ----------

    /** Procura no catálogo a série ligada a este filme; o cartão só aparece quando ela existe. */
    private void findFranchise(String genre) {
        Item asked = item;
        new Thread(() -> {
            try {
                Franchises.Match match = Franchises.seriesOf(Catalog.load("series"), asked);
                if (match == null) return;
                JSONObject data = TitleInfo.load(match.series), info = data.optJSONObject("info");
                if (!Franchises.fits(asked, genre, match, TitleInfo.pick(info, "genre", "genres"))) return;
                String count = Season.count(Season.read(data)), art = TitleInfo.backdrop(info);
                runOnUiThread(() -> { if (asked == item && !isDestroyed()) showFranchise(match.series, count, art); });
            } catch (Api.ApiException ignored) { /* sem recomendação: a ficha segue completa */ }
        }).start();
    }

    private void showFranchise(Item series, String count, String art) {
        LinearLayout card = Ui.row(this);
        float corner = Ui.dp(this, 13.5f);
        card.setBackground(Ui.states(Ui.round(0xFF1F1B3D, corner, Ui.TEXT, Ui.dp(this, 2.2f)), null, Ui.round(Ui.PANEL, corner)));
        int inset = Ui.dp(this, 10.5f);
        card.setPadding(inset, inset, Ui.dp(this, 15), inset);
        card.setFocusable(true);
        card.setClickable(true);
        ImageView picture = new ImageView(this);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 7.5f)));
        picture.setClipToOutline(true);
        card.addView(picture, Ui.lp(Ui.dp(this, 120), Ui.dp(this, 67.5f)));
        LinearLayout text = Ui.column(this);
        TextView label = Ui.text(this, "DA MESMA FRANQUIA", 9.8f, Ui.GOLD, Ui.HEAVY);
        label.setLetterSpacing(.1f);
        text.addView(label);
        String title = Titles.display(series.name), kind = count.isEmpty() ? "Série" : "Série · " + count;
        TextView heading = Ui.text(this, title, 13.5f, Ui.TEXT, Ui.HEAVY);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(heading);
        Ui.margins(heading, 0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        text.addView(Ui.text(this, kind, 11.2f, 0xFFB7B2D0, Ui.MEDIUM));
        card.addView(text, Ui.lp(0, Ui.WRAP, 1));
        Ui.margins(text, Ui.dp(this, 15), 0, Ui.dp(this, 10), 0);
        card.addView(Ui.text(this, "›", 21, 0xFFB7B2D0, Ui.MEDIUM));
        card.setContentDescription("Da mesma franquia: " + title + ", " + kind);
        card.setOnClickListener(v -> Nav.detail(this, series));
        FrameLayout.LayoutParams at = Ui.flp(Ui.dp(this, 420), Ui.WRAP, Gravity.BOTTOM | Gravity.START);
        at.setMargins(Ui.dp(this, 42), 0, 0, Ui.dp(this, 36));
        root.addView(card, at);
        franchise = card;
        ImageLoader.load(picture, art == null ? series.image : art, Ui.dp(this, 160), R.drawable.placeholder_poster);
        card.setAlpha(0);
        card.animate().alpha(1).setDuration(220).start();
        fit();
    }

    // ---------- Controle remoto e retorno ----------

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        View at = getCurrentFocus();
        if (event.getAction() != KeyEvent.ACTION_DOWN || at == null) return super.dispatchKeyEvent(event);
        if (key == KeyEvent.KEYCODE_DPAD_DOWN && HomeActivity.isInside(at, buttons)) {
            if (franchise != null) franchise.requestFocus();
            else if (!seasons.isEmpty()) strip.enter();
            return true;
        }
        if (at == franchise && (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            if (key == KeyEvent.KEYCODE_DPAD_UP) play.requestFocus();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        LibrarySync.sync(this, 20000, this::refresh);
    }

    private void refresh() { if (!isFinishing()) sync(); }

    private long lastTouch;

    /** Voltou a mexer depois de um tempo parado: outro aparelho pode ter avançado a série. */
    @Override public void onUserInteraction() {
        long now = SystemClock.elapsedRealtime();
        if (lastTouch > 0 && now - lastTouch > 60000) LibrarySync.sync(this, 15000, this::refresh);
        lastTouch = now;
    }
}
