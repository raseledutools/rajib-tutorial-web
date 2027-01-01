package com.rajibtutorial.ytpremium.rt;

import com.rajibtutorial.ytpremium.R;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Notification-shade / lock-screen controls for ANY lesson video (saved offline copy, direct stream or YouTube page):
 * thumbnail + title, play / pause, back 10 s, forward 10 s, and a seek bar. One MediaSession, one notification,
 * driven by whichever player is attached (see {@link Ctl}).
 */
final class PlayerNotif {
    private PlayerNotif() { }

    /** What a player has to offer so the notification can mirror and drive it (all calls on the main thread). */
    interface Ctl {
        boolean isPlaying();
        long position();          // ms
        long duration();          // ms, <= 0 when unknown
        void play();
        void pause();
        void seekTo(long ms);
    }

    private static final String CH = "rt_player";
    private static final int ID = 7711;
    private static final String A_TOGGLE = "com.rajibtutorial.player.TOGGLE";
    private static final String A_BACK = "com.rajibtutorial.player.BACK";
    private static final String A_FWD = "com.rajibtutorial.player.FWD";
    private static final String A_CLOSE = "com.rajibtutorial.player.CLOSE";
    private static final long STEP = 10_000L;

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static Context app;
    private static MediaSession ms;
    private static Ctl ctl;
    private static String title = "", thumbKey = "";
    private static Bitmap art;
    private static boolean receiverOn;
    private static boolean lastPlaying;
    private static long lastNotifyAt;

    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            if (ctl == null) return;
            update(false);
            H.postDelayed(this, 1000);
        }
    };

    private static final BroadcastReceiver RX = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            Ctl p = ctl;
            if (p == null || i == null || i.getAction() == null) return;
            try {
                switch (i.getAction()) {
                    case A_TOGGLE: if (p.isPlaying()) p.pause(); else p.play(); break;
                    case A_BACK: p.seekTo(Math.max(0, p.position() - STEP)); break;
                    case A_FWD: {
                        long d = p.duration();
                        long t = p.position() + STEP;
                        p.seekTo(d > 0 ? Math.min(d - 500, t) : t);
                        break;
                    }
                    case A_CLOSE: p.pause(); detach(p); return;
                    default: return;
                }
            } catch (Exception ignored) { }
            H.postDelayed(() -> update(true), 250);
        }
    };

    // ── public API ────────────────────────────────────────────────────────────────────────────────

    /** Starts showing the controls for this player. thumbUrl may be null (the app icon is used then). */
    static void attach(Context c, Ctl player, String videoTitle, String thumbUrl, String cacheKey) {
        if (c == null || player == null) return;
        app = c.getApplicationContext();
        ctl = player;
        title = videoTitle == null ? "" : videoTitle;
        lastPlaying = !player.isPlaying();                 // force the first notify
        try {
            ensureChannel();
            ensureReceiver();
            session();
            loadArt(thumbUrl, cacheKey);
        } catch (Exception ignored) { }
        H.removeCallbacks(TICK);
        H.post(TICK);
        update(true);
    }

    /** Removes the notification when this player goes away (ignored if another player has taken over). */
    static void detach(Ctl player) {
        if (player != null && player != ctl) return;
        ctl = null;
        H.removeCallbacks(TICK);
        try {
            if (app != null) {
                NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) nm.cancel(ID);
            }
            if (ms != null) { ms.setActive(false); ms.release(); ms = null; }
            if (receiverOn && app != null) { app.unregisterReceiver(RX); receiverOn = false; }
        } catch (Exception ignored) { }
        art = null;
        thumbKey = "";
    }

    /** YouTube thumbnail for a lesson link, or null for a non-YouTube link. */
    static String ytThumb(String url) {
        if (url == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "(?:youtube\\.com/(?:watch\\?v=|embed/|shorts/|live/)|youtu\\.be/)([A-Za-z0-9_-]{11})").matcher(url);
        return m.find() ? "https://img.youtube.com/vi/" + m.group(1) + "/hqdefault.jpg" : null;
    }

    // ── internals ─────────────────────────────────────────────────────────────────────────────────

    private static void ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CH, "Lesson player", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }

    private static void ensureReceiver() {
        if (receiverOn) return;
        IntentFilter f = new IntentFilter();
        f.addAction(A_TOGGLE); f.addAction(A_BACK); f.addAction(A_FWD); f.addAction(A_CLOSE);
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(RX, f, Context.RECEIVER_NOT_EXPORTED);
        else app.registerReceiver(RX, f);
        receiverOn = true;
    }

    private static MediaSession session() {
        if (ms == null) {
            ms = new MediaSession(app, "RajibLesson");
            ms.setCallback(new MediaSession.Callback() {
                @Override public void onPlay() { Ctl p = ctl; if (p != null) p.play(); }
                @Override public void onPause() { Ctl p = ctl; if (p != null) p.pause(); }
                @Override public void onSeekTo(long pos) { Ctl p = ctl; if (p != null) p.seekTo(pos); }
                @Override public void onRewind() { Ctl p = ctl; if (p != null) p.seekTo(Math.max(0, p.position() - STEP)); }
                @Override public void onFastForward() { Ctl p = ctl; if (p != null) p.seekTo(p.position() + STEP); }
                @Override public void onStop() { Ctl p = ctl; if (p != null) { p.pause(); detach(p); } }
            }, H);
            ms.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            ms.setActive(true);
        }
        return ms;
    }

    private static void loadArt(final String url, final String key) {
        final String k = key == null ? "" : key;
        if (url == null || url.isEmpty()) { art = null; thumbKey = k; return; }
        if (k.equals(thumbKey) && art != null) return;
        thumbKey = k;
        art = null;
        final Context c = app;
        new Thread(() -> {
            Bitmap b = null;
            try {
                File f = new File(c.getCacheDir(), "rt_thumb_" + Math.abs(k.hashCode()) + ".jpg");
                if (f.exists() && f.length() > 500) b = BitmapFactory.decodeFile(f.getPath());     // works offline too
                if (b == null) {
                    HttpURLConnection u = (HttpURLConnection) new URL(url).openConnection();
                    u.setConnectTimeout(6000); u.setReadTimeout(8000);
                    try (InputStream in = u.getInputStream(); FileOutputStream out = new FileOutputStream(f)) {
                        byte[] buf = new byte[8192]; int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    } finally { u.disconnect(); }
                    b = BitmapFactory.decodeFile(f.getPath());
                }
            } catch (Exception ignored) { }
            final Bitmap res = b;
            if (res != null) H.post(() -> { if (k.equals(thumbKey)) { art = res; update(true); } });
        }).start();
    }

    private static PendingIntent pi(int req, String action) {
        Intent i = new Intent(action).setPackage(app.getPackageName());
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(app, req, i, fl);
    }

    private static void update(boolean force) {
        Ctl p = ctl;
        if (p == null || app == null) return;
        try {
            boolean playing = p.isPlaying();
            long pos = Math.max(0, p.position()), dur = p.duration();
            MediaSession s = session();
            s.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                    | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_REWIND | PlaybackState.ACTION_FAST_FORWARD
                    | PlaybackState.ACTION_STOP)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, pos,
                    playing ? 1f : 0f, SystemClock.elapsedRealtime())
                .build());
            MediaMetadata.Builder m = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Rajib E-Face")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, dur > 0 ? dur : -1);
            if (art != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
            s.setMetadata(m.build());

            long now = SystemClock.elapsedRealtime();
            if (!force && playing == lastPlaying && now - lastNotifyAt < 15_000) return;   // seek bar is driven by the session
            lastPlaying = playing;
            lastNotifyAt = now;
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(ID, build(playing));
        } catch (Exception ignored) { }
    }

    @SuppressWarnings("deprecation")
    private static Notification build(boolean playing) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(app, CH) : new Notification.Builder(app);
        Intent open = new Intent(app, com.rajibtutorial.ytpremium.HomeActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        b.setContentIntent(PendingIntent.getActivity(app, 0, open, fl))
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title.isEmpty() ? "Rajib E-Face" : title)
            .setContentText("Rajib E-Face")
            .setOngoing(playing).setShowWhen(false)
            .setDeleteIntent(pi(4, A_CLOSE))
            .setVisibility(Notification.VISIBILITY_PUBLIC);
        if (art != null) b.setLargeIcon(art);
        b.addAction(new Notification.Action.Builder(android.R.drawable.ic_media_rew, "Back 10s", pi(2, A_BACK)).build());
        b.addAction(new Notification.Action.Builder(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
            playing ? "Pause" : "Play", pi(1, A_TOGGLE)).build());
        b.addAction(new Notification.Action.Builder(android.R.drawable.ic_media_ff, "Forward 10s", pi(3, A_FWD)).build());
        b.setStyle(new Notification.MediaStyle().setMediaSession(session().getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        return b.build();
    }
}
