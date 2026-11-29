package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/** Watch history: "continue watching" with a red progress bar under each thumbnail. Tap = resume, long-press = remove. */
public class HistoryActivity extends Activity {

    private static final int BG = 0xFF0F0F0F;
    private LinearLayout list;
    private TextView empty;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG); } catch (Exception ignored) { }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        setContentView(root);

        TextView top = new TextView(this);
        top.setText("←   Watch history");
        top.setTextColor(Color.WHITE);
        top.setTextSize(19);
        top.setTypeface(null, android.graphics.Typeface.BOLD);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(16), dp(36), dp(16), dp(10));
        top.setOnClickListener(v -> finish());
        root.addView(top, new LinearLayout.LayoutParams(-1, dp(88)));

        empty = new TextView(this);
        empty.setText("Nothing watched yet.\nVideos you play show up here.");
        empty.setTextColor(0xFFAAAAAA);
        empty.setPadding(dp(18), dp(24), dp(18), dp(24));
        root.addView(empty, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), 0, dp(12), dp(24));
        sv.addView(list, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    @Override protected void onResume() {
        super.onResume();
        reload();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private static String fmt(long ms) {
        long s = Math.max(0, ms / 1000), h = s / 3600, m = (s % 3600) / 60, ss = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, ss) : String.format(Locale.US, "%d:%02d", m, ss);
    }

    private void reload() {
        list.removeAllViews();
        List<History.Item> items = History.all(this);
        empty.setVisibility(items.isEmpty() ? android.view.View.VISIBLE : android.view.View.GONE);
        for (final History.Item it : items) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setPadding(0, dp(7), 0, dp(7));

            FrameLayout th = new FrameLayout(this);
            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF222222);
            g.setCornerRadius(dp(8));
            img.setBackground(g);
            img.setClipToOutline(true);
            th.addView(img, new FrameLayout.LayoutParams(-1, -1));
            if (it.dur > 0) {
                TextView t = new TextView(this);
                t.setText(fmt(it.dur));
                t.setTextColor(Color.WHITE);
                t.setTextSize(11);
                GradientDrawable tg = new GradientDrawable();
                tg.setColor(0xCC000000);
                tg.setCornerRadius(dp(4));
                t.setBackground(tg);
                t.setPadding(dp(4), dp(1), dp(4), dp(1));
                FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
                tp.setMargins(0, 0, dp(4), dp(7));
                th.addView(t, tp);
                if (it.pos > 0) {
                    ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                    pb.setMax(1000);
                    pb.setProgress((int) Math.min(1000, it.pos * 1000 / it.dur));
                    pb.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFFFF0000));
                    pb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x66FFFFFF));
                    th.addView(pb, new FrameLayout.LayoutParams(-1, dp(3), Gravity.BOTTOM));
                }
            }
            r.addView(th, new LinearLayout.LayoutParams(dp(160), dp(90)));
            Thumbs.load(img, Thumbs.of(it.id));

            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(dp(10), 0, 0, 0);
            TextView t1 = new TextView(this);
            t1.setText(it.title.isEmpty() ? it.id : it.title);
            t1.setTextColor(Color.WHITE);
            t1.setTextSize(14);
            t1.setMaxLines(3);
            t1.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(t1, new LinearLayout.LayoutParams(-1, -2));
            TextView t2 = new TextView(this);
            t2.setText(it.pos > 0 ? "Resume at " + fmt(it.pos) : "Watched");
            t2.setTextColor(0xFFAAAAAA);
            t2.setTextSize(12);
            t2.setPadding(0, dp(3), 0, 0);
            tx.addView(t2, new LinearLayout.LayoutParams(-1, -2));
            r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));

            r.setOnClickListener(v -> NativeWatchActivity.open(this, it.id, it.title, it.pos));
            r.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this).setTitle("Remove from history?").setMessage(it.title)
                    .setPositiveButton("Remove", (d, w) -> { History.remove(this, it.id); reload(); })
                    .setNegativeButton("Cancel", null).show();
                return true;
            });
            list.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
    }
}
