package com.eb210.rfinal;

import android.content.Context;
import android.content.res.Configuration;

import androidx.appcompat.app.AppCompatActivity;

/**
 * 所有畫面的共同父類別：平板上把整體顯示比例放大。
 *
 * 版面都是照手機(寬約 411dp)用固定 dp 設計的，在 10 吋平板(寬 800dp)上元件和字都偏小、
 * 擠在上方或左邊。與其每個畫面各做一份平板版面，這裡在平板(最短邊 ≥ 600dp)上把 density
 * 放大，讓 App 以為螢幕寬約 540dp，原本的版面就會等比例放大。手機完全不受影響。
 */
public class BaseActivity extends AppCompatActivity {

    /** 最短邊達到這個 dp 才當作平板。 */
    static final int TABLET_MIN_SW_DP = 600;
    /** 放大後希望 App 看到的最短邊寬度(dp)。平板比手機矮胖，取 540 讓高度仍有約 860dp(手機約 900)，單詞練習頁底部才不會被切掉。 */
    static final float TARGET_SW_DP = 540f;
    static final float MAX_SCALE = 1.6f;

    /** 平板放大的倍數；手機回傳 1。 */
    static float tabletScale(int smallestWidthDp) {
        if (smallestWidthDp < TABLET_MIN_SW_DP) {
            return 1f;
        }
        return Math.min(MAX_SCALE, smallestWidthDp / TARGET_SW_DP);
    }

    /** 字體大小(標準/大/特大)，每位使用者各自設定；乘在手機系統的字型大小上，只影響 sp 單位的文字。 */
    static final String[] FONT_LABELS = {"標準", "大", "特大"};
    static final float[] FONT_SCALES = {1f, 1.15f, 1.3f};
    static final String PREF_FONT = "fontSizeLevel";

    static int fontLevel(Context context) {
        int level = UserProfiles.prefs(context, UserProfiles.MAIN_PREFS).getInt(PREF_FONT, 0);
        return Math.max(0, Math.min(FONT_SCALES.length - 1, level));
    }

    static void setFontLevel(Context context, int level) {
        UserProfiles.prefs(context, UserProfiles.MAIN_PREFS).edit().putInt(PREF_FONT, level).apply();
    }

    /**
     * 回到主畫面：一般是關掉目前畫面就回到底下的主畫面；但主畫面已經不在時(例如系統回收、從其他入口進來)
     * 只 finish 會直接離開 App(11/04 實機)，這時重新打開主畫面。
     */
    protected void backToMain() {
        if (isTaskRoot()) {
            startActivity(new android.content.Intent(this, MainActivity.class));
        }
        finish();
    }

    /** 系統返回鍵也一樣，不要因為底下沒有主畫面就離開 App。 */
    @Override
    public void onBackPressed() {
        if (isTaskRoot() && !(this instanceof MainActivity)) {
            backToMain();
            return;
        }
        super.onBackPressed();
    }

    /**
     * 字體放大時，按鈕維持原本大小：按鈕多半並排、寬度固定，放大後會換行或被切掉(實測「半增益」「換一個詞」)，
     * 按鈕本來就夠大好按；要放大的是說明與內容文字。
     */
    @Override
    public void onContentChanged() {
        super.onContentChanged();
        float factor = FONT_SCALES[fontLevel(this)];
        if (factor != 1f) {
            unscaleButtons(findViewById(android.R.id.content), factor);
        }
    }

    private static void unscaleButtons(android.view.View view, float factor) {
        if (view instanceof android.widget.Button) {
            android.widget.Button b = (android.widget.Button) view;
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, b.getTextSize() / factor);
        } else if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) view;
            for (int i = 0; i < g.getChildCount(); i++) {
                unscaleButtons(g.getChildAt(i), factor);
            }
        }
    }

    @Override
    protected void attachBaseContext(Context base) {
        Configuration config = base.getResources().getConfiguration();
        float scale = tabletScale(config.smallestScreenWidthDp);
        float fontScale = FONT_SCALES[fontLevel(base)];
        if (scale <= 1f && fontScale == 1f) {
            super.attachBaseContext(base);
            return;
        }
        Configuration scaled = new Configuration(config);
        if (scale > 1f) {
            scaled.densityDpi = Math.round(config.densityDpi * scale);
            scaled.screenWidthDp = Math.round(config.screenWidthDp / scale);
            scaled.screenHeightDp = Math.round(config.screenHeightDp / scale);
            scaled.smallestScreenWidthDp = Math.round(config.smallestScreenWidthDp / scale);
        }
        scaled.fontScale = config.fontScale * fontScale;
        super.attachBaseContext(base.createConfigurationContext(scaled));
    }
}
