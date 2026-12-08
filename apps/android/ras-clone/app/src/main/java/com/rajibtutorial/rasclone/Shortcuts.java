package com.rajibtutorial.rasclone;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.widget.Toast;

import java.util.Collections;

/** One home-screen icon per clone: the app's own icon with the copy number on it. */
final class Shortcuts {

    private Shortcuts() {
    }

    private static String id(String pkg, int userId) {
        return pkg + "#" + userId;
    }

    static void pin(Context c, String pkg, String appName, Drawable appIcon, int userId) {
        ShortcutManager sm = Build.VERSION.SDK_INT >= 26 ? c.getSystemService(ShortcutManager.class) : null;
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(c, "এই ফোনের হোম স্ক্রিনে শর্টকাট যোগ করা যায় না", Toast.LENGTH_LONG).show();
            return;
        }
        int number = userId + 1;
        Intent open = new Intent(c, ShortcutActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .putExtra(ShortcutActivity.EXTRA_PKG, pkg)
                .putExtra(ShortcutActivity.EXTRA_USER, userId);
        try {
            ShortcutInfo info = new ShortcutInfo.Builder(c, id(pkg, userId))
                    .setShortLabel(appName + " " + number)
                    .setIcon(Icon.createWithBitmap(badge(appIcon, number)))
                    .setIntent(open)
                    .build();
            sm.enableShortcuts(Collections.singletonList(info.getId()));
            sm.requestPinShortcut(info, null);
        } catch (Exception e) {
            Toast.makeText(c, "শর্টকাট হয়নি: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** a deleted clone's icon must stop opening */
    static void disable(Context c, String pkg, int userId) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            c.getSystemService(ShortcutManager.class)
                    .disableShortcuts(Collections.singletonList(id(pkg, userId)), "এই কপি মুছে ফেলা হয়েছে");
        } catch (Exception ignored) {
            // no icon was ever added for this copy
        }
    }

    private static Bitmap badge(Drawable appIcon, int number) {
        int size = 192;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        if (appIcon != null) {
            Drawable icon = appIcon.getConstantState() != null
                    ? appIcon.getConstantState().newDrawable().mutate() : appIcon;
            icon.setBounds(0, 0, size, size);
            icon.draw(canvas);
        }
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFF1565C0);
        canvas.drawCircle(size - 42, size - 42, 40, paint);
        paint.setColor(0xFFFFFFFF);
        paint.setTextSize(52);
        paint.setFakeBoldText(true);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(String.valueOf(number), size - 42, size - 24, paint);
        return bmp;
    }
}
