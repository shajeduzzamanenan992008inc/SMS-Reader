package com.omega.nexora;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

public class RingView extends View {
    private int percent = 0;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public RingView(Context ctx) { this(ctx, null); }

    public RingView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        float d = getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(11 * d);
        track.setColor(Color.parseColor("#40FFFFFF"));
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(11 * d);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(Color.parseColor("#FFFFFF"));
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTextSize(20 * d);
        txt.setFakeBoldText(true);
        txt.setColor(Color.parseColor("#FFFFFF"));
    }

    public void setPercent(int v) {
        percent = Math.max(0, Math.min(100, v));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float pad = track.getStrokeWidth() / 2;
        rect.set(pad, pad, getWidth() - pad, getHeight() - pad);
        c.drawArc(rect, 0f, 360f, false, track);
        if (percent > 0) c.drawArc(rect, -90f, 360f * percent / 100f, false, arc);
        c.drawText(Ui.percent(getContext(), percent), getWidth() / 2f, getHeight() / 2f + txt.getTextSize() / 3f, txt);
    }
}
