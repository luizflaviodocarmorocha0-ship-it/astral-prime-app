package br.com.astralprime;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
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
    private volatile boolean expired;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Api.init(this);
        setContentView(R.layout.activity_login);
        userField = findViewById(R.id.field_user);
        passField = findViewById(R.id.field_pass);
        loginButton = findViewById(R.id.btn_login);
        mobileButton = findViewById(R.id.open_mobile);
        mobileButton.setOnClickListener(v -> attempt("", null, false, true));
        progress = findViewById(R.id.progress);
        errorText = findViewById(R.id.error_text);
        View root = findViewById(R.id.login_root);
        root.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)
                fitLogin(right - left, bottom - top);
        });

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
            loginButton.requestFocus();
        }
    }

    private void fitLogin(int width, int height) {
        if (width <= 0 || height <= 0) return;
        boolean compact = height < px(490);
        boolean shortWindow = height < px(320);
        int margin = px(width < px(440) ? 16 : 28);
        View panel = findViewById(R.id.login_panel);
        ViewGroup.LayoutParams panelSize = panel.getLayoutParams();
        panelSize.width = Math.min(px(540), Math.max(1, width - 2 * margin));
        panel.setLayoutParams(panelSize);
        int vertical = px(shortWindow ? 8 : compact ? 14 : 22);
        int horizontal = px(width < px(440) ? 16 : 24);
        panel.setPadding(horizontal, vertical, horizontal, vertical);

        View brand = findViewById(R.id.login_brand);
        brand.setVisibility(height < px(420) ? View.GONE : View.VISIBLE);
        int brandSize = px(compact ? 52 : 76);
        ViewGroup.LayoutParams brandLayout = brand.getLayoutParams();
        brandLayout.width = brandSize;
        brandLayout.height = brandSize;
        brand.setLayoutParams(brandLayout);
        findViewById(R.id.login_title).setVisibility(shortWindow ? View.GONE : View.VISIBLE);

        int feedback = px(shortWindow ? 32 : 44);
        setHeight(findViewById(R.id.login_feedback), feedback);
        int controls = compact ? px(44) : px(50);
        if (shortWindow) {
            // Com o teclado aberto, ajuste os quatro controles ao espaço medido da janela.
            int space = height - 2 * vertical - feedback - px(28 + 8);
            controls = Math.max(px(24), Math.min(controls, space / 4));
        }
        for (View control : new View[]{userField, passField, loginButton, mobileButton})
            setHeight(control, controls);
    }

    private int px(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private static void setHeight(View view, int height) {
        ViewGroup.LayoutParams layout = view.getLayoutParams();
        if (layout.height == height) return;
        layout.height = height;
        view.setLayoutParams(layout);
    }

    private void attempt(String user,String pass,boolean silent) { attempt(user,pass,silent,false); }

    private void attempt(String user,String pass,boolean silent,boolean trial) {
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
                if (trial) Api.startDeviceTrial(this);
                else if (pass == null) Api.resume(); else Api.login(user, pass);
                prepareCatalog(count -> runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    progress.setIndeterminate(false);
                    progress.setMax(3);
                    progress.setProgress(count);
                    loginButton.setText("Preparando catálogo · "+count+"/3");
                }));
            } catch (Api.ApiException e) {
                err = e.getMessage();
                code = e.code;
            }
            final String fErr = err;
            final int fCode = code;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (fErr == null) {
                    openCatalog();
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

    private void prepareCatalog(CatalogWarmup.Progress status) throws Api.ApiException {
        org.json.JSONObject profile=Api.me(false);
        Api.updateTrial(profile);
        expired="expirado".equals(profile.optString("status"));
        boolean active=!expired;
        Api.setCatalogCacheAllowed(active);
        if(active) CatalogWarmup.prepare(this,status);
    }

    private void openCatalog() {
        Intent intent=new Intent(this,HomeActivity.class);
        intent.putExtra("open_account",expired);
        startActivity(intent);
        overridePendingTransition(0,0);
        finish();
    }

    private void setBusy(boolean busy) {
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        loginButton.setEnabled(!busy);
        mobileButton.setEnabled(!busy);
        userField.setEnabled(!busy);
        passField.setEnabled(!busy);
        loginButton.setText(busy ? "Aguarde…" : "Entrar com usuário e senha");
    }

    private void showError(String msg) {
        errorText.setText(msg);
        errorText.setVisibility(View.VISIBLE);
    }

    private void clearError() {
        errorText.setVisibility(View.GONE);
    }
}
