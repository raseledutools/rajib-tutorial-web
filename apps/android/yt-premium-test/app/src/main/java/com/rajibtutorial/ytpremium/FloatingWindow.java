package com.rajibtutorial.ytpremium;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;

/**
 * Floating video window drawn over other apps (needs "Display over other apps").
 * Drag it anywhere, drag the ◢ corner to resize, ⤢ opens the app again, ✕ closes it.
 */
final class FloatingWindow {
    private FloatingWindow() {}

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static WindowManager wm;
    private static FrameLayout view;
    private static WindowManager.LayoutParams lp;
    private static TextureView tv;
    private static TextView playBtn;
    private static View ctl;
    private static TextView bubbleGlyph;
    private static FrameLayout bubble;
    private static WindowManager.LayoutParams blp;
    private static boolean minimized;
    private static Player.Listener lis;
    private static int wPx, minW, maxW;
    private static float aspect = 16f / 9f;
    private static final Runnable HIDE_CTL = () -> { if (ctl != null) ctl.setVisibility(View.GONE); };

    static boolean can(Context c) { return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c); }
    static boolean showing() { return view != null || bubble != null; }

    private static void refreshPlay() {
        if (playBtn != null) playBtn.setText(NativePlayer.isPlaying() ? "⏸" : "▶");
        if (bubbleGlyph != null) bubbleGlyph.setText(NativePlayer.isPlaying() ? "♪" : "▶");
    }

    private static void showCtl() {
        if (ctl == null) return;
        ctl.setVisibility(View.VISIBLE);
        H.removeCallbacks(HIDE_CTL);
        H.postDelayed(HIDE_CTL, 3000);
    }

    private static void applySize() {
        if (view == null || lp == null) return;
        lp.width = wPx;
        lp.height = (int) (wPx / aspect);
        try { wm.updateViewLayout(view, lp); } catch (Exception ignored) { }
    }

    private static TextView glyph(Context c, String t, int sizeDp, float d) {
        TextView v = new TextView(c);
        v.setText(t);
        v.setTextColor(Color.WHITE);
        v.setTextSize(16);
        v.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0x99000000);
        v.setBackground(g);
        v.setLayoutParams(new FrameLayout.LayoutParams((int) (sizeDp * d), (int) (sizeDp * d)));
        return v;
    }

    @SuppressLint("ClickableViewAccessibility")
    static void show(final Context ctx) {
        if (view != null || !NativePlayer.active() || NativePlayer.player() == null) return;
        final Context c = ctx.getApplicationContext();
        if (!can(c)) return;
        final float d = c.getResources().getDisplayMetrics().density;
        final int sw = c.getResources().getDisplayMetrics().widthPixels;
        final int sh = c.getResources().getDisplayMetrics().heightPixels;
        wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        minW = (int) (150 * d);
        maxW = (int) (sw * 0.95f);
        wPx = Math.min((int) (260 * d), (int) (sw * 0.7f));
        try {
            VideoSize vs = NativePlayer.player().getVideoSize();
            if (vs.width > 0 && vs.height > 0) aspect = Math.max(0.5f, Math.min(2.4f, (float) vs.width / vs.height));
        } catch (Exception ignored) { }

        view = new FrameLayout(c);
        view.setBackgroundColor(Color.BLACK);
        view.setClipToOutline(true);
        final float radius = 12 * d;
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });

        tv = new TextureView(c);
        view.addView(tv, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout box = new FrameLayout(c);
        box.setBackgroundColor(0x55000000);
        ctl = box;
        view.addView(box, new FrameLayout.LayoutParams(-1, -1));

        TextView expand = glyph(c, "⤢", 36, d);
        ((FrameLayout.LayoutParams) expand.getLayoutParams()).gravity = Gravity.TOP | Gravity.START;
        ((FrameLayout.LayoutParams) expand.getLayoutParams()).setMargins((int) (6 * d), (int) (6 * d), 0, 0);
        TextView mini = glyph(c, "—", 36, d);
        ((FrameLayout.LayoutParams) mini.getLayoutParams()).gravity = Gravity.TOP | Gravity.END;
        ((FrameLayout.LayoutParams) mini.getLayoutParams()).setMargins(0, (int) (6 * d), (int) (48 * d), 0);
        TextView close = glyph(c, "✕", 36, d);
        ((FrameLayout.LayoutParams) close.getLayoutParams()).gravity = Gravity.TOP | Gravity.END;
        ((FrameLayout.LayoutParams) close.getLayoutParams()).setMargins(0, (int) (6 * d), (int) (6 * d), 0);
        playBtn = glyph(c, "⏸", 48, d);
        ((FrameLayout.LayoutParams) playBtn.getLayoutParams()).gravity = Gravity.CENTER;
        TextView handle = glyph(c, "◢", 32, d);
        ((FrameLayout.LayoutParams) handle.getLayoutParams()).gravity = Gravity.BOTTOM | Gravity.END;
        ((FrameLayout.LayoutParams) handle.getLayoutParams()).setMargins(0, 0, (int) (4 * d), (int) (4 * d));
        box.addView(expand);
        box.addView(mini);
        box.addView(close);
        box.addView(playBtn);
        box.addView(handle);

        expand.setOnClickListener(v -> {
            NativePlayer.expandRequested = true;
            hide();
            Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            try { c.startActivity(i); } catch (Exception ignored) { }
        });
        mini.setOnClickListener(v -> minimize(c));
        close.setOnClickListener(v -> {
            NativePlayer.stop();
            hide();
            if (!MainActivity.ALIVE) KeepAliveService.stop(c);
        });
        playBtn.setOnClickListener(v -> { NativePlayer.toggle(); refreshPlay(); showCtl(); });

        final float[] rs = new float[2];
        handle.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: rs[0] = e.getRawX(); rs[1] = wPx; return true;
                case MotionEvent.ACTION_MOVE:
                    wPx = (int) Math.max(minW, Math.min(maxW, rs[1] + (e.getRawX() - rs[0])));
                    applySize();
                    showCtl();
                    return true;
                default: return true;
            }
        });

        final float[] st = new float[4];
        final boolean[] drag = {false};
        view.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    st[0] = e.getRawX(); st[1] = e.getRawY(); st[2] = lp.x; st[3] = lp.y; drag[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - st[0], dy = e.getRawY() - st[1];
                    if (!drag[0] && Math.hypot(dx, dy) > 8 * d) drag[0] = true;
                    if (drag[0]) {
                        lp.x = (int) Math.max(-wPx / 2f, Math.min(sw - wPx / 2f, st[2] + dx));
                        lp.y = (int) Math.max(0, Math.min(sh - 60 * d, st[3] + dy));
                        try { wm.updateViewLayout(view, lp); } catch (Exception ignored) { }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (!drag[0]) showCtl();
                    return true;
                default: return true;
            }
        });

        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(wPx, (int) (wPx / aspect), type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = sw - wPx - (int) (16 * d);
        lp.y = (int) (96 * d);

        try {
            wm.addView(view, lp);
        } catch (Exception e) {
            view = null; tv = null; ctl = null; playBtn = null; minimized = false;
            return;
        }

        lis = new Player.Listener() {
            @Override public void onIsPlayingChanged(boolean b) { refreshPlay(); }
            @Override public void onPlaybackStateChanged(int s) { refreshPlay(); }
            @Override public void onVideoSizeChanged(VideoSize vs) {
                if (vs.width > 0 && vs.height > 0) {
                    aspect = Math.max(0.5f, Math.min(2.4f, (float) vs.width / vs.height));
                    applySize();
                }
            }
        };
        NativePlayer.player().addListener(lis);
        NativePlayer.player().setVideoTextureView(tv);
        minimized = false;
        refreshPlay();
        showCtl();
    }

    // ── minimize: the window collapses into a small draggable bubble, audio keeps playing ──────────────

    private static void minimize(final Context c) {
        if (view == null || minimized || wm == null) return;
        final float d = c.getResources().getDisplayMetrics().density;
        final int sw = c.getResources().getDisplayMetrics().widthPixels;
        final int sh = c.getResources().getDisplayMetrics().heightPixels;
        final int size = (int) (52 * d);
        final int margin = (int) (6 * d);
        H.removeCallbacks(HIDE_CTL);
        boolean right = lp.x + wPx / 2f > sw / 2f;
        int by = (int) Math.max(0, Math.min(sh - size - 24 * d, lp.y));

        // detach only the video surface + window; the player itself (and its audio) is untouched
        try { if (NativePlayer.player() != null && tv != null) NativePlayer.player().clearVideoTextureView(tv); } catch (Exception ignored) { }
        try { wm.removeView(view); } catch (Exception ignored) { }

        bubble = new FrameLayout(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xEEE62117);
        bg.setStroke((int) (2 * d), 0xFFFFFFFF);
        bubble.setBackground(bg);
        bubbleGlyph = new TextView(c);
        bubbleGlyph.setTextColor(Color.WHITE);
        bubbleGlyph.setTextSize(22);
        bubbleGlyph.setGravity(Gravity.CENTER);
        bubble.addView(bubbleGlyph, new FrameLayout.LayoutParams(-1, -1));

        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
        blp = new WindowManager.LayoutParams(size, size, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT);
        blp.gravity = Gravity.TOP | Gravity.START;
        blp.x = right ? sw - size - margin : margin;
        blp.y = by;

        final float[] st = new float[4];
        final boolean[] drag = {false};
        bubble.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    st[0] = e.getRawX(); st[1] = e.getRawY(); st[2] = blp.x; st[3] = blp.y; drag[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - st[0], dy = e.getRawY() - st[1];
                    if (!drag[0] && Math.hypot(dx, dy) > 8 * d) drag[0] = true;
                    if (drag[0]) {
                        blp.x = (int) Math.max(0, Math.min(sw - size, st[2] + dx));
                        blp.y = (int) Math.max(0, Math.min(sh - size - 24 * d, st[3] + dy));
                        try { wm.updateViewLayout(bubble, blp); } catch (Exception ignored) { }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (drag[0]) {                      // snap to the nearest screen edge
                        blp.x = blp.x + size / 2 > sw / 2 ? sw - size - margin : margin;
                        try { wm.updateViewLayout(bubble, blp); } catch (Exception ignored) { }
                    } else {
                        restore(c);
                    }
                    return true;
                default: return true;
            }
        });

        try {
            wm.addView(bubble, blp);
            minimized = true;
        } catch (Exception ex) {                       // could not draw the bubble: put the window back
            bubble = null; bubbleGlyph = null; blp = null;
            try { wm.addView(view, lp); NativePlayer.player().setVideoTextureView(tv); } catch (Exception ignored) { }
            return;
        }
        // nobody sees the picture now: stop loading the video (saves data + battery), the sound goes on
        if (NativePlayer.autoAudioEnabled(c)) NativePlayer.setAutoAudio(NativePlayer.AUTO_BUBBLE, true);
        refreshPlay();
    }

    private static void restore(final Context c) {
        if (!minimized || view == null || wm == null) return;
        final float d = c.getResources().getDisplayMetrics().density;
        final int sw = c.getResources().getDisplayMetrics().widthPixels;
        if (blp != null) {
            boolean right = blp.x + blp.width / 2f > sw / 2f;
            lp.x = right ? sw - wPx - (int) (16 * d) : (int) (16 * d);
            lp.y = blp.y;
        }
        removeBubble();
        NativePlayer.setAutoAudio(NativePlayer.AUTO_BUBBLE, false);        // the picture comes back
        try {
            wm.addView(view, lp);
        } catch (Exception e) {
            hide();
            return;
        }
        minimized = false;
        try { if (NativePlayer.player() != null) NativePlayer.player().setVideoTextureView(tv); } catch (Exception ignored) { }
        refreshPlay();
        showCtl();
    }

    private static void removeBubble() {
        try { if (wm != null && bubble != null) wm.removeView(bubble); } catch (Exception ignored) { }
        bubble = null; bubbleGlyph = null; blp = null;
    }

    static void hide() {
        H.removeCallbacks(HIDE_CTL);
        NativePlayer.setAutoAudio(NativePlayer.AUTO_BUBBLE, false);
        try {
            if (NativePlayer.player() != null) {
                if (lis != null) NativePlayer.player().removeListener(lis);
                if (tv != null) NativePlayer.player().clearVideoTextureView(tv);
            }
        } catch (Exception ignored) { }
        lis = null;
        removeBubble();
        try { if (wm != null && view != null && !minimized) wm.removeView(view); } catch (Exception ignored) { }
        view = null; tv = null; ctl = null; playBtn = null; minimized = false;
    }
}
