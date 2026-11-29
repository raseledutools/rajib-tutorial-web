package com.rajibtutorial.ytpremium;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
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

    // ── thumbnails made from the saved video file itself (Facebook / link videos have no YouTube thumbnail, and it works offline) ──

    /** Blocking (call off the main thread): a frame of the video, cached as a small JPEG. Null on failure. */
    static Bitmap fileThumb(android.content.Context ctx, File video) {
        String key = "f:" + video.getPath() + ":" + video.length();
        Bitmap c = BMP.get(key);
        if (c != null) return c;
        try {
            File dir = new File(ctx.getCacheDir(), "vthumbs");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File cache = new File(dir, Integer.toHexString(key.hashCode()) + ".jpg");
            if (cache.exists() && cache.length() > 0) {
                Bitmap bm = BitmapFactory.decodeFile(cache.getPath());
                if (bm != null) { BMP.put(key, bm); return bm; }
            }
            android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
            Bitmap frame = null;
            try {
                mmr.setDataSource(video.getPath());
                frame = mmr.getFrameAtTime(1000000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (frame == null) frame = mmr.getFrameAtTime();
            } finally {
                try { mmr.release(); } catch (Exception ignored) { }
            }
            if (frame == null) return null;
            if (frame.getWidth() > 400) {
                int h = Math.max(1, frame.getHeight() * 400 / frame.getWidth());
                frame = Bitmap.createScaledBitmap(frame, 400, h, true);
            }
            try (FileOutputStream out = new FileOutputStream(cache)) { frame.compress(Bitmap.CompressFormat.JPEG, 80, out); } catch (Exception ignored) { }
            BMP.put(key, frame);
            return frame;
        } catch (Throwable t) {
            return null;
        }
    }

    /** thumbnail of a saved video file only */
    static void loadFile(final android.content.Context ctx, final ImageView img, final File video) {
        loadWithFallback(ctx, img, null, video);
    }

    /** the network thumbnail when there is one, else (offline / no such thumbnail) a frame of the saved video */
    static void loadWithFallback(final android.content.Context ctx, final ImageView img, final String url, final File video) {
        final String tag = url != null ? url : "f:" + video.getPath();
        img.setTag(tag);
        Bitmap c = url != null ? BMP.get(url) : null;
        if (c != null) { img.setImageBitmap(c); return; }
        img.setImageBitmap(null);
        EX.execute(() -> {
            Bitmap bm = url != null ? fetch(url) : null;
            if (bm == null && video != null) bm = fileThumb(ctx.getApplicationContext(), video);
            if (bm == null) return;
            final Bitmap res = bm;
            H.post(() -> { if (tag.equals(img.getTag())) img.setImageBitmap(res); });
        });
    }
}
