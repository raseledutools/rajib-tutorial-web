package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.media3.exoplayer.ExoPlayer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * SponsorBlock: sponsor / self-promo / "like and subscribe" parts of a video are skipped automatically.
 * Segments come from the community database (sponsor.ajay.app). Only the first 4 characters of the video id's hash are sent,
 * so the server never learns which video is being watched. Works for the native player everywhere (watch screen, mini player,
 * floating window, screen off) and, through the bridge, for YouTube's own web player.
 */
final class SponsorBlock {
    private SponsorBlock() {}

    static final class Seg {
        final double s, e;
        final String cat;
        Seg(double s, double e, String cat) { this.s = s; this.e = e; this.cat = cat; }
    }

    interface Listener { void skipped(String cat); }

    /** the watch screen shows a small "Skipped ..." hint; with no watch screen a short toast is used */
    static volatile Listener listener;

    private static final String CATS = "[\"sponsor\",\"selfpromo\",\"interaction\"]";
    private static final long CACHE_MS = 7L * 24 * 3600 * 1000;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Map<String, List<Seg>> MEM = new HashMap<>();
    private static final Map<String, Long> FAIL = new HashMap<>();
    private static final Set<String> LOADING = new HashSet<>();
    private static final Set<Integer> DONE = new HashSet<>();
    private static Context app;
    private static boolean started;
    private static String curId = "";

    static void init(Context c) { if (app == null) app = c.getApplicationContext(); }

    static boolean enabled(Context c) {
        return c.getApplicationContext().getSharedPreferences("ytp", Context.MODE_PRIVATE).getBoolean("sbOn", true);
    }

    static void setEnabled(Context c, boolean on) {
        c.getApplicationContext().getSharedPreferences("ytp", Context.MODE_PRIVATE).edit().putBoolean("sbOn", on).apply();
    }

    static String label(String cat) {
        if ("sponsor".equals(cat)) return "sponsor";
        if ("selfpromo".equals(cat)) return "self-promotion";
        if ("interaction".equals(cat)) return "subscribe reminder";
        return cat;
    }

