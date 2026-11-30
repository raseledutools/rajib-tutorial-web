package com.rajibtutorial.ytpremium;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Watch time, daily limit, sleep timer and prayer-time reminders. MainActivity calls tick() every 10 seconds. */
final class Guardian {
    private Guardian() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("ytp", Context.MODE_PRIVATE); }

    static String day(int daysAgo) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, -daysAgo);
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(c.getTime());
    }

    static long seconds(Context c, String day) { return sp(c).getLong("wt_" + day, 0); }

    static String fmtSec(long s) {
        long m = s / 60;
        return m >= 60 ? (m / 60) + "h " + (m % 60) + "m" : m + "m";
    }

    /** returns "SLEEP", "LIMIT", "PRAYER:<name>" when the video must stop now, else null */
    static String tick(Context c, boolean playing, long sec) {
        SharedPreferences p = sp(c);
        String today = day(0);
        if (playing && sec > 0) p.edit().putLong("wt_" + today, p.getLong("wt_" + today, 0) + sec).apply();

        long end = p.getLong("sleepEnd", 0);
        if (end > 0 && System.currentTimeMillis() >= end) {
            p.edit().putLong("sleepEnd", 0).apply();
            notify(c, "ytp_guard", "Reminders", 4713, "Sleep timer", "ঘুমের টাইমার শেষ, ভিডিও বন্ধ করা হয়েছে।");
            return "SLEEP";
        }
        if (p.getBoolean("prayerPause", true)) {
            int i = Prayer.dueNow(c);
            if (i >= 0) {
                String key = today + ":" + i;
                if (!key.equals(p.getString("prHandled", ""))) {
                    p.edit().putString("prHandled", key).apply();
                    notify(c, "ytp_guard", "Reminders", 4714, Prayer.NAME[i] + " নামাযের সময় হয়েছে",
                        "ওযু করে নামাযে দাঁড়ান। ভিডিও পরে দেখা যাবে, ইনশাআল্লাহ।");
                    if (playing) return "PRAYER:" + Prayer.NAME[i];
                }
            }
        }
        int lim = Kids.on(c) ? Kids.limit(c) : p.getInt("limitMin", 0);
        if (lim > 0 && playing && p.getLong("wt_" + today, 0) >= lim * 60L) {
            if (!today.equals(p.getString("limNote", ""))) {
                p.edit().putString("limNote", today).apply();
                notify(c, "ytp_guard", "Reminders", 4715, "আজকের watch limit শেষ", "আজ " + lim + " মিনিট দেখা হয়ে গেছে। কাল আবার।");
            }
            return "LIMIT";
        }
        return null;
    }

    static void notify(Context c, String chan, String chanName, int id, String title, String text) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) nm.createNotificationChannel(new NotificationChannel(chan, chanName, NotificationManager.IMPORTANCE_DEFAULT));
            }
            PendingIntent pi = PendingIntent.getActivity(c, id,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification n = new NotificationCompat.Builder(c, chan)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
            NotificationManagerCompat.from(c).notify(id, n);
        } catch (Throwable ignored) { }
    }

    /** one hadith / verse notification every morning at 7 */
    public static class Daily extends Worker {
        public Daily(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

        @NonNull @Override public Result doWork() {
            Context c = getApplicationContext();
            String ms = AdultGuard.checkMilestone(c);
            if (ms != null) Guardian.notify(c, "ytp_daily", "Daily hadith", 4716, "🔥 Streak", ms);
            if (!sp(c).getBoolean("dailyHadith", true)) return Result.success();
            String[] h = AdultGuard.randomReminder();
            Guardian.notify(c, "ytp_daily", "Daily hadith", 4712, "আজকের স্মরণ", h[0] + "\n— " + h[1]);
            return Result.success();
        }

        static void schedule(Context c) {
            try {
                Calendar t = Calendar.getInstance();
                t.set(Calendar.HOUR_OF_DAY, 7);
                t.set(Calendar.MINUTE, 0);
                t.set(Calendar.SECOND, 0);
                if (t.getTimeInMillis() <= System.currentTimeMillis()) t.add(Calendar.DAY_OF_YEAR, 1);
                long delay = t.getTimeInMillis() - System.currentTimeMillis();
                PeriodicWorkRequest req = new PeriodicWorkRequest.Builder(Daily.class, 24, TimeUnit.HOURS)
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS).build();
                WorkManager.getInstance(c.getApplicationContext())
                    .enqueueUniquePeriodicWork("ytp_daily_hadith", ExistingPeriodicWorkPolicy.KEEP, req);
            } catch (Throwable ignored) { }
        }
    }
}
