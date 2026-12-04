package br.com.astralprime;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/** Detalhe de filme (botão Assistir) ou série (temporadas + episódios), nativo para TV. */
public class DetailActivity extends Activity {

    private String type, id, name, ext;
    private TextView title, meta, plot, error;
    private ImageView poster, backdrop;
    private Button play;
    private ProgressBar progress;
    private View seasonsScroll;
    private LinearLayout seasons;
    private TvRecyclerView episodes;

    private final List<String> seasonKeys = new ArrayList<>();
    private JSONObject episodesBySeason;
    private final EpAdapter epAdapter = new EpAdapter();
    private int currentSeason = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Api.init(this);
        setContentView(R.layout.activity_detail);
        Intent i = getIntent();
        type = i.getStringExtra("type");
        id = i.getStringExtra("id");
        name = i.getStringExtra("name");
        ext = i.getStringExtra("ext");

        title = findViewById(R.id.title);
        meta = findViewById(R.id.meta);
        plot = findViewById(R.id.plot);
        error = findViewById(R.id.error);
        poster = findViewById(R.id.poster);
        backdrop = findViewById(R.id.backdrop);
        play = findViewById(R.id.play);
        progress = findViewById(R.id.progress);
        seasonsScroll = findViewById(R.id.seasons_scroll);
        seasons = findViewById(R.id.seasons);
        episodes = findViewById(R.id.episodes);
        episodes.setLayoutManager(new LinearLayoutManager(this));
        episodes.setAdapter(epAdapter);
        episodes.setAllowUpExit(true);

        title.setText(name);
        float d = getResources().getDisplayMetrics().density;
        ImageLoader.load(poster, i.getStringExtra("image"), (int) (190 * d), R.drawable.placeholder_poster);

