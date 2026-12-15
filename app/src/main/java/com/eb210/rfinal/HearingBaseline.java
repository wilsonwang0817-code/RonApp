package com.eb210.rfinal;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 耳機校正：每副耳機(連同測試音量)各存一份「聽力正常的人用這副耳機量到的聽閾」。
 * 手機量到的 dB 是相對於數位音量的值，同時包含了耳機的頻率響應(例如小耳機低頻放不出來)；
 * 減掉校正值之後才是「比正常聽力差多少 dB」，才能拿來決定補償量。
 * 這跟臨床聽力計出廠時用「正常聽力的平均聽閾」校正耳機是同樣的概念：正常聽力量出 0 dB 代表校正正確，
 * 系統本身是給聽損者用的。每份校正檔可以存多次量測，每個頻率取中間值，降低單次量測的誤差。
 */
final class HearingBaseline {

    /** 校正值本身就高於這個值的頻率，代表耳機在該頻率幾乎沒有可用範圍(上限 80dB)，視為無法測量、不補償。 */
    static final int UNMEASURABLE_DB = 60;
    /** 校正一副耳機需要的量測次數。 */
    static final int RUNS_PER_CALIBRATION = 3;

    private static final String PREFS = "MyPreferences";
    /** 10/19 以前只能存一份基準的舊格式，讀到時轉成一份校正檔。 */
    private static final String OLD_KEY = "pureToneBaseline";
    private static final String KEY = "headphoneCalibrations";

    static class Data {
        /** 設備條件(測試音量＋輸出裝置與型號)，用來對應目前連接的耳機。 */
        String conditions;
        /** 顯示名稱，例如「藍牙耳機（QCY T13 X）」。 */
        String name;
        /** 最後一次更新的日期(yyyy-MM-dd)；舊格式轉過來的沒有日期。 */
        String updated;
        /** 校正時的作答說明版本；校正與測試的判斷標準要一致。舊格式轉過來的沒有。 */
        String instructions;
        List<Map<Integer, Integer>> runs = new ArrayList<>();
    }

    private HearingBaseline() {
    }

    // ---------- 讀寫(純 Java，可單元測試) ----------

    /** 解析存檔；新格式不存在時把舊格式的單一基準轉成一份校正檔。 */
    static Map<String, Data> parse(String json, String oldJson) {
        Gson gson = new Gson();
        Map<String, Data> profiles = new LinkedHashMap<>();
        if (json != null) {
            try {
                Map<String, Data> parsed = gson.fromJson(json, new TypeToken<LinkedHashMap<String, Data>>() {
                }.getType());
                if (parsed != null) {
                    profiles.putAll(parsed);
                }
            } catch (RuntimeException ignored) {
                // 存檔壞掉時當作沒有校正，不讓測試畫面閃退
            }
        } else if (oldJson != null) {
            try {
                Data old = gson.fromJson(oldJson, Data.class);
                if (old != null && old.conditions != null && old.runs != null && !old.runs.isEmpty()) {
                    old.name = nameFromConditions(old.conditions);
                    profiles.put(old.conditions, old);
                }
            } catch (RuntimeException ignored) {
            }
        }
        for (Data d : profiles.values()) {
            if (d.runs == null) {
                d.runs = new ArrayList<>();
            }
        }
        return profiles;
    }

    static String toJson(Map<String, Data> profiles) {
        return new Gson().toJson(profiles);
    }

    /** 從條件字串「媒體音量 13/25｜輸出：藍牙耳機（QCY T13 X）」取出輸出裝置的部分當名稱。 */
    static String nameFromConditions(String conditions) {
        int i = conditions.indexOf("輸出：");
        return i >= 0 ? conditions.substring(i + 3) : conditions;
    }

    /** 各頻率的校正值：取所有量測中有量到該頻率的中間值(偶數次時取中間兩個的平均)。 */
    static Map<Integer, Integer> medians(Data data) {
        Map<Integer, List<Integer>> byFreq = new HashMap<>();
        for (Map<Integer, Integer> run : data.runs) {
            for (Map.Entry<Integer, Integer> e : run.entrySet()) {
                List<Integer> values = byFreq.get(e.getKey());
                if (values == null) {
                    values = new ArrayList<>();
                    byFreq.put(e.getKey(), values);
                }
                values.add(e.getValue());
            }
        }
        Map<Integer, Integer> result = new HashMap<>();
        for (Map.Entry<Integer, List<Integer>> e : byFreq.entrySet()) {
            List<Integer> values = e.getValue();
            Collections.sort(values);
            int n = values.size();
            int median = n % 2 == 1
                    ? values.get(n / 2)
                    : (int) Math.round((values.get(n / 2 - 1) + values.get(n / 2)) / 2.0);
            result.put(e.getKey(), median);
        }
        return result;
    }

    // ---------- SharedPreferences ----------

    static Map<String, Data> loadAll(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return parse(prefs.getString(KEY, null), prefs.getString(OLD_KEY, null));
    }

    /** 目前耳機的校正檔；沒有校正過時回傳 runs 為空的 Data。 */
    static Data forConditions(Context context, String conditions) {
        Data d = loadAll(context).get(conditions);
        if (d == null) {
            d = new Data();
            d.conditions = conditions;
            d.name = nameFromConditions(conditions);
        }
        return d;
    }

    /** 這副耳機加入一次量測。 */
    static Data addRun(Context context, Map<Integer, Integer> run, String conditions) {
        Map<String, Data> all = loadAll(context);
        Data d = all.get(conditions);
        if (d == null) {
            d = new Data();
            d.conditions = conditions;
            d.name = nameFromConditions(conditions);
            all.put(conditions, d);
        }
        d.runs.add(new HashMap<>(run));
        d.updated = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
        d.instructions = FreqLinearMapping.INSTRUCTIONS;
        save(context, all);
        return d;
    }

    static void delete(Context context, String conditions) {
        Map<String, Data> all = loadAll(context);
        all.remove(conditions);
        save(context, all);
    }

    private static void save(Context context, Map<String, Data> all) {
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        editor.putString(KEY, toJson(all));
        editor.remove(OLD_KEY); // 已轉成新格式
        editor.apply();
    }
}
