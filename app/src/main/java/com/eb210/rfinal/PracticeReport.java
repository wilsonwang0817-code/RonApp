package com.eb210.rfinal;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 練習報告：把目前使用者的聽力曲線、最常錯的字、語速進度、送氣需加強的字畫成一張直式圖片，
 * 讓家長用 LINE 等傳給治療師。只讀現有資料，不改任何紀錄。
 */
final class PracticeReport {

    private static final int WIDTH = 1080;
    private static final int MARGIN = 48;
    private static final int CARD_PAD = 36;
    private static final int TOP_MISTAKES = 5;

    private static final int BG = Color.parseColor("#F7F5F0");
    private static final int INK = Color.parseColor("#3E2723");
    private static final int MUTED = Color.parseColor("#6B5A55");
    private static final int NOTE = Color.parseColor("#8A4B00");

    private PracticeReport() {
    }

    /** 一張卡片：標題＋內文；有聽力曲線的卡片另外畫圖。 */
    private static final class Section {
        final String title;
        final String body;
        final Map<Integer, Integer> audiogram; // null = 不畫圖

        Section(String title, String body, Map<Integer, Integer> audiogram) {
            this.title = title;
            this.body = body;
            this.audiogram = audiogram;
        }
    }

    /** 可以選的四個部分(選單顯示用)，順序跟 build 的 include 一致。 */
    static final String[] PARTS = {"聽力曲線", "最常念錯的字", "念讀流暢", "送氣需加強的字"};

    /** 每個部分有沒有資料：沒資料的在選單裡預設不勾。 */
    static boolean[] available(Context context) {
        boolean[] has = new boolean[PARTS.length];
        has[0] = LastHearingTest.load(context) != null;
        PronunciationMistakeDbHelper db = new PronunciationMistakeDbHelper(context);
        try {
            has[1] = !db.getMistakeGroups(PronunciationMistakeDbHelper.SortMode.BY_COUNT).isEmpty();
            has[3] = !db.getAspirationGroups().isEmpty();
        } finally {
            db.close();
        }
        SpeechRateGoal goal = SpeechRateGoal.deserialize(
                UserProfiles.prefs(context, "speechRate").getString("personalGoal", null));
        has[2] = goal != null && (goal.hasBaseline() || goal.baselineCount() > 0);
        return has;
    }

    /** include[i] 為 true 的部分才放進報告，編號依實際放進去的順序。 */
    static Bitmap build(Context context, boolean[] include) {
        String[] numbers = {"①", "②", "③", "④"};
        List<Section> sections = new ArrayList<>();
        for (int i = 0; i < PARTS.length; i++) {
            if (!include[i]) {
                continue;
            }
            String n = numbers[sections.size()] + " ";
            switch (i) {
                case 0:
                    Section h = hearingSection(context);
                    sections.add(new Section(n + h.title, h.body, h.audiogram));
                    break;
                case 1:
                    sections.add(new Section(n + "最常念錯的字", mistakesText(context), null));
                    break;
                case 2:
                    sections.add(new Section(n + "念讀流暢", speechText(context), null));
                    break;
                default:
                    sections.add(new Section(n + "送氣（ㄅ／ㄆ 等）需加強", aspirationText(context), null));
                    break;
            }
        }

        TextPaint title = paint(60, INK, true);
        TextPaint sub = paint(34, MUTED, false);
        TextPaint cardTitle = paint(44, INK, true);
        TextPaint body = paint(36, INK, false);
        int inner = WIDTH - 2 * MARGIN - 2 * CARD_PAD;
        int chartHeight = 460;

        // 先算總高度
        int height = MARGIN + 80 + 50 + 30;
        List<StaticLayout> bodies = new ArrayList<>();
        for (Section s : sections) {
            StaticLayout l = layout(s.body, body, inner);
            bodies.add(l);
            height += CARD_PAD + 60 + (s.audiogram != null ? chartHeight + 20 : 0) + l.getHeight() + CARD_PAD + 30;
        }
        height += 60 + MARGIN;

        Bitmap bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(BG);
        int y = MARGIN + 60;
        canvas.drawText("練習報告", MARGIN, y, title);
        y += 56;
        String date = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
        canvas.drawText(UserProfiles.current(context).name + "　·　" + date, MARGIN, y, sub);
        y += 50;

        Paint card = new Paint(Paint.ANTI_ALIAS_FLAG);
        card.setColor(Color.WHITE);
        for (int i = 0; i < sections.size(); i++) {
            Section s = sections.get(i);
            StaticLayout l = bodies.get(i);
            int cardHeight = CARD_PAD + 60 + (s.audiogram != null ? chartHeight + 20 : 0) + l.getHeight() + CARD_PAD;
            canvas.drawRoundRect(new RectF(MARGIN, y, WIDTH - MARGIN, y + cardHeight), 28, 28, card);
            int x = MARGIN + CARD_PAD;
            int cy = y + CARD_PAD + 44;
            canvas.drawText(s.title, x, cy, cardTitle);
            cy += 16;
            if (s.audiogram != null) {
                drawAudiogram(context, canvas, s.audiogram, x, cy, inner, chartHeight);
                cy += chartHeight + 20;
            }
            canvas.save();
            canvas.translate(x, cy);
            l.draw(canvas);
            canvas.restore();
            y += cardHeight + 30;
        }
        canvas.drawText("由 Ron App 產生", MARGIN, y + 30, sub);
        return bitmap;
    }

