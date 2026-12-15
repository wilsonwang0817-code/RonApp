package com.eb210.rfinal;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.SoundPool;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.gson.Gson;


import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;


public class FreqLinearMapping extends BaseActivity {
//    public boolean activityFlag = false;

    private AudioTrack audioTrack;
    private boolean isPlaying = false;
    private double currentDb; // 用于记录当前分贝数
    private Runnable playbackRunnable;
    private Runnable playSoundRunnable;

    private Gson gson = new Gson();


    private int sampleRate = 44100;
    public static int project_sr = 16000;
    private int bufferSize;
    private double currentFrequency = 500.0; // 初始频率为500Hz
    private double amplitude = 0.0;
    /**
     * 補償增益曲線：513 個 FFT 頻率點(16kHz、1024 點)各自要放大幾 dB，由選用的處方公式算出。
     * 單詞練習的 FrequencyAdjuster 直接套用；存在 SharedPreferences 的 "gaincurve"。
     */
    public static double[] gain_curve;
    /** 「現行」公式的門檻：聽損超過這個值(dB)的部分才補償。 */
    public static final int COMPENSATION_THRESHOLD_DB = 20;
    /** 補償量上限(dB)：不論哪個公式，放大都不超過這個值，避免量測偏高時過度增益。 */
    public static final int MAX_COMPENSATION_GAIN_DB = 40;
    /** 單詞練習的補償是否使用 WDRC(動態壓縮)；關閉時是固定增益。存在 SharedPreferences。 */
    public static boolean wdrcEnabled = false;
    static final String PREF_WDRC = "wdrcEnabled";
    /** 單詞練習目前用的是示範聽損的補償曲線(展示用)；播放時會提示。存在 SharedPreferences。 */
    public static boolean demoInPractice = false;
    static final String PREF_DEMO_IN_PRACTICE = "demoLossInPractice";
    private static final String PREF_FORMULA = "compensationFormula";
    /**
     * 示範用的模擬聽損(常見的高頻下降型，輕度到中度)，用來比較三種公式；不是實測，也不會套用到單詞練習。
     */
    static final int[][] DEMO_HEARING_LOSS = {
            {250, 10}, {500, 15}, {1000, 25}, {2000, 40}, {4000, 55}, {8000, 60}};
    private CompensationFormula formula = CompensationFormula.CURRENT;
    private boolean demoMode = false;
    /** 這次測試套用基準後的聽損(相差值)，切換公式或示範時重算用。 */
    private Map<Integer, Integer> lastCorrected = new HashMap<>();
    /** 這個頻率以下，環境檢測的頻段噪音不算安靜時，結果標記為受噪音影響，改用保守估計值補償。 */
    private static final int NOISE_MASKING_MAX_FREQ = 500;
    /** 量測當下被環境噪音蓋過的頻率 → 噪音量(dBFS)；在記錄聽閾時依「當時」的環境檢測決定。 */
    private final Map<Integer, Double> maskedNoise = new HashMap<>();
    /** 這次結果中用保守估計值補償的頻率(結果頁畫空心圓)。 */
    private final Map<Integer, Integer> estimatedLoss = new HashMap<>();
    /** 「安靜時重測低頻」模式：只重測被噪音蓋過的頻率，完成後合併回原本的結果。 */
    private boolean lowRetestMode = false;
    /** 這次是重測(按過「重新測試」或「安靜時重測」)：從 250 Hz 開始。 */
    private boolean retesting = false;
    /** 耳機校正模式中已完成的次數；−1 = 不在校正模式。 */
    private int calibrationRunsDone = -1;
    /** 結果頁這筆結果的設備條件與日期；null = 這次剛量完，用目前的設備條件。 */
    private String resultDevice;
    private String resultDate;
    private String resultInstructions;
    /** 作答說明版本，記在測試條件與校正檔：判斷標準不同(剛好聽到 vs 聽得很清楚)，低頻可差 40 dB 以上。改說明時要換版本。 */
    static final String INSTRUCTIONS = "說明v2 剛好聽到";
    Button btnFormulaCurrent, btnFormulaHalf, btnFormulaNal, btnDemoLoss;
    /**
     * 受限的增益微調：低(≤500Hz)／中(≤2kHz)／高頻三段，各自在公式建議值 ±ADJUST_RANGE_DB 內調整，
     * 調完仍限制在 0 ~ MAX_COMPENSATION_GAIN_DB。只加在選用的公式上，存在 SharedPreferences。
     */
    public static final int ADJUST_RANGE_DB = 6;
    private static final String[] PREF_ADJUST = {"gainAdjustLow", "gainAdjustMid", "gainAdjustHigh"};
    private final int[] gainAdjust = new int[3];
    private SeekBar[] adjustSeekBars;
    private TextView[] adjustLabels;
    /** 頻段試聽：各頻段包含的兩個測試頻率(也是窄頻噪音的上下界)與名稱。 */
    private static final int[][] PREVIEW_BAND_FREQS = {{250, 500}, {1000, 2000}, {4000, 8000}};
    private static final String[] PREVIEW_BAND_NAMES = {"低頻", "中頻", "高頻"};
    /** 補償前的試聽音量 = 校正值 + 35 dB(約正常聽力聽小聲說話)；耳機沒有校正時固定 40 dB。 */
    private static final double PREVIEW_ABOVE_CALIBRATION_DB = 35;
    private static final double PREVIEW_DEFAULT_DB = 40;
    private static final String PREVIEW_IDLE_TEXT = "按 ▶ 試聽該頻段：先播補償前、再播補償後";
    private Map<Integer, Double> lastSelectedGains = new HashMap<>();
    private volatile boolean previewPlaying = false;
    /** 每次試聽遞增；舊的播放執行緒結束時只處理自己那一次，不會誤停剛開始的新試聽。 */
    private volatile int previewGeneration = 0;
    private Thread previewThread;
    private TextView tvPreviewStatus;

    private boolean[] freqSelected = new boolean[8001];

    //########################################################
    // 聽閾量測：先用二分法粗估(回答聽得到/聽不到)，再用滑軌在粗估值附近微調
    /** 0 dB 對應的振幅(沿用原本自動遞增法的參考值，新舊量測的 dB 才能互相比較)。 */
    private static final double TONE_REFERENCE_AMPLITUDE = 0.0001;
    /** 80 dB 時振幅剛好到 1.0，再往上只會削波，所以是實際能播放的上限。 */
    private static final int MAX_TONE_DB = 80;
    /** 二分法縮到「聽得到」與「聽不到」相差這麼多 dB 以內就結束粗估。 */
    private static final int COARSE_RESOLUTION_DB = 10;
    /** 沒有任何預估值時的第一個測試音量(範圍的中點)。 */
    private static final int COARSE_DEFAULT_START_DB = 40;
    /** 微調滑軌的範圍：粗估值上下各這麼多 dB，同時限制了使用者最多能把聽閾往大聲拉多少。 */
    private static final int FINE_RANGE_DB = 10;
    /** 每個音量至少要聽這麼久才能回答「聽不到」，確保聽過一個完整的斷續音(一個週期 0.8 秒)。 */
    private static final long MIN_LISTEN_MS = 1500;
    private static final int PHASE_IDLE = 0, PHASE_COARSE = 1, PHASE_FINE = 2;
    private int phase = PHASE_IDLE;
    /** 二分法目前的界線：coarseLo 是已知聽不到的音量，coarseHi 是已知聽得到的音量(未確認前為上限)。 */
    private int coarseLo, coarseHi;
    private boolean coarseHiConfirmed;
    private boolean lastAnswerHeard;
    private Integer coarseExpected;
    private int coarseProbes, answerCount;
    private int probeDb;
    private long probeStartMs;
    private int fineMinDb;
    /** 音量往上的最快速度(dB/秒)：滑桿一下拉到底時聲音是漸漸變大，不會突然很大聲。 */
    private static final double SLIDER_RISE_DB_PER_SEC = 30.0;
    private static final double SLIDER_FALL_DB_PER_SEC = 300.0;
    /**
     * 測試時固定的媒體音量(佔最大音量的比例)。耳機比喇叭大聲很多：實測耳機用 75% 時，
     * 正常聽力在 2k、4kHz 滑桿最小聲就聽得到(量不出聽閾)，所以耳機用較低的音量。起始值，待實測調整。
     */
    private static final double TEST_VOLUME_FRACTION_SPEAKER = 0.75;
    private static final double TEST_VOLUME_FRACTION_HEADPHONE = 0.5;
    private int savedMusicVolume = -1;
    private int testVolumeIndex, testVolumeMax;
    private HearingBaseline.Data baselineData = new HearingBaseline.Data();
    /** 這次結果實際套用的基準(各頻率中間值)；沒有可用基準時為 null。 */
    private Map<Integer, Integer> baselineInUse;
    private boolean frequencyChosen = false;
    private volatile boolean sliderPlaying = false;
    private volatile double sliderTargetDb = 0;
    /** 目前實際播放出來的音量(因為上升有速度限制，可能還沒追上滑桿位置)；記錄聽閾時用這個值。 */
    private volatile double sliderPlayedDb = 0;
    private Thread sliderThread;
    View sliderRow;
    SeekBar levelSeekBar;
    Button btnSliderStart, btnSliderHeard, btnSliderNotHeard;
    TextView tvSliderSegment;

    //private double[] frequencies = {64.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0};
    //private double[] amplitudes = new double[8];

    private Handler handler = new Handler();



    int upTemp, upProgress, low, up, lowResult, upResult;
    int Freq = 1024, db;
    public static Map<Integer,Integer> Freq_db = new HashMap<>();
    //########################################################

    SeekBar seekBar2;
    TextView seekText2;
    Button check_db, db_btn, btnFinish;
    Button hz_60, hz_125, hz_250, hz_500, hz_1k, hz_2k, hz_4k, hz_8k;
    TextView setUpTV, hz_TV;
    //########################################################
    // 完成測試後的結果畫面（取代原本的彈出視窗）
    View testControlsContainer, resultsContainer;
    TextView tvResultsList;
    /** 結果頁第一張卡片下方的橘色提示：耳機未校正、示範數據、有頻率被環境噪音蓋過。 */
    private TextView tvResultsNote;
    private Button btnLowRetest;
    /** 「▸ 計算明細」：點一下展開/收起 tvResultsList。 */
    private TextView tvResultsDetailsToggle;
    Button btnRetest, btnBackToMain;
    AudiogramView audiogramView;
    GainChartView gainChartView;
    //########################################################
    // 測試前環境檢測
    private static final int REQUEST_RECORD_AUDIO_FOR_ENV = 201;
    View envCheckContainer;
    TunerGaugeView envGauge;
    NoiseBandView envBandView;
    NoiseTimelineView envTimelineView;
    TextView tvEnvStatus, tvEnvLevel, tvEnvNumbers;
    Button btnEnvRecheck, btnEnvStart;
    private NoiseMeter noiseMeter;
    /** 最近一次測試前檢測的結果；之後的階段會跟測試結果一起記錄、用來修正閾值。 */
    NoiseMeter.Result lastEnvResult;
    //########################################################

