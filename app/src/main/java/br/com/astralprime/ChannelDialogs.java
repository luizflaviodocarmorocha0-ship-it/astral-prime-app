package br.com.astralprime;

import android.app.Activity;
import android.app.Dialog;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Janelas da tela de canais: versões do canal, organizar canais, região e PIN adulto. */
public final class ChannelDialogs {
    private ChannelDialogs() { }

    interface OnVersion { void play(Channels.Variant version); }

    /** Favorito e cada versão do canal na mesma janela: nem todo controle tem a tecla de menu. */
    static void versions(Activity a, Channels.Channel ch, List<Channels.Variant> versions, String playing, Runnable favorite, OnVersion onPick) {
        List<String> labels = Channels.versionNames(versions);
        int now = -1;
        for (int i = 0; i < versions.size(); i++) if (versions.get(i).item.id.equals(playing)) now = i + 1;
        labels.add(0, Channels.isFavorite(a, ch) ? "Remover dos favoritos" : "Adicionar aos favoritos");
        String place = Channels.placeLabel(versions.get(0));
        Dialogs.choose(a, "Versões do canal", place.isEmpty() ? ch.name : ch.name + " · " + place, labels,
                index -> { if (index == 0) favorite.run(); else onPick.play(versions.get(index - 1)); }, now);
    }

    // ------------------------------------------------------------ organizar canais

    /** Preferências e ordem das categorias; ao fechar, a tela de canais é refeita. */
    public static void organize(Activity a, Channels.Lineup lineup, Runnable changed) {
        Channels.Prefs prefs = Channels.prefs(a);
        LinearLayout panel = Dialogs.panel(a);
        panel.addView(Ui.heading(a, "Organizar canais", 27));
        TextView sub = Ui.text(a, "As mudanças valem para este aparelho.", 13, Ui.MUTED, Ui.MEDIUM);
        panel.addView(sub);
        Ui.margins(sub, 0, Ui.dp(a, 2), 0, Ui.dp(a, 16));

        LinearLayout cols = Ui.row(a);
        cols.setGravity(Gravity.TOP);
        LinearLayout left = Ui.column(a);
        LinearLayout right = Ui.column(a);
        cols.addView(left, Ui.lp(0, Ui.WRAP, 1.1f));
        View gap = new View(a);
        cols.addView(gap, Ui.lp(Ui.dp(a, 28), 1));
        cols.addView(right, Ui.lp(0, Ui.WRAP, 0.9f));
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.addView(cols);
        panel.addView(scroll, Ui.lp(Ui.MATCH, 0, 1f));
        Dialog d = Dialogs.create(a, panel, 0);

        final boolean[] dirty = {false};
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            View focused = d.getCurrentFocus();
            int focusedTag = focused != null && focused.getTag() instanceof Integer ? (Integer) focused.getTag() : -1;
            left.removeAllViews();
            String q = prefs.quality();
            setting(a, left, 0, "Região dos canais abertos", "Mostra primeiro as afiliadas da sua cidade", Channels.regionLabel(Channels.effectiveRegion(a, lineup)), v -> region(a, lineup, () -> { dirty[0] = true; paint[0].run(); }));
            setting(a, left, 1, "Qualidade padrão", "Usada quando o canal tem várias versões", "auto".equals(q) ? "Automática" : q, v -> {
                String[] order = {"auto", "4K", "FHD", "HD", "SD"};
                int i = Arrays.asList(order).indexOf(q);
                prefs.setQuality(order[(i + 1) % order.length]);
                dirty[0] = true; paint[0].run();
            });
            setting(a, left, 2, "Agrupar versões do mesmo canal", "SD, HD, FHD e 4K num só cartão", prefs.group() ? "Ligado" : "Desligado", v -> { prefs.setGroup(!prefs.group()); Channels.invalidate(); dirty[0] = true; paint[0].run(); });
            setting(a, left, 3, "Mostrar canais adultos", "Exige o PIN parental", prefs.showAdult() ? "Ligado" : "Desligado", v -> { prefs.setShowAdult(!prefs.showAdult()); Store.setAdultUnlocked(false); dirty[0] = true; paint[0].run(); });
            setting(a, left, 4, "Abrir no último canal assistido", "Ao entrar em TV ao vivo", prefs.openLast() ? "Ligado" : "Desligado", v -> { prefs.setOpenLast(!prefs.openLast()); paint[0].run(); });
            if (focusedTag >= 0 && focusedTag < 100) for (int i = 0; i < left.getChildCount(); i++) if (Integer.valueOf(focusedTag).equals(left.getChildAt(i).getTag())) left.getChildAt(i).requestFocus();
        };
        paint[0].run();

