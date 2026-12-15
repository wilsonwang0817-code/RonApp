package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OutputLimiterTest {

    private static final int SR = 16000;

    private static double[] sine(double amp, double freq, int samples) {
        double[] x = new double[samples];
        for (int i = 0; i < samples; i++) {
            x[i] = amp * Math.sin(2 * Math.PI * freq * i / SR);
        }
        return x;
    }

    private static double peak(double[] x) {
        double p = 0;
        for (double v : x) {
            p = Math.max(p, Math.abs(v));
        }
        return p;
    }

    @Test
    public void quietSignalIsUntouched() {
        double[] x = sine(0.5, 1000, SR);
        double[] copy = x.clone();
        OutputLimiter.Stats s = OutputLimiter.process(x, SR);
        for (int i = 0; i < x.length; i++) {
            assertEquals(copy[i], x[i], 0);
        }
        assertEquals(0, s.limitedPercent, 0);
    }

    @Test
    public void loudSignalStaysUnderCeiling() {
        // 相當於補了 +20 dB 後超出 10 倍
        double[] x = sine(10, 1000, SR);
        OutputLimiter.Stats s = OutputLimiter.process(x, SR);
        assertTrue("peak " + peak(x), peak(x) <= OutputLimiter.CEILING + 1e-9);
        assertTrue(s.maxReductionDb > 20);
    }

    @Test
    public void peakAtVeryStartAndEndIsLimited() {
        double[] x = new double[SR / 10];
        x[0] = 5;
        x[x.length - 1] = -5;
        x[x.length / 2] = 3;
        OutputLimiter.process(x, SR);
        assertTrue("peak " + peak(x), peak(x) <= OutputLimiter.CEILING + 1e-9);
    }

    @Test
    public void shortBurstOnlyAffectsItsNeighbourhood() {
        double[] x = sine(0.3, 500, SR);
        for (int i = 8000; i < 8040; i++) {
            x[i] = 4 * Math.signum(x[i]);
        }
        OutputLimiter.process(x, SR);
        assertTrue(peak(x) <= OutputLimiter.CEILING + 1e-9);
        // 突波前 0.1 秒、後 0.5 秒以上的地方應該已回到原音量
        double[] ref = sine(0.3, 500, SR);
        assertEquals(ref[6000], x[6000], 1e-9);
        assertEquals(ref[15000], x[15000], 0.01);
    }

    @Test
    public void nanBecomesSilence() {
        double[] x = sine(2, 1000, 1000);
        x[500] = Double.NaN;
        OutputLimiter.process(x, SR);
        assertEquals(0, x[500], 0);
        assertTrue(peak(x) <= OutputLimiter.CEILING + 1e-9);
    }
}
