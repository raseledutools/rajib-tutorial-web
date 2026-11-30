package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Outline;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared look for the native screens: dark cards, rounded buttons, round back button. */
final class Ui {
    private Ui() {}

    static int BG = 0xFF0F0F0F, CARD = 0xFF1A1A1A, CARD2 = 0xFF222222;
    static final int ACCENT = 0xFFFF3B3B;

    /** AMOLED switch (Settings → Look): pure black screens; applied when the app starts */
    static void applyTheme(android.content.Context c) {
        boolean amoled = c.getSharedPreferences("ytp", android.content.Context.MODE_PRIVATE).getBoolean("amoled", false);
        BG = amoled ? 0xFF000000 : 0xFF0F0F0F;
        CARD = amoled ? 0xFF0C0C0C : 0xFF1A1A1A;
        CARD2 = amoled ? 0xFF161616 : 0xFF222222;
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    /** subtle press feedback (shrinks a little while pressed) */
    static void press(View v) {
        v.setClickable(true);
        v.setOnTouchListener((x, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) x.animate().scaleX(0.98f).scaleY(0.98f).alpha(0.85f).setDuration(80).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) x.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(120).start();
            return false;
        });
    }

    /** layout params for a full-width card with side margins */
    static LinearLayout.LayoutParams cardLp(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(c, 12), dp(c, 4), dp(c, 12), dp(c, 4));
        return lp;
    }

    /** layout params for a list item (margins top/bottom only; the list already has side padding) */
    static LinearLayout.LayoutParams itemLp(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(c, 4), 0, dp(c, 4));
        return lp;
    }

    /** full-width bottom action button layout params */
    static LinearLayout.LayoutParams bottomBtnLp(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(c, 52));
        lp.setMargins(dp(c, 14), dp(c, 6), dp(c, 14), dp(c, 14));
        return lp;
    }

    /** rounded picture: the image from url when there is one, else a coloured tile with the first letter (shows while loading / offline too) */
    static View thumb(Context c, int wDp, int hDp, final float radiusDp, String name, String url) {
        final Context ctx = c;
        FrameLayout f = new FrameLayout(c);
        int w = dp(c, wDp), h = dp(c, hDp);
        TextView t = new TextView(c);
        t.setText((name == null || name.trim().isEmpty()) ? "?" : name.trim().substring(0, 1).toUpperCase());
        t.setTextColor(Color.WHITE);
        t.setTextSize(Math.min(wDp, hDp) * 0.38f);
        t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(c, 0xFF3A3A3A, radiusDp));
        f.addView(t, new FrameLayout.LayoutParams(w, h));
        if (url != null && !url.isEmpty()) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(ctx, radiusDp)); }
            });
            f.addView(iv, new FrameLayout.LayoutParams(w, h));
            Thumbs.load(iv, url);
        }
        return f;
    }

    /** round profile picture */
    static View avatar(Context c, int sizeDp, String name, String url) {
        return thumb(c, sizeDp, sizeDp, sizeDp / 2f, name, url);
    }

    /** sets the text and colours a trailing "ON" green / "OFF" grey / "OK" green */
    static void state(TextView t, String text) {
        SpannableString s = new SpannableString(text);
        String[] keys = {": ON", ": OFF", ": OK", ": Native", ": WebView"};
        int[] cols = {0xFF4CD964, 0xFF8A8A8A, 0xFF4CD964, 0xFF4CD964, 0xFFFFB74D};
        for (int i = 0; i < keys.length; i++) {
            int p = text.lastIndexOf(keys[i]);
            if (p >= 0) {
                s.setSpan(new ForegroundColorSpan(cols[i]), p + 2, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                s.setSpan(new StyleSpan(Typeface.BOLD), p + 2, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                break;
            }
        }
        t.setText(s);
    }

    /** top app bar: round back button + title */
    static View topBar(final Activity a, String title) {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(BG);
        bar.setPadding(dp(a, 12), dp(a, 34), dp(a, 16), dp(a, 10));
        TextView back = new TextView(a);
        back.setText("←");
        back.setTextColor(Color.WHITE);
        back.setTextSize(20);
        back.setGravity(Gravity.CENTER);
        back.setBackground(round(a, CARD2, 20));
        back.setOnClickListener(v -> a.finish());
        press(back);
        bar.addView(back, new LinearLayout.LayoutParams(dp(a, 40), dp(a, 40)));
        TextView t = new TextView(a);
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(20);
        t.setTypeface(null, Typeface.BOLD);
        t.setSingleLine(true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = dp(a, 14);
        bar.addView(t, tl);
        return bar;
    }
}
