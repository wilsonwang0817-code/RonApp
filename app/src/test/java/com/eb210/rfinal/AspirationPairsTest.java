package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AspirationPairsTest {

    private static final String UNASPIRATED = "ㄅㄉㄍ";
    private static final String ASPIRATED = "ㄆㄊㄎ";

    /** 每一組都是最小對比：只有聲母不同(送氣 vs 不送氣、同部位)，韻母與聲調完全一樣。 */
    @Test
    public void everyPairDiffersOnlyInAspiration() {
        for (AspirationPairs.Group g : AspirationPairs.GROUPS) {
            for (AspirationPairs.Pair p : g.pairs) {
                String a = p.unaspirated.bopomofo;
                String b = p.aspirated.bopomofo;
                assertEquals(p.label(), a.substring(1), b.substring(1));
                int ia = UNASPIRATED.indexOf(p.unaspirated.initial());
                int ib = ASPIRATED.indexOf(p.aspirated.initial());
                assertTrue(p.label() + " 第一個字要是不送氣聲母", ia >= 0);
                assertEquals(p.label() + " 兩個字要同發音部位", ia, ib);
                assertFalse(p.unaspirated.aspirated);
                assertTrue(p.aspirated.aspirated);
            }
        }
    }

    @Test
    public void onlyBilabialGroupIsValidated() {
        assertFalse(AspirationPairs.GROUPS[0].experimental);
        assertTrue(AspirationPairs.GROUPS[1].experimental);
        assertTrue(AspirationPairs.GROUPS[2].experimental);
    }

    @Test
    public void scaleFractionClamps() {
        assertEquals(0f, AspirationPairs.scaleFraction(-5), 0f);
        assertEquals(0f, AspirationPairs.scaleFraction(Double.NaN), 0f);
        assertEquals(40 / 150f, AspirationPairs.scaleFraction(40), 1e-6f);
        assertEquals(1f, AspirationPairs.scaleFraction(400), 0f);
    }

    /** ㄍ 實測 37 ms 不該被判成送氣；ㄅ 一樣 40 ms 為分界。 */
    @Test
    public void velarsUseWiderThreshold() {
        AspirationPairs.Word gu = new AspirationPairs.Word("古", "ㄍㄨˇ", false);
        AspirationPairs.Word ku = new AspirationPairs.Word("苦", "ㄎㄨˇ", true);
        AspirationPairs.Word ba = new AspirationPairs.Word("爸", "ㄅㄚˋ", false);
        assertEquals("OK", AspirationPairs.judge(gu, 37));
        assertEquals("OK", AspirationPairs.judge(gu, 45));
        assertEquals("TOO_MUCH_AIR", AspirationPairs.judge(gu, 55));
        assertEquals("NEED_MORE_AIR", AspirationPairs.judge(ku, 45));
        assertEquals("OK", AspirationPairs.judge(ku, 167));
        assertEquals("TOO_MUCH_AIR", AspirationPairs.judge(ba, 45));
        assertEquals("OK", AspirationPairs.judge(ba, 14));
    }
}
