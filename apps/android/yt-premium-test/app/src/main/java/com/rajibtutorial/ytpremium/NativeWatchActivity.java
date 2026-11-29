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
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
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
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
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
import androidx.media3.exoplayer.ExoPlayer;

import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.Description;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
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
    private TextView titleView, metaView, descView, timeView, durView, speedBtn, qualBtn, saveBtn, seekHint;
    private SeekBar seek;
    private LinearLayout relatedBox;

    private String curId = "", curTitle = "";
    private boolean full, pip, seeking, qualityBusy, endedHandled, descOpen;
    private int speedIdx = 2;
    private long lastTouch;
    private int vw, vh, bw, bh;
    private final List<String[]> related = new ArrayList<>();   // {id, title}
    private GestureDetector gd;

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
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
        buildControls();
        page.addView(videoBox, new LinearLayout.LayoutParams(-1, portraitH()));

        gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { toggleControls(); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                skip(e.getX() < videoBox.getWidth() / 2f ? -10000 : 10000);
                return true;
            }
            @Override public boolean onDown(MotionEvent e) { return true; }
        });
        videoBox.setOnTouchListener((v, e) -> gd.onTouchEvent(e));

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

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        saveBtn = pill("⬇  Save");
        saveBtn.setOnClickListener(v -> save());
        actions.addView(saveBtn, new LinearLayout.LayoutParams(-2, dp(38)));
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
        col.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        descView = new TextView(this);
        descView.setTextColor(0xFFDDDDDD);
        descView.setTextSize(13);
        descView.setMaxLines(3);
        descView.setEllipsize(TextUtils.TruncateAt.END);
        descView.setBackground(round(0xFF1F1F1F, 10));
        descView.setPadding(dp(12), dp(10), dp(12), dp(10));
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
        up.setTextSize(16);
        up.setTypeface(null, android.graphics.Typeface.BOLD);
        up.setPadding(0, dp(18), 0, dp(8));
        col.addView(up, new LinearLayout.LayoutParams(-1, -2));
        relatedBox = new LinearLayout(this);
        relatedBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(relatedBox, new LinearLayout.LayoutParams(-1, -2));

        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        handleIntent(getIntent());
        ui.post(tick);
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
        if (NativePlayer.active() && id.equals(NativePlayer.id()) && NativePlayer.player() != null) {
            starting = false;
            poster.setVisibility(View.GONE);
            attach();
            if (pos > 3000 && Math.abs(NativePlayer.posMs() - pos) > 4000) NativePlayer.player().seekTo(pos);
        } else {
            starting = true;
            ExoPlayer old = NativePlayer.player();
            if (old != null) old.setPlayWhenReady(false);          // the previous video stops the moment you tap the next one
            poster.setImageBitmap(null);
            poster.setVisibility(View.VISIBLE);
            loadThumb(poster, "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg");
            NativePlayer.start(getApplicationContext(), id, curTitle, () -> pos, (ok, err) -> {
                if (isFinishing() || isDestroyed()) return;
                if (!ok) {
                    starting = false;
                    Toast.makeText(this, "Cannot play: " + err, Toast.LENGTH_LONG).show();
                } else attach();
            });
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
        metaView.setText(up + (views > 0 ? "   •   " + fmtViews(views) : ""));
        Description d = si.getDescription();
        if (d != null && !d.content().isEmpty()) {
            String c = d.content();
            if (d.type() == Description.Type.HTML) c = HtmlCompat.fromHtml(c, HtmlCompat.FROM_HTML_MODE_LEGACY).toString();
            descView.setText(c.trim());
            descView.setVisibility(View.VISIBLE);
        } else descView.setVisibility(View.GONE);

        relatedBox.removeAllViews();
        related.clear();
        List<InfoItem> items = si.getRelatedItems();
        int n = 0;
        if (items != null) for (InfoItem it : items) {
            if (!(it instanceof StreamInfoItem) || n >= 25) continue;
            StreamInfoItem s = (StreamInfoItem) it;
            final String vid = idOf(s.getUrl());
            if (vid == null) continue;
            n++;
            related.add(new String[]{vid, s.getName()});
            relatedBox.addView(row(vid, s));
            if (n <= 3) { YtResolver.prefetchInfo(vid); NativePlayer.prefetch(vid); }   // tap on one of the first "Up next" = instant start
        }
    }

    private View row(final String vid, StreamInfoItem s) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, dp(6), 0, dp(6));
        FrameLayout th = new FrameLayout(this);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackgroundColor(0xFF222222);
        th.addView(img, new FrameLayout.LayoutParams(-1, -1));
        long dur = s.getDuration();
        if (dur > 0) {
            TextView t = new TextView(this);
            t.setText(fmtTime(dur * 1000));
            t.setTextColor(Color.WHITE);
            t.setTextSize(11);
            t.setBackground(round(0xCC000000, 4));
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
        controls.setBackgroundColor(0x66000000);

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
        v.setPadding(dp(14), 0, dp(14), 0);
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
                    String[] items = new String[opts.size()];
                    for (int i = 0; i < items.length; i++) items[i] = opts.get(i).label;
                    new AlertDialog.Builder(this).setTitle("Quality").setItems(items, (d, w) -> {
                        YtResolver.Opt o = opts.get(w);
                        long pos = NativePlayer.posMs();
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
        final String id = curId;
        if (id.isEmpty()) return;
        if (YtSaver.isDownloading(id)) { YtSaver.cancel(id); Toast.makeText(this, "Cancelling…", Toast.LENGTH_SHORT).show(); return; }
        if (YtSaver.find(this, id) != null) { startActivity(new Intent(this, SavedActivity.class)); return; }
        Toast.makeText(this, "Getting qualities…", Toast.LENGTH_SHORT).show();
        final String ttl = curTitle;
        new Thread(() -> {
            try {
                final List<YtResolver.Opt> opts = YtResolver.options("https://www.youtube.com/watch?v=" + id);
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    String[] items = new String[opts.size()];
                    for (int i = 0; i < items.length; i++) {
                        long by = opts.get(i).bytes;
                        items[i] = opts.get(i).label + "     •     " + (by > 0 ? String.format(Locale.US, "%.1f MB", by / 1048576.0) : "size unknown");
                    }
                    new AlertDialog.Builder(this).setTitle("Save — choose quality").setItems(items, (d, w) -> {
                        YtResolver.Opt o = opts.get(w);
                        Toast.makeText(this, "Saving " + o.label + "…", Toast.LENGTH_SHORT).show();
                        YtSaver.start(getApplicationContext(), id, ttl, o.res, (vid, pct) -> {
                            if (pct == 100) Toast.makeText(getApplicationContext(), "Saved ✓", Toast.LENGTH_SHORT).show();
                            else if (pct == -1) Toast.makeText(getApplicationContext(), YtSaver.lastError(vid), Toast.LENGTH_LONG).show();
                        });
                    }).setNegativeButton("Cancel", null).show();
                });
            } catch (final Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Could not get qualities: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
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
        saveBtn.setText(YtSaver.isDownloading(curId) ? "⏳  " + Math.max(0, YtSaver.progress(curId)) + "%  (cancel)"
            : YtSaver.find(this, curId) != null ? "✓  Saved" : "⬇  Save");
        if (controlsOn && playing && !loading && !seeking && System.currentTimeMillis() - lastTouch > 3500) showControls(false);
        if (!same) return;
        if (!starting && st == Player.STATE_READY && playing && pos > 250 && poster.getVisibility() == View.VISIBLE) poster.setVisibility(View.GONE);
        fit(p);
        if (ended && !endedHandled) {
            endedHandled = true;
            if (!related.isEmpty()) { String[] n = related.get(0); load(n[0], n[1], 0); }   // autoplay next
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
        if (th > h) { th = h; tw = (int) (h * ar); }
        tv.setLayoutParams(new FrameLayout.LayoutParams(tw, th, Gravity.CENTER));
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

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (NativePlayer.isPlaying() && !isFinishing()) enterPip();
    }

    @Override public void onPictureInPictureModeChanged(boolean in, Configuration c) {
        super.onPictureInPictureModeChanged(in, c);
        pip = in;
        if (in) showControls(false); else poke();
        applyLayout(full);
    }

    @Override protected void onResume() {
        super.onResume();
        KeepAliveService.start(this);
        FloatingWindow.hide();
        attach();
    }

    @Override public void onBackPressed() {
        if (full) { toggleFull(); return; }
        finish();            // the video goes on in the mini player of the main screen
    }

    @Override protected void onDestroy() {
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
