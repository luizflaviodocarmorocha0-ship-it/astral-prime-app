package br.com.astralprime;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Home nativa para TV Box / Fire Stick: menu lateral | categorias | grade de conteúdo.
 * Tudo navegável pelo D-pad, sem WebView (mais leve e com foco previsível).
 */
public class HomeActivity extends Activity {

    private static final String[] SECTIONS = {"live", "movie", "series"};
    private static final String[] SECTION_TITLES = {"Canais", "Filmes", "Séries"};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();

    private TextView[] navItems;
    private TextView navSearch, navLogout, gridTitle, gridCount, statusText, catTitle;
    private TvRecyclerView catList, grid;
    private EditText searchField;
    private ProgressBar progress;
    private View statusBox, retry;

    private final CatAdapter catAdapter = new CatAdapter();
    private final GridAdapter gridAdapter = new GridAdapter();
    private GridLayoutManager gridLm;

    private String section = "live";
    private int loadToken = 0;
    private List<Item> sectionItems = new ArrayList<>();
    private final Map<String, List<Item>> grouped = new HashMap<>();
    private final List<CatRow> rows = new ArrayList<>();
    private String shownCat = null;
    private boolean searching = false;
    private static final String FAVORITES="__favorites";
    private long lastBack = 0;
    private Runnable pendingCat, pendingSearch;

    static class CatRow {
        final String id, name;
        final int count;
        CatRow(String id, String name, int count) { this.id = id; this.name = name; this.count = count; }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Api.init(this);
        setContentView(R.layout.activity_home);

        navItems = new TextView[]{findViewById(R.id.nav_live), findViewById(R.id.nav_movie), findViewById(R.id.nav_series)};
        navSearch = findViewById(R.id.nav_search);
        navLogout = findViewById(R.id.nav_logout);
        gridTitle = findViewById(R.id.grid_title);
        gridCount = findViewById(R.id.grid_count);
        catTitle = findViewById(R.id.cat_title);
        statusText = findViewById(R.id.status_text);
        statusBox = findViewById(R.id.status_box);
        retry = findViewById(R.id.retry);
        progress = findViewById(R.id.progress);
        searchField = findViewById(R.id.search_field);
        catList = findViewById(R.id.cat_list);
        grid = findViewById(R.id.grid);

        TextView userLabel = findViewById(R.id.user_label);
        if (Api.user() != null) userLabel.setText("Usuário " + Api.user());

        for (int i = 0; i < navItems.length; i++) {
            final String s = SECTIONS[i];
            navItems[i].setOnClickListener(v -> openSection(s, true));
        }
        navSearch.setOnClickListener(v -> startSearch());
        navLogout.setOnClickListener(v -> confirmLogout());
        retry.setOnClickListener(v -> openSection(section, true));
        findViewById(R.id.nav_account).setOnClickListener(v -> startActivity(new Intent(this,AccountActivity.class)));

        catList.setLayoutManager(new LinearLayoutManager(this));
        catList.setAdapter(catAdapter);
        catList.setBlockRight(false); // da categoria, a direita leva à grade

