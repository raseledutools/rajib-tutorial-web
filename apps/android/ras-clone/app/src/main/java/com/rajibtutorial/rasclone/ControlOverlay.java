package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.app.configuration.AppLifecycleCallback;

/**
 * Our own control button inside every cloned app. It is a small draggable button on top of
 * the app's screen; tap it to open the control menu. Runs only inside clone processes.
 *
 * To add a feature: add a label in {@link #labels()} and a case in {@link #onPick(Activity, int)}.
 */
public final class ControlOverlay extends AppLifecycleCallback {

    private static final String TAG_FAB = "rasclone_control_button";

    // kept per clone process, so the button stays where you dragged it
    private static int posX = -1, posY = -1;
    private static boolean rotationLocked = false;
    // screen brightness steps: system default, 100%, 50%, 20%
    private static final float[] BRIGHT = {-1f, 1.0f, 0.5f, 0.2f};
    private static final String[] BRIGHT_LABEL = {"অটো", "১০০%", "৫০%", "২০%"};
    private static int brightStep = 0;

    /** Call once from App.onCreate. Does nothing outside clone processes. */
    public static void install() {
        try {
            if (BlackBoxCore.get().isBlackProcess()) {
                BlackBoxCore.get().addAppLifecycleCallback(new ControlOverlay());
            }
        } catch (Throwable t) {
            Log.e("RasClone", "control overlay install failed", t);
        }
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
        try {
            attach(activity);
            if (brightStep != 0) applyBrightness(activity);
        } catch (Throwable t) {
            Log.e("RasClone", "control button failed", t);
        }
    }

    // ---------- button ----------

    private static void attach(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        final ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        decor.post(() -> {
            if (activity.isFinishing() || decor.findViewWithTag(TAG_FAB) != null) return;
            decor.addView(makeButton(activity, decor));
        });
    }

