package com.eb210.rfinal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/**
 * 純音測試結果圖表的共用底座：橫軸是頻率(對數刻度，125~8000Hz，跟聽力圖慣例一樣每個八度
 * 等距)，縱軸是 dB。子類別只要決定縱軸範圍/方向，再畫自己的資料。
 * 結果畫面背景是深色書櫃圖，所以格線與文字都用白色系。
 */
abstract class FrequencyChartView extends View {

    static final int MIN_HZ = 125;
    static final int MAX_HZ = 8000;
    private static final int[] TICKS_HZ = {125, 250, 500, 1000, 2000, 4000, 8000};

    protected final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    protected final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    protected float left, top, right, bottom;

    FrequencyChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        // 結果頁改成白色卡片：格線、刻度用深色
        gridPaint.setColor(Color.argb(40, 0, 0, 0));
        gridPaint.setStrokeWidth(dp(1));
        labelPaint.setColor(Color.parseColor("#6B5A55"));
        labelPaint.setTextSize(dp(11));
    }

    protected float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    /** 縱軸範圍(dB)。 */
    protected abstract double yMinDb();

    protected abstract double yMaxDb();

    /** true = 數值越大越往下(聽力圖慣例：聽閾越高、聽力越差，畫得越低)。 */
    protected abstract boolean invertY();

    protected abstract void drawData(Canvas canvas);

    protected float xForHz(double hz) {
        double clamped = Math.max(MIN_HZ, Math.min(MAX_HZ, hz));
        double ratio = Math.log(clamped / MIN_HZ) / Math.log((double) MAX_HZ / MIN_HZ);
        return (float) (left + ratio * (right - left));
    }

    protected float yForDb(double db) {
        double ratio = (db - yMinDb()) / (yMaxDb() - yMinDb());
        ratio = Math.max(0, Math.min(1, ratio));
        return (float) (invertY() ? top + ratio * (bottom - top) : bottom - ratio * (bottom - top));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        left = dp(40);
        right = getWidth() - dp(12);
        top = dp(10);
        bottom = getHeight() - dp(22);

        // 橫向格線＋dB 刻度(每 10dB 一條，範圍大時每 20dB)
        double span = yMaxDb() - yMinDb();
        int step = span > 80 ? 20 : 10;
        labelPaint.setTextAlign(Paint.Align.RIGHT);
        for (double db = yMinDb(); db <= yMaxDb() + 0.01; db += step) {
            float y = yForDb(db);
            canvas.drawLine(left, y, right, y, gridPaint);
            canvas.drawText((int) db + "dB", left - dp(4), y + dp(4), labelPaint);
        }
        // 直向格線＋頻率刻度
        labelPaint.setTextAlign(Paint.Align.CENTER);
        for (int hz : TICKS_HZ) {
            float x = xForHz(hz);
            canvas.drawLine(x, top, x, bottom, gridPaint);
            canvas.drawText(hz >= 1000 ? (hz / 1000) + "k" : String.valueOf(hz), x, getHeight() - dp(6), labelPaint);
        }
        drawData(canvas);
    }
}
