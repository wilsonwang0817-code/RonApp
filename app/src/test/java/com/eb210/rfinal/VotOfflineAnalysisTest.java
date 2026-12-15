package com.eb210.rfinal;

import java.io.File;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * VOT 量測的離線比對(10/19)：對 changelog/week_1020/vot_recordings 的錄音，
 * 1. 照伺服器 plosive_analysis.py 的算法找爆破點(確認跟伺服器一致)；
 * 2. 用「低頻(<400 Hz)能量」找聲帶開始振動的時間：聲帶振動才有低頻能量(Praat 頻譜圖最下方的深色橫帶)，
 *    ㄆ 的送氣是高頻噪音，幾乎沒有低頻，所以低頻能量出現的時間就是振動起點；反應比 pyin 快很多。
 * 跟伺服器回傳的 burst_ms／voicing_ms／vot_ms 並列，結果寫到 vot_offline_compare.csv。
 * 沒有錄音資料夾時直接略過(這是分析工具，不是功能測試)。
 */
public class VotOfflineAnalysisTest {

    private static final double HOP_S = 0.002, WIN_S = 0.008;

    @Test
    public void compareWithServer() throws Exception {
        analyze("vot_recordings", "vot_raw_log_files.txt", "vot_offline_compare.csv");
        analyze("vot_recordings_natural", "vot_raw_log_natural.txt", "vot_offline_compare_natural.csv");
    }

    private void analyze(String dirName, String logName, String outName) throws Exception {
        File dir = new File("../changelog/week_1020/" + dirName);
        if (!dir.isDirectory()) {
            dir = new File("changelog/week_1020/" + dirName);
        }
        File log = new File(dir.getParentFile(), logName);
        if (!dir.isDirectory() || !log.isFile()) {
            return;
        }
        java.util.Set<String> tooEarly = new java.util.HashSet<>();
        for (String line : Files.readAllLines(log.toPath(), StandardCharsets.UTF_8)) {
            Matcher em = Pattern.compile("檔案=(\\S+?\\.wav)｜太早開始念").matcher(line);
            if (em.find()) {
                tooEarly.add(em.group(1));
            }
        }
        Map<String, double[]> server = parseServerLog(log);
        File[] files = dir.listFiles((d, name) -> name.endsWith(".wav"));
        Arrays.sort(files);
        StringBuilder csv = new StringBuilder(
                "file,set,char,server_burst_ms,server_voicing_ms,server_vot_ms,my_burst_ms,lf_voicing_ms,lf_vot_ms\n");
        StringBuilder report = new StringBuilder("\n【" + dirName + "】\n檔案 | 伺服器 爆破/振動/VOT | 本程式 爆破 | 低頻法 振動/VOT\n");
        Map<String, List<Double>> serverVot = new HashMap<>(), lfVot = new HashMap<>();
        for (File f : files) {
            String name = f.getName();
            String ch = name.split("_")[2];
            String set = dirName.endsWith("natural") ? "N" : name.compareTo("20261019_2005") < 0 ? "A" : "B";
            double[] x = readWav(f);
            int sr = sampleRate(f);
            double burstMs = serverStyleBurstMs(x, sr);
            double voicingMs = lowFreqVoicingMs(x, sr, burstMs);
            double[] s = server.get(name);
            double lfVotMs = voicingMs - burstMs;
            if (tooEarly.contains(name)) {
                report.append(name).append(" | 太早開始念，排除\n");
                continue;
            }
            String key = set + ch;
            serverVot.computeIfAbsent(key, k -> new ArrayList<>()).add(s != null ? s[2] : Double.NaN);
            lfVot.computeIfAbsent(key, k -> new ArrayList<>()).add(lfVotMs);
            csv.append(String.format(Locale.US, "%s,%s,%s,%.0f,%.0f,%.0f,%.0f,%.0f,%.0f\n", name, set, ch,
                    s != null ? s[0] : Double.NaN, s != null ? s[1] : Double.NaN, s != null ? s[2] : Double.NaN,
                    burstMs, voicingMs, lfVotMs));
            report.append(String.format(Locale.US, "%s | %4.0f / %4.0f / %4.0f | %4.0f | %4.0f / %4.0f\n", name,
                    s != null ? s[0] : Double.NaN, s != null ? s[1] : Double.NaN, s != null ? s[2] : Double.NaN,
                    burstMs, voicingMs, lfVotMs));
        }
        report.append("\n組別 字 | 伺服器 VOT 中位數 | 低頻法 VOT 中位數\n");
        for (String key : new String[]{"A堡", "A跑", "B堡", "B跑", "N堡", "N跑"}) {
            if (serverVot.containsKey(key)) {
                report.append(String.format(Locale.US, "%s | %5.0f | %5.0f\n", key,
                        median(serverVot.get(key)), median(lfVot.get(key))));
            }
        }
        try (PrintWriter w = new PrintWriter(new File(dir.getParentFile(), outName), "UTF-8")) {
            w.print(csv);
        }
        System.out.println(report);
    }

