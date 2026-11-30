package com.rajibtutorial.ytpremium;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Return YouTube Dislike: like / dislike counts of a video (community API, YouTube itself no longer shows dislikes). */
final class Ryd {
    private Ryd() {}

    static final class V {
        final long likes, dislikes;
        V(long l, long d) { likes = l; dislikes = d; }
    }

    interface Cb { void got(V v); }

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Map<String, V> MEM = new LinkedHashMap<String, V>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, V> e) { return size() > 60; }
    };
    private static final Set<String> BUSY = new HashSet<>();

    static V cached(String id) {
        synchronized (MEM) { return MEM.get(id); }
    }

    /** result is delivered on the main thread (also straight away when it is already known); silent on failure */
    static void fetch(final String id, final Cb cb) {
        V c = cached(id);
        if (c != null) { if (cb != null) cb.got(c); return; }
        synchronized (BUSY) { if (!BUSY.add(id)) return; }
        new Thread(() -> {
            V v = null;
            try { v = load(id); } catch (Exception ignored) { }
            synchronized (BUSY) { BUSY.remove(id); }
            if (v == null) return;
            synchronized (MEM) { MEM.put(id, v); }
            final V r = v;
            H.post(() -> { if (cb != null) cb.got(r); });
        }).start();
    }

    private static V load(String id) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://returnyoutubedislikeapi.com/votes?videoId=" + id).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "YTPremium/1.0 (Android)");
            if (c.getResponseCode() != 200) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[2048];
                int n;
                while ((n = in.read(buf)) != -1) bo.write(buf, 0, n);
            }
            JSONObject o = new JSONObject(new String(bo.toByteArray(), StandardCharsets.UTF_8));
            long l = o.optLong("likes", -1), d = o.optLong("dislikes", -1);
            if (l < 0 && d < 0) return null;
            return new V(l, d);
        } finally { c.disconnect(); }
    }

    static String fmt(long n) {
        if (n < 0) return "–";
        if (n < 1000) return String.valueOf(n);
        if (n < 1000000) return trim(n / 1000.0) + "K";
        if (n < 1000000000L) return trim(n / 1000000.0) + "M";
        return trim(n / 1000000000.0) + "B";
    }

    private static String trim(double v) {
        String s = v >= 100 ? String.valueOf(Math.round(v)) : String.format(java.util.Locale.US, "%.1f", v);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    static String line(V v) {
        return "👍 " + fmt(v.likes) + "     👎 " + fmt(v.dislikes);
    }

    /** for the web player's page: "" while loading / unknown */
    static String text(String id) {
        V v = cached(id);
        if (v != null) return line(v);
        fetch(id, null);
        return "";
    }
}
