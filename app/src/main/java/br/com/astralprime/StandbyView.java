package br.com.astralprime;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Modo de espera: tela preta com o ponto em que o vídeo parou. O texto muda de lugar a cada
 * minuto para não marcar a tela da TV.
 */
final class StandbyView extends FrameLayout {
    private static final long MOVE_MS = 60000;
    private static final int[] SPOTS = {
            Gravity.TOP | Gravity.START, Gravity.BOTTOM | Gravity.END, Gravity.BOTTOM | Gravity.START, Gravity.TOP | Gravity.END};

    private final LinearLayout box;
    private final TextView title, at;
    private int spot;
    private final Runnable move = new Runnable() {
        @Override public void run() {
            place(spot + 1);
            postDelayed(this, MOVE_MS);
        }
    };

    StandbyView(Context a) {
        super(a);
        setBackgroundColor(0xFF000000);
        setClickable(true);
        setVisibility(GONE);
        int side = Ui.dp(a, 56), edge = Ui.dp(a, 48);
        setPadding(side, edge, side, edge);
        box = Ui.column(a);
        box.setAlpha(0.62f);
        box.addView(Ui.kicker(a, "Modo de espera"));
        title = Ui.display(a, "", 28);
        title.setMaxLines(2);
        title.setMaxWidth(Ui.dp(a, 520));
        title.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(title);
        at = Ui.text(a, "", 16, Ui.GOLD, Ui.BOLD);
        box.addView(at);
        Ui.margins(at, 0, Ui.dp(a, 4), 0, 0);
        TextView help = Ui.text(a, "Aperte OK para continuar  ·  VOLTAR para sair do vídeo", 14, Ui.TEXT, Ui.MEDIUM);
        box.addView(help);
        Ui.margins(help, 0, Ui.dp(a, 14), 0, 0);
        addView(box, Ui.flp(Ui.WRAP, Ui.WRAP, SPOTS[0]));
    }

    void show(PlayQueue.Entry entry, long position) {
        String name = entry.title == null ? "" : entry.title;
        title.setText(entry.subtitle == null || entry.subtitle.isEmpty() ? name : entry.subtitle + " · " + name);
        at.setText("Parou em " + clock(position));
        place(0);
        setVisibility(VISIBLE);
        removeCallbacks(move);
        postDelayed(move, MOVE_MS);
    }

    void hide() {
        removeCallbacks(move);
        setVisibility(GONE);
    }

    private void place(int next) {
        spot = next % SPOTS.length;
        box.setLayoutParams(Ui.flp(Ui.WRAP, Ui.WRAP, SPOTS[spot]));
    }

    static String clock(long millis) {
        long s = Math.max(0, millis / 1000);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(move);
        super.onDetachedFromWindow();
    }
}
