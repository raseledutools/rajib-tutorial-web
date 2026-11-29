package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Save system for the YouTube Premium Test app. Same engine as the course section's VideoCache
 * (YtResolver -> video + audio -> MediaMuxer merge), but without the course-only encryption / 3-day expiry:
 * the finished file is kept in the app's Movies folder until the user deletes it.
 *
 * Downloads go through a queue (2 at a time). A download can be paused and resumed (the finished 2 MB pieces are kept),
 * and "Download only on Wi-Fi" (Settings / Library) holds everything back, and pauses what is running, while the phone is on mobile data.
 * The queue is remembered, so it carries on the next time the app opens. A video can be saved as audio only (M4A).
 */
final class YtSaver {
    private YtSaver() {}

    interface Listener {
        /**
         * Main thread. 0-99 while running, 100 done, -1 error, -2 cancelled,
         * -3 queued, -4 paused, -5 waiting for Wi-Fi.
         */
        void onProgress(String videoId, int percent);
    }

    static final int ST_QUEUED = 0, ST_RUNNING = 1, ST_PAUSED = 2, ST_WIFI = 3;
    private static final int MAX_PARALLEL = 2;
    private static final long MIN_FREE_BYTES = 200L * 1024 * 1024;

    private static final class Job {
        final String id, title, folder;     // folder == null: the main Library list
        final boolean audio;
        final int height;                   // wanted picture height (to pick the same quality again after a restart), 0 = best
        volatile YtResolver.Res res;        // the chosen streams (null = resolve when it starts)
        volatile String src;                // page link of a non-YouTube video (Facebook ...), null for YouTube
        volatile int state = ST_QUEUED, pct;
        volatile boolean cancel, pauseReq, auto, resumed, retried;
        /** finished 2 MB pieces (file index << 48 | piece number): what a resume does not download again */
        final Set<Long> doneKeys = Collections.newSetFromMap(new ConcurrentHashMap<Long, Boolean>());

        Job(String id, String title, boolean audio, int height, String folder) {
            this.id = id;
            this.title = safeName(title);
            this.audio = audio;
            this.height = height;
            this.folder = folder;
        }
    }

    private static final Map<String, Job> JOBS = new LinkedHashMap<>();         // queue order = insertion order; guard with synchronized (JOBS)
    private static final Map<String, String> sError = new ConcurrentHashMap<>();
    private static final Map<String, Listener> sListeners = new ConcurrentHashMap<>();
    private static final ExecutorService EX = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Context sApp;
    private static boolean restored, watching;

    // ── public API ──────────────────────────────────────────────────────────

    static File dir(Context ctx) {
        File d = ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        if (d == null) d = new File(ctx.getFilesDir(), "saved");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** The saved video (mp4) for this video id, in the Library or any of its folders, or null. */
    static File find(Context ctx, String id) { return Lib.find(ctx, id, "mp4"); }

    /** The saved audio (m4a) for this video id, or null. */
    static File findAudio(Context ctx, String id) { return Lib.find(ctx, id, "m4a"); }

    /** What can be played offline: the video if there is one, else the audio. */
    static File findPlayable(Context ctx, String id) {
        File f = find(ctx, id);
        return f != null ? f : findAudio(ctx, id);
    }

    private static Job job(String id) { synchronized (JOBS) { return JOBS.get(id); } }

    /** true while the video is in the queue (waiting, running, paused) */
    static boolean isDownloading(String id) { return job(id) != null; }
    static int progress(String id) { Job j = job(id); return j == null ? -1 : j.pct; }
    static int state(String id) { Job j = job(id); return j == null ? -1 : j.state; }
    static boolean isAudioJob(String id) { Job j = job(id); return j != null && j.audio; }
    static boolean anyRunning() { synchronized (JOBS) { return !JOBS.isEmpty(); } }
    /** ids in the queue, in order */
    static List<String> active() { synchronized (JOBS) { return new ArrayList<>(JOBS.keySet()); } }
    static String titleOf(String id) { Job j = job(id); return j == null ? id : j.title; }
    static String lastError(String id) { String e = sError.get(id); return e == null ? "Download failed" : e; }
    static void setListener(String id, Listener l) { if (l == null) sListeners.remove(id); else sListeners.put(id, l); }

    /** short status for a Save button: "⏳ 45%", "🕓 Queued", ... (null when not in the queue) */
    static String label(String id) {
        Job j = job(id);
        if (j == null) return null;
        switch (j.state) {
            case ST_QUEUED: return "🕓  Queued";
            case ST_PAUSED: return "⏸  Paused " + Math.max(0, j.pct) + "%";
            case ST_WIFI: return "📶  Waiting for Wi-Fi";
            default: return "⏳  " + Math.max(0, j.pct) + "%";
        }
    }

    static String safeName(String title) {
        String t = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|\\r\\n\\[\\]]", " ").replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) t = "video";
        return t.length() > 80 ? t.substring(0, 80).trim() : t;
    }

