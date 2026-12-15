package com.rajibtutorial.rasclone;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * The 9:16 reel: the page draws only the 3D scene (with name and subtitle) and encodes it to H.264;
 * this class writes those frames, lays the spoken voice files on the same timeline and joins both into one MP4.
 * No screen capture, no microphone.
 */
final class ReelExport {

    private static final int RATE = 24000, W = 720, H = 1280;

    /** One stretch of one voice file on the video's timeline. */
    private static final class Seg {
        File file;
        float speed, pitch;
        long at, end = Long.MAX_VALUE;   // video time, ms
        long skip;                       // how much of the (already stretched) line was played before "at", ms
    }

    private final File dir, videoFile;
    private final List<Seg> segs = new ArrayList<>();
    private final long t0 = SystemClock.elapsedRealtime();
    private long pausedMs, pausedAt;
    private Seg open;
    private MediaMuxer mux;
    private int track, files;
    private long lastPts = -1;
    private boolean closed;

    ReelExport(Context c) {
        dir = new File(c.getCacheDir(), "reel");
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) f.delete();
        videoFile = new File(dir, "video.mp4");
    }

    private long now() {
        long n = pausedAt > 0 ? pausedAt : SystemClock.elapsedRealtime();
        return n - t0 - pausedMs;
    }

    // ---------- sound ----------

    /** A line starts playing (offsetMs > 0: it was already running when recording began). */
    synchronized void line(byte[] audio, float speed, float pitch, long offsetMs) {
        if (closed || audio == null) return;
        lineStop();
        try {
            File f = new File(dir, "line" + (files++));
            try (OutputStream o = new FileOutputStream(f)) {
                o.write(audio);
            }
            Seg s = new Seg();
            s.file = f;
            s.speed = speed > 0 ? speed : 1;
            s.pitch = pitch > 0 ? pitch : 1;
            s.at = now();
            s.skip = offsetMs;
            segs.add(s);
            open = s;
        } catch (IOException ignored) {
        }
    }

    synchronized void lineStop() {
        if (open != null) open.end = Math.min(open.end, now());
        open = null;
    }

    /** Paused time is left out of the video. */
    synchronized void pause(boolean on) {
        if (on && pausedAt == 0) pausedAt = SystemClock.elapsedRealtime();
        else if (!on && pausedAt > 0) {
            pausedMs += SystemClock.elapsedRealtime() - pausedAt;
            pausedAt = 0;
        }
    }

    // ---------- picture ----------

    /** One H.264 frame in Annex-B form; key frames carry SPS and PPS. */
    synchronized void frame(byte[] d, long ptsUs, boolean key) {
        if (closed) return;
        try {
            List<int[]> nals = nals(d);
            ByteBuffer body = ByteBuffer.allocate(d.length + 64);
            byte[] sps = null, pps = null;
            for (int[] n : nals) {
                int type = d[n[1]] & 31;
                byte[] unit = new byte[4 + n[2] - n[1]];
                unit[3] = 1;
                System.arraycopy(d, n[1], unit, 4, n[2] - n[1]);
                if (type == 7) sps = unit;
                else if (type == 8) pps = unit;
                else body.put(unit);
            }
            if (mux == null) {
                if (!key || sps == null || pps == null) return;
                MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H);
                f.setByteBuffer("csd-0", ByteBuffer.wrap(sps));
                f.setByteBuffer("csd-1", ByteBuffer.wrap(pps));
                mux = new MediaMuxer(videoFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                track = mux.addTrack(f);
                mux.start();
            }
            if (body.position() == 0) return;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            lastPts = Math.max(lastPts + 1000, ptsUs);
            info.set(0, body.position(), lastPts, key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
            body.flip();
            mux.writeSampleData(track, body, info);
        } catch (Throwable ignored) {
        }
    }

    /** {start code position, first byte of the unit, end} for every NAL unit. */
    private static List<int[]> nals(byte[] d) {
        List<int[]> l = new ArrayList<>();
        for (int i = 0; i + 2 < d.length; i++) {
            if (d[i] == 0 && d[i + 1] == 0 && d[i + 2] == 1) {
                int code = i > 0 && d[i - 1] == 0 ? i - 1 : i;
                if (!l.isEmpty()) l.get(l.size() - 1)[2] = code;
                l.add(new int[]{code, i + 3, d.length});
                i += 2;
            }
        }
        return l;
    }

    // ---------- joining ----------

    /** Slow: call off the UI thread. The finished MP4, or null when no picture arrived. */
    File finish() throws IOException {
        synchronized (this) {
            lineStop();
            closed = true;
            if (mux == null) return null;
            mux.stop();
            mux.release();
            mux = null;
        }
        File pcm = new File(dir, "sound.pcm"), m4a = new File(dir, "sound.m4a");
        File out = new File(dir, "RasTalk_reel_" + System.currentTimeMillis() + ".mp4");
        mix(pcm, lastPts / 1000 + 100);
        AudioStudio.encode(pcm, m4a);
        join(videoFile, m4a, out);
        pcm.delete();
        m4a.delete();
        videoFile.delete();
        return out;
    }

    private void mix(File to, long totalMs) throws IOException {
        try (RandomAccessFile o = new RandomAccessFile(to, "rw")) {
            o.setLength(totalMs * RATE / 1000 * 2);   // silence
            for (Seg s : segs) {
                int[] sr = {0};
                float[] x = AudioStudio.decode(s.file, sr);
                s.file.delete();
                if (x == null || x.length < 100) continue;
                // same voice as the player: pitch by resampling, then the length set to match the playback speed
                x = stretch(AudioStudio.resample(x, sr[0] * s.pitch, RATE), s.speed / s.pitch);
                long from = s.skip * RATE / 1000, at = s.at * RATE / 1000, total = totalMs * RATE / 1000;
                long n = Math.min(x.length - from, total - at);
                if (s.end != Long.MAX_VALUE) n = Math.min(n, (s.end - s.at) * RATE / 1000);
                if (n <= 0) continue;
                ByteBuffer b = ByteBuffer.allocate((int) n * 2).order(ByteOrder.LITTLE_ENDIAN);
                for (int i = 0; i < n; i++) b.putShort((short) (Math.max(-1f, Math.min(1f, x[(int) from + i])) * 32767));
                o.seek(at * 2);
                o.write(b.array());
            }
        }
    }

    /** Shorter (rate > 1) or longer without changing the pitch: overlapping windows, each placed where it fits best. */
    private static float[] stretch(float[] x, float rate) {
        if (Math.abs(rate - 1) < 0.02f) return x;
        int win = RATE / 25, hop = win / 2, seek = RATE / 100;
        float[] y = new float[(int) (x.length / rate) + win];
        int prev = 0;
        for (int out = 0, k = 0; out + win < y.length; out += hop, k++) {
            int want = (int) (k * hop * rate);
            if (want + seek + win >= x.length) break;
            int best = want;
            if (k > 0) {
                double top = -Double.MAX_VALUE;
                for (int c = Math.max(0, want - seek); c <= want + seek; c += 4) {
                    double v = 0;
                    for (int i = 0; i < hop; i += 4) v += x[c + i] * x[Math.min(x.length - 1, prev + hop + i)];
                    if (v > top) {
                        top = v;
                        best = c;
                    }
                }
            }
            for (int i = 0; i < win; i++) {
                float w = k == 0 && i < hop ? 1 : (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / win));
                y[out + i] += x[best + i] * w;
            }
            prev = best;
        }
        return y;
    }

    private static void join(File video, File audio, File out) throws IOException {
        MediaMuxer m = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        MediaExtractor v = new MediaExtractor(), a = new MediaExtractor();
        try {
            v.setDataSource(video.getAbsolutePath());
            a.setDataSource(audio.getAbsolutePath());
            v.selectTrack(0);
            a.selectTrack(0);
            int vt = m.addTrack(v.getTrackFormat(0)), at = m.addTrack(a.getTrackFormat(0));
            m.start();
            ByteBuffer b = ByteBuffer.allocate(1 << 20);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while (true) {   // the two tracks interleaved by time
                long tv = v.getSampleTime(), ta = a.getSampleTime();
                if (tv < 0 && ta < 0) break;
                boolean pic = ta < 0 || (tv >= 0 && tv <= ta);
                MediaExtractor e = pic ? v : a;
                int n = e.readSampleData(b, 0);
                if (n < 0) break;
                info.set(0, n, e.getSampleTime(), (e.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                m.writeSampleData(pic ? vt : at, b, info);
                e.advance();
            }
            m.stop();
        } finally {
            m.release();
            v.release();
            a.release();
        }
    }
}
