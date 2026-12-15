package com.eb210.rfinal;

import java.util.Map;

/**
 * 低頻被環境噪音蓋過時的保守估計：噪音只會把聽閾量高，所以量到的值是上限；
 * 一般聽損低頻比高頻輕，再拿最接近的、沒受噪音影響的頻率(通常是 1k)當另一個上限，兩者取小。
 * 這樣只可能少補、不會補過頭；低頻比高頻差的聽損(較少見)會補得不夠，到安靜處重測就能換成實測值。
 */
final class NoiseMaskedEstimate {

    private NoiseMaskedEstimate() {
    }

    /**
     * @param correctedDb 這個頻率量到的值(已減掉耳機校正)，可能偏高
     * @param freq        這個頻率
     * @param unmasked    沒受噪音影響的頻率的校正後聽損
     * @return 估計值；沒有比它高、沒受影響的頻率可參考時回傳 null(不補償)
     */
    static Integer estimate(int correctedDb, int freq, Map<Integer, Integer> unmasked) {
        Integer refFreq = null;
        for (int f : unmasked.keySet()) {
            if (f > freq && (refFreq == null || f < refFreq)) {
                refFreq = f;
            }
        }
        if (refFreq == null) {
            return null;
        }
        return Math.min(correctedDb, unmasked.get(refFreq));
    }
}
