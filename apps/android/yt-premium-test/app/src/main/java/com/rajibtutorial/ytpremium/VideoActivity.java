package com.rajibtutorial.ytpremium;

import android.app.Activity;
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
        setContentView(root);
        new Thread(this::fetch).start();
    }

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
