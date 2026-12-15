package com.eb210.rfinal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 語速練習的個人目標：天生語速較慢的使用者，跟標準發音比永遠是「太慢」，看不出進步。
 * 所以先用前幾次錄音量出「起點」(倍數 = 使用者時間 ÷ 標準時間 的中位數)，目標從起點出發，
 * 達標夠多次才往標準靠近一步，一直沒達標就退回上一步。
 *
 * 純計算、不碰 Android API，狀態用 {@link #serialize()} 存成字串放進 SharedPreferences。
 */
final class SpeechRateGoal {

    /** 前幾次有效錄音拿來建立起點。 */
    static final int BASELINE_TAKES = 5;
    /** 最終目標：跟現有「偏慢」門檻一致，1.5 倍內算正常。 */
    static final double FINAL_RATIO = 1.5;
    /** 每前進一步，縮短剩下差距的比例。 */
    static final double STEP_FRACTION = 0.2;
    /** 最近 WINDOW 次裡達標 HITS_TO_ADVANCE 次就前進一步。 */
    static final int WINDOW = 5;
    static final int HITS_TO_ADVANCE = 3;
    /** 連續這麼多次沒達標就退回上一步，避免挫折。 */
    static final int MISSES_TO_STEP_BACK = 5;
    /** 離最終目標這麼近時直接到終點，免得無限逼近。 */
    private static final double SNAP = 0.05;

    enum Event { BASELINE_PROGRESS, BASELINE_DONE, HIT, MISS, ADVANCED, STEPPED_BACK }

    static final class Outcome {
        final Event event;
        /** 這次是否達到(錄音前的)目標；建立起點期間一律 false。 */
        final boolean hit;
        /** 錄音前的目標(建立起點期間為 NaN)。 */
        final double targetBefore;

        Outcome(Event event, boolean hit, double targetBefore) {
            this.event = event;
            this.hit = hit;
            this.targetBefore = targetBefore;
        }
    }

    private final List<Double> baselineTakes = new ArrayList<>();
    private double baseline = Double.NaN;
    private double target = Double.NaN;
    /** 之前的目標，退回時使用。 */
    private final List<Double> previousTargets = new ArrayList<>();
    /** 目前這個目標下最近的達標紀錄(最多 WINDOW 筆)。 */
    private final List<Boolean> window = new ArrayList<>();
    /** 跟 window 一一對應的倍數；前進時用來確認新目標至少跟上使用者已經做到的程度。 */
    private final List<Double> windowRatios = new ArrayList<>();
    private int consecutiveMisses = 0;

    boolean hasBaseline() {
        return !Double.isNaN(baseline);
    }

    int baselineCount() {
        return baselineTakes.size();
    }

    double baseline() {
        return baseline;
    }

    double target() {
        return target;
    }

    boolean reachedFinal() {
        return hasBaseline() && target <= FINAL_RATIO + 1e-9;
    }

    /**
     * 記錄一次錄音的倍數。fast = 念得比標準快很多(低於 FAST_RATIO)：建立起點時不採用(不是自然語速)，
     * 練習時不算達標也不算失敗(已經夠快，問題是念不清楚，不該因此退回目標)。
     */
    Outcome record(double ratio, boolean fast) {
        if (!hasBaseline()) {
            if (!fast) {
                baselineTakes.add(ratio);
            }
            if (baselineTakes.size() < BASELINE_TAKES) {
                return new Outcome(Event.BASELINE_PROGRESS, false, Double.NaN);
            }
            baseline = median(baselineTakes);
            target = baseline <= FINAL_RATIO ? FINAL_RATIO : step(baseline);
            return new Outcome(Event.BASELINE_DONE, false, Double.NaN);
        }

        double before = target;
        if (fast) {
            return new Outcome(Event.MISS, false, before);
        }
        boolean hit = ratio <= target;
        window.add(hit);
        windowRatios.add(ratio);
        if (window.size() > WINDOW) {
            window.remove(0);
            windowRatios.remove(0);
        }
        consecutiveMisses = hit ? 0 : consecutiveMisses + 1;

        if (hit && !reachedFinal() && countHits() >= HITS_TO_ADVANCE) {
            previousTargets.add(target);
            // 實測(10/21)：起點 4.6 倍的人連續念到 0.9~1.1 倍，照 20% 一步只到 3.48，還要十幾輪才到終點。
            // 所以新目標取「前進一步」與「達標裡最慢的一次」比較嚴的那個：進步快的直接跟上，慢慢進步的不受影響。
            double next = Math.min(step(target), slowestHit());
            target = next - FINAL_RATIO < SNAP ? FINAL_RATIO : round2(next);
            window.clear();
            windowRatios.clear();
            consecutiveMisses = 0;
            return new Outcome(Event.ADVANCED, true, before);
        }
        // 退回上一個目標；第一個目標就一直達不到時(11/04 實機)，退回起點(自己平常的速度)，不要卡在達不到的目標
        boolean canStepBack = !previousTargets.isEmpty() || target < baseline;
        if (!hit && consecutiveMisses >= MISSES_TO_STEP_BACK && canStepBack) {
            target = previousTargets.isEmpty() ? round2(baseline) : previousTargets.remove(previousTargets.size() - 1);
            window.clear();
            windowRatios.clear();
            consecutiveMisses = 0;
            return new Outcome(Event.STEPPED_BACK, false, before);
        }
        return new Outcome(hit ? Event.HIT : Event.MISS, hit, before);
    }

    /** 目前視窗裡達標的倍數中最大(最慢)的一次。 */
    private double slowestHit() {
        double max = 0;
        for (int i = 0; i < window.size(); i++) {
            if (window.get(i)) {
                max = Math.max(max, windowRatios.get(i));
            }
        }
        return max;
    }

    private int countHits() {
        int n = 0;
        for (boolean b : window) {
            if (b) {
                n++;
            }
        }
        return n;
    }

    private static double step(double from) {
        double next = from - STEP_FRACTION * (from - FINAL_RATIO);
        return next - FINAL_RATIO < SNAP ? FINAL_RATIO : round2(next);
    }

    private static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    static double median(List<Double> values) {
        double[] a = new double[values.size()];
        for (int i = 0; i < a.length; i++) {
            a[i] = values.get(i);
        }
        Arrays.sort(a);
        int m = a.length / 2;
        return a.length % 2 == 1 ? a[m] : (a[m - 1] + a[m]) / 2;
    }

    // ---- 存取：一行文字，欄位以 | 分隔，清單以 , 分隔 ----

    String serialize() {
        return join(baselineTakes) + "|" + baseline + "|" + target + "|" + join(previousTargets)
                + "|" + joinBool(window) + "|" + consecutiveMisses + "|" + join(windowRatios);
    }

    /** 解析失敗(格式不對、舊版資料)時回傳全新的狀態，等於重新建立起點。 */
    static SpeechRateGoal deserialize(String s) {
        SpeechRateGoal g = new SpeechRateGoal();
        if (s == null || s.isEmpty()) {
            return g;
        }
        try {
            String[] f = s.split("\\|", -1);
            if (f.length != 6 && f.length != 7) {
                return new SpeechRateGoal();
            }
            g.baselineTakes.addAll(parseList(f[0]));
            g.baseline = Double.parseDouble(f[1]);
            g.target = Double.parseDouble(f[2]);
            g.previousTargets.addAll(parseList(f[3]));
            for (String b : f[4].isEmpty() ? new String[0] : f[4].split(",")) {
                g.window.add("1".equals(b));
            }
            g.consecutiveMisses = Integer.parseInt(f[5]);
            if (f.length == 7) {
                g.windowRatios.addAll(parseList(f[6]));
            } else {
                // 舊版(6 欄)沒存倍數：達標的當作剛好等於目標(不影響前進幅度)
                for (boolean b : g.window) {
                    g.windowRatios.add(b ? g.target : Double.MAX_VALUE);
                }
            }
            if (g.windowRatios.size() != g.window.size()) {
                return new SpeechRateGoal();
            }
            return g;
        } catch (RuntimeException e) {
            return new SpeechRateGoal();
        }
    }

    private static String join(List<Double> list) {
        StringBuilder sb = new StringBuilder();
        for (double v : list) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(String.format(Locale.US, "%.3f", v));
        }
        return sb.toString();
    }

    private static String joinBool(List<Boolean> list) {
        StringBuilder sb = new StringBuilder();
        for (boolean b : list) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(b ? '1' : '0');
        }
        return sb.toString();
    }

    private static List<Double> parseList(String s) {
        List<Double> out = new ArrayList<>();
        if (!s.isEmpty()) {
            for (String p : s.split(",")) {
                out.add(Double.parseDouble(p));
            }
        }
        return out;
    }
}
