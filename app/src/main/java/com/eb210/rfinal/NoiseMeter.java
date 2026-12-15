package com.eb210.rfinal;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 環境噪音量測：用麥克風錄一段時間，算出整體噪音大小與各頻段噪音大小。
 *
 * 注意：手機麥克風沒有經過校正，這裡量到的是相對於數位滿刻度的 dBFS(負數，越接近 0 越吵)，
 * 不是聲學上的 dB SPL；各門檻值都是依經驗訂的，之後要依實測結果調整。
 *
 * 頻段以純音測試會測的頻率為中心，每段一個八度音程(中心頻率 ÷√2 ～ ×√2)，
 * 這樣才能對應「哪個測試頻率可能被噪音蓋掉」。
 *
 * 量測切成每段約 0.5 秒的時間窗，不再只用整段平均：用聲學常用的 L10/L50/L90 統計量
 * 判斷環境是否穩定，短暫的突發噪音(說話、碰撞)會被排除後重新評估，環境中途改變時改以
 * 最近穩定的時段評估，避免「前面很吵後面安靜」或「前面安靜後面變吵」被一個平均值掩蓋。
 */
final class NoiseMeter {

    private static final String TAG = "NoiseMeter";

    /** 純音測試的頻率，也是噪音頻段的中心頻率。 */
    static final int[] BAND_CENTERS = {125, 250, 500, 1000, 2000, 4000, 8000};

    // 整體噪音門檻(dBFS)：低於 QUIET_MAX 算安靜，高於 NOISY_MAX 算太吵，中間算有點吵
    static final double QUIET_MAX_DB = -55;
    static final double NOISY_MAX_DB = -40;
    // 單一頻段的噪音門檻(dBFS)：頻段能量只是整體的一部分，所以門檻比整體低
    static final double BAND_QUIET_MAX_DB = -65;
    static final double BAND_NOISY_MAX_DB = -50;

    private static final int SAMPLE_RATE = 44100; // 要分析到 8000Hz，取樣率至少 16k，用 44.1k 保險
    private static final int FFT_SIZE = 4096;     // 每格約 10.8Hz，125Hz 頻段(88~177Hz)也切得出來
    private static final double MIN_POWER = 1e-12;

    // ---- 分段統計參數 ----
    static final int FRAMES_PER_WINDOW = 5;   // 5 × 4096 / 44100 ≈ 0.46 秒一段
    static final int MIN_WINDOWS = 10;        // 約 5 秒
    static final int MAX_WINDOWS = 20;        // 不穩定時最多延長到約 10 秒
    private static final double TRANSIENT_MARGIN_DB = 10;  // 比中位數(L50)大這麼多的段落視為突發噪音
    private static final double MAX_TRANSIENT_RATIO = 0.3; // 突發段超過這個比例，就不是「偶發」而是環境本身在變
    private static final double STABLE_SPREAD_DB = 10;     // L10 − L90 在這範圍內視為穩定
    private static final int RECENT_WINDOWS = 4;           // 「最近約 2 秒」
    private static final double RECENT_RANGE_DB = 5;       // 最近幾段的最大最小差在這範圍內視為已穩定
    private static final double EARLIER_LOUDER_DB = 6;     // 前段比最近段吵這麼多時提醒使用者

    enum NoiseLevel { QUIET, SLIGHT, LOUD }

    /** 評估方式：對應畫面上要給使用者的說明。 */
    enum Evaluation {
        STABLE,             // 全程穩定，用全部時段
        TRANSIENTS_REMOVED, // 有短暫突發噪音且已結束，排除後用其餘時段
        RECENT_STABLE,      // 環境中途改變，用最近穩定的約 2 秒
        UNSTABLE            // 到上限仍持續變化，用 L10 保守評估
    }

    static final class Result {
        /** 用來判定的整體噪音(dBFS)：依評估方式取自選用時段的能量平均，UNSTABLE 時為 L10。 */
        final double overallDb;
        /** 各頻段噪音(dBFS)，取自選用時段的能量平均。 */
        final double[] bandDb;
        /** 每一段的整體噪音(dBFS)，依時間順序。 */
        final double[] windowDb;
        /** 每一段是否被拿來評估(false = 被排除的突發段或較早的時段)。 */
        final boolean[] used;
        final double l10, l50, l90;
        final Evaluation evaluation;
        /** RECENT_STABLE 時，較早的時段明顯比最近吵(噪音可能再出現)。 */
        final boolean earlierLouder;

