package com.eb210.rfinal;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;


import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/**
 * 發音調音器：練習畫面本身。要練習哪個字/哪個音，由呼叫端(通常是 MistakeListActivity
 * 的錯字本列表)透過 Intent extra 指定；沒有指定時退回固定的預設練習音節，方便單獨測試。
 *
 * 錄音完成後自動把錄音檔送到後端 /tuner_score 拿到信心值分數，先用文字顯示分數與簡單的
 * 文字回饋，之後再換成指針/音準表 UI。
 */
public class PronunciationTunerActivity extends BaseActivity {

    private static final String TAG = "PronunciationTuner";

    /** 呼叫端用來指定練習目標的 Intent extra key：要念的字、以及這個字正確的完整注音。 */
    public static final String EXTRA_CHARACTER = "extra_character";
    public static final String EXTRA_EXPECTED_BOPOMOFO = "extra_expected_bopomofo";

    // 沒有從 Intent 拿到練習目標時(例如直接開啟這個 Activity 測試)的退回預設值：
    // 固定音節「ㄅㄚ」。原本比照教學習慣接「ㄛ」，但實測發現模型對「ㄅㄚ」這組合
    // 辨識穩定很多（信心值 0.86~0.999），所以預設值改接「ㄚ」。
    private static final String DEFAULT_EXPECTED_BOPOMOFO = "ㄅㄚ";
    private static final String DEFAULT_TARGET_DISPLAY = "ㄅㄚ";

    // 後端 /tuner_score 認得 BOPOMOFO_TABLE 裡的所有符號(聲母、韻母、聲調都算)，
    // 這裡的清單要跟後端那張表保持一致。一聲沒有符號，本來就不在表裡；只要整串注音裡
    // 有任何一個符號可以評分，就視為支援(其餘符號後端會自動略過，不影響整字平均分數)。
    private static final String SCORABLE_PHONEMES =
            "ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙㄧㄨㄩㄚㄛㄜㄝㄞㄟㄠㄡㄢㄣㄤㄥㄦˊˇˋ˙";

    private static boolean isScoringSupported(String expectedBopomofo) {
        if (expectedBopomofo == null || expectedBopomofo.isEmpty()) {
            return false;
        }
        for (int i = 0; i < expectedBopomofo.length(); i++) {
            if (SCORABLE_PHONEMES.indexOf(expectedBopomofo.charAt(i)) >= 0) {
                return true;
            }
        }
        return false;
    }

    // 現在評分的是「整個字」的完整注音(聲母+韻母+聲調)，不是單一個符號
    private String expectedBopomofo = DEFAULT_EXPECTED_BOPOMOFO;
    private String targetDisplay = DEFAULT_TARGET_DISPLAY;

    private ImageButton btnRecord;
    private TextView tvTarget;
    private TextView tvStatus;
    private TunerGaugeView tunerGauge;
    private TextView tvWarning;
    private TextView tvVerdict;
    private TextView tvScore;

    /** 錄音(暖機、太早開始念偵測)與上傳評分跟送氣練習共用：TunerRecorder、TunerScoreClient。 */
    private final TunerRecorder tunerRecorder = new TunerRecorder();
    private int recordStatus = 0; // 0=待機, 1=錄音中
    private File audioFile;
    /** 「🔊 念結果」「▶ 聽我念的」與共用播放。 */
    private PracticeAudio practiceAudio;
    private View resultRow;
    private boolean isRequestInFlight = false;
    /** 這個字已經錄了幾次(換字時歸零)，寫進 log 方便收集數據時計數。 */
    private int attemptCount = 0;
    /** 最近一次另存的錄音檔名，跟評分結果一起寫進 log，方便用 Praat 人工標記後對照後端算出的 VOT。 */
    private String lastSavedName;
    /** 這一次錄音是否在提示出現前就開始念(開頭可能沒錄到)。 */
    private boolean lastTooEarly;
    /** 另存錄音的資料夾(App 外部儲存空間，可用 adb pull 取出)，最多保留這麼多個檔案。 */
    private static final String RECORDING_DIR = "tuner_recordings";
    private static final int MAX_KEPT_RECORDINGS = 300;

