package br.com.astralprime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Número gigante vazado atrás da capa do Top 10 (proporções do desenho: capa 216, número 208, traço 9). */
final class RankView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int poster, fill;
    private int stroke;
    private String text = "";

    RankView(Context c, int posterHeight, int stroke, int fill) {
        super(c);
        this.poster = posterHeight; this.stroke = stroke; this.fill = fill;
        paint.setTypeface(Ui.face(c, Ui.HEAVY));
        paint.setTextSize(posterHeight * .963f);
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setStrokeWidth(Math.max(2f, posterHeight * .042f));
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setLetterSpacing(-.06f);
    }

    void setText(String t) { if (!text.equals(t)) { text = t; invalidate(); } }
    void setStroke(int color) { if (stroke != color) { stroke = color; invalidate(); } }

    @Override protected void onDraw(Canvas canvas) {
        float x = getWidth() - poster * .03f, y = poster * .985f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(stroke);
        canvas.drawText(text, x, y, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        canvas.drawText(text, x, y, paint);
    }
}
