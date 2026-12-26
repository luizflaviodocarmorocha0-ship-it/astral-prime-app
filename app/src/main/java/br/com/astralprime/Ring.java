package br.com.astralprime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Anel do tempo que resta: os dias da assinatura no Perfil e o relógio do teste no menu. */
final class Ring extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG), big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private float left;
    private String value = "";
    private String[] label = {};

    /** {@code stroke}: grossura do anel, em dp. */
    Ring(Context c, float stroke) {
        super(c);
        float width = Ui.dp(c, stroke);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(width);
        track.setColor(0xFF2E2A52);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(width);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(Ui.GOLD);
        big.setColor(Ui.TEXT);
        big.setTypeface(Ui.face(c, Ui.HEAVY));
        big.setTextAlign(Paint.Align.CENTER);
        small.setColor(Ui.MUTED);
        small.setTypeface(Ui.face(c, Ui.MEDIUM));
        small.setTextAlign(Paint.Align.CENTER);
        small.setTextSize(Ui.dp(c, 10));
    }

    /** {@code left}: de 0 a 1; {@code label}: uma linha por palavra, embaixo do valor. */
    void set(float left, String value, String label, int color) {
        this.left = left;
        this.value = value;
        this.label = label.isEmpty() ? new String[0] : label.split(" ");
        arc.setColor(color);
        setContentDescription((value + " " + label).trim());
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight()), width = arc.getStrokeWidth(), half = (size - width) / 2, x = getWidth() / 2f, y = getHeight() / 2f;
        box.set(x - half, y - half, x + half, y + half);
        canvas.drawArc(box, 0, 360, false, track);
        if (left > 0) canvas.drawArc(box, -90, Math.max(4f, 360 * left), false, arc);
        if (value.isEmpty()) return;
        // "2927" precisa caber no vão do anel.
        big.setTextSize(Ui.dp(getContext(), 27));
        big.setTextSize(big.getTextSize() * Math.min(1f, (size - 2 * width) * .84f / big.measureText(value)));
        float letter = big.getTextSize() * .72f, line = small.getTextSize() * 1.1f, base = y + (letter - line * label.length) / 2;
        canvas.drawText(value, x, base, big);
        for (int i = 0; i < label.length; i++) canvas.drawText(label[i], x, base + line * (i + 1.15f), small);
    }
}
