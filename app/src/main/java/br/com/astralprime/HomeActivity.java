package br.com.astralprime;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Home de TV: menu lateral de ícones (abre com rótulos ao receber foco) e a seção ativa à direita.
 * Seções: Início, Canais (guia), Filmes, Séries, Buscar e Conta. Tudo navegável pelo D-pad.
 */
public class HomeActivity extends Activity {

    private static final String[] KEYS = {"home", "live", "movie", "series", "kids", "search", "account"};
    private static final String[] LABELS = {"Início", "Canais", "Filmes", "Séries", "Kids", "Buscar", "Minha conta"};
    private static final int[] ICONS = {R.drawable.ic_home, R.drawable.ic_live, R.drawable.ic_movie, R.drawable.ic_series, R.drawable.ic_kids, R.drawable.ic_search, R.drawable.ic_account};

    private final Screen[] screens = new Screen[KEYS.length];
    private final LinearLayout[] railItems = new LinearLayout[KEYS.length];
    private final TextView[] railLabels = new TextView[KEYS.length];
    private FrameLayout content;
    private LinearLayout rail;
    private int current = -1;
    private long lastBack;
    private boolean railOpen;
    private int railClosed, railOpenW;
    private boolean resumedOnce;
    private NumberZap zap;
    private int swallowUp = -1;
    private TextView trialClock;
    private boolean sentToPayment;
    private final android.os.Handler clock=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            long expires=Api.trialEndsAt;
            long remaining=expires-System.currentTimeMillis();
            boolean show=expires>0&&remaining>0;
            trialClock.setVisibility(show?View.VISIBLE:View.GONE);
            int inset=show?Ui.dp(HomeActivity.this,27):0;
            if(content.getPaddingTop()!=inset)content.setPadding(0,inset,0,0);
            if(show){
                long minutes=(remaining+59999)/60000;
                trialClock.setText("Teste · "+(minutes/60)+"h "+String.format(java.util.Locale.ROOT,"%02d",minutes%60)+"min");
                sentToPayment=false;
            }else if(expires>0&&!sentToPayment){
                sentToPayment=true;
                showKey("account");
            }
            clock.postDelayed(this,1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Api.init(this);
        railClosed = Ui.dp(this, 76);
        railOpenW = Ui.dp(this, 220);

        FrameLayout root = new FrameLayout(this);
        // Fundo com brilho roxo no canto, nas cores da Astral Prime.
        root.setBackground(Ui.fade(GradientDrawable.Orientation.TR_BL, 0xFF1D1450, 0xFF0F0C26, Ui.BG, Ui.BG));
        content = new FrameLayout(this);
        FrameLayout.LayoutParams cp = Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP);
        cp.leftMargin = railClosed;
        root.addView(content, cp);

