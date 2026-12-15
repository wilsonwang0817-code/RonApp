package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class NoiseMaskedEstimateTest {

    private static Map<Integer, Integer> unmasked(int... pairs) {
        Map<Integer, Integer> m = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put(pairs[i], pairs[i + 1]);
        }
        return m;
    }

    /** 噪音把 250Hz 量成 35 dB，1k 只有 15 dB：用 15，不會補過頭。 */
    @Test
    public void capsAtNearestHigherUnmaskedFrequency() {
        assertEquals(Integer.valueOf(15), NoiseMaskedEstimate.estimate(35, 250, unmasked(1000, 15, 2000, 40)));
    }

    /** 量到的值本來就比 1k 小：用量到的值。 */
    @Test
    public void keepsMeasuredWhenLower() {
        assertEquals(Integer.valueOf(5), NoiseMaskedEstimate.estimate(5, 500, unmasked(1000, 20)));
    }

    /** 沒測 1k 時用 2k(比它高、最接近的那個)。 */
    @Test
    public void fallsBackToNextMeasuredFrequency() {
        assertEquals(Integer.valueOf(30), NoiseMaskedEstimate.estimate(45, 250, unmasked(2000, 30, 4000, 50)));
    }

    /** 只測了低頻、沒有可參考的頻率：不補償。 */
    @Test
    public void noReferenceMeansNoEstimate() {
        assertNull(NoiseMaskedEstimate.estimate(30, 500, unmasked()));
    }
}
