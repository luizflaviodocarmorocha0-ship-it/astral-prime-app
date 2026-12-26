package br.com.astralprime;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Nome do título em destaque: escrito, com o subtítulo numa linha menor, até o logo oficial chegar.
 * Sem logo, ou se ele falhar, fica o nome.
 */
final class TitleArt extends LinearLayout {
    private final TextView title, second;
    private final ImageView logo;
    private float boxWidth, boxHeight;
    private float[] sizes;
    private int step;

    TitleArt(Context c) {
        super(c);
        setOrientation(VERTICAL);
        logo = new ImageView(c);
        logo.setScaleType(ImageView.ScaleType.FIT_XY); // a proporção já vem na medida
        logo.setVisibility(GONE);
        addView(logo, Ui.lp(Ui.WRAP, Ui.WRAP));
        title = Ui.heading(c, "", 48);
        title.setMaxLines(2);
        addView(title, Ui.lp(Ui.MATCH, Ui.WRAP));
        second = Ui.text(c, "", 18, Ui.SOFT, Ui.HEAVY);
        second.setSingleLine(true);
        second.setEllipsize(TextUtils.TruncateAt.END);
        addView(second, Ui.lp(Ui.MATCH, Ui.WRAP));
        Ui.margins(second, 0, Ui.dp(c, 2), 0, 0);
    }

    /** Caixa do logo e os tamanhos da letra em dp, do nome curto ao mais comprido. */
    void measures(float logoWidth, float logoHeight, float... letters) {
        boxWidth = logoWidth;
        boxHeight = logoHeight;
        sizes = letters;
        size();
    }

    void show(String name, String subtitle) {
        ImageLoader.load(logo, null, 0, android.R.color.transparent, true); // larga o logo anterior
        title.setText(name);
        second.setText(subtitle);
        setContentDescription(subtitle.isEmpty() ? name : name + ": " + subtitle);
        written(true);
        reset();
    }

    /** Volta ao tamanho que combina com o comprimento do nome. */
    void reset() {
        int length = title.length();
        step = length > 34 ? 2 : length > 19 ? 1 : 0;
        size();
    }

    /** Diminui um passo; false quando já está no menor. */
    boolean smaller() {
        if (step >= sizes.length - 1) return false;
        step++;
        size();
        return true;
    }

    private void size() {
        float letter = sizes[Math.min(step, sizes.length - 1)];
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dp(getContext(), letter));
        int slack = Ui.slack(getContext(), letter);
        Ui.margins(title, 0, -slack, 0, -slack);
    }

    private void written(boolean on) {
        logo.setVisibility(on ? GONE : VISIBLE);
        title.setVisibility(on ? VISIBLE : GONE);
        second.setVisibility(on && second.length() > 0 ? VISIBLE : GONE);
    }

    /** Troca o nome pelo logo quando a imagem chega. */
    void logo(String url) {
        if (url.isEmpty()) return;
        int width = Ui.dp(getContext(), boxWidth), height = Ui.dp(getContext(), boxHeight);
        ImageLoader.load(logo, url, width, android.R.color.transparent, true, image -> {
            float scale = Math.min(width / (float) image.getWidth(), height / (float) image.getHeight());
            ViewGroup.LayoutParams size = logo.getLayoutParams();
            size.width = Math.round(image.getWidth() * scale);
            size.height = Math.round(image.getHeight() * scale);
            logo.setLayoutParams(size);
            if (dark(image)) logo.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN); else logo.clearColorFilter();
            written(false);
        });
    }

    /** Logo quase preto some no fundo escuro: mede o brilho do que não é transparente. */
    private static boolean dark(Bitmap image) {
        double sum = 0;
        int count = 0;
        for (int y = 0; y < 24; y++) for (int x = 0; x < 48; x++) {
            int color = image.getPixel(x * (image.getWidth() - 1) / 47, y * (image.getHeight() - 1) / 23);
            if (Color.alpha(color) <= 120) continue;
            sum += Color.red(color) * .3 + Color.green(color) * .59 + Color.blue(color) * .11;
            count++;
        }
        return count > 0 && sum / count < 60;
    }
}
