package br.com.astralprime;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Busca em filmes, séries e canais. Antes de digitar, os mais buscados: dá para escolher sem usar o teclado. */
final class SearchScreen implements Screen {

    private static final int LIMIT = 32;

    private final HomeActivity a;
    private final LinearLayout root;
    private final EditText field;
    private final TextView status;
    private final Rows rows;
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** Uma busca de cada vez; a que esperava na fila dá lugar à mais nova. */
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(1), new ThreadPoolExecutor.DiscardOldestPolicy());
    private volatile int revision;

    SearchScreen(HomeActivity a) {
        this.a = a;
        worker.allowCoreThreadTimeOut(true);
        root = Ui.column(a);
        root.setPadding(a.sideInset(), Ui.dp(a, 6), 0, 0);
        root.addView(Ui.heading(a, "Buscar", 26));
        field = Ui.field(a, "Nome do canal, filme ou série");
        field.setSingleLine(true);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        LinearLayout.LayoutParams box = Ui.lp(Ui.dp(a, 556), Ui.dp(a, 50));
        box.topMargin = Ui.dp(a, 12);
        root.addView(field, box);
        status = Ui.text(a, "", 13, Ui.MUTED, Ui.MEDIUM);
        LinearLayout.LayoutParams line = Ui.lp(Ui.WRAP, Ui.WRAP);
        line.topMargin = Ui.dp(a, 12);
        root.addView(status, line);
        rows = new Rows(a);
        rows.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 36));
        root.addView(rows, Ui.lp(Ui.MATCH, 0, 1));
        Ui.margins(rows, -Ui.dp(a, 4), 0, 0, 0); // a primeira capa alinha com o título
        rows.setTopExit(field::requestFocus);
        rows.setListener(new Rows.Listener() {
            @Override public void onFocus(Item it) { }
            @Override public void onClick(Item it, List<Item> row) { Nav.open(a, it, row); }
        });

        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable text) {
                ui.removeCallbacksAndMessages(null);
                ui.postDelayed(() -> run(false), text.toString().trim().isEmpty() ? 0 : 65);
            }
        });
        field.setOnKeyListener((v, key, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (key == KeyEvent.KEYCODE_DPAD_DOWN) { Ui.hideKeyboard(field); rows.focusCurrent(); return true; }
            return key == KeyEvent.KEYCODE_DPAD_RIGHT && field.getSelectionEnd() == field.length(); // no fim do texto não pula para o menu
        });
        field.setOnEditorActionListener((v, action, event) -> {
            Ui.hideKeyboard(field);
            run(true);
            return true;
        });
    }

    private void run(boolean focusResults) {
        ui.removeCallbacksAndMessages(null);
        String query = field.getText().toString();
        boolean popular = Titles.words(query).trim().isEmpty();
        int mine = ++revision;
        worker.execute(() -> {
            List<Shelf> found = new ArrayList<>();
            Api.ApiException problem = null;
            int results = 0;
            for (String type : new String[]{"movie", "series", "live"}) {
                if (mine != revision) return;
                if (popular && "live".equals(type)) continue;
                try {
                    Shelf shelf = popular ? popular(type) : "live".equals(type) ? channels(query) : titles(type, query);
                    found.add(shelf);
                    results += shelf.items.size();
                } catch (Api.ApiException error) { problem = error; }
            }
            int total = results;
            Api.ApiException failure = problem;
            a.runOnUiThread(() -> { if (mine == revision) show(query.trim(), popular, found, total, failure, focusResults); });
        });
    }

    private Shelf popular(String type) throws Api.ApiException {
        Catalog.Section s = Catalog.load(type);
        return new Shelf(s.series() ? "Mais buscados em séries" : "Mais buscados em filmes", Catalog.today(s));
    }

    private Shelf titles(String type, String query) throws Api.ApiException {
        Catalog.Section s = Catalog.load(type);
        return new Shelf(s.series() ? "Séries" : "Filmes", Catalog.search(s, query, Store.adultUnlocked(), LIMIT));
    }

    /** Um cartão por canal, na versão que ele toca; os adultos ficam só na aba deles. */
    private Shelf channels(String query) throws Api.ApiException {
        List<Channels.Channel> listed = new ArrayList<>(), hits = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Channels.Channel ch : Channels.load(a).all) if (!Channels.ADULT.equals(ch.bucket)) { listed.add(ch); names.add(Titles.words(ch.name)); }
        for (int i : Catalog.matches(names, query)) if (hits.size() < LIMIT) hits.add(listed.get(i));
        return new Shelf("Canais", Channels.asItems(a, hits)).wide();
    }

    private void show(String query, boolean popular, List<Shelf> found, int total, Api.ApiException failure, boolean focusResults) {
        rows.show(found);
        if (popular) status.setText("Digite o nome ou escolha um dos mais buscados.");
        else if (total > 0) status.setText(total == 1 ? "1 resultado" : total + " resultados");
        else if (failure != null) a.handleApiError(failure, status);
        else status.setText("Nada encontrado para “" + query + "”.");
        if (focusResults) rows.focusFirst();
    }

    @Override public View view() { return root; }
    @Override public void onShow() { if (rows.isEmpty()) run(false); }

    @Override public void focusDefault() {
        field.requestFocus();
        field.post(() -> {
            InputMethodManager keyboard = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    @Override public boolean onBack() {
        View focused = a.getCurrentFocus();
        if (focused != null && HomeActivity.isInside(focused, rows)) return field.requestFocus();
        if (focused == field) Ui.hideKeyboard(field);
        return false;
    }

    @Override public void onResume() { }

    @Override public void onDestroy() {
        revision++;
        ui.removeCallbacksAndMessages(null);
        worker.shutdownNow();
    }
}
