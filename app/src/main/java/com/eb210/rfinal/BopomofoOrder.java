package com.eb210.rfinal;

/**
 * 依字典的注音順序比較兩個字的讀音，給錯字本「依注音排序」用。
 * 先逐個符號比(ㄅㄆㄇㄈ…ㄙ、ㄚ…ㄦ、ㄧㄨㄩ，國語辭典的順序)，符號都相同時再比聲調(一聲→二→三→四→輕聲)。
 */
final class BopomofoOrder {

    /** 國語辭典的注音符號順序：聲母、韻母、介音。 */
    static final String SYMBOLS = "ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙㄚㄛㄜㄝㄞㄟㄠㄡㄢㄣㄤㄥㄦㄧㄨㄩ";

    private BopomofoOrder() {
    }

    /** 讀音 → 第幾聲(1~5)。一聲沒有符號；輕聲的 ˙ 可能寫在前面或後面。 */
    static int tone(String reading) {
        if (reading.indexOf('˙') >= 0) {
            return 5;
        }
        char last = reading.charAt(reading.length() - 1);
        return last == 'ˊ' ? 2 : last == 'ˇ' ? 3 : last == 'ˋ' ? 4 : 1;
    }

    /** 讀音去掉聲調符號，只留注音符號。 */
    static String symbols(String reading) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < reading.length(); i++) {
            char c = reading.charAt(i);
            if (SYMBOLS.indexOf(c) >= 0) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 沒有讀音資料的排在最後。 */
    static int compare(String a, String b) {
        boolean noA = a == null || symbols(a).isEmpty();
        boolean noB = b == null || symbols(b).isEmpty();
        if (noA || noB) {
            return noA == noB ? 0 : (noA ? 1 : -1);
        }
        String sa = symbols(a), sb = symbols(b);
        for (int i = 0; i < Math.min(sa.length(), sb.length()); i++) {
            int d = SYMBOLS.indexOf(sa.charAt(i)) - SYMBOLS.indexOf(sb.charAt(i));
            if (d != 0) {
                return d;
            }
        }
        if (sa.length() != sb.length()) {
            return sa.length() - sb.length(); // 前面都一樣時，短的在前(ㄅㄚ 在 ㄅㄚㄧ… 之前)
        }
        return tone(a) - tone(b);
    }
}
