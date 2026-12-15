package com.eb210.rfinal;

import android.content.Context;

import com.google.gson.Gson;

import java.util.HashMap;
import java.util.Map;

/**
 * 最近一次純音測試的結果，下次進入聽力測試時直接顯示結果頁(要重測再按「重新測試」)。
 * 存原始聽閾、當時的設備條件(耳機、音量)與環境噪音，重新顯示時才能套用當時那副耳機的校正，而不是現在連接的耳機。
 */
final class LastHearingTest {

    private static final String PREFS = "MyPreferences";
    private static final String KEY = "lastHearingTest";

    /** 各頻率的原始聽閾(dB)。 */
    Map<Integer, Integer> thresholds = new HashMap<>();
    /** 測試時的設備條件，例如「媒體音量 13/25｜輸出：藍牙耳機（QCY T13 X）」。 */
    String deviceConditions;
    /** 測試前環境檢測的整體噪音與各頻段噪音(dBFS)；沒做環境檢測時為 null。 */
    Double envOverallDb;
    double[] envBandDb;
    /**
     * 量測當下低頻被環境噪音蓋過的頻率與噪音量(dBFS)。只重測低頻時，重測的頻率用新的環境檢測判斷，
     * 所以每個頻率各記一份；10/28 以前的結果沒有，讀回時改用 envBandDb 推算。
     */
    Map<Integer, Double> maskedNoiseDb;
    /** 測試日期(yyyy-MM-dd)。 */
    String date;
    /** 測試時的作答說明版本(見 FreqLinearMapping.INSTRUCTIONS)；10/19 以前的結果沒有。 */
    String instructions;

    static LastHearingTest parse(String json) {
        if (json == null) {
            return null;
        }
        try {
            LastHearingTest t = new Gson().fromJson(json, LastHearingTest.class);
            if (t == null || t.thresholds == null || t.thresholds.isEmpty() || t.deviceConditions == null) {
                return null;
            }
            return t;
        } catch (RuntimeException e) {
            return null; // 存檔壞掉時當作沒有上次結果，照常從環境檢測開始
        }
    }

    String toJson() {
        return new Gson().toJson(this);
    }

    static LastHearingTest load(Context context) {
        return parse(UserProfiles.prefs(context, PREFS).getString(KEY, null));
    }

    void save(Context context) {
        UserProfiles.prefs(context, PREFS).edit().putString(KEY, toJson()).apply();
    }
}
