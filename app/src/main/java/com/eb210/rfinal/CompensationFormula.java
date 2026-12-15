package com.eb210.rfinal;

import java.util.HashMap;
import java.util.Map;

/**
 * 聽損(相差值 dB) → 補償增益(dB) 的處方公式。三種並存，讓使用者在結果頁切換比較。
 * 輸入是「比基準(正常聽力)差多少 dB」；手機量測沒有臨床校正，算出的只是相對參考，不是臨床處方。
 * 所有公式的結果都限制在 0 ~ FreqLinearMapping.MAX_COMPENSATION_GAIN_DB 之間。
 */
enum CompensationFormula {

    /** 原本的作法：超過 20 dB 的部分全部補回來。 */
    CURRENT("現行") {
        @Override
        double rawGain(int freq, double loss, double nalX) {
            return loss - FreqLinearMapping.COMPENSATION_THRESHOLD_DB;
        }
    },
    /** 半增益法(1944)：補聽損的一半。 */
    HALF_GAIN("半增益") {
        @Override
        double rawGain(int freq, double loss, double nalX) {
            return loss * 0.5;
        }
    },
    /**
     * NAL-R(Byrne & Dillon, 1986)：G = X + 0.31·H + k(f)，X = 0.05 ×(500、1k、2kHz 聽損合計)。
     * 斜率約 1/3、低頻刻意少補，避免放大低頻噪音蓋掉語音。
     */
    NAL_R("NAL-R") {
        @Override
        double rawGain(int freq, double loss, double nalX) {
            return nalX + 0.31 * loss + nalK(freq);
        }
    };

    final String label;

    CompensationFormula(String label) {
        this.label = label;
    }

    abstract double rawGain(int freq, double loss, double nalX);

    /** 各測試頻率的聽損 → 各頻率增益(已限制在 0 ~ 上限)。 */
    Map<Integer, Double> gains(Map<Integer, Integer> hearingLoss) {
        double nalX = nalX(hearingLoss);
        Map<Integer, Double> result = new HashMap<>();
        for (Map.Entry<Integer, Integer> e : hearingLoss.entrySet()) {
            double g = rawGain(e.getKey(), e.getValue(), nalX);
            result.put(e.getKey(), Math.min(FreqLinearMapping.MAX_COMPENSATION_GAIN_DB, Math.max(0, g)));
        }
        return result;
    }

    /** NAL-R 的 X：0.05 ×(500+1k+2k 聽損合計)；缺頻率時用已量到的平均換算(0.15 × 平均)。 */
    private static double nalX(Map<Integer, Integer> hearingLoss) {
        double sum = 0;
        int n = 0;
        for (int f : new int[]{500, 1000, 2000}) {
            Integer h = hearingLoss.get(f);
            if (h != null) {
                sum += h;
                n++;
            }
        }
        return n == 0 ? 0 : 0.15 * sum / n;
    }

    /** NAL-R 各頻率修正值 k(f)。原表只到 6kHz，8kHz 沿用 6kHz 的 −2。 */
    private static double nalK(int freq) {
        if (freq <= 250) return -17;
        if (freq <= 500) return -8;
        if (freq <= 750) return -3;
        if (freq <= 1500) return 1;
        if (freq <= 2000) return -1;
        return -2;
    }

    static CompensationFormula fromName(String name) {
        for (CompensationFormula f : values()) {
            if (f.name().equals(name)) {
                return f;
            }
        }
        return CURRENT;
    }
}
