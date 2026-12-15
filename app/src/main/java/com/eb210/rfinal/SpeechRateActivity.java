package com.eb210.rfinal;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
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

import com.maple.recorder.recording.AudioRecordConfig;
import com.maple.recorder.recording.MsRecorder;
import com.maple.recorder.recording.PullTransport;
import com.maple.recorder.recording.Recorder;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 語速練習：念一個多字的詞，跟標準發音比較總時長與字間停頓，判斷是否念得太慢。
 * 全部在手機上分析(音量偵測)，不需要後端：中文一字一音節，音節數直接用字數。
 *
 * 判斷「慢」是跟這個詞的標準發音比倍數，而不是固定的每秒幾字——小朋友的正常語速本來就
 * 比成人慢，用固定數字對他們不公平。倍數門檻集中在下方常數，日後可依治療師建議調整。
 */
public class SpeechRateActivity extends BaseActivity {

    private static final String TAG = "SpeechRate";
    private static final String[] WORD_LISTS = {"fruit.txt", "animal.txt", "daily.txt"};
    private static final double SLOW_RATIO = 1.5;      // 超過標準的 1.5 倍算偏慢
    private static final double TOO_SLOW_RATIO = 2.0;  // 超過 2 倍算太慢
    private static final double FAST_RATIO = 0.7;      // 不到 0.7 倍提醒念慢一點
    private static final long MIC_WARMUP_MS = 300;     // 沿用調音器：避免開頭被截掉

    /** {中文詞, 標準音檔資源 id} */
    private final List<Object[]> words = new ArrayList<>();
    private final Random random = new Random();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private String currentWord;
    private int currentRefResId;
    private SpeechTiming currentRefTiming;

    private static final String PREFS = "speechRate";
    private static final String PREF_GOAL = "personalGoal";
    /** 個人目標(起點 → 目前目標 → 1.5 倍)，存在 SharedPreferences，跨次使用保留。 */
    private SpeechRateGoal goal;

