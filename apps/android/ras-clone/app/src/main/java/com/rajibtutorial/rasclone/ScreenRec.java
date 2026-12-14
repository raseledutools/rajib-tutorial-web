package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.media.MediaRecorder;
import android.media.MediaScannerConnection;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.DisplayMetrics;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Records the show as an MP4. Android 10+: the screen with the phone's own sound ({@link InternalAv}).
 * Older phones, or if that cannot start: the sound is picked up by the microphone (speaker has to be on).
 * All calls are on the UI thread.
 */
final class ScreenRec {

    interface Listener {
        void state(boolean on);
        void note(String bn, String en);
        void shorts(boolean ready);
    }

    private final Activity act;
    private final Listener out;
    private MediaProjection projection;
    private VirtualDisplay display;
    private MediaRecorder rec;          // microphone way
    private InternalAv av;              // internal sound way
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable clipEnd = () -> stop(true);
    private File file;

    // ---- shorts: the last finished recording is kept so it can be cut into short clips at speech boundaries ----
    private volatile long recStartMs;
    private final List<Long> marks = new ArrayList<>();   // start of every speech, ms since the recording began
    private volatile File lastRec;
    private volatile List<Long> lastMarks = new ArrayList<>();
    private volatile long lastDurMs;

    /** Called whenever a new speech starts (any thread). */
    void mark() {
        if (!active()) return;
        synchronized (marks) {
            marks.add(System.currentTimeMillis() - recStartMs);
        }
    }

    ScreenRec(Activity act, Listener out) {
        this.act = act;
        this.out = out;
    }

    boolean active() {
        return rec != null || av != null;
    }

    Intent consentIntent() {
        return ((MediaProjectionManager) act.getSystemService(Activity.MEDIA_PROJECTION_SERVICE)).createScreenCaptureIntent();
    }

