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
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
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
 * Minha conta: perfil, validade, renovação por QR com vínculo temporário, preferências e suporte por
 * WhatsApp. A TV consulta a validade periodicamente e atualiza sozinha após o pagamento.
 */
public class AccountScreen implements Screen {

    private int qrGeneration;
    /** Atendimento (Vendas 1) — o mesmo número público do site. */
    static final String WHATSAPP = "https://wa.me/5511987470505";
    static final String WHATSAPP_LABEL = "(11) 98747-0505";

    static final class Plan {
        final String id, name; final int cents, days, screens;
        Plan(String id, String name, int cents, int days, int screens) { this.id = id; this.name = name; this.cents = cents; this.days = days; this.screens = screens; }
    }

    /** Valores públicos do Assine (fallback quando a origem não lista as opções). */
    static final Plan[] DEFAULT_PLANS = {
            new Plan("quinzenal", "Quinzenal", 1090, 15, 1),
            new Plan("mensal", "Mensal", 1990, 30, 2),
            new Plan("trimestral", "Trimestral", 5890, 90, 2),
            new Plan("semestral", "Semestral", 10990, 180, 3),
            new Plan("anual", "Anual", 21990, 365, 3),
    };

    private final HomeActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private static final int OVERVIEW = 0, PLANS = 1, DEVICES = 2, PREFERENCES = 3;
    private final LinearLayout root, menu;
    private final FrameLayout content;
    private final View[] tabs = new View[4];
    private final View[] pages = new View[4];
    private final View[] entries = new View[4];
    private final TextView avatar, hello, userLine, accessUser, planLabel, statusBadge, validLabel, periodLabel, paymentHeading, screensLine;
    private final TextView qrPrice, qrHint, qrRetry;
    private final ImageView qrCode;
    private final TextView renewalExit;
    private boolean plansOnly;
    private final Ring ring;
    private final LinearLayout planList, tiles;
    private final TextView renewBtn, changeBtn;
    private TextView tileParental, tileAdult, tileQuality, tileAudio, tileHistory, tileAutoplay;
    private List<Plan> plans = new ArrayList<>();
    private Plan selected;
    private long validUntil = -1;
    private boolean visible;
    private boolean loadingChannelOrganizer;
    private int page = -1;
    private Runnable pendingQr, qrExpiry;
    private final java.util.Map<String, RenewalQr> cachedQr = new java.util.HashMap<>();
    private final java.util.concurrent.ThreadPoolExecutor renewalWorker = new java.util.concurrent.ThreadPoolExecutor(
            1, 1, 15, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingQueue<>(1),
            new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());

