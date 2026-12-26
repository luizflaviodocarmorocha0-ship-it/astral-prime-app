package br.com.astralprime;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Por cima de filmes e episódios: pausa, linha do tempo, áudio e legendas, e o que vem depois do fim. */
final class VodControls extends FrameLayout implements SeekLine.OnSeek {

    /** O que os botões pedem à tela do vídeo. */
    interface Host {
        void closeControls();
        void leave();
        void openList();
        void playNext();
    }

    private final Activity activity;
    private final Player player;
    private final Host host;
    private SeekLine line;
    private TextView play, hint;
    private boolean pauseShown; // o que o botão principal mostra agora
    private long target = -1;   // ponto em escolha na linha do tempo

    VodControls(Activity activity, Player player, Host host) {
        super(activity);
        this.activity = activity;
        this.player = player;
        this.host = host;
        setVisibility(GONE);
    }

    private int dp(float n) { return Ui.dp(activity, n); }

    // ---------- Peças ----------

    /** Troca o que está na tela e devolve a área útil, longe das bordas. */
    private FrameLayout page() {
        line = null;
        target = -1;
        removeAllViews();
        FrameLayout page = new FrameLayout(activity);
        page.setPadding(dp(42), dp(28), dp(42), dp(24));
        addView(page, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        setVisibility(VISIBLE);
        return page;
    }

    /** O mesmo, sobre a imagem do título: a que está nos créditos ou já acabou. */
    private FrameLayout page(String image) {
        FrameLayout page = page();
        setBackgroundColor(Ui.STAGE);
        View shade = new View(activity);
        shade.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, 0xF50A0916, 0xC70A0916, 0x4D0A0916));
        addView(shade, 0, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        if (image == null) return page;
        ImageView art = new ImageView(activity);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(art, 0, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        ImageLoader.load(art, image, dp(640), android.R.color.transparent, true);
        return page;
    }

    /** Série ou "Filme", nome e sinopse. */
    static LinearLayout heading(Activity a, String place, String title, String plot) {
        LinearLayout column = Ui.column(a);
        column.addView(Ui.kicker(a, place == null ? "Filme" : place));
        TextView name = Ui.heading(a, title, 27);
        column.addView(name);
        Ui.margins(name, 0, Ui.dp(a, 5), 0, 0);
        if (plot != null && !plot.isEmpty()) {
            TextView synopsis = Ui.text(a, plot, 14, Ui.TEXT, Ui.MEDIUM);
            synopsis.setLineSpacing(0, Ui.lead(a, 1.35f));
            synopsis.setMaxWidth(Ui.dp(a, 620));
            synopsis.setMaxLines(3);
            synopsis.setEllipsize(TextUtils.TruncateAt.END);
            column.addView(synopsis);
            Ui.margins(synopsis, 0, Ui.dp(a, 8), 0, 0);
        }
        return column;
    }

    private TextView action(LinearLayout row, int icon, String label, boolean primary, Runnable callback) {
        TextView button = Ui.button(activity, label, primary);
        if (icon != 0) Ui.label(button, icon, label);
        button.setOnClickListener(v -> callback.run());
        row.addView(button);
        return button;
    }

    // ---------- Durante o vídeo ----------

    /** `list` é o nome da lista que a fila oferece ("Episódios", "Filmes"), ou null. */
    void showPlayback(PlayQueue.Entry entry, String list) {
        FrameLayout page = page();
        setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, 0xEF0D0A1B, 0x66100D21, 0x540B0815, 0xF20D0A1B));
        boolean touch = Ui.touch(activity);
        LinearLayout header = Ui.row(activity);
        header.setGravity(Gravity.TOP);
        if (touch) header.addView(Ui.iconButton(activity, R.drawable.ic_back, "Voltar", host::leave));
        header.addView(heading(activity, entry.place(), entry.name(), entry.plot), Ui.lp(0, Ui.WRAP, 1f));
        page.addView(header, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.TOP));

        LinearLayout bottom = Ui.column(activity), actions = Ui.row(activity);
        line = new SeekLine(activity, this);
        line.setOnFocusChangeListener((v, focused) -> update());
        bottom.addView(line, Ui.lp(Ui.MATCH, Ui.tap(activity, 36)));
        Ui.margins(line, 0, 0, 0, dp(8));
        bottom.addView(actions);
        action(actions, R.drawable.ic_rewind, "10 s", false, () -> skip(-10000));
        play = action(actions, R.drawable.ic_play, "Continuar", true, this::toggle);
        pauseShown = false;
        action(actions, R.drawable.ic_forward, "10 s", false, () -> skip(10000));
        action(actions, 0, "Áudio e legendas", false, this::settings);
        if (list != null) action(actions, 0, list, false, host::openList);
        hint = Ui.text(activity, "", 12, Ui.SOFT, Ui.SEMI);
        hint.setGravity(Gravity.END);
        if (!touch) actions.addView(hint, Ui.lp(0, Ui.WRAP, 1f));
        page.addView(bottom, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
        update();
        play.requestFocus();
    }

    private void toggle() {
        if (player.getPlayWhenReady()) {
            player.pause();
            update();
        } else {
            player.play();
            host.closeControls();
        }
    }

    void skip(long amount) {
        if (player.isCurrentMediaItemSeekable()) player.seekTo(clamp(player.getCurrentPosition() + amount));
        update();
    }

    private long clamp(long to) {
        long duration = player.getDuration();
        return Math.max(0, duration == C.TIME_UNSET ? to : Math.min(to, duration - 1000));
    }

    boolean isTimelineFocused() { return line != null && line.isFocused(); }

    /** Setas na linha do tempo: anda com o ponto em escolha; o vídeo só vai para lá com OK. */
    void preview(long amount) {
        if (!player.isCurrentMediaItemSeekable()) return;
        target = clamp((target < 0 ? player.getCurrentPosition() : target) + amount);
        update();
    }

    /** Desiste do ponto em escolha; false quando não havia nenhum. */
    boolean cancelSeek() {
        if (target < 0) return false;
        finish(false);
        return true;
    }

    boolean choosing() { return target >= 0; }

    @Override public void choose(float fraction) {
        target = clamp((long) (fraction * player.getDuration()));
        update();
    }

    @Override public void finish(boolean go) {
        if (go && target >= 0) player.seekTo(target);
        target = -1;
        update();
    }

    /** Acompanha o vídeo; chamado duas vezes por segundo enquanto os controles estão na tela. */
    void update() {
        if (line == null) return;
        long duration = player.getDuration(), shown = choosing() ? target : player.getCurrentPosition();
        boolean seekable = duration > 0 && player.isCurrentMediaItemSeekable();
        line.setVisibility(seekable ? VISIBLE : GONE);
        if (seekable) line.show(shown, duration, choosing());
        String help = choosing() ? "OK vai para " + SeekLine.clock(shown) + "  ·  VOLTAR cancela"
                : line.isFocused() ? "Esquerda e direita escolhem o ponto" : "";
        if (!help.contentEquals(hint.getText())) hint.setText(help);
        if (pauseShown != player.getPlayWhenReady()) {
            pauseShown = !pauseShown;
            Ui.label(play, pauseShown ? R.drawable.ic_pause : R.drawable.ic_play, pauseShown ? "Pausar" : "Continuar");
        }
    }

    // ---------- Áudio, legendas e velocidade ----------

    private void settings() {
        Dialogs.choose(activity, "Áudio, legendas e velocidade", null, Arrays.asList("Áudio", "Legendas", "Velocidade"), choice -> {
            if (choice == 2) speed();
            else tracks(choice == 0 ? C.TRACK_TYPE_AUDIO : C.TRACK_TYPE_TEXT);
        });
    }

    private void speed() {
        float[] speeds = {.75f, 1f, 1.25f, 1.5f, 2f};
        int active = 1;
        for (int i = 0; i < speeds.length; i++) if (speeds[i] == player.getPlaybackParameters().speed) active = i;
        Dialogs.choose(activity, "Velocidade", null, Arrays.asList("0,75×", "Normal", "1,25×", "1,5×", "2×"),
                i -> player.setPlaybackSpeed(speeds[i]), active);
    }

    private void tracks(int type) {
        boolean subtitles = type == C.TRACK_TYPE_TEXT;
        List<TrackSelectionOverride> options = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        int active = 0;
        if (subtitles) {
            options.add(null);
            labels.add("Desligadas");
        }
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != type) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                String name = trackName(group.getTrackFormat(i));
                if (name.isEmpty()) name = "Faixa " + (labels.size() + (subtitles ? 0 : 1));
                if (labels.contains(name)) name += " · Faixa " + (labels.size() + 1);
                if (group.isTrackSelected(i)) active = options.size();
                options.add(new TrackSelectionOverride(group.getMediaTrackGroup(), i));
                labels.add(name);
            }
        }
        if (options.size() == (subtitles ? 1 : 0)) {
            Toast.makeText(activity, subtitles ? "Este vídeo não oferece legendas." : "Este vídeo só tem um áudio.", Toast.LENGTH_SHORT).show();
            return;
        }
        Dialogs.choose(activity, subtitles ? "Legendas" : "Áudio", null, labels, i -> {
            TrackSelectionOverride chosen = options.get(i);
            TrackSelectionParameters.Builder selection = player.getTrackSelectionParameters().buildUpon()
                    .clearOverridesOfType(type).setTrackTypeDisabled(type, chosen == null);
            if (chosen != null) selection.setOverrideForType(chosen);
            player.setTrackSelectionParameters(selection.build());
        }, active);
    }

    /** Nome dado pelo arquivo; senão, o idioma em português. */
    private static String trackName(Format format) {
        if (format.label != null && !format.label.isEmpty()) return format.label;
        if (format.language == null || "und".equals(format.language)) return "";
        String name = Locale.forLanguageTag(format.language).getDisplayLanguage(new Locale("pt", "BR"));
        return name.isEmpty() ? "" : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    // ---------- Fim: o que vem depois ----------

    private TextView next;
    private String nextLabel;

    /** O próximo da fila, durante os créditos ou depois do fim. */
    void showNext(PlayQueue.Entry current, PlayQueue.Entry coming, String list, boolean finished) {
        FrameLayout page = page(TextUtils.isEmpty(coming.art) ? coming.image : coming.art);
        boolean film = coming.seriesId == null;
        nextLabel = film ? "Próximo filme" : coming.sameSeason(current) ? "Próximo episódio" : "Próxima temporada";
        LinearLayout body = heading(activity, film ? "A seguir" : "A seguir · " + coming.episode, coming.name(), coming.plot), actions = Ui.row(activity);
        body.addView(actions);
        Ui.margins(actions, 0, dp(18), 0, 0);
        next = action(actions, R.drawable.ic_play, nextLabel, true, host::playNext);
        action(actions, 0, finished ? "Voltar" : "Ver créditos", false, finished ? host::leave : host::closeControls);
        if (list != null) action(actions, 0, list, false, host::openList);
        page.addView(body, Ui.flp(dp(560), Ui.WRAP, Gravity.CENTER_VERTICAL | Gravity.START));
        next.requestFocus();
    }

    /** Quanto falta para o próximo começar sozinho. */
    void countdown(long seconds) { next.setText(nextLabel + " · " + seconds + " s"); }

    void clear() {
        page();
        setVisibility(GONE);
    }
}
