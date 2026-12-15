package com.eb210.rfinal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * 點火動畫用的火焰：像營火一樣很多條火舌各自亂竄(不是打火機那種單一火苗，11/04 使用者)，
 * 前 0.5 秒從底部竄起、稍微衝過頭，之後每條火舌高度、擺動都不規則地跳，往上噴火星。
 */
final class FlameView extends View {

    private static final long GROW_MS = 500;
    private static final int SPARKS = 30;

    /** 一層火舌：中心位置(相對寬度)、半寬、基本高度(相對高度)。 */
    private static final float[][] RED = {
            {-0.30f, 0.15f, 0.55f}, {-0.16f, 0.17f, 0.80f}, {0f, 0.19f, 1.00f},
            {0.16f, 0.17f, 0.85f}, {0.30f, 0.15f, 0.60f}};
    private static final float[][] ORANGE = {
            {-0.21f, 0.13f, 0.50f}, {-0.07f, 0.14f, 0.72f}, {0.08f, 0.14f, 0.78f}, {0.22f, 0.13f, 0.48f}};
    private static final float[][] YELLOW = {
            {-0.10f, 0.09f, 0.32f}, {0f, 0.11f, 0.45f}, {0.10f, 0.09f, 0.34f}};

    private final Paint red = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orange = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint yellow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final long start = SystemClock.uptimeMillis();
    /** 每條火舌各自的亂數相位與頻率，讓它們不同步。 */
    private final float[][] phase = new float[12][4];
    private final float[] sparkX = new float[SPARKS];
    private final float[] sparkSpeed = new float[SPARKS];
    private final float[] sparkPhase = new float[SPARKS];
    private int shaderHeight = -1;

    FlameView(Context context) {
        super(context);
        Random r = new Random();
        for (float[] p : phase) {
            for (int i = 0; i < p.length; i++) {
                p[i] = r.nextFloat() * 6.28f;
            }
        }
        for (int i = 0; i < SPARKS; i++) {
            sparkX[i] = r.nextFloat() * 2 - 1;
            sparkSpeed[i] = 0.9f + r.nextFloat() * 1.2f;
            sparkPhase[i] = r.nextFloat();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (shaderHeight != (int) h) {
            shaderHeight = (int) h;
            red.setShader(new LinearGradient(0, h, 0, 0, 0xFFE53935, 0x00B71C1C, Shader.TileMode.CLAMP));
            orange.setShader(new LinearGradient(0, h, 0, h * 0.15f, 0xFFFF9800, 0x22FF6D00, Shader.TileMode.CLAMP));
            yellow.setShader(new LinearGradient(0, h, 0, h * 0.45f, 0xFFFFFDE7, 0xDDFFD54F, Shader.TileMode.CLAMP));
        }
        float t = (SystemClock.uptimeMillis() - start) / 1000f;
        float grow = growth(t * 1000f / GROW_MS);
        float cx = w / 2;
        float base = h * 0.97f;

        int k = 0;
        k = drawLayer(canvas, red, RED, cx, base, w, h, t, grow, 0.30f, 9f, k);
        k = drawLayer(canvas, orange, ORANGE, cx, base, w, h, t, grow, 0.25f, 11f, k);
        drawLayer(canvas, yellow, YELLOW, cx, base, w, h, t, grow, 0.20f, 13f, k);

        // 火星：很多、很快，從火裡往上亂噴，越高越淡
        if (grow > 0.5f) {
            for (int i = 0; i < SPARKS; i++) {
                float p = (t * sparkSpeed[i] + sparkPhase[i]) % 1f;
                float y = base - h * (0.25f + 0.85f * p);
                float x = cx + sparkX[i] * w * 0.38f * (0.4f + p)
                        + (float) Math.sin(t * 7 + i * 1.7f) * w * 0.05f;
                spark.setColor(p < 0.4f ? 0xFFFFF176 : 0xFFFF8A65);
                spark.setAlpha((int) (255 * (1 - p)));
                canvas.drawCircle(x, y, w * 0.011f * (1.2f - p * 0.7f), spark);
            }
        }
        postInvalidateOnAnimation();
    }

    private int drawLayer(Canvas canvas, Paint paint, float[][] tongues, float cx, float base, float w, float h,
                          float t, float grow, float jump, float freq, int k) {
        for (float[] tg : tongues) {
            float[] ph = phase[k++ % phase.length];
            // 幾個不同頻率的正弦疊在一起 ≈ 不規則跳動；偶爾一起竄高
            float n = 0.55f * (float) Math.sin(t * freq + ph[0])
                    + 0.30f * (float) Math.sin(t * freq * 1.9f + ph[1])
                    + 0.15f * (float) Math.sin(t * freq * 3.7f + ph[2]);
            float flare = 0.12f * (float) Math.max(0, Math.sin(t * 2.3f + ph[3]));
            float height = h * tg[2] * grow * (1 + jump * n + flare);
            float sway = w * 0.09f * (float) Math.sin(t * freq * 0.7f + ph[3]);
            drawTongue(canvas, paint, cx + tg[0] * w, base, w * tg[1], height, sway);
        }
        return k;
    }

    /** 0→1 的成長曲線，最後衝過頭一點再回到 1(竄起來的感覺)。 */
    private static float growth(float x) {
        if (x >= 1) {
            return 1;
        }
        float s = 2.2f;
        float u = x - 1;
        return Math.max(0, u * u * ((s + 1) * u + s) + 1);
    }

    /** 一條火舌：底部圓、往上收成彎曲的尖端，尖端被 sway 帶著甩。 */
    private void drawTongue(Canvas canvas, Paint paint, float x, float base, float halfWidth,
                            float height, float sway) {
        if (height <= 1) {
            return;
        }
        float tipY = base - height;
        float tipX = x + sway;
        path.reset();
        path.moveTo(x - halfWidth, base - halfWidth * 0.5f);
        path.cubicTo(x - halfWidth * 1.1f, base - height * 0.45f,
                tipX - halfWidth * 0.6f + sway * 0.4f, tipY + height * 0.35f, tipX, tipY);
        path.cubicTo(tipX + halfWidth * 0.2f - sway * 0.3f, tipY + height * 0.3f,
                x + halfWidth * 1.1f, base - height * 0.45f, x + halfWidth, base - halfWidth * 0.5f);
        path.quadTo(x + halfWidth, base, x, base);
        path.quadTo(x - halfWidth, base, x - halfWidth, base - halfWidth * 0.5f);
        path.close();
        canvas.drawPath(path, paint);
    }
}