    static void start(Context ctx, String id, String title, Listener l) { start(ctx, id, title, null, l); }

    static void start(Context ctx, String id, String title, YtResolver.Res chosen, Listener l) {
        start(ctx, id, title, chosen, false, 0, null, l);
    }

    /**
     * Adds a download to the queue. `chosen` = the stream picked in the quality list (null: best available),
     * `audio` = save only the sound (M4A), `height` = the picked picture height, `folder` = Library folder or null.
     */
    static void start(Context ctx, String id, String title, YtResolver.Res chosen, boolean audio, int height, String folder, Listener l) {
        sApp = ctx.getApplicationContext();
        if (l != null) sListeners.put(id, l);
        if ((audio ? findAudio(sApp, id) : find(sApp, id)) != null) { notifyL(id, title, 100); return; }
        Job j = new Job(id, title, audio, height, folder);
        j.res = chosen;
        synchronized (JOBS) {
            if (JOBS.containsKey(id)) return;
            JOBS.put(id, j);
        }
        sError.remove(id);
        watchNetwork(sApp);
        persist();
        notifyState(j);
        pump();
    }

    /** Queue a video from a shared page link that is not YouTube (Facebook ...). `res` = its direct file link. */
    static void startExternal(Context ctx, String id, String title, String src, YtResolver.Res res, Listener l) {
        sApp = ctx.getApplicationContext();
        if (l != null) sListeners.put(id, l);
        if (find(sApp, id) != null) { notifyL(id, title, 100); return; }
        Job j = new Job(id, title, false, 0, null);
        j.res = res;
        j.src = src;
        synchronized (JOBS) {
            if (JOBS.containsKey(id)) return;
            JOBS.put(id, j);
        }
        sError.remove(id);
        watchNetwork(sApp);
        persist();
        notifyState(j);
        pump();
    }

    static void pause(String id) {
        Job j = job(id);
        if (j == null) return;
        synchronized (JOBS) {
            if (j.state == ST_RUNNING) { j.auto = false; j.pauseReq = true; }          // the worker stops at its next read
            else if (j.state == ST_QUEUED || j.state == ST_WIFI) j.state = ST_PAUSED;
        }
        persist();
        notifyState(j);
        pump();
    }

    static void resume(String id) {
        Job j = job(id);
        if (j == null) return;
        synchronized (JOBS) {
            if (j.state == ST_PAUSED) { j.state = ST_QUEUED; j.pauseReq = false; }
            else if (j.state == ST_RUNNING && j.pauseReq) { j.pauseReq = false; j.auto = false; }
        }
        persist();
        pump();
    }

    static void cancel(String id) {
        Job j = job(id);
        if (j == null) return;
        j.cancel = true;
        boolean idle;
        synchronized (JOBS) {
            idle = j.state != ST_RUNNING;                // a running one cancels itself at its next read
        }
        if (idle) {
            Context a = sApp;
            if (a != null) deleteTmps(a, j);
            synchronized (JOBS) { JOBS.remove(id); }
            persist();
            notifyL(id, j.title, -2);
            pump();
        }
    }

