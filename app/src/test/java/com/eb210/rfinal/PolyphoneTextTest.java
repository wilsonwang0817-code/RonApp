package com.eb210.rfinal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PolyphoneTextTest {

    @Test
    public void suffixZiIsNeutral() {
        assertTrue(PolyphoneText.isNeutralZi("包子", 1));
        assertTrue(PolyphoneText.isNeutralZi("鞋子", 1));
        assertTrue(PolyphoneText.isNeutralZi("請念：橘子", 4));
    }

    @Test
    public void exceptionsAndLeadingZiKeepThirdTone() {
        assertFalse(PolyphoneText.isNeutralZi("電子琴", 1));
        assertFalse(PolyphoneText.isNeutralZi("孔子", 1));
        assertFalse(PolyphoneText.isNeutralZi("種子", 1));
        assertFalse(PolyphoneText.isNeutralZi("子彈", 0));
        assertFalse(PolyphoneText.isNeutralZi("請念：子", 3)); // 前面是標點，不是中文字
    }

    /** 念輕聲的「子」後面接選擇符 U+E01E1，其他字不動。 */
    @Test
    public void markInsertsSelectorOnlyAfterNeutralZi() {
        String v = PolyphoneText.SECOND_READING;
        org.junit.Assert.assertEquals("包子" + v, PolyphoneText.markNeutralZi("包子"));
        org.junit.Assert.assertEquals("電子琴", PolyphoneText.markNeutralZi("電子琴"));
        org.junit.Assert.assertEquals("子彈", PolyphoneText.markNeutralZi("子彈"));
    }
}
