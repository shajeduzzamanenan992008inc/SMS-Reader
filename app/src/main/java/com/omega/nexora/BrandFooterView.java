package com.omega.nexora;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;

/** Draws the (encrypted) credit line itself. There is no text in the XML to edit. */
public class BrandFooterView extends View {
    private final float d;
    private final Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bold = new Paint(Paint.ANTI_ALIAS_FLAG);
    private volatile boolean drawnOk = false;

    public BrandFooterView(Context ctx) { this(ctx, null); }

    public BrandFooterView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        d = getResources().getDisplayMetrics().density;
        soft.setTextSize(12 * d);
        soft.setColor(ContextCompat.getColor(ctx, R.color.nx_text_muted));
        bold.setTextSize(13 * d);
        bold.setFakeBoldText(true);
        bold.setColor(ContextCompat.getColor(ctx, R.color.nx_primary_cyan));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (int) (34 * d));
    }

    /** true only if the real credit line was drawn and the view is fully visible. */
    public boolean isIntact() {
        return drawnOk && getVisibility() == VISIBLE && getAlpha() >= 0.99f && getWidth() > 0 && getHeight() > 0;
    }

    @Override
    protected void onDraw(Canvas c) {
        String t = Brand.text(getContext());
        if (t == null) { drawnOk = false; return; }
        Context ctx = getContext();
        soft.setTypeface(NexoraTypography.resolveUiTypeface(ctx, t, false));
        bold.setTypeface(NexoraTypography.resolveUiTypeface(ctx, t, true));
        boolean safeLatin = NexoraTypography.isLatinLocale(ctx)
                && NexoraTypography.canRenderCleanly(soft.getTypeface(), t);
        soft.setLetterSpacing(0f);
        bold.setLetterSpacing(0f);
        bold.setFakeBoldText(!safeLatin);
        soft.setColor(ContextCompat.getColor(ctx, R.color.nx_text_muted));
        bold.setColor(ContextCompat.getColor(ctx, R.color.nx_primary_cyan));
        int i = t.lastIndexOf(' ') + 1;
        String left = t.substring(0, i);
        String right = t.substring(i);
        float total = soft.measureText(left) + bold.measureText(right);
        float x = (getWidth() - total) / 2f;
        float y = getHeight() / 2f + 5 * d;
        c.drawText(left, x, y, soft);
        c.drawText(right, x + soft.measureText(left), y, bold);
        drawnOk = true;
    }
}
