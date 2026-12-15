package com.eb210.rfinal;

import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.SoundPool;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.SimpleTarget;
import com.bumptech.glide.request.transition.Transition;
import com.maple.recorder.recording.AudioChunk;
import com.maple.recorder.recording.AudioRecordConfig;
import com.maple.recorder.recording.MsRecorder;
import com.maple.recorder.recording.PullTransport;
import com.maple.recorder.recording.Recorder;

import org.apache.commons.math3.analysis.polynomials.PolynomialSplineFunction;
import org.apache.commons.math3.complex.Complex;
import org.apache.commons.math3.transform.DftNormalization;
import org.apache.commons.math3.transform.FastFourierTransformer;
import org.apache.commons.math3.transform.TransformType;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import android.widget.CheckBox;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.cert.X509Certificate;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import java.io.FileNotFoundException;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.widget.Toast;

public class MainActivitya extends BaseActivity {

    /** 有沒有在單詞練習拿到過一次評分結果(主畫面依此提示下一步)。存在使用者自己的設定裡。 */
    static final String PREF_PRACTICED = "wordPracticeDone";

    /** 從其他畫面直接進單詞練習(國語詞語)，例如聽力測試結果頁的「下一步」、空的錯題練習。 */
    static Intent chineseWords(Context context) {
        Intent intent = new Intent(context, MainActivitya.class);
        Bundle bundle = new Bundle();
        bundle.putString("theme", "中文");
        bundle.putString("language", "chinese");
        intent.putExtras(bundle);
        return intent;
    }

    int recordStatus = 0;
    // recordStatus
    // 0 -> 開始錄音
    // 1 -> 錄音結束

    // 是否有錄音上傳/伺服器處理中的請求尚未完成。
    // 用來擋掉切題、重複送出等操作，避免用不同題目的資料互相覆蓋或索引越界。
    private volatile boolean isRequestInFlight = false;

    private int fruitNo = 0;
    // 儲存現在的題目編號
    //答題次數記錄
    private int totalCorrect = 0;
    private int totalQuestions = 0;



    // 題目
    String[] FruitAll = null;
    ArrayList<String>  FruitChineseOrigin= new ArrayList<String>();
    ArrayList<String>  FruitEnglishOrigin= new ArrayList<String>();
    ArrayList<String>  FruitChinese= new ArrayList<String>();
    ArrayList<String>  FruitEnglish= new ArrayList<String>();

    // 各個元件
    ImageView IV1, IV3;
    ImageView img_pad;
    Button BT1, BT2, BT3,bb;

    RadioGroup soundbtngroup;
    /** 黑板下方一行「下一步要做什麼」的提示。 */
    TextView tvPracticeHint;
    /** 慢速播放標準音用(0.6 倍、音高不變)。 */
    PracticeAudio practiceAudio;
    /** 這次錄音每段的最大音量，用來判斷有沒有出聲(見 SpeechPresence)。錄音執行緒寫、主執行緒讀。 */
    final java.util.List<Double> chunkLevels = java.util.Collections.synchronizedList(new java.util.ArrayList<>());

    ProgressDialog progressDialog;

    Button repeat_audio_btn;
    // repeat_audio_btn
    // -> repeat record voice when button be clicked

    Button show_result_btn;
    // show_result_btn
    // -> 顯示測試結果
    Button show_mouth_tech_btn;
    // -> 中文顯示嘴型技巧
    Button tailo_show_mouth_tech_btn;
    // -> 台語顯示嘴型技巧

    //矯正語言選擇
    RadioGroup languageGroup;
    RadioButton radioChinese, radioTailo;

    //答題次數
    TextView scoreTextView;



    TextView TV1;
    TextView T1;
    TextView atestV;

    // 特效 (還沒搞懂)
    Animation circle_anim;

    // firebase
    String nowwav;
    String firebase_nowwavname = "start_test";
    String firebase_nowwavname_ch;
    String standard_wav = "";
    String user_wav = "";
    String server_DTW = "";
    JSONObject diff;

    FrequencyAdjuster frequencyAdjuster = new FrequencyAdjuster();

    TrustManager[] trustAllCertificates = new TrustManager[]{
            new X509TrustManager() {
                public X509Certificate[] getAcceptedIssuers() {
                    return null;
                }

                public void checkClientTrusted(X509Certificate[] certs, String authType) {
                }

                public void checkServerTrusted(X509Certificate[] certs, String authType) {
                }
            }
    };

    HostnameVerifier hostnameVerifier = (hostname, session) -> true;

    private class NetworkRequestTask extends AsyncTask<Void, Void, String> {
        private String url;
        private String wavcontent;
        private String novwav;
        private File file;

        public NetworkRequestTask(String url, String wavcontent, String novwav, File file) {
            this.url = url;
            this.wavcontent = wavcontent;
            this.novwav = novwav;
            this.file = file;
        }
        @Override
        protected String doInBackground(Void... voids) {
            try {

                // 创建URL对象
                URL apiUrl = new URL(url);
                HttpURLConnection connection = (HttpURLConnection) apiUrl.openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);

                // 设置请求方法为POST
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + generateBoundary());
                //connection.setRequestProperty("Content-Type", "multipart/form-data");

                // 启用输入输出流
                connection.setDoOutput(true);

                //把要POST的內容先LOG到LOGCAT
                Log.d("HTTP","wavcontent="+wavcontent);
                Log.d("HTTP","nowwav="+novwav);

                // 获取输出流
                try (DataOutputStream os = new DataOutputStream(connection.getOutputStream())) {
                    writeTextParameter(os, "wavcontent", wavcontent);
                    writeTextParameter(os, "nowwav", novwav);
                    writeFileParameter(os, "file", file);
                    //os.writeBytes("--" + generateBoundary() + "\r\n");
                    os.writeBytes("--" + generateBoundary() + "--");
                }

                // 获取响应
                int responseCode = connection.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    try (BufferedReader in = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                        StringBuilder response = new StringBuilder();
                        String inputLine;
                        while ((inputLine = in.readLine()) != null) {
                            response.append(inputLine);
                        }
                        return response.toString();
                    }
                } else {
                    try (BufferedReader in = new BufferedReader(new InputStreamReader(connection.getErrorStream()))) {
                        StringBuilder response = new StringBuilder();
                        String inputLine;
                        while ((inputLine = in.readLine()) != null) {
                            response.append(inputLine);
                        }
                        //return "HTTP Error: " + responseCode + "\n" + response.toString();
                    }
                    return "HTTP Error: " + responseCode;
                }
            } catch (Exception e) {
                e.printStackTrace();
                return null; // 或者返回错误信息
            }
        }
        private String generateBoundary() {
            // 生成一个随机的boundary字符串
            //return "---------------------------" + System.currentTimeMillis();
            return "-------------pekopeko";
        }
        private void writeTextParameter(DataOutputStream os, String name, String value) throws IOException {
            String boundary = generateBoundary();
            String lineEnd = "\r\n";
            StringBuilder parameter = new StringBuilder();
            parameter.append("--").append(boundary).append(lineEnd);
            parameter.append("Content-Disposition: form-data; name=\"").append(name).append("\"").append(lineEnd);
            parameter.append(lineEnd);
            parameter.append(value).append(lineEnd);
            Log.d("HTTP", "Request: " + parameter);
            os.write(parameter.toString().getBytes("UTF-8"));
        }

        private void writeFileParameter(DataOutputStream os, String name, File file) throws IOException {
            os.writeBytes("--" + generateBoundary() + "\r\n");
            os.writeBytes("Content-Disposition: form-data; name=\"" + name + "\"; filename=\"" + file.getName() + "\"\r\n");
            os.writeBytes("Content-Type: application/octet-stream\r\n\r\n");

            // 写入文件内容
            byte[] buffer = new byte[4096];
            int bytesRead;
            try (FileInputStream fis = new FileInputStream(file)) {
                while ((bytesRead = fis.read(buffer)) != -1) {
                    os.write(buffer, 0, bytesRead);
                }
            }
            os.writeBytes("\r\n");
        }
        @Override
        protected void onPostExecute(String result) {
            isRequestInFlight = false;
            // Activity 可能在等待伺服器回應期間已經被關閉/離開，此時不應再碰 UI
            if (isFinishing() || isDestroyed()) {
                Log.w("HTTP Request", "Activity 已結束，捨棄本次回應");
                return;
            }
            if (result == null) {
                Log.e("HTTP Request", "Response is null (server error or network issue)");
                if (progressDialog != null && progressDialog.isShowing()) {
                    progressDialog.dismiss();
                }
                Toast.makeText(context, "伺服器請求失敗，請檢查網路", Toast.LENGTH_SHORT).show();
                return; // 提前返回，避免後續操作
            }
            if (result.startsWith("HTTP Error")) {
                // 伺服器沒辦法處理這段錄音(例如太短、聽不出內容)：原本當成 JSON 解析而閃退
                Log.e("HTTP Request", result);
                onRecognitionFailed();
                return;
            }
            try {
                // 处理响应数据，例如更新UI
                Log.d("HTTP Request", result);
                JSONObject resultjson = new JSONObject(result);
                user_wav = resultjson.getString("kaldi");
                standard_wav = resultjson.getString("standard");
                server_DTW = resultjson.getString("dist");
                diff = resultjson.getJSONObject("diff"); //注音部分的jsonobject
                UserProfiles.prefs(context, UserProfiles.MAIN_PREFS).edit().putBoolean(PREF_PRACTICED, true).apply();
                PracticeStreak.markToday(context);

                // 自動掃描這次的比對結果，把 ㄅㄆㄇ 相關的聲母錯誤記錄到本機資料庫，
                // 供之後「ㄅㄆㄇ 發音調音器」功能挑選常錯字使用。這裡獨立包一層
                // try/catch，記錄失敗不應該影響原本顯示結果的主流程。
                try {
                    recordBopomofoMistakesIfAny(diff, fruitNo);
                } catch (Exception e) {
                    Log.e("PronunciationMistake", "記錄聲母錯誤失敗", e);
                }

                // 將 diff 儲存到檔案
                File directory = new File(context.getFilesDir(), "custom_folder");
                if (!directory.exists()) {
                    directory.mkdirs(); // 創建資料夾
                }
                File file = new File(directory, "diff.json");
                FileOutputStream fos = new FileOutputStream(file);
                fos.write(diff.toString().getBytes());
                fos.close();
            }
            catch (FileNotFoundException e) {
                e.printStackTrace(); // 或者處理異常的邏輯
            }
            catch (IOException e) {
                e.printStackTrace();
            }
            catch (JSONException e) {
                // 回應格式不對：不要讓整個畫面閃退，請使用者再念一次
                Log.e("HTTP Request", "回應不是預期的格式：" + result, e);
                onRecognitionFailed();
                return;
            }
            //String[] result_words = result.split("<br>");
            //user_wav = result_words[0].split(":")[1].trim();
            //standard_wav = result_words[1].split(":")[1].trim();
            //server_DTW = result_words[2].split(":")[1].trim();
            if (progressDialog != null && progressDialog.isShowing()) {
                progressDialog.dismiss();
            }
            show_result_btn.callOnClick();
        }
    }

    /*
    刪除firebase部分的code
    FirebaseStorage storage = FirebaseStorage.getInstance("gs://finalt01.appspot.com");
    StorageReference storageRef = storage.getReference();
    FirebaseDatabase database = FirebaseDatabase.getInstance("https://<firebase-database-url>/");
    */
    // 錄音按鍵/撥放按鍵
    ImageView IV2;
    // 音檔站存資料夾
    File audio_file;
    // 錄音器
    Recorder recorder;
    // 撥放器
    SoundPool soundPool;
    AudioTrack audioTrack;
    int soundID;

    // 其他
    final Context context = MainActivitya.this;
    String server_state = "0";
    Handler handler = new Handler();
    Handler handler1 = new Handler();

    // ㄅㄆㄇ 發音調音器：本機記錄聲母錯誤用的資料庫（延遲初始化）
    private PronunciationMistakeDbHelper mistakeDbHelper;
    /** 目前的主題(中文、台語、動物…)，出題時用來決定每輪題數與記錄出題紀錄。 */
    private String currentThemeName;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main_activitya);
        getSupportActionBar().hide();
        // 讀取MainActivity傳入的值並讀檔
        Bundle bundle = getIntent().getExtras();
        String theme = bundle.getString("theme");
        currentThemeName = theme;
        String currentLanguage = bundle.getString("language"); // 獲取語言設定
        Map<String, String> thememap = new HashMap<>();
        thememap.put("中文", "george.txt"); //改成自己錄的音檔
        thememap.put("台語", "george2.txt");
        thememap.put("動物", "animal.txt");
        thememap.put("日常用品", "daily.txt");

        int loadingImage = getResources().getIdentifier("@drawable/loading", null, getPackageName());
        IV1 = findViewById(R.id.aIV1);
        IV2 = findViewById(R.id.aIV2);
        IV3 = findViewById(R.id.aIV3);
        BT1 = findViewById(R.id.aBT1);
        BT2 = findViewById(R.id.aBT2);
        BT3 = findViewById(R.id.aBT3);
        soundbtngroup =  findViewById(R.id.soundbtngroup);
        img_pad = findViewById(R.id.img_pad);
        repeat_audio_btn = (Button) findViewById(R.id.repeat);
        show_mouth_tech_btn = (Button) findViewById(R.id.show_mouth_tech_btn);
        //tailo_show_mouth_tech_btn = (Button) findViewById(R.id.show_mouth_tech_btn);
        show_result_btn = (Button) findViewById(R.id.show_result_btn);
        T1 = findViewById(R.id.Ta1);
        TV1 = findViewById(R.id.aTV1);
        atestV = findViewById(R.id.atestv);
