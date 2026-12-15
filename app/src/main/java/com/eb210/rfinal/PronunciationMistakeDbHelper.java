package com.eb210.rfinal;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 在手機本機記錄「注音念錯」的資料：只要單詞練習比對結果顯示某個字的注音跟標準答案
 * 不一樣（聲母、韻母、聲調皆可），就記一筆，供「錯字本」畫面列出常錯字、以及調音器
 * 挑字練習使用。
 *
 * 跟 sql.java（帳號密碼用，目前未使用）是完全獨立的資料庫，不共用表格，
 * 避免不同用途的資料混在一起。
 */
public class PronunciationMistakeDbHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "pronunciation_mistakes.db";
    private static final int DATABASE_VERSION = 1;

    private static final String TABLE_NAME = "mistakes";
    private static final String COL_ID = "id";
    private static final String COL_CHARACTER = "character_text";
    private static final String COL_TARGET_PHONEME = "target_phoneme";
    private static final String COL_EXPECTED_BOPOMOFO = "expected_bopomofo";
    private static final String COL_ACTUAL_BOPOMOFO = "actual_bopomofo";
    private static final String COL_TIMESTAMP = "timestamp";

    // 標準注音符號順序（聲母 → 介音/韻母 → 聲調），給「依注音順序排序」用。
    // 不在這個表裡的符號(例如退回整串正確注音當標籤的例外情況)一律排到最後。
    private static final String BOPOMOFO_ORDER =
            "ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙㄧㄨㄩㄚㄛㄜㄝㄞㄟㄠㄡㄢㄣㄤㄥㄦ˙ˊˇˋ";

    // 聲調符號順序（二聲ˊ、三聲ˇ、四聲ˋ、輕聲˙）；一聲沒有符號，通常不會被單獨記成一個
    // 差異符號，所以沒放進來。給「依聲調排序」用：有聲調錯誤的排前面，其餘排到最後。
    private static final String TONE_ORDER = "ˊˇˋ˙";

    public enum SortMode {
        BY_COUNT,           // 錯誤次數由多到少
        BY_TIME,            // 最近念錯的排前面
        BY_BOPOMOFO_ORDER,  // 依注音符號順序(ㄅㄆㄇ...)排列
        BY_TONE             // 依聲調排列，聲調念錯的排前面
    }

    /** 同一個字底下，某一個音錯了幾次。 */
    public static class PhonemeCount {
        public final String phoneme;
        public final int count;

        public PhonemeCount(String phoneme, int count) {
            this.phoneme = phoneme;
            this.count = count;
        }
    }

    /** 錯字本一行：一個字，底下可能有好幾種不同的錯法(聲母錯、韻母錯、聲調錯...)各自計數。 */
    public static class CharacterMistakeGroup {
        public final String character;
        public final List<PhonemeCount> phonemeCounts;
        public final int totalCount;
        public final long latestTimestamp;
        /** 這個字正確的完整注音(聲母+韻母+聲調，例如「ㄅㄞˊ」)，取最近一次紀錄的版本，
         *  供調音器「整字評分」使用。理論上同一個字的正確讀音不會變，除非是多音字。 */
        public final String expectedBopomofo;

        public CharacterMistakeGroup(String character, List<PhonemeCount> phonemeCounts,
                                      int totalCount, long latestTimestamp, String expectedBopomofo) {
            this.character = character;
            this.phonemeCounts = phonemeCounts;
            this.totalCount = totalCount;
            this.latestTimestamp = latestTimestamp;
            this.expectedBopomofo = expectedBopomofo;
        }
    }

    public PronunciationMistakeDbHelper(Context context) {
        super(context.getApplicationContext(), UserProfiles.databaseName(context), null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_NAME + " (" +
                COL_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                COL_CHARACTER + " TEXT NOT NULL, " +
                COL_TARGET_PHONEME + " TEXT NOT NULL, " +
                COL_EXPECTED_BOPOMOFO + " TEXT, " +
                COL_ACTUAL_BOPOMOFO + " TEXT, " +
                COL_TIMESTAMP + " INTEGER NOT NULL)");
    }

    // ---------- 爆破音(送氣)問題：附加的小問題，獨立一張表 ----------
    // 不放進 mistakes 表：錯字本平常的清單、次數與排序都不受影響，只有選「爆破音」時才顯示。
    // 用 CREATE TABLE IF NOT EXISTS 在第一次用到時建立，不必升 DATABASE_VERSION
    // (onUpgrade 會整個刪表重建，升版本會清空使用者的錯字紀錄)。
    private static final String ASP_TABLE = "aspiration_issues";
    private static final String COL_INITIAL = "initial";
    private static final String COL_FEEDBACK = "feedback";

    private static void ensureAspirationTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + ASP_TABLE + " (" +
                COL_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                COL_CHARACTER + " TEXT NOT NULL, " +
                COL_INITIAL + " TEXT NOT NULL, " +
                COL_EXPECTED_BOPOMOFO + " TEXT, " +
                COL_FEEDBACK + " TEXT NOT NULL, " +
                COL_TIMESTAMP + " INTEGER NOT NULL)");
    }

    /** 調音器回報送氣過強(TOO_MUCH_AIR)或不足(NEED_MORE_AIR)時記一筆。 */
    public void recordAspiration(String character, String initial, String expectedBopomofo, String feedback) {
        SQLiteDatabase db = getWritableDatabase();
        ensureAspirationTable(db);
        ContentValues values = new ContentValues();
        values.put(COL_CHARACTER, character);
        values.put(COL_INITIAL, initial);
        values.put(COL_EXPECTED_BOPOMOFO, expectedBopomofo);
        values.put(COL_FEEDBACK, feedback);
        values.put(COL_TIMESTAMP, System.currentTimeMillis());
        db.insert(ASP_TABLE, null, values);
    }

    /** 這個字有沒有送氣問題的紀錄。 */
    public boolean hasAspiration(String character) {
        SQLiteDatabase db = getWritableDatabase();
        ensureAspirationTable(db);
        try (Cursor c = db.rawQuery("SELECT 1 FROM " + ASP_TABLE + " WHERE " + COL_CHARACTER + " = ? LIMIT 1",
                new String[]{character})) {
            return c.moveToFirst();
        }
    }

    /** 移除某個字的送氣問題(調音器連續答對、或在爆破音清單左滑刪除)。 */
    public void clearAspiration(String character) {
        SQLiteDatabase db = getWritableDatabase();
        ensureAspirationTable(db);
        db.delete(ASP_TABLE, COL_CHARACTER + " = ?", new String[]{character});
    }

    public void deleteAllAspiration() {
        SQLiteDatabase db = getWritableDatabase();
        ensureAspirationTable(db);
        db.delete(ASP_TABLE, null, null);
    }

    /**
     * 「爆破音」清單：有送氣問題的字，每個字一行，底下依「ㄅ 送氣太強」「ㄆ 送氣不足」分別計數；次數多的排前面。
     * 沿用 CharacterMistakeGroup，phoneme 欄位放顯示文字。
     */
    public List<CharacterMistakeGroup> getAspirationGroups() {
        SQLiteDatabase db = getWritableDatabase();
        ensureAspirationTable(db);
        Map<String, List<PhonemeCount>> byChar = new LinkedHashMap<>();
        Map<String, Integer> totalByChar = new LinkedHashMap<>();
        Map<String, Long> latestByChar = new LinkedHashMap<>();
        Map<String, String> expectedByChar = new LinkedHashMap<>();
        String sql = "SELECT " + COL_CHARACTER + ", " + COL_INITIAL + ", " + COL_FEEDBACK + ", COUNT(*), MAX("
                + COL_TIMESTAMP + "), MAX(" + COL_EXPECTED_BOPOMOFO + ") FROM " + ASP_TABLE
                + " GROUP BY " + COL_CHARACTER + ", " + COL_INITIAL + ", " + COL_FEEDBACK;
        try (Cursor c = db.rawQuery(sql, null)) {
            while (c.moveToNext()) {
                String ch = c.getString(0);
                String label = c.getString(1) + ("TOO_MUCH_AIR".equals(c.getString(2)) ? " 送氣太強" : " 送氣不足");
                int cnt = c.getInt(3);
                List<PhonemeCount> list = byChar.get(ch);
                if (list == null) {
                    list = new ArrayList<>();
                    byChar.put(ch, list);
                }
                list.add(new PhonemeCount(label, cnt));
                Integer prev = totalByChar.get(ch);
                totalByChar.put(ch, (prev == null ? 0 : prev) + cnt);
                Long prevLatest = latestByChar.get(ch);
                if (prevLatest == null || c.getLong(4) > prevLatest) {
                    latestByChar.put(ch, c.getLong(4));
                }
                expectedByChar.put(ch, c.getString(5));
            }
        }
        List<CharacterMistakeGroup> groups = new ArrayList<>();
        for (Map.Entry<String, List<PhonemeCount>> e : byChar.entrySet()) {
            groups.add(new CharacterMistakeGroup(e.getKey(), e.getValue(), totalByChar.get(e.getKey()),
                    latestByChar.get(e.getKey()), expectedByChar.get(e.getKey())));
        }
        Collections.sort(groups, new Comparator<CharacterMistakeGroup>() {
            @Override
            public int compare(CharacterMistakeGroup a, CharacterMistakeGroup b) {
                return Integer.compare(b.totalCount, a.totalCount);
            }
        });
        return groups;
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_NAME);
        onCreate(db);
    }

    /**
     * 記錄一筆注音念錯的資料。targetPhoneme 是這次念錯的那個符號（聲母/韻母/聲調皆可，
     * 例如「ㄅ」「ㄨㄤ」「ˊ」)，由呼叫端從 expected/actual 的差異裡自己判斷。
     */
    public void recordMistake(String character, String targetPhoneme, String expectedBopomofo, String actualBopomofo) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put(COL_CHARACTER, character);
        values.put(COL_TARGET_PHONEME, targetPhoneme);
        values.put(COL_EXPECTED_BOPOMOFO, expectedBopomofo);
        values.put(COL_ACTUAL_BOPOMOFO, actualBopomofo);
        values.put(COL_TIMESTAMP, System.currentTimeMillis());
        db.insert(TABLE_NAME, null, values);
    }

    /**
     * 查詢錯字本要顯示的所有資料，同一個字的不同錯法(聲母錯/韻母錯/聲調錯)合併成一行，
     * 並依指定的排序方式排好順序。
     */
    public List<CharacterMistakeGroup> getMistakeGroups(SortMode sortMode) {
        SQLiteDatabase db = getReadableDatabase();
        String sql = "SELECT " + COL_CHARACTER + ", " + COL_TARGET_PHONEME +
                ", COUNT(*) AS cnt, MAX(" + COL_TIMESTAMP + ") AS latest FROM " + TABLE_NAME +
                " GROUP BY " + COL_CHARACTER + ", " + COL_TARGET_PHONEME;

        // 用 LinkedHashMap 先把同一個字的各種錯法收在一起
        Map<String, List<PhonemeCount>> phonemesByChar = new LinkedHashMap<>();
        Map<String, Integer> totalByChar = new LinkedHashMap<>();
        Map<String, Long> latestByChar = new LinkedHashMap<>();

        // 注意：minSdkVersion 23 沒有 core library desugaring，不能用 Map.computeIfAbsent()/
        // merge()、List.sort()（這些是 API 24 才加進 java.util 的方法），全部改用手動寫法。
        try (Cursor cursor = db.rawQuery(sql, null)) {
            while (cursor.moveToNext()) {
                String character = cursor.getString(0);
                String phoneme = cursor.getString(1);
                int cnt = cursor.getInt(2);
                long latest = cursor.getLong(3);

                List<PhonemeCount> list = phonemesByChar.get(character);
                if (list == null) {
                    list = new ArrayList<>();
                    phonemesByChar.put(character, list);
                }
                list.add(new PhonemeCount(phoneme, cnt));

                Integer prevTotal = totalByChar.get(character);
                totalByChar.put(character, (prevTotal == null ? 0 : prevTotal) + cnt);

                Long prevLatest = latestByChar.get(character);
                if (prevLatest == null || latest > prevLatest) {
                    latestByChar.put(character, latest);
                }
            }
        }

        // 每個字正確的完整注音，取最近一筆紀錄的版本，供調音器整字評分使用
        Map<String, String> expectedBopomofoByChar = new LinkedHashMap<>();
        String latestSql = "SELECT " + COL_CHARACTER + ", " + COL_EXPECTED_BOPOMOFO + " FROM " + TABLE_NAME + " m1" +
                " WHERE " + COL_TIMESTAMP + " = (SELECT MAX(" + COL_TIMESTAMP + ") FROM " + TABLE_NAME +
                " m2 WHERE m2." + COL_CHARACTER + " = m1." + COL_CHARACTER + ")";
        try (Cursor cursor = db.rawQuery(latestSql, null)) {
            while (cursor.moveToNext()) {
                expectedBopomofoByChar.put(cursor.getString(0), cursor.getString(1));
            }
        }

        List<CharacterMistakeGroup> groups = new ArrayList<>();
        for (Map.Entry<String, List<PhonemeCount>> entry : phonemesByChar.entrySet()) {
            String character = entry.getKey();
            List<PhonemeCount> phonemeCounts = entry.getValue();
            // 同一行裡的多種錯法，固定依注音符號順序排列，畫面看起來比較一致
            Collections.sort(phonemeCounts, new Comparator<PhonemeCount>() {
                @Override
                public int compare(PhonemeCount a, PhonemeCount b) {
                    return bopomofoOrderIndex(a.phoneme) - bopomofoOrderIndex(b.phoneme);
                }
            });
            groups.add(new CharacterMistakeGroup(character, phonemeCounts,
                    totalByChar.get(character), latestByChar.get(character),
                    expectedBopomofoByChar.get(character)));
        }

        switch (sortMode) {
            case BY_TIME:
                Collections.sort(groups, new Comparator<CharacterMistakeGroup>() {
                    @Override
                    public int compare(CharacterMistakeGroup a, CharacterMistakeGroup b) {
                        return Long.compare(b.latestTimestamp, a.latestTimestamp);
                    }
                });
                break;
            case BY_BOPOMOFO_ORDER:
                // 依這個字正確的完整注音排(跟字典一樣)，不是依「錯在」哪個音：
                // 原本比的是第一筆錯誤符號，聲調念錯的字(例如 堡 ㄅㄠˇ 錯在 ˇ)都會被排到最後
                Collections.sort(groups, new Comparator<CharacterMistakeGroup>() {
                    @Override
                    public int compare(CharacterMistakeGroup a, CharacterMistakeGroup b) {
                        int d = BopomofoOrder.compare(a.expectedBopomofo, b.expectedBopomofo);
                        return d != 0 ? d : a.character.compareTo(b.character);
                    }
                });
                break;
            case BY_TONE:
                // 不管這次實際錯在聲母/韻母/聲調，都依「這個字正確答案本身是第幾聲」排序，
                // 直接看 expectedBopomofo 結尾是不是聲調符號來判斷。
                Collections.sort(groups, new Comparator<CharacterMistakeGroup>() {
                    @Override
                    public int compare(CharacterMistakeGroup a, CharacterMistakeGroup b) {
                        int toneA = toneOrderIndexFromExpected(a.expectedBopomofo);
                        int toneB = toneOrderIndexFromExpected(b.expectedBopomofo);
                        return toneA - toneB;
                    }
                });
                break;
            case BY_COUNT:
            default:
                Collections.sort(groups, new Comparator<CharacterMistakeGroup>() {
                    @Override
                    public int compare(CharacterMistakeGroup a, CharacterMistakeGroup b) {
                        return Integer.compare(b.totalCount, a.totalCount);
                    }
                });
                break;
        }
        return groups;
    }

    private static int bopomofoOrderIndex(String phoneme) {
        if (phoneme == null || phoneme.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        int idx = BOPOMOFO_ORDER.indexOf(phoneme.charAt(0));
        return idx >= 0 ? idx : Integer.MAX_VALUE;
    }

    /**
     * 依「這個字正確答案的完整注音」判斷是第幾聲：結尾是聲調符號就對應二~五聲；
     * 結尾不是聲調符號代表一聲(排最前面，-1)；完全沒有資料的例外情況排到最後面。
     */
    private static int toneOrderIndexFromExpected(String expectedBopomofo) {
        if (expectedBopomofo == null || expectedBopomofo.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        char lastChar = expectedBopomofo.charAt(expectedBopomofo.length() - 1);
        int idx = TONE_ORDER.indexOf(lastChar);
        return idx >= 0 ? idx : -1;
    }

    /** 查詢某個音目前總共記錄了幾筆錯誤，主要給除錯/驗證用。 */
    public int getMistakeCount(String targetPhoneme) {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor cursor = db.rawQuery(
                "SELECT COUNT(*) FROM " + TABLE_NAME + " WHERE " + COL_TARGET_PHONEME + " = ?",
                new String[]{targetPhoneme})) {
            if (cursor.moveToFirst()) {
                return cursor.getInt(0);
            }
        }
        return 0;
    }

    /** 刪除某個字底下的所有錯誤紀錄(不分是哪個音錯的)，供錯字本單筆(左滑)刪除使用。 */
    public void deleteMistakesForCharacter(String character) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete(TABLE_NAME, COL_CHARACTER + " = ?", new String[]{character});
    }

    /** 清空整個錯字本，供「一鍵全部刪除」使用。 */
    public void deleteAllMistakes() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete(TABLE_NAME, null, null);
    }
}
