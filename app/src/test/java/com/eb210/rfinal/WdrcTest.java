package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

public class WdrcTest {

    private static final int BINS = 513;
    private static final double BIN_HZ = 16000.0 / 1024;
    private static final double HOP_MS = 16;

    /** 每幀所有頻率點能量相同，音量由 levelsDb 決定。 */
    private static double[][] frames(double... levelsDb) {
        double[][] p = new double[levelsDb.length][BINS];
        for (int f = 0; f < levelsDb.length; f++) {
            Arrays.fill(p[f], Math.pow(10, levelsDb[f] / 10));
        }
        return p;
    }

    private static double[] flatGain(double db) {
        double[] g = new double[BINS];
        Arrays.fill(g, db);
        return g;
    }

    @Test
    public void ratioFollowsGain() {
        assertEquals(1.0, Wdrc.ratioForGain(0), 1e-9);
        assertEquals(1.5, Wdrc.ratioForGain(20), 1e-9);
        assertEquals(2.0, Wdrc.ratioForGain(40), 1e-9);
    }

    @Test
    public void zeroGainStaysZero() {
        double[][] g = Wdrc.frameGains(frames(-20, -60, -10, -40), flatGain(0), BIN_HZ, HOP_MS);
        for (double[] row : g) {
            for (double v : row) {
                assertEquals(0, v, 0);
            }
        }
    }

    @Test
    public void gainNeverExceedsStaticOrDropsBelowZero() {
        double[] stat = new double[BINS];
        for (int k = 0; k < BINS; k++) {
            stat[k] = 40.0 * k / (BINS - 1);
        }
        double[][] g = Wdrc.frameGains(frames(-70, -10, -10, -50, -5, -80, -30), stat, BIN_HZ, HOP_MS);
        for (double[] row : g) {
            for (int k = 0; k < BINS; k++) {
                assertTrue(row[k] >= 0 && row[k] <= stat[k] + 1e-9);
            }
        }
    }

    @Test
    public void loudFramesGetLessGainThanSoftFrames() {
        // 前 20 幀小聲、後 20 幀大聲(差 30 dB)
        double[] levels = new double[40];
        Arrays.fill(levels, 0, 20, -50);
        Arrays.fill(levels, 20, 40, -20);
        double[][] g = Wdrc.frameGains(frames(levels), flatGain(40), BIN_HZ, HOP_MS);
        int k = (int) Math.round(4000 / BIN_HZ);
        assertEquals(40, g[10][k], 1e-6);           // 小聲：低於門檻，完整增益
        assertTrue(g[39][k] < 40);                   // 大聲：被壓縮
        // 穩態減少量 = (音量 − 門檻) × (1 − 1/2)；門檻 = 有聲幀平均能量 − 10 dB
        double ref = 10 * Math.log10((20 * Math.pow(10, -5.0) + 20 * Math.pow(10, -2.0)) / 40);
        double ct = ref - Wdrc.CT_BELOW_REFERENCE_DB;
        assertEquals(40 - (-20 - ct) * 0.5, g[39][k], 0.5);
    }

    @Test
    public void releaseIsGradual() {
        double[] levels = new double[30];
        Arrays.fill(levels, 0, 15, -10);
        Arrays.fill(levels, 15, 30, -60);
        double[][] g = Wdrc.frameGains(frames(levels), flatGain(40), BIN_HZ, HOP_MS);
        int k = (int) Math.round(2000 / BIN_HZ);
        // 大聲轉小聲的下一幀，增益還沒完全回來，之後逐幀回升
        assertTrue(g[15][k] < g[20][k]);
        assertTrue(g[20][k] <= g[29][k]);
    }

    @Test
    public void negativeGainIsLeftUntouched() {
        double[][] g = Wdrc.frameGains(frames(-10, -10, -60), flatGain(-6), BIN_HZ, HOP_MS);
        for (double[] row : g) {
            for (double v : row) {
                assertEquals(-6, v, 0);
            }
        }
    }

    @Test
    public void bandsSplitAtGeometricMidpoints() {
        assertEquals(0, Wdrc.bandIndex(300));
        assertEquals(1, Wdrc.bandIndex(400));
        assertEquals(3, Wdrc.bandIndex(2000));
        assertEquals(5, Wdrc.bandIndex(7000));
    }
}
