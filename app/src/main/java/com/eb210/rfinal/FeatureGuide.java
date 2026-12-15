package com.eb210.rfinal;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

/**
 * 第一次使用的說明：每個功能第一次打開時跳一張「怎麼用」小卡，畫面右上角放一個「？」可以隨時再看。
 * 有沒有看過依使用者分開記(新增的使用者也會看到)。說明文字放在 {@link #TEXTS}，各畫面只要呼叫 attach。
 */
final class FeatureGuide {

    private static final String PREFIX = "guideSeen_";

    /** key → {標題, 內容}。內容固定三段：做什麼、怎麼做(1、2、3)、會得到什麼。 */
    static final String[][] TEXTS = {
            {"welcome", "歡迎使用",
                    "這個 App 會先測你的聽力，再把練習的聲音調整成你比較聽得清楚的樣子，幫你練習說話。\n\n"
                            + "建議順序：\n"
                            + "① 聽力測試（約 5 分鐘，請戴耳機）\n"
                            + "② 單詞練習：聽標準發音、跟著念\n"
                            + "③ 錯題練習：複習念錯的字\n"
                            + "④ 念讀流暢：念得順、不拖慢、不停頓\n\n"
                            + "「其他功能」分頁還有送氣練習、發音指導、聲調\uDB40\uDDE1練習。\n"
                            + "每個練習畫面右上角的「？」都可以再看一次說明；主畫面最下面的「功能介紹」可以再看這張。"},
            {"hearing", "聽力測試怎麼做",
                    "找出你每個高低音「剛好聽得到」的音量，之後練習的聲音會依這個結果調整。\n\n"
                            + "1. 戴上耳機，先讓 App 聽幾秒周圍吵不吵\n"
                            + "2. 按「開始」，聽到一點點聲音就按「聽到了」，沒聽到按「聽不到」\n"
                            + "3. 接著把滑桿往右拉到「剛好」聽得到，按「確定」\n"
                            + "4. 六個音會自動一個接一個，全部測完按「完成」\n\n"
                            + "結果會畫成聽力曲線，下次打開會直接顯示，想重測再按「重新測試」。"},
            {"words", "單詞練習怎麼做", null}, // 用原本的圖解說明(gameillu)
            {"guide", "發音指導怎麼看",
                    "看每個注音念的時候，嘴巴是什麼樣子。\n\n"
                            + "1. 看上面的注音\n"
                            + "2. 看下面的嘴型圖：兩張圖時，嘴巴從左邊的樣子變成右邊的樣子\n"
                            + "3. 對著鏡子照著做，按「下一個」換下一個注音\n\n"
                            + "標著「捲舌音」的，舌尖要往上捲。"},
            {"tone", "聲調\uDB40\uDDE1練習怎麼做",
                    "看你念的四個聲調\uDB40\uDDE1，高低變化對不對。\n\n"
                            + "1. 依序念「八、拔、把、爸」：每個字按「錄音」→ 念 → 按「停止」\n"
                            + "2. 四個都錄完，按「看我的聲調\uDB40\uDDE1圖」\n"
                            + "3. 練習一陣子後再錄一次，按「跟上次比較」看有沒有進步\n\n"
                            + "需要網路。"},
            {"mistakes", "錯題練習怎麼用",
                    "單詞練習中念錯的字，會自動收集在這裡。\n\n"
                            + "1. 錯最多次的字排在最上面（可以改成依時間排序）\n"
                            + "2. 點一個字，就能單獨練習那個字\n"
                            + "3. 已經會了的字，往左滑可以刪掉\n\n"
                            + "還沒有字的話，先去「單詞練習」練幾題。"},
            {"tuner", "單字練習怎麼做",
                    "單獨練一個常念錯的字，看念得準不準。\n\n"
                            + "1. 看上面要念的字\n"
                            + "2. 按麥克風，等出現「現在請念」再念，念完再按一次\n"
                            + "3. 看結果：指針越靠右越準，下面有 0～100 分\n\n"
                            + "需要網路。"},
            {"aspiration", "送氣練習怎麼做",
                    "練習 ㄅ／ㄆ、ㄉ／ㄊ、ㄍ／ㄎ 這種只差在「有沒有吹氣」的音。\n\n"
                            + "1. 上面選一組，例如「爸／怕」\n"
                            + "2. 按麥克風，等出現綠色的「請說！」再念，念完再按一次\n"
                            + "3. 看長度尺：左邊是沒吹氣、右邊是有吹氣，標記落在對的那一邊就對了\n\n"
                            + "小技巧：手放在嘴巴前面，送氣音會感覺到風。需要網路。"},
            {"speech", "念讀流暢怎麼做",
                    "練習用跟標準一樣的速度念詞語，不要太慢、不要停頓。\n\n"
                            + "1. 按「▶ 聽標準發音」\n"
                            + "2. 按麥克風，用一樣的速度念，念完再按一次\n"
                            + "3. 看結果：綠色是剛好，橘色會告訴你太快還是太慢\n\n"
                            + "前 5 次會先量出你平常的速度，之後的目標會一點一點往標準靠近。需要網路。"},
            {"taigi", "台語句子怎麼練",
                    "輸入一句國語，聽台語怎麼說，再跟著念。\n\n"
                            + "1. 在上面輸入一句國語\n"
                            + "2. 按「轉換並播放」，聽台語的念法\n"
                            + "3. 按麥克風跟著念，再按「顯示結果」看評分\n\n"
                            + "需要網路。"},
    };

