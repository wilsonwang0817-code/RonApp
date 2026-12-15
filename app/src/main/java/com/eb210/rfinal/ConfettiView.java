package com.eb210.rfinal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 拉炮噴出的彩帶：從指定位置往斜上方噴，受重力落下、邊轉邊淡出。 */
final class ConfettiView extends View {

    private static final int[] COLORS = {0xFFFF5252, 0xFFFFD740, 0xFF69F0AE, 0xFF40C4FF, 0xFFE040FB, 0xFFFF9100};
    private static final float LIFE_S = 1.8f;

    private static final class Piece {
        float x, y, vx, vy, rot, vrot, w, h;
        int color;
        long born;
    }

    private final List<Piece> pieces = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();
    private final float density;

    ConfettiView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
    }

    /** 從 (x, y) 噴出一把彩帶；towardRight = 往右上噴，否則往左上。 */
    void burst(float x, float y, boolean towardRight, int count) {
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < count; i++) {
            Piece p = new Piece();
            p.x = x;
            p.y = y;
            // 角度：以 60 度(斜上)為中心，±25 度散開
            double angle = Math.toRadians(60 + (random.nextFloat() * 50 - 25));
            float speed = (900 + random.nextFloat() * 1000) * density;
            p.vx = (float) Math.cos(angle) * speed * (towardRight ? 1 : -1);
            p.vy = -(float) Math.sin(angle) * speed;
            p.rot = random.nextFloat() * 360;
            p.vrot = (random.nextFloat() * 2 - 1) * 720;
            p.w = (5 + random.nextFloat() * 5) * density;
            p.h = (3 + random.nextFloat() * 3) * density;
            p.color = COLORS[random.nextInt(COLORS.length)];
            p.born = now;
            pieces.add(p);
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        float gravity = 1400 * density;
        boolean alive = false;
        for (Piece p : pieces) {
            float t = (now - p.born) / 1000f;
            if (t > LIFE_S) {
                continue;
            }
            alive = true;
            // 空氣阻力讓彩帶噴出去後慢下來、飄落
            float drag = (float) (1 - Math.exp(-2.2 * t)) / 2.2f;
            float x = p.x + p.vx * drag;
            float y = p.y + p.vy * drag + 0.5f * gravity * t * t * 0.35f;
            paint.setColor(p.color);
            paint.setAlpha((int) (255 * Math.min(1, (LIFE_S - t) / 0.5f)));
            canvas.save();
            canvas.rotate(p.rot + p.vrot * t, x, y);
            // 寬度隨轉動忽寬忽窄，像紙片在翻
            float flip = Math.abs((float) Math.cos((p.rot + p.vrot * t) * Math.PI / 180));
            canvas.drawRect(x - p.w / 2 * flip, y - p.h / 2, x + p.w / 2 * flip, y + p.h / 2, paint);
            canvas.restore();
        }
        if (alive) {
            postInvalidateOnAnimation();
        }
    }
}
