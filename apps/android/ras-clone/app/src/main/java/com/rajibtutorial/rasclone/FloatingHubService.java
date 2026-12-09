package com.rajibtutorial.rasclone;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The always-available floating Claude button.
 * Tap: the list of Claudes (or, if you last left Claude in full-page mode, that page again).
 * Long-press: always the list. Pick a Claude -> it opens as a floating window; ⛶ -> full page.
 */
public class FloatingHubService extends Service {

    private static final String CHANNEL = "floating_chat";
    private static final int NOTE_ID = 7001;
    private static final int ORANGE = 0xFFD97757;

    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private TextView bubble;
    private LinearLayout list;
    private WindowManager.LayoutParams bubbleLp;
    private SharedPreferences prefs;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "stop".equals(intent.getAction())) {
            AccountStore.setAlways(this, false);
            stopSelf();
            return START_NOT_STICKY;
        }
        startAsForeground();
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (wm == null) {
            wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            prefs = getSharedPreferences("hub", MODE_PRIVATE);
            buildBubble();
            main.postDelayed(this::preload, 2500);
        }
        if (intent != null && "open".equals(intent.getAction())) {
            // the unlock screen finished: now really open
            doOpen(intent.getIntExtra("slot", 1), intent.getBooleanExtra("full", false));
        }
        return AccountStore.always(this) ? START_STICKY : START_NOT_STICKY;
    }

    private void startAsForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Floating Claude", NotificationManager.IMPORTANCE_MIN));
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        Intent stop = new Intent(this, FloatingHubService.class).setAction("stop");
        PendingIntent pi = PendingIntent.getService(this, 0, stop, PendingIntent.FLAG_UPDATE_CURRENT);
        b.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("ভাসমান Claude চালু")
                .setContentText("বন্ধ করতে চাপুন")
                .setContentIntent(pi);
        startForeground(NOTE_ID, b.build());
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    // ---------- the bubble ----------

    private void buildBubble() {
        bubble = new TextView(this);
        bubble.setText("✳");
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(26);
        bubble.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(ORANGE);
        bubble.setBackground(g);
        bubble.setElevation(dp(6));

        bubbleLp = new WindowManager.LayoutParams(dp(54), dp(54), overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        bubbleLp.gravity = Gravity.TOP | Gravity.START;
        bubbleLp.x = prefs.getInt("bx", dp(8));
        bubbleLp.y = prefs.getInt("by", dp(200));

        bubble.setOnTouchListener(new View.OnTouchListener() {
            private float dx, dy;
            private int sx, sy;
            private boolean moved;
            private boolean longPressed;
            private final Runnable longPress = () -> {
                longPressed = true;
                showList();
            };

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dx = e.getRawX();
                        dy = e.getRawY();
                        sx = bubbleLp.x;
                        sy = bubbleLp.y;
                        moved = false;
                        longPressed = false;
                        main.postDelayed(longPress, 500);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float mx = e.getRawX() - dx;
                        float my = e.getRawY() - dy;
                        if (Math.abs(mx) > dp(6) || Math.abs(my) > dp(6)) {
                            moved = true;
                            main.removeCallbacks(longPress);
                        }
                        if (moved) {
                            bubbleLp.x = sx + (int) mx;
                            bubbleLp.y = sy + (int) my;
                            wm.updateViewLayout(bubble, bubbleLp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        main.removeCallbacks(longPress);
                        if (moved) {
                            prefs.edit().putInt("bx", bubbleLp.x).putInt("by", bubbleLp.y).apply();
                        } else if (!longPressed && e.getAction() == MotionEvent.ACTION_UP) {
                            onTap();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
        wm.addView(bubble, bubbleLp);
    }

    /**
     * Loads Claude in the background so opening it is instant: the one you used last,
     * or all of them in fast mode.
     */
    private void preload() {
        if (AccountStore.needsUnlock(this)) return;
        int last = AccountStore.lastSlot(this);
        for (int slot = 1; slot <= AccountStore.SLOTS; slot++) {
            if (!AccountStore.fast(this) && slot != (last >= 1 ? last : 1)) continue;
            try {
                startService(SlotRegistry.floatIntent(this, slot, SlotFloatService.ACTION_PRELOAD,
                        AccountStore.name(this, slot), AccountStore.lookCss(this), AccountStore.lookJs(this)));
            } catch (Throwable t) {
                android.util.Log.w("RasClone", "preload failed", t);
            }
        }
    }

    /** Tap: go back to where the user last was; otherwise show the list. */
    private void onTap() {
        if (list != null) {
            hideList();
            return;
        }
        int last = AccountStore.lastSlot(this);
        if ("full".equals(AccountStore.lastMode(this)) && last >= 1 && last <= AccountStore.SLOTS) {
            open(last, true);
        } else {
            showList();
        }
    }

    // ---------- the list of Claudes ----------

    private void showList() {
        hideList();
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1B1B1B);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), 0xFF3A3A3A);
        list.setBackground(bg);
        list.setElevation(dp(12));

        TextView head = new TextView(this);
        head.setText("✳  Claude");
        head.setTextColor(Color.WHITE);
        head.setTextSize(18);
        head.setTypeface(Typeface.SERIF);
        head.setPadding(dp(10), dp(6), dp(10), dp(8));
        list.addView(head);

        for (int i = 1; i <= AccountStore.SLOTS; i++) {
            final int slot = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable rg = new GradientDrawable();
            rg.setColor(0xFF262626);
            rg.setCornerRadius(dp(12));
            row.setBackground(rg);
            TextView n = new TextView(this);
            n.setText(AccountStore.name(this, slot));
            n.setTextColor(Color.WHITE);
            n.setTextSize(16);
            n.setPadding(dp(14), dp(13), dp(8), dp(13));
            n.setOnClickListener(v -> open(slot, false));
            row.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
            TextView full = new TextView(this);
            full.setText("⛶");
            full.setTextColor(0xFFBDBDBD);
            full.setTextSize(18);
            full.setGravity(Gravity.CENTER);
            full.setOnClickListener(v -> open(slot, true));
            row.addView(full, new LinearLayout.LayoutParams(dp(46), dp(46)));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, 0, 0, dp(6));
            list.addView(row, rlp);
        }
        TextView hint = new TextView(this);
        hint.setText("নাম = ভাসমান উইন্ডো   ⛶ = পূর্ণ পেজ");
        hint.setTextColor(0xFF8A8A8A);
        hint.setTextSize(11);
        hint.setPadding(dp(10), dp(2), dp(10), 0);
        list.addView(hint);

        list.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_OUTSIDE) {
                hideList();
                return true;
            }
            return false;
        });

        int w = dp(250);
        int sw = getResources().getDisplayMetrics().widthPixels;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, -2, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = Math.max(dp(4), Math.min(bubbleLp.x + dp(60), sw - w - dp(4)));
        lp.y = Math.max(dp(40), bubbleLp.y - dp(20));
        wm.addView(list, lp);
    }

    private void hideList() {
        if (list != null) {
            try {
                wm.removeView(list);
            } catch (Throwable ignored) {
                // already gone
            }
            list = null;
        }
    }

    /** Opens one Claude as a floating window, or full page. */
    private void open(int slot, boolean full) {
        hideList();
        if (AccountStore.needsUnlock(this)) {
            startActivity(new Intent(this, UnlockActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("slot", slot).putExtra("full", full));
            return;
        }
        doOpen(slot, full);
    }

    private void doOpen(int slot, boolean full) {
        String name = AccountStore.name(this, slot);
        String css = AccountStore.lookCss(this);
        String js = AccountStore.lookJs(this);
        try {
            if (full) {
                startActivity(SlotRegistry.fullIntent(this, slot, null, name, css, js));
                AccountStore.setLast(this, "full", slot);
            } else {
                startService(SlotRegistry.floatIntent(this, slot, SlotFloatService.ACTION_SHOW, name, css, js));
                AccountStore.setLast(this, "float", slot);
            }
        } catch (Throwable t) {
            android.util.Log.e("RasClone", "open slot failed", t);
        }
    }

    @Override
    public void onDestroy() {
        hideList();
        try {
            if (bubble != null) wm.removeView(bubble);
        } catch (Throwable ignored) {
            // already gone
        }
        super.onDestroy();
    }
}
