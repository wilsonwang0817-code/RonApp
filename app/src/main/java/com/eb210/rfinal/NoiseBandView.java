package com.eb210.rfinal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/**
 * 環境檢測的頻段長條圖：每個測試頻率一根長條，越高代表那個頻段越吵，
 * 顏色跟指針表一致(綠=安靜、黃=有點吵、紅=太吵)，讓使用者看出哪些頻率可能受影響。
 */
public class NoiseBandView extends View {

    // 長條高度對應的 dBFS 範圍：低於 FLOOR 視為 0 高，高於 CEIL 視為滿格
    private static final double FLOOR_DB = -90;
    private static final double CEIL_DB = -30;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private double[] bandDb;

    public NoiseBandView(Context context, AttributeSet attrs) {
        super(context, attrs);
        labelPaint.setColor(Color.parseColor("#3E4A45"));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(dp(12));
        basePaint.setColor(Color.argb(60, 0, 0, 0));
        basePaint.setStrokeWidth(dp(1));
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    /** 傳 null 清空。 */
    public void setBandLevels(double[] bandDb) {
        this.bandDb = bandDb;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int n = NoiseMeter.BAND_CENTERS.length;
        float labelArea = dp(20);
        float chartBottom = getHeight() - labelArea;
        float slot = getWidth() / (float) n;
        float barWidth = slot * 0.55f;

        canvas.drawLine(0, chartBottom, getWidth(), chartBottom, basePaint);
        for (int i = 0; i < n; i++) {
            float cx = slot * i + slot / 2f;
            int hz = NoiseMeter.BAND_CENTERS[i];
            canvas.drawText(hz >= 1000 ? (hz / 1000) + "k" : String.valueOf(hz), cx, getHeight() - dp(4), labelPaint);
            if (bandDb == null) {
                continue;
            }
            double db = bandDb[i];
            double ratio = Math.max(0, Math.min(1, (db - FLOOR_DB) / (CEIL_DB - FLOOR_DB)));
            float top = chartBottom - (float) (ratio * (chartBottom - dp(4)));
            if (db < NoiseMeter.BAND_QUIET_MAX_DB) {
                barPaint.setColor(Color.parseColor("#43A047"));
            } else if (db < NoiseMeter.BAND_NOISY_MAX_DB) {
                barPaint.setColor(Color.parseColor("#F9A825"));
            } else {
                barPaint.setColor(Color.parseColor("#E53935"));
            }
            canvas.drawRect(cx - barWidth / 2f, top, cx + barWidth / 2f, chartBottom, barPaint);
        }
    }
}
