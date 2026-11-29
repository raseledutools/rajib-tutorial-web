package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Library: running downloads (live progress bar + cancel) and saved videos (thumbnail, size, tap = offline play in the
 * native player, long-press / bin = delete).
 */
public class SavedActivity extends Activity {

    private static final int BG = 0xFF0F0F0F;
    private static final Pattern ID = Pattern.compile("\\[([A-Za-z0-9_-]{6,20})\\]\\.mp4$");

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<File> files = new ArrayList<>();
    private LinearLayout activeBox, savedBox;
    private TextView summary, empty;
    private String signature = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG); } catch (Exception ignored) { }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        setContentView(root);

        TextView top = new TextView(this);
        top.setText("←   Library");
        top.setTextColor(Color.WHITE);
        top.setTextSize(19);
        top.setTypeface(null, android.graphics.Typeface.BOLD);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(16), dp(36), dp(16), dp(10));
        top.setOnClickListener(v -> finish());
        root.addView(top, new LinearLayout.LayoutParams(-1, dp(88)));

        summary = new TextView(this);
        summary.setTextColor(0xFFAAAAAA);
        summary.setTextSize(13);
        summary.setPadding(dp(18), 0, dp(18), dp(8));
        root.addView(summary, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), 0, dp(12), dp(24));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        activeBox = new LinearLayout(this);
        activeBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(activeBox, new LinearLayout.LayoutParams(-1, -2));

        empty = new TextView(this);
        empty.setText("Nothing saved yet.\nOpen a video and tap ⬇ Save.");
        empty.setTextColor(0xFFAAAAAA);
        empty.setPadding(dp(6), dp(24), dp(6), dp(24));
        col.addView(empty, new LinearLayout.LayoutParams(-1, -2));

        savedBox = new LinearLayout(this);
        savedBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(savedBox, new LinearLayout.LayoutParams(-1, -2));
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private static String idOf(File f) {
        Matcher m = ID.matcher(f.getName());
        return m.find() ? m.group(1) : "";
    }

    private static String nameOf(File f) {
        String n = f.getName();
        int i = n.lastIndexOf(" [");
        return i > 0 ? n.substring(0, i) : n;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refreshActive();
            reloadSaved(false);
            ui.postDelayed(this, 800);
        }
    };

    @Override protected void onResume() {
        super.onResume();
        reloadSaved(true);
        ui.post(tick);
    }

    @Override protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tick);
    }

    /** the running downloads, with a live progress bar */
    private void refreshActive() {
        activeBox.removeAllViews();
        for (final String id : YtSaver.active()) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.VERTICAL);
            r.setPadding(dp(8), dp(8), dp(8), dp(8));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF1B1B1B);
            g.setCornerRadius(dp(10));
            r.setBackground(g);
            TextView t = new TextView(this);
            t.setText("⏳  " + YtSaver.titleOf(id));
            t.setTextColor(Color.WHITE);
            t.setTextSize(14);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            r.addView(t, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(100);
            pb.setProgress(Math.max(0, YtSaver.progress(id)));
            pb.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFFFF0000));
            pb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x44FFFFFF));
            line.addView(pb, new LinearLayout.LayoutParams(0, dp(6), 1f));
            TextView pct = new TextView(this);
            pct.setText(Math.max(0, YtSaver.progress(id)) + "%");
            pct.setTextColor(0xFFAAAAAA);
            pct.setTextSize(12);
            pct.setPadding(dp(8), 0, dp(8), 0);
            line.addView(pct, new LinearLayout.LayoutParams(-2, -2));
            TextView cancel = new TextView(this);
            cancel.setText("Cancel");
            cancel.setTextColor(0xFFFF5252);
            cancel.setTextSize(13);
            cancel.setPadding(dp(6), dp(6), dp(6), dp(6));
            cancel.setOnClickListener(v -> YtSaver.cancel(id));
            line.addView(cancel, new LinearLayout.LayoutParams(-2, -2));
            r.addView(line, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(8);
            activeBox.addView(r, lp);
        }
    }

    /** the finished videos (rebuilt only when the folder changed) */
    private void reloadSaved(boolean force) {
        File[] fs = YtSaver.dir(this).listFiles();
        List<File> now = new ArrayList<>();
        StringBuilder sig = new StringBuilder();
        if (fs != null) {
            for (File f : fs) {
                if (f.getName().endsWith(".mp4") && !f.getName().startsWith(".tmp_") && f.length() > 0) {
                    now.add(f);
                }
            }
        }
        Collections.sort(now, (a, c) -> Long.compare(c.lastModified(), a.lastModified()));
        long total = 0;
        for (File f : now) { sig.append(f.getName()).append(f.length()).append(';'); total += f.length(); }
        summary.setText(String.format(Locale.US, "%d video%s  •  %.1f MB used", now.size(), now.size() == 1 ? "" : "s", total / 1048576.0));
        empty.setVisibility(now.isEmpty() && YtSaver.active().isEmpty() ? View.VISIBLE : View.GONE);
        if (!force && sig.toString().equals(signature)) return;
        signature = sig.toString();
        files.clear();
        files.addAll(now);
        savedBox.removeAllViews();
        for (final File f : files) savedBox.addView(row(f));
    }

    private View row(final File f) {
        final String id = idOf(f);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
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
        r.addView(th, new LinearLayout.LayoutParams(dp(140), dp(79)));
        if (!id.isEmpty()) Thumbs.load(img, Thumbs.of(id));

        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(10), 0, dp(4), 0);
        TextView t1 = new TextView(this);
        t1.setText(nameOf(f));
        t1.setTextColor(Color.WHITE);
        t1.setTextSize(14);
        t1.setMaxLines(3);
        t1.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(t1, new LinearLayout.LayoutParams(-1, -2));
        TextView t2 = new TextView(this);
        t2.setText(String.format(Locale.US, "%.1f MB  •  offline", f.length() / 1048576.0));
        t2.setTextColor(0xFFAAAAAA);
        t2.setTextSize(12);
        t2.setPadding(0, dp(3), 0, 0);
        tx.addView(t2, new LinearLayout.LayoutParams(-1, -2));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView bin = new TextView(this);
        bin.setText("🗑");
        bin.setTextSize(18);
        bin.setGravity(Gravity.CENTER);
        bin.setOnClickListener(v -> confirmDelete(f));
        r.addView(bin, new LinearLayout.LayoutParams(dp(44), dp(44)));

        r.setOnClickListener(v -> { if (!id.isEmpty()) NativeWatchActivity.open(this, id, nameOf(f), 0); });
        r.setOnLongClickListener(v -> { confirmDelete(f); return true; });
        return r;
    }

    private void confirmDelete(final File f) {
        new AlertDialog.Builder(this)
            .setTitle("Delete this video?")
            .setMessage(nameOf(f))
            .setPositiveButton("Delete", (d, w) -> {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
                reloadSaved(true);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }
}
