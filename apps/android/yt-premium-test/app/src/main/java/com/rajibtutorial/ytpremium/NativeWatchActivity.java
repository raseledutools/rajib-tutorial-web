package com.rajibtutorial.ytpremium;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.TextureView;
import android.view.VelocityTracker;
import android.view.animation.DecelerateInterpolator;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.text.HtmlCompat;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.exoplayer.ExoPlayer;

import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.SubtitlesStream;
import org.schabi.newpipe.extractor.stream.Description;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Native watch screen (the "Native" choice of the sidebar's Player setting): ExoPlayer video with our own controls
 * (seek bar, double-tap ±10 s, speed, quality up to 1080p, fullscreen, Picture-in-Picture), title / description,
 * Save, and an "Up next" list. Back keeps the video playing in the mini player of the main screen.
 */
public class NativeWatchActivity extends Activity {

    static final String EXTRA_ID = "id", EXTRA_TITLE = "title", EXTRA_POS = "pos";
    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
    private static final int BG = 0xFF0F0F0F;

    static void open(Context c, String id, String title, long posMs) {
        Intent i = new Intent(c, NativeWatchActivity.class)
            .putExtra(EXTRA_ID, id).putExtra(EXTRA_TITLE, title == null ? "" : title).putExtra(EXTRA_POS, posMs);
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    private boolean audioFile;                       // the video being played is a saved .m4a
    private final Handler ui = new Handler(Looper.getMainLooper());
    private static final ExecutorService IMG = Executors.newFixedThreadPool(3);
    private static final LruCache<String, Bitmap> BMP = new LruCache<>(40);

    private LinearLayout page;
    private FrameLayout videoBox, controls;
    private TextureView tv;
    private ImageView poster;
    private LinearLayout centerRow;
    private Ico icoPlay, icoPrev, icoNext;
    private boolean controlsOn = true, starting;
    private final Player.Listener frameL = new Player.Listener() {
        @Override public void onRenderedFirstFrame() { poster.setVisibility(View.GONE); }
    };
    private ScrollView scroll;
    private TextView titleView, metaView, voteView, sbBtn, descView, timeView, durView, speedBtn, qualBtn, saveBtn, seekHint;
    private SeekBar seek;
    private LinearLayout relatedBox;

    private String curId = "", curTitle = "";
    private boolean full, pip, seeking, qualityBusy, endedHandled, descOpen;
    private int speedIdx = 2;
    private long lastTouch;
    private int vw, vh, bw, bh;
    private final List<String[]> related = new ArrayList<>();   // {id, title}
    private GestureDetector gd;
    private ScaleGestureDetector sgd;
    private AudioManager am;
    private TextView capView, audioBtn, errView;
    private LinearLayout errBox;
    private int gType;                          // 0 none, 1 brightness, 2 volume, 3 seek
    private float volBase, volAcc, seekAcc, scaleAcc = 1f;
    private boolean longSpeed, fill;
    /** captions: the player's cues are drawn in our own text view */
    private final Player.Listener capL = new Player.Listener() {
        @Override public void onCues(CueGroup g) {
            if (capView == null) return;
            StringBuilder sb = new StringBuilder();
            for (Cue c : g.cues) if (c.text != null && c.text.length() > 0) sb.append(c.text).append('\n');
            String t = sb.toString().trim();
            capView.setText(t);
            capView.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
        }
    };

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        NativePlayer.watchAlive = true;
        try { getWindow().setStatusBarColor(Color.BLACK); getWindow().setNavigationBarColor(BG); } catch (Exception ignored) { }

        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(BG);
        setContentView(page);

        // ── video area ──
        videoBox = new FrameLayout(this);
        videoBox.setBackgroundColor(Color.BLACK);
        tv = new TextureView(this);
        videoBox.addView(tv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        poster = new ImageView(this);                 // the video's picture is on screen the moment you tap, while the stream is being prepared
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackgroundColor(Color.BLACK);
        videoBox.addView(poster, new FrameLayout.LayoutParams(-1, -1));
        seekHint = new TextView(this);
        seekHint.setTextColor(Color.WHITE);
        seekHint.setTextSize(15);
        seekHint.setGravity(Gravity.CENTER);
        seekHint.setBackground(round(0x99000000, 18));
        seekHint.setPadding(dp(14), dp(6), dp(14), dp(6));
        seekHint.setVisibility(View.GONE);
        videoBox.addView(seekHint, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        capView = new TextView(this);
        capView.setTextColor(Color.WHITE);
        capView.setTextSize(14);
        capView.setGravity(Gravity.CENTER);
        capView.setBackground(round(0xAA000000, 4));
        capView.setPadding(dp(8), dp(3), dp(8), dp(3));
        capView.setVisibility(View.GONE);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        cp.bottomMargin = dp(50);
        videoBox.addView(capView, cp);
        buildControls();
        buildErrorBox();
        page.addView(videoBox, new LinearLayout.LayoutParams(-1, portraitH()));

        am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { toggleControls(); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                skip(e.getX() < videoBox.getWidth() / 2f ? -10000 : 10000);
                return true;
            }
            @Override public boolean onDown(MotionEvent e) { return true; }

            /** hold = 2x speed while the finger stays down */
            @Override public void onLongPress(MotionEvent e) {
                ExoPlayer p = NativePlayer.player();
                if (p != null && NativePlayer.isPlaying() && gType == 0) {
                    longSpeed = true;
                    p.setPlaybackSpeed(2f);
                    hint("⏩  2x speed");
                }
            }

            /** fullscreen: left half up/down = brightness, right half = volume; any size: sideways = seek */
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (e1 == null || longSpeed) return false;
                if (gType == 0) {
                    float adx = Math.abs(e2.getX() - e1.getX()), ady = Math.abs(e2.getY() - e1.getY());
                    if (adx < dp(10) && ady < dp(10)) return false;
                    if (adx > ady) gType = 3;
                    else if (full) {
                        gType = e1.getX() < videoBox.getWidth() / 2f ? 1 : 2;
                        volBase = am == null ? 0 : am.getStreamVolume(AudioManager.STREAM_MUSIC);
                        volAcc = 0;
                    } else return false;                  // portrait: a swipe up is "go fullscreen" (see onFling)
                }
                int h = Math.max(1, videoBox.getHeight());
                if (gType == 1) {
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    float cur = lp.screenBrightness < 0 ? 0.5f : lp.screenBrightness;
                    cur = Math.max(0.02f, Math.min(1f, cur + dy / (h * 0.8f)));
                    lp.screenBrightness = cur;
                    getWindow().setAttributes(lp);
                    hint("🔆  " + Math.round(cur * 100) + "%");
                } else if (gType == 2 && am != null) {
                    int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                    volAcc += dy / (h * 0.8f) * max;
                    int nv = Math.max(0, Math.min(max, Math.round(volBase + volAcc)));
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0);
                    hint("🔊  " + (nv * 100 / max) + "%");
                } else if (gType == 3) {
                    seekAcc += -dx / Math.max(1, videoBox.getWidth()) * 90000f;
                    hint((seekAcc < 0 ? "⏪  " : "⏩  ") + Math.round(Math.abs(seekAcc) / 1000f) + " s");
                }
                return true;
            }

            /** portrait: fast swipe up = fullscreen */
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || gType != 0 || pip) return false;
                if (Math.abs(vy) < 1800 || Math.abs(vy) < Math.abs(vx) * 2) return false;
                if (!full && vy < 0) { toggleFull(); return true; }
                if (full && vy > 0) { toggleFull(); return true; }
                return false;
            }
        });
        /** pinch = zoom to fill the screen / back to the original fit */
        sgd = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector d) { scaleAcc = 1f; return true; }
            @Override public boolean onScale(ScaleGestureDetector d) { scaleAcc *= d.getScaleFactor(); return true; }
            @Override public void onScaleEnd(ScaleGestureDetector d) {
                if (scaleAcc > 1.1f && !fill) { fill = true; vw = 0; hint("⤢  Zoom to fill"); }
                else if (scaleAcc < 0.92f && fill) { fill = false; vw = 0; hint("⤡  Original"); }
            }
        });
        videoBox.setOnTouchListener((v, e) -> {
            int act = e.getActionMasked();
            // drag the video down = it shrinks into the mini player (like the YouTube app)
            if (!full && !pip && !minimizing && e.getPointerCount() == 1 && !sgd.isInProgress()) {
                if (act == MotionEvent.ACTION_DOWN) {
                    dsx = e.getRawX(); dsy = e.getRawY(); dragMin = false;
                    if (vt != null) vt.recycle();
                    vt = VelocityTracker.obtain();
                }
                if (vt != null) vt.addMovement(e);
                if (act == MotionEvent.ACTION_MOVE && vt != null) {
                    float dy = e.getRawY() - dsy, dx = e.getRawX() - dsx;
                    if (!dragMin && gType == 0 && !longSpeed && dy > dp(14) && dy > Math.abs(dx) * 1.4f && canMinimize()) {
                        dragMin = true;
                        MotionEvent c = MotionEvent.obtain(e);
                        c.setAction(MotionEvent.ACTION_CANCEL);
                        gd.onTouchEvent(c);                          // the tap / long-press detector must not fire during the drag
                        c.recycle();
                        showControls(false);
                    }
                    if (dragMin) {
                        float[] t = miniTarget();
                        if (t != null && t[2] > 0) applyMin(Math.max(0f, Math.min(1f, (dy - dp(14)) / (t[2] * 0.6f))));
                        return true;
                    }
                }
                if ((act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) && dragMin) {
                    dragMin = false;
                    float vy = 0;
                    if (vt != null) { vt.computeCurrentVelocity(1000); vy = vt.getYVelocity(); vt.recycle(); vt = null; }
                    if (act == MotionEvent.ACTION_UP && (dragP > 0.22f || vy > 1100)) animateMin(dragP, true);
                    else animateMin(dragP, false);
                    return true;
                }
            }
            sgd.onTouchEvent(e);
            if (!sgd.isInProgress()) gd.onTouchEvent(e);
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) endGesture();
            return true;
        });

        // ── info + up next ──
        scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(12), dp(14), dp(24));
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));

        titleView = new TextView(this);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(17);
        titleView.setTypeface(null, android.graphics.Typeface.BOLD);
        col.addView(titleView, new LinearLayout.LayoutParams(-1, -2));

        metaView = new TextView(this);
        metaView.setTextColor(0xFFAAAAAA);
        metaView.setTextSize(13);
        metaView.setPadding(0, dp(4), 0, dp(10));
        col.addView(metaView, new LinearLayout.LayoutParams(-1, -2));

        voteView = new TextView(this);                // likes and dislikes (Return YouTube Dislike)
        voteView.setTextColor(0xFFDDDDDD);
        voteView.setTextSize(14);
        voteView.setPadding(0, 0, 0, dp(10));
        voteView.setVisibility(View.GONE);
        col.addView(voteView, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout social = new LinearLayout(this);          // Subscribe / Like / Dislike (YouTube Data API, needs the Google sign-in)
        social.setOrientation(LinearLayout.HORIZONTAL);
        subBtn = pill("🔔  Subscribe");
        subBtn.setOnClickListener(v -> toggleSub());
        socialPill(social, subBtn, 1.5f, 0);
        likeBtn = pill("👍  Like");
        likeBtn.setOnClickListener(v -> rate("like"));
        socialPill(social, likeBtn, 1f, 8);
        dislikeBtn = pill("👎  Dislike");
        dislikeBtn.setOnClickListener(v -> rate("dislike"));
        socialPill(social, dislikeBtn, 1.2f, 8);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.bottomMargin = dp(8);
        col.addView(social, sl);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        saveBtn = pill("⬇  Save");
        saveBtn.setOnClickListener(v -> save());
        actions.addView(saveBtn, new LinearLayout.LayoutParams(-2, dp(38)));
        TextView shareBtn = pill("↗  Share");
        shareBtn.setOnClickListener(v -> shareVideo());
        LinearLayout.LayoutParams shl = new LinearLayout.LayoutParams(-2, dp(38));
        shl.leftMargin = dp(8);
        actions.addView(shareBtn, shl);
        TextView web = pill("🌐  Open in web");
        web.setOnClickListener(v -> openInWeb());
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, dp(38));
        wl.leftMargin = dp(8);
        actions.addView(web, wl);
        TextView pipBtn = pill("🪟  PiP");
        pipBtn.setOnClickListener(v -> enterPip());
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-2, dp(38));
        pl.leftMargin = dp(8);
        actions.addView(pipBtn, pl);
        audioBtn = pill(NativePlayer.audioOnly ? "🎧  Audio only: ON" : "🎧  Audio only");
        audioBtn.setOnClickListener(v -> toggleAudioOnly());
        addAction(actions, audioBtn);
        TextView ccBtn = pill("💬  Captions");
        ccBtn.setOnClickListener(v -> pickCaptions());
        addAction(actions, ccBtn);
        TextView trkBtn = pill("🔊  Audio track");
        trkBtn.setOnClickListener(v -> pickAudioTrack());
        addAction(actions, trkBtn);
        sbBtn = pill(sbLabel());
        sbBtn.setOnClickListener(v -> {
            SponsorBlock.setEnabled(this, !SponsorBlock.enabled(this));
            sbBtn.setText(sbLabel());
        });
        addAction(actions, sbBtn);
        TextView eqBtn = pill("🎚  Equalizer");
        eqBtn.setOnClickListener(v -> AudioFx.show(this));
        addAction(actions, eqBtn);
        TextView histBtn = pill("🕘  History");
        histBtn.setOnClickListener(v -> startActivity(new Intent(this, HistoryActivity.class)));
        addAction(actions, histBtn);
        TextView setBtn = pill("⚙  Settings");
        setBtn.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        addAction(actions, setBtn);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(actions, new FrameLayout.LayoutParams(-2, -2));
        col.addView(hs, new LinearLayout.LayoutParams(-1, -2));

        descView = new TextView(this);
        descView.setTextColor(0xFFDDDDDD);
        descView.setTextSize(13);
        descView.setMaxLines(3);
        descView.setEllipsize(TextUtils.TruncateAt.END);
        descView.setBackground(round(0xFF1F1F1F, 16));
        descView.setPadding(dp(14), dp(12), dp(14), dp(12));
        descView.setOnClickListener(v -> {
            descOpen = !descOpen;
            descView.setMaxLines(descOpen ? 400 : 3);
        });
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
        dl.topMargin = dp(12);
        col.addView(descView, dl);

        TextView up = new TextView(this);
        up.setText("Up next");
        up.setTextColor(Color.WHITE);
        up.setTextSize(17);
        up.setTypeface(null, android.graphics.Typeface.BOLD);
        up.setPadding(0, dp(20), 0, dp(8));
        col.addView(up, new LinearLayout.LayoutParams(-1, -2));
        relatedBox = new LinearLayout(this);
        relatedBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(relatedBox, new LinearLayout.LayoutParams(-1, -2));

        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        SponsorBlock.init(this);
        SponsorBlock.listener = cat -> hint("⏭  Skipped " + SponsorBlock.label(cat));
        handleIntent(getIntent());
        ui.post(tick);
    }

    /** Share the video link (title + youtube.com link) through Android's share sheet */
    private void shareVideo() {
        if (curId == null || curId.isEmpty()) { Toast.makeText(this, "Nothing to share yet", Toast.LENGTH_SHORT).show(); return; }
        String url = "https://youtu.be/" + curId;
        String text = curTitle == null || curTitle.isEmpty() ? url : curTitle + "\n" + url;
        try {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, curTitle == null ? "" : curTitle)
                .putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(i, "Share video"));
        } catch (Exception e) {
            Toast.makeText(this, "Cannot share", Toast.LENGTH_SHORT).show();
        }
    }

    private String sbLabel() { return SponsorBlock.enabled(this) ? "⏭  SponsorBlock: ON" : "⏭  SponsorBlock: OFF"; }

    private void showVotes(Ryd.V v) {
        voteView.setText(Ryd.line(v));
        voteView.setVisibility(View.VISIBLE);
    }

    @Override protected void onNewIntent(Intent in) {
        super.onNewIntent(in);
        setIntent(in);
        handleIntent(in);
    }

    private void handleIntent(Intent in) {
        if (in == null) return;
        String id = in.getStringExtra(EXTRA_ID);
        if (id == null || id.isEmpty()) { finish(); return; }
        load(id, in.getStringExtra(EXTRA_TITLE), in.getLongExtra(EXTRA_POS, 0));
    }

    // ── loading a video ─────────────────────────────────────────────────────

    private void load(final String id, String title, final long pos) {
        curId = id;
        curTitle = title == null ? "" : title;
        endedHandled = false;
        titleView.setText(curTitle);
        metaView.setText("");
        descView.setText("");
        descOpen = false;
        descView.setMaxLines(3);
        related.clear();
        relatedBox.removeAllViews();
        saveBtn.setText("⬇  Save");
        voteView.setVisibility(View.GONE);
        voteView.setText("");
        chanId = ""; subId = ""; myRating = "none";
        paintSocial();
        Ryd.fetch(id, v -> { if (id.equals(curId) && !isFinishing()) showVotes(v); });
        SponsorBlock.get(id);                                    // segments are ready by the time the video plays
        if (NativePlayer.active() && id.equals(NativePlayer.id()) && NativePlayer.player() != null) {
            starting = false;
            poster.setVisibility(NativePlayer.audioOnly || audioFile ? View.VISIBLE : View.GONE);
            if (NativePlayer.audioOnly || audioFile) loadThumb(poster, "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg");
            attach();
            if (pos > 3000 && Math.abs(NativePlayer.posMs() - pos) > 4000) NativePlayer.player().seekTo(pos);
        } else {
            starting = true;
            ExoPlayer old = NativePlayer.player();
            if (old != null) old.setPlayWhenReady(false);          // the previous video stops the moment you tap the next one
            poster.setImageBitmap(null);
            poster.setVisibility(View.VISIBLE);
            loadThumb(poster, "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg");
            errBox.setVisibility(View.GONE);
            final long startPos = pos > 0 ? pos : History.resume(this, id);     // continue where you stopped
            final File saved = YtSaver.findPlayable(this, id);
            audioFile = saved != null && saved.getName().endsWith(".m4a");      // a saved song: keep the thumbnail, there is no picture
            if (saved != null) {                                                  // downloaded: plays offline, instantly
                NativePlayer.playFile(getApplicationContext(), id, curTitle, saved, startPos);
                attach();
            } else {
                NativePlayer.start(getApplicationContext(), id, curTitle, () -> startPos, (ok, err) -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!ok && err != null && err.toLowerCase(java.util.Locale.US).contains("unplayable")) {   // "This video is not available": the native client is refused, the web player usually plays it
                        if (!id.equals(unplayId)) { unplayId = id; unplayTry = 0; }
                        if (unplayTry++ < 1) {
                            ui.postDelayed(() -> { if (!isFinishing() && id.equals(curId)) { NativePlayer.stop(); load(id, curTitle, startPos); } }, 700);
                            return;
                        }
                        starting = false;
                        showError("এই ভিডিও native-এ চলছে না।\nWeb player-এ খোলা হচ্ছে…");
                        ui.postDelayed(() -> { if (!isFinishing() && id.equals(curId)) openInWeb(); }, 900);
                        return;
                    }
                    if (!ok && needsSignIn(err)) {                       // YouTube's sign-in / bot check is often only for one request: try again quietly, stay native
                        if (!id.equals(signId)) { signId = id; signTry = 0; }
                        if (signTry++ < 2) {
                            ui.postDelayed(() -> { if (!isFinishing() && id.equals(curId)) { NativePlayer.stop(); load(id, curTitle, startPos); } }, 900);
                            return;
                        }
                    }
                    if (!ok) {
                        starting = false;
                        showError(!online() ? "No internet connection." : needsSignIn(err)
                            ? "YouTube is asking for a sign-in on this video (bot check). Tap Retry, or Open in web."
                            : "Can't play this video right now.\n" + err);
                    } else attach();
                });
            }
        }
        new Thread(() -> {
            try {
                final StreamInfo si = YtResolver.streamInfo(id);
                runOnUiThread(() -> { if (id.equals(curId) && !isFinishing()) showInfo(si); });
            } catch (Exception ignored) { }
        }).start();
    }

    private void attach() {
        ExoPlayer p = NativePlayer.player();
        if (p == null) return;
        p.setVideoTextureView(tv);
        p.removeListener(frameL);
        p.addListener(frameL);
        p.removeListener(capL);
        p.addListener(capL);
        p.setPlaybackSpeed(SPEEDS[speedIdx]);
    }

    private void showInfo(StreamInfo si) {
        String name = si.getName();
        if (name != null && !name.isEmpty()) {
            curTitle = name;
            titleView.setText(name);
            NativePlayer.setTitle(name);
        }
        String up = si.getUploaderName() == null ? "" : si.getUploaderName();
        long views = si.getViewCount();
        metaView.setText(up + (up.isEmpty() ? "" : " ›") + (views > 0 ? "   •   " + fmtViews(views) : ""));
        upUrl = si.getUploaderUrl() == null ? "" : si.getUploaderUrl();
        metaView.setOnClickListener(v -> openChannel());          // tap the channel name = open the channel
        if (voteView.getVisibility() != View.VISIBLE && si.getLikeCount() >= 0) {      // no dislike data: at least the likes
            voteView.setText("👍 " + Ryd.fmt(si.getLikeCount()));
            voteView.setVisibility(View.VISIBLE);
        }
        Description d = si.getDescription();
        if (d != null && !d.content().isEmpty()) {
            String c = d.content();
            if (d.type() == Description.Type.HTML) c = HtmlCompat.fromHtml(c, HtmlCompat.FROM_HTML_MODE_LEGACY).toString();
            descView.setText(c.trim());
            descView.setVisibility(View.VISIBLE);
        } else descView.setVisibility(View.GONE);

        try {
            Matcher cm = Pattern.compile("/channel/(UC[\\w-]{20,})").matcher(String.valueOf(si.getUploaderUrl()));
            chanId = cm.find() ? cm.group(1) : "";
        } catch (Exception e) { chanId = ""; }
        final String idNow = curId;
        ui.postDelayed(() -> { if (idNow.equals(curId) && !isFinishing()) refreshSocial(); }, 3500);   // after the video has started: no extra work while it opens
        relatedBox.removeAllViews();
        related.clear();
        if (Kids.on(this)) { showEducational(curTitle.isEmpty() ? String.valueOf(si.getName()) : curTitle); return; }
        List<InfoItem> items = si.getRelatedItems();
        int n = 0;
        final boolean hideShortsNow = getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("blockShorts", false);
        final boolean cleanNow = getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("cleanFeed", false) || AdultGuard.masterOn(this);
        NativeFeed.gray(relatedBox, getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("grayFeed", false));
        if (items != null) for (InfoItem it : items) {
            if (!(it instanceof StreamInfoItem) || n >= 25) continue;
            StreamInfoItem s = (StreamInfoItem) it;
            final String vid = idOf(s.getUrl());
            if (vid == null) continue;
            if (hideShortsNow && NativeFeed.isShort(s)) continue;
            if (cleanNow && NativeFeed.isBlocked(this, s.getName(), s.getUploaderName())) continue;
            n++;
            related.add(new String[]{vid, s.getName()});
            relatedBox.addView(row(vid, s));
            if (n <= 3) { YtResolver.prefetchInfo(vid); NativePlayer.prefetch(vid); }   // tap on one of the first "Up next" = instant start
        }
    }

    // ── Kids mode: "Up next" (and auto-next) are educational videos for a child, not YouTube's normal suggestions ──
    private void showEducational(final String title) {
        final String vid0 = curId;
        new Thread(() -> {
            try {
                final List<StreamInfoItem> list = Kids.educational(title);
                runOnUiThread(() -> {
                    if (!vid0.equals(curId) || isFinishing()) return;
                    relatedBox.removeAllViews();
                    related.clear();
                    int n = 0;
                    for (StreamInfoItem s : list) {
                        final String vid = idOf(s.getUrl());
                        if (vid == null || vid.equals(vid0) || n >= 25) continue;
                        n++;
                        related.add(new String[]{vid, s.getName()});
                        relatedBox.addView(row(vid, s));
                        if (n <= 3) { YtResolver.prefetchInfo(vid); NativePlayer.prefetch(vid); }
                    }
                });
            } catch (Exception ignored) { }
        }).start();
    }

    private String signId = "", unplayId = ""; private int signTry = 0, unplayTry = 0;

    private static boolean needsSignIn(String err) {
        if (err == null) return false;
        String e = err.toLowerCase(java.util.Locale.US);
        return e.contains("sign in") || e.contains("sign-in") || e.contains("log in") || e.contains("login")
            || e.contains("confirm your age") || e.contains("age-restrict") || e.contains("not a bot") || e.contains("signin");
    }

    // ── Subscribe / Like / Dislike through the YouTube Data API (the native Google sign-in gives the token) ──
    private String chanId = "", subId = "", myRating = "none", upUrl = "";

    /** the channel page opens in the app's main screen; its videos open natively again */
    private void openChannel() {
        String u = upUrl;
        if (u == null || !u.startsWith("http")) u = chanId.isEmpty() ? "" : "https://www.youtube.com/channel/" + chanId;
        if (u.isEmpty()) { Toast.makeText(this, "Channel not found", Toast.LENGTH_SHORT).show(); return; }
        try {
            startActivity(new Intent(this, MainActivity.class).setAction(Intent.ACTION_VIEW).setData(Uri.parse(u))
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            finish();
        } catch (Exception e) { Toast.makeText(this, "Cannot open the channel", Toast.LENGTH_SHORT).show(); }
    }
    private TextView subBtn, likeBtn, dislikeBtn;
    private YtAuth.Cb<String> pendingTok;
    private static String tokCache = ""; private static long tokAt = 0;

    private void paintSocial() {
        if (subBtn == null) return;
        boolean sub = !subId.isEmpty();
        subBtn.setText(sub ? "✓  Subscribed" : "🔔  Subscribe");
        subBtn.setTextColor(sub ? 0xFF4CD964 : Color.WHITE);
        likeBtn.setText("like".equals(myRating) ? "👍  Liked" : "👍  Like");
        likeBtn.setTextColor("like".equals(myRating) ? 0xFF4CD964 : Color.WHITE);
        dislikeBtn.setText("dislike".equals(myRating) ? "👎  Disliked" : "👎  Dislike");
        dislikeBtn.setTextColor("dislike".equals(myRating) ? 0xFFFF6B6B : Color.WHITE);
    }

    /** token for the API; opens Google's consent only when the user tapped a button (interactive) */
    private void withToken(final boolean interactive, final YtAuth.Cb<String> cb) {
        if (!YtAuth.signedIn(this)) {
            if (interactive) {
                Toast.makeText(this, "আগে Google দিয়ে Sign in করুন (Account)", Toast.LENGTH_LONG).show();
                startActivity(new Intent(this, AccountActivity.class));
            }
            cb.fail("not signed in");
            return;
        }
        if (!tokCache.isEmpty() && System.currentTimeMillis() - tokAt < 45 * 60 * 1000L) { cb.ok(tokCache); return; }
        pendingTok = cb;
        YtAuth.accessToken(this, new YtAuth.Cb<String>() {
            @Override public void ok(String t) { tokCache = t; tokAt = System.currentTimeMillis(); pendingTok = null; cb.ok(t); }
            @Override public void fail(String m) { pendingTok = null; cb.fail(m); }
        }, interactive);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == YtAuth.REQ_AUTH) {
            YtAuth.Cb<String> cb = pendingTok;
            pendingTok = null;
            if (cb == null) return;
            try {
                String t = YtAuth.tokenFromResult(this, data);
                tokCache = t; tokAt = System.currentTimeMillis();
                cb.ok(t);
            } catch (Exception e) { cb.fail(String.valueOf(e.getMessage())); }
        }
    }

    private void apiFail(Exception e) {
        tokCache = "";
        String m = e instanceof YtApi.Err && (((YtApi.Err) e).code == 401 || ((YtApi.Err) e).code == 403)
            ? "Permission নেই — Account থেকে Sign out করে আবার Sign in করুন (Google কিছু জিজ্ঞেস করলে Allow দিন)"
            : "হয়নি: " + e.getMessage();
        runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
    }

    /** quietly shows whether you already subscribed / liked (no consent screen) */
    private void refreshSocial() {
        final String vid = curId, ch = chanId;
        // no Play-services call while a video opens: the state is only read when a token is already in hand (after the first tap on Subscribe / Like)
        if (!YtAuth.signedIn(this) || tokCache.isEmpty() || System.currentTimeMillis() - tokAt > 45 * 60 * 1000L) return;
        withToken(false, new YtAuth.Cb<String>() {
            @Override public void ok(final String t) {
                new Thread(() -> {
                    try {
                        String r = "none", sid = "";
                        try {
                            org.json.JSONArray a = new org.json.JSONObject(YtApi.call("GET", "videos/getRating?id=" + vid, t, null)).optJSONArray("items");
                            if (a != null && a.length() > 0) r = a.getJSONObject(0).optString("rating", "none");
                        } catch (Exception ignored) { }
                        if (!ch.isEmpty()) {
                            try {
                                org.json.JSONArray a = new org.json.JSONObject(YtApi.call("GET", "subscriptions?part=id&mine=true&forChannelId=" + ch, t, null)).optJSONArray("items");
                                if (a != null && a.length() > 0) sid = a.getJSONObject(0).optString("id", "");
                            } catch (Exception ignored) { }
                        }
                        final String fr = r, fs = sid;
                        runOnUiThread(() -> { if (vid.equals(curId)) { myRating = fr; subId = fs; paintSocial(); } });
                    } catch (Exception ignored) { }
                }).start();
            }
            @Override public void fail(String m) { }
        });
    }

    private void toggleSub() {
        final String ch = chanId, old = subId;
        if (ch.isEmpty()) { Toast.makeText(this, "Channel পাওয়া যায়নি, একটু পরে চেষ্টা করুন", Toast.LENGTH_SHORT).show(); return; }
        withToken(true, new YtAuth.Cb<String>() {
            @Override public void ok(final String t) {
                new Thread(() -> {
                    try {
                        String nid = "";
                        if (!old.isEmpty()) YtApi.call("DELETE", "subscriptions?id=" + old, t, null);
                        else nid = new org.json.JSONObject(YtApi.call("POST", "subscriptions?part=snippet", t,
                            "{\"snippet\":{\"resourceId\":{\"kind\":\"youtube#channel\",\"channelId\":\"" + ch + "\"}}}")).optString("id", "");
                        final String fn = nid;
                        runOnUiThread(() -> { if (ch.equals(chanId)) { subId = fn; paintSocial(); } Toast.makeText(NativeWatchActivity.this, fn.isEmpty() ? "Unsubscribed" : "Subscribed ✓", Toast.LENGTH_SHORT).show(); });
                    } catch (Exception e) { apiFail(e); }
                }).start();
            }
            @Override public void fail(String m) { if (!"not signed in".equals(m)) runOnUiThread(() -> Toast.makeText(NativeWatchActivity.this, "Sign-in হয়নি: " + m, Toast.LENGTH_LONG).show()); }
        });
    }

    private void rate(final String what) {
        final String vid = curId, want = what.equals(myRating) ? "none" : what;
        withToken(true, new YtAuth.Cb<String>() {
            @Override public void ok(final String t) {
                new Thread(() -> {
                    try {
                        YtApi.call("POST", "videos/rate?id=" + vid + "&rating=" + want, t, null);
                        runOnUiThread(() -> { if (vid.equals(curId)) { myRating = want; paintSocial(); } });
                    } catch (Exception e) { apiFail(e); }
                }).start();
            }
            @Override public void fail(String m) { if (!"not signed in".equals(m)) runOnUiThread(() -> Toast.makeText(NativeWatchActivity.this, "Sign-in হয়নি: " + m, Toast.LENGTH_LONG).show()); }
        });
    }

    private View row(final String vid, StreamInfoItem s) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, dp(7), 0, dp(7));
        Ui.press(r);
        FrameLayout th = new FrameLayout(this);
        th.setBackground(round(0xFF222222, 12));      // rounded thumbnail
        th.setClipToOutline(true);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        th.addView(img, new FrameLayout.LayoutParams(-1, -1));
        long dur = s.getDuration();
        if (dur > 0) {
            TextView t = new TextView(this);
            t.setText(fmtTime(dur * 1000));
            t.setTextColor(Color.WHITE);
            t.setTextSize(11);
            t.setBackground(round(0xCC000000, 6));
            t.setPadding(dp(4), dp(1), dp(4), dp(1));
            FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
            tp.setMargins(0, 0, dp(4), dp(4));
            th.addView(t, tp);
        }
        r.addView(th, new LinearLayout.LayoutParams(dp(160), dp(90)));
        loadThumb(img, "https://i.ytimg.com/vi/" + vid + "/mqdefault.jpg");

        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(10), 0, 0, 0);
        TextView t1 = new TextView(this);
        t1.setText(s.getName());
        t1.setTextColor(Color.WHITE);
        t1.setTextSize(14);
        t1.setMaxLines(3);
        t1.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(t1, new LinearLayout.LayoutParams(-1, -2));
        TextView t2 = new TextView(this);
        String sub = s.getUploaderName() == null ? "" : s.getUploaderName();
        if (s.getViewCount() > 0) sub += (sub.isEmpty() ? "" : " • ") + fmtViews(s.getViewCount());
        t2.setText(sub);
        t2.setTextColor(0xFFAAAAAA);
        t2.setTextSize(12);
        t2.setPadding(0, dp(3), 0, 0);
        tx.addView(t2, new LinearLayout.LayoutParams(-1, -2));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
        final String ttl = s.getName();
        r.setOnClickListener(v -> { scroll.scrollTo(0, 0); load(vid, ttl, 0); });
        return r;
    }

    private void loadThumb(final ImageView img, final String url) {
        img.setTag(url);
        Bitmap c = BMP.get(url);
        if (c != null) { img.setImageBitmap(c); return; }
        IMG.execute(() -> {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(8000);
                h.setReadTimeout(8000);
                try (InputStream in = h.getInputStream()) {
                    final Bitmap bm = BitmapFactory.decodeStream(in);
                    if (bm == null) return;
                    BMP.put(url, bm);
                    ui.post(() -> { if (url.equals(img.getTag())) img.setImageBitmap(bm); });
                } finally { h.disconnect(); }
            } catch (Exception ignored) { }
        });
    }

    // ── controls ────────────────────────────────────────────────────────────

    private void buildControls() {
        controls = new FrameLayout(this);
        controls.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xB3000000, 0x26000000, 0x26000000, 0xB3000000}));   // soft top/bottom scrim

        TextView down = ctl("⌄", 24);
        down.setOnClickListener(v -> onBackPressed());
        controls.addView(down, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.START));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        qualBtn = ctl("HD", 14);
        qualBtn.setOnClickListener(v -> pickQuality());
        speedBtn = ctl("1x", 14);
        speedBtn.setOnClickListener(v -> pickSpeed());
        top.addView(speedBtn, new LinearLayout.LayoutParams(dp(52), dp(48)));
        top.addView(qualBtn, new LinearLayout.LayoutParams(dp(52), dp(48)));
        controls.addView(top, new FrameLayout.LayoutParams(-2, dp(48), Gravity.TOP | Gravity.END));


        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        timeView = new TextView(this);
        timeView.setTextColor(Color.WHITE);
        timeView.setTextSize(12);
        timeView.setText("0:00");
        timeView.setPadding(dp(10), 0, dp(4), 0);
        bottom.addView(timeView, new LinearLayout.LayoutParams(-2, -2));
        seek = new SeekBar(this);
        seek.setMax(1000);
        seek.setProgressTintList(ColorStateList.valueOf(0xFFFF0000));
        seek.setThumbTintList(ColorStateList.valueOf(0xFFFF0000));
        seek.setSecondaryProgressTintList(ColorStateList.valueOf(0x99FFFFFF));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(0x44FFFFFF));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                ExoPlayer pl = NativePlayer.player();
                if (user && pl != null && pl.getDuration() > 0) timeView.setText(fmtTime(pl.getDuration() * p / 1000));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { seeking = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                seeking = false;
                ExoPlayer pl = NativePlayer.player();
                if (pl != null && pl.getDuration() > 0) pl.seekTo(pl.getDuration() * s.getProgress() / 1000);
                poke();
            }
        });
        bottom.addView(seek, new LinearLayout.LayoutParams(0, dp(36), 1f));
        durView = new TextView(this);
        durView.setTextColor(Color.WHITE);
        durView.setTextSize(12);
        durView.setText("0:00");
        durView.setPadding(dp(4), 0, dp(2), 0);
        bottom.addView(durView, new LinearLayout.LayoutParams(-2, -2));
        TextView fs = ctl("⛶", 20);
        fs.setOnClickListener(v -> toggleFull());
        bottom.addView(fs, new LinearLayout.LayoutParams(dp(44), dp(44)));
        controls.addView(bottom, new FrameLayout.LayoutParams(-1, dp(44), Gravity.BOTTOM));

        videoBox.addView(controls, new FrameLayout.LayoutParams(-1, -1));

        // centre: previous / play-pause-replay (turns into the loading ring) / next — drawn like the YouTube app's
        centerRow = new LinearLayout(this);
        centerRow.setOrientation(LinearLayout.HORIZONTAL);
        centerRow.setGravity(Gravity.CENTER);
        icoPrev = new Ico(this, Ico.PREV, false);
        icoPlay = new Ico(this, Ico.PLAY, true);
        icoNext = new Ico(this, Ico.NEXT, false);
        icoPrev.setOnClickListener(v -> { ExoPlayer pl = NativePlayer.player(); if (pl != null) pl.seekTo(0); poke(); });
        icoPlay.setOnClickListener(v -> {
            ExoPlayer pl = NativePlayer.player();
            if (starting) return;
            if (pl == null || !NativePlayer.active() || !curId.equals(NativePlayer.id())) { load(curId, curTitle, 0); return; }
            NativePlayer.toggle();
            poke();
        });
        icoNext.setOnClickListener(v -> playNext());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(48), dp(48));
        sp.setMargins(dp(22), 0, dp(22), 0);
        centerRow.addView(icoPrev, sp);
        centerRow.addView(icoPlay, new LinearLayout.LayoutParams(dp(64), dp(64)));
        LinearLayout.LayoutParams sn = new LinearLayout.LayoutParams(dp(48), dp(48));
        sn.setMargins(dp(22), 0, dp(22), 0);
        centerRow.addView(icoNext, sn);
        videoBox.addView(centerRow, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        poke();
    }

    private void playNext() {
        if (starting) return;
        if (related.isEmpty()) { Toast.makeText(this, "No next video yet", Toast.LENGTH_SHORT).show(); return; }
        String[] n = related.get(0);
        load(n[0], n[1], 0);
    }

    /** The round play / pause / replay button, previous / next arrows and the loading ring, drawn the way the YouTube app draws them. */
    private final class Ico extends View {
        static final int PLAY = 0, PAUSE = 1, REPLAY = 2, NEXT = 3, PREV = 4, LOAD = 5;
        private int kind;
        private final boolean disc;
        private float spin;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Ico(Context c, int kind, boolean disc) {
            super(c);
            this.kind = kind;
            this.disc = disc;
            fill.setStyle(Paint.Style.FILL);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
        }

        void set(int k) { if (k != kind) { kind = k; invalidate(); } }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, r = Math.min(w, h) / 2f, s = r * 0.46f;
            if (kind == LOAD) {
                line.setColor(Color.WHITE);
                line.setStrokeWidth(r * 0.12f);
                spin = (spin + 9f) % 360f;
                c.drawArc(new RectF(cx - r * 0.62f, cy - r * 0.62f, cx + r * 0.62f, cy + r * 0.62f), spin, 270f, false, line);
                postInvalidateOnAnimation();
                return;
            }
            if (disc) { fill.setColor(0x99000000); c.drawCircle(cx, cy, r, fill); }
            fill.setColor(Color.WHITE);
            path.reset();
            switch (kind) {
                case PLAY:
                    path.moveTo(cx - s * 0.6f, cy - s); path.lineTo(cx - s * 0.6f, cy + s); path.lineTo(cx + s * 0.95f, cy); path.close();
                    c.drawPath(path, fill);
                    break;
                case PAUSE:
                    c.drawRect(cx - s * 0.8f, cy - s, cx - s * 0.2f, cy + s, fill);
                    c.drawRect(cx + s * 0.2f, cy - s, cx + s * 0.8f, cy + s, fill);
                    break;
                case REPLAY: {
                    line.setColor(Color.WHITE);
                    line.setStrokeWidth(r * 0.11f);
                    RectF o = new RectF(cx - s, cy - s, cx + s, cy + s);
                    c.drawArc(o, -50f, 280f, false, line);
                    double a = Math.toRadians(230);
                    float px = cx + s * (float) Math.cos(a), py = cy + s * (float) Math.sin(a);
                    float tx = -(float) Math.sin(a), ty = (float) Math.cos(a), nx = (float) Math.cos(a), ny = (float) Math.sin(a), k = r * 0.2f;
                    path.moveTo(px + tx * k * 1.4f, py + ty * k * 1.4f);
                    path.lineTo(px + nx * k, py + ny * k);
                    path.lineTo(px - nx * k, py - ny * k);
                    path.close();
                    c.drawPath(path, fill);
                    break;
                }
                case NEXT:
                    path.moveTo(cx - s * 0.9f, cy - s * 0.8f); path.lineTo(cx - s * 0.9f, cy + s * 0.8f); path.lineTo(cx + s * 0.35f, cy); path.close();
                    c.drawPath(path, fill);
                    c.drawRect(cx + s * 0.5f, cy - s * 0.8f, cx + s * 0.85f, cy + s * 0.8f, fill);
                    break;
                case PREV:
                    path.moveTo(cx + s * 0.9f, cy - s * 0.8f); path.lineTo(cx + s * 0.9f, cy + s * 0.8f); path.lineTo(cx - s * 0.35f, cy); path.close();
                    c.drawPath(path, fill);
                    c.drawRect(cx - s * 0.85f, cy - s * 0.8f, cx - s * 0.5f, cy + s * 0.8f, fill);
                    break;
                default: break;
            }
        }
    }

    private TextView ctl(String t, int sp) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(Color.WHITE);
        v.setTextSize(sp);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private TextView pill(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(Color.WHITE);
        v.setTextSize(13);
        v.setGravity(Gravity.CENTER);
        v.setBackground(round(0xFF272727, 19));
        v.setPadding(dp(16), 0, dp(16), 0);
        Ui.press(v);
        return v;
    }

    private GradientDrawable round(int color, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }

    private void toggleControls() {
        if (controlsOn) showControls(false); else poke();
    }

    /** show the controls and hide them again after a few seconds of no touching */
    private void poke() {
        showControls(!pip);
        lastTouch = System.currentTimeMillis();
    }

    private void showControls(boolean on) {
        controlsOn = on;
        controls.animate().cancel();
        if (on) {
            controls.setVisibility(View.VISIBLE);
            controls.animate().alpha(1f).setDuration(150).start();
        } else {
            controls.animate().alpha(0f).setDuration(150).withEndAction(() -> { if (!controlsOn) controls.setVisibility(View.GONE); }).start();
        }
        refreshCenter(false);
    }

    /** the centre buttons follow the controls; while loading only the ring shows */
    private void refreshCenter(boolean loading) {
        centerRow.setVisibility(loading || (controlsOn && !pip) ? View.VISIBLE : View.GONE);
        int side = loading ? View.GONE : View.VISIBLE;
        icoPrev.setVisibility(side);
        icoNext.setVisibility(side);
    }

    private void skip(long ms) {
        ExoPlayer p = NativePlayer.player();
        if (p == null) return;
        long d = p.getDuration();
        long t = Math.max(0, p.getCurrentPosition() + ms);
        if (d > 0 && d != C.TIME_UNSET) t = Math.min(t, d - 500);
        p.seekTo(t);
        seekHint.setText(ms < 0 ? "⏪ 10 s" : "10 s ⏩");
        seekHint.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideHint);
        ui.postDelayed(hideHint, 600);
    }

    private final Runnable hideHint = () -> seekHint.setVisibility(View.GONE);

    private void pickSpeed() {
        String[] items = new String[SPEEDS.length];
        for (int i = 0; i < items.length; i++) items[i] = (SPEEDS[i] == 1f ? "Normal" : SPEEDS[i] + "x");
        new AlertDialog.Builder(this).setTitle("Playback speed")
            .setSingleChoiceItems(items, speedIdx, (d, w) -> {
                speedIdx = w;
                ExoPlayer p = NativePlayer.player();
                if (p != null) p.setPlaybackSpeed(SPEEDS[w]);
                speedBtn.setText(SPEEDS[w] == 1f ? "1x" : SPEEDS[w] + "x");
                d.dismiss();
            }).show();
    }

    private void pickQuality() {
        if (qualityBusy || curId.isEmpty()) return;
        qualityBusy = true;
        final String id = curId;
        Toast.makeText(this, "Getting qualities…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                final List<YtResolver.Opt> opts = YtResolver.options("https://www.youtube.com/watch?v=" + id);
                runOnUiThread(() -> {
                    qualityBusy = false;
                    if (isFinishing() || !id.equals(curId)) return;
                    String[] items = new String[opts.size() + 1];
                    items[0] = "Auto  (best up to " + YtResolver.maxH + "p)";
                    for (int i = 1; i < items.length; i++) items[i] = opts.get(i - 1).label;
                    new AlertDialog.Builder(this).setTitle("Quality").setItems(items, (d, w) -> {
                        long pos = NativePlayer.posMs();
                        if (w == 0) { setAuto(id, pos); return; }
                        YtResolver.Opt o = opts.get(w - 1);
                        NativePlayer.play(getApplicationContext(), id, curTitle, o.res, pos);
                        attach();
                        qualBtn.setText(o.label);
                        starting = true;
                    }).show();
                });
            } catch (final Exception e) {
                runOnUiThread(() -> {
                    qualityBusy = false;
                    Toast.makeText(this, "Could not get qualities: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void save() {
        SaveFlow.show(this, curId, curTitle);
    }

    /** the same video, in the WebView player (the main screen skips the native player once) */
    private void openInWeb() {
        if (curId.isEmpty()) return;
        long pos = NativePlayer.posMs();
        NativePlayer.stop();
        MainActivity.bypassNativeUntil = System.currentTimeMillis() + 6000;
        long sec = pos / 1000;
        Intent i = new Intent(this, MainActivity.class)
            .setData(Uri.parse("https://m.youtube.com/watch?v=" + curId + (sec > 2 ? "&t=" + sec + "s" : "")))
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        startActivity(i);
        finish();
    }

    // ── live update (seek bar, play button, buffering, fit, auto-hide, auto-next) ──

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            try { update(); } catch (Exception ignored) { }
            ui.postDelayed(this, 400);
        }
    };

    private void update() {
        ExoPlayer p = NativePlayer.player();
        boolean same = p != null && NativePlayer.active() && curId.equals(NativePlayer.id());
        String er = same ? NativePlayer.error() : null;
        if (er != null) {
            starting = false;
            if (errBox.getVisibility() != View.VISIBLE) showError(online() ? "Can't play this video.\n" + er : "No internet connection.");
        }
        int st = same ? p.getPlaybackState() : Player.STATE_IDLE;
        if (starting && same && st == Player.STATE_READY) starting = false;
        boolean loading = starting || (same && st == Player.STATE_BUFFERING);
        boolean playing = same && p.getPlayWhenReady() && st != Player.STATE_ENDED;
        boolean ended = same && st == Player.STATE_ENDED;

        long dur = 0, pos = 0;
        if (same && !starting) {
            dur = p.getDuration();
            if (dur == C.TIME_UNSET || dur < 0) dur = 0;
            pos = Math.max(0, p.getCurrentPosition());
        }
        if (!seeking) {
            seek.setProgress(dur > 0 ? (int) Math.min(1000, pos * 1000 / dur) : 0);
            timeView.setText(fmtTime(pos));
        }
        seek.setSecondaryProgress(same && !starting && dur > 0 ? (int) Math.min(1000, p.getBufferedPosition() * 1000 / dur) : 0);
        durView.setText(fmtTime(dur));
        icoPlay.set(loading ? Ico.LOAD : ended ? Ico.REPLAY : playing ? Ico.PAUSE : Ico.PLAY);
        refreshCenter(loading);
        String dl = YtSaver.label(curId);
        saveBtn.setText(dl != null ? dl : YtSaver.find(this, curId) != null ? "✓  Saved" : YtSaver.findAudio(this, curId) != null ? "🎵  Audio saved" : "⬇  Save");
        if (controlsOn && playing && !loading && !seeking && System.currentTimeMillis() - lastTouch > 3500) showControls(false);
        if (!same) return;
        if (!starting && st == Player.STATE_READY && playing && pos > 250 && !NativePlayer.audioOnly && !audioFile && poster.getVisibility() == View.VISIBLE) poster.setVisibility(View.GONE);
        fit(p);
        if (ended && !endedHandled) {
            endedHandled = true;
            if (!related.isEmpty() && NativePlayer.autoNext(this)) { String[] n = related.get(0); load(n[0], n[1], 0); }   // autoplay next
            else poke();
        }
    }

    /** letterbox the video inside the 16:9 box (or the full screen) */
    private void fit(ExoPlayer p) {
        VideoSize v = p.getVideoSize();
        int w = videoBox.getWidth(), h = videoBox.getHeight();
        if (v.width <= 0 || v.height <= 0 || w <= 0 || h <= 0) return;
        if (v.width == vw && v.height == vh && w == bw && h == bh) return;
        vw = v.width; vh = v.height; bw = w; bh = h;
        float ar = v.width * v.pixelWidthHeightRatio / v.height;
        int tw = w, th = (int) (w / ar);
        if (fill) { if (th < h) { th = h; tw = (int) (h * ar); } }          // pinch: cover the whole box (edges cropped)
        else if (th > h) { th = h; tw = (int) (h * ar); }
        tv.setLayoutParams(new FrameLayout.LayoutParams(tw, th, Gravity.CENTER));
    }

    // ── gestures, audio-only, captions, audio tracks, errors ────────────────

    /** Subscribe / Like / Dislike share the row width, one line each (no clipped text on narrow phones) */
    private void socialPill(LinearLayout row, TextView t, float weight, int leftDp) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(8), 0, dp(8), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), weight);
        lp.leftMargin = dp(leftDp);
        row.addView(t, lp);
    }

    private void addAction(LinearLayout row, TextView t) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(38));
        lp.leftMargin = dp(8);
        row.addView(t, lp);
    }

    private void hint(String t) {
        seekHint.setText(t);
        seekHint.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideHint);
        ui.postDelayed(hideHint, 700);
    }

    private void endGesture() {
        ExoPlayer p = NativePlayer.player();
        if (gType == 3 && p != null && seekAcc != 0) {
            long d = p.getDuration();
            long t = Math.max(0, p.getCurrentPosition() + (long) seekAcc);
            if (d > 0 && d != C.TIME_UNSET) t = Math.min(t, d - 500);
            p.seekTo(t);
        }
        if (longSpeed) {
            longSpeed = false;
            if (p != null) p.setPlaybackSpeed(SPEEDS[speedIdx]);
            seekHint.setVisibility(View.GONE);
        }
        gType = 0;
        seekAcc = 0;
        volAcc = 0;
    }

    private boolean online() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Exception e) {
            return true;
        }
    }

    private void buildErrorBox() {
        errBox = new LinearLayout(this);
        errBox.setOrientation(LinearLayout.VERTICAL);
        errBox.setGravity(Gravity.CENTER);
        errBox.setBackgroundColor(0xE6000000);
        errBox.setPadding(dp(20), dp(10), dp(20), dp(10));
        errBox.setVisibility(View.GONE);
        errBox.setClickable(true);
        errView = new TextView(this);
        errView.setTextColor(Color.WHITE);
        errView.setTextSize(14);
        errView.setGravity(Gravity.CENTER);
        errView.setMaxLines(4);
        errView.setEllipsize(TextUtils.TruncateAt.END);
        errBox.addView(errView, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout eb = new LinearLayout(this);
        eb.setOrientation(LinearLayout.HORIZONTAL);
        eb.setGravity(Gravity.CENTER);
        eb.setPadding(0, dp(12), 0, 0);
        TextView retry = pill("↻  Retry");
        retry.setOnClickListener(v -> retryPlayback());
        eb.addView(retry, new LinearLayout.LayoutParams(-2, dp(38)));
        TextView web2 = pill("🌐  Open in web");
        web2.setOnClickListener(v -> openInWeb());
        addAction(eb, web2);
        errBox.addView(eb, new LinearLayout.LayoutParams(-2, -2));
        videoBox.addView(errBox, new FrameLayout.LayoutParams(-1, -1));
    }

    private void showError(String msg) {
        errView.setText(msg);
        errBox.setVisibility(View.VISIBLE);
    }

    private void retryPlayback() {
        long pos = NativePlayer.posMs();
        errBox.setVisibility(View.GONE);
        NativePlayer.stop();
        load(curId, curTitle, pos);
    }

    private void toggleAudioOnly() {
        boolean on = !NativePlayer.audioOnly;
        NativePlayer.setAudioOnly(on);
        audioBtn.setText(on ? "🎧  Audio only: ON" : "🎧  Audio only");
        if (on) {
            poster.setVisibility(View.VISIBLE);
            loadThumb(poster, "https://i.ytimg.com/vi/" + curId + "/mqdefault.jpg");
            Toast.makeText(this, "Audio only — uses less data, keeps playing with the screen off", Toast.LENGTH_SHORT).show();
        }
    }

    /** YouTube's caption link, forced to WebVTT */
    private static String vtt(String u) {
        String x = u.replaceAll("[&?]fmt=[^&]*", "");
        return x + (x.contains("?") ? "&" : "?") + "fmt=vtt";
    }

    private void pickCaptions() {
        final String id = curId;
        if (id.isEmpty()) return;
        Toast.makeText(this, "Getting captions…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                StreamInfo si = YtResolver.streamInfo(id);
                final List<SubtitlesStream> subs = new ArrayList<SubtitlesStream>();
                if (si.getSubtitles() != null) for (SubtitlesStream x : si.getSubtitles()) if (x.isUrl()) subs.add(x);
                runOnUiThread(() -> {
                    if (isFinishing() || !id.equals(curId)) return;
                    if (subs.isEmpty()) { Toast.makeText(this, "This video has no captions", Toast.LENGTH_SHORT).show(); return; }
                    String[] items = new String[subs.size() + 1];
                    items[0] = "Off";
                    for (int i = 0; i < subs.size(); i++) {
                        SubtitlesStream x = subs.get(i);
                        items[i + 1] = x.getDisplayLanguageName() + (x.isAutoGenerated() ? "  (auto-generated)" : "");
                    }
                    new AlertDialog.Builder(this).setTitle("Captions").setItems(items, (d, w) -> {
                        if (w == 0) {
                            NativePlayer.setSubtitle(null, null);
                            capView.setVisibility(View.GONE);
                            return;
                        }
                        SubtitlesStream x = subs.get(w - 1);
                        NativePlayer.setSubtitle(vtt(x.getContent()), x.getLanguageTag());
                        attach();
                        starting = true;
                    }).show();
                });
            } catch (final Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Could not get captions: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void pickAudioTrack() {
        final String id = curId;
        if (id.isEmpty()) return;
        YtResolver.Res cur = NativePlayer.res();
        if (cur == null || cur.audioUrl == null) {
            Toast.makeText(this, "Audio tracks are not available for this video / quality", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "Getting audio tracks…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                StreamInfo si = YtResolver.streamInfo(id);
                final Map<String, AudioStream> best = new LinkedHashMap<String, AudioStream>();
                if (si.getAudioStreams() != null) {
                    for (AudioStream a : si.getAudioStreams()) {
                        if (!a.isUrl() || a.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP || a.getFormat() != MediaFormat.M4A) continue;
                        String n = a.getAudioTrackName();
                        if (n == null || n.isEmpty()) n = "Original";
                        AudioStream o = best.get(n);
                        if (o == null || a.getAverageBitrate() > o.getAverageBitrate()) best.put(n, a);
                    }
                }
                final List<String> names = new ArrayList<String>(best.keySet());
                runOnUiThread(() -> {
                    if (isFinishing() || !id.equals(curId)) return;
                    if (names.size() < 2) { Toast.makeText(this, "This video has only one audio track", Toast.LENGTH_SHORT).show(); return; }
                    new AlertDialog.Builder(this).setTitle("Audio track").setItems(names.toArray(new String[0]), (d, w) -> {
                        AudioStream a = best.get(names.get(w));
                        YtResolver.Res r = NativePlayer.res();
                        if (a == null || r == null) return;
                        NativePlayer.play(getApplicationContext(), id, curTitle, new YtResolver.Res(r.url, a.getContent()), NativePlayer.posMs());
                        attach();
                        starting = true;
                    }).show();
                });
            } catch (final Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Could not get audio tracks: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    /** "Auto" quality: the best stream up to the Max quality of Settings */
    private void setAuto(final String id, final long pos) {
        starting = true;
        new Thread(() -> {
            try {
                final YtResolver.Res r = YtResolver.resolve("https://www.youtube.com/watch?v=" + id);
                runOnUiThread(() -> {
                    if (isFinishing() || !id.equals(curId)) return;
                    NativePlayer.play(getApplicationContext(), id, curTitle, r, pos);
                    attach();
                    qualBtn.setText("Auto");
                });
            } catch (final Exception e) {
                runOnUiThread(() -> {
                    starting = false;
                    Toast.makeText(this, "Could not switch quality: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    // ── fullscreen / PiP / lifecycle ────────────────────────────────────────

    private int portraitH() {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        return Math.min(m.widthPixels, m.heightPixels) * 9 / 16;
    }

    private void toggleFull() {
        if (!full) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            ui.postDelayed(() -> setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED), 1200);
        }
        applyLayout(!full);
    }

    @SuppressWarnings("deprecation")
    private void applyLayout(boolean wantFull) {
        full = wantFull;
        boolean big = full || pip;
        scroll.setVisibility(big ? View.GONE : View.VISIBLE);
        LinearLayout.LayoutParams lp = big ? new LinearLayout.LayoutParams(-1, -1) : new LinearLayout.LayoutParams(-1, portraitH());
        videoBox.setLayoutParams(lp);
        getWindow().getDecorView().setSystemUiVisibility(big ? (View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE) : View.SYSTEM_UI_FLAG_VISIBLE);
        vw = 0;   // re-fit the video
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        applyLayout(c.orientation == Configuration.ORIENTATION_LANDSCAPE);
    }

    private void enterPip() {
        if (Build.VERSION.SDK_INT < 26 || !NativePlayer.active()) return;
        try {
            enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(new android.util.Rational(16, 9)).build());
        } catch (Exception e) {
            Toast.makeText(this, "Picture-in-Picture not available", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean leftByHome;

    /** Home from the watch screen: no automatic Picture-in-Picture any more; the Floating window switch decides (the PiP button still works) */
    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        leftByHome = true;
    }

    @Override public void onPictureInPictureModeChanged(boolean in, Configuration c) {
        super.onPictureInPictureModeChanged(in, c);
        pip = in;
        if (in) showControls(false); else poke();
        applyLayout(full);
    }

    @Override protected void onResume() {
        super.onResume();
        leftByHome = false;
        NativePlayer.leftApp(this, false);
        KeepAliveService.start(this);
        FloatingWindow.hide();
        attach();
    }

    @Override public void onBackPressed() {
        if (full) { toggleFull(); return; }
        if (minimizing) return;
        if (canMinimize()) { showControls(false); animateMin(0f, true); return; }     // the video shrinks into the mini player
        finish();            // the video goes on in the mini player of the main screen
    }

    // ── video shrinks into the mini player (drag down, Back button, the ⌄ button) ──

    private boolean dragMin, minimizing;
    private float dsx, dsy, dragP;
    private VelocityTracker vt;
    private ValueAnimator minAnim;

    /** only when a video of this screen is really there to be shown in the mini player */
    private boolean canMinimize() {
        return !pip && !full && NativePlayer.active() && NativePlayer.player() != null && curId.equals(NativePlayer.id())
            && NativePlayer.error() == null && errBox.getVisibility() != View.VISIBLE && miniTarget() != null;
    }

    /** {scale, x, y} of the mini player's picture (the main screen: 8 dp from the left, above the 56 dp tab bar, 150 x 84 dp, square card) */
    private float[] miniTarget() {
        int w = videoBox.getWidth(), h = page.getHeight();
        if (w <= 0 || h <= 0 || videoBox.getHeight() <= 0) return null;
        float s = dp(148) / (float) w;
        float y = h - dp(56) - dp(153) + dp(6);
        return y > 0 ? new float[]{s, page.getWidth() - dp(8) - dp(160) + dp(6), y} : null;
    }

    /** p = 0 (normal) ... 1 (the mini player's place): picture shrinks and moves, the rest fades into the page behind */
    private void applyMin(float p) {
        float[] t = miniTarget();
        if (t == null) return;
        dragP = p;
        videoBox.setPivotX(0);
        videoBox.setPivotY(0);
        float s = 1f + (t[0] - 1f) * p;
        videoBox.setScaleX(s);
        videoBox.setScaleY(s);
        videoBox.setTranslationX(t[1] * p);
        videoBox.setTranslationY(t[2] * p);
        scroll.setAlpha(Math.max(0f, 1f - p * 2.4f));
        try { page.getBackground().mutate().setAlpha(Math.round(255 * Math.max(0f, 1f - p * 1.6f))); } catch (Exception ignored) { }
    }

    private void animateMin(float from, final boolean complete) {
        if (minAnim != null) minAnim.cancel();
        if (complete) minimizing = true;
        float to = complete ? 1f : 0f;
        minAnim = ValueAnimator.ofFloat(from, to);
        minAnim.setDuration(complete ? Math.max(120, Math.round(240 * (1f - from))) : 170);
        minAnim.setInterpolator(new DecelerateInterpolator(1.3f));
        minAnim.addUpdateListener(a -> applyMin((Float) a.getAnimatedValue()));
        minAnim.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(Animator a) {
                if (cancelled) return;
                if (complete) {
                    finish();                                   // the main screen's mini player is right under the picture
                    overridePendingTransition(0, 0);
                } else {
                    applyMin(0f);
                    poke();
                }
            }
        });
        minAnim.start();
    }

    @Override protected void onStop() {
        super.onStop();
        // Settings > Background play OFF: playback stops when the screen is left (Picture-in-Picture keeps it)
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        boolean bg = sp.getBoolean("bgPlay", true), fl = sp.getBoolean("floatOn", false);
        android.os.PowerManager pwr = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        boolean off = pwr != null && !pwr.isInteractive();
        if (!pip && !isChangingConfigurations() && !bg && !fl && (leftByHome || off)) { NativePlayer.pause(); return; }
        if (leftByHome && fl && !pip && !isFinishing() && NativePlayer.active() && FloatingWindow.can(this)) FloatingWindow.show(getApplicationContext());
        // Home / recents and no floating window: nobody sees the picture, so play the sound only (does not stop in the background)
        if (leftByHome && !pip && !isFinishing() && !isChangingConfigurations() && NativePlayer.active()) {
            if (!KeepAliveService.running) KeepAliveService.start(this);
            if (FloatingWindow.showing()) NativePlayer.markLeft(true); else NativePlayer.leftApp(this, true);
        }
    }

    @Override protected void onDestroy() {
        SponsorBlock.listener = null;
        NativePlayer.watchAlive = false;
        ui.removeCallbacksAndMessages(null);
        ExoPlayer p = NativePlayer.player();
        if (p != null) p.clearVideoTextureView(tv);
        super.onDestroy();
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    static String idOf(String url) {
        if (url == null) return null;
        Matcher m = Pattern.compile("(?:[?&]v=|youtu\\.be/|/shorts/)([A-Za-z0-9_-]{6,20})").matcher(url);
        return m.find() ? m.group(1) : null;
    }

    private static String fmtTime(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, ss = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, ss) : String.format(Locale.US, "%d:%02d", m, ss);
    }

    private static String fmtViews(long v) {
        if (v >= 1000000000L) return String.format(Locale.US, "%.1fB views", v / 1e9);
        if (v >= 1000000L) return String.format(Locale.US, "%.1fM views", v / 1e6);
        if (v >= 1000L) return String.format(Locale.US, "%.1fK views", v / 1e3);
        return v + " views";
    }
}