    // ---------- 伺服器 plosive_analysis.py 的爆破點算法 ----------

    static double serverStyleBurstMs(double[] y, int sr) {
        int hop = Math.max(1, (int) (sr * HOP_S));
        int win = Math.max(hop * 2, (int) (sr * WIN_S));
        double[] db = rmsDb(y, win, hop);
        double floor = percentile(db, 10), peak = percentile(db, 99);
        int vowelOnset = firstAbove(db, floor + 0.5 * (peak - floor), 0);
        int firstSound = firstAbove(db, floor + 10, 0);
        int k = Math.max(1, (int) Math.round(0.005 / HOP_S));
        int lo = Math.max(k, firstSound - k);
        int hi = Math.max(lo + 1, Math.min(db.length, vowelOnset + k + 1));
        int best = lo;
        double bestJump = Double.NEGATIVE_INFINITY;
        for (int i = lo; i < hi; i++) {
            double jump = db[i] - db[i - k];
            if (jump > bestJump) {
                bestJump = jump;
                best = i;
            }
        }
        return best * hop * 1000.0 / sr;
    }

    /** librosa.feature.rms(center=True)：每個框以 i*hop 為中心，前後補零。 */
    static double[] rmsDb(double[] y, int win, int hop) {
        int n = 1 + y.length / hop;
        double[] db = new double[n];
        for (int i = 0; i < n; i++) {
            int start = i * hop - win / 2;
            double s = 0;
            for (int j = 0; j < win; j++) {
                int idx = start + j;
                if (idx >= 0 && idx < y.length) {
                    s += y[idx] * y[idx];
                }
            }
            db[i] = 20 * Math.log10(Math.max(Math.sqrt(s / win), 1e-6));
        }
        return db;
    }

    // ---------- 低頻能量法找聲帶振動起點 ----------

    /**
     * 先用 400 Hz 低通(四階)濾出低頻，算 5 ms 視窗、1 ms 間隔的低頻能量；
     * 振動起點 = 爆破後 3 ms 起，低頻能量第一次超過「母音段低頻最大值 −20 dB」並持續 10 ms 的位置。
     */
    static double lowFreqVoicingMs(double[] y, int sr, double burstMs) {
        double[] lp = lowpass(lowpass(y, sr, 400), sr, 400);
        int hop = sr / 1000, win = 5 * sr / 1000;
        double[] db = rmsDb(lp, win, hop);
        int from = (int) Math.round(burstMs) + 3;
        double max = Double.NEGATIVE_INFINITY;
        for (int i = from; i < Math.min(db.length, from + 400); i++) {
            max = Math.max(max, db[i]);
        }
        double threshold = max - 20;
        for (int i = from; i < db.length - 10; i++) {
            boolean sustained = true;
            for (int j = 0; j < 10; j++) {
                if (db[i + j] < threshold) {
                    sustained = false;
                    break;
                }
            }
            if (sustained) {
                return i;
            }
        }
        return Double.NaN;
    }

