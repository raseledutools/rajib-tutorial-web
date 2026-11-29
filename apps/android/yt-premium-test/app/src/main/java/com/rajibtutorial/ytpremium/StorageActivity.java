package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Storage manager: how much the Library uses, the biggest files first, tick and delete in one tap. */
public class StorageActivity extends Activity {

    private static final int BG = 0xFF0F0F0F;
    private TextView head, delBtn, watchedBtn;
    private LinearLayout list;
    private final Set<String> picked = new HashSet<>();
    private List<Lib.Item> items = new ArrayList<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG); } catch (Exception ignored) { }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        setContentView(root);

        TextView top = new TextView(this);
        top.setText("←   Storage");
        top.setTextColor(Color.WHITE);
        top.setTextSize(19);
        top.setTypeface(null, android.graphics.Typeface.BOLD);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(16), dp(36), dp(16), dp(10));
        top.setOnClickListener(v -> finish());
        root.addView(top, new LinearLayout.LayoutParams(-1, dp(88)));

        head = new TextView(this);
        head.setTextColor(0xFFDDDDDD);
        head.setTextSize(14);
        head.setPadding(dp(18), dp(4), dp(18), dp(8));
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        watchedBtn = new TextView(this);
        watchedBtn.setTextColor(0xFF4FC3F7);
        watchedBtn.setTextSize(14);
        watchedBtn.setPadding(dp(18), dp(6), dp(18), dp(10));
        root.addView(watchedBtn, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(8), 0, dp(8), dp(16));
        sv.addView(list, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        delBtn = new TextView(this);
        delBtn.setTextColor(Color.WHITE);
        delBtn.setTextSize(15);
        delBtn.setGravity(Gravity.CENTER);
        delBtn.setBackgroundColor(0xFFB71C1C);
        delBtn.setOnClickListener(v -> confirmDelete());
        root.addView(delBtn, new LinearLayout.LayoutParams(-1, dp(52)));
    }

    @Override protected void onResume() {
        super.onResume();
        reload();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private static String fmt(long b) {
        if (b >= 1073741824L) return String.format(Locale.US, "%.2f GB", b / 1073741824.0);
        return String.format(Locale.US, "%.1f MB", b / 1048576.0);
    }

    private void reload() {
        items = Lib.scan(this);
        Collections.sort(items, (a, c) -> Long.compare(c.size, a.size));
        long used = 0;
        for (Lib.Item it : items) used += it.size;
        File dir = YtSaver.dir(this);
        head.setText("Library: " + fmt(used) + "  (" + items.size() + " item" + (items.size() == 1 ? "" : "s") + ")\nFree on this phone: "
            + fmt(dir.getUsableSpace()) + " of " + fmt(dir.getTotalSpace()));

        final List<Lib.Item> watched = AutoClean.watchedItems(this);
        long wb = 0;
        for (Lib.Item it : watched) wb += it.size;
        final long wbytes = wb;
        watchedBtn.setText(watched.isEmpty() ? "No watched videos to clean" : "🧹  Delete " + watched.size() + " watched (" + fmt(wb) + ")");
        watchedBtn.setOnClickListener(v -> {
            if (watched.isEmpty()) return;
            new AlertDialog.Builder(this).setTitle("Delete watched videos?")
                .setMessage(watched.size() + " video(s) you watched to the end, " + fmt(wbytes) + ".")
                .setPositiveButton("Delete", (d, w) -> { for (Lib.Item it : watched) remove(it); picked.clear(); reload(); })
                .setNegativeButton("Cancel", null).show();
        });

        Set<String> alive = new HashSet<>();
        list.removeAllViews();
        int n = 0;
        for (final Lib.Item it : items) {
            if (n++ >= 60) break;
            alive.add(it.file.getPath());
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(6), dp(4), dp(6), dp(4));
            final CheckBox cb = new CheckBox(this);
            cb.setChecked(picked.contains(it.file.getPath()));
            cb.setOnCheckedChangeListener((v, on) -> { if (on) picked.add(it.file.getPath()); else picked.remove(it.file.getPath()); refreshBar(); });
            r.addView(cb, new LinearLayout.LayoutParams(-2, -2));
            LinearLayout tx = new LinearLayout(this);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView t1 = new TextView(this);
            t1.setText((it.audio ? "🎵 " : "") + it.name);
            t1.setTextColor(Color.WHITE);
            t1.setTextSize(14);
            t1.setMaxLines(2);
            t1.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(t1, new LinearLayout.LayoutParams(-1, -2));
            TextView t2 = new TextView(this);
            t2.setText(fmt(it.size) + (it.folder != null ? "  •  📁 " + it.folder : ""));
            t2.setTextColor(0xFFAAAAAA);
            t2.setTextSize(12);
            tx.addView(t2, new LinearLayout.LayoutParams(-1, -2));
            r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
            r.setOnClickListener(v -> cb.toggle());
            list.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
        picked.retainAll(alive);
        if (items.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("Nothing saved yet.");
            e.setTextColor(0xFFAAAAAA);
            e.setPadding(dp(14), dp(20), dp(14), dp(20));
            list.addView(e);
        } else if (items.size() > 60) {
            TextView e = new TextView(this);
            e.setText("Showing the 60 biggest of " + items.size() + ".");
            e.setTextColor(0xFF888888);
            e.setTextSize(12);
            e.setPadding(dp(14), dp(10), dp(14), dp(10));
            list.addView(e);
        }
        refreshBar();
    }

    private long pickedBytes() {
        long s = 0;
        for (Lib.Item it : items) if (picked.contains(it.file.getPath())) s += it.size;
        return s;
    }

    private void refreshBar() {
        delBtn.setText(picked.isEmpty() ? "Tick videos to delete them" : "Delete " + picked.size() + " selected  (" + fmt(pickedBytes()) + ")");
        delBtn.setAlpha(picked.isEmpty() ? 0.45f : 1f);
    }

    private void remove(Lib.Item it) {
        if (it.file.delete()) {
            Lib.setTags(this, it.key(), "");
            if (!it.id.isEmpty()) History.unmarkWatched(this, it.id);
        }
    }

    private void confirmDelete() {
        if (picked.isEmpty()) return;
        final long bytes = pickedBytes();
        new AlertDialog.Builder(this).setTitle("Delete " + picked.size() + " item(s)?")
            .setMessage("This frees " + fmt(bytes) + ". It cannot be undone.")
            .setPositiveButton("Delete", (d, w) -> {
                for (Lib.Item it : new ArrayList<>(items)) if (picked.contains(it.file.getPath())) remove(it);
                picked.clear();
                Toast.makeText(this, "Freed " + fmt(bytes), Toast.LENGTH_SHORT).show();
                reload();
            })
            .setNegativeButton("Cancel", null).show();
    }
}