    // ---------- 各區內容 ----------

    private static Section hearingSection(Context context) {
        LastHearingTest last = LastHearingTest.load(context);
        if (last == null) {
            return new Section("聽力曲線", "還沒做過聽力測試。", null);
        }
        HearingBaseline.Data baseline = HearingBaseline.forConditions(context, last.deviceConditions);
        StringBuilder text = new StringBuilder("測試日期：" + (last.date != null ? last.date : "—")
                + "\n使用：" + HearingBaseline.nameFromConditions(last.deviceConditions));
        Map<Integer, Integer> shown = new HashMap<>();
        if (baseline.runs.isEmpty()) {
            shown.putAll(last.thresholds);
            text.append("\n這副耳機（或喇叭）還沒校正，圖上是原始數值，包含耳機本身的差異，僅供參考。");
        } else {
            Map<Integer, Integer> base = HearingBaseline.medians(baseline);
            Map<Integer, Integer> unmasked = new HashMap<>();
            Map<Integer, Integer> masked = new HashMap<>();
            for (Map.Entry<Integer, Integer> e : last.thresholds.entrySet()) {
                Integer b = base.get(e.getKey());
                if (b == null || b >= HearingBaseline.UNMEASURABLE_DB) {
                    continue;
                }
                int v = Math.max(0, e.getValue() - b);
                boolean isMasked = isMasked(last, e.getKey());
                (isMasked ? masked : unmasked).put(e.getKey(), v);
            }
            shown.putAll(unmasked);
            for (Map.Entry<Integer, Integer> e : masked.entrySet()) {
                Integer est = NoiseMaskedEstimate.estimate(e.getValue(), e.getKey(), unmasked);
                if (est != null) {
                    shown.put(e.getKey(), est);
                }
            }
            text.append("\n數值是「比正常聽力差幾 dB」，越往下代表聽力越差。");
            if (!masked.isEmpty()) {
                text.append("\n低頻有環境噪音，部分數值是保守估計。");
            }
        }
        return new Section("聽力曲線", text.toString(), shown);
    }

    /** 這個頻率量測時有沒有被環境噪音蓋過；10/28 以前的結果沒有逐頻記錄，跟結果頁一樣用當時的環境檢測推算。 */
    private static boolean isMasked(LastHearingTest last, int freq) {
        if (last.maskedNoiseDb != null) {
            return last.maskedNoiseDb.containsKey(freq);
        }
        if (last.envBandDb == null || freq > 500) {
            return false;
        }
        for (int b = 0; b < NoiseMeter.BAND_CENTERS.length && b < last.envBandDb.length; b++) {
            if (NoiseMeter.BAND_CENTERS[b] == freq) {
                return last.envBandDb[b] >= NoiseMeter.BAND_QUIET_MAX_DB;
            }
        }
        return false;
    }

