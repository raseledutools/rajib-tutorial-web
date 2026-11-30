package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.ResolvingDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.source.SingleSampleMediaSource;

import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.io.File;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The one native player of the app (ExoPlayer, lives as long as the process).
 * It plays the mini player, the floating window and the lock-screen / background audio, so none of them depend on the WebView.
 * Every method except prefetch() must be called on the main thread.
 */
final class NativePlayer {
    private NativePlayer() {}

    interface Pos { long ms(); }
    interface Cb { void done(boolean ok, String err); }

    /** set by the floating window's "expand" button; MainActivity reads it when it comes to the front */
    static volatile boolean expandRequested;

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Map<String, Object[]> CACHE = new java.util.LinkedHashMap<String, Object[]>(16, 0.75f, true) {   // id -> {Res, time}, newest 30 kept
        @Override protected boolean removeEldestEntry(Map.Entry<String, Object[]> e) { return size() > 30; }
    };
    private static final Set<String> BUSY = new HashSet<>();
    private static final long TTL = 20 * 60 * 1000L;
    private static ExoPlayer exo;
    private static Context appCtx;
    private static String id, title;
    private static boolean retried;
    private static YtResolver.Res lastRes;                 // the streams now playing (rebuilt when captions / audio track change)
    private static String subUrl, subLang, uploader = "", nextId, nextTitle, error;
    /** audio-only mode: the video track is switched off (saves data, screen can stay on the poster) */
    static volatile boolean audioOnly;
    /** true while a NativeWatchActivity exists (it autoplays the next video itself) */
    static volatile boolean watchAlive;

    // ── stream links (resolved ahead of time while the web player plays, so a hand-over is instant) ──

    private static YtResolver.Res cached(String vid) {
        synchronized (CACHE) {
            Object[] o = CACHE.get(vid);
            if (o != null && System.currentTimeMillis() - (Long) o[1] < TTL) return (YtResolver.Res) o[0];
        }
        return null;
    }

    /** A video the user is probably about to open (seen on the feed): prepare it, but never more than two preparations at once. */
    static void hint(String vid) {
        synchronized (BUSY) { if (BUSY.size() >= 2) return; }
        prefetch(vid);
    }

    static void prefetch(final String vid) {
        if (vid == null || cached(vid) != null) return;
        synchronized (BUSY) { if (!BUSY.add(vid)) return; }
        new Thread(() -> {
            try { resolve(vid); } catch (Exception ignored) { }
            finally { synchronized (BUSY) { BUSY.remove(vid); } }
        }).start();
    }

    private static YtResolver.Res resolve(String vid) throws Exception {
        YtResolver.Res r = cached(vid);
        if (r != null) return r;
        r = YtResolver.resolve("https://www.youtube.com/watch?v=" + vid);
        synchronized (CACHE) {
            CACHE.put(vid, new Object[]{r, System.currentTimeMillis()});
        }
        return r;
    }

    // ── playback ──