    /** Call once at app start: puts the queue of the last run back (it starts from the beginning of each file). */
    static void restore(Context ctx) {
        synchronized (YtSaver.class) {
            if (restored) return;
            restored = true;
        }
        sApp = ctx.getApplicationContext();
        try {
            JSONArray arr = new JSONArray(sApp.getSharedPreferences("ytp_queue", Context.MODE_PRIVATE).getString("jobs", "[]"));
            if (arr.length() == 0) return;
            File[] old = dir(sApp).listFiles();
            if (old != null) for (File f : old) if (f.getName().startsWith(".tmp_")) //noinspection ResultOfMethodCallIgnored
                f.delete();
            synchronized (JOBS) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    String folder = o.optString("folder", "");
                    Job j = new Job(o.getString("id"), o.optString("title", "video"), o.optBoolean("audio"), o.optInt("h"), folder.isEmpty() ? null : folder);
                    if (JOBS.containsKey(j.id)) continue;
                    j.resumed = true;
                    String src = o.optString("src", "");
                    if (!src.isEmpty()) j.src = src;
                    if (o.optBoolean("paused")) j.state = ST_PAUSED;
                    JOBS.put(j.id, j);
                }
            }
            watchNetwork(sApp);
            pump();
        } catch (Exception ignored) { }
    }

    // ── network: "Download only on Wi-Fi" ───────────────────────────────────

    static boolean wifiOnly(Context c) {
        return c.getApplicationContext().getSharedPreferences("ytp", Context.MODE_PRIVATE).getBoolean("wifiOnly", false);
    }

    /** Wi-Fi or ethernet (not mobile data) */
    static boolean onWifi(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            if (Build.VERSION.SDK_INT >= 23) {
                Network n = cm.getActiveNetwork();
                if (n == null) return false;
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                return nc != null && (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
            }
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && (ni.getType() == ConnectivityManager.TYPE_WIFI || ni.getType() == ConnectivityManager.TYPE_ETHERNET);
        } catch (Exception e) {
            return true;                                   // cannot tell: do not block the user
        }
    }

    private static synchronized void watchNetwork(Context c) {
        if (watching) return;
        watching = true;
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            cm.registerNetworkCallback(new NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
                new ConnectivityManager.NetworkCallback() {
                    @Override public void onAvailable(Network n) { pump(); }
                    @Override public void onLost(Network n) { pump(); }
                    @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities nc) { pump(); }
                });
        } catch (Exception ignored) { }
    }

    // ── queue ───────────────────────────────────────────────────────────────

    /** Starts what may start (2 at a time), holds everything while Wi-Fi only is on and there is no Wi-Fi. Safe to call any time. */
    static void pump() {
        final Context app = sApp;
        if (app == null) return;
        final List<Job> go = new ArrayList<>(), changed = new ArrayList<>();
        synchronized (JOBS) {
            boolean ok = !wifiOnly(app) || onWifi(app);
            int running = 0;
            for (Job j : JOBS.values()) if (j.state == ST_RUNNING) running++;
            for (Job j : JOBS.values()) {
                if (j.state == ST_WIFI && ok) { j.state = ST_QUEUED; changed.add(j); }
                if (j.state == ST_QUEUED) {
                    if (!ok) { j.state = ST_WIFI; changed.add(j); }
                    else if (running < MAX_PARALLEL) {
                        j.state = ST_RUNNING;
                        j.pauseReq = false;
                        j.auto = false;
                        running++;
                        go.add(j);
                        changed.add(j);
                    }
                } else if (j.state == ST_RUNNING && !ok) {
                    j.auto = true;                         // mobile data now: stop, keep the finished pieces, wait for Wi-Fi
                    j.pauseReq = true;
                }
            }
        }
        for (Job j : changed) notifyState(j);
        for (final Job j : go) EX.execute(() -> run(j));
    }

    private static void persist() {
        Context a = sApp;
        if (a == null) return;
        try {
            JSONArray arr = new JSONArray();
            synchronized (JOBS) {
                for (Job j : JOBS.values()) {
                    JSONObject o = new JSONObject();
                    o.put("id", j.id);
                    o.put("title", j.title);
                    o.put("audio", j.audio);
                    o.put("h", j.height);
                    if (j.folder != null) o.put("folder", j.folder);
                    if (j.src != null) o.put("src", j.src);
                    o.put("paused", j.state == ST_PAUSED);
                    arr.put(o);
                }
            }
            a.getSharedPreferences("ytp_queue", Context.MODE_PRIVATE).edit().putString("jobs", arr.toString()).apply();
        } catch (Exception ignored) { }
    }

    private static void notifyState(Job j) {
        int code = j.state == ST_QUEUED ? -3 : j.state == ST_PAUSED ? -4 : j.state == ST_WIFI ? -5 : Math.max(0, j.pct);
        notifyL(j.id, j.title, code);
    }

    // ── one download ────────────────────────────────────────────────────────

    private static YtResolver.Res resolveFor(Job j) throws Exception {
        if (j.src != null) return ExternalResolver.resolve(j.src).res;      // shared Facebook / web link: look the file up again
        String url = "https://www.youtube.com/watch?v=" + j.id;
        if (j.audio) {
            YtResolver.Opt o = YtResolver.audioOption(url);
            if (o == null) throw new IOException("This video has no audio stream to save");
            return o.res;
        }
        if (j.height > 0) {                                // same quality as the one picked before the restart
            List<YtResolver.Opt> opts = YtResolver.options(url);
            YtResolver.Opt best = null;
            for (YtResolver.Opt o : opts) if (o.height() <= j.height) { best = o; break; }
            if (best == null) best = opts.get(opts.size() - 1);
            return best.res;
        }
        return YtResolver.resolve(url);
    }

    private static void deleteTmps(Context app, Job j) {
        File d = dir(app);
        //noinspection ResultOfMethodCallIgnored
        new File(d, ".tmp_" + j.id + ".v").delete();
        //noinspection ResultOfMethodCallIgnored
        new File(d, ".tmp_" + j.id + ".a").delete();
        //noinspection ResultOfMethodCallIgnored
        new File(d, ".tmp_" + j.id + ".mp4").delete();
        //noinspection ResultOfMethodCallIgnored
        new File(d, ".tmp_" + j.id + ".m4a").delete();
    }

    private static void run(final Job j) {
        final Context app = sApp;
        final String id = j.id;
        final File d = dir(app);
        final String ext = j.audio ? "m4a" : "mp4";
        final File vTmp = new File(d, ".tmp_" + id + ".v");
        final File aTmp = new File(d, ".tmp_" + id + ".a");
        final File mTmp = new File(d, ".tmp_" + id + "." + ext);
        try {
            if (j.res == null) j.res = resolveFor(j);
            checkStop(j);
            YtResolver.Res r = j.res;
            if (!j.audio && r.audioUrl != null) {
                // fast path: video + audio together, each cut into pieces fetched over several connections at once
                boolean fast = false;
                try {
                    fetchParallel(app, j, new String[]{r.url, r.audioUrl}, new File[]{vTmp, aTmp}, 92);
                    fast = true;
                } catch (StopException se) {
                    throw se;
                } catch (Exception ignored) { /* fall back to the old single-connection download */ }
                if (!fast) {
                    j.doneKeys.clear();
                    fetch(app, j, r.url, vTmp, 0, 80);
                    fetch(app, j, r.audioUrl, aTmp, 80, 92);
                }
                setPct(j, 93);
                merge(vTmp, aTmp, mTmp, j);
            } else {
                boolean fast = false;
                try {
                    fetchParallel(app, j, new String[]{r.url}, new File[]{mTmp}, 99);
                    fast = true;
                } catch (StopException se) {
                    throw se;
                } catch (Exception ignored) { }
                if (!fast) { j.doneKeys.clear(); fetch(app, j, r.url, mTmp, 0, 99); }
            }
            File outDir = j.folder == null ? d : Lib.folderDir(app, j.folder);
            File dst = new File(outDir, j.title + " [" + id + "]." + ext);
            if (dst.exists()) //noinspection ResultOfMethodCallIgnored
                dst.delete();
            if (!mTmp.renameTo(dst)) throw new IOException("Could not save file");
            deleteTmps(app, j);
            synchronized (JOBS) { JOBS.remove(id); }
            persist();
            notifyL(id, j.title, 100);
            pump();
        } catch (PausedException pe) {
            // keep the temp files and the list of finished pieces: resume carries on from there
            synchronized (JOBS) {
                j.state = j.auto ? ST_WIFI : ST_PAUSED;
                j.pauseReq = false;
                j.auto = false;
                j.resumed = true;
            }
            persist();
            notifyState(j);
            pump();
        } catch (CancelledException ce) {
            deleteTmps(app, j);
            synchronized (JOBS) { JOBS.remove(id); }
            persist();
            notifyL(id, j.title, -2);
            pump();
        } catch (Exception e) {
            String m = e.getMessage();
            if (!j.retried && j.resumed && j.res != null && m != null && m.contains("403")) {
                // the stream link was made before the pause / restart and has expired: start over once with a fresh link
                j.retried = true;
                j.res = null;
                j.doneKeys.clear();
                deleteTmps(app, j);
                synchronized (JOBS) { j.state = ST_QUEUED; }
                pump();
                return;
            }
            sError.put(id, m == null ? "Could not get video" : m);
            deleteTmps(app, j);
            synchronized (JOBS) { JOBS.remove(id); }
            persist();
            notifyL(id, j.title, -1);
            pump();
        }
    }

    // ── fast download: YouTube slows a single long connection, but serves short ranges (&range=a-b) at full speed.
    //    Cut the files into 2 MB pieces and fetch several at once (video and audio together). A finished piece is
    //    remembered in job.doneKeys, so after a pause only the missing pieces are fetched. ──

    private static final int WORKERS = 6;
    private static final long PIECE = 2L * 1024 * 1024;

    private static final class Piece {
        final int file; final long start, end, key;
        Piece(int file, long start, long end) {
            this.file = file; this.start = start; this.end = end;
            this.key = ((long) file << 48) | (start / PIECE);
        }
    }

    private static void fetchParallel(Context ctx, final Job job, String[] urls, File[] files, int pMax) throws Exception {
        long[] totals = new long[urls.length];
        long grand = 0;
        for (int i = 0; i < urls.length; i++) {
            totals[i] = YtResolver.contentLength(urls[i]);
            if (totals[i] <= 0) throw new IOException("size unknown");
            grand += totals[i];
        }
        boolean resume = !job.doneKeys.isEmpty();
        for (int i = 0; i < files.length && resume; i++) if (!files[i].exists() || files[i].length() != totals[i]) resume = false;
        if (!resume) {
            job.doneKeys.clear();
            checkSpace(ctx, grand);
            for (int i = 0; i < urls.length; i++) {
                if (files[i].exists()) //noinspection ResultOfMethodCallIgnored
                    files[i].delete();
                try (RandomAccessFile raf = new RandomAccessFile(files[i], "rw")) { raf.setLength(totals[i]); }
            }
        }
        final ConcurrentLinkedQueue<Piece> queue = new ConcurrentLinkedQueue<>();
        long already = 0;
        for (int i = 0; i < urls.length; i++) {
            for (long pos = 0; pos < totals[i]; pos += PIECE) {
                Piece pc = new Piece(i, pos, Math.min(totals[i], pos + PIECE) - 1);
                if (job.doneKeys.contains(pc.key)) already += pc.end - pc.start + 1;
                else queue.add(pc);
            }
        }
        final AtomicLong done = new AtomicLong(already);
        final AtomicReference<Throwable> fail = new AtomicReference<>();
        final long total = grand;
        final int pm = pMax;
        final int[] last = {-1};
        final String[] u = urls;
        final File[] f = files;
        int n = Math.min(WORKERS, Math.max(1, queue.size()));
        ExecutorService pool = Executors.newFixedThreadPool(n);
        for (int w = 0; w < n; w++) {
            pool.execute(() -> {
                byte[] buf = new byte[65536];
                Piece pc;
                while (fail.get() == null && (pc = queue.poll()) != null) {
                    int attempt = 0;
                    while (true) {
                        try {
                            checkStop(job);
                            getPiece(u[pc.file], f[pc.file], pc, buf, done, job, total, pm, last);
                            job.doneKeys.add(pc.key);
                            break;
                        } catch (StopException se) {
                            fail.compareAndSet(null, se);
                            return;
                        } catch (Throwable t) {
                            done.addAndGet(-PARTIAL.get().get());           // the failed attempt is counted again on retry
                            if (++attempt >= 3) { fail.compareAndSet(null, t); return; }
                        }
                    }
                }
            });
        }
        pool.shutdown();
        pool.awaitTermination(6, TimeUnit.HOURS);
        Throwable t = fail.get();
        if (t instanceof StopException) throw (StopException) t;
        if (t != null) throw new IOException(String.valueOf(t.getMessage()));
        for (int i = 0; i < files.length; i++) if (files[i].length() != totals[i]) throw new IOException("Connection lost, try again");
    }

    private static final ThreadLocal<AtomicLong> PARTIAL = new ThreadLocal<AtomicLong>() {
        @Override protected AtomicLong initialValue() { return new AtomicLong(); }
    };

    private static long getPiece(String src, File file, Piece pc, byte[] buf, AtomicLong done, Job job, long total, int pMax, int[] last) throws Exception {
        AtomicLong mine = PARTIAL.get();
        mine.set(0);
        HttpURLConnection conn = open(src + "&range=" + pc.start + "-" + pc.end);
        try {
            conn.connect();
            int code = conn.getResponseCode();
            if (code != 200 && code != 206) throw new HttpStatus(code);
            long want = pc.end - pc.start + 1, got = 0;
            try (InputStream in = conn.getInputStream(); RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
                raf.seek(pc.start);
                int n;
                while (got < want && (n = in.read(buf, 0, (int) Math.min(buf.length, want - got))) != -1) {
                    checkStop(job);
                    raf.write(buf, 0, n);
                    got += n;
                    mine.addAndGet(n);
                    long d = done.addAndGet(n);
                    int pct = (int) Math.min(pMax, pMax * d / total);
                    synchronized (last) { if (pct != last[0]) { last[0] = pct; setPct(job, pct); } }
                }
            }
            if (got < want) throw new IOException("Connection lost, try again");
            return got;
        } finally {
            conn.disconnect();
        }
    }

    // ── download helpers (same approach as VideoCache) ──────────────────────

    private static final class HttpStatus extends IOException {
        final int code;
        HttpStatus(int code) { super("Server error " + code); this.code = code; }
    }

    /** thrown inside a download when the user cancelled it or paused it (or Wi-Fi went away) */
    private static class StopException extends RuntimeException { }
    private static final class CancelledException extends StopException { }
    private static final class PausedException extends StopException { }

    private static void checkStop(Job j) {
        if (j.cancel) throw new CancelledException();
        if (j.pauseReq) throw new PausedException();
    }

    /** the last steps (writing the merged file) cannot be paused, only cancelled */
    private static void checkCancel(Job j) {
        if (j.cancel) throw new CancelledException();
    }

    private static void setPct(Job j, int pct) {
        j.pct = pct;
        notifyL(j.id, j.title, pct);
    }

    private static void notifyL(final String id, String title, final int pct) {
        final Listener l = sListeners.get(id);
        if (l != null) MAIN.post(() -> l.onProgress(id, pct));
        if (pct == 100 || pct == -1 || pct == -2) sListeners.remove(id);
        Context a = sApp;
        if (a != null && title != null) Notifs.save(a, id, title, pct);
    }

    private static void checkSpace(Context ctx, long total) throws IOException {
        if (total > 0 && dir(ctx).getUsableSpace() - total < MIN_FREE_BYTES) throw new IOException("Not enough storage space");
    }

    private static void copyStream(InputStream in, FileOutputStream out, Job j, long done0, long total, int p0, int p1) throws IOException {
        byte[] buf = new byte[131072];
        long done = done0;
        int n, last = -1;
        while ((n = in.read(buf)) != -1) {
            checkStop(j);
            out.write(buf, 0, n);
            done += n;
            if (total > 0) {
                int pct = (int) Math.min(p1, p0 + (p1 - p0) * done / total);
                if (pct != last) { last = pct; setPct(j, pct); }
            }
        }
    }

    private static HttpURLConnection open(String src) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(src).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", YtResolver.userAgentFor(src));
        if (src.contains("fbcdn.net") || src.contains("facebook.com")) c.setRequestProperty("Referer", "https://www.facebook.com/");
        return c;
    }

    private static void fetch(Context ctx, Job j, String src, File file, int p0, int p1) throws Exception {
        try {
            fetchOnce(ctx, j, src, file, p0, p1);
        } catch (HttpStatus e) {
            if (e.code != 403) throw e;
            fetchChunked(ctx, j, src, file, p0, p1, e);
        }
    }

    private static void fetchOnce(Context ctx, Job j, String src, File file, int p0, int p1) throws Exception {
        if (file.exists()) //noinspection ResultOfMethodCallIgnored
            file.delete();
        HttpURLConnection conn = open(src);
        try {
            conn.connect();
            int code = conn.getResponseCode();
            if (code != 200 && code != 206) throw new HttpStatus(code);
            long total = conn.getContentLengthLong();
            checkSpace(ctx, total);
            try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(file)) {
                copyStream(in, out, j, 0, total, p0, p1);
            }
            if (total > 0 && file.length() < total) throw new IOException("Connection lost, try again");
        } finally {
            conn.disconnect();
        }
    }

    /** YouTube links that answer 403 work when the file is requested in 4 MB pieces (range= parameter). */
    private static void fetchChunked(Context ctx, Job j, String src, File file, int p0, int p1, HttpStatus first) throws Exception {
        long total = YtResolver.contentLength(src);
        if (total <= 0) throw first;
        checkSpace(ctx, total);
        if (file.exists()) //noinspection ResultOfMethodCallIgnored
            file.delete();
        final long chunk = 4L * 1024 * 1024;
        long pos = 0;
        while (pos < total) {
            checkStop(j);
            long end = Math.min(total, pos + chunk) - 1;
            HttpURLConnection conn = open(src + "&range=" + pos + "-" + end);
            try {
                conn.connect();
                int code = conn.getResponseCode();
                if (code != 200 && code != 206) throw new HttpStatus(code);
                try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(file, true)) {
                    copyStream(in, out, j, pos, total, p0, p1);
                }
            } finally {
                conn.disconnect();
            }
            long now = file.length();
            if (now <= pos) throw new IOException("Connection lost, try again");
            pos = now;
        }
    }

    // ── merge video-only + audio-only into one mp4 (no ffmpeg) ──────────────

    private static int firstTrack(MediaExtractor ex, String prefix) {
        for (int i = 0; i < ex.getTrackCount(); i++) {
            String mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(prefix)) return i;
        }
        return -1;
    }

    private static void merge(File video, File audio, File out, Job j) throws Exception {
        MediaExtractor ve = new MediaExtractor(), ae = new MediaExtractor();
        MediaMuxer mux = null;
        boolean started = false;
        try {
            ve.setDataSource(video.getAbsolutePath());
            ae.setDataSource(audio.getAbsolutePath());
            int vt = firstTrack(ve, "video/"), at = firstTrack(ae, "audio/");
            if (vt < 0 || at < 0) throw new IOException("downloaded file has no video or audio track");
            ve.selectTrack(vt);
            ae.selectTrack(at);
            if (out.exists()) //noinspection ResultOfMethodCallIgnored
                out.delete();
            mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int vi = mux.addTrack(ve.getTrackFormat(vt));
            int ai = mux.addTrack(ae.getTrackFormat(at));
            mux.start();
            started = true;
            copySamples(ve, mux, vi, j);
            copySamples(ae, mux, ai, j);
            mux.stop();
            started = false;
        } finally {
            try { ve.release(); } catch (Exception ignored) { }
            try { ae.release(); } catch (Exception ignored) { }
            if (mux != null) {
                try { if (started) mux.stop(); } catch (Exception ignored) { }
                try { mux.release(); } catch (Exception ignored) { }
            }
        }
    }

    private static void copySamples(MediaExtractor ex, MediaMuxer mux, int track, Job j) {
        ByteBuffer buf = ByteBuffer.allocate(4 * 1024 * 1024);
        MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
        while (true) {
            int size = ex.readSampleData(buf, 0);
            if (size < 0) break;
            checkCancel(j);
            bi.offset = 0;
            bi.size = size;
            bi.presentationTimeUs = ex.getSampleTime();
            bi.flags = (ex.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
            mux.writeSampleData(track, buf, bi);
            ex.advance();
        }
    }
}