    /** RBJ 二階高通(Q = 0.707)。 */
    static double[] highpass(double[] x, int sr, double fc) {
        double w0 = 2 * Math.PI * fc / sr, alpha = Math.sin(w0) / (2 * 0.7071), cos = Math.cos(w0);
        double b0 = (1 + cos) / 2, b1 = -(1 + cos), b2 = (1 + cos) / 2, a0 = 1 + alpha, a1 = -2 * cos, a2 = 1 - alpha;
        double[] y = new double[x.length];
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < x.length; i++) {
            double v = (b0 * x[i] + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0;
            x2 = x1;
            x1 = x[i];
            y2 = y1;
            y1 = v;
            y[i] = v;
        }
        return y;
    }

    /** RBJ 二階低通(Q = 0.707)。 */
    static double[] lowpass(double[] x, int sr, double fc) {
        double w0 = 2 * Math.PI * fc / sr, alpha = Math.sin(w0) / (2 * 0.7071), cos = Math.cos(w0);
        double b0 = (1 - cos) / 2, b1 = 1 - cos, b2 = (1 - cos) / 2, a0 = 1 + alpha, a1 = -2 * cos, a2 = 1 - alpha;
        double[] y = new double[x.length];
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < x.length; i++) {
            double v = (b0 * x[i] + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0;
            x2 = x1;
            x1 = x[i];
            y2 = y1;
            y1 = v;
            y[i] = v;
        }
        return y;
    }

    // ---------- 週期性法找聲帶振動起點(準備移植到伺服器的新方法) ----------

    /**
     * 爆破後每 1 ms 取一個 25 ms 的窗(窗從該時間點開始)，算正規化自相關：
     * 在 60~500 Hz 對應的週期範圍內，最大相關係數 > 0.6 就代表「波形在規律重複」。
     * 振動起點 = 爆破後 2 ms 起，第一個連續 5 格(5 ms)都規律的位置。
     * 不用 HMM 平滑、窗短，延遲只有幾毫秒；基頻下限 60 Hz 涵蓋低沉的半三聲與氣泡音。
     */
    static double periodicVoicingMs(double[] raw, int sr, double burstMs) {
        // 10/19 參數掃描：門檻 0.70、連續 5 ms 對 5 筆 Praat 標記的最大誤差 12 ms(標記只有 5 筆，待更多資料驗證)
        return periodicVoicingMs(raw, sr, burstMs, 0.70, 5);
    }

    static double periodicVoicingMs(double[] raw, int sr, double burstMs, double minNacf, int needRun) {
        // 先濾掉 80 Hz 以下：送氣吹到麥克風的「噗」是很平滑的低頻大起伏，平滑波形的自相關很高，會被誤認為規律振動
        double[] y = highpass(highpass(raw, sr, 80), sr, 80);
        int win = (int) (sr * 0.025), hop = sr / 1000;
        int minLag = sr / 500, maxLag = sr / 60;
        int start = (int) ((burstMs + 2) * sr / 1000);
        int end = Math.min(y.length - win, start + (int) (0.4 * sr));
        int run = 0;
        for (int t = start; t < end; t += hop) {
            if (maxNacf(y, t, win, minLag, Math.min(maxLag, win - hop)) > minNacf) {
                run++;
                if (run == needRun) {
                    return (t - (needRun - 1) * hop) * 1000.0 / sr;
                }
            } else {
                run = 0;
            }
        }
        return Double.NaN;
    }