    // 撥放器
    SoundPool soundPool;
    int soundID;
    boolean AudioFreqIsPlay = false, stop = false;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_freq_linear_mapping);
        FeatureGuide.attach(this, "hearing");
        //########################################################

        SharedPreferences sharedPreferences = UserProfiles.prefs(this, UserProfiles.MAIN_PREFS);
        SharedPreferences.Editor editor = sharedPreferences.edit();

        //seekBar2 = findViewById(R.id.seekBar2);
        //seekText2 = findViewById(R.id.seekText2);
        db_btn = findViewById(R.id.dbBtn);
//        setUpTV = findViewById(R.id.setUpBtn);
        check_db = findViewById(R.id.check_db);
        btnFinish = findViewById(R.id.btnFinish);
        //########################################################
        hz_60 = findViewById(R.id.hz60);
        hz_125 = findViewById(R.id.hz125);
        hz_250 = findViewById(R.id.hz250);
        hz_500 = findViewById(R.id.hz500);
        hz_1k = findViewById(R.id.hz1k);
        hz_2k = findViewById(R.id.hz2k);
        hz_4k = findViewById(R.id.hz4k);
        hz_8k = findViewById(R.id.hz8k);
        hz_TV = findViewById(R.id.hzTV);
        // 注音字型預設把「率」標成 ㄕㄨㄞˋ，頻率要讀 ㄌㄩˋ，單獨替換成破音字字型
        hz_TV.setText(PolyphoneText.withLvReading(this, hz_TV.getText().toString()));
        //########################################################
        testControlsContainer = findViewById(R.id.testControlsContainer);
        resultsContainer = findViewById(R.id.resultsContainer);
        tvResultsList = findViewById(R.id.tvResultsList);
        tvResultsNote = findViewById(R.id.tvResultsNote);
        btnLowRetest = findViewById(R.id.btnLowRetest);
        btnLowRetest.setOnClickListener(v -> startLowRetest());
        tvResultsDetailsToggle = findViewById(R.id.tvResultsDetailsToggle);
        tvResultsDetailsToggle.setOnClickListener(v ->
                setResultsDetailsExpanded(tvResultsList.getVisibility() != View.VISIBLE));
        audiogramView = findViewById(R.id.audiogramView);
        gainChartView = findViewById(R.id.gainChartView);
        btnRetest = findViewById(R.id.btnRetest);
        btnBackToMain = findViewById(R.id.btnBackToMain);
        findViewById(R.id.btnNextPractice).setOnClickListener(v -> {
            stopPlaying();
            stopPreview();
            startActivity(MainActivitya.chineseWords(this));
            finish();
        });

        envCheckContainer = findViewById(R.id.envCheckContainer);
        envGauge = findViewById(R.id.envGauge);
        envBandView = findViewById(R.id.envBandView);
        envTimelineView = findViewById(R.id.envTimelineView);
        tvEnvStatus = findViewById(R.id.tvEnvStatus);
        tvEnvLevel = findViewById(R.id.tvEnvLevel);
        tvEnvNumbers = findViewById(R.id.tvEnvNumbers);
        final View envDetails = findViewById(R.id.envDetails);
        final TextView envDetailsToggle = findViewById(R.id.tvEnvDetailsToggle);
        envDetailsToggle.setOnClickListener(v -> {
            boolean show = envDetails.getVisibility() != View.VISIBLE;
            envDetails.setVisibility(show ? View.VISIBLE : View.GONE);
            envDetailsToggle.setText(show ? "▾ 詳細數據" : "▸ 詳細數據");
        });
        btnEnvRecheck = findViewById(R.id.btnEnvRecheck);
        btnEnvStart = findViewById(R.id.btnEnvStart);
        noiseMeter = new NoiseMeter(this);
        btnEnvRecheck.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startEnvironmentMeasure();
            }
        });
        btnEnvStart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 測試前引導：這副耳機(或喇叭)沒校正的話，測完不會補償。先說清楚，讓使用者決定要不要換耳機
                // (10/28 走查：新使用者用喇叭測了 5 分鐘才發現沒有效果)。校正模式、只重測低頻時不問
                if (calibrationRunsDone < 0 && !lowRetestMode
                        && HearingBaseline.forConditions(FreqLinearMapping.this, describeDevice()).runs.isEmpty()) {
                    String device = HeadphoneDetector.describeOutput(FreqLinearMapping.this);
                    androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(FreqLinearMapping.this)
                            .setTitle(device + " 還沒校正")
                            .setMessage("用這個裝置測，可以看到大概的聽力曲線，但練習時不會調整聲音。\n\n"
                                    + "想要依你的聽力調整聲音，請戴上已校正的耳機"
                                    + "（或請聽力正常的人長按結果頁標題，先校正這副耳機）。")
                            .setPositiveButton("仍要測試", (d, w) -> beginTest())
                            .setNegativeButton("換耳機", (d, w) -> Toast.makeText(FreqLinearMapping.this,
                                    "接好耳機後按「重新偵測」", Toast.LENGTH_LONG).show())
                            .show();
                    colorDialogButtons(dialog);
                    return;
                }
                beginTest();
            }
        });

        findViewById(R.id.tvResultsTitle).setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showBaselineDialog();
                return true;
            }
        });

        btnFormulaCurrent = findViewById(R.id.btnFormulaCurrent);
        btnFormulaHalf = findViewById(R.id.btnFormulaHalf);
        btnFormulaNal = findViewById(R.id.btnFormulaNal);
        btnDemoLoss = findViewById(R.id.btnDemoLoss);
        formula = CompensationFormula.fromName(sharedPreferences.getString(PREF_FORMULA, CompensationFormula.CURRENT.name()));
        View.OnClickListener formulaClick = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                formula = v == btnFormulaHalf ? CompensationFormula.HALF_GAIN
                        : v == btnFormulaNal ? CompensationFormula.NAL_R : CompensationFormula.CURRENT;
                editor.putString(PREF_FORMULA, formula.name());
                editor.apply();
                renderResults();
            }
        };
        btnFormulaCurrent.setOnClickListener(formulaClick);
        btnFormulaHalf.setOnClickListener(formulaClick);
        btnFormulaNal.setOnClickListener(formulaClick);
        final Button btnWdrc = findViewById(R.id.btnWdrc);
        wdrcEnabled = sharedPreferences.getBoolean(PREF_WDRC, false);
        btnWdrc.setText(wdrcEnabled ? "動態壓縮（WDRC）：開" : "動態壓縮（WDRC）：關");
        btnWdrc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                wdrcEnabled = !wdrcEnabled;
                editor.putBoolean(PREF_WDRC, wdrcEnabled);
                editor.apply();
                btnWdrc.setText(wdrcEnabled ? "動態壓縮（WDRC）：開" : "動態壓縮（WDRC）：關");
                renderResults();
            }
        });
        btnDemoLoss.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                demoMode = !demoMode;
                renderResults();
            }
        });

        adjustSeekBars = new SeekBar[]{findViewById(R.id.adjustLowSeekBar),
                findViewById(R.id.adjustMidSeekBar), findViewById(R.id.adjustHighSeekBar)};
        adjustLabels = new TextView[]{findViewById(R.id.tvAdjustLow),
                findViewById(R.id.tvAdjustMid), findViewById(R.id.tvAdjustHigh)};
        for (int i = 0; i < 3; i++) {
            final int band = i;
            gainAdjust[band] = Math.max(-ADJUST_RANGE_DB, Math.min(ADJUST_RANGE_DB,
                    sharedPreferences.getInt(PREF_ADJUST[band], 0)));
            adjustSeekBars[band].setMax(2 * ADJUST_RANGE_DB);
            adjustSeekBars[band].setProgress(gainAdjust[band] + ADJUST_RANGE_DB);
            adjustLabels[band].setText(adjustText(gainAdjust[band]));
            adjustSeekBars[band].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    gainAdjust[band] = progress - ADJUST_RANGE_DB;
                    adjustLabels[band].setText(adjustText(gainAdjust[band]));
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                    stopPreview(); // 拉動中聲音會跟設定不符，先停掉試聽
                }

                // 放手才重算並存檔，拖動中不必每格都重畫圖表
                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    saveGainAdjust();
                    renderResults();
                }
            });
        }
        findViewById(R.id.btnAdjustReset).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (int i = 0; i < 3; i++) {
                    gainAdjust[i] = 0;
                    adjustSeekBars[i].setProgress(ADJUST_RANGE_DB);
                }
                saveGainAdjust();
                renderResults();
            }
        });
        tvPreviewStatus = findViewById(R.id.tvPreviewStatus);
        int[] previewButtons = {R.id.btnPreviewLow, R.id.btnPreviewMid, R.id.btnPreviewHigh};
        for (int i = 0; i < 3; i++) {
            final int band = i;
            findViewById(previewButtons[i]).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (previewPlaying) {
                        stopPreview(); // 播放中再按一次 = 停止
                        return;
                    }
                    startPreview(band);
                }
            });
        }

        btnRetest.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetTest();
            }
        });

        btnBackToMain.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopPlaying();
                // 回到原本的主畫面(原本另外開一個新的主畫面，越疊越多，每次還會重跑權限檢查)
                backToMain();
            }
        });
        //########################################################

        bufferSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
        );

        bufferSize = Math.max(bufferSize, sampleRate);  // 例如，至少设置为与采样率相等

        audioTrack = new AudioTrack(
                AudioManager.STREAM_MUSIC,
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
                AudioTrack.MODE_STREAM
        );

        hz_250.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onFrequencyChosen(250);
            }
        });

        hz_500.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onFrequencyChosen(500);
            }
        });

        hz_1k.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onFrequencyChosen(1000);
            }
        });

        hz_2k.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onFrequencyChosen(2000);
            }
        });

        hz_4k.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onFrequencyChosen(4000);
            }
        });

        hz_8k.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onFrequencyChosen(8000);
            }
        });


        /*seekBar2.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress2, boolean b) {
                if(AudioFreqIsPlay == true){
                    soundPool.stop(soundID);
                }
                AudioFreqIsPlay = false;
                upTemp = progress2 / 10;
                upProgress = upTemp * 10;
                frequencyAudio(String.valueOf(upProgress));
                seekText2.setText("拖移植 / 最大值 = " + upProgress + "Hz" +" / " + seekBar.getMax() + "Hz");
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                Toast.makeText(FreqLinearMapping.this, "觸碰SeekBar", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                Toast.makeText(FreqLinearMapping.this, "放開SeekBar", Toast.LENGTH_SHORT).show();
            }
        });*/
        //Handler handler = new Handler();


        /*db_btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                startPlaying();
                Log.d("AudioPlay", "After startPlaying");
            }
        });

         */

        btnFinish.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                stopPlaying(); // 保險起見：完成測試時若還有殘留播放，先停止
                lowResult = low;
                upResult = up;
                if (Freq_db.isEmpty()) {
                    Toast.makeText(FreqLinearMapping.this, "還沒有測完任何一個頻率，請先按「開始」", Toast.LENGTH_SHORT).show();
                    return;
                }
                int missing = untestedCount();
                if (missing > 0 && !lowRetestMode && calibrationRunsDone < 0) {
                    // 沒測的頻率不會補償，先問清楚，避免第一次用的人只測一個就結束
                    androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(FreqLinearMapping.this)
                            .setTitle("還有 " + missing + " 個頻率沒測")
                            .setMessage("沒測的頻率不會調整聲音。建議全部測完，結果比較完整。")
                            .setPositiveButton("繼續測", null)
                            .setNegativeButton("先看結果", (d, w) -> finishTest())
                            .show();
                    colorDialogButtons(dialog);
                    return;
                }
                finishTest();
            }
        });

        //########################################################
        // 聽閾量測：二分法粗估 + 滑軌微調
        initMeasurementControls();
    }

    /** 按「完成」(確認過)：重測低頻就合併，校正模式就存校正，否則算出這次的結果。 */
    private void finishTest() {
                if (lowRetestMode) {
                    // 只重測低頻：校正值跟著耳機與音量，換了設備的話兩次的數值不能放在同一份結果裡
                    if (!describeDevice().equals(resultDevice)) {
                        Toast.makeText(FreqLinearMapping.this, "耳機或音量跟原本的測試不同，無法合併。"
                                + "請接回原本的耳機，或按「重新測試」完整測一次", Toast.LENGTH_LONG).show();
                        return;
                    }
                    lowRetestMode = false;
                    resultDate = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
                    applyResults();
                    return;
                }
                resultDevice = describeDevice();
                resultDate = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
                resultInstructions = INSTRUCTIONS;
                if (calibrationRunsDone >= 0) {
                    onCalibrationRunFinished();
                    return;
                }
                applyResults();
    }

    /** onCreate 的後半段：聽閾量測(二分法粗估 + 滑軌微調)的按鈕，以及進入畫面時要顯示哪一頁。 */
    private void initMeasurementControls() {
        sliderRow = findViewById(R.id.sliderRow);
        levelSeekBar = findViewById(R.id.levelSeekBar);
        btnSliderStart = findViewById(R.id.btnSliderStart);
        btnSliderHeard = findViewById(R.id.btnSliderHeard);
        btnSliderNotHeard = findViewById(R.id.btnSliderNotHeard);
        tvSliderSegment = findViewById(R.id.tvSliderSegment);

        levelSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (phase != PHASE_FINE) {
                    return;
                }
                sliderTargetDb = fineMinDb + progress;
                probeStartMs = android.os.SystemClock.elapsedRealtime();
                // 拉到最右邊才能按「聽不到」
                btnSliderNotHeard.setEnabled(progress >= seekBar.getMax());
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });

        btnSliderStart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startMeasurement();
            }
        });

        btnSliderHeard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onHeardPressed();
            }
        });

        btnSliderNotHeard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onNotHeardPressed();
            }
        });
        updateMeasureUi();

        // 有上次的測試結果就直接顯示結果頁(要重測按「重新測試」)；沒有才從環境檢測開始，通過後顯示測試控制
        if (!restoreLastResult()) {
            showEnvironmentCheck();
        }
    }

    /** 讀回上次的測試結果並顯示結果頁；沒有上次結果時回傳 false。 */
    private boolean restoreLastResult() {
        LastHearingTest last = LastHearingTest.load(this);
        if (last == null) {
            return false;
        }
        Freq_db.clear();
        Freq_db.putAll(last.thresholds);
        java.util.Arrays.fill(freqSelected, false);
        for (int f : last.thresholds.keySet()) {
            if (f >= 0 && f < freqSelected.length) {
                freqSelected[f] = true;
            }
        }
        // 只需要整體與各頻段噪音(低頻噪音標記、測試條件)，時間軸等細節不保留
        lastEnvResult = last.envBandDb == null || last.envOverallDb == null ? null
                : new NoiseMeter.Result(last.envOverallDb, last.envBandDb, new double[0], new boolean[0],
                0, 0, 0, NoiseMeter.Evaluation.STABLE, false);
        maskedNoise.clear();
        if (last.maskedNoiseDb != null) {
            maskedNoise.putAll(last.maskedNoiseDb);
        } else {
            for (int f : last.thresholds.keySet()) {
                Double noise = envMaskingNoiseDb(f);
                if (noise != null) {
                    maskedNoise.put(f, noise);
                }
            }
        }
        resultDevice = last.deviceConditions;
        resultDate = last.date;
        resultInstructions = last.instructions;
        envCheckContainer.setVisibility(View.GONE);
        applyResults();
        // 上次離開時停在示範模式(單詞練習正在用示範聽損)，回來時維持示範，畫面才跟單詞練習一致
        if (UserProfiles.prefs(this, UserProfiles.MAIN_PREFS).getBoolean(PREF_DEMO_IN_PRACTICE, false)) {
            demoMode = true;
            renderResults();
        }
        return true;
    }

    /** 測試完成時記下這次結果，下次進入直接顯示。 */
    private void saveLastResult() {
        if (Freq_db.isEmpty() || resultDevice == null) {
            return;
        }
        LastHearingTest last = new LastHearingTest();
        last.thresholds.putAll(Freq_db);
        last.deviceConditions = resultDevice;
        if (lastEnvResult != null) {
            last.envOverallDb = lastEnvResult.overallDb;
            last.envBandDb = lastEnvResult.bandDb;
        }
        last.maskedNoiseDb = new HashMap<>(maskedNoise);
        last.date = resultDate;
        last.instructions = resultInstructions;
        last.save(this);
    }

    // ===================== 頻率選擇 =====================

    /** 六個頻率按鈕直接帶入頻率；選到的頻率顯示在下方的「目前頻率值」。 */
    private void onFrequencyChosen(int freq) {
        Freq = freq;
        frequencyChosen = true;
        // 滑桿量測到一半換頻率：停止播放、不記錄，回到小聲區重新開始
        stopSliderTone();
        if (!freqSelected[Freq]) {
            if (AudioFreqIsPlay) {
                soundPool.stop(soundID);
            }
            AudioFreqIsPlay = false;
            int position = TEST_ORDER.length - untestedCount() + 1;
            hz_TV.setText(PolyphoneText.withLvReading(this, "第 " + position + "/" + TEST_ORDER.length + " 個：" + Freq + " Hz"));
            refreshFrequencyButtons();
        } else {
            Toast.makeText(this, Freq + "Hz已經測過了，請選擇其他沒有測過的頻率。", Toast.LENGTH_SHORT).show();
        }
        updateMeasureUi(); // 「開始」能不能按跟選到的頻率有關(stopSliderTone 在閒置時不會更新)
    }

    /** 還沒選頻率就按開始時提醒(Freq 初始值不是有效的測試頻率)。 */
    private boolean requireFrequencyChosen() {
        if (!frequencyChosen) {
            Toast.makeText(this, "請先選擇要測試的頻率", Toast.LENGTH_SHORT).show();
        }
        return frequencyChosen;
    }

    // ===================== 測試音量鎖定 =====================

    /**
     * 把媒體音量設成固定值。量到的聽閾會跟著媒體音量變，音量不固定的話每次結果無法互相比較；
     * 進入畫面與每次開始播放前都會呼叫一次(使用者可能從通知列改了音量)。
     */
    private void lockTestVolume() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) {
            return;
        }
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int current = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (savedMusicVolume < 0) {
            savedMusicVolume = current;
        }
        testVolumeIndex = (int) Math.round(max * (HeadphoneDetector.isHeadphoneConnected(this)
                ? TEST_VOLUME_FRACTION_HEADPHONE : TEST_VOLUME_FRACTION_SPEAKER));
        testVolumeMax = max;
        if (current != testVolumeIndex) {
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, testVolumeIndex, 0);
            } catch (SecurityException e) {
                // 勿擾模式下系統可能不允許改音量；記下實際音量，結果頁會照實顯示
                testVolumeIndex = current;
                Log.w("PureTone", "無法固定媒體音量", e);
            }
        }
    }

    /** 離開畫面時把媒體音量還原成使用者原本的設定。 */
    private void restoreUserVolume() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null || savedMusicVolume < 0) {
            return;
        }
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, savedMusicVolume, 0);
        } catch (SecurityException e) {
            Log.w("PureTone", "無法還原媒體音量", e);
        }
        savedMusicVolume = -1;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            Toast.makeText(this, "測試中音量是固定的，不能調整", Toast.LENGTH_SHORT).show();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        lockTestVolume();
    }

    /** 設備條件：音量與輸出裝置。基準只對相同的設備條件有效。 */
    private String describeDevice() {
        return "媒體音量 " + testVolumeIndex + "/" + testVolumeMax
                + "｜輸出：" + HeadphoneDetector.describeOutput(this);
    }

    /** 結果頁顯示的這筆結果是用哪個設備條件量的(重新顯示上次結果時，不一定是現在連接的耳機)。 */
    private String resultDevice() {
        return resultDevice != null ? resultDevice : describeDevice();
    }

    private String instructionsText() {
        return resultInstructions != null ? resultInstructions : (resultDevice == null ? INSTRUCTIONS : "說明舊版");
    }

    /** 這次測試的條件：音量、輸出裝置、環境噪音。換了任何一項，量到的聽閾就不能直接比較。 */
    private String describeTestConditions() {
        if (lastEnvResult == null) {
            return resultDevice() + "｜" + instructionsText() + "｜環境 未偵測";
        }
        // 低頻(250、500Hz)的頻段噪音也記下來，用來對照低頻聽閾偏高的情況(BAND_CENTERS 的第 1、2 個)
        return resultDevice() + "｜" + instructionsText() + String.format(Locale.US, "｜環境 %.0f dBFS（250Hz %.0f、500Hz %.0f）",
                lastEnvResult.overallDb, lastEnvResult.bandDb[1], lastEnvResult.bandDb[2]);
    }

    // ===================== 聽閾量測：二分法粗估 + 滑軌微調 =====================

    /** 開始播放斷續純音，音量跟著 sliderTargetDb 走(上升有速度限制)。 */
    private void startTone() {
        if (sliderPlaying) {
            return;
        }
        sliderPlayedDb = sliderTargetDb;
        sliderPlaying = true;
        final double toneHz = Freq;
        sliderThread = new Thread(new Runnable() {
            @Override
            public void run() {
                int minBuffer = AudioTrack.getMinBufferSize(sampleRate,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                AudioTrack track = new AudioTrack(AudioManager.STREAM_MUSIC,
                        sampleRate, AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, minBuffer, AudioTrack.MODE_STREAM);
                track.play();
                short[] buffer = new short[sampleRate / 100]; // 每次寫 10ms，滑桿變化才跟得上
                double phase = 0;
                double phaseStep = 2 * Math.PI * toneHz / sampleRate;
                // 斷續音(響 0.5 秒、停 0.3 秒)比連續音容易分辨；頭尾各 20ms 淡入淡出避免爆音
                int periodSamples = (int) (0.8 * sampleRate);
                int onSamples = (int) (0.5 * sampleRate);
                int rampSamples = (int) (0.02 * sampleRate);
                double risePerSample = SLIDER_RISE_DB_PER_SEC / sampleRate;
                double fallPerSample = SLIDER_FALL_DB_PER_SEC / sampleRate;
                double playedDb = sliderPlayedDb;
                long sampleIndex = 0;
                while (sliderPlaying) {
                    for (int i = 0; i < buffer.length; i++) {
                        double target = sliderTargetDb;
                        if (playedDb < target) {
                            playedDb = Math.min(target, playedDb + risePerSample);
                        } else if (playedDb > target) {
                            playedDb = Math.max(target, playedDb - fallPerSample);
                        }
                        int pos = (int) (sampleIndex % periodSamples);
                        double envelope;
                        if (pos < rampSamples) {
                            envelope = 0.5 * (1 - Math.cos(Math.PI * pos / rampSamples));
                        } else if (pos < onSamples - rampSamples) {
                            envelope = 1;
                        } else if (pos < onSamples) {
                            envelope = 0.5 * (1 + Math.cos(Math.PI * (pos - (onSamples - rampSamples)) / rampSamples));
                        } else {
                            envelope = 0;
                        }
                        double toneAmplitude = Math.min(1.0, TONE_REFERENCE_AMPLITUDE * Math.pow(10, playedDb / 20.0));
                        buffer[i] = (short) (Math.sin(phase) * toneAmplitude * envelope * 32767);
                        phase += phaseStep;
                        if (phase > 2 * Math.PI) {
                            phase -= 2 * Math.PI;
                        }
                        sampleIndex++;
                    }
                    sliderPlayedDb = playedDb;
                    track.write(buffer, 0, buffer.length);
                }
                track.stop();
                track.release();
            }
        });
        sliderThread.start();
    }

    /** 停止播放(不記錄結果)並回到尚未開始的狀態。沒有在播放時呼叫也沒關係。 */
    private void stopSliderTone() {
        if (!sliderPlaying && phase == PHASE_IDLE) {
            return;
        }
        sliderPlaying = false;
        sliderThread = null;
        phase = PHASE_IDLE;
        updateMeasureUi();
    }

    /**
     * 估計這個頻率大概會在多少 dB 聽到，當作二分法的起測點，省掉從頭找的步驟。
     * 這副耳機有校正檔時：校正值 + 這次已量頻率與校正值的平均差距(同一個人各頻率的差距通常接近)。
     * 沒有校正檔時：用這次已經量過、頻率最接近的結果。都沒有就回傳 null。
     */
    private Integer expectedThreshold(int freq) {
        HearingBaseline.Data data = HearingBaseline.forConditions(this, describeDevice());
        if (!data.runs.isEmpty()) {
            Map<Integer, Integer> base = HearingBaseline.medians(data);
            Integer baseAtFreq = base.get(freq);
            if (baseAtFreq != null) {
                double offsetSum = 0;
                int n = 0;
                for (Map.Entry<Integer, Integer> e : Freq_db.entrySet()) {
                    Integer b = base.get(e.getKey());
                    if (b != null && e.getKey() != freq) {
                        offsetSum += e.getValue() - b;
                        n++;
                    }
                }
                return (int) Math.round(baseAtFreq + (n > 0 ? offsetSum / n : 0));
            }
        }
        Integer nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Map.Entry<Integer, Integer> e : Freq_db.entrySet()) {
            double distance = Math.abs(Math.log(e.getKey() / (double) freq));
            if (e.getKey() != freq && distance < nearestDistance) {
                nearestDistance = distance;
                nearest = e.getValue();
            }
        }
        return nearest;
    }

    /** 按「開始」：從二分法粗估開始量這個頻率。 */
    private void startMeasurement() {
        if (phase != PHASE_IDLE || !requireFrequencyChosen()) {
            return;
        }
        lockTestVolume();
        coarseLo = 0;
        coarseHi = MAX_TONE_DB;
        coarseHiConfirmed = false;
        coarseProbes = 0;
        answerCount = 0;
        coarseExpected = expectedThreshold(Freq);
        phase = PHASE_COARSE;
        sliderTargetDb = 0;
        startTone();
        // 有預估值時從略高於預估的音量起測(多半聽得到，接著往下 10dB 確認就能結束)
        presentProbe(coarseExpected != null
                ? Math.max(COARSE_RESOLUTION_DB, Math.min(MAX_TONE_DB - COARSE_RESOLUTION_DB, coarseExpected + 5))
                : COARSE_DEFAULT_START_DB);
    }

    private void presentProbe(int db) {
        probeDb = db;
        sliderTargetDb = db;
        probeStartMs = android.os.SystemClock.elapsedRealtime();
        coarseProbes++;
        updateMeasureUi();
    }

    /** 「聽不到」必須在聲音已經到達目標音量、且至少聽過一個完整斷續音之後才算數。 */
    private boolean listenedLongEnough() {
        if (sliderPlayedDb < sliderTargetDb - 0.5
                || android.os.SystemClock.elapsedRealtime() - probeStartMs < MIN_LISTEN_MS) {
            Toast.makeText(this, "再聽一下，確定聽不到再按", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private void onHeardPressed() {
        if (phase == PHASE_COARSE) {
            answerCount++;
            coarseHi = probeDb;
            coarseHiConfirmed = true;
            lastAnswerHeard = true;
            nextCoarseStep();
        } else if (phase == PHASE_FINE) {
            confirmFine();
        }
    }

    private void onNotHeardPressed() {
        if (phase == PHASE_COARSE) {
            if (!listenedLongEnough()) {
                return;
            }
            answerCount++;
            if (probeDb >= MAX_TONE_DB) {
                recordThreshold(MAX_TONE_DB, true);
                return;
            }
            coarseLo = probeDb;
            lastAnswerHeard = false;
            nextCoarseStep();
        } else if (phase == PHASE_FINE) {
            // 滑軌拉到最右邊還是聽不到：粗估時的「聽到了」可能是誤按，從這裡往更大聲重新粗估
            if (!listenedLongEnough()) {
                return;
            }
            int fineMaxDb = fineMinDb + levelSeekBar.getMax();
            if (fineMaxDb >= MAX_TONE_DB) {
                recordThreshold(MAX_TONE_DB, true);
                return;
            }
            coarseLo = fineMaxDb;
            coarseHi = MAX_TONE_DB;
            coarseHiConfirmed = false;
            coarseExpected = null;
            phase = PHASE_COARSE;
            nextCoarseStep();
        }
    }

    /** 二分法：依目前「聽不到(coarseLo)」與「聽得到(coarseHi)」的界線決定下一個測試音量，夠接近就進入微調。 */
    private void nextCoarseStep() {
        boolean closeEnough = coarseHi - coarseLo <= COARSE_RESOLUTION_DB;
        if (closeEnough && coarseHiConfirmed) {
            startFine(coarseHi);
            return;
        }
        int next;
        if (closeEnough) {
            // 只剩最大聲還沒確認過
            next = MAX_TONE_DB;
        } else if (coarseExpected != null && coarseProbes < 2) {
            // 起測點附近先往上/往下一格試，預估準的話兩題就能結束
            next = lastAnswerHeard ? coarseHi - COARSE_RESOLUTION_DB : coarseLo + COARSE_RESOLUTION_DB;
        } else {
            next = (coarseLo + coarseHi) / 2;
        }
        presentProbe(next);
    }

    private void startFine(int centerDb) {
        phase = PHASE_FINE;
        setFineWindow(centerDb);
    }

    /** 微調滑軌的範圍設成 centerDb 上下各 FINE_RANGE_DB，滑軌回到最左邊(範圍內最小聲)。 */
    private void setFineWindow(int centerDb) {
        fineMinDb = Math.max(0, centerDb - FINE_RANGE_DB);
        int fineMaxDb = Math.min(MAX_TONE_DB, centerDb + FINE_RANGE_DB);
        levelSeekBar.setMax(fineMaxDb - fineMinDb);
        levelSeekBar.setProgress(0);
        sliderTargetDb = fineMinDb;
        probeStartMs = android.os.SystemClock.elapsedRealtime();
        updateMeasureUi();
    }

    private void confirmFine() {
        if (levelSeekBar.getProgress() == 0 && fineMinDb > 0) {
            // 滑軌在最小聲就聽得到，真正的聽閾還在更小聲的地方：範圍往下移，避免把聽閾記得偏高
            setFineWindow(fineMinDb);
            Toast.makeText(this, "最小聲也聽得到，再往小聲一點找", Toast.LENGTH_SHORT).show();
            return;
        }
        // 記錄「實際播放出來」的音量而不是滑軌位置：聲音還在往上追的時候按下，才不會記得比聽到的大聲
        recordThreshold((int) Math.round(sliderPlayedDb), false);
    }

    /**
     * 開始測試前的作答說明。校正與測試必須用同一個判斷標準，相減出來的聽損才有意義；
     * 低頻測試音聽起來像嗡嗡聲、不像「嗶」，容易被當成沒聽到，所以特別說明，並教使用者用「一響一停的節奏」辨認測試音。
     */
    private void showAnswerInstructions() {
        androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("怎麼回答")
                .setMessage("1. 聽到「一點點」聲音就按「聽到了」，不用等到很清楚。\n\n"
                        + "2. 低的聲音聽起來像「嗡嗡」，也算聽到！\n\n"
                        + "3. 測試的聲音會一響一停。跟著節奏出現的就是，一直持續的聲音不是。\n\n"
                        + "4. 沒聽到就按「聽不到」，聽不到是正常的。")
                .setPositiveButton("我知道了", null)
                .show();
        colorDialogButtons(dialog);
    }

    private void updateMeasureUi() {
        sliderRow.setVisibility(phase == PHASE_FINE ? View.VISIBLE : View.INVISIBLE);
        // 全部測完就不能再按「開始」(只剩「完成」)
        btnSliderStart.setEnabled(phase == PHASE_IDLE && (frequencyChosen && !freqSelected[Freq]));
        btnSliderHeard.setEnabled(phase != PHASE_IDLE);
        btnSliderHeard.setText(phase == PHASE_FINE ? "確定" : "聽到了");
        btnSliderNotHeard.setEnabled(phase == PHASE_COARSE
                || (phase == PHASE_FINE && levelSeekBar.getProgress() >= levelSeekBar.getMax()));
        // 判斷標準一律是「剛好聽到」(臨床聽閾的定義)：等到很清楚才按，低頻會量高 40 dB 以上(10/19 實測)
        if (phase == PHASE_COARSE) {
            tvSliderSegment.setText("第 1 步（第 " + coarseProbes + " 題）\n聽到一點點就按「聽到了」，嗡嗡聲也算\n沒聽到就按「聽不到」");
        } else if (phase == PHASE_FINE) {
            tvSliderSegment.setText("第 2 步：往右拉到「剛好」聽得到就停\n不用等到很清楚，再按「確定」");
        } else {
            String output = HeadphoneDetector.describeOutput(this);
            tvSliderSegment.setText("按「開始」，聽到聲音就按「聽到了」\n聲音從" + output + "播放"
                    + (HeadphoneDetector.SPEAKER.equals(output) ? "（建議戴耳機）" : ""));
        }
    }

    private void recordThreshold(int thresholdDb, boolean reachedLimit) {
        if (phase == PHASE_IDLE) {
            return;
        }
        freqSelected[Freq] = true;
        Freq_db.put(Freq, thresholdDb);
        Double noise = envMaskingNoiseDb(Freq);
        if (noise != null) {
            maskedNoise.put(Freq, noise);
        } else {
            maskedNoise.remove(Freq);
        }
        Log.d("PureTone", "量測 " + Freq + "Hz = " + thresholdDb + "dB，粗估 " + answerCount + " 題"
                + "，起測預估 " + coarseExpected + (reachedLimit ? "（已達上限仍聽不到）" : ""));
        stopSliderTone();
        int done = Freq;
        refreshFrequencyButtons();
        int next = nextFrequencyAfter(done);
        String head = reachedLimit ? done + " Hz 已經是最大聲，先記錄下來。" : done + " Hz 完成！";
        if (next > 0) {
            // 自動帶到下一個頻率，使用者只要按「開始」，不用自己挑
            onFrequencyChosen(next);
            Toast.makeText(this, head + "接著測 " + next + " Hz，按「開始」", Toast.LENGTH_SHORT).show();
        } else {
            tvSliderSegment.setText("全部測完了！\n按下方「完成」看結果");
            Toast.makeText(this, head + "全部測完了，按「完成」看結果", Toast.LENGTH_LONG).show();
        }
    }

    /** 測試順序：先 1k(最容易聽)，往高頻，再回頭測低頻(臨床純音聽力檢查的習慣順序)。 */
    private static final int[] TEST_ORDER = {1000, 2000, 4000, 8000, 500, 250};

    /** 下一個還沒測的頻率；全部測完回傳 −1。 */
    private int nextUntestedFrequency() {
        for (int f : TEST_ORDER) {
            if (!freqSelected[f]) {
                return f;
            }
        }
        return -1;
    }

    private static final int[] ASCENDING = {250, 500, 1000, 2000, 4000, 8000};

    /**
     * 測完一個頻率後接著測哪個：先往上找最近還沒測的，上面都測完了再往下找最近的。
     * 照預設順序是 1k→2k→4k→8k→500→250；自己先挑 250 的話接 500，不會跳去 1k(11/04 實機)。
     */
    private int nextFrequencyAfter(int done) {
        for (int f : ASCENDING) {
            if (f > done && !freqSelected[f]) {
                return f;
            }
        }
        for (int i = ASCENDING.length - 1; i >= 0; i--) {
            if (ASCENDING[i] < done && !freqSelected[ASCENDING[i]]) {
                return ASCENDING[i];
            }
        }
        return -1;
    }

    private int untestedCount() {
        int n = 0;
        for (int f : TEST_ORDER) {
            if (!freqSelected[f]) {
                n++;
            }
        }
        return n;
    }

    /** 頻率按鈕：測完的打勾，正在測的反白，一眼看出還剩哪些。 */
    private void refreshFrequencyButtons() {
        Button[] buttons = {hz_250, hz_500, hz_1k, hz_2k, hz_4k, hz_8k};
        int[] freqs = {250, 500, 1000, 2000, 4000, 8000};
        for (int i = 0; i < buttons.length; i++) {
            buttons[i].setAllCaps(false);
            buttons[i].setSingleLine(true); // 「✓ 250 Hz」不換行
            String label = freqs[i] >= 1000 ? (freqs[i] / 1000) + "k Hz" : freqs[i] + " Hz";
            buttons[i].setText(freqSelected[freqs[i]] ? "✓ " + label : label);
            buttons[i].setAlpha(freqSelected[freqs[i]] ? 0.55f : 1f);
            buttons[i].setTypeface(null, frequencyChosen && Freq == freqs[i]
                    ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
    }

    /** 進入測試畫面時：更新按鈕並自動選好第一個要測的頻率。 */
    private void enterTestScreen() {
        refreshFrequencyButtons();
        // 重測(重新測試、安靜時重測低頻)從最低的 250 Hz 往上測(11/04 使用者要求)；第一次測還是從 1k 開始
        int next = retesting ? nextFrequencyAfter(0) : nextUntestedFrequency();
        if (next > 0) {
            onFrequencyChosen(next);
        }
    }

    // ===================== 耳機校正 =====================

    /**
     * 把量到的原始聽閾換成「比正常聽力差多少 dB」(減掉目前耳機的校正值)。
     * 目前耳機(含測試音量)沒有校正檔時不補償：未校正的值混了耳機本身的頻率響應(實測可多出 +37 dB 的假聽損)，
     * 對聽損者會造成過度補償。校正值沒量過或耳機在該頻率無法測量的頻率也不納入。
     */
    private Map<Integer, Integer> correctedThresholds() {
        baselineData = HearingBaseline.forConditions(this, resultDevice());
        baselineInUse = baselineData.runs.isEmpty() ? null : HearingBaseline.medians(baselineData);
        Map<Integer, Integer> corrected = new HashMap<>();
        estimatedLoss.clear();
        if (baselineInUse == null) {
            return corrected;
        }
        Map<Integer, Integer> masked = new HashMap<>();
        for (Map.Entry<Integer, Integer> entry : Freq_db.entrySet()) {
            Integer base = baselineInUse.get(entry.getKey());
            if (base != null && base < HearingBaseline.UNMEASURABLE_DB) {
                int value = Math.max(0, entry.getValue() - base);
                if (maskingNoiseDb(entry.getKey()) != null) {
                    masked.put(entry.getKey(), value);
                } else {
                    corrected.put(entry.getKey(), value);
                }
            }
        }
        // 低頻可能被環境噪音蓋過、量到的值偏高：用保守估計值補償(只會少補、不會補過頭)
        Map<Integer, Integer> unmasked = new HashMap<>(corrected);
        for (Map.Entry<Integer, Integer> entry : masked.entrySet()) {
            Integer estimate = NoiseMaskedEstimate.estimate(entry.getValue(), entry.getKey(), unmasked);
            if (estimate != null) {
                corrected.put(entry.getKey(), estimate);
                estimatedLoss.put(entry.getKey(), estimate);
            }
        }
        return corrected;
    }

    /** 這個頻率量測當下是否被環境噪音蓋過；是的話回傳當時的噪音量(dBFS)，否則 null。 */
    private Double maskingNoiseDb(int freq) {
        return maskedNoise.get(freq);
    }

    /**
     * 目前這次環境檢測量到的該頻段噪音(dBFS)；只有低頻(≤ NOISE_MASKING_MAX_FREQ)且噪音不算安靜時才回傳，否則 null。
     * 入耳式耳機對低頻隔音差，環境低頻噪音會蓋過小聲的測試音，聽閾被量高(實測同條件下 250Hz 高出約 25 dB)；
     * 1k 以上耳機隔音夠，同樣的噪音量實測不受影響，所以不標記。
     */
    private Double envMaskingNoiseDb(int freq) {
        if (lastEnvResult == null || freq > NOISE_MASKING_MAX_FREQ) {
            return null;
        }
        for (int b = 0; b < NoiseMeter.BAND_CENTERS.length; b++) {
            if (NoiseMeter.BAND_CENTERS[b] == freq) {
                double db = lastEnvResult.bandDb[b];
                return db >= NoiseMeter.BAND_QUIET_MAX_DB ? db : null;
            }
        }
        return null;
    }

    /** 依目前的量測結果與基準算出聽損，再依選用的公式算補償曲線並顯示結果畫面。 */
    private void applyResults() {
        lastCorrected = correctedThresholds();
        demoMode = false;
        saveLastResult();
        renderResults();
    }

    /** 各測試頻率的增益 → 513 個頻率點的增益曲線；沒有任何頻率時是全 0(不補償)。 */
    private double[] gainCurve(Map<Integer, Double> gains) {
        if (gains.isEmpty()) {
            return new double[1024 / 2 + 1];
        }
        Map<Integer, Integer> rounded = new HashMap<>();
        for (Map.Entry<Integer, Double> e : gains.entrySet()) {
            rounded.put(e.getKey(), (int) Math.round(e.getValue()));
        }
        return Interpolation(1024, rounded);
    }

    static Map<Integer, Integer> demoHearingLoss() {
        Map<Integer, Integer> loss = new HashMap<>();
        for (int[] p : DEMO_HEARING_LOSS) {
            loss.put(p[0], p[1]);
        }
        return loss;
    }

    /**
     * 用目前的聽損(或示範聽損)算出三種公式的增益，更新圖表與清單，並存成單詞練習要用的補償曲線。
     * 示範模式時存的是示範聽損的曲線(展示用：聽力正常的人也能在單詞練習聽出補償效果)，
     * 按「回到我的結果」就換回實測的曲線；示範狀態會記住，單詞練習播放時會提示正在示範。
     */
    private void renderResults() {
        Map<Integer, Integer> loss = demoMode ? demoHearingLoss() : lastCorrected;
        CompensationFormula[] all = CompensationFormula.values();
        double[][] curves = new double[all.length][];
        String[] labels = new String[all.length];
        for (int i = 0; i < all.length; i++) {
            curves[i] = gainCurve(all[i].gains(loss));
            labels[i] = all[i].label;
        }
        // 微調只加在選用的公式上，另外兩條虛線維持公式原值，方便對照
        Map<Integer, Double> selectedGains = adjustedGains(formula.gains(loss));
        lastSelectedGains = selectedGains;
        stopPreview(); // 公式、微調或示範模式改變後，正在播的試聽已不是目前的設定
        curves[formula.ordinal()] = gainCurve(selectedGains);
        gain_curve = curves[formula.ordinal()];
        demoInPractice = demoMode;
        SharedPreferences.Editor editor = UserProfiles.prefs(this, UserProfiles.MAIN_PREFS).edit();
        editor.putString("gaincurve", gson.toJson(gain_curve));
        editor.putBoolean(PREF_DEMO_IN_PRACTICE, demoMode);
        editor.apply();
        btnFormulaCurrent.setEnabled(formula != CompensationFormula.CURRENT);
        btnFormulaHalf.setEnabled(formula != CompensationFormula.HALF_GAIN);
        btnFormulaNal.setEnabled(formula != CompensationFormula.NAL_R);
        btnDemoLoss.setText(demoMode ? "回到我的結果" : "示範：模擬聽損");
        gainChartView.setCurves(curves, labels, formula.ordinal(), project_sr, 1024);
        audiogramView.setCompensationThresholdVisible(formula == CompensationFormula.CURRENT);
        // 沒有校正時沒有「比正常差幾 dB」可畫：改畫原始數值(結果頁提示會說明僅供參考)，不要留一張空白的圖
        audiogramView.setThresholds(!demoMode && baselineInUse == null ? Freq_db : loss);
        audiogramView.setEstimated(demoMode ? java.util.Collections.<Integer>emptySet() : estimatedLoss.keySet());
        showResults(loss, selectedGains);
    }

    // ===================== 頻段試聽(補償前／補償後) =====================

    /**
     * 播放某個頻段的窄頻噪音：補償前 1 秒 → 停 0.5 秒 → 補償後 1 秒。
     * 補償前 = 這副耳機在該頻段的校正值 + PREVIEW_ABOVE_CALIBRATION_DB(約正常聽力聽小聲說話)，沒有校正時用 PREVIEW_DEFAULT_DB；
     * 補償後 = 補償前 + 該頻段目前的總增益(公式建議值 ± 微調，0~+40 dB)，最高 MAX_TONE_DB(跟純音測試上限相同)。
     * 窄頻噪音的音量固定，WDRC 不會動作，所以試聽的是固定增益。
     */
    private void startPreview(final int band) {
        stopPreview();
        final int[] freqs = PREVIEW_BAND_FREQS[band];
        double gainSum = 0, calSum = 0;
        int gainCount = 0, calCount = 0;
        for (int f : freqs) {
            Double g = lastSelectedGains.get(f);
            if (g != null) {
                gainSum += g;
                gainCount++;
            }
            Integer cal = baselineInUse != null ? baselineInUse.get(f) : null;
            if (cal != null && cal < HearingBaseline.UNMEASURABLE_DB) {
                calSum += cal;
                calCount++;
            }
        }
        final double gain = gainCount > 0 ? gainSum / gainCount : 0;
        final double beforeDb = Math.min(MAX_TONE_DB,
                calCount > 0 ? calSum / calCount + PREVIEW_ABOVE_CALIBRATION_DB : PREVIEW_DEFAULT_DB);
        final double afterDb = Math.min(MAX_TONE_DB, beforeDb + gain);
        final String bandName = PREVIEW_BAND_NAMES[band];
        Log.d("Preview", String.format(Locale.US, "%s 補償前 %.0f dB、補償後 %.0f dB（增益 %+.0f）%s",
                bandName, beforeDb, afterDb, gain, demoMode ? "｜示範" : ""));

        previewPlaying = true;
        final int myGeneration = ++previewGeneration;
        final int sr = sampleRate;
        previewThread = new Thread(new Runnable() {
            @Override
            public void run() {
                double[] before = BandNoise.generate(freqs[0], freqs[1], sr, 1.0,
                        TONE_REFERENCE_AMPLITUDE * Math.pow(10, beforeDb / 20) / Math.sqrt(2), 0.99, 0.05);
                double[] after = BandNoise.generate(freqs[0], freqs[1], sr, 1.0,
                        TONE_REFERENCE_AMPLITUDE * Math.pow(10, afterDb / 20) / Math.sqrt(2), 0.99, 0.05);
                int gap = sr / 2;
                short[] pcm = new short[before.length + gap + after.length];
                for (int i = 0; i < before.length; i++) {
                    pcm[i] = (short) (before[i] * 32767);
                }
                for (int i = 0; i < after.length; i++) {
                    pcm[before.length + gap + i] = (short) (after[i] * 32767);
                }
                int afterStart = before.length + gap;
                int minBuffer = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                AudioTrack track = new AudioTrack(AudioManager.STREAM_MUSIC, sr, AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, minBuffer, AudioTrack.MODE_STREAM);
                track.play();
                showPreviewStatus(String.format(Locale.US, "%s 播放中：補償前（%.0f dB）", bandName, beforeDb));
                int chunk = sr / 100;
                boolean afterShown = false;
                for (int pos = 0; pos < pcm.length && previewPlaying && previewGeneration == myGeneration; pos += chunk) {
                    if (!afterShown && pos >= afterStart) {
                        afterShown = true;
                        showPreviewStatus(String.format(Locale.US, "%s 播放中：補償後（%.0f dB，增益 %+.0f）%s", bandName,
                                afterDb, gain, demoMode ? "\n示範模式：補償後是給聽損者的音量，聽力正常的人會覺得偏大聲" : ""));
                    }
                    track.write(pcm, pos, Math.min(chunk, pcm.length - pos));
                }
                track.stop();
                track.release();
                if (previewPlaying && previewGeneration == myGeneration) {
                    previewPlaying = false;
                    showPreviewStatus(PREVIEW_IDLE_TEXT);
                }
            }
        });
        previewThread.start();
    }

    private void stopPreview() {
        if (!previewPlaying) {
            return;
        }
        previewPlaying = false;
        previewThread = null;
        showPreviewStatus(PREVIEW_IDLE_TEXT);
    }

    private void showPreviewStatus(final String text) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (tvPreviewStatus != null) {
                    tvPreviewStatus.setText(text);
                }
            }
        });
    }

    /** 0 = 低頻(≤500Hz)、1 = 中頻(≤2kHz)、2 = 高頻。 */
    private static int adjustBand(int freq) {
        return freq <= 500 ? 0 : freq <= 2000 ? 1 : 2;
    }

    /** 公式增益加上該頻段的微調，再限制在 0 ~ 上限。 */
    private Map<Integer, Double> adjustedGains(Map<Integer, Double> gains) {
        Map<Integer, Double> result = new HashMap<>();
        for (Map.Entry<Integer, Double> e : gains.entrySet()) {
            // 下限是 −ADJUST_RANGE_DB 而不是 0：建議值為 0 的頻段(例如聽力正常、低頻)往下微調時才有作用，代表比原音小聲
            double g = e.getValue() + gainAdjust[adjustBand(e.getKey())];
            result.put(e.getKey(), Math.min(MAX_COMPENSATION_GAIN_DB, Math.max(-ADJUST_RANGE_DB, g)));
        }
        return result;
    }

    private void saveGainAdjust() {
        SharedPreferences.Editor editor = UserProfiles.prefs(this, UserProfiles.MAIN_PREFS).edit();
        for (int i = 0; i < 3; i++) {
            editor.putInt(PREF_ADJUST[i], gainAdjust[i]);
        }
        editor.apply();
    }

    private static String adjustText(int adjust) {
        return (adjust > 0 ? "+" : "") + adjust + " dB";
    }

    private String gainText(int freq, Double gain) {
        int g = (int) Math.round(gain);
        int adjust = gainAdjust[adjustBand(freq)];
        String adjustNote = adjust != 0 ? "，含微調 " + adjustText(adjust) : "";
        if (g > 0) {
            return "（補償 +" + g + " dB" + adjustNote + (g >= MAX_COMPENSATION_GAIN_DB ? "，已達上限" : "") + "）";
        }
        if (g < 0) {
            return "（調小 " + g + " dB" + adjustNote + "）";
        }
        return "（不需補償" + adjustNote + "）";
    }

    private static List<Map.Entry<Integer, Integer>> sortedByFrequency(Map<Integer, Integer> map) {
        List<Map.Entry<Integer, Integer>> sorted = new ArrayList<>(map.entrySet());
        Collections.sort(sorted, new Comparator<Map.Entry<Integer, Integer>>() {
            @Override
            public int compare(Map.Entry<Integer, Integer> a, Map.Entry<Integer, Integer> b) {
                return a.getKey().compareTo(b.getKey());
            }
        });
        return sorted;
    }

    /** 長按結果頁標題開啟：耳機管理。列出已校正的耳機、校正目前的耳機、刪除校正檔。給聽力正常的大人(開發者、治療師)用。 */
    private void showBaselineDialog() {
        final String current = describeDevice();
        final Map<String, HearingBaseline.Data> all = HearingBaseline.loadAll(this);
        StringBuilder message = new StringBuilder();
        HearingBaseline.Data mine = all.get(current);
        message.append("目前耳機：").append(HearingBaseline.nameFromConditions(current))
                .append(mine == null || mine.runs.isEmpty() ? "（尚未校正）" : "（已校正）").append("\n");
        message.append("\n已校正的耳機：");
        if (all.isEmpty()) {
            message.append("無");
        }
        for (HearingBaseline.Data d : all.values()) {
            message.append("\n").append(d.conditions.equals(current) ? "● " : "○ ").append(d.name)
                    .append("｜").append(d.runs.size()).append(" 次｜").append(d.updated != null ? d.updated : "—")
                    .append("｜").append(d.instructions != null ? d.instructions : "說明未記錄")
                    .append("\n　");
            for (Map.Entry<Integer, Integer> e : sortedByFrequency(HearingBaseline.medians(d))) {
                message.append(e.getKey() >= 1000 ? (e.getKey() / 1000) + "k " : e.getKey() + " ").append(e.getValue()).append("　");
            }
        }
        message.append("\n\n校正方式：由聽力正常的人，在安靜環境戴上這副耳機，量完 6 個頻率共 ")
                .append(HearingBaseline.RUNS_PER_CALIBRATION).append(" 次，取中間值。");
        androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("耳機校正")
                .setMessage(message.toString())
                .setPositiveButton(mine == null || mine.runs.isEmpty() ? "校正目前耳機" : "重新校正目前耳機",
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface dialog, int which) {
                                startCalibration();
                            }
                        })
                .setNegativeButton("刪除校正檔", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        showDeleteCalibrationDialog(all);
                    }
                })
                .setNeutralButton("關閉", null)
                .show();
        colorDialogButtons(dialog);
    }

    // 對話框按鈕預設是主題的淺黃色，在白底上幾乎看不見，改成深棕色
    private static void colorDialogButtons(androidx.appcompat.app.AlertDialog dialog) {
        int buttonColor = android.graphics.Color.parseColor("#5D4037");
        for (int which : new int[]{android.content.DialogInterface.BUTTON_POSITIVE,
                android.content.DialogInterface.BUTTON_NEGATIVE, android.content.DialogInterface.BUTTON_NEUTRAL}) {
            Button b = dialog.getButton(which);
            if (b != null) {
                b.setTextColor(buttonColor);
            }
        }
    }

    private void showDeleteCalibrationDialog(Map<String, HearingBaseline.Data> all) {
        if (all.isEmpty()) {
            Toast.makeText(this, "目前沒有校正檔", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<String> keys = new ArrayList<>(all.keySet());
        String[] names = new String[keys.size()];
        for (int i = 0; i < keys.size(); i++) {
            HearingBaseline.Data d = all.get(keys.get(i));
            names[i] = d.name + "（" + d.runs.size() + " 次）";
        }
        androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("要刪除哪一副耳機的校正？")
                .setItems(names, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        HearingBaseline.delete(FreqLinearMapping.this, keys.get(which));
                        Toast.makeText(FreqLinearMapping.this, "已刪除", Toast.LENGTH_SHORT).show();
                        applyResults();
                    }
                })
                .setNeutralButton("取消", null)
                .show();
        colorDialogButtons(dialog);
    }

    /** 進入校正模式：清掉這副耳機的舊校正，接著連量 RUNS_PER_CALIBRATION 次，每次完成自動加入。 */
    private void startCalibration() {
        HearingBaseline.delete(this, describeDevice());
        calibrationRunsDone = 0;
        resetTest();
        Toast.makeText(this, "耳機校正 第 1/" + HearingBaseline.RUNS_PER_CALIBRATION
                + " 次：請量完 6 個頻率後按「完成」", Toast.LENGTH_LONG).show();
    }

    /** 校正模式中按下「完成」：檢查這次量測可不可以用，可以就加入校正檔，未滿次數就接著量下一次。 */
    private void onCalibrationRunFinished() {
        String problem = null;
        if (Freq_db.size() < 6) {
            problem = "校正需要量完 6 個頻率（目前 " + Freq_db.size() + " 個），這次不加入，請重新量一次。";
        } else if (maskingNoiseDb(250) != null || maskingNoiseDb(500) != null) {
            problem = "環境低頻噪音偏高，250、500Hz 可能量偏高，這次不加入。請換安靜的地方再量一次。";
        }
        if (problem != null) {
            showCalibrationStep(problem, true);
            return;
        }
        HearingBaseline.Data saved = HearingBaseline.addRun(this, Freq_db, describeDevice());
        calibrationRunsDone++;
        if (calibrationRunsDone < HearingBaseline.RUNS_PER_CALIBRATION) {
            showCalibrationStep("已完成第 " + calibrationRunsDone + "/" + HearingBaseline.RUNS_PER_CALIBRATION
                    + " 次。耳機不要拿下來、音量不要動，繼續量下一次。", true);
            return;
        }
        calibrationRunsDone = -1;
        Toast.makeText(this, saved.name + " 校正完成（" + saved.runs.size() + " 次）", Toast.LENGTH_LONG).show();
        applyResults();
    }

    private void showCalibrationStep(String message, boolean canContinue) {
        androidx.appcompat.app.AlertDialog.Builder builder = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("耳機校正")
                .setMessage(message)
                .setCancelable(false)
                .setNegativeButton("結束校正", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        // 已加入的次數會保留；未滿 3 次也可以先用，結果頁會顯示實際次數
                        calibrationRunsDone = -1;
                        applyResults();
                    }
                });
        if (canContinue) {
            builder.setPositiveButton("繼續量下一次", new android.content.DialogInterface.OnClickListener() {
                @Override
                public void onClick(android.content.DialogInterface dialog, int which) {
                    resetTest();
                    Toast.makeText(FreqLinearMapping.this, "耳機校正 第 " + (calibrationRunsDone + 1) + "/"
                            + HearingBaseline.RUNS_PER_CALIBRATION + " 次", Toast.LENGTH_LONG).show();
                }
            });
        }
        colorDialogButtons(builder.show());
    }

    // 顯示「各頻段 dB 值」結果畫面，取代原本的彈出視窗
    private void showResults(Map<Integer, Integer> corrected, Map<Integer, Double> gains) {
        StringBuilder sb = new StringBuilder();
        sb.append("補償公式：").append(formula.label);
        if (gainAdjust[0] != 0 || gainAdjust[1] != 0 || gainAdjust[2] != 0) {
            sb.append("（微調 低頻 ").append(adjustText(gainAdjust[0]))
                    .append("、中頻 ").append(adjustText(gainAdjust[1]))
                    .append("、高頻 ").append(adjustText(gainAdjust[2])).append("）");
        }
        sb.append("\n");
        if (wdrcEnabled) {
            sb.append("動態壓縮：開（下列為小聲時的增益，大聲的片段會少補）\n");
        }
        if (demoMode) {
            for (Map.Entry<Integer, Integer> entry : sortedByFrequency(corrected)) {
                sb.append(entry.getKey()).append(" Hz：聽損 ").append(entry.getValue()).append(" dB")
                        .append(gainText(entry.getKey(), gains.get(entry.getKey()))).append("\n");
            }
            btnLowRetest.setVisibility(View.GONE);
            showResultsPage(sb.toString(),
                    "【示範數據】模擬的高頻聽損，非實測。目前已套用到單詞練習（展示用），按「回到我的結果」恢復");
            return;
        }
        int maskedCount = 0;
        for (Map.Entry<Integer, Integer> entry : sortedByFrequency(Freq_db)) {
            int freq = entry.getKey();
            sb.append(freq).append(" Hz： ");
            Double noise = maskingNoiseDb(freq);
            if (noise != null) {
                maskedCount++;
            }
            if (noise != null && estimatedLoss.containsKey(freq)) {
                sb.append("量到 ").append(entry.getValue())
                        .append(String.format(Locale.US, "（環境低頻噪音 %.0f dBFS，可能偏高）→ 估計 ", noise))
                        .append(estimatedLoss.get(freq)).append(" dB（不超過較高頻的聽損，只會少補）")
                        .append(gainText(freq, gains.get(freq))).append("\n");
                continue;
            }
            if (noise != null && baselineInUse != null) {
                sb.append("量到 ").append(entry.getValue())
                        .append(String.format(Locale.US, "（環境低頻噪音 %.0f dBFS，可能偏高；沒有較高頻的結果可參考，不納入補償）\n", noise));
                continue;
            }
            if (baselineInUse == null) {
                sb.append(entry.getValue()).append(" dB（未校正，不納入補償）\n");
                continue;
            }
            Integer base = baselineInUse.get(freq);
            sb.append("量到 ").append(entry.getValue());
            if (base == null) {
                sb.append("（校正檔沒有這個頻率，不納入補償）\n");
                continue;
            }
            if (base >= HearingBaseline.UNMEASURABLE_DB) {
                sb.append("，校正值 ").append(base).append("（這副耳機量不到，不納入補償）\n");
                continue;
            }
            sb.append("，校正值 ").append(base).append(" → 相差 ").append(corrected.get(freq)).append(" dB");
            sb.append(gainText(freq, gains.get(freq))).append("\n");
        }
        String conditions = describeTestConditions();
        if (resultDate != null) {
            sb.append("\n測試日期：").append(resultDate);
        }
        sb.append("\n測試條件：").append(conditions);
        StringBuilder note = new StringBuilder();
        if (baselineInUse != null) {
            sb.append("\n已套用耳機校正：").append(baselineData.name)
                    .append("（").append(baselineData.runs.size()).append(" 次量測的中間值）");
        } else if (HeadphoneDetector.SPEAKER.equals(baselineData.name)) {
            // 誠實告知(10/28 走查：新使用者用喇叭測完只看到空白曲線、不知道為什麼)
            note.append("這支手機的喇叭還沒校正，圖上是原始數值，僅供參考，練習時暫時不調整聲音。")
                    .append("\n戴上已校正的耳機再測，就能依你的聽力調整。");
        } else {
            note.append("此耳機（").append(baselineData.name).append("）尚未校正：結果僅供參考，不納入補償。")
                    .append("\n請由聽力正常的人長按「測試結果」標題，進行耳機校正。");
        }
        if (maskedCount > 0) {
            if (note.length() > 0) {
                note.append("\n");
            }
            note.append(maskedFrequenciesText()).append(" Hz 量測時環境有低頻噪音，數值可能偏高");
            note.append(estimatedLoss.isEmpty() ? "，沒有納入補償。" : "，目前用保守估計值補償（圖上空心圓）。");
            note.append("\n到安靜的地方按下方按鈕重測，就能換成實測值。");
        }
        btnLowRetest.setVisibility(maskedCount > 0 ? View.VISIBLE : View.GONE);
        btnLowRetest.setText("安靜時重測 " + maskedFrequenciesText() + " Hz");
        Log.d("PureTone", "測試結果 原始 " + Freq_db + "｜校正後 " + corrected
                + "｜耳機校正 " + baselineInUse + "｜公式 " + formula + " 微調 " + java.util.Arrays.toString(gainAdjust)
                + " 增益 " + gains + "｜" + conditions);
        showResultsPage(sb.toString(), note.length() > 0 ? note.toString() : null);
    }

    /** 被環境噪音蓋過的頻率，例如「250、500」。 */
    private String maskedFrequenciesText() {
        List<Integer> freqs = new ArrayList<>(maskedNoise.keySet());
        Collections.sort(freqs);
        StringBuilder sb = new StringBuilder();
        for (int f : freqs) {
            sb.append(sb.length() > 0 ? "、" : "").append(f);
        }
        return sb.toString();
    }

    /**
     * 「在安靜的地方重測低頻」：保留其他頻率的結果，只把被噪音蓋過的頻率開放重測；
     * 先重做環境檢測，量完按「完成」就合併回原本的結果(必須是同一副耳機、同樣音量)。
     */
    private void startLowRetest() {
        stopPlaying();
        stopPreview();
        for (int f : maskedNoise.keySet()) {
            if (f >= 0 && f < freqSelected.length) {
                freqSelected[f] = false;
            }
        }
        currentDb = 0;
        frequencyChosen = false;
        lowRetestMode = true;
        retesting = true;
        hz_TV.setText(PolyphoneText.withLvReading(this, "目前頻率值："));
        Log.d("PureTone", "重測低頻：" + maskedFrequenciesText() + " Hz｜原本設備 " + resultDevice);
        showEnvironmentCheck();
    }

    // 換公式、微調時會重算結果；明細展開/收起的狀態維持使用者上次的選擇
    private void showResultsPage(String details, String note) {
        tvResultsList.setText(details);
        tvResultsNote.setText(note);
        tvResultsNote.setVisibility(note != null ? View.VISIBLE : View.GONE);
        testControlsContainer.setVisibility(View.GONE);
        resultsContainer.setVisibility(View.VISIBLE);
    }

    private void setResultsDetailsExpanded(boolean expanded) {
        tvResultsList.setVisibility(expanded ? View.VISIBLE : View.GONE);
        tvResultsDetailsToggle.setText(expanded ? "▾ 計算明細" : "▸ 計算明細");
    }

    // 「重新測試」：清空目前的測試紀錄，回到測試畫面重新開始
    private void resetTest() {
        stopPlaying();
        stopPreview();
        Freq_db.clear();
        maskedNoise.clear();
        lowRetestMode = false;
        retesting = true;
        java.util.Arrays.fill(freqSelected, false);
        currentDb = 0;
        frequencyChosen = false;
        resultDevice = null; // 新的一次測試，完成時才記下設備條件；上次的結果在新結果完成前都還保留在存檔裡
        resultDate = null;
        resultInstructions = null;
        gain_curve = null;
        hz_TV.setText(PolyphoneText.withLvReading(this, "目前頻率值："));
        // 環境可能已經變了(換地方、戴上耳機)，重新測試前再檢測一次
        showEnvironmentCheck();
    }

        private void stopPlaying() {
            stopSliderTone();
        }





        /*db_btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                class DBRunnable implements Runnable{
                    int db = 0;
                    @Override
                    public void run() {
                        String temp = Freq + "_" + db;
                        frequencyAudio(temp);
                        Log.v("check_db", String.valueOf(db));
                        Toast.makeText(FreqLinearMapping.this, "目前播放："+temp, Toast.LENGTH_SHORT).show();
                        if(db <= 130){
                            handler.postDelayed(this, 2000);
                        }
                        db += 10;

                    }
                }
                DBRunnable dbRunnable = new DBRunnable();
                handler.post(dbRunnable);
                class StopRunnable implements Runnable{
                    @Override
                    public void run() {
                        Log.v("check_db", "stop");
                        Freq_db.put(Freq, dbRunnable.db);
                        handler.removeCallbacks(dbRunnable);
//                        soundPool.stop(soundID);
                    }
                }
                StopRunnable stopRunnable = new StopRunnable();
                check_db.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        handler.post(stopRunnable);
                    }
                });
            }
        });

         */




        /*check_db.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopPlaying();
            }
        });

         */


        //****************************

    /*private void startPlaying() {
        isPlaying = true;
        //playButton.setText("停止播放");

        audioTrack.play();

        Log.d("AudioPlay", "After audioTrack play");

        playbackRunnable = new Runnable() {
            @Override
            public void run() {
                generateTone();
                Log.d("AudioPlay", "Generate Tone");
                if (isPlaying) {
                    handler.postDelayed(this, 1000); // 每秒更新一次音量
                }
            }
        };

        handler.post(playbackRunnable);
    }
    private void stopPlaying() {
        isPlaying = false;
        //playButton.setText("播放");

        audioTrack.stop();
        //audioTrack.release();
        //audioTrack = null;

        handler.removeCallbacks(playbackRunnable);

        // 记录当前分贝数
        currentDb = amplitudeToDb(amplitude);
        Toast.makeText(FreqLinearMapping.this, "当前分贝数：" + currentDb, Toast.LENGTH_SHORT).show();
    }

    private void generateTone() {
        short[] buffer = new short[bufferSize];

        double angularFrequency = 2.0 * Math.PI * Freq / sampleRate;

        for (int i = 0; i < bufferSize; i++) {
            double time = i / (double) sampleRate;  // 时间变量
            buffer[i] = (short) (amplitude * Math.sin(angularFrequency * time));
        }

        audioTrack.write(buffer, 0, bufferSize);

        // 更新音量，每次递增10dB
        amplitude *= Math.pow(10, 1.0 / 20.0); // 1dB的增量

        Log.d("AudioPlay", "Now amplitude is " + amplitude);
        //if (amplitude > Math.pow(10, 10.0 / 20.0)) { // 100dB上限
        if (amplitudeToDb(amplitude) >= 100) {
            Log.d("AudioPlay", "Limit exceed!!!");
        }
    }

    // 将振幅值转换为分贝值
    private double amplitudeToDb(double amplitude) {
        // 20 * log10(amplitude) 是将振幅值转换为分贝值的公式
        return 20.0 * Math.log10(amplitude);
    }

     */

    // ===================== 測試前環境檢測 =====================

    /** 顯示環境檢測畫面並開始量測(測試前、以及每次按「重新測試」都會重跑一次)。 */
    /** 環境檢測後進入測試畫面(按「開始測試」，或在「還沒校正」視窗按「仍要測試」)。 */
    private void beginTest() {
        noiseMeter.stop();
        envCheckContainer.setVisibility(View.GONE);
        testControlsContainer.setVisibility(View.VISIBLE);
        enterTestScreen();
        // 「怎麼回答」只在第一次跳(之後跟「怎麼做」小卡重複)；右上角「?」可以再看
        if (FeatureGuide.consumeFirstTime(this, "answer")) {
            showAnswerInstructions();
        }
        if (lowRetestMode) {
            Toast.makeText(this, "這次只要測 " + maskedFrequenciesText()
                    + " Hz，測完按「完成」會合併回原本的結果", Toast.LENGTH_LONG).show();
        }
    }

    private void showEnvironmentCheck() {
        testControlsContainer.setVisibility(View.GONE);
        resultsContainer.setVisibility(View.GONE);
        envCheckContainer.setVisibility(View.VISIBLE);
        startEnvironmentMeasure();
    }

    private void startEnvironmentMeasure() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_RECORD_AUDIO_FOR_ENV);
            return;
        }
        lastEnvResult = null;
        envGauge.setScore(null);
        envBandView.setBandLevels(null);
        envTimelineView.clear();
        tvEnvLevel.setText("");
        tvEnvStatus.setText("偵測中，請保持安靜（約 5 秒）");
        btnEnvRecheck.setEnabled(false);
        btnEnvStart.setEnabled(false);
        btnEnvStart.setText("開始測試");

        noiseMeter.start(new NoiseMeter.Listener() {
            @Override
            public void onWindow(int index, double windowDb) {
                // 指針顯示最近 0.5 秒的音量(比原本每 0.1 秒一跳穩定)，時間軸同步長出一根長條
                envGauge.setScore(NoiseMeter.toGaugeScore(windowDb));
                envTimelineView.addWindow(windowDb);
                tvEnvLevel.setText("偵測中…");
                tvEnvNumbers.setText(String.format("目前噪音：%.1f dBFS", windowDb));
                if (index + 1 > NoiseMeter.MIN_WINDOWS) {
                    tvEnvStatus.setText("周圍聲音有變化，再多聽幾秒，請保持安靜");
                }
            }

            @Override
            public void onFinished(NoiseMeter.Result result) {
                onEnvironmentMeasured(result);
            }

            @Override
            public void onError(String message) {
                tvEnvStatus.setText(message + "\n可以按「重新偵測」再試，或直接開始測試");
                btnEnvRecheck.setEnabled(true);
                btnEnvStart.setEnabled(true);
            }
        });
    }

    private void onEnvironmentMeasured(NoiseMeter.Result result) {
        lastEnvResult = result;
        envGauge.setScore(NoiseMeter.toGaugeScore(result.overallDb));
        envBandView.setBandLevels(result.bandDb);
        envTimelineView.setResult(result.windowDb, result.used);
        // 使用者只需要知道「安靜／有點吵／太吵」和該怎麼做；dBFS、L90/L10 與評估方式放在「詳細數據」
        String numbers = String.format("評估值 %.1f dBFS\n背景 L90 %.1f｜突發 L10 %.1f",
                result.overallDb, result.l90, result.l10);
        switch (result.evaluation) {
            case TRANSIENTS_REMOVED:
                numbers += "\n已排除 " + result.excludedCount() + " 段突發噪音（例如說話、碰撞聲）";
                break;
            case RECENT_STABLE:
                numbers += "\n偵測期間音量有變化，以最近約 2 秒評估";
                break;
            case UNSTABLE:
                numbers += "\n音量一直在變化，以較吵的時段保守評估";
                break;
            default:
                break;
        }
        tvEnvNumbers.setText(numbers);

        boolean headphone = HeadphoneDetector.isHeadphoneConnected(this);
        String status;
        switch (result.level()) {
            case QUIET:
                tvEnvLevel.setText("很安靜 ✓");
                status = "可以開始測試了";
                break;
            case SLIGHT:
                tvEnvLevel.setText("有一點吵");
                status = "可以測試，但低的聲音可能會被蓋過\n能換到更安靜的地方更好";
                break;
            case LOUD:
            default:
                tvEnvLevel.setText("太吵了");
                status = headphone
                        ? "已經戴耳機，可以開始測試\n能換到更安靜的地方更好"
                        : "請戴上耳機，或換到安靜的地方\n再按「重新偵測」";
                break;
        }
        if (result.evaluation == NoiseMeter.Evaluation.UNSTABLE
                || (result.evaluation == NoiseMeter.Evaluation.RECENT_STABLE && result.earlierLouder)) {
            status += "\n周圍聲音一直在變（例如有人說話），等安靜一點再重新偵測會更準";
        }
        tvEnvStatus.setText(status);
        // 太吵又沒戴耳機時仍允許繼續(依討論結果：警告但不阻止)，按鈕文字改成「仍要繼續」提醒使用者
        btnEnvStart.setText(result.level() == NoiseMeter.NoiseLevel.LOUD && !headphone ? "仍要繼續" : "開始測試");
        btnEnvRecheck.setEnabled(true);
        btnEnvStart.setEnabled(true);
        Log.d("EnvCheck", String.format("整體 %.1f dBFS，判定 %s，耳機 %s",
                result.overallDb, result.level(), headphone ? "有" : "無"));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_RECORD_AUDIO_FOR_ENV) {
            return;
        }
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startEnvironmentMeasure();
        } else {
            tvEnvStatus.setText("沒有麥克風權限，無法偵測環境噪音。\n可以直接開始測試，但無法確認環境是否夠安靜");
            btnEnvRecheck.setEnabled(true);
            btnEnvStart.setEnabled(true);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // 離開這個畫面時（不論是完成測試、按返回鍵、或切到其他 App）都要停止音量遞增播放，
        // 否則 Handler 排程的 playSoundRunnable 會在背景繼續執行，導致「Playing at Xdb」
        // 的 Toast 持續蓋在其他畫面上，直到 currentDb 超過 130 為止。
        stopPlaying();
        stopPreview();
        restoreUserVolume();
        // 環境檢測量到一半離開畫面就中止，回來時讓使用者按「重新偵測」
        if (noiseMeter != null && noiseMeter.isRunning()) {
            noiseMeter.stop();
            tvEnvStatus.setText("偵測已中斷，請按「重新偵測」");
            btnEnvRecheck.setEnabled(true);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPlaying();
        if (noiseMeter != null) {
            noiseMeter.stop();
        }
    }

    private static int Hz2Index(double hz, int frequencyRate, int frameSize) {
        // 將頻率轉換為相應的索引
        //System.out.println("傳入的頻率 = " + hz);
        hz /= (frequencyRate / (double) frameSize);

        // 將索引轉換為整數並返回
        return (int) hz;
    }

    private double[] Interpolation(int frame_size, Map<Integer, Integer> source){
        if (source.size() < 1) {
            // 一個頻率都還沒測試過，無法建立內插曲線
            return null;
        }
        // 原本是在頻率點索引上做線性內插(折線)，改成對數頻率軸上的單調三次插值(PCHIP)：平滑、通過每個量測點、不會過衝
        List<Map.Entry<Integer, Integer>> sorted = sortedByFrequency(source);
        double[] freqs = new double[sorted.size()], gains = new double[sorted.size()];
        for (int i = 0; i < sorted.size(); i++) {
            freqs[i] = sorted.get(i).getKey();
            gains[i] = sorted.get(i).getValue();
        }
        return GainCurveInterpolator.curve(freqs, gains, frame_size / 2 + 1, (double) project_sr / frame_size);
    }

    private void frequencyAudio(String audioNum){
        AudioFreqIsPlay = true;

        String uri = "@raw/" + "pure_" + audioNum + "db"; //音檔路徑和名稱 (原本是sin開頭 改pure)

        int soundIDResource = getResources().getIdentifier(uri, null, getPackageName());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            soundPool = new SoundPool.Builder().setMaxStreams(10).build();
        } else {
            soundPool = new SoundPool(10, AudioManager.STREAM_MUSIC, 1);
        }

        try{
            soundID = soundPool.load(this, soundIDResource, 1);
        } catch (Exception e) {
            e.printStackTrace();
        }

        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }

        soundPool.play(soundID, 1, 1, 1, 0, 1);
    }
}