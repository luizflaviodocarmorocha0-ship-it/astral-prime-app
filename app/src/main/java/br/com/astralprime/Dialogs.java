package br.com.astralprime;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.text.Html;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

/** Janelas do app, no mesmo desenho: painel escuro no meio da tela, lista de escolha e confirmação. */
final class Dialogs {
    private Dialogs() { }

    interface OnPick { void pick(int index); }

    /** Painel no meio da tela; `widthDp` 0 ocupa quase tudo. O que passar da altura rola. */
    static Dialog create(Activity a, View panel, int widthDp) {
        Dialog dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout scrim = new FrameLayout(a);
        scrim.setBackgroundColor(0xCC05040E);
        int edge = Ui.dp(a, 16);
        if (widthDp == 0) {
            FrameLayout.LayoutParams at = Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER);
            at.setMargins(Ui.dp(a, 60), Ui.dp(a, 30), Ui.dp(a, 60), Ui.dp(a, 30));
            scrim.addView(panel, at);
        } else {
            ScrollView scroll = new ScrollView(a);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setFocusable(false);
            scroll.addView(panel, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.TOP));
            int room = a.getResources().getDisplayMetrics().widthPixels - 2 * edge;
            FrameLayout.LayoutParams at = Ui.flp(Math.min(Ui.dp(a, widthDp), room), Ui.WRAP, Gravity.CENTER);
            at.setMargins(0, edge, 0, edge);
            scrim.addView(scroll, at);
        }
        panel.setClickable(true); // tocar no painel não conta como tocar fora
        scrim.setOnClickListener(v -> dialog.cancel());
        panel.setFocusable(false); // desde o Android 8, o que é clicável também pega o foco do controle
        scrim.setFocusable(false);
        dialog.setContentView(scrim);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(0));
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            window.getDecorView().setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility());
        }
        return dialog;
    }

    static LinearLayout panel(Activity a) {
        LinearLayout panel = Ui.column(a);
        int inset = Ui.dp(a, 22);
        panel.setPadding(inset, inset, inset, Ui.dp(a, 18));
        panel.setBackground(Ui.round(0xFF141130, Ui.dp(a, 18), 0xFF3A3470, Ui.dp(a, 1)));
        return panel;
    }

    static LinearLayout panel(Activity a, String title, String text) {
        LinearLayout panel = panel(a);
        panel.addView(Ui.heading(a, title, 21));
        if (text != null) {
            TextView line = Ui.text(a, text, 14, Ui.SOFT, Ui.MEDIUM);
            line.setLineSpacing(0, Ui.lead(a, 1.45f));
            panel.addView(line);
            Ui.margins(line, 0, Ui.dp(a, 8), 0, 0);
        }
        return panel;
    }

    /** Botões no pé do painel, na ordem dada. */
    static void actions(LinearLayout panel, View... buttons) {
        LinearLayout row = Ui.row(panel.getContext());
        for (View button : buttons) row.addView(button);
        panel.addView(row);
        Ui.margins(row, 0, Ui.dp(panel.getContext(), 18), 0, 0);
    }

    /** Linha que se escolhe com OK: `right` é a explicação menor ao lado, ou null. */
    static TextView option(Activity a, String left, String right, boolean selected) {
        TextView option = Ui.text(a, left, 14, Ui.TEXT, Ui.BOLD);
        float corner = Ui.dp(a, 10);
        option.setBackground(Ui.states(Ui.round(Ui.GOLD, corner), Ui.round(0xFF2A2452, corner, Ui.alpha(Ui.GOLD, .7f), Ui.dp(a, 1)), Ui.round(0xFF1B1838, corner, Ui.STROKE, Ui.dp(a, 1))));
        option.setTextColor(Ui.textStates(Ui.INK, Ui.TEXT, Ui.TEXT));
        option.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), 0);
        option.setGravity(Gravity.CENTER_VERTICAL);
        option.setSingleLine(true);
        option.setEllipsize(TextUtils.TruncateAt.END);
        option.setFocusable(true);
        option.setClickable(true);
        if (right != null) option.setText(Html.fromHtml("<b>" + TextUtils.htmlEncode(left) + "</b>&nbsp;&nbsp;<small>" + TextUtils.htmlEncode(right) + "</small>"));
        mark(option, selected);
        return option;
    }

    private static void mark(TextView option, boolean selected) {
        option.setActivated(selected);
        Ui.icon(option, selected ? R.drawable.ic_check : 0, Ui.textStates(Ui.INK, Ui.GOLD, Ui.GOLD), true);
    }

    /** Lista de escolha: marca as opções em uso (`chosen`), abre na primeira delas e fecha ao escolher. */
    static void choose(Activity a, String title, String text, List<String> labels, OnPick onPick, int... chosen) {
        LinearLayout panel = panel(a, title, text);
        TvRecyclerView list = new TvRecyclerView(a, RecyclerView.VERTICAL);
        int row = Ui.tap(a, 42), gap = Ui.dp(a, 6);
        int room = Math.round(a.getResources().getDisplayMetrics().heightPixels * .56f);
        panel.addView(list, Ui.lp(Ui.MATCH, Math.min(room, labels.size() * (row + gap))));
        Ui.margins(list, 0, Ui.dp(a, 16), 0, 0);
        Dialog dialog = create(a, panel, 440);
        list.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                TextView option = option(a, "", null, false);
                RecyclerView.LayoutParams size = new RecyclerView.LayoutParams(Ui.MATCH, row);
                size.bottomMargin = gap;
                option.setLayoutParams(size);
                RecyclerView.ViewHolder holder = new RecyclerView.ViewHolder(option) { };
                option.setOnClickListener(v -> {
                    int index = holder.getBindingAdapterPosition();
                    if (index == RecyclerView.NO_POSITION) return;
                    dialog.dismiss();
                    onPick.pick(index);
                });
                return holder;
            }
            @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int index) {
                TextView option = (TextView) holder.itemView;
                option.setText(labels.get(index));
                boolean selected = false;
                for (int each : chosen) selected |= each == index;
                mark(option, selected);
            }
            @Override public int getItemCount() { return labels.size(); }
        });
        dialog.setOnShowListener(d -> list.focusPosition(chosen.length == 0 ? 0 : Math.max(0, chosen[0])));
        dialog.show();
    }

    /** Texto longo para ler; OK ou VOLTAR fecha. */
    static void read(Activity a, String title, String text) {
        LinearLayout panel = panel(a, title, text);
        TextView close = Ui.button(a, "Fechar", true);
        actions(panel, close);
        Dialog dialog = create(a, panel, 620);
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        close.requestFocus();
    }

    /** Pergunta com dois botões; o foco começa em `no`, que não muda nada. */
    static Dialog confirm(Activity a, String title, String text, String no, String yes, Runnable onYes) {
        LinearLayout panel = panel(a, title, text);
        TextView stay = Ui.button(a, no, true), go = Ui.button(a, yes, false);
        actions(panel, stay, go);
        Dialog dialog = create(a, panel, 400);
        stay.setOnClickListener(v -> dialog.dismiss());
        go.setOnClickListener(v -> { dialog.dismiss(); onYes.run(); });
        dialog.show();
        stay.requestFocus();
        return dialog;
    }
}
