package com.rajibtutorial.ytpremium;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Keeps the process alive while a shared link is being saved in the background (the user stays in Facebook / YouTube).
 * Stops itself when the download queue is empty and nothing is still being looked up.
 */
public class DlService extends Service {
    private static final int NOTIF_ID = 9001;

    /** links that are still being resolved (not in the queue yet) */
    static final AtomicInteger PENDING = new AtomicInteger();

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!YtSaver.anyRunning() && PENDING.get() <= 0) {
                stopForeground(true);
                stopSelf();
                return;
            }
            try { ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIF_ID, build()); } catch (Exception ignored) { }
            h.postDelayed(this, 2000);
        }
    };

    static void start(Context c) {
        try {
            Intent i = new Intent(c, DlService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) { }
    }

    private Notification build() {
        int n = YtSaver.active().size();
        return new NotificationCompat.Builder(this, Notifs.CH_SAVE)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Saving videos")
            .setContentText(n > 0 ? n + " in the download queue" : "Getting the video…")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Notifs.init(this);
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(NOTIF_ID, build());
        } catch (Exception e) { stopSelf(); return START_NOT_STICKY; }
        h.removeCallbacks(poll);
        h.postDelayed(poll, 2000);
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
