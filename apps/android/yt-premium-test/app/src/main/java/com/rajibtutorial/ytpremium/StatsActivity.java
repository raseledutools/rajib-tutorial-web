package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/** Weekly watch-time report (bars for the last 7 days). */
public class StatsActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().setStatusBarColor(Ui.BG); getWindow().setNavigationBarColor(Ui.BG); } catch (Exception ignored) { }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);
        root.addView(Ui.topBar(this, "Watch time"), new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(4), 0, dp(4), dp(30));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        long[] s = new long[7];
        long total = 0, max = 1;
        for (int i = 0; i < 7; i++) {
            s[i] = Guardian.seconds(this, Guardian.day(6 - i));
            total += s[i];
            max = Math.max(max, s[i]);
        }
        int lim = getSharedPreferences("ytp", MODE_PRIVATE).getInt("limitMin", 0);
        long today = s[6];

        LinearLayout sum = card(col);
        sum.addView(text("এই সপ্তাহে মোট", 13, 0xFFAAAAAA, false));
        sum.addView(text(Guardian.fmtSec(total), 30, Color.WHITE, true));
        sum.addView(text("প্রতিদিন গড়ে " + Guardian.fmtSec(total / 7) + "   ·   আজ " + Guardian.fmtSec(today)
            + (lim > 0 ? "  (সীমা " + lim + " মিনিট)" : ""), 13, 0xFF4CD964, false));

        LinearLayout chart = card(col);
        LinearLayout bars = new LinearLayout(this);
        bars.setOrientation(LinearLayout.HORIZONTAL);
        bars.setGravity(Gravity.BOTTOM);
        chart.addView(bars, new LinearLayout.LayoutParams(-1, dp(190)));
        SimpleDateFormat f = new SimpleDateFormat("EEE", Locale.getDefault());
        for (int i = 0; i < 7; i++) {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DAY_OF_YEAR, -(6 - i));
            LinearLayout colm = new LinearLayout(this);
            colm.setOrientation(LinearLayout.VERTICAL);
            colm.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            TextView v = text(s[i] == 0 ? "" : Guardian.fmtSec(s[i]), 10, 0xFFAAAAAA, false);
            v.setGravity(Gravity.CENTER);
            colm.addView(v, new LinearLayout.LayoutParams(-1, -2));
            View bar = new View(this);
            bar.setBackground(Ui.round(this, i == 6 ? Ui.ACCENT : 0xFF3A3A3A, 6));
            int h = Math.max(dp(4), (int) (dp(120) * (s[i] / (double) max)));
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(22), h);
            bl.topMargin = dp(4);
            colm.addView(bar, bl);
            TextView d = text(f.format(c.getTime()), 11, i == 6 ? Color.WHITE : 0xFF8A8A8A, i == 6);
            d.setGravity(Gravity.CENTER);
            d.setPadding(0, dp(6), 0, 0);
            colm.addView(d, new LinearLayout.LayoutParams(-1, -2));
            bars.addView(colm, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        TextView note = text("শুধু অ্যাপের ভেতরে ভিডিও চলার সময় গোনা হয়। সীমা বদলাতে Settings → Daily watch limit।", 12, 0xFF777777, false);
        note.setPadding(dp(18), dp(14), dp(18), 0);
        col.addView(note, new LinearLayout.LayoutParams(-1, -2));
    }

    private int dp(int v) { return Ui.dp(this, v); }

    private LinearLayout card(LinearLayout col) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(dp(18), dp(16), dp(18), dp(16));
        r.setBackground(Ui.round(this, Ui.CARD, 18));
        col.addView(r, Ui.cardLp(this));
        return r;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }
}