//        IV2.setImageResource(getResources().getIdentifier("@drawable/microphone", null, getPackageName()));
        IV2.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
//        IV3.setImageResource(getResources().getIdentifier("@drawable/clockbackground", null, getPackageName()));
        IV3.setImageDrawable(getResources().getDrawable(R.drawable.clockbackground));
        IV3.setVisibility(View.INVISIBLE); // 時鐘只是裝飾、按了沒反應，留位置給右上角的「？」
        img_pad.setImageDrawable(getResources().getDrawable(R.drawable.pad));
        T1 = findViewById(R.id.Ta1);
        scoreTextView = findViewById(R.id.scoreTextView);



        bb = findViewById(R.id.bbb);
        bb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                // 回到原本的主畫面(原本會再開一個新的主畫面，返回鍵要按很多次)
                backToMain();
            }
        });

        // 還沒做聽力測試就沒有補償曲線：「個人化調整」沒有作用，預設改成原始聲音，選了也提醒
        tvPracticeHint = findViewById(R.id.tvPracticeHint);
        practiceAudio = new PracticeAudio(this);
        if (FreqLinearMapping.gain_curve == null) {
            soundbtngroup.check(R.id.radio_button1);
        }
        soundbtngroup.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.radio_button2 && FreqLinearMapping.gain_curve == null) {
                Toast.makeText(this, "還沒做聽力測試，「個人化調整」要先到主畫面做聽力測試才有作用",
                        Toast.LENGTH_LONG).show();
                group.check(R.id.radio_button1);
            }
        });


        // 取得題目
        AssetManager assetManager = getAssets();
        InputStream inputStream;
        try {
            inputStream = assetManager.open(thememap.get(theme));
            String text = loadTextFile(inputStream);
            FruitAll = text.split("\n| ");
            inputStream.close();
        } catch (IOException e) {
            e.printStackTrace();
        }

        // 打亂題目順序
        FruitChineseOrigin = new ArrayList<String>();
        FruitEnglishOrigin = new ArrayList<String>();
        for(int i = 0; i < FruitAll.length; i++){
            if(i % 2 == 0){
                FruitChineseOrigin.add(FruitAll[i].trim());
            }
            else{
                FruitEnglishOrigin.add(FruitAll[i].trim());//trim是去掉空格
            }
        }

        // 設定firebase
        // users
        // 0 -> 測試資料還沒準備好
        // 1 -> 測試資料已經準備好
        try {
            /*
            刪除firebase部分
            DatabaseReference myRef = database.getReference("users");
            myRef.setValue(0);
            */
            nowwav = "start_test";
        } catch (Exception e) {
            Log.e("TTT1", "error0 real date base users value set");
        }

        try {
            ArrayRandom();
        } catch (Exception e) {
            Log.e("TTT1", "ArrayRandom Error");
        }

        // 確保題目音檔已經仔入完成
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
//        IV1.setImageResource(getResources().getIdentifier("@drawable/start", null, getPackageName()));
        IV1.setImageDrawable(getResources().getDrawable(R.drawable.start));
        //遊戲說明：原本每次進來都跳，改成第一次才跳，之後按右上角「？」再看
        FeatureGuide.attach(this, "words", this::showGameIllustration);

        //黑板上的圖片
        IV1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 播放題目音檔
                GetFirstFruit();
                recordStatus = 0;
            }
        });

        //錄音按鈕
        IV2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isRequestInFlight) {
                    Toast.makeText(MainActivitya.this, "上一筆錄音仍在處理中，請稍候", Toast.LENGTH_SHORT).show();
                    return;
                }
                //語言選擇不同的api
                String url;
                if (currentLanguage.equals("chinese")) {
                    url = BuildConfig.SERVER_URL + "/call4"; // 國語(伺服器用拼音比對)
                } else {
                    url = BuildConfig.SERVER_URL + "/call";  // 台語
                }

                if (recordStatus == 0 && "start_test".equals(firebase_nowwavname)) {
                    // 還沒按「開始」就沒有題目：送出去伺服器會回錯誤(原本會閃退)
                    tvPracticeHint.setText("請先按黑板上的「開始」聽標準發音");
                    Toast.makeText(MainActivitya.this, "請先按「開始」", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (recordStatus == 0) {
                    // 錄音流程
                    try {
                        recorder = MsRecorder.wav(
                                new File(getFilesDir() + "/abc.wav"),
                                new AudioRecordConfig(),
                                new PullTransport.Default()
                                        .setOnAudioChunkPulledListener(new PullTransport.OnAudioChunkPulledListener() {
                                            @Override
                                            public void onAudioChunkPulled(AudioChunk audioChunk) {
                                                chunkLevels.add(audioChunk.maxAmplitude());
                                            }
                                        })
                        );
                        chunkLevels.clear();
                        recorder.startRecording(); // 開始成功後才更新狀態
                        recordStatus = 1;
                        IV2.setImageDrawable(getResources().getDrawable(R.drawable.pause));
                    } catch (Exception e) {
                        Log.e("TTT1", "error1 開始錄音");
                        recorder = null; // 確保 null，避免後續誤用
                        Toast.makeText(MainActivitya.this, "錄音啟動失敗，請重試", Toast.LENGTH_SHORT).show();
                    }
                }
                else if(recordStatus == 1) {
                    if (recorder == null) { // 防禦：狀態異常時重置
                        recordStatus = 0;
                        IV2.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
                        return;
                    }
                    // 停止錄音
                    try {
                        recorder.pauseRecording(); // 暂停
                        recorder.stopRecording(); // 結束
                        // GifImageView(pl.droidsonroids.gif) 已移除，改用 Glide 播放 loading.gif 動畫
                        Glide.with(MainActivitya.this).asGif().load(R.drawable.loading).into(IV2);
                    } catch (Exception e) {
                        //Toast.makeText(context,"FileIOException", Toast.LENGTH_SHORT).show();
                        //e.printStackTrace();
                        Log.e("TTT1", "error2 停止錄音");
                    }

                    // 整段都沒有說話音量：不送去辨識(原本安靜的錄音也會被猜成某個詞，例如「葡萄」)，直接請他再念一次
                    boolean heard;
                    synchronized (chunkLevels) {
                        heard = SpeechPresence.heard(chunkLevels);
                        Log.d("TTT1", "錄音音量 " + chunkLevels.size() + " 段，有說話=" + heard
                                + "，最大 " + (chunkLevels.isEmpty() ? 0 : java.util.Collections.max(chunkLevels)));
                    }
                    if (!heard) {
                        recordStatus = 0;
                        Glide.with(MainActivitya.this).clear(IV2); // 停掉上面開始的「處理中」動畫，否則會蓋回麥克風圖示
                        IV2.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
                        tvPracticeHint.setText("沒有聽到你的聲音\n請靠近手機\n按麥克風再念一次");
                        Toast.makeText(MainActivitya.this, "沒有聽到聲音，請再念一次", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    try {
                        audio_file = new File(getFilesDir() + "/abc.wav");
                        Uri file = Uri.fromFile(audio_file);
                        // Log.v("test", audio_file.getAbsolutePath());

                        //String response = sendPostRequest(firebase_nowwavname_ch, firebase_nowwavname, audio_file);

                        Log.d("HTTP", "nowwavname is "+firebase_nowwavname);

                        progressDialog = new ProgressDialog(MainActivitya.this);
                        progressDialog.setTitle("處理中");
                        progressDialog.setMessage("正在處理音檔中");
                        progressDialog.show();


                        isRequestInFlight = true;
                        NetworkRequestTask networkRequestTask = new NetworkRequestTask(url,
                                firebase_nowwavname_ch, firebase_nowwavname, audio_file);
                        networkRequestTask.execute();

                        //Log.d("HTTP Connection", response);


                    } catch (Exception e) {
                        isRequestInFlight = false;
                        Log.e("TTT1", "error 3");
                        Log.e("TTT1", e.toString());
                    }

                    recordStatus++;
                    recordStatus %= 2;
                    BT3.setVisibility(View.VISIBLE);
                    repeat_audio_btn.setVisibility(View.VISIBLE);
                    show_result_btn.setVisibility(View.VISIBLE);
                    //show_mouth_tech_btn.setVisibility(View.VISIBLE);
                    show_mouth_tech_btn.setVisibility(View.VISIBLE);
                    IV2.setVisibility(View.INVISIBLE);
//                    IV2.setImageResource(getResources().getIdentifier("@drawable/microphone", null, getPackageName()));
                    // Glide 載入 loading.gif 是非同步的，可能比下面這行晚完成、把麥克風圖蓋掉，
                    // 按「再錄一次」時錄音鍵就變成一直轉的 loading 圖；先取消 Glide 再換回麥克風
                    Glide.with(MainActivitya.this).clear(IV2);
                    IV2.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
                }
            }
        });

        //上一題
        BT1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isRequestInFlight) {
                    Toast.makeText(MainActivitya.this, "處理中，請稍候再切換題目", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (fruitNo <= 0) {
                    // 已經是第一題，理論上 BT1 此時應為隱藏狀態，這裡僅作防禦
                    BT1.setVisibility(View.INVISIBLE);
                    return;
                }
                BT3.setVisibility(View.INVISIBLE);
                IV2.setVisibility(View.VISIBLE);
                repeat_audio_btn.setVisibility(View.INVISIBLE);
                show_result_btn.setVisibility(View.INVISIBLE);
                show_mouth_tech_btn.setVisibility(View.INVISIBLE);
                fruitNo--;
                if(fruitNo == 0) {
                    BT1.setVisibility(View.INVISIBLE);
                }
                GetFirstFruit();
            }
        });
        //下一題
        BT2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isRequestInFlight) {
                    Toast.makeText(MainActivitya.this, "處理中，請稍候再切換題目", Toast.LENGTH_SHORT).show();
                    return;
                }
                BT3.setVisibility(View.INVISIBLE);
                IV2.setVisibility(View.VISIBLE);
                repeat_audio_btn.setVisibility(View.INVISIBLE);
                show_result_btn.setVisibility(View.INVISIBLE);
                show_mouth_tech_btn.setVisibility(View.INVISIBLE);
                // 用實際承裝題目的清單(FruitChinese)判斷邊界，避免跟原始題庫大小不一致時越界
                if(fruitNo >= FruitChinese.size()-1){
                    fruitNo = 0; //超過題目位址,回到初始值
                    BT1.setVisibility(View.INVISIBLE);
                }
                else{
                    IV1.startAnimation(AnimationUtils.loadAnimation(MainActivitya.this, R.anim.fade_in_out));
                    fruitNo++;

                    GetFirstFruit();
                    BT1.setVisibility(View.VISIBLE);
                }

            }
        });

        BT3.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                recordStatus = 0;
                Glide.with(MainActivitya.this).clear(IV2);
                IV2.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
                IV2.setVisibility(View.VISIBLE);
            }
        });

        repeat_audio_btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                try {
                    repeatAudio(audio_file.getAbsolutePath());
                } catch (Exception e) {
                    Log.e("TTT1", "repeat audio error: " + e);
                }
            }
        });

        show_result_btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (fruitNo < 0 || fruitNo >= FruitChinese.size() || diff == null) {
                    Log.e("show_result_btn", "狀態異常，無法顯示結果 (fruitNo=" + fruitNo
                            + ", FruitChinese.size()=" + FruitChinese.size() + ", diff=" + diff + ")");
                    Toast.makeText(MainActivitya.this, "結果資料異常，請重新作答本題", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (progressDialog == null) {
                    progressDialog = new ProgressDialog(MainActivitya.this);
                }
                progressDialog.setMessage("正在處理圖檔中");
                progressDialog.show();


                LayoutInflater layoutInflater = LayoutInflater.from(context);
                View alert = layoutInflater.inflate(R.layout.show_result, null);
                AlertDialog.Builder scn = new AlertDialog.Builder(context);
                scn.setView(alert);
                AlertDialog SCN = scn.show();
                Button btn_OK = (Button)alert.findViewById(R.id.OK);
                TextView tv_result = (TextView)alert.findViewById(R.id.tv_result);
                TextView tv_title = (TextView)alert.findViewById(R.id.tv_title);
                ImageView img_view_result = (ImageView)alert.findViewById(R.id.imageView);

                String[] target = standard_wav.replace('\n', '\0').split(" ");
                String[] refrence = user_wav.replace('\n', '\0').split(" ");

                DTW dtw = new DTW(context);
                Map<String, List<String>> ans = dtw.dtw(target, refrence);
                Map<String, Integer> count = new HashMap<String, Integer>();
                String[] state = new String[target.length/2];

                SpannableStringBuilder spannableStringBuilder = new SpannableStringBuilder(FruitChinese.get(fruitNo));
                String feedback = "";
                //處理回傳的json中的diff
                feedback = "";
                try {
                    String diffStatus = diff.getString("status");
                    if (diffStatus.equals("all_correct")){
                        feedback = "每個字都很標準！";
                        tv_result.setText(feedback);
                        totalCorrect++; // 答對加一
                    } else if (diffStatus.equals("incorrect_count")) {
                        feedback = "字數不對喔";
                        tv_result.setText(feedback);
                    } else {
                        JSONArray diffIncorrects = diff.getJSONArray("incorrect_pinyin");
                        SpannableStringBuilder feedbackcolor = new SpannableStringBuilder();
                        for (int i = 0; i < diffIncorrects.length(); i++) {
                            JSONObject diffIncorrect = diffIncorrects.getJSONObject(i);
                            String std_bpmf, asr_bpmf;

                            if (currentLanguage.equals("tailo")) {
                                std_bpmf = diffIncorrect.getString("expected_tailo");
                                asr_bpmf = diffIncorrect.getString("actual_tailo");
                                feedbackcolor.append(diffTailoProcess(std_bpmf, asr_bpmf));
                            } else {
                                std_bpmf = diffIncorrect.getString("expected_bopomofo");
                                asr_bpmf = diffIncorrect.getString("actual_bopomofo");
                                feedbackcolor.append(diffPinyinProcess(std_bpmf, asr_bpmf));
                            }
                        }
                        tv_result.setText(feedbackcolor);
                    }
                    totalQuestions++;
                    // 更新顯示內容
                    scoreTextView.setText("正確題數：" + totalCorrect + "/" + totalQuestions);
                } catch (JSONException e) {
                    throw new RuntimeException(e);
                }


                tv_title.setText(PolyphoneText.withNeutralZi(MainActivitya.this, spannableStringBuilder));


                String imageUrl = BuildConfig.SERVER_URL + "/get_image";
                //Bitmap bmp = BitmapFactory.decodeByteArray(byte, 0, byte.length);
                Glide.with(v.getContext())
                        .asBitmap()
                        .skipMemoryCache(true) // 禁用内存缓存
                        .diskCacheStrategy(DiskCacheStrategy.NONE) // 禁用磁盘缓存
                        .load(imageUrl)
                        .into(new SimpleTarget<Bitmap>() {
                            @Override
                            public void onResourceReady(Bitmap bitmap, Transition<? super Bitmap> transition) {
                                img_view_result.setImageBitmap(bitmap);
                            }
                        });


                progressDialog.dismiss();

                //img_view_result.setImageBitmap(Bitmap.createScaledBitmap());

                btn_OK.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        SCN.dismiss();
                    }
                });

            }
        });
        //發音技巧

        /*中文 發音技巧按鈕
        show_mouth_tech_btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {

                // 加載佈局文件
                LayoutInflater layoutInflater = LayoutInflater.from(context);
                View alert = layoutInflater.inflate(R.layout.show_mouth_tech, null);

                // 創建並顯示對話框
                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                builder.setView(alert);
                AlertDialog dialog = builder.create();
                dialog.show();

                // 綁定佈局中的按鈕
                Button btn_OK = (Button) alert.findViewById(R.id.OK2);
                //發音技巧 result
                TextView tv_result2 = (TextView)alert.findViewById(R.id.tv_result2);

                // 為按鈕設定點擊事件
                btn_OK.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        dialog.dismiss(); // 關閉對話框
                    }
                });

                String targetPinyin = "";
                try {
                    String feedback = "";
                    String diffStatus = diff.getString("status");
                    if (diffStatus.equals("all_correct")){
                        feedback = "每個字都很標準！";
                        tv_result2.setText(feedback);
                    } else if (diffStatus.equals("incorrect_count")) {
                        feedback = "字數不對喔";
                        tv_result2.setText(feedback);
                    } else {
                        JSONArray diffIncorrects = diff.getJSONArray("incorrect_pinyin");
                        SpannableStringBuilder feedbackcolor = new SpannableStringBuilder();
                        // 創建 SpannableStringBuilder 來儲存所有拼音資訊
                        SpannableStringBuilder tech_result = new SpannableStringBuilder();
                        for (int i = 0; i < diffIncorrects.length(); i++) {
                            JSONObject diffIncorrect = diffIncorrects.getJSONObject(i);
                            String std_bpmf = diffIncorrect.getString("expected_bopomofo");
                            String asr_bpmf = diffIncorrect.getString("actual_bopomofo");
                            //feedbackcolor.append(diffPinyinProcess2(std_bpmf,asr_bpmf));
                            targetPinyin = diffPinyinProcess2(std_bpmf,asr_bpmf);
                            for (int j = 0; j < targetPinyin.length(); j++) {
                                char target = targetPinyin.charAt(j);
                                String[] details = com.example.rfinal.PinyinInfo.getPinyinDetails(target);
                                // 創建 SpannableString 來處理文本的樣式
                                SpannableString spannableString = new SpannableString("\n" + target + "發音錯誤" + "\n發音部位: " + details[0] + "\n舌頭和嘴型: " + details[1]);

                                // 設置錯誤單詞的顏色與大小
                                String targetString = String.valueOf(target);
                                spannableString.setSpan(new ForegroundColorSpan(Color.RED), 0, targetString.length() + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                                spannableString.setSpan(new AbsoluteSizeSpan(30, true), 0, targetString.length() + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                                // 將處理過的文本添加到 TextView
                                tech_result.append(spannableString);
                            }
                            //feedback += std_bpmf + "唸成" + asr_bpmf + "了\n";
                        }
                        // 將結果顯示到 TextView
                        tv_result2.setText(tech_result);
                    }
                } catch (JSONException e) {
                    throw new RuntimeException(e);
                }


                //查詢正確發音技巧功能
                //char targetPinyin = 'ㄅ'; // 測試的拼音符號
                //String[] details = com.example.myapp.utils.PinyinInfo.getPinyinDetails(targetPinyin);

                // 顯示拼音細節到介面
                //tv_result2.append("發音錯誤"+"\n發音部位: " + details[0] + "\n舌頭和嘴型: " + details[1]);
            }
        });
        */

        // 臺語發音技巧按鈕
        /*
        tailo_show_mouth_tech_btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 加載佈局文件
                LayoutInflater layoutInflater = LayoutInflater.from(context);
                View alert = layoutInflater.inflate(R.layout.show_mouth_tech, null);

                // 創建並顯示對話框
                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                builder.setView(alert);
                AlertDialog dialog = builder.create();
                dialog.show();

                // 綁定佈局中的按鈕
                Button btn_OK = (Button) alert.findViewById(R.id.OK2);
                TextView tv_result2 = (TextView) alert.findViewById(R.id.tv_result2);

                // 為按鈕設定點擊事件
                btn_OK.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        dialog.dismiss(); // 關閉對話框
                    }
                });

                try {
                    String feedback = "";
                    String diffStatus = diff.getString("status");
                    if (diffStatus.equals("all_correct")) {
                        feedback = "每個字都很標準！";
                        tv_result2.setText(feedback);
                    } else if (diffStatus.equals("incorrect_count")) {
                        feedback = "字數不對喔";
                        tv_result2.setText(feedback);
                    } else {
                        JSONArray diffIncorrects = diff.getJSONArray("incorrect_pinyin");
                        StringBuilder tech_result = new StringBuilder();
                        for (int i = 0; i < diffIncorrects.length(); i++) {
                            JSONObject diffIncorrect = diffIncorrects.getJSONObject(i);
                            String std_bpmf = diffIncorrect.getString("expected_tailo");
                            String asr_bpmf = diffIncorrect.getString("actual_tailo");

                            String targetPinyin = Arrays.toString(diffTailoProcess2(std_bpmf, asr_bpmf));
                            targetPinyin = targetPinyin.replace("[", "").replace("]", "").trim();

                            // 處理聲母差異
                            String consonantDiff = targetPinyin.split(",")[0].trim();
                            if (!consonantDiff.isEmpty()) {
                                String[] consonants = consonantDiff.split(" ");
                                for (String consonant : consonants) {
                                    String[] consonantDetails = tailoInfo.getTaiLoDetails(consonant);
                                    tech_result.append("\n").append(consonant).append("發音錯誤")
                                            .append("\n發音部位: ").append(consonantDetails[0])
                                            .append("\n舌頭和嘴型: ").append(consonantDetails[1]);
                                }
                            }

                            // 處理韻母差異
                            String vowelDiff = targetPinyin.split(",")[1].trim();
                            if (!vowelDiff.isEmpty()) {
                                String[] vowels = vowelDiff.split(" ");
                                for (String vowel : vowels) {
                                    String[] vowelDetails = tailoInfo.getTaiLoDetails(vowel);
                                    tech_result.append("\n").append(vowel).append("發音錯誤")
                                            .append("\n發音部位: ").append(vowelDetails[0])
                                            .append("\n舌頭和嘴型: ").append(vowelDetails[1]);
                                }
                            }
                            // 處理聲調差異
                            String toneDiff = targetPinyin.split(",")[2].trim();
                            // 處理聲調差異（新增部分）
                            if (!toneDiff.isEmpty()) {
                                String[] tones = toneDiff.split(" ");
                                for (String tone : tones) {
                                    String[] toneDetails = tailoInfo.getTaiLoDetails(tone); // 取得聲調的發音技巧
                                    tech_result.append("\n").append(tone).append("發音錯誤")
                                            .append("\n發音部位: ").append(toneDetails[0])
                                            .append("\n舌頭和嘴型: ").append(toneDetails[1]);
                                }
                            }


                        }
                        tv_result2.setText(tech_result.toString());
                    }
                } catch (JSONException e) {
                    throw new RuntimeException(e);
                }
            }
        });
         */
        show_mouth_tech_btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 加載佈局文件
                LayoutInflater layoutInflater = LayoutInflater.from(context);
                View alert = layoutInflater.inflate(R.layout.show_mouth_tech, null);

                // 創建並顯示對話框
                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                builder.setView(alert);
                AlertDialog dialog = builder.create();
                dialog.show();

                // 綁定佈局中的按鈕
                Button btn_OK = alert.findViewById(R.id.OK2);
                TextView tv_result2 = alert.findViewById(R.id.tv_result2);

                // 為按鈕設定點擊事件
                btn_OK.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        dialog.dismiss(); // 關閉對話框
                    }
                });

                // 根據語言選擇不同的發音技巧處理
                if (currentLanguage.equals("chinese")) {
                    processChinesePronunciation(tv_result2);
                } else {
                    processTaiwanesePronunciation(tv_result2);
                }
            }
        });
        // 台語發音技巧的內容還沒完善：先顯示灰色的「開發中」按鈕
        if (!"chinese".equals(currentLanguage)) {
            InDevelopment.mark(show_mouth_tech_btn, "台語發音技巧");
        }







    }

    // 錯字本：掃描這次的比對結果，把注音念錯的字記錄到本機資料庫（聲母、韻母、聲調皆算，
    // 不再只限 ㄅㄆㄇ）。只處理中文注音路徑（expected_bopomofo 欄位只有中文比對結果才有，
    // 台語走的是羅馬拼音，沒有這個欄位，會被 optString 安全地略過，不會拋例外）。
    private void recordBopomofoMistakesIfAny(JSONObject diffJson, int currentFruitNo) {
        if (diffJson == null) {
            return;
        }
        String status = diffJson.optString("status", "");
        if (!"incorrect_py".equals(status)) {
            return; // all_correct 或 incorrect_count(字數不對) 都不是注音層級的錯誤，不記錄
        }
        JSONArray incorrects = diffJson.optJSONArray("incorrect_pinyin");
        if (incorrects == null) {
            return;
        }
        if (currentFruitNo < 0 || currentFruitNo >= FruitChinese.size()) {
            return;
        }
        String wholeWord = FruitChinese.get(currentFruitNo);

        for (int i = 0; i < incorrects.length(); i++) {
            JSONObject entry = incorrects.optJSONObject(i);
            if (entry == null) {
                continue;
            }
            String expected = entry.optString("expected_bopomofo", "");
            String actual = entry.optString("actual_bopomofo", "");
            if (expected.isEmpty()) {
                continue; // 台語路徑沒有這個欄位，略過
            }
            if (expected.equals(actual)) {
                continue; // 理論上不會出現在 incorrect_pinyin 裡，保險起見還是檢查一下
            }

            // 逐字比對正確/實際念的注音，抓出第一個對不上的符號(可能是聲母、韻母、或聲調)，
            // 當作這筆錯誤的分類標籤；如果長度不同(例如漏念聲調)找不到單一差異點，就用整串
            // 正確注音當標籤，至少還是能知道「這個字的這個發音」念錯了。
            String wrongSymbol = firstDifferingSymbol(expected, actual);

            // 後端 char_index 標出這是單詞裡第幾個字，才能精準記錄那一個字，
            // 而不是整個詞；如果伺服器還沒更新到有這個欄位(舊版回應)，
            // char_index 會是 -1，退回記錄整個詞當作保險。
            int charIndex = entry.optInt("char_index", -1);
            String character;
            if (charIndex >= 0 && charIndex < wholeWord.length()) {
                character = String.valueOf(wholeWord.charAt(charIndex));
            } else {
                character = wholeWord;
            }

            if (mistakeDbHelper == null) {
                mistakeDbHelper = new PronunciationMistakeDbHelper(MainActivitya.this);
            }
            mistakeDbHelper.recordMistake(character, wrongSymbol, expected, actual);
            int totalForThisPhoneme = mistakeDbHelper.getMistakeCount(wrongSymbol);
            Log.d("PronunciationMistake", "已記錄：字=" + character + "（來自單詞「" + wholeWord + "」）錯誤音=" + wrongSymbol
                    + " 正確注音=" + expected + " 使用者念成=" + actual
                    + "（此音累計錯誤次數=" + totalForThisPhoneme + "）");
        }
    }

    // 聲調符號；一聲本身沒有符號，靠「注音字串結尾不是這幾個符號之一」來判斷
    private static final String TONE_MARKS = "ˊˇˋ˙";
    /** 錯字本裡用來標記「正確答案是一聲、卻念成別的聲調」這種特殊情況的專屬標籤。 */
    static final String ONE_TONE_LABEL = "一聲";

    /** 逐字比對兩個注音字串，回傳第一個不一樣的符號；長度不同時找不到單一差異點，回傳整串。 */
    private static String firstDifferingSymbol(String expected, String actual) {
        // 特殊情況：正確答案是一聲(沒有聲調符號，字數比較短)，但使用者念成別的聲調
        // (結尾多一個聲調符號)，前面聲母/韻母都對——這種情況要標記成「一聲念錯」，
        // 而不是直接整串退回(不然就沒辦法依聲調把這種錯誤排在最前面)。
        if (actual.length() == expected.length() + 1 && actual.startsWith(expected)) {
            char lastChar = actual.charAt(actual.length() - 1);
            if (TONE_MARKS.indexOf(lastChar) >= 0) {
                return ONE_TONE_LABEL;
            }
        }

        int len = Math.min(expected.length(), actual.length());
        for (int i = 0; i < len; i++) {
            if (expected.charAt(i) != actual.charAt(i)) {
                return String.valueOf(expected.charAt(i));
            }
        }
        return expected;
    }

    //發音技巧
    private void processChinesePronunciation(TextView tv_result2) {
        String targetPinyin = "";
        try {
            String feedback = "";
            String diffStatus = diff.getString("status");
            if (diffStatus.equals("all_correct")){
                feedback = "每個字都很標準！";
                tv_result2.setText(feedback);
                totalCorrect++; // 答對加一
            } else if (diffStatus.equals("incorrect_count")) {
                feedback = "字數不對喔";
                tv_result2.setText(feedback);
            } else {
                JSONArray diffIncorrects = diff.getJSONArray("incorrect_pinyin");
                SpannableStringBuilder feedbackcolor = new SpannableStringBuilder();
                // 創建 SpannableStringBuilder 來儲存所有拼音資訊
                SpannableStringBuilder tech_result = new SpannableStringBuilder();
                for (int i = 0; i < diffIncorrects.length(); i++) {
                    JSONObject diffIncorrect = diffIncorrects.getJSONObject(i);
                    String std_bpmf = diffIncorrect.getString("expected_bopomofo");
                    String asr_bpmf = diffIncorrect.getString("actual_bopomofo");
                    //feedbackcolor.append(diffPinyinProcess2(std_bpmf,asr_bpmf));
                    targetPinyin = diffPinyinProcess2(std_bpmf,asr_bpmf);
                    for (int j = 0; j < targetPinyin.length(); j++) {
                        char target = targetPinyin.charAt(j);
                        String[] details = com.eb210.rfinal.PinyinInfo.getPinyinDetails(target);
                        // 創建 SpannableString 來處理文本的樣式
                        SpannableString spannableString = new SpannableString("\n" + target + "發音錯誤" + "\n發音部位: " + details[0] + "\n舌頭和嘴型: " + details[1]);

                        // 設置錯誤單詞的顏色與大小
                        String targetString = String.valueOf(target);
                        spannableString.setSpan(new ForegroundColorSpan(Color.RED), 0, targetString.length() + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        spannableString.setSpan(new AbsoluteSizeSpan(30, true), 0, targetString.length() + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                        // 將處理過的文本添加到 TextView
                        tech_result.append(spannableString);
                    }
                    //feedback += std_bpmf + "唸成" + asr_bpmf + "了\n";
                }
                totalQuestions++; // 每次都要算進題數
                // 更新顯示內容
                scoreTextView.setText("正確題數：" + totalCorrect + "/" + totalQuestions);
                // 將結果顯示到 TextView
                tv_result2.setText(tech_result);
            }
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }


        //查詢正確發音技巧功能
        //char targetPinyin = 'ㄅ'; // 測試的拼音符號
        //String[] details = com.example.myapp.utils.PinyinInfo.getPinyinDetails(targetPinyin);

        // 顯示拼音細節到介面
        //tv_result2.append("發音錯誤"+"\n發音部位: " + details[0] + "\n舌頭和嘴型: " + details[1]);
    }

    private void processTaiwanesePronunciation(TextView tv_result2) {
        try {
            String feedback = "";
            String diffStatus = diff.getString("status");
            if (diffStatus.equals("all_correct")) {
                feedback = "每個字都很標準！";
                tv_result2.setText(feedback);
            } else if (diffStatus.equals("incorrect_count")) {
                feedback = "字數不對喔";
                tv_result2.setText(feedback);
            } else {
                JSONArray diffIncorrects = diff.getJSONArray("incorrect_pinyin");
                SpannableStringBuilder tech_result = new SpannableStringBuilder();
                for (int i = 0; i < diffIncorrects.length(); i++) {
                    JSONObject diffIncorrect = diffIncorrects.getJSONObject(i);
                    String std_tailo = diffIncorrect.getString("expected_tailo");
                    String asr_tailo = diffIncorrect.getString("actual_tailo");

                    String targetPinyin = Arrays.toString(diffTailoProcess2(std_tailo, asr_tailo))
                            .replace("[", "").replace("]", "").trim();

                    String[] diffParts = targetPinyin.split(",");

                    String consonantDiff = diffParts.length > 0 ? diffParts[0].trim() : "";
                    String vowelDiff     = diffParts.length > 1 ? diffParts[1].trim() : "";
                    String toneDiff      = diffParts.length > 2 ? diffParts[2].trim() : "";


                    // 逐個錯誤符號處理：聲母
                    if (!consonantDiff.isEmpty()) {
                        String[] consonants = consonantDiff.split(" ");
                        for (String consonant : consonants) {
                            String[] consonantDetails = tailoInfo.getTaiLoDetails(consonant);
                            SpannableString spannableString = new SpannableString(
                                    "\n" + consonant + "發音錯誤\n發音部位: " + consonantDetails[0] + "\n舌頭和嘴型: " + consonantDetails[1]);

                            // 標紅
                            spannableString.setSpan(new ForegroundColorSpan(Color.RED), 0, consonant.length() + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            spannableString.setSpan(new AbsoluteSizeSpan(30, true), 0, consonant.length() + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            tech_result.append(spannableString);
                        }
                    }

                    // 逐個錯誤符號處理：韻母
                    if (!vowelDiff.isEmpty()) {
                        String[] vowels = vowelDiff.split(" ");
                        for (String vowel : vowels) {
                            String[] vowelDetails = tailoInfo.getTaiLoDetails(vowel);
                            SpannableString spannableString = new SpannableString(
                                    "\n" + vowel + "發音錯誤\n發音部位: " + vowelDetails[0] + "\n舌頭和嘴型: " + vowelDetails[1]);

                            // 標紅
                            spannableString.setSpan(new ForegroundColorSpan(Color.RED), 0, vowel.length() + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            spannableString.setSpan(new AbsoluteSizeSpan(30, true), 0, vowel.length() + 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            tech_result.append(spannableString);
                        }
                    }

                    // 逐個錯誤符號處理：聲調
                    if (!toneDiff.isEmpty()) {
                        String[] tones = toneDiff.split(" ");
                        for (String tone : tones) {
                            String[] toneDetails = tailoInfo.getTaiLoDetails(tone);
                            SpannableString spannableString = new SpannableString(
                                    "\n" + tone + "聲 發音錯誤\n漢語調類: " + toneDetails[0] + "\n發音技巧-: " + toneDetails[1]);

                            // 標紅
                            spannableString.setSpan(new ForegroundColorSpan(Color.RED), 0, tone.length() + 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            spannableString.setSpan(new AbsoluteSizeSpan(30, true), 0, tone.length() + 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            tech_result.append(spannableString);
                        }
                    }
                }
                tv_result2.setText(tech_result);
            }
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
    }





    //中文 發音技巧功能 比較字串並回傳
    private String diffPinyinProcess2(String std_bpmf, String asr_bpmf) {
        int lenstd = std_bpmf.length();
        int lenasr = asr_bpmf.length();

        // 若長度不同，回傳空字串
        if (lenstd != lenasr) {
            return std_bpmf;
        } else {
            StringBuilder diffChars = new StringBuilder();
            for (int i = 0; i < lenstd; i++) {
                char stdChar = std_bpmf.charAt(i);
                char asrChar = asr_bpmf.charAt(i);
                if (stdChar != asrChar) {
                    diffChars.append(stdChar); // 儲存不同的字元
                }
            }
            return diffChars.toString(); // 回傳儲存的不同字元
        }
    }
    // 台語發音技巧功能，比較字串並回傳不同部分
    private static String[] diffTailoProcess2(String std_tailo, String asr_tailo) {
        std_tailo = std_tailo.toLowerCase(); // 忽略大小寫
        asr_tailo = asr_tailo.toLowerCase(); // 忽略大小寫

        // 使用更新的 splitTaiLoPinyin 函數
        String[][] stdParts = splitTaiLoPinyin(std_tailo); // 標準發音
        String[][] asrParts = splitTaiLoPinyin(asr_tailo); // 實際發音

        String consonantDiff = "";
        String vowelDiff = "";
        String toneDiff = "";

        // 比較聲母、韻母和聲調，對每個單詞分別處理
        for (int i = 0; i < stdParts.length; i++) {
            // 比較聲母
            if (!stdParts[i][0].equals(asrParts[i][0])) {
                consonantDiff += stdParts[i][0] + " "; // 若不同，記錄標準發音的聲母
            }

            // 比較韻母（不含聲調）
            String stdVowel = stdParts[i][1].replaceAll("[0-9]", "");
            String asrVowel = asrParts[i][1].replaceAll("[0-9]", "");
            if (!stdVowel.equals(asrVowel)) {
                vowelDiff += stdVowel + " ";   // 若不同，記錄標準發音的韻母（不含聲調）
                // vowelDiff += stdParts[i][1] + " "; // 若不同，記錄標準發音的韻母（含聲調）
            }

            // 比較聲調
            String stdTone = stdParts[i][1].replaceAll("[^0-9]", "");
            String asrTone = asrParts[i][1].replaceAll("[^0-9]", "");
            if (!stdTone.equals(asrTone)) {
                toneDiff += stdTone + " "; // 若不同，記錄標準發音的聲調
            }
        }

        return new String[]{consonantDiff.trim(), vowelDiff.trim(), toneDiff.trim()};
    }





    private SpannableString diffPinyinProcess(String std_bpmf, String asr_bpmf){
        int lenstd = std_bpmf.length();
        int lenasr = asr_bpmf.length();
        SpannableString resultText = new SpannableString(std_bpmf + "唸成" + asr_bpmf + "了\n");
        if (lenstd != lenasr){
            return resultText;
        } else {
            List<ForegroundColorSpan> colorSpanList = new ArrayList<>();
            colorSpanList.add(new ForegroundColorSpan(Color.RED));    // 顏色1
            colorSpanList.add(new ForegroundColorSpan(Color.GREEN));  // 顏色2
            colorSpanList.add(new ForegroundColorSpan(Color.BLUE));   // 顏色3
            colorSpanList.add(new ForegroundColorSpan(Color.MAGENTA)); // 顏色4
            colorSpanList.add(new ForegroundColorSpan(Color.RED));    // 顏色1
            colorSpanList.add(new ForegroundColorSpan(Color.GREEN));  // 顏色2
            colorSpanList.add(new ForegroundColorSpan(Color.BLUE));   // 顏色3
            colorSpanList.add(new ForegroundColorSpan(Color.MAGENTA)); // 顏色4
            for (int i = 0;i < lenstd;i++){
                char stdChar = std_bpmf.charAt(i);
                char asrChar = asr_bpmf.charAt(i);
                int stdCharPosition = resultText.toString().indexOf(stdChar);
                int asrCharPosition = resultText.toString().lastIndexOf(asrChar);
                Log.d("Coloring", "Position of stdChar " + stdChar + " is " + resultText.toString().indexOf(stdChar));
                Log.d("Coloring", "Position of asrChar " + asrChar + " is " + resultText.toString().lastIndexOf(asrChar));
                if (stdChar != asrChar){
                    //resultText.setSpan(colorSpanList.get(i),resultText.toString().indexOf(stdChar),resultText.toString().indexOf(stdChar)+1,Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    //resultText.setSpan(colorSpanList.get(i),resultText.toString().lastIndexOf(asrChar),resultText.toString().lastIndexOf(asrChar)+1,Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    resultText.setSpan(colorSpanList.get(i),stdCharPosition,stdCharPosition+1,Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    resultText.setSpan(colorSpanList.get(i+4),asrCharPosition,asrCharPosition+1,Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            return resultText;
        }
    }
    private static final String[] CONSONANTS = {
            "tsh", "chh", "ph", "th", "kh", "ts", "ch", "ng",
            "b", "p", "t", "k", "m", "n", "l", "s", "g", "h", "j"
    };

    private static String[][] splitTaiLoPinyin(String phrase) {
        String[] words = phrase.split("-");
        String[][] result = new String[words.length][2];

        for (int i = 0; i < words.length; i++) {
            String word = removeTone(words[i].toLowerCase());
            result[i] = splitInitialFinal(word);
        }
        return result;
    }

    private static String removeTone(String input) {
        if (input == null || input.isEmpty()) return input;
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD);
        return normalized.replaceAll("\\p{M}", "");
    }

    private static String[] splitInitialFinal(String syllable) {
        for (String consonant : CONSONANTS) {
            if (syllable.startsWith(consonant)) {
                return new String[]{consonant, syllable.substring(consonant.length())};
            }
        }
        return new String[]{"", syllable};
    }

    private SpannableString diffTailoProcess(String std_tailo, String asr_tailo) {
        std_tailo = std_tailo.toLowerCase(); // 忽略大小寫
        asr_tailo = asr_tailo.toLowerCase(); // 忽略大小寫

        String[] stdSyllables = std_tailo.split("-");
        String[] asrSyllables = asr_tailo.split("-");

        StringBuilder resultBuilder = new StringBuilder();
        int minLength = Math.min(stdSyllables.length, asrSyllables.length);

        boolean isPerfectMatch = true; // 假設兩者發音完全一致
        int currentOffset = 0;

        // 拼接標準發音和實際發音的比較
        for (int i = 0; i < minLength; i++) {
            String[][] stdParts = splitTaiLoPinyin(stdSyllables[i]);  // 返回的是二維陣列
            String[][] asrParts = splitTaiLoPinyin(asrSyllables[i]);

            // 如果標準發音和 ASR 發音不相同，則顯示 "唸成"
            if (!stdSyllables[i].equals(asrSyllables[i])) {
                resultBuilder.append(stdSyllables[i]).append("唸成").append(asrSyllables[i]).append("\n");
                isPerfectMatch = false; // 標記為不完全匹配
            }

            currentOffset += stdSyllables[i].length() + 2 + asrSyllables[i].length(); // 加上 " 唸成 " 和換行符號
        }

        // 如果沒有錯誤，顯示 "唸得非常標準"
        if (isPerfectMatch) {
            resultBuilder.append("唸得非常標準");
        }

        SpannableString resultText = new SpannableString(resultBuilder.toString());

        currentOffset = 0; // 重設 offset 用於標註顏色

        // 比較每個拼音並標註不同部分
        for (int i = 0; i < minLength; i++) {
            String[][] stdParts = splitTaiLoPinyin(stdSyllables[i]);
            String[][] asrParts = splitTaiLoPinyin(asrSyllables[i]);

            // 計算聲母和韻母的起始和結束位置
            int stdStart = currentOffset;
            int stdEnd = stdStart + stdParts[0][0].length() + stdParts[0][1].length();
            int asrStart = stdEnd + 2; // "唸成" 的長度是 3
            int asrEnd = asrStart + asrParts[0][0].length() + asrParts[0][1].length();

            // 如果聲母不同，標註紅色
            if (!stdParts[0][0].equals(asrParts[0][0])) {
                resultText.setSpan(new ForegroundColorSpan(Color.RED), stdStart, stdStart + stdParts[0][0].length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                resultText.setSpan(new ForegroundColorSpan(Color.RED), asrStart, asrStart + asrParts[0][0].length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            // 如果韻母不同，標註藍色
            if (!stdParts[0][1].equals(asrParts[0][1])) {
                resultText.setSpan(new ForegroundColorSpan(Color.BLUE), stdStart + stdParts[0][0].length(), stdEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                resultText.setSpan(new ForegroundColorSpan(Color.BLUE), asrStart + asrParts[0][0].length(), asrEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            // 更新 offset
            currentOffset += stdSyllables[i].length() + 3 + asrSyllables[i].length(); // 加上 " 唸成 " 和換行符號
        }

        return resultText;
    }
    //選擇題目
    /*
    private void reloadQuestions() {
        // 清空現有題目
        FruitChineseOrigin.clear();
        FruitEnglishOrigin.clear();
        FruitChinese.clear();
        FruitEnglish.clear();

        // 重設題目編號
        fruitNo = 0;

        // 載入新題目
        AssetManager assetManager = getAssets();
        try {
            InputStream inputStream = assetManager.open(themeFiles.get(currentTheme));
            String text = loadTextFile(inputStream);
            FruitAll = text.split("\n| ");
            inputStream.close();
        } catch (IOException e) {
            e.printStackTrace();
        }

        // 重新組織題目
        for(int i = 0; i < FruitAll.length; i++){
            if(i % 2 == 0){
                FruitChineseOrigin.add(FruitAll[i].trim());
            } else {
                FruitEnglishOrigin.add(FruitAll[i].trim());
            }
        }

        // 打亂順序
        ArrayRandom();

        // 顯示第一題
        GetFirstFruit();
    }
    */













    // 文檔讀入
    private String loadTextFile(InputStream inputStream) throws IOException {
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        byte[] bytes = new byte[4096];
        int len = 0;
        while ((len = inputStream.read(bytes)) > 0) {
            byteArrayOutputStream.write(bytes, 0, len);
        }
        return new String(byteArrayOutputStream.toByteArray(), "UTF8");
    }

    // 撥放音檔
    /** 伺服器辨識失敗：關掉「處理中」、麥克風恢復可以按，請使用者再念一次。 */
    private void onRecognitionFailed() {
        if (progressDialog != null && progressDialog.isShowing()) {
            progressDialog.dismiss();
        }
        Glide.with(this).clear(IV2);
        IV2.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
        recordStatus = 0;
        tvPracticeHint.setText("沒有辨識出來\n請靠近手機\n按麥克風再念一次");
        Toast.makeText(this, "沒有辨識出來，請再念一次", Toast.LENGTH_SHORT).show();
    }

    /** 單詞練習的圖解說明(gameillu)。 */
    private void showGameIllustration() {
        View alert = LayoutInflater.from(this).inflate(R.layout.gameillu, null);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(alert).show();
        alert.findViewById(R.id.gBT1).setOnClickListener(view -> dialog.dismiss());
    }

    private void GetFirstFruit(){
        if (fruitNo < 0 || fruitNo >= FruitEnglish.size()) {
            Log.e("GetFirstFruit", "fruitNo 超出範圍: " + fruitNo);
            return;
        }
        IV1.setEnabled(false); // 防止連點

        String uri = "@drawable/" + FruitEnglish.get(fruitNo); //圖片路徑和名稱
        String uri2 = "@raw/" + FruitEnglish.get(fruitNo) + "0"; //音檔路徑和名稱
        nowwav = FruitEnglish.get(fruitNo) + "0.wav";
        firebase_nowwavname = FruitEnglish.get(fruitNo);
        firebase_nowwavname_ch = FruitChinese.get(fruitNo);
        T1.setText(" ");
        int imageResource = getResources().getIdentifier(uri, null, getPackageName()); //取得圖片Resource位子
        int soundIDResource = getResources().getIdentifier(uri2, null, getPackageName());

        if (soundIDResource == 0) {
            Log.e("GetFirstFruit", "找不到音檔資源: " + uri2);
            TV1.setText(PolyphoneText.withNeutralZi(MainActivitya.this, FruitChinese.get(fruitNo)));
            atestV.setText("第"+ (fruitNo + 1) + "題（無音檔）");
            IV1.setEnabled(true);
            return;
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                soundPool = new SoundPool.Builder()
                        .setMaxStreams(10)
                        .build();
            } else {
                soundPool = new SoundPool(10, AudioManager.STREAM_MUSIC, 1);
            }

            // 判斷是否需要個人化調整（radio 按鈕可能未選取）
            boolean playAdjusted = false;
            int selectedSoundbtn = soundbtngroup.getCheckedRadioButtonId();
            if (selectedSoundbtn != -1) {
                RadioButton selectedBtn = findViewById(selectedSoundbtn);
                if (selectedBtn != null) {
                    playAdjusted = selectedBtn.getText().toString().equals("個人化調整");
                }
            }

            String filepath = null;
            if (playAdjusted && FreqLinearMapping.gain_curve != null) {
                try {
                    frequencyAdjuster.loadAudio(soundIDResource, this);
                    frequencyAdjuster.doSTFT();
                    frequencyAdjuster.doAdjust();
                    frequencyAdjuster.doistft();
                    filepath = frequencyAdjuster.outputToFile("adjust_audio.wav");
                } catch (Exception e) {
                    // 個人化調整運算失敗時，退回播放原始音檔，而不是讓整個畫面崩潰
                    Log.e("FreqAdjust", "個人化調整失敗，改播放原始音檔", e);
                    filepath = null;
                }
            }

            final boolean useAdjusted = playAdjusted && filepath != null;
            final String finalFilepath = filepath;
            if (useAdjusted && FreqLinearMapping.demoInPractice) {
                // 展示用的示範聽損還開著：提醒這不是使用者自己的補償，避免忘記關
                Toast.makeText(this, "示範聽損中（展示用），回聽力測試按「回到我的結果」恢復", Toast.LENGTH_SHORT).show();
            }

            try{
                if (useAdjusted){
                    soundID = soundPool.load(finalFilepath, 1);
                } else {
                    soundID = soundPool.load(this, soundIDResource, 1);
                }
                atestV.setText("有聲音");
            } catch (Exception e) {
                atestV.setText("沒聲音");
                e.printStackTrace();
            }

            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }

            CheckBox cbSlow = findViewById(R.id.cbSlow);
            if (cbSlow.isChecked()) {
                // 慢速：0.6 倍、音高不變(SoundPool 放慢會連音高一起變低)
                if (useAdjusted) {
                    practiceAudio.playFile(new File(finalFilepath), true);
                } else {
                    practiceAudio.playResource(soundIDResource, true);
                }
            } else {
                soundPool.play(soundID, 1, 1, 1, 0, 1);
            }
            TV1.setText(PolyphoneText.withNeutralZi(MainActivitya.this, FruitChinese.get(fruitNo)));
            atestV.setText("第"+ (fruitNo + 1) + "題");
            IV2.setImageDrawable(getResources().getDrawable(R.drawable.microphone));
            recordStatus = 0;
            // 一行約 15 個字(含注音)就會擠到下一行，在語意的地方自己分行，不讓單字掉到下一行
            tvPracticeHint.setText("按下方麥克風跟著念\n念完再按一次\n想再聽一次就再按「開始」");
        } finally {
            IV1.setEnabled(true); // 不論播放流程是否發生例外，都要重新啟用，避免按鈕永久卡死
        }
    }

    // repeat record voice
    private void repeatAudio(String url){
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            soundPool = new SoundPool.Builder()
                    .setMaxStreams(10)
                    .build();
        } else {
            soundPool = new SoundPool(10, AudioManager.STREAM_MUSIC, 1);
        }

        try{
            soundID = soundPool.load(url, 1);
            //soundID = soundPool.load("/data/user/0/com.example.rfinal/files/abc.wav_adjust", 1);
            atestV.setText("有聲音");
        } catch (Exception e) {
            atestV.setText("沒聲音");
            e.printStackTrace();
        }
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        soundPool.play(soundID, 1, 1, 1, 0, 1);

    }
    // 圓角轉換函式，帶入Bitmap圖片及圓角數值則回傳圓角圖，回傳Bitmap再置入ImageView
    public static Bitmap getRoundedCornerBitmap(Bitmap bitmap,float roundPx)
    {
        Bitmap output = Bitmap.createBitmap(bitmap.getWidth(),
                bitmap.getHeight(),
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        final int color = 0xff424242;
        final Paint paint = new Paint();
        final Rect rect = new Rect(0, 0, bitmap.getWidth(),
                bitmap.getHeight());
        final RectF rectF = new RectF(rect);
        paint.setAntiAlias(true);
        canvas.drawARGB(0, 0, 0, 0);
        paint.setColor(color);
        canvas.drawRoundRect(rectF, roundPx, roundPx, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(bitmap, rect, rect, paint);
        return output;
    }

    /** 「中文」主題每輪出幾題；題庫比這個多時，優先出最久沒練過的詞，重新進入才不會一直是同一批。 */
    private static final int CHINESE_ROUND_SIZE = 7;
    private static final String PREF_WORD_LAST_USED = "wordLastUsed_";

    // 將播放的順序打亂
    private void ArrayRandom(){
        int n = FruitChineseOrigin.size();
        ArrayList<Integer> RandomIndex = new ArrayList<Integer>(n);
        for(int i = 0; i < n; i++){
            RandomIndex.add(i);
        }
        Collections.shuffle(RandomIndex);
        if ("中文".equals(currentThemeName) && n > CHINESE_ROUND_SIZE) {
            RandomIndex = pickLeastRecentlyUsed(RandomIndex, CHINESE_ROUND_SIZE);
        }
        for(int i = 0; i < RandomIndex.size(); i++){
            FruitChinese.add(FruitChineseOrigin.get(RandomIndex.get(i)));
            FruitEnglish.add(FruitEnglishOrigin.get(RandomIndex.get(i)));
        }
    }

    /**
     * 從已打亂的題目中挑 count 題：上次出現時間越早(沒出過的最優先)越先選，同樣久的維持打亂後的隨機順序；
     * 選中的題目記下這次的時間，存在 SharedPreferences(依主題分開)。
     */
    private ArrayList<Integer> pickLeastRecentlyUsed(ArrayList<Integer> shuffled, int count) {
        SharedPreferences prefs = UserProfiles.prefs(this, UserProfiles.MAIN_PREFS);
        final Map<String, Long> lastUsed = new HashMap<>();
        try {
            org.json.JSONObject saved = new org.json.JSONObject(prefs.getString(PREF_WORD_LAST_USED + currentThemeName, "{}"));
            java.util.Iterator<String> keys = saved.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                lastUsed.put(k, saved.getLong(k));
            }
        } catch (org.json.JSONException e) {
            Log.e("ArrayRandom", "讀取出題紀錄失敗，當作都沒出過", e);
        }
        ArrayList<Integer> ordered = new ArrayList<>(shuffled);
        Collections.sort(ordered, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                Long ta = lastUsed.get(FruitEnglishOrigin.get(a));
                Long tb = lastUsed.get(FruitEnglishOrigin.get(b));
                return Long.compare(ta == null ? 0 : ta, tb == null ? 0 : tb); // 穩定排序：時間相同時保留隨機順序
            }
        });
        ArrayList<Integer> picked = new ArrayList<>(ordered.subList(0, count));
        Collections.shuffle(picked);
        long now = System.currentTimeMillis();
        for (int i : picked) {
            lastUsed.put(FruitEnglishOrigin.get(i), now);
        }
        prefs.edit().putString(PREF_WORD_LAST_USED + currentThemeName, new org.json.JSONObject(lastUsed).toString()).apply();
        Log.d("ArrayRandom", "本輪題目：" + picked.size() + " / " + shuffled.size());
        return picked;
    }
    //等待旋轉
    private void startRot(){
        circle_anim = AnimationUtils.loadAnimation(this, R.anim.anim_round_rotate);
        LinearInterpolator interpolator = new LinearInterpolator();  //设置匀速旋转，在xml文件中设置会出现卡顿
        circle_anim.setInterpolator(interpolator);
        if (circle_anim != null) {
            IV2.startAnimation(circle_anim);  //开始动画
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (practiceAudio != null) {
            practiceAudio.release();
        }
        if (recorder != null) {
            try { recorder.stopRecording(); } catch (Exception e) { /* 忽略，Activity 已在關閉 */ }
            recorder = null;
        }
        if (progressDialog != null && progressDialog.isShowing()) {
            try { progressDialog.dismiss(); } catch (Exception e) { }
        }
        if (mistakeDbHelper != null) {
            mistakeDbHelper.close();
            mistakeDbHelper = null;
        }
    }

}

class FrequencyAdjuster extends BaseActivity{
    private int frequency_rate;
    private int frame_size;
    private int frame_hop_size;
    private int valid_db;
    private byte[] original_audio;
    private byte[] adjusted_audio;
    private double[] orig_audio_float;
    private Complex[][] orig_audio_stft;
    private double[] adjusted_audio_float;
    public Complex[][] adjusted_audio_stft;
    private double[] user_hearing_threshold;
    public int fft_count;



    public FrequencyAdjuster(){
        this.frequency_rate = 16000;
        this.frame_size = 1024;
        this.frame_hop_size = 256;
        this.valid_db = FreqLinearMapping.COMPENSATION_THRESHOLD_DB;
        //this.user_hearing_threshold = new double[]{0, 50, 40, 10, 10, 10, 10};
    }

    public FrequencyAdjuster(int rate, int frame_size, int hop_size, int threshold_db){
        this.frequency_rate = rate;
        this.frame_size = frame_size;
        this.frame_hop_size = hop_size;
        this.valid_db = threshold_db;
        this.fft_count = (frame_size/2)+1;
    }

    public void loadAudio(int resId, Context context){
        if (resId == 0) {
            Log.e("FreqAdjust", "無效的資源 ID（resId == 0），請確認音檔名稱與是否存在於 res/raw");
            return; // 提早結束，避免崩潰
        }
        AssetFileDescriptor afd = context.getResources().openRawResourceFd(resId);

        int filesize = (int) afd.getLength();
        Log.d("FreqAdjust", "filesize is " + filesize);
        original_audio = new byte[filesize];

        try {
            FileInputStream FileinputStream = afd.createInputStream();;
            FileinputStream.read(original_audio);

            FileinputStream.close();
        } catch (IOException e) {
            e.printStackTrace();
        }

        // 示範音檔是 WAV(16 kHz、16-bit、單聲道)，前 44 bytes 是檔頭，不是聲音；原本把檔頭也當樣本讀，開頭會多一小段雜訊
        int headerBytes = filesize >= 44 && original_audio[0] == 'R' && original_audio[1] == 'I'
                && original_audio[2] == 'F' && original_audio[3] == 'F' ? 44 : 0;
        int shortArraySize = (filesize - headerBytes) / 2;

        Log.d("FreqAdjust", "shortArraySize = " + shortArraySize);

        orig_audio_float = new double[shortArraySize];

        for (int i = 0; i < shortArraySize; i++) {
            // Convert each pair of bytes to a short value
            int p = headerBytes + i * 2;
            short sample = (short) ((original_audio[p] & 0xFF) | (original_audio[p + 1] << 8));
            // Normalize to range [-1.0, 1.0]
            double normalizedSample = sample / 32768.0;
            orig_audio_float[i] = normalizedSample;
        }
        Log.d("FreqAdjust", "Complete to loadAudio");

    }

    public void doSTFT(){
        if (orig_audio_float == null) {
            Log.e("FreqAdjust", "doSTFT 跳過：loadAudio 未成功（orig_audio_float 為 null）");
            return;
        }

        Log.d("FreqAdjust", "Start to do STFT");

        AudioTransformer audioTransformer = new AudioTransformer(this.frequency_rate, this.frame_size, this.frame_hop_size);

        Log.d("FreqAdjust", "Complete init AudioTransformer");
        Log.d("FreqAdjust", "Start to do STFT (call function)");
        Log.d("FreqAdjust", "orig_audio_float的長度是" + orig_audio_float.length);
        Complex[][] stftResult = audioTransformer.STFT(orig_audio_float);
        Log.d("FreqAdjust", "STFT completed (call function)");

        orig_audio_stft = stftResult;
    }

    public void doAdjust(){
        if (orig_audio_stft == null) {
            Log.e("FreqAdjust", "doAdjust 跳過：doSTFT 未成功（orig_audio_stft 為 null）");
            return;
        }
        if (FreqLinearMapping.gain_curve == null) {
            Log.e("FreqAdjust", "doAdjust 跳過：尚未進行聽力測試（gain_curve 為 null）");
            return;
        }
        double[] dbs = FreqLinearMapping.gain_curve;
        adjusted_audio_stft = new Complex[orig_audio_stft.length][orig_audio_stft[0].length];
        double[] plus = new double[513];

        System.out.println("125hz的dbs是：" + dbs[Hz2Index(125, frequency_rate, 1024)]);
        // gain_curve 已經是處方公式算好的增益(dB)，直接套用；上下限再保險夾一次(微調可以讓頻段比原音小聲，下限 −6 dB)
        for (int i = 0; i < 513; i++) {
            plus[i] = Math.min(Math.max(-FreqLinearMapping.ADJUST_RANGE_DB, dbs[i]), FreqLinearMapping.MAX_COMPENSATION_GAIN_DB);
        }

        // WDRC 開啟時，每一幀依各頻段當下的大小聲決定增益(0 ~ 固定增益之間)；關閉時每幀都用固定增益
        double[][] frameGains = null;
        if (FreqLinearMapping.wdrcEnabled) {
            double[][] power = new double[orig_audio_stft.length][513];
            for (int i = 0; i < orig_audio_stft.length; i++) {
                for (int j = 0; j < 513; j++) {
                    double m = orig_audio_stft[i][j].abs();
                    power[i][j] = m * m;
                }
            }
            frameGains = Wdrc.frameGains(power, plus, (double) frequency_rate / 1024, 1000.0 * frame_hop_size / frequency_rate);
            Log.d("FreqAdjust", "WDRC 開啟：" + orig_audio_stft.length + " 幀");
        }

        for (int i = 0; i < orig_audio_stft.length; i++) {
            double[] g = frameGains != null ? frameGains[i] : plus;
            for (int j = 0; j < orig_audio_stft[0].length; j++) {
                adjusted_audio_stft[i][j] = signalPlus(g[j], orig_audio_stft[i][j], null);
            }
        }
    }

    private static double[] setDbsF2(double[] x, double[] y, double[] xSmooth) {
        org.apache.commons.math3.analysis.interpolation.LinearInterpolator interpolator = new org.apache.commons.math3.analysis.interpolation.LinearInterpolator();
        PolynomialSplineFunction function = interpolator.interpolate(x, y);

        for (int i = 0; i < xSmooth.length; i++) {
            xSmooth[i] = i;
        }

        double[] ySmooth = new double[xSmooth.length];
        for (int i = 0; i < xSmooth.length; i++) {
            ySmooth[i] = function.value(xSmooth[i]);
        }

        return ySmooth;
    }

    private static int Hz2Index(double hz, int frequencyRate, int frameSize) {
        // 將頻率轉換為相應的索引
        //System.out.println("傳入的頻率 = " + hz);
        hz /= (frequencyRate / (double) frameSize);

        // 將索引轉換為整數並返回
        return (int) hz;
    }

    public static double ItoR(Complex val) {
        double R_signal;

        R_signal = Math.sqrt(Math.pow(val.getReal(), 2) + Math.pow(val.getImaginary(), 2));

        return R_signal;
    }

    private static Complex signalPlus(double plus, Complex originalSignal, Complex prefSignal) {
        // 下面原本的算法先除以參考頻率(125Hz)的振幅再乘回來，兩者互相抵消，結果就是乘上 10^(plus/20)。
        // 但參考振幅為 0(靜音幀)時會算出 NaN，讓整幀變成無聲，所以直接乘增益。
        return originalSignal.multiply(Math.pow(10, plus / 20));
    }

    private static Complex[] createFullSpectrum(Complex[] positiveSpectrum) {
        int n = positiveSpectrum.length;

        // 補滿雙邊頻譜，包括正頻率和鏡像的負頻率
        Complex[] fullSpectrum = new Complex[2 * n - 2];

        // 將正頻率複製到完整頻譜的左半邊
        System.arraycopy(positiveSpectrum, 0, fullSpectrum, 0, n);

        // 將正頻率鏡像反轉到完整頻譜的右半邊
        for (int i = n; i < (2*n)-2; i++) {
            if (positiveSpectrum[2 * n - 1 - i] == null){
                positiveSpectrum[2 * n - 1 - i] = new Complex(0, 0);
            }
            fullSpectrum[i] = positiveSpectrum[2 * n - 1 - i].conjugate(); // 鏡像反轉
        }

        return fullSpectrum;
    }

    public void doistft() {
        int numFrames = adjusted_audio_stft.length;
        System.out.println("numFrames = " + numFrames);
        //int frameSize = adjusted_audio_stft[0].length;
        int frameSize = (adjusted_audio_stft[0].length-1)*2;
        System.out.println("frameSize = " + frameSize);
        int hopSize = 256;
        int overlap = frameSize - hopSize; // 重疊部分

        // 計算信號長度，考慮重疊
        int signalLength = numFrames * hopSize + frameSize;
        System.out.println("signalLength(ISTFT) = " + signalLength);

        // Initialize the ISTFT result array
        double[] resultSignal = new double[signalLength];

        for (int i = 0; i < numFrames; i++) {
            // Perform inverse FFT on each frequency bin
            Complex[] fullComplexs = createFullSpectrum(adjusted_audio_stft[i]);

            //double[] ifftResult = performInverseFFT(adjusted_audio_stft[i]);
            double[] ifftResult = performInverseFFT(fullComplexs);

            // Add the result to the correct position
            int startPos = i * hopSize;
            System.out.print("startPos = " + startPos + ", ");
            System.out.print("frame index = " + i);
            System.out.println();
            for (int j = 0; j < frameSize; j++) {
                resultSignal[startPos + j] += ifftResult[j];
            }
        }
        // STFT 每一幀都乘了 Hann 視窗，hop 256 時重疊相加後約是原本的 2 倍(+6 dB)。
        // 除以各位置的視窗總和還原成原本的大小，增益 0 dB 時輸出才會跟原音檔一樣大聲。
        double[] windowSum = new double[signalLength];
        for (int i = 0; i < numFrames; i++) {
            for (int j = 0; j < frameSize; j++) {
                windowSum[i * hopSize + j] += 0.5 * (1 - Math.cos(2 * Math.PI * j / (frameSize - 1)));
            }
        }
        for (int i = 0; i < signalLength; i++) {
            if (windowSum[i] > 1e-2) {
                resultSignal[i] /= windowSum[i];
            }
        }
        adjusted_audio_float = resultSignal;

        System.out.println("陣列長度：" + adjusted_audio_float.length);
    }

    private static double[] performInverseFFT(Complex[] complexData) {
        if (complexData == null) {
            // 處理 complexData 為 null 的情況，例如拋出 IllegalArgumentException 或返回一個預設的陣列
            throw new IllegalArgumentException("Input complexData is null");
        }

        // Perform inverse FFT
        FastFourierTransformer transformer = new FastFourierTransformer(DftNormalization.STANDARD);
        Complex[] ifftResult = transformer.transform(complexData, TransformType.INVERSE);

        // Convert the complex result to real part
        double[] realPart = new double[ifftResult.length];
        for (int i = 0; i < ifftResult.length; i++) {
            realPart[i] = ifftResult[i].getReal();
        }

        return realPart;
    }

    public String outputToFile(String filePath){
        // 維持標準音量：示範音檔已接近滿刻度，補償無法讓整體更大聲，所以把整段的平均音量(RMS)對齊原音，
        // 補償只改變高低頻之間的比例，整體音量交給手機音量。離線試算：對齊後限幅器只需壓 0~7.5 dB(原本 10~26 dB)
        // 轉回聲音後尾端多了補零的部分，只比較跟原音等長的範圍
        double origRms = rms(orig_audio_float, orig_audio_float.length);
        double adjRms = rms(adjusted_audio_float, Math.min(orig_audio_float.length, adjusted_audio_float.length));
        if (origRms > 0 && adjRms > 0) {
            double k = origRms / adjRms;
            for (int i = 0; i < adjusted_audio_float.length; i++) {
                adjusted_audio_float[i] *= k;
            }
            Log.d("FreqAdjust", String.format(java.util.Locale.US, "音量對齊原音：%.1f dB", 20 * Math.log10(k)));
        }
        // 對齊後少數波峰仍可能超過 ±1.0，用限幅器平滑壓下來，取代轉 16-bit 時的硬截斷
        OutputLimiter.Stats stats = OutputLimiter.process(adjusted_audio_float, frequency_rate);
        Log.d("FreqAdjust", "輸出限幅：" + stats);
        //writeNormalizedAudio(adjusted_audio_float, new AudioFormat(frequency_rate, 16, 1, true, false), filePath);
        return writeNormalizedAudio(adjusted_audio_float, new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .setSampleRate(frequency_rate)
                .build(), filePath);
    }

    private static double rms(double[] x, int n) {
        if (x == null || n <= 0) {
            return 0;
        }
        double s = 0;
        for (int i = 0; i < n; i++) {
            s += x[i] * x[i];
        }
        return Math.sqrt(s / n);
    }

    private static String writeNormalizedAudio(double[] normalizedAudio, AudioFormat format, String filePath) {
        byte[] audioBytes = convertTo16BitPCM(normalizedAudio);

        return (writeWavFile(audioBytes, format.getSampleRate(), filePath));

    }

    public static String writeWavFile(byte[] audioData, int sampleRate, String filePath) {
        //String filepath = context.getFilesDir() + "/" + fileName;

        File outputFile;

        try {
            outputFile = File.createTempFile("adjusted", "wav");
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        Log.d("FreqAdjust", "輸出檔案位置：" + outputFile.getAbsolutePath());

        try (FileOutputStream fileOutputStream = new FileOutputStream(outputFile)) {
            // Write WAV header
            fileOutputStream.write(generateWavHeader(audioData.length, sampleRate));

            // Write audio data
            fileOutputStream.write(audioData);

            Log.d("FreqAdjust", "Finished write to wav");

        } catch (IOException e) {
            e.printStackTrace();
        }

        return outputFile.getAbsolutePath();
    }

    private static byte[] generateWavHeader(int audioDataSize, int sampleRate) {
        int totalDataLen = audioDataSize + 36;
        int byteRate = sampleRate * 2;

        ByteBuffer headerBuffer = ByteBuffer.allocate(44);
        headerBuffer.order(ByteOrder.LITTLE_ENDIAN);

        // ChunkID "RIFF"
        headerBuffer.put("RIFF".getBytes());
        // ChunkSize
        headerBuffer.putInt(totalDataLen);
        // Format "WAVE"
        headerBuffer.put("WAVE".getBytes());
        // Subchunk1ID "fmt "
        headerBuffer.put("fmt ".getBytes());
        // Subchunk1Size (16 for PCM)
        headerBuffer.putInt(16);
        // AudioFormat (PCM = 1)
        headerBuffer.putShort((short) 1);
        // NumChannels
        headerBuffer.putShort((short) 1); // Mono
        // SampleRate
        headerBuffer.putInt(sampleRate);
        // ByteRate
        headerBuffer.putInt(byteRate);
        // BlockAlign
        headerBuffer.putShort((short) 2);
        // BitsPerSample
        headerBuffer.putShort((short) 16);
        // Subchunk2ID "data"
        headerBuffer.put("data".getBytes());
        // Subchunk2Size
        headerBuffer.putInt(audioDataSize);

        return headerBuffer.array();
    }

    private static byte[] convertTo16BitPCM(double[] normalizedAudio) {
        byte[] audioBytes = new byte[normalizedAudio.length * 2];
        for (int i = 0; i < normalizedAudio.length; i++) {
            // 將浮點數值映射到16位元PCM的範圍內；outputToFile 已先限幅，這裡的截斷只是保險
            double scaledValue = normalizedAudio[i] * Short.MAX_VALUE;
            short sample = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, scaledValue));
            audioBytes[i * 2] = (byte) (sample & 0xFF);
            audioBytes[i * 2 + 1] = (byte) ((sample >> 8) & 0xFF);
        }
        return audioBytes;
    }
}

class AudioTransformer {
    private int frequency_rate;
    private int frame_size;
    private int frame_hop_size;

    public AudioTransformer(int frequency_rate, int frame_size, int frame_hop_size){
        this.frequency_rate = frequency_rate;
        this.frame_size = frame_size;
        this.frame_hop_size = frame_hop_size;
    }

    public Complex[][] STFT(double[] audioSignal){
        return calculateSTFT(audioSignal, frame_size, frame_hop_size, frame_size);
    }

    private static Complex[][] calculateSTFT(double[] signal, int windowSize, int hopSize, int fftSize) {
        Log.d("FreqAdjust", "Go into calculateSTFT function");
        int signalLength = signal.length;
        Log.d("FreqAdjust", "SignalLength is "+signalLength);
        int numFrames = (int) Math.ceil((double) (signalLength - windowSize) / hopSize) + 1;
        numFrames = (int) Math.ceil((double) signalLength / hopSize);
        Log.d("FreqAdjust", "numFrames is "+numFrames);
        System.out.println("numFrames = " + numFrames);
        System.out.println("signalLength = " + signalLength);
        System.out.println("windowSize = " + windowSize);
        System.out.println("hopSize = " + hopSize);
        System.out.println("fftSize = " + fftSize);

        // Initialize the output STFT matrix
        Complex[][] stftMatrix = new Complex[numFrames][fftSize/2+1];

        // Apply zero padding to the signal
        int paddedSignalLength = numFrames * hopSize + windowSize;
        //paddedSignalLength = numFrames * hopSize;
        System.out.println("paddedSignalLength = " + paddedSignalLength);
        double[] paddedSignal = Arrays.copyOf(signal, paddedSignalLength);

        // Initialize Hann window
        double[] hannWindow = new double[windowSize];
        for (int i = 0; i < windowSize; i++) {
            hannWindow[i] = 0.5 * (1 - Math.cos(2 * Math.PI * i / (windowSize - 1)));
        }

        // Perform STFT
        FastFourierTransformer fft = new FastFourierTransformer(DftNormalization.STANDARD);
        for (int i = 0; i < numFrames; i++) {
            // Extract the current frame
            double[] frame = Arrays.copyOfRange(paddedSignal, i * hopSize, i * hopSize + windowSize);

            // Apply Hann window
            for (int j = 0; j < windowSize; j++) {
                frame[j] *= hannWindow[j];
            }

            // Compute FFT
            Complex[] fftResult = fft.transform(frame, TransformType.FORWARD);

            // Keep only the positive frequencies
            int positiveFrequencies = fftSize / 2 + 1;
            stftMatrix[i] = Arrays.copyOfRange(fftResult, 0, positiveFrequencies);
        }

        return stftMatrix;
    }
}
class pitch_comparison{

}