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
    private final TextView number, initials, name, description, quality, favorite;
    private final FrameLayout icon;
    private final ImageView logo;
    private Item selected;

    ChannelListRow(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 10), 0);
        float radius = Ui.dp(c, 9);
        setBackground(Ui.states(Ui.round(0xFF211C40, radius, Ui.GOLD, Ui.dp(c, 2)),
                null, Ui.round(0xFF15122C, radius)));
        setFocusable(true);
        setClickable(true);
        number = Ui.display(c, "", 16);
        number.setTextColor(Ui.textStates(Ui.GOLD, Ui.GOLD, Ui.MUTED));
        number.setDuplicateParentStateEnabled(true);
        addView(number, Ui.lp(Ui.dp(c, 40), Ui.WRAP));

        icon = new FrameLayout(c);
        initials = Ui.text(c, "", 13, Ui.TEXT, Ui.BOLD);
        initials.setGravity(Gravity.CENTER);
        logo = new ImageView(c);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.addView(initials, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        icon.addView(logo, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        addView(icon, Ui.lp(Ui.dp(c, 33), Ui.dp(c, 33)));
        Ui.margins(icon, 0, 0, Ui.dp(c, 9), 0);

        LinearLayout titles = Ui.column(c);
        LinearLayout heading = Ui.row(c);
        name = single(c, 14, Ui.TEXT, true);
        name.setTextColor(Ui.textStates(Ui.GOLD, Ui.GOLD, Ui.TEXT));
        name.setDuplicateParentStateEnabled(true);
        heading.setDuplicateParentStateEnabled(true);
        heading.addView(name, Ui.lp(0, Ui.WRAP, 1f));
        quality = Ui.badge(c, "", true);
        quality.setTextSize(9);
        heading.addView(quality);
        titles.addView(heading);
        description = single(c, 11, Ui.MUTED, false);
        titles.addView(description);
        addView(titles, Ui.lp(0, Ui.WRAP, 1f));
        favorite = Ui.text(c, "●", 10, Ui.GOLD, Ui.BOLD);
        addView(favorite, Ui.lp(Ui.dp(c, 13), Ui.WRAP));
        favorite.setGravity(Gravity.END);
    }

    private static TextView single(Context c, int size, int color, boolean bold) {
        TextView text = Ui.text(c, "", size, color, bold ? Ui.BOLD : Ui.MEDIUM);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        return text;
    }

    void bind(Channels.Channel channel, Item item, boolean starred, String info) {
        selected = item;
        number.setText(item.num);
        initials.setText(Logos.initials(channel.name));
        icon.setBackground(Ui.round(ChannelCard.darker(Channels.bucket(channel.bucket).color), Ui.dp(getContext(), 8)));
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
    void bindRegion(String label, String states, int total, int color, Channels.Channel network) {
        selected = null;
        number.setText("›");
        initials.setText(Logos.initials(label));
        initials.setTextColor(Ui.TEXT);
        initials.setVisibility(View.VISIBLE);
        ImageLoader.load(logo, network.logo, Channels.fallbackLogo(network.key, network.name), Ui.dp(getContext(), 68), android.R.color.transparent, true,
                bitmap -> initials.setVisibility(View.INVISIBLE));
        icon.setBackground(Ui.round(ChannelCard.darker(color), Ui.dp(getContext(), 8)));
        name.setText(label);
        quality.setVisibility(View.GONE);
        favorite.setVisibility(View.INVISIBLE);
        description.setText((states.isEmpty() ? "" : states + "  ·  ") + total + (total == 1 ? " canal" : " canais"));
    }

    void showProgram(String id, Epg.Program program) {
        if (selected != null && id.equals(selected.id) && program != null)
            description.setText(program.title + " · até " + Epg.hhmm(program.end));
    }
}