    private static final class RenewalQr {
        final Bitmap image;
        final long expires;
        RenewalQr(Bitmap image, long expires) { this.image = image; this.expires = expires; }
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            refresh(true);
            ui.postDelayed(this, 20000);
        }
    };

    public AccountScreen(HomeActivity a) {
        this.a = a;
        renewalWorker.allowCoreThreadTimeOut(true);
        root = Ui.row(a);
        root.setGravity(Gravity.TOP);
        root.setPadding(Ui.dp(a, 34), Ui.dp(a, 72), Ui.dp(a, 30), Ui.dp(a, 16));
        root.setBackground(Ui.fade(GradientDrawable.Orientation.TL_BR, 0xFF111025, 0xFF1D1640, Ui.BG));

        menu = Ui.column(a);
        root.addView(menu, Ui.lp(Ui.dp(a, 190), Ui.MATCH));
        LinearLayout profile = Ui.row(a);
        menu.addView(profile);
        avatar = Ui.text(a, "?", 18, Ui.INK, Ui.DISPLAY);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(Ui.round(Ui.GOLD, Ui.dp(a, 12)));
        profile.addView(avatar, Ui.lp(Ui.dp(a, 43), Ui.dp(a, 43)));
        LinearLayout identity = Ui.column(a);
        profile.addView(identity, Ui.lp(0, Ui.WRAP, 1f));
        Ui.margins(identity, Ui.dp(a, 10), 0, 0, 0);
        hello = Ui.display(a, "Minha conta", 20);
        hello.setSingleLine(true);
        hello.setEllipsize(TextUtils.TruncateAt.END);
        identity.addView(hello);
        userLine = Ui.text(a, "", 11, Ui.MUTED, Ui.MEDIUM);
        identity.addView(userLine);
        Ui.margins(profile, 0, 0, 0, Ui.dp(a, 16));

        String[] labels = {"Visão geral", "Planos", "Aparelhos", "Preferências"};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_account, R.drawable.ic_live, R.drawable.ic_series};
        for (int i = 0; i < labels.length; i++) addTab(i, labels[i], icons[i]);
        menu.addView(new View(a), Ui.lp(1, 0, 1f));
        button(menu, "Sair da conta", false, a::confirmLogout);

        content = new FrameLayout(a);
        root.addView(content, Ui.lp(0, Ui.MATCH, 1f));
        Ui.margins(content, Ui.dp(a, 20), 0, 0, 0);

        LinearLayout overview = Ui.column(a);
        register(OVERVIEW, overview);
        LinearLayout hero = Ui.row(a);
        hero.setBackground(Ui.round(0xFF211941, Ui.dp(a, 16), Ui.GOLD, Ui.dp(a, 1)));
        hero.setPadding(Ui.dp(a, 18), Ui.dp(a, 15), Ui.dp(a, 18), Ui.dp(a, 15));
        overview.addView(hero, Ui.lp(Ui.MATCH, Ui.WRAP));
        ring = new Ring(a);
        hero.addView(ring, Ui.lp(Ui.dp(a, 93), Ui.dp(a, 93)));
        LinearLayout planInfo = Ui.column(a);
        hero.addView(planInfo, Ui.lp(0, Ui.WRAP, 1f));
        Ui.margins(planInfo, Ui.dp(a, 18), 0, 0, 0);
        LinearLayout planHeader = Ui.row(a);
        planInfo.addView(planHeader);
        planLabel = Ui.kicker(a, "Plano");
        planHeader.addView(planLabel);
        statusBadge = Ui.badge(a, "", false);
        planHeader.addView(statusBadge);
        Ui.margins(statusBadge, Ui.dp(a, 8), 0, 0, 0);
        validLabel = Ui.display(a, "Carregando…", 23);
        planInfo.addView(validLabel);
        periodLabel = Ui.text(a, "", 12, Ui.MUTED, Ui.MEDIUM);
        planInfo.addView(periodLabel);
        LinearLayout actions = Ui.row(a);
        planInfo.addView(actions);
        Ui.margins(actions, 0, Ui.dp(a, 8), 0, 0);
        renewBtn = button(actions, "Ver planos", true, this::renewNow);
        entries[OVERVIEW] = renewBtn;
        leftToMenu(renewBtn, OVERVIEW);
        changeBtn = button(actions, "Trocar plano", false, this::focusPlans);
        changeBtn.setVisibility(View.GONE);
        Ui.margins(changeBtn, Ui.dp(a, 8), 0, 0, 0);

        LinearLayout cards = Ui.row(a);
        cards.setGravity(Gravity.TOP);
        overview.addView(cards, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(cards, 0, Ui.dp(a, 12), 0, 0);
        LinearLayout access = card();
        cards.addView(access, Ui.lp(0, Ui.MATCH, 1f));
        access.addView(Ui.kicker(a, "Dados de acesso"));
        accessUser = Ui.display(a, "—", 19);
        access.addView(accessUser, Ui.lp(Ui.MATCH, Ui.dp(a, 31)));
        accessUser.setSingleLine(true);
        access.addView(Ui.text(a, "Acesso deste perfil", 12, Ui.MUTED, Ui.MEDIUM), Ui.lp(Ui.MATCH, Ui.dp(a, 24)));
        leftToMenu(button(access, "Senha •••••••• · Mostrar", false, this::showAccess), OVERVIEW);
        LinearLayout currentDevice = card();
        cards.addView(currentDevice, Ui.lp(0, Ui.MATCH, 1f));
        Ui.margins(currentDevice, Ui.dp(a, 10), 0, 0, 0);
        currentDevice.addView(Ui.kicker(a, "Este aparelho"));
        TextView model = Ui.text(a, deviceName(), 16, Ui.TEXT, Ui.BOLD);
        model.setSingleLine(true);
        model.setEllipsize(TextUtils.TruncateAt.END);
        currentDevice.addView(model, Ui.lp(Ui.MATCH, Ui.dp(a, 31)));
        currentDevice.addView(Ui.text(a, "Online · conectado agora", 12, 0xFF7BE3A2, Ui.BOLD), Ui.lp(Ui.MATCH, Ui.dp(a, 24)));
        button(currentDevice, "Ver aparelhos", false, () -> { showPage(DEVICES); tabs[DEVICES].requestFocus(); });

        LinearLayout plansPage = Ui.row(a);
        plansPage.setGravity(Gravity.TOP);
        register(PLANS, plansPage);
        LinearLayout options = Ui.column(a);
        plansPage.addView(options, Ui.lp(0, Ui.WRAP, 1.15f));
        paymentHeading = Ui.display(a, "Escolha seu plano", 24);
        options.addView(paymentHeading);
        planList = Ui.column(a);
        options.addView(planList, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(planList, 0, Ui.dp(a, 8), 0, 0);
        LinearLayout qr = card();
        qr.setGravity(Gravity.CENTER_HORIZONTAL);
        plansPage.addView(qr, Ui.lp(0, Ui.WRAP, 1f));
        Ui.margins(qr, Ui.dp(a, 12), 0, 0, 0);
        qr.addView(Ui.kicker(a, "Checkout no celular"));
        qrPrice = Ui.display(a, "", 23);
        qrPrice.setGravity(Gravity.CENTER);
        qr.addView(qrPrice);
        qrCode = qrImage(qr, "QR Code do plano", 146);
        qrHint = Ui.text(a, "", 12, Ui.MUTED, Ui.MEDIUM);
        qrHint.setGravity(Gravity.CENTER);
        qr.addView(qrHint);
        Ui.margins(qrHint, 0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
        qrRetry = button(qr, "Gerar novo QR", false, () -> scheduleQr(true));
        renewalExit = button(qr, "Entrar com outro acesso", false, a::confirmLogout);
        renewalExit.setVisibility(View.GONE);
        Ui.margins(renewalExit, 0, Ui.dp(a, 7), 0, 0);
        qrRetry.setNextFocusLeftId(tabs[PLANS].getId());

        LinearLayout devices = Ui.column(a);
        register(DEVICES, devices);
        devices.addView(Ui.display(a, "Aparelhos", 26));
        LinearLayout deviceCard = card();
        devices.addView(deviceCard, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(deviceCard, 0, Ui.dp(a, 10), 0, 0);
        deviceCard.addView(Ui.kicker(a, "Este aparelho · online"));
        deviceCard.addView(Ui.text(a, deviceName(), 17, Ui.TEXT, Ui.BOLD));
        screensLine = Ui.text(a, "Conectado agora", 12, Ui.MUTED, Ui.MEDIUM);
        deviceCard.addView(screensLine);
        entries[DEVICES] = button(devices, "Ver dados de acesso", false, () -> {
            showPage(OVERVIEW);
            tabs[OVERVIEW].requestFocus();
        });
        Ui.margins(entries[DEVICES], 0, Ui.dp(a, 12), 0, 0);
        leftToMenu(entries[DEVICES], DEVICES);

        LinearLayout prefs = Ui.column(a);
        register(PREFERENCES, prefs);
        LinearLayout prefsHeader = Ui.row(a);
        prefsHeader.addView(Ui.display(a, "Preferências", 26), Ui.lp(0, Ui.WRAP, 1f));
        TextView organize = button(prefsHeader, "Organizar canais", false, this::organizeChannels);
        organize.setLayoutParams(Ui.lp(Ui.WRAP, Ui.dp(a, 35)));
        leftToMenu(organize, PREFERENCES);
        prefs.addView(prefsHeader, Ui.lp(Ui.MATCH, Ui.WRAP));
        tiles = Ui.column(a);
        prefs.addView(tiles, Ui.lp(Ui.MATCH, Ui.WRAP));
        tiles.setClipChildren(false);
        tiles.setClipToPadding(false);
        Ui.margins(tiles, 0, Ui.dp(a, 10), 0, 0);
        buildTiles();
        entries[PREFERENCES] = organize;

        setPlans(java.util.Arrays.asList(DEFAULT_PLANS));
        bindProfile(null);
        showPage(OVERVIEW);
    }

    private void addTab(int i, String label, int icon) {
        LinearLayout row = Ui.row(a);
        float radius = Ui.dp(a, 9);
        row.setBackground(Ui.states(Ui.round(Ui.GOLD, radius, 0xFFFFECC0, Ui.dp(a, 2)),
                Ui.round(0xFF302443, radius, Ui.GOLD, Ui.dp(a, 1)), Ui.round(0xFF151226, radius)));
        row.setFocusable(true);
        row.setClickable(true);
        row.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 6), 0);
        ImageView mark = new ImageView(a);
        mark.setImageResource(icon);
        mark.setImageTintList(Ui.textStates(Ui.INK, Ui.GOLD, Ui.MUTED));
        mark.setDuplicateParentStateEnabled(true);
        row.addView(mark, Ui.lp(Ui.dp(a, 16), Ui.dp(a, 16)));
        TextView text = Ui.text(a, label, 14, Ui.TEXT, Ui.BOLD);
        text.setTextColor(Ui.textStates(Ui.INK, Ui.GOLD, Ui.TEXT));
        text.setDuplicateParentStateEnabled(true);
        row.addView(text);
        Ui.margins(text, Ui.dp(a, 8), 0, 0, 0);
        menu.addView(row, Ui.lp(Ui.MATCH, Ui.dp(a, 41)));
        Ui.margins(row, 0, 0, 0, Ui.dp(a, 5));
        row.setId(View.generateViewId());
        tabs[i] = row;
        row.setOnFocusChangeListener((v, focused) -> { if (focused) showPage(i); });
        row.setOnClickListener(v -> { showPage(i); focusContent(); });
        row.setOnKeyListener((v, key, event) -> {
            if (event.getAction() != android.view.KeyEvent.ACTION_DOWN || key != android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            showPage(i);
            focusContent();
            return true;
        });
    }

    private void leftToMenu(View view, int section) {
        view.setNextFocusLeftId(tabs[section].getId());
    }

    private void register(int i, LinearLayout body) {
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.addView(body, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        pages[i] = scroll;
    }

    private TextView button(LinearLayout parent, String label, boolean primary, Runnable action) {
        TextView b = Ui.button(a, label, primary);
        b.setOnClickListener(v -> action.run());
        parent.addView(b, Ui.lp(Ui.WRAP, Ui.dp(a, 36)));
        return b;
    }

    private LinearLayout card() {
        LinearLayout box = Ui.column(a);
        int padding = Ui.dp(a, 12);
        box.setPadding(padding, padding, padding, padding);
        box.setBackground(Ui.round(0xFF18142F, Ui.dp(a, 14), Ui.STROKE, Ui.dp(a, 1)));
        return box;
    }

    private ImageView qrImage(LinearLayout card, String label, int size) {
        ImageView image = new ImageView(a);
        image.setContentDescription(label);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        card.addView(image, Ui.lp(Ui.dp(a, size), Ui.dp(a, size)));
        Ui.margins(image, 0, Ui.dp(a, 8), 0, 0);
        return image;
    }

    private void showPage(int i) {
        if (content == null || page == i || (plansOnly && i != PLANS)) return;
        invalidateQr();
        page = i;
        content.removeAllViews();
        content.addView(pages[i], new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        for (int v = 0; v < tabs.length; v++) tabs[v].setActivated(v == i);
        if (i == PLANS) scheduleQr(false);
        if (i == PREFERENCES) updateTiles();

    }

    private void focusContent() {
        if (page == PLANS) {
            for (int i = 0; i < planList.getChildCount(); i++) {
                View row = planList.getChildAt(i);
                if (row.isActivated()) { row.requestFocus(); return; }
            }
        } else if (entries[page] != null) entries[page].requestFocus();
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
        tileQuality = tile(r1, R.drawable.ic_live, "Qualidade de vídeo", "", v -> chooseQuality());
        tileAudio = tile(r1, R.drawable.ic_movie, "Áudio e legendas", "", v -> chooseAudio());
        tileParental = tile(r2, R.drawable.ic_kids, "Alterar PIN parental", "", v -> configurePin());
        tileAdult = tile(r2, R.drawable.ic_account, "Ocultar canais adultos", "", v -> toggleAdult());
        tileHistory = tile(r3, R.drawable.ic_search, "Histórico", "", v -> showHistory());
        tileAutoplay = tile(r3, R.drawable.ic_series, "Próximo episódio automático", "", v -> {
            PlayerPrefs.setAutoplay(a, !PlayerPrefs.autoplay(a));
            updateTiles();
        });
        for (LinearLayout row : new LinearLayout[]{r1, r2, r3}) leftToMenu(row.getChildAt(0), PREFERENCES);
        updateTiles();
    }

    private TextView tile(LinearLayout row, int icon, String title, String sub, View.OnClickListener click) {
        LinearLayout t = Ui.column(a);
        float r = Ui.dp(a, 14);
        t.setBackground(Ui.states(Ui.round(0xFF2A2452, r, Ui.GOLD, Ui.dp(a, 2)), null, Ui.round(0xFF16133A, r, 0xFF2D2955, Ui.dp(a, 1))));
        t.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(click);

        ImageView ic = new ImageView(a);
        ic.setImageResource(icon);
        ic.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.PURPLE));
        TextView ti = Ui.text(a, title, 14, Ui.TEXT, Ui.BOLD);
        ti.setMaxLines(2);
        ti.setEllipsize(TextUtils.TruncateAt.END);
        TextView su = Ui.text(a, sub, 11, Ui.MUTED, Ui.MEDIUM);
        su.setMaxLines(2);
        su.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(ic, Ui.lp(Ui.dp(a, 18), Ui.dp(a, 18)));
        t.addView(ti);
        t.addView(su);
        Ui.margins(ti, 0, Ui.dp(a, 8), 0, Ui.dp(a, 3));
        t.setContentDescription(title);
        LinearLayout.LayoutParams lp = Ui.lp(0, Ui.dp(a, 87), 1f);
        if (row.getChildCount() == 0) lp.rightMargin = Ui.dp(a, 10);
        lp.topMargin = Ui.dp(a, 2);
        lp.bottomMargin = Ui.dp(a, 8);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.addView(t, lp);
        return su;
    }

    private void updateTiles() {
        tileParental.setText(ParentalPin.configured(a) ? "PIN personalizado" : "PIN inicial ativo");
        tileAdult.setText(Channels.prefs(a).showAdult() ? "Desligado" : "Ligado");
        tileAutoplay.setText(PlayerPrefs.autoplay(a) ? "Ligado" : "Desligado");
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
            a.runOnUiThread(() -> { if (visible && page == OVERVIEW && !a.isFinishing() && user.equals(Api.user())) showCredentials(user,password); });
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
        String[] labels = {"Preferir dublado (português)", "Preferir áudio original", "Legendas em português: ligadas", "Legendas: desligadas",
                "Som estéreo (TV e caixas comuns)", "Som 5.1 (home theater)"};
        boolean pt = "pt".equals(PlayerPrefs.audio(a)), subs = PlayerPrefs.subtitles(a), surround = PlayerPrefs.surround(a);
        labels[pt ? 0 : 1] = "✓ " + labels[pt ? 0 : 1];
        labels[subs ? 2 : 3] = "✓ " + labels[subs ? 2 : 3];
        labels[surround ? 5 : 4] = "✓ " + labels[surround ? 5 : 4];
        dialog("Áudio e legendas").setItems(labels, (d, w) -> {
            if (w == 0) PlayerPrefs.setAudio(a, "pt");
            else if (w == 1) PlayerPrefs.setAudio(a, "orig");
            else if (w <= 3) PlayerPrefs.setSubtitles(a, w == 2);
            else PlayerPrefs.setSurround(a, w == 5);
            updateTiles();
            Toast.makeText(a, "Vale a partir do próximo título.", Toast.LENGTH_SHORT).show();
        }).setNegativeButton("Fechar", null).show();
    }

    private void showHistory() {
        List<Store.Progress> h = Store.history(a);
        if (h.isEmpty()) { Toast.makeText(a, "Você ainda não assistiu nada.", Toast.LENGTH_SHORT).show(); return; }
        int n = Math.min(h.size(), 25);
        String[] lines = new String[n];
        SimpleDateFormat f = new SimpleDateFormat("dd/MM", Locale.ROOT);
        for (int i = 0; i < n; i++) {
            Store.Progress p = h.get(i);
            String what = p.title + (p.subtitle != null ? " · " + p.subtitle : "");
            lines[i] = f.format(new Date(p.at)) + "   " + what + (p.finished() ? "   ✓" : "   " + Math.round(p.fraction() * 100) + "%");
        }
        dialog("Histórico (" + h.size() + ")").setItems(lines, null)
                .setPositiveButton("Fechar", null)
                .setNeutralButton("Limpar em todos os aparelhos", (d, w) -> { Store.clearHistory(a); updateTiles(); })
                .show();
    }

    // ---------------------------------------------------------------- planos

    @Override public View view() { return root; }

    @Override
    public void onShow() {
        visible = true;
        if (page == PLANS) scheduleQr(false);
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
                    if (base != null) out.add(new Plan(base.id, base.name, o.optInt("amount", base.cents), base.days, o.optInt("screens", base.screens)));
                }
                if (!out.isEmpty()) a.runOnUiThread(() -> { if (visible) setPlans(out); });
            } catch (Exception ignore) { /* mantém os valores públicos do Assine */ }
        }).start();
    }

    private static Plan byId(String id) { for (Plan p : DEFAULT_PLANS) if (p.id.equals(id)) return p; return null; }

    private void setPlans(List<Plan> list) {
        String previousFocus = null;
        View focused = a.getCurrentFocus();
        if (focused != null && focused.getParent() == planList && focused.getTag() instanceof Plan)
            previousFocus = ((Plan) focused.getTag()).id;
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
            LinearLayout description = Ui.column(a);
            description.setDuplicateParentStateEnabled(true);
            TextView name = Ui.text(a, p.name, 14, Ui.TEXT, Ui.BOLD);
            name.setTextColor(Ui.textStates(Ui.INK, Ui.TEXT, Ui.TEXT));
            name.setDuplicateParentStateEnabled(true);
            description.addView(name);
            TextView desc = Ui.text(a, period(p.days) + " · " + screens(p.screens), 11, Ui.MUTED, Ui.MEDIUM);
            desc.setTextColor(Ui.textStates(0xFF5A4512, Ui.MUTED, Ui.MUTED));
            desc.setDuplicateParentStateEnabled(true);
            desc.setSingleLine(true);
            description.addView(desc);
            Ui.margins(desc, 0, Ui.dp(a, 3), 0, 0);
            row.addView(description, Ui.lp(0, Ui.WRAP, 1f));
            TextView price = Ui.text(a, "R$ " + money(p.cents), 15, Ui.TEXT, Ui.BOLD);
            price.setTextColor(Ui.textStates(Ui.INK, Ui.TEXT, Ui.TEXT));
            price.setDuplicateParentStateEnabled(true);
            row.addView(price);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(a, 44));
            LinearLayout.LayoutParams lp = Ui.lp(Ui.MATCH, Ui.WRAP);
            lp.bottomMargin = Ui.dp(a, 6);
            row.setContentDescription(p.name + ", " + period(p.days) + ", " + screens(p.screens) + ", R$ " + money(p.cents));
            row.setOnClickListener(v -> select(p));
            row.setOnFocusChangeListener((v, hasFocus) -> { if (hasFocus) select(p); });
            row.setTag(p);
            leftToMenu(row, PLANS);
            planList.addView(row, lp);
        }
        Plan initial = keep != null ? find(keep.id) : null;

        if (initial == null && !plans.isEmpty()) initial = plans.get(0);
        if (initial != null) select(initial);
        if (previousFocus != null) {
            for (int i = 0; i < planList.getChildCount(); i++) {
                View row = planList.getChildAt(i);
                if (previousFocus.equals(((Plan) row.getTag()).id)) { row.requestFocus(); break; }
            }
        }
    }

    private Plan find(String id) { for (Plan p : plans) if (p.id.equals(id)) return p; return null; }

    private void select(Plan p) {
        if (p == selected) return;
        selected = p;
        for (int i = 0; i < planList.getChildCount(); i++) planList.getChildAt(i).setActivated(planList.getChildAt(i).getTag() == p);
        scheduleQr(false);
    }

    private void renewNow() {
        Plan current = currentPlan == null ? null : find(currentPlan.id);
        if (current != null) select(current);
        focusPlans();
    }

    void focusPlans() {
        showPage(PLANS);
        focusContent();
    }

    private void invalidateQr() {
        qrGeneration++;
        if (pendingQr != null) ui.removeCallbacks(pendingQr);
        if (qrExpiry != null) ui.removeCallbacks(qrExpiry);
        renewalWorker.getQueue().clear();
    }

    private void scheduleQr(boolean force) {
        if (!visible || page != PLANS || selected == null) return;
        invalidateQr();
        Plan plan = selected;
        qrPrice.setText(plan.name + " · R$ " + money(plan.cents));
        qrCode.setImageDrawable(null);
        int request = qrGeneration;
        RenewalQr cached = cachedQr.get(plan.id);
        if (!force && cached != null && cached.expires > System.currentTimeMillis()) {
            displayQr(request, cached);
            return;
        }
        qrHint.setText("Preparando QR Code…");
        pendingQr = () -> renewalWorker.execute(() -> {
            long issued = System.currentTimeMillis();
            try {
                Bitmap bitmap = qrBitmap(Api.renewalQr(plan.id), 448);
                if (bitmap == null) throw new Api.ApiException(502, "Não foi possível gerar o QR Code.");
                RenewalQr result = new RenewalQr(bitmap, issued + 300000L);
                ui.post(() -> {
                    if (!visible || request != qrGeneration) return;
                    cachedQr.put(plan.id, result);
                    displayQr(request, result);
                });
            } catch (Api.ApiException e) {
                ui.post(() -> { if (visible && request == qrGeneration) qrHint.setText(e.getMessage()); });
            }
        });
        ui.postDelayed(pendingQr, 700);
    }

    private void displayQr(int request, RenewalQr code) {
        qrCode.setImageBitmap(code.image);
        qrHint.setText("Escaneie para abrir o checkout do plano no Assine.");
        qrExpiry = () -> {
            if (request != qrGeneration) return;
            qrCode.setImageDrawable(null);
            qrHint.setText("O código venceu. Selecione Gerar novo QR.");
        };
        ui.postDelayed(qrExpiry, Math.max(0, code.expires - System.currentTimeMillis()));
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
        accessUser.setText(user.isEmpty() ? "—" : user);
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
        if (expired && visible && !plansOnly) a.restrictToPlans();
        if (plansOnly && !expired && "ativo".equals(me.optString("status"))) {
            renewalExit.setText("Voltar ao início");
            renewalExit.setOnClickListener(v -> a.openAfterRenewal());
        }
        String iso = me.optString(trial ? "expira_em" : "validade_em", "");
        if (iso.isEmpty() || "null".equals(iso)) iso = me.optString(trial ? "validade_em" : "expira_em", "");
        long until = parseIso(iso);
        if (validUntil > 0 && until > validUntil + 3600000L) {
            cachedQr.clear();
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
        validLabel.setText(trial && left > 0 ? "Seu teste termina às "
                + new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(until))
                : until > 0 ? (left > 0 ? "Válido até " : "Venceu em ")
                + new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(new Date(until)) : "Validade não informada");
        StringBuilder per = new StringBuilder();
        if (match != null) per.append(period(match.days));
        if (telas > 0) per.append(per.length() > 0 ? " · " : "").append(telas).append(telas == 1 ? " tela" : " telas simultâneas");
        if (until > 0 && left > 0) per.append(per.length() > 0 ? " · " : "").append("às ").append(new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(until)));
        periodLabel.setText(per.toString());
        screensLine.setText(telas > 0 ? "Conectado agora · seu plano permite " + telas + (telas == 1 ? " tela" : " telas ao mesmo tempo") : "Conectado agora");
        renewBtn.setText(trial ? "Assinar agora" : "Renovar agora");
        changeBtn.setVisibility(trial ? View.GONE : View.VISIBLE);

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

    static String screens(int n) { return n + (n == 1 ? " tela" : " telas"); }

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

    private void configurePin() {
        ParentalPin.change(a, () -> {
            Store.setAdultUnlocked(false);
            updateTiles();
            a.resetSections();
        });
    }

    private void toggleAdult() {
        Channels.Prefs prefs = Channels.prefs(a);
        boolean show = !prefs.showAdult();
        prefs.setShowAdult(show);
        Store.setAdultUnlocked(false);
        updateTiles();
        a.resetSections();
    }

    private void organizeChannels() {
        Channels.Lineup lineup = Channels.current();
        if (lineup != null) {
            showChannelOrganizer(lineup);
            return;
        }
        if (loadingChannelOrganizer) return;
        loadingChannelOrganizer = true;
        new Thread(() -> {
            try {
                Channels.Lineup loaded = Channels.load(a);
                a.runOnUiThread(() -> {
                    loadingChannelOrganizer = false;
                    if (visible && page == PREFERENCES && !a.isFinishing()) showChannelOrganizer(loaded);
                });
            } catch (Api.ApiException error) {
                a.runOnUiThread(() -> {
                    loadingChannelOrganizer = false;
                    if (visible && page == PREFERENCES && !a.isFinishing()) {
                        a.handleApiError(error, null);
                        Toast.makeText(a, error.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }, "channel-organizer").start();
    }

    private void showChannelOrganizer(Channels.Lineup lineup) {
        ChannelDialogs.organize(a, lineup, () -> {
            updateTiles();
            a.resetSections();
        });
    }

    @Override
    public void focusDefault() {
        if (plansOnly) focusContent();
        else tabs[Math.max(0, page)].requestFocus();
    }

    void setPlansOnly() {
        if (plansOnly) return;
        plansOnly = true;
        menu.setVisibility(View.GONE);
        root.setPadding(Ui.dp(a, 34), Ui.dp(a, 26), Ui.dp(a, 30), Ui.dp(a, 16));
        Ui.margins(content, 0, 0, 0, 0);
        paymentHeading.setText("Escolha um plano para reativar");
        renewalExit.setVisibility(View.VISIBLE);
        showPage(PLANS);
        focusContent();
    }

    @Override public boolean onBack() {
        if (plansOnly) return false;
        View focus = a.getCurrentFocus();
        if (focus != null && HomeActivity.isInside(focus, content)) { focusDefault(); return true; }
        return false;
    }
    @Override public void onResume() { if (visible) { updateTiles(); refresh(true); } }

    public void onHide() {
        visible = false;
        ui.removeCallbacks(poll);
        invalidateQr();
        qrCode.setImageDrawable(null);
        cachedQr.clear();
    }

    @Override public void onDestroy() {
        onHide();
        renewalWorker.shutdownNow();
        ui.removeCallbacksAndMessages(null);
    }

    /** Anel com os dias restantes (progresso do período contratado). */
    static final class Ring extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG), big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float frac;
        private String value = "…", label = "";

        Ring(Context c) { this(c, false); }

        Ring(Context c, boolean compact) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            float stroke = (compact ? 2.5f : 10f) * d;
            track.setStyle(Paint.Style.STROKE); track.setStrokeWidth(stroke); track.setColor(0xFF2E2A52);
            arc.setStyle(Paint.Style.STROKE); arc.setStrokeWidth(stroke); arc.setStrokeCap(Paint.Cap.ROUND); arc.setColor(Ui.GOLD);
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
