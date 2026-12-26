package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;

/** Video library of the release "ytp-video": play, keep offline, upload, and control the Actions build. */
public class VideoActivity extends Activity {
    private static final String REPO = "raseledutools/rajib-tutorial-web";
    private static final String API = "https://api.github.com/repos/" + REPO;
    private static final String BASE = "https://github.com/" + REPO + "/releases/download/ytp-video/";
    private static final String SCRIPT = "/contents/apps/android/yt-premium-test/video/narration.txt";
    private static final int PICK = 7;
    private static final int BG = 0xFF0F0F0F, CARD = 0xFF212121, RED = 0xFFE53935, MUTED = 0xFFAAAAAA;

    /** name -> {asset id, size}; files that are only on the phone have id 0 */
    private final Map<String, long[]> videos = new LinkedHashMap<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout root, stage, side, list;
    private HorizontalScrollView tools;
    private VideoView video;
    private SeekBar seek;
    private TextView time, playBtn, status;
    private String current = "", busyName = "";
    private boolean full, dragging, uploading;
    private volatile boolean closed;
    private int position;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        build_ui();
        File old = new File(getFilesDir(), "presentation.mp4");
        if (old.exists()) old.renameTo(local("presentation.mp4"));
        addLocal();
        draw();
        refresh();
        ui.post(tick);
    }

    private File local(String name) {
        File dir = new File(getFilesDir(), "videos");
        dir.mkdirs();
        return new File(dir, name);
    }

    private TextView chip(String text, int color, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        t.setBackground(Ui.round(this, color, 20));
        t.setOnClickListener(l);
        return t;
    }

    private void addChip(LinearLayout row, String text, int color, View.OnClickListener l) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        row.addView(chip(text, color, l), p);
    }

    private void build_ui() {
        root = new LinearLayout(this);
        root.setBackgroundColor(BG);
        stage = new LinearLayout(this);
        stage.setOrientation(LinearLayout.VERTICAL);

        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.BLACK);
        video = new VideoView(this);
        screen.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        status = new TextView(this);
        status.setTextColor(MUTED);
        status.setGravity(Gravity.CENTER);
        status.setText("তালিকা থেকে একটি ভিডিও বাছুন");
        screen.addView(status, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        screen.setOnClickListener(v -> toggle());
        video.setOnPreparedListener(m -> { seek.setMax(video.getDuration()); status.setText(""); });
        video.setOnCompletionListener(m -> playBtn.setText("▶"));
        video.setOnErrorListener((m, a, b) -> { status.setText("ভিডিওটি চালানো গেল না"); return true; });
        stage.addView(screen, new LinearLayout.LayoutParams(-1, 0, 1f));

        seek = new SeekBar(this);
        seek.getProgressDrawable().setTint(RED);
        seek.getThumb().setTint(RED);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean user) { if (user) video.seekTo(p); }
            @Override public void onStartTrackingTouch(SeekBar b) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar b) { dragging = false; }
        });
        stage.addView(seek, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 6));
        addChip(controls, "−10", CARD, v -> video.seekTo(Math.max(0, video.getCurrentPosition() - 10000)));
        playBtn = chip("▶", RED, v -> toggle());
        controls.addView(playBtn, new LinearLayout.LayoutParams(Ui.dp(this, 58), -2));
        addChip(controls, "+10", CARD, v -> video.seekTo(video.getCurrentPosition() + 10000));
        time = new TextView(this);
        time.setTextColor(MUTED);
        time.setTextSize(12);
        time.setGravity(Gravity.CENTER);
        controls.addView(time, new LinearLayout.LayoutParams(0, -2, 1f));
        addChip(controls, "⛶", CARD, v -> setFull(!full));
        stage.addView(controls, new LinearLayout.LayoutParams(-1, -2));

        side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView head = new TextView(this);
        head.setText("ভিডিও");
        head.setTextColor(Color.WHITE);
        head.setTextSize(19);
        head.setPadding(Ui.dp(this, 12), 0, 0, 0);
        top.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));
        addChip(top, "⟳", CARD, v -> refresh());
        addChip(top, "⬆ আপলোড", RED, v -> pick());
        side.addView(top);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        side.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout bar = new LinearLayout(this);
        addChip(bar, "🔑 টোকেন", CARD, v -> askToken());
        addChip(bar, "📝 স্ক্রিপ্ট", CARD, v -> loadScript());
        addChip(bar, "🔨 বিল্ড", CARD, v -> build());
        addChip(bar, "📊 অবস্থা", CARD, v -> buildStatus());
        tools = new HorizontalScrollView(this);
        tools.addView(bar);
        side.addView(tools);
        root.addView(stage);
        root.addView(side);
        setContentView(root);
        arrange();
    }

    /** wide screen: list beside the player; tall screen: list under it */
    private void arrange() {
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        root.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        stage.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -1, full ? 1f : 2f) : new LinearLayout.LayoutParams(-1, 0, full ? 1f : 2f));
        side.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -1, 1f) : new LinearLayout.LayoutParams(-1, 0, 3f));
        side.setVisibility(full ? View.GONE : View.VISIBLE);
        getWindow().getDecorView().setSystemUiVisibility(full ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
    }

    private void setFull(boolean on) {
        full = on;
        setRequestedOrientation(on ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
        arrange();
    }

    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); arrange(); }

    @Override public void onBackPressed() { if (full) setFull(false); else super.onBackPressed(); }

    private void toggle() {
        if (current.isEmpty()) return;
        if (video.isPlaying()) video.pause(); else video.start();
        playBtn.setText(video.isPlaying() ? "❚❚" : "▶");
    }

    private static String clock(int ms) { return String.format(java.util.Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (closed) return;
            if (!current.isEmpty()) {
                if (!dragging) seek.setProgress(video.getCurrentPosition());
                time.setText(clock(video.getCurrentPosition()) + " / " + clock(Math.max(0, video.getDuration())));
                playBtn.setText(video.isPlaying() ? "❚❚" : "▶");
            }
            ui.postDelayed(this, 500);
        }
    };

    // ---- library ----

    private void addLocal() {
        File[] files = local("x").getParentFile().listFiles();
        if (files != null) for (File f : files)
            if (!f.getName().endsWith(".part") && !videos.containsKey(f.getName())) videos.put(f.getName(), new long[]{0, f.length()});
    }

    private void refresh() {
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(API + "/releases/tags/ytp-video").openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                if (!token().isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token());
                if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                ByteArrayOutputStream all = new ByteArrayOutputStream();
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) all.write(buf, 0, n);
                }
                JSONArray a = new JSONObject(all.toString("UTF-8")).getJSONArray("assets");
                Map<String, long[]> found = new LinkedHashMap<>();
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    String n = o.getString("name");
                    if (n.matches("(?i)[^/]+\\.(mp4|mkv|webm|3gp|mov)")) found.put(n, new long[]{o.getLong("id"), o.getLong("size")});
                }
                ui.post(() -> { videos.clear(); videos.putAll(found); addLocal(); draw(); });
            } catch (Exception e) {
                ui.post(() -> toast("তালিকা আনা গেল না: " + e.getMessage()));
            }
        }).start();
    }

    private boolean outdated(String name) {
        long id = videos.get(name)[0];
        return id != 0 && getSharedPreferences("ytp_video", MODE_PRIVATE).getLong("id_" + name, 0) != id;
    }

    private void draw() {
        list.removeAllViews();
        for (String name : videos.keySet()) {
            boolean has = local(name).exists();
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 6));
            card.setBackground(Ui.round(this, name.equals(current) ? 0xFF3A2020 : CARD, 14));
            TextView title = new TextView(this);
            title.setText(name);
            title.setTextColor(Color.WHITE);
            title.setTextSize(15);
            card.addView(title);
            TextView info = new TextView(this);
            info.setText(String.format(java.util.Locale.US, "%.1f MB · %s", videos.get(name)[1] / 1048576.0,
                    !has ? "অনলাইনে" : outdated(name) ? "নতুন সংস্করণ আছে" : "ফোনে আছে ✓"));
            info.setTextColor(MUTED);
            info.setTextSize(12);
            card.addView(info);
            LinearLayout row = new LinearLayout(this);
            addChip(row, "▶ চালান", RED, v -> { if (local(name).exists()) play(name); else fetch(name, true); });
            if (!has || outdated(name)) addChip(row, "⬇ রাখুন", 0xFF333333, v -> fetch(name, false));
            if (videos.get(name)[0] != 0) addChip(row, "💾", 0xFF333333, v -> saveToPhone(name));
            if (has) addChip(row, "🗑", 0xFF333333, v -> remove(name));
            card.addView(row);
            card.setOnClickListener(v -> { if (local(name).exists()) play(name); else fetch(name, true); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.setMargins(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
            list.addView(card, p);
        }
    }

    private void play(String name) {
        current = name;
        position = 0;
        status.setText("");
        video.setVideoPath(local(name).getAbsolutePath());
        video.start();
        draw();
    }

    private void remove(String name) {
        new AlertDialog.Builder(this).setMessage("ফোন থেকে " + name + " মুছবেন?")
                .setPositiveButton("মুছুন", (d, w) -> {
                    if (name.equals(current)) { video.stopPlayback(); video.setVideoURI(null); current = ""; seek.setProgress(0); time.setText(""); playBtn.setText("▶"); }
                    local(name).delete();
                    if (videos.get(name) != null && videos.get(name)[0] == 0) videos.remove(name);
                    draw();
                }).setNegativeButton("বাতিল", null).show();
    }

    private void fetch(String name, boolean thenPlay) {
        if (!busyName.isEmpty()) { toast("আরেকটি ডাউনলোড চলছে"); return; }
        busyName = name;
        long id = videos.get(name)[0];
        new Thread(() -> {
            File part = local(name + ".part");
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(BASE + Uri.encode(name)).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                long total = c.getContentLength(), done = 0;
                int shown = -1;
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (closed) return;
                        out.write(buf, 0, n);
                        done += n;
                        int pct = total > 0 ? (int) (done * 100 / total) : 0;
                        if (pct != shown) { shown = pct; ui.post(() -> status.setText("ডাউনলোড হচ্ছে… " + pct + "%")); }
                    }
                }
                if (total > 0 && done != total) throw new Exception("অসম্পূর্ণ");
                if (!part.renameTo(local(name))) throw new Exception("সেভ হয়নি");
                getSharedPreferences("ytp_video", MODE_PRIVATE).edit().putLong("id_" + name, id).apply();
                ui.post(() -> { busyName = ""; status.setText(""); if (closed) return; if (thenPlay) play(name); else draw(); });
            } catch (Exception e) {
                part.delete();
                ui.post(() -> { busyName = ""; status.setText(""); toast("ডাউনলোড হলো না: " + e.getMessage()); });
            }
        }).start();
    }

    private void saveToPhone(String name) {
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(BASE + Uri.encode(name)));
            r.setTitle(name);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            if (Build.VERSION.SDK_INT >= 29) r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            else r.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name);
            ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
            toast("Downloads-এ নামছে");
        } catch (Exception e) {
            toast("সেভ হলো না: " + e.getMessage());
        }
    }

    // ---- upload a video from the phone to the release ----

    private void pick() {
        if (token().isEmpty()) { askToken(); return; }
        if (uploading) { toast("আপলোড চলছে"); return; }
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/*"), PICK);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        String name = "";
        long size = -1;
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                name = c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME));
                size = c.getLong(c.getColumnIndexOrThrow(OpenableColumns.SIZE));
            }
        } catch (Exception ignored) { }
        if (size <= 0) { toast("ফাইলটি পড়া গেল না"); return; }
        name = name.replaceAll("[^A-Za-z0-9._-]+", "-").replaceAll("^[.-]+", "");
        if (!name.matches("(?i).+\\.(mp4|mkv|webm|3gp|mov)")) name = "video-" + System.currentTimeMillis() + ".mp4";
        String finalName = name;
        long length = size;
        new AlertDialog.Builder(this).setTitle("আপলোড করবেন?")
                .setMessage(name + "\nরিপোটি public, তাই ভিডিওটি যে কেউ দেখতে ও ডাউনলোড করতে পারবে।")
                .setPositiveButton("আপলোড", (d, w) -> upload(uri, finalName, length))
                .setNegativeButton("বাতিল", null).show();
    }

    private void upload(Uri uri, String name, long size) {
        uploading = true;
        status.setText("আপলোড হচ্ছে… 0%");
        new Thread(() -> {
            try {
                long release = new JSONObject(api("GET", "/releases/tags/ytp-video", null)).getLong("id");
                HttpURLConnection c = (HttpURLConnection) new URL("https://uploads.github.com/repos/" + REPO + "/releases/" + release + "/assets?name=" + name).openConnection();
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Authorization", "Bearer " + token());
                c.setRequestProperty("Content-Type", "application/octet-stream");
                c.setFixedLengthStreamingMode(size);
                try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = c.getOutputStream()) {
                    byte[] buf = new byte[65536];
                    long done = 0;
                    int n, shown = -1;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        int pct = (int) (done * 100 / size);
                        if (pct != shown) { shown = pct; ui.post(() -> status.setText("আপলোড হচ্ছে… " + pct + "%")); }
                    }
                }
                int code = c.getResponseCode();
                if (code == 422) throw new Exception("এই নামে ভিডিও আগেই আছে");
                if (code != 201) throw new Exception("HTTP " + code);
                ui.post(() -> { uploading = false; status.setText(""); toast("আপলোড হয়েছে"); refresh(); });
            } catch (Exception e) {
                ui.post(() -> { uploading = false; status.setText(""); toast("আপলোড হলো না: " + e.getMessage()); });
            }
        }).start();
    }

    // ---- GitHub control: the token stays on this phone only (not in backups) ----

    private File tokenFile() { return new File(getNoBackupFilesDir(), "gh_token"); }

    private String token() {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(tokenFile())))) {
            return r.readLine().trim();
        } catch (Exception e) {
            return "";
        }
    }

    private void askToken() {
        EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setHint(token().isEmpty() ? "github_pat_…" : "টোকেন সেভ আছে; বদলাতে নতুনটা দিন");
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle("GitHub Personal access token").setView(in)
                .setPositiveButton("সেভ", (d, w) -> {
                    String t = in.getText().toString().trim();
                    if (t.isEmpty()) return;
                    try (OutputStream out = new FileOutputStream(tokenFile())) {
                        out.write(t.getBytes("UTF-8"));
                        toast("সেভ হয়েছে");
                    } catch (Exception e) { toast("সেভ হলো না"); }
                })
                .setNeutralButton("মুছুন", (d, w) -> { tokenFile().delete(); toast("মুছে ফেলা হয়েছে"); })
                .setNegativeButton("বাতিল", null).show();
    }

    private String api(String method, String path, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(API + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestMethod(method);
        c.setRequestProperty("Authorization", "Bearer " + token());
        c.setRequestProperty("Accept", "application/vnd.github+json");
        if (body != null) {
            c.setDoOutput(true);
            try (OutputStream out = c.getOutputStream()) { out.write(body.toString().getBytes("UTF-8")); }
        }
        int code = c.getResponseCode();
        if (code == 401) throw new Exception("টোকেন ভুল বা মেয়াদ শেষ");
        if (code == 403 || code == 404) throw new Exception("টোকেনের অনুমতি নেই (HTTP " + code + ")");
        if (code >= 300) throw new Exception("HTTP " + code);
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        if (code != 204) try (InputStream in = c.getInputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) all.write(buf, 0, n);
        }
        return all.toString("UTF-8");
    }

    private interface Job { void run() throws Exception; }

    private void github(Job job) {
        if (token().isEmpty()) { askToken(); return; }
        new Thread(() -> {
            try { job.run(); }
            catch (Exception e) { runOnUiThread(() -> toast("হলো না: " + e.getMessage())); }
        }).start();
    }

    private void build() {
        github(() -> {
            api("POST", "/actions/workflows/build-ytp-video.yml/dispatches", new JSONObject().put("ref", "main"));
            runOnUiThread(() -> toast("বিল্ড শুরু হয়েছে। কয়েক মিনিট পর 📊 অবস্থা দেখুন।"));
        });
    }

    private void buildStatus() {
        github(() -> {
            JSONArray runs = new JSONObject(api("GET", "/actions/workflows/build-ytp-video.yml/runs?per_page=1", null)).getJSONArray("workflow_runs");
            if (runs.length() == 0) { runOnUiThread(() -> toast("কোনো বিল্ড নেই")); return; }
            JSONObject run = runs.getJSONObject(0);
            String state = !"completed".equals(run.getString("status")) ? "চলছে…"
                    : "success".equals(run.getString("conclusion")) ? "সফল। ⟳ আনুন চাপুন।" : "ব্যর্থ (" + run.getString("conclusion") + ")";
            String msg = "বিল্ড #" + run.getInt("run_number") + ": " + state;
            runOnUiThread(() -> toast(msg));
        });
    }

    private void loadScript() {
        github(() -> {
            JSONObject f = new JSONObject(api("GET", SCRIPT + "?ref=main", null));
            String text = new String(Base64.decode(f.getString("content"), Base64.DEFAULT), "UTF-8").trim();
            String sha = f.getString("sha");
            runOnUiThread(() -> editScript(text, sha, text.split("\n").length));
        });
    }

    private void editScript(String text, String sha, int slides) {
        if (closed) return;
        EditText in = new EditText(this);
        in.setText(text);
        in.setGravity(Gravity.TOP);
        in.setTextSize(14);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("প্রতি লাইনে একটি স্লাইড (" + slides + ")").setView(in)
                .setPositiveButton("সেভ ও বিল্ড", null).setNegativeButton("বাতিল", null).create();
        d.setCanceledOnTouchOutside(false);
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String edited = in.getText().toString().trim();
            String[] lines = edited.split("\n");
            boolean blank = false;
            for (String l : lines) if (l.trim().isEmpty()) blank = true;
            if (blank || lines.length != slides) { toast("ঠিক " + slides + " লাইন লাগবে, ফাঁকা লাইন ছাড়া"); return; }
            if (edited.equals(text)) { toast("কিছু বদলায়নি"); return; }
            d.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            new Thread(() -> {
                try {
                    api("PUT", SCRIPT, new JSONObject().put("message", "video: script edited from app").put("branch", "main").put("sha", sha)
                            .put("content", Base64.encodeToString((edited + "\n").getBytes("UTF-8"), Base64.NO_WRAP)));
                    runOnUiThread(() -> { d.dismiss(); toast("সেভ হয়েছে, বিল্ড নিজে থেকেই শুরু হবে"); });
                } catch (Exception e) {
                    runOnUiThread(() -> { d.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true); toast("সেভ হলো না: " + e.getMessage()); });
                }
            }).start();
        });
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    @Override protected void onPause() { super.onPause(); position = video.getCurrentPosition(); video.pause(); }

    @Override protected void onResume() { super.onResume(); if (position > 0 && !current.isEmpty()) video.seekTo(position); }

    @Override protected void onDestroy() { closed = true; super.onDestroy(); }
}
