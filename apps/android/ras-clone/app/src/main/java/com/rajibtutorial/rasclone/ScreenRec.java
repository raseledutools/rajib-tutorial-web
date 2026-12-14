package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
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

/**
 * Records the show as an MP4. Android 10+: the screen with the phone's own sound ({@link InternalAv}).
 * Older phones, or if that cannot start: the sound is picked up by the microphone (speaker has to be on).
 * All calls are on the UI thread.
 */
final class ScreenRec {

    interface Listener {
        void state(boolean on);
        void note(String bn, String en);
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
        new Thread(() -> save(f, share)).start();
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
