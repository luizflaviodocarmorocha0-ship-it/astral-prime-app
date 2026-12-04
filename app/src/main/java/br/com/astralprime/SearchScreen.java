package br.com.astralprime;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Busca em canais, filmes e séries, com resultados em prateleiras. */
public class SearchScreen implements Screen {

    private final HomeActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final LinearLayout root;
    private final EditText field;
    private final TextView status;
    private final Rows rows;
    private Runnable pending;
    private int token;

    public SearchScreen(HomeActivity a) {
        this.a = a;
        root = Ui.column(a);
        root.setPadding(Ui.dp(a, 28), Ui.dp(a, 22), Ui.dp(a, 24), 0);
        root.addView(Ui.display(a, "Buscar", 34));
        field = new EditText(a);
        field.setHint("Nome do canal, filme ou série");
        field.setHintTextColor(Ui.MUTED);
        field.setTextColor(Ui.TEXT);
        field.setTextSize(17);
        field.setSingleLine(true);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        field.setBackgroundResource(R.drawable.input_bg);
        field.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), 0);
        LinearLayout.LayoutParams fp = Ui.lp(Ui.dp(a, 560), Ui.dp(a, 50));
        fp.topMargin = Ui.dp(a, 14);
        root.addView(field, fp);
        status = Ui.text(a, "Digite pelo menos 2 letras.", 14, Ui.MUTED, Ui.MEDIUM);
        LinearLayout.LayoutParams sp = Ui.lp(Ui.WRAP, Ui.WRAP);
        sp.topMargin = Ui.dp(a, 12);
        root.addView(status, sp);
        rows = new Rows(a);
        rows.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 120));
        root.addView(rows, Ui.lp(Ui.MATCH, 0, 1f));
        rows.setListener(new Rows.Listener() {
            @Override public void onFocus(Item it) { }
            @Override public void onClick(Item it, List<Item> row, int index) { Nav.open(a, it, row, index); }
        });

        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable e) {
                if (pending != null) ui.removeCallbacks(pending);
                pending = () -> run(e.toString());
                ui.postDelayed(pending, 450);
            }
        });
        field.setOnEditorActionListener((v, id, ev) -> {
            hideKeyboard();
            run(field.getText().toString());
            ui.postDelayed(rows::focusFirst, 300);
            return true;
        });
    }

    private void run(String q) {
        final String needle = Ui.norm(q.trim());
        if (needle.length() < 2) { rows.setRows(new ArrayList<>()); status.setText("Digite pelo menos 2 letras."); return; }
        status.setText("Buscando…");
        final int t = ++token;
        new Thread(() -> {
            List<Rows.Row> out = new ArrayList<>();
            String error = null;
            String[][] types = {{"live", "Canais"}, {"movie", "Filmes"}, {"series", "Séries"}};
            for (String[] ty : types) {
                try {
                    Catalog.Section s = Catalog.load(ty[0]);
                    List<Item> hits = new ArrayList<>();
                    for (Item it : s.all) {
                        if (Ui.norm(it.name).contains(needle)) { hits.add(it); if (hits.size() >= 80) break; }
                    }
                    if (!hits.isEmpty()) out.add(new Rows.Row(ty[1] + " (" + hits.size() + (hits.size() >= 80 ? "+" : "") + ")", hits, "live".equals(ty[0])));
                } catch (Api.ApiException e) { error = e.getMessage(); }
            }
            final String err = error;
            a.runOnUiThread(() -> {
                if (t != token) return;
                rows.setRows(out);
                status.setText(out.isEmpty() ? (err != null ? err : "Nada encontrado para \"" + q.trim() + "\".") : "Use ▼ para ver os resultados.");
            });
        }).start();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    @Override public View view() { return root; }
    @Override public void onShow() { }

    @Override
    public void focusDefault() {
        field.requestFocus();
        field.post(() -> {
            InputMethodManager imm = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    @Override
    public boolean onBack() {
        View f = a.getCurrentFocus();
        if (f != null && HomeActivity.isInside(f, rows)) { field.requestFocus(); return true; }
        if (f == field) hideKeyboard();
        return false;
    }

    @Override public void onResume() { }
    @Override public void onDestroy() { ui.removeCallbacksAndMessages(null); token++; }
}
