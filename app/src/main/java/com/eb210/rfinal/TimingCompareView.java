package com.eb210.rfinal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/**
 * 語速對照圖：上排是標準發音、下排是使用者的錄音，同一條時間軸(都從開口那一刻算起)，
 * 實心色塊是發聲段落，紅色區塊是超過 0.25 秒的停頓，一眼看出「哪裡拖長、哪裡停住」。
 */
public class TimingCompareView extends View {

    private final Paint refPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint userPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pausePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private SpeechTiming ref;
    private SpeechTiming user;

    public TimingCompareView(Context context, AttributeSet attrs) {
        super(context, attrs);
        refPaint.setColor(Color.parseColor("#43A047"));
        userPaint.setColor(Color.parseColor("#1E88E5"));
        pausePaint.setColor(Color.argb(150, 229, 57, 53));
        trackPaint.setColor(Color.parseColor("#EEEEEE"));
        labelPaint.setColor(Color.BLACK);
        labelPaint.setTextSize(dp(13));
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    public void setData(SpeechTiming ref, SpeechTiming user) {
        this.ref = ref;
        this.user = user;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (ref == null || user == null) {
            return;
        }
        float labelW = dp(40);
        float left = labelW, right = getWidth() - dp(6);
        float rowH = dp(26);
        float gap = dp(16);
        float y1 = dp(8), y2 = y1 + rowH + gap;
        double scaleSec = Math.max(ref.totalSec(), user.totalSec()) * 1.05;

        drawRow(canvas, "標準", ref, refPaint, left, right, y1, rowH, scaleSec);
        drawRow(canvas, "你的", user, userPaint, left, right, y2, rowH, scaleSec);

        labelPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("0 秒", left, y2 + rowH + dp(16), labelPaint);
        labelPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(String.format("%.1f 秒", scaleSec), right, y2 + rowH + dp(16), labelPaint);
        labelPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawRow(Canvas canvas, String label, SpeechTiming t, Paint paint,
                         float left, float right, float y, float h, double scaleSec) {
        canvas.drawText(label, 0, y + h * 0.7f, labelPaint);
        canvas.drawRect(left, y, right, y + h, trackPaint);
        float w = right - left;
        for (double[] seg : t.segments) {
            float x0 = left + (float) ((seg[0] - t.startSec) / scaleSec * w);
            float x1 = left + (float) ((seg[1] - t.startSec) / scaleSec * w);
            canvas.drawRect(x0, y, x1, y + h, paint);
        }
        for (double[] p : t.pauses) {
            float x0 = left + (float) ((p[0] - t.startSec) / scaleSec * w);
            float x1 = left + (float) ((p[1] - t.startSec) / scaleSec * w);
            canvas.drawRect(x0, y, x1, y + h, pausePaint);
        }
    }
}
