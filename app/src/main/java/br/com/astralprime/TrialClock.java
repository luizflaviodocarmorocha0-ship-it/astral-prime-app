package br.com.astralprime;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Relógio do teste grátis, no alto da tela: o anel, o tempo que resta e o botão de assinar. */
final class TrialClock extends LinearLayout {
    static final long LENGTH_MS = 2 * 3600000L;

    private final Runnable expired, tick = this::tick;
    private final Ring ring;
    private final TextView time, action;
    private int tone;

    TrialClock(Context c, Runnable subscribe, Runnable expired, OnKeyListener keys) {
        super(c);
        this.expired = expired;
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Ui.dp(c, 7), Ui.dp(c, 3), Ui.dp(c, 4), Ui.dp(c, 3));
        setVisibility(GONE);
        ring = new Ring(c, 2.5f);
        ring.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(ring, Ui.lp(Ui.dp(c, 21), Ui.dp(c, 21)));
        LinearLayout words = Ui.column(c);
        TextView label = Ui.kicker(c, "Teste grátis");
        label.setTextSize(9);
        words.addView(label);
        time = Ui.heading(c, "", 10.5f);
        words.addView(time);
        addView(words, Ui.lp(Ui.WRAP, Ui.WRAP));
        Ui.margins(words, Ui.dp(c, 6), 0, Ui.dp(c, 6), 0);
        action = Ui.button(c, "Assinar", true);
        action.setTextSize(10);
        action.setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 10), 0);
        action.setOnClickListener(v -> subscribe.run());
        action.setOnKeyListener(keys);
        addView(action, Ui.lp(Ui.WRAP, Ui.tap(c, 25)));
    }

    void start() { stop(); tick(); }

    void stop() { removeCallbacks(tick); }

    boolean focus() { return getVisibility() == VISIBLE && action.requestFocus(); }

    private void tick() {
        long end = Api.trialEndsAt, left = end - System.currentTimeMillis();
        setVisibility(left > 0 ? VISIBLE : GONE);
        if (left > 0) show(left);
        else if (end > 0) { expired.run(); return; }
        postDelayed(tick, left > 0 ? Math.min(1000, left) : 15000);
    }

    private void show(long left) {
        long minutes = (left + 59999) / 60000;
        time.setText(minutes < 60 ? minutes + " min" : String.format(Locale.ROOT, "%d h %02d min", minutes / 60, minutes % 60));
        int color = minutes <= 10 ? Ui.ERROR : minutes <= 30 ? 0xFFFFB86B : Ui.GOLD;
        ring.set(Math.min(1f, left / (float) LENGTH_MS), "", "", color);
        if (color == tone) return;
        tone = color;
        time.setTextColor(color);
        setBackground(Ui.round(0xF01B1631, Ui.dp(getContext(), 24), Ui.alpha(color, .65f), Ui.dp(getContext(), 1)));
    }
}
