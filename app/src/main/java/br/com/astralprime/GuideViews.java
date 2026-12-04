package br.com.astralprime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.ViewGroup;

/** Peças da grade de programação: régua de horários, linha do "agora" e linha de programas. */
final class GuideViews {
    private GuideViews() { }

    static final long SLOT = 30 * 60 * 1000L;
    static final long SPAN = 3 * 60 * 60 * 1000L; // janela visível: 3 horas

    /** Início da janela: meia hora antes do bloco de 30 min atual (ex.: 20:47 → 20:00). */
    static long windowStart(long now) { return (now / SLOT) * SLOT - SLOT; }

    /** Régua com os horários a cada 30 minutos. */
    static final class Ruler extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        long start;
        Ruler(Context c) {
            super(c);
            p.setColor(Ui.MUTED);
            p.setTextSize(Ui.dp(c, 12));
            p.setTypeface(Ui.BOLD);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth();
            for (long t = start; t < start + SPAN; t += SLOT) {
                float x = (t - start) / (float) SPAN * w;
                c.drawText(Epg.hhmm(t), x + Ui.dp(getContext(), 4), getHeight() * 0.7f, p);
            }
        }
    }

    /** Linha vertical vermelha no horário atual, com o ponto no topo. */
    static final class NowLine extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        long start;
        NowLine(Context c) { super(c); p.setColor(Ui.LIVE); }
        @Override protected void onDraw(Canvas c) {
            long now = System.currentTimeMillis();
            if (now < start || now > start + SPAN) return;
            float x = (now - start) / (float) SPAN * getWidth();
            float r = Ui.dp(getContext(), 5);
            c.drawRect(x - Ui.dp(getContext(), 1), r, x + Ui.dp(getContext(), 1), getHeight(), p);
            c.drawCircle(x, r, r, p);
        }
    }

    /**
     * Linha de programas: posiciona cada bloco pelo horário (início/fim) dentro da janela.
     * Os filhos devem ter tag {@code long[]{start, end}}.
     */
    static final class ProgramRow extends ViewGroup {
        long start;
        int gap;
        ProgramRow(Context c) { super(c); gap = Ui.dp(c, 4); setClipChildren(false); }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int[] x = span(v, w);
                v.measure(MeasureSpec.makeMeasureSpec(Math.max(0, x[1] - x[0]), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(w, h);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int[] x = span(v, w);
                v.layout(x[0], 0, x[1], b - t);
            }
        }

        private int[] span(View v, int w) {
            long[] tt = (long[]) v.getTag();
            long s = Math.max(tt[0], start), e = Math.min(tt[1], start + SPAN);
            int x0 = (int) ((s - start) / (double) SPAN * w);
            int x1 = (int) ((e - start) / (double) SPAN * w) - gap;
            if (x1 < x0 + Ui.dp(getContext(), 8)) x1 = x0 + Ui.dp(getContext(), 8);
            return new int[]{x0, Math.min(x1, w)};
        }
    }
}
