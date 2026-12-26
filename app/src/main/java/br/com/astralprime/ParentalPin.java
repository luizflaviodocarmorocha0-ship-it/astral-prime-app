package br.com.astralprime;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Base64;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** PIN do conteúdo adulto, por conta e só neste aparelho: aqui fica guardado apenas o resumo dele. */
final class ParentalPin {
    private static final String DEFAULT_PIN = "0000";
    private static final int WAIT_MS = 5000; // entre um PIN errado e a próxima tentativa

    /** Confere o que foi digitado: null fecha a janela, texto é o motivo para tentar de novo. */
    private interface Check { String problem(); }

    private ParentalPin() { }

    private static SharedPreferences preferences(Context context) { return context.getSharedPreferences("astral_parental", Context.MODE_PRIVATE); }

    private static String key() { return "pin:" + Api.user(); }

    static boolean configured(Context context) { return Api.user() != null && preferences(context).contains(key()); }

    static void change(Activity a, Runnable saved) {
        if (Api.user() == null) return;
        String account = key();
        EditText current = field(a, "PIN atual"), pin = field(a, "Novo PIN de 4 dígitos"), again = field(a, "Repita o novo PIN");
        form(a, "Alterar PIN parental", configured(a) ? "Digite o PIN atual e escolha um novo." : "O PIN inicial é 0000. Escolha um só seu.", () -> {
            String value = pin.getText().toString();
            if (!value.matches("[0-9]{4}")) return "O novo PIN precisa ter 4 dígitos.";
            if (!value.equals(again.getText().toString())) return "O novo PIN e a repetição precisam ser iguais.";
            String wrong = verify(a, account, current);
            if (wrong != null) return wrong;
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            try {
                String record = Base64.encodeToString(salt, Base64.NO_WRAP) + ":" + Base64.encodeToString(derive(value, salt), Base64.NO_WRAP);
                preferences(a).edit().putString(account, record).apply();
            } catch (GeneralSecurityException error) { return "Não foi possível salvar o PIN."; }
            saved.run();
            return null;
        }, current, pin, again);
    }

    /** `unlocked` só com o PIN certo; `closed` sempre, quando a janela some. */
    static void unlock(Activity a, Runnable unlocked, Runnable closed) {
        if (Api.user() == null) { closed.run(); return; }
        String account = key();
        EditText pin = field(a, "PIN");
        boolean[] right = {false};
        form(a, "Controle parental", configured(a) ? "Digite seu PIN para abrir o conteúdo adulto."
                : "O PIN inicial é 0000. Você pode mudar em Perfil, Preferências.", () -> {
            String wrong = verify(a, account, pin);
            right[0] = wrong == null;
            return wrong;
        }, pin).setOnDismissListener(d -> {
            try { if (right[0] && !a.isFinishing() && account.equals(key())) unlocked.run(); }
            finally { closed.run(); }
        });
    }

    private static Dialog form(Activity a, String title, String hint, Check check, EditText... fields) {
        LinearLayout panel = Dialogs.panel(a, title, hint);
        for (EditText field : fields) {
            panel.addView(field, Ui.lp(Ui.MATCH, Ui.tap(a, 44)));
            Ui.margins(field, 0, Ui.dp(a, 12), 0, 0);
        }
        TextView error = Ui.text(a, "", 13, Ui.ERROR, Ui.SEMI);
        error.setVisibility(View.GONE);
        panel.addView(error);
        Ui.margins(error, 0, Ui.dp(a, 12), 0, 0);
        TextView confirm = Ui.button(a, "Confirmar", true), cancel = Ui.button(a, "Cancelar", false);
        Dialogs.actions(panel, confirm, cancel);
        Dialog dialog = Dialogs.create(a, panel, 400);
        if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        confirm.setOnClickListener(v -> {
            String problem = check.problem();
            if (problem == null) { dialog.dismiss(); return; }
            error.setText(problem);
            error.setVisibility(View.VISIBLE);
        });
        fields[fields.length - 1].setOnEditorActionListener((v, action, event) -> { confirm.performClick(); return false; });
        cancel.setOnClickListener(v -> dialog.cancel());
        dialog.show();
        fields[0].requestFocus();
        return dialog;
    }

    private static EditText field(Activity a, String hint) {
        EditText field = Ui.field(a, hint);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        field.setTypeface(Ui.face(a, Ui.MEDIUM)); // o tipo senha troca a fonte
        field.setSaveEnabled(false);
        return field;
    }

    private static String verify(Context context, String account, EditText field) {
        SharedPreferences prefs = preferences(context);
        String retryAt = account + ":retryAt";
        if (!account.equals(key())) return "A conta mudou. Abra esta janela de novo.";
        if (prefs.getLong(retryAt, 0) > System.currentTimeMillis()) return "Aguarde 5 segundos antes de tentar de novo.";
        try {
            if (matches(field.getText().toString(), prefs.getString(account, null))) {
                prefs.edit().remove(retryAt).apply();
                return null;
            }
        } catch (GeneralSecurityException | IllegalArgumentException error) { return "Não foi possível conferir o PIN."; }
        prefs.edit().putLong(retryAt, System.currentTimeMillis() + WAIT_MS).apply();
        field.setText("");
        field.requestFocus();
        return "PIN incorreto.";
    }

    private static boolean matches(String value, String record) throws GeneralSecurityException {
        if (record == null) return DEFAULT_PIN.equals(value);
        String[] parts = record.split(":", 2);
        return parts.length == 2 && value.matches("[0-9]{4}|[0-9]{6}")
                && MessageDigest.isEqual(Base64.decode(parts[1], Base64.NO_WRAP), derive(value, Base64.decode(parts[0], Base64.NO_WRAP)));
    }

    private static byte[] derive(String pin, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 120_000, 256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }
}
