package com.eb210.rfinal;

/**
 * 送氣練習的字表：每一組是「同韻母、同聲調，只差送不送氣」的兩個字(最小對比)，
 * 念起來唯一的差別就是有沒有吹氣，最適合用來練習與比對送氣長度(VOT)。
 *
 * ㄅ／ㄆ 的 40 ms 門檻與後端 v2 演算法已用人工標記驗證過；ㄉ／ㄊ 沿用同一門檻、ㄍ／ㄎ 用 50 ms(VELAR_THRESHOLD_MS)，都還沒驗證，
 * 標示為「實驗中」(文獻上 ㄍ 的不送氣 VOT 約 25~30 ms，比 ㄅㄉ 更接近門檻，較可能誤判)。
 */
final class AspirationPairs {

    /** 一個練習字：顯示的字、正確的完整注音、是不是送氣音。 */
    static final class Word {
        final String character;
        final String bopomofo;
        final boolean aspirated;

        Word(String character, String bopomofo, boolean aspirated) {
            this.character = character;
            this.bopomofo = bopomofo;
            this.aspirated = aspirated;
        }

        /** 聲母(注音第一個符號)，例如 ㄆ。 */
        String initial() {
            return bopomofo.substring(0, 1);
        }
    }

    /** 一組對比字：[0] 不送氣、[1] 送氣。 */
    static final class Pair {
        final Word unaspirated;
        final Word aspirated;

        Pair(Word unaspirated, Word aspirated) {
            this.unaspirated = unaspirated;
            this.aspirated = aspirated;
        }

        String label() {
            return unaspirated.character + "／" + aspirated.character;
        }
    }

    static final class Group {
        final String label;
        final boolean experimental;
        final Pair[] pairs;

        Group(String label, boolean experimental, Pair... pairs) {
            this.label = label;
            this.experimental = experimental;
            this.pairs = pairs;
        }
    }

    private static Pair pair(String c1, String b1, String c2, String b2) {
        return new Pair(new Word(c1, b1, false), new Word(c2, b2, true));
    }

    static final Group[] GROUPS = {
            // 原本調音器清單的「杯／配」聲調不同(ㄅㄟ 一聲、ㄆㄟˋ 四聲)，改成「被／配」只差送氣
            new Group("ㄅ／ㄆ", false,
                    pair("爸", "ㄅㄚˋ", "怕", "ㄆㄚˋ"),
                    pair("堡", "ㄅㄠˇ", "跑", "ㄆㄠˇ"),
                    pair("被", "ㄅㄟˋ", "配", "ㄆㄟˋ")),
            new Group("ㄉ／ㄊ", true,
                    pair("大", "ㄉㄚˋ", "踏", "ㄊㄚˋ"),
                    pair("肚", "ㄉㄨˋ", "兔", "ㄊㄨˋ")),
            new Group("ㄍ／ㄎ", true,
                    pair("古", "ㄍㄨˇ", "苦", "ㄎㄨˇ"),
                    pair("狗", "ㄍㄡˇ", "口", "ㄎㄡˇ")),
    };

    /** 送氣長度尺：0~MAX_MS，分界以上算送氣。 */
    static final double MAX_MS = 150;
    static final double THRESHOLD_MS = 40;
    /** ㄍ／ㄎ 的分界：舌根音不送氣本來就比較長(實測 ㄍ 16~37 ms，ㄎ 167~174 ms)，40 ms 太容易把 ㄍ 誤判成送氣。 */
    static final double VELAR_THRESHOLD_MS = 50;

    static double thresholdMs(String initial) {
        return "ㄍ".equals(initial) || "ㄎ".equals(initial) ? VELAR_THRESHOLD_MS : THRESHOLD_MS;
    }

    /**
     * 用後端量到的送氣長度，依這個聲母的分界重新判斷(後端統一用 40 ms)：
     * 回傳 OK / NEED_MORE_AIR / TOO_MUCH_AIR，跟後端的 feedback 同一套字串。
     */
    static String judge(Word word, double votMs) {
        boolean aspirated = votMs >= thresholdMs(word.initial());
        if (aspirated == word.aspirated) {
            return "OK";
        }
        return word.aspirated ? "NEED_MORE_AIR" : "TOO_MUCH_AIR";
    }

    /** 送氣長度在尺上的位置(0~1)，超出範圍就貼在兩端。 */
    static float scaleFraction(double votMs) {
        if (Double.isNaN(votMs)) {
            return 0f;
        }
        return (float) Math.max(0, Math.min(1, votMs / MAX_MS));
    }

    private AspirationPairs() {
    }
}