    private FeatureGuide() {
    }

    static String[] text(String key) {
        for (String[] t : TEXTS) {
            if (t[0].equals(key)) {
                return t;
            }
        }
        throw new IllegalArgumentException("沒有這個說明：" + key);
    }

    private static SharedPreferences prefs(Context context) {
        return UserProfiles.prefs(context, UserProfiles.MAIN_PREFS);
    }

    /** 這位使用者第一次打開這個功能就回傳 true，並記為看過。 */
    static boolean consumeFirstTime(Context context, String key) {
        SharedPreferences p = prefs(context);
        if (p.getBoolean(PREFIX + key, false)) {
            return false;
        }
        p.edit().putBoolean(PREFIX + key, true).apply();
        return true;
    }

    /** 標準的「怎麼用」小卡。 */
    static void showCard(Activity activity, String key) {
        String[] t = text(key);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(t[1])
                .setMessage(t[2])
                .setPositiveButton("我知道了", null)
                .show();
        TextView message = dialog.findViewById(android.R.id.message);
        if (message != null) {
            message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            message.setLineSpacing(0, 1.15f);
        }
        Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (ok != null) {
            ok.setTextColor(Color.parseColor("#3E2723"));
        }
    }

    /** 加上右上角的「？」並在第一次打開時顯示標準小卡。 */
    static void attach(Activity activity, String key) {
        attach(activity, key, () -> showCard(activity, key));
    }

    /** 同上，但說明的樣子由呼叫端決定(例如單詞練習原本的圖解)。 */
    static void attach(Activity activity, String key, Runnable show) {
        addHelpButton(activity, show);
        if (consumeFirstTime(activity, key)) {
            // 等畫面畫好再跳，避免跟 onCreate 裡的其他對話框搶順序
            activity.getWindow().getDecorView().post(show);
        }
    }

    /**
     * 畫面右上角的圓形「?」。有標題列(Ron App)的畫面放進標題列右側，不會蓋到內容
     * (原本一律疊在內容右上角，台語 TTS 的輸入框等會被蓋住)；沒有標題列的畫面才疊在內容右上角。
     */
    static void addHelpButton(Activity activity, Runnable onClick) {
        float dp = activity.getResources().getDisplayMetrics().density;
        TextView help = helpButton(activity, onClick);
        int size = (int) (40 * dp);
        if (activity instanceof androidx.appcompat.app.AppCompatActivity) {
            androidx.appcompat.app.ActionBar bar = ((androidx.appcompat.app.AppCompatActivity) activity).getSupportActionBar();
            if (bar != null && bar.isShowing()) {
                androidx.appcompat.app.ActionBar.LayoutParams lp = new androidx.appcompat.app.ActionBar.LayoutParams(
                        size, size, Gravity.END | Gravity.CENTER_VERTICAL);
                lp.rightMargin = (int) (12 * dp);
                bar.setDisplayShowCustomEnabled(true);
                bar.setCustomView(help, lp);
                return;
            }
        }
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) {
            return;
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.END);
        lp.topMargin = (int) (8 * dp);
        lp.rightMargin = (int) (8 * dp);
        content.addView(help, lp);
    }

    private static TextView helpButton(Activity activity, Runnable onClick) {
        float dp = activity.getResources().getDisplayMetrics().density;
        TextView help = new TextView(activity);
        // 全形「？」的字形本身偏左，用半形 ? 才會在圓圈正中間
        help.setText("?");
        help.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        help.setIncludeFontPadding(false);
        help.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        help.setTextColor(Color.parseColor("#3E2723"));
        help.setGravity(Gravity.CENTER);
        help.setContentDescription("怎麼用");
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#F7E3A1"));
        bg.setStroke((int) (1.5f * dp), Color.parseColor("#8D6E63"));
        help.setBackground(bg);
        help.setElevation(4 * dp);
        help.setOnClickListener(v -> onClick.run());
        return help;
    }
}
