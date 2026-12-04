package br.com.astralprime;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Tela de login nativa (usuário + senha do cliente). Após o login abre a Home nativa de TV. */
public class LoginActivity extends Activity {

    private EditText userField, passField;
    private Button loginButton, mobileButton;
    private ProgressBar progress;
    private TextView errorText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Api.init(this);
        setContentView(R.layout.activity_login);

        userField = findViewById(R.id.field_user);
        passField = findViewById(R.id.field_pass);
        loginButton = findViewById(R.id.btn_login);
        mobileButton = findViewById(R.id.open_mobile);
        mobileButton.setOnClickListener(v -> TvQr.show(this, "Abra a Astral Prime no celular", Api.BASE, "Crie um teste ou abra seu acesso no celular. Depois, informe o usuário e a senha nesta TV."));
        progress = findViewById(R.id.progress);
        errorText = findViewById(R.id.error_text);

        loginButton.setOnClickListener(v -> attempt(
                userField.getText().toString().trim(),
                passField.getText().toString(),
                false));

        passField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                loginButton.performClick();
                return true;
            }
            return false;
        });

        // Auto-login: se já há credenciais salvas, entra sozinho (re-loga porque a sessão expira em 6h).
        SharedPreferences p = getSharedPreferences(Api.PREFS, MODE_PRIVATE);
        String savedUser = p.getString(Api.K_USER, "");
        String savedPass = p.getString(Api.K_PASS, "");
        p.edit().remove(Api.K_PASS).apply();
        if (!savedUser.isEmpty()) userField.setText(savedUser);
        if (Api.hasSavedLogin()) {
            attempt(savedUser, null, true);
        } else if (!savedUser.isEmpty() && !savedPass.isEmpty()) {
            attempt(savedUser, savedPass, true);
        } else {
            userField.requestFocus();
        }
    }

    private void attempt(String user, String pass, boolean silent) {
        if (pass != null && (TextUtils.isEmpty(user) || TextUtils.isEmpty(pass))) {
            showError("Informe usuário e senha do seu acesso.");
            return;
        }
        setBusy(true);
        clearError();
        new Thread(() -> {
            String err = null;
            int code = 0;
            try {
                if (pass == null) Api.resume(); else Api.login(user, pass);
            } catch (Api.ApiException e) {
                err = e.getMessage();
                code = e.code;
            }
            final String fErr = err;
            final int fCode = code;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (fErr == null) {
                    startActivity(new Intent(this, StartActivity.class));
                    overridePendingTransition(0, 0);
                    finish();
                    return;
                }
                setBusy(false);
                showError(fErr);
                // Só limpa a senha salva se o servidor recusou o acesso (não por falta de internet).
                if (silent && fCode >= 400 && fCode < 500) passField.setText("");
                if (silent) (passField.getText().length() == 0 ? passField : loginButton).requestFocus();
            });
        }).start();
    }

    private void setBusy(boolean busy) {
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        loginButton.setEnabled(!busy);
        mobileButton.setEnabled(!busy);
        userField.setEnabled(!busy);
        passField.setEnabled(!busy);
        loginButton.setText(busy ? "Entrando..." : "ENTRAR");
    }

    private void showError(String msg) {
        errorText.setText(msg);
        errorText.setVisibility(View.VISIBLE);
    }

    private void clearError() {
        errorText.setVisibility(View.GONE);
    }
}
