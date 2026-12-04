package br.com.astralprime;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ImageView;

/** Imagem com proporção fixa de pôster (2:3), sem depender do tamanho do bitmap. */
public class AspectImageView extends ImageView {
    public AspectImageView(Context c) { super(c); }
    public AspectImageView(Context c, AttributeSet a) { super(c, a); }
    public AspectImageView(Context c, AttributeSet a, int s) { super(c, a, s); }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int h = Math.round(w * 1.5f);
        setMeasuredDimension(w, h);
    }
}