        Result(double overallDb, double[] bandDb, double[] windowDb, boolean[] used,
               double l10, double l50, double l90, Evaluation evaluation, boolean earlierLouder) {
            this.overallDb = overallDb;
            this.bandDb = bandDb;
            this.windowDb = windowDb;
            this.used = used;
            this.l10 = l10;
            this.l50 = l50;
            this.l90 = l90;
            this.evaluation = evaluation;
            this.earlierLouder = earlierLouder;
        }

        NoiseLevel level() {
            return classify(overallDb);
        }

        int excludedCount() {
            int c = 0;
            for (boolean u : used) {
                if (!u) {
                    c++;
                }
            }
            return c;
        }
    }

    interface Listener {
        /** 每量完一段(約 0.5 秒)回報一次該段的整體噪音，用來即時更新畫面。 */
        void onWindow(int index, double windowDb);

        void onFinished(Result result);

        void onError(String message);
    }

    static NoiseLevel classify(double overallDb) {
        if (overallDb < QUIET_MAX_DB) {
            return NoiseLevel.QUIET;
        } else if (overallDb < NOISY_MAX_DB) {
            return NoiseLevel.SLIGHT;
        }
        return NoiseLevel.LOUD;
    }

    /**
     * 把整體噪音換成調音器指針表用的 0~1 分數：越安靜越接近 1(綠色)。
     * 指針表的分界是 0.4 / 0.8，這裡讓 QUIET_MAX 對到 0.8、NOISY_MAX 對到 0.4，
     * 指針落在哪個顏色區段就跟判定結果一致。
     */
    static double toGaugeScore(double overallDb) {
        if (overallDb <= QUIET_MAX_DB) {
            return 0.8 + 0.2 * clamp((QUIET_MAX_DB - overallDb) / 15.0);
        } else if (overallDb <= NOISY_MAX_DB) {
            return 0.4 + 0.4 * (NOISY_MAX_DB - overallDb) / (NOISY_MAX_DB - QUIET_MAX_DB);
        }
        return 0.4 * clamp(1.0 - (overallDb - NOISY_MAX_DB) / 20.0);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    /**
     * 依目前收集到的各段資料判斷能不能下結論；還需要繼續量時回傳 null。
     * forceFinish = 已到時間上限，必須給出結論(此時不穩定就用 L10 保守評估)。
     */
    static Result evaluate(List<Double> winMeanSquare, List<double[]> winBandPower, boolean forceFinish) {
        int n = winMeanSquare.size();
        double[] db = new double[n];
        for (int i = 0; i < n; i++) {
            db[i] = toDb(winMeanSquare.get(i));
        }
        double[] sorted = db.clone();
        Arrays.sort(sorted);
        double l90 = percentile(sorted, 0.10); // 90% 時間都比它大：持續的背景噪音
        double l50 = percentile(sorted, 0.50);
        double l10 = percentile(sorted, 0.90); // 只有 10% 時間超過它：突發的大聲事件

        boolean[] isTransient = new boolean[n];
        int transientCount = 0;
        for (int i = 0; i < n; i++) {
            isTransient[i] = db[i] > l50 + TRANSIENT_MARGIN_DB;
            if (isTransient[i]) {
                transientCount++;
            }
        }
        boolean lastIsTransient = isTransient[n - 1];

        boolean[] used = new boolean[n];
        Evaluation evaluation;
        boolean earlierLouder = false;

        if (transientCount == 0 && l10 - l90 <= STABLE_SPREAD_DB) {
            evaluation = Evaluation.STABLE;
            Arrays.fill(used, true);
        } else if (transientCount > 0 && transientCount <= MAX_TRANSIENT_RATIO * n && !lastIsTransient) {
            // 突發噪音已經結束(最後一段不是突發)才能排除；最後一段還很吵代表噪音可能還在持續
            evaluation = Evaluation.TRANSIENTS_REMOVED;
            for (int i = 0; i < n; i++) {
                used[i] = !isTransient[i];
            }
        } else if (n >= RECENT_WINDOWS && recentIsStable(db)) {
            // 環境中途改變後已經穩定下來：以最近這段代表接下來測試時的環境
            evaluation = Evaluation.RECENT_STABLE;
            for (int i = n - RECENT_WINDOWS; i < n; i++) {
                used[i] = true;
            }
            if (n > RECENT_WINDOWS) {
                double earlier = toDb(meanOf(winMeanSquare, 0, n - RECENT_WINDOWS));
                double recent = toDb(meanOf(winMeanSquare, n - RECENT_WINDOWS, n));
                earlierLouder = earlier > recent + EARLIER_LOUDER_DB;
            }
        } else if (!forceFinish) {
            return null; // 還在變化，繼續量
        } else {
            evaluation = Evaluation.UNSTABLE;
            Arrays.fill(used, true);
        }

        double msSum = 0;
        int usedCount = 0;
        double[] bandSum = new double[BAND_CENTERS.length];
        for (int i = 0; i < n; i++) {
            if (!used[i]) {
                continue;
            }
            msSum += winMeanSquare.get(i);
            double[] bp = winBandPower.get(i);
            for (int b = 0; b < bandSum.length; b++) {
                bandSum[b] += bp[b];
            }
            usedCount++;
        }
        double[] bandDb = new double[BAND_CENTERS.length];
        for (int b = 0; b < bandDb.length; b++) {
            bandDb[b] = toDb(bandSum[b] / usedCount);
        }
        double overall = evaluation == Evaluation.UNSTABLE ? l10 : toDb(msSum / usedCount);
        return new Result(overall, bandDb, db, used, l10, l50, l90, evaluation, earlierLouder);
    }

    private static boolean recentIsStable(double[] db) {
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (int i = db.length - RECENT_WINDOWS; i < db.length; i++) {
            min = Math.min(min, db[i]);
            max = Math.max(max, db[i]);
        }
        return max - min <= RECENT_RANGE_DB;
    }

    private static double meanOf(List<Double> values, int from, int to) {
        double s = 0;
        for (int i = from; i < to; i++) {
            s += values.get(i);
        }
        return s / (to - from);
    }

    /** sorted 由小到大；p=0.1 取第 10 百分位。 */
    private static double percentile(double[] sorted, double p) {
        int idx = (int) Math.round(p * (sorted.length - 1));
        return sorted[Math.max(0, Math.min(sorted.length - 1, idx))];
    }

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean running = false;
    private Thread worker;

    NoiseMeter(Context context) {
        this.context = context.getApplicationContext();
    }

    boolean isRunning() {
        return running;
    }

    /** 開始量測(約 5~10 秒，視環境是否穩定)；呼叫前必須已取得錄音權限。結果一律在主執行緒回呼。 */
    void start(final Listener listener) {
        stop();
        running = true;
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                measure(listener);
            }
        }, "NoiseMeter");
        worker.start();
    }

    void stop() {
        running = false;
        if (worker != null) {
            try {
                worker.join(500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            worker = null;
        }
    }

    /**
     * 預設的麥克風來源會套用系統降噪/自動增益(做調音器時踩過)，量到的噪音會比實際小，
     * 所以優先用不做任何處理的 UNPROCESSED(Android 7 以上且手機有支援)，否則退回 VOICE_RECOGNITION。
     */
    private int pickAudioSource() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            String supported = am != null ? am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) : null;
            if ("true".equals(supported)) {
                return MediaRecorder.AudioSource.UNPROCESSED;
            }
        }
        return MediaRecorder.AudioSource.VOICE_RECOGNITION;
    }

    private void measure(final Listener listener) {
        int minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (minBuf <= 0) {
            postError(listener, "這支手機不支援環境噪音量測所需的錄音格式");
            return;
        }
        int source = pickAudioSource();
        AudioRecord record;
        try {
            record = new AudioRecord(source, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf, FFT_SIZE * 4));
        } catch (SecurityException | IllegalArgumentException e) {
            Log.e(TAG, "建立 AudioRecord 失敗", e);
            postError(listener, "無法使用麥克風，請確認錄音權限");
            return;
        }
        if (record.getState() != AudioRecord.STATE_INITIALIZED) {
            record.release();
            postError(listener, "麥克風初始化失敗，可能正被其他 App 使用");
            return;
        }
        Log.d(TAG, "錄音來源：" + (source == MediaRecorder.AudioSource.UNPROCESSED ? "UNPROCESSED" : "VOICE_RECOGNITION(可能含自動增益)"));

        double[] window = hannWindow(FFT_SIZE);
        double windowPower = 0;
        for (double w : window) {
            windowPower += w * w;
        }
        double scale = 2.0 / (FFT_SIZE * windowPower);
        double binHz = (double) SAMPLE_RATE / FFT_SIZE;

        List<Double> winMeanSquare = new ArrayList<>();
        List<double[]> winBandPower = new ArrayList<>();
        double curSquareSum = 0;
        double[] curBand = new double[BAND_CENTERS.length];
        int curFrames = 0;
        Result result = null;

        short[] pcm = new short[FFT_SIZE];
        double[] re = new double[FFT_SIZE];
        double[] im = new double[FFT_SIZE];

        try {
            record.startRecording();
            // 麥克風剛啟動的前一小段常有爆音/靜音，先丟掉不算(沿用調音器的暖機經驗)
            readFully(record, pcm);

            while (running && result == null) {
                int n = readFully(record, pcm);
                if (n < FFT_SIZE) {
                    break;
                }
                for (int i = 0; i < FFT_SIZE; i++) {
                    double s = pcm[i] / 32768.0;
                    curSquareSum += s * s;
                    re[i] = s * window[i];
                    im[i] = 0;
                }
                fft(re, im);
                // 單邊功率頻譜，依 Parseval 定理正規化成「均方值」，全部頻段加總約等於整體 mean(x²)
                for (int b = 0; b < BAND_CENTERS.length; b++) {
                    double lo = BAND_CENTERS[b] / Math.sqrt(2);
                    double hi = BAND_CENTERS[b] * Math.sqrt(2);
                    int kLo = Math.max(1, (int) Math.ceil(lo / binHz));
                    int kHi = Math.min(FFT_SIZE / 2 - 1, (int) Math.floor(hi / binHz));
                    double p = 0;
                    for (int k = kLo; k <= kHi; k++) {
                        p += (re[k] * re[k] + im[k] * im[k]) * scale;
                    }
                    curBand[b] += p;
                }
                curFrames++;

                if (curFrames < FRAMES_PER_WINDOW) {
                    continue;
                }
                // 一段(約 0.5 秒)結束：存下這段的平均，回報畫面，再判斷能不能下結論
                double ms = curSquareSum / (FFT_SIZE * (double) curFrames);
                double[] bp = new double[BAND_CENTERS.length];
                for (int b = 0; b < bp.length; b++) {
                    bp[b] = curBand[b] / curFrames;
                }
                winMeanSquare.add(ms);
                winBandPower.add(bp);
                curSquareSum = 0;
                Arrays.fill(curBand, 0);
                curFrames = 0;

                final int index = winMeanSquare.size() - 1;
                final double winDb = toDb(ms);
                Log.d(TAG, String.format("第 %d 段：%.1f dBFS", index + 1, winDb));
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (running) {
                            listener.onWindow(index, winDb);
                        }
                    }
                });

                if (winMeanSquare.size() >= MIN_WINDOWS) {
                    result = evaluate(winMeanSquare, winBandPower, winMeanSquare.size() >= MAX_WINDOWS);
                }
            }
        } catch (IllegalStateException e) {
            Log.e(TAG, "錄音過程失敗", e);
            postError(listener, "錄音過程發生錯誤，請再試一次");
            return;
        } finally {
            try {
                record.stop();
            } catch (IllegalStateException ignored) {
            }
            record.release();
        }

        if (!running) {
            return; // 被 stop() 中斷，不回報結果
        }
        running = false;
        if (result == null) {
            postError(listener, "沒有錄到足夠的聲音，請再試一次");
            return;
        }
        final Result finalResult = result;
        Log.d(TAG, String.format("量測完成：%s，評估值 %.1f，L90 %.1f，L50 %.1f，L10 %.1f，共 %d 段，排除 %d 段",
                result.evaluation, result.overallDb, result.l90, result.l50, result.l10,
                result.windowDb.length, result.excludedCount()));
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                listener.onFinished(finalResult);
            }
        });
    }

    private void postError(final Listener listener, final String message) {
        running = false;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                listener.onError(message);
            }
        });
    }

    private static int readFully(AudioRecord record, short[] buf) {
        int offset = 0;
        while (offset < buf.length) {
            int n = record.read(buf, offset, buf.length - offset);
            if (n <= 0) {
                break;
            }
            offset += n;
        }
        return offset;
    }

    private static double toDb(double meanSquare) {
        return 10 * Math.log10(Math.max(meanSquare, MIN_POWER));
    }

    private static double[] hannWindow(int n) {
        double[] w = new double[n];
        for (int i = 0; i < n; i++) {
            w[i] = 0.5 * (1 - Math.cos(2 * Math.PI * i / (n - 1)));
        }
        return w;
    }

    /** 原地計算的 radix-2 FFT，n 必須是 2 的次方。 */
    private static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) {
                j ^= bit;
            }
            j ^= bit;
            if (i < j) {
                double t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len;
            double wRe = Math.cos(ang), wIm = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double curRe = 1, curIm = 0;
                for (int k = 0; k < len / 2; k++) {
                    int a = i + k, b = a + len / 2;
                    double tRe = re[b] * curRe - im[b] * curIm;
                    double tIm = re[b] * curIm + im[b] * curRe;
                    re[b] = re[a] - tRe;
                    im[b] = im[a] - tIm;
                    re[a] += tRe;
                    im[a] += tIm;
                    double nRe = curRe * wRe - curIm * wIm;
                    curIm = curRe * wIm + curIm * wRe;
                    curRe = nRe;
                }
            }
        }
    }
}
