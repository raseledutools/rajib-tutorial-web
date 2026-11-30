package com.rajibtutorial.ytpremium;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.IBinder;
import android.net.wifi.WifiManager;
import android.os.PowerManager;

/** Foreground "media playback" service: keeps the process (and the WebView's audio) alive with the screen off or the app in the background. */
public class KeepAliveService extends Service {
    private static final String CH = "ytp_bg";
    private PowerManager.WakeLock wl;
    private WifiManager.WifiLock wfl;
    private BroadcastReceiver screenRx;
    static final String ACT_TOGGLE = "com.rajibtutorial.ytpremium.TOGGLE";
    static final String ACT_NEXT = "com.rajibtutorial.ytpremium.NEXT";
    static final String ACT_PREV = "com.rajibtutorial.ytpremium.PREV";
    static final String ACT_BACK = "com.rajibtutorial.ytpremium.BACK10";
    static final String ACT_FWD = "com.rajibtutorial.ytpremium.FWD10";
    static final int NOTIF_ID = 1;
    /** true while the foreground service (= the media notification) is up */
    static volatile boolean running;

    static void start(Context c) {
        Intent i = new Intent(c, KeepAliveService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) { }
    }

    static void stop(Context c) {
        try { c.stopService(new Intent(c, KeepAliveService.class)); } catch (Exception ignored) { }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String act = intent == null ? null : intent.getAction();
        final Handler main = new Handler(Looper.getMainLooper());
        if (ACT_TOGGLE.equals(act)) MainActivity.togglePlayback();
        else if (ACT_NEXT.equals(act)) main.post(NativePlayer::next);
        else if (ACT_PREV.equals(act)) main.post(NativePlayer::prev);
        else if (ACT_BACK.equals(act)) MainActivity.seekBy(-10_000L);
        else if (ACT_FWD.equals(act)) MainActivity.seekBy(10_000L);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(CH, "Background playback", NotificationManager.IMPORTANCE_LOW));
        }
        Notification n = MediaNotif.build(this);
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(NOTIF_ID, n);
            running = true;
            PlayLog.add("foreground service up");
        } catch (Exception e) {
            PlayLog.add("foreground service refused: " + e);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (wl == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ytpremium:bg");
                wl.setReferenceCounted(false);
                wl.acquire(6 * 60 * 60 * 1000L);
            }
        }
        if (wfl == null) {
            try {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wm != null) {
                    wfl = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ytpremium:wifi");
                    wfl.setReferenceCounted(false);
                    wfl.acquire();
                }
            } catch (Exception ignored) { }
        }
        watchScreen();
        return START_NOT_STICKY;
    }

    /** Screen off: the video track is switched off (data + battery saver), the sound goes on. Screen on: the picture is back. */
    private void watchScreen() {
        if (screenRx != null) return;
        screenRx = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                boolean off = Intent.ACTION_SCREEN_OFF.equals(i.getAction());
                NativePlayer.setAutoAudio(NativePlayer.AUTO_SCREEN, off && NativePlayer.autoAudioEnabled(c));
            }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        try { registerReceiver(screenRx, f); } catch (Exception e) { screenRx = null; return; }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && !pm.isInteractive() && NativePlayer.autoAudioEnabled(this)) NativePlayer.setAutoAudio(NativePlayer.AUTO_SCREEN, true);
    }

    @Override
    public void onDestroy() {
        running = false;
        PlayLog.add("foreground service stopped");
        if (screenRx != null) {
            try { unregisterReceiver(screenRx); } catch (Exception ignored) { }
            screenRx = null;
            NativePlayer.setAutoAudio(NativePlayer.AUTO_SCREEN, false);
        }
        try { if (wfl != null && wfl.isHeld()) wfl.release(); } catch (Exception ignored) { }
        wfl = null;
        if (wl != null && wl.isHeld()) wl.release();
        wl = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
