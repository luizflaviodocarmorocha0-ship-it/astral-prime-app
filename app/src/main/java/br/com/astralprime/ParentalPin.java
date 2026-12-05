package br.com.astralprime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Base64;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class ParentalPin {
    private static final String DEFAULT_PIN = "0000";

    private ParentalPin() {}

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("astral_parental", Context.MODE_PRIVATE);
    }

    private static String key() {
        return "pin:" + Api.user();
    }

    static boolean configured(Context context) {
        return Api.user() != null && preferences(context).contains(key());
    }

    static void change(Activity activity, Runnable saved) {
        if (Api.user() == null) return;
        String account = key();
        EditText current = field(activity, "PIN atual");
        EditText pin = field(activity, "Novo PIN de 4 dígitos");
        EditText confirm = field(activity, "Confirme o PIN");
        LinearLayout fields = Ui.column(activity);
        int inset = Ui.dp(activity, 20);
        fields.setPadding(inset, 0, inset, 0);
        fields.addView(current);
        fields.addView(pin);
        fields.addView(confirm);
        AlertDialog dialog = dialog(activity, "Alterar PIN parental", configured(activity)
                ? "Confirme seu PIN atual e escolha um novo." : "No primeiro acesso, o PIN atual é 0000.");
        dialog.setView(fields);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = pin.getText().toString();
            if (!value.matches("[0-9]{4}")) { pin.setError("Digite 4 dígitos."); return; }
            if (!value.equals(confirm.getText().toString())) { confirm.setError("Os PINs precisam ser iguais."); return; }
            if (!account.equals(key())) { dialog.dismiss(); return; }
            if (!verify(activity, account, current)) return;
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            try {
                String record = Base64.encodeToString(salt, Base64.NO_WRAP) + ":"
                        + Base64.encodeToString(derive(value, salt), Base64.NO_WRAP);
                preferences(activity).edit().putString(account, record).apply();
                dialog.dismiss();
                saved.run();
            } catch (GeneralSecurityException error) { pin.setError("Não foi possível salvar o PIN."); }
        });
    }

    static void unlock(Activity activity, Runnable unlocked, Runnable closed) {
        if (Api.user() == null) { closed.run(); return; }
        String account = key();
        EditText pin = field(activity, "PIN");
        AlertDialog dialog = dialog(activity, "Controle parental", configured(activity)
                ? "Digite seu PIN para abrir os canais adultos."
                : "Digite o PIN inicial 0000. Você pode alterá-lo em Minha conta.");
        dialog.setView(pin);
        dialog.setOnDismissListener(ignored -> closed.run());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (!account.equals(key())) { dialog.dismiss(); return; }
            if (!verify(activity, account, pin)) return;
            dialog.setOnDismissListener(ignored -> {
                try {
                    if (!activity.isFinishing() && account.equals(key())) unlocked.run();
                } finally { closed.run(); }
            });
            dialog.dismiss();
        });
    }

    private static boolean verify(Context context, String account, EditText pin) {
        SharedPreferences prefs = preferences(context);
        String retryAt = account + ":retryAt";
        if (prefs.getLong(retryAt, 0) > System.currentTimeMillis()) {
            pin.setError("Aguarde antes de tentar novamente.");
            return false;
        }
        try {
            String record = prefs.getString(account, null);
            String value = pin.getText().toString();
            if (matches(value, record)) {
                prefs.edit().remove(retryAt).apply();
                return true;
            }
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            pin.setError("Não foi possível conferir o PIN.");
            return false;
        }
        prefs.edit().putLong(retryAt, System.currentTimeMillis() + 5000).apply();
        pin.setText("");
        pin.setError("PIN incorreto.");
        return false;
    }

    static boolean matches(String value, String record) throws GeneralSecurityException {
        if (record == null) return DEFAULT_PIN.equals(value);
        String[] parts = record.split(":", 2);
        return parts.length == 2 && value.matches("[0-9]{4}|[0-9]{6}")
                && MessageDigest.isEqual(Base64.decode(parts[1], Base64.NO_WRAP),
                        derive(value, Base64.decode(parts[0], Base64.NO_WRAP)));
    }

    private static AlertDialog dialog(Activity activity, String title, String hint) {
        AlertDialog dialog = new AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title).setMessage(hint).setPositiveButton("Confirmar", null)
                .setNegativeButton("Cancelar", null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        return dialog;
    }

    private static EditText field(Activity activity, String hint) {
        EditText pin = new EditText(activity);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        pin.setHint(hint);
        pin.setSaveEnabled(false);
        return pin;
    }

    private static byte[] derive(String pin, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 120_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
        } finally { spec.clearPassword(); }
    }
}
