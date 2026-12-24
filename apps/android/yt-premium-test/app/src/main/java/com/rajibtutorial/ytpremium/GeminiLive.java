package com.rajibtutorial.ytpremium;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/** Microphone -> Gemini live transcription over a WebSocket. Every callback runs on the UI thread. */
final class GeminiLive extends WebSocketListener {
    interface Listener {
        void ready();
        void text(String t, boolean done);          // done = the final words of a sentence
        void closed(String error, boolean badKey);  // error null = finished normally
    }

    private static final String URL = "https://generativelanguage.googleapis.com/ws/"
            + "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent";
    private static final String MODEL = "models/gemini-3.5-transcribe-live";
    private static final int RATE = 16000;
    private static final OkHttpClient HTTP = new OkHttpClient();

    private final String key;
    private final String[] langs;
    private final Listener out;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<String> early = new ArrayList<>();   // spoken before the server was ready
    private volatile boolean recording, open, over;
    private boolean setUp;
    private WebSocket ws;

    GeminiLive(String key, String[] langs, Listener out) {
        this.key = key;
        this.langs = langs;
        this.out = out;
    }

    void start() {
        try {
            ws = HTTP.newWebSocket(new Request.Builder().url(URL + "?key=" + android.net.Uri.encode(key)).build(), this);
        } catch (IllegalArgumentException e) {      // the saved key has characters a header cannot carry
            ui.post(() -> end("API key ঠিক নেই", true));
            return;
        }
        recording = true;
        new Thread(this::record).start();
    }

    boolean stopping() { return !recording; }

    /** stops the microphone and waits a moment for the last words */
    void finish() {
        recording = false;
        ui.postDelayed(() -> end(null, false), 2500);
    }

    void close() {
        recording = false;
        over = true;
        if (ws != null) ws.cancel();
    }

    private void end(String error, boolean badKey) {
        if (over) return;
        close();
        out.closed(error, badKey);
    }

    @SuppressWarnings("MissingPermission")
    private void record() {
        AudioRecord r = null;
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            r = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 6400) * 2);
            r.startRecording();
            byte[] buf = new byte[3200];            // 100 ms
            while (recording) {
                int n = r.read(buf, 0, buf.length);
                if (n <= 0) throw new IllegalStateException("mic");
                send(new JSONObject().put("realtimeInput", new JSONObject().put("audio", new JSONObject()
                        .put("data", Base64.encodeToString(buf, 0, n, Base64.NO_WRAP))
                        .put("mimeType", "audio/pcm;rate=" + RATE))).toString());
            }
            if (!over) send("{\"realtimeInput\":{\"audioStreamEnd\":true}}");
        } catch (Exception e) {
            ui.post(() -> end("Microphone চালু করা গেল না", false));
        } finally {
            if (r != null) r.release();
        }
    }

    private synchronized void send(String m) {
        if (open) ws.send(m);
        else if (early.size() < 300) early.add(m);
    }

    @Override public void onOpen(WebSocket w, Response r) {
        try {
            JSONArray l = new JSONArray();
            for (String s : langs) l.put(s);
            w.send(new JSONObject().put("setup", new JSONObject()
                    .put("model", MODEL)
                    .put("generationConfig", new JSONObject().put("responseModalities", new JSONArray().put("TEXT")))
                    .put("inputAudioTranscription", new JSONObject().put("languageCodes", l))).toString());
        } catch (Exception e) {
            ui.post(() -> end("Setup হলো না", false));
        }
    }

    @Override public void onMessage(WebSocket w, ByteString bytes) { onMessage(w, bytes.utf8()); }

    @Override public void onMessage(WebSocket w, String message) {
        try {
            JSONObject m = new JSONObject(message);
            if (m.has("setupComplete")) {
                synchronized (this) {
                    for (String s : early) w.send(s);
                    early.clear();
                    open = true;
                }
                setUp = true;
                ui.post(() -> { if (!over) out.ready(); });
                return;
            }
            JSONObject c = m.optJSONObject("serverContent");
            if (c == null) return;
            JSONObject done = c.optJSONObject("inputTranscription");
            JSONObject part = done != null ? done : c.optJSONObject("interimInputTranscription");
            if (part == null) return;
            final String t = part.optString("text");
            final boolean last = done != null;
            if (t.trim().isEmpty()) return;
            ui.post(() -> {
                if (over) return;
                out.text(t, last);
                if (last && !recording) end(null, false);
            });
        } catch (Exception ignored) {
        }
    }

    @Override public void onClosing(WebSocket w, int code, String reason) {
        w.close(1000, null);
        final boolean bad = isKeyError(reason);
        ui.post(() -> end(!recording && setUp ? null : "Gemini বন্ধ করেছে (" + code + "): " + reason, bad));
    }

    @Override public void onFailure(WebSocket w, Throwable t, Response r) {
        final int code = r == null ? 0 : r.code();
        String said = "";
        try {
            if (r != null && r.body() != null) {
                String body = r.peekBody(4000).string();
                said = body;
                said = new JSONObject(body).getJSONObject("error").getString("message");
            }
        } catch (Exception ignored) {
        }
        final String why = code == 0 ? "Internet connection check korun (" + t.getClass().getSimpleName() + ")"
                : "Gemini error " + code + ": " + (said.length() > 300 ? said.substring(0, 300) : said);
        final boolean bad = isKeyError(said);
        ui.post(() -> end(why, bad));
    }

    private static boolean isKeyError(String s) {
        String l = s.toLowerCase(java.util.Locale.US);
        return l.contains("api key") || l.contains("api_key");
    }
}
