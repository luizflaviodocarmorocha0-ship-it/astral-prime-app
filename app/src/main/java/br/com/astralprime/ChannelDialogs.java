package br.com.astralprime;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Janelas da tela de canais: versões do canal, organizar canais, região e PIN adulto. */
public final class ChannelDialogs {
    private ChannelDialogs() { }

    public interface OnPlay { void play(Item version); }

    private static Dialog dialog(Activity a, View content, int widthDp, boolean full) {
        Dialog d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout scrim = new FrameLayout(a);
        scrim.setBackgroundColor(0xCC05040E);
        FrameLayout.LayoutParams p = Ui.flp(widthDp > 0 ? Ui.dp(a, widthDp) : Ui.MATCH, full ? Ui.MATCH : Ui.WRAP, Gravity.CENTER);
        if (full) { p.setMargins(Ui.dp(a, 60), Ui.dp(a, 30), Ui.dp(a, 60), Ui.dp(a, 30)); }
        scrim.addView(content, p);
        d.setContentView(scrim);
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new ColorDrawable(0));
        return d;
    }

    private static LinearLayout panel(Activity a) {
        LinearLayout panel = Ui.column(a);
        int p = Ui.dp(a, 22);
        panel.setPadding(p, p, p, Ui.dp(a, 18));
        panel.setBackground(Ui.round(0xFF141130, Ui.dp(a, 18), 0xFF3A3470, Ui.dp(a, 1)));
        return panel;
    }

    private static TextView option(Activity a, String left, String right, boolean selected) {
        TextView t = Ui.text(a, left, 14, Ui.TEXT, Ui.BOLD);
        float r = Ui.dp(a, 10);
        t.setBackground(Ui.states(Ui.round(0xFF2A2452, r, Ui.GOLD, Ui.dp(a, 3)), Ui.round(Ui.GOLD, r), Ui.round(0xFF1B1838, r, 0xFF2D2955, Ui.dp(a, 1))));
        t.setTextColor(Ui.textStates(Ui.TEXT, Ui.INK, Ui.TEXT));
        t.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), 0);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setFocusable(true);
        t.setClickable(true);
        t.setActivated(selected);
        if (right != null) t.setText(android.text.Html.fromHtml("<b>" + esc(left) + "</b>&nbsp;&nbsp;<small>" + esc(right) + "</small>"));
        return t;
    }

    private static String esc(String s) { return android.text.TextUtils.htmlEncode(s == null ? "" : s); }

    // ------------------------------------------------------------ versões do canal

    /** Emissora → região real → afiliada, com versões de qualidade agrupadas. */
    static void affiliates(Activity a, Channels.Channel ch, OnPlay onPlay) {
        java.util.Map<String, List<Channels.Variant>> regions = new java.util.LinkedHashMap<>();
        for (Channels.Variant variant : ch.variants) {
            String uf = variant.uf == null ? "" : variant.uf;
            List<Channels.Variant> entries = regions.get(uf);
            if (entries == null) {
                entries = new ArrayList<>();
                regions.put(uf, entries);
            }
            entries.add(variant);
        }
        List<String> states = new ArrayList<>(regions.keySet());
        java.util.Collections.sort(states, (left, right) -> Channels.regionLabel(left).compareTo(Channels.regionLabel(right)));
        String[] labels = new String[states.size()];
        for (int i = 0; i < states.size(); i++) labels[i] = Channels.regionLabel(states.get(i));
        new AlertDialog.Builder(a).setTitle(ch.name + " · Escolha a região")
                .setItems(labels, (dialog, index) -> {
                    String uf = states.get(index);
                    affiliateChannels(a, ch, uf, regions.get(uf), onPlay);
                }).show();
    }

    private static void affiliateChannels(Activity a, Channels.Channel ch, String uf,
                                          List<Channels.Variant> variants, OnPlay onPlay) {
        java.util.Map<String, Channels.Channel> matches = new java.util.LinkedHashMap<>();
        for (Channels.Variant variant : variants) {
            String name = Channels.cleanName(variant.item.name);
            String key = Channels.identity(variant.item.name)[0];
            Channels.Channel affiliate = matches.get(key);
            if (affiliate == null) {
                affiliate = new Channels.Channel(ch.key, name, ch.bucket, true);
                affiliate.logo = ch.logo;
                affiliate.number = ch.number;
                matches.put(key, affiliate);
            }
            affiliate.variants.add(variant);
        }
        List<Channels.Channel> channels = new ArrayList<>(matches.values());
        java.util.Collections.sort(channels, (left, right) -> left.name.compareToIgnoreCase(right.name));
        Channels.Prefs prefs = Channels.prefs(a);
        String preferred = prefs.channelQuality(ch.key);
        if (preferred == null) preferred = prefs.quality();
        final String quality = preferred;
        String[] names = new String[channels.size()];
        for (int i = 0; i < channels.size(); i++) {
            Channels.Channel entry = channels.get(i);
            String tag = Channels.pick(entry, uf, quality).quality;
            names[i] = entry.name + (tag.isEmpty() ? "" : " · " + tag);
        }
        new AlertDialog.Builder(a).setTitle(ch.name + " · " + Channels.regionLabel(uf))
                .setItems(names, (dialog, index) -> {
                    Channels.Channel entry = channels.get(index);
                    Item selected = Channels.asItem(entry, Channels.pick(entry, uf, quality));
                    onPlay.play(selected);
                }).setNegativeButton("Regiões", (dialog, index) -> affiliates(a, ch, onPlay)).show();
    }

    /** Região e qualidade num só lugar; escolher uma qualidade já toca o canal. */
    public static void versions(Activity a, Channels.Channel ch, Runnable changed, OnPlay onPlay) {
        LinearLayout panel = panel(a);
        Channels.Prefs prefs = Channels.prefs(a);
        final String[] region = {Channels.region(a)};
        final boolean[] remember = {true};

        LinearLayout head = Ui.row(a);
        FrameLayout tile = new FrameLayout(a);
        int color = Channels.bucket(ch.bucket).color;
        tile.setBackground(Ui.round(ChannelCard.darker(color), Ui.dp(a, 10)));
        TextView ini = Ui.text(a, Logos.initials(ch.name), 16, color, Ui.DISPLAY);
        ini.setGravity(Gravity.CENTER);
        tile.addView(ini, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
        if (ch.logo != null) {
            ImageView img = new ImageView(a);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int ip = Ui.dp(a, 6);
            img.setPadding(ip, ip, ip, ip);
            tile.addView(img, Ui.flp(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
            ImageLoader.load(img, ch.logo, Ui.dp(a, 64), android.R.color.transparent, true);
        }
        head.addView(tile, Ui.lp(Ui.dp(a, 64), Ui.dp(a, 52)));
        LinearLayout ht = Ui.column(a);
        ht.addView(Ui.display(a, ch.name, 26));
        TextView now = Ui.text(a, "Canal " + ch.number, 12, Ui.MUTED, Ui.MEDIUM);
        ht.addView(now);
        LinearLayout.LayoutParams htp = Ui.lp(0, Ui.WRAP, 1f);
        htp.leftMargin = Ui.dp(a, 14);
        head.addView(ht, htp);
        panel.addView(head);
        String firstId = Channels.pick(a, ch).item.id;
        Epg.load(firstId, (id, programs) -> {
            Epg.Program p = Epg.now(programs, System.currentTimeMillis());
            if (p != null) now.setText("Canal " + ch.number + " · Agora: " + p.title + " · " + Epg.hhmm(p.start) + "–" + Epg.hhmm(p.end));
        });

        LinearLayout regionRow = null;
        if (ch.broadcaster && ch.regions().size() > 1) {
            TextView rk = Ui.kicker(a, "Região");
            rk.setTextColor(Ui.MUTED);
            panel.addView(rk);
            Ui.margins(rk, 0, Ui.dp(a, 18), 0, Ui.dp(a, 8));
            FlowRow chips = new FlowRow(a);
            regionRow = chips;
            panel.addView(chips, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        TextView qk = Ui.kicker(a, "Qualidade");
        qk.setTextColor(Ui.MUTED);
        panel.addView(qk);
        Ui.margins(qk, 0, Ui.dp(a, 18), 0, Ui.dp(a, 8));
        LinearLayout qualities = Ui.column(a);
        panel.addView(qualities, Ui.lp(Ui.MATCH, Ui.WRAP));

        LinearLayout foot = Ui.row(a);
        TextView toggle = Ui.text(a, "", 13, Ui.TEXT, Ui.MEDIUM);
        toggle.setFocusable(true);
        toggle.setClickable(true);
        toggle.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8));
        toggle.setBackground(Ui.states(Ui.round(0xFF2A2452, Ui.dp(a, 8), Ui.GOLD, Ui.dp(a, 2)), null, Ui.round(0x00000000, Ui.dp(a, 8))));
        Runnable paintToggle = () -> toggle.setText((remember[0] ? "◉  " : "○  ") + "Lembrar para este canal");
        paintToggle.run();
        toggle.setOnClickListener(v -> { remember[0] = !remember[0]; paintToggle.run(); });
        foot.addView(toggle, Ui.lp(0, Ui.WRAP, 1f));
        foot.addView(Ui.text(a, "VOLTAR fechar", 11, Ui.MUTED, Ui.BOLD));
        panel.addView(foot, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(foot, 0, Ui.dp(a, 14), 0, 0);

        Dialog d = dialog(a, panel, 480, false);
        final LinearLayout regions = regionRow;
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            if (regions != null) {
                regions.removeAllViews();
                for (String uf : ch.regions()) {
                    TextView chip = Ui.chip(a, Channels.regionLabel(uf) + (Channels.eq(uf.isEmpty() ? null : uf, region[0]) ? " ✓" : ""));
                    chip.setActivated(Channels.eq(uf.isEmpty() ? null : uf, region[0]));
                    chip.setOnClickListener(v -> {
                        region[0] = uf;
                        prefs.setRegion(uf);
                        fill[0].run();
                        if (changed != null) changed.run();
                    });
                    regions.addView(chip);
                }
            }
            qualities.removeAllViews();
            String remembered = prefs.channelQuality(ch.key);
            String chosen = remembered != null ? remembered : "auto";
            List<String> qs = new ArrayList<>();
            qs.add("auto");
            qs.addAll(ch.qualities(region[0]));
            for (String q : qs) {
                boolean auto = "auto".equals(q);
                TextView o = option(a, auto ? "Automática" : q, auto ? "Escolhe a melhor para sua internet · Recomendado"
                        : Channels.qualityLabel(q) + " · " + Channels.bandwidth(q), q.equals(chosen));
                LinearLayout.LayoutParams op = Ui.lp(Ui.MATCH, Ui.dp(a, 42));
                op.bottomMargin = Ui.dp(a, 6);
                o.setOnClickListener(v -> {
                    if (remember[0]) prefs.setChannelQuality(ch.key, auto ? null : q);
                    d.dismiss();
                    if (changed != null) changed.run();
                    Channels.Variant pick = Channels.pick(ch, region[0], q);
                    Item it = Channels.asItem(a, ch);
                    it.id = pick.item.id;
                    it.quality = pick.quality;
                    onPlay.play(it);
                });
                qualities.addView(o, op);
            }
        };
        fill[0].run();
        d.setOnShowListener(x -> { for (int i = 0; i < qualities.getChildCount(); i++) if (qualities.getChildAt(i).isActivated()) { qualities.getChildAt(i).requestFocus(); return; } qualities.getChildAt(0).requestFocus(); });
        d.show();
    }

    // ------------------------------------------------------------ organizar canais

    /** Preferências e ordem das categorias; ao fechar, a tela de canais é refeita. */
    public static void organize(Activity a, Channels.Lineup lineup, Runnable changed) {
        Channels.Prefs prefs = Channels.prefs(a);
        LinearLayout panel = panel(a);
        panel.addView(Ui.display(a, "Organizar canais", 34));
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
        scroll.addView(cols);
        panel.addView(scroll, Ui.lp(Ui.MATCH, 0, 1f));
        Dialog d = dialog(a, panel, 0, true);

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
                int i = java.util.Arrays.asList(order).indexOf(q);
                prefs.setQuality(order[(i + 1) % order.length]);
                dirty[0] = true; paint[0].run();
            });
            setting(a, left, 2, "Agrupar versões do mesmo canal", "SD, HD, FHD e 4K num só cartão", prefs.group() ? "Ligado" : "Desligado", v -> { prefs.setGroup(!prefs.group()); Channels.invalidate(); dirty[0] = true; paint[0].run(); });
            setting(a, left, 3, "Mostrar canais adultos", "Exige PIN de 4 dígitos", prefs.showAdult() ? "Ligado" : "Desligado", v -> { prefs.setShowAdult(!prefs.showAdult()); dirty[0] = true; paint[0].run(); });
            setting(a, left, 4, "Abrir no último canal assistido", "Ao entrar em Canais", prefs.openLast() ? "Ligado" : "Desligado", v -> { prefs.setOpenLast(!prefs.openLast()); paint[0].run(); });
            if (focusedTag >= 0 && focusedTag < 100) for (int i = 0; i < left.getChildCount(); i++) if (Integer.valueOf(focusedTag).equals(left.getChildAt(i).getTag())) left.getChildAt(i).requestFocus();
        };
        paint[0].run();

        TextView ok = Ui.kicker(a, "Ordem das categorias");
        ok.setTextColor(Ui.MUTED);
        right.addView(ok);
        Ui.margins(ok, 0, 0, 0, Ui.dp(a, 8));
        LinearLayout orderList = Ui.column(a);
        right.addView(orderList, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView hint = Ui.text(a, "OK pega a categoria · ▲▼ move · OK solta", 11, Ui.MUTED, Ui.MEDIUM);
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
                TextView row = option(a, (i + 1) + "    " + b.label + (held[0] == i ? "    ▲▼" : ""), null, held[0] == i);
                row.setTag(100 + i);
                LinearLayout.LayoutParams rp = Ui.lp(Ui.MATCH, Ui.dp(a, 36));
                rp.bottomMargin = Ui.dp(a, 5);
                row.setOnClickListener(v -> {
                    held[0] = held[0] == idx ? -1 : idx;
                    if (held[0] < 0) { prefs.setOrder(order); dirty[0] = true; }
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
        String[] labels = new String[ufs.size()];
        String current = Channels.effectiveRegion(a, lineup);
        int checked = 0;
        for (int i = 0; i < ufs.size(); i++) {
            labels[i] = Channels.regionLabel(ufs.get(i));
            if (ufs.get(i).equals(current == null ? "" : current)) checked = i;
        }
        new AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Região dos canais abertos")
                .setSingleChoiceItems(labels, checked, (dlg, which) -> {
                    Channels.prefs(a).setRegion(ufs.get(which));
                    dlg.dismiss();
                    if (after != null) after.run();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    public static void pin(Activity a, Runnable ok) {
        ParentalPin.unlock(a, ok);
    }

    /** Linha que quebra os chips quando não cabem (regiões). */
    static final class FlowRow extends LinearLayout {
        FlowRow(Activity a) { super(a); setOrientation(HORIZONTAL); }
        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int max = MeasureSpec.getSize(widthSpec);
            int x = 0, y = 0, rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                measureChild(c, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                LayoutParams lp = (LayoutParams) c.getLayoutParams();
                int w = c.getMeasuredWidth() + lp.rightMargin;
                if (x + w > max && x > 0) { x = 0; y += rowH + Ui.dp(getContext(), 8); rowH = 0; }
                x += w;
                rowH = Math.max(rowH, c.getMeasuredHeight());
            }
            setMeasuredDimension(max, y + rowH);
        }
        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int max = r - l, x = 0, y = 0, rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                LayoutParams lp = (LayoutParams) c.getLayoutParams();
                int w = c.getMeasuredWidth();
                if (x + w + lp.rightMargin > max && x > 0) { x = 0; y += rowH + Ui.dp(getContext(), 8); rowH = 0; }
                c.layout(x, y, x + w, y + c.getMeasuredHeight());
                x += w + lp.rightMargin;
                rowH = Math.max(rowH, c.getMeasuredHeight());
            }
        }
    }
}
