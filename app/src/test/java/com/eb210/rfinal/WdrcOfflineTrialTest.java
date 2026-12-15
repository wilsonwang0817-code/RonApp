package com.eb210.rfinal;

import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.commons.math3.complex.Complex;
import org.apache.commons.math3.transform.DftNormalization;
import org.apache.commons.math3.transform.FastFourierTransformer;
import org.apache.commons.math3.transform.TransformType;
import org.junit.Test;

/**
 * WDRC 離線試算：用真實的示範音檔，比較「固定增益」與「WDRC」兩種補償的結果。
 * 處理流程跟 App 的 FrequencyAdjuster 相同(16 kHz、1024 點 Hann、hop 256、重疊相加後除以窗總和)。
 * 結果印在 build/test-results 的 XML(system-out)；這個測試只檢查 WDRC 不會比固定增益更大聲。
 */
public class WdrcOfflineTrialTest {

    private static final int SR = 16000, N = 1024, HOP = 256, BINS = N / 2 + 1;
    private static final String[] WORDS = {"book0", "snake0", "shirt0", "apple0"};
    /** 跟結果頁「示範：模擬聽損」相同的高頻下降型聽損。 */
    private static final int[][] DEMO_LOSS = {{250, 10}, {500, 15}, {1000, 25}, {2000, 40}, {4000, 55}, {8000, 60}};

    @Test
    public void compareStaticGainAndWdrc() throws Exception {
        File rawDir = new File("src/main/res/raw");
        if (!rawDir.isDirectory()) {
            rawDir = new File("app/src/main/res/raw");
        }
        Map<Integer, Integer> loss = new HashMap<>();
        for (int[] p : DEMO_LOSS) {
            loss.put(p[0], p[1]);
        }
        StringBuilder report = new StringBuilder("\nWDRC 離線試算（示範聽損，公式：現行／NAL-R）\n");
        StringBuilder rmsReport = new StringBuilder("\n平均音量(RMS)對齊原音後\n");
        for (CompensationFormula formula : new CompensationFormula[]{CompensationFormula.CURRENT, CompensationFormula.NAL_R}) {
            double[] staticGain = curve(formula.gains(loss));
            report.append("\n公式 ").append(formula.label).append("\n")
                    .append("音檔 | 高頻(2k-8k)有聲幀音量差 p90-p10：原音 / 固定 / WDRC | 輸出峰值 dBFS：原音 / 固定 / WDRC | 限幅器最大壓縮 dB：固定 / WDRC\n");
            for (String word : WORDS) {
                double[] x = readWav(new File(rawDir, word + ".wav"));
                Complex[][] stft = stft(x);
                double[][] power = new double[stft.length][BINS];
                for (int f = 0; f < stft.length; f++) {
                    for (int k = 0; k < BINS; k++) {
                        double m = stft[f][k].abs();
                        power[f][k] = m * m;
                    }
                }
                double[][] wdrcGain = Wdrc.frameGains(power, staticGain, (double) SR / N, 1000.0 * HOP / SR);
                double[][] fixedGain = new double[stft.length][];
                Arrays.fill(fixedGain, staticGain);

                double[] yFixed = istft(apply(stft, fixedGain));
                double[] yWdrc = istft(apply(stft, wdrcGain));
                double spreadOrig = highBandSpread(power, null);
                double spreadFixed = highBandSpread(power, fixedGain);
                double spreadWdrc = highBandSpread(power, wdrcGain);
                double peakFixed = peakDb(yFixed), peakWdrc = peakDb(yWdrc);
                // 「不影響標準音量」的兩種對齊方式：平均音量(RMS)對齊原音後，限幅器還要壓多少
                double[] nFixed = scaleTo(yFixed, rms(x) / rms(yFixed));
                double[] nWdrc = scaleTo(yWdrc, rms(x) / rms(yWdrc));
                rmsReport.append(String.format(Locale.US, "%-7s %-5s | 對齊後峰值 固定 %+5.1f / WDRC %+5.1f dBFS | 限幅器壓 固定 %4.1f / WDRC %4.1f dB\n",
                        word, formula.label, peakDb(nFixed), peakDb(nWdrc),
                        OutputLimiter.process(nFixed, SR).maxReductionDb, OutputLimiter.process(nWdrc, SR).maxReductionDb));
                OutputLimiter.Stats lf = OutputLimiter.process(yFixed, SR);
                OutputLimiter.Stats lw = OutputLimiter.process(yWdrc, SR);
                report.append(String.format(Locale.US, "%-7s | %5.1f / %5.1f / %5.1f | %+6.1f / %+6.1f / %+6.1f | %5.1f / %5.1f\n",
                        word, spreadOrig, spreadFixed, spreadWdrc, peakDb(x), peakFixed, peakWdrc, lf.maxReductionDb, lw.maxReductionDb));
                assertTrue(peakWdrc <= peakFixed + 0.5);
            }
        }
        System.out.println(report);
        System.out.println(rmsReport);
    }

    private static double rms(double[] y) {
        double s = 0;
        for (double v : y) {
            s += v * v;
        }
        return Math.sqrt(s / y.length);
    }