    private static View makeButton(final Activity activity, final ViewGroup decor) {
        final int size = dp(activity, 40);
        TextView fab = new TextView(activity);
        fab.setTag(TAG_FAB);
        fab.setText("≡");
        // look like part of the app: take the app's own theme colour, pick a readable icon colour
        int base = appColor(activity);
        int iconColor = isLight(base) ? 0xFF222222 : Color.WHITE;
        fab.setTextColor(iconColor);
        fab.setTextSize(20);
        fab.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor((base & 0x00FFFFFF) | 0xE6000000);          // ~90% opaque
        bg.setStroke(dp(activity, 1), (iconColor & 0x00FFFFFF) | 0x33000000); // faint edge
        fab.setBackground(bg);
        fab.setElevation(dp(activity, 3));

        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
        lp.gravity = Gravity.TOP | Gravity.START;
        int w = activity.getResources().getDisplayMetrics().widthPixels;
        int h = activity.getResources().getDisplayMetrics().heightPixels;
        lp.leftMargin = posX >= 0 ? posX : w - size - dp(activity, 8);
        lp.topMargin = posY >= 0 ? posY : (int) (h * 0.6f);
        fab.setLayoutParams(lp);

        final int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        fab.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startLeft, startTop;
            boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startLeft = lp.leftMargin;
                        startTop = lp.topMargin;
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (!dragging && Math.hypot(dx, dy) > slop) dragging = true;
                        if (dragging) {
                            int maxX = Math.max(0, decor.getWidth() - size);
                            int maxY = Math.max(0, decor.getHeight() - size);
                            lp.leftMargin = Math.min(maxX, Math.max(0, Math.round(startLeft + dx)));
                            lp.topMargin = Math.min(maxY, Math.max(0, Math.round(startTop + dy)));
                            v.setLayoutParams(lp);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (dragging) {
                            posX = lp.leftMargin;
                            posY = lp.topMargin;
                        } else {
                            showMenu(activity, v);
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
        return fab;
    }

    /** The app's own accent colour: theme colorPrimary, else status-bar colour, else a neutral dark. */
    private static int appColor(Activity activity) {
        try {
            android.util.TypedValue tv = new android.util.TypedValue();
            if (activity.getTheme().resolveAttribute(android.R.attr.colorPrimary, tv, true)
                    && tv.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                    && tv.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) {
                return tv.data | 0xFF000000;
            }
            int sb = activity.getWindow().getStatusBarColor();
            if (Color.alpha(sb) > 0) return sb | 0xFF000000;
        } catch (Throwable t) {
            Log.e("RasClone", "app colour failed", t);
        }
        return 0xFF2B2B3A;
    }

    private static boolean isLight(int c) {
        double lum = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0;
        return lum > 0.6;
    }

    // ---------- menu ----------

    private static String[] labels() {
        return new String[]{
                "নতুন চ্যাট (অ্যাপ নতুন করে চালু)",
                "স্ক্রিন জাগিয়ে রাখা",
                "স্ক্রিন ঘোরা বন্ধ করা",
                "Ras Clone-এ ফিরুন",
                "এই বাটন লুকান",
                "অ্যাপ বন্ধ করুন",
                "উজ্জ্বলতা",
                "Google দিয়ে সাইন ইন (ওয়েব)",
                "চ্যাট লিখুন (কমান্ড/বসান)"};
    }

    private static void showMenu(final Activity activity, final View fab) {
        String[] items = labels();
        boolean awake = (activity.getWindow().getAttributes().flags
                & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0;
        items[1] = "স্ক্রিন জাগিয়ে রাখা: " + (awake ? "চালু ✓" : "বন্ধ");
        items[2] = "স্ক্রিন ঘোরা বন্ধ: " + (rotationLocked ? "চালু ✓" : "বন্ধ");
        items[6] = "উজ্জ্বলতা: " + BRIGHT_LABEL[brightStep];
        new AlertDialog.Builder(activity)
                .setItems(items, (d, which) -> onPick(activity, fab, which))
                .show();
    }

    private static void onPick(Activity activity, View fab, int which) {
        final String pkg = BActivityThread.getAppPackageName();
        final int userId = BActivityThread.getUserId();
        switch (which) {
            case 0: // new chat = start the app fresh
                hostStart(pkg, userId, true);
                break;
            case 1: { // keep screen on
                boolean on = (activity.getWindow().getAttributes().flags
                        & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0;
                if (on) activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                break;
            }
            case 2: // lock rotation
                rotationLocked = !rotationLocked;
                activity.setRequestedOrientation(rotationLocked
                        ? ActivityInfo.SCREEN_ORIENTATION_LOCKED
                        : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                break;
            case 3: { // back to the clone list
                Context host = BlackBoxCore.getContext();
                Intent i = new Intent(host, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                host.startActivity(i);
                break;
            }
            case 4: // hide (comes back on the next screen of the app)
                fab.setVisibility(View.GONE);
                break;
            case 5:
                try {
                    BlackBoxCore.get().stopPackage(pkg, userId);
                } catch (Throwable t) {
                    Log.e("RasClone", "stop failed", t);
                }
                break;
            case 6: // brightness: auto -> 100% -> 50% -> 20%
                brightStep = (brightStep + 1) % BRIGHT.length;
                applyBrightness(activity);
                break;
            case 7: { // Google sign-in page in a WebView; redirect goes back to this clone
                try {
                    Context host = BlackBoxCore.getContext();
                    Intent i = new Intent(host, WebLoginActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra("rc_url", "https://accounts.google.com/ServiceLogin?service=mail&continue=https%3A%2F%2Fmyaccount.google.com%2F")
                            .putExtra("rc_user", userId);
                    host.startActivity(i);
                } catch (Throwable t) {
                    Log.e("RasClone", "google web login failed", t);
                }
                break;
            }
            case 8:
                showChatPanel(activity, fab);
                break;
            default:
                break;
        }
    }

    // ---------- chat panel ----------

    /** Our own writing panel. "flash on/off" runs a command; anything else is typed into the app's chat box. */
    private static void showChatPanel(final Activity activity, final View fab) {
        final int base = appColor(activity);
        final int fg = isLight(base) ? 0xFF222222 : Color.WHITE;

        android.widget.LinearLayout box = new android.widget.LinearLayout(activity);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(base | 0xFF000000);
        bg.setCornerRadius(dp(activity, 16));
        box.setBackground(bg);

        TextView hint = new TextView(activity);
        hint.setText("লিখুন। \"flash on\" / \"flash off\" লিখলে ফোনের ফ্ল্যাশ চলবে, বাকি লেখা অ্যাপের চ্যাটে বসবে।");
        hint.setTextColor(fg);
        hint.setTextSize(12);
        box.addView(hint);

        final android.widget.EditText input = new android.widget.EditText(activity);
        input.setTextColor(fg);
        input.setHintTextColor((fg & 0x00FFFFFF) | 0x88000000);
        input.setHint("এখানে লিখুন…");
        input.setMinLines(2);
        input.setMaxLines(6);
        box.addView(input);

        final AlertDialog dlg = new AlertDialog.Builder(activity).setView(box).create();
        android.widget.Button go = new android.widget.Button(activity);
        go.setText("পাঠান / চালান");
        go.setOnClickListener(v -> {
            String text = input.getText().toString().trim();
            if (text.isEmpty()) return;
            dlg.dismiss();
            runChatText(activity, text);
        });
        box.addView(go);
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        }
        input.requestFocus();
    }

    private static void runChatText(Activity activity, String text) {
        String t = text.toLowerCase(java.util.Locale.ROOT).trim();
        boolean on = t.equals("flash on") || t.equals("flashlight on") || t.equals("ফ্ল্যাশ অন") || t.equals("ফ্ল্যাশ চালু");
        boolean off = t.equals("flash off") || t.equals("flashlight off") || t.equals("ফ্ল্যাশ অফ") || t.equals("ফ্ল্যাশ বন্ধ");
        if (on || off) {
            setTorch(activity, on);
            return;
        }
        // ordinary text: put it into the chat box that has focus in the cloned app
        android.view.View focus = activity.getCurrentFocus();
        if (focus instanceof android.widget.EditText) {
            android.widget.EditText et = (android.widget.EditText) focus;
            et.append(text);
            return;
        }
        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("text", text));
        android.widget.Toast.makeText(activity,
                "চ্যাট বক্সে ট্যাপ করে ফোকাস দিন, লেখা কপি করা আছে — পেস্ট করুন",
                android.widget.Toast.LENGTH_LONG).show();
    }

    private static void setTorch(Activity activity, boolean on) {
        try {
            android.hardware.camera2.CameraManager cm = (android.hardware.camera2.CameraManager)
                    BlackBoxCore.getContext().getSystemService(Context.CAMERA_SERVICE);
            for (String id : cm.getCameraIdList()) {
                Boolean flash = cm.getCameraCharacteristics(id)
                        .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (flash != null && flash) {
                    cm.setTorchMode(id, on);
                    android.widget.Toast.makeText(activity, on ? "ফ্ল্যাশ চালু" : "ফ্ল্যাশ বন্ধ",
                            android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            android.widget.Toast.makeText(activity, "এই ফোনে ফ্ল্যাশ পাওয়া যায়নি", android.widget.Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Log.e("RasClone", "torch failed", t);
            android.widget.Toast.makeText(activity, "ফ্ল্যাশ চালানো গেল না", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private static void applyBrightness(Activity activity) {
        try {
            WindowManager.LayoutParams lp = activity.getWindow().getAttributes();
            lp.screenBrightness = BRIGHT[brightStep];
            activity.getWindow().setAttributes(lp);
        } catch (Throwable t) {
            Log.e("RasClone", "brightness failed", t);
        }
    }

    /** Asks the host side (ShortcutActivity) to (re)start a clone: it survives the clone being stopped. */
    private static void hostStart(String pkg, int userId, boolean restart) {
        try {
            Context host = BlackBoxCore.getContext();
            Intent i = new Intent(host, ShortcutActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(ShortcutActivity.EXTRA_PKG, pkg)
                    .putExtra(ShortcutActivity.EXTRA_USER, userId)
                    .putExtra(ShortcutActivity.EXTRA_RESTART, restart);
            host.startActivity(i);
        } catch (Throwable t) {
            Log.e("RasClone", "restart failed", t);
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