    /** main thread: start the watcher that skips segments of whatever the native player is playing */
    static void start(Context c) {
        init(c);
        if (started) return;
        started = true;
        H.postDelayed(TICK, 600);
    }

    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            try { tick(); } catch (Exception ignored) { }
            H.postDelayed(this, 400);
        }
    };

    private static void tick() {
        if (app == null || !enabled(app)) return;
        ExoPlayer p = NativePlayer.player();
        String id = NativePlayer.id();
        if (p == null || id == null) return;
        if (!id.equals(curId)) { curId = id; DONE.clear(); }
        List<Seg> segs = get(id);
        if (segs == null || segs.isEmpty() || !p.isPlaying()) return;
        double pos = p.getCurrentPosition() / 1000.0;
        for (int i = 0; i < segs.size(); i++) {
            Seg g = segs.get(i);
            if (DONE.contains(i)) continue;
            if (pos >= g.s - 0.3 && pos < g.e - 0.4) {
                DONE.add(i);                                  // each segment is skipped once: rewinding lets you watch it
                long to = (long) (g.e * 1000);
                long dur = p.getDuration();
                if (dur > 0 && to > dur - 300) to = Math.max(0, dur - 300);
                p.seekTo(to);
                Listener l = listener;
                if (l != null) l.skipped(g.cat);
                else Toast.makeText(app, "⏭  Skipped " + label(g.cat), Toast.LENGTH_SHORT).show();
                break;
            }
        }
    }

    /** the segments of a video; null while they are still loading (a background load is started) */
    static List<Seg> get(final String id) {
        if (app == null || id == null || id.isEmpty()) return null;
        synchronized (MEM) {
            if (MEM.containsKey(id)) return MEM.get(id);
            Long f = FAIL.get(id);
            if (f != null && System.currentTimeMillis() - f < 60000) return null;      // failed a moment ago: do not hammer the server
            if (!LOADING.add(id)) return null;
        }
        new Thread(() -> {
            List<Seg> r = null;
            try { r = load(id); } catch (Exception ignored) { }
            synchronized (MEM) {
                LOADING.remove(id);
                if (r != null) MEM.put(id, r); else FAIL.put(id, System.currentTimeMillis());
                if (MEM.size() > 60) MEM.clear();
            }
        }).start();
        return null;
    }

    /** for the web player's page: "" = still loading, "[]" = nothing to skip, else [[start,end,"cat"],...] */
    static String json(String id) {
        if (app == null || !enabled(app)) return "[]";
        List<Seg> l = get(id);
        if (l == null) return "";
        JSONArray a = new JSONArray();
        try {
            for (Seg g : l) a.put(new JSONArray().put(g.s).put(g.e).put(g.cat));
        } catch (Exception ignored) { }
        return a.toString();
    }

    // ── loading (cache on disk, so videos watched once also skip offline) ──

    private static List<Seg> load(String id) throws Exception {
        File dir = new File(app.getFilesDir(), "sb");
        File cf = new File(dir, id + ".json");
        if (cf.isFile() && System.currentTimeMillis() - cf.lastModified() < CACHE_MS) {
            try { return parse(new String(read(new java.io.FileInputStream(cf)), StandardCharsets.UTF_8)); } catch (Exception ignored) { }
        }
        String raw;
        try {
            raw = fetch(id);
        } catch (Exception e) {
            if (cf.isFile()) return parse(new String(read(new java.io.FileInputStream(cf)), StandardCharsets.UTF_8));   // offline: old copy is fine
            throw e;
        }
        List<Seg> out = parse(raw);
        try {
            dir.mkdirs();
            JSONArray a = new JSONArray();
            for (Seg g : out) a.put(new JSONArray().put(g.s).put(g.e).put(g.cat));
            try (FileOutputStream fo = new FileOutputStream(cf)) { fo.write(a.toString().getBytes(StandardCharsets.UTF_8)); }
        } catch (Exception ignored) { }
        return out;
    }

    /** the network answer (list of {videoID, segments}) for the id's hash prefix, reduced to this video as [[s,e,cat],...] */
    private static String fetch(String id) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] h = md.digest(id.getBytes(StandardCharsets.UTF_8));
        String prefix = String.format("%02x%02x", h[0] & 0xff, h[1] & 0xff);
        String url = "https://sponsor.ajay.app/api/skipSegments/" + prefix
            + "?categories=" + URLEncoder.encode(CATS, "UTF-8")
            + "&actionTypes=" + URLEncoder.encode("[\"skip\"]", "UTF-8");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "YTPremium/1.0 (Android)");
            int code = c.getResponseCode();
            if (code == 404) return "[]";                     // nobody has submitted anything for this prefix
            if (code != 200) throw new java.io.IOException("SponsorBlock " + code);
            String body = new String(read(c.getInputStream()), StandardCharsets.UTF_8);
            JSONArray all = new JSONArray(body);
            JSONArray mine = new JSONArray();
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.getJSONObject(i);
                if (!id.equals(o.optString("videoID"))) continue;
                JSONArray ss = o.optJSONArray("segments");
                if (ss == null) continue;
                for (int j = 0; j < ss.length(); j++) {
                    JSONObject s = ss.getJSONObject(j);
                    JSONArray se = s.optJSONArray("segment");
                    if (se == null || se.length() < 2) continue;
                    mine.put(new JSONArray().put(se.getDouble(0)).put(se.getDouble(1)).put(s.optString("category", "sponsor")));
                }
            }
            return mine.toString();
        } finally { c.disconnect(); }
    }

    private static List<Seg> parse(String raw) throws Exception {
        JSONArray a = new JSONArray(raw);
        List<Seg> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONArray t = a.getJSONArray(i);
            double s = t.getDouble(0), e = t.getDouble(1);
            if (e - s < 1.0) continue;
            out.add(new Seg(s, e, t.optString(2, "sponsor")));
        }
        Collections.sort(out, new Comparator<Seg>() {
            @Override public int compare(Seg x, Seg y) { return Double.compare(x.s, y.s); }
        });
        return out;
    }

    private static byte[] read(InputStream in) throws java.io.IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = i.read(buf)) != -1) bo.write(buf, 0, n);
            return bo.toByteArray();
        }
    }
}
