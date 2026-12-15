package com.eb210.rfinal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 判斷一段錄音裡有沒有人說話：用「最大音量比背景高多少」，而不是固定門檻。
 * 不同錄音來源的背景差很多：單詞練習(預設 MIC)手機上安靜時每段最大值就有 60~65，
 * 調音器(VOICE_RECOGNITION)背景只有 40~48，固定 60 的門檻在單詞練習會把安靜的錄音當成有說話。
 */
final class SpeechPresence {

    /** 最大音量要比背景(第 20 百分位)高這麼多才算有說話。安靜時實測只差 3~5，說話時差 15 以上。 */
    static final double MIN_RISE = 12;

    private SpeechPresence() {
    }

    /** levels：錄音期間每段(chunk)的最大音量；開頭麥克風還沒啟動的 0 不算。 */
    static boolean heard(List<Double> levels) {
        List<Double> v = new ArrayList<>();
        for (Double d : levels) {
            if (d != null && d >= 1) {
                v.add(d);
            }
        }
        if (v.size() < 3) {
            return false;
        }
        Collections.sort(v);
        double floor = v.get((int) (v.size() * 0.2));
        double peak = v.get(v.size() - 1);
        return peak - floor >= MIN_RISE;
    }
}
