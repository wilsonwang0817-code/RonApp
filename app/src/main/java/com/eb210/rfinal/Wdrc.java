package com.eb210.rfinal;

/**
 * WDRC(寬動態範圍壓縮)：每一幀(STFT 每 16 ms)依各頻段當下的大小聲調整增益，小聲的補足、大聲的少補。
 * 用來處理招募現象：聽損者「剛好聽到」的門檻升高了，「受不了」的上限卻沒變，固定增益會讓大聲的部分刺耳。
 *
 * 設計(初步，參數皆為暫定值)：
 * - 處方公式算出的增益當作「小聲時的增益」；頻段音量超過壓縮門檻時，超出的部分依壓縮比減少增益。
 *   所以 WDRC 的增益一定介於 0 和原本的固定增益之間：只會比現行少補，不會多補，也不會比原音更小聲。
 * - 壓縮門檻：我們的 dB 沒有校正成實際音壓，所以不用臨床的 45 dB SPL，改用「這個音檔該頻段的平均音量 −10 dB」。
 *   示範音檔是固定錄好的，用錄音本身當參考是合理的。
 * - 壓縮比：依該頻段的增益決定，增益 0 → 1:1(不壓)、+20 → 1.5:1、+40 → 2:1。補得越多的頻段壓得越多。
 *   這是經驗範圍的簡化，不是 NAL-NL2(商用處方，公式不公開)。
 * - 起始時間約 1 幀(16 ms，STFT 的最小單位)、釋放 80 ms；起始偏慢反而能保留 ㄅ／ㄆ 爆破瞬間的 VOT 線索。
 */
final class Wdrc {

    static final int[] BAND_CENTERS = {250, 500, 1000, 2000, 4000, 8000};
    static final double CT_BELOW_REFERENCE_DB = 10;
    static final double ATTACK_MS = 16;
    static final double RELEASE_MS = 80;
    /** 計算參考音量時，比該頻段最大幀小這麼多以上的幀視為靜音、不納入。 */
    private static final double ACTIVE_RANGE_DB = 40;
    private static final double MAX_RATIO = 2.0;

    private Wdrc() {
    }

    /** 增益(dB) → 壓縮比。 */
    static double ratioForGain(double gainDb) {
        return Math.min(MAX_RATIO, 1 + Math.max(0, gainDb) / FreqLinearMapping.MAX_COMPENSATION_GAIN_DB);
    }

    /**
     * @param binPower   [幀][頻率點] 的能量(|X|²)
     * @param staticGain 各頻率點的固定增益(dB)，即目前的補償曲線
     * @param binHz      每個頻率點的寬度(Hz)
     * @param hopMs      幀與幀的間隔(ms)
     * @return [幀][頻率點] 的增益(dB)，每個值都在 0 ~ staticGain 之間
     */
    static double[][] frameGains(double[][] binPower, double[] staticGain, double binHz, double hopMs) {
        int frames = binPower.length;
        int bins = staticGain.length;
        int nb = BAND_CENTERS.length;
        int[] bandOf = new int[bins];
        for (int k = 0; k < bins; k++) {
            bandOf[k] = bandIndex(k * binHz);
        }

        // 1. 每幀各頻段音量(dB)
        double[][] level = new double[frames][nb];
        for (int f = 0; f < frames; f++) {
            double[] sum = new double[nb];
            for (int k = 0; k < bins; k++) {
                sum[bandOf[k]] += binPower[f][k];
            }
            for (int b = 0; b < nb; b++) {
                level[f][b] = 10 * Math.log10(sum[b] + 1e-12);
            }
        }

        // 2. 各頻段的壓縮門檻 = 有聲幀的平均能量 − 10 dB；壓縮比依該頻段中心頻率的增益
        double[] ct = new double[nb];
        double[] ratio = new double[nb];
        for (int b = 0; b < nb; b++) {
            double max = Double.NEGATIVE_INFINITY;
            for (int f = 0; f < frames; f++) {
                max = Math.max(max, level[f][b]);
            }
            double sum = 0;
            int count = 0;
            for (int f = 0; f < frames; f++) {
                if (level[f][b] > max - ACTIVE_RANGE_DB) {
                    sum += Math.pow(10, level[f][b] / 10);
                    count++;
                }
            }
            ct[b] = (count == 0 ? max : 10 * Math.log10(sum / count)) - CT_BELOW_REFERENCE_DB;
            int centerBin = (int) Math.round(BAND_CENTERS[b] / binHz);
            ratio[b] = ratioForGain(staticGain[Math.min(bins - 1, centerBin)]);
        }

        // 3. 平滑音量(起始快、釋放慢)，算出各頻段每幀要減少的增益，再在頻段之間平滑銜接到每個頻率點
        double attack = 1 - Math.exp(-hopMs / ATTACK_MS);
        double release = 1 - Math.exp(-hopMs / RELEASE_MS);
        double[] smooth = new double[nb];
        for (int b = 0; b < nb; b++) {
            smooth[b] = frames > 0 ? level[0][b] : 0;
        }
        double[][] gains = new double[frames][bins];
        double[] reduction = new double[nb];
        for (int f = 0; f < frames; f++) {
            for (int b = 0; b < nb; b++) {
                double coef = level[f][b] > smooth[b] ? attack : release;
                smooth[b] += coef * (level[f][b] - smooth[b]);
                reduction[b] = Math.max(0, smooth[b] - ct[b]) * (1 - 1 / ratio[b]);
            }
            for (int k = 0; k < bins; k++) {
                if (staticGain[k] <= 0) {
                    gains[f][k] = staticGain[k]; // 不補償或微調成調小的頻率：壓縮只減少「放大」，原樣保留
                    continue;
                }
                double r = interpolateReduction(reduction, k * binHz);
                gains[f][k] = Math.max(0, Math.min(staticGain[k], staticGain[k] - r));
            }
        }
        return gains;
    }

    /** 頻率 → 所屬頻段(以相鄰中心頻率的幾何中點為界)。 */
    static int bandIndex(double hz) {
        for (int b = 0; b < BAND_CENTERS.length - 1; b++) {
            if (hz < Math.sqrt((double) BAND_CENTERS[b] * BAND_CENTERS[b + 1])) {
                return b;
            }
        }
        return BAND_CENTERS.length - 1;
    }

    /** 在對數頻率軸上，於相鄰頻段中心之間線性內插減少量，避免頻段交界出現階梯。 */
    private static double interpolateReduction(double[] reduction, double hz) {
        int nb = BAND_CENTERS.length;
        if (hz <= BAND_CENTERS[0]) {
            return reduction[0];
        }
        if (hz >= BAND_CENTERS[nb - 1]) {
            return reduction[nb - 1];
        }
        int b = 0;
        while (hz > BAND_CENTERS[b + 1]) {
            b++;
        }
        double t = Math.log(hz / BAND_CENTERS[b]) / Math.log((double) BAND_CENTERS[b + 1] / BAND_CENTERS[b]);
        return reduction[b] + t * (reduction[b + 1] - reduction[b]);
    }
}
