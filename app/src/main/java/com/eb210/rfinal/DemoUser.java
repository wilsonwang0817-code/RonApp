package com.eb210.rfinal;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;

import java.util.List;
import java.util.Map;

/**
 * 展示用的使用者「展示」：報告或給別人看時用，每個功能打開就有內容可以看。
 * - 聽力：示範聽損(高頻下降型)，示範模式開著，單詞練習會套用示範的補償(不動真正使用者的資料、也不寫耳機校正)
 * - 錯題練習：幾個常錯的字；送氣練習：兩個需加強的字；語速練習：已量好起點、目標進行中
 * - 說明小卡都標成看過，不會一直跳出來
 * 已經有「展示」使用者時，清掉它的資料重建。
 */
final class DemoUser {

    static final String NAME = "展示";

    private DemoUser() {
    }

    /** 建立(或重建)展示使用者並切換過去；回傳它的 id。 */
    static String create(Context context) {
        UserProfileList list = UserProfiles.load(context);
        for (UserProfileList.Profile p : list.all()) {
            // 只清掉以前建立的展示使用者(有自己的檔名後綴)；第一位使用者用的是共用檔案，不能整份清掉
            if (NAME.equals(p.name) && !p.suffix.isEmpty()) {
                UserProfiles.delete(context, p.id); // 清掉舊的資料，重建一份乾淨的
                list = UserProfiles.load(context);
                break;
            }
        }
        UserProfileList.Profile p = list.add(NAME, System.currentTimeMillis());
        list.setCurrent(p.id);
        UserProfiles.save(context, list);
        seed(context);
        return p.id;
    }

    private static void seed(Context context) {
        SharedPreferences.Editor main = UserProfiles.prefs(context, UserProfiles.MAIN_PREFS).edit();

        // 聽力：存一份測過的結果(數值就是示範聽損)，示範模式開著 → 結果頁直接顯示示範曲線與補償
        LastHearingTest last = new LastHearingTest();
        last.thresholds.putAll(FreqLinearMapping.demoHearingLoss());
        last.deviceConditions = "媒體音量 19/25｜輸出：" + HeadphoneDetector.SPEAKER;
        last.date = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
        last.instructions = FreqLinearMapping.INSTRUCTIONS;
        last.envOverallDb = -62.0;
        last.envBandDb = new double[]{-75, -72, -74, -80, -85, -88, -88};
        last.maskedNoiseDb = new java.util.HashMap<>();
        last.save(context);
        Map<Integer, Double> gains = CompensationFormula.CURRENT.gains(FreqLinearMapping.demoHearingLoss());
        main.putString("gaincurve", new Gson().toJson(curve(gains)));
        main.putBoolean(FreqLinearMapping.PREF_DEMO_IN_PRACTICE, true);
        main.putBoolean(MainActivitya.PREF_PRACTICED, true);
        // 連續天數不預填(11/04：新建的展示帳號一練就變 6 天，看起來像 bug)，從 0 天開始
        for (String[] t : FeatureGuide.TEXTS) {
            main.putBoolean("guideSeen_" + t[0], true);
        }
        main.putBoolean("guideSeen_answer", true);
        main.putBoolean("guideSeen_afterHearing", true);
        main.apply();

        // 錯題與送氣
        PronunciationMistakeDbHelper db = new PronunciationMistakeDbHelper(context);
        try {
            for (int i = 0; i < 4; i++) {
                db.recordMistake("師", "ㄕ", "ㄕ", "ㄙ");
            }
            for (int i = 0; i < 3; i++) {
                db.recordMistake("熱", "ㄖ", "ㄖㄜˋ", "ㄌㄜˋ");
            }
            db.recordMistake("吃", "ㄔ", "ㄔ", "ㄘ");
            db.recordMistake("吃", "ㄔ", "ㄔ", "ㄘ");
            db.recordMistake("魚", "ˊ", "ㄩˊ", "ㄩˋ");
            db.recordAspiration("怕", "ㄆ", "ㄆㄚˋ", "NEED_MORE_AIR");
            db.recordAspiration("苦", "ㄎ", "ㄎㄨˇ", "NEED_MORE_AIR");
        } finally {
            db.close();
        }

        // 語速：5 次建立起點(約 2.6 倍)，之後幾次練習，目標已經往標準靠近一步
        SpeechRateGoal goal = new SpeechRateGoal();
        for (double r : new double[]{2.7, 2.5, 2.6, 2.8, 2.6, 2.3, 2.2, 2.4, 2.1}) {
            goal.record(r, false);
        }
        UserProfiles.prefs(context, UserProfiles.SPEECH_PREFS).edit()
                .putString("personalGoal", goal.serialize()).apply();
    }

    /** 跟聽力測試結果頁一樣：各頻率增益 → 513 點的平滑補償曲線。 */
    private static double[] curve(Map<Integer, Double> gains) {
        List<Map.Entry<Integer, Double>> sorted = new java.util.ArrayList<>(gains.entrySet());
        sorted.sort((a, b) -> Integer.compare(a.getKey(), b.getKey()));
        double[] f = new double[sorted.size()], g = new double[sorted.size()];
        for (int i = 0; i < sorted.size(); i++) {
            f[i] = sorted.get(i).getKey();
            g[i] = Math.round(sorted.get(i).getValue());
        }
        return GainCurveInterpolator.curve(f, g, 1024 / 2 + 1, (double) FreqLinearMapping.project_sr / 1024);
    }
}