    /** 正規化自相關：x[t..t+win-lag] 與 x[t+lag..t+win] 的相關係數，在各個 lag 中取最大值。 */
    static double maxNacf(double[] y, int t, int win, int minLag, int maxLag) {
        double best = 0;
        for (int lag = minLag; lag <= maxLag; lag += 2) {
            double sab = 0, saa = 0, sbb = 0;
            for (int i = t; i < t + win - lag; i++) {
                double a = y[i], b = y[i + lag];
                sab += a * b;
                saa += a * a;
                sbb += b * b;
            }
            if (saa > 0 && sbb > 0) {
                best = Math.max(best, sab / Math.sqrt(saa * sbb));
            }
        }
        return best;
    }

    /**
     * 準備移植到伺服器的完整流程：去掉開頭的數位靜音(全 0) → 伺服器原本的爆破點算法 → 週期性法找振動點。
     * 回傳 {爆破 ms, 振動 ms, VOT ms}，時間以原始檔案開頭為 0。
     */
    static double[] newPipeline(double[] x, int sr) {
        int lead = 0;
        while (lead < x.length && x[lead] == 0) {
            lead++;
        }
        double offsetMs = lead * 1000.0 / sr;
        double[] y = Arrays.copyOfRange(x, lead, x.length);
        double burst = serverStyleBurstMs(y, sr);
        double voicing = periodicVoicingMs(y, sr, burst);
        return new double[]{burst + offsetMs, voicing + offsetMs, voicing - burst};
    }

    @Test
    public void newPipelineOnNaturalSet() throws Exception {
        File dir = new File("../changelog/week_1020/vot_recordings_natural");
        File log = new File("../changelog/week_1020/vot_raw_log_natural.txt");
        if (!dir.isDirectory() || !log.isFile()) {
            return;
        }
        Map<String, double[]> server = parseServerLog(log);
        java.util.Set<String> tooEarly = new java.util.HashSet<>();
        for (String line : Files.readAllLines(log.toPath(), StandardCharsets.UTF_8)) {
            Matcher em = Pattern.compile("檔案=(\\S+?\\.wav)｜太早開始念").matcher(line);
            if (em.find()) {
                tooEarly.add(em.group(1));
            }
        }
        File[] files = dir.listFiles((d, n) -> n.endsWith(".wav"));
        Arrays.sort(files);
        StringBuilder report = new StringBuilder("\n新流程（自然念法）\n檔案 | 新流程 爆破/振動/VOT | 伺服器 VOT | 人工 VOT | 40ms 判定\n");
        int[] right = new int[2], total = new int[2], serverRight = new int[2];
        for (File f : files) {
            String name = f.getName();
            if (tooEarly.contains(name)) {
                continue;
            }
            boolean aspirated = name.contains("跑");
            double[] r = newPipeline(readWav(f), sampleRate(f));
            double[] s = server.get(name);
            double[] h = PRAAT.get(name);
            boolean ok = !Double.isNaN(r[2]) && (r[2] >= 40) == aspirated;
            boolean sok = s != null && !Double.isNaN(s[2]) && (s[2] >= 40) == aspirated;
            int k = aspirated ? 1 : 0;
            total[k]++;
            if (ok) {
                right[k]++;
            }
            if (sok) {
                serverRight[k]++;
            }
            report.append(String.format(Locale.US, "%s | %4.0f / %4.0f / %4.0f | %4.0f | %s | %s\n", name,
                    r[0], r[1], r[2], s != null ? s[2] : Double.NaN,
                    h != null ? String.format(Locale.US, "%3.0f", h[1] - h[0]) : "  -", ok ? "對" : "錯"));
        }
        report.append(String.format(Locale.US, "\n新流程判對：ㄅ %d/%d、ㄆ %d/%d｜伺服器判對：ㄅ %d/%d、ㄆ %d/%d\n",
                right[0], total[0], right[1], total[1], serverRight[0], total[0], serverRight[1], total[1]));
        System.out.println(report);
    }

