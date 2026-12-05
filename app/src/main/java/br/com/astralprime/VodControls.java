package br.com.astralprime;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class VodControls extends FrameLayout {
    private final Activity activity;
    private final Player player;
    private TextView timeline, play;
    private ProgressBar progress;
    private LinearLayout actions;
    private long target = -1;

    VodControls(Activity activity, Player player) {
        super(activity);
        this.activity = activity;
        this.player = player;
        setVisibility(GONE);
        setPadding(dp(42), dp(28), dp(42), dp(24));
        setBackground(Ui.fade(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                0xEF0D0A1B, 0x66100D21, 0x540B0815, 0xF20D0A1B));
    }

    private int dp(int n) { return Ui.dp(activity, n); }

    private void heading(LinearLayout column, String eyebrow, String title, String plot) {
        column.addView(Ui.kicker(activity, eyebrow == null ? "" : eyebrow));
        TextView name = Ui.display(activity, title, 34);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        column.addView(name);
        if (plot != null && !plot.isEmpty()) {
            TextView synopsis = Ui.text(activity, plot, 15, Ui.TEXT, Ui.MEDIUM);
            synopsis.setMaxWidth(dp(620));
            synopsis.setMaxLines(3);
            synopsis.setEllipsize(TextUtils.TruncateAt.END);
            column.addView(synopsis);
        }
    }

    private TextView action(LinearLayout row, String label, boolean primary, Runnable callback) {
        TextView button = Ui.button(activity, label, primary);
        button.setOnClickListener(v -> callback.run());
        row.addView(button, Ui.lp(Ui.WRAP, dp(42)));
        Ui.margins(button, 0, 0, dp(9), 0);
        return button;
    }

    void showPlayback(PlayQueue.Entry entry, Runnable close, Runnable episodes) {
        removeAllViews();
        target = -1;
        LinearLayout header = Ui.column(activity);
        String label = entry.subtitle == null ? "Filme" : entry.subtitle;
        heading(header, label, entry.title, entry.plot);
        addView(header, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.TOP));
        LinearLayout bottom = Ui.column(activity);
        progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.GOLD));
        bottom.addView(progress, Ui.lp(Ui.MATCH, dp(8)));
        timeline = Ui.chip(activity, "");
        bottom.addView(timeline, Ui.lp(Ui.MATCH, dp(42)));
        timeline.setOnClickListener(v -> {
            if (target >= 0) player.seekTo(target);
            target = -1;
            update();
        });
        Ui.margins(timeline, 0, 0, 0, dp(10));
        actions = Ui.row(activity);
        bottom.addView(actions);
        action(actions, "↶ 10 s", false, () -> skip(-10000));
        play = action(actions, "", true, () -> {
            if (player.getPlayWhenReady()) {
                player.pause();
                update();
            } else {
                player.play();
                close.run();
            }
        });
        action(actions, "10 s ↷", false, () -> skip(10000));
        action(actions, "Áudio e legendas", false, this::settings);
        if (episodes != null) action(actions, "Episódios", false, episodes);
        addView(bottom, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
        update();
        setVisibility(VISIBLE);
        play.requestFocus();
    }

    boolean isTimelineFocused() { return timeline != null && timeline.hasFocus(); }
    boolean cancelSeek() {
        if (target < 0) return false;
        target = -1;
        update();
        return true;
    }
    private void skip(long amount) {
        if (player.isCurrentMediaItemSeekable()) player.seekTo(clamp(player.getCurrentPosition() + amount));
        update();
    }
    void preview(long amount) {
        if (player.isCurrentMediaItemSeekable()) {
            target = clamp((target < 0 ? player.getCurrentPosition() : target) + amount);
            update();
        }
    }
    private long clamp(long to) {
        long duration = player.getDuration();
        return Math.max(0L, duration == C.TIME_UNSET ? to : Math.min(to, duration - 1000));
    }
    private static String clock(long millis) {
        long s = Math.max(0, millis / 1000);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }
    void update() {
        if (timeline == null) return;
        String from = clock(player.getCurrentPosition());
        long total = player.getDuration();
        String duration = total == C.TIME_UNSET ? "" : " / " + clock(total);
        long shown = target < 0 ? player.getCurrentPosition() : target;
        progress.setVisibility(total > 0 ? VISIBLE : INVISIBLE);
        if (total > 0) progress.setProgress((int) Math.min(1000, 1000d * shown / total));
        timeline.setText(target < 0 ? from + duration + "     ·     ◀ ▶ para buscar" :
                from + " → " + clock(target) + duration + "     ·     OK confirma");
        play.setText(player.getPlayWhenReady() ? "Ⅱ Pausar" : "▶ Continuar");
    }

    private void settings() {
        new AlertDialog.Builder(activity).setTitle("Áudio, legendas e velocidade")
                .setItems(new String[]{"Áudio", "Legendas", "Velocidade"}, (d, choice) -> {
                    if (choice == 2) speed();
                    else tracks(choice == 0 ? C.TRACK_TYPE_AUDIO : C.TRACK_TYPE_TEXT);
                }).show();
    }

    private void speed() {
        float[] speeds = {0.75f, 1f, 1.25f, 1.5f, 2f};
        int active = -1;
        for (int i = 0; i < speeds.length; i++) if (speeds[i] == player.getPlaybackParameters().speed) active = i;
        new AlertDialog.Builder(activity).setTitle("Velocidade")
                .setSingleChoiceItems(new String[]{"0,75×", "Normal", "1,25×", "1,5×", "2×"}, active, (d, i) -> {
                    player.setPlaybackSpeed(speeds[i]);
                    d.dismiss();
                }).show();
    }

    private void tracks(int type) {
        boolean subtitles = type == C.TRACK_TYPE_TEXT;
        List<TrackSelectionOverride> options = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        int active = -1;
        if (subtitles) {
            options.add(null);
            labels.add("Desligadas");
            active = 0;
        }
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != type) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                androidx.media3.common.Format format = group.getTrackFormat(i);
                String name = format.language == null ? "" : Locale.forLanguageTag(format.language).getDisplayLanguage(new Locale("pt", "BR"));
                if (format.label != null && !format.label.isEmpty()) name = format.label;
                if (name.isEmpty() || "und".equals(name)) name = "Faixa " + (labels.size() + (subtitles ? 0 : 1));
                if (labels.contains(name)) name += " · Faixa " + (labels.size() + 1);
                if (group.isTrackSelected(i)) active = options.size();
                options.add(new TrackSelectionOverride(group.getMediaTrackGroup(), i));
                labels.add(name);
            }
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity).setTitle(subtitles ? "Legendas" : "Áudio");
        if (options.size() == (subtitles ? 1 : 0)) {
            dialog.setMessage(subtitles ? "Este vídeo não oferece legendas." : "Nenhuma faixa de áudio selecionável.")
                    .setPositiveButton("Fechar", null).show();
            return;
        }
        dialog.setSingleChoiceItems(labels.toArray(new String[0]), active, (d, i) -> {
            TrackSelectionOverride selection = options.get(i);
            var builder = player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type)
                    .setTrackTypeDisabled(type, selection == null);
            if (selection != null) builder.setOverrideForType(selection);
            player.setTrackSelectionParameters(builder.build());
            d.dismiss();
        }).show();
    }

    TextView showEnd(PlayQueue.Entry current, PlayQueue.Entry next, boolean seasonEnd,
                     Runnable start, Runnable cancel, Runnable episodes) {
        removeAllViews();
        timeline = null;
        target = -1;
        LinearLayout body = Ui.column(activity);
        body.setPadding(dp(8), dp(8), dp(8), dp(8));
        ImageView art = new ImageView(activity);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (!seasonEnd && next.image != null) {
            ImageLoader.load(art, next.image, dp(640), android.R.color.transparent, true);
            art.setAlpha(0.23f);
            addView(art, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        }
        if (seasonEnd) heading(body, "Você terminou a temporada " + current.season, current.seriesName, null);
        else heading(body, "A seguir · " + next.subtitle, next.title, next.plot);
        actions = Ui.row(activity);
        body.addView(actions);
        Ui.margins(actions, 0, dp(16), 0, 0);
        TextView primary;
        if (seasonEnd) {
            body.addView(Ui.text(activity, "O que achou da temporada?", 16, Ui.TEXT, Ui.BOLD), 3);
            primary = rating(actions, current);
            if (next != null) action(actions, "Começar temporada " + next.season, true, start);
            similar(body, current);
        } else {
            primary = action(actions, "▶ Próximo episódio", true, start);
            action(actions, "Ver créditos", false, cancel);
            if (episodes != null) action(actions, "Episódios", false, episodes);
        }
        int width = seasonEnd ? Ui.MATCH : Math.max(dp(260), getWidth() * 2 / 3 - dp(84));
        addView(body, Ui.flp(width, Ui.WRAP, Gravity.CENTER_VERTICAL | Gravity.START));
        setVisibility(VISIBLE);
        primary.requestFocus();
        return primary;
    }

    private TextView rating(LinearLayout row, PlayQueue.Entry entry) {
        String key = entry.seriesId + ":" + entry.season;
        var prefs = activity.getSharedPreferences("astral_season_ratings", Activity.MODE_PRIVATE);
        String[] choices = {"Não curti", "Gostei", "Amei"};
        List<TextView> buttons = new ArrayList<>();
        TextView selected = null;
        for (String choice : choices) {
            TextView button = action(row, choice, false, () -> {
                prefs.edit().putString(key, choice).apply();
                for (TextView b : buttons) b.setActivated(choice.contentEquals(b.getText()));
            });
            if (choice.equals(prefs.getString(key, ""))) { button.setActivated(true); selected = button; }
            buttons.add(button);
        }
        return selected == null ? buttons.get(1) : selected;
    }

    private void similar(LinearLayout body, PlayQueue.Entry entry) {
        Catalog.Section section = Catalog.peek("series");
        if (section == null || entry.genreMask == 0) return;
        List<Item> picks = new ArrayList<>();
        int samples = Math.min(256, section.all.size());
        for (int i = 0; i < samples; i++) {
            Item item = section.all.get((int) ((long) i * section.all.size() / samples));
            if (item.id == null || item.id.equals(entry.seriesId)) continue;
            int mask = item.metadataGenres >= 0 ? item.metadataGenres : Catalog.genreMask(item.genre);
            if ((mask & entry.genreMask) == 0 || (mask & (1 << Catalog.EROTIC)) != 0) continue;
            picks.add(item);
            if (picks.size() == 4) break;
        }
        if (picks.isEmpty()) return;
        TextView title = Ui.kicker(activity, "Porque você assistiu " + entry.seriesName);
        body.addView(title);
        Ui.margins(title, 0, dp(14), 0, dp(4));
        LinearLayout suggestions = Ui.row(activity);
        body.addView(suggestions);
        for (Item item : picks) {
            TextView b = action(suggestions, item.name, false, () -> { Nav.detail(activity, item); activity.finish(); });
            b.setMaxWidth(dp(145));
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.END);
        }
    }

    void clear() {
        timeline = null;
        target = -1;
        setVisibility(View.GONE);
        removeAllViews();
    }
}
