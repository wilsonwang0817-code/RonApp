package com.eb210.rfinal;

import android.Manifest;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.transition.Explode;
import android.transition.Visibility;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TabHost;
import android.widget.TextView;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.StringRequest;
import com.android.volley.toolbox.Volley;
import com.google.gson.Gson;

import java.io.IOException;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

public class MainActivity<fontType> extends BaseActivity {
    TabHost TH1;
    ImageButton TB11, TB12, TB21, TB22;
    Button btn_agreement,resetbutton;
    TextView txtConnStatus;
    int consentAgree = 0; // 0 -> user not agree using agreement, 1 -> user agree using agreement
    boolean activityFlag = false;
    //中文,台語 語言選擇
    String selectedLanguage = "chinese"; // 默認中文

    SharedPreferences pref;
    SharedPreferences.Editor editor;

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        int save_consentAgree = consentAgree;
        outState.putInt("ConsentAgree", save_consentAgree);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onStart() {
        super.onStart();
        Log.v("state", "onStart");
    }

    @Override
    protected void onStop() {
        super.onStop();
        Log.v("state", "onStop");
    }

    @Override
    protected void onPause() {
        super.onPause();
        Log.v("state", "onPause");
    }

    // ---------------- 本機多使用者 ----------------

    private Button btnUser;
    /** 這次開 App 是否已經問過「誰在練習」(Back 鍵會重開主頁，不要每次都問)。 */
    private static boolean askedWhoThisLaunch = false;

    /** 讀出目前使用者的補償曲線與開關，放進聽力測試/單詞練習共用的靜態欄位；切換使用者後要重新呼叫。 */
    private void loadUserSettings() {
        SharedPreferences sharedPreferences = UserProfiles.prefs(this, UserProfiles.MAIN_PREFS);
        // 補償曲線(增益 dB)。舊版存的 "gainvalue" 是聽閾不是增益，格式不同，不再讀取，需重新做純音測試
        String json = sharedPreferences.getString("gaincurve", null);
        // 沒做過聽力測試的使用者沒有曲線：設成 null，單詞練習就播原始聲音，不會沿用上一位使用者的補償
        FreqLinearMapping.gain_curve = json != null ? new Gson().fromJson(json, double[].class) : null;
        FreqLinearMapping.wdrcEnabled = sharedPreferences.getBoolean(FreqLinearMapping.PREF_WDRC, false);
        FreqLinearMapping.demoInPractice = sharedPreferences.getBoolean(FreqLinearMapping.PREF_DEMO_IN_PRACTICE, false);
    }

