package com.eb210.rfinal;

import android.content.Context;

/**
 * 注音字型(注音粉圓 BpmfHuninn，ButTaiwan/bpmfvs)的多音字：字型用 Unicode 異體字選擇符(IVS)切換讀音，
 * 在字後面接 U+E01E1 就會顯示第二種讀音。實測(11/04)：
 * - 「率」預設就是 ㄌㄩˋ(頻率)，加 E01E1 才是 ㄕㄨㄞˋ → 頻率不用特別處理。
 * - 「子」預設是 ㄗˇ，加 E01E1 是輕聲 ˙ㄗ(包子、鞋子)。
 * 原本的華康標楷注音字是換用同一個 ttc 裡的「破音字1」字型，換字型後改成插入選擇符。
 */
final class PolyphoneText {

    /** 選第二種讀音的異體字選擇符(VS18，U+E01E1)。 */
    static final String SECOND_READING = new String(Character.toChars(0xE01E1));

    private PolyphoneText() {
    }

    /** 「率」顯示 ㄌㄩˋ(頻率、效率)：新字型預設就是這個讀音，原樣回傳(保留介面，呼叫端不用改)。 */
    static CharSequence withLvReading(Context context, String text) {
        return text;
    }

    /**
     * 「子」當詞尾(前面接著別的中文字)時念輕聲 ˙ㄗ，例如包子、鞋子、橘子；預設字型會標成 ㄗˇ。
     * 本來就念 ㄗˇ 的詞(電子、孔子、種子…)列為例外；「子」在開頭(子彈)也維持 ㄗˇ。
     */
    private static final String[] ZI_THIRD_TONE_WORDS = {
            "電子", "原子", "分子", "質子", "中子", "粒子", "離子", "因子", "量子",
            "孔子", "孟子", "老子", "莊子", "天子", "太子", "君子", "弟子", "才子", "學子", "遊子", "赤子",
            "男子", "女子", "種子", "瓜子", "棋子"};

    /** 在念輕聲的「子」後面插入選擇符，讓字型顯示 ˙ㄗ。text 為 null 時原樣回傳。 */
    static CharSequence withNeutralZi(Context context, CharSequence text) {
        if (text == null) {
            return null;
        }
        return markNeutralZi(text.toString());
    }

    /** 純字串版本(可單元測試)。 */
    static String markNeutralZi(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 4);
        for (int i = 0; i < s.length(); i++) {
            sb.append(s.charAt(i));
            if (isNeutralZi(s, i)) {
                sb.append(SECOND_READING);
            }
        }
        return sb.toString();
    }

    /** 第 i 個字「子」是否念輕聲：前一個字是中文字，且不在 ㄗˇ 的例外詞裡。 */
    static boolean isNeutralZi(String s, int i) {
        if (i <= 0 || s.charAt(i) != '子') {
            return false;
        }
        char prev = s.charAt(i - 1);
        if (Character.UnicodeScript.of(prev) != Character.UnicodeScript.HAN) {
            return false;
        }
        String pair = s.substring(i - 1, i + 1);
        for (String w : ZI_THIRD_TONE_WORDS) {
            if (w.equals(pair)) {
                return false;
            }
        }
        return true;
    }
}