    private static String mistakesText(Context context) {
        PronunciationMistakeDbHelper db = new PronunciationMistakeDbHelper(context);
        try {
            List<PronunciationMistakeDbHelper.CharacterMistakeGroup> groups =
                    db.getMistakeGroups(PronunciationMistakeDbHelper.SortMode.BY_COUNT);
            if (groups.isEmpty()) {
                return "目前沒有念錯的紀錄。";
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(TOP_MISTAKES, groups.size()); i++) {
                PronunciationMistakeDbHelper.CharacterMistakeGroup g = groups.get(i);
                StringBuilder where = new StringBuilder();
                for (PronunciationMistakeDbHelper.PhonemeCount p : g.phonemeCounts) {
                    where.append(where.length() > 0 ? "、" : "").append(p.phoneme);
                }
                sb.append(i + 1).append(". ").append(g.character).append("：錯在 ").append(where)
                        .append("（").append(g.totalCount).append(" 次）\n");
            }
            if (groups.size() > TOP_MISTAKES) {
                sb.append("另外還有 ").append(groups.size() - TOP_MISTAKES).append(" 個字。");
            }
            return sb.toString().trim();
        } finally {
            db.close();
        }
    }

    private static String speechText(Context context) {
        SpeechRateGoal goal = SpeechRateGoal.deserialize(
                UserProfiles.prefs(context, "speechRate").getString("personalGoal", null));
        if (goal == null || (!goal.hasBaseline() && goal.baselineCount() == 0)) {
            return "還沒有練習紀錄。";
        }
        if (!goal.hasBaseline()) {
            return "正在量平常的速度（已完成 " + goal.baselineCount() + "/" + SpeechRateGoal.BASELINE_TAKES + " 次）。";
        }
        String text = String.format(Locale.US, "起點：%.2f 倍　→　目前目標：%.2f 倍\n（念的時間是標準發音的幾倍；1 倍＝跟標準一樣快）",
                goal.baseline(), goal.target());
        if (goal.reachedFinal()) {
            text += "\n已經達到最終目標！";
        }
        return text;
    }

    private static String aspirationText(Context context) {
        PronunciationMistakeDbHelper db = new PronunciationMistakeDbHelper(context);
        try {
            List<PronunciationMistakeDbHelper.CharacterMistakeGroup> groups = db.getAspirationGroups();
            if (groups.isEmpty()) {
                return "目前沒有需要加強的字。";
            }
            StringBuilder sb = new StringBuilder();
            for (PronunciationMistakeDbHelper.CharacterMistakeGroup g : groups) {
                sb.append(sb.length() > 0 ? "、" : "").append(g.character);
            }
            return sb.toString();
        } finally {
            db.close();
        }
    }

    // ---------- 繪圖 ----------

    private static void drawAudiogram(Context context, Canvas canvas, Map<Integer, Integer> thresholds,
                                      int x, int y, int w, int h) {
        AudiogramView view = new AudiogramView(context, null);
        view.setCompensationThresholdVisible(false); // 補償門檻跟選用的公式有關，報告裡不畫
        view.setThresholds(thresholds);
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
        canvas.save();
        canvas.translate(x, y);
        view.draw(canvas);
        canvas.restore();
    }

    private static TextPaint paint(float size, int color, boolean bold) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setColor(color);
        if (bold) {
            p.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return p;
    }

    private static StaticLayout layout(String text, TextPaint paint, int width) {
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(8, 1f)
                .build();
    }

    // ---------- 分享 ----------

    /** 存成 PNG 並開啟系統分享(LINE、Email…)。 */
    static void share(Context context, Bitmap bitmap) throws java.io.IOException {
        File dir = new File(context.getCacheDir(), "reports");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new java.io.IOException("無法建立資料夾");
        }
        File file = new File(dir, "練習報告.png");
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("image/png");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_TEXT, UserProfiles.current(context).name + " 的練習報告");
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        context.startActivity(Intent.createChooser(send, "分享練習報告"));
    }
}
