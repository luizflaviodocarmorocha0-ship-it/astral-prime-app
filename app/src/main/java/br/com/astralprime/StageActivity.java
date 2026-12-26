package br.com.astralprime;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

/** Base das telas deitadas: ocupa a tela inteira, sem as barras do aparelho, e ajuda o dedo a acertar os botões. */
abstract class StageActivity extends Activity {
    private final Rect box = new Rect();
    /** Quanto o toque atual anda para cair no botão ao lado, e a distância até ele. */
    private float shiftX, shiftY, reach;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Api.init(this);
        fullScreen();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) fullScreen(); // uma janela ou o teclado podem ter trazido as barras de volta
    }

    private void fullScreen() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            closeKeyboard(e.getX(), e.getY());
            shiftX = shiftY = 0;
            reach = 14 * getResources().getDisplayMetrics().density;
            aim(getWindow().getDecorView(), e.getX(), e.getY());
        }
        e.offsetLocation(shiftX, shiftY);
        return super.dispatchTouchEvent(e);
    }

    /** O desenho é de TV e encolhe no celular: tocar logo ao lado de um botão vale como tocar nele. */
    private void aim(View v, float x, float y) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v.isClickable() && v.getGlobalVisibleRect(box)) {
            float dx = Math.max(box.left + 1, Math.min(box.right - 2, x)) - x, dy = Math.max(box.top + 1, Math.min(box.bottom - 2, y)) - y;
            float distance = (float) Math.hypot(dx, dy);
            if (distance < reach) { reach = distance; shiftX = dx; shiftY = dy; }
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) aim(((ViewGroup) v).getChildAt(i), x, y);
    }

    /** Tocar fora do campo de texto recolhe o teclado, que no celular cobre metade da tela. */
    private void closeKeyboard(float x, float y) {
        View typing = getCurrentFocus();
        if (typing instanceof EditText && typing.getGlobalVisibleRect(box) && !box.contains((int) x, (int) y)) Ui.hideKeyboard(typing);
    }
}
