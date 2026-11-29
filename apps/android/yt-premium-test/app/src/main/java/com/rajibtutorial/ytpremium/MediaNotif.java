package com.rajibtutorial.ytpremium;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

/**
 * The media notification + lock-screen / headset / Bluetooth controls: a MediaSession that mirrors the native player
 * (title, channel, thumbnail, position, play / pause / previous / next / seek).
 */
final class MediaNotif {
    private MediaNotif() {}

    static final String CH = "ytp_bg";
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static MediaSession ms;
    private static volatile Bitmap art;
    private static volatile String artId = "";

    @SuppressWarnings("deprecation")
    private static synchronized MediaSession session(Context app) {
        if (ms == null) {
            ms = new MediaSession(app, "YtPremium");
            ms.setCallback(new MediaSession.Callback() {
                @Override public void onPlay() { NativePlayer.resume(); }
                @Override public void onPause() { NativePlayer.pause(); }
                @Override public void onStop() { NativePlayer.pause(); }
                @Override public void onSkipToNext() { NativePlayer.next(); }
                @Override public void onSkipToPrevious() { NativePlayer.prev(); }
                @Override public void onRewind() { MainActivity.seekBy(-10_000L); }
                @Override public void onFastForward() { MainActivity.seekBy(10_000L); }
                @Override public void onSeekTo(long pos) { NativePlayer.seekTo(pos); }
            }, H);
            ms.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            ms.setActive(true);
        }
        return ms;
    }

    /** keep the session (lock screen, notification seek bar) in step with the player */
    private static void sync(Context app) {
        MediaSession s = session(app);
        ExoPlayer p = NativePlayer.player();
        if (!NativePlayer.active() || p == null) {
            s.setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_NONE, 0, 0f).build());
            return;
        }
        int st = p.getPlaybackState();
        int state = st == Player.STATE_BUFFERING ? PlaybackState.STATE_BUFFERING
            : (p.getPlayWhenReady() && st != Player.STATE_ENDED) ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        long dur = p.getDuration();
        if (dur == C.TIME_UNSET || dur < 0) dur = -1;
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
            | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP
            | PlaybackState.ACTION_REWIND | PlaybackState.ACTION_FAST_FORWARD;
        float speed = state == PlaybackState.STATE_PLAYING ? p.getPlaybackParameters().speed : 0f;
        s.setPlaybackState(new PlaybackState.Builder()
            .setActions(actions)
            .setState(state, Math.max(0, p.getCurrentPosition()), speed, SystemClock.elapsedRealtime())
            .setBufferedPosition(Math.max(0, p.getBufferedPosition()))
            .build());
        MediaMetadata.Builder m = new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, NativePlayer.title())
            .putString(MediaMetadata.METADATA_KEY_ARTIST, NativePlayer.uploader())
            .putLong(MediaMetadata.METADATA_KEY_DURATION, dur);
        Bitmap a = art;
        if (a != null && artId.equals(NativePlayer.id())) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, a);
        s.setMetadata(m.build());
    }

    private static void loadArt(final Context app, final String id) {
        if (id == null || id.equals(artId)) return;
        artId = id;
        art = null;
        new Thread(() -> {
            Bitmap b = null;
            java.io.File f = new java.io.File(app.getCacheDir(), "ntf_" + id + ".jpg");
            try { if (f.exists() && f.length() > 500) b = android.graphics.BitmapFactory.decodeFile(f.getPath()); } catch (Exception ignored) { }
            if (b == null) {
                b = Thumbs.fetch(Thumbs.of(id));
                if (b != null) {
                    try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.JPEG, 85, o); } catch (Exception ignored) { }
                }
            }
            if (b != null && id.equals(artId)) {
                art = b;
                H.post(() -> onChange(app));
            }
        }).start();
    }

    /** called by NativePlayer whenever something changed: refresh the session and (if running) the notification */
    static void onChange(Context c) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        try {
            if (NativePlayer.active()) loadArt(app, NativePlayer.id());
            sync(app);
            if (KeepAliveService.running) {
                NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) nm.notify(KeepAliveService.NOTIF_ID, build(app));
            }
        } catch (Exception ignored) { }
    }

    private static Notification.Action act(Context c, int icon, String label, String action, int req, int pf) {
        Intent i = new Intent(c, KeepAliveService.class).setAction(action);
        PendingIntent pi = PendingIntent.getService(c, req, i, pf | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(icon, label, pi).build();
    }

    static Notification build(Context c) {
        int pf = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH) : new Notification.Builder(c);
        boolean nat = NativePlayer.active();
        Intent open;
        if (nat) {
            open = new Intent(c, NativeWatchActivity.class)
                .putExtra(NativeWatchActivity.EXTRA_ID, NativePlayer.id())
                .putExtra(NativeWatchActivity.EXTRA_TITLE, NativePlayer.title())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        } else {
            open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        }
        PendingIntent pi = PendingIntent.getActivity(c, 0, open, pf | PendingIntent.FLAG_UPDATE_CURRENT);
        b.setContentIntent(pi).setOngoing(true).setShowWhen(false).setSmallIcon(android.R.drawable.ic_media_play);
        if (nat) {
            boolean playing = NativePlayer.isPlaying();
            String t = NativePlayer.title();
            b.setContentTitle(t.isEmpty() ? "YouTube Premium Test" : t).setContentText(NativePlayer.uploader());
            Bitmap a = art;
            if (a != null && artId.equals(NativePlayer.id())) b.setLargeIcon(a);
            b.addAction(act(c, android.R.drawable.ic_media_rew, "Back 10s", KeepAliveService.ACT_BACK, 2, pf));
            b.addAction(act(c, playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                playing ? "Pause" : "Play", KeepAliveService.ACT_TOGGLE, 1, pf));
            b.addAction(act(c, android.R.drawable.ic_media_ff, "Forward 10s", KeepAliveService.ACT_FWD, 3, pf));
            if (NativePlayer.hasNext()) b.addAction(act(c, android.R.drawable.ic_media_next, "Next", KeepAliveService.ACT_NEXT, 5, pf));
            b.setStyle(new Notification.MediaStyle().setMediaSession(session(c).getSessionToken()).setShowActionsInCompactView(0, 1, 2));
            b.setVisibility(Notification.VISIBILITY_PUBLIC);
        } else {
            b.setContentTitle("YouTube Premium Test").setContentText("Playing in the background");
            b.addAction(act(c, android.R.drawable.ic_media_rew, "Back 10s", KeepAliveService.ACT_BACK, 2, pf));
            b.addAction(act(c, android.R.drawable.ic_media_pause, "Play / Pause", KeepAliveService.ACT_TOGGLE, 1, pf));
            b.addAction(act(c, android.R.drawable.ic_media_ff, "Forward 10s", KeepAliveService.ACT_FWD, 3, pf));
            b.setStyle(new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2));
        }
        return b.build();
    }
}