    /**
     * 把這次的錄音另存一份(tuner_temp.wav 每次都會被覆蓋)，檔名含時間、字、第幾次。
     * 存在 Android/data/com.eb210.rfinal/files/tuner_recordings/，超過上限時刪掉最舊的。失敗不影響評分。
     */
    private String keepRecordingCopy() {
        try {
            File dir = getExternalFilesDir(UserProfiles.recordingDir(this));
            if (dir == null) {
                return null;
            }
            String stamp = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(new java.util.Date());
            String name = stamp + "_" + targetDisplay + "_" + attemptCount + ".wav";
            try (FileInputStream in = new FileInputStream(audioFile);
                 java.io.FileOutputStream out = new java.io.FileOutputStream(new File(dir, name))) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            }
            File[] all = dir.listFiles();
            if (all != null && all.length > MAX_KEPT_RECORDINGS) {
                java.util.Arrays.sort(all, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
                for (int i = 0; i < all.length - MAX_KEPT_RECORDINGS; i++) {
                    all[i].delete();
                }
            }
            return name;
        } catch (IOException e) {
            Log.e(TAG, "另存錄音失敗", e);
            return null;
        }
    }
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pronunciation_tuner);
        FeatureGuide.attach(this, "tuner");

        tvTarget = findViewById(R.id.tvTargetPhoneme);
        btnRecord = findViewById(R.id.btnTunerRecord);
        tvStatus = findViewById(R.id.tvTunerStatus);
        tunerGauge = findViewById(R.id.tunerGauge);
        tvWarning = findViewById(R.id.tvTunerWarning);
        tvVerdict = findViewById(R.id.tvTunerVerdict);
        tvScore = findViewById(R.id.tvTunerScore);
        practiceAudio = new PracticeAudio(this);
        resultRow = practiceAudio.addResultRow(tvScore,
                () -> tvVerdict.getText() + "，" + tvScore.getText(), () -> audioFile);

        loadPracticeTargetFromIntent();

        if (isScoringSupported(expectedBopomofo)) {
            updateTargetDisplay();
            btnRecord.setVisibility(View.VISIBLE);
            tvStatus.setText("按下麥克風開始錄音");
            btnRecord.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onRecordButtonClicked();
                }
            });
        } else {
            // 這個字目前完全沒有能評分的注音符號，只顯示提示文字，不啟用錄音功能
            updateTargetDisplay();
            btnRecord.setVisibility(View.GONE);
            tvStatus.setText("「" + targetDisplay + "」的發音評分功能還在開發中，敬請期待！");
        }

        Button btnBack = findViewById(R.id.btnBackFromTuner);
        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        // 長按「請念：…」可以換練習的字(給大人收集數據用，例如 ㄅ／ㄆ 送氣長度的對照)；錯字本只收錄念錯過的字，不一定有需要的字
        tvTarget.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showTargetPicker();
                return true;
            }
        });
    }

    /** ㄅ／ㄆ 成對的字只差在聲母送不送氣(韻母、聲調相同)，比較送氣長度最公平。 */
    private static final String[][] PRESET_TARGETS = {
            {"爸", "ㄅㄚˋ"}, {"怕", "ㄆㄚˋ"},
            {"堡", "ㄅㄠˇ"}, {"跑", "ㄆㄠˇ"},
            {"被", "ㄅㄟˋ"}, {"配", "ㄆㄟˋ"},
            {"媽", "ㄇㄚ"}, {"ㄅㄚ", "ㄅㄚ"}};

    private void showTargetPicker() {
        if (recordStatus != 0 || isRequestInFlight) {
            Toast.makeText(this, "錄音或評分中，完成後再換字", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] items = new String[PRESET_TARGETS.length];
        for (int i = 0; i < PRESET_TARGETS.length; i++) {
            items[i] = PRESET_TARGETS[i][0] + "　" + PRESET_TARGETS[i][1];
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("換練習的字")
                .setItems(items, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        targetDisplay = PRESET_TARGETS[which][0];
                        expectedBopomofo = PRESET_TARGETS[which][1];
                        attemptCount = 0;
                        Log.d(TAG, "手動選擇練習目標：字=" + targetDisplay + " 完整注音=" + expectedBopomofo);
                        updateTargetDisplay();
                        hideResult();
                        btnRecord.setVisibility(View.VISIBLE);
                        // 原本的字不能評分時沒有設定錄音按鈕，這裡補上(重複設定不影響)
                        btnRecord.setOnClickListener(view -> onRecordButtonClicked());
                        tvStatus.setText("按下麥克風開始錄音");
                    }
                })
                .show();
    }

    /** 從 Intent extra 讀取呼叫端(錯字本列表)指定的練習目標；沒帶的話用固定預設值。 */
    private void loadPracticeTargetFromIntent() {
        Intent intent = getIntent();
        String character = intent != null ? intent.getStringExtra(EXTRA_CHARACTER) : null;
        String bopomofo = intent != null ? intent.getStringExtra(EXTRA_EXPECTED_BOPOMOFO) : null;
        if (character != null && !character.isEmpty() && bopomofo != null && !bopomofo.isEmpty()) {
            targetDisplay = character;
            expectedBopomofo = bopomofo;
            Log.d(TAG, "從 Intent 取得練習目標：字=" + targetDisplay + " 完整注音=" + expectedBopomofo);
        } else {
            targetDisplay = DEFAULT_TARGET_DISPLAY;
            expectedBopomofo = DEFAULT_EXPECTED_BOPOMOFO;
            Log.d(TAG, "沒有從 Intent 取得練習目標，使用預設：" + targetDisplay);
        }
    }

    /**
     * 練習目標可能是固定音節(如「ㄅㄚ」，2 個字)，也可能是錯字本挑出來的真實詞彙
     * (長度不固定，可能到 3~4 個字)。字數越多，字體就要相應縮小，避免字擠在一起變模糊。
     */
    private void updateTargetDisplay() {
        tvTarget.setText(PolyphoneText.withNeutralZi(this, "請念：" + targetDisplay));
        // 主要使用者是小朋友，字級要盡量維持大、清楚可讀，寧可讓長一點的詞換行，
        // 也不要為了塞進一行而縮得太小。
        float sizeSp;
        int len = targetDisplay.length();
        if (len <= 2) {
            sizeSp = 56f;
        } else if (len == 3) {
            sizeSp = 44f;
        } else {
            sizeSp = 36f;
        }
        tvTarget.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sizeSp);
    }

    private void onRecordButtonClicked() {
        if (isRequestInFlight) {
            // 評分中按鈕已經變灰，照理按不到；保留這段以防萬一，並記錄下來方便追查「念了卻沒錄到」
            Log.d(TAG, "評分中，忽略這次按鍵");
            Toast.makeText(this, "評分中，請稍候", Toast.LENGTH_SHORT).show();
            return;
        }
        if (recordStatus == 0) {
            startTunerRecording();
        } else {
            stopTunerRecording();
        }
    }

    private void startTunerRecording() {
        boolean hasAudioPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        if (!hasAudioPermission) {
            Toast.makeText(this, "沒有錄音權限，請到系統設定開啟麥克風權限", Toast.LENGTH_LONG).show();
            return;
        }
        audioFile = new File(getFilesDir() + "/tuner_temp.wav");
        if (!tunerRecorder.start(audioFile)) {
            Toast.makeText(this, "錄音啟動失敗，請重試", Toast.LENGTH_SHORT).show();
            return;
        }
        recordStatus = 1;
        btnRecord.setImageDrawable(getResources().getDrawable(R.drawable.pause));
        tvStatus.setText("準備中...");
        hideResult(); // 重新錄音時先把上一次的結果藏起來
        uiHandler.postDelayed(() -> {
            if (recordStatus == 1) {
                tvStatus.setText("現在請念出聲音！念完再按一次麥克風結束");
            }
        }, TunerRecorder.MIC_WARMUP_MS);
    }

    private void stopTunerRecording() {
        uiHandler.removeCallbacksAndMessages(null);
        File recorded = tunerRecorder.stop();
        recordStatus = 0;
        btnRecord.setImageDrawable(getResources().getDrawable(R.drawable.microphone));

        if (recorded != null && !tunerRecorder.heardSpeech()) {
            // 整段沒出聲：不送評分(安靜的錄音也會被打出分數)，直接請他再念一次
            tvStatus.setText("沒有聽到你的聲音\n請靠近手機，按麥克風再念一次");
            return;
        }
        if (recorded != null) {
            attemptCount++;
            lastTooEarly = tunerRecorder.spokeTooEarly();
            lastSavedName = keepRecordingCopy();
            Log.d(TAG, "錄音完成，" + (recorded.length() / 1024) + " KB，路徑=" + recorded.getAbsolutePath()
                    + (lastSavedName != null ? "，另存 " + lastSavedName : ""));
            tvStatus.setText("評分中，請稍候...\n（完成後才能再錄）");
            isRequestInFlight = true;
            // 評分完成前不能再錄：原本只跳一個小提示，使用者以為開始錄了、念完卻沒錄到
            btnRecord.setEnabled(false);
            btnRecord.setAlpha(0.35f);
            final String target = expectedBopomofo;
            new Thread(() -> {
                String result = TunerScoreClient.score(recorded, target);
                uiHandler.post(() -> onScoreResult(result));
            }).start();
        } else {
            Log.e(TAG, "錄音檔案不存在或大小為 0");
            tvStatus.setText("錄音失敗，檔案是空的，請重試");
        }
    }

    /** 把 score(0~1) 換成簡單的文字回饋；0.4 / 0.8 門檻跟 TunerGaugeView 的紅黃綠區段一致。 */
    private static String describeScore(double score) {
        if (score >= 0.8) {
            return "發音很準確！";
        } else if (score >= 0.4) {
            return "有點接近，再試試看";
        } else {
            return "差蠻多的，再念一次";
        }
    }

    /** 結論大字的顏色：綠/深黃/紅，對應指針表的三個區段(黃色字在白底看不清楚，用深一點的琥珀色)。 */
    private static int scoreColor(double score) {
        if (score >= 0.8) {
            return android.graphics.Color.parseColor("#2E7D32");
        } else if (score >= 0.4) {
            return android.graphics.Color.parseColor("#B26A00");
        } else {
            return android.graphics.Color.parseColor("#C62828");
        }
    }

    private void hideResult() {
        tunerGauge.setVisibility(View.GONE);
        tvVerdict.setVisibility(View.GONE);
        tvScore.setVisibility(View.GONE);
        tvWarning.setVisibility(View.GONE);
        if (resultRow != null) {
            resultRow.setVisibility(View.GONE);
        }
    }

    /**
     * 評分結果。送氣(爆破音)的回饋已經移到「送氣練習」，這裡只顯示整字發音分數；
     * 後端回傳的 plosive 欄位仍完整寫進 log，收集 VOT 數據時可以直接從手機讀。
     */
    private void onScoreResult(String result) {
        isRequestInFlight = false;
        if (isFinishing() || isDestroyed()) {
            return;
        }
        btnRecord.setEnabled(true);
        btnRecord.setAlpha(1f);
        Log.d(TAG, "評分結果 第 " + attemptCount + " 次｜字=" + targetDisplay + " 注音=" + expectedBopomofo
                + "｜檔案=" + lastSavedName + (lastTooEarly ? "｜太早開始念" : "") + "｜" + result);
        if (result == null) {
            tvStatus.setText("評分失敗，請檢查網路後重試");
            return;
        }
        try {
            JSONObject json = new JSONObject(result);
            double score = json.getDouble("score");
            // 原始分數(0~1、小數三位)留在 log 給研究用；畫面上換成小朋友看得懂的 0~100 分
            tvWarning.setVisibility(lastTooEarly ? View.VISIBLE : View.GONE);
            tunerGauge.setVisibility(View.VISIBLE);
            tunerGauge.setScore(score);
            tvVerdict.setText(describeScore(score));
            tvVerdict.setTextColor(scoreColor(score));
            tvVerdict.setVisibility(View.VISIBLE);
            tvScore.setText(String.format(java.util.Locale.US, "得分 %d 分", Math.round(score * 100)));
            tvScore.setVisibility(View.VISIBLE);
            resultRow.setVisibility(View.VISIBLE);
            tvStatus.setText("按麥克風可以再念一次");
        } catch (Exception e) {
            Log.e(TAG, "解析評分回應失敗：" + result, e);
            tvStatus.setText("評分回應格式錯誤，請重試");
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