    /**
     * 去掉開頭數位靜音後，第一次「比背景大 10 dB」的時間(ms)：很小代表錄音一開始就已經有說話聲，
     * 開頭(爆破)可能沒錄到 → 伺服器回報 ONSET_CLIPPED，不給送氣判斷。
     */
    static double firstSoundAfterTrimMs(double[] x, int sr) {
        int lead = 0;
        while (lead < x.length && x[lead] == 0) {
            lead++;
        }
        double[] y = Arrays.copyOfRange(x, lead, x.length);
        int hop = Math.max(1, (int) (sr * HOP_S));
        int win = Math.max(hop * 2, (int) (sr * WIN_S));
        double[] db = rmsDb(y, win, hop);
        double floor = percentile(db, 10);
        return firstAbove(db, floor + 10, 0) * hop * 1000.0 / sr;
    }

    /** 去掉開頭數位靜音後，20~50 ms 之間的最大音量比整段峰值(99 百分位)低多少 dB；越接近 0 代表一開始就在說話。 */
    static double startLevelBelowPeakDb(double[] x, int sr) {
        int lead = 0;
        while (lead < x.length && x[lead] == 0) {
            lead++;
        }
        double[] y = Arrays.copyOfRange(x, lead, x.length);
        int hop = Math.max(1, (int) (sr * HOP_S));
        int win = Math.max(hop * 2, (int) (sr * WIN_S));
        double[] db = rmsDb(y, win, hop);
        double peak = percentile(db, 99);
        double max = Double.NEGATIVE_INFINITY;
        for (int i = (int) (0.020 / HOP_S); i <= (int) (0.050 / HOP_S) && i < db.length; i++) {
            max = Math.max(max, db[i]);
        }
        return peak - max;
    }

    @Test
    public void onsetClippedCheck() throws Exception {
        StringBuilder report = new StringBuilder("\n去掉開頭空白後，多久出現聲音（ms）\n");
        for (String dirName : new String[]{"vot_recordings_natural", "vot_recordings"}) {
            File dir = new File("../changelog/week_1020/" + dirName);
            if (!dir.isDirectory()) {
                continue;
            }
            File[] files = dir.listFiles((d, n) -> n.endsWith(".wav"));
            Arrays.sort(files);
            for (File f : files) {
                double[] x = readWav(f);
                int sr = sampleRate(f);
                report.append(String.format(Locale.US, "%s %s 出現聲音 %.0f ms｜開頭比峰值低 %.1f dB｜爆破 %.0f\n",
                        dirName.endsWith("natural") ? "自然" : "第二批", f.getName(),
                        firstSoundAfterTrimMs(x, sr), startLevelBelowPeakDb(x, sr), newPipeline(x, sr)[0]));
            }
        }
        System.out.println(report);
    }

    /** Praat 人工標記(自然念法)：檔名 → {爆破 ms, 振動 ms}。 */
    static final Map<String, double[]> PRAAT = new HashMap<>();

    static {
        PRAAT.put("20261019_201426_堡_3.wav", new double[]{828, 834});
        PRAAT.put("20261019_201439_堡_7.wav", new double[]{746, 754});
        PRAAT.put("20261019_201449_堡_10.wav", new double[]{594, 601});
        PRAAT.put("20261019_201459_跑_1.wav", new double[]{900, 986});
        PRAAT.put("20261019_201524_跑_10.wav", new double[]{407, 504});
    }