        gridLm = new GridLayoutManager(this, 5);
        grid.setLayoutManager(gridLm);
        grid.setAdapter(gridAdapter);
        grid.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) updateSpan();
        });

        searchField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) {
                if (pendingSearch != null) ui.removeCallbacks(pendingSearch);
                pendingSearch = () -> runSearch(e.toString());
                ui.postDelayed(pendingSearch, 450);
            }
        });
        searchField.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_SEARCH || id == EditorInfo.IME_ACTION_DONE) {
                hideKeyboard();
                runSearch(searchField.getText().toString());
                grid.postDelayed(() -> { if (gridAdapter.getItemCount() > 0) grid.focusPosition(0); }, 150);
                return true;
            }
            return false;
        });

        String requested=getIntent().getStringExtra("section");
        int selected=indexOf(requested);
        openSection(SECTIONS[selected], false);
        navItems[selected].requestFocus();
    }

    private void updateSpan() {
        int w = grid.getWidth() - grid.getPaddingLeft() - grid.getPaddingRight();
        if (w <= 0) return;
        float d = getResources().getDisplayMetrics().density;
        int cell = (int) (("live".equals(section) ? 230 : 122) * d);
        int span = Math.max(1, w / cell);
        if (gridLm.getSpanCount() != span) gridLm.setSpanCount(span);
    }

    // ---------- Seções e categorias ----------

    private void openSection(String s, boolean focusCats) {
        section = s;
        searching = false;
        grid.setAllowUpExit(false);
        searchField.setVisibility(View.GONE);
        for (int i = 0; i < navItems.length; i++) navItems[i].setActivated(SECTIONS[i].equals(s));
        navSearch.setActivated(false);
        int idx = indexOf(s);
        catTitle.setText(SECTION_TITLES[idx].toUpperCase(Locale.ROOT) + " · CATEGORIAS");
        gridTitle.setText(SECTION_TITLES[idx]);
        gridCount.setText("");
        rows.clear();
        catAdapter.notifyDataSetChanged();
        gridAdapter.set(new ArrayList<>(), s);
        catList.resetFocusMemory();
        grid.resetFocusMemory();
        showStatus(null);
        progress.setVisibility(View.VISIBLE);
        updateSpan();

        final int token = ++loadToken;
        bg.execute(() -> {
            try {
                List<Category> cats = Api.categories(s);
                List<Item> items = Api.items(s);
                Map<String, List<Item>> g = new HashMap<>();
                for (Item it : items) {
                    List<Item> l = g.get(it.categoryId);
                    if (l == null) { l = new ArrayList<>(); g.put(it.categoryId, l); }
                    l.add(it);
                }
                List<CatRow> r = new ArrayList<>();

                List<Item> all = new ArrayList<>();
                java.util.Set<String> adultIds = new java.util.HashSet<>();
                for (Category c : cats) {
                    List<Item> l = g.get(c.id);
                    if (l == null || l.isEmpty()) continue;
                    if (c.adult) { adultIds.add(c.id); }
                    else r.add(new CatRow(c.id, c.name, l.size()));
                }
                for (Item it : items) if (!adultIds.contains(it.categoryId)) all.add(it);
                g.put(Category.ALL, all);
                if (!"live".equals(s)) r.add(0, new CatRow(Category.ALL, "Todos", all.size()));
                List<Item> favorites=new ArrayList<>();
                for(Item item:all)if(PlaybackMemory.isFavorite(this,item.type,item.id))favorites.add(item);
                g.put(FAVORITES,favorites);
                if(!favorites.isEmpty())r.add(0,new CatRow(FAVORITES,"Minha lista",favorites.size()));
                ui.post(() -> {
                    if (token != loadToken || isFinishing()) return;
                    progress.setVisibility(View.GONE);
                    sectionItems = items;
                    grouped.clear();
                    grouped.putAll(g);
                    rows.clear();
                    rows.addAll(r);
                    catAdapter.selected = 0;
                    catAdapter.notifyDataSetChanged();
                    if (rows.isEmpty()) { showStatus("Nenhum conteúdo disponível nesta seção."); return; }
                    showCategory(0);
                    if (focusCats) catList.post(() -> catList.focusPosition(0));
                });
            } catch (Api.ApiException e) {
                ui.post(() -> {
                    if (token != loadToken || isFinishing()) return;
                    progress.setVisibility(View.GONE);
                    if (e.code == 401) { goLogin(); return; }
                    showStatus(e.getMessage());
                });
            }
        });
    }

    private void showCategory(int pos) {
        if (pos < 0 || pos >= rows.size()) return;
        CatRow row = rows.get(pos);
        if (row.id.equals(shownCat) && !searching && gridAdapter.getItemCount() > 0) return;
        shownCat = row.id;
        grid.setAllowUpExit(false);
        int old = catAdapter.selected;
        catAdapter.selected = pos;
        catAdapter.notifyItemChanged(old);
        catAdapter.notifyItemChanged(pos);
        List<Item> l = grouped.get(row.id);
        gridTitle.setText(row.name);
        gridCount.setText(row.count + ("live".equals(section) ? " canais" : " títulos"));
        grid.resetFocusMemory();
        gridAdapter.set(l == null ? new ArrayList<>() : l, section);
        grid.scrollToPosition(0);
        showStatus(null);
    }

    // ---------- Busca ----------

    private void startSearch() {
        searching = true;
        grid.setAllowUpExit(true); // da grade, "cima" volta ao campo de busca
        shownCat = null;
        navSearch.setActivated(true);
        searchField.setVisibility(View.VISIBLE);
        searchField.setText("");
        gridTitle.setText("Buscar em " + SECTION_TITLES[indexOf(section)]);
        gridCount.setText("");
        gridAdapter.set(new ArrayList<>(), section);
        updateSpan();
        searchField.requestFocus();
        searchField.post(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(searchField, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private void runSearch(String q) {
        if (!searching) return;
        final String needle = norm(q.trim());
        if (needle.length() < 2) { gridAdapter.set(new ArrayList<>(), section); gridCount.setText(""); return; }
        final List<Item> base = grouped.containsKey(Category.ALL) ? grouped.get(Category.ALL) : sectionItems;
        final int token = ++loadToken;
        bg.execute(() -> {
            List<Item> out = new ArrayList<>();
            for (Item it : base) {
                if (norm(it.name).contains(needle)) {
                    out.add(it);
                    if (out.size() >= 600) break;
                }
            }
            ui.post(() -> {
                if (token != loadToken || !searching) return;
                grid.resetFocusMemory();
                gridAdapter.set(out, section);
                gridCount.setText(out.isEmpty() ? "nada encontrado" : out.size() + " resultados");
            });
        });
    }

    private static String norm(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(searchField.getWindowToken(), 0);
    }

    // ---------- Abrir conteúdo ----------

    private void openItem(int pos) {
        List<Item> list = gridAdapter.items;
        if (pos < 0 || pos >= list.size()) return;
        Item it = list.get(pos);
        if ("live".equals(it.type)) {
            List<PlayQueue.Entry> q = new ArrayList<>(list.size());
            for (Item x : list) q.add(new PlayQueue.Entry("live", x.id, null, x.name, null));
            PlayQueue.set(q, pos);
            startActivity(new Intent(this, VideoActivity.class));
        } else {
            Intent i = new Intent(this, DetailActivity.class);
            i.putExtra("type", it.type);
            i.putExtra("id", it.id);
            i.putExtra("name", it.name);
            i.putExtra("image", it.image);
            i.putExtra("ext", it.ext);
            startActivity(i);
        }
    }

    private boolean itemActions(int pos) {
        if(pos<0||pos>=gridAdapter.items.size())return false;
        Item item=gridAdapter.items.get(pos);
        String favorite=PlaybackMemory.isFavorite(this,item.type,item.id)?"Remover da Minha lista":"Salvar na Minha lista";
        String[] options="live".equals(item.type)?new String[]{favorite,"Guia de programação"}:new String[]{favorite};
        new AlertDialog.Builder(this).setTitle(item.name).setItems(options,(dialog,which)->{
            if(which==0){
                boolean saved=PlaybackMemory.toggle(this,item.type,item.id);
                Toast.makeText(this,saved?"Salvo na Minha lista":"Removido da Minha lista",Toast.LENGTH_SHORT).show();
                openSection(section,true);
            }else ChannelGuide.show(this,item.id,item.name);
        }).show();
        return true;
    }

    // ---------- Sessão ----------

    private void confirmLogout() {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Sair da conta?")
                .setMessage("Você vai precisar digitar usuário e senha de novo.")
                .setPositiveButton("Sair", (d, w) -> goLoginLoggedOut())
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void goLoginLoggedOut() {
        Api.logout();
        goLogin();
    }

    private void goLogin() {
        startActivity(new Intent(this, LoginActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    private void showStatus(String msg) {
        if (msg == null) { statusBox.setVisibility(View.GONE); return; }
        statusText.setText(msg);
        statusBox.setVisibility(View.VISIBLE);
        retry.requestFocus();
    }

    @Override
    public void onBackPressed() {
        View f = getCurrentFocus();
        if (f != null && isInside(f, grid)) {
            if (searching) { searchField.requestFocus(); return; }
            catList.focusPosition(catAdapter.selected);
            return;
        }
        if (f == searchField) {
            hideKeyboard();
            openSection(section, true);
            return;
        }
        if (f != null && isInside(f, catList)) {
            navItems[indexOf(section)].requestFocus();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBack < 2500) { super.onBackPressed(); return; }
        lastBack = now;
        Toast.makeText(this, "Aperte voltar de novo para sair", Toast.LENGTH_SHORT).show();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // Atalho do controle: botão de menu abre a busca.
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SEARCH) { startSearch(); return true; }
        return super.onKeyDown(keyCode, event);
    }

    private static boolean isInside(View v, View parent) {
        View p = v;
        while (p != null) {
            if (p == parent) return true;
            p = p.getParent() instanceof View ? (View) p.getParent() : null;
        }
        return false;
    }

    private static int indexOf(String s) {
        for (int i = 0; i < SECTIONS.length; i++) if (SECTIONS[i].equals(s)) return i;
        return 0;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        bg.shutdownNow();
    }

    // ---------- Adapters ----------

    private static void focusScale(View v, boolean focused) {
        // Cards largos (canais) crescem pouco para não cortar a borda; pôsteres crescem mais.
        float up = v.getWidth() > v.getHeight() * 2 ? 1.02f : 1.07f;
        v.animate().scaleX(focused ? up : 1f).scaleY(focused ? up : 1f).setDuration(110).start();
        v.setTranslationZ(focused ? 8f : 0f);
    }

    class CatAdapter extends RecyclerView.Adapter<CatAdapter.VH> {
        int selected = 0;

        class VH extends RecyclerView.ViewHolder {
            final TextView name, count;
            VH(View v) {
                super(v);
                name = v.findViewById(R.id.name);
                count = v.findViewById(R.id.count);
                v.setOnFocusChangeListener((view, has) -> {
                    if (!has) return;
                    int p = getBindingAdapterPosition();
                    if (p == RecyclerView.NO_POSITION) return;
                    // Debounce: troca a grade só quando o usuário para numa categoria.
                    if (pendingCat != null) ui.removeCallbacks(pendingCat);
                    pendingCat = () -> { searching = false; searchField.setVisibility(View.GONE); navSearch.setActivated(false); updateSpan(); showCategory(p); };
                    ui.postDelayed(pendingCat, 280);
                });
                v.setOnClickListener(view -> {
                    int p = getBindingAdapterPosition();
                    if (p == RecyclerView.NO_POSITION) return;
                    if (pendingCat != null) ui.removeCallbacks(pendingCat);
                    searching = false;
                    searchField.setVisibility(View.GONE);
                    navSearch.setActivated(false);
                    updateSpan();
                    showCategory(p);
                    grid.post(() -> grid.focusPosition(0));
                });
            }
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_category, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            CatRow r = rows.get(position);
            h.name.setText(r.name);
            h.count.setText(String.valueOf(r.count));
            h.itemView.setActivated(position == selected);
        }

        @Override public int getItemCount() { return rows.size(); }
    }

    class GridAdapter extends RecyclerView.Adapter<GridAdapter.VH> {
        List<Item> items = new ArrayList<>();
        String type = "live";

        void set(List<Item> list, String t) {
            items = list;
            type = t;
            notifyDataSetChanged();
        }

        class VH extends RecyclerView.ViewHolder {
            final ImageView image;
            final TextView name;
            VH(View v) {
                super(v);
                image = v.findViewById(R.id.image);
                name = v.findViewById(R.id.name);
                v.setOnFocusChangeListener((view, has) -> focusScale(view, has));
                v.setOnClickListener(view -> {
                    int p = getBindingAdapterPosition();
                    if (p != RecyclerView.NO_POSITION) openItem(p);
                });
                itemView.setOnLongClickListener(view -> itemActions(getBindingAdapterPosition()));
            }
        }

        @Override public int getItemViewType(int position) { return "live".equals(type) ? 1 : 2; }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            int layout = viewType == 1 ? R.layout.item_live : R.layout.item_poster;
            return new VH(LayoutInflater.from(parent.getContext()).inflate(layout, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Item it = items.get(position);
            h.name.setText(it.name);
            float d = h.itemView.getResources().getDisplayMetrics().density;
            int target = (int) ((getItemViewType(position) == 1 ? 72 : 120) * d);
            ImageLoader.load(h.image, it.image, target, R.drawable.placeholder_poster, getItemViewType(position) == 1);
        }

        @Override public int getItemCount() { return items.size(); }
    }
}