        play.setOnClickListener(v -> {
            List<PlayQueue.Entry> q = new ArrayList<>();
            q.add(new PlayQueue.Entry("movie", id, ext == null ? "mp4" : ext, name, null));
            PlayQueue.set(q, 0);
            startActivity(new Intent(this, VideoActivity.class));
        });
        if ("movie".equals(type)) { play.setVisibility(View.VISIBLE); play.requestFocus(); }
        load();
    }

    private void load() {
        new Thread(() -> {
            try {
                JSONObject j = Api.info(type, id);
                runOnUiThread(() -> { if (!isFinishing()) bind(j); });
            } catch (Api.ApiException e) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    if ("movie".equals(type)) return; // o filme ainda pode tocar sem os detalhes
                    error.setText(e.getMessage());
                    error.setVisibility(View.VISIBLE);
                });
            }
        }).start();
    }

    private static String s(JSONObject o, String... keys) {
        if (o == null) return "";
        for (String k : keys) {
            String v = o.optString(k, "");
            if (v != null && !v.isEmpty() && !"null".equals(v)) return v.trim();
        }
        return "";
    }

    private void bind(JSONObject j) {
        progress.setVisibility(View.GONE);
        JSONObject info = j.optJSONObject("info");
        String t = s(info, "name", "title");
        if ("movie".equals(type)) {
            JSONObject md = j.optJSONObject("movie_data");
            if (t.isEmpty()) t = s(md, "name");
            String e = s(md, "container_extension");
            if (!e.isEmpty()) ext = e;
        }
        if (!t.isEmpty()) { name = t; title.setText(t); }

        List<String> m = new ArrayList<>();
        String year = s(info, "releasedate", "releaseDate", "year");
        if (year.length() >= 4) m.add(year.substring(0, 4));
        String genre = s(info, "genre");
        if (!genre.isEmpty()) m.add(genre);
        String dur = s(info, "duration");
        if (!dur.isEmpty()) m.add(dur);
        String rating = s(info, "rating");
        if (!rating.isEmpty() && !"0".equals(rating)) m.add("★ " + rating);
        meta.setText(join(m));
        String summary=s(info, "plot", "description");
        String cast=s(info,"cast");
        plot.setText(cast.isEmpty()?summary:summary+"\n\nCom "+cast);

        float d = getResources().getDisplayMetrics().density;
        String bd = null;
        JSONArray arr = info != null ? info.optJSONArray("backdrop_path") : null;
        if (arr != null && arr.length() > 0) bd = arr.optString(0, null);
        if (bd == null || bd.isEmpty()) bd = s(info, "movie_image", "cover");
        if (bd != null && !bd.isEmpty()) ImageLoader.load(backdrop, bd, (int) (480 * d), 0);
        String img = s(info, "movie_image", "cover");
        if (!img.isEmpty() && getIntent().getStringExtra("image") == null) ImageLoader.load(poster, img, (int) (190 * d), R.drawable.placeholder_poster);

        if ("series".equals(type)) bindSeries(j);
    }

    private void bindSeries(JSONObject j) {
        episodesBySeason = j.optJSONObject("episodes");
        seasonKeys.clear();
        if (episodesBySeason != null) {
            Iterator<String> it = episodesBySeason.keys();
            while (it.hasNext()) seasonKeys.add(it.next());
        }
        Collections.sort(seasonKeys, (a, b) -> {
            try { return Integer.compare(Integer.parseInt(a), Integer.parseInt(b)); }
            catch (Exception e) { return a.compareTo(b); }
        });
        if (seasonKeys.isEmpty()) {
            error.setText("Esta série ainda não tem episódios disponíveis.");
            error.setVisibility(View.VISIBLE);
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        seasons.removeAllViews();
        for (int i = 0; i < seasonKeys.size(); i++) {
            final int idx = i;
            String k = seasonKeys.get(i);
            TextView chip = new TextView(this);
            chip.setText("0".equals(k) ? "Especiais" : "Temporada " + k);
            chip.setTextColor(getResources().getColor(R.color.text));
            chip.setTextSize(14);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding((int) (18 * d), 0, (int) (18 * d), 0);
            chip.setBackgroundResource(R.drawable.chip_bg);
            chip.setFocusable(true);
            chip.setClickable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (int) (42 * d));
            lp.rightMargin = (int) (10 * d);
            chip.setLayoutParams(lp);
            chip.setOnFocusChangeListener((v, has) -> { if (has) selectSeason(idx); });
            chip.setOnClickListener(v -> { selectSeason(idx); episodes.focusPosition(0); });
            seasons.addView(chip);
        }
        seasonsScroll.setVisibility(View.VISIBLE);
        episodes.setVisibility(View.VISIBLE);
        selectSeason(0);
        seasons.getChildAt(0).requestFocus();
    }

    private void selectSeason(int idx) {
        if (idx == currentSeason) return;
        currentSeason = idx;
        for (int i = 0; i < seasons.getChildCount(); i++) seasons.getChildAt(i).setActivated(i == idx);
        JSONArray eps = episodesBySeason.optJSONArray(seasonKeys.get(idx));
        List<JSONObject> list = new ArrayList<>();
        if (eps != null) for (int i = 0; i < eps.length(); i++) { JSONObject e = eps.optJSONObject(i); if (e != null) list.add(e); }
        java.util.Set<Integer> numbers=new java.util.HashSet<>();
        boolean ordered=true;
        for(JSONObject episode:list){int number=episode.optInt("episode_num",-1);if(number<0||!numbers.add(number)){ordered=false;break;}}
        if(ordered)Collections.sort(list,(first,second)->Integer.compare(first.optInt("episode_num"),second.optInt("episode_num")));
        epAdapter.items = list;
        epAdapter.notifyDataSetChanged();
        episodes.resetFocusMemory();
        episodes.scrollToPosition(0);
    }

    private void playEpisode(int pos) {
        List<PlayQueue.Entry> q = new ArrayList<>();
        String season = seasonKeys.get(currentSeason);
        for (JSONObject e : epAdapter.items) {
            String eid = e.optString("id");
            String num = e.optString("episode_num", "");
            String et = episodeTitle(e);
            String sub = ("0".equals(season) ? "Especial" : "T" + season) + (num.isEmpty() ? "" : " · E" + num);
            q.add(new PlayQueue.Entry("series", eid, s(e, "container_extension").isEmpty() ? "mp4" : s(e, "container_extension"),
                    et.isEmpty() ? name : et, name + " · " + sub));
        }
        PlayQueue.set(q, pos);
        startActivity(new Intent(this, VideoActivity.class));
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) { if (sb.length() > 0) sb.append("  •  "); sb.append(p); }
        return sb.toString();
    }

    private static String episodeTitle(JSONObject episode){
        String title=s(episode,"title","name");
        String nested=s(episode.optJSONObject("info"),"title","name");
        return (title.isEmpty()||title.matches("(?i)epis[oó]dio\\s*\\d*"))&&!nested.isEmpty()?nested:title;
    }

    class EpAdapter extends RecyclerView.Adapter<EpAdapter.VH> {
        List<JSONObject> items = new ArrayList<>();

        class VH extends RecyclerView.ViewHolder {
            final TextView num, name, dur, synopsis;
            final ImageView artwork;
            VH(View v) {
                super(v);
                num = v.findViewById(R.id.num);
                name = v.findViewById(R.id.name);
                dur = v.findViewById(R.id.dur);
                synopsis = v.findViewById(R.id.episode_synopsis);
                artwork = v.findViewById(R.id.episode_art);
                v.setOnClickListener(view -> {
                    int p = getBindingAdapterPosition();
                    if (p != RecyclerView.NO_POSITION) playEpisode(p);
                });
            }
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_episode, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            JSONObject e = items.get(position);
            String n = e.optString("episode_num", "");
            h.num.setText(n.isEmpty() ? String.valueOf(position + 1) : n);
            String t = episodeTitle(e);
            h.name.setText(t.isEmpty() ? "Episódio " + (position + 1) : t);
            JSONObject info=e.optJSONObject("info");
            String duration=s(info,"duration");
            if(duration.isEmpty()&&info!=null&&info.optInt("duration_secs")>0)duration=Math.round(info.optInt("duration_secs")/60f)+" min";
            h.dur.setText(duration);
            String image=s(info,"still_path","movie_image","thumbnail","thumbnail_url","image","cover");
            if(image.isEmpty())image=s(e,"still_path","movie_image","thumbnail","thumbnail_url","image","cover");
            LinearLayout.LayoutParams size=(LinearLayout.LayoutParams)h.artwork.getLayoutParams();
            size.width=TvQr.dp(DetailActivity.this,112);
            ImageLoader.load(h.artwork,image,size.width,R.drawable.placeholder_poster);
            String summary=s(info,"plot","overview","description","synopsis");
            if(summary.isEmpty())summary=s(e,"plot","overview","description","synopsis");
            h.synopsis.setText(summary);
            h.synopsis.setVisibility(summary.isEmpty()?View.GONE:View.VISIBLE);
        }

        @Override public int getItemCount() { return items.size(); }
    }
}
