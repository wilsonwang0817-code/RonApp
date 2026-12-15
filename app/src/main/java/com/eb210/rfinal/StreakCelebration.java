package com.eb210.rfinal;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 今天第一次練習完成時的點火動畫：深色卡片上一團火從底部竄起、持續燃燒，
 * 接著大字「連續 N 天」彈出來，兩旁的拉炮同時噴彩帶。約 2.6 秒自己消失(點一下也會關)。
 */
final class StreakCelebration {

    private static final long SHOW_MS = 2600;
    private static final long POP_DELAY_MS = 400;

    private StreakCelebration() {
    }

    static void show(Activity activity, int streak) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        float density = activity.getResources().getDisplayMetrics().density;

        FlameView flame = new FlameView(activity);
        LinearLayout.LayoutParams flameSize = new LinearLayout.LayoutParams(
                (int) (240 * density), (int) (260 * density));
        flameSize.gravity = Gravity.CENTER_HORIZONTAL;

        TextView label = new TextView(activity);
        // 明確分兩行：讓它自己換行時，卡片高度沒跟著算，「天」被切掉(11/04 實機)
        label.setText("連續\n" + streak + " 天");
        label.setTextSize(56);
        label.setTypeface(label.getTypeface(), Typeface.BOLD);
        label.setTextColor(Color.parseColor("#E3A857")); // 柔和的琥珀色；亮黃太刺眼(11/04 使用者)
        label.setGravity(Gravity.CENTER);
        label.setAlpha(0f);
        label.setScaleX(0.4f);
        label.setScaleY(0.4f);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        int pad = (int) (32 * density);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#2B1A10")); // 深色底，火才會亮
        bg.setCornerRadius(28 * density);
        card.setBackground(bg);
        card.addView(flame, flameSize);
        card.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout root = new FrameLayout(activity);
        root.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        ConfettiView confetti = new ConfettiView(activity);
        root.addView(confetti, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setDimAmount(0.45f);
        }
        root.setOnClickListener(v -> dialog.dismiss());
        dialog.show();

        // 火竄起來之後(FlameView 自己跑)，大字彈出、拉炮一起噴
        AnimatorSet pop = new AnimatorSet();
        pop.playTogether(
                ObjectAnimator.ofFloat(label, "alpha", 0f, 1f),
                ObjectAnimator.ofFloat(label, "scaleX", 0.4f, 1f),
                ObjectAnimator.ofFloat(label, "scaleY", 0.4f, 1f));
        pop.setInterpolator(new OvershootInterpolator(3f));
        pop.setStartDelay(POP_DELAY_MS);
        pop.setDuration(450);
        pop.start();

        Handler handler = new Handler(Looper.getMainLooper());
        // 彩帶從畫面左下角、右下角往中間斜上方噴(11/04 使用者：不要拉炮圖示)
        handler.postDelayed(() -> {
            confetti.burst(0, root.getHeight(), true, 70);
            confetti.burst(root.getWidth(), root.getHeight(), false, 70);
        }, POP_DELAY_MS);
        handler.postDelayed(() -> {
            if (dialog.isShowing() && !activity.isFinishing() && !activity.isDestroyed()) {
                dialog.dismiss();
            }
        }, SHOW_MS);
    }

}
