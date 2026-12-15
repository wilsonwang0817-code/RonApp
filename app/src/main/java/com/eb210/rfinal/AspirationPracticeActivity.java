package com.eb210.rfinal;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 送氣練習(獨立功能)：ㄅ／ㄆ、ㄉ／ㄊ、ㄍ／ㄎ 的最小對比字輪流念，用送氣長度尺顯示這次量到的 VOT。
 *
 * 原本送氣回饋是調音器結果裡的一行字、錯字本排序選單裡的「爆破音練習」，不容易發現也讓畫面變亂，
 * 所以獨立出來。後端沿用 /tuner_score(它對 ㄅㄆㄉㄊㄍㄎ 開頭的字會回傳 plosive 欄位)，伺服器不用改。
 * 送氣錯的字記在「需加強」清單(aspiration_issues 表，每位使用者各自一份)，連續 3 次正確就移除。
 */
public class AspirationPracticeActivity extends BaseActivity {

    private static final String TAG = "AspirationPractice";
    private static final int CLEAR_STREAK = 3;
    private static final int HISTORY_SIZE = 10;

    private final TunerRecorder tunerRecorder = new TunerRecorder();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private LinearLayout groupRow, pairRow;
    private TextView tvTarget, tvHint, tvStatus, tvVerdict, tvExperimental, tvHistory, tvNeed;
    private ImageButton btnRecord;
    private VotBarView votBar;

