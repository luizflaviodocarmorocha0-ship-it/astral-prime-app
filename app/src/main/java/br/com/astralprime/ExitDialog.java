package br.com.astralprime;

import android.app.Activity;
import android.os.SystemClock;
import android.view.KeyEvent;

/** Só fecha o aplicativo depois de confirmar: quem volta rápido demais não perde o que procurava. */
final class ExitDialog {
    private static final long GUARD_MS = 800;

    private ExitDialog() { }

    static void confirm(Activity a) {
        if (a.isFinishing()) return;
        // "Voltar" repetido logo depois de abrir não fecha a janela nem o aplicativo.
        long[] last = {SystemClock.uptimeMillis()};
        boolean[] swallow = {false};
        Dialogs.confirm(a, "Sair do Astral Prime?", "Você quer mesmo fechar o aplicativo?", "Continuar no app", "Sair", a::finishAffinity)
                .setOnKeyListener((dialog, key, event) -> {
                    if (key != KeyEvent.KEYCODE_BACK && key != KeyEvent.KEYCODE_ESCAPE) return false;
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        long now = SystemClock.uptimeMillis();
                        swallow[0] = event.getRepeatCount() > 0 || now - last[0] < GUARD_MS;
                        if (swallow[0]) last[0] = now;
                    }
                    return swallow[0];
                });
    }
}
