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
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.view.Gravity;

/** Tela de login nativa (usuário + senha do cliente). Após o login abre a Home nativa de TV. */
public class LoginActivity extends Activity {

    private EditText userField, passField;
    private Button loginButton, mobileButton;
    private ProgressBar progress;
    private TextView errorText;
    private volatile int pairingAttempt;
    private boolean welcome;
    private ImageView pairImage;
    private TextView pairStatus;
    private TextView pairRetry;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Api.init(this);
        if (Api.hasSavedLogin() || getSharedPreferences(Api.PREFS, MODE_PRIVATE).contains(Api.K_PASS)) showForm(true);
        else showWelcome();
    }

    private void showWelcome() {
        welcome = true;
        ScrollView frame = new ScrollView(this);
        frame.setFillViewport(true);
        frame.setBackgroundColor(Ui.BG);
        boolean compact = getResources().getConfiguration().screenWidthDp < 620;
        LinearLayout layout = compact ? Ui.column(this) : Ui.row(this);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        layout.setPadding(Ui.dp(this, 42), Ui.dp(this, 26), Ui.dp(this, 42), Ui.dp(this, 26));
        frame.addView(layout);
        LinearLayout intro = Ui.column(this);
        LinearLayout panel = Ui.column(this);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22));
        panel.setBackground(Ui.round(Ui.SURFACE, Ui.dp(this, 18), Ui.STROKE, Ui.dp(this, 1)));
        layout.addView(intro, compact ? Ui.lp(Ui.MATCH, Ui.WRAP) : Ui.lp(0, Ui.WRAP, 1.2f));
        LinearLayout.LayoutParams panelParams = compact ? Ui.lp(Ui.MATCH, Ui.WRAP) : Ui.lp(0, Ui.WRAP, 1f);
        if (compact) panelParams.topMargin=Ui.dp(this, 20);
        else panelParams.leftMargin=Ui.dp(this, 34);
        layout.addView(panel, panelParams);

        ImageView brand = new ImageView(this);
        brand.setImageResource(R.drawable.ic_brand);
        brand.setContentDescription("Astral Prime");
        brand.setScaleType(ImageView.ScaleType.FIT_CENTER);
        intro.addView(brand, Ui.lp(Ui.dp(this, 92), Ui.dp(this, 84)));
        intro.addView(Ui.kicker(this, "CATÁLOGO ASTRAL PRIME"));
        intro.addView(Ui.display(this, "ENTRE NA SUA TV\nEM SEGUNDOS.", 43));
        TextView copy=Ui.text(this, "Aponte a câmera do celular para o QR e confirme o acesso no site.", 16, Ui.MUTED, Ui.MEDIUM);
        intro.addView(copy);
        Ui.margins(copy,0,Ui.dp(this,8),0,Ui.dp(this,18));
        TextView manual=Ui.button(this,"Entrar com usuário e senha",true);
        manual.setOnClickListener(view -> showForm(false));
        intro.addView(manual,Ui.lp(Ui.WRAP,Ui.WRAP));
        TextView trial=Ui.button(this,"Testar 2 horas grátis",false);
        trial.setOnClickListener(view -> TvQr.show(this,"Teste Astral Prime","https://astralprime.com.br/#teste",
                "Comece seu teste no site. Depois escaneie o QR de pareamento desta TV."));
        intro.addView(trial,Ui.lp(Ui.WRAP,Ui.WRAP));
        Ui.margins(trial,0,Ui.dp(this,8),0,0);

        panel.addView(Ui.kicker(this,"CONECTE PELO CELULAR"));
        pairImage=new ImageView(this);
        pairImage.setContentDescription("QR Code de pareamento");
        panel.addView(pairImage,Ui.lp(Ui.dp(this,205),Ui.dp(this,205)));
        pairStatus=Ui.text(this,"Gerando código…",14,Ui.MUTED,Ui.MEDIUM);
        pairStatus.setGravity(Gravity.CENTER);
        panel.addView(pairStatus);
        pairRetry=Ui.button(this,"Gerar novo QR Code",false);
        pairRetry.setOnClickListener(view -> startPairing());
        panel.addView(pairRetry);
        Ui.margins(pairRetry,0,Ui.dp(this,12),0,0);
        setContentView(frame);
        manual.requestFocus();
        startPairing();
    }

    private void showForm(boolean resume) {
        welcome = false;
        pairingAttempt++;
        setContentView(R.layout.activity_login);

        userField = findViewById(R.id.field_user);
        passField = findViewById(R.id.field_pass);
        loginButton = findViewById(R.id.btn_login);
        mobileButton = findViewById(R.id.open_mobile);
        mobileButton.setOnClickListener(v -> showWelcome());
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
        if (resume && Api.hasSavedLogin()) {
            attempt(savedUser, null, true);
        } else if (resume && !savedUser.isEmpty() && !savedPass.isEmpty()) {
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
        boolean active=!"expirado".equals(Api.me(false).optString("status"));
        Api.setCatalogCacheAllowed(active);
        if(active) CatalogWarmup.prepare(this,status);
    }

    private void openCatalog() {
        pairingAttempt++;
        startActivity(new Intent(this, HomeActivity.class));
        overridePendingTransition(0,0);
        finish();
    }

    private void startPairing() {
        int attempt=++pairingAttempt;
        pairImage.setImageDrawable(null);
        pairRetry.setEnabled(false);
        pairStatus.setText("Gerando código…");
        new Thread(() -> {
            try {
                org.json.JSONObject pair=Api.startTvLogin();
                String code=pair.optString("code"), deviceKey=pair.optString("deviceKey");
                String url=pair.optString("url");
                if (!code.matches("[a-f0-9]{48}") || !deviceKey.matches("[a-f0-9]{48}")
                        || !url.equals("https://tv.astralprime.com.br/#login="+code))
                    throw new Api.ApiException(502,"O site não retornou um código válido.");
                android.graphics.Bitmap bitmap=AccountScreen.qrBitmap(url,420);
                if (bitmap==null) throw new Api.ApiException(502,"Não foi possível desenhar o QR.");
                runOnUiThread(() -> {
                    if (attempt!=pairingAttempt || isFinishing()) return;
                    pairImage.setImageBitmap(bitmap);
                    pairStatus.setText("Escaneie em até 5 minutos.");
                });
                long deadline=android.os.SystemClock.elapsedRealtime()+300_000;
                while (attempt==pairingAttempt && android.os.SystemClock.elapsedRealtime()<deadline) {
                    Thread.sleep(3000);
                    if(attempt!=pairingAttempt) return;
                    if(!Api.pollTvLogin(code,deviceKey)) continue;
                    prepareCatalog(count -> runOnUiThread(() -> {
                        if(attempt==pairingAttempt&&!isFinishing()) pairStatus.setText("Preparando catálogo · "+count+"/3");
                    }));
                    runOnUiThread(() -> { if (attempt==pairingAttempt && !isFinishing()) openCatalog(); });
                    return;
                }
                if (attempt==pairingAttempt) finishPairing(attempt,"QR vencido. Gere outro código.");
            } catch (Api.ApiException error) {
                finishPairing(attempt,error.getMessage());
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            }
        },"astral-tv-pair").start();
    }

    private void finishPairing(int attempt,String message) {
        runOnUiThread(() -> {
            if (attempt!=pairingAttempt || isFinishing()) return;
            pairImage.setImageDrawable(null);
            pairStatus.setText(message);
            pairRetry.setEnabled(true);
        });
    }

    @Override public void onBackPressed() {
        if (!welcome) showWelcome();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        pairingAttempt++;
        super.onDestroy();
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
