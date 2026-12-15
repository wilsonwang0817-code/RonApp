package com.eb210.rfinal;

/**
 * 主頁書架：依畫面寬高算出書的大小與位置，讓書站在背景圖(bookcase.png)的木板上。
 *
 * 原本書是固定 180dp、用固定 dp 間距往下排：手機上勉強對齊，平板(10 吋)上書擠在左上角、
 * 浮在空中，右半邊與下半部全空。背景圖會被拉伸填滿整個區域，所以木板的位置是「高度的固定比例」，
 * 書的位置也改用比例計算。純計算、不碰 Android API，方便單元測試。
 */
final class BookshelfLayout {

    /** bookcase.png(1238×2173)裡第一、二層木板上緣占圖片高度的比例。 */
    static final double SHELF1_TOP = 767.0 / 2000;
    static final double SHELF2_TOP = 1672.0 / 2000;
    /** 第一層木板下緣(第二格空間從這裡開始)。 */
    static final double SHELF1_BOTTOM = 1092.0 / 2000;
    /** 書底壓進木板一點點，看起來是「站在」木板上而不是貼著邊緣。 */
    static final double SINK = 0.02;
    /** 書最多占一格空間高度的比例(上方留空，不頂到天花板)。 */
    static final double MAX_FILL = 0.85;

    /** 書的邊長(px)。 */
    final int bookSize;
    /** 兩本書之間的水平間距(px)。 */
    final int gap;
    /** 一排兩本書時左邊那本的 x(px)；右邊那本是 left + bookSize + gap。 */
    final int left;
    /** 第一排、第二排書的上緣 y(px)。 */
    final int row1Top;
    final int row2Top;
    /** 「功能介紹」按鈕中心的 y(px)：第二排書下方的木板(跟改版前一樣在最後一排書下面，不放兩排書中間)。 */
    final int introCenterY;

    private BookshelfLayout(int bookSize, int gap, int left, int row1Top, int row2Top, int introCenterY) {
        this.bookSize = bookSize;
        this.gap = gap;
        this.left = left;
        this.row1Top = row1Top;
        this.row2Top = row2Top;
        this.introCenterY = introCenterY;
    }

    /**
     * @param width   書架區域寬(px)
     * @param height  書架區域高(px)
     * @param minGap  書與書、書與邊緣的最小間距(px)
     * @param topReserve 第一格上方要留給連線狀態文字的高度(px)
     */
    static BookshelfLayout compute(int width, int height, int minGap, int topReserve) {
        double shelf1 = SHELF1_TOP * height;
        double shelf2 = SHELF2_TOP * height;
        double compartment1 = shelf1 - topReserve;
        double compartment2 = shelf2 - SHELF1_BOTTOM * height;
        double byHeight = MAX_FILL * Math.min(compartment1, compartment2);
        double byWidth = (width - 3.0 * minGap) / 2;
        int size = (int) Math.max(0, Math.min(byHeight, byWidth));
        // 書變大時間距也跟著放大，平板上兩本書不會黏在一起
        int gap = Math.max(minGap, (int) (size * 0.15));
        if (2 * size + 3 * gap > width) {
            gap = minGap;
        }
        int left = (width - (2 * size + gap)) / 2;
        int sink = (int) (SINK * height);
        int row1Top = (int) shelf1 + sink - size;
        int row2Top = (int) shelf2 + sink - size;
        // 第二排書底(木板上緣 + 下沉量)到畫面底部的正中間
        int introCenter = (int) (((SHELF2_TOP + SINK) + 1.0) / 2 * height);
        return new BookshelfLayout(size, gap, left, row1Top, row2Top, introCenter);
    }
}
