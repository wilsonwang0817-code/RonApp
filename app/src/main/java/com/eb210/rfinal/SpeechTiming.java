package com.eb210.rfinal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 語速分析：用音量(每 20ms 一格、每 10ms 移動一次)找出一段錄音裡「有在發聲」的段落，
 * 算出總時長、字與字之間的停頓。中文一個字就是一個音節，所以音節數直接用目標詞的字數，
 * 不需要另外估算。
 *
 * 門檻是相對的：以錄音中最安靜的部分當背景、最大聲的部分當基準，避免手機音量或
 * 距離不同就判斷失準。
 */
final class SpeechTiming {

    /** 字與字之間的靜音超過這個長度才算「停頓」(正常連讀的塞音閉合只有幾十毫秒)。 */
    static final double PAUSE_MIN_SEC = 0.25;
    private static final double FRAME_SEC = 0.02;
    private static final double HOP_SEC = 0.01;
    private static final double MIN_BLOB_SEC = 0.05; // 短於這個長度的聲音視為雜音(按鍵聲等)

    /** 發聲開始與結束(秒，相對於音檔開頭)。 */
    final double startSec;
    final double endSec;
    /** 有在發聲的段落 {開始秒, 結束秒}。 */
    final List<double[]> segments;
    /** 超過 PAUSE_MIN_SEC 的停頓 {開始秒, 結束秒}。 */
    final List<double[]> pauses;

    private SpeechTiming(double startSec, double endSec, List<double[]> segments, List<double[]> pauses) {
        this.startSec = startSec;
        this.endSec = endSec;
        this.segments = segments;
        this.pauses = pauses;
    }

    /** 從第一個發聲到最後一個發聲的總時長(含中間停頓)。 */
    double totalSec() {
        return endSec - startSec;
    }

    double pauseSec() {
        double s = 0;
        for (double[] p : pauses) {
            s += p[1] - p[0];
        }
        return s;
    }

    /** 扣掉停頓後真正在發聲的時間。 */
    double articulationSec() {
        return totalSec() - pauseSec();
    }

    /** 分析 16-bit PCM；錄音太安靜(找不到明顯的發聲)時回傳 null。 */
    static SpeechTiming analyze(short[] pcm, int sampleRate) {
        int frameLen = (int) (sampleRate * FRAME_SEC);
        int hop = (int) (sampleRate * HOP_SEC);
        if (pcm.length < frameLen) {
            return null;
        }
        int n = 1 + (pcm.length - frameLen) / hop;
        double[] db = new double[n];
        for (int f = 0; f < n; f++) {
            double sum = 0;
            int off = f * hop;
            for (int i = 0; i < frameLen; i++) {
                double s = pcm[off + i] / 32768.0;
                sum += s * s;
            }
            db[f] = 10 * Math.log10(Math.max(sum / frameLen, 1e-12));
        }
        double[] sorted = db.clone();
        Arrays.sort(sorted);
        double floor = sorted[(int) (0.10 * (n - 1))];
        double peak = sorted[(int) (0.99 * (n - 1))];
        if (peak - floor < 10) {
            return null; // 整段幾乎一樣大聲，找不到語音
        }
        // 比背景大 10dB 以上，且不低於最大聲 30dB 以內，才算在發聲
        double threshold = Math.max(floor + 10, peak - 30);
        boolean[] voiced = new boolean[n];
        for (int f = 0; f < n; f++) {
            voiced[f] = db[f] > threshold;
        }
        // 去掉太短的聲音(按鍵聲、碰撞聲)
        int minBlob = (int) Math.ceil(MIN_BLOB_SEC / HOP_SEC);
        for (int f = 0; f < n; ) {
            if (!voiced[f]) {
                f++;
                continue;
            }
            int e = f;
            while (e < n && voiced[e]) {
                e++;
            }
            if (e - f < minBlob) {
                Arrays.fill(voiced, f, e, false);
            }
            f = e;
        }

        List<double[]> segments = new ArrayList<>();
        for (int f = 0; f < n; ) {
            if (!voiced[f]) {
                f++;
                continue;
            }
            int e = f;
            while (e < n && voiced[e]) {
                e++;
            }
            double s = (double) f * hop / sampleRate;
            double t = ((double) (e - 1) * hop + frameLen) / sampleRate;
            segments.add(new double[]{s, t});
            f = e;
        }
        if (segments.isEmpty()) {
            return null;
        }
        List<double[]> pauses = new ArrayList<>();
        for (int i = 1; i < segments.size(); i++) {
            double gapStart = segments.get(i - 1)[1];
            double gapEnd = segments.get(i)[0];
            if (gapEnd - gapStart >= PAUSE_MIN_SEC) {
                pauses.add(new double[]{gapStart, gapEnd});
            }
        }
        return new SpeechTiming(segments.get(0)[0], segments.get(segments.size() - 1)[1], segments, pauses);
    }

    /** 讀出的 WAV 內容：單聲道 16-bit PCM(多聲道只取第一聲道)與取樣率。 */
    static final class Pcm {
        final short[] samples;
        final int sampleRate;

        Pcm(short[] samples, int sampleRate) {
            this.samples = samples;
            this.sampleRate = sampleRate;
        }
    }

    /** 解析 16-bit PCM WAV；依 chunk 尋找 fmt/data，不假設檔頭固定 44 bytes。 */
    static Pcm readWav(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int r;
        while ((r = in.read(buf)) > 0) {
            bos.write(buf, 0, r);
        }
        byte[] b = bos.toByteArray();
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        if (b.length < 12 || !"RIFF".equals(new String(b, 0, 4, "US-ASCII")) || !"WAVE".equals(new String(b, 8, 4, "US-ASCII"))) {
            throw new IOException("不是 WAV 檔");
        }
        int channels = 1, sampleRate = 16000, bits = 16;
        int pos = 12;
        while (pos + 8 <= b.length) {
            String id = new String(b, pos, 4, "US-ASCII");
            int size = bb.getInt(pos + 4);
            int body = pos + 8;
            if ("fmt ".equals(id)) {
                channels = bb.getShort(body + 2);
                sampleRate = bb.getInt(body + 4);
                bits = bb.getShort(body + 14);
            } else if ("data".equals(id)) {
                if (bits != 16) {
                    throw new IOException("只支援 16-bit PCM");
                }
                // 有些錄音庫沒回填 data 大小，或大小超過實際長度：一律以檔案實際剩餘長度為準
                int len = (size <= 0 || body + size > b.length) ? b.length - body : size;
                int frames = len / (2 * channels);
                short[] out = new short[frames];
                for (int i = 0; i < frames; i++) {
                    out[i] = bb.getShort(body + i * 2 * channels);
                }
                return new Pcm(out, sampleRate);
            }
            pos = body + size + (size & 1);
        }
        throw new IOException("WAV 檔裡找不到音訊資料");
    }
}
