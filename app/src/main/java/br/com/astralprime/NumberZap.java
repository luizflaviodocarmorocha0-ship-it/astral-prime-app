package br.com.astralprime;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Trocar canal pelo número: os dígitos aparecem num painel, com os canais que começam com eles.
 * Muda sozinho em 2 s (ou OK). Usado no player e nas telas do menu.
 */
public class NumberZap extends FrameLayout {

    public interface Listener { void go(Channels.Channel ch); }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final TextView digitsView, hint;
    private final LinearLayout list;
    private final Listener listener;
    private String digits = "";
    private final Runnable commit = this::commit;

    public NumberZap(Context c, Listener l) {
        super(c);
        listener = l;
        setVisibility(GONE);
        LinearLayout panel = Ui.column(c);
        panel.setPadding(Ui.dp(c, 18), Ui.dp(c, 18), Ui.dp(c, 18), Ui.dp(c, 16));
        panel.setBackground(Ui.round(0xF20F0D24, Ui.dp(c, 16), 0xFF2D2955, Ui.dp(c, 1)));

        LinearLayout box = Ui.row(c);
        box.setPadding(Ui.dp(c, 18), Ui.dp(c, 8), Ui.dp(c, 18), Ui.dp(c, 8));
        box.setBackground(Ui.round(0xFF1A1636, Ui.dp(c, 12), Ui.GOLD, Ui.dp(c, 2)));
        box.addView(Ui.text(c, "Canal", 14, Ui.MUTED, Ui.BOLD), Ui.lp(0, Ui.WRAP, 1f));
        digitsView = Ui.text(c, "", 50, Ui.GOLD, Ui.HEAVY);
        box.addView(digitsView);
        panel.addView(box, Ui.lp(Ui.MATCH, Ui.WRAP));

        hint = Ui.kicker(c, "");
        hint.setTextColor(Ui.MUTED);
        panel.addView(hint);
        Ui.margins(hint, 0, Ui.dp(c, 14), 0, Ui.dp(c, 8));
        list = Ui.column(c);
        panel.addView(list, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView foot = Ui.text(c, "Muda sozinho em 2 s ou pressione OK", 11, Ui.MUTED, Ui.MEDIUM);
        panel.addView(foot);
        Ui.margins(foot, 0, Ui.dp(c, 10), 0, 0);
        FrameLayout.LayoutParams pp = Ui.flp(Ui.dp(c, 340), Ui.WRAP, Gravity.END | Gravity.CENTER_VERTICAL);
        pp.rightMargin = Ui.dp(c, 40);
        addView(panel, pp);
    }

    public boolean active() { return getVisibility() == VISIBLE; }

    public void digit(int d) {
        if (digits.length() >= 4) digits = "";
        digits += d;
        setVisibility(VISIBLE);
        render();
        ui.removeCallbacks(commit);
        ui.postDelayed(commit, 2000);
    }

    public void cancel() {
        ui.removeCallbacks(commit);
        digits = "";
        setVisibility(GONE);
    }

    private List<Channels.Channel> matches() {
        Channels.Lineup l = Channels.current();
        if (l == null) return Collections.emptyList();
        List<Channels.Channel> visible = new ArrayList<>();
        for (Channels.Channel channel : l.startingWith(digits))
            if (canTune(channel)) visible.add(channel);
        return visible;
    }

    private boolean canTune(Channels.Channel channel) {
        return !Channels.ADULT.equals(channel.bucket)
                || (Channels.prefs(getContext()).showAdult() && Store.adultUnlocked());
    }

    private void render() {
        Context c = getContext();
        digitsView.setText(digits + (digits.length() < 3 ? "_" : ""));
        List<Channels.Channel> m = matches();
        hint.setText(Channels.current() == null ? "Carregando canais…" : m.isEmpty() ? "Nenhum canal com " + digits : "Canais que começam com " + digits);
        list.removeAllViews();
        Channels.Channel target = target(m);
        for (int i = 0; i < Math.min(5, m.size()); i++) {
            Channels.Channel ch = m.get(i);
            LinearLayout row = Ui.row(c);
            row.setPadding(Ui.dp(c, 10), Ui.dp(c, 7), Ui.dp(c, 10), Ui.dp(c, 7));
            row.setBackground(ch == target ? Ui.round(0xFF221D45, Ui.dp(c, 9), Ui.GOLD, Ui.dp(c, 2)) : Ui.round(0xFF17142F, Ui.dp(c, 9)));
            TextView num = Ui.text(c, String.valueOf(ch.number), 18, ch == target ? Ui.GOLD : Ui.TEXT, Ui.HEAVY);
            row.addView(num, Ui.lp(Ui.dp(c, 52), Ui.WRAP));
            FrameLayout tile = new FrameLayout(c);
            int color = Channels.bucket(ch.bucket).color;
            tile.setBackground(Ui.round(Ui.darker(color), Ui.dp(c, 6)));
            TextView ini = Ui.text(c, Logos.initials(ch.name), 11, color, Ui.HEAVY);
            ini.setGravity(Gravity.CENTER);
            tile.addView(ini, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
            if (ch.logo != null) {
                ImageView img = new ImageView(c);
                img.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int p = Ui.dp(c, 3);
                img.setPadding(p, p, p, p);
                tile.addView(img, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
                ImageLoader.load(img, ch.logo, Ui.dp(c, 44), android.R.color.transparent, true);
            }
            row.addView(tile, Ui.lp(Ui.dp(c, 44), Ui.dp(c, 30)));
            LinearLayout col = Ui.column(c);
            TextView name = Ui.text(c, ch.name, 14, Ui.TEXT, Ui.BOLD);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            TextView prog = Ui.text(c, "", 11, Ui.MUTED, Ui.MEDIUM);
            prog.setSingleLine(true);
            prog.setEllipsize(TextUtils.TruncateAt.END);
            String id = ch.variants.get(0).item.id;
            Epg.Program cur = Epg.now(Epg.cached(id), System.currentTimeMillis());
            prog.setVisibility(cur == null ? GONE : VISIBLE);
            if (cur != null) prog.setText(cur.title);
            else Epg.load(id, (cid, programs) -> {
                Epg.Program p = Epg.now(programs, System.currentTimeMillis());
                if (p == null) return;
                prog.setText(p.title);
                prog.setVisibility(VISIBLE);
            });
            col.addView(name);
            col.addView(prog);
            LinearLayout.LayoutParams cp = Ui.lp(0, Ui.WRAP, 1f);
            cp.leftMargin = Ui.dp(c, 10);
            row.addView(col, cp);
            LinearLayout.LayoutParams rp = Ui.lp(Ui.MATCH, Ui.WRAP);
            rp.bottomMargin = Ui.dp(c, 6);
            list.addView(row, rp);
        }
    }

    private Channels.Channel target(List<Channels.Channel> m) {
        Channels.Lineup l = Channels.current();
        if (l == null || digits.isEmpty()) return null;
        Channels.Channel exact = l.byNumber(Integer.parseInt(digits));
        if (exact != null && canTune(exact)) return exact;
        return m.isEmpty() ? null : m.get(0);
    }

    public void commit() {
        ui.removeCallbacks(commit);
        Channels.Channel t = target(matches());
        String typed = digits;
        cancel();
        if (t == null) { if (!typed.isEmpty()) Toast.makeText(getContext(), "Canal " + typed + " não encontrado", Toast.LENGTH_SHORT).show(); return; }
        listener.go(t);
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); ui.removeCallbacksAndMessages(null); }
}
