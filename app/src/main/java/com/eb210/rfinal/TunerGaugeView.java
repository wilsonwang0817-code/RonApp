package com.eb210.rfinal;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * 調音器的指針/音準表視覺化：畫一個半圓形音準表(紅→黃→綠三色區段)，指針依評分角度
 * 動畫轉過去，取代原本純文字顯示分數的做法。
 *
 * 角度方向說明(沿用 Android Canvas.drawArc 的角度慣例：0°在正右方，順時鐘為正)：
 * 分數 0 分 → 指針指向 180°(正左方，紅色區)；分數 1 分 → 指針指向 0°/360°(正右方，綠色區)；
 * 中間依分數線性內插，經過 270°(正上方)。跟三色區段的分界剛好對齊 describeScore() 的
 * 0.4 / 0.8 門檻，畫面上看到的顏色跟文字回饋是一致的。
 */
public class TunerGaugeView extends View {

    private static final float ARC_START_DEG = 180f; // 起點：正左方(分數0)
    private static final float ARC_SWEEP_DEG = 180f; // 掃過半圓，終點在正右方(分數1)

    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pivotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcRect = new RectF();

    private float needleAngleDeg = ARC_START_DEG; // 目前畫面上指針實際角度(動畫中間值)
    private ValueAnimator animator;

    public TunerGaugeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeWidth(dp(22));
        arcPaint.setStrokeCap(Paint.Cap.BUTT);

        needlePaint.setStyle(Paint.Style.STROKE);
        needlePaint.setStrokeWidth(dp(5));
        needlePaint.setStrokeCap(Paint.Cap.ROUND);
        needlePaint.setColor(Color.parseColor("#424242"));

        pivotPaint.setStyle(Paint.Style.FILL);
        pivotPaint.setColor(Color.parseColor("#424242"));
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float padding = arcPaint.getStrokeWidth() / 2f + dp(4);
        float diameter = Math.min(w - padding * 2f, (h - padding) * 2f);
        float radius = Math.max(diameter / 2f, 0f);
        float cx = w / 2f;
        float cy = h - padding;
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
    }

    /** 設定分數(0~1)，指針會動畫轉到對應角度；score 傳 null 代表清空(還沒有分數)。 */
    public void setScore(Double score) {
        if (animator != null) {
            animator.cancel();
        }
        if (score == null) {
            needleAngleDeg = ARC_START_DEG;
            invalidate();
            return;
        }
        float clamped = (float) Math.max(0, Math.min(1, score));
        float targetAngle = ARC_START_DEG + clamped * ARC_SWEEP_DEG;

        animator = ValueAnimator.ofFloat(needleAngleDeg, targetAngle);
        animator.setDuration(700);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            needleAngleDeg = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (arcRect.isEmpty()) {
            return;
        }

        // 三色區段：紅(0~0.4) / 黃(0.4~0.8) / 綠(0.8~1.0)，跟 describeScore() 的門檻一致
        arcPaint.setColor(Color.parseColor("#E53935"));
        canvas.drawArc(arcRect, ARC_START_DEG, ARC_SWEEP_DEG * 0.4f, false, arcPaint);
        arcPaint.setColor(Color.parseColor("#FDD835"));
        canvas.drawArc(arcRect, ARC_START_DEG + ARC_SWEEP_DEG * 0.4f, ARC_SWEEP_DEG * 0.4f, false, arcPaint);
        arcPaint.setColor(Color.parseColor("#43A047"));
        canvas.drawArc(arcRect, ARC_START_DEG + ARC_SWEEP_DEG * 0.8f, ARC_SWEEP_DEG * 0.2f, false, arcPaint);

        // 指針
        float cx = arcRect.centerX();
        float cy = arcRect.centerY();
        float needleLength = arcRect.width() / 2f - dp(28);
        double rad = Math.toRadians(needleAngleDeg);
        float endX = (float) (cx + needleLength * Math.cos(rad));
        float endY = (float) (cy + needleLength * Math.sin(rad));
        canvas.drawLine(cx, cy, endX, endY, needlePaint);
        canvas.drawCircle(cx, cy, dp(7), pivotPaint);
    }
}
