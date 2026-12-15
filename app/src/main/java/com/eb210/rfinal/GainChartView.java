package com.eb210.rfinal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;

/**
 * 補償增益範圍：單詞練習播放示範音檔時，各頻率實際被放大多少 dB。
 * 同時畫出三種處方公式：使用中的填色，其他兩種畫虛線，方便比較。
 * 曲線來自各測試頻率的增益內插成 16kHz、1024 點 FFT 的 513 個頻率點(跟 FrequencyAdjuster 用的同一條)。
 * 內插在 0Hz 固定放了一個 0dB 的錨點，所以低於最低測試頻率的頻段增益會往 0 遞減；
 * 高於最高測試頻率的頻段則沿用最高頻的值，曲線右端是平的。
 */
public class GainChartView extends FrequencyChartView {

    /** 各公式的顏色，順序與 CompensationFormula.values() 相同。 */
    private static final int[] COLORS = {
            Color.parseColor("#EF6C00"), Color.parseColor("#43A047"), Color.parseColor("#1E88E5")};

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint notePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private double[] binHz;
    private double[][] binGains;
    private String[] labels;
    private int selected;
    private double maxGain;
    private double minGain;
    private double yMin = 0;
    private double maxGainHz;
    private double yMax = 20;

    public GainChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        fillPaint.setStyle(Paint.Style.FILL);
        linePaint.setStrokeWidth(dp(2.5f));
        linePaint.setStyle(Paint.Style.STROKE);
        dashPaint.setStrokeWidth(dp(1.5f));
        dashPaint.setStyle(Paint.Style.STROKE);
        dashPaint.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(4)}, 0));
        notePaint.setColor(Color.parseColor("#3E4A45"));
        notePaint.setTextSize(dp(12));
        legendPaint.setTextSize(dp(11));
        legendPaint.setTextAlign(Paint.Align.RIGHT);
    }

    /**
     * @param curves   各公式的增益曲線(各 FFT 頻率點的 dB)，順序與 CompensationFormula.values() 相同
     * @param selected 使用中的公式索引
     */
    public void setCurves(double[][] curves, String[] labels, int selected, int sampleRate, int frameSize) {
        this.labels = labels;
        this.selected = selected;
        int n = 0;
        for (int i = 0; i < curves[0].length; i++) {
            double hz = (double) i * sampleRate / frameSize;
            if (hz >= MIN_HZ && hz <= MAX_HZ) {
                n++;
            }
        }
        binHz = new double[n];
        binGains = new double[curves.length][n];
        maxGain = 0;
        minGain = 0;
        double maxAll = 0;
        double minAll = 0;
        int k = 0;
        for (int i = 0; i < curves[0].length; i++) {
            double hz = (double) i * sampleRate / frameSize;
            if (hz < MIN_HZ || hz > MAX_HZ) {
                continue;
            }
            binHz[k] = hz;
            for (int c = 0; c < curves.length; c++) {
                binGains[c][k] = curves[c][i];
                maxAll = Math.max(maxAll, curves[c][i]);
                minAll = Math.min(minAll, curves[c][i]);
            }
            minGain = Math.min(minGain, curves[selected][i]);
            if (curves[selected][i] > maxGain) {
                maxGain = curves[selected][i];
                maxGainHz = hz;
            }
            k++;
        }
        // 縱軸要容得下三條曲線
        yMax = Math.max(20, Math.ceil((maxAll + 5) / 10.0) * 10);
        // 微調可以把增益拉到負值(比原音小聲)，這時縱軸往下延伸到 −10 dB
        yMin = minAll < -0.5 ? -10 : 0;
        invalidate();
    }

    @Override
    protected double yMinDb() {
        return yMin;
    }

    @Override
    protected double yMaxDb() {
        return yMax;
    }

    @Override
    protected boolean invertY() {
        return false;
    }

    private Path linePath(double[] gains) {
        Path line = new Path();
        for (int i = 0; i < binHz.length; i++) {
            float x = xForHz(binHz[i]);
            float y = yForDb(gains[i]);
            if (i == 0) {
                line.moveTo(x, y);
            } else {
                line.lineTo(x, y);
            }
        }
        return line;
    }

    @Override
    protected void drawData(Canvas canvas) {
        if (binHz == null || binHz.length == 0) {
            return;
        }
        // 其他公式：虛線
        for (int c = 0; c < binGains.length; c++) {
            if (c != selected) {
                dashPaint.setColor(COLORS[c % COLORS.length]);
                canvas.drawPath(linePath(binGains[c]), dashPaint);
            }
        }
        // 使用中的公式：填色 + 實線
        int color = COLORS[selected % COLORS.length];
        Path area = linePath(binGains[selected]);
        area.lineTo(xForHz(binHz[binHz.length - 1]), yForDb(0));
        area.lineTo(xForHz(binHz[0]), yForDb(0));
        area.close();
        fillPaint.setColor(Color.argb(60, Color.red(color), Color.green(color), Color.blue(color)));
        canvas.drawPath(area, fillPaint);
        linePaint.setColor(color);
        canvas.drawPath(linePath(binGains[selected]), linePaint);

        String note;
        if (maxGain <= 0 && minGain < -0.5) {
            note = String.format("只有調小（最多 %.0fdB）", minGain);
        } else if (maxGain <= 0) {
            note = "這個公式算出來不需放大";
        } else if (maxGain >= FreqLinearMapping.MAX_COMPENSATION_GAIN_DB) {
            note = String.format("最大 +%.0fdB（已達補償上限）", maxGain);
        } else {
            note = String.format("最大 +%.0fdB（約 %.0fHz）", maxGain, maxGainHz);
        }
        canvas.drawText(note, left + dp(8), top + dp(18), notePaint);

        // 圖例：右上角，使用中的標「使用中」。底下墊一塊半透明白底，曲線高到右上角時字才不會跟線疊在一起
        float widest = 0;
        for (int c = 0; c < labels.length; c++) {
            widest = Math.max(widest, legendPaint.measureText("━ " + labels[c] + (c == selected ? "（使用中）" : "")));
        }
        Paint legendBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        legendBg.setColor(Color.argb(225, 255, 255, 255));
        canvas.drawRoundRect(right - dp(10) - widest, top + dp(3), right - dp(2), top + dp(21) + dp(15) * (labels.length - 1),
                dp(4), dp(4), legendBg);
        float y = top + dp(16);
        for (int c = 0; c < labels.length; c++) {
            legendPaint.setColor(COLORS[c % COLORS.length]);
            canvas.drawText((c == selected ? "━ " : "┄ ") + labels[c] + (c == selected ? "（使用中）" : ""),
                    right - dp(6), y, legendPaint);
            y += dp(15);
        }
    }
}