    @Test
    public void periodicMethodAgainstPraat() throws Exception {
        File dir = new File("../changelog/week_1020/vot_recordings_natural");
        if (!dir.isDirectory()) {
            return;
        }
        StringBuilder report = new StringBuilder("\n週期性法 vs Praat 人工標記（用人工標的爆破點，只比較振動點）\n"
                + "檔案 | 人工 振動/VOT | 週期性法 振動/VOT | 誤差\n");
        for (Map.Entry<String, double[]> e : PRAAT.entrySet()) {
            File f = new File(dir, e.getKey());
            double[] x = readWav(f);
            int sr = sampleRate(f);
            double burst = e.getValue()[0], human = e.getValue()[1];
            double v = periodicVoicingMs(x, sr, burst);
            report.append(String.format(Locale.US, "%s | %4.0f / %3.0f | %4.0f / %3.0f | %+4.0f\n",
                    e.getKey(), human, human - burst, v, v - burst, v - human));
        }
        // 參數掃描：規律門檻 × 連續幾 ms；只有 5 筆標準答案，選參數時要避免過度貼合這 5 筆
        report.append("\n參數掃描（各檔振動點誤差 ms，順序同上）\n");
        for (double th : new double[]{0.6, 0.7, 0.75}) {
            for (int run : new int[]{5, 8, 10}) {
                StringBuilder row = new StringBuilder(String.format(Locale.US, "門檻 %.2f 連續 %2d ms：", th, run));
                double worst = 0;
                for (Map.Entry<String, double[]> e : PRAAT.entrySet()) {
                    File f = new File(dir, e.getKey());
                    double v = periodicVoicingMs(readWav(f), sampleRate(f), e.getValue()[0], th, run);
                    row.append(String.format(Locale.US, "%+5.0f", v - e.getValue()[1]));
                    worst = Math.max(worst, Math.abs(v - e.getValue()[1]));
                }
                report.append(row).append(String.format(Locale.US, "  ｜最大誤差 %.0f\n", worst));
            }
        }
        System.out.println(report);
    }

    // ---------- 共用 ----------

    static int firstAbove(double[] v, double threshold, int from) {
        for (int i = from; i < v.length; i++) {
            if (v[i] > threshold) {
                return i;
            }
        }
        return v.length - 1;
    }

    /** numpy.percentile 的線性內插。 */
    static double percentile(double[] v, double p) {
        double[] s = v.clone();
        Arrays.sort(s);
        double pos = p / 100 * (s.length - 1);
        int i = (int) Math.floor(pos);
        return i + 1 < s.length ? s[i] + (pos - i) * (s[i + 1] - s[i]) : s[i];
    }

    static double median(List<Double> v) {
        double[] s = v.stream().filter(d -> !Double.isNaN(d)).mapToDouble(Double::doubleValue).toArray();
        Arrays.sort(s);
        return s.length == 0 ? Double.NaN : s.length % 2 == 1 ? s[s.length / 2] : (s[s.length / 2 - 1] + s[s.length / 2]) / 2;
    }

    static int sampleRate(File f) throws Exception {
        byte[] h = Arrays.copyOf(Files.readAllBytes(f.toPath()), 44);
        return ByteBuffer.wrap(h, 24, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    static double[] readWav(File f) throws Exception {
        byte[] b = Files.readAllBytes(f.toPath());
        ByteBuffer bb = ByteBuffer.wrap(b, 44, b.length - 44).order(ByteOrder.LITTLE_ENDIAN);
        double[] x = new double[(b.length - 44) / 2];
        for (int i = 0; i < x.length; i++) {
            x[i] = bb.getShort() / 32768.0;
        }
        return x;
    }

    /** log 的「檔案=xxx.wav」對應伺服器回傳的 burst_ms、voicing_ms、vot_ms。 */
    static Map<String, double[]> parseServerLog(File log) throws Exception {
        Map<String, double[]> m = new HashMap<>();
        Pattern file = Pattern.compile("檔案=(\\S+?\\.wav)");
        for (String line : Files.readAllLines(log.toPath(), StandardCharsets.UTF_8)) {
            Matcher fm = file.matcher(line);
            if (!fm.find()) {
                continue;
            }
            m.put(fm.group(1), new double[]{field(line, "burst_ms"), field(line, "voicing_ms"), field(line, "vot_ms")});
        }
        return m;
    }

    static double field(String line, String name) {
        Matcher mm = Pattern.compile("\"" + name + "\":([0-9.]+)").matcher(line);
        return mm.find() ? Double.parseDouble(mm.group(1)) : Double.NaN;
    }
}
