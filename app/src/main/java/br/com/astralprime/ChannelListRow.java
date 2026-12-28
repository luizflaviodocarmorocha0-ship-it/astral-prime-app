package br.com.astralprime;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class ChannelListRow extends LinearLayout {
    private final TextView number, initials, name, description, quality;
    private final ImageView favorite;
    private final FrameLayout icon;
    private final ImageView logo;
    private Item selected;

    ChannelListRow(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 10), 0);
        float radius = Ui.dp(c, 10);
        setBackground(Ui.states(Ui.round(0xFF2A2452, radius, Ui.GOLD, Ui.dp(c, 2)), null, Ui.round(Ui.PANEL, radius)));
        setFocusable(true);
        setClickable(true);
        number = Ui.heading(c, "", 17);
        number.setTextColor(Ui.GOLD);
        number.setGravity(Gravity.CENTER);
        number.setSingleLine(true);
        addView(number, Ui.lp(Ui.dp(c, 40), Ui.WRAP));

        icon = new FrameLayout(c);
        initials = Ui.text(c, "", 15, Ui.TEXT, Ui.BOLD);
        initials.setGravity(Gravity.CENTER);
        logo = new ImageView(c);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.addView(initials, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        icon.addView(logo, Ui.flp(Ui.dp(c, 54), Ui.dp(c, 30), Gravity.CENTER));
        addView(icon, Ui.lp(Ui.dp(c, 64), Ui.dp(c, 38)));
        Ui.margins(icon, Ui.dp(c, 8), 0, Ui.dp(c, 10), 0);

        LinearLayout titles = Ui.column(c);
        LinearLayout heading = Ui.row(c);
        name = single(c, 15, Ui.TEXT, true);
        heading.addView(name, Ui.lp(Ui.WRAP, Ui.WRAP, 1f)); // comprido demais, encolhe para o selo caber
        quality = Ui.badge(c, "", true);
        heading.addView(quality);
        Ui.margins(quality, Ui.dp(c, 6), 0, 0, 0);
        titles.addView(heading, Ui.lp(Ui.WRAP, Ui.WRAP));
        description = single(c, 11.5f, Ui.MUTED, false);
        titles.addView(description);
        Ui.margins(description, 0, Ui.dp(c, 3), 0, 0);
        addView(titles, Ui.lp(0, Ui.WRAP, 1f));
        favorite = new ImageView(c);
        favorite.setImageResource(R.drawable.ic_star);
        favorite.setColorFilter(Ui.GOLD);
        addView(favorite, Ui.lp(Ui.dp(c, 16), Ui.dp(c, 16)));
        Ui.margins(favorite, Ui.dp(c, 8), 0, 0, 0);
    }

    private static TextView single(Context c, float size, int color, boolean bold) {
        TextView text = Ui.text(c, "", size, color, bold ? Ui.BOLD : Ui.MEDIUM);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        return text;
    }

    void bind(Channels.Channel channel, Item item, boolean starred, String info) {
        selected = item;
        number.setText(item.num);
        initials.setText(Logos.initials(channel.name));
        icon.setBackground(Ui.round(Ui.darker(Channels.bucket(channel.bucket).color), Ui.dp(getContext(), 7)));
        initials.setTextColor(Ui.GOLD);
        initials.setVisibility(View.VISIBLE);
        ImageLoader.load(logo, channel.logo, Channels.fallbackLogo(channel.key, channel.name), Ui.dp(getContext(), 68), android.R.color.transparent, true,
                bitmap -> initials.setVisibility(View.INVISIBLE));
        name.setText(channel.name);
        quality.setText(item.quality);
        quality.setVisibility(TextUtils.isEmpty(item.quality) ? View.GONE : View.VISIBLE);
        favorite.setVisibility(starred ? View.VISIBLE : View.INVISIBLE);
        Epg.Program current = Epg.now(Epg.cached(item.id), System.currentTimeMillis());
        if (current != null) showProgram(item.id, current);
        else description.setText(info);
    }

    /** Região de uma emissora: mostra a logo da emissora (sigla da região só enquanto ela não carrega). */
    void bindGroup(Channels.Group group, Channels.Channel network) {
        selected = null;
        number.setText("›");
        initials.setText(Logos.initials(group.name));
        initials.setTextColor(Ui.TEXT);
        initials.setVisibility(View.VISIBLE);
        ImageLoader.load(logo, network.logo, Channels.fallbackLogo(network.key, network.name), Ui.dp(getContext(), 68), android.R.color.transparent, true,
                bitmap -> initials.setVisibility(View.INVISIBLE));
        icon.setBackground(Ui.round(Ui.darker(Channels.bucket(network.bucket).color), Ui.dp(getContext(), 7)));
        name.setText(group.name);
        quality.setVisibility(View.GONE);
        favorite.setVisibility(View.INVISIBLE);
        description.setText((group.states.isEmpty() ? "" : TextUtils.join(" · ", group.states) + "  ·  ") + group.total());
    }

    void showProgram(String id, Epg.Program program) {
        if (selected != null && id.equals(selected.id) && program != null)
            description.setText(program.title + " · até " + Epg.hhmm(program.end));
    }
}
