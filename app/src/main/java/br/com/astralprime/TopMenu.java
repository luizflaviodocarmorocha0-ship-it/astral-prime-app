package br.com.astralprime;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Menu do alto: o logo e, em uma pílula, o nome das seções. */
final class TopMenu extends LinearLayout {

    interface Host {
        /** OK ou toque no nome da seção. */
        void open(int section);
        /** Para baixo: entra na seção que está aberta. */
        void enter();
        /** Para a direita depois da última seção. */
        void pastEnd();
    }

    private final TextView[] items;

    TopMenu(Context c, String[] sections, Host host) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(c);
        logo.setImageResource(R.drawable.brand_clear);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(logo, Ui.lp(Ui.dp(c, 46), Ui.dp(c, 46)));
        int air = -Ui.dp(c, 5); // o desenho tem uma borda vazia em volta
        Ui.margins(logo, air, air, air, air);

        LinearLayout pill = Ui.row(c);
        int edge = Ui.dp(c, 4);
        pill.setPadding(edge, edge, edge, edge);
        pill.setBackground(Ui.round(0xE0141228, Ui.dp(c, 24)));
        addView(pill, Ui.lp(Ui.WRAP, Ui.WRAP));
        Ui.margins(pill, Ui.dp(c, 18), 0, 0, 0);
        items = new TextView[sections.length];
        for (int i = 0; i < items.length; i++) {
            final int at = i;
            items[i] = item(c, sections[i]);
            items[i].setOnClickListener(v -> host.open(at));
            items[i].setOnKeyListener((v, key, event) -> event.getAction() == KeyEvent.ACTION_DOWN && move(at, key, host));
            pill.addView(items[i], Ui.lp(Ui.WRAP, Ui.tap(c, 30)));
            if (i > 0) Ui.margins(items[i], Ui.dp(c, 3), 0, 0, 0);
        }
    }

    private static TextView item(Context c, String label) {
        TextView t = Ui.text(c, label, 12, Ui.SOFT, Ui.HEAVY);
        float r = Ui.dp(c, 20);
        int ring = Ui.dp(c, 2.2f);
        StateListDrawable look = new StateListDrawable();
        look.addState(new int[]{android.R.attr.state_focused, android.R.attr.state_activated}, Ui.round(Ui.GOLD, r, Ui.TEXT, ring));
        look.addState(new int[]{android.R.attr.state_focused}, Ui.round(0x33FFFFFF, r, Ui.TEXT, ring));
        look.addState(new int[]{android.R.attr.state_activated}, Ui.round(Ui.GOLD, r));
        look.addState(new int[]{android.R.attr.state_pressed}, Ui.round(0x33FFFFFF, r));
        look.addState(new int[]{}, Ui.round(0, r));
        t.setBackground(look);
        t.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_activated}, {android.R.attr.state_focused}, {}},
                new int[]{Ui.INK, Ui.TEXT, Ui.SOFT}));
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(Ui.dp(c, 12.5f), 0, Ui.dp(c, 12.5f), 0);
        t.setFocusable(true);
        t.setClickable(true);
        return t;
    }

    private boolean move(int at, int key, Host host) {
        if (key == KeyEvent.KEYCODE_DPAD_DOWN) host.enter();
        else if (key == KeyEvent.KEYCODE_DPAD_LEFT) focus(Math.max(0, at - 1));
        else if (key != KeyEvent.KEYCODE_DPAD_RIGHT) return key == KeyEvent.KEYCODE_DPAD_UP;
        else if (at < items.length - 1) focus(at + 1);
        else host.pastEnd();
        return true;
    }

    /** Pinta de dourado a seção aberta. */
    void select(int section) { for (int i = 0; i < items.length; i++) items[i].setActivated(i == section); }

    boolean focus(int section) { return getVisibility() == VISIBLE && items[section].requestFocus(); }
}
