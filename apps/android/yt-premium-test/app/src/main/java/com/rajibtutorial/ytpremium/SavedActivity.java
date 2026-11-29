package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Library: the download queue (live progress, pause / resume / cancel, Wi-Fi only) and the saved videos and songs,
 * sorted into folders and tags (filter chips on top). Tap = offline play in the native player, ⋮ = move / tags / delete.
 */
public class SavedActivity extends Activity {

    private static final int BG = 0xFF0F0F0F;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Lib.Item> all = new ArrayList<>();
    private LinearLayout activeBox, savedBox, chipBar;
    private TextView summary, empty;
    private String signature = "";
    private String query = "";
    private String filter = "all";            // all | video | audio | f:<folder> | t:<tag>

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
        summary.setPadding(dp(18), 0, dp(18), dp(4));
        summary.setOnClickListener(v -> startActivity(new android.content.Intent(this, StorageActivity.class)));
        root.addView(summary, new LinearLayout.LayoutParams(-1, -2));

        // Wi-Fi only (same setting as in Settings)
        LinearLayout wifi = new LinearLayout(this);
        wifi.setOrientation(LinearLayout.HORIZONTAL);
        wifi.setGravity(Gravity.CENTER_VERTICAL);
        wifi.setPadding(dp(18), dp(2), dp(18), dp(2));
        TextView wt = new TextView(this);
        wt.setText("📶  Download only on Wi-Fi");
        wt.setTextColor(Color.WHITE);
        wt.setTextSize(14);
        wifi.addView(wt, new LinearLayout.LayoutParams(0, -2, 1f));
        final SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        final Switch sw = new Switch(this);
        sw.setChecked(sp.getBoolean("wifiOnly", false));
        sw.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean("wifiOnly", on).apply();
            YtSaver.pump();
        });
        wifi.addView(sw, new LinearLayout.LayoutParams(-2, -2));
        wifi.setOnClickListener(v -> sw.toggle());
        root.addView(wifi, new LinearLayout.LayoutParams(-1, -2));

        // filter chips: All / Videos / Audio / folders / tags
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chipBar = new LinearLayout(this);
        chipBar.setOrientation(LinearLayout.HORIZONTAL);
        chipBar.setPadding(dp(12), dp(6), dp(12), dp(6));
        hs.addView(chipBar, new HorizontalScrollView.LayoutParams(-2, -2));
        root.addView(hs, new LinearLayout.LayoutParams(-1, -2));

        // search: name, folder or tag
        final EditText search = new EditText(this);
        search.setHint("🔍  Search saved videos");
        search.setHintTextColor(0xFF888888);
        search.setTextColor(Color.WHITE);
        search.setTextSize(14);
        search.setSingleLine(true);
        search.setPadding(dp(18), dp(8), dp(18), dp(8));
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b2, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b2, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) { query = e.toString().trim().toLowerCase(Locale.ROOT); reloadSaved(true); }
        });
        root.addView(search, new LinearLayout.LayoutParams(-1, -2));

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

    // ── the queue ───────────────────────────────────────────────────────────

    private TextView textBtn(String t, int color, View.OnClickListener l) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(color);
        v.setTextSize(13);
        v.setPadding(dp(8), dp(6), dp(8), dp(6));
        v.setOnClickListener(l);
        return v;
    }

    /** the downloads in the queue: running (live bar), waiting, paused, waiting for Wi-Fi */
    private void refreshActive() {
        activeBox.removeAllViews();
        for (final String id : YtSaver.active()) {
            final int st = YtSaver.state(id);
            if (st < 0) continue;
            final boolean audio = YtSaver.isAudioJob(id);
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.VERTICAL);
            r.setPadding(dp(8), dp(8), dp(8), dp(8));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF1B1B1B);
            g.setCornerRadius(dp(10));
            r.setBackground(g);
            String icon = st == YtSaver.ST_RUNNING ? "⏳" : st == YtSaver.ST_QUEUED ? "🕓" : st == YtSaver.ST_PAUSED ? "⏸" : "📶";
            TextView t = new TextView(this);
            t.setText(icon + "  " + (audio ? "🎵 " : "") + YtSaver.titleOf(id));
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
            pb.setProgressTintList(android.content.res.ColorStateList.valueOf(st == YtSaver.ST_RUNNING ? 0xFFFF0000 : 0xFF888888));
            pb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x44FFFFFF));
            line.addView(pb, new LinearLayout.LayoutParams(0, dp(6), 1f));
            TextView pct = new TextView(this);
            pct.setText(st == YtSaver.ST_RUNNING ? Math.max(0, YtSaver.progress(id)) + "%"
                : st == YtSaver.ST_QUEUED ? "Queued" : st == YtSaver.ST_PAUSED ? "Paused" : "Wi-Fi…");
            pct.setTextColor(0xFFAAAAAA);
            pct.setTextSize(12);
            pct.setPadding(dp(8), 0, dp(4), 0);
            line.addView(pct, new LinearLayout.LayoutParams(-2, -2));
            if (st == YtSaver.ST_PAUSED) line.addView(textBtn("▶ Resume", 0xFF4FC3F7, v -> { YtSaver.resume(id); refreshActive(); }));
            else line.addView(textBtn("⏸ Pause", 0xFF4FC3F7, v -> { YtSaver.pause(id); refreshActive(); }));
            line.addView(textBtn("Cancel", 0xFFFF5252, v -> { YtSaver.cancel(id); refreshActive(); }));
            r.addView(line, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(8);
            activeBox.addView(r, lp);
        }
        empty.setVisibility(all.isEmpty() && YtSaver.active().isEmpty() ? View.VISIBLE : View.GONE);
    }

    // ── saved files, folders, tags ──────────────────────────────────────────

    private void reloadSaved(boolean force) {
        List<Lib.Item> now = Lib.scan(this);
        List<String> folders = Lib.folders(this);
        StringBuilder sig = new StringBuilder();
        long total = 0;
        for (Lib.Item it : now) {
            sig.append(it.file.getPath()).append(it.size).append(Lib.joinTags(it.tags)).append(';');
            total += it.size;
        }
        for (String f : folders) sig.append('/').append(f);
        sig.append('|').append(filter).append('|').append(query);
        summary.setText(String.format(Locale.US, "%d item%s  •  %.1f MB used  •  tap for storage", now.size(), now.size() == 1 ? "" : "s", total / 1048576.0));
        all.clear();
        all.addAll(now);
        empty.setVisibility(now.isEmpty() && YtSaver.active().isEmpty() ? View.VISIBLE : View.GONE);
        if (!force && sig.toString().equals(signature)) return;
        signature = sig.toString();
        buildChips(folders);
        savedBox.removeAllViews();
        int shown = 0;
        for (final Lib.Item it : all) {
            if (!matches(it)) continue;
            savedBox.addView(row(it));
            shown++;
        }
        if (shown == 0 && !all.isEmpty()) {
            TextView none = new TextView(this);
            none.setText(query.isEmpty() ? "Nothing here yet.\nUse ⋮ on a video to move it here or give it this tag." : "No saved video matches “" + query + "”.");
            none.setTextColor(0xFFAAAAAA);
            none.setPadding(dp(6), dp(20), dp(6), dp(20));
            savedBox.addView(none);
        }
    }

    private boolean matches(Lib.Item it) {
        if (!query.isEmpty()) {
            boolean hit = it.name.toLowerCase(Locale.ROOT).contains(query) || (it.folder != null && it.folder.toLowerCase(Locale.ROOT).contains(query));
            for (String t : it.tags) if (t.contains(query)) hit = true;
            if (!hit) return false;
        }
        if (filter.equals("all")) return true;
        if (filter.equals("video")) return !it.audio;
        if (filter.equals("audio")) return it.audio;
        if (filter.startsWith("f:")) return filter.substring(2).equals(it.folder);
        if (filter.startsWith("t:")) return it.tags.contains(filter.substring(2));
        return true;
    }

    private void buildChips(List<String> folders) {
        chipBar.removeAllViews();
        chip("All", "all");
        chip("🎬 Videos", "video");
        chip("🎵 Audio", "audio");
        for (final String f : folders) chip("📁 " + f, "f:" + f);
        if (filter.startsWith("f:")) {                  // a folder is open: one tap saves all its videos to the phone's Download folder
            TextView dl = chipView("⬇ Save this folder to Downloads", false);
            dl.setOnClickListener(v -> {
                List<Lib.Item> in = new ArrayList<>();
                for (Lib.Item x : all) if (filter.substring(2).equals(x.folder)) in.add(x);
                exportItems(in);
            });
            chipBar.addView(dl);
        }
        for (String t : Lib.allTags(all)) chip("# " + t, "t:" + t);
        TextView add = chipView("＋ Folder", false);
        add.setOnClickListener(v -> askText("New folder", "Folder name", "", name -> {
            if (Lib.createFolder(this, name)) { filter = "f:" + Lib.clean(name); reloadSaved(true); }
            else Toast.makeText(this, "Could not create that folder", Toast.LENGTH_SHORT).show();
        }));
        chipBar.addView(add);
    }

    private void chip(String label, final String key) {
        TextView c = chipView(label, filter.equals(key));
        c.setOnClickListener(v -> { filter = key; reloadSaved(true); });
        if (key.startsWith("f:")) {
            final String folder = key.substring(2);
            c.setOnLongClickListener(v -> { confirmDeleteFolder(folder); return true; });
        }
        chipBar.addView(c);
    }

    private TextView chipView(String label, boolean selected) {
        TextView c = new TextView(this);
        c.setText(label);
        c.setTextSize(13);
        c.setTextColor(selected ? Color.BLACK : Color.WHITE);
        c.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable g = new GradientDrawable();
        g.setColor(selected ? 0xFFFFFFFF : 0xFF272727);
        g.setCornerRadius(dp(16));
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(8);
        c.setLayoutParams(lp);
        return c;
    }

    /** copies the given Library items to Download/YT Premium[/folder] on the phone, in the background */
    private void exportItems(final List<Lib.Item> items) {
        if (items.isEmpty()) { Toast.makeText(this, "Nothing to save", Toast.LENGTH_SHORT).show(); return; }
        if (android.os.Build.VERSION.SDK_INT >= 23 && android.os.Build.VERSION.SDK_INT < 29
            && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 77);
            Toast.makeText(this, "Allow storage access, then tap again", Toast.LENGTH_LONG).show();
            return;
        }
        final android.content.Context app = getApplicationContext();
        final Handler ui = new Handler(Looper.getMainLooper());
        Toast.makeText(this, "Saving " + items.size() + " file" + (items.size() == 1 ? "" : "s") + " to Downloads…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            int ok = 0, had = 0, bad = 0;
            for (Lib.Item it : items) {
                int r = Lib.exportToDownloads(app, it.file, it.folder);
                if (r == 1) ok++; else if (r == 0) had++; else bad++;
            }
            final String msg = "Downloads/" + Lib.EXPORT_DIR + ": " + ok + " saved"
                + (had > 0 ? ", " + had + " already there" : "") + (bad > 0 ? ", " + bad + " failed" : "");
            ui.post(() -> Toast.makeText(app, msg, Toast.LENGTH_LONG).show());
        }).start();
    }

    private void confirmDeleteFolder(final String folder) {
        new AlertDialog.Builder(this)
            .setTitle("Delete folder “" + folder + "”?")
            .setMessage("Only an empty folder can be deleted. Move its videos out first.")
            .setPositiveButton("Delete", (d, w) -> {
                if (Lib.deleteFolder(this, folder)) { if (filter.equals("f:" + folder)) filter = "all"; reloadSaved(true); }
                else Toast.makeText(this, "The folder is not empty", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private View row(final Lib.Item it) {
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
        if (it.audio) {
            TextView note = new TextView(this);
            note.setText("🎵");
            note.setTextSize(13);
            note.setGravity(Gravity.CENTER);
            note.setBackgroundColor(0xAA000000);
            note.setPadding(dp(5), dp(2), dp(5), dp(2));
            th.addView(note, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END));
        }
        r.addView(th, new LinearLayout.LayoutParams(dp(140), dp(79)));
        boolean own = it.id.isEmpty() || it.id.startsWith("ext_");           // Facebook / link videos: a frame of the file itself
        if (own) { if (!it.audio) Thumbs.loadFile(this, img, it.file); }
        else Thumbs.loadWithFallback(this, img, Thumbs.of(it.id), it.audio ? null : it.file);

        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(10), 0, dp(4), 0);
        TextView t1 = new TextView(this);
        t1.setText(it.name);
        t1.setTextColor(Color.WHITE);
        t1.setTextSize(14);
        t1.setMaxLines(3);
        t1.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(t1, new LinearLayout.LayoutParams(-1, -2));
        TextView t2 = new TextView(this);
        t2.setText(String.format(Locale.US, "%.1f MB  •  %s", it.size / 1048576.0, it.audio ? "audio" : "offline")
            + (it.folder != null ? "  •  📁 " + it.folder : ""));
        t2.setTextColor(0xFFAAAAAA);
        t2.setTextSize(12);
        t2.setPadding(0, dp(3), 0, 0);
        tx.addView(t2, new LinearLayout.LayoutParams(-1, -2));
        if (!it.tags.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String t : it.tags) sb.append('#').append(t.replace(' ', '_')).append("  ");
            TextView t3 = new TextView(this);
            t3.setText(sb.toString().trim());
            t3.setTextColor(0xFF4FC3F7);
            t3.setTextSize(12);
            t3.setMaxLines(1);
            t3.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(t3, new LinearLayout.LayoutParams(-1, -2));
        }
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView more = new TextView(this);
        more.setText("⋮");
        more.setTextColor(Color.WHITE);
        more.setTextSize(22);
        more.setGravity(Gravity.CENTER);
        more.setOnClickListener(v -> menu(it));
        r.addView(more, new LinearLayout.LayoutParams(dp(44), dp(44)));

        r.setOnClickListener(v -> { if (!it.id.isEmpty()) NativeWatchActivity.open(this, it.id, it.name, 0); });
        r.setOnLongClickListener(v -> { menu(it); return true; });
        return r;
    }

    private void menu(final Lib.Item it) {
        String[] items = {"📁  Move to folder…", "#   Tags…", "⬇  Save to Downloads", "🗑  Delete"};
        new AlertDialog.Builder(this).setTitle(it.name).setItems(items, (d, w) -> {
            if (w == 0) pickFolder(it);
            else if (w == 1) editTags(it);
            else if (w == 2) exportItems(java.util.Collections.singletonList(it));
            else confirmDelete(it);
        }).show();
    }

    private void pickFolder(final Lib.Item it) {
        final List<String> folders = Lib.folders(this);
        final List<String> labels = new ArrayList<>();
        labels.add("(no folder)");
        labels.addAll(folders);
        labels.add("＋  New folder…");
        int cur = it.folder == null ? 0 : Math.max(0, folders.indexOf(it.folder) + 1);
        new AlertDialog.Builder(this).setTitle("Move to folder")
            .setSingleChoiceItems(labels.toArray(new String[0]), cur, (d, w) -> {
                d.dismiss();
                if (w == labels.size() - 1) {
                    askText("New folder", "Folder name", "", name -> {
                        String clean = Lib.clean(name);
                        if (clean.isEmpty() || !Lib.createFolder(this, clean)) { Toast.makeText(this, "Could not create that folder", Toast.LENGTH_SHORT).show(); return; }
                        moveTo(it, clean);
                    });
                } else {
                    moveTo(it, w == 0 ? null : folders.get(w - 1));
                }
            }).setNegativeButton("Cancel", null).show();
    }

    private void moveTo(Lib.Item it, String folder) {
        if (Lib.move(this, it.file, folder) == null) Toast.makeText(this, "Could not move it (a file with this name is already there)", Toast.LENGTH_LONG).show();
        reloadSaved(true);
    }

    private void editTags(final Lib.Item it) {
        askText("Tags", "e.g. physics, lecture 3, music", Lib.joinTags(it.tags), text -> {
            Lib.setTags(this, it.key(), text);
            reloadSaved(true);
        });
    }

    private interface TextCb { void got(String text); }

    private void askText(String title, String hint, String initial, final TextCb cb) {
        final EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(initial);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setSelection(e.getText().length());
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(e, new FrameLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton("OK", (d, w) -> cb.got(e.getText().toString()))
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void confirmDelete(final Lib.Item it) {
        new AlertDialog.Builder(this)
            .setTitle(it.audio ? "Delete this audio?" : "Delete this video?")
            .setMessage(it.name)
            .setPositiveButton("Delete", (d, w) -> {
                //noinspection ResultOfMethodCallIgnored
                it.file.delete();
                boolean other = false;
                for (Lib.Item x : all) if (x != it && x.key().equals(it.key())) other = true;
                if (!other) Lib.setTags(this, it.key(), "");
                reloadSaved(true);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }
}
