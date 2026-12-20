package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.widget.Toast;

/** Home-screen shortcuts: YouTube and Facebook each get their own icon, so they open like separate apps. */
final class Shortcuts {
    private Shortcuts() { }

    static void pin(Activity a, boolean facebook) {
        if (Build.VERSION.SDK_INT < 26) {
            Toast.makeText(a, "Home screen shortcut needs Android 8 or newer", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            ShortcutManager sm = a.getSystemService(ShortcutManager.class);
            if (sm == null || !sm.isRequestPinShortcutSupported()) {
                Toast.makeText(a, "This launcher does not support pinned shortcuts", Toast.LENGTH_LONG).show();
                return;
            }
            Intent i;
            if (facebook) {
                i = new Intent(a, FacebookActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            } else {
                i = new Intent(a, MainActivity.class);
                i.putExtra("ytp_open", "yt");                    // opens YouTube even when Facebook mode was the last choice
            }
            i.setAction(Intent.ACTION_MAIN);
            String label = facebook ? "Facebook" : "YouTube";
            ShortcutInfo info = new ShortcutInfo.Builder(a, facebook ? "ytp_facebook" : "ytp_youtube")
                .setShortLabel(label)
                .setLongLabel(label + " (YT Premium)")
                .setIcon(icon(facebook))
                .setIntent(i)
                .build();
            sm.requestPinShortcut(info, null);
            Toast.makeText(a, "Confirm \"" + label + "\" on the home screen popup", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(a, "Could not add the shortcut", Toast.LENGTH_LONG).show();
        }
    }

    private static Icon icon(boolean facebook) {
        int n = 432;                                             // adaptive icon canvas: the launcher masks it, the picture stays in the middle
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (facebook) {
            c.drawColor(0xFF1877F2);
            p.setColor(Color.WHITE);
            p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(330);
            float y = n / 2f - (p.ascent() + p.descent()) / 2f + 24;
            c.drawText("f", n / 2f + 14, y, p);
        } else {
            c.drawColor(Color.WHITE);
            p.setColor(0xFFFF0000);
            c.drawRoundRect(new RectF(n / 2f - 120, n / 2f - 84, n / 2f + 120, n / 2f + 84), 52, 52, p);
            p.setColor(Color.WHITE);
            Path t = new Path();
            t.moveTo(n / 2f - 30, n / 2f - 46);
            t.lineTo(n / 2f - 30, n / 2f + 46);
            t.lineTo(n / 2f + 56, n / 2f);
            t.close();
            c.drawPath(t, p);
        }
        return Icon.createWithAdaptiveBitmap(b);
    }
}