    /** 這次已經跳出過系統的權限視窗(不論允許與否，之後都可以跳歡迎卡)。 */
    private boolean micAsked = false;

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        maybeShowWelcome();
    }

    /** 同意書同意後，這位使用者第一次看到主畫面時跳歡迎卡(這個 App 做什麼、建議順序)。 */
    private void maybeShowWelcome() {
        // 視窗順序固定為 同意書 → 麥克風 → 歡迎卡：麥克風還沒處理好時先不跳，權限結果回來後再呼叫一次
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                && !micAsked) {
            return;
        }
        if (FeatureGuide.consumeFirstTime(this, "welcome")) {
            getWindow().getDecorView().post(() -> FeatureGuide.showCard(this, "welcome"));
        }
    }

    private void updateUserButton() {
        btnUser.setText("👤 " + UserProfiles.current(this).name + " ▾");
        updateStartHint();
    }

    private void showStreakDialog() {
        int streak = PracticeStreak.currentStreak(this);
        boolean today = PracticeStreak.practicedToday(this);
        StringBuilder msg = new StringBuilder();
        msg.append(today ? "今天已經練習了 ✓" : "今天還沒練習");
        msg.append("\n\n做任一項練習（單詞、送氣、聲調󠇡、念讀流暢）就算一天，隔一天沒練就重新算。");
        msg.append("\n\n每天提醒：").append(PracticeReminder.isOn(this)
                ? "開（" + PracticeReminder.timeText(this) + "，那天還沒練習才會提醒）" : "關");
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(streak > 0 ? "已連續練習 " + streak + " 天" : "開始連續練習")
                .setMessage(msg.toString())
                .setNegativeButton("關閉", null);
        if (PracticeReminder.isOn(this)) {
            builder.setPositiveButton("改提醒時間", (d, w) -> pickReminderTime());
            builder.setNeutralButton("關掉提醒", (d, w) -> {
                PracticeReminder.disable(this);
                Toast.makeText(this, "已關掉每天提醒", Toast.LENGTH_SHORT).show();
            });
        } else {
            builder.setPositiveButton("每天提醒我", (d, w) -> pickReminderTime());
        }
        builder.show();
    }

    private void pickReminderTime() {
        // 滾輪選時間(11/04 使用者：時鐘錶盤不好設定)
        View content = getLayoutInflater().inflate(R.layout.dialog_time_spinner, null);
        android.widget.TimePicker picker = content.findViewById(R.id.timePicker);
        picker.setIs24HourView(true);
        picker.setHour(PracticeReminder.hour(this));
        picker.setMinute(PracticeReminder.minute(this));
        new AlertDialog.Builder(this)
                .setTitle("每天幾點提醒？")
                .setView(content)
                .setNegativeButton("取消", null)
                .setPositiveButton("確定", (d, w) -> {
                    PracticeReminder.enable(this, picker.getHour(), picker.getMinute());
                    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
                    }
                    Toast.makeText(this, "每天 " + PracticeReminder.timeText(this) + " 提醒（那天還沒練習才會跳）",
                            Toast.LENGTH_LONG).show();
                })
                .show();
    }

    /** 連不上伺服器(發音評分要用)；啟動時檢查一次。 */
    private boolean serverUnreachable = false;

    /** 連不上伺服器的視窗這次開 App 已經跳過了(不要每回到主畫面就跳一次)。 */
    private static boolean serverDialogShown = false;
    /** 目前有沒有提示視窗開著(onResume 會重複呼叫，避免疊兩個)。 */
    private boolean hintDialogOpen = false;

    /**
     * 主畫面的提示改成彈出視窗(原本是書架上方的提示框，會擠掉書的位置)：
     * 連不上伺服器 → 每次開 App 跳一次；做完聽力測試、還沒練過 → 這位使用者只跳一次，可直接進單詞練習。
     * 「請先做聽力測試」已經寫在歡迎卡裡，不另外跳。
     */
    private void updateStartHint() {
        if (txtConnStatus != null) {
            txtConnStatus.setVisibility(View.GONE);
        }
        if (hintDialogOpen || consentAgree != 1 || isFinishing()) {
            return;
        }
        if (serverUnreachable && !serverDialogShown) {
            serverDialogShown = true;
            showHintDialog("連不上伺服器", "發音評分暫時不能用。\n請檢查網路，再重新打開 App。", false);
            return;
        }
        LastHearingTest last = LastHearingTest.load(this);
        if (last == null || UserProfiles.prefs(this, UserProfiles.MAIN_PREFS).getBoolean(MainActivitya.PREF_PRACTICED, false)) {
            return;
        }
        if (!FeatureGuide.consumeFirstTime(this, "afterHearing")) {
            return;
        }
        // 沒校正的耳機/喇叭不會補償，要照實說
        boolean calibrated = !HearingBaseline.forConditions(this, last.deviceConditions).runs.isEmpty();
        showHintDialog("聽力測試完成！", calibrated
                ? "下一步：「單詞練習」\n練習的聲音已經依你的聽力調整好了。"
                : "下一步：「單詞練習」\n這支手機／耳機還沒校正，練習時先播原始聲音。", true);
    }

    private void showHintDialog(String title, String message, boolean offerPractice) {
        hintDialogOpen = true;
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setOnDismissListener(d -> hintDialogOpen = false);
        if (offerPractice) {
            b.setPositiveButton("開始單詞練習", (d, w) -> startActivity(MainActivitya.chineseWords(this)))
                    .setNegativeButton("稍後", null);
        } else {
            b.setPositiveButton("我知道了", null);
        }
        readable(b.show());
    }

    /** 「誰在練習？」：列出使用者(目前的打勾)，下方可新增或管理。 */
    private void showUserPicker() {
        UserProfileList list = UserProfiles.load(this);
        final java.util.List<UserProfileList.Profile> users = new java.util.ArrayList<>(list.all());
        String currentId = list.current().id;
        String[] items = new String[users.size() + 4];
        for (int i = 0; i < users.size(); i++) {
            items[i] = (users.get(i).id.equals(currentId) ? "✓ " : "　 ") + users.get(i).name;
        }
        items[users.size()] = "＋ 新增使用者";
        items[users.size() + 1] = "管理（改名、刪除）";
        // 連續天數不放主畫面(11/04 使用者)，從這裡看天數、設定每天提醒
        items[users.size() + 2] = "⏰ 練習提醒・連續 " + PracticeStreak.currentStreak(this) + " 天";
        items[users.size() + 3] = "🎬 建立展示用使用者";
        readable(new AlertDialog.Builder(this)
                .setTitle("誰在練習？")
                .setItems(items, (d, which) -> {
                    if (which < users.size()) {
                        switchUser(users.get(which).id);
                    } else if (which == users.size()) {
                        showAddUser();
                    } else if (which == users.size() + 1) {
                        showManageUsers();
                    } else if (which == users.size() + 2) {
                        showStreakDialog();
                    } else {
                        confirmDemoUser();
                    }
                })
                .show());
    }

    /** 建立(或重建)「展示」使用者：每個功能都有範例資料，報告時直接打開就能展示。 */
    private void confirmDemoUser() {
        readable(new AlertDialog.Builder(this)
                .setTitle("建立展示用使用者")
                .setMessage("會建立「" + DemoUser.NAME + "」並切換過去，裡面有示範的聽力結果、錯題、念讀流暢進度和送氣紀錄。"
                        + "\n\n其他使用者的資料不受影響；已經有「" + DemoUser.NAME + "」時會重建一份新的。")
                .setPositiveButton("建立", (d, w) -> {
                    switchUser(DemoUser.create(this));
                })
                .setNegativeButton("取消", null)
                .show());
    }

    /** 字體大小：標準/大/特大，這位使用者的所有畫面都套用；選完重開主畫面立即生效。 */
    private void chooseFontSize() {
        readable(new AlertDialog.Builder(this)
                .setTitle("字體大小")
                .setSingleChoiceItems(FONT_LABELS, fontLevel(this), (d, which) -> {
                    d.dismiss();
                    int old = fontLevel(this);
                    if (which != old) {
                        setFontLevel(this, which);
                        // 不重開主畫面(重開會閃一下)：主畫面上的字就地換算；其他畫面打開時由 BaseActivity 套用新大小
                        rescaleText(findViewById(android.R.id.content), FONT_SCALES[which] / FONT_SCALES[old]);
                        ((Button) findViewById(R.id.btn_font_size)).setText("🔠 字體：" + FONT_LABELS[which]);
                        updateStartHint(); // 提示框高度變了，書架跟著重排
                    }
                })
                .show());
    }

    /** 主畫面上的文字乘上 ratio；按鈕與書名(tag 記著基準字級的)不跟著字體設定放大。 */
    private static void rescaleText(View view, float ratio) {
        if (view instanceof Button || view.getId() == R.id.TTT1) { // 按鈕、提示框(dp)不跟著放大
            return;
        }
        if (view instanceof TextView) {
            TextView t = (TextView) view;
            if (!(t.getTag() instanceof Float)) {
                t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, t.getTextSize() * ratio);
            }
        } else if (view instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) view;
            for (int i = 0; i < g.getChildCount(); i++) {
                rescaleText(g.getChildAt(i), ratio);
            }
        }
    }

    /** 分享練習報告：先選要放哪幾部分(沒資料的預設不勾)，再預覽，最後交給系統分享。 */
    private void chooseReportParts() {
        final boolean[] include = PracticeReport.available(this);
        readable(new AlertDialog.Builder(this)
                .setTitle("報告要放哪些？")
                .setMultiChoiceItems(PracticeReport.PARTS, include, (d, which, checked) -> include[which] = checked)
                .setPositiveButton("下一步", (d, w) -> {
                    boolean any = false;
                    for (boolean b : include) {
                        any |= b;
                    }
                    if (!any) {
                        Toast.makeText(this, "至少要勾一項", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    previewReport(include);
                })
                .setNegativeButton("取消", null)
                .show());
    }

    private void previewReport(boolean[] include) {
        final Bitmap report = PracticeReport.build(this, include);
        android.widget.ImageView image = new android.widget.ImageView(this);
        image.setAdjustViewBounds(true);
        image.setImageBitmap(report);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(image);
        readable(new AlertDialog.Builder(this)
                .setTitle("預覽")
                .setView(scroll)
                .setPositiveButton("分享", (d, w) -> {
                    try {
                        PracticeReport.share(this, report);
                    } catch (Exception e) {
                        Log.e("PracticeReport", "分享失敗", e);
                        Toast.makeText(this, "分享失敗，請再試一次", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show());
    }

    private void switchUser(String id) {
        UserProfileList list = UserProfiles.load(this);
        if (list.setCurrent(id)) {
            UserProfiles.save(this, list);
        }
        loadUserSettings();
        updateUserButton();
        String name = UserProfiles.current(this).name;
        Toast.makeText(this, FreqLinearMapping.gain_curve == null
                        ? "現在是「" + name + "」在練習（還沒做聽力測試，單詞練習會播原始聲音）"
                        : "現在是「" + name + "」在練習", Toast.LENGTH_LONG).show();
        Log.d("UserProfiles", "切換使用者：" + name + "，有補償曲線=" + (FreqLinearMapping.gain_curve != null));
    }

    private android.widget.EditText nameInput(String initial) {
        android.widget.EditText input = new android.widget.EditText(this);
        input.setSingleLine(true);
        input.setHint("名字（最多 " + UserProfileList.MAX_NAME_LENGTH + " 個字）");
        input.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(UserProfileList.MAX_NAME_LENGTH)});
        if (initial != null) {
            input.setText(initial);
            input.setSelection(initial.length());
        }
        return input;
    }

    /** 輸入框左右留白，跟對話框標題對齊(直接 setView 會貼齊邊緣)。 */
    private View padded(View v) {
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, 0, pad, 0);
        box.addView(v);
        return box;
    }

    /** 主題色是淡黃色，對話框按鈕字在白底上幾乎看不到，改成黑色(同「功能介紹」的做法)。 */
    private static void readable(AlertDialog d) {
        for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
            Button b = d.getButton(which);
            if (b != null) {
                b.setTextColor(Color.BLACK);
            }
        }
    }

    private void showAddUser() {
        android.widget.EditText input = nameInput(null);
        readable(new AlertDialog.Builder(this)
                .setTitle("新增使用者")
                .setMessage("每位使用者有自己的聽力測試結果、錯題紀錄與念讀流暢目標；耳機校正大家共用。")
                .setView(padded(input))
                .setPositiveButton("新增並切換", (d, w) -> {
                    UserProfileList list = UserProfiles.load(this);
                    UserProfileList.Profile p = list.add(input.getText().toString(), System.currentTimeMillis());
                    UserProfiles.save(this, list);
                    switchUser(p.id);
                })
                .setNegativeButton("取消", null)
                .show());
    }

    private void showManageUsers() {
        UserProfileList list = UserProfiles.load(this);
        final java.util.List<UserProfileList.Profile> users = new java.util.ArrayList<>(list.all());
        String[] names = new String[users.size()];
        for (int i = 0; i < users.size(); i++) {
            names[i] = users.get(i).name;
        }
        readable(new AlertDialog.Builder(this)
                .setTitle("管理使用者")
                .setItems(names, (d, which) -> showManageOne(users.get(which), users.size()))
                .setNegativeButton("關閉", null)
                .show());
    }

    private void showManageOne(UserProfileList.Profile p, int userCount) {
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(p.name)
                .setItems(userCount > 1 ? new String[]{"改名", "刪除這位使用者"} : new String[]{"改名"}, (d, which) -> {
                    if (which == 0) {
                        android.widget.EditText input = nameInput(p.name);
                        readable(new AlertDialog.Builder(this)
                                .setTitle("改名")
                                .setView(padded(input))
                                .setPositiveButton("確定", (d2, w2) -> {
                                    UserProfileList list = UserProfiles.load(this);
                                    list.rename(p.id, input.getText().toString());
                                    UserProfiles.save(this, list);
                                    updateUserButton();
                                })
                                .setNegativeButton("取消", null)
                                .show());
                    } else {
                        confirmDeleteUser(p);
                    }
                });
        if (userCount <= 1) {
            b.setMessage("只剩一位使用者時不能刪除。");
        }
        readable(b.show());
    }

    private void confirmDeleteUser(UserProfileList.Profile p) {
        readable(new AlertDialog.Builder(this)
                .setTitle("刪除「" + p.name + "」？")
                .setMessage("會一起刪除這位使用者的聽力測試結果、錯題紀錄、送氣需加強清單、念讀流暢目標與調音器錄音，沒辦法復原。耳機校正不受影響。")
                .setPositiveButton("刪除", (d, w) -> {
                    if (UserProfiles.delete(this, p.id)) {
                        loadUserSettings();
                        updateUserButton();
                        Toast.makeText(this, "已刪除「" + p.name + "」，現在是「"
                                + UserProfiles.current(this).name + "」", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show());
    }

    /** 書架區域最近一次的寬高(px)；提示方塊出現/消失時用來重排。 */
    private int shelfWidth, shelfHeight;

    /** 提示方塊下緣(px，從書架區域頂端算，含 8dp 空隙)；沒有提示時回傳 0。 */
    private int startHintBottom(int shelfWidth) {
        if (txtConnStatus == null || txtConnStatus.getVisibility() != View.VISIBLE) {
            return 0;
        }
        android.widget.FrameLayout.LayoutParams lp =
                (android.widget.FrameLayout.LayoutParams) txtConnStatus.getLayoutParams();
        int w = shelfWidth - lp.leftMargin - lp.rightMargin;
        txtConnStatus.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return lp.topMargin + txtConnStatus.getMeasuredHeight()
                + (int) (8 * getResources().getDisplayMetrics().density);
    }

    /** 依書架區域的寬高(px)擺放兩個分頁上的書與「功能介紹」按鈕，見 BookshelfLayout。 */
    private void arrangeBookshelf(int width, int height) {
        shelfWidth = width;
        shelfHeight = height;
        float dp = getResources().getDisplayMetrics().density;
        BookshelfLayout layout = BookshelfLayout.compute(width, height, (int) (16 * dp), (int) (48 * dp));
        // 課程選擇分頁有提示方塊時，第一格上方讓出方塊的高度，書縮小一點、不被蓋住
        BookshelfLayout tab1Layout = BookshelfLayout.compute(width, height, (int) (16 * dp),
                Math.max((int) (48 * dp), startHintBottom(width)));
        // 課程選擇：彼此有資料關聯的核心四本，照使用順序排(聽力結果用在單詞練習，單詞練習念錯的字進錯字本，
        // 語速練習用同一批詞語)
        int[][] tab1 = {{R.id.book_hearing, R.id.book_words}, {R.id.book_tuner, R.id.book_speech}};
        for (int row = 0; row < tab1.length; row++) {
            int top = row == 0 ? tab1Layout.row1Top : tab1Layout.row2Top;
            placeBook(tab1[row][0], tab1Layout, tab1Layout.left, top);
            placeBook(tab1[row][1], tab1Layout, tab1Layout.left + tab1Layout.bookSize + tab1Layout.gap, top);
        }
        // 其他功能：第一排 送氣練習、發音指導；第二排 聲調分析
        placeBook(R.id.book_aspiration, layout, layout.left, layout.row1Top);
        placeBook(R.id.book_guide, layout, layout.left + layout.bookSize + layout.gap, layout.row1Top);
        placeBook(R.id.book_tone, layout, layout.left, layout.row2Top);

        // 「功能介紹」「分享報告」字級跟著書放大(平板)，手機上維持原本大小
        float introScale = Math.max(1f, layout.bookSize / (180f * dp));
        for (int id : new int[]{R.id.btn_feature_intro, R.id.btn_share_report}) {
            Button b = findViewById(id);
            Object base = b.getTag();
            if (!(base instanceof Float)) {
                base = b.getTextSize();
                b.setTag(base);
            }
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, (Float) base * introScale);
        }
        View introRow = findViewById(R.id.introRow);
        android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) introRow.getLayoutParams();
        lp.gravity = android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.TOP;
        introRow.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        lp.topMargin = layout.introCenterY - introRow.getMeasuredHeight() / 2;
        introRow.setLayoutParams(lp);
        Log.d("Bookshelf", "書架 " + width + "x" + height + "px，書 " + layout.bookSize + "px");
    }

    /** 設定一本書(FrameLayout：封面按鈕＋書名)的大小與位置，書名字級跟著書的大小縮放。 */
    private void placeBook(int frameId, BookshelfLayout layout, int x, int y) {
        android.widget.FrameLayout frame = findViewById(frameId);
        android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) frame.getLayoutParams();
        lp.width = layout.bookSize;
        lp.height = layout.bookSize;
        lp.gravity = android.view.Gravity.LEFT | android.view.Gravity.TOP;
        lp.leftMargin = x;
        lp.topMargin = y;
        frame.setLayoutParams(lp);
        float scale = layout.bookSize / (180f * getResources().getDisplayMetrics().density);
        for (int i = 0; i < frame.getChildCount(); i++) {
            View child = frame.getChildAt(i);
            if (child instanceof TextView && !(child instanceof Button)) {
                TextView label = (TextView) child;
                // 第一次記住 XML 裡設計的字級(以 180dp 的書為準)，之後依比例縮放
                Object base = label.getTag();
                if (!(base instanceof Float)) {
                    // 書名在 layout 用 dp，不跟著字體設定放大，只跟著書的大小
                    base = label.getTextSize();
                    label.setTag(base);
                }
                label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, (Float) base * scale);
                // 書名對齊封面正面的中央：圖片下方有書頁(往上移一點)；注音粉圓的注音在字的右邊，
                // 整塊字的重心偏右，所以只往右推一點點(原本楷書時是 12；手機實測 0 太左、12 太右)
                android.widget.FrameLayout.LayoutParams tl = (android.widget.FrameLayout.LayoutParams) label.getLayoutParams();

                tl.leftMargin = (int) (layout.bookSize * 4 / 180f);
                tl.rightMargin = 0;
                tl.bottomMargin = (int) (layout.bookSize * 10 / 180f);
                label.setLayoutParams(tl);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.v("state", "onResume");
        updateStartHint(); // 做完聽力測試回來，提示就消失
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        Log.v("state", "onRestart");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.v("state", "onDestroy");
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        getSupportActionBar().hide();
        Log.v("state", "onCreate");
        // 要求錄音權限：已經同意過同意書才問；第一次用的人等同意書按下同意後再問(視窗不疊在一起)
        if (getSharedPreferences("person", MODE_PRIVATE).getInt("person_agree", 0) == 1) {
            onRecordBtnClicked();
        }

        // 狀態回復
//        if(savedInstanceState!=null){
//            int save_consentAgree = savedInstanceState.getInt("ConsentAgree");
//            consentAgree = save_consentAgree;
//            Log.v("test",String.valueOf(consentAgree));
//        }
//*********************************************
        pref = getSharedPreferences("person", MODE_PRIVATE);
        editor = pref.edit();
        boolean bool = pref.contains("person_agree");
        Log.v("test", String.valueOf(bool));
        //*--reset the AgreeConsent--*
//        editor.putInt("person_agree", 0);//putInt(label , value)
        //*----------------------*
        editor.commit();

        if(bool == true){//if pref have the label.
            consentAgree = pref.getInt("person_agree", 0);//putInt(label , address[0])-->get the preson_agree-label in the pref.
            Log.v("test", String.valueOf(consentAgree));
        }else{
            //nothing can be get.
            Log.v("test", String.valueOf(consentAgree));
        }
//*********************************************





        // 設定轉場動畫
        Explode explode = new Explode();
        explode.setDuration(3000);
        explode.setMode(Visibility.MODE_IN);
        getWindow().setReenterTransition(explode);

        // TabHost
        TH1 = findViewById(R.id.TH1);

        // ImageButtom
        TB11 = findViewById(R.id.IB11);
        TB12 = findViewById(R.id.IB12);
        TB21 = findViewById(R.id.IB21);
        TB22 = findViewById(R.id.IB22);







        // TabHost setup
        TH1.setup();
        TabHost .TabSpec TS;
        TS = TH1.newTabSpec("");
        TS.setContent(R.id.tab1);
        TS.setIndicator("課程選擇");
        TH1.addTab(TS);
        TS= TH1.newTabSpec("");
        TS.setContent(R.id.tab2);
        TS.setIndicator("其他功能");
        TH1.addTab(TS);

        // 書架：依實際寬高把書放到背景的木板上(平板、不同長寬比的手機都適用)
        View shelf = findViewById(android.R.id.tabcontent);
        shelf.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) {
                // 在 layout 過程中改 LayoutParams 會被忽略，排到下一輪再改
                v.post(() -> arrangeBookshelf(r - l, b - t));
            }
        });

        // 同意書
        btn_agreement = (Button) findViewById(R.id.btn_agreement);
        btn_agreement.setVisibility(View.INVISIBLE);
        if(consentAgree == 1){//if the consentAgree is true,jump to the pre-test-Page.
            maybeShowWelcome();
//            Intent intent = new Intent(MainActivity.this, PreTestPage.class);
            activityFlag = true;
//            Intent intent = new Intent(MainActivity.this, FreqLinearMapping.class);
//            startActivity(intent);
        }else{//In Else situation,jump out a Dialog-consentAgree, before jump to the pre-test-Page.
            agreement();
        }

        btn_agreement.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                agreement();
            }
        });

        TB11.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
                builder.setTitle("選擇課程");
                // 顯示給使用者看的名稱(短一點，一眼看完)；themes[] 是單詞練習用來找字表的內部名稱(MainActivitya.thememap)，不能改
                String items[] = {"國語詞語", "動物名稱", "台語詞語", "台語TTS"};
                String themes[] = {"中文", "動物", "台語", null};
                builder.setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String item = themes[which];
                        if (item == null) {
                            startActivity(new Intent(MainActivity.this, MainActivity3.class));
                            dialog.dismiss();
                            return;
                        }
                        // 動物字表是國語；原本沒設定語言，接在台語後面選會沿用台語
                        selectedLanguage = item.equals("台語") ? "tailo" : "chinese";
                        // 2.然後把對話框關閉
                        dialog.dismiss();
                        Intent intent =new Intent(MainActivity.this  ,  MainActivitya.class);
