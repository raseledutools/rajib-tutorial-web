package com.rajibtutorial.rasclone;

import android.content.ContentValues;
import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * "Audio file" mode: every spoken line becomes audio, gets cleaned up (rumble cut, clarity, level,
 * a touch of studio room) and is collected, so the whole show can be saved as one .m4a file.
 * One instance per show; all calls come from the show's own thread.
 */
final class AudioStudio {

    private static final int RATE = 24000;   // sample rate of the saved show

    private final Context c;
    private final File raw, src;
    private int lines;

    AudioStudio(Context c, int runId) {
        this.c = c.getApplicationContext();
        raw = new File(this.c.getCacheDir(), "show" + runId + ".pcm");
        src = new File(this.c.getCacheDir(), "line" + runId + ".bin");
        raw.delete();
    }

    /**
     * Takes one line (WAV or MP3), returns it enhanced as WAV for playing and keeps a copy for the show file.
     * pitch = the playback pitch the player will use, so the saved voices differ the same way.
     * Returns the input unchanged when it can not be processed.
     */
    byte[] add(byte[] audio, float pitch) {
        try {
            try (FileOutputStream o = new FileOutputStream(src)) {
                o.write(audio);
            }
            int[] sr = {0};
            float[] x = decode(src, sr);
            if (x == null || x.length < 100) return audio;
            enhance(x, sr[0]);
            try (FileOutputStream o = new FileOutputStream(raw, true)) {
                if (lines == 0) o.write(pcm(chime(true)));
                o.write(pcm(resample(x, sr[0] * pitch, RATE)));
                o.write(new byte[RATE / 3 * 2]);   // short breath between speakers
            }
            lines++;
            return wav(x, sr[0]);
        } catch (Throwable e) {
            return audio;
        } finally {
            src.delete();
        }
    }

    /** Writes the show file. Returns where it was saved, null when there was nothing; throws when saving failed. */
    String finish() throws IOException {
        try {
            if (lines == 0) return null;
            try (FileOutputStream o = new FileOutputStream(raw, true)) {
                o.write(pcm(chime(false)));
            }
            String name = "RasTalk_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".m4a";
            File m4a = new File(c.getCacheDir(), name);
            try {
                encode(raw, m4a);
                return publish(m4a, name);
            } finally {
                m4a.delete();
            }
        } finally {
            raw.delete();
        }
    }

    // ---------- the editing ----------

    static void enhance(float[] x, int sr) {
        // 1) cut rumble below ~80 Hz
        float a = (float) Math.exp(-2 * Math.PI * 80 / sr), px = 0, py = 0;
        for (int i = 0; i < x.length; i++) {
            float in = x[i];
            py = a * (py + in - px);
            px = in;
            x[i] = py;
        }
        // 2) a little more clarity (lift the consonants)
        float low = 0, k = 1 - (float) Math.exp(-2 * Math.PI * 2500 / sr);
        for (int i = 0; i < x.length; i++) {
            low += k * (x[i] - low);
            x[i] += 0.25f * (x[i] - low);
        }
        // 3) even out loud and soft words (compressor)
        float env = 0, up = 1 - (float) Math.exp(-1.0 / (sr * 0.005)), down = 1 - (float) Math.exp(-1.0 / (sr * 0.12));
        for (int i = 0; i < x.length; i++) {
            float v = Math.abs(x[i]);
            env += (v > env ? up : down) * (v - env);
            if (env > 0.18f) x[i] *= (float) Math.pow(env / 0.18f, -0.45);
        }
        // 4) a touch of studio room
        float[] dry = x.clone();
        int[] delay = {(int) (sr * 0.023f), (int) (sr * 0.037f), (int) (sr * 0.053f)};
        float[] gain = {0.09f, 0.06f, 0.04f};
        for (int d = 0; d < delay.length; d++)
            for (int i = delay[d]; i < x.length; i++) x[i] += gain[d] * dry[i - delay[d]];
        // 5) same loudness for every speaker, soft start and end
        float peak = 1e-6f;
        for (float v : x) peak = Math.max(peak, Math.abs(v));
        float g = Math.min(6f, 0.92f / peak);
        int fade = Math.min(x.length / 4, sr / 100);
        for (int i = 0; i < x.length; i++) {
            float f = g;
            if (i < fade) f *= i / (float) fade;
            if (i >= x.length - fade) f *= (x.length - 1 - i) / (float) fade;
            x[i] *= f;
        }
    }

    /** Short opening / closing tune for the saved file. */
    private static float[] chime(boolean opening) {
        double[] notes = opening ? new double[]{523.25, 659.25, 783.99} : new double[]{783.99, 659.25, 523.25};
        int step = RATE / 6, len = step * 3 + RATE / 2;
        float[] x = new float[len];
        for (int n = 0; n < notes.length; n++)
            for (int i = n * step; i < len; i++) {
                double t = (i - n * step) / (double) RATE;
                x[i] += (float) (0.16 * Math.min(1, t * 200) * Math.exp(-t * 4) * Math.sin(2 * Math.PI * notes[n] * t));
            }
        return x;
    }

    private static float[] resample(float[] x, float from, int to) {
        int n = Math.max(1, (int) (x.length * (double) to / from));
        float[] y = new float[n];
        for (int i = 0; i < n; i++) {
            double p = i * (double) from / to;
            int j = Math.min(x.length - 1, (int) p);
            float f = (float) (p - (int) p);
            y[i] = x[j] + (x[Math.min(x.length - 1, j + 1)] - x[j]) * f;
        }
        return y;
    }

