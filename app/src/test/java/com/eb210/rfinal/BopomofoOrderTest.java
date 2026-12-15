package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class BopomofoOrderTest {

    @Test
    public void sortsLikeTheScreenshotShouldHave() {
        // 截圖中的字與正確讀音；原本照「錯在」排序時 堡 ㄅㄠˇ 排最後
        List<String> readings = new ArrayList<>(Arrays.asList(
                "ㄇㄨˇ", "ㄊㄞˋ", "ㄍㄨㄚ", "ㄏㄨㄚˋ", "ㄏㄟ", "ㄩㄣˋ", "ㄑㄧㄥˊ", "ㄋㄢˊ", "ㄒㄩㄝˊ", "ㄧㄤˊ", "ㄅㄠˇ"));
        Collections.sort(readings, BopomofoOrder::compare);
        assertEquals(Arrays.asList(
                "ㄅㄠˇ", "ㄇㄨˇ", "ㄊㄞˋ", "ㄋㄢˊ", "ㄍㄨㄚ", "ㄏㄟ", "ㄏㄨㄚˋ", "ㄑㄧㄥˊ", "ㄒㄩㄝˊ", "ㄧㄤˊ", "ㄩㄣˋ"),
                readings);
    }

    @Test
    public void toneBreaksTies() {
        assertTrue(BopomofoOrder.compare("ㄇㄚ", "ㄇㄚˊ") < 0);
        assertTrue(BopomofoOrder.compare("ㄇㄚˊ", "ㄇㄚˇ") < 0);
        assertTrue(BopomofoOrder.compare("ㄇㄚˇ", "ㄇㄚˋ") < 0);
        assertTrue(BopomofoOrder.compare("ㄇㄚˋ", "˙ㄇㄚ") < 0);
        assertEquals(5, BopomofoOrder.tone("ㄇㄚ˙"));
    }

    @Test
    public void finalsComeBeforeMedials() {
        // 國語辭典順序：ㄚ…ㄦ 在 ㄧㄨㄩ 之前
        assertTrue(BopomofoOrder.compare("ㄚ", "ㄧ") < 0);
        assertTrue(BopomofoOrder.compare("ㄦˊ", "ㄧˊ") < 0);
    }

    @Test
    public void missingReadingGoesLast() {
        assertTrue(BopomofoOrder.compare(null, "ㄅㄚ") > 0);
        assertTrue(BopomofoOrder.compare("ㄅㄚ", "") < 0);
        assertEquals(0, BopomofoOrder.compare(null, null));
    }
}
