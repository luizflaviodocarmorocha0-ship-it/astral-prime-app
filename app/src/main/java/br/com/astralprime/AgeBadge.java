package br.com.astralprime;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Selo da classificação indicativa, nas cores oficiais (L, 10, 12, 14, 16 e 18). */
final class AgeBadge {
    private AgeBadge() { }

    static TextView create(Context c) {
        TextView badge = Ui.text(c, "", 11.5f, Ui.TEXT, Ui.HEAVY);
        badge.setGravity(Gravity.CENTER);
        badge.setMinWidth(Ui.dp(c, 19));
        badge.setPadding(Ui.dp(c, 3), 0, Ui.dp(c, 3), 0);
        badge.setVisibility(View.GONE);
        return badge;
    }

    /** Medidas numa linha de texto. */
    static LinearLayout.LayoutParams size(Context c) {
        LinearLayout.LayoutParams size = Ui.lp(Ui.WRAP, Ui.dp(c, 19));
        size.rightMargin = Ui.dp(c, 9);
        return size;
    }

    /** Sem classificação conhecida o selo some. */
    static void show(TextView badge, String age) {
        int color;
        switch (age == null ? "" : age) {
            case "L": color = 0xFF00A54F; break;
            case "10": color = 0xFF0095DA; break;
            case "12": color = 0xFFFFCB05; break;
            case "14": color = 0xFFF58220; break;
            case "16": color = 0xFFED1C24; break;
            case "18": color = 0xFF000000; break;
            default: badge.setVisibility(View.GONE); return;
        }
        Context c = badge.getContext();
        GradientDrawable shape = "18".equals(age) ? Ui.round(color, Ui.dp(c, 3.5f), 0x59FFFFFF, Ui.dp(c, 1)) : Ui.round(color, Ui.dp(c, 3.5f));
        badge.setBackground(shape);
        badge.setTextColor("12".equals(age) ? 0xFF17120A : Ui.TEXT);
        badge.setText(age);
        badge.setContentDescription("L".equals(age) ? "Livre para todos os públicos" : "Não recomendado para menores de " + age + " anos");
        badge.setVisibility(View.VISIBLE);
    }
}