        rail = Ui.column(this);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        rail.setPadding(Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18));
        rail.setBackgroundColor(0xFF0D0B20);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_brand);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setBackground(Ui.round(0xFF15122C, Ui.dp(this, 10)));
        int lp = Ui.dp(this, 4);
        logo.setPadding(lp, lp, lp, lp);
        LinearLayout.LayoutParams logoP = Ui.lp(Ui.dp(this, 46), Ui.dp(this, 46));
        logoP.bottomMargin = Ui.dp(this, 22);
        logoP.gravity = Gravity.START;
        rail.addView(logo, logoP);
        for (int i = 0; i < KEYS.length; i++) {
            final int idx = i;
            LinearLayout item = Ui.row(this);
            float r = Ui.dp(this, 10);
            item.setBackground(Ui.states(Ui.round(Ui.GOLD, r), Ui.round(0xFF2E2756, r, Ui.alpha(Ui.GOLD, 0.6f), Ui.dp(this, 1)), Ui.round(0x00000000, r)));
            item.setPadding(Ui.dp(this, 13), 0, Ui.dp(this, 12), 0);
            item.setFocusable(true);
            item.setClickable(true);
            item.setContentDescription(LABELS[i]);
            ImageView icon = new ImageView(this);
            icon.setImageResource(ICONS[i]);
            icon.setImageTintList(Ui.textStates(Ui.INK, Ui.GOLD, Ui.MUTED));
            icon.setDuplicateParentStateEnabled(true);
            item.addView(icon, Ui.lp(Ui.dp(this, 22), Ui.dp(this, 22)));
            TextView label = Ui.text(this, LABELS[i], 15, Ui.TEXT, Ui.BOLD);
            label.setTextColor(Ui.textStates(Ui.INK, Ui.GOLD, Ui.TEXT));
            label.setDuplicateParentStateEnabled(true);
            label.setSingleLine(true);
            label.setVisibility(View.GONE);
            LinearLayout.LayoutParams labP = Ui.lp(Ui.WRAP, Ui.WRAP);
            labP.leftMargin = Ui.dp(this, 14);
            item.addView(label, labP);
            LinearLayout.LayoutParams ip = Ui.lp(Ui.MATCH, Ui.dp(this, 46));
            ip.bottomMargin = Ui.dp(this, 10);
            rail.addView(item, ip);
            item.setOnClickListener(v -> { show(idx); screens[idx].focusDefault(); });
            item.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() != KeyEvent.ACTION_DOWN || code != KeyEvent.KEYCODE_DPAD_RIGHT || current < 0) return false;
                screens[current].focusDefault();
                return true;
            });
            railItems[i] = item;
            railLabels[i] = label;
        }
        root.addView(rail, Ui.flp(railClosed, Ui.MATCH, Gravity.START));
        zap = new NumberZap(this, this::playChannel);
        zap.setTranslationZ(40f);
        root.addView(zap, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        trialClock=Ui.text(this,"",12,Ui.GOLD,Ui.BOLD);
        trialClock.setPadding(Ui.dp(this,9),Ui.dp(this,4),Ui.dp(this,9),Ui.dp(this,4));
        trialClock.setBackground(Ui.round(0xEE241C3A,Ui.dp(this,12),0xFF706052,Ui.dp(this,1)));
        FrameLayout.LayoutParams clockPosition=Ui.flp(Ui.WRAP,Ui.WRAP,Gravity.TOP|Gravity.END);
        clockPosition.topMargin=Ui.dp(this,7);
        clockPosition.rightMargin=Ui.dp(this,16);
        root.addView(trialClock,clockPosition);
        trialClock.setVisibility(View.GONE);
        setContentView(root);
        // Lineup de canais em segundo plano: números do controle funcionam em qualquer tela.
        new Thread(() -> { try { Channels.load(this); } catch (Api.ApiException ignored) { } }).start();

        root.getViewTreeObserver().addOnGlobalFocusChangeListener((oldF, newF) -> setRailOpen(newF != null && isInside(newF, rail)));

        if(getIntent().getBooleanExtra("open_account",false)){ sentToPayment=true; showKey("account"); }
        else { show(0); content.post(() -> { if(current==0)screens[0].focusDefault(); }); }
    }

    private void setRailOpen(boolean open) {
        if (open == railOpen) return;
        railOpen = open;
        for (TextView l : railLabels) l.setVisibility(open ? View.VISIBLE : View.GONE);
        ViewGroup.LayoutParams p = rail.getLayoutParams();
        p.width = open ? railOpenW : railClosed;
        rail.setLayoutParams(p);
        if (open) rail.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, 0xFF0D0B20, 0xF20D0B20, 0xE60D0B20));
        else rail.setBackgroundColor(0xFF0D0B20);
        rail.setTranslationZ(open ? 20f : 0f);
    }

    private Screen create(int i) {
        switch (KEYS[i]) {
            case "home": return new BrowseScreen(this, BrowseScreen.HOME);
            case "live": return new ChannelsScreen(this);
            case "movie": return new BrowseScreen(this, "movie");
            case "series": return new BrowseScreen(this, "series");
            case "kids": return new KidsScreen(this);
            case "search": return new SearchScreen(this);
            default: return new AccountScreen(this);
        }
    }

    /** Mostra a seção (sem mover o foco: o menu continua focado enquanto o usuário escolhe). */
    void show(int i) {
        if (i == current) return;
        if (current >= 0 && screens[current] instanceof AccountScreen) ((AccountScreen) screens[current]).onHide();
        current = i;
        if (screens[i] == null) screens[i] = create(i);
        content.removeAllViews();
        content.addView(screens[i].view(), new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        for (int k = 0; k < railItems.length; k++) railItems[k].setActivated(k == i);
        screens[i].onShow();
    }

    void showKey(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) { show(i); screens[i].focusDefault(); return; }
    }

    /** Recria as seções de catálogo (ex.: ao mostrar/ocultar conteúdo adulto). */
    void resetSections() {
        for (int i = 0; i < KEYS.length; i++) {
            if (i == current || screens[i] == null) continue;
            if ("movie".equals(KEYS[i]) || "series".equals(KEYS[i]) || "live".equals(KEYS[i]) || "home".equals(KEYS[i])) {
                screens[i].onDestroy();
                screens[i] = null;
            }
        }
    }

    /** Erros da API: sessão inválida volta ao login; acesso vencido leva à Conta para renovar. */
    void handleApiError(Api.ApiException e, TextView status) {
        if (e.code == 401) { Nav.login(this); return; }
        if (status != null) { status.setText(e.getMessage()); status.setVisibility(View.VISIBLE); }
        if (e.code == 403 && current >= 0 && !"account".equals(KEYS[current])) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            showKey("account");
        }
    }

    void confirmLogout() {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Sair da conta?")
                .setMessage("Você vai precisar digitar usuário e senha de novo neste aparelho.")
                .setPositiveButton("Sair", (d, w) -> { Api.logout(); Catalog.clear(); Nav.login(this); })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    @Override
    public void onBackPressed() {
        View f = getCurrentFocus();
        if (f != null && current >= 0 && isInside(f, content)) {
            if (screens[current].onBack()) return;
            railItems[current].requestFocus();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBack < 2500) { super.onBackPressed(); return; }
        lastBack = now;
        Toast.makeText(this, "Aperte voltar de novo para sair", Toast.LENGTH_SHORT).show();
    }

    /** Número digitado no controle: toca o canal com a lista da categoria dele para zapear. */
    void playChannel(Channels.Channel ch) {
        Channels.Lineup l = Channels.current();
        java.util.List<Channels.Channel> list = l == null ? java.util.Collections.singletonList(ch) : l.bucket(ch.bucket);
        java.util.List<PlayQueue.Entry> q = new java.util.ArrayList<>();
        int start = 0;
        for (Channels.Channel c : list) { if (c == ch) start = q.size(); q.add(Channels.entry(this, c)); }
        if (q.isEmpty()) q.add(Channels.entry(this, ch));
        PlayQueue.set(q, start);
        startActivity(new android.content.Intent(this, VideoActivity.class));
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent ev) {
        if (ev.getAction()==KeyEvent.ACTION_DOWN && ev.getKeyCode()==KeyEvent.KEYCODE_DPAD_LEFT && current>=0) {
            View focused=getCurrentFocus();
            if (focused!=null && isInside(focused,content)) {
                View next=focused.focusSearch(View.FOCUS_LEFT);
                if (next==null || isInside(next,rail)) {
                    railItems[current].requestFocus();
                    return true;
                }
            }
        }

        int k = ev.getKeyCode();
        boolean digit = k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9;
        boolean typing = getCurrentFocus() instanceof android.widget.EditText;
        if (ev.getAction() == KeyEvent.ACTION_UP && k == swallowUp) { swallowUp = -1; return true; }
        if (ev.getAction() == KeyEvent.ACTION_DOWN && !typing) {
            if (digit) { zap.digit(k - KeyEvent.KEYCODE_0); swallowUp = k; return true; }
            if (zap.active()) {
                if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) { zap.commit(); swallowUp = k; return true; }
                if (k == KeyEvent.KEYCODE_BACK) { zap.cancel(); swallowUp = k; return true; }
                zap.cancel();
            }
        }
        return super.dispatchKeyEvent(ev);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_SEARCH) { showKey("search"); return true; }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        clock.removeCallbacks(tick);
        tick.run();
        if (!resumedOnce) { resumedOnce = true; return; }
        if (current >= 0 && screens[current] != null) screens[current].onResume();
    }

    @Override protected void onPause(){ clock.removeCallbacks(tick); super.onPause(); }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        for (Screen s : screens) if (s != null) s.onDestroy();
    }

    static boolean isInside(View v, View parent) {
        View p = v;
        while (p != null) {
            if (p == parent) return true;
            p = p.getParent() instanceof View ? (View) p.getParent() : null;
        }
        return false;
    }
}
