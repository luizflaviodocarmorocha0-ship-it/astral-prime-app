package br.com.astralprime;

import android.app.Activity;
import android.app.Dialog;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Só fecha o aplicativo depois de confirmar: quem volta rápido demais não perde o que procurava. */
public final class ExitDialog {
    private static final long GUARD_MS = 800;

    private ExitDialog() { }

    public static void confirm(Activity a) {
        if (a.isFinishing()) return;
        LinearLayout panel = ChannelDialogs.panel(a);
        panel.addView(Ui.display(a, "Sair do Astral Prime?", 24));
        TextView hint = Ui.text(a, "Você quer mesmo fechar o aplicativo?", 14, Ui.SOFT, Ui.MEDIUM);
        panel.addView(hint);
        Ui.margins(hint, 0, Ui.dp(a, 6), 0, Ui.dp(a, 18));
        LinearLayout actions = Ui.row(a);
        TextView stay = Ui.button(a, "Continuar no app", true), leave = Ui.button(a, "Sair", false);
        actions.addView(stay);
        actions.addView(leave);
        panel.addView(actions);
        Dialog d = ChannelDialogs.dialog(a, panel, 380, false);
        stay.setOnClickListener(v -> d.dismiss());
        leave.setOnClickListener(v -> { d.dismiss(); a.finishAffinity(); });
        // "Voltar" repetido logo depois de abrir não fecha a janela nem o aplicativo.
        long[] last = {SystemClock.uptimeMillis()};
        boolean[] swallow = {false};
        d.setOnKeyListener((x, key, ev) -> {
            if (key != KeyEvent.KEYCODE_BACK && key != KeyEvent.KEYCODE_ESCAPE) return false;
            if (ev.getAction() == KeyEvent.ACTION_DOWN) {
                long now = SystemClock.uptimeMillis();
                swallow[0] = ev.getRepeatCount() > 0 || now - last[0] < GUARD_MS;
                if (swallow[0]) last[0] = now;
            }
            return swallow[0];
        });
        d.show();
        stay.requestFocus();
    }
}