    /** After the person allowed the capture. maxMs 0 = until stopped. */
    void start(int result, Intent data, int maxMs) {
        try {
            DisplayMetrics m = new DisplayMetrics();
            act.getWindowManager().getDefaultDisplay().getRealMetrics(m);
            float k = Math.min(1f, 720f / Math.min(m.widthPixels, m.heightPixels));
            int w = Math.round(m.widthPixels * k) / 16 * 16, h = Math.round(m.heightPixels * k) / 16 * 16;
            file = new File(act.getExternalCacheDir(), "RasTalk_" + System.currentTimeMillis() + ".mp4");
            recStartMs = System.currentTimeMillis();
            synchronized (marks) {
                marks.clear();
            }
            projection = ((MediaProjectionManager) act.getSystemService(Activity.MEDIA_PROJECTION_SERVICE)).getMediaProjection(result, data);
            projection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {   // stopped from the system's own notification
                    ScreenRec.this.stop(false);
                }
            }, main);
            android.view.Surface surface = null;
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    av = new InternalAv(projection, file, w, h);
                    surface = av.surface();
                } catch (Throwable e) {
                    av = null;   // fall back to the microphone
                }
            }
            if (av == null) surface = micRecorder(w, h);
            display = projection.createVirtualDisplay("RasTalk", w, h, m.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null);
            if (av != null) av.start();
            else rec.start();
            if (maxMs > 0) main.postDelayed(clipEnd, maxMs);
            out.state(true);
            String bn = av != null ? "" : " (mic দিয়ে, স্পিকার চালু রাখুন)", en = av != null ? "" : " (by microphone, keep the speaker on)";
            out.note((maxMs > 0 ? "⭐ ৩০ সেকেন্ডের clip রেকর্ড হচ্ছে" : "🔴 ভিডিও রেকর্ড হচ্ছে") + bn,
                    (maxMs > 0 ? "⭐ Recording a 30 second clip" : "🔴 Recording video") + en);
        } catch (Throwable e) {
            if (av != null) av.release();
            av = null;
            release();
            if (file != null) file.delete();
            out.state(false);
            out.note("ভিডিও রেকর্ড চালু করা যায়নি", "Could not start video recording");
        }
    }

    private android.view.Surface micRecorder(int w, int h) throws Exception {
        MediaRecorder r = new MediaRecorder();
        rec = r;
        r.setAudioSource(MediaRecorder.AudioSource.MIC);
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        r.setVideoSize(w, h);
        r.setVideoFrameRate(30);
        r.setVideoEncodingBitRate(4000000);
        r.setAudioEncodingBitRate(128000);
        r.setAudioSamplingRate(44100);
        r.setOutputFile(file.getAbsolutePath());
        r.prepare();
        return r.getSurface();
    }

    /** Ends the recording, saves it where the gallery sees it and (if share) opens the share sheet. */
    void stop(boolean share) {
        if (!active()) return;
        main.removeCallbacks(clipEnd);
        boolean ok = true;
        InternalAv internal = av;
        av = null;
        if (internal != null) {
            ok = internal.stop();
            if (ok && !internal.heard()) out.note("ভিডিওতে ভেতরের আওয়াজ ধরা পড়েনি", "No internal sound was captured in the video");
        } else {
            try {
                rec.stop();
            } catch (Throwable e) {
                ok = false;   // stopped too soon: nothing usable was written
            }
        }
        release();
        out.state(false);
        final File f = file;
        if (!ok) {
            f.delete();
            out.note("ভিডিও খুব ছোট ছিল, সেভ হয়নি", "The video was too short to save");
            return;
        }
        final long dur = System.currentTimeMillis() - recStartMs;
        final List<Long> mk;
        synchronized (marks) {
            mk = new ArrayList<>(marks);
        }
        new Thread(() -> {
            File keep = new File(f.getParentFile(), "last_rec.mp4");   // kept (not deleted) so shorts can be cut from it later
            if (keep.exists()) keep.delete();
            File copy = new File(f.getParentFile(), "tmp_" + f.getName());
            try (InputStream in = new FileInputStream(f); OutputStream o = new java.io.FileOutputStream(copy)) {
                copy(in, o);
                if (copy.renameTo(keep)) {
                    lastRec = keep;
                    lastMarks = mk;
                    lastDurMs = dur;
                    out.shorts(true);
                }
            } catch (Throwable ignored) {
                copy.delete();
            }
            save(f, share);
        }).start();
    }

    // ================= shorts =================

    /** Cut points: speech boundaries grouped into clips of about 20-58 s (a very long speech is cut every 58 s). */
    static List<long[]> plan(List<Long> marks, long durMs) {
        final long MIN = 20000, MAX = 58000;
        List<Long> b = new ArrayList<>();
        for (long m : marks) if (m > 0 && m < durMs) b.add(m);
        java.util.Collections.sort(b);
        b.add(durMs);
        List<long[]> out = new ArrayList<>();
        long segStart = 0, last = 0;
        for (long x : b) {
            if (x - segStart > MAX) {
                long end = (last - segStart >= MIN) ? last : Math.min(x, segStart + MAX);
                out.add(new long[]{segStart, end});
                segStart = end;
                while (x - segStart > MAX) {
                    out.add(new long[]{segStart, segStart + MAX});
                    segStart += MAX;
                }
            }
            last = x;
        }
        if (durMs - segStart >= 8000) out.add(new long[]{segStart, durMs});
        return out;
    }

    /** Cuts the last recording into shorts (no re-encoding, so it is fast), saves them to Movies/RasTalk/Shorts and offers to share. */
    void makeShorts() {
        final File src = lastRec;
        if (src == null || !src.exists()) {
            out.note("আগে 🔴 দিয়ে পুরো শো রেকর্ড করুন, তারপর ✂ চাপুন", "Record the whole show with 🔴 first, then press ✂");
            return;
        }
        final List<long[]> pl = plan(lastMarks, lastDurMs);
        if (pl.isEmpty()) {
            out.note("ভিডিওটা শর্টস বানানোর জন্য খুব ছোট", "The video is too short for shorts");
            return;
        }
        out.note("✂ " + pl.size() + "টা শর্ট বানানো হচ্ছে…", "✂ Making " + pl.size() + " shorts…");
        new Thread(() -> {
            ArrayList<Uri> uris = new ArrayList<>();
            long stamp = System.currentTimeMillis();
            int i = 0;
            for (long[] p : pl) {
                i++;
                File o = new File(src.getParentFile(), "RasShort_" + stamp + "_" + i + ".mp4");
                try {
                    if (cut(src, o, p[0] * 1000L, p[1] * 1000L)) {
                        Uri u = saveShort(o);
                        if (u != null) uris.add(u);
                    }
                } catch (Throwable ignored) {
                }
                o.delete();
            }
            if (uris.isEmpty()) {
                out.note("শর্ট বানানো যায়নি", "Could not make the shorts");
                return;
            }
            out.note("✂ " + uris.size() + "টা শর্ট সেভ হয়েছে: Movies/RasTalk/Shorts", "✂ " + uris.size() + " shorts saved: Movies/RasTalk/Shorts");
            act.runOnUiThread(() -> {
                try {
                    Intent in = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("video/mp4").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivity(Intent.createChooser(in, "শর্টস শেয়ার করুন"));
                } catch (Throwable ignored) {
                }
            });
        }).start();
    }

    /** Copies [startUs, endUs] of the file into a new MP4 without re-encoding (starts at the key frame before startUs). */
    private static boolean cut(File in, File to, long startUs, long endUs) {
        MediaExtractor ex = new MediaExtractor();
        MediaMuxer mux = null;
        boolean started = false;
        try {
            ex.setDataSource(in.getAbsolutePath());
            mux = new MediaMuxer(to.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int n = ex.getTrackCount();
            int[] map = new int[n];
            for (int i = 0; i < n; i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && (mime.startsWith("video/") || mime.startsWith("audio/"))) {
                    ex.selectTrack(i);
                    map[i] = mux.addTrack(f);
                } else map[i] = -1;
            }
            try {
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                r.setDataSource(in.getAbsolutePath());
                String rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                r.release();
                if (rot != null) mux.setOrientationHint(Integer.parseInt(rot));
            } catch (Throwable ignored) {
            }
            mux.start();
            started = true;
            ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            ByteBuffer buf = ByteBuffer.allocate(2 * 1024 * 1024);
            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            long base = -1;
            int written = 0;
            while (true) {
                buf.clear();
                int size = ex.readSampleData(buf, 0);
                if (size < 0) break;
                long t = ex.getSampleTime();
                if (t > endUs) break;
                int tr = ex.getSampleTrackIndex();
                if (tr >= 0 && map[tr] >= 0) {
                    if (base < 0) base = t;
                    bi.offset = 0;
                    bi.size = size;
                    bi.presentationTimeUs = Math.max(0, t - base);
                    bi.flags = (ex.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                    mux.writeSampleData(map[tr], buf, bi);
                    written++;
                }
                ex.advance();
            }
            return written > 0;
        } catch (Throwable e) {
            return false;
        } finally {
            try {
                if (mux != null) {
                    if (started) mux.stop();
                    mux.release();
                }
            } catch (Throwable ignored) {
            }
            ex.release();
        }
    }

    private Uri saveShort(File f) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put("_display_name", f.getName());
            v.put("mime_type", "video/mp4");
            v.put("relative_path", "Movies/RasTalk/Shorts");
            Uri u = act.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
            try (InputStream in = new FileInputStream(f); OutputStream o = act.getContentResolver().openOutputStream(u)) {
                copy(in, o);
            }
            return u;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "RasTalk/Shorts");
        dir.mkdirs();
        File to = new File(dir, f.getName());
        try (InputStream in = new FileInputStream(f); OutputStream o = new java.io.FileOutputStream(to)) {
            copy(in, o);
        }
        final Uri[] res = new Uri[1];
        final java.util.concurrent.CountDownLatch cl = new java.util.concurrent.CountDownLatch(1);
        MediaScannerConnection.scanFile(act, new String[]{to.getAbsolutePath()}, new String[]{"video/mp4"}, (path, u) -> {
            res[0] = u;
            cl.countDown();
        });
        cl.await(5, java.util.concurrent.TimeUnit.SECONDS);
        return res[0];
    }

    private void release() {
        try {
            if (display != null) display.release();
        } catch (Throwable ignored) {
        }
        MediaRecorder r = rec;
        rec = null;
        display = null;
        try {
            if (r != null) r.release();
        } catch (Throwable ignored) {
        }
        MediaProjection p = projection;
        projection = null;
        try {
            if (p != null) p.stop();
        } catch (Throwable ignored) {
        }
    }

    private void save(File f, boolean share) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put("_display_name", f.getName());
                v.put("mime_type", "video/mp4");
                v.put("relative_path", "Movies/RasTalk");
                Uri u = act.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
                try (InputStream in = new FileInputStream(f); OutputStream o = act.getContentResolver().openOutputStream(u)) {
                    copy(in, o);
                }
                f.delete();
                done(u, share);
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "RasTalk");
                dir.mkdirs();
                File to = new File(dir, f.getName());
                try (InputStream in = new FileInputStream(f); OutputStream o = new java.io.FileOutputStream(to)) {
                    copy(in, o);
                }
                f.delete();
                MediaScannerConnection.scanFile(act, new String[]{to.getAbsolutePath()}, new String[]{"video/mp4"},
                        (path, u) -> done(u, share));
            }
        } catch (Throwable e) {
            out.note("ভিডিও সেভ করা যায়নি", "Could not save the video");
        }
    }

    private void done(Uri u, boolean share) {
        out.note("🎬 ভিডিও সেভ হয়েছে: Movies/RasTalk", "🎬 Video saved: Movies/RasTalk");
        if (!share || u == null) return;
        act.runOnUiThread(() -> {
            try {
                Intent i = new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, u)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                act.startActivity(Intent.createChooser(i, "ভিডিও শেয়ার করুন"));
            } catch (Throwable ignored) {
            }
        });
    }

    private static void copy(InputStream in, OutputStream o) throws java.io.IOException {
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
    }
}
