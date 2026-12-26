package br.com.astralprime;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** A lista tem um único player de prévia. O foco rápido só atualiza a interface. */
@OptIn(markerClass = UnstableApi.class)
final class ChannelPreview extends LinearLayout {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(1), new ThreadPoolExecutor.DiscardOldestPolicy());
    private final PlayerView playerView;
    private final ImageView logo;
    private final View cover;
    private final TextView monogram, label, quality, number, channel, area, program, start, end, first, second;
    private final LinearLayout timing;
    private final ProgressBar progress;
    private ExoPlayer player;
    private Item selected;
    private ChannelListRow selectedRow;
    private boolean previewAllowed;
    private String fallbackLogo;
    private int generation;

    ChannelPreview(Context c) {
        super(c);
        setOrientation(VERTICAL);
        worker.allowCoreThreadTimeOut(true);
        setFocusable(false);

        AspectRatioFrameLayout video = new AspectRatioFrameLayout(c);
        video.setAspectRatio(16f / 9);
        GradientDrawable stage = Ui.fade(GradientDrawable.Orientation.TL_BR, 0xFF2A2160, Ui.PANEL, Ui.BG);
        stage.setCornerRadius(dp(12));
        video.setBackground(stage);
        video.setClipToOutline(true);
        addView(video, Ui.lp(Ui.MATCH, Ui.WRAP));
        playerView = new PlayerView(c);
        playerView.setUseController(false);
        playerView.setShutterBackgroundColor(Color.TRANSPARENT);
        playerView.setFocusable(false);
        playerView.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        playerView.setVisibility(INVISIBLE);
        video.addView(playerView, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));

        cover = new View(c);
        cover.setBackground(Ui.fade(GradientDrawable.Orientation.TL_BR, 0xFF2F2668, 0xFF1A1739, Ui.BG));
        video.addView(cover, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        monogram = text(28, Ui.GOLD);
        monogram.setGravity(Gravity.CENTER);
        monogram.setBackground(Ui.round(0xFF272348, dp(15), 0xFF63558C, dp(1)));
        video.addView(monogram, Ui.flp(dp(68), dp(56), Gravity.CENTER));
        logo = new ImageView(c);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        video.addView(logo, Ui.flp(dp(90), dp(56), Gravity.CENTER));
        label = Ui.badge(c, "", false);
        label.setBackground(Ui.round(Ui.LIVE, dp(6)));
        FrameLayout.LayoutParams lp = Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.START);
        lp.setMargins(dp(9), dp(8), 0, 0);
        video.addView(label, lp);
        quality = Ui.badge(c, "", true);
        FrameLayout.LayoutParams qp = Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.END);
        qp.setMargins(0, dp(8), dp(8), 0);
        video.addView(quality, qp);

        LinearLayout meta = Ui.row(c);
        addView(meta, Ui.lp(Ui.WRAP, Ui.WRAP));
        Ui.margins(meta, 0, dp(10), 0, dp(3));
        number = text(18, Ui.GOLD);
        channel = text(16, Ui.TEXT);
        area = text(11, Ui.MUTED);
        meta.addView(number);
        meta.addView(channel, Ui.lp(Ui.WRAP, Ui.WRAP, 1f)); // comprido demais, encolhe para a região caber
        meta.addView(area);
        Ui.margins(channel, dp(8), 0, dp(8), 0);
        program = Ui.heading(c, "", 24);
        program.setMaxLines(2);
        program.setEllipsize(TextUtils.TruncateAt.END);
        addView(program);
        timing = Ui.row(c);
        start = text(11, Ui.TEXT);
        end = text(11, Ui.TEXT);
        progress = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressTintList(ColorStateList.valueOf(Ui.GOLD));
        timing.addView(start);
        timing.addView(progress, Ui.lp(0, dp(8), 1f));
        Ui.margins(progress, dp(8), 0, dp(8), 0);
        timing.addView(end);
        addView(timing);
        first = scheduleLine();
        second = scheduleLine();
        clear();
    }

    private int dp(int n) { return Ui.dp(getContext(), n); }
    private TextView text(int sp, int color) {
        TextView t = Ui.text(getContext(), "", sp, color, Ui.BOLD);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private TextView scheduleLine() {
        TextView line = text(13, Ui.TEXT);
        line.setPadding(0, dp(7), 0, 0);
        addView(line, Ui.lp(Ui.MATCH, Ui.WRAP));
        return line;
    }

    void show(Item item, String art, boolean allowVideo, ChannelListRow row) {
        stop();
        selected = item;
        selectedRow = row;
        previewAllowed = allowVideo && Api.severalScreens; // com uma tela só, a prévia derrubaria quem está assistindo
        fallbackLogo = art;
        setVisibility(VISIBLE);
        number.setText(item.num);
        channel.setText(item.name);
        area.setText(item.subtitle);
        quality.setText(item.quality);
        quality.setVisibility(TextUtils.isEmpty(item.quality) ? GONE : VISIBLE);
        showArtwork();
        int request = generation;
        schedule(Epg.cached(item.id));
        ui.postDelayed(() -> {
            Epg.load(item.id, (id, programs) -> {
                if (request != generation) return;
                schedule(programs);
                if (row != null) row.showProgram(id, Epg.now(programs, System.currentTimeMillis()));
            });
            if (previewAllowed && hasWindowFocus() && isShown()
                    && DevicePerformance.allowsVideoPreview(getContext())) resolve(item, request);
        }, 650);
    }

    private void schedule(List<Epg.Program> programs) {
        long now = System.currentTimeMillis();
        Epg.Program current = Epg.now(programs, now);
        program.setText(current == null ? (programs == null ? "Programação" : "Programação indisponível") : current.title);
        timing.setVisibility(current == null ? GONE : VISIBLE);
        if (current != null) {
            start.setText(Epg.hhmm(current.start));
            end.setText(Epg.hhmm(current.end));
            progress.setProgress(Math.round(current.progress(now) * 1000));
        }
        Epg.Program next = Epg.next(programs, current == null ? now : current.end);
        scheduleText(first, next);
        scheduleText(second, next == null ? null : Epg.next(programs, next.end));
    }

    private void scheduleText(TextView view, Epg.Program program) {
        view.setVisibility(program == null ? GONE : VISIBLE);
        if (program != null) view.setText(Epg.hhmm(program.start) + "   " + program.title);
    }

    void region(String title, String detail, List<String> states, List<Channels.Channel> channels, String art, ChannelListRow row) {
        stop();
        selected = null;
        selectedRow = row;
        fallbackLogo = art;
        setVisibility(VISIBLE);
        number.setText("");
        channel.setText(title);
        area.setText("");
        quality.setVisibility(GONE);
        timing.setVisibility(GONE);
        first.setVisibility(GONE);
        second.setVisibility(GONE);
        program.setText(detail);
        area.setText(TextUtils.join(" · ", states));
        if (!channels.isEmpty()) {
            first.setText(channels.size() + (channels.size() == 1 ? " canal" : " canais"));
            first.setVisibility(VISIBLE);
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < Math.min(3, channels.size()); i++) {
                if (i > 0) names.append("  ·  ");
                names.append(channels.get(i).name);
            }
            second.setText(names);
            second.setVisibility(VISIBLE);
        }
        showArtwork();
    }

    private void showArtwork() {
        logo.setVisibility(VISIBLE);
        cover.setVisibility(VISIBLE);
        playerView.setVisibility(INVISIBLE);
        label.setText(selected == null ? "REGIÕES" : "AO VIVO");
        String name = selected == null ? String.valueOf(channel.getText()) : selected.name;
        monogram.setText(Logos.initials(name));
        monogram.setVisibility(VISIBLE);
        ImageLoader.load(logo, fallbackLogo, Channels.fallbackLogo(selected == null ? null : selected.channelKey, name),
                dp(180), android.R.color.transparent, true,
                bitmap -> monogram.setVisibility(INVISIBLE));
    }

    private void resolve(Item item, int request) {
        if (item.id == null || !item.id.matches("[0-9]{1,12}") || worker.isShutdown()) return;
        label.setText("Carregando prévia");
        worker.execute(() -> {
            try {
                Api.Play source = Api.play("live", item.id, null);
                ui.post(() -> {
                    if (request == generation && hasWindowFocus() && isShown()) play(source, request);
                });
            } catch (Api.ApiException e) {
                ui.post(() -> { if (request == generation) label.setText("Prévia indisponível"); });
            }
        });
    }

    private void play(Api.Play source, int request) {
        MediaItem media = PreviewMedia.media(source);
        if (media == null) { label.setText("Prévia indisponível"); return; }
        player = PreviewMedia.create(getContext(), false);
        Runnable timeout = () -> {
            if (request != generation) return;
            releasePlayer();
            showArtwork();
            label.setText("Prévia indisponível");
        };
        ui.postDelayed(timeout, 9500);
        player.addListener(new Player.Listener() {
            @Override public void onRenderedFirstFrame() {
                if (request != generation) return;
                ui.removeCallbacks(timeout);
                logo.setVisibility(INVISIBLE);
                monogram.setVisibility(INVISIBLE);
                cover.setVisibility(INVISIBLE);
                label.setText("AO VIVO · SEM SOM");
                ui.postDelayed(() -> { if (request == generation) { releasePlayer(); showArtwork(); } }, 20000);
            }
            @Override public void onPlayerError(PlaybackException error) {
                ui.removeCallbacks(timeout);
                if (request == generation) ui.post(timeout);
            }
        });
        playerView.setPlayer(player);
        playerView.setVisibility(VISIBLE);
        player.setMediaItem(media);
        player.prepare();
        player.play();
    }

    private void releasePlayer() {
        playerView.setPlayer(null);
        if (player != null) { player.release(); player = null; }
    }

    void stop() {
        generation++;
        ui.removeCallbacksAndMessages(null);
        worker.getQueue().clear();
        releasePlayer();
    }

    void clearFor(ChannelListRow row) {
        if (selectedRow == row) {
            if (selected != null) show(selected, fallbackLogo, false, null);
            else clear();
        }
    }

    void clear() {
        stop();
        selected = null;
        selectedRow = null;
        setVisibility(INVISIBLE);
    }

    void dispose() { clear(); worker.shutdownNow(); }

    @Override protected void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (selected == null) return;
        if (!focused) { stop(); showArtwork(); }
        else if (selectedRow != null && selectedRow.hasFocus()) show(selected, fallbackLogo, previewAllowed, selectedRow);
    }
}