    private static MediaSource src(String url) {
        DefaultHttpDataSource.Factory f = new DefaultHttpDataSource.Factory()
            .setUserAgent(YtResolver.userAgentFor(url))
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000);
        // YouTube throttles a plain open-ended download; asking for an explicit range ("bytes=0-") is served at full speed
        ResolvingDataSource.Factory rf = new ResolvingDataSource.Factory(f, spec -> {
            if (spec.position == 0 && spec.length == C.LENGTH_UNSET && spec.httpRequestHeaders.get("Range") == null) {
                Map<String, String> h = new HashMap<>(spec.httpRequestHeaders);
                h.put("Range", "bytes=0-");
                return spec.withRequestHeaders(h);
            }
            return spec;
        });
        return new ProgressiveMediaSource.Factory(rf).createMediaSource(MediaItem.fromUri(url));
    }

    static ExoPlayer player() { return exo; }

    private static final Runnable SAVER = new Runnable() {
        @Override public void run() {
            if (exo != null && exo.isPlaying()) saveHistory();
            H.postDelayed(this, 5000);
        }
    };

    private static ExoPlayer ensure(Context app) {
        if (exo == null) {
            appCtx = app;
            exo = new ExoPlayer.Builder(app)
                // start after 1 s of data (default 2.5 s), keep up to 60 s ahead so a slow moment does not stall the picture
                .setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(20000, 60000, 1000, 2000).build())
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false)   // focus is handled below: only a call may pause the sound
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
            applyVideoTrack();
            AudioFx.attach(app, exo.getAudioSessionId());        // equalizer / volume boost follow the player everywhere
            SponsorBlock.start(app);                             // auto-skip sponsor parts (watch screen, mini player, floating window, screen off)
            exo.addListener(new Player.Listener() {
                @Override public void onAudioSessionIdChanged(int audioSessionId) { AudioFx.attach(appCtx, audioSessionId); }
                @Override public void onPlayerError(PlaybackException e) {
                    PlayLog.add("player error " + e.getErrorCodeName() + ": " + e.getMessage());
                    // the video decoder / surface failed (typical in the background or when the floating window takes over):
                    // keep the SOUND going - switch the picture off and continue from the same second
                    boolean videoOn = !(audioOnly || autoMask != 0);
                    if (videoOn && e.errorCode >= PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
                        && e.errorCode <= PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED) {
                        PlayLog.add("video decoder failed -> audio only, same position");
                        autoMask |= AUTO_ERR;
                        applyVideoTrack();
                        exo.prepare();
                        exo.setPlayWhenReady(true);
                        return;
                    }
                    // expired link: resolve again once and continue where it stopped
                    if (!retried && id != null && appCtx != null && lastRes != null) {
                        retried = true;
                        final String v = id, t = title;
                        final long pos = exo.getCurrentPosition();
                        synchronized (CACHE) { CACHE.remove(v); }
                        start(appCtx, v, t, () -> pos, null);
                    } else {
                        String m = e.getMessage();
                        error = (m == null || m.isEmpty()) ? "Playback error" : m;
                        changed();
                    }
                }
                @Override public void onPlaybackStateChanged(int st) {
                    PlayLog.add("state " + (st == Player.STATE_IDLE ? "IDLE" : st == Player.STATE_BUFFERING ? "BUFFERING" : st == Player.STATE_READY ? "READY" : "ENDED"));
                    // nobody is looking at the watch screen (screen off / mini player): go on with the next video
                    if (st == Player.STATE_ENDED && !watchAlive && nextId != null && appCtx != null && autoNext(appCtx)) next();
                    changed();
                }
                @Override public void onIsPlayingChanged(boolean playing) {
                    PlayLog.add("isPlaying=" + playing + (playing ? "" : " state=" + exo.getPlaybackState() + " suppress=" + exo.getPlaybackSuppressionReason()));
                    changed();
                }
                @Override public void onPlayWhenReadyChanged(boolean pw, int reason) {
                    PlayLog.add("playWhenReady=" + pw + " reason=" + reason + (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ? " (audio focus lost)" : ""));
                    if (pw) { userPaused = false; takeFocus(); }
                    else if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
                        && SystemClock.elapsedRealtime() - internalPauseAt > 500) { userPaused = true; focusPaused = false; dropFocus(); }
                    // something else grabbed the audio focus right after the app was left (stray sound, not a call): take it back
                    else if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS && leftAt != 0
                        && SystemClock.elapsedRealtime() - leftAt < 10000) {
                        H.removeCallbacks(FOCUS_BACK);
                        H.postDelayed(FOCUS_BACK, 700);
                    }
                    changed();
                }
            });
            H.postDelayed(SAVER, 5000);
            H.postDelayed(WATCH, 3000);
        }
        return exo;
    }


    // ── audio focus: we ask for it when playback starts, but losing it never pauses the sound - only a phone call / voice call does ──
    private static boolean focusPaused;
    private static long internalPauseAt;

    private static boolean callActive() {
        try {
            AudioManager am = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            int m = am.getMode();
            return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION || m == AudioManager.MODE_RINGTONE;
        } catch (Exception e) { return false; }
    }

    private static final AudioManager.OnAudioFocusChangeListener FOCUS = change -> H.post(() -> {
        if (exo == null || appCtx == null) return;
        PlayLog.add("audio focus change " + change + (callActive() ? " (call)" : ""));
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (focusPaused && !userPaused) { focusPaused = false; exo.setPlayWhenReady(true); }
        } else if (callActive() && exo.getPlayWhenReady()) {
            focusPaused = true;
            internalPauseAt = SystemClock.elapsedRealtime();
            exo.setPlayWhenReady(false);
        }                                                  // any other loss (another app, the page, the launcher): keep playing
    });

    @SuppressWarnings("deprecation")
    private static void takeFocus() {
        try {
            AudioManager am = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.requestAudioFocus(FOCUS, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        } catch (Exception ignored) { }
    }

    @SuppressWarnings("deprecation")
    private static void dropFocus() {
        try {
            AudioManager am = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.abandonAudioFocus(FOCUS);
        } catch (Exception ignored) { }
    }

    private static boolean userPaused;
    private static long leftAt, focusWindow;
    private static int focusFixes;

    private static final Runnable FOCUS_BACK = new Runnable() {
        @Override public void run() {
            if (exo == null || id == null || appCtx == null || userPaused || exo.getPlayWhenReady()) return;
            try {
                AudioManager am = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
                if (am != null && am.getMode() != AudioManager.MODE_NORMAL) return;        // a call: never fight it
            } catch (Exception ignored) { }
            long now = SystemClock.elapsedRealtime();
            if (now - focusWindow > 60000) { focusWindow = now; focusFixes = 0; }
            if (focusFixes >= 3) return;
            focusFixes++;
            PlayLog.add("audio focus was taken in the background: playing again (#" + focusFixes + ")");
            exo.setPlayWhenReady(true);
        }
    };

    // ── watchdog: the sound must not stop by itself ─────────────────────────────────────────────
    // While the user wants playback (play button on) and the player is stuck (error, endless buffering, idle), the stream is
    // resolved again and playback continues from the same position — up to 3 times in 2 minutes. A pause by the user is never undone.
    private static long stuckSince, lastStartAt, recovWindow;
    private static int recov;

    private static final Runnable WATCH = new Runnable() {
        @Override public void run() {
            try { watch(); } catch (Throwable t) { PlayLog.add("watch failed: " + t); }
            H.postDelayed(this, 3000);
        }
    };

    private static void watch() {
        if (exo == null || id == null || appCtx == null || !exo.getPlayWhenReady()) { stuckSince = 0; return; }
        int st = exo.getPlaybackState();
        if (st == Player.STATE_ENDED) { stuckSince = 0; return; }
        long now = SystemClock.elapsedRealtime();
        if (now - lastStartAt < 25000) { stuckSince = 0; return; }                   // a new stream is still being resolved / buffered
        boolean healthy = st == Player.STATE_READY && exo.isPlaying();
        boolean suppressed = exo.getPlaybackSuppressionReason() != Player.PLAYBACK_SUPPRESSION_REASON_NONE;   // a call / other app has the sound
        if (healthy || suppressed) { stuckSince = 0; return; }
        if (stuckSince == 0) { stuckSince = now; PlayLog.add("stalled (state " + st + ")"); return; }
        if (now - stuckSince < (st == Player.STATE_BUFFERING ? 15000 : 6000)) return;
        stuckSince = 0;
        if (now - recovWindow > 120000) { recovWindow = now; recov = 0; }
        if (recov >= 3) { PlayLog.add("watchdog: gave up"); return; }
        recov++;
        final String v = id, t = title;
        final long pos = Math.max(0, exo.getCurrentPosition());
        PlayLog.add("watchdog: recover #" + recov + " at " + pos + " ms");
        synchronized (CACHE) { CACHE.remove(v); }
        retried = false;
        start(appCtx, v, t, () -> pos, null);
        if (!KeepAliveService.running) KeepAliveService.start(appCtx);
    }

    static boolean autoNext(Context c) {
        return c.getApplicationContext().getSharedPreferences("ytp", Context.MODE_PRIVATE).getBoolean("autoNext", true);
    }

    private static void saveHistory() {
        if (exo == null || id == null || appCtx == null) return;
        if (exo.getPlaybackState() == Player.STATE_IDLE) return;
        long pos = Math.max(0, exo.getCurrentPosition()), d = exo.getDuration();
        if (pos < 3000 && !exo.isPlaying()) return;
        History.save(appCtx, id, title, pos, d == C.TIME_UNSET ? 0 : d);
    }

    /** player state changed: history, lock-screen session and notification follow */
    private static void changed() {
        if (appCtx == null) return;
        saveHistory();
        MediaNotif.onChange(appCtx);
    }

    /** uploader + the first "Up next" video (for the notification's Next button and background autoplay) */
    static void learn(String vid, StreamInfo si) {
        if (vid == null || si == null || !vid.equals(id)) return;
        uploader = si.getUploaderName() == null ? "" : si.getUploaderName();
        nextId = null;
        nextTitle = null;
        List<InfoItem> items = si.getRelatedItems();
        if (items != null) {
            for (InfoItem it : items) {
                if (!(it instanceof StreamInfoItem)) continue;
                String n = NativeWatchActivity.idOf(it.getUrl());
                if (n == null) continue;
                nextId = n;
                nextTitle = it.getName();
                break;
            }
        }
        final Context c = appCtx;
        if (c != null) H.post(() -> MediaNotif.onChange(c));
    }

    private static void learnAsync(final String vid) {
        new Thread(() -> {
            try { learn(vid, YtResolver.streamInfo(vid)); } catch (Exception ignored) { }
        }).start();
    }

    /** a fresh video (not the same one again): forget the previous video's captions / next / error */
    private static void begin(String vid, String ttl) {
        boolean again = vid.equals(id);
        id = vid;
        title = ttl;
        error = null;
        if (!again) {
            autoMask &= ~AUTO_ERR;
            applyVideoTrack();
            retried = false;
            subUrl = null;
            subLang = null;
            uploader = "";
            nextId = null;
            nextTitle = null;
        }
    }

    private static MediaSource build(YtResolver.Res r) {
        MediaSource s = src(r.url);
        if (r.audioUrl != null) s = new MergingMediaSource(s, src(r.audioUrl));
        if (subUrl != null) {
            DefaultHttpDataSource.Factory f = new DefaultHttpDataSource.Factory()
                .setUserAgent(YtResolver.userAgentFor(subUrl)).setConnectTimeoutMs(15000).setReadTimeoutMs(20000);
            MediaItem.SubtitleConfiguration sc = new MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUrl))
                .setMimeType(MimeTypes.TEXT_VTT)
                .setLanguage(subLang == null ? "en" : subLang)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build();
            MediaSource sub = new SingleSampleMediaSource.Factory(f).createMediaSource(sc, C.TIME_UNSET);
            s = new MergingMediaSource(s, sub);
        }
        return s;
    }

    private static void apply(YtResolver.Res r, long posMs) {
        lastRes = r;
        ExoPlayer p = exo;
        p.setMediaSource(build(r), Math.max(0L, posMs));
        p.prepare();
        p.setPlayWhenReady(true);
    }

    /** Resolve (usually instant, see prefetch) and start playing. `pos` is asked right before playback starts. */
    static void start(final Context c, final String vid, final String ttl, final Pos pos, final Cb cb) {
        final Context app = c.getApplicationContext();
        lastStartAt = SystemClock.elapsedRealtime();
        PlayLog.add("start " + vid);
        new Thread(() -> {
            try {
                final YtResolver.Res r = resolve(vid);
                H.post(() -> {
                    try {
                        ensure(app);
                        begin(vid, ttl);
                        apply(r, pos.ms());
                        learnAsync(vid);
                        if (cb != null) cb.done(true, null);
                    } catch (Exception e) {
                        if (cb != null) cb.done(false, String.valueOf(e.getMessage()));
                    }
                });
            } catch (final Exception e) {
                H.post(() -> {
                    error = String.valueOf(e.getMessage());
                    if (cb != null) cb.done(false, String.valueOf(e.getMessage()));
                });
            }
        }).start();
    }

    /** Main thread: play an already chosen stream pair (quality picker / audio track) from `posMs`. */
    static void play(Context c, String vid, String ttl, YtResolver.Res r, long posMs) {
        ensure(c.getApplicationContext());
        begin(vid, ttl);
        apply(r, posMs);
        learnAsync(vid);
    }

    /** Main thread: play a saved (offline) file. */
    static void playFile(Context c, String vid, String ttl, File f, long posMs) {
        Context app = c.getApplicationContext();
        ExoPlayer p = ensure(app);
        begin(vid, ttl);
        lastRes = null;
        MediaSource s = new ProgressiveMediaSource.Factory(new DefaultDataSource.Factory(app))
            .createMediaSource(MediaItem.fromUri(Uri.fromFile(f)));
        p.setMediaSource(s, Math.max(0L, posMs));
        p.prepare();
        p.setPlayWhenReady(true);
        learnAsync(vid);
    }

    // ── remote controls (notification, lock screen, headset) ──

    static void resume() { if (exo != null && id != null) { if (exo.getPlaybackState() == Player.STATE_ENDED) exo.seekTo(0); exo.setPlayWhenReady(true); } }
    static void pause() { if (exo != null) exo.setPlayWhenReady(false); }
    static void seekTo(long ms) { if (exo != null) exo.seekTo(Math.max(0, ms)); }
    static void prev() { if (exo != null) exo.seekTo(0); }
    static boolean hasNext() { return nextId != null; }
    /** notification / lock-screen Back 10 s / Forward 10 s */
    static void seekBy(long deltaMs) {
        if (exo == null) return;
        long dur = exo.getDuration();
        long t = exo.getCurrentPosition() + deltaMs;
        if (dur > 0) t = Math.min(t, dur - 500);
        exo.seekTo(Math.max(0, t));
        if (appCtx != null) H.postDelayed(() -> MediaNotif.onChange(appCtx), 200);
    }
    static void next() {
        if (appCtx == null || nextId == null) return;
        start(appCtx, nextId, nextTitle == null ? "" : nextTitle, () -> 0L, null);
    }

    // ── audio only / captions / misc ──

    static void setAudioOnly(boolean on) {
        audioOnly = on;
        applyVideoTrack();
    }

    /**
     * Reasons, besides the user's own "Audio only" button, to switch the picture off (nobody is looking at it, so its data and
     * battery are saved; ExoPlayer stops loading the video file while its track is off): the floating window is minimized to a
     * bubble, or the screen is off. Settings > "Auto audio-only in background" turns this off.
     */
    static final int AUTO_BUBBLE = 1, AUTO_SCREEN = 2, AUTO_BG = 4, AUTO_ERR = 8;
    private static int autoMask;

    static boolean autoAudioEnabled(Context c) {
        return c.getApplicationContext().getSharedPreferences("ytp", Context.MODE_PRIVATE).getBoolean("autoAudioBg", true);
    }

    /** Main thread. */
    static void setAutoAudio(int reason, boolean on) {
        if (on) autoMask |= reason; else autoMask &= ~reason;
        applyVideoTrack();
    }

    /**
     * Home / recents pressed and nothing shows the picture (floating window off or not allowed): switch the video track off,
     * so the sound no longer depends on a video surface / hardware video decoder that Android takes away in the background.
     * Called with on=false when the app is back on screen.
     */
    /** Home / recents pressed while the floating window shows the picture: only remember the moment (see FOCUS_BACK) */
    static void markLeft(boolean on) { leftAt = on ? SystemClock.elapsedRealtime() : 0; }

    static void leftApp(Context c, boolean on) {
        if (on && !autoAudioEnabled(c)) { markLeft(true); return; }
        leftAt = on ? SystemClock.elapsedRealtime() : 0;
        if (on) PlayLog.add("leaving app: foreground service running=" + KeepAliveService.running);
        boolean was = (autoMask & AUTO_BG) != 0;
        setAutoAudio(AUTO_BG, on);
        if (on != was) PlayLog.add("app left -> picture " + (on ? "off, sound only" : "back"));
    }

    private static void applyVideoTrack() {
        if (exo == null) return;
        boolean off = audioOnly || autoMask != 0;
        exo.setTrackSelectionParameters(exo.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, off).build());
    }

    /** Captions on (a WebVTT link) or off (null); the picture keeps its position. */
    static void setSubtitle(String url, String lang) {
        subUrl = url;
        subLang = lang;
        if (exo != null && lastRes != null) {
            long pos = exo.getCurrentPosition();
            boolean pw = exo.getPlayWhenReady();
            exo.setMediaSource(build(lastRes), Math.max(0L, pos));
            exo.prepare();
            exo.setPlayWhenReady(pw);
        }
    }

    static boolean captionsOn() { return subUrl != null; }
    static YtResolver.Res res() { return lastRes; }
    static String uploader() { return uploader == null ? "" : uploader; }
    static String error() { return error; }

    static void clearCache() {
        synchronized (CACHE) { CACHE.clear(); }
    }

    static void setTitle(String t) { if (id != null && t != null && !t.isEmpty()) title = t; }

    static boolean active() { return exo != null && id != null; }
    static String id() { return id; }
    static String title() { return title == null ? "" : title; }
    static long posMs() { return exo == null ? 0 : Math.max(0, exo.getCurrentPosition()); }

    static boolean isPlaying() {
        return exo != null && exo.getPlayWhenReady() && exo.getPlaybackState() != Player.STATE_ENDED;
    }

    static void toggle() {
        if (exo == null) return;
        if (exo.getPlaybackState() == Player.STATE_ENDED) { exo.seekTo(0); exo.setPlayWhenReady(true); }
        else exo.setPlayWhenReady(!exo.getPlayWhenReady());
    }

    static void stop() {
        if (exo != null) { saveHistory(); exo.stop(); exo.clearMediaItems(); }
        id = null; title = null; error = null; lastRes = null; nextId = null;
        focusPaused = false;
        if (appCtx != null) { dropFocus(); MediaNotif.onChange(appCtx); }
    }
}
