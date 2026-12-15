package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SpeechRateGoalTest {

    private static SpeechRateGoal withBaseline(double... takes) {
        SpeechRateGoal g = new SpeechRateGoal();
        for (double t : takes) {
            g.record(t, false);
        }
        return g;
    }

    @Test
    public void baselineIsMedianOfFiveTakes() {
        SpeechRateGoal g = withBaseline(2.0, 3.0, 2.4, 2.6, 2.2);
        assertTrue(g.hasBaseline());
        assertEquals(2.4, g.baseline(), 1e-9);
        // 第一個目標：2.4 - 0.2 × (2.4 - 1.5) = 2.22
        assertEquals(2.22, g.target(), 1e-9);
    }

    @Test
    public void fastTakesDoNotCountTowardBaseline() {
        SpeechRateGoal g = new SpeechRateGoal();
        g.record(0.4, true);
        for (int i = 0; i < 4; i++) {
            g.record(2.0, false);
        }
        assertFalse(g.hasBaseline());
        assertEquals(4, g.baselineCount());
        assertEquals(SpeechRateGoal.Event.BASELINE_DONE, g.record(2.0, false).event);
    }

    @Test
    public void normalSpeakerStartsAtFinalTarget() {
        SpeechRateGoal g = withBaseline(1.0, 1.1, 0.9, 1.2, 1.0);
        assertEquals(SpeechRateGoal.FINAL_RATIO, g.target(), 1e-9);
        assertTrue(g.reachedFinal());
        // 已在終點：達標不會再前進
        assertEquals(SpeechRateGoal.Event.HIT, g.record(1.0, false).event);
        assertEquals(SpeechRateGoal.FINAL_RATIO, g.target(), 1e-9);
    }

    @Test
    public void threeHitsInWindowAdvanceTarget() {
        SpeechRateGoal g = withBaseline(2.4, 2.4, 2.4, 2.4, 2.4); // 目標 2.22
        g.record(2.0, false);
        g.record(3.0, false);
        assertEquals(SpeechRateGoal.Event.HIT, g.record(2.1, false).event);
        SpeechRateGoal.Outcome o = g.record(2.2, false);
        assertEquals(SpeechRateGoal.Event.ADVANCED, o.event);
        assertEquals(2.22, o.targetBefore, 1e-9);
        // 2.22 - 0.2 × 0.72 = 2.076 → 2.08
        assertEquals(2.08, g.target(), 1e-9);
    }

    @Test
    public void fiveMissesStepBack() {
        SpeechRateGoal g = withBaseline(2.4, 2.4, 2.4, 2.4, 2.4);
        g.record(2.0, false);
        g.record(2.0, false);
        g.record(2.0, false); // 前進到 2.08
        for (int i = 0; i < 4; i++) {
            assertEquals(SpeechRateGoal.Event.MISS, g.record(2.5, false).event);
        }
        assertEquals(SpeechRateGoal.Event.STEPPED_BACK, g.record(2.5, false).event);
        assertEquals(2.22, g.target(), 1e-9);
    }

    /** 第一個目標就連續 5 次達不到：退回起點(11/04 實機起點 2.99、目標 2.69 卡住)，之後也不會退到比起點更慢。 */
    @Test
    public void missesAtFirstTargetStepBackToBaseline() {
        SpeechRateGoal g = withBaseline(2.4, 2.4, 2.4, 2.4, 2.4);
        assertEquals(2.22, g.target(), 1e-9);
        for (int i = 0; i < 4; i++) {
            assertEquals(SpeechRateGoal.Event.MISS, g.record(3.0, false).event);
        }
        assertEquals(SpeechRateGoal.Event.STEPPED_BACK, g.record(3.0, false).event);
        assertEquals(2.4, g.target(), 1e-9);
        for (int i = 0; i < 8; i++) {
            g.record(3.0, false);
        }
        assertEquals(2.4, g.target(), 1e-9);
    }

    @Test
    public void fastTakeDuringPracticeIsNeutral() {
        SpeechRateGoal g = withBaseline(2.4, 2.4, 2.4, 2.4, 2.4);
        g.record(2.0, false);
        g.record(2.0, false);
        SpeechRateGoal.Outcome o = g.record(0.5, true);
        assertFalse(o.hit);
        assertEquals(2.22, g.target(), 1e-9);
        // 快的那次不算進視窗，下一次達標才前進
        assertEquals(SpeechRateGoal.Event.ADVANCED, g.record(2.0, false).event);
    }

    @Test
    public void eventuallyReachesFinal() {
        SpeechRateGoal g = withBaseline(4.0, 4.0, 4.0, 4.0, 4.0);
        for (int i = 0; i < 200 && !g.reachedFinal(); i++) {
            g.record(1.0, false);
        }
        assertTrue(g.reachedFinal());
        assertEquals(SpeechRateGoal.FINAL_RATIO, g.target(), 1e-9);
    }

    @Test
    public void serializeRoundTrip() {
        SpeechRateGoal g = withBaseline(2.4, 2.4, 2.4, 2.4, 2.4);
        g.record(2.2, false);
        g.record(2.2, false);
        g.record(2.2, false);
        g.record(2.5, false);
        SpeechRateGoal r = SpeechRateGoal.deserialize(g.serialize());
        assertEquals(g.serialize(), r.serialize());
        assertEquals(2.08, r.target(), 1e-9);
        // 還原後可以退回上一步
        for (int i = 0; i < 4; i++) {
            r.record(2.5, false);
        }
        assertEquals(2.22, r.target(), 1e-9);
    }

    /** 10/21 實機：起點 4.59 倍，接著正常速度念 0.88、1.11、0.97 → 應直接到終點，而不是只到 3.48。 */
    @Test
    public void fastProgressCatchesUpToWhatUserAchieved() {
        SpeechRateGoal g = withBaseline(4.22, 4.44, 5.17, 4.59, 5.25);
        // 4.59 - 0.2 × 3.09 = 3.972(手機上顯示 3.98 是因為實際倍數未四捨五入)
        assertEquals(3.97, g.target(), 1e-9);
        g.record(0.88, false);
        g.record(1.11, false);
        assertEquals(SpeechRateGoal.Event.ADVANCED, g.record(0.97, false).event);
        assertTrue(g.reachedFinal());
    }

    /** 達標但只比目標快一點：照原本 20% 一步前進，不會因為「跟上」而變寬鬆。 */
    @Test
    public void partialProgressTakesSlowestHit() {
        SpeechRateGoal g = withBaseline(4.0, 4.0, 4.0, 4.0, 4.0); // 目標 3.5
        g.record(3.0, false);
        g.record(3.2, false);
        g.record(2.9, false);
        // 前進一步 = 3.5 - 0.4 = 3.1；達標最慢 3.2 → 取比較嚴的 3.1
        assertEquals(3.1, g.target(), 1e-9);
        SpeechRateGoal h = withBaseline(4.0, 4.0, 4.0, 4.0, 4.0);
        h.record(2.5, false);
        h.record(2.6, false);
        h.record(2.4, false);
        // 達標最慢 2.6 比 3.1 嚴 → 直接到 2.6
        assertEquals(2.6, h.target(), 1e-9);
    }

    @Test
    public void oldSixFieldFormatStillLoads() {
        SpeechRateGoal g = SpeechRateGoal.deserialize("2.400,2.400,2.400,2.400,2.400|2.4|2.22||1,1|0");
        assertEquals(2.22, g.target(), 1e-9);
        g.record(2.0, false); // 第 3 次達標，舊紀錄當作剛好等於目標 → 前進一步
        assertEquals(2.08, g.target(), 1e-9);
    }

    @Test
    public void badStoredDataStartsFresh() {
        assertFalse(SpeechRateGoal.deserialize("garbage").hasBaseline());
        assertFalse(SpeechRateGoal.deserialize(null).hasBaseline());
        SpeechRateGoal partial = withBaseline(2.0, 2.0);
        assertEquals(2, SpeechRateGoal.deserialize(partial.serialize()).baselineCount());
    }
}
