package com.rajibtutorial;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;

/** Glassmorphism window backdrop: green-blue status bar strip over a soft frosted gradient. */
final class Glass extends Drawable {
    static final int GREEN = 0xFF0E8A55, BLUE = 0xFF1E5BC6, ORANGE = 0xFFF5A623;
    private final boolean dark;
    private final int statusH;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

    Glass(Context c, boolean dark) {
        this.dark = dark;
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        // a little extra is harmless: the app header covers it
        statusH = id > 0 ? c.getResources().getDimensionPixelSize(id) : Ui.dp(c, 24);
    }

    static GradientDrawable bar() {
        return new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{GREEN, BLUE});
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float w = b.width(), h = b.height();
        p.setShader(new LinearGradient(0, 0, w, h, dark
                ? new int[]{0xFF101C1A, 0xFF141826, 0xFF1D1620}
                : new int[]{0xFFE9F6F0, 0xFFF4F5FA, 0xFFEAF1FC}, null, Shader.TileMode.CLAMP));
        c.drawRect(b, p);
        blob(c, 0, h * .18f, w * .8f, dark ? 0x3322C55E : 0x4D7FE3B5);
        blob(c, w, h * .42f, w * .85f, dark ? 0x333B82F6 : 0x4D93C5FD);
        blob(c, w * .1f, h * .80f, w * .8f, dark ? 0x26A78BFA : 0x40C4B5FD);
        blob(c, w, h * .95f, w * .7f, dark ? 0x22F59E0B : 0x40FFD09A);
        p.setShader(new LinearGradient(0, 0, w, 0, GREEN, BLUE, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, statusH, p);
    }

    private void blob(Canvas c, float x, float y, float r, int color) {
        p.setShader(new RadialGradient(x, y, r, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
    }

    /** Removes the flat page colour of a screen (top few levels only) so the backdrop shows through. */
    static void clear(View v, int depth) {
        Drawable d = v.getBackground();
        if (d instanceof ColorDrawable) {
            int col = ((ColorDrawable) d).getColor();
            if (col == Ui.BG || col == Ui.PAGE || col == W.BG) v.setBackground(null);
        }
        if (depth > 0 && v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) clear(g.getChildAt(i), depth - 1);
        }
    }

    /** System navigation bar follows the phone's theme: black when the system is dark, white when light. */
    static void navBar(final android.view.Window w) {
        w.getDecorView().post(() -> {            // runs after the caller has set its own bar flags
            boolean night = (android.content.res.Resources.getSystem().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            boolean light = !night && android.os.Build.VERSION.SDK_INT >= 26;
            w.setNavigationBarColor(light ? 0xFFFFFFFF : 0xFF000000);
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                int f = w.getDecorView().getSystemUiVisibility();
                w.getDecorView().setSystemUiVisibility(light
                        ? f | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                        : f & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            }
        });
    }

    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
