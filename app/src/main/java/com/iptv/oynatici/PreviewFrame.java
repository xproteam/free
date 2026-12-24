package com.iptv.oynatici;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/** Genişliğine göre 16:9 yükseklik alan çerçeve (köşedeki önizleme oynatıcı için). */
public class PreviewFrame extends FrameLayout {

    public PreviewFrame(Context context) {
        super(context);
    }

    public PreviewFrame(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public PreviewFrame(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = (int) (w * 9f / 16f);
        super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }
}
