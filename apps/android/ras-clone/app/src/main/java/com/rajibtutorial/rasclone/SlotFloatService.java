package com.rajibtutorial.rasclone;

import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The floating window of one Claude slot (own process, own login). Title bar: drag to move;
 * ⛶ opens the same chat full page, – hides the window (the chat keeps running), ✕ closes it.
 * The corner handle resizes it.
 */
public abstract class SlotFloatService extends Service {

    static final String ACTION_SHOW = "show";
    static final String ACTION_HIDE = "hide";
    static final String ACTION_CLOSE = "close";
    /** Builds the window and loads the page without showing anything, so showing it later is instant. */
    static final String ACTION_PRELOAD = "preload";
    private static final String CHANNEL = "claude_slots";

    abstract int slot();

    private WindowManager wm;
    private LinearLayout panel;
    private ClaudeChatView chat;
    private WindowManager.LayoutParams lp;
    private SharedPreferences prefs;
    private boolean shown;
    private String name = "Claude";
    private String css = "";
    private String js = "";

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent in, int flags, int startId) {
        if (in == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String n = in.getStringExtra(SlotActivity.EXTRA_NAME);
        if (n != null) name = n;
        String c = in.getStringExtra(SlotActivity.EXTRA_CSS);
        if (c != null) css = c;
        String j = in.getStringExtra(SlotActivity.EXTRA_JS);
        if (j != null) js = j;

        String action = in.getAction() == null ? ACTION_SHOW : in.getAction();
        if (ACTION_CLOSE.equals(action)) {
            closeAll();
            return START_NOT_STICKY;
        }
        keepAlive();
        if (panel == null) build();
        if (ACTION_PRELOAD.equals(action)) return START_NOT_STICKY;
        if (ACTION_HIDE.equals(action)) hideWindow();
        else {
            showWindow();
            chat.pasteNow(in.getStringExtra(SlotActivity.EXTRA_PASTE));
        }
        return START_NOT_STICKY;
    }

    /** A quiet notification keeps this Claude's process alive in the background, so it opens at once. */
    private void keepAlive() {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            android.app.Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new android.app.NotificationChannel(CHANNEL, "Claude (ব্যাকগ্রাউন্ড)",
                        android.app.NotificationManager.IMPORTANCE_MIN));
                b = new android.app.Notification.Builder(this, CHANNEL);
            } else {
                b = new android.app.Notification.Builder(this);
            }
            b.setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(name + " চালু আছে")
                    .setContentText("দ্রুত খোলার জন্য ব্যাকগ্রাউন্ডে রাখা হয়েছে");
            startForeground(7100 + slot(), b.build());
        } catch (Throwable t) {
            android.util.Log.w("RasClone", "slot keep-alive not allowed", t);
        }
    }

    private void build() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        prefs = getSharedPreferences("float_c" + slot(), MODE_PRIVATE);

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable pg = new GradientDrawable();
        pg.setColor(0xFF131313);
        pg.setCornerRadius(dp(16));
        pg.setStroke(dp(1), 0xFF3A3A3A);
        panel.setBackground(pg);
        panel.setElevation(dp(6));

        FrameLayout title = new FrameLayout(this);
        title.setBackgroundColor(0xFF1E1E1E);
        TextView label = new TextView(this);
        label.setText("✳  " + name);
        label.setTextColor(0xFFBDBDBD);
        label.setTextSize(13);
        label.setPadding(dp(12), 0, 0, 0);
        title.addView(label, new FrameLayout.LayoutParams(-2, -1, Gravity.START | Gravity.CENTER_VERTICAL));
        TextView close = titleButton("✕");
        close.setOnClickListener(v -> closeAll());
        title.addView(close, new FrameLayout.LayoutParams(dp(42), -1, Gravity.END));
        TextView hide = titleButton("–");
        hide.setOnClickListener(v -> hideWindow());
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(dp(42), -1, Gravity.END);
        hlp.setMargins(0, 0, dp(42), 0);
        title.addView(hide, hlp);
        TextView full = titleButton("⛶");
        full.setOnClickListener(v -> openFullPage());
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(42), -1, Gravity.END);
        flp.setMargins(0, 0, dp(84), 0);
        title.addView(full, flp);
        panel.addView(title, new LinearLayout.LayoutParams(-1, dp(38)));

        FrameLayout body = new FrameLayout(this);
        chat = new ClaudeChatView(this, false, null);
        chat.setLook(css, js);
        body.addView(chat, new FrameLayout.LayoutParams(-1, -1));
        TextView handle = new TextView(this);
        handle.setText("◢");
        handle.setTextColor(0xFF9A9A9A);
        handle.setTextSize(20);
        handle.setGravity(Gravity.END | Gravity.BOTTOM);
        handle.setPadding(0, 0, dp(4), 0);
        body.addView(handle, new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM | Gravity.END));
        panel.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        lp = new WindowManager.LayoutParams(
                prefs.getInt("pw", Math.min(dp(330), sw - dp(16))),
                prefs.getInt("ph", Math.min(dp(480), sh - dp(120))),
                Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = prefs.getInt("px", dp(8) + (slot() - 1) * dp(14));
        lp.y = prefs.getInt("py", dp(80) + (slot() - 1) * dp(14));
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN;

        title.setOnTouchListener(new View.OnTouchListener() {
            private float dx, dy;
            private int sx, sy;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dx = e.getRawX();
                        dy = e.getRawY();
                        sx = lp.x;
                        sy = lp.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        lp.x = sx + (int) (e.getRawX() - dx);
                        lp.y = sy + (int) (e.getRawY() - dy);
                        wm.updateViewLayout(panel, lp);
                        return true;
                    case MotionEvent.ACTION_UP:
                        prefs.edit().putInt("px", lp.x).putInt("py", lp.y).apply();
                        return true;
                    default:
                        return false;
                }
            }
        });
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float dx, dy;
            private int w0, h0;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dx = e.getRawX();
                        dy = e.getRawY();
                        w0 = lp.width;
                        h0 = lp.height;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int maxW = getResources().getDisplayMetrics().widthPixels;
                        int maxH = getResources().getDisplayMetrics().heightPixels;
                        lp.width = Math.max(dp(220), Math.min(maxW, w0 + (int) (e.getRawX() - dx)));
                        lp.height = Math.max(dp(260), Math.min(maxH, h0 + (int) (e.getRawY() - dy)));
                        wm.updateViewLayout(panel, lp);
                        return true;
                    case MotionEvent.ACTION_UP:
                        prefs.edit().putInt("pw", lp.width).putInt("ph", lp.height).apply();
                        return true;
                    default:
                        return false;
                }
            }
        });
        chat.load(ClaudeChatView.HOME);
    }

    private TextView titleButton(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(Color.WHITE);
        v.setTextSize(17);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private void showWindow() {
        if (!shown) {
            wm.addView(panel, lp);
            shown = true;
        }
        sendBroadcast(new Intent(this, StateReceiver.class).putExtra("mode", "float").putExtra("slot", slot()));
    }

    /** Hides the window; the page stays loaded, so showing it again is instant. */
    private void hideWindow() {
        if (shown) {
            wm.removeView(panel);
            shown = false;
        }
        chat.flush();
    }

    private void openFullPage() {
        String url = chat.currentUrl();
        startActivity(SlotRegistry.fullIntent(this, slot(), url, name, css, js));
        closeAll();
    }

    private void closeAll() {
        try {
            if (shown && panel != null) wm.removeView(panel);
        } catch (Throwable ignored) {
            // already gone
        }
        shown = false;
        if (chat != null) chat.destroy();
        chat = null;
        panel = null;
        stopSelf();
    }

    @Override
    public void onDestroy() {
        try {
            if (shown && panel != null) wm.removeView(panel);
        } catch (Throwable ignored) {
            // already gone
        }
        if (chat != null) chat.destroy();
        super.onDestroy();
    }
}
