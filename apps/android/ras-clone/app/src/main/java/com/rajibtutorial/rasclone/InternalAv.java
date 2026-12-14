package com.rajibtutorial.rasclone;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.projection.MediaProjection;
import android.view.Surface;

import java.io.File;
import java.nio.ByteBuffer;

/**
 * Android 10+: writes an MP4 from the screen (through {@link #surface()}) and the sound the phone is playing,
 * taken inside the system, so the microphone and room noise are not involved.
 */
final class InternalAv {

    private static final int RATE = 44100;

    private final MediaCodec video, audio;
    private final AudioRecord mic;   // not the microphone: the playback capture
    private final MediaMuxer muxer;
    private final Surface surface;
    private final Object lock = new Object();
    private int tracks;
    private boolean muxing, dead;
    private volatile boolean stopping, wrote, heard;
    private volatile long stopAt;
    private long base;
    private Thread vt, at;

    InternalAv(MediaProjection projection, File file, int w, int h) throws Exception {
        MediaCodec v = null, a = null;
        AudioRecord r = null;
        try {
            MediaFormat vf = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
            vf.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            vf.setInteger(MediaFormat.KEY_BIT_RATE, 4000000);
            vf.setInteger(MediaFormat.KEY_FRAME_RATE, 30);
            vf.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
            vf.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100000);   // a still screen still gets frames
            v = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            v.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);

            MediaFormat af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1);
            af.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            af.setInteger(MediaFormat.KEY_BIT_RATE, 128000);
            af.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192);
            a = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            a.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);

            AudioPlaybackCaptureConfiguration cfg = new AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build();
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            r = new AudioRecord.Builder()
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                    .setBufferSizeInBytes(Math.max(min * 2, 32768))
                    .setAudioPlaybackCaptureConfig(cfg)
                    .build();
            if (r.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("capture");
            muxer = new MediaMuxer(file.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            surface = v.createInputSurface();
        } catch (Throwable e) {
            if (v != null) v.release();
            if (a != null) a.release();
            if (r != null) r.release();
            throw new Exception(e);
        }
        video = v;
        audio = a;
        mic = r;
    }

    Surface surface() {
        return surface;
    }

    void start() {
        base = System.nanoTime() / 1000;
        video.start();
        audio.start();
        mic.startRecording();
        vt = new Thread(this::videoLoop, "rec-video");
        at = new Thread(this::audioLoop, "rec-audio");
        vt.start();
        at.start();
    }

    /** True if a playable file was written. Blocks for a moment. */
    boolean stop() {
        stopAt = System.currentTimeMillis();
        stopping = true;
        try {
            if (vt != null) vt.join(4000);
            if (at != null) at.join(4000);
        } catch (InterruptedException ignored) {
        }
        boolean ok;
        synchronized (lock) {
            dead = true;   // a thread that is still alive must not touch the muxer any more
            ok = muxing && wrote;
            try {
                if (muxing) muxer.stop();
            } catch (Throwable e) {
                ok = false;
            }
            try {
                muxer.release();
            } catch (Throwable ignored) {
            }
        }
        release();
        return ok;
    }

    /** Also for a recording that never started. */
    void release() {
        try {
            mic.release();
        } catch (Throwable ignored) {
        }
        try {
            video.release();
        } catch (Throwable ignored) {
        }
        try {
            audio.release();
        } catch (Throwable ignored) {
        }
        surface.release();
    }

    /** False = only silence arrived (nothing was playing, or this phone does not let it be captured). */
    boolean heard() {
        return heard;
    }

    private boolean timedOut() {
        return stopping && System.currentTimeMillis() - stopAt > 3000;
    }

    private void videoLoop() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean ended = false;
        int track = -1;
        long last = -1;
        try {
            while (!timedOut()) {
                if (stopping && !ended) {
                    video.signalEndOfInputStream();
                    ended = true;
                }
                int i = video.dequeueOutputBuffer(info, 10000);
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = addTrack(video.getOutputFormat());
                } else if (i >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                        info.presentationTimeUs = last = Math.max(last + 1, info.presentationTimeUs - base);
                        write(track, video.getOutputBuffer(i), info);
                    }
                    video.releaseOutputBuffer(i, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void audioLoop() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        byte[] pcm = new byte[4096];
        boolean ended = false;
        int track = -1;
        long next = 0, last = -1;
        try {
            while (!timedOut()) {
                if (!ended) {
                    int n = stopping ? 0 : mic.read(pcm, 0, pcm.length, AudioRecord.READ_NON_BLOCKING);
                    if (n > 0 || stopping) {
                        int in = audio.dequeueInputBuffer(10000);
                        if (in >= 0) {
                            n = Math.max(0, n);
                            ByteBuffer b = audio.getInputBuffer(in);
                            b.clear();
                            b.put(pcm, 0, n);
                            for (int k = 0; k < n && !heard; k++) if (pcm[k] != 0) heard = true;
                            long us = n * 1000000L / (RATE * 2);
                            // the clock wins over the sample count, so a gap in the capture does not shift the sound
                            long pts = Math.max(next, System.nanoTime() / 1000 - base - us);
                            next = pts + us;
                            audio.queueInputBuffer(in, 0, n, pts, stopping ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                            ended = stopping;
                        }
                    } else {
                        Thread.sleep(5);
                    }
                }
                int i = audio.dequeueOutputBuffer(info, ended ? 10000 : 0);
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = addTrack(audio.getOutputFormat());
                } else if (i >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                        info.presentationTimeUs = last = Math.max(last + 1, info.presentationTimeUs);
                        write(track, audio.getOutputBuffer(i), info);
                    }
                    audio.releaseOutputBuffer(i, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private int addTrack(MediaFormat f) {
        synchronized (lock) {
            if (dead) return -1;
            int t = muxer.addTrack(f);
            if (++tracks == 2) {
                muxer.start();
                muxing = true;
                lock.notifyAll();
            }
            return t;
        }
    }

    private void write(int track, ByteBuffer data, MediaCodec.BufferInfo info) throws InterruptedException {
        synchronized (lock) {
            while (!muxing && !dead && !stopping) lock.wait(50);   // the other track's format is not known yet
            if (!muxing || dead || track < 0) return;
            data.position(info.offset);
            data.limit(info.offset + info.size);
            muxer.writeSampleData(track, data, info);
            wrote = true;
        }
    }
}
