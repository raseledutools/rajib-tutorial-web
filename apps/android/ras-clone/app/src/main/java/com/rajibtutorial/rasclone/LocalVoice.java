package com.rajibtutorial.rasclone;

import android.content.Context;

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
 * The sherpa-onnx AAR is added by CI; the voice model is a separate download (voice-pack release), fetched from settings.
 */
final class LocalVoice {

    /** The voice pack is NOT inside the APK (keeps the app small): the user downloads it from settings. */
    static final String PACK_URL =
            "https://github.com/raseledutools/rajib-tutorial-web/releases/download/voice-pack/voice-bn.zip";
    private static final String DIR = "voice-bn", READY = ".ready";

    private static OfflineTts tts;
    private static volatile boolean broken;
    static volatile String lastError = "";

    private LocalVoice() {
    }

    private static File dir(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), DIR);
    }

    /** The engine (native libraries) is not in the APK either: one zip per CPU type, built by CI. */
    private static final String ENGINE_VERSION = "1.13.8";
    private static final String ENGINE_DIR = "voice-engine-" + ENGINE_VERSION;
    private static final String[] ENGINE_LIBS = {"libonnxruntime.so", "libsherpa-onnx-jni.so"};   // load order
    private static boolean nativeLoaded;

    private static String abi() {
        String a = System.getProperty("os.arch", "");
        return a.contains("64") ? "arm64-v8a" : "armeabi-v7a";
    }

    private static File engineDir(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), ENGINE_DIR);
    }

    static boolean modelInstalled(Context c) {
        File d = dir(c);
        return new File(d, READY).exists() && new File(d, "bn-multi_low.onnx").exists();
    }

    private static boolean engineInstalled(Context c) {
        File d = engineDir(c);
        if (!new File(d, READY).exists()) return false;
        for (String n : ENGINE_LIBS) if (!new File(d, n).exists()) return false;
        return true;
    }

    /** True once both the voice and its engine have been downloaded and unpacked. */
    static boolean installed(Context c) {
        return modelInstalled(c) && engineInstalled(c);
    }

    static boolean available(Context c) {
        return !broken && installed(c);
    }

    /** Removes the downloaded voice and engine (frees space). */
    static synchronized void delete(Context c) {
        try {
            if (tts != null) tts.release();
        } catch (Throwable ignored) {
        }
        tts = null;
        deleteRec(dir(c));
        deleteRec(engineDir(c));
    }

    interface Progress {
        void on(int percent);
    }

    /** Downloads whatever is missing (engine, voice). Worker thread only. Throws on any failure. */
    static synchronized void download(Context c, Progress pr) throws Exception {
        if (!engineInstalled(c)) {
            boolean alsoModel = !modelInstalled(c);
            String base = PACK_URL.substring(0, PACK_URL.lastIndexOf('/') + 1);
            fetch(c, base + "engine-" + ENGINE_VERSION + "-" + abi() + ".zip", engineDir(c), pr, 0, alsoModel ? 15 : 100,
                    out -> verifyEngine(c, out));
        }
        if (!modelInstalled(c)) {
            fetch(c, PACK_URL, dir(c), pr, 15, 100, out -> {
                if (!new File(out, "bn-multi_low.onnx").exists() || !new File(out, "tokens.txt").exists())
                    throw new java.io.IOException("প্যাক অসম্পূর্ণ");
            });
        }
        try {
            if (tts != null) tts.release();
        } catch (Throwable ignored) {
        }
        tts = null;
        broken = false;
        lastError = "";
        if (pr != null) pr.on(100);
    }

    private interface Check {
        void run(File unpacked) throws Exception;
    }

    /** Downloads a zip, unpacks and checks it, and only then puts it in place (nothing half-installed is kept). */
    private static void fetch(Context c, String url, File dest, Progress pr, int from, int to, Check check) throws Exception {
        File tmp = new File(c.getApplicationContext().getFilesDir(), dest.getName() + ".tmp"), zip = new File(tmp, "pack.zip");
        deleteRec(tmp);
        tmp.mkdirs();
        try {
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            h.setConnectTimeout(15000);
            h.setReadTimeout(30000);
            h.setInstanceFollowRedirects(true);
            if (h.getResponseCode() != 200) throw new java.io.IOException("সার্ভার HTTP " + h.getResponseCode());
            long len = h.getContentLength(), got = 0;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(zip)) {
                byte[] b = new byte[64 * 1024];
                int r, last = -1;
                while ((r = in.read(b)) > 0) {
                    out.write(b, 0, r);
                    got += r;
                    if (len > 0 && pr != null) {
                        int p = from + (int) (got * (to - from) * 9 / 10 / len);   // the last tenth is unpacking
                        if (p != last) {
                            last = p;
                            pr.on(p);
                        }
                    }
                }
            } finally {
                h.disconnect();
            }
            File out = new File(tmp, "out");
            String root = out.getCanonicalPath() + File.separator;
            try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new java.io.FileInputStream(zip))) {
                java.util.zip.ZipEntry e;
                byte[] b = new byte[64 * 1024];
                while ((e = z.getNextEntry()) != null) {
                    File f = new File(out, e.getName());
                    if (!f.getCanonicalPath().startsWith(root)) throw new java.io.IOException("ভুল ফাইল পাথ");   // zip-slip guard
                    if (e.isDirectory()) {
                        f.mkdirs();
                        continue;
                    }
                    f.getParentFile().mkdirs();
                    try (OutputStream o = new FileOutputStream(f)) {
                        int r;
                        while ((r = z.read(b)) > 0) o.write(b, 0, r);
                    }
                }
            }
            check.run(out);
            new File(out, READY).createNewFile();
            deleteRec(dest);
            if (!out.renameTo(dest)) throw new java.io.IOException("ফাইল সরানো যায়নি");
        } finally {
            deleteRec(tmp);
        }
    }

    /** Native code is only accepted when it is byte for byte what this APK was built with. */
    private static void verifyEngine(Context c, File d) throws Exception {
        java.util.HashMap<String, String> want = new java.util.HashMap<>();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getAssets().open("engine.sha256")))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.trim().split("\\s+");
                if (p.length == 2) want.put(p[1], p[0]);
            }
        }
        for (String n : ENGINE_LIBS) {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            try (InputStream in = new java.io.FileInputStream(new File(d, n))) {
                byte[] b = new byte[64 * 1024];
                int r;
                while ((r = in.read(b)) > 0) md.update(b, 0, r);
            }
            StringBuilder hex = new StringBuilder();
            for (byte x : md.digest()) hex.append(String.format(java.util.Locale.US, "%02x", x & 255));
            if (!hex.toString().equals(want.get(abi() + "/" + n))) throw new java.io.IOException("engine ফাইল মিলছে না, app update করে আবার নামান");
        }
    }

    private static void deleteRec(File f) {
        File[] k = f.listFiles();
        if (k != null) for (File x : k) deleteRec(x);
        f.delete();
    }

    // speaker ids picked by pitch: 13 and 0 are the two women, 2 is deep, 1 and 9 are lighter / middle men
    static int speaker(String aiId) {
        switch (aiId == null ? "" : aiId) {
            case "gemini": return 0;
            case "claude": return 2;
            case "deepseek": return 1;
            case "judge": return 9;
            case "grok": return 9;
            case "copilot": return 0;
            default: return 13;   // chatgpt + anyone else
        }
    }

    private static synchronized OfflineTts engine(Context c) throws Exception {
        if (tts != null) return tts;
        File d = dir(c);
        if (!installed(c)) throw new java.io.FileNotFoundException("ভয়েস প্যাক নামানো নেই");
        if (!nativeLoaded) {
            for (String n : ENGINE_LIBS) System.load(new File(engineDir(c), n).getAbsolutePath());
            nativeLoaded = true;
        }
        OfflineTtsVitsModelConfig v = new OfflineTtsVitsModelConfig();
        v.setModel(new File(d, "bn-multi_low.onnx").getAbsolutePath());
        v.setTokens(new File(d, "tokens.txt").getAbsolutePath());
        v.setDataDir(new File(d, "espeak-ng-data").getAbsolutePath());
        v.setNoiseScale(0.30f);     // a little below the trained 0.333: steadier, clearer words
        v.setNoiseScaleW(0.30f);
        OfflineTtsModelConfig m = new OfflineTtsModelConfig();
        m.setVits(v);
        m.setNumThreads(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 1)));
        m.setDebug(false);
        m.setProvider("cpu");
        OfflineTtsConfig cfg = new OfflineTtsConfig();
        cfg.setModel(m);
        cfg.setMaxNumSentences(1);
        tts = new OfflineTts(null, cfg);   // null AssetManager = read the model from files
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
            // clearer words: a fast voice blurs the consonants, so it never goes faster than 1.1 (and not so slow it drags)
            float sp = Math.max(0.8f, Math.min(1.1f, speed));
            int sr = t.sampleRate();
            java.util.ArrayList<float[]> parts = new java.util.ArrayList<>();
            int total = 0;
            float[] lead = new float[(int) (sr * 0.08f)];   // a little silence in front: the player never eats the first sound
            parts.add(lead);
            total += lead.length;
            for (String[] ch : chunks(text)) {
                GeneratedAudio a;
                synchronized (LocalVoice.class) {
                    a = t.generate(ch[0], sid, sp);
                }
                float[] y = a.getSamples();
                if (y == null || y.length == 0) continue;
                sr = a.getSampleRate();
                y = polish(y, sr);
                parts.add(y);
                total += y.length;
                float[] gap = new float[(int) (sr * ("1".equals(ch[1]) ? 0.30f : 0.14f) / sp)];   // pause after sentence / after comma
                parts.add(gap);
                total += gap.length;
            }
            if (total <= lead.length) {
                lastError = "খালি অডিও";
                return null;
            }
            float[] tail = new float[(int) (sr * 0.45f)];   // silence at the end: the last word is played to its very end
            parts.add(tail);
            total += tail.length;
            float[] x = new float[total];
            int o = 0;
            for (float[] p : parts) {
                System.arraycopy(p, 0, x, o, p.length);
                o += p.length;
            }
            return wav(x, sr);
        } catch (Throwable e) {
            broken = true;
            lastError = String.valueOf(e);
            return null;
        }
    }

    /** One phrase: remove the DC offset, same loudness for every phrase, soft fade in/out so there is no click at the joins. */
    private static float[] polish(float[] y, int sr) {
        double mean = 0;
        for (float v : y) mean += v;
        mean /= y.length;
        float peak = 1e-6f;
        for (int i = 0; i < y.length; i++) {
            y[i] -= (float) mean;
            peak = Math.max(peak, Math.abs(y[i]));
        }
        float g = 0.88f / peak;
        if (g > 4f) g = 4f;   // never blow up a nearly empty phrase
        int fi = Math.min(y.length / 4, (int) (sr * 0.006f)), fo = Math.min(y.length / 4, (int) (sr * 0.03f));
        for (int i = 0; i < y.length; i++) {
            float k = g;
            if (i < fi) k *= i / (float) fi;
            if (i >= y.length - fo) k *= (y.length - 1 - i) / (float) fo;
            y[i] *= k;
        }
        return y;
    }

    /** Cleans the text so the voice never has to read symbols, a long line is cut at natural pauses only. */
    private static String clean(String text) {
        String t = text.replace("%", " শতাংশ ").replace("&", " আর ").replace("+", " প্লাস ").replace("=", " সমান ")
                .replaceAll("[\\u2014\\u2013]| - |\\s-\\s", ", ")   // dashes become a short pause
                .replaceAll("[/\\\\|·•→←↔]", " ")
                .replaceAll("[\\*_#`\"“”‘’()\\[\\]{}<>~^@$]", " ");
        t = t.replaceAll("[^\\p{L}\\p{M}\\p{N}\\s\u200c\u200d\u0964?!.,;:'\u2026-]", " ");   // emoji and other symbols out; letters and Bengali marks stay
        t = t.replaceAll("[\\r\\n]+", "\u0964 ").replaceAll("([?!.\u0964])\\s*\u0964", "$1").replaceAll("\\s+", " ").trim();
        return t;
    }

    /** Splits into phrases ({text, "1" = sentence end}) at sentence ends and natural commas; each ends with punctuation so the last word is finished. */
    private static java.util.List<String[]> chunks(String text) {
        String t = clean(text);
        java.util.ArrayList<String[]> out = new java.util.ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            cur.append(c);
            boolean end = c == '\u0964' || c == '?' || c == '!' || c == '.' || c == '\u2026';
            boolean soft = c == ',' || c == ';' || c == ':';
            boolean longEnough = cur.length() >= 40;
            boolean tooLong = cur.length() >= 150 && c == ' ';
            if (end || (soft && longEnough) || tooLong) add(out, cur.toString(), end);
            if (end || (soft && longEnough) || tooLong) cur.setLength(0);
        }
        add(out, cur.toString(), true);
        if (out.isEmpty()) out.add(new String[]{t.isEmpty() ? "।" : t + "\u0964", "1"});
        return out;
    }

    private static void add(java.util.List<String[]> out, String raw, boolean end) {
        String p = raw.trim();
        if (p.replaceAll("[\\p{Punct}\u0964\\s]", "").isEmpty()) return;
        char l = p.charAt(p.length() - 1);
        boolean punct = l == '\u0964' || l == '?' || l == '!' || l == '.' || l == ',' || l == ';' || l == ':' || l == '\u2026';
        if (!punct) p += end ? "\u0964" : ",";   // an unfinished phrase makes the voice cut the last sound
        // a very short leftover is glued to the phrase before it (tiny phrases come out badly)
        if (p.replaceAll("[\\p{Punct}\u0964\\s]", "").length() < 6 && !out.isEmpty()) {
            String[] prev = out.get(out.size() - 1);
            prev[0] = prev[0] + " " + p;
            if (end) prev[1] = "1";
            return;
        }
        out.add(new String[]{p, end ? "1" : "0"});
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
}
