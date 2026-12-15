package com.eb210.rfinal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 聽力曲線：各測試頻率量到的聽閾(dB)，照聽力圖慣例 0dB 在上、數值越大(聽力越差)畫得越低。
 * 另畫一條補償門檻虛線，門檻以上(圖中虛線下方)的頻段才會在單詞練習時被放大。
 * 注意：這裡的 dB 是相對於手機音量的值，不是臨床校正過的 dB HL。
 */
public class AudiogramView extends FrequencyChartView {

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thresholdPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thresholdLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint estimatedFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<int[]> points = new ArrayList<>(); // {頻率Hz, 聽閾dB}，依頻率排序
    private final Set<Integer> estimated = new HashSet<>();
    private double yMax = 60;
    private boolean showThreshold = true;

    public AudiogramView(Context context, AttributeSet attrs) {
        super(context, attrs);
        linePaint.setColor(Color.parseColor("#1E88E5"));
        linePaint.setStrokeWidth(dp(2.5f));
        linePaint.setStyle(Paint.Style.STROKE);
        pointPaint.setColor(Color.parseColor("#1E88E5"));
        estimatedFill.setColor(Color.WHITE);
        thresholdPaint.setColor(Color.parseColor("#EF6C00"));
        thresholdPaint.setStrokeWidth(dp(1.5f));
        thresholdPaint.setStyle(Paint.Style.STROKE);
        thresholdPaint.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(4)}, 0));
        thresholdLabelPaint.setColor(Color.parseColor("#EF6C00"));
        thresholdLabelPaint.setTextSize(dp(11));
    }

    public void setThresholds(Map<Integer, Integer> freqToDb) {
        points.clear();
        int maxDb = 0;
        for (Map.Entry<Integer, Integer> e : freqToDb.entrySet()) {
            points.add(new int[]{e.getKey(), e.getValue()});
            maxDb = Math.max(maxDb, e.getValue());
        }
        Collections.sort(points, (a, b) -> Integer.compare(a[0], b[0]));
        // 縱軸至少到 60dB，並比最大聽閾多留 10dB，取 10 的倍數
        yMax = Math.max(60, Math.ceil((maxDb + 10) / 10.0) * 10);
        invalidate();
    }

    @Override
    protected double yMinDb() {
        return 0;
    }

    @Override
    protected double yMaxDb() {
        return yMax;
    }

    @Override
    protected boolean invertY() {
        return true;
    }

    /** 哪些頻率是估計值(低頻被環境噪音蓋過)，畫成空心圓。 */
    public void setEstimated(Set<Integer> freqs) {
        estimated.clear();
        estimated.addAll(freqs);
        invalidate();
    }

    /** 補償門檻虛線只對「現行」公式有意義(半增益、NAL-R 沒有門檻)。 */
    public void setCompensationThresholdVisible(boolean visible) {
        showThreshold = visible;
        invalidate();
    }

    @Override
    protected void drawData(Canvas canvas) {
        if (showThreshold) {
            float ty = yForDb(FreqLinearMapping.COMPENSATION_THRESHOLD_DB);
            Path dash = new Path();
            dash.moveTo(left, ty);
            dash.lineTo(right, ty);
            canvas.drawPath(dash, thresholdPaint);
            canvas.drawText("補償門檻 " + FreqLinearMapping.COMPENSATION_THRESHOLD_DB + "dB",
                    left + dp(4), ty - dp(4), thresholdLabelPaint);
        }

        if (points.isEmpty()) {
            return;
        }
        Path path = new Path();
        for (int i = 0; i < points.size(); i++) {
            float x = xForHz(points.get(i)[0]);
            float y = yForDb(points.get(i)[1]);
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        canvas.drawPath(path, linePaint);
        for (int[] p : points) {
            float x = xForHz(p[0]);
            float y = yForDb(p[1]);
            if (estimated.contains(p[0])) {
                // 估計值畫空心圓，跟實測值區分
                canvas.drawCircle(x, y, dp(5), estimatedFill);
                canvas.drawCircle(x, y, dp(5), linePaint);
            } else {
                canvas.drawCircle(x, y, dp(5), pointPaint);
            }
        }
    }
}
