package com.eb210.rfinal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * 送氣長度尺：0~150 ms 的橫條，左邊「不送氣」、右邊「送氣」，分界依聲母(ㄅㄉ 40 ms、ㄍ 50 ms)；
 * 有量到送氣長度時，在對應位置畫三角形標記與數字。小朋友不用看數字，看標記落在哪一邊就知道。
 */
public class VotBarView extends View {

    private final Paint zoneLeft = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zoneRight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint divider = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zoneText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint markerText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path tri = new Path();

    private double votMs = Double.NaN;
    private boolean correct;
    private double thresholdMs = AspirationPairs.THRESHOLD_MS;

    public VotBarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        float dp = getResources().getDisplayMetrics().density;
        zoneLeft.setColor(Color.parseColor("#DCEFD9"));   // 淡綠：不送氣
        zoneRight.setColor(Color.parseColor("#D7E6F5"));  // 淡藍：送氣
        divider.setColor(Color.parseColor("#5D6B66"));
        divider.setStrokeWidth(2 * dp);
        zoneText.setColor(Color.parseColor("#3E4A45"));
        zoneText.setTextSize(14 * dp);
        zoneText.setTextAlign(Paint.Align.CENTER);
        axisText.setColor(Color.parseColor("#7A8580"));
        axisText.setTextSize(11 * dp);
        axisText.setTextAlign(Paint.Align.CENTER);
        markerText.setTextSize(13 * dp);
        markerText.setTextAlign(Paint.Align.CENTER);
        markerText.setFakeBoldText(true);
    }

    /** 顯示這次量到的送氣長度；correct 決定標記顏色(綠＝正確、橘＝要調整)。 */
    public void setVot(double votMs, boolean correct) {
        this.votMs = votMs;
        this.correct = correct;
        invalidate();
    }

    /** 換聲母時更新分界位置。 */
    public void setThreshold(double thresholdMs) {
        this.thresholdMs = thresholdMs;
        invalidate();
    }

    public void clear() {
        votMs = Double.NaN;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float dp = getResources().getDisplayMetrics().density;
        float left = 12 * dp;
        float right = getWidth() - 12 * dp;
        float barTop = 36 * dp; // 上方留空間給標記三角形與數字
        float barBottom = barTop + 34 * dp;
        float width = right - left;
        float split = left + width * AspirationPairs.scaleFraction(thresholdMs);
        float corner = 8 * dp;

        rect.set(left, barTop, right, barBottom);
        canvas.drawRoundRect(rect, corner, corner, zoneRight);
        rect.set(left, barTop, split, barBottom);
        canvas.drawRoundRect(rect, corner, corner, zoneLeft);
        canvas.drawRect(split - corner, barTop, split, barBottom, zoneLeft);
        canvas.drawLine(split, barTop - 4 * dp, split, barBottom + 4 * dp, divider);

        float textY = (barTop + barBottom) / 2 - (zoneText.descent() + zoneText.ascent()) / 2;
        canvas.drawText("不送氣", (left + split) / 2, textY, zoneText);
        canvas.drawText("送氣", (split + right) / 2, textY, zoneText);

        float axisY = barBottom + 18 * dp;
        canvas.drawText("0", left, axisY, axisText);
        canvas.drawText((int) thresholdMs + " ms", split, axisY, axisText);
        canvas.drawText((int) AspirationPairs.MAX_MS + " ms", right - 14 * dp, axisY, axisText);

        if (!Double.isNaN(votMs)) {
            int color = Color.parseColor(correct ? "#2E7D32" : "#E65100");
            marker.setColor(color);
            markerText.setColor(color);
            float x = left + width * AspirationPairs.scaleFraction(votMs);
            float s = 8 * dp;
            tri.reset();
            tri.moveTo(x, barTop + 2 * dp);
            tri.lineTo(x - s, barTop - s - 2 * dp);
            tri.lineTo(x + s, barTop - s - 2 * dp);
            tri.close();
            canvas.drawPath(tri, marker);
            canvas.drawRect(x - 1.5f * dp, barTop, x + 1.5f * dp, barBottom, marker);
            String label = Math.round(votMs) + (votMs > AspirationPairs.MAX_MS ? "+ ms" : " ms");
            float lx = Math.max(left + 20 * dp, Math.min(right - 20 * dp, x));
            canvas.drawText(label, lx, barTop - s - 6 * dp, markerText);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float dp = getResources().getDisplayMetrics().density;
        int h = (int) (112 * dp);
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(h, heightMeasureSpec));
    }
}
