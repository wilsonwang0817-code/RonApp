package com.eb210.rfinal;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import java.util.Calendar;

/**
 * 每天提醒練習：時間到如果目前的使用者今天還沒練習，就跳一則通知。
 * 用不精確的每日鬧鐘(不需要「精確鬧鐘」權限，系統可能晚幾分鐘)；重開機後重新排程。
 * 提醒設定跟著手機，不分使用者。
 */
public class PracticeReminder extends BroadcastReceiver {

    private static final String PREFS = "practiceReminder";
    private static final String KEY_ON = "on";
    private static final String KEY_HOUR = "hour";
    private static final String KEY_MINUTE = "minute";
    private static final String CHANNEL = "practice";
    private static final int NOTIFICATION_ID = 1104;

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isOn(Context context) {
        return prefs(context).getBoolean(KEY_ON, false);
    }

    static int hour(Context context) {
        return prefs(context).getInt(KEY_HOUR, 20);
    }

    static int minute(Context context) {
        return prefs(context).getInt(KEY_MINUTE, 0);
    }

    static String timeText(Context context) {
        return String.format(java.util.Locale.US, "%02d:%02d", hour(context), minute(context));
    }

    static void enable(Context context, int hour, int minute) {
        prefs(context).edit().putBoolean(KEY_ON, true).putInt(KEY_HOUR, hour).putInt(KEY_MINUTE, minute).apply();
        schedule(context);
    }

    static void disable(Context context) {
        prefs(context).edit().putBoolean(KEY_ON, false).apply();
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(alarmIntent(context));
        }
    }

    private static PendingIntent alarmIntent(Context context) {
        Intent intent = new Intent(context, PracticeReminder.class);
        return PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void schedule(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, hour(context));
        next.set(Calendar.MINUTE, minute(context));
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis()) {
            next.add(Calendar.DAY_OF_MONTH, 1);
        }
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(),
                AlarmManager.INTERVAL_DAY, alarmIntent(context));
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            if (isOn(context)) {
                schedule(context);
            }
            return;
        }
        if (!isOn(context) || PracticeStreak.practicedToday(context)) {
            return;
        }
        int streak = PracticeStreak.currentStreak(context);
        String text = streak > 0
                ? "已經連續練習 " + streak + " 天，今天也來念幾個字吧！"
                : "今天還沒練習，念幾個字就好！";
        notify(context, text);
    }

    private static void notify(Context context, String text) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "練習提醒",
                    NotificationManager.IMPORTANCE_DEFAULT));
        }
        Intent open = new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent tap = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder) // 狀態列圖示要單色，恐龍彩色圖會變成白色方塊
                .setContentTitle("🔥 練習時間到了")
                .setContentText(text)
                .setContentIntent(tap)
                .setAutoCancel(true);
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, b.build());
        } catch (SecurityException e) {
            // Android 13 以上沒給通知權限：不跳，打開 App 時主畫面的連續天數還是看得到
        }
    }
}