    private TextView tvWord, tvStatus, tvGoal;
    private TextView tvVerdict, tvSummary, tvDetailsToggle, tvDetails;
    /** 結論大字的顏色：達標/剛好(綠)、要調整(橘)、中性訊息如測量起點(深棕)。 */
    private static final int COLOR_GOOD = 0xFF2E7D32;
    private static final int COLOR_WARN = 0xFFE65100;
    private static final int COLOR_NEUTRAL = 0xFF3E2723;
    private ImageButton btnRecord;
    private TimingCompareView compareView;
    private MediaPlayer player;
    private Recorder recorder;
    private boolean recording = false;
    private File audioFile;
    /** 「🔊 念結果」「▶ 聽我念的」。 */
    private PracticeAudio practiceAudio;
    private View resultRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_speech_rate);
        FeatureGuide.attach(this, "speech");
        tvWord = findViewById(R.id.tvSpeechWord);
        tvStatus = findViewById(R.id.tvSpeechStatus);
        btnRecord = findViewById(R.id.btnSpeechRecord);
        compareView = findViewById(R.id.timingCompareView);
        tvGoal = findViewById(R.id.tvSpeechGoal);
        tvVerdict = findViewById(R.id.tvSpeechVerdict);
        tvSummary = findViewById(R.id.tvSpeechSummary);
        practiceAudio = new PracticeAudio(this);
        resultRow = practiceAudio.addResultRow(tvSummary,
                () -> tvVerdict.getText() + "，" + tvSummary.getText(), () -> audioFile);
        tvDetailsToggle = findViewById(R.id.tvSpeechDetailsToggle);
        tvDetails = findViewById(R.id.tvSpeechDetails);
        tvDetailsToggle.setOnClickListener(v -> setDetailsExpanded(tvDetails.getVisibility() != View.VISIBLE));

        goal = SpeechRateGoal.deserialize(UserProfiles.prefs(this, PREFS).getString(PREF_GOAL, null));
        updateGoalText();
        Button btnReset = findViewById(R.id.btnSpeechResetGoal);
        btnReset.setOnClickListener(v -> confirmResetGoal());

        loadWords();
        nextWord();

        Button btnPlay = findViewById(R.id.btnSpeechPlayRef);
        btnPlay.setOnClickListener(v -> playReference());
        Button btnNext = findViewById(R.id.btnSpeechNext);
        btnNext.setOnClickListener(v -> {
            if (!recording) {
                nextWord();
            }
        });
        btnRecord.setOnClickListener(v -> {
            if (recording) {
                stopRecording();
            } else {
                startRecording();
            }
        });
        Button btnBack = findViewById(R.id.btnBackFromSpeech);
        btnBack.setOnClickListener(v -> finish());
    }

    /** 從單詞練習的主題清單挑「三個字以上、而且有標準音檔」的詞，字數多才看得出停頓。 */
    private void loadWords() {
        List<Object[]> twoChar = new ArrayList<>();
        for (String file : WORD_LISTS) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(getAssets().open(file), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) {
                    String[] parts = line.trim().split("\\s+");
                    if (parts.length < 2) {
                        continue;
                    }
                    int resId = getResources().getIdentifier(parts[1] + "0", "raw", getPackageName());
                    if (resId == 0) {
                        continue;
                    }
                    Object[] entry = {parts[0], resId};
                    if (parts[0].length() >= 3) {
                        words.add(entry);
                    } else if (parts[0].length() == 2) {
                        twoChar.add(entry);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "讀取詞彙清單失敗：" + file, e);
            }
        }
        if (words.size() < 5) {
            words.addAll(twoChar); // 三字詞太少時才用兩字詞補
        }
        Log.d(TAG, "可練習的詞：" + words.size() + " 個");
    }

    private void nextWord() {
        hideResult();
        if (words.isEmpty()) {
            tvWord.setText("");
            tvStatus.setText("找不到可以練習的詞");
            btnRecord.setEnabled(false);
            return;
        }
        Object[] w = words.get(random.nextInt(words.size()));
        currentWord = (String) w[0];
        currentRefResId = (Integer) w[1];
        tvWord.setText(currentWord);
        currentRefTiming = null;
        try (InputStream in = getResources().openRawResource(currentRefResId)) {
            SpeechTiming.Pcm pcm = SpeechTiming.readWav(in);
            currentRefTiming = SpeechTiming.analyze(pcm.samples, pcm.sampleRate);
        } catch (Exception e) {
            Log.e(TAG, "分析標準音檔失敗", e);
        }
        tvStatus.setText(currentRefTiming == null
                ? "這個詞的標準音檔無法分析，請換一個詞"
                : "先按「聽標準發音」，再按麥克風念一次");
    }

    private void playReference() {
        releasePlayer();
        player = MediaPlayer.create(this, currentRefResId);
        if (player != null) {
            player.setOnCompletionListener(mp -> releasePlayer());
            player.start();
        }
    }

    private void releasePlayer() {
        if (player != null) {
            player.release();
            player = null;
        }
    }

    private void startRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "沒有錄音權限，請到系統設定開啟麥克風權限", Toast.LENGTH_LONG).show();
            return;
        }
        releasePlayer();
        try {
            audioFile = new File(getFilesDir(), "speech_rate_temp.wav");
            // 跟調音器相同：預設建構子(檔頭正常)＋單獨改錄音來源，避開系統降噪
            AudioRecordConfig config = new AudioRecordConfig();
            config.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION);
            recorder = MsRecorder.wav(audioFile, config, new PullTransport.Default());
            recorder.startRecording();
            recording = true;
            hideResult();
            btnRecord.setImageDrawable(getResources().getDrawable(R.drawable.pause));
            tvStatus.setText("準備中...");
            uiHandler.postDelayed(() -> {
                if (recording) {
                    tvStatus.setText("現在請念「" + currentWord + "」！念完再按一次麥克風");
                }
            }, MIC_WARMUP_MS);
        } catch (Exception e) {
            Log.e(TAG, "開始錄音失敗", e);
            recorder = null;
            Toast.makeText(this, "錄音啟動失敗，請重試", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopRecording() {
        uiHandler.removeCallbacksAndMessages(null);
        recording = false;
        btnRecord.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
        if (recorder == null) {
            return;
        }
        try {
            recorder.stopRecording();
        } catch (Exception e) {
            Log.e(TAG, "停止錄音失敗", e);
        }
        recorder = null;
        tvStatus.setText("分析中...");
        new Thread(() -> {
            SpeechTiming userTiming = null;
            try (InputStream in = new FileInputStream(audioFile)) {
                SpeechTiming.Pcm pcm = SpeechTiming.readWav(in);
                userTiming = SpeechTiming.analyze(pcm.samples, pcm.sampleRate);
            } catch (Exception e) {
                Log.e(TAG, "分析錄音失敗", e);
            }
            final SpeechTiming result = userTiming;
            uiHandler.post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    showResult(result);
                }
            });
        }).start();
    }

    private void showResult(SpeechTiming user) {
        if (user == null) {
            tvStatus.setText("沒有偵測到清楚的聲音，請靠近麥克風再念一次");
            return;
        }
        if (currentRefTiming == null) {
            tvStatus.setText("標準音檔無法分析，請換一個詞");
            return;
        }
        int syllables = currentWord.length();
        double ratio = user.totalSec() / currentRefTiming.totalSec();
        double userRate = syllables / user.totalSec();
        double refRate = syllables / currentRefTiming.totalSec();

        boolean fast = ratio < FAST_RATIO;
        boolean wasPersonal = goal.hasBaseline() && !goal.reachedFinal();
        SpeechRateGoal.Outcome outcome = goal.record(ratio, fast);
        UserProfiles.prefs(this, PREFS).edit().putString(PREF_GOAL, goal.serialize()).apply();
        PracticeStreak.markToday(this);
        updateGoalText();

        // 結論第一行用大字，第二行(如「目標前進到 …」)是補充，showVerdict 會縮小顯示
        String verdict;
        int color;
        if (fast) {
            verdict = "念得有點快\n慢一點、念清楚";
            color = COLOR_WARN;
        } else if (outcome.event == SpeechRateGoal.Event.BASELINE_PROGRESS) {
            // 建立起點期間不判快慢，用平常的速度念就好
            verdict = String.format("正在測量你的起點（%d / %d）\n用你平常的速度念就好",
                    goal.baselineCount(), SpeechRateGoal.BASELINE_TAKES);
            color = COLOR_NEUTRAL;
        } else if (outcome.event == SpeechRateGoal.Event.BASELINE_DONE) {
            verdict = goal.reachedFinal()
                    ? String.format("起點測好了：%.1f 倍\n速度已經在正常範圍！", goal.baseline())
                    : String.format("起點測好了：%.1f 倍\n第一個目標是 %.2f 倍內", goal.baseline(), goal.target());
            color = COLOR_GOOD;
        } else if (outcome.event == SpeechRateGoal.Event.STEPPED_BACK) {
            // 實測：已到終點(1.5 倍)後連續 5 次太慢也會退回，原本只在個人目標階段顯示，畫面上看不到
            verdict = String.format("目標先調回 %.2f 倍\n慢慢來", goal.target());
            color = COLOR_NEUTRAL;
        } else if (wasPersonal) {
            // 個人目標階段：跟自己比，不跟標準比
            if (outcome.hit) {
                verdict = "達到你的目標！";
                color = COLOR_GOOD;
                if (outcome.event == SpeechRateGoal.Event.ADVANCED) {
                    verdict += goal.reachedFinal()
                            ? "\n已經達到正常速度了！"
                            : String.format("\n目標前進到 %.2f 倍", goal.target());
                }
            } else {
                verdict = String.format("再快一點點\n目標是 %.2f 倍內", outcome.targetBefore);
                color = COLOR_WARN;
                if (ratio < goal.baseline()) {
                    verdict += String.format("，不過比你的起點快了 %.1f 倍", goal.baseline() - ratio);
                }
            }
        } else if (ratio > TOO_SLOW_RATIO) {
            verdict = "太慢了\n先聽一次標準發音，再跟著念";
            color = COLOR_WARN;
        } else if (ratio > SLOW_RATIO) {
            verdict = "有點慢喔\n試著把字連起來念";
            color = COLOR_WARN;
        } else if (!user.pauses.isEmpty()) {
            // 總時間在正常範圍但中間有停頓(實測：停頓念 1.48 倍)，不能說「剛剛好」
            verdict = "速度可以，但中間停頓了\n試著一口氣念完";
            color = COLOR_WARN;
        } else {
            verdict = "速度剛剛好！";
            color = COLOR_GOOD;
        }
        showVerdict(verdict, color);
        tvSummary.setText(String.format("你 %.1f 秒 ／ 標準 %.1f 秒（%.1f 倍）",
                user.totalSec(), currentRefTiming.totalSec(), ratio));
        tvSummary.setVisibility(View.VISIBLE);
        resultRow.setVisibility(View.VISIBLE);
        compareView.setData(currentRefTiming, user);
        compareView.setVisibility(View.VISIBLE);
        StringBuilder details = new StringBuilder();
        details.append(String.format("每秒 %.1f 個字，標準是 %.1f 個字", userRate, refRate));
        details.append(user.pauses.isEmpty()
                ? "\n字和字之間沒有停頓"
                : String.format("\n字和字之間停頓了 %d 次（共 %.1f 秒）", user.pauses.size(), user.pauseSec()));
        tvDetails.setText(details.toString());
        tvDetailsToggle.setVisibility(View.VISIBLE);
        setDetailsExpanded(false);
        tvStatus.setText("按麥克風再念一次，或換一個詞");
        Log.d(TAG, String.format("%s：使用者 %.2fs(停頓 %d 次 %.2fs)，標準 %.2fs，倍數 %.2f｜個人目標 %s，%s → 目標 %.2f",
                currentWord, user.totalSec(), user.pauses.size(), user.pauseSec(), currentRefTiming.totalSec(), ratio,
                outcome.event, outcome.hit ? "達標" : "未達標", goal.target()));
    }

    /** 第一行大字粗體；換行後的補充說明縮小、不加粗。 */
    private void showVerdict(String verdict, int color) {
        int nl = verdict.indexOf('\n');
        android.text.SpannableString s = new android.text.SpannableString(verdict);
        if (nl >= 0) {
            s.setSpan(new android.text.style.RelativeSizeSpan(0.65f), nl, verdict.length(), 0);
            s.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.NORMAL), nl, verdict.length(), 0);
        }
        tvVerdict.setText(s);
        tvVerdict.setTextColor(color);
        tvVerdict.setVisibility(View.VISIBLE);
    }

    private void setDetailsExpanded(boolean expanded) {
        tvDetails.setVisibility(expanded ? View.VISIBLE : View.GONE);
        tvDetailsToggle.setText(expanded ? "▾ 詳細數字" : "▸ 詳細數字");
    }

    private void hideResult() {
        tvVerdict.setVisibility(View.GONE);
        tvSummary.setVisibility(View.GONE);
        if (resultRow != null) {
            resultRow.setVisibility(View.GONE);
        }
        compareView.setVisibility(View.GONE);
        tvDetailsToggle.setVisibility(View.GONE);
        tvDetails.setVisibility(View.GONE);
    }

    /** 畫面下方的進度：起點 2.4 倍 → 目前目標 2.2 倍 → 最終 1.5 倍。 */
    private void updateGoalText() {
        if (!goal.hasBaseline()) {
            tvGoal.setText(String.format("個人目標：先念 %d 次測量你的起點（已完成 %d 次）",
                    SpeechRateGoal.BASELINE_TAKES, goal.baselineCount()));
        } else if (goal.reachedFinal()) {
            tvGoal.setText(String.format("起點 %.1f 倍 → 已達正常速度（%.1f 倍內）",
                    goal.baseline(), SpeechRateGoal.FINAL_RATIO));
        } else {
            // 注音字型較寬，一行放不下三段；目前目標單獨一行，避免箭頭斷在行尾
            tvGoal.setText(String.format("目前目標 %.2f 倍\n起點 %.1f 倍 → 最終 %.1f 倍",
                    goal.target(), goal.baseline(), SpeechRateGoal.FINAL_RATIO));
        }
    }

    private void confirmResetGoal() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("重新測量起點")
                .setMessage("清除目前的起點與目標，接下來 " + SpeechRateGoal.BASELINE_TAKES
                        + " 次錄音重新測量。換人使用時再按。")
                .setPositiveButton("重新測量", (d, w) -> {
                    goal = new SpeechRateGoal();
                    UserProfiles.prefs(this, PREFS).edit().remove(PREF_GOAL).apply();
                    updateGoalText();
                    Log.d(TAG, "重新測量起點");
                })
                .setNegativeButton("取消", null)
                .show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        releasePlayer();
        if (recording) {
            uiHandler.removeCallbacksAndMessages(null);
            recording = false;
            try {
                recorder.stopRecording();
            } catch (Exception ignored) {
            }
            recorder = null;
            btnRecord.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
            tvStatus.setText("錄音已中斷，請重新錄音");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        practiceAudio.release();
    }
}