    private static double[] scaleTo(double[] y, double k) {
        double[] out = new double[y.length];
        for (int i = 0; i < y.length; i++) {
            out[i] = y[i] * k;
        }
        return out;
    }

    private static double[] curve(Map<Integer, Double> gains) {
        List<Integer> freqs = new ArrayList<>(gains.keySet());
        java.util.Collections.sort(freqs);
        double[] f = new double[freqs.size()], g = new double[freqs.size()];
        for (int i = 0; i < f.length; i++) {
            f[i] = freqs.get(i);
            g[i] = Math.round(gains.get(freqs.get(i)));
        }
        return GainCurveInterpolator.curve(f, g, BINS, (double) SR / N);
    }

    private static double[] readWav(File file) throws Exception {
        byte[] bytes = Files.readAllBytes(file.toPath());
        ByteBuffer bb = ByteBuffer.wrap(bytes, 44, bytes.length - 44).order(ByteOrder.LITTLE_ENDIAN);
        double[] x = new double[(bytes.length - 44) / 2];
        for (int i = 0; i < x.length; i++) {
            x[i] = bb.getShort() / 32768.0;
        }
        return x;
    }

    private static double[] hann() {
        double[] w = new double[N];
        for (int i = 0; i < N; i++) {
            w[i] = 0.5 * (1 - Math.cos(2 * Math.PI * i / (N - 1)));
        }
        return w;
    }

    private static Complex[][] stft(double[] x) {
        int frames = (int) Math.ceil((double) x.length / HOP);
        double[] padded = Arrays.copyOf(x, frames * HOP + N);
        double[] w = hann();
        FastFourierTransformer fft = new FastFourierTransformer(DftNormalization.STANDARD);
        Complex[][] out = new Complex[frames][];
        for (int f = 0; f < frames; f++) {
            double[] frame = Arrays.copyOfRange(padded, f * HOP, f * HOP + N);
            for (int i = 0; i < N; i++) {
                frame[i] *= w[i];
            }
            out[f] = Arrays.copyOf(fft.transform(frame, TransformType.FORWARD), BINS);
        }
        return out;
    }

    private static Complex[][] apply(Complex[][] stft, double[][] gainDb) {
        Complex[][] out = new Complex[stft.length][BINS];
        for (int f = 0; f < stft.length; f++) {
            for (int k = 0; k < BINS; k++) {
                out[f][k] = stft[f][k].multiply(Math.pow(10, gainDb[f][k] / 20));
            }
        }
        return out;
    }

    private static double[] istft(Complex[][] spec) {
        int frames = spec.length, len = frames * HOP + N;
        double[] y = new double[len], wsum = new double[len], w = hann();
        FastFourierTransformer fft = new FastFourierTransformer(DftNormalization.STANDARD);
        for (int f = 0; f < frames; f++) {
            Complex[] full = new Complex[N];
            for (int k = 0; k < BINS; k++) {
                full[k] = spec[f][k];
            }
            for (int k = BINS; k < N; k++) {
                full[k] = spec[f][N - k].conjugate();
            }
            Complex[] t = fft.transform(full, TransformType.INVERSE);
            for (int i = 0; i < N; i++) {
                y[f * HOP + i] += t[i].getReal();
                wsum[f * HOP + i] += w[i];
            }
        }
        for (int i = 0; i < len; i++) {
            if (wsum[i] > 1e-2) {
                y[i] /= wsum[i];
            }
        }
        return y;
    }

    /**
     * 2k~8k 頻段在「有聲幀」的音量分布 p90 − p10：越小代表小聲與大聲的落差越小。
     * 有聲幀一律用原音判定(比原音最大幀小 40 dB 以內)，三種情況比較的是同一組幀；
     * 若用處理後的最大幀判定，WDRC 壓低峰值後會多納入安靜的幀，數字會失真。
     */
    private static double highBandSpread(double[][] power, double[][] gainDb) {
        double[] orig = highBandLevels(power, null);
        double[] lv = highBandLevels(power, gainDb);
        double max = Double.NEGATIVE_INFINITY;
        for (double v : orig) {
            max = Math.max(max, v);
        }
        List<Double> active = new ArrayList<>();
        for (int f = 0; f < lv.length; f++) {
            if (orig[f] > max - 40) {
                active.add(lv[f]);
            }
        }
        java.util.Collections.sort(active);
        return active.get((int) (active.size() * 0.9) - 1) - active.get((int) (active.size() * 0.1));
    }

    private static double[] highBandLevels(double[][] power, double[][] gainDb) {
        int lo = (int) Math.round(2000.0 * N / SR);
        double[] lv = new double[power.length];
        for (int f = 0; f < power.length; f++) {
            double sum = 0;
            for (int k = lo; k < BINS; k++) {
                sum += power[f][k] * (gainDb == null ? 1 : Math.pow(10, gainDb[f][k] / 10));
            }
            lv[f] = 10 * Math.log10(sum + 1e-12);
        }
        return lv;
    }

    private static double peakDb(double[] y) {
        double p = 0;
        for (double v : y) {
            p = Math.max(p, Math.abs(v));
        }
        return 20 * Math.log10(p + 1e-12);
    }
}
