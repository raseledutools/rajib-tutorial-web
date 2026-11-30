package com.rajibtutorial;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;

/**
 * Doze-proof update check. WorkManager's 15-min job is "deferrable": with the app closed, in a deep App-Standby bucket
 * or in Doze the system may hold it back for hours. This chain of setAndAllowWhileIdle() alarms wakes the app even then
 * (no special permission needed), runs the same check (which also starts the Wi-Fi auto download + install) and arms the
 * next one. It is re-armed on every app start, on boot and after the app itself is updated.
 */
public class UpdateReceiver extends BroadcastReceiver {
    static final String ACT_CHECK = "com.rajibtutorial.UPDATE_CHECK";
    private static final long EVERY_MS = 15 * 60 * 1000L;
    private static final int REQ = 77;

    @Override
    public void onReceive(Context ctx, Intent intent) {
        final Context app = ctx.getApplicationContext();
        schedule(app, EVERY_MS);                      // arm the next round first, whatever happens below
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try { new UpdateChecker(app).checkAndNotifyBlocking(); }
            catch (Throwable ignored) { }
            finally { pr.finish(); }
        }).start();
    }

    static void schedule(Context c) { schedule(c, EVERY_MS); }

    static void schedule(Context c, long delayMs) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            PendingIntent pi = PendingIntent.getBroadcast(c, REQ,
                new Intent(c, UpdateReceiver.class).setAction(ACT_CHECK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            long at = SystemClock.elapsedRealtime() + delayMs;
            if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
            else am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
        } catch (Throwable ignored) { }
    }
}
