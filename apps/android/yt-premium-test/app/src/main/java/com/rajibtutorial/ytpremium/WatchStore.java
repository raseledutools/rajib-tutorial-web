package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;

/** Facebook watch history: videos played 10+ seconds. Newest first, max 300, the same video moves to the top. Thumbnails are saved as small files, so they stay after the Facebook link expires. */
final class WatchStore {
    private static final String KEY = "fbWatch";
    private static final int MAX = 300;
    private static final Object LOCK = new Object();

    private WatchStore() { }

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("ytp", Context.MODE_PRIVATE); }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "fbwatch");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static JSONArray all(Context c) {
        synchronized (LOCK) {
            try { return new JSONArray(sp(c).getString(KEY, "[]")); } catch (Exception e) { return new JSONArray(); }
        }
    }

    /** adds (or moves to the top) right away; the thumbnail is downloaded in the background and added when it is there */
    static void add(final Context app, final String url, String title, String author, final String thumbUrl) {
        synchronized (LOCK) {
            try {
                JSONArray old = all(app);
                String keepFile = "";
                JSONArray out = new JSONArray();
                for (int i = 0; i < old.length(); i++) {
                    JSONObject o = old.optJSONObject(i);
                    if (o == null) continue;
                    if (url.equals(o.optString("u"))) { keepFile = o.optString("tf"); continue; }
                    if (out.length() < MAX - 1) out.put(o);
                }
                JSONObject e = new JSONObject().put("u", url).put("t", title == null ? "" : title).put("a", author == null ? "" : author)
                        .put("th", thumbUrl == null ? "" : thumbUrl).put("tf", keepFile).put("at", System.currentTimeMillis());
                JSONArray res = new JSONArray().put(e);
                for (int i = 0; i < out.length(); i++) res.put(out.get(i));
                sp(app).edit().putString(KEY, res.toString()).apply();
                if (keepFile.isEmpty() && thumbUrl != null && thumbUrl.startsWith("http")) fetchThumb(app, url, thumbUrl);
            } catch (Exception ignored) { }
        }
    }

    private static void fetchThumb(final Context app, final String url, final String thumbUrl) {
        new Thread(() -> {
            try {
                Bitmap bm = Thumbs.fetch(thumbUrl);
                if (bm == null) return;
                int w = 360, h = Math.max(1, bm.getHeight() * w / Math.max(1, bm.getWidth()));
                Bitmap sm = bm.getWidth() > w ? Bitmap.createScaledBitmap(bm, w, h, true) : bm;
                String name = hash(url) + ".jpg";
                try (FileOutputStream f = new FileOutputStream(new File(dir(app), name))) { sm.compress(Bitmap.CompressFormat.JPEG, 82, f); }
                synchronized (LOCK) {
                    JSONArray arr = all(app);
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o != null && url.equals(o.optString("u"))) { o.put("tf", name); break; }
                    }
                    sp(app).edit().putString(KEY, arr.toString()).apply();
                }
            } catch (Exception ignored) { }
        }).start();
    }

    static void remove(Context c, String url) {
        synchronized (LOCK) {
            try {
                JSONArray old = all(c), out = new JSONArray();
                for (int i = 0; i < old.length(); i++) {
                    JSONObject o = old.optJSONObject(i);
                    if (o == null) continue;
                    if (url.equals(o.optString("u"))) { delFile(c, o.optString("tf")); continue; }
                    out.put(o);
                }
                sp(c).edit().putString(KEY, out.toString()).apply();
            } catch (Exception ignored) { }
        }
    }

    static void clear(Context c) {
        synchronized (LOCK) {
            sp(c).edit().remove(KEY).apply();
            File[] fs = dir(c).listFiles();
            if (fs != null) for (File f : fs) f.delete();
        }
    }

    private static void delFile(Context c, String name) {
        if (name != null && !name.isEmpty()) new File(dir(c), name).delete();
    }

    private static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("MD5").digest(s.getBytes("UTF-8"));
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format("%02x", x));
            return b.toString();
        } catch (Exception e) { return String.valueOf(s.hashCode()); }
    }
}
