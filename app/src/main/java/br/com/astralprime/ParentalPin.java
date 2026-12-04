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

    static void configure(Activity activity, Runnable saved) {
        if (Api.user() == null || configured(activity)) return;
        String account = key();
        EditText pin = field(activity, "Novo PIN");
        EditText confirm = field(activity, "Confirme o PIN");
        LinearLayout fields = Ui.column(activity);
        int inset = Ui.dp(activity, 20);
        fields.setPadding(inset, 0, inset, 0);
        fields.addView(pin);
        fields.addView(confirm);
        AlertDialog dialog = dialog(activity, "Controle parental", "Crie um PIN de 6 dígitos para este acesso na TV.");
        dialog.setView(fields);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = pin.getText().toString();
            if (!value.matches("[0-9]{6}")) { pin.setError("Digite 6 dígitos."); return; }
            if (!value.equals(confirm.getText().toString())) { confirm.setError("Os PINs precisam ser iguais."); return; }
            if (!account.equals(key()) || configured(activity)) { dialog.dismiss(); return; }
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

    static void unlock(Activity activity, Runnable unlocked) {
        if (Store.adultUnlocked()) { unlocked.run(); return; }
        if (!configured(activity)) {
            new AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Conteúdo adulto oculto")
                    .setMessage("Configure um PIN em Minha conta, em Preferências e ajuda.")
                    .setPositiveButton("Fechar", null).show();
            return;
        }
        String account = key();
        SharedPreferences prefs = preferences(activity);
        String retryAt = account + ":retryAt";
        EditText pin = field(activity, "PIN de 6 dígitos");
        AlertDialog dialog = dialog(activity, "Controle parental", "Digite o PIN para mostrar o conteúdo adulto nesta sessão.");
        dialog.setView(pin);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (!account.equals(key())) { dialog.dismiss(); return; }
            if (prefs.getLong(retryAt, 0) > System.currentTimeMillis()) { pin.setError("Aguarde antes de tentar novamente."); return; }
            try {
                String[] record = prefs.getString(account, "").split(":", 2);
                String value = pin.getText().toString();
                if (record.length == 2 && value.matches("[0-9]{6}")
                        && MessageDigest.isEqual(Base64.decode(record[1], Base64.NO_WRAP),
                                derive(value, Base64.decode(record[0], Base64.NO_WRAP)))) {
                    prefs.edit().remove(retryAt).apply();
                    Store.setAdultUnlocked(true);
                    dialog.dismiss();
                    unlocked.run();
                    return;
                }
            } catch (GeneralSecurityException | IllegalArgumentException error) {
                pin.setError("Não foi possível conferir o PIN.");
                return;
            }
            prefs.edit().putLong(retryAt, System.currentTimeMillis() + 5000).apply();
            pin.setText("");
            pin.setError("PIN incorreto.");
        });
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
