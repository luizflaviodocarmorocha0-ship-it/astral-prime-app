package br.com.astralprime;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Barra do canal ao vivo: dicas, selo AO VIVO e qualidade, programa atual com progresso, "A seguir" e a
 * faixa de canais vizinhos, para trocar sem sair do vídeo.
 */
final class LiveOverlay extends FrameLayout {

    interface Host {
        void leave();
        /** Canal escolhido na faixa, pela posição na fila. */
        void pick(int index);
    }

    private final Host host;

    private final TextView quality, channelLine, program, start, end, nextTitle, nextTime;
    private final ImageView logo;
    private final FrameLayout track;
    private final View bar;
    private final LinearLayout nextBox, strip;
    private final HorizontalScrollView stripScroll;

    LiveOverlay(Context c, Host host) {
        super(c);
        this.host = host;
        View shadeTop = new View(c);
        shadeTop.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, 0xCC000000, 0x00000000));
        addView(shadeTop, Ui.flp(Ui.MATCH, Ui.dp(c, 110), Gravity.TOP));
        View shadeBottom = new View(c);
        shadeBottom.setBackground(Ui.fade(GradientDrawable.Orientation.BOTTOM_TOP, 0xF20A0918, 0xB30A0918, 0x000A0918));
        addView(shadeBottom, Ui.flp(Ui.MATCH, Ui.dp(c, 330), Gravity.BOTTOM));

        // Topo: dicas e selos.
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.dp(c, 40), Ui.dp(c, 26), Ui.dp(c, 40), 0);
        boolean touch = Ui.touch(c);
        if (touch) top.addView(Ui.iconButton(c, R.drawable.ic_back, "Voltar", host::leave));
        TextView hints = Ui.text(c, touch ? "Deslize para cima ou para baixo para trocar de canal"
                : "Cima e baixo trocam de canal    ·    OK abre a lista    ·    VOLTAR sai", 12, 0xFFE6E2FF, Ui.BOLD);
        top.addView(hints, Ui.lp(0, Ui.WRAP, 1f));
        TextView live = Ui.text(c, "AO VIVO", 12, Ui.TEXT, Ui.BOLD);
        live.setBackground(Ui.round(Ui.LIVE, Ui.dp(c, 6)));
        live.setPadding(Ui.dp(c, 10), Ui.dp(c, 5), Ui.dp(c, 10), Ui.dp(c, 5));
        top.addView(live);
        quality = Ui.text(c, "", 12, Ui.TEXT, Ui.BOLD);
        quality.setBackground(Ui.round(0xFF101018, Ui.dp(c, 6)));
        quality.setPadding(Ui.dp(c, 10), Ui.dp(c, 5), Ui.dp(c, 10), Ui.dp(c, 5));
        LinearLayout.LayoutParams qp = Ui.lp(Ui.WRAP, Ui.WRAP);
        qp.leftMargin = Ui.dp(c, 8);
        top.addView(quality, qp);
        addView(top, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.TOP));

        // Base: programa atual, a seguir e faixa de canais.
        LinearLayout bottom = Ui.column(c);
        bottom.setPadding(Ui.dp(c, 40), 0, Ui.dp(c, 40), Ui.dp(c, 26));
        LinearLayout info = Ui.row(c);
        info.setGravity(Gravity.BOTTOM);
        logo = new ImageView(c);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setBackground(Ui.round(0xFF24305A, Ui.dp(c, 12), 0xFF4A5A90, Ui.dp(c, 1)));
        int lp = Ui.dp(c, 8);
        logo.setPadding(lp, lp, lp, lp);
        info.addView(logo, Ui.lp(Ui.dp(c, 92), Ui.dp(c, 92)));

        LinearLayout mid = Ui.column(c);
        channelLine = Ui.text(c, "", 13, 0xFFD6D2F5, Ui.BOLD);
        program = Ui.heading(c, "", 30.5f);
        program.setMaxLines(1);
        LinearLayout prog = Ui.row(c);
        start = Ui.text(c, "", 12, Ui.TEXT, Ui.BOLD);
        end = Ui.text(c, "", 12, Ui.TEXT, Ui.BOLD);
        track = new FrameLayout(c);
        track.setBackground(Ui.round(0x33FFFFFF, Ui.dp(c, 3)));
        bar = new View(c);
        bar.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, Ui.PURPLE, Ui.GOLD));
        track.addView(bar, new FrameLayout.LayoutParams(0, Ui.MATCH));
        prog.addView(start);
        LinearLayout.LayoutParams tp = Ui.lp(0, Ui.dp(c, 5), 1f);
        tp.leftMargin = Ui.dp(c, 10);
        tp.rightMargin = Ui.dp(c, 10);
        prog.addView(track, tp);
        prog.addView(end);
        mid.addView(channelLine);
        mid.addView(program, Ui.lp(Ui.MATCH, Ui.WRAP));
        mid.addView(prog, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(program, 0, Ui.dp(c, 4), 0, Ui.dp(c, 8));
        LinearLayout.LayoutParams mp = Ui.lp(0, Ui.WRAP, 1f);
        mp.leftMargin = Ui.dp(c, 18);
        info.addView(mid, mp);

        nextBox = Ui.column(c);
        nextBox.setBackground(Ui.round(0xE61A1636, Ui.dp(c, 12), 0xFF3A3470, Ui.dp(c, 1)));
        nextBox.setPadding(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), Ui.dp(c, 12));
        nextTime = Ui.text(c, "", 11, Ui.PURPLE, Ui.BOLD);
        nextTime.setLetterSpacing(0.08f);
        nextTitle = Ui.text(c, "", 16, Ui.TEXT, Ui.BOLD);
        nextTitle.setSingleLine(true);
        nextTitle.setEllipsize(TextUtils.TruncateAt.END);
        nextBox.addView(nextTime);
        nextBox.addView(nextTitle);
        Ui.margins(nextTitle, 0, Ui.dp(c, 4), 0, 0);
        LinearLayout.LayoutParams np = Ui.lp(Ui.dp(c, 250), Ui.WRAP);
        np.leftMargin = Ui.dp(c, 24);
        info.addView(nextBox, np);
        bottom.addView(info, Ui.lp(Ui.MATCH, Ui.WRAP));

        strip = Ui.row(c);
        stripScroll = new HorizontalScrollView(c);
        stripScroll.setHorizontalScrollBarEnabled(false);
        stripScroll.setFocusable(false);
        stripScroll.setClipToPadding(false);
        stripScroll.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 4));
        stripScroll.addView(strip);
        bottom.addView(stripScroll, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(stripScroll, 0, Ui.dp(c, 18), -bottom.getPaddingRight(), 0); // a faixa segue até a borda da tela
        bottom.setClipToPadding(false);
        addView(bottom, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM));
    }

    /** Atualiza a barra para o canal atual (programação pode ser null enquanto carrega). */
    void bind(PlayQueue.Entry e, List<Epg.Program> programs) {
        long now = System.currentTimeMillis();
        quality.setText(e.quality);
        quality.setVisibility(TextUtils.isEmpty(e.quality) ? GONE : VISIBLE);
        ImageLoader.load(logo, e.image, Ui.dp(getContext(), 92), R.drawable.placeholder_poster, true);
        Epg.Program cur = Epg.now(programs, now);
        Epg.Program nxt = cur != null ? Epg.next(programs, cur.end) : Epg.next(programs, now);
        // Sem programação, o nome do canal vira o título.
        channelLine.setText(cur == null ? e.num == null ? "" : "Canal " + e.num : (e.num == null ? "" : e.num + " · ") + e.title);
        program.setText(cur == null ? e.title : cur.title);
        if (cur != null) {
            start.setText(Epg.hhmm(cur.start));
            end.setText(Epg.hhmm(cur.end));
            ((View) track.getParent()).setVisibility(VISIBLE);
            final float f = cur.progress(now);
            track.post(() -> {
                ViewGroup.LayoutParams p = bar.getLayoutParams();
                p.width = Math.round(track.getWidth() * f);
                bar.setLayoutParams(p);
            });
        } else ((View) track.getParent()).setVisibility(programs == null ? INVISIBLE : GONE);
        if (nxt != null) {
            nextTime.setText("A SEGUIR · " + Epg.hhmm(nxt.start));
            nextTitle.setText(nxt.title);
            nextBox.setVisibility(VISIBLE);
        } else nextBox.setVisibility(programs == null ? INVISIBLE : GONE);
    }

    /** Faixa com o canal anterior, o atual e os próximos (programa atual quando já carregado). */
    void bindStrip(List<PlayQueue.Entry> queue, int index) {
        strip.removeAllViews();
        int n = queue.size();
        if (n <= 1) { stripScroll.setVisibility(GONE); return; }
        stripScroll.setVisibility(VISIBLE);
        Context c = getContext();
        int count = Math.min(n, 7);
        int from = index - 1;
        for (int k = 0; k < count; k++) {
            final int qi = ((from + k) % n + n) % n;
            PlayQueue.Entry e = queue.get(qi);
            LinearLayout card = Ui.column(c);
            float r = Ui.dp(c, 10);
            card.setBackground(Ui.states(Ui.round(0xFF2A2350, r, Ui.GOLD, Ui.dp(c, 3)), Ui.round(0xFF221D45, r, Ui.alpha(Ui.GOLD, 0.7f), Ui.dp(c, 2)), Ui.round(0xE6141230, r, 0xFF3A3470, Ui.dp(c, 1))));
            card.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
            card.setFocusable(true);
            card.setClickable(true);
            card.setActivated(qi == index);
            TextView num = Ui.text(c, e.num != null ? e.num : String.valueOf(qi + 1), 10, Ui.MUTED, Ui.BOLD);
            TextView name = Ui.text(c, e.title, 13, Ui.TEXT, Ui.BOLD);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            TextView prog = Ui.text(c, "", 11, Ui.MUTED, Ui.MEDIUM);
            prog.setSingleLine(true);
            prog.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(num);
            card.addView(name);
            card.addView(prog);
            Ui.margins(name, 0, Ui.dp(c, 10), 0, 0);
            Ui.margins(prog, 0, Ui.dp(c, 2), 0, 0);
            Epg.Program cur = Epg.now(Epg.cached(e.id), System.currentTimeMillis());
            if (cur != null) prog.setText(cur.title);
            else Epg.load(e.id, (id, programs) -> { Epg.Program p = Epg.now(programs, System.currentTimeMillis()); prog.setText(p != null ? p.title : ""); });
            card.setContentDescription("Canal " + num.getText() + ", " + e.title);
            card.setOnClickListener(v -> host.pick(qi));
            LinearLayout.LayoutParams lp = Ui.lp(Ui.dp(c, 150), Ui.dp(c, 78));
            lp.rightMargin = Ui.dp(c, 12);
            strip.addView(card, lp);
        }
    }

    /** Foca o cartão do canal atual na faixa. */
    void focusCurrent() {
        for (int i = 0; i < strip.getChildCount(); i++) if (strip.getChildAt(i).isActivated()) { strip.getChildAt(i).requestFocus(); return; }
        if (strip.getChildCount() > 0) strip.getChildAt(0).requestFocus();
    }

    boolean stripHasFocus() { return strip.hasFocus(); }
}
