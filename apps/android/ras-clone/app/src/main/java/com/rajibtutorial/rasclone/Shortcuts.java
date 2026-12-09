package com.rajibtutorial.rasclone;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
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

    /** Home-screen icon for a saved website: its real icon (from the cache), else a letter tile. */
    static void pinSite(final Context ctx, final SiteStore.Site s) {
        final Context app = ctx.getApplicationContext();
        IconCache.async(() -> {
            Bitmap b = IconCache.resolve(app, s, false);
            if (b == null) b = IconCache.letter(s.name, SiteStore.hostOf(s.url));
            final Bitmap fin = b;
            new Handler(Looper.getMainLooper()).post(() -> requestPinSite(app, s, fin));
        });
    }

    private static ShortcutInfo siteInfo(Context c, SiteStore.Site s, Bitmap icon) {
        return new ShortcutInfo.Builder(c, "site#" + s.id)
                .setShortLabel(s.name)
                .setLongLabel(s.name)
                .setIcon(Icon.createWithAdaptiveBitmap(adaptive(icon)))
                .setIntent(SiteActivity.intentFor(c, s))
                .build();
    }

    private static boolean isPinned(ShortcutManager sm, String id) {
        for (ShortcutInfo p : sm.getPinnedShortcuts()) {
            if (p.getId().equals(id)) return true;
        }
        return false;
    }

    private static void requestPinSite(Context c, SiteStore.Site s, Bitmap icon) {
        if (Build.VERSION.SDK_INT < 26) {
            // old launchers: the classic install-shortcut broadcast
            try {
                Intent add = new Intent("com.android.launcher.action.INSTALL_SHORTCUT");
                add.putExtra(Intent.EXTRA_SHORTCUT_INTENT, SiteActivity.intentFor(c, s));
                add.putExtra(Intent.EXTRA_SHORTCUT_NAME, s.name);
                add.putExtra(Intent.EXTRA_SHORTCUT_ICON, icon);
                add.putExtra("duplicate", false);
                c.sendBroadcast(add);
                Toast.makeText(c, s.name + " এর আইকন হোম স্ক্রিনে যোগ হয়েছে", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(c, "শর্টকাট হয়নি: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
            return;
        }
        ShortcutManager sm = c.getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(c, "এই ফোনের হোম স্ক্রিনে শর্টকাট যোগ করা যায় না", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            ShortcutInfo info = siteInfo(c, s, icon);
            if (isPinned(sm, info.getId())) {
                sm.enableShortcuts(Collections.singletonList(info.getId()));
                sm.updateShortcuts(Collections.singletonList(info));
                Toast.makeText(c, s.name + " এর আইকন আগে থেকেই হোম স্ক্রিনে আছে", Toast.LENGTH_SHORT).show();
                return;
            }
            sm.requestPinShortcut(info, null);
        } catch (Exception e) {
            Toast.makeText(c, "শর্টকাট হয়নি: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** A renamed site: its home-screen icon follows the new name. */
    static void updateSite(Context ctx, final SiteStore.Site s) {
        if (Build.VERSION.SDK_INT < 26 || s == null) return;
        final Context app = ctx.getApplicationContext();
        IconCache.async(() -> {
            try {
                ShortcutManager sm = app.getSystemService(ShortcutManager.class);
                if (sm == null || !isPinned(sm, "site#" + s.id)) return;
                Bitmap b = IconCache.resolve(app, s, false);
                if (b == null) b = IconCache.letter(s.name, SiteStore.hostOf(s.url));
                sm.updateShortcuts(Collections.singletonList(siteInfo(app, s, b)));
            } catch (Exception ignored) {
                // no icon was ever added for this site
            }
        });
    }

    /** A deleted site's home-screen icon stops opening. */
    static void disableSite(Context c, String siteId) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            c.getSystemService(ShortcutManager.class)
                    .disableShortcuts(Collections.singletonList("site#" + siteId), "এই সাইট মুছে ফেলা হয়েছে");
        } catch (Exception ignored) {
            // no icon was ever added for this site
        }
    }

    /** Icon in the safe zone of an adaptive icon, so every launcher shape (circle, squircle...) fits it. */
    private static Bitmap adaptive(Bitmap icon) {
        int size = 432;
        int inner = 288;
        int off = (size - inner) / 2;
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        int bg = icon.getPixel(icon.getWidth() / 2, 3);
        if (Color.alpha(bg) < 255) bg = Color.WHITE;
        canvas.drawColor(bg);
        canvas.drawBitmap(icon, null, new Rect(off, off, off + inner, off + inner), new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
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
