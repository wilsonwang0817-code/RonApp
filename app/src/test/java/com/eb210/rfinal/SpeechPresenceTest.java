package com.eb210.rfinal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class SpeechPresenceTest {

    private static List<Double> levels(double... values) {
        List<Double> list = new ArrayList<>();
        for (double v : values) {
            list.add(v);
        }
        return list;
    }

    /** 手機上沒說話：每段最大值 60~65(實測 4 次最大 63~65)，不算有說話。 */
    @Test
    public void quietRoomOnPhoneIsNotSpeech() {
        assertFalse(SpeechPresence.heard(levels(0, 0, 60, 61, 59.5, 62, 64.6, 60.5, 61, 60, 63)));
    }

    /** 說話：背景約 60，說話段到 80 以上。 */
    @Test
    public void speechIsHeard() {
        assertTrue(SpeechPresence.heard(levels(0, 60, 61, 60, 78, 82, 80, 75, 61, 60)));
    }

    /** 開頭的 0 不能被當成背景，否則安靜的錄音也會「比背景高很多」。 */
    @Test
    public void leadingZerosAreIgnored() {
        assertFalse(SpeechPresence.heard(levels(0, 0, 0, 0, 0, 0, 62, 63, 64)));
    }

    @Test
    public void tooShortIsNotSpeech() {
        assertFalse(SpeechPresence.heard(levels(80, 60)));
    }
}
