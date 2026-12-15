package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

public class HearingBaselineTest {

    private static final String QCY = "媒體音量 13/25｜輸出：藍牙耳機（QCY T13 X）";

    @Test
    public void migratesOldSingleBaseline() {
        String old = "{\"conditions\":\"" + QCY + "\",\"runs\":[{\"250\":11,\"500\":8},{\"250\":13,\"500\":8},{\"250\":12,\"500\":7}]}";
        Map<String, HearingBaseline.Data> p = HearingBaseline.parse(null, old);
        assertEquals(1, p.size());
        HearingBaseline.Data d = p.get(QCY);
        assertEquals("藍牙耳機（QCY T13 X）", d.name);
        assertEquals(3, d.runs.size());
        assertEquals(12, (int) HearingBaseline.medians(d).get(250));
    }

    @Test
    public void newFormatWinsOverOldAndRoundTrips() {
        Map<String, HearingBaseline.Data> p = new java.util.LinkedHashMap<>();
        HearingBaseline.Data a = new HearingBaseline.Data();
        a.conditions = QCY;
        a.name = "QCY";
        Map<Integer, Integer> run = new HashMap<>();
        run.put(1000, 7);
        a.runs.add(run);
        p.put(QCY, a);
        HearingBaseline.Data b = new HearingBaseline.Data();
        b.conditions = "媒體音量 19/25｜輸出：手機喇叭";
        b.name = "手機喇叭";
        p.put(b.conditions, b);

        String json = HearingBaseline.toJson(p);
        Map<String, HearingBaseline.Data> back = HearingBaseline.parse(json, "{\"conditions\":\"x\",\"runs\":[{\"250\":1}]}");
        assertEquals(2, back.size());
        assertEquals(7, (int) back.get(QCY).runs.get(0).get(1000));
        assertTrue(back.get(b.conditions).runs.isEmpty());
    }

    @Test
    public void brokenOrMissingDataGivesNoProfiles() {
        assertTrue(HearingBaseline.parse(null, null).isEmpty());
        assertTrue(HearingBaseline.parse("not json", null).isEmpty());
        assertTrue(HearingBaseline.parse(null, "{\"conditions\":\"x\",\"runs\":[]}").isEmpty());
    }

    @Test
    public void nameComesFromOutputPart() {
        assertEquals("手機喇叭", HearingBaseline.nameFromConditions("媒體音量 19/25｜輸出：手機喇叭"));
        assertEquals("abc", HearingBaseline.nameFromConditions("abc"));
    }
}
