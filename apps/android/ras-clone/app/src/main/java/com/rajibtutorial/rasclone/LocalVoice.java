package com.rajibtutorial.rasclone;

import android.content.Context;
import android.content.res.AssetManager;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Offline Bengali voices recorded from REAL people (Mycroft Mimic3 "bn multi" VITS model, trained on the Google
 * Bengali multi-speaker corpus, 16 speakers) running on the phone through sherpa-onnx (Apache-2.0).
 * Every AI gets its own speaker, no internet and no key. Worker thread only.
 * The model and the sherpa-onnx AAR are added by CI (see build-ras-clone.yml), they are not in git.
 */
final class LocalVoice {

    private static final String DIR = "tts/bn", MODEL = DIR + "/bn-multi_low.onnx", TOKENS = DIR + "/tokens.txt",
            ESPEAK = DIR + "/espeak-ng-data", MARK = ".ok1";

    private static OfflineTts tts;
    private static volatile boolean broken;
    static volatile String lastError = "";

    private LocalVoice() {
    }

    static boolean available(Context c) {
        if (broken) return false;
        try {
            String[] l = c.getAssets().list(DIR);
            if (l != null) for (String s : l) if ("bn-multi_low.onnx".equals(s)) return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    // speaker ids picked by pitch: 13 and 0 are the two women, 2 is deep, 1 and 9 are lighter / middle men
    static int speaker(String aiId) {
        switch (aiId == null ? "" : aiId) {
            case "gemini": return 0;
            case "claude": return 2;
            case "deepseek": return 1;
            case "judge": return 9;
            default: return 13;   // chatgpt + anyone else
        }
    }

    private static synchronized OfflineTts engine(Context c) throws Exception {
        if (tts != null) return tts;
        Context app = c.getApplicationContext();
        File ed = new File(app.getFilesDir(), "espeak-ng-data");
        if (!new File(ed, MARK).exists()) {
            copyDir(app.getAssets(), ESPEAK, ed);
            new File(ed, MARK).createNewFile();
        }
        OfflineTtsVitsModelConfig v = new OfflineTtsVitsModelConfig();
        v.setModel(MODEL);
        v.setTokens(TOKENS);
        v.setDataDir(ed.getAbsolutePath());
        OfflineTtsModelConfig m = new OfflineTtsModelConfig();
        m.setVits(v);
        m.setNumThreads(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 1)));
        m.setDebug(false);
        m.setProvider("cpu");
        OfflineTtsConfig cfg = new OfflineTtsConfig();
        cfg.setModel(m);
        cfg.setMaxNumSentences(2);
        tts = new OfflineTts(app.getAssets(), cfg);
        return tts;
    }

    /** Loads the model ahead of the first line, so the first speaker does not wait. */
    static void warm(Context c) {
        try {
            if (available(c)) engine(c);
        } catch (Throwable e) {
            broken = true;
            lastError = String.valueOf(e);
        }
    }

    /** @return a 16-bit mono WAV, or null (see lastError; after a failure it stays off for this run). */
    static byte[] synth(Context c, String aiId, String text, float speed) {
        lastError = "";
        if (broken || text == null || text.trim().isEmpty()) return null;
        try {
            OfflineTts t = engine(c);
            int sid = Math.min(speaker(aiId), Math.max(0, t.numSpeakers() - 1));
            GeneratedAudio a;
            synchronized (LocalVoice.class) {
                a = t.generate(text.trim(), sid, Math.max(0.6f, Math.min(2.5f, speed)));
            }
            float[] x = a.getSamples();
            if (x == null || x.length == 0) {
                lastError = "খালি অডিও";
                return null;
            }
            return wav(x, a.getSampleRate());
        } catch (Throwable e) {
            broken = true;
            lastError = String.valueOf(e);
            return null;
        }
    }

    private static byte[] wav(float[] x, int sr) {
        int n = x.length * 2;
        ByteArrayOutputStream o = new ByteArrayOutputStream(44 + n);
        w(o, "RIFF"); le32(o, 36 + n); w(o, "WAVE"); w(o, "fmt "); le32(o, 16); le16(o, 1); le16(o, 1);
        le32(o, sr); le32(o, sr * 2); le16(o, 2); le16(o, 16); w(o, "data"); le32(o, n);
        for (float f : x) {
            int s = Math.round(Math.max(-1f, Math.min(1f, f)) * 32767f);
            o.write(s & 255);
            o.write((s >> 8) & 255);
        }
        return o.toByteArray();
    }

    private static void w(ByteArrayOutputStream o, String s) {
        for (int i = 0; i < s.length(); i++) o.write(s.charAt(i));
    }

    private static void le16(ByteArrayOutputStream o, int v) {
        o.write(v & 255);
        o.write((v >> 8) & 255);
    }

    private static void le32(ByteArrayOutputStream o, int v) {
        le16(o, v & 0xffff);
        le16(o, (v >>> 16) & 0xffff);
    }

    private static void copyDir(AssetManager am, String from, File to) throws Exception {
        String[] kids = am.list(from);
        if (kids == null || kids.length == 0) {   // a file
            to.getParentFile().mkdirs();
            try (InputStream in = am.open(from); OutputStream out = new FileOutputStream(to)) {
                byte[] b = new byte[64 * 1024];
                int r;
                while ((r = in.read(b)) > 0) out.write(b, 0, r);
            }
            return;
        }
        to.mkdirs();
        for (String k : kids) copyDir(am, from + "/" + k, new File(to, k));
    }
}
