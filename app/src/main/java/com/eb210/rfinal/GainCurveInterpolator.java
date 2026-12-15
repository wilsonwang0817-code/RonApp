package com.eb210.rfinal;

/**
 * 把各測試頻率的增益(250~8kHz 的幾個點)內插成 FFT 每個頻率點的連續增益曲線。
 * 用單調三次插值(PCHIP，Fritsch–Carlson)，在對數頻率軸上(跟聽力圖一樣)：
 * - 曲線一定通過每個量測點，而且是平滑的(不像折線在量測點有尖角)；
 * - 不會過衝：兩點之間的值永遠落在兩端點之間，不會算出比兩端都高的增益。
 *   一般的三次樣條在落差大時會凸出去，跟「避免過度增益」的目標衝突，所以不用。
 * 最低測試頻率以下從 0Hz 的 0dB 線性升上來(低頻少補，沿用原本的作法)；最高測試頻率以上維持最高頻的值。
 */
final class GainCurveInterpolator {

    private GainCurveInterpolator() {
    }

    /**
     * @param freqs     測試頻率(Hz)，由小到大、不重複
     * @param gains     各頻率的增益(dB)
     * @param binCount  FFT 頻率點數(frameSize/2+1)
     * @param binHz     每個頻率點的寬度(Hz) = sampleRate / frameSize
     */
    static double[] curve(double[] freqs, double[] gains, int binCount, double binHz) {
        int n = freqs.length;
        double[] out = new double[binCount];
        if (n == 0) {
            return out;
        }
        double[] lx = new double[n];
        for (int i = 0; i < n; i++) {
            lx[i] = Math.log(freqs[i]) / Math.log(2);
        }
        double[] slopes = pchipSlopes(lx, gains);
        for (int b = 0; b < binCount; b++) {
            double hz = b * binHz;
            if (hz <= freqs[0]) {
                out[b] = gains[0] * hz / freqs[0];
            } else if (hz >= freqs[n - 1]) {
                out[b] = gains[n - 1];
            } else {
                out[b] = evaluate(lx, gains, slopes, Math.log(hz) / Math.log(2));
            }
        }
        return out;
    }

    /** 各點的切線斜率(Fritsch–Carlson，端點用 MATLAB pchip 的保形三點公式)。 */
    static double[] pchipSlopes(double[] x, double[] y) {
        int n = x.length;
        double[] d = new double[n];
        if (n < 2) {
            return d;
        }
        double[] h = new double[n - 1];
        double[] delta = new double[n - 1];
        for (int k = 0; k < n - 1; k++) {
            h[k] = x[k + 1] - x[k];
            delta[k] = (y[k + 1] - y[k]) / h[k];
        }
        if (n == 2) {
            d[0] = delta[0];
            d[1] = delta[0];
            return d;
        }
        for (int k = 1; k < n - 1; k++) {
            if (delta[k - 1] * delta[k] <= 0) {
                d[k] = 0; // 轉折點(局部最高或最低)斜率為 0，才不會凸出去
            } else {
                double w1 = 2 * h[k] + h[k - 1];
                double w2 = h[k] + 2 * h[k - 1];
                d[k] = (w1 + w2) / (w1 / delta[k - 1] + w2 / delta[k]);
            }
        }
        d[0] = endSlope(h[0], h[1], delta[0], delta[1]);
        d[n - 1] = endSlope(h[n - 2], h[n - 3], delta[n - 2], delta[n - 3]);
        return d;
    }

    private static double endSlope(double h0, double h1, double del0, double del1) {
        double d = ((2 * h0 + h1) * del0 - h0 * del1) / (h0 + h1);
        if (Math.signum(d) != Math.signum(del0)) {
            return 0;
        }
        if (Math.signum(del0) != Math.signum(del1) && Math.abs(d) > Math.abs(3 * del0)) {
            return 3 * del0;
        }
        return d;
    }

    /** 在 x[0] < xq < x[n-1] 之間求三次 Hermite 插值。 */
    static double evaluate(double[] x, double[] y, double[] d, double xq) {
        int k = 0;
        while (k < x.length - 2 && xq > x[k + 1]) {
            k++;
        }
        double h = x[k + 1] - x[k];
        double t = (xq - x[k]) / h;
        double t2 = t * t, t3 = t2 * t;
        return (2 * t3 - 3 * t2 + 1) * y[k] + (t3 - 2 * t2 + t) * h * d[k]
                + (-2 * t3 + 3 * t2) * y[k + 1] + (t3 - t2) * h * d[k + 1];
    }
}
