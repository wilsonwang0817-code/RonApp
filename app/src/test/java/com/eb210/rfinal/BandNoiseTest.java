package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.apache.commons.math3.complex.Complex;
import org.apache.commons.math3.transform.DftNormalization;
import org.apache.commons.math3.transform.FastFourierTransformer;
import org.apache.commons.math3.transform.TransformType;
import org.junit.Test;

public class BandNoiseTest {

    private static final int SR = 44100;

    private static double rms(double[] x, int from, int to) {
        double s = 0;
        for (int i = from; i < to; i++) {
            s += x[i] * x[i];
        }
        return Math.sqrt(s / (to - from));
    }

    /** 落在 lo~hi 之內的能量比例。 */
    private static double energyInBand(double[] x, double lo, double hi) {
        double[] frame = Arrays.copyOf(x, 32768);
        Complex[] spec = new FastFourierTransformer(DftNormalization.STANDARD).transform(frame, TransformType.FORWARD);
        double in = 0, total = 0;
        for (int k = 1; k < 16384; k++) {
            double hz = (double) k * SR / 32768;
            double p = spec[k].abs() * spec[k].abs();
            total += p;
            if (hz >= lo && hz <= hi) {
                in += p;
            }
        }
        return in / total;
    }

    @Test
    public void energyStaysInsideTheBand() {
        double[][] bands = {{250, 500}, {1000, 2000}, {4000, 8000}};
        for (double[] b : bands) {
            double[] x = BandNoise.generate(b[0], b[1], SR, 1.0, 0.1, 0.99, 0.05);
            // 頭尾淡入淡出會讓能量稍微外溢，頻段外最多 5%
            assertTrue(b[0] + "-" + b[1] + " " + energyInBand(x, b[0] - 20, b[1] + 20),
                    energyInBand(x, b[0] - 20, b[1] + 20) > 0.95);
        }
    }

    @Test
    public void rmsMatchesTargetAndPeakIsLow() {
        double[] x = BandNoise.generate(4000, 8000, SR, 1.0, 0.1, 0.99, 0.05);
        int ramp = (int) (0.05 * SR);
        assertEquals(0.1, rms(x, ramp, x.length - ramp), 0.005);
        double peak = 0;
        for (double v : x) {
            peak = Math.max(peak, Math.abs(v));
        }
        assertTrue("crest " + peak / 0.1, peak / 0.1 < 2.5); // Schroeder 相位：峰值不到平均的 2.5 倍
    }

    @Test
    public void peakIsCappedWhenTooLoud() {
        double[] x = BandNoise.generate(250, 500, SR, 0.5, 0.9, 0.99, 0.05);
        for (double v : x) {
            assertTrue(Math.abs(v) <= 0.99 + 1e-9);
        }
    }

    @Test
    public void fadesInAndOut() {
        double[] x = BandNoise.generate(1000, 2000, SR, 0.5, 0.1, 0.99, 0.05);
        assertEquals(0, x[0], 1e-12);
        assertTrue(Math.abs(x[x.length - 1]) < 1e-3);
    }
}
