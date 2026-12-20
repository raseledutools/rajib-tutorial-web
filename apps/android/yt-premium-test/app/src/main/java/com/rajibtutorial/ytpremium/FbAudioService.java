package com.rajibtutorial.ytpremium;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/** Keeps the sound of a Facebook video going when the app is left or the screen is locked (foreground "media playback" service + a notification with Play/Pause). */
public class FbAudioService extends Service {
    private static final String CH = "fb_bg_audio";
    private static final int ID = 7;
    static final String ACT_TOGGLE = "com.rajibtutorial.ytpremium.FB_TOGGLE";
    static final String ACT_CLOSE = "com.rajibtutorial.ytpremium.FB_CLOSE";
    static volatile boolean running;

    private PowerManager.WakeLock wl;
    private WifiManager.WifiLock wfl;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable idleStop = this::stopSelf;
    private String title = "";
    private boolean playing;

    /** start (or update) while a video is playing / paused */
    static void update(Context c, String title, boolean playing) {
        Intent i = new Intent(c, FbAudioService.class).putExtra("title", title == null ? "" : title).putExtra("playing", playing);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) { }
    }

    static void stop(Context c) {
        try { c.stopService(new Intent(c, FbAudioService.class)); } catch (Exception ignored) { }
    }

    @Override
    public int onStartCommand(Intent in, int flags, int startId) {
        String act = in == null ? null : in.getAction();
        if (ACT_CLOSE.equals(act)) { FacebookActivity.bgPause(); stopSelf(); return START_NOT_STICKY; }
        if (ACT_TOGGLE.equals(act)) { FacebookActivity.bgToggle(); }
        else if (in != null) { title = in.getStringExtra("title"); playing = in.getBooleanExtra("playing", true); }
        if (title == null) title = "";
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null)
            nm.createNotificationChannel(new NotificationChannel(CH, "Facebook background audio", NotificationManager.IMPORTANCE_LOW));
        Notification n = build();
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(ID, n);
            running = true;
        } catch (Exception e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (wl == null) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ytpremium:fbaudio");
                wl.setReferenceCounted(false);
                wl.acquire(4 * 60 * 60 * 1000L);
            }
        }
        if (wfl == null) {
            try {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wm != null) {
                    wfl = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "ytpremium:fbwifi");
                    wfl.setReferenceCounted(false);
                    wfl.acquire();
                }
            } catch (Exception ignored) { }
        }
        h.removeCallbacks(idleStop);
        if (!playing) h.postDelayed(idleStop, 3 * 60 * 1000L);      // paused for 3 minutes: give the battery back
        return START_NOT_STICKY;
    }

    private Notification build() {
        int pf = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        Intent open = new Intent(this, FacebookActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        b.setContentIntent(PendingIntent.getActivity(this, 0, open, pf | PendingIntent.FLAG_UPDATE_CURRENT))
            .setOngoing(playing).setShowWhen(false).setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title.isEmpty() ? "Facebook video" : title)
            .setContentText(playing ? "Playing in the background" : "Paused");
        b.addAction(action(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, playing ? "Pause" : "Play", ACT_TOGGLE, 1, pf));
        b.addAction(action(android.R.drawable.ic_menu_close_clear_cancel, "Close", ACT_CLOSE, 2, pf));
        b.setStyle(new Notification.MediaStyle().setShowActionsInCompactView(0, 1));
        b.setVisibility(Notification.VISIBILITY_PUBLIC);
        return b.build();
    }

    private Notification.Action action(int icon, String label, String act, int req, int pf) {
        PendingIntent pi = PendingIntent.getService(this, req, new Intent(this, FbAudioService.class).setAction(act), pf | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icon), label, pi).build();
    }

    @Override
    public void onDestroy() {
        running = false;
        h.removeCallbacks(idleStop);
        try { if (wfl != null && wfl.isHeld()) wfl.release(); } catch (Exception ignored) { }
        wfl = null;
        if (wl != null && wl.isHeld()) wl.release();
        wl = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