//                        Intent intent =new Intent(MainActivity.this  ,  MainActivity2.class);
                        Bundle bundle = new Bundle();
                        bundle.putString("theme", item);
                        bundle.putString("language", selectedLanguage); // 傳遞語言選擇
                        intent.putExtras(bundle);
//
                        startActivity(intent);
//                        finish();
                    } }); //一樣要show
                builder.show();
            }
        });
        TB12.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent =new Intent(MainActivity.this  ,  MainActivityb.class);
                startActivity(intent);
            }
        });
        TB22.setOnClickListener(new View.OnClickListener() {

            @Override
            public void onClick(View v) {
//                Intent intent =new Intent(MainActivity.this  ,  MainActivityd.class);
                Intent intent =new Intent(MainActivity.this  ,  FreqLinearMapping.class);
                startActivity(intent);
            }
        });

        TB21.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent =new Intent(MainActivity.this  ,  MainActivityc.class);
                startActivity(intent);
            }
        });

        // 取得「功能介紹」按鈕
        Button featureIntroButton = findViewById(R.id.btn_feature_intro);
        featureIntroButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 給第一次使用的人看：先講建議順序，每項一句話說「做什麼、得到什麼」
                String featureInfo = "建議順序\n\n" +
                        "① 聽力測試（約 5 分鐘，請戴耳機）\n" +
                        "聽到聲音就按「聽到了」。測完後，練習時的聲音會把你聽不清楚的部分放大。\n\n" +
                        "② 單詞練習\n" +
                        "先聽標準發音，再按麥克風跟著念，會告訴你哪個音念錯。\n\n" +
                        "③ 錯題練習\n" +
                        "單詞練習常念錯的字會自動收在這裡，點一個字就能單獨再練。\n\n" +
                        "④ 念讀流暢\n" +
                        "用同一批詞語，跟著標準速度念，練習不要太慢、不要停頓。\n\n" +
                        "「其他功能」分頁\n" +
                        "・送氣練習：練習 ㄅ／ㄆ 這種只差在有沒有吹氣的音。\n" +
                        "・發音指導：看每個注音的嘴型怎麼動。\n" +
                        "・聲調\uDB40\uDDE1練習：念「八、拔、把、爸」，看聲調\uDB40\uDDE1高低對不對。\n\n" +
                        "每個畫面右上角的「？」可以再看該功能的說明。";

                AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
                builder.setTitle("功能介紹")
                        .setMessage(featureInfo)
                        .setPositiveButton("確定", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int id) {
                                dialog.dismiss();
                            }
                        });

                AlertDialog dialog = builder.create();
                dialog.show();

                // 修改「確定」按鈕的文字顏色為黑色
                Button positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                positiveButton.setTextColor(Color.BLACK);
            }
        });




        resetbutton = findViewById(R.id.ResetBt);
        resetbutton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                editor.putInt("person_agree", 0);
                editor.commit();
            }
        });

        loadUserSettings();

        // 目前使用者(右上角)：點一下切換/新增/管理。有多位使用者時，每次開 App 先問一次是誰在練習
        btnUser = findViewById(R.id.btn_user);
        btnUser.setOnClickListener(v -> showUserPicker());
        findViewById(R.id.btn_share_report).setOnClickListener(v -> chooseReportParts());
        Button btnFont = findViewById(R.id.btn_font_size);
        btnFont.setText("🔠 字體：" + FONT_LABELS[fontLevel(this)]);
        btnFont.setOnClickListener(v -> chooseFontSize());
        updateUserButton();
        if (consentAgree == 1 && !askedWhoThisLaunch && UserProfiles.load(this).size() > 1) {
            askedWhoThisLaunch = true;
            showUserPicker();
        }

        txtConnStatus = findViewById(R.id.TTT1);

        // 書的顏色：課程選擇維持原本四本的黃、藍、綠、紅(位置不變，只換了第二排的功能)；
        // 其他功能三本從 bookyellow 逐像素換色相、降低飽和度，同一個柔和色調、不同顏色，跟課程選擇區隔。
        ImageButton btnPronunciationTuner = findViewById(R.id.btn_pronunciation_tuner);
        if (btnPronunciationTuner != null) {
            btnPronunciationTuner.setImageResource(R.drawable.bookgreen);
            btnPronunciationTuner.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity.this, MistakeListActivity.class);
                startActivity(intent);
            });
        }

        ImageButton btnSpeechRate = findViewById(R.id.btn_speech_rate);
        if (btnSpeechRate != null) {
            btnSpeechRate.setImageResource(R.drawable.bookred);
            btnSpeechRate.setOnClickListener(v ->
                    startActivity(new Intent(MainActivity.this, SpeechRateActivity.class)));
        }

        Bitmap yellowBook = BitmapFactory.decodeResource(getResources(), R.drawable.bookyellow);
        ImageButton btnAspiration = findViewById(R.id.btn_aspiration);
        if (btnAspiration != null) {
            btnAspiration.setImageBitmap(recolorPreservingShading(yellowBook, OTHER_BOOK_HUES[0], OTHER_BOOK_SATURATION));
            btnAspiration.setOnClickListener(v ->
                    startActivity(new Intent(MainActivity.this, AspirationPracticeActivity.class)));
        }
        TB12.setBackground(new android.graphics.drawable.BitmapDrawable(getResources(),
                recolorPreservingShading(yellowBook, OTHER_BOOK_HUES[1], OTHER_BOOK_SATURATION)));
        TB21.setBackground(new android.graphics.drawable.BitmapDrawable(getResources(),
                recolorPreservingShading(yellowBook, OTHER_BOOK_HUES[2], OTHER_BOOK_SATURATION)));

        // 啟動時自動檢查後端連線
        testApiConnection();
    }

    /** 其他功能三本書(送氣練習、發音指導、聲調分析)的色相：蜜桃、鼠尾草綠、薰衣草紫，飽和度一致的柔和色調。 */
    private static final float[] OTHER_BOOK_HUES = {20f, 150f, 265f};
    private static final float OTHER_BOOK_SATURATION = 0.55f;

    // 逐像素把色相鎖定成 targetHueDegrees（0~360），同時保留每個像素原本的
    // 明度(Value)，飽和度則乘上 saturationScale 補強。完全透明的像素略過不處理。
    // 這樣書本圖片原本的弧度、書背亮邊、書頁側邊陰影等細節都會完整保留，
    // 只有顏色被整體換掉，不會像單純套用 tint 那樣把所有細節都拉平成同一色。
    private static Bitmap recolorPreservingShading(Bitmap src, float targetHueDegrees, float saturationScale) {
        Bitmap out = src.copy(Bitmap.Config.ARGB_8888, true);
        int width = out.getWidth();
        int height = out.getHeight();
        int[] pixels = new int[width * height];
        out.getPixels(pixels, 0, width, 0, 0, width, height);
        float[] hsv = new float[3];
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int alpha = Color.alpha(pixel);
            if (alpha == 0) {
                continue;
            }
            Color.colorToHSV(pixel, hsv);
            hsv[0] = targetHueDegrees;
            hsv[1] = Math.min(1f, hsv[1] * saturationScale);
            pixels[i] = Color.HSVToColor(alpha, hsv);
        }
        out.setPixels(pixels, 0, width, 0, 0, width, height);
        return out;
    }

    private void testApiConnection() {
        String url = BuildConfig.SERVER_URL + "/test_connection";

        // 連線成功不用告訴使用者；失敗時才在書架上方說明影響(發音評分不能用)
        RequestQueue queue = Volley.newRequestQueue(this);

        StringRequest request = new StringRequest(
            Request.Method.GET,
            url,
            response -> {
                Log.d("API_TEST", "回應成功: " + response);
                serverUnreachable = false;
                updateStartHint();
            },
            error -> {
                Log.e("API_TEST", "連線失敗: " + error.toString());
                serverUnreachable = true;
                updateStartHint();
            }
        );

        request.setRetryPolicy(new DefaultRetryPolicy(
            10000,
            0,
            DefaultRetryPolicy.DEFAULT_BACKOFF_MULT
        ));

        queue.add(request);
    }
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

    // 同意書
    private void agreement(){
        AssetManager assetManager = getAssets();
        InputStream inputStream;
        String text = null;
        try {
            inputStream = assetManager.open("consent.txt");
            text = loadTextFile(inputStream);
            inputStream.close();
        } catch (IOException e) {
            e.printStackTrace();
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
        //builder.setIcon(R.drawable.bear)
        // 全文前先用一句白話說明重點
        builder.setTitle("語音蒐集同意書")
                .setMessage("簡單說：這是研究用的 App，會記錄你的練習錄音與結果，資料匿名處理、不公開。\n\n" + text)
                .setPositiveButton("我了解並同意", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        //*********************************************
                        //when Agree-Button be pressed,change the person_agree-label to value-true.
                        editor.putInt("person_agree", 1);//if setPositiveButton enable,then put the value-1 into person_agree
                        editor.commit();
                        //*********************************************
//                        consentAgree = 1;
                        btn_agreement.setVisibility(View.INVISIBLE);

                        //**----------**
                        consentAgree = pref.getInt("person_agree", 0);//get the value of address[0] of person_agree-label
                        if(consentAgree == 1){//if the consentAgree is true,jump to the pre-test-Page.
                            onRecordBtnClicked(); // 先問麥克風；權限回來後才跳歡迎卡
                            maybeShowWelcome();
//                            Intent intent = new Intent(MainActivity.this, PreTestPage.class);
                            activityFlag = true;
//                            Intent intent = new Intent(MainActivity.this, FreqLinearMapping.class);
//                            startActivity(intent);
                        }
                        //**----------**
                    }
                })
                .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialogInterface, int i) {
                        //*********************************************
                        editor.putInt("person_agree", 0);
                        editor.commit();
                        //*********************************************
//                        consentAgree = 0;
                        btn_agreement.setVisibility(View.VISIBLE);
                    }
                });

        AlertDialog dialog = builder.create();
        dialog.show();

        // Get the alert dialog buttons reference
        Button positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button negativeButton = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);

        //Change the alert dialog buttons text and background color
        positiveButton.setTextColor(Color.parseColor("#FF000000"));
        positiveButton.setBackgroundColor(Color.parseColor("#ffdbdbdb"));
        negativeButton.setTextColor(Color.parseColor("#FF000000"));
        negativeButton.setBackgroundColor(Color.parseColor("#ffdbdbdb"));

        // [排版] positiveButton negativeButton 之間加上間隔
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(20,0,0,0);
        positiveButton.setLayoutParams(params);
    }

    //要求權限：先用一句話說明為什麼要用麥克風，再跳出系統的權限視窗(原本一打開就直接跳英文的系統視窗)
    public void onRecordBtnClicked() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            readable(new AlertDialog.Builder(this)
                    .setTitle("需要使用麥克風")
                    .setMessage("聽力測試前要聽一下周圍吵不吵，練習時要錄下你的發音來評分。\n\n下一個畫面請選「允許」。")
                    .setCancelable(false)
                    .setPositiveButton("好", (d, w) -> requestRecordPermissions())
                    .show());
            return;
        }
        requestRecordPermissions();
    }

    private void requestRecordPermissions() {
        boolean audioHasGone = checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;

        // Android 10 以上不會再給「寫入外部儲存」(App 也只寫自己的資料夾，用不到)：
        // 原本每次開主畫面都要一次，系統的權限畫面一閃而過，切換字體時整個畫面像在閃、按不到
        boolean storageHasGone = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            String[] permissions;
            if (!audioHasGone && !storageHasGone) {//如果兩個權限都未取得
                permissions = new String[2];
                permissions[0] = Manifest.permission.RECORD_AUDIO;
                permissions[1] = Manifest.permission.WRITE_EXTERNAL_STORAGE;
            } else if (!audioHasGone) {//如果只有相機權限未取得
                permissions = new String[1];
                permissions[0] = Manifest.permission.RECORD_AUDIO;
            } else if (!storageHasGone) {//如果只有存取權限未取得
                permissions = new String[1];
                permissions[0] = Manifest.permission.WRITE_EXTERNAL_STORAGE;
            } else {
                return;
            }
            micAsked = true;
            requestPermissions(permissions, 100);
        }
    }
}
