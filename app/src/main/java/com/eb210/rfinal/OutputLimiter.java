package com.eb210.rfinal;

/**
 * 補償後音訊的輸出限幅器(look-ahead peak limiter)，取代原本超過範圍就硬截斷的作法。
 * 硬截斷會把波峰削平、產生刺耳的破音；限幅器是在波峰來之前先平滑地把整體音量壓下來，
 * 波峰過後再慢慢放回，輸出保證不超過 CEILING。
 * 單詞練習的音檔是整段算完才播放，可以直接往後看，所以不需要即時處理的延遲。
 */
final class OutputLimiter {

    /** 輸出上限(約 −1 dBFS)，留一點餘裕給 16-bit 轉換。 */
    static final double CEILING = 0.89;
    /** 往前預看與起始斜坡的長度(ms)：波峰前這麼久就開始壓。 */
    private static final double ATTACK_MS = 5;
    /** 壓完之後放回原音量的時間常數(ms)。 */
    private static final double RELEASE_MS = 80;

    /** 上一次處理的統計，寫進 log 和報告用。 */
    static final class Stats {
        double inputPeak;
        double maxReductionDb;
        double limitedPercent;

        @Override
        public String toString() {
            return String.format(java.util.Locale.US, "輸入峰值 %.2f（%.1f dBFS）、最大壓縮 %.1f dB、受限樣本 %.1f%%",
                    inputPeak, 20 * Math.log10(Math.max(inputPeak, 1e-9)), maxReductionDb, limitedPercent);
        }
    }

    private OutputLimiter() {
    }

    /** 就地處理 signal(範圍 ±1.0)，回傳統計。 */
    static Stats process(double[] signal, int sampleRate) {
        Stats stats = new Stats();
        int n = signal.length;
        if (n == 0) {
            return stats;
        }
        int look = Math.max(1, (int) (sampleRate * ATTACK_MS / 1000));
        double release = 1 - Math.exp(-1.0 / (sampleRate * RELEASE_MS / 1000));

        // 1. 每個樣本「最多能用多少增益」才不會超過上限
        double[] need = new double[n];
        for (int i = 0; i < n; i++) {
            double a = Math.abs(signal[i]);
            if (Double.isNaN(a)) {
                signal[i] = 0;
                a = 0;
            }
            stats.inputPeak = Math.max(stats.inputPeak, a);
            need[i] = a > CEILING ? CEILING / a : 1;
        }
        if (stats.inputPeak <= CEILING) {
            return stats; // 沒有任何樣本超過，原樣輸出
        }

        // 2. 前後 look 個樣本內取最小值，再做同寬的移動平均：
        //    平均的每一項都 ≤ need[i]，所以結果仍不超過上限，而且變成平滑的斜坡
        double[] smooth = boxAverage(slidingMin(need, look), look);

        // 3. 放回(release)：增益只能慢慢回升，而且永遠不超過 smooth
        double g = smooth[0];
        int limited = 0;
        double minGain = 1;
        for (int i = 0; i < n; i++) {
            g = Math.min(smooth[i], g + (1 - g) * release);
            signal[i] *= g;
            if (g < 0.999) {
                limited++;
            }
            minGain = Math.min(minGain, g);
        }
        stats.maxReductionDb = -20 * Math.log10(minGain);
        stats.limitedPercent = 100.0 * limited / n;
        return stats;
    }

    /** out[i] = min(x[i-r .. i+r])，超出兩端不計。 */
    private static double[] slidingMin(double[] x, int r) {
        int n = x.length;
        double[] out = new double[n];
        java.util.ArrayDeque<Integer> dq = new java.util.ArrayDeque<>();
        int next = 0;
        for (int i = 0; i < n; i++) {
            while (next < n && next <= i + r) {
                while (!dq.isEmpty() && x[dq.peekLast()] >= x[next]) {
                    dq.pollLast();
                }
                dq.addLast(next++);
            }
            while (dq.peekFirst() < i - r) {
                dq.pollFirst();
            }
            out[i] = x[dq.peekFirst()];
        }
        return out;
    }

    /**
     * out[i] = x[i-r .. i+r] 的平均。超出兩端的位置用端點值補(不能補 1，否則開頭或結尾
     * 5 ms 內的波峰會壓不夠；端點值本身是最小值濾波的結果，仍 ≤ 附近每個樣本的上限)。
     */
    private static double[] boxAverage(double[] x, int r) {
        int n = x.length;
        double[] prefix = new double[n + 1];
        for (int i = 0; i < n; i++) {
            prefix[i + 1] = prefix[i] + x[i];
        }
        double[] out = new double[n];
        int width = 2 * r + 1;
        for (int i = 0; i < n; i++) {
            int lo = i - r;
            int hi = i + r;
            double sum = prefix[Math.min(n - 1, hi) + 1] - prefix[Math.max(0, lo)];
            if (lo < 0) {
                sum += -lo * x[0];
            }
            if (hi > n - 1) {
                sum += (hi - (n - 1)) * x[n - 1];
            }
            out[i] = sum / width;
        }
        return out;
    }
}
