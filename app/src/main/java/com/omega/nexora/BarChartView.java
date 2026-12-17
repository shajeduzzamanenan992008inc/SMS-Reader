package com.omega.nexora;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

public class BarChartView extends View {
    private int[] values = new int[7];
    private String[] labels = new String[]{"", "", "", "", "", "", ""};
    private final float d;
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lab = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);

    public BarChartView(Context ctx) { this(ctx, null); }

    public BarChartView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        d = getResources().getDisplayMetrics().density;
        lab.setTextAlign(Paint.Align.CENTER);
        lab.setTextSize(13 * d);
        lab.setColor(Color.parseColor("#8AA0C0"));
        num.setTextAlign(Paint.Align.CENTER);
        num.setTextSize(12 * d);
        num.setFakeBoldText(true);
        num.setColor(Color.parseColor("#22D3EE"));
    }

    public void setData(int[] v, String[] l) {
        values = v;
        labels = l;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        int n = values.length;
        float w = getWidth(), h = getHeight();
        float labelH = 30 * d, topSpace = 20 * d, minBar = 9 * d;
        float maxBar = h - labelH - topSpace;
        float slot = w / n;
        float bw = slot * 0.42f;
        int maxV = 1;
        for (int v : values) maxV = Math.max(maxV, v);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        Context ctx = getContext();
        for (int i = 0; i < n; i++) {
            int drawIndex = rtl ? (n - 1 - i) : i;
            float cx = slot * drawIndex + slot / 2;
            float bh = minBar + (maxBar - minBar) * values[i] / maxV;
            float bottom = h - labelH;
            float top = bottom - bh;
            bar.setColor(Color.parseColor(i == n - 1 ? "#22D3EE" : "#1E3A5F"));
            float r = Math.min(bw / 2, bh / 2);
            c.drawRoundRect(cx - bw / 2, top, cx + bw / 2, bottom, r, r, bar);
            if (values[i] > 0) c.drawText(Ui.count(ctx, values[i]), cx, top - 6 * d, num);
            String l = i < labels.length ? labels[i] : "";
            c.drawText(l, cx, h - 6 * d, lab);
        }
    }
}
