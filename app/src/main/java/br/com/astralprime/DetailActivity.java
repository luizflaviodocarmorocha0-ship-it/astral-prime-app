package br.com.astralprime;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Detalhe fixo de filme (Assistir, Minha lista, Trailer) ou de série (temporadas e episódios
 * com capa, duração, sinopse e progresso). Os dados vêm de /api/info; nada é inventado quando a
 * origem não informa.
 */
public class DetailActivity extends Activity {

    private String type, id, name, ext, image, categoryId;
    private ImageView backdrop;
    private TextView kicker, title, plot, cast, error;
    private LinearLayout badges, buttons;
    private TextView playBtn, listBtn, trailerBtn;
    private TvRecyclerView seasons, episodes;
    private boolean compact;
    private View seriesArea;
    private ProgressBar progress;
    private final EpAdapter epAdapter = new EpAdapter();
    private final SeasonAdapter seasonAdapter = new SeasonAdapter();
    private final List<String> seasonKeys = new ArrayList<>();
    private JSONObject episodesBySeason;
    private int currentSeason = -1;
    private String trailer;
    private String seriesCover;
    private int seriesGenreMask;
    private String resumeEpisode;
    private boolean playNow;
    private boolean collection;
    private List<Item> films = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Api.init(this);
        Intent i = getIntent();
        type = i.getStringExtra("type");
        id = i.getStringExtra("id");
        name = i.getStringExtra("name");
        ext = i.getStringExtra("ext");
        image = i.getStringExtra("image");
        categoryId = i.getStringExtra("cat");
        if (savedInstanceState == null) {
            resumeEpisode = i.getStringExtra("resume_episode");
            playNow = i.getBooleanExtra("play_now", false);
        }
        collection = "collection".equals(type);
        boolean series = "series".equals(type) || collection;
        compact = getResources().getConfiguration().screenHeightDp < 480;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setAlpha(0.6f);
        root.addView(backdrop, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
        View fx = new View(this);
        fx.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, Ui.BG, Ui.alpha(Ui.BG, 0.88f), Ui.alpha(Ui.BG, 0.25f)));
        root.addView(fx, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
        View fy = new View(this);
        fy.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, 0x00000000, Ui.BG));
        root.addView(fy, Ui.flp(Ui.MATCH, Ui.dp(this, 220), Gravity.BOTTOM));

        LinearLayout col = Ui.column(this);
        col.setPadding(Ui.dp(this, 44), Ui.dp(this, series ? 16 : 28), Ui.dp(this, 32), Ui.dp(this, 16));
        root.addView(col, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));

        Catalog.Section sec = Catalog.peek(type);
        String platLogo = Logos.platform(sec == null || categoryId == null ? null : Catalog.platformOf(sec.categoryName.get(categoryId)));
        if (platLogo != null) {
            ImageView pl = new ImageView(this);
            pl.setScaleType(ImageView.ScaleType.FIT_START);
            pl.setAdjustViewBounds(true);
            col.addView(pl, Ui.lp(Ui.WRAP, Ui.dp(this, compact ? 18 : 24)));
            Ui.margins(pl, 0, 0, 0, Ui.dp(this, 5));
            ImageLoader.load(pl, platLogo, Ui.dp(this, 150), android.R.color.transparent, true);
        }
        kicker = Ui.kicker(this, collection ? "Coletânea de filmes" : series ? "Série" : "Filme");
        col.addView(kicker);
        title = Ui.display(this, name, series ? (compact ? 33 : 39) : (compact ? 44 : 54));
        title.setMaxLines(series && compact ? 1 : 2);
        col.addView(title, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(title, 0, Ui.dp(this, 6), 0, 0);
        badges = Ui.row(this);
        col.addView(badges);
        Ui.margins(badges, 0, Ui.dp(this, 6), 0, 0);
        plot = Ui.text(this, "", 15, 0xFFDAD6F3, Ui.MEDIUM);
        plot.setMaxLines(series ? (compact ? 1 : 2) : (compact ? 3 : 4));
        plot.setEllipsize(TextUtils.TruncateAt.END);
        plot.setLineSpacing(Ui.dp(this, 3), 1.12f);
        col.addView(plot, Ui.lp(Math.min(Ui.dp(this, 600), getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 96)), Ui.WRAP));
        Ui.margins(plot, 0, Ui.dp(this, 7), 0, 0);
        cast = Ui.text(this, "", 13, Ui.MUTED, Ui.MEDIUM);
        cast.setSingleLine(true);
        cast.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(cast, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(cast, 0, Ui.dp(this, 5), 0, 0);

        buttons = Ui.row(this);
        playBtn = Ui.button(this, "▶  Assistir", true);
        listBtn = Ui.button(this, "", false);
        trailerBtn = Ui.button(this, "Trailer", false);
        trailerBtn.setVisibility(View.GONE);
        buttons.addView(playBtn);
        buttons.addView(listBtn);
        buttons.addView(trailerBtn);
        col.addView(buttons);
        Ui.margins(buttons, 0, Ui.dp(this, series ? 10 : 18), 0, 0);
        updateListLabel();
        listBtn.setOnClickListener(v -> {
            boolean on = Store.toggleFavorite(this, asItem());
            updateListLabel();
            Toast.makeText(this, on ? "Adicionado à Minha lista" : "Removido da Minha lista", Toast.LENGTH_SHORT).show();
        });
        trailerBtn.setOnClickListener(v -> openTrailer());
        playBtn.setOnClickListener(v -> { if ("series".equals(type)) playSeriesDefault(); else playMovie(); });
        playBtn.setVisibility(series ? View.GONE : View.VISIBLE);

        error = Ui.text(this, "", 15, 0xFFFF6B6B, Ui.MEDIUM);
        error.setVisibility(View.GONE);
        col.addView(error);
        Ui.margins(error, 0, Ui.dp(this, 14), 0, 0);
        progress = new ProgressBar(this);
        root.addView(progress, Ui.flp(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.CENTER));

        // Série: temporadas + episódios.
        LinearLayout area = Ui.column(this);
        seriesArea = area;
        seriesArea.setVisibility(View.GONE);
        seasons = new TvRecyclerView(this);
        seasons.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        seasons.setAdapter(seasonAdapter);
        area.addView(seasons, Ui.lp(Ui.MATCH, Ui.dp(this, 36)));
        episodes = new TvRecyclerView(this);
        episodes.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        episodes.setClipToPadding(false);
        episodes.setClipChildren(false);
        episodes.setPadding(Ui.dp(this, 4), Ui.dp(this, 5), Ui.dp(this, 16), Ui.dp(this, 6));
        episodes.setAdapter(epAdapter);
        area.addView(episodes, Ui.lp(Ui.MATCH, 0, 1f));
        LinearLayout.LayoutParams ap = Ui.lp(Ui.MATCH, 0, 1f);
        ap.topMargin = Ui.dp(this, 9);
        col.addView(area, ap);

        setContentView(root);
        float d = getResources().getDisplayMetrics().density;
        if (image != null) ImageLoader.load(backdrop, image, (int) (640 * d), 0);
        if (!series) playBtn.requestFocus(); else listBtn.requestFocus();
        if (collection) { bindCollection(); return; }
        updatePlayLabel();
        load();
    }

    private String tuneMeta, tuneBackdrop;

    private Item asItem() {
        Item it = new Item();
        it.type = type; it.id = id; it.name = name; it.image = image; it.ext = ext; it.categoryId = categoryId == null ? "" : categoryId;
        return it;
    }

    // ---------- Coletânea: os filmes da franquia em ordem, na mesma faixa dos episódios ----------
    private void bindCollection() {
        progress.setVisibility(View.GONE);
        listBtn.setVisibility(View.GONE);
        films = Catalog.collectionFilms(id);
        if (films.isEmpty()) { error.setText("Esta coletânea não está disponível agora."); error.setVisibility(View.VISIBLE); return; }
        episodesBySeason = new JSONObject();
        JSONArray list = new JSONArray();
        int from = 0, to = 0;
        try {
            for (int k = 0; k < films.size(); k++) {
                Item f = films.get(k);
                JSONObject info = new JSONObject();
                info.put("movie_image", f.image == null ? "" : f.image);
                info.put("plot", f.plot == null ? "" : f.plot);
                JSONObject e = new JSONObject();
                e.put("id", f.id); e.put("title", Catalog.displayTitle(f.name)); e.put("episode_num", String.valueOf(k + 1));
                e.put("container_extension", f.ext == null ? "mp4" : f.ext); e.put("info", info);
                list.put(e);
                int y = Catalog.year(f);
                if (y > 0) { if (from == 0 || y < from) from = y; if (y > to) to = y; }
            }
            episodesBySeason.put("1", list);
        } catch (org.json.JSONException ignore) { }
        seasonKeys.clear();
        seasonKeys.add("1");
        seasons.setVisibility(View.GONE);
        kicker.setText(("Coletânea · " + films.size() + " filmes").toUpperCase(Locale.ROOT));
        badges.removeAllViews();
        if (from > 0) badges.addView(Ui.badge(this, from == to ? String.valueOf(from) : from + " – " + to, false));
        plot.setText("Todos os filmes de " + name + " em ordem de lançamento.");
        seriesArea.setVisibility(View.VISIBLE);
        playBtn.setVisibility(View.VISIBLE);
        selectSeason(0);
        updateSeriesPlay();
        playBtn.requestFocus();
    }

    private Store.Progress filmProgress(int k) {
        return k >= 0 && k < films.size() ? Store.progress(this, "movie", films.get(k).id) : null;
    }

    private void updateListLabel() { listBtn.setText(Store.isFavorite(this, type, id) ? "✓  Na minha lista" : "+  Minha lista"); }

    private void updatePlayLabel() {
        if (!"movie".equals(type)) return;
        Store.Progress pr = Store.progress(this, "movie", id);
        playBtn.setText(pr != null && pr.pos > 60000 && !pr.finished() ? "▶  Continuar" : "▶  Assistir");
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePlayLabel();
        if (episodesBySeason != null) { epAdapter.notifyDataSetChanged(); updateSeriesPlay(); }
    }

    private void load() {
        new Thread(() -> {
            try {
                JSONObject j = Api.info(type, id);
                runOnUiThread(() -> { if (!isFinishing()) bind(j); });
            } catch (Api.ApiException e) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    if (e.code == 401) { Nav.login(this); return; }
                    if ("movie".equals(type)) { playIfRequested(); return; }
                    error.setText(e.getMessage());
                    error.setVisibility(View.VISIBLE);
                });
            }
        }).start();
    }

    private void bind(JSONObject j) {
        progress.setVisibility(View.GONE);
        JSONObject info = j.optJSONObject("info");
        if (info == null) info = new JSONObject();
        String t = Hero.s(info, "name", "title");
        if ("movie".equals(type)) {
            JSONObject md = j.optJSONObject("movie_data");
            if (t.isEmpty()) t = Hero.s(md, "name");
            String e = Hero.s(md, "container_extension");
            if (!e.isEmpty()) ext = e;
        }
        if (!t.isEmpty()) { name = t; title.setText(t.toUpperCase(Locale.ROOT)); }
        String genre = Hero.s(info, "genre", "genres");
        seriesGenreMask = Catalog.genreMask(genre);
        String firstGenre = genre.split("[,/]")[0].trim();
        badges.removeAllViews();
        String year = Hero.s(info, "releasedate", "releaseDate", "year");
        if (year.length() >= 4) badges.addView(Ui.badge(this, year.substring(0, 4), false));
        String r = Hero.rating(Hero.s(info, "rating"));
        if (r != null) badges.addView(Ui.badge(this, "★ " + r, false));
        String dur = Hero.duration(info);
        if (dur != null && "movie".equals(type)) badges.addView(Ui.badge(this, dur, false));
        if (name != null && name.matches("(?i).*\\b(4k|uhd)\\b.*")) badges.addView(Ui.badge(this, "4K", true));
        String age = Hero.s(info, "age", "mpaa_rating", "certification");
        if (!age.isEmpty() && age.length() <= 5) badges.addView(Ui.badge(this, age, false));
        if ("series".equals(type) && !firstGenre.isEmpty() && firstGenre.length() <= 32)
            badges.addView(Ui.badge(this, firstGenre, false));
        String synopsis = Hero.s(info, "plot", "overview", "description", "synopsis");
        plot.setText(synopsis);
        plot.setVisibility(synopsis.isEmpty() ? View.GONE : View.VISIBLE);
        String actors = Hero.s(info, "cast", "actors");
        cast.setText(actors.isEmpty() ? "" : "Com " + actors);
        cast.setVisibility(actors.isEmpty() || (compact && "series".equals(type)) ? View.GONE : View.VISIBLE);
        String bd = Hero.backdropOf(info);
        if (bd == null) bd = Hero.s(info, "movie_image", "cover");
        tuneBackdrop = bd;
        StringBuilder tm = new StringBuilder();
        if (year.length() >= 4) tm.append(year.substring(0, 4));
        if (dur != null && "movie".equals(type)) tm.append(tm.length() > 0 ? "  ·  " : "").append(dur);
        if (r != null) tm.append(tm.length() > 0 ? "  ·  " : "").append("★ ").append(r);
        tuneMeta = tm.toString();
        float d = getResources().getDisplayMetrics().density;
        if (!bd.isEmpty()) ImageLoader.load(backdrop, bd, (int) (640 * d), 0);
        if (image == null || image.isEmpty()) image = Hero.s(info, "movie_image", "cover");
        seriesCover = Hero.s(info, "cover", "movie_image");
        trailer = Hero.s(info, "youtube_trailer", "trailer");
        trailerBtn.setVisibility(trailer.isEmpty() ? View.GONE : View.VISIBLE);
        if ("series".equals(type)) bindSeries(j);
        else kicker.setText(("Filme" + (firstGenre.isEmpty() ? "" : " · " + firstGenre)).toUpperCase(Locale.ROOT));
        playIfRequested();
    }

    private void playIfRequested() {
        if (!playNow) return;
        playNow = false;
        if ("series".equals(type)) playSeriesDefault();
        else playMovie();
    }

    private void openTrailer() {
        if (trailer == null || trailer.isEmpty()) return;
        String url = trailer.startsWith("http") ? trailer : "https://www.youtube.com/watch?v=" + trailer;
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (ActivityNotFoundException e) { Toast.makeText(this, "Nenhum app do YouTube neste aparelho.", Toast.LENGTH_LONG).show(); }
    }

    private void playMovie() {
        List<PlayQueue.Entry> q = new ArrayList<>();
        PlayQueue.Entry e = new PlayQueue.Entry("movie", id, ext == null ? "mp4" : ext, name, null);
        e.plot = plot.getText().toString();
        e.image = image;
        e.platform = Catalog.platformOfItem(asItem()); e.meta = tuneMeta; e.backdrop = tuneBackdrop;
        Store.Progress pr = Store.progress(this, "movie", id);
        if (pr != null && pr.pos > 60000 && !pr.finished()) e.startPosMs = pr.pos;
        q.add(e);
        PlayQueue.set(q, 0);
        startActivity(new Intent(this, VideoActivity.class));
    }

    // ---------- Série ----------

    private void bindSeries(JSONObject j) {
        episodesBySeason = j.optJSONObject("episodes");
        seasonKeys.clear();
        if (episodesBySeason != null) {
            Iterator<String> it = episodesBySeason.keys();
            while (it.hasNext()) {
                String key = it.next();
                JSONArray entries = episodesBySeason.optJSONArray(key);
                if (entries != null && entries.length() > 0) seasonKeys.add(key);
            }
        }
        Collections.sort(seasonKeys, (a, b) -> {
            try { return Integer.compare(Integer.parseInt(a), Integer.parseInt(b)); }
            catch (Exception e) { return a.compareTo(b); }
        });
        int realSeasons = 0;
        for (String k : seasonKeys) if (!"0".equals(k)) realSeasons++;
        kicker.setText(("Série" + (realSeasons > 0 ? " · " + realSeasons + (realSeasons == 1 ? " temporada" : " temporadas") : "")).toUpperCase(Locale.ROOT));
        if (seasonKeys.isEmpty()) {
            error.setText("Esta série ainda não tem episódios disponíveis.");
            error.setVisibility(View.VISIBLE);
            return;
        }
        seriesArea.setVisibility(View.VISIBLE);
        playBtn.setVisibility(View.VISIBLE);
        int start = 0;
        int[] at = locate(Store.lastEpisode(this, id));
        if (at != null) start = at[0];
        seasonAdapter.notifyDataSetChanged();
        selectSeason(start);
        updateSeriesPlay();
        playBtn.requestFocus();
        int[] resume = locate(resumeEpisode);
        resumeEpisode = null;
        if (resume != null) {
            selectSeason(resume[0]);
            playEpisode(resume[1]);
        }
    }

    private void selectSeason(int idx) {
        if (idx == currentSeason || idx < 0 || idx >= seasonKeys.size()) return;
        int previous = currentSeason;
        currentSeason = idx;
        if (previous >= 0) seasonAdapter.notifyItemChanged(previous);
        seasonAdapter.notifyItemChanged(idx);
        seasons.setFocusMemory(idx);
        seasons.scrollToPosition(idx);
        JSONArray eps = episodesBySeason.optJSONArray(seasonKeys.get(idx));
        List<JSONObject> list = new ArrayList<>();
        if (eps != null) for (int i = 0; i < eps.length(); i++) { JSONObject e = eps.optJSONObject(i); if (e != null) list.add(e); }
        epAdapter.items = list;
        epAdapter.notifyDataSetChanged();
        episodes.resetFocusMemory();
        episodes.scrollToPosition(0);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (event.getAction() == KeyEvent.ACTION_DOWN && currentSeason >= 0
                && (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN)) {
            View focus = getCurrentFocus();
            if (collection) {
                if (HomeActivity.isInside(focus, episodes) && key == KeyEvent.KEYCODE_DPAD_UP) { playBtn.requestFocus(); return true; }
                if (key == KeyEvent.KEYCODE_DPAD_DOWN && HomeActivity.isInside(focus, buttons)) { episodes.focusPosition(episodes.lastFocusedPosition()); return true; }
                return super.dispatchKeyEvent(event);
            }
            if (HomeActivity.isInside(focus, episodes) && key == KeyEvent.KEYCODE_DPAD_UP) {
                seasons.focusPosition(currentSeason);
                return true;
            }
            if (HomeActivity.isInside(focus, seasons)) {
                if (key == KeyEvent.KEYCODE_DPAD_UP) playBtn.requestFocus();
                else episodes.focusPosition(episodes.lastFocusedPosition());
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_DOWN && HomeActivity.isInside(focus, buttons)) {
                seasons.focusPosition(currentSeason);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    /** "Continuar T1:E2" quando há episódio começado; "Próximo" se terminou; senão "Assistir T1:E1". */
    private void updateSeriesPlay() {
        if (episodesBySeason == null || seasonKeys.isEmpty()) return;
        if (collection) {
            int pick = 0;
            boolean resume = false;
            for (int k = 0; k < films.size(); k++) {
                Store.Progress pr = filmProgress(k);
                if (pr != null && pr.pos > 60000 && !pr.finished()) { pick = k; resume = true; break; }
                if (pr != null && pr.finished()) pick = Math.min(k + 1, films.size() - 1);
            }
            playBtn.setText((resume ? "▶  Continuar Filme " : "▶  Assistir Filme ") + (pick + 1));
            playBtn.setTag(new int[]{0, pick});
            return;
        }
        String last = Store.lastEpisode(this, id);
        int[] at = locate(last);
        if (at != null) {
            Store.Progress pr = Store.progress(this, "series", last);
            if (pr != null && pr.finished()) {
                int[] nx = nextOf(at);
                if (nx != null) { playBtn.setText("▶  Próximo " + code(nx)); playBtn.setTag(nx); return; }
            }
            playBtn.setText("▶  Continuar " + code(at));
            playBtn.setTag(at);
            return;
        }
        int first = 0;
        while (first < seasonKeys.size() - 1 && "0".equals(seasonKeys.get(first))) first++;
        JSONArray eps = episodesBySeason.optJSONArray(seasonKeys.get(first));
        if (eps == null || eps.length() == 0) return;
        int[] f = {first, 0};
        playBtn.setText("▶  Assistir " + code(f));
        playBtn.setTag(f);
    }

    private JSONObject episodeAt(int[] at) {
        JSONArray eps = episodesBySeason.optJSONArray(seasonKeys.get(at[0]));
        return eps == null ? null : eps.optJSONObject(at[1]);
    }

    private String code(int[] at) {
        String s = seasonKeys.get(at[0]);
        JSONObject ep = episodeAt(at);
        String n = ep == null ? "" : ep.optString("episode_num", "");
        return ("0".equals(s) ? "Especial" : "T" + s) + (n.isEmpty() ? "" : ":E" + n);
    }

    private int[] locate(String episodeId) {
        if (episodeId == null || episodesBySeason == null) return null;
        for (int s = 0; s < seasonKeys.size(); s++) {
            JSONArray eps = episodesBySeason.optJSONArray(seasonKeys.get(s));
            if (eps == null) continue;
            for (int e = 0; e < eps.length(); e++) {
                JSONObject o = eps.optJSONObject(e);
                if (o != null && episodeId.equals(o.optString("id"))) return new int[]{s, e};
            }
        }
        return null;
    }

    private int[] nextOf(int[] at) {
        JSONArray eps = episodesBySeason.optJSONArray(seasonKeys.get(at[0]));
        if (eps != null && at[1] + 1 < eps.length()) return new int[]{at[0], at[1] + 1};
        for (int s = at[0] + 1; s < seasonKeys.size(); s++) {
            JSONArray n = episodesBySeason.optJSONArray(seasonKeys.get(s));
            if (n != null && n.length() > 0) return new int[]{s, 0};
        }
        return null;
    }

    private void playSeriesDefault() {
        Object tag = playBtn.getTag();
        if (!(tag instanceof int[])) return;
        int[] at = (int[]) tag;
        selectSeason(at[0]);
        playEpisode(at[1]);
    }

    private void playEpisode(int pos) {
        if (collection) {
            List<PlayQueue.Entry> fq = new ArrayList<>();
            for (Item f : films) {
                PlayQueue.Entry e = new PlayQueue.Entry("movie", f.id, f.ext == null ? "mp4" : f.ext, Catalog.displayTitle(f.name), null);
                e.image = f.image; e.plot = f.plot; e.platform = Catalog.platformOfItem(f);
                fq.add(e);
            }
            if (pos < 0 || pos >= fq.size()) return;
            Store.Progress pr = filmProgress(pos);
            if (pr != null && pr.pos > 60000 && !pr.finished()) fq.get(pos).startPosMs = pr.pos;
            PlayQueue.set(fq, pos);
            startActivity(new Intent(this, VideoActivity.class));
            return;
        }
        List<PlayQueue.Entry> q = new ArrayList<>();
        int selected = 0;
        int genreMask = seriesGenreMask;
        String platform = Catalog.platformOfItem(asItem());
        for (int s = 0; s < seasonKeys.size(); s++) {
            String season = seasonKeys.get(s);
            JSONArray episodes = episodesBySeason.optJSONArray(season);
            if (episodes == null) continue;
            for (int eIndex = 0; eIndex < episodes.length(); eIndex++) {
                JSONObject e = episodes.optJSONObject(eIndex);
                if (e == null || e.optString("id").isEmpty()) continue;
                if (s == currentSeason && eIndex == pos) selected = q.size();
                String eid = e.optString("id");
                String num = e.optString("episode_num", "");
                String et = Hero.s(e, "title");
                String sub = ("0".equals(season) ? "Especial" : "T" + season) + (num.isEmpty() ? "" : " · E" + num);
                String ce = Hero.s(e, "container_extension");
                PlayQueue.Entry entry = new PlayQueue.Entry("series", eid, ce.isEmpty() ? "mp4" : ce, et.isEmpty() ? name : et, name + " · " + sub);
                entry.image = seriesCover == null || seriesCover.isEmpty() ? image : seriesCover;
                entry.seriesId = id;
                entry.seriesName = name;
                entry.season = season;
                entry.plot = epPlot(e);
                entry.genreMask = genreMask;
                entry.platform = platform; entry.backdrop = tuneBackdrop; entry.poster = seriesCover == null || seriesCover.isEmpty() ? image : seriesCover;
                String still = epThumb(e);
                if (still != null) entry.image = still;
                q.add(entry);
            }
        }
        if (q.isEmpty()) return;
        pos = selected;
        if (pos >= 0 && pos < q.size()) {
            Store.Progress pr = Store.progress(this, "series", q.get(pos).id);
            if (pr != null && pr.pos > 60000 && !pr.finished()) q.get(pos).startPosMs = pr.pos;
        }
        PlayQueue.set(q, pos);
        startActivity(new Intent(this, VideoActivity.class));
    }

    private String yearSuffix(int position) {
        if (!collection || position >= films.size()) return "";
        int y = Catalog.year(films.get(position));
        return y > 0 ? " · " + y : "";
    }

    private String filmLine(int position) {
        if (position >= films.size()) return "";
        String r = Hero.rating(films.get(position).rating);
        return r == null ? "Toque OK para assistir." : "★ " + r + "  ·  Toque OK para assistir.";
    }

    static String epThumb(JSONObject e) {
        String t = Hero.s(e.optJSONObject("info"), "movie_image", "cover_big", "still_path", "thumbnail");
        if (t.isEmpty()) t = Hero.s(e, "movie_image", "cover", "still_path");
        return t.isEmpty() ? null : t;
    }

    static String epPlot(JSONObject e) {
        String p = Hero.s(e.optJSONObject("info"), "plot", "overview", "description", "synopsis");
        return p.isEmpty() ? Hero.s(e, "plot", "overview", "description", "synopsis") : p;
    }

    static String epDuration(JSONObject e) {
        String duration = Hero.duration(e.optJSONObject("info"));
        return duration == null ? Hero.duration(e) : duration;
    }

    class SeasonAdapter extends RecyclerView.Adapter<SeasonAdapter.VH> {
        class VH extends RecyclerView.ViewHolder {
            final TextView chip;
            VH(TextView chip) { super(chip); this.chip = chip; }
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            TextView chip = Ui.chip(DetailActivity.this, "");
            RecyclerView.LayoutParams size = new RecyclerView.LayoutParams(Ui.WRAP, Ui.MATCH);
            size.rightMargin = Ui.dp(DetailActivity.this, 8);
            chip.setLayoutParams(size);
            VH holder = new VH(chip);
            chip.setOnClickListener(view -> {
                int position = holder.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return;
                selectSeason(position);
                episodes.focusPosition(episodes.lastFocusedPosition());
            });
            return holder;
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            String season = seasonKeys.get(position);
            String label = "0".equals(season) ? "Especiais" : "Temporada " + season;
            JSONArray entries = episodesBySeason.optJSONArray(season);
            int size = entries == null ? 0 : entries.length();
            holder.chip.setText(label + "  ·  " + size + " ep.");
            holder.chip.setActivated(position == currentSeason);
            holder.chip.setContentDescription(label + ", " + size + (size == 1 ? " episódio" : " episódios"));
        }

        @Override public int getItemCount() { return seasonKeys.size(); }
    }

    class EpAdapter extends RecyclerView.Adapter<EpAdapter.VH> {
        List<JSONObject> items = new ArrayList<>();

        class VH extends RecyclerView.ViewHolder {
            final ImageView thumb;
            final TextView dur, state, name, desc;
            final FrameLayout track;
            final View bar;
            VH(View v, ImageView thumb, TextView dur, FrameLayout track, View bar, TextView state, TextView name, TextView desc) {
                super(v); this.thumb = thumb; this.dur = dur; this.track = track; this.bar = bar; this.state = state; this.name = name; this.desc = desc;
            }
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Activity c = DetailActivity.this;
            LinearLayout card = Ui.column(c);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(Ui.dp(c, compact ? 210 : 234), Ui.MATCH);
            lp.rightMargin = Ui.dp(c, 14);
            card.setLayoutParams(lp);
            float r = Ui.dp(c, 11);
            card.setBackground(Ui.states(Ui.round(0xFF221D45, r, Ui.GOLD, Ui.dp(c, 3)), null, Ui.round(Ui.SURFACE, r, Ui.STROKE, Ui.dp(c, 1))));
            int p = Ui.dp(c, 3);
            card.setPadding(p, p, p, p);
            card.setFocusable(true);
            card.setClickable(true);
            card.setClipToOutline(true);

            FrameLayout top = new FrameLayout(c);
            ImageView thumb = new ImageView(c);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(Ui.round(0xFF24305A, Ui.dp(c, 8)));
            top.addView(thumb, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
            TextView dur = Ui.text(c, "", 11, Ui.TEXT, Ui.BOLD);
            dur.setBackground(Ui.round(0xCC000000, Ui.dp(c, 5)));
            dur.setPadding(Ui.dp(c, 6), Ui.dp(c, 3), Ui.dp(c, 6), Ui.dp(c, 3));
            FrameLayout.LayoutParams dp = Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.END);
            dp.setMargins(0, Ui.dp(c, 8), Ui.dp(c, 8), 0);
            top.addView(dur, dp);
            FrameLayout track = new FrameLayout(c);
            track.setBackgroundColor(0x55FFFFFF);
            View bar = new View(c);
            bar.setBackgroundColor(Ui.GOLD);
            track.addView(bar, new FrameLayout.LayoutParams(0, Ui.MATCH));
            top.addView(track, Ui.flp(Ui.MATCH, Ui.dp(c, 4), Gravity.BOTTOM));
            card.addView(top, Ui.lp(Ui.MATCH, 0, 1f));

            LinearLayout body = Ui.column(c);
            body.setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6));
            TextView state = Ui.text(c, "", 11, Ui.PURPLE, Ui.BOLD);
            state.setLetterSpacing(0.08f);
            TextView name = Ui.text(c, "", 15, Ui.TEXT, Ui.BOLD);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            TextView desc = Ui.text(c, "", 12, Ui.MUTED, Ui.MEDIUM);
            desc.setMaxLines(compact ? 2 : 3);
            desc.setEllipsize(TextUtils.TruncateAt.END);
            desc.setLineSpacing(Ui.dp(c, 2), 1f);
            body.addView(state);
            body.addView(name);
            body.addView(desc);
            Ui.margins(name, 0, Ui.dp(c, 4), 0, 0);
            Ui.margins(desc, 0, Ui.dp(c, 5), 0, 0);
            card.addView(body, Ui.lp(Ui.MATCH, Ui.WRAP));

            VH vh = new VH(card, thumb, dur, track, bar, state, name, desc);
            card.setOnFocusChangeListener((v, has) -> {
                v.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(120).start();
                v.setTranslationZ(has ? 10f : 0f);
            });
            card.setOnClickListener(v -> {
                int pos = vh.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) playEpisode(pos);
            });
            return vh;
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            JSONObject e = items.get(position);
            String num = e.optString("episode_num", String.valueOf(position + 1));
            String et = Hero.s(e, "title");
            h.name.setText(et.isEmpty() ? "Episódio " + num : et);
            String plotText = epPlot(e);
            h.desc.setText(plotText.isEmpty() ? "Sinopse não informada pela origem." : plotText);
            Store.Progress pr = Store.progress(DetailActivity.this, collection ? "movie" : "series", e.optString("id"));
            String d = pr != null && pr.dur > 0 ? Hero.formatDuration(Math.max(1, pr.dur / 1000)) : epDuration(e);
            h.dur.setText(d == null ? "" : d);
            h.dur.setVisibility(d == null ? View.GONE : View.VISIBLE);
            String ep = collection ? "FILME " + num + yearSuffix(position) : "E" + (num.length() == 1 ? "0" + num : num);
            if (collection && plotText.isEmpty()) h.desc.setText(filmLine(position));
            if (pr != null && pr.finished()) { h.state.setText(ep + " · ASSISTIDO"); h.state.setTextColor(Ui.MUTED); }
            else if (pr != null && pr.pos > 30000) { h.state.setText(ep + " · CONTINUAR"); h.state.setTextColor(Ui.GOLD); }
            else { h.state.setText(ep); h.state.setTextColor(Ui.PURPLE); }
            float frac = pr == null ? 0f : (pr.finished() ? 1f : pr.fraction());
            h.track.setVisibility(frac > 0f ? View.VISIBLE : View.GONE);
            h.track.post(() -> {
                ViewGroup.LayoutParams p = h.bar.getLayoutParams();
                p.width = Math.round(h.track.getWidth() * frac);
                h.bar.setLayoutParams(p);
            });
            String thumb = epThumb(e);
            if (thumb == null) thumb = seriesCover;
            ImageLoader.load(h.thumb, thumb, Ui.dp(DetailActivity.this, 250), R.drawable.placeholder_poster);
            h.itemView.setContentDescription(h.state.getText() + ", " + h.name.getText()
                    + (d == null ? "" : ", " + d) + (plotText.isEmpty() ? "" : ". " + plotText));
        }

        @Override public int getItemCount() { return items.size(); }
    }
}