    private static byte[] pcm(float[] x) {
        ByteBuffer b = ByteBuffer.allocate(x.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (float v : x) b.putShort((short) (Math.max(-1f, Math.min(1f, v)) * 32767));
        return b.array();
    }

    private static byte[] wav(float[] x, int sr) {
        byte[] d = pcm(x);
        ByteBuffer b = ByteBuffer.allocate(44 + d.length).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + d.length).put("WAVEfmt ".getBytes()).putInt(16)
                .putShort((short) 1).putShort((short) 1).putInt(sr).putInt(sr * 2).putShort((short) 2).putShort((short) 16)
                .put("data".getBytes()).putInt(d.length).put(d);
        return b.array();
    }

    // ---------- reading and writing audio ----------

    /** Any audio file the phone can read, as mono floats. */
    private static float[] decode(File f, int[] rate) throws IOException {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            ex.setDataSource(f.getAbsolutePath());
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat t = ex.getTrackFormat(i);
                String m = t.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) {
                    fmt = t;
                    ex.selectTrack(i);
                    break;
                }
            }
            if (fmt == null) return null;
            int sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            if ("audio/raw".equals(mime)) {   // WAV: already samples
                ByteBuffer b = ByteBuffer.allocate(256 * 1024);
                int n;
                while ((n = ex.readSampleData(b, 0)) > 0) {
                    out.write(b.array(), b.arrayOffset(), n);
                    ex.advance();
                }
            } else {
                dec = MediaCodec.createDecoderByType(mime);
                dec.configure(fmt, null, null, 0);
                dec.start();
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                boolean inDone = false;
                long until = System.currentTimeMillis() + 20000;
                while (true) {
                    if (System.currentTimeMillis() > until) return null;
                    if (!inDone) {
                        int in = dec.dequeueInputBuffer(5000);
                        if (in >= 0) {
                            int n = ex.readSampleData(dec.getInputBuffer(in), 0);
                            if (n < 0) {
                                dec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inDone = true;
                            } else {
                                dec.queueInputBuffer(in, 0, n, ex.getSampleTime(), 0);
                                ex.advance();
                            }
                        }
                    }
                    int o = dec.dequeueOutputBuffer(info, 5000);
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        sr = dec.getOutputFormat().getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        ch = dec.getOutputFormat().getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    } else if (o >= 0) {
                        ByteBuffer ob = dec.getOutputBuffer(o);
                        byte[] part = new byte[info.size];
                        ob.position(info.offset);
                        ob.get(part);
                        out.write(part);
                        dec.releaseOutputBuffer(o, false);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                    }
                }
            }
            ByteBuffer b = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
            ch = Math.max(1, ch);
            float[] x = new float[b.remaining() / 2 / ch];
            for (int i = 0; i < x.length; i++) {
                float s = 0;
                for (int k = 0; k < ch; k++) s += b.getShort() / 32768f;
                x[i] = s / ch;
            }
            rate[0] = sr;
            return x;
        } finally {
            if (dec != null) {
                try { dec.stop(); } catch (Throwable ignored) { }
                dec.release();
            }
            ex.release();
        }
    }

    /** Raw 16 bit mono PCM to AAC in an .m4a file. */
    private static void encode(File pcm, File out) throws IOException {
        MediaFormat f = MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, 1);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 64000);
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
        MediaCodec enc = MediaCodec.createEncoderByType("audio/mp4a-latm");
        MediaMuxer mux = null;
        try (RandomAccessFile in = new RandomAccessFile(pcm, "r")) {
            enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();
            mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            byte[] buf = new byte[4096];
            long samples = 0, until = System.currentTimeMillis() + 180000;
            boolean inDone = false, started = false;
            int track = -1;
            while (true) {
                if (System.currentTimeMillis() > until) throw new IOException("encoder timeout");
                if (!inDone) {
                    int i = enc.dequeueInputBuffer(5000);
                    if (i >= 0) {
                        int n = in.read(buf);
                        long us = samples * 1000000L / RATE;
                        if (n <= 0) {
                            enc.queueInputBuffer(i, 0, 0, us, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            ByteBuffer b = enc.getInputBuffer(i);
                            b.clear();
                            b.put(buf, 0, n);
                            enc.queueInputBuffer(i, 0, n, us, 0);
                            samples += n / 2;
                        }
                    }
                }
                int o = enc.dequeueOutputBuffer(info, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(enc.getOutputFormat());
                    mux.start();
                    started = true;
                } else if (o >= 0) {
                    if (started && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        mux.writeSampleData(track, enc.getOutputBuffer(o), info);
                    }
                    enc.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            mux.stop();
        } finally {
            try { enc.stop(); } catch (Throwable ignored) { }
            enc.release();
            if (mux != null) mux.release();
        }
    }

    /** Android 10+: Download/RasTalk. Older phones: the app's own Music folder (no permission needed). */
    private String publish(File f, String name) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/RasTalk");
            Uri u = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (u == null) throw new IOException("ফাইল তৈরি করা গেল না");
            try (InputStream in = new FileInputStream(f); OutputStream o = c.getContentResolver().openOutputStream(u)) {
                copy(in, o);
            }
            return "Download/RasTalk/" + name;
        }
        File dir = c.getExternalFilesDir(Environment.DIRECTORY_MUSIC);
        if (dir == null) throw new IOException("স্টোরেজ পাওয়া যায়নি");
        File to = new File(dir, name);
        try (InputStream in = new FileInputStream(f); OutputStream o = new FileOutputStream(to)) {
            copy(in, o);
        }
        return to.getAbsolutePath();
    }

    private static void copy(InputStream in, OutputStream o) throws IOException {
        byte[] b = new byte[16384];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
    }
}
