package com.eb210.rfinal;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.Map;

/**
 * 本機多使用者：目前是哪位使用者、各自的資料放在哪裡。清單本身的邏輯在 {@link UserProfileList}。
 *
 * 每位使用者自己一份：聽力測試結果與補償設定、出題紀錄、語速目標(設定檔 MyPreferences / speechRate)、
 * 錯字本與爆破音清單(資料庫)、調音器另存的錄音。
 * 全部人共用：耳機校正(屬於這台裝置與這副耳機，見 HearingBaseline，固定讀 MyPreferences)、同意書。
 */
final class UserProfiles {

    private static final String STORE = "user_profiles";
    private static final String KEY = "profiles";

    /** 第一位(舊資料)使用者的 suffix 是空字串，設定檔就是舊的 MyPreferences，裡面也放著共用的耳機校正，
     *  刪除這位使用者時只能清掉這些個人的 key，不能整個檔案清空。 */
    private static final String[] PERSONAL_KEYS = {
            "gaincurve", FreqLinearMapping.PREF_DEMO_IN_PRACTICE, FreqLinearMapping.PREF_WDRC,
            "compensationFormula", "gainAdjustLow", "gainAdjustMid", "gainAdjustHigh", "lastHearingTest"};
    private static final String PERSONAL_PREFIX = "wordLastUsed_";

    static final String MAIN_PREFS = "MyPreferences";
    static final String SPEECH_PREFS = "speechRate";
    private static final String DB_BASE = "pronunciation_mistakes";
    private static final String RECORDING_BASE = "tuner_recordings";

    private UserProfiles() {
    }

    /** 讀出清單；第一次啟動時建立第一位使用者(沿用舊資料)並存檔。 */
    static synchronized UserProfileList load(Context context) {
        SharedPreferences store = context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        UserProfileList list = UserProfileList.parse(store.getString(KEY, null));
        if (list.size() == 0) {
            list.ensureLegacyUser(System.currentTimeMillis());
            save(context, list);
        }
        return list;
    }

    static synchronized void save(Context context, UserProfileList list) {
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().putString(KEY, list.serialize()).commit();
    }

    static UserProfileList.Profile current(Context context) {
        return load(context).current();
    }

    /** 目前使用者的設定檔(base 例如 MAIN_PREFS、SPEECH_PREFS)。 */
    static SharedPreferences prefs(Context context, String base) {
        return context.getSharedPreferences(base + current(context).suffix, Context.MODE_PRIVATE);
    }

    /** 目前使用者的錯字本資料庫檔名。 */
    static String databaseName(Context context) {
        return DB_BASE + current(context).suffix + ".db";
    }

    /** 目前使用者的調音器錄音資料夾名稱(App 外部儲存空間底下)。 */
    static String recordingDir(Context context) {
        return RECORDING_BASE + current(context).suffix;
    }

    /** 刪除使用者與他的所有資料；最後一位不能刪，回傳 false。 */
    static boolean delete(Context context, String id) {
        UserProfileList list = load(context);
        UserProfileList.Profile removed = list.remove(id);
        if (removed == null) {
            return false;
        }
        save(context, list);
        String s = removed.suffix;
        if (s.isEmpty()) {
            SharedPreferences.Editor e = context.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE).edit();
            for (String k : PERSONAL_KEYS) {
                e.remove(k);
            }
            for (Map.Entry<String, ?> entry : context.getSharedPreferences(MAIN_PREFS, Context.MODE_PRIVATE).getAll().entrySet()) {
                if (entry.getKey().startsWith(PERSONAL_PREFIX)) {
                    e.remove(entry.getKey());
                }
            }
            e.commit();
        } else {
            context.getSharedPreferences(MAIN_PREFS + s, Context.MODE_PRIVATE).edit().clear().commit();
        }
        context.getSharedPreferences(SPEECH_PREFS + s, Context.MODE_PRIVATE).edit().clear().commit();
        context.deleteDatabase(DB_BASE + s + ".db");
        File dir = context.getExternalFilesDir(RECORDING_BASE + s);
        if (dir != null) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
            //noinspection ResultOfMethodCallIgnored
            dir.delete();
        }
        return true;
    }
}
