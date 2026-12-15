package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Set;

public class PracticeStreakTest {

    @Test
    public void countsBackFromToday() {
        Set<Integer> days = PracticeStreak.parse("98,99,100");
        assertEquals(3, PracticeStreak.streak(days, 100));
    }

    @Test
    public void notYetPracticedTodayKeepsYesterdaysStreak() {
        Set<Integer> days = PracticeStreak.parse("97,98,99");
        assertEquals(3, PracticeStreak.streak(days, 100));
    }

    @Test
    public void missedYesterdayResets() {
        assertEquals(0, PracticeStreak.streak(PracticeStreak.parse("97,98"), 100));
        // 中間斷一天：只算斷掉之後的
        assertEquals(2, PracticeStreak.streak(PracticeStreak.parse("95,96,99,100"), 100));
    }

    @Test
    public void emptyAndBadData() {
        assertEquals(0, PracticeStreak.streak(PracticeStreak.parse(""), 100));
        assertEquals(0, PracticeStreak.streak(PracticeStreak.parse(null), 100));
        assertEquals(1, PracticeStreak.streak(PracticeStreak.parse("x,100"), 100));
    }

    @Test
    public void serializeDropsVeryOldDays() {
        Set<Integer> days = PracticeStreak.parse("1,999,1000");
        assertEquals("999,1000", PracticeStreak.serialize(days, 1000));
    }
}
