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
import android.view.ViewGroup;
import android.widget.ProgressBar;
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
import java.util.ArrayList;
import java.util.List;

/** Videos, script editor and GitHub Actions control for the release "ytp-video". */
public class VideoActivity extends Activity {
    private static final String REPO = "raseledutools/rajib-tutorial-web";
    private static final String API = "https://api.github.com/repos/" + REPO;
    private static final String BASE = "https://github.com/" + REPO + "/releases/download/ytp-video/";
    private static final String DIR = "/contents/apps/android/yt-premium-test/video/";
    private static final String RUNS = "/actions/workflows/build-ytp-video.yml/runs?per_page=1";
    private static final int PICK = 7, DARK = android.R.style.Theme_Material_Dialog_Alert;
    private static final int BG = 0xFF0F0F0F, CARD = 0xFF1C1C1E, FIELD = 0xFF2A2A2D, RED = 0xFFE53935,
            GREEN = 0xFF2E7D32, BLUE = 0xFF1E5AA8, MUTED = 0xFFA8A8A8;

    private final Map<String, long[]> videos = new LinkedHashMap<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout root, tabs, videoPage, stage, side, list, scriptPage, scriptChips, fields, githubPage;
    private ScrollView fieldScroll, githubScroll;
    private final View[] pages = new View[3];
    private final TextView[] tabViews = new TextView[3];
    private VideoView video;
    private SeekBar seek;
    private TextView time, playBtn, status, scriptState, account, buildState, buildSteps;
    private ProgressBar buildBar;
    private EditText tokenBox;
    private final List<EditText> boxes = new ArrayList<>();
    private String current = "", busyName = "", scriptPath = "narration.txt", scriptSha = "", scriptText = "";
    private int scriptLines;
    private boolean full, dragging, uploading, polling;
    private volatile boolean closed;
    private int position, tab;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildScreen();
        File old = new File(getFilesDir(), "presentation.mp4");
        if (old.exists()) old.renameTo(local("presentation.mp4"));
        addLocal();
        draw();
        refresh();
        show(0);
        ui.post(tick);
    }

    private File local(String name) {
        File dir = new File(getFilesDir(), "videos");
        dir.mkdirs();
        return new File(dir, name);
    }

    // ---- small view helpers (every colour is explicit, so no theme can make text invisible) ----

    private int dp(int v) { return Ui.dp(this, v); }

    private TextView label(String text, int size, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private TextView chip(String text, int color, View.OnClickListener l) {
        TextView t = label(text, 14, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setBackground(Ui.round(this, color, 20));
        t.setOnClickListener(l);
        return t;
    }

    private void addChip(LinearLayout row, String text, int color, View.OnClickListener l) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        row.addView(chip(text, color, l), p);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout card(LinearLayout parent, String title) {
        LinearLayout c = column();
        c.setBackground(Ui.round(this, CARD, 16));
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        if (title != null) {
            TextView t = label(title, 16, Color.WHITE);
            t.setPadding(0, 0, 0, dp(8));
            c.addView(t);
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(dp(10), dp(6), dp(10), dp(6));
        parent.addView(c, p);
        return c;
    }

    private EditText field(String hint) {
        EditText e = new EditText(this);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(MUTED);
        e.setHint(hint);
        e.setTextSize(15);
        e.setBackground(Ui.round(this, FIELD, 12));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        return e;
    }

    private void buildScreen() {
        root = column();
        root.setBackgroundColor(BG);
        FrameLayout holder = new FrameLayout(this);
        buildVideoPage();
        buildScriptPage();
        buildGithubPage();
        pages[0] = videoPage;
        pages[1] = scriptPage;
        pages[2] = githubScroll;
        for (View p : pages) holder.addView(p, new FrameLayout.LayoutParams(-1, -1));
        root.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1f));
        tabs = new LinearLayout(this);
        tabs.setBackgroundColor(CARD);
        String[] names = {"▶ ভিডিও", "📝 স্ক্রিপ্ট", "⚙ GitHub"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            tabViews[i] = label(names[i], 14, MUTED);
            tabViews[i].setGravity(Gravity.CENTER);
            tabViews[i].setPadding(0, dp(14), 0, dp(14));
            tabViews[i].setOnClickListener(v -> show(k));
            tabs.addView(tabViews[i], new LinearLayout.LayoutParams(0, -2, 1f));
        }
        root.addView(tabs, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        arrange();
    }

    private void show(int k) {
        tab = k;
        for (int i = 0; i < 3; i++) {
            pages[i].setVisibility(i == k ? View.VISIBLE : View.GONE);
            tabViews[i].setTextColor(i == k ? RED : MUTED);
        }
        if (k != 0 && video.isPlaying()) video.pause();
        if (k == 1 && boxes.isEmpty()) loadScript(scriptPath);
        if (k == 2) checkAccount();
    }

    // ---- videos tab ----

    private void buildVideoPage() {
        videoPage = new LinearLayout(this);
        stage = column();
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.BLACK);
        video = new VideoView(this);
        screen.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        status = label("তালিকা থেকে একটি ভিডিও বাছুন", 14, MUTED);
        status.setGravity(Gravity.CENTER);
        screen.addView(status, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        screen.setOnClickListener(v -> toggle());
        video.setOnPreparedListener(m -> { seek.setMax(video.getDuration()); status.setText(""); });
        video.setOnCompletionListener(m -> playBtn.setText("▶"));
        video.setOnErrorListener((m, a, b) -> { status.setText("চালানো গেল না। ⬇ দিয়ে নামিয়ে চালান।"); return true; });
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
        controls.setPadding(dp(8), 0, dp(8), dp(4));
        addChip(controls, "−10", CARD, v -> video.seekTo(Math.max(0, video.getCurrentPosition() - 10000)));
        playBtn = chip("▶", RED, v -> toggle());
        controls.addView(playBtn, new LinearLayout.LayoutParams(dp(58), -2));
        addChip(controls, "+10", CARD, v -> video.seekTo(video.getCurrentPosition() + 10000));
        time = label("", 12, MUTED);
        time.setGravity(Gravity.CENTER);
        controls.addView(time, new LinearLayout.LayoutParams(0, -2, 1f));
        addChip(controls, "⛶", CARD, v -> setFull(!full));
        stage.addView(controls, new LinearLayout.LayoutParams(-1, -2));

        side = column();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView head = label("আমার ভিডিও", 18, Color.WHITE);
        head.setPadding(dp(14), 0, 0, 0);
        top.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));
        addChip(top, "⟳", CARD, v -> refresh());
        addChip(top, "＋ ভিডিও", RED, v -> addVideo());
        side.addView(top);
        list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        side.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        videoPage.addView(stage);
        videoPage.addView(side);
    }

    private void arrange() {
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        videoPage.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        stage.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -1, full ? 1f : 2f) : new LinearLayout.LayoutParams(-1, 0, full ? 1f : 2f));
        side.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -1, 1f) : new LinearLayout.LayoutParams(-1, 0, 3f));
        side.setVisibility(full ? View.GONE : View.VISIBLE);
        if (tabs != null) tabs.setVisibility(full ? View.GONE : View.VISIBLE);
        getWindow().getDecorView().setSystemUiVisibility(full ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
    }

    private void setFull(boolean on) {
        full = on;
        setRequestedOrientation(on ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR);
        arrange();
    }

    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); arrange(); }

    @Override
    public void onBackPressed() {
        if (full) setFull(false);
        else if (dirty()) new AlertDialog.Builder(this, DARK).setMessage("স্ক্রিপ্টের বদল সেভ হয়নি। বের হবেন?")
                .setPositiveButton("বের হই", (d, w) -> finish()).setNegativeButton("থাকি", null).show();
        else super.onBackPressed();
    }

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

    private void addVideo() {
        new AlertDialog.Builder(this, DARK).setTitle("নতুন ভিডিও যোগ করুন")
                .setItems(new String[]{"স্ক্রিপ্ট থেকে বানান (GitHub)", "ফোন থেকে আপলোড"}, (d, w) -> {
                    if (w == 0) newScript(); else pick();
                }).show();
    }

    private void draw() {
        list.removeAllViews();
        if (videos.isEmpty()) list.addView(label("   এখনো কোনো ভিডিও নেই", 14, MUTED));
        for (String name : videos.keySet()) {
            boolean has = local(name).exists(), online = videos.get(name)[0] != 0;
            LinearLayout c = card(list, null);
            if (name.equals(current)) c.setBackground(Ui.round(this, 0xFF3A2020, 16));
            c.addView(label(name.replaceAll("\\.[^.]+$", ""), 16, Color.WHITE));
            c.addView(label(String.format(java.util.Locale.US, "%.1f MB · %s", videos.get(name)[1] / 1048576.0,
                    !has ? "অনলাইন" : outdated(name) ? "নতুন সংস্করণ আছে" : "অ্যাপে ডাউনলোড করা ✓"), 12, MUTED));
            LinearLayout row = new LinearLayout(this);
            addChip(row, "▶ চালান", RED, v -> play(name));
            if (online && (!has || outdated(name))) addChip(row, has ? "⬇ আপডেট" : "⬇ ডাউনলোড", BLUE, v -> fetch(name));
            if (online) addChip(row, "ফোনে সেভ", FIELD, v -> saveToPhone(name));
            if (has) addChip(row, "🗑", FIELD, v -> remove(name));
            HorizontalScrollView h = new HorizontalScrollView(this);
            h.addView(row);
            c.addView(h);
        }
    }

    /** plays the downloaded copy if there is one, otherwise streams: nothing is saved without the download button */
    private void play(String name) {
        current = name;
        position = 0;
        status.setText("লোড হচ্ছে…");
        if (local(name).exists()) video.setVideoPath(local(name).getAbsolutePath());
        else video.setVideoURI(Uri.parse(BASE + Uri.encode(name)));
        video.start();
        draw();
    }

    private void remove(String name) {
        new AlertDialog.Builder(this, DARK).setMessage("ডাউনলোড করা " + name + " মুছবেন?")
                .setPositiveButton("মুছুন", (d, w) -> {
                    if (name.equals(current)) { video.stopPlayback(); current = ""; seek.setProgress(0); time.setText(""); playBtn.setText("▶"); }
                    local(name).delete();
                    if (videos.get(name) != null && videos.get(name)[0] == 0) videos.remove(name);
                    draw();
                }).setNegativeButton("বাতিল", null).show();
    }

    private void fetch(String name) {
        if (!busyName.isEmpty()) { toast("আরেকটি ডাউনলোড চলছে"); return; }
        busyName = name;
        long id = videos.get(name)[0];
        toast("ডাউনলোড শুরু হলো");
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
                ui.post(() -> { busyName = ""; status.setText(""); toast("ডাউনলোড শেষ"); draw(); });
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
        if (token().isEmpty()) { show(2); toast("আগে টোকেন দিন"); return; }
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
        new AlertDialog.Builder(this, DARK).setTitle("আপলোড করবেন?")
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

    // ---- script tab: one box per slide ----

    private void buildScriptPage() {
        scriptPage = column();
        scriptChips = new LinearLayout(this);
        scriptChips.setPadding(dp(6), dp(6), dp(6), 0);
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.addView(scriptChips);
        scriptPage.addView(h);
        scriptState = label("", 13, MUTED);
        scriptState.setPadding(dp(14), dp(4), dp(14), dp(4));
        scriptPage.addView(scriptState);
        fields = column();
        fieldScroll = new ScrollView(this);
        fieldScroll.addView(fields);
        scriptPage.addView(fieldScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        addChip(bar, "⟳ আবার আনুন", FIELD, v -> { if (!dirty()) loadScript(scriptPath); else new AlertDialog.Builder(this, DARK).setMessage("না-সেভ করা বদল বাদ যাবে?")
                .setPositiveButton("হ্যাঁ", (d, w) -> loadScript(scriptPath)).setNegativeButton("না", null).show(); });
        addChip(bar, "＋ নতুন ভিডিও", FIELD, v -> newScript());
        addChip(bar, "✔ সেভ ও বিল্ড", GREEN, v -> saveScript());
        scriptPage.addView(bar);
    }

    private String edited() {
        StringBuilder b = new StringBuilder();
        for (EditText e : boxes) b.append(e.getText().toString().replaceAll("\\s+", " ").trim()).append('\n');
        return b.toString().trim();
    }

    private boolean dirty() { return !boxes.isEmpty() && !edited().equals(scriptText); }

    private void loadScript(String path) {
        boxes.clear();
        fields.removeAllViews();
        scriptPath = path;
        if (token().isEmpty()) { scriptState.setText("স্ক্রিপ্ট বদলাতে আগে ⚙ GitHub ট্যাবে টোকেন দিন।"); return; }
        scriptState.setText("স্ক্রিপ্ট আনা হচ্ছে…");
        new Thread(() -> {
            try {
                List<String> paths = new ArrayList<>();
                paths.add("narration.txt");
                try {
                    JSONArray a = new JSONArray(api("GET", DIR + "scripts?ref=main", null));
                    for (int i = 0; i < a.length(); i++) paths.add("scripts/" + a.getJSONObject(i).getString("name"));
                } catch (Exception ignored) { }          // no extra scripts yet
                JSONObject f = new JSONObject(api("GET", DIR + path + "?ref=main", null));
                String text = new String(Base64.decode(f.getString("content"), Base64.DEFAULT), "UTF-8").trim();
                String sha = f.getString("sha");
                ui.post(() -> {
                    if (!path.equals(scriptPath)) return;
                    showScript(paths, text, sha);
                });
            } catch (Exception e) {
                ui.post(() -> scriptState.setText("আনা গেল না: " + e.getMessage()));
            }
        }).start();
    }

    private String videoName(String path) {
        return path.equals("narration.txt") ? "presentation" : path.substring(8, path.length() - 4);
    }

    private void showScript(List<String> paths, String text, String sha) {
        scriptChips.removeAllViews();
        for (String p : paths) addChip(scriptChips, videoName(p), p.equals(scriptPath) ? RED : FIELD, v -> {
            if (dirty()) toast("আগে সেভ করুন, অথবা ⟳ দিয়ে বদল বাদ দিন");
            else loadScript(p);
        });
        boxes.clear();
        fields.removeAllViews();
        String[] lines = text.split("\\r?\\n");
        scriptLines = lines.length;
        for (int i = 0; i < lines.length; i++) {
            LinearLayout c = card(fields, "স্লাইড " + (i + 1));
            EditText e = field("এই স্লাইডে যা বলা হবে");
            e.setText(lines[i].trim());
            e.setGravity(Gravity.TOP);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            c.addView(e, new LinearLayout.LayoutParams(-1, -2));
            boxes.add(e);
        }
        scriptSha = sha;
        scriptText = edited();
        scriptState.setText(videoName(scriptPath) + " · " + scriptLines + " স্লাইড · বদলে নিচের ✔ চাপুন");
    }

    private void saveScript() {
        if (boxes.isEmpty()) { toast("আগে স্ক্রিপ্ট আনুন"); return; }
        for (int i = 0; i < boxes.size(); i++)
            if (boxes.get(i).getText().toString().trim().isEmpty()) { toast("স্লাইড " + (i + 1) + " ফাঁকা"); return; }
        if (!dirty()) { toast("কিছু বদলায়নি"); return; }
        String text = edited(), path = scriptPath, sha = scriptSha;
        scriptState.setText("সেভ হচ্ছে…");
        new Thread(() -> {
            try {
                JSONObject r = new JSONObject(api("PUT", DIR + path, new JSONObject().put("message", "video: script edited from app").put("branch", "main").put("sha", sha)
                        .put("content", Base64.encodeToString((text + "\n").getBytes("UTF-8"), Base64.NO_WRAP))));
                String next = r.getJSONObject("content").getString("sha");
                ui.post(() -> {
                    scriptSha = next;
                    scriptText = text;
                    scriptState.setText("সেভ হয়েছে ✓ বিল্ড শুরু হচ্ছে");
                    show(2);
                    watchSoon();
                });
            } catch (Exception e) {
                ui.post(() -> {
                    scriptState.setText("সেভ হয়নি: " + e.getMessage());
                    new AlertDialog.Builder(this, DARK).setTitle("সেভ হয়নি").setMessage(e.getMessage()).setPositiveButton("ঠিক আছে", null).show();
                });
            }
        }).start();
    }

    private void newScript() {
        if (token().isEmpty()) { show(2); toast("আগে টোকেন দিন"); return; }
        EditText name = field("ইংরেজিতে নাম, যেমন practice-2");
        name.setSingleLine(true);
        new AlertDialog.Builder(this, DARK).setTitle("নতুন ভিডিওর নাম (মূল স্ক্রিপ্টের কপি হবে)").setView(name)
                .setPositiveButton("বানান", (d, w) -> {
                    String n = name.getText().toString().trim().replaceAll("\\s+", "-");
                    if (!n.matches("[A-Za-z0-9_-]{1,40}") || n.equals("presentation")) { toast("শুধু ইংরেজি অক্ষর, সংখ্যা, - বা _ দিন"); return; }
                    github(() -> {
                        JSONObject f = new JSONObject(api("GET", DIR + "narration.txt?ref=main", null));
                        api("PUT", DIR + "scripts/" + n + ".txt", new JSONObject().put("message", "video: new script " + n).put("branch", "main")
                                .put("content", f.getString("content").replaceAll("\\s", "")));
                        ui.post(() -> { show(1); loadScript("scripts/" + n + ".txt"); toast("তৈরি হয়েছে। স্ক্রিপ্ট বদলে সেভ করুন।"); });
                    });
                }).setNegativeButton("বাতিল", null).show();
    }

    // ---- GitHub tab ----

    private void buildGithubPage() {
        githubPage = column();
        githubScroll = new ScrollView(this);
        githubScroll.addView(githubPage);
        LinearLayout a = card(githubPage, "১. সংযোগ");
        account = label("", 14, MUTED);
        a.addView(account);
        tokenBox = field("Personal access token এখানে পেস্ট করুন");
        tokenBox.setSingleLine(true);
        tokenBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        a.addView(tokenBox, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(this);
        addChip(row, "সংযুক্ত করুন", GREEN, v -> saveToken());
        addChip(row, "টোকেন মুছুন", FIELD, v -> { tokenFile().delete(); tokenBox.setText(""); checkAccount(); });
        a.addView(row);
        a.addView(label("দরকারি অনুমতি: শুধু এই রিপোতে Contents ও Actions → Read and write", 12, MUTED));

        LinearLayout b = card(githubPage, "২. ভিডিও বিল্ড");
        buildState = label("অবস্থা জানা নেই", 18, Color.WHITE);
        b.addView(buildState);
        buildBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        buildBar.setIndeterminate(true);
        buildBar.setVisibility(View.GONE);
        b.addView(buildBar, new LinearLayout.LayoutParams(-1, -2));
        buildSteps = label("", 13, MUTED);
        buildSteps.setPadding(0, dp(8), 0, dp(8));
        b.addView(buildSteps);
        LinearLayout row2 = new LinearLayout(this);
        addChip(row2, "🔨 নতুন বিল্ড", RED, v -> build());
        addChip(row2, "⟳ অবস্থা", FIELD, v -> watch());
        b.addView(row2);
    }

    private File tokenFile() { return new File(getNoBackupFilesDir(), "gh_token"); }

    private String token() {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(tokenFile())))) {
            return r.readLine().trim();
        } catch (Exception e) {
            return "";
        }
    }

    private void saveToken() {
        String t = tokenBox.getText().toString().trim();
        if (t.isEmpty()) { toast("টোকেন পেস্ট করুন"); return; }
        try (OutputStream out = new FileOutputStream(tokenFile())) {
            out.write(t.getBytes("UTF-8"));
        } catch (Exception e) { toast("রাখা গেল না"); return; }
        tokenBox.setText("");
        checkAccount();
        watch();
    }

    private void checkAccount() {
        if (token().isEmpty()) { account.setText("● সংযুক্ত নয়"); account.setTextColor(0xFFE8A06A); return; }
        account.setText("যাচাই হচ্ছে…");
        account.setTextColor(MUTED);
        new Thread(() -> {
            try {
                JSONObject p = new JSONObject(api("GET", "", null)).optJSONObject("permissions");
                boolean write = p != null && p.optBoolean("push");
                ui.post(() -> {
                    account.setText(write ? "● সংযুক্ত: " + REPO : "● টোকেন চলছে, কিন্তু লেখার অনুমতি নেই");
                    account.setTextColor(write ? 0xFF7BC47F : 0xFFE8A06A);
                    if (write) watch();
                });
            } catch (Exception e) {
                ui.post(() -> { account.setText("● " + e.getMessage()); account.setTextColor(RED); });
            }
        }).start();
    }

    private String api(String method, String path, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(API + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setUseCaches(false);
        c.setRequestMethod(method);
        if (!token().isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token());
        c.setRequestProperty("Accept", "application/vnd.github+json");
        if (body != null) {
            c.setDoOutput(true);
            try (OutputStream out = c.getOutputStream()) { out.write(body.toString().getBytes("UTF-8")); }
        }
        int code = c.getResponseCode();
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        InputStream stream = code >= 400 ? c.getErrorStream() : code == 204 ? null : c.getInputStream();
        if (stream != null) try (InputStream in = stream) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) all.write(buf, 0, n);
        }
        String text = all.toString("UTF-8");
        if (code == 401) throw new Exception("টোকেন ভুল বা মেয়াদ শেষ");
        if (code == 409) throw new Exception("ফাইলটি অন্য জায়গা থেকে বদলেছে। ⟳ দিয়ে আবার আনুন।");
        if (code >= 300) {
            String why = "";
            try { why = new JSONObject(text).optString("message"); } catch (Exception ignored) { }
            throw new Exception((code == 403 || code == 404 ? "টোকেনের অনুমতি নেই। " : "") + "HTTP " + code + " " + why);
        }
        return text;
    }

    private interface Job { void run() throws Exception; }

    private void github(Job job) {
        if (token().isEmpty()) { show(2); toast("আগে টোকেন দিন"); return; }
        new Thread(() -> {
            try { job.run(); }
            catch (Exception e) { ui.post(() -> toast("হলো না: " + e.getMessage())); }
        }).start();
    }

    private void build() {
        github(() -> {
            api("POST", "/actions/workflows/build-ytp-video.yml/dispatches", new JSONObject().put("ref", "main"));
            ui.post(this::watchSoon);
        });
    }

    /** a new run takes a few seconds to appear on GitHub */
    private void watchSoon() {
        buildState.setText("⏳ শুরু হচ্ছে…");
        buildBar.setVisibility(View.VISIBLE);
        buildSteps.setText("");
        ui.removeCallbacks(watcher);
        ui.postDelayed(watcher, 8000);
    }

    private final Runnable watcher = this::watch;

    private void watch() {
        if (closed || token().isEmpty() || polling) return;
        polling = true;
        ui.removeCallbacks(watcher);
        new Thread(() -> {
            try {
                JSONArray runs = new JSONObject(api("GET", RUNS, null)).getJSONArray("workflow_runs");
                if (runs.length() == 0) { ui.post(() -> { polling = false; buildState.setText("এখনো কোনো বিল্ড নেই"); }); return; }
                JSONObject run = runs.getJSONObject(0);
                boolean done = "completed".equals(run.getString("status"));
                String result = run.optString("conclusion");
                StringBuilder steps = new StringBuilder();
                JSONArray jobs = new JSONObject(api("GET", "/actions/runs/" + run.getLong("id") + "/jobs", null)).getJSONArray("jobs");
                if (jobs.length() > 0) {
                    JSONArray all = jobs.getJSONObject(0).getJSONArray("steps");
                    for (int i = 0; i < all.length(); i++) {
                        JSONObject s = all.getJSONObject(i);
                        String c = s.optString("conclusion"), st = s.optString("status");
                        steps.append("success".equals(c) ? "✅ " : "failure".equals(c) ? "❌ " : "in_progress".equals(st) ? "⏳ " : "○ ")
                                .append(s.getString("name")).append('\n');
                    }
                }
                String title = "#" + run.getInt("run_number") + " " + (!done ? "⏳ চলছে (প্রায় ৪ মিনিট)" : "success".equals(result) ? "✅ সফল" : "cancelled".equals(result) ? "বাতিল" : "❌ ব্যর্থ");
                ui.post(() -> {
                    polling = false;
                    buildState.setText(title);
                    buildSteps.setText(steps.toString().trim());
                    buildBar.setVisibility(done ? View.GONE : View.VISIBLE);
                    if (!done) ui.postDelayed(watcher, 10000);
                    else if ("success".equals(result)) refresh();
                });
            } catch (Exception e) {
                ui.post(() -> { polling = false; buildState.setText("জানা গেল না"); buildSteps.setText(e.getMessage()); buildBar.setVisibility(View.GONE); });
            }
        }).start();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    @Override protected void onPause() { super.onPause(); position = video.getCurrentPosition(); video.pause(); }

    @Override protected void onResume() { super.onResume(); if (position > 0 && !current.isEmpty()) video.seekTo(position); }

    @Override protected void onDestroy() { closed = true; ui.removeCallbacksAndMessages(null); super.onDestroy(); }
}
