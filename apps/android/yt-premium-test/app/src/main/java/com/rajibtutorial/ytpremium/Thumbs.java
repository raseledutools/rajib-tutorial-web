package com.rajibtutorial.ytpremium;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tiny shared thumbnail loader (memory cache + 3 background threads). */
final class Thumbs {
    private Thumbs() {}

    private static final ExecutorService EX = Executors.newFixedThreadPool(3);
    private static final LruCache<String, Bitmap> BMP = new LruCache<>(80);
    private static final Handler H = new Handler(Looper.getMainLooper());

    static String of(String videoId) { return "https://i.ytimg.com/vi/" + videoId + "/mqdefault.jpg"; }

    /** Blocking download (call off the main thread). Returns null on failure. */
    static Bitmap fetch(String url) {
        Bitmap c = BMP.get(url);
        if (c != null) return c;
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(8000);
            h.setReadTimeout(8000);
            try (InputStream in = h.getInputStream()) {
                Bitmap bm = BitmapFactory.decodeStream(in);
                if (bm != null) BMP.put(url, bm);
                return bm;
            } finally { h.disconnect(); }
        } catch (Exception e) {
            return null;
        }
    }

    static void load(final ImageView img, final String url) {
        img.setTag(url);
        Bitmap c = BMP.get(url);
        if (c != null) { img.setImageBitmap(c); return; }
        img.setImageBitmap(null);
        EX.execute(() -> {
            final Bitmap bm = fetch(url);
            if (bm == null) return;
            H.post(() -> { if (url.equals(img.getTag())) img.setImageBitmap(bm); });
        });
    }
}
