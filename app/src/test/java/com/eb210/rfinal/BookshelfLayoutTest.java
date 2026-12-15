package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BookshelfLayoutTest {

    /** 共同條件：書不超出畫面、書底落在木板上、第二排不會碰到第一層木板。 */
    private static void assertSane(BookshelfLayout l, int w, int h, int topReserve) {
        assertTrue("書要有大小", l.bookSize > 0);
        assertTrue("左邊不超出", l.left >= 0);
        assertTrue("右邊不超出", l.left + 2 * l.bookSize + l.gap <= w);
        assertTrue("第一排不蓋到狀態文字", l.row1Top >= topReserve);
        int shelf1 = (int) (BookshelfLayout.SHELF1_TOP * h);
        int shelf2 = (int) (BookshelfLayout.SHELF2_TOP * h);
        int row1Bottom = l.row1Top + l.bookSize;
        int row2Bottom = l.row2Top + l.bookSize;
        assertTrue("第一排書底在第一層木板上", row1Bottom >= shelf1 && row1Bottom <= shelf1 + 0.05 * h);
        assertTrue("第二排書底在第二層木板上", row2Bottom >= shelf2 && row2Bottom <= shelf2 + 0.05 * h);
        assertTrue("第二排書頂不碰到第一層木板", l.row2Top >= (int) (BookshelfLayout.SHELF1_BOTTOM * h));
        // 左右置中
        int rightSpace = w - (l.left + 2 * l.bookSize + l.gap);
        assertTrue(Math.abs(rightSpace - l.left) <= 1);
    }

    @Test
    public void phonePixel6a() {
        // 411×785dp 的書架區域，density 2.625
        int w = 1080, h = 2060, gap = 42, top = 105;
        BookshelfLayout l = BookshelfLayout.compute(w, h, gap, top);
        assertSane(l, w, h, top);
        // 寬度限制：手機上書大約跟原本 180dp(472px)差不多
        assertTrue(l.bookSize > 420 && l.bookSize < 500);
    }

    @Test
    public void tablet10Inch() {
        // 800×1150dp，density 2.0
        int w = 1600, h = 2300, gap = 32, top = 80;
        BookshelfLayout l = BookshelfLayout.compute(w, h, gap, top);
        assertSane(l, w, h, top);
        // 平板上書明顯變大(原本固定 180dp = 360px，這裡約 1.5 倍)，兩本書佔掉大半寬度
        assertTrue(l.bookSize > 520);
        assertTrue(2 * l.bookSize + l.gap > w / 2);
    }

    @Test
    public void landscapeTabletLimitedByHeight() {
        int w = 2560, h = 1400, gap = 32, top = 80;
        BookshelfLayout l = BookshelfLayout.compute(w, h, gap, top);
        assertSane(l, w, h, top);
        assertEquals((int) (BookshelfLayout.MAX_FILL
                * (BookshelfLayout.SHELF2_TOP - BookshelfLayout.SHELF1_BOTTOM) * h), l.bookSize);
    }

    @Test
    public void introButtonSitsBelowSecondRow() {
        int h = 2060;
        BookshelfLayout l = BookshelfLayout.compute(1080, h, 42, 105);
        // 按鈕(手機約 48dp ≈ 126px 高)整個在第二排書下方、畫面內
        int halfButton = 63;
        assertTrue(l.introCenterY - halfButton > l.row2Top + l.bookSize);
        assertTrue(l.introCenterY + halfButton < h);
    }
}
