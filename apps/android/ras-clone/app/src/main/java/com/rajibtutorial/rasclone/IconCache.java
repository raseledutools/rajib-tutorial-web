package com.rajibtutorial.rasclone;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Real website icons, fast: memory cache -> disk cache -> several sources raced in parallel
 * (the first good, large icon wins). Icons older than a week are quietly fetched again, so a site
 * that changes its logo changes here too.
 */
final class IconCache {

    private static final int OUT = 192;
    private static final long MAX_AGE = 7L * 24 * 3600 * 1000;
    private static final long RETRY_AFTER = 2L * 60 * 1000;

    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    private static final ExecutorService RACE = Executors.newCachedThreadPool();
    private static final LruCache<String, Bitmap> MEM = new LruCache<>(96);
    private static final ConcurrentHashMap<String, Object> LOCKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> FAILED = new ConcurrentHashMap<>();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final int[] PALETTE = {0xFF4C7DFF, 0xFFE8895F, 0xFF2E9E6B, 0xFF8E5CD9, 0xFFD6477A, 0xFF1F9FB5};
    private static final Pattern LINK = Pattern.compile("<link\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR = Pattern.compile("([a-zA-Z-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");
    private static final Pattern SIZE = Pattern.compile("(\\d+)x(\\d+)");

    private IconCache() {
    }

    static void async(Runnable r) {
        POOL.execute(r);
    }

    /** Puts the icon on the view: instantly from memory, otherwise a letter now and the real icon as soon as it is ready. */
    static void bind(final Context c, final ImageView v, final SiteStore.Site s) {
        final String host = SiteStore.hostOf(s.url);
        v.setTag(host);
        Bitmap hit = MEM.get(host);
        v.setImageBitmap(hit != null ? hit : letter(s.name, host));
        final Context app = c.getApplicationContext();
        if (hit != null) {
            if (stale(app, host)) POOL.execute(() -> resolve(app, s, true));
            return;
        }
        POOL.execute(() -> {
            final Bitmap b = resolve(app, s, false);
            if (b == null) return;
            UI.post(() -> {
                if (host.equals(v.getTag())) v.setImageBitmap(b);
            });
        });
    }

    /** Called when the home page opens: fetches missing icons and refreshes old ones in the background. */
    static void sync(Context c, List<SiteStore.Site> sites) {
        final Context app = c.getApplicationContext();
        for (final SiteStore.Site s : sites) {
            String host = SiteStore.hostOf(s.url);
            if (MEM.get(host) != null && !stale(app, host)) continue;
            POOL.execute(() -> resolve(app, s, stale(app, SiteStore.hostOf(s.url))));
        }
    }

    static Bitmap resolve(Context c, SiteStore.Site s, boolean force) {
        String host = SiteStore.hostOf(s.url);
        LOCKS.putIfAbsent(host, new Object());
        synchronized (LOCKS.get(host)) {
            File f = file(c, host);
            if (!force) {
                Bitmap m = MEM.get(host);
                if (m != null) return m;
                if (f.exists()) {
                    Bitmap d = BitmapFactory.decodeFile(f.getPath());
                    if (d != null) {
                        MEM.put(host, d);
                        return d;
                    }
                }
            }
            Long failedAt = FAILED.get(host);
            if (failedAt != null && System.currentTimeMillis() - failedAt < RETRY_AFTER) return MEM.get(host);
            Bitmap got = fetch(host, s.url);
            if (got == null) {
                FAILED.put(host, System.currentTimeMillis());
                return MEM.get(host);
            }
            FAILED.remove(host);
            Bitmap shaped = shape(got);
            save(f, shaped);
            MEM.put(host, shaped);
            return shaped;
        }
    }

    static boolean stale(Context c, String host) {
        File f = file(c, host);
        return !f.exists() || System.currentTimeMillis() - f.lastModified() > MAX_AGE;
    }

    // ---------- fetching: every source at once, best one wins ----------

    private static Bitmap fetch(final String host, final String pageUrl) {
        List<Callable<Bitmap>> jobs = new ArrayList<>();
        jobs.add(() -> fromPage(pageUrl));
        jobs.add(() -> download("https://" + host + "/apple-touch-icon.png"));
        jobs.add(() -> download("https://www.google.com/s2/favicons?sz=128&domain=" + host));
        jobs.add(() -> download("https://icons.duckduckgo.com/ip3/" + host + ".ico"));
        jobs.add(() -> download("https://" + host + "/favicon.ico"));
        ExecutorCompletionService<Bitmap> cs = new ExecutorCompletionService<>(RACE);
        List<Future<Bitmap>> futures = new ArrayList<>();
        for (Callable<Bitmap> j : jobs) futures.add(cs.submit(j));
        Bitmap best = null;
        long end = System.currentTimeMillis() + 8000;
        try {
            for (int i = 0; i < jobs.size(); i++) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                Future<Bitmap> done = cs.poll(left, TimeUnit.MILLISECONDS);
                if (done == null) break;
                Bitmap b = null;
                try {
                    b = done.get();
                } catch (ExecutionException ignored) {
                    // this source failed; the others carry on
                }
                if (b == null) continue;
                if (best == null || b.getWidth() > best.getWidth()) best = b;
                if (best.getWidth() >= 120) break; // sharp enough: do not wait for the rest
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        for (Future<Bitmap> f : futures) f.cancel(true);
        return best;
    }

    /** The icon the page itself declares (apple-touch-icon first, else the biggest icon link). */
    private static Bitmap fromPage(String pageUrl) throws Exception {
        byte[] html = bytes(pageUrl, 90_000, 5000);
        if (html == null) return null;
        Matcher links = LINK.matcher(new String(html, "UTF-8"));
        String bestHref = null;
        int bestScore = -1;
        while (links.find()) {
            String rel = null, href = null, sizes = null;
            Matcher a = ATTR.matcher(links.group());
            while (a.find()) {
                String key = a.group(1).toLowerCase();
                String val = a.group(2) != null ? a.group(2) : a.group(3);
                if (key.equals("rel")) rel = val.toLowerCase();
                else if (key.equals("href")) href = val;
                else if (key.equals("sizes")) sizes = val;
            }
            if (rel == null || href == null || !rel.contains("icon")) continue;
            int score = rel.contains("apple-touch-icon") ? 1000 : 0;
            if (sizes != null) {
                Matcher m = SIZE.matcher(sizes);
                if (m.find()) score += Integer.parseInt(m.group(1));
            } else {
                score += 1;
            }
            if (score > bestScore) {
                bestScore = score;
                bestHref = href;
            }
        }
        if (bestHref == null) return null;
        return download(new URL(new URL(pageUrl), bestHref).toString());
    }

    private static Bitmap download(String u) {
        byte[] b = bytes(u, 1_500_000, 5000);
        if (b == null) return null;
        Bitmap bm = BitmapFactory.decodeByteArray(b, 0, b.length);
        return bm != null && bm.getWidth() >= 16 ? bm : null;
    }

    private static byte[] bytes(String u, int max, int timeoutMs) {
        try {
            String cur = u;
            for (int hop = 0; hop < 4; hop++) {
                HttpURLConnection h = (HttpURLConnection) new URL(cur).openConnection();
                h.setConnectTimeout(timeoutMs);
                h.setReadTimeout(timeoutMs);
                h.setInstanceFollowRedirects(false);
                h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
                try {
                    int code = h.getResponseCode();
                    if (code >= 300 && code < 400) {
                        String loc = h.getHeaderField("Location");
                        if (loc == null) return null;
                        cur = new URL(new URL(cur), loc).toString();
                        continue;
                    }
                    if (code != 200) return null;
                    try (InputStream in = h.getInputStream()) {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0 && out.size() < max) out.write(buf, 0, n);
                        return out.toByteArray();
                    }
                } finally {
                    h.disconnect();
                }
            }
        } catch (Exception e) {
            // offline, blocked or slow: this source just yields nothing
        }
        return null;
    }

    // ---------- look ----------

    /** App-icon look: rounded square; transparent logos get a white tile, full-bleed icons fill it. */
    private static Bitmap shape(Bitmap src) {
        int w = src.getWidth();
        int h = src.getHeight();
        boolean opaque = (src.getPixel(0, 0) >>> 24) == 255 && (src.getPixel(w - 1, h - 1) >>> 24) == 255
                && (src.getPixel(w - 1, 0) >>> 24) == 255 && (src.getPixel(0, h - 1) >>> 24) == 255;
        Bitmap out = Bitmap.createBitmap(OUT, OUT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        RectF tile = new RectF(0, 0, OUT, OUT);
        if (opaque) {
            Bitmap scaled = Bitmap.createScaledBitmap(src, OUT, OUT, true);
            p.setShader(new BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(tile, 44, 44, p);
        } else {
            p.setColor(0xFFFFFFFF);
            canvas.drawRoundRect(tile, 44, 44, p);
            int pad = 28;
            int box = OUT - pad * 2;
            float k = Math.min(box / (float) w, box / (float) h);
            int tw = Math.max(1, Math.round(w * k));
            int th = Math.max(1, Math.round(h * k));
            Bitmap scaled = Bitmap.createScaledBitmap(src, tw, th, true);
            canvas.drawBitmap(scaled, (OUT - tw) / 2f, (OUT - th) / 2f, new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        return out;
    }

    /** Placeholder shown for a moment (or when a site has no icon at all): coloured tile with the first letter. */
    static Bitmap letter(String name, String host) {
        Bitmap bmp = Bitmap.createBitmap(OUT, OUT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(PALETTE[(host.hashCode() & 0x7fffffff) % PALETTE.length]);
        canvas.drawRoundRect(new RectF(0, 0, OUT, OUT), 44, 44, p);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(100);
        p.setFakeBoldText(true);
        p.setTextAlign(Paint.Align.CENTER);
        String l = name == null || name.isEmpty() ? "W" : name.substring(0, 1).toUpperCase();
        canvas.drawText(l, OUT / 2f, OUT / 2f - (p.descent() + p.ascent()) / 2f, p);
        return bmp;
    }

    // ---------- disk ----------

    private static File file(Context c, String host) {
        File dir = new File(c.getFilesDir(), "site_icons");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, host.replaceAll("[^a-zA-Z0-9.-]", "_") + ".png");
    }

    private static void save(File f, Bitmap b) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Exception ignored) {
            // no disk cache this time: the icon is still in memory
        }
    }
}
