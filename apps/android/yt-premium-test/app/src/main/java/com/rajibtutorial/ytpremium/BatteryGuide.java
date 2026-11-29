package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.Toast;

/**
 * One-time guided prompt (first launch) that asks the user to exempt the app from battery optimisation.
 * Without it Doze / OEM task killers delay the update notification and stop background play.
 *
 * Step 1: explain why, then open the system "Allow" dialog.
 * Step 2 (only if step 1 did not grant it, shown once): open the app's own Settings page, where
 *         Battery -> "Unrestricted" / "No restrictions" (and Autostart on some phones) can be set.
 */
final class BatteryGuide {
    private BatteryGuide() {}

    private static final String PREF = "ytp", K_ASKED = "battGuideAsked", K_STEP2 = "battGuideStep2";

    static boolean isFree(Context c) {
        if (Build.VERSION.SDK_INT < 23) return true;
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm == null || pm.isIgnoringBatteryOptimizations(c.getPackageName());
    }

    /** Call from the main screen once it is up. Shows at most one dialog, and each step only once ever. */
    static void maybeShow(final Activity a) {
        if (a == null || a.isFinishing() || isFree(a)) return;
        SharedPreferences sp = a.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (!sp.getBoolean(K_ASKED, false)) {
            sp.edit().putBoolean(K_ASKED, true).apply();
            new AlertDialog.Builder(a)
                .setTitle("Keep updates and background play reliable")
                .setMessage("Android may put this app to sleep to save battery. Then:\n\n"
                    + "• the “new version” notification can arrive late or never\n"
                    + "• music / video can stop when the screen is off\n\n"
                    + "Tap Allow, then choose “Allow” on the next screen. It uses almost no extra battery.")
                .setPositiveButton("Allow", (d, w) -> request(a))
                .setNegativeButton("Not now", null)
                .show();
        } else if (!sp.getBoolean(K_STEP2, false)) {
            sp.edit().putBoolean(K_STEP2, true).apply();
            new AlertDialog.Builder(a)
                .setTitle("One more step")
                .setMessage("Battery optimisation is still on for this app.\n\n"
                    + "Open App info → Battery and choose “Unrestricted” (or “No restrictions”). "
                    + "On Xiaomi / Oppo / Vivo / Samsung phones also turn on “Autostart” / “Allow background activity”.")
                .setPositiveButton("Open App info", (d, w) -> openAppInfo(a))
                .setNegativeButton("Later", null)
                .show();
        }
    }

    /** system "ignore battery optimisations" dialog (falls back to the list screen) */
    static void request(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + c.getPackageName()));
            if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Exception e) {
            try {
                Intent i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
            } catch (Exception ignored) {
                Toast.makeText(c, "Open Settings → Apps → this app → Battery → Unrestricted", Toast.LENGTH_LONG).show();
            }
        }
    }

    static void openAppInfo(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.getPackageName()));
            if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Exception ignored) { }
    }
}
