package br.com.astralprime;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tela de carregamento do player (igual ao app de TV web): sintonia do canal com a logo da emissora,
 * filme com capa e plataforma, episódio em cartão. O progresso de 0 a 100 segue as etapas reais
 * (servidor → faixas → pronto → buffer) e o VideoActivity só solta a imagem com o buffer cheio.
 */
final class TuneScreen extends FrameLayout {
    private static final String[] LIVE_STEPS = {"Sintonizando…", "Conectando ao sinal…", "Recebendo imagem…", "Ajustando som e imagem…", "Pronto, entrando no ar"};
    private static final String[] MOVIE_STEPS = {"Conectando ao servidor…", "Verificando qualidade…", "Carregando áudio e legendas…", "Preparando reprodução…", "Tudo pronto. Bom filme!"};
    private static final String[] EP_STEPS = {"Conectando ao servidor…", "Verificando qualidade…", "Carregando áudio e legendas…", "Começando o episódio…", "Começando o episódio"};
    private static final String[] STEP_LABELS = {"Conectando ao servidor", "Verificando qualidade", "Carregando áudio e legendas", "Preparando reprodução"};
    private static final Pattern EP = Pattern.compile("\\bT(\\d+)\\s*·?\\s*E(\\d+)");

    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean open;
    private float shown, target, cap;
    private int stage;
    private String[] steps = MOVIE_STEPS;
    private TextView msg, pct, pctSmall;
    private Bar bar;
    private Segments segs;
    private LinearLayout stepRow;
    private ObjectAnimator spin;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!open) return;
            if (target < cap - 3) target += 0.12f;
            shown += Math.max(0.25f, (target - shown) * 0.18f);
            if (shown > target) shown = target;
            paint();
            ui.postDelayed(this, 60);
        }
    };

    TuneScreen(Context c) {
        super(c);
        setVisibility(GONE);
        setClickable(true);
    }

    boolean isOpen() { return open; }

    private int dp(float v) { return Ui.dp(getContext(), v); }

    void open(PlayQueue.Entry e, boolean live) {
        removeAllViews();
        if (spin != null) spin.cancel();
        animate().cancel();
        setAlpha(1f);
        open = true; shown = 0; target = 4; cap = 25; stage = 0;
        msg = pct = pctSmall = null; bar = null; segs = null; stepRow = null;
        boolean episode = !live && e.seriesId != null || "series".equals(e.type);
        if (live) buildLive(e);
        else if (episode) buildEpisode(e);
        else buildMovie(e);
        setVisibility(VISIBLE);
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    /** Etapas: 1 servidor respondeu, 2 faixas conhecidas, 3 pronto e enchendo o buffer ({@code fill} 0..1). */
    void stage(int n, float fill) {
        if (!open) return;
        float[] base = {4, 25, 45, 65}, next = {25, 45, 65, 99};
        n = Math.max(0, Math.min(3, n));
        target = Math.max(target, base[n] + (next[n] - base[n]) * Math.max(0, Math.min(1, fill)));
        cap = next[n];
        stage = Math.max(stage, n);
    }

    void done(Runnable after) {
        if (!open) { if (after != null) after.run(); return; }
        target = cap = shown = 100;
        paint();
        ui.postDelayed(() -> { close(); if (after != null) after.run(); }, 260);
    }

    void close() {
        if (!open && getVisibility() == GONE) return;
        open = false;
        ui.removeCallbacks(tick);
        if (spin != null) spin.cancel();
        animate().alpha(0f).setDuration(200).withEndAction(() -> { if (!open) { setVisibility(GONE); removeAllViews(); setAlpha(1f); } }).start();
    }

    private void paint() {
        int p = Math.min(100, (int) Math.floor(shown));
        if (bar != null) bar.set(p / 100f);
        if (segs != null) segs.set(p);
        if (pct != null) pct.setText(String.valueOf(p));
        if (pctSmall != null) pctSmall.setText(p + "%");
        if (msg != null) {
            String t = p >= 100 ? steps[4] : steps[Math.min(3, stage)];
            if (!t.contentEquals(msg.getText())) msg.setText(t);
        }
        if (stepRow != null) for (int i = 0; i < stepRow.getChildCount(); i++) {
            TextView s = (TextView) stepRow.getChildAt(i);
            boolean ok = i < stage || p >= 100, go = i == stage && !ok;
            s.setText((ok ? "✓  " : go ? "◉  " : "○  ") + STEP_LABELS[i]);
            s.setTextColor(ok ? Ui.TEXT : go ? Ui.GOLD : Ui.MUTED);
        }
    }

    // ------------------------------------------------------------ canal

    private void buildLive(PlayQueue.Entry e) {
        steps = LIVE_STEPS;
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF101A44, 0xFF0D1230, Ui.BG}));
        LinearLayout center = Ui.column(getContext());
        center.setGravity(Gravity.CENTER_HORIZONTAL);

        FrameLayout ring = new FrameLayout(getContext());
        Arc arc = new Arc(getContext());
        ring.addView(arc, new LayoutParams(Ui.MATCH, Ui.MATCH));
        spin = ObjectAnimator.ofFloat(arc, View.ROTATION, 0f, 360f);
        spin.setDuration(1100);
        spin.setRepeatCount(ValueAnimator.INFINITE);
        spin.setInterpolator(new LinearInterpolator());
        spin.start();
        FrameLayout disc = new FrameLayout(getContext());
        disc.setBackground(Ui.round(0xFF141A3A, dp(57)));
        TextView ini = Ui.text(getContext(), Logos.initials(e.title), 26, Ui.GOLD, Ui.DISPLAY);
        ini.setGravity(Gravity.CENTER);
        disc.addView(ini, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        ImageView logo = new ImageView(getContext());
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int ip = dp(18);
        logo.setPadding(ip, ip, ip, ip);
        disc.addView(logo, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        ImageLoader.load(logo, e.image, Channels.fallbackLogo(e.channelKey, e.title), dp(114), android.R.color.transparent, true,
                bitmap -> ini.setVisibility(INVISIBLE));
        ring.addView(disc, Ui.flp(dp(114), dp(114), Gravity.CENTER));
        center.addView(ring, Ui.lp(dp(150), dp(150)));

        TextView name = Ui.text(getContext(), e.title, 28, Ui.TEXT, Ui.BOLD);
        name.setGravity(Gravity.CENTER);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        center.addView(name, Ui.lp(Ui.WRAP, Ui.WRAP));
        Ui.margins(name, 0, dp(20), 0, 0);

        LinearLayout tags = Ui.row(getContext());
        TextView liveTag = Ui.badge(getContext(), "● AO VIVO", false);
        liveTag.setBackground(Ui.round(Ui.LIVE, dp(6)));
        tags.addView(liveTag);
        if (!TextUtils.isEmpty(e.quality)) tags.addView(Ui.badge(getContext(), e.quality, true));
        if (!TextUtils.isEmpty(e.subtitle)) tags.addView(Ui.text(getContext(), e.subtitle, 13, Ui.MUTED, Ui.MEDIUM));
        center.addView(tags, Ui.lp(Ui.WRAP, Ui.WRAP));
        Ui.margins(tags, 0, dp(10), 0, 0);

        LinearLayout status = Ui.row(getContext());
        msg = Ui.text(getContext(), steps[0], 15, 0xFFE9E6FF, Ui.MEDIUM);
        pctSmall = Ui.text(getContext(), "0%", 15, Ui.GOLD, Ui.BOLD);
        status.addView(msg);
        status.addView(pctSmall);
        Ui.margins(pctSmall, dp(8), 0, 0, 0);
        center.addView(status, Ui.lp(Ui.WRAP, Ui.WRAP));
        Ui.margins(status, 0, dp(22), 0, 0);
        bar = new Bar(getContext());
        center.addView(bar, Ui.lp(dp(360), dp(6)));
        Ui.margins(bar, 0, dp(12), 0, 0);

        LayoutParams cp = Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        cp.topMargin = dp(56);
        addView(center, cp);

        LinearLayout epg = Ui.row(getContext());
        epg.setVisibility(INVISIBLE);
        LayoutParams ep = Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM);
        ep.leftMargin = ep.rightMargin = dp(48);
        ep.bottomMargin = dp(36);
        addView(epg, ep);
        Epg.Callback fill = (id, programs) -> {
            if (!open || !id.equals(e.id)) return;
            long t = System.currentTimeMillis();
            Epg.Program now = Epg.now(programs, t);
            if (now == null) return;
            Epg.Program nx = Epg.next(programs, now.end);
            epg.removeAllViews();
            epg.addView(card("AGORA", now.title, Epg.hhmm(now.start) + "  –  " + Epg.hhmm(now.end),
                    Math.max(0f, Math.min(1f, (t - now.start) / (float) (now.end - now.start)))), Ui.lp(0, Ui.WRAP, 1f));
            if (nx != null) {
                View gap = new View(getContext());
                epg.addView(gap, Ui.lp(dp(16), 1));
                epg.addView(card("A SEGUIR · " + Epg.hhmm(nx.start), nx.title, null, -1), Ui.lp(0, Ui.WRAP, 1f));
            }
            epg.setVisibility(VISIBLE);
        };
        List<Epg.Program> cached = Epg.cached(e.id);
        if (cached != null) fill.done(e.id, cached);
        else Epg.load(e.id, fill);
    }

    private View card(String kicker, String title, String time, float progress) {
        LinearLayout c = Ui.column(getContext());
        c.setPadding(dp(20), dp(16), dp(20), dp(16));
        c.setBackground(Ui.round(0xD915132B, dp(12), Ui.STROKE, dp(1)));
        TextView k = Ui.kicker(getContext(), kicker);
        k.setTextColor(Ui.PURPLE);
        c.addView(k);
        TextView t = Ui.text(getContext(), title, 20, Ui.TEXT, Ui.DISPLAY);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(t);
        Ui.margins(t, 0, dp(6), 0, 0);
        if (progress >= 0) {
            Bar b = new Bar(getContext());
            b.color = Ui.PURPLE;
            b.set(progress);
            c.addView(b, Ui.lp(Ui.MATCH, dp(4)));
            Ui.margins(b, 0, dp(10), 0, 0);
        }
        if (time != null) {
            TextView tm = Ui.text(getContext(), time, 11, Ui.MUTED, Ui.MEDIUM);
            c.addView(tm);
            Ui.margins(tm, 0, dp(6), 0, 0);
        }
        return c;
    }

    // ------------------------------------------------------------ filme e episódio

    private void backdrop(PlayQueue.Entry e) {
        setBackgroundColor(Ui.BG);
        ImageView art = new ImageView(getContext());
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setAlpha(0.55f);
        addView(art, new LayoutParams(Ui.MATCH, Ui.MATCH));
        String bd = !TextUtils.isEmpty(e.backdrop) ? e.backdrop : e.image;
        if (!TextUtils.isEmpty(bd)) ImageLoader.load(art, bd, dp(640), android.R.color.transparent);
        View side = new View(getContext());
        side.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, 0xF80A0918, 0xD10A0918, 0x730A0918));
        addView(side, new LayoutParams(Ui.MATCH, Ui.MATCH));
        View bottom = new View(getContext());
        bottom.setBackground(Ui.fade(GradientDrawable.Orientation.BOTTOM_TOP, 0xF20A0918, 0x000A0918));
        addView(bottom, Ui.flp(Ui.MATCH, dp(260), Gravity.BOTTOM));
        String logo = Logos.platform(e.platform);
        if (logo != null) {
            ImageView p = new ImageView(getContext());
            p.setScaleType(ImageView.ScaleType.FIT_START);
            p.setPadding(dp(10), dp(6), dp(10), dp(6));
            p.setBackground(Ui.round(0x73000000, dp(6)));
            p.setAdjustViewBounds(true);
            ImageLoader.load(p, logo, dp(140), android.R.color.transparent, true);
            LayoutParams lp = Ui.flp(Ui.WRAP, dp(34), Gravity.TOP | Gravity.START);
            lp.leftMargin = dp(48); lp.topMargin = dp(32);
            addView(p, lp);
        } else if (!TextUtils.isEmpty(e.platform)) {
            TextView p = Ui.badge(getContext(), e.platform, false);
            LayoutParams lp = Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.START);
            lp.leftMargin = dp(48); lp.topMargin = dp(32);
            p.setLayoutParams(lp);
            addView(p);
        }
    }

    private static String bare(String t) {
        return t == null ? "" : t.replaceAll("\\s*[(\\[]\\s*(19|20)\\d{2}\\s*[)\\]]\\s*$", "").replaceAll("^[+\\s]+", "");
    }

    private void buildMovie(PlayQueue.Entry e) {
        steps = MOVIE_STEPS;
        backdrop(e);
        LinearLayout info = Ui.column(getContext());
        info.addView(Ui.kicker(getContext(), "Preparando seu filme"));
        TextView t = Ui.display(getContext(), bare(e.title), 50);
        info.addView(t);
        Ui.margins(t, 0, dp(8), 0, 0);
        if (!TextUtils.isEmpty(e.meta)) {
            TextView m = Ui.text(getContext(), e.meta, 15, 0xFFD9D5F2, Ui.MEDIUM);
            info.addView(m);
            Ui.margins(m, 0, dp(14), 0, 0);
        }
        LayoutParams ip = Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.TOP);
        ip.leftMargin = dp(48); ip.rightMargin = dp(300); ip.topMargin = dp(110);
        addView(info, ip);

        LinearLayout foot = Ui.column(getContext());
        foot.addView(progressRow(44));
        bar = new Bar(getContext());
        foot.addView(bar, Ui.lp(Ui.MATCH, dp(6)));
        Ui.margins(bar, 0, dp(10), 0, 0);
        stepRow = Ui.row(getContext());
        for (int i = 0; i < 4; i++) {
            TextView s = Ui.text(getContext(), STEP_LABELS[i], 12, Ui.MUTED, Ui.MEDIUM);
            stepRow.addView(s);
            Ui.margins(s, 0, 0, dp(26), 0);
        }
        foot.addView(stepRow);
        Ui.margins(stepRow, 0, dp(14), 0, 0);
        LayoutParams fp = Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM);
        fp.leftMargin = fp.rightMargin = dp(48); fp.bottomMargin = dp(36);
        addView(foot, fp);
    }

    private View progressRow(float pctSp) {
        LinearLayout row = Ui.row(getContext());
        row.setGravity(Gravity.BOTTOM);
        msg = Ui.text(getContext(), steps[0], 16, Ui.TEXT, Ui.BOLD);
        row.addView(msg, Ui.lp(0, Ui.WRAP, 1f));
        pct = Ui.text(getContext(), "0", pctSp, Ui.GOLD, Ui.DISPLAY);
        row.addView(pct);
        TextView sign = Ui.text(getContext(), "%", pctSp * 0.42f, Ui.GOLD, Ui.DISPLAY);
        row.addView(sign);
        return row;
    }

    private void buildEpisode(PlayQueue.Entry e) {
        steps = EP_STEPS;
        backdrop(e);
        String kicker = "Episódio", title = e.title, sub = e.subtitle == null ? "" : e.subtitle;
        Matcher m = EP.matcher(sub);
        String season = e.season;
        if (m.find()) kicker = "Temporada " + m.group(1) + " · Episódio " + m.group(2);
        else if (season != null && !season.isEmpty()) kicker = "Temporada " + season;
        String series = !TextUtils.isEmpty(e.seriesName) ? e.seriesName : sub.contains(" · ") ? sub.substring(0, sub.indexOf(" · ")) : e.title;

        LinearLayout card = Ui.row(getContext());
        card.setGravity(Gravity.NO_GRAVITY);
        card.setBackground(Ui.round(0xEB15132B, dp(16), Ui.STROKE, dp(1)));
        card.setClipToOutline(true);
        FrameLayout posterBox = new FrameLayout(getContext());
        posterBox.setBackground(Ui.fade(GradientDrawable.Orientation.TL_BR, 0xFF3A2A7A, Ui.SURFACE2));
        ImageView poster = new ImageView(getContext());
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        posterBox.addView(poster, new LayoutParams(Ui.MATCH, Ui.MATCH));
        String pimg = !TextUtils.isEmpty(e.poster) ? e.poster : e.image;
        if (!TextUtils.isEmpty(pimg)) ImageLoader.load(poster, pimg, dp(240), android.R.color.transparent);
        card.addView(posterBox, Ui.lp(dp(220), Ui.MATCH));

        LinearLayout body = Ui.column(getContext());
        body.setPadding(dp(30), dp(28), dp(30), dp(26));
        TextView k = Ui.kicker(getContext(), kicker);
        k.setTextColor(Ui.PURPLE);
        body.addView(k);
        TextView st = Ui.display(getContext(), bare(series), 36);
        body.addView(st);
        Ui.margins(st, 0, dp(8), 0, 0);
        if (!TextUtils.isEmpty(title) && !title.equals(series)) {
            TextView et = Ui.text(getContext(), "“" + title + "”", 15, 0xFFE9E6FF, Ui.MEDIUM);
            et.setMaxLines(2);
            et.setEllipsize(TextUtils.TruncateAt.END);
            body.addView(et);
            Ui.margins(et, 0, dp(8), 0, 0);
        }
        LinearLayout chips = Ui.row(getContext());
        chips.addView(Ui.badge(getContext(), e.startPosMs > 5000 ? "Continuar de " + clock(e.startPosMs) : "Do início", e.startPosMs > 5000));
        if (!TextUtils.isEmpty(e.platform)) chips.addView(Ui.badge(getContext(), e.platform, false));
        body.addView(chips);
        Ui.margins(chips, 0, dp(14), 0, 0);
        View grow = new View(getContext());
        body.addView(grow, Ui.lp(1, 0, 1f));
        segs = new Segments(getContext());
        body.addView(segs, Ui.lp(Ui.MATCH, dp(6)));
        Ui.margins(segs, 0, dp(22), 0, dp(12));
        body.addView(progressRow(34));
        card.addView(body, Ui.lp(0, Ui.MATCH, 1f));

        LayoutParams lp = Ui.flp(dp(740), dp(300), Gravity.CENTER);
        addView(card, lp);
    }

    private static String clock(long ms) {
        long s = ms / 1000, h = s / 3600, m = s % 3600 / 60, x = s % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, x) : String.format(Locale.ROOT, "%d:%02d", m, x);
    }

    // ------------------------------------------------------------ desenhos

    private static final class Bar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        int color = Ui.GOLD;
        private float value;
        Bar(Context c) { super(c); }
        void set(float v) { if (v != value) { value = v; invalidate(); } }
        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), rad = h / 2f;
            p.setColor(0x1FFFFFFF);
            r.set(0, 0, getWidth(), h);
            c.drawRoundRect(r, rad, rad, p);
            p.setColor(color);
            r.set(0, 0, getWidth() * Math.max(0, Math.min(1, value)), h);
            if (r.width() > 0) c.drawRoundRect(r, rad, rad, p);
        }
    }

    private static final class Segments extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private int pct;
        Segments(Context c) { super(c); }
        void set(int v) { if (v != pct) { pct = v; invalidate(); } }
        @Override protected void onDraw(Canvas c) {
            float gap = getHeight(), w = (getWidth() - gap * 9) / 10f, h = getHeight(), rad = h / 2f;
            for (int i = 0; i < 10; i++) {
                p.setColor((i + 1) * 10 <= pct ? Ui.GOLD : 0x1FFFFFFF);
                r.set(i * (w + gap), 0, i * (w + gap) + w, h);
                c.drawRoundRect(r, rad, rad, p);
            }
        }
    }

    private static final class Arc extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        Arc(Context c) {
            super(c);
            float w = Ui.dp(c, 4.5f);
            track.setStyle(Paint.Style.STROKE); track.setStrokeWidth(w); track.setColor(0x2EF2C35B);
            arc.setStyle(Paint.Style.STROKE); arc.setStrokeWidth(w); arc.setColor(Ui.GOLD); arc.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            float s = track.getStrokeWidth() / 2f;
            r.set(s, s, getWidth() - s, getHeight() - s);
            c.drawOval(r, track);
            c.drawArc(r, -90, 110, false, arc);
        }
    }
}
