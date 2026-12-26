package br.com.astralprime;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewParent;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Tela principal: o menu no alto e, embaixo dele, a seção aberta. */
public class HomeActivity extends StageActivity {

    private static final String[] KEYS = {"home", "live", "movie", "series", "kids", "search", "account"};
    private static final String[] LABELS = {"Início", "TV ao vivo", "Filmes", "Séries", "Infantil", "Buscar", "Perfil"};
    private static final int HOME = 0;

    private final Screen[] screens = new Screen[KEYS.length];
    private FrameLayout content;
    private TopMenu menu;
    private TrialClock trial;
    private NumberZap zap;
    private int current = -1, swallowUp = -1;
    private boolean resumedOnce;
    private boolean paymentOnly; // acesso vencido: só os planos
    private long lastTouch;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        FrameLayout root = new FrameLayout(this);
        // Fundo com brilho roxo no canto, nas cores da Astral Prime.
        root.setBackground(Ui.fade(GradientDrawable.Orientation.TR_BL, 0xFF1D1450, 0xFF0F0C26, Ui.BG, Ui.BG));
        content = new FrameLayout(this);
        root.addView(content, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));

        menu = new TopMenu(this, LABELS, new TopMenu.Host() {
            @Override public void open(int section) { show(section); screens[section].focusDefault(); }
            @Override public void enter() { screens[current].enter(); }
            @Override public void pastEnd() { trial.focus(); }
        });
        FrameLayout.LayoutParams at = Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.START);
        at.setMargins(sideInset(), Ui.dp(this, 19), 0, 0);
        root.addView(menu, at);
        trial = new TrialClock(this, this::openPlans, this::restrictToPlans, this::trialKey);
        at = Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.END);
        at.setMargins(0, Ui.dp(this, 21), Ui.dp(this, 30), 0);
        root.addView(trial, at);
        zap = new NumberZap(this, this::playChannel);
        root.addView(zap, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
        setContentView(root);

        if (getIntent().getBooleanExtra("open_account", false)) { restrictToPlans(); return; }
        if (Channels.current() == null)
            new Thread(() -> { try { Channels.load(this); } catch (Api.ApiException ignored) { } }).start();
        show(HOME);
        content.post(() -> {
            focusMenu(); // enquanto o catálogo não chega, o controle já responde no menu
            if (current == HOME) screens[HOME].focusDefault();
        });
        prepareSections();
    }

    // ---------- Medidas que as seções usam ----------

    /** Margem esquerda comum a todas as telas. */
    int sideInset() { return Ui.dp(this, 42); }

    /** Altura ocupada pelo menu, para as telas que pintam o próprio fundo. */
    int menuInset() { return Ui.dp(this, 66); }

    /** Telas com fundo próprio vão até o topo, por trás do menu; as outras começam abaixo dele. */
    private boolean fullBleed() { return paymentOnly || !"live".equals(KEYS[current]) && !"search".equals(KEYS[current]); }

    // ---------- Seções ----------

    private Screen create(int section) {
        switch (KEYS[section]) {
            case "home": return new BrowseScreen(this, BrowseScreen.HOME);
            case "live": return new ChannelsScreen(this);
            case "movie": return new BrowseScreen(this, "movie");
            case "series": return new BrowseScreen(this, "series");
            case "kids": return new KidsScreen(this);
            case "search": return new SearchScreen(this);
            default: return new AccountScreen(this);
        }
    }

    /** Mostra a seção, sem mover o foco. */
    private void show(int section) {
        if (section == current || paymentOnly && !"account".equals(KEYS[section])) return;
        Screen left = current < 0 ? null : screens[current];
        if (left instanceof AccountScreen) ((AccountScreen) left).onHide();
        if (left instanceof ChannelsScreen) ((ChannelsScreen) left).onHide();
        current = section;
        CrashReporter.screen(KEYS[section]);
        if (screens[section] == null) screens[section] = create(section);
        content.setPadding(0, fullBleed() ? 0 : menuInset(), 0, 0);
        content.removeAllViews();
        content.addView(screens[section].view(), Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.TOP));
        menu.select(section);
        screens[section].onShow();
    }

    void showKey(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) {
            show(i);
            screens[current].focusDefault();
        }
    }

    /**
     * Depois que o Início aparece, monta Filmes, Séries e Infantil com o catálogo já carregado: no menu, a
     * seção abre pronta. TV ao vivo fica de fora porque pode retomar o último canal sozinha.
     */
    private void prepareSections() {
        long wait = 1500;
        for (int i = 0; i < KEYS.length; i++) {
            if (!"movie".equals(KEYS[i]) && !"series".equals(KEYS[i]) && !"kids".equals(KEYS[i])) continue;
            int section = i;
            content.postDelayed(() -> {
                if (isFinishing() || paymentOnly || screens[section] != null) return;
                screens[section] = create(section);
                screens[section].onShow();
            }, wait);
            wait += 700;
        }
    }

    /** Refaz as seções de catálogo quando muda o que elas podem mostrar, como o conteúdo adulto. */
    void resetSections() {
        for (int i = 0; i < KEYS.length; i++)
            if (!"kids".equals(KEYS[i]) && !"search".equals(KEYS[i]) && !"account".equals(KEYS[i])) discard(i);
    }

    private void discard(int section) {
        if (section == current || screens[section] == null) return;
        screens[section].onDestroy();
        screens[section] = null;
    }

    // ---------- Acesso ----------

    /** Acesso vencido: a tela vira a página de planos. */
    void restrictToPlans() {
        if (paymentOnly) return;
        paymentOnly = true;
        trial.stop();
        trial.setVisibility(View.GONE);
        menu.setVisibility(View.GONE);
        zap.cancel();
        Api.setCatalogCacheAllowed(false);
        Catalog.clear();
        content.setPadding(0, 0, 0, 0);
        showKey("account");
        ((AccountScreen) screens[current]).setPlansOnly();
        for (int i = 0; i < KEYS.length; i++) discard(i);
    }

    void openAfterRenewal() {
        Api.setCatalogCacheAllowed(true);
        startActivity(new Intent(this, HomeActivity.class));
        finish();
    }

    private void openPlans() {
        showKey("account");
        ((AccountScreen) screens[current]).focusPlans();
    }

    /** Erros da API: sessão inválida volta ao login; acesso vencido abre os planos. */
    void handleApiError(Api.ApiException e, TextView status) {
        if (e.code == 401) { Nav.login(this); return; }
        if (status != null) { status.setText(e.getMessage()); status.setVisibility(View.VISIBLE); }
        if (e.code == 403 && !"account".equals(KEYS[current])) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            restrictToPlans();
        }
    }

    void confirmLogout() {
        Dialogs.confirm(this, "Sair da conta?", "Você vai precisar digitar usuário e senha de novo neste aparelho.", "Cancelar", "Sair", () -> {
            Api.logout();
            Catalog.clear();
            Nav.login(this);
        });
    }

    // ---------- Controle remoto ----------

    boolean focusMenu() { return menu.focus(Math.max(0, current)); }

    boolean menuOrNothingFocused() { View f = getCurrentFocus(); return f == null || isInside(f, menu); }

    @Override public boolean dispatchKeyEvent(KeyEvent ev) {
        if (paymentOnly || current < 0) return super.dispatchKeyEvent(ev);
        int key = ev.getKeyCode();
        if (ev.getAction() == KeyEvent.ACTION_UP && key == swallowUp) { swallowUp = -1; return true; }
        if (ev.getAction() == KeyEvent.ACTION_DOWN && (numberKey(key) || leavesSection(key))) { swallowUp = key; return true; }
        return super.dispatchKeyEvent(ev);
    }

    /** Número no controle escolhe o canal em qualquer tela, menos enquanto se digita. */
    private boolean numberKey(int key) {
        if (getCurrentFocus() instanceof EditText) return false;
        if (key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9) { zap.digit(key - KeyEvent.KEYCODE_0); return true; }
        if (!zap.active()) return false;
        if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER) { zap.commit(); return true; }
        zap.cancel();
        return key == KeyEvent.KEYCODE_BACK;
    }

    /** Esquerda na lista de canais volta às categorias; para cima, no alto da seção, volta ao nome dela no menu. */
    private boolean leavesSection(int key) {
        View at = getCurrentFocus();
        if (at == null || !isInside(at, content)) return false;
        Screen screen = screens[current];
        if (key == KeyEvent.KEYCODE_DPAD_LEFT) return screen instanceof ChannelsScreen && ((ChannelsScreen) screen).backFromList(at);
        // Prateleiras e destaque cuidam do próprio caminho.
        if (key != KeyEvent.KEYCODE_DPAD_UP || screen instanceof BrowseScreen || insideRows(at)) return false;
        View next = at.focusSearch(View.FOCUS_UP);
        boolean scrolls = at.getParent() instanceof TvRecyclerView && ((TvRecyclerView) at.getParent()).canScrollVertically(-1);
        return (next == null || next == at && !scrolls || isInside(next, menu) || isInside(next, trial)) && focusMenu();
    }

    private boolean trialKey(View v, int key, KeyEvent ev) {
        if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
        if (key == KeyEvent.KEYCODE_DPAD_LEFT) return focusMenu();
        if (key == KeyEvent.KEYCODE_DPAD_DOWN) screens[current].enter();
        return key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_DPAD_RIGHT || key == KeyEvent.KEYCODE_DPAD_UP;
    }

    @Override public boolean onKeyDown(int key, KeyEvent event) {
        if (key != KeyEvent.KEYCODE_SEARCH || paymentOnly) return super.onKeyDown(key, event);
        showKey("search");
        return true;
    }

    @Override public void onBackPressed() {
        View f = getCurrentFocus();
        boolean finger = menu.isInTouchMode();
        if (!paymentOnly && (finger || f != null && isInside(f, content))) {
            if (screens[current].onBack()) return;
            // Com o controle, volta ao menu; com o dedo não há foco: volta ao Início.
            if (!finger) { focusMenu(); return; }
            if (current != HOME) { show(HOME); return; }
        }
        ExitDialog.confirm(this);
    }

    /** Número digitado no controle: toca o canal, com a lista da categoria dele para trocar. */
    private void playChannel(Channels.Channel ch) {
        PlayQueue.channels(this, ch);
        startActivity(new Intent(this, VideoActivity.class));
    }

    // ---------- Vida da tela ----------

    @Override protected void onResume() {
        super.onResume();
        if (!paymentOnly) { trial.start(); syncLibrary(); }
        if (resumedOnce && screens[current] != null) screens[current].onResume();
        resumedOnce = true;
    }

    @Override protected void onPause() {
        trial.stop();
        super.onPause();
    }

    /** Traz o que mudou em outros aparelhos e atualiza a seção aberta que mostra isso: Início ou TV ao vivo. */
    private void syncLibrary() {
        LibrarySync.sync(this, 15000, () -> {
            if (isFinishing() || paymentOnly) return;
            if ("home".equals(KEYS[current]) || "live".equals(KEYS[current])) screens[current].onResume();
        });
    }

    /** De volta depois de um minuto parado: pode ter mudado algo em outro aparelho. */
    @Override public void onUserInteraction() {
        long now = SystemClock.elapsedRealtime(), idle = lastTouch == 0 ? 0 : now - lastTouch;
        lastTouch = now;
        if (idle > 60000 && !paymentOnly) syncLibrary();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        for (Screen s : screens) if (s != null) s.onDestroy();
    }

    private static boolean insideRows(View v) {
        for (ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p instanceof Rows) return true;
        return false;
    }

    static boolean isInside(View v, View parent) {
        for (View at = v; at != null; at = at.getParent() instanceof View ? (View) at.getParent() : null) if (at == parent) return true;
        return false;
    }
}
