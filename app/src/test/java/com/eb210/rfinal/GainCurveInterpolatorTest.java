package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GainCurveInterpolatorTest {

    private static final double BIN_HZ = 16000.0 / 1024;
    private static final double[] FREQS = {250, 500, 1000, 2000, 4000, 8000};

    private static double at(double[] curve, double hz) {
        return curve[(int) Math.round(hz / BIN_HZ)];
    }

    @Test
    public void passesThroughMeasuredPoints() {
        double[] g = {0, 1, 13, 15, 19, 21};
        double[] c = GainCurveInterpolator.curve(FREQS, g, 513, BIN_HZ);
        // 250、500、1000、2000、4000 都剛好落在頻率點上(16、32、64、128、256)
        for (int i = 0; i < 5; i++) {
            assertEquals(g[i], at(c, FREQS[i]), 1e-9);
        }
        assertEquals(21, c[512], 1e-9); // 8kHz 以上維持最高頻的值
    }

    @Test
    public void neverOvershootsBetweenPoints() {
        // 落差很大的聽損型(一般三次樣條會在 500~1k 之間凸出去)
        double[] g = {0, 0, 30, 32, 5, 40};
        double[] c = GainCurveInterpolator.curve(FREQS, g, 513, BIN_HZ);
        for (int i = 0; i < FREQS.length - 1; i++) {
            double lo = Math.min(g[i], g[i + 1]), hi = Math.max(g[i], g[i + 1]);
            int from = (int) Math.ceil(FREQS[i] / BIN_HZ), to = (int) Math.floor(FREQS[i + 1] / BIN_HZ);
            for (int b = from; b <= to && b < c.length; b++) {
                assertTrue("bin " + b + " = " + c[b], c[b] >= lo - 1e-9 && c[b] <= hi + 1e-9);
            }
        }
    }

    @Test
    public void flatGainStaysFlat() {
        double[] g = {20, 20, 20, 20, 20, 20};
        double[] c = GainCurveInterpolator.curve(FREQS, g, 513, BIN_HZ);
        for (int b = 16; b < c.length; b++) {
            assertEquals(20, c[b], 1e-9);
        }
    }

    @Test
    public void rampsFromZeroBelowLowestFrequency() {
        double[] g = {10, 10, 10, 10, 10, 10};
        double[] c = GainCurveInterpolator.curve(FREQS, g, 513, BIN_HZ);
        assertEquals(0, c[0], 1e-9);
        assertEquals(5, at(c, 125), 1e-9);
    }

    @Test
    public void handlesFewPoints() {
        double[] one = GainCurveInterpolator.curve(new double[]{1000}, new double[]{12}, 513, BIN_HZ);
        assertEquals(12, one[512], 1e-9);
        assertEquals(12, at(one, 1000), 1e-9);
        double[] two = GainCurveInterpolator.curve(new double[]{500, 2000}, new double[]{0, 20}, 513, BIN_HZ);
        assertEquals(10, at(two, 1000), 1e-9); // 對數軸上的中點
        assertEquals(0, GainCurveInterpolator.curve(new double[0], new double[0], 513, BIN_HZ)[100], 0);
    }
}
