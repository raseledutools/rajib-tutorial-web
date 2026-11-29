package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared look for the native screens: dark cards, rounded buttons, round back button. */
final class Ui {
    private Ui() {}

    static final int BG = 0xFF0F0F0F, CARD = 0xFF1A1A1A, CARD2 = 0xFF222222, ACCENT = 0xFFFF3B3B;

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
