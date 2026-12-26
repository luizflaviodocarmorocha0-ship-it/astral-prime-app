package br.com.astralprime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Linha do tempo do filme: o ponto atual, a barra e a duração. Com o controle, esquerda e direita escolhem
 * o ponto e OK confirma; com o dedo, é só tocar ou arrastar. Sem `onSeek`, só mostra.
 */
final class SeekLine extends LinearLayout {

    interface OnSeek {
        /** Ponto em escolha com o dedo, de 0 (começo) a 1 (fim). */
        void choose(float fraction);
        /** Fim da escolha: vai para o ponto ou desiste. */
        void finish(boolean go);
    }

    private final OnSeek onSeek;
    private final TextView now, total;
    private final Track track;

    SeekLine(Context c, OnSeek onSeek) {
        super(c);
        this.onSeek = onSeek;
        setContentDescription("Linha do tempo");
        if (onSeek != null) {
            setFocusable(true);
            setOnClickListener(v -> onSeek.finish(true));
        }
        now = time(c, Ui.TEXT, Gravity.START);
        track = new Track(c);
        total = time(c, Ui.SOFT, Gravity.END);
        addView(now, Ui.lp(Ui.WRAP, Ui.MATCH));
        addView(track, Ui.lp(0, Ui.MATCH, 1f));
        addView(total, Ui.lp(Ui.WRAP, Ui.MATCH));
    }

    private static TextView time(Context c, int color, int side) {
        TextView t = Ui.text(c, "", 13.5f, color, Ui.BOLD);
        t.setMinWidth(Ui.dp(c, 46)); // a barra não anda quando os algarismos mudam de largura
        t.setGravity(side | Gravity.CENTER_VERTICAL);
        return t;
    }

    /** "1:02:33" ou "04:10" */
    static String clock(long millis) {
        long s = Math.max(0, millis / 1000);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }

    void show(long position, long duration, boolean choosing) {
        write(now, clock(position));
        now.setTextColor(choosing ? Ui.GOLD : Ui.TEXT);
        write(total, clock(duration));
        track.set(position / (float) duration);
    }

    private static void write(TextView view, String text) { if (!text.contentEquals(view.getText())) view.setText(text); }

    @Override protected void onFocusChanged(boolean focused, int direction, Rect from) {
        super.onFocusChanged(focused, direction, from);
        track.invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (onSeek == null) return false;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) onSeek.choose(track.fraction(e.getX() - track.getLeft()));
        else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) onSeek.finish(action == MotionEvent.ACTION_UP);
        return true;
    }

    /** A barra: mais grossa e com anel branco no foco. */
    private final class Track extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Shader gold;
        private float fraction;

        Track(Context c) { super(c); }

        private float inset() { return Ui.dp(getContext(), 14); }

        void set(float value) {
            fraction = Math.max(0, Math.min(1, value));
            invalidate();
        }

        float fraction(float x) { return Math.max(0, Math.min(1, (x - inset()) / Math.max(1, getWidth() - 2 * inset()))); }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            gold = new LinearGradient(inset(), 0, w - inset(), 0, 0xFFFFE5A6, Ui.GOLD, Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas canvas) {
            boolean focused = SeekLine.this.isFocused();
            float middle = getHeight() / 2f, half = Ui.dp(getContext(), focused ? 4 : 2.5f), left = inset(), right = getWidth() - inset();
            float at = left + (right - left) * fraction;
            paint.setShader(null);
            paint.setColor(0x3DFFFFFF);
            canvas.drawRoundRect(left, middle - half, right, middle + half, half, half, paint);
            paint.setColor(Ui.GOLD);
            paint.setShader(gold);
            canvas.drawRoundRect(left, middle - half, at, middle + half, half, half, paint);
            paint.setShader(null);
            if (focused) {
                paint.setColor(Ui.TEXT);
                canvas.drawCircle(at, middle, Ui.dp(getContext(), 12), paint);
                paint.setColor(Ui.GOLD);
            }
            canvas.drawCircle(at, middle, Ui.dp(getContext(), focused ? 8 : 7), paint);
        }
    }
}
