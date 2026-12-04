package br.com.astralprime;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Minha conta: perfil, anel com os dias restantes, plano e renovação pelo celular (QR com o plano
 * e o usuário; a senha nunca vai na URL), aparelho conectado, atalhos de preferências e suporte por
 * WhatsApp. A TV consulta a validade periodicamente e atualiza sozinha após o pagamento.
 */
public class AccountScreen implements Screen {

    private int qrGeneration;
    /** Atendimento (Vendas 1) — o mesmo número público do site. */
    static final String WHATSAPP = "https://wa.me/5511987470505";
    static final String WHATSAPP_LABEL = "(11) 98747-0505";

    static final class Plan {
        final String id, name; final int cents, days;
        Plan(String id, String name, int cents, int days) { this.id = id; this.name = name; this.cents = cents; this.days = days; }
    }

    /** Valores públicos do Assine (fallback quando a origem não lista as opções). */
    static final Plan[] DEFAULT_PLANS = {
            new Plan("quinzenal", "Quinzenal", 1290, 15),
            new Plan("mensal", "Mensal", 2490, 30),
            new Plan("trimestral", "Trimestral", 6990, 90),
            new Plan("semestral", "Semestral", 12990, 180),
            new Plan("anual", "Anual", 24990, 365),
    };

    private final HomeActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ScrollView root;
    private final TextView avatar, hello, userLine, planLabel, statusBadge, validLabel, periodLabel, payTitle, payHint, screensLine;
    private final Ring ring;
    private final LinearLayout planList, tiles;
    private final TextView renewBtn, changeBtn;
    private final ImageView qr;
    private TextView tileParental, tileQuality, tileAudio, tileHistory;
    private List<Plan> plans = new ArrayList<>();
    private Plan selected;
    private long validUntil = -1;
    private boolean visible;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            refresh(true);
            ui.postDelayed(this, 20000);
        }
    };

    public AccountScreen(HomeActivity a) {
        this.a = a;
        root = new ScrollView(a);
        root.setFillViewport(true);
        root.setVerticalScrollBarEnabled(false);
        root.setBackground(Ui.fade(GradientDrawable.Orientation.TL_BR, 0xFF1D1450, 0xFF0F0C26, Ui.BG));
        LinearLayout page = Ui.column(a);
        page.setPadding(Ui.dp(a, 32), Ui.dp(a, 22), Ui.dp(a, 32), Ui.dp(a, 40));
        root.addView(page, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));

        // ---- Cabeçalho: avatar, nome e sair ----
        LinearLayout head = Ui.row(a);
        avatar = Ui.text(a, "?", 22, Ui.INK, Ui.DISPLAY);
        avatar.setGravity(Gravity.CENTER);
        GradientDrawable av = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFFFFE08A, Ui.GOLD, 0xFFD9932B});
        av.setShape(GradientDrawable.OVAL);
        avatar.setBackground(av);
        head.addView(avatar, Ui.lp(Ui.dp(a, 58), Ui.dp(a, 58)));
        LinearLayout who = Ui.column(a);
        hello = Ui.display(a, "Minha conta", 28);
        userLine = Ui.text(a, "", 13, Ui.MUTED, Ui.MEDIUM);
        who.addView(hello);
        who.addView(userLine);
        Ui.margins(userLine, 0, Ui.dp(a, 4), 0, 0);
        TextView access = Ui.button(a, "Senha •••••••• · Mostrar", false);
        access.setOnClickListener(v -> showAccess());
        who.addView(access, Ui.lp(Ui.WRAP, Ui.WRAP));
        Ui.margins(access, 0, Ui.dp(a, 8), 0, 0);
        LinearLayout.LayoutParams wp = Ui.lp(0, Ui.WRAP, 1f);
        wp.leftMargin = Ui.dp(a, 16);
        head.addView(who, wp);
        TextView logout = Ui.button(a, "Sair da conta", false);
        logout.setOnClickListener(v -> a.confirmLogout());
        Ui.margins(logout, 0, 0, 0, 0);
        head.addView(logout);
        page.addView(head, Ui.lp(Ui.MATCH, Ui.WRAP));

        boolean compact=a.getResources().getConfiguration().screenWidthDp<960;
        LinearLayout main = compact?Ui.column(a):Ui.row(a);
        main.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams mp = Ui.lp(Ui.MATCH, Ui.WRAP);
        mp.topMargin = Ui.dp(a, 18);
        page.addView(main, mp);

        // ---- Coluna da esquerda ----
        LinearLayout left = Ui.column(a);
        main.addView(left, compact?Ui.lp(Ui.MATCH,Ui.WRAP):Ui.lp(0, Ui.WRAP, 1.3f));

        // Cartão do plano com o anel de dias.
        LinearLayout plan = Ui.row(a);
        plan.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, 0xFF2A2163, 0xFF1A1640));
        ((GradientDrawable) plan.getBackground()).setCornerRadius(Ui.dp(a, 18));
        ((GradientDrawable) plan.getBackground()).setStroke(Ui.dp(a, 1), Ui.alpha(Ui.GOLD, 0.45f));
        plan.setPadding(Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16));
        ring = new Ring(a);
        plan.addView(ring, Ui.lp(Ui.dp(a, 118), Ui.dp(a, 118)));
        LinearLayout info = Ui.column(a);
        LinearLayout top = Ui.row(a);
        planLabel = Ui.kicker(a, "Plano");
        top.addView(planLabel);
        statusBadge = Ui.text(a, "", 10, 0xFF7BE3A2, Ui.BOLD);
        statusBadge.setLetterSpacing(0.08f);
        statusBadge.setPadding(Ui.dp(a, 8), Ui.dp(a, 3), Ui.dp(a, 8), Ui.dp(a, 3));
        top.addView(statusBadge);
        Ui.margins(statusBadge, Ui.dp(a, 10), 0, 0, 0);
        info.addView(top);
        validLabel = Ui.display(a, "Carregando…", 20);
        info.addView(validLabel);
        Ui.margins(validLabel, 0, Ui.dp(a, 8), 0, 0);
        periodLabel = Ui.text(a, "", 12, Ui.MUTED, Ui.MEDIUM);
        info.addView(periodLabel);
        Ui.margins(periodLabel, 0, Ui.dp(a, 4), 0, 0);
        LinearLayout btns = Ui.row(a);
        renewBtn = Ui.button(a, "Renovar agora", true);
        renewBtn.setOnClickListener(v -> renewNow());
        changeBtn = Ui.button(a, "Trocar plano", false);
        changeBtn.setOnClickListener(v -> focusPlans());
        btns.addView(renewBtn);
        btns.addView(changeBtn);
        info.addView(btns);
        Ui.margins(btns, 0, Ui.dp(a, 12), 0, 0);
        LinearLayout.LayoutParams ip = Ui.lp(0, Ui.WRAP, 1f);
        ip.leftMargin = Ui.dp(a, 20);
        plan.addView(info, ip);
        left.addView(plan, Ui.lp(Ui.MATCH, Ui.WRAP));

        // Aparelhos conectados (só o que o app sabe de verdade).
        section(left, "Aparelhos conectados");
        LinearLayout dev = Ui.row(a);
        dev.setBackground(Ui.round(0xFF16133A, Ui.dp(a, 14), 0xFF2D2955, Ui.dp(a, 1)));
        dev.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));
        TextView tv = Ui.text(a, "📺", 22, Ui.TEXT, Ui.BOLD);
        dev.addView(tv);
        LinearLayout devInfo = Ui.column(a);
        TextView devName = Ui.text(a, deviceName() + "  ·  este aparelho", 14, Ui.TEXT, Ui.BOLD);
        devName.setSingleLine(true);
        devName.setEllipsize(TextUtils.TruncateAt.END);
        screensLine = Ui.text(a, "Conectado agora", 12, Ui.MUTED, Ui.MEDIUM);
        devInfo.addView(devName);
        devInfo.addView(screensLine);
        Ui.margins(screensLine, 0, Ui.dp(a, 3), 0, 0);
        LinearLayout.LayoutParams dp = Ui.lp(0, Ui.WRAP, 1f);
        dp.leftMargin = Ui.dp(a, 14);
        dev.addView(devInfo, dp);
        TextView online = Ui.text(a, "● ONLINE", 11, 0xFF7BE3A2, Ui.BOLD);
        dev.addView(online);
        left.addView(dev, Ui.lp(Ui.MATCH, Ui.WRAP));

        // Atalhos.
        section(left, "Preferências e ajuda");
        tiles = Ui.column(a);
        left.addView(tiles, Ui.lp(Ui.MATCH, Ui.WRAP));
        buildTiles();

        // ---- Coluna da direita: planos e QR ----
        LinearLayout right = Ui.column(a);
        right.setBackground(Ui.round(0xFF16133A, Ui.dp(a, 18), 0xFF3A3470, Ui.dp(a, 1)));
        right.setPadding(Ui.dp(a, 20), Ui.dp(a, 18), Ui.dp(a, 20), Ui.dp(a, 18));
        LinearLayout.LayoutParams rpp = compact?Ui.lp(Ui.MATCH,Ui.WRAP):Ui.lp(0, Ui.WRAP, 1f);
        if(compact)rpp.topMargin=Ui.dp(a,18);else rpp.leftMargin=Ui.dp(a,24);
        main.addView(right, rpp);
        right.addView(Ui.kicker(a, "Renovar pelo celular"));
        planList = Ui.column(a);
        LinearLayout.LayoutParams pl = Ui.lp(Ui.MATCH, Ui.WRAP);
        pl.topMargin = Ui.dp(a, 10);
        right.addView(planList, pl);
        LinearLayout qrRow = Ui.column(a);
        qrRow.setGravity(Gravity.CENTER_HORIZONTAL);
        qrRow.setPadding(Ui.dp(a,14),Ui.dp(a,14),Ui.dp(a,14),Ui.dp(a,14));
        qrRow.setBackground(Ui.round(0xFF1C1840,Ui.dp(a,16),0xFF484170,Ui.dp(a,1)));
        qr = new ImageView(a);
        qr.setBackground(Ui.round(Color.WHITE, Ui.dp(a, 12)));
        int qp = Ui.dp(a, 8);
        qr.setPadding(qp, qp, qp, qp);
        qrRow.addView(qr, Ui.lp(Ui.dp(a, 180), Ui.dp(a, 180)));
        qr.setVisibility(View.GONE);
        LinearLayout qrText = Ui.column(a);
        payTitle = Ui.display(a, "", 18);
        payHint = Ui.text(a, "Escaneie para pagar com Pix, cartão ou boleto. A TV atualiza sozinha quando o pagamento for aprovado.", 12, Ui.MUTED, Ui.MEDIUM);
        payHint.setLineSpacing(Ui.dp(a, 3), 1f);
        qrText.addView(payTitle);
        qrText.addView(payHint);
        Ui.margins(payHint, 0, Ui.dp(a, 8), 0, 0);
        LinearLayout.LayoutParams qtp = Ui.lp(Ui.MATCH, Ui.WRAP);
        qtp.topMargin = Ui.dp(a, 12);
        payTitle.setGravity(Gravity.CENTER);
        payHint.setGravity(Gravity.CENTER);
        qrRow.addView(qrText, qtp);
        LinearLayout.LayoutParams qrp = Ui.lp(Ui.MATCH, Ui.WRAP);
        qrp.topMargin = Ui.dp(a, 6);
        right.addView(qrRow, qrp);

        setPlans(java.util.Arrays.asList(DEFAULT_PLANS));
        bindProfile(null);
    }

    private void section(LinearLayout parent, String title) {
        TextView t = Ui.kicker(a, title);
        t.setTextColor(Ui.MUTED);
        LinearLayout.LayoutParams lp = Ui.lp(Ui.WRAP, Ui.WRAP);
        lp.topMargin = Ui.dp(a, 18);
        lp.bottomMargin = Ui.dp(a, 8);
        parent.addView(t, lp);
    }

    private static String deviceName() {
        String m = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        String model = Build.MODEL == null ? "Android TV" : Build.MODEL.trim();
        if (!m.isEmpty() && !model.toLowerCase(Locale.ROOT).startsWith(m.toLowerCase(Locale.ROOT))) model = Character.toUpperCase(m.charAt(0)) + m.substring(1) + " " + model;
        return model;
    }

    // ---------------------------------------------------------------- atalhos

    private void buildTiles() {
        tiles.removeAllViews();
        LinearLayout r1 = Ui.row(a), r2 = Ui.row(a), r3 = Ui.row(a);
        tiles.addView(r1, Ui.lp(Ui.MATCH, Ui.WRAP));
        tiles.addView(r2, Ui.lp(Ui.MATCH, Ui.WRAP));
        tiles.addView(r3, Ui.lp(Ui.MATCH, Ui.WRAP));
        tileQuality = tile(r1, "📶", "Qualidade de vídeo", "", v -> chooseQuality());
        tileAudio = tile(r1, "🎧", "Áudio e legendas", "", v -> chooseAudio());
        tileParental = tile(r2, "🛡️", "Controle parental", "", v -> toggleAdult());
        tileHistory = tile(r2, "🕘", "Histórico", "", v -> showHistory());
        tile(r3, "🔑", "Dados de acesso", "Usuário e senha", v -> showAccess());
        tile(r3, "💬", "Suporte", "WhatsApp por QR Code", v -> showSupport());
        updateTiles();
    }

    private TextView tile(LinearLayout row, String icon, String title, String sub, View.OnClickListener click) {
        LinearLayout t = Ui.column(a);
        float r = Ui.dp(a, 14);
        t.setBackground(Ui.states(Ui.round(0xFF2A2452, r, Ui.GOLD, Ui.dp(a, 2)), null, Ui.round(0xFF16133A, r, 0xFF2D2955, Ui.dp(a, 1))));
        t.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(click);

        TextView ic = Ui.text(a, icon, 20, Ui.TEXT, Ui.BOLD);
        TextView ti = Ui.text(a, title, 14, Ui.TEXT, Ui.BOLD);
        ti.setMaxLines(2);
        ti.setEllipsize(TextUtils.TruncateAt.END);
        TextView su = Ui.text(a, sub, 11, Ui.MUTED, Ui.MEDIUM);
        su.setMaxLines(2);
        su.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(ic);
        t.addView(ti);
        t.addView(su);
        Ui.margins(ti, 0, Ui.dp(a, 8), 0, Ui.dp(a, 3));
        t.setContentDescription(title);
        t.setMinimumHeight(Ui.dp(a,105));
        LinearLayout.LayoutParams lp = Ui.lp(0, Ui.WRAP, 1f);
        lp.rightMargin = Ui.dp(a, 10);
        lp.bottomMargin = Ui.dp(a, 10);
        row.addView(t, lp);
        return su;
    }

    private void updateTiles() {
        tileParental.setText(Store.adultUnlocked() ? "Adultos visíveis" : "Adultos ocultos · PIN");
        String q = Channels.prefs(a).quality();
        tileQuality.setText("auto".equals(q) ? "Automática" : q + " · " + Channels.qualityLabel(q));
        tileAudio.setText(PlayerPrefs.summary(a));
        int n = Store.history(a).size();
        tileHistory.setText(n == 0 ? "Nada assistido ainda" : n + (n == 1 ? " título assistido" : " títulos assistidos"));
    }

    private AlertDialog.Builder dialog(String title) {
        return new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert).setTitle(title);
    }

    private void showAccess() {
        String user = Api.user() == null ? "—" : Api.user();
        new Thread(() -> {
            String pass="";
            try {
                pass = Api.devicePassword();
            } catch (Api.ApiException ignored) {
                try { pass = Hero.s(Api.me(false).optJSONObject("credenciais"), "senha"); }
                catch (Api.ApiException unavailable) { }
            }
            final String password=pass;
            a.runOnUiThread(() -> { if (!a.isFinishing() && user.equals(Api.user())) showCredentials(user,password); });
        },"astral-access").start();
    }

    private void showCredentials(String user,String pass) {
        LinearLayout box = Ui.column(a);
        int p = Ui.dp(a, 22);
        box.setPadding(p, Ui.dp(a, 8), p, 0);
        box.addView(Ui.text(a, "Usuário", 12, Ui.MUTED, Ui.MEDIUM));
        box.addView(Ui.text(a, user, 20, Ui.TEXT, Ui.BOLD));
        TextView pl = Ui.text(a, "Senha", 12, Ui.MUTED, Ui.MEDIUM);
        box.addView(pl);
        Ui.margins(pl, 0, Ui.dp(a, 14), 0, 0);
        TextView pv = Ui.text(a, mask(pass), 20, Ui.TEXT, Ui.BOLD);
        box.addView(pv);
        TextView hint = Ui.text(a, "Use estes dados para entrar no site e em outros aparelhos. Não compartilhe sua senha.", 12, Ui.MUTED, Ui.MEDIUM);
        box.addView(hint);
        Ui.margins(hint, 0, Ui.dp(a, 14), 0, 0);
        AlertDialog d = dialog("Dados de acesso").setView(box)
                .setPositiveButton("Fechar", null)
                .setNeutralButton("Mostrar senha", null)
                .create();
        d.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            boolean showing = !mask(pass).equals(pv.getText().toString());
            pv.setText(showing ? mask(pass) : pass == null ? "—" : pass);
            ((TextView) v).setText(showing ? "Mostrar senha" : "Ocultar senha");
        }));
        d.show();
    }

    private static String mask(String s) { return s == null || s.isEmpty() ? "—" : "••••••••"; }

    private void chooseQuality() {
        final String[] ids = {"auto", "4K", "FHD", "HD", "SD"};
        String[] labels = new String[ids.length];
        String cur = Channels.prefs(a).quality();
        int checked = 0;
        for (int i = 0; i < ids.length; i++) {
            labels[i] = "auto".equals(ids[i]) ? "Automática (melhor disponível)" : ids[i] + " · " + Channels.qualityLabel(ids[i]) + " · " + Channels.bandwidth(ids[i]);
            if (ids[i].equals(cur)) checked = i;
        }
        dialog("Qualidade dos canais").setSingleChoiceItems(labels, checked, (d, w) -> {
            Channels.prefs(a).setQuality(ids[w]);
            updateTiles();
            d.dismiss();
        }).setNegativeButton("Cancelar", null).show();
    }

    private void chooseAudio() {
        String[] labels = {"Preferir dublado (português)", "Preferir áudio original", "Legendas em português: ligadas", "Legendas: desligadas"};
        boolean pt = "pt".equals(PlayerPrefs.audio(a)), subs = PlayerPrefs.subtitles(a);
        labels[pt ? 0 : 1] = "✓ " + labels[pt ? 0 : 1];
        labels[subs ? 2 : 3] = "✓ " + labels[subs ? 2 : 3];
        dialog("Áudio e legendas").setItems(labels, (d, w) -> {
            if (w == 0) PlayerPrefs.setAudio(a, "pt");
            else if (w == 1) PlayerPrefs.setAudio(a, "orig");
            else PlayerPrefs.setSubtitles(a, w == 2);
            updateTiles();
            Toast.makeText(a, "Vale a partir do próximo título.", Toast.LENGTH_SHORT).show();
        }).setNegativeButton("Fechar", null).show();
    }

    private void showHistory() {
        List<Store.Progress> h = Store.history(a);
        if (h.isEmpty()) { Toast.makeText(a, "Você ainda não assistiu nada neste aparelho.", Toast.LENGTH_SHORT).show(); return; }
        int n = Math.min(h.size(), 25);
        String[] lines = new String[n];
        SimpleDateFormat f = new SimpleDateFormat("dd/MM", Locale.ROOT);
        for (int i = 0; i < n; i++) {
            Store.Progress p = h.get(i);
            String what = p.title + (p.subtitle != null ? " · " + p.subtitle : "");
            lines[i] = f.format(new Date(p.at)) + "   " + what + (p.finished() ? "   ✓" : "   " + Math.round(p.fraction() * 100) + "%");
        }
        dialog("Histórico neste aparelho (" + h.size() + ")").setItems(lines, null)
                .setPositiveButton("Fechar", null)
                .setNeutralButton("Limpar histórico", (d, w) -> { Store.clearHistory(a); updateTiles(); })
                .show();
    }

    private void showSupport() {
        LinearLayout box = Ui.column(a);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = Ui.dp(a, 22);
        box.setPadding(p, Ui.dp(a, 8), p, 0);
        ImageView code = new ImageView(a);
        code.setBackground(Ui.round(Color.WHITE, Ui.dp(a, 12)));
        int qp = Ui.dp(a, 10);
        code.setPadding(qp, qp, qp, qp);
        code.setImageBitmap(qrBitmap(WHATSAPP, Ui.dp(a, 170)));
        box.addView(code, Ui.lp(Ui.dp(a, 190), Ui.dp(a, 190)));
        TextView t = Ui.text(a, "Aponte a câmera do celular para falar com o atendimento Astral Prime no WhatsApp.", 13, Ui.TEXT, Ui.MEDIUM);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        Ui.margins(t, 0, Ui.dp(a, 14), 0, 0);
        TextView n = Ui.text(a, "WhatsApp " + WHATSAPP_LABEL, 15, Ui.GOLD, Ui.BOLD);
        box.addView(n);
        Ui.margins(n, 0, Ui.dp(a, 8), 0, 0);
        dialog("Suporte").setView(box).setPositiveButton("Fechar", null).show();
    }

    // ---------------------------------------------------------------- planos

    @Override public View view() { return root; }

    @Override
    public void onShow() {
        visible = true;
        updateTiles();
        refresh(false);
        loadOptions();
        ui.removeCallbacks(poll);
        ui.postDelayed(poll, 20000);
    }

    private void loadOptions() {
        new Thread(() -> {
            try {
                JSONArray arr = Api.renewalOptions().optJSONArray("plans");
                if (arr == null || arr.length() == 0) return;
                List<Plan> out = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Plan base = byId(o.optString("id"));
                    out.add(new Plan(o.optString("id"), o.optString("name", base != null ? base.name : o.optString("id")),
                            o.optInt("amount", base != null ? base.cents : 0), base != null ? base.days : 30));
                }
                if (!out.isEmpty()) a.runOnUiThread(() -> setPlans(out));
            } catch (Exception ignore) { /* mantém os valores públicos do Assine */ }
        }).start();
    }

    private static Plan byId(String id) { for (Plan p : DEFAULT_PLANS) if (p.id.equals(id)) return p; return null; }

    private void setPlans(List<Plan> list) {
        plans = new ArrayList<>(list);
        planList.removeAllViews();
        Plan keep = selected;
        selected = null;
        for (Plan p : plans) {
            LinearLayout row = Ui.row(a);
            float r = Ui.dp(a, 10);
            row.setBackground(Ui.states(Ui.round(Ui.GOLD, r, 0xFFFFE6A6, Ui.dp(a, 2)), Ui.round(0xFF3B3260, r, Ui.GOLD, Ui.dp(a, 1)), Ui.round(Ui.SURFACE2, r, Ui.STROKE, Ui.dp(a, 1))));
            row.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), 0);
            row.setFocusable(true);
            row.setClickable(true);
            TextView name = Ui.text(a, p.name, 14, Ui.TEXT, Ui.BOLD);
            name.setTextColor(Ui.textStates(Ui.INK, Ui.TEXT, Ui.TEXT));
            name.setDuplicateParentStateEnabled(true);
            row.addView(name);
            String per = p.days > 30 ? " · R$ " + money(Math.round(p.cents / (p.days / 30f))) + "/mês" : "";
            TextView desc = Ui.text(a, "  " + period(p.days) + per, 11, Ui.MUTED, Ui.MEDIUM);
            desc.setTextColor(Ui.textStates(0xFF5A4512, Ui.MUTED, Ui.MUTED));
            desc.setDuplicateParentStateEnabled(true);
            desc.setSingleLine(true);
            row.addView(desc, Ui.lp(0, Ui.WRAP, 1f));
            TextView price = Ui.text(a, "R$ " + money(p.cents), 15, Ui.TEXT, Ui.BOLD);
            price.setTextColor(Ui.textStates(Ui.INK, Ui.TEXT, Ui.TEXT));
            price.setDuplicateParentStateEnabled(true);
            row.addView(price);
            LinearLayout.LayoutParams lp = Ui.lp(Ui.MATCH, Ui.dp(a, 40));
            lp.bottomMargin = Ui.dp(a, 6);
            row.setContentDescription(p.name + ", " + period(p.days) + ", R$ " + money(p.cents));
            row.setOnFocusChangeListener((v, has) -> { if (has) select(p); });
            row.setOnClickListener(v -> { select(p); createRenewalQr(p); });
            row.setTag(p);
            planList.addView(row, lp);
        }
        Plan initial = keep != null ? find(keep.id) : null;
        if (initial == null) initial = find("trimestral");
        if (initial == null && !plans.isEmpty()) initial = plans.get(0);
        if (initial != null) select(initial);
    }

    private Plan find(String id) { for (Plan p : plans) if (p.id.equals(id)) return p; return null; }

    private void select(Plan p) {
        if (p == selected) return;
        selected = p;
        for (int i = 0; i < planList.getChildCount(); i++) planList.getChildAt(i).setActivated(planList.getChildAt(i).getTag() == p);
        payTitle.setText((p.name + " · R$ " + money(p.cents)).toUpperCase(Locale.ROOT));
        qrGeneration++;
        qr.setImageDrawable(null);
        qr.setVisibility(View.GONE);
        payHint.setText("Pressione OK no plano para gerar o QR Code.");
        qr.setContentDescription("QR Code para pagar o plano " + p.name);
    }

    /** "Renovar agora": escolhe o plano atual do cliente (ou o trimestral) e leva o foco ao QR. */
    private void renewNow() {
        Plan cur = currentPlan != null ? find(currentPlan.id) : null;
        if (cur == null) cur = find("trimestral");
        if (cur != null) { select(cur); createRenewalQr(cur); }
        focusPlans();
        Toast.makeText(a, "Escaneie o QR Code com o celular para pagar.", Toast.LENGTH_SHORT).show();
    }

    private void focusPlans() {
        for (int i = 0; i < planList.getChildCount(); i++) if (planList.getChildAt(i).isActivated()) { planList.getChildAt(i).requestFocus(); return; }
        if (planList.getChildCount() > 0) planList.getChildAt(0).requestFocus();
    }

    private void createRenewalQr(Plan plan) {
        int request=++qrGeneration;
        qr.setImageDrawable(null);
        qr.setVisibility(View.GONE);
        payHint.setText("Preparando QR Code…");
        new Thread(() -> {
            try {
                Bitmap code=qrBitmap(Api.renewalQr(plan.id),420);
                a.runOnUiThread(() -> {
                    if (!visible || request!=qrGeneration) return;
                    qr.setImageBitmap(code);
                    qr.setVisibility(code==null?View.GONE:View.VISIBLE);
                    payHint.setText(code==null ? "Não foi possível gerar o QR." : "Escaneie para abrir o checkout com este plano e este acesso. Válido por 5 minutos.");
                });
            } catch (Api.ApiException error) {
                a.runOnUiThread(() -> { if (visible && request==qrGeneration) payHint.setText(error.getMessage()); });
            }
        },"astral-tv-renew").start();
    }

    /** Gera o QR localmente (nenhum serviço externo recebe a URL). */
    static Bitmap qrBitmap(String text, int size) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 4);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints);
            int w = m.getWidth(), h = m.getHeight();
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = m.get(x, y) ? 0xFF0A0918 : 0xFFFFFFFF;
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
            b.setPixels(px, 0, w, 0, 0, w, h);
            return b;
        } catch (Exception e) { return null; }
    }

    // ---------------------------------------------------------------- dados da conta

    private Plan currentPlan;

    private void refresh(boolean background) {
        new Thread(() -> {
            try {
                JSONObject me = Api.me(background);
                a.runOnUiThread(() -> bind(me));
            } catch (Api.ApiException e) {
                if (!background) a.runOnUiThread(() -> { validLabel.setText("—"); periodLabel.setText(e.getMessage()); });
            }
        }).start();
    }

    private void bindProfile(JSONObject me) {
        String user = me == null ? null : me.optString("usuario", null);
        if (user == null || user.isEmpty()) user = Api.user() == null ? "" : Api.user();
        String nome = me == null ? "" : me.optString("nome", "");
        String shown = !nome.isEmpty() ? nome : user;
        avatar.setText(Logos.initials(shown.isEmpty() ? "?" : shown));
        hello.setText(shown.isEmpty() ? "MINHA CONTA" : ("Olá, " + firstName(shown)).toUpperCase(Locale.ROOT));
        StringBuilder line = new StringBuilder();
        if (!user.isEmpty()) line.append("Usuário ").append(user);
        if (me != null) {
            boolean trial = "teste".equals(me.optString("tipo"));
            line.append(line.length() > 0 ? " · " : "").append(trial ? "Teste grátis" : "Assinante Astral Prime");
        }
        userLine.setText(line.toString());
    }

    private static String firstName(String s) {
        String t = s.trim();
        int sp = t.indexOf(' ');
        return sp > 0 ? t.substring(0, sp) : t;
    }

    private void bind(JSONObject me) {
        bindProfile(me);
        Api.updateTrial(me);
        String plano = me.optString("plano", "");
        String periodo = me.optString("periodo", "");
        int telas = me.optInt("telas", 0);
        boolean trial = "teste".equals(me.optString("tipo"));
        boolean expired = "expirado".equals(me.optString("status"));
        String iso = me.optString(trial ? "expira_em" : "validade_em", "");
        if (iso.isEmpty() || "null".equals(iso)) iso = me.optString(trial ? "validade_em" : "expira_em", "");
        long until = parseIso(iso);
        if (validUntil > 0 && until > validUntil + 3600000L) {
            Toast.makeText(a, "Pagamento confirmado! Acesso renovado.", Toast.LENGTH_LONG).show();
            Catalog.clear();
        }
        if (until > 0) validUntil = until;
        Plan match = null;
        for (Plan p : DEFAULT_PLANS) if (Ui.norm(plano + " " + periodo).contains(p.id)) match = p;
        currentPlan = match;
        planLabel.setText((trial ? "Teste grátis" : plano.isEmpty() ? "Plano" : plano.toLowerCase(Locale.ROOT).startsWith("plano") ? plano : "Plano " + plano).toUpperCase(Locale.ROOT));
        long now = System.currentTimeMillis();
        long left = until > 0 ? until - now : -1;
        long day = 24 * 3600000L;
        boolean soon = !expired && left > 0 && left <= 7 * day;
        String badge = expired || (until > 0 && left <= 0) ? "VENCIDO" : trial ? "TESTE" : soon ? "VENCE EM BREVE" : "ATIVO";
        int fg = "VENCIDO".equals(badge) ? 0xFFFF8FA3 : soon ? 0xFF2A1A00 : "TESTE".equals(badge) ? 0xFFB9A2FF : 0xFF7BE3A2;
        int bg = "VENCIDO".equals(badge) ? 0xFF3E1726 : soon ? 0xFFFFB443 : "TESTE".equals(badge) ? 0xFF2C2266 : 0xFF173A2A;
        statusBadge.setText(badge);
        statusBadge.setTextColor(fg);
        statusBadge.setBackground(Ui.round(bg, Ui.dp(a, 6)));

        float total = trial ? 2 * 3600000L : (match != null ? match.days : 30) * day;
        float frac = until > 0 ? Math.max(0f, Math.min(1f, left / total)) : 0f;
        int ringColor = left <= 0 ? 0xFFFF5C7A : soon ? 0xFFFFB443 : Ui.GOLD;
        if (until <= 0) ring.set(0f, "—", "sem validade", Ui.MUTED);
        else if (left <= 0) ring.set(0f, "0", "dias restantes", ringColor);
        else if (left < day) {
            long h = left / 3600000L, m = (left % 3600000L) / 60000L;
            ring.set(frac, h > 0 ? h + "h" : m + "min", h > 0 ? (h == 1 ? "hora restante" : "horas restantes") : "restantes", ringColor);
        } else {
            long d = left / day;
            ring.set(frac, String.valueOf(d), d == 1 ? "dia restante" : "dias restantes", ringColor);
        }
        validLabel.setText(until > 0 ? (left > 0 ? "Válido até " : "Venceu em ")
                + new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(new Date(until)) : "Validade não informada");
        StringBuilder per = new StringBuilder();
        if (match != null) per.append(period(match.days));
        if (telas > 0) per.append(per.length() > 0 ? " · " : "").append(telas).append(telas == 1 ? " tela" : " telas simultâneas");
        if (until > 0 && left > 0) per.append(per.length() > 0 ? " · " : "").append("às ").append(new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(until)));
        periodLabel.setText(per.toString());
        screensLine.setText(telas > 0 ? "Conectado agora · seu plano permite " + telas + (telas == 1 ? " tela" : " telas ao mesmo tempo") : "Conectado agora");
        renewBtn.setText(trial ? "Assinar agora" : "Renovar agora");

    }

    static long parseIso(String iso) {
        if (iso == null || iso.length() < 19) return -1;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = f.parse(iso.substring(0, 19));
            return d == null ? -1 : d.getTime();
        } catch (Exception e) { return -1; }
    }

    static String money(int cents) {
        return String.format(Locale.ROOT, "%d,%02d", cents / 100, cents % 100);
    }

    static String period(int days) {
        if (days == 15) return "15 dias";
        if (days == 30) return "1 mês";
        if (days == 365) return "12 meses";
        return (days / 30) + " meses";
    }

    // ---------- Conteúdo adulto ----------

    private void toggleAdult() {
        if (Store.adultUnlocked()) { Store.setAdultUnlocked(false); updateTiles(); Catalog.clear(); a.resetSections(); return; }
        EditText pin = new EditText(a);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setHint("PIN");
        dialog("Controle parental")
                .setMessage("O conteúdo adulto fica oculto. Digite o PIN para mostrar até fechar o aplicativo.")
                .setView(pin)
                .setPositiveButton("Desbloquear", (d, w) -> {
                    if ("0000".equals(pin.getText().toString())) { Store.setAdultUnlocked(true); updateTiles(); a.resetSections(); }
                    else Toast.makeText(a, "PIN incorreto.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    @Override
    public void focusDefault() { renewBtn.requestFocus(); }

    @Override public boolean onBack() { return false; }
    @Override public void onResume() { if (visible) { updateTiles(); refresh(true); } }

    public void onHide() { visible = false; ui.removeCallbacks(poll); }

    @Override public void onDestroy() { visible = false; ui.removeCallbacksAndMessages(null); }

    /** Anel com os dias restantes (progresso do período contratado). */
    static final class Ring extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG), big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float frac;
        private String value = "…", label = "";

        Ring(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            track.setStyle(Paint.Style.STROKE); track.setStrokeWidth(10 * d); track.setColor(0xFF2E2A52);
            arc.setStyle(Paint.Style.STROKE); arc.setStrokeWidth(10 * d); arc.setStrokeCap(Paint.Cap.ROUND); arc.setColor(Ui.GOLD);
            big.setColor(Ui.TEXT); big.setTypeface(Ui.DISPLAY); big.setTextAlign(Paint.Align.CENTER); big.setTextSize(36 * d);
            small.setColor(Ui.MUTED); small.setTypeface(Ui.MEDIUM); small.setTextAlign(Paint.Align.CENTER); small.setTextSize(10.5f * d);
        }

        void set(float f, String v, String l, int color) {
            frac = f; value = v; label = l;
            arc.setColor(color);
            setContentDescription(v + " " + l);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight()), sw = arc.getStrokeWidth();
            box.set(sw / 2 + (getWidth() - s) / 2, sw / 2 + (getHeight() - s) / 2, (getWidth() + s) / 2 - sw / 2, (getHeight() + s) / 2 - sw / 2);
            c.drawArc(box, 0, 360, false, track);
            if (frac > 0) c.drawArc(box, -90, Math.max(4f, 360 * frac), false, arc);
            float cy = getHeight() / 2f;
            c.drawText(value, getWidth() / 2f, cy + big.getTextSize() * 0.22f, big);
            c.drawText(label, getWidth() / 2f, cy + big.getTextSize() * 0.22f + small.getTextSize() * 1.6f, small);
        }
    }
}