    private int groupIndex = 0;
    private int pairIndex = 0;
    /** false＝念不送氣的字(爸)，true＝念送氣的字(怕)。 */
    private boolean onAspirated = false;
    private boolean recording = false;
    private boolean scoring = false;
    private boolean lastTooEarly;
    /** 這次錄音是否已經出現「請說！」；之前按停止就當作取消。 */
    private boolean prompted;
    /** 「🔊 念結果」「▶ 聽我念的」。 */
    private PracticeAudio practiceAudio;
    private View resultRow;
    /** 按下麥克風到出現「請說！」的時間：麥克風暖機之外，多留一點時間讓人看到提示再念。 */
    private static final long PROMPT_DELAY_MS = 800;
    /** 每一組對比字最近的結果(✓/✗)，只保留這次開啟期間。 */
    private final Map<String, List<Boolean>> history = new HashMap<>();
    /** 每個字連續送氣正確的次數，到 CLEAR_STREAK 就從「需加強」移除。 */
    private final Map<String, Integer> okStreak = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_aspiration_practice);
        FeatureGuide.attach(this, "aspiration");
        groupRow = findViewById(R.id.groupRow);
        pairRow = findViewById(R.id.pairRow);
        tvTarget = findViewById(R.id.tvAspTarget);
        tvHint = findViewById(R.id.tvAspHint);
        tvStatus = findViewById(R.id.tvAspStatus);
        tvVerdict = findViewById(R.id.tvAspVerdict);
        practiceAudio = new PracticeAudio(this);
        resultRow = practiceAudio.addResultRow(tvVerdict, () -> tvVerdict.getText(),
                () -> new File(getFilesDir(), "aspiration_temp.wav"));
        tvExperimental = findViewById(R.id.tvAspExperimental);
        tvHistory = findViewById(R.id.tvAspHistory);
        tvNeed = findViewById(R.id.tvAspNeed);
        btnRecord = findViewById(R.id.btnAspRecord);
        votBar = findViewById(R.id.votBar);

        btnRecord.setOnClickListener(v -> {
            if (scoring) {
                return;
            }
            if (recording) {
                stopRecording();
            } else {
                startRecording();
            }
        });
        // 點目標字可以換成同一組的另一個字
        tvTarget.setOnClickListener(v -> {
            if (!recording && !scoring) {
                onAspirated = !onAspirated;
                showTarget();
            }
        });
        Button back = findViewById(R.id.btnBackFromAspiration);
        back.setOnClickListener(v -> finish());

        buildGroupButtons();
        selectGroup(0);
        refreshNeedList();
    }

    // ---------------- 選字 ----------------

    private Button chip(String text) {
        // 用 MaterialButton 並指定淡黃底、深咖啡字，跟 App 其他按鈕一致(一般 Button 會變成灰色)
        com.google.android.material.button.MaterialButton b = new com.google.android.material.button.MaterialButton(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this, R.color.buttonyellow)));
        b.setTextColor(ContextCompat.getColor(this, R.color.ink_brown));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        b.setPadding(pad, b.getPaddingTop(), pad, b.getPaddingBottom());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        int m = (int) (4 * getResources().getDisplayMetrics().density);
        lp.setMargins(m, 0, m, 0);
        b.setLayoutParams(lp);
        return b;
    }

    /** 選中的按鈕不透明，其他半透明。 */
    private static void highlight(LinearLayout row, int selected) {
        for (int i = 0; i < row.getChildCount(); i++) {
            row.getChildAt(i).setAlpha(i == selected ? 1f : 0.45f);
        }
    }

    private void buildGroupButtons() {
        groupRow.removeAllViews();
        for (int i = 0; i < AspirationPairs.GROUPS.length; i++) {
            AspirationPairs.Group g = AspirationPairs.GROUPS[i];
            Button b = chip(g.label.replace("／", ""));
            // 三組等寬排成一列(字型會在中文字旁加注音，按鈕很容易變寬)；「實驗中」顯示在卡片裡，不放在按鈕上
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.getLayoutParams();
            lp.width = 0;
            lp.weight = 1;
            b.setLayoutParams(lp);
            final int index = i;
            b.setOnClickListener(v -> {
                if (!recording && !scoring) {
                    selectGroup(index);
                }
            });
            groupRow.addView(b);
        }
    }

    private void selectGroup(int index) {
        groupIndex = index;
        highlight(groupRow, index);
        AspirationPairs.Group g = AspirationPairs.GROUPS[index];
        tvExperimental.setVisibility(g.experimental ? View.VISIBLE : View.GONE);
        pairRow.removeAllViews();
        for (int i = 0; i < g.pairs.length; i++) {
            Button b = chip(g.pairs[i].label());
            final int p = i;
            b.setOnClickListener(v -> {
                if (!recording && !scoring) {
                    selectPair(p);
                }
            });
            pairRow.addView(b);
        }
        selectPair(0);
    }

    private void selectPair(int index) {
        pairIndex = index;
        onAspirated = false; // 每組從不送氣的字開始：爸 → 怕
        highlight(pairRow, index);
        showTarget();
    }

    private AspirationPairs.Pair currentPair() {
        return AspirationPairs.GROUPS[groupIndex].pairs[pairIndex];
    }

    private AspirationPairs.Word currentWord() {
        AspirationPairs.Pair p = currentPair();
        return onAspirated ? p.aspirated : p.unaspirated;
    }

    private void showTarget() {
        AspirationPairs.Word w = currentWord();
        tvTarget.setText(w.character);
        tvHint.setText(hintFor(w));
        votBar.setThreshold(AspirationPairs.thresholdMs(w.initial()));
        tvVerdict.setText("");
        resultRow.setVisibility(View.GONE);
        votBar.clear();
        tvStatus.setText("按下麥克風開始錄音");
        refreshHistory();
    }

    // ---------------- 錄音與評分 ----------------

    private void startRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "沒有錄音權限，請到系統設定開啟麥克風權限", Toast.LENGTH_LONG).show();
            return;
        }
        if (!tunerRecorder.start(new File(getFilesDir(), "aspiration_temp.wav"), PROMPT_DELAY_MS)) {
            Toast.makeText(this, "錄音啟動失敗，請重試", Toast.LENGTH_SHORT).show();
            return;
        }
        recording = true;
        prompted = false;
        btnRecord.setImageDrawable(getResources().getDrawable(R.drawable.pause));
        tvVerdict.setText("");
        resultRow.setVisibility(View.GONE);
        votBar.clear();
        showCue("預備…", "#9E8F8A");
        uiHandler.postDelayed(() -> {
            if (!recording) {
                return;
            }
            if (tunerRecorder.spokeTooEarly()) {
                // 「請說」還沒出現就念了：開頭的爆破一定錄不完整，不送分析，直接請他重來
                tunerRecorder.stop();
                recording = false;
                btnRecord.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
                clearCue();
                tvVerdict.setTextColor(Color.parseColor("#E65100"));
                tvVerdict.setText("太早念了！");
                tvStatus.setText("再按麥克風，等出現「請說！」再念");
                Log.d(TAG, "請說前就開始念，這次不分析");
                return;
            }
            prompted = true;
            showCue("請說！", "#2E7D32");
            tvVerdict.setTextColor(Color.parseColor("#6B5A55"));
            tvVerdict.setText("念「" + currentWord().character + "」，念完再按一次");
        }, PROMPT_DELAY_MS);
    }

    /** 錄音前的大字提示(預備… → 請說！)，借用狀態列，放大字體。 */
    private void showCue(String text, String color) {
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        tvStatus.setTypeface(null, Typeface.BOLD);
        tvStatus.setTextColor(Color.parseColor(color));
        tvStatus.setText(text);
    }

    private void clearCue() {
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tvStatus.setTypeface(null, Typeface.NORMAL);
        tvStatus.setTextColor(Color.parseColor("#3E4A45"));
    }

    private void stopRecording() {
        uiHandler.removeCallbacksAndMessages(null);
        File recorded = tunerRecorder.stop();
        recording = false;
        btnRecord.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
        clearCue();
        tvVerdict.setText("");
        resultRow.setVisibility(View.GONE);
        if (!prompted) {
            tvStatus.setText("已取消，按麥克風重新開始");
            return;
        }
        if (recorded == null) {
            tvStatus.setText("沒有錄到聲音，請再試一次");
            return;
        }
        lastTooEarly = tunerRecorder.spokeTooEarly();
        final AspirationPairs.Word word = currentWord();
        final String saved = keepRecordingCopy(recorded, word);
        scoring = true;
        btnRecord.setEnabled(false);
        btnRecord.setAlpha(0.35f);
        tvStatus.setText("分析中，請稍候...");
        new Thread(() -> {
            String result = TunerScoreClient.score(recorded, word.bopomofo);
            uiHandler.post(() -> onResult(word, result, saved));
        }).start();
    }

    private void onResult(AspirationPairs.Word word, String result, String saved) {
        scoring = false;
        if (isFinishing() || isDestroyed()) {
            return;
        }
        btnRecord.setEnabled(true);
        btnRecord.setAlpha(1f);
        // 整筆結果寫進 log(含檔名)，之後可以用 Praat 標記錄音、驗證 ㄉㄊ、ㄍㄎ 的判斷
        Log.d(TAG, "送氣結果｜字=" + word.character + " 注音=" + word.bopomofo + "｜檔案=" + saved
                + (lastTooEarly ? "｜太早開始念" : "") + "｜" + result);
        JSONObject plosive = null;
        if (result != null) {
            try {
                plosive = new JSONObject(result).optJSONObject("plosive");
            } catch (Exception e) {
                Log.e(TAG, "解析回應失敗", e);
            }
        }
        if (result == null) {
            tvStatus.setText("分析失敗，請檢查網路後重試");
            return;
        }
        String feedback = plosive != null && plosive.optBoolean("applicable", false)
                ? plosive.optString("feedback", "") : "";
        boolean hasVot = plosive != null && plosive.has("vot_ms");
        double vot = hasVot ? plosive.optDouble("vot_ms") : Double.NaN;
        if (hasVot && ("OK".equals(feedback) || "NEED_MORE_AIR".equals(feedback) || "TOO_MUCH_AIR".equals(feedback))) {
            // 後端統一用 40 ms；依聲母的分界重新判斷(ㄍㄎ 用 50 ms)，跟送氣長度尺一致
            String local = AspirationPairs.judge(word, vot);
            if (!local.equals(feedback)) {
                Log.d(TAG, "依聲母分界改判：" + word.initial() + " VOT " + vot + " ms，" + feedback + " → " + local);
            }
            feedback = local;
        }
        boolean ok = "OK".equals(feedback);

        tvStatus.setText(lastTooEarly ? "⚠ 太早開始念，開頭可能沒錄到" : "按麥克風可以再念一次");
        if (hasVot && ("OK".equals(feedback) || "NEED_MORE_AIR".equals(feedback) || "TOO_MUCH_AIR".equals(feedback))) {
            votBar.setVot(vot, ok);
        } else {
            votBar.clear();
        }
        tvVerdict.setTextColor(Color.parseColor(ok ? "#2E7D32" : "#E65100"));
        tvVerdict.setText(verdictText(word, feedback));
        resultRow.setVisibility(View.VISIBLE);
        PracticeStreak.markToday(this);

        boolean counted = record(word, plosive, feedback);
        if (counted) {
            addHistory(ok);
            if (ok) {
                // 念對了就換同一組的另一個字(爸 → 怕 → 爸)，感受送氣與不送氣的差別
                uiHandler.postDelayed(() -> {
                    if (!recording && !scoring && !isFinishing()) {
                        onAspirated = !onAspirated;
                        AspirationPairs.Word next = currentWord();
                        tvTarget.setText(next.character);
                        tvHint.setText(hintFor(next));
                    }
                }, 1500);
            }
        }
    }

    /** 目標字下方的一行提示：「ㄆ 要吹氣」。(點目標字或上方字組可以換字) */
    private String hintFor(AspirationPairs.Word w) {
        return w.initial() + (w.aspirated ? " 要吹氣" : " 不用吹氣");
    }

    private static String verdictText(AspirationPairs.Word word, String feedback) {
        switch (feedback) {
            case "OK":
                return word.aspirated ? "✓ 有吹氣，正確！" : "✓ 沒有吹氣，正確！";
            case "NEED_MORE_AIR":
                return word.initial() + " 要再多吹一點氣";
            case "TOO_MUCH_AIR":
                return word.initial() + " 不用吹氣，嘴巴輕輕打開就好";
            case "NO_BURST":
                return "沒聽到爆破聲：嘴巴先閉緊，再打開";
            case "ONSET_CLIPPED":
                return "開頭沒錄到：等出現「請說！」再念";
            default:
                return "沒有聽清楚，請靠近手機再念一次";
        }
    }

    /**
     * 送氣錯(太強/不足)記進需加強清單；連續 CLEAR_STREAK 次正確就移除。只採用後端 v2 的結果
     * (舊版抓聲帶振動太晚)，太早開始念那次也不算。回傳這次是否算進紀錄。
     */
    private boolean record(AspirationPairs.Word word, JSONObject plosive, String feedback) {
        if (plosive == null || !"nacf_v2".equals(plosive.optString("voicing_method"))
                || lastTooEarly || !plosive.has("vot_ms")) {
            return false;
        }
        boolean wrong = "TOO_MUCH_AIR".equals(feedback) || "NEED_MORE_AIR".equals(feedback);
        if (!wrong && !"OK".equals(feedback)) {
            return false;
        }
        PronunciationMistakeDbHelper db = new PronunciationMistakeDbHelper(this);
        try {
            if (wrong) {
                db.recordAspiration(word.character, word.initial(), word.bopomofo, feedback);
                okStreak.put(word.character, 0);
            } else {
                Integer s = okStreak.get(word.character);
                int streak = (s == null ? 0 : s) + 1;
                okStreak.put(word.character, streak);
                if (streak >= CLEAR_STREAK && db.hasAspiration(word.character)) {
                    db.clearAspiration(word.character);
                    Toast.makeText(this, "「" + word.character + "」送氣已經穩定，從需加強清單移除",
                            Toast.LENGTH_LONG).show();
                }
            }
        } finally {
            db.close();
        }
        refreshNeedList();
        return true;
    }

    // ---------------- 紀錄顯示 ----------------

    private void addHistory(boolean ok) {
        String key = currentPair().label();
        List<Boolean> list = history.get(key);
        if (list == null) {
            list = new ArrayList<>();
            history.put(key, list);
        }
        list.add(ok);
        while (list.size() > HISTORY_SIZE) {
            list.remove(0);
        }
        refreshHistory();
    }

    private void refreshHistory() {
        List<Boolean> list = history.get(currentPair().label());
        if (list == null || list.isEmpty()) {
            tvHistory.setText("最近（" + currentPair().label() + "）：還沒有紀錄");
            return;
        }
        StringBuilder sb = new StringBuilder("最近（" + currentPair().label() + "）：");
        for (boolean ok : list) {
            sb.append(ok ? "✓ " : "✗ ");
        }
        tvHistory.setText(sb.toString().trim());
    }

    private void refreshNeedList() {
        PronunciationMistakeDbHelper db = new PronunciationMistakeDbHelper(this);
        try {
            List<PronunciationMistakeDbHelper.CharacterMistakeGroup> groups = db.getAspirationGroups();
            if (groups.isEmpty()) {
                tvNeed.setText("需加強：目前沒有");
                return;
            }
            StringBuilder sb = new StringBuilder("需加強：");
            for (int i = 0; i < groups.size() && i < 6; i++) {
                if (i > 0) {
                    sb.append("、");
                }
                sb.append(groups.get(i).character).append("（").append(groups.get(i).totalCount).append(" 次）");
            }
            tvNeed.setText(sb.toString());
        } finally {
            db.close();
        }
    }

    /** 另存一份錄音(檔名含字)，之後可以 adb pull 下來用 Praat 驗證 ㄉㄊ、ㄍㄎ。失敗不影響練習。 */
    private String keepRecordingCopy(File recorded, AspirationPairs.Word word) {
        try {
            File dir = getExternalFilesDir(UserProfiles.recordingDir(this));
            if (dir == null) {
                return null;
            }
            String stamp = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(new java.util.Date());
            String name = "asp_" + stamp + "_" + word.character + ".wav";
            try (FileInputStream in = new FileInputStream(recorded);
                 FileOutputStream out = new FileOutputStream(new File(dir, name))) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            }
            return name;
        } catch (Exception e) {
            Log.e(TAG, "另存錄音失敗", e);
            return null;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (recording) {
            uiHandler.removeCallbacksAndMessages(null);
            tunerRecorder.release();
            recording = false;
            btnRecord.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
            tvStatus.setText("錄音已中斷，請重新錄音");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacksAndMessages(null);
        tunerRecorder.release();
        practiceAudio.release();
    }
}
