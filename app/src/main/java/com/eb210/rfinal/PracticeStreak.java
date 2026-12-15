package com.eb210.rfinal;

import android.content.Context;

import java.util.Calendar;
import java.util.Set;
import java.util.TreeSet;

/**
 * 連續練習天數(每位使用者各自一份)：做任一項練習(單詞、送氣、聲調、語速)就記下今天。
 * 日期用「本地時區的第幾天」整數存，避免 minSdk 23 沒有 java.time。
 */
final class PracticeStreak {

    static final String PREF_DAYS = "practiceDays";
    /** 只保留最近這麼多天，夠算連續天數就好。 */
    private static final int KEEP_DAYS = 400;

    private PracticeStreak() {
    }

    static int today() {
        Calendar c = Calendar.getInstance();
        long local = c.getTimeInMillis() + c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET);
        return (int) (local / 86_400_000L); // Math.floorDiv 要 API 24；現在的時間一定是正的
    }

    /** 記下今天有練習；今天第一次練習時在畫面上放一個點火動畫(天數 +1)。 */
    static void markToday(Context context) {
        Set<Integer> days = load(context);
        int today = today();
        if (days.add(today)) {
            UserProfiles.prefs(context, UserProfiles.MAIN_PREFS).edit()
                    .putString(PREF_DAYS, serialize(days, today)).apply();
            if (context instanceof android.app.Activity) {
                StreakCelebration.show((android.app.Activity) context, streak(days, today));
            }
        }
    }

    static int currentStreak(Context context) {
        return streak(load(context), today());
    }

    static boolean practicedToday(Context context) {
        return load(context).contains(today());
    }

    static Set<Integer> load(Context context) {
        return parse(UserProfiles.prefs(context, UserProfiles.MAIN_PREFS).getString(PREF_DAYS, ""));
    }

    /** 連續天數：今天還沒練的話從昨天往回算(今天還來得及，不算中斷)；昨天也沒練就是 0。 */
    static int streak(Set<Integer> days, int today) {
        int d = days.contains(today) ? today : today - 1;
        int n = 0;
        while (days.contains(d)) {
            n++;
            d--;
        }
        return n;
    }

    static String serialize(Set<Integer> days, int today) {
        StringBuilder sb = new StringBuilder();
        for (int d : new TreeSet<>(days)) {
            if (d > today - KEEP_DAYS) {
                sb.append(sb.length() > 0 ? "," : "").append(d);
            }
        }
        return sb.toString();
    }

    static Set<Integer> parse(String s) {
        Set<Integer> days = new TreeSet<>();
        if (s == null || s.isEmpty()) {
            return days;
        }
        for (String p : s.split(",")) {
            try {
                days.add(Integer.parseInt(p.trim()));
            } catch (NumberFormatException ignored) {
                // 壞掉的一筆跳過，其他照算
            }
        }
        return days;
    }
}
