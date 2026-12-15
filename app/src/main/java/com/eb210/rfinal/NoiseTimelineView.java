package com.eb210.rfinal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 環境噪音時間軸：每約 0.5 秒一根長條，由左到右依時間排列，讓使用者看得出「前面吵、後面安靜」
 * 這類變化，而不是只看到一個平均值。量測結束後，被排除(突發噪音或較早時段)的長條改畫成空心灰框。
 */
public class NoiseTimelineView extends View {

    private static final double FLOOR_DB = -90;
    private static final double CEIL_DB = -20;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint excludedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Double> windowDb = new ArrayList<>();
    private boolean[] used; // null = 量測中，全部照實心畫

    public NoiseTimelineView(Context context, AttributeSet attrs) {
        super(context, attrs);
        excludedPaint.setStyle(Paint.Style.STROKE);
        excludedPaint.setStrokeWidth(dp(1.5f));
        excludedPaint.setColor(Color.argb(170, 140, 130, 125));
        basePaint.setColor(Color.argb(60, 0, 0, 0));
        basePaint.setStrokeWidth(dp(1));
        labelPaint.setColor(Color.parseColor("#6B5A55"));
        labelPaint.setTextSize(dp(11));
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    public void clear() {
        windowDb.clear();
        used = null;
        invalidate();
    }

    /** 量測中每量完一段呼叫一次。 */
    public void addWindow(double db) {
        windowDb.add(db);
        invalidate();
    }

    /** 量測結束後套用最終結果(含哪些段被排除)。 */
    public void setResult(double[] db, boolean[] used) {
        windowDb.clear();
        for (double d : db) {
            windowDb.add(d);
        }
        this.used = used;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float labelArea = dp(16);
        float chartBottom = getHeight() - labelArea;
        // 固定以最多 20 段的寬度排版，量測過程中長條由左往右長出來，位置不會一直跳動
        float slot = getWidth() / (float) NoiseMeter.MAX_WINDOWS;
        float barWidth = slot * 0.7f;
        canvas.drawLine(0, chartBottom, getWidth(), chartBottom, basePaint);
        canvas.drawText("0 秒", 0, getHeight() - dp(3), labelPaint);
        labelPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText("約 10 秒", getWidth(), getHeight() - dp(3), labelPaint);
        labelPaint.setTextAlign(Paint.Align.LEFT);

        for (int i = 0; i < windowDb.size() && i < NoiseMeter.MAX_WINDOWS; i++) {
            double db = windowDb.get(i);
            double ratio = Math.max(0.03, Math.min(1, (db - FLOOR_DB) / (CEIL_DB - FLOOR_DB)));
            float x = slot * i + (slot - barWidth) / 2f;
            float topY = chartBottom - (float) (ratio * (chartBottom - dp(2)));
            if (used != null && i < used.length && !used[i]) {
                canvas.drawRect(x, topY, x + barWidth, chartBottom, excludedPaint);
                continue;
            }
            if (db < NoiseMeter.QUIET_MAX_DB) {
                barPaint.setColor(Color.parseColor("#43A047"));
            } else if (db < NoiseMeter.NOISY_MAX_DB) {
                barPaint.setColor(Color.parseColor("#F9A825"));
            } else {
                barPaint.setColor(Color.parseColor("#E53935"));
            }
            canvas.drawRect(x, topY, x + barWidth, chartBottom, barPaint);
        }
    }
}
