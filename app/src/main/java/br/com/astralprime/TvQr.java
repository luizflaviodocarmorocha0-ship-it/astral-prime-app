package br.com.astralprime;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.common.BitMatrix;

final class TvQr {
    private TvQr() {}

    static void show(Activity activity, String title, String url, String explanation) {
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        int margin = dp(activity, 18);
        panel.setPadding(margin, margin, margin, margin);
        try {
            int size = 360;
            BitMatrix data = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size);
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++)
                pixels[y * size + x] = data.get(x, y) ? Color.BLACK : Color.WHITE;
            ImageView qr = new ImageView(activity);
            qr.setImageBitmap(Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888));
            qr.setContentDescription("QR Code para abrir no celular");
            panel.addView(qr, dp(activity, 184), dp(activity, 184));
        } catch (Exception ignored) { /* O endereço manual fica visível. */ }
        TextView text = new TextView(activity);
        text.setText(explanation + "\n\n" + url);
        text.setTextSize(16);
        text.setGravity(Gravity.CENTER);
        panel.addView(text);
        new AlertDialog.Builder(activity).setTitle(title).setView(panel).setPositiveButton("Fechar", null).show();
    }

    static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
