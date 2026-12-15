package com.eb210.rfinal;

/**
 * 窄頻噪音：只包含 fLo~fHi 之間頻率的「沙沙」聲，用來試聽某個頻段補償前後的差別。
 * 做法是把頻段內等間隔、等振幅的許多正弦波加起來(頻譜平坦，像白噪音只取一段)，
 * 相位用 Schroeder 公式排列，讓波形峰值盡量低(隨機相位的峰值常是平均的 3~4 倍，容易破音)。
 * 音量以 RMS 對齊同 dB 的純音(純音 RMS = 振幅 / √2)，耳機校正值才能直接沿用。
 */
final class BandNoise {

    private BandNoise() {
    }

    /**
     * @param rms        目標平均能量(RMS，滿刻度 = 1)
     * @param maxPeak    峰值上限；超過時整段等比例調小(實際 RMS 會略低於目標)
     * @param rampSec    頭尾淡入淡出的長度(秒)，避免「啪」的爆音
     */
    static double[] generate(double fLo, double fHi, int sampleRate, double seconds,
                             double rms, double maxPeak, double rampSec) {
        int n = (int) Math.round(seconds * sampleRate);
        double step = Math.max(5, (fHi - fLo) / 200); // 最多約 200 個成分，間隔至少 5 Hz
        int k = (int) Math.floor((fHi - fLo) / step) + 1;
        double[] x = new double[n];
        for (int c = 0; c < k; c++) {
            double f = fLo + c * step;
            double w = 2 * Math.PI * f / sampleRate;
            double phi = -Math.PI * c * (c - 1) / k; // Schroeder 相位
            for (int i = 0; i < n; i++) {
                x[i] += Math.cos(w * i + phi);
            }
        }
        double sum = 0;
        for (double v : x) {
            sum += v * v;
        }
        double scale = rms / Math.sqrt(sum / n);
        double peak = 0;
        for (int i = 0; i < n; i++) {
            x[i] *= scale;
            peak = Math.max(peak, Math.abs(x[i]));
        }
        if (peak > maxPeak) {
            double s = maxPeak / peak;
            for (int i = 0; i < n; i++) {
                x[i] *= s;
            }
        }
        int ramp = Math.min(n / 2, (int) Math.round(rampSec * sampleRate));
        for (int i = 0; i < ramp; i++) {
            double e = 0.5 * (1 - Math.cos(Math.PI * i / ramp));
            x[i] *= e;
            x[n - 1 - i] *= e;
        }
        return x;
    }
}