        TextView ok = Ui.kicker(a, "Ordem das categorias");
        ok.setTextColor(Ui.MUTED);
        right.addView(ok);
        Ui.margins(ok, 0, 0, 0, Ui.dp(a, 8));
        LinearLayout orderList = Ui.column(a);
        right.addView(orderList, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView hint = Ui.text(a, Ui.touch(a) ? "Toque em uma categoria e depois no lugar novo dela." : "OK pega a categoria, as setas movem e OK solta.", 11, Ui.MUTED, Ui.MEDIUM);
        right.addView(hint);
        Ui.margins(hint, 0, Ui.dp(a, 6), 0, 0);

        List<String> order = prefs.order();
        final int[] held = {-1};
        Runnable[] paintOrder = new Runnable[1];
        paintOrder[0] = () -> {
            orderList.removeAllViews();
            for (int i = 0; i < order.size(); i++) {
                final int idx = i;
                Channels.Bucket b = Channels.bucket(order.get(i));
                TextView row = Dialogs.option(a, (i + 1) + "    " + b.label + (held[0] == i ? "    movendo…" : ""), null, held[0] == i);
                row.setTag(100 + i);
                LinearLayout.LayoutParams rp = Ui.lp(Ui.MATCH, Ui.tap(a, 36));
                rp.bottomMargin = Ui.dp(a, 5);
                row.setOnClickListener(v -> {
                    if (held[0] < 0) held[0] = idx;
                    else { // solta aqui: com o controle ela já veio pelas setas; com o dedo, vem agora
                        order.add(idx, order.remove(held[0]));
                        held[0] = -1;
                        prefs.setOrder(order);
                        dirty[0] = true;
                    }
                    paintOrder[0].run();
                    orderList.getChildAt(idx).requestFocus();
                });
                row.setOnKeyListener((v, code, ev) -> {
                    if (held[0] != idx || ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                    int to = code == KeyEvent.KEYCODE_DPAD_UP ? idx - 1 : code == KeyEvent.KEYCODE_DPAD_DOWN ? idx + 1 : -2;
                    if (to == -2) return code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT;
                    if (to < 0 || to >= order.size()) return true;
                    String m = order.remove(idx);
                    order.add(to, m);
                    held[0] = to;
                    paintOrder[0].run();
                    orderList.getChildAt(to).requestFocus();
                    return true;
                });
                orderList.addView(row, rp);
            }
        };
        paintOrder[0].run();
        d.setOnDismissListener(x -> {
            if (held[0] >= 0) { prefs.setOrder(order); dirty[0] = true; }
            if (dirty[0] && changed != null) changed.run();
        });
        d.setOnShowListener(x -> left.getChildAt(0).requestFocus());
        d.show();
    }

    private static void setting(Activity a, LinearLayout parent, int tag, String title, String sub, String value, View.OnClickListener click) {
        LinearLayout row = Ui.row(a);
        row.setTag(tag);
        float r = Ui.dp(a, 10);
        row.setBackground(Ui.states(Ui.round(0xFF2A2452, r, Ui.GOLD, Ui.dp(a, 3)), null, Ui.round(0xFF1B1838, r, 0xFF2D2955, Ui.dp(a, 1))));
        row.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
        row.setFocusable(true);
        row.setClickable(true);
        LinearLayout col = Ui.column(a);
        col.addView(Ui.text(a, title, 14, Ui.TEXT, Ui.BOLD));
        TextView s = Ui.text(a, sub, 11, Ui.MUTED, Ui.MEDIUM);
        col.addView(s);
        Ui.margins(s, 0, Ui.dp(a, 3), 0, 0);
        row.addView(col, Ui.lp(0, Ui.WRAP, 1f));
        boolean on = "Ligado".equals(value);
        TextView v = Ui.text(a, value, 12, on ? Ui.INK : Ui.TEXT, Ui.BOLD);
        v.setBackground(Ui.round(on ? Ui.GOLD : 0xFF2E2A58, Ui.dp(a, 7)));
        v.setPadding(Ui.dp(a, 10), Ui.dp(a, 5), Ui.dp(a, 10), Ui.dp(a, 5));
        row.addView(v);
        row.setOnClickListener(click);
        LinearLayout.LayoutParams lp = Ui.lp(Ui.MATCH, Ui.WRAP);
        lp.bottomMargin = Ui.dp(a, 8);
        parent.addView(row, lp);
    }

    // ------------------------------------------------------------ região e PIN

    public static void region(Activity a, Channels.Lineup lineup, Runnable after) {
        List<String> ufs = new ArrayList<>(lineup.regions);
        ufs.add(0, "");
        List<String> labels = new ArrayList<>();
        for (String uf : ufs) labels.add(Channels.regionLabel(uf));
        String current = Channels.effectiveRegion(a, lineup);
        Dialogs.choose(a, "Região dos canais abertos", null, labels, index -> {
            Channels.prefs(a).setRegion(ufs.get(index));
            after.run();
        }, ufs.indexOf(current == null ? "" : current));
    }
}
