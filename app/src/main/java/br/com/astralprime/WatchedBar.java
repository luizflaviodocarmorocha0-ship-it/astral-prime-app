package br.com.astralprime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Faixa dourada com o quanto já foi assistido; some quando ainda não começou. */
final class WatchedBar extends View {
    private final Paint paint = new Paint();
    private float fraction;

    WatchedBar(Context c) { super(c); }

    void show(float watched) {
        fraction = watched;
        setVisibility(watched > 0 ? VISIBLE : GONE);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        paint.setColor(0x55FFFFFF);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        paint.setColor(Ui.GOLD);
        canvas.drawRect(0, 0, getWidth() * fraction, getHeight(), paint);
    }
}
