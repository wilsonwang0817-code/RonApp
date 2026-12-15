package com.eb210.rfinal;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class LastHearingTestTest {

    @Test
    public void roundTrips() {
        LastHearingTest t = new LastHearingTest();
        t.thresholds.put(250, 12);
        t.thresholds.put(8000, 13);
        t.deviceConditions = "媒體音量 13/25｜輸出：藍牙耳機（QCY T13 X）";
        t.envOverallDb = -55.0;
        t.envBandDb = new double[]{-60, -62, -64, -70, -72, -75, -78};
        t.date = "2026-10-19";
        LastHearingTest back = LastHearingTest.parse(t.toJson());
        assertEquals(12, (int) back.thresholds.get(250));
        assertEquals(13, (int) back.thresholds.get(8000));
        assertEquals(t.deviceConditions, back.deviceConditions);
        assertEquals(-55.0, back.envOverallDb, 0);
        assertArrayEquals(t.envBandDb, back.envBandDb, 0);
        assertEquals("2026-10-19", back.date);
    }

    @Test
    public void missingOrBrokenGivesNull() {
        assertNull(LastHearingTest.parse(null));
        assertNull(LastHearingTest.parse("not json"));
        assertNull(LastHearingTest.parse("{\"thresholds\":{},\"deviceConditions\":\"x\"}"));
        assertNull(LastHearingTest.parse("{\"thresholds\":{\"250\":10}}"));
    }

    @Test
    public void environmentIsOptional() {
        LastHearingTest back = LastHearingTest.parse("{\"thresholds\":{\"1000\":7},\"deviceConditions\":\"x\"}");
        assertEquals(7, (int) back.thresholds.get(1000));
        assertNull(back.envOverallDb);
        assertNull(back.envBandDb);
    }
}
