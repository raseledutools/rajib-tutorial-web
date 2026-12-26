package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.text.InputType;
import android.util.Base64;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Downloads the video built by GitHub Actions (release "ytp-video") once, then plays it, offline too. */
public class VideoActivity extends Activity {
    private static final String BASE = "https://github.com/raseledutools/rajib-tutorial-web/releases/download/ytp-video/";
    private static final String API = "https://api.github.com/repos/raseledutools/rajib-tutorial-web";
    private static final String SCRIPT = "/contents/apps/android/yt-premium-test/video/narration.txt";
    private volatile boolean loading;
    private VideoView video;
    private TextView status;
    private volatile boolean closed;
    private int position;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        video = new VideoView(this);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        status.setText("ভিডিও আনা হচ্ছে…");
        root.addView(status, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.BLACK);
        page.addView(root, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout bar = new LinearLayout(this);
        button(bar, "🔑 টোকেন", this::askToken);
        button(bar, "📝 স্ক্রিপ্ট", this::loadScript);
        button(bar, "🔨 বিল্ড", this::build);
        button(bar, "📊 অবস্থা", this::buildStatus);
        button(bar, "⟳ আনুন", this::reload);
        button(bar, "💾 সেভ", this::saveToPhone);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.addView(bar);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        setContentView(page);
        reload();
    }

    private void button(LinearLayout bar, String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        bar.addView(b);
    }

    private void reload() {
        if (loading) return;
        loading = true;
        video.stopPlayback();
        position = 0;
        status.setText("ভিডিও আনা হচ্ছে…");
        new Thread(() -> { fetch(); loading = false; }).start();
    }

    private void saveToPhone() {
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(BASE + "presentation.mp4"));
            r.setTitle("presentation.mp4");
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            if (Build.VERSION.SDK_INT >= 29) r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "presentation.mp4");
            else r.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "presentation.mp4");
            ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
            toast("ডাউনলোড শুরু হয়েছে");
        } catch (Exception e) {
            toast("সেভ হলো না: " + e.getMessage());
        }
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

    private static HttpURLConnection open(String name) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + name).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
        return c;
    }

    private void fetch() {
        File file = new File(getFilesDir(), "presentation.mp4");
        String have = getSharedPreferences("ytp_video", MODE_PRIVATE).getString("version", "");
        try {
            String latest;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(open("video-version.txt").getInputStream()))) {
                latest = r.readLine().trim();
            }
            if (!file.exists() || !latest.equals(have)) {
                File part = new File(getFilesDir(), "presentation.part");
                HttpURLConnection c = open("presentation.mp4");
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
                        if (pct != shown) {
                            shown = pct;
                            runOnUiThread(() -> status.setText("ডাউনলোড হচ্ছে… " + pct + "%"));
                        }
                    }
                }
                if (total > 0 && done != total) throw new Exception("incomplete");
                if (!part.renameTo(file)) throw new Exception("save failed");
                getSharedPreferences("ytp_video", MODE_PRIVATE).edit().putString("version", latest).apply();
            }
        } catch (Exception e) {
            if (!file.exists()) {
                runOnUiThread(() -> status.setText("ভিডিও আনা গেল না। ইন্টারনেট দেখে আবার খুলুন।\n" + e.getMessage()));
                return;
            }
        }
        runOnUiThread(() -> play(file));
    }

    private void play(File file) {
        if (closed) return;
        status.setText("");
        MediaController controls = new MediaController(this);
        controls.setAnchorView(video);
        video.setMediaController(controls);
        video.setVideoPath(file.getAbsolutePath());
        video.start();
    }

    @Override protected void onPause() { super.onPause(); position = video.getCurrentPosition(); }

    @Override protected void onResume() { super.onResume(); if (position > 0) { video.seekTo(position); video.start(); } }

    @Override protected void onDestroy() { closed = true; super.onDestroy(); }
}
