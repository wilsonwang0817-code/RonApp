package com.eb210.rfinal;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BaseActivityScaleTest {

    @Test
    public void phonesAreNotScaled() {
        assertEquals(1f, BaseActivity.tabletScale(360), 0f);
        assertEquals(1f, BaseActivity.tabletScale(411), 0f);   // Pixel 6a
        assertEquals(1f, BaseActivity.tabletScale(599), 0f);
    }

    @Test
    public void tabletsScaleToAbout540dp() {
        // 10 吋平板(800dp)：800 / 540 ≈ 1.48
        assertEquals(800f / 540f, BaseActivity.tabletScale(800), 1e-6f);
        // 7 吋平板(600dp)：略為放大
        assertEquals(600f / 540f, BaseActivity.tabletScale(600), 1e-6f);
    }

    @Test
    public void largeTabletsAreCapped() {
        assertEquals(BaseActivity.MAX_SCALE, BaseActivity.tabletScale(1200), 0f);
    }
}
