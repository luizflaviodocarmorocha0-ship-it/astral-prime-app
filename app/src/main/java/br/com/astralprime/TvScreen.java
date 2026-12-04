package br.com.astralprime;

import android.app.Activity;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.TextView;

final class TvScreen {
    private TvScreen() {}
    static LinearLayout column(Activity activity) {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundResource(R.color.bg);
        int margin = TvQr.dp(activity, 26);
        layout.setPadding(margin, margin, margin, margin);
        return layout;
    }
    static TextView title(Activity activity, LinearLayout target, String label, int size) {
        TextView view = new TextView(activity);
        view.setText(label);
        view.setTextColor(activity.getResources().getColor(R.color.text));
        view.setTextSize(size);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        target.addView(view);
        return view;
    }
    static TextView action(Activity activity, LinearLayout target, String label, Runnable listener) {
        TextView view = new TextView(activity, null, 0, R.style.NavItem);
        view.setText(label);
        view.setLayoutParams(new LinearLayout.LayoutParams(-1, TvQr.dp(activity, 50)));
        view.setFocusable(true);
        view.setClickable(true);
        view.setOnClickListener(v -> listener.run());
        target.addView(view);
        return view;
    }
}
