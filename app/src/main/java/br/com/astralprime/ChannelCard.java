package br.com.astralprime;

import android.content.Context;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Cartão de canal: logo, número fixo, selo de qualidade, nome, programa atual e progresso. */
public class ChannelCard extends LinearLayout {

    final FrameLayout tile;
    final ImageView logo;
    final TextView initials, number, quality, name, program, star;
    final FrameLayout track;
    final View bar;
    Channels.Channel channel;

    public ChannelCard(Context c) {
        super(c);
        setOrientation(VERTICAL);
        int p = Ui.dp(c, 11);
        setPadding(p, p, p, Ui.dp(c, 10));
        float r = Ui.dp(c, 12);
        setBackground(Ui.states(
                Ui.round(0xFF2A2452, r, Ui.GOLD, Ui.dp(c, 3)),
                Ui.round(0xFF221D45, r, Ui.alpha(Ui.GOLD, 0.6f), Ui.dp(c, 1)),
                Ui.round(0xFF17142F, r, 0xFF26224A, Ui.dp(c, 1))));
        setFocusable(true);
        setClickable(true);
        setLongClickable(true);

        LinearLayout top = Ui.row(c);
        top.setGravity(Gravity.TOP);
        tile = new FrameLayout(c);
        logo = new ImageView(c);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int lp = Ui.dp(c, 5);
        logo.setPadding(lp, lp, lp, lp);
        initials = Ui.text(c, "", 14, Ui.TEXT, Ui.DISPLAY);
        initials.setGravity(Gravity.CENTER);
        tile.addView(initials, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        tile.addView(logo, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        top.addView(tile, Ui.lp(Ui.dp(c, 58), Ui.dp(c, 38)));
        top.addView(new View(c), Ui.lp(0, 1, 1f));
        LinearLayout right = Ui.column(c);
        right.setGravity(Gravity.END);
        number = Ui.text(c, "", 12, Ui.MUTED, Ui.BOLD);
        quality = Ui.text(c, "", 9, Ui.TEXT, Ui.BOLD);
        quality.setPadding(Ui.dp(c, 5), Ui.dp(c, 2), Ui.dp(c, 5), Ui.dp(c, 2));
        star = Ui.text(c, "★", 11, Ui.GOLD, Ui.BOLD);
        right.addView(number);
        LinearLayout badges = Ui.row(c);
        badges.addView(star);
        badges.addView(quality);
        Ui.margins(quality, Ui.dp(c, 4), 0, 0, 0);
        right.addView(badges);
        ((LayoutParams) badges.getLayoutParams()).topMargin = Ui.dp(c, 4);
        top.addView(right);
        addView(top, Ui.lp(Ui.MATCH, Ui.WRAP));

        name = Ui.text(c, "", 14, Ui.TEXT, Ui.BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        addView(name, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(name, 0, Ui.dp(c, 9), 0, 0);
        program = Ui.text(c, "", 11, Ui.MUTED, Ui.MEDIUM);
        program.setSingleLine(true);
        program.setEllipsize(TextUtils.TruncateAt.END);
        addView(program, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(program, 0, Ui.dp(c, 3), 0, 0);
        track = new FrameLayout(c);
        track.setBackground(Ui.round(0x26FFFFFF, Ui.dp(c, 2)));
        bar = new View(c);
        bar.setBackground(Ui.fade(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, Ui.GOLD, 0xFFFFB86B));
        track.addView(bar, new FrameLayout.LayoutParams(0, Ui.MATCH));
        addView(track, Ui.lp(Ui.MATCH, Ui.dp(c, 3)));
        Ui.margins(track, 0, Ui.dp(c, 8), 0, 0);

        setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(110).start();
            v.setTranslationZ(has ? 10f : 0f);
            name.setTextColor(has ? Ui.GOLD : Ui.TEXT);
        });
    }

    public void bind(Channels.Channel ch, Item picked, boolean favorite) {
        channel = ch;
        Context c = getContext();
        int color = Channels.bucket(ch.bucket).color;
        initials.setText(Logos.initials(ch.name));
        initials.setTextColor(color);
        initials.setBackground(Ui.round(darker(color), Ui.dp(c, 8), Ui.alpha(color, 0.35f), Ui.dp(c, 1)));
        initials.setVisibility(VISIBLE);
        if (picked.image != null) {
            logo.setVisibility(VISIBLE);
            ImageLoader.load(logo, picked.image, Ui.dp(c, 116), android.R.color.transparent, true,
                    bitmap -> { if (channel == ch) initials.setVisibility(INVISIBLE); });
        } else { ImageLoader.load(logo, null, 0, android.R.color.transparent); logo.setVisibility(GONE); }
        number.setText(String.valueOf(ch.number));
        String q = picked.quality == null || picked.quality.isEmpty() ? null : picked.quality;
        quality.setVisibility(q == null ? GONE : VISIBLE);
        if (q != null) {
            quality.setText(q);
            boolean top = "4K".equals(q) || "FHD".equals(q);
            quality.setTextColor(top ? Ui.INK : Ui.TEXT);
            quality.setBackground(Ui.round("4K".equals(q) ? Ui.GOLD : "FHD".equals(q) ? Ui.PURPLE : 0xFF2E2A58, Ui.dp(c, 4)));
        }
        star.setVisibility(favorite ? VISIBLE : GONE);
        name.setText(ch.name + (picked.subtitle != null ? " · " + picked.subtitle : ""));
        setContentDescription("Canal " + ch.number + ", " + ch.name);
        program.setText(ch.variants.size() > 1 ? ch.variants.size() + " versões" : "Ao vivo");
        track.setVisibility(INVISIBLE);
        final String id = picked.id;
        List<Epg.Program> cached = Epg.cached(id);
        if (cached != null) showProgram(cached);
        else Epg.load(id, (cid, programs) -> { if (channel == ch) showProgram(programs); });
    }

    private void showProgram(List<Epg.Program> programs) {
        long now = System.currentTimeMillis();
        Epg.Program cur = Epg.now(programs, now);
        if (cur == null) return;
        program.setText(cur.title);
        track.setVisibility(VISIBLE);
        final float f = cur.progress(now);
        track.post(() -> {
            ViewGroup.LayoutParams p = bar.getLayoutParams();
            p.width = Math.round(track.getWidth() * f);
            bar.setLayoutParams(p);
        });
    }

    static int darker(int color) {
        return Color.rgb(Color.red(color) / 6 + 14, Color.green(color) / 6 + 12, Color.blue(color) / 6 + 30);
    }
}
