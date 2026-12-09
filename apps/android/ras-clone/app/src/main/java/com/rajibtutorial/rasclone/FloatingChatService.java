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
 * A floating Claude chat over every other screen: a draggable bubble that opens into a window you can
 * move by its title bar and resize with the corner handle. Close it with the ✕.
 */
public class FloatingChatService extends Service {

    private static final String CHANNEL = "floating_chat";
    private static final int NOTE_ID = 7001;
    private static final int ORANGE = 0xFFD97757;

    private WindowManager wm;
    private TextView bubble;
    private LinearLayout panel;
    private ClaudeChatView chat;
    private WindowManager.LayoutParams bubbleLp;
    private WindowManager.LayoutParams panelLp;
    private boolean expanded;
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
            stopSelf();
            return START_NOT_STICKY;
        }
        startAsForeground();
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String id = intent == null ? null : intent.getStringExtra(ClaudeWebChatActivity.EXTRA_ACCOUNT);
        if (wm == null) {
            wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            prefs = getSharedPreferences("floating", MODE_PRIVATE);
            buildBubble();
            buildPanel(id);
        } else if (id != null && chat != null) {
            chat.switchAccount(id);
        }
        return START_NOT_STICKY;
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
        Intent stop = new Intent(this, FloatingChatService.class).setAction("stop");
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

        bubbleLp = new WindowManager.LayoutParams(dp(56), dp(56), overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        bubbleLp.gravity = Gravity.TOP | Gravity.START;
        bubbleLp.x = prefs.getInt("bx", dp(8));
        bubbleLp.y = prefs.getInt("by", dp(200));

        bubble.setOnTouchListener(new View.OnTouchListener() {
            private float dx, dy;
            private int sx, sy;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dx = e.getRawX();
                        dy = e.getRawY();
                        sx = bubbleLp.x;
                        sy = bubbleLp.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float mx = e.getRawX() - dx;
                        float my = e.getRawY() - dy;
                        if (Math.abs(mx) > dp(6) || Math.abs(my) > dp(6)) moved = true;
                        if (moved) {
                            bubbleLp.x = sx + (int) mx;
                            bubbleLp.y = sy + (int) my;
                            wm.updateViewLayout(bubble, bubbleLp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) expand();
                        else prefs.edit().putInt("bx", bubbleLp.x).putInt("by", bubbleLp.y).apply();
                        return true;
                    default:
                        return false;
                }
            }
        });
        wm.addView(bubble, bubbleLp);
    }

    // ---------- the window ----------

    private void buildPanel(String accountId) {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable pg = new GradientDrawable();
        pg.setColor(0xFF131313);
        pg.setCornerRadius(dp(16));
        pg.setStroke(dp(1), 0xFF3A3A3A);
        panel.setBackground(pg);
        panel.setElevation(dp(12));
        panel.setClipToOutline(true);

        // title bar: drag here, – to shrink to the bubble, ✕ to stop
        FrameLayout title = new FrameLayout(this);
        title.setBackgroundColor(0xFF1E1E1E);
        TextView label = new TextView(this);
        label.setText("✳  Claude  (টেনে সরান)");
        label.setTextColor(0xFFBDBDBD);
        label.setTextSize(13);
        label.setPadding(dp(12), 0, 0, 0);
        title.addView(label, new FrameLayout.LayoutParams(-2, -1, Gravity.START | Gravity.CENTER_VERTICAL));
        TextView close = titleButton("✕");
        close.setOnClickListener(v -> stopSelf());
        title.addView(close, new FrameLayout.LayoutParams(dp(44), -1, Gravity.END));
        TextView mini = titleButton("–");
        mini.setOnClickListener(v -> collapse());
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(44), -1, Gravity.END);
        mlp.setMargins(0, 0, dp(44), 0);
        title.addView(mini, mlp);
        panel.addView(title, new LinearLayout.LayoutParams(-1, dp(40)));

        // chat + resize handle in the corner
        FrameLayout body = new FrameLayout(this);
        chat = new ClaudeChatView(this, accountId == null ? AccountStore.last(this) : accountId, false, null);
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
        panelLp = new WindowManager.LayoutParams(
                prefs.getInt("pw", Math.min(dp(330), sw - dp(16))),
                prefs.getInt("ph", Math.min(dp(480), sh - dp(120))),
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        panelLp.gravity = Gravity.TOP | Gravity.START;
        panelLp.x = prefs.getInt("px", dp(8));
        panelLp.y = prefs.getInt("py", dp(80));
        panelLp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN;

        title.setOnTouchListener(new View.OnTouchListener() {
            private float dx, dy;
            private int sx, sy;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dx = e.getRawX();
                        dy = e.getRawY();
                        sx = panelLp.x;
                        sy = panelLp.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        panelLp.x = sx + (int) (e.getRawX() - dx);
                        panelLp.y = sy + (int) (e.getRawY() - dy);
                        wm.updateViewLayout(panel, panelLp);
                        return true;
                    case MotionEvent.ACTION_UP:
                        prefs.edit().putInt("px", panelLp.x).putInt("py", panelLp.y).apply();
                        return true;
                    default:
                        return false;
                }
            }
        });

        handle.setOnTouchListener(new View.OnTouchListener() {
            private float dx, dy;
            private int sw0, sh0;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        dx = e.getRawX();
                        dy = e.getRawY();
                        sw0 = panelLp.width;
                        sh0 = panelLp.height;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int maxW = getResources().getDisplayMetrics().widthPixels;
                        int maxH = getResources().getDisplayMetrics().heightPixels;
                        panelLp.width = Math.max(dp(220), Math.min(maxW, sw0 + (int) (e.getRawX() - dx)));
                        panelLp.height = Math.max(dp(260), Math.min(maxH, sh0 + (int) (e.getRawY() - dy)));
                        wm.updateViewLayout(panel, panelLp);
                        return true;
                    case MotionEvent.ACTION_UP:
                        prefs.edit().putInt("pw", panelLp.width).putInt("ph", panelLp.height).apply();
                        return true;
                    default:
                        return false;
                }
            }
        });
        chat.start();
    }

    private TextView titleButton(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(Color.WHITE);
        v.setTextSize(18);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private void expand() {
        if (expanded) return;
        expanded = true;
        wm.removeView(bubble);
        wm.addView(panel, panelLp);
    }

    private void collapse() {
        if (!expanded) return;
        expanded = false;
        chat.persist();
        wm.removeView(panel);
        wm.addView(bubble, bubbleLp);
    }

    @Override
    public void onDestroy() {
        try {
            if (expanded) wm.removeView(panel);
            else wm.removeView(bubble);
        } catch (Throwable ignored) {
            // view already gone
        }
        if (chat != null) chat.destroy();
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // keep floating after the app is swiped away from recents
        super.onTaskRemoved(rootIntent);
    }
}
