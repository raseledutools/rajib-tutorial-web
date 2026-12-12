package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 3D debate arena (standalone). The person gives a topic first; ChatGPT, Gemini, Claude and DeepSeek
 * argue in rounds (each one reads the others), then every AI votes for the best answer (not its own),
 * and the winner writes the final answer. Shown live in assets/arena.html (Three.js, offline) with
 * a spoken voice (Android TextToSpeech) for every AI. Uses each provider's own API key, saved only on this phone.
 */
public class DebateArenaActivity extends Activity {

    private static final String PREFS = "arena";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebView web;
    private volatile int runId = 0;

    private TextToSpeech tts;
    private volatile boolean ttsReady, ttsListener, ttsNoted;
    private volatile boolean ttsDone = true;

    private static final class Ai {
        final String id, name, defModel;
        final float pitch, rate;
        Ai(String id, String name, String defModel, float pitch, float rate) {
            this.id = id; this.name = name; this.defModel = defModel; this.pitch = pitch; this.rate = rate;
        }
    }

    private static final Ai[] AIS = {
            new Ai("chatgpt", "ChatGPT", "gpt-4o-mini", 1.0f, 1.0f),
            new Ai("gemini", "Gemini", "gemini-2.0-flash", 1.3f, 1.05f),
            new Ai("claude", "Claude", "claude-sonnet-5-5", 0.85f, 0.95f),
            new Ai("deepseek", "DeepSeek", "deepseek-chat", 0.65f, 1.0f),
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.parseColor("#05060d"));
        getWindow().setNavigationBarColor(Color.parseColor("#05060d"));
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#05060d"));
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new Bridge(), "Android");
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        try {
            tts = new TextToSpeech(this, status -> ttsReady = status == TextToSpeech.SUCCESS);
        } catch (Throwable ignored) {
        }
        web.loadUrl("file:///android_asset/arena.html");
    }

    @Override
    public void onBackPressed() {
        runId++;
        stopTts();
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        runId++;
        ui.removeCallbacksAndMessages(null);
        try {
            if (tts != null) {
                tts.stop();
                tts.shutdown();
            }
        } catch (Throwable ignored) {
        }
        if (web != null) web.destroy();
        super.onDestroy();
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private boolean ttsOn() {
        return prefs().getBoolean("tts", true);
    }

    private void stopTts() {
        ttsDone = true;
        ui.post(() -> {
            try {
                if (tts != null) tts.stop();
            } catch (Throwable ignored) {
            }
        });
    }

    private void emit(JSONObject o) {
        final String js = "window.arena&&arena.ev(" + o.toString() + ")";
        ui.post(() -> { if (web != null) web.evaluateJavascript(js, null); });
    }

    private void emit(String type, String ai, String text) {
        try {
            emit(new JSONObject().put("t", type).put("ai", ai == null ? "" : ai).put("x", text == null ? "" : text));
        } catch (Exception ignored) {
        }
    }

    // ---------- JS -> Java ----------

    private final class Bridge {
        @JavascriptInterface
        public String config() {
            JSONObject o = new JSONObject();
            try {
                JSONArray a = new JSONArray();
                for (Ai ai : AIS) {
                    a.put(new JSONObject().put("id", ai.id).put("name", ai.name)
                            .put("key", prefs().getString("key_" + ai.id, ""))
                            .put("model", prefs().getString("model_" + ai.id, ai.defModel))
                            .put("on", prefs().getBoolean("on_" + ai.id, true)));
                }
                o.put("ais", a);
                o.put("rounds", prefs().getInt("rounds", 2));
                o.put("tts", ttsOn());
            } catch (Exception ignored) {
            }
            return o.toString();
        }

        @JavascriptInterface
        public void save(String json) {
            try {
                JSONObject o = new JSONObject(json);
                SharedPreferences.Editor e = prefs().edit();
                JSONArray a = o.getJSONArray("ais");
                for (int i = 0; i < a.length(); i++) {
                    JSONObject x = a.getJSONObject(i);
                    String id = x.getString("id");
                    e.putString("key_" + id, x.optString("key", "").trim());
                    e.putString("model_" + id, x.optString("model", "").trim());
                    e.putBoolean("on_" + id, x.optBoolean("on", true));
                }
                e.putInt("rounds", Math.max(1, Math.min(4, o.optInt("rounds", 2))));
                e.apply();
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void setTts(boolean on) {
            prefs().edit().putBoolean("tts", on).apply();
            if (!on) stopTts();
        }

        @JavascriptInterface
        public void start(String topic) {
            final String t = topic == null ? "" : topic.trim();
            if (t.isEmpty()) return;
            final int id = ++runId;
            stopTts();
            new Thread(() -> runDebate(id, t), "arena").start();
        }

        @JavascriptInterface
        public void stop() {
            runId++;
            stopTts();
            emit("stopped", "", "");
        }

        @JavascriptInterface
        public void close() {
            runId++;
            stopTts();
            ui.post(DebateArenaActivity.this::finish);
        }
    }

    // ---------- speaking ----------

    private static boolean hasBengali(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0980' && c <= '\u09FF') return true;
        }
        return false;
    }

    private static String spoken(String text) {
        String t = text.replaceAll("(?m)^\\s*VOTE\\s*[:：].*$", "")
                .replaceAll("[*#`_>|~\\[\\]]", " ")
                .replaceAll("\\s+", " ").trim();
        return t.length() > 3500 ? t.substring(0, 3500) : t;
    }

    /** Runs on the UI thread. Returns true when speech was really started. */
    private boolean speakNow(Ai ai, String text) {
        try {
            if (tts == null || !ttsReady) return false;
            if (!ttsListener) {
                ttsListener = true;
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String utteranceId) { }
                    @Override public void onDone(String utteranceId) { ttsDone = true; }
                    @Override public void onError(String utteranceId) { ttsDone = true; }
                });
            }
            boolean bn = hasBengali(text);
            int r;
            if (bn) {
                r = tts.setLanguage(new Locale("bn", "BD"));
                if (r < 0) r = tts.setLanguage(new Locale("bn", "IN"));
                if (r < 0) {
                    if (!ttsNoted) {
                        ttsNoted = true;
                        emit("note", "", "ফোনে বাংলা ভয়েস নেই — শুধু অ্যানিমেশন চলবে (ফোনের TTS সেটিংসে বাংলা ইনস্টল করুন)");
                    }
                    return false;
                }
            } else {
                r = tts.setLanguage(Locale.US);
                if (r < 0) tts.setLanguage(Locale.getDefault());
            }
            tts.setPitch(ai.pitch);
            tts.setSpeechRate(ai.rate);
            int res = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u" + System.nanoTime());
            return res == TextToSpeech.SUCCESS;
        } catch (Throwable e) {
            return false;
        }
    }

    private long estMs(String text) {
        long per = ttsOn() && ttsReady ? 75L : 38L;
        return Math.max(2200L, Math.min(60000L, text.length() * per));
    }

    /** Sends the event to the 3D page, then waits until the voice (or the estimated reading time) is over. */
    private void say(int id, String type, Ai ai, String text, String to, String speak) {
        long ms = estMs(text);
        try {
            JSONObject o = new JSONObject().put("t", type).put("ai", ai.id).put("x", text).put("ms", ms);
            if (to != null) o.put("to", to);
            emit(o);
        } catch (Exception ignored) {
        }
        final String sp = spoken(speak == null ? text : speak);
        boolean started = false;
        if (ttsOn() && ttsReady && !sp.isEmpty()) {
            ttsDone = false;
            final boolean[] ok = {false};
            final CountDownLatch cl = new CountDownLatch(1);
            ui.post(() -> {
                ok[0] = speakNow(ai, sp);
                cl.countDown();
            });
            try {
                cl.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
            }
            if (ok[0]) {
                started = true;
                long t0 = System.currentTimeMillis();
                long max = ms * 2 + 10000;
                while (!ttsDone && alive(id) && System.currentTimeMillis() - t0 < max) sleep(120);
            } else {
                ttsDone = true;
            }
        }
        if (!started) {
            long t0 = System.currentTimeMillis();
            while (alive(id) && System.currentTimeMillis() - t0 < ms) sleep(120);
        }
        if (!alive(id)) {
            stopTts();
            return;
        }
        emit("speakend", ai.id, "");
        sleep(700);
    }

    // ---------- the debate ----------

    private boolean alive(int id) {
        return id == runId && !isFinishing();
    }

    private void runDebate(final int id, final String topic) {
        final List<Ai> on = new ArrayList<>();
        for (Ai ai : AIS) {
            if (prefs().getBoolean("on_" + ai.id, true) && !prefs().getString("key_" + ai.id, "").isEmpty()) on.add(ai);
        }
        if (on.size() < 2) {
            emit("error", "", "কমপক্ষে ২টা AI-এর API key দিন (⚙ সেটিংস)");
            return;
        }
        int rounds = prefs().getInt("rounds", 2);
        emit("topic", "", topic);
        StringBuilder log = new StringBuilder();
        Map<String, String> last = new HashMap<>();
        final String lang = "Reply in the same language the person used for the topic.";

        // ---- round 1: everybody thinks at the same time, then they speak one by one ----
        emit("round", on.get(0).id, "1");
        emit("thinkall", "", "");
        final Map<String, String> first = new ConcurrentHashMap<>();
        final Map<String, String> errs = new ConcurrentHashMap<>();
        final String p1 = "Topic from the user: " + topic + "\n\nGive your best, honest answer or position in at most 120 words. "
                + "Be concrete. " + lang;
        List<Thread> ths = new ArrayList<>();
        for (final Ai ai : on) {
            Thread th = new Thread(() -> {
                String[] err = new String[1];
                String o = call(ai, p1, err);
                if (o != null) first.put(ai.id, o);
                else errs.put(ai.id, err[0] == null ? "ব্যর্থ" : err[0]);
            });
            th.start();
            ths.add(th);
        }
        for (Thread th : ths) {
            try {
                th.join();
            } catch (InterruptedException ignored) {
            }
        }
        for (Ai ai : on) {
            if (!alive(id)) return;
            emit("round", ai.id, "1");
            String o = first.get(ai.id);
            if (o == null) {
                emit("fail", ai.id, errs.get(ai.id));
                continue;
            }
            log.append("[").append(ai.name).append(" · round 1]\n").append(o).append("\n\n");
            last.put(ai.id, o);
            say(id, "say", ai, o, null, null);
        }

        // ---- rounds 2+: each one reads the others and answers back ----
        for (int r = 2; r <= rounds; r++) {
            for (Ai ai : on) {
                if (!alive(id)) return;
                emit("round", ai.id, String.valueOf(r));
                emit("think", ai.id, "");
                String prompt = "Topic from the user: " + topic + "\n\nDebate so far:\n" + log
                        + "\nYou are " + ai.name + ". Read the other AIs carefully. In at most 120 words: point out what is wrong or missing in their answers, "
                        + "admit what they got right, and give your improved answer. " + lang;
                String[] err = new String[1];
                String out = call(ai, prompt, err);
                if (!alive(id)) return;
                if (out == null) {
                    emit("fail", ai.id, err[0]);
                    continue;
                }
                log.append("[").append(ai.name).append(" · round ").append(r).append("]\n").append(out).append("\n\n");
                last.put(ai.id, out);
                say(id, "say", ai, out, null, null);
            }
        }

        // ---- vote: all AIs vote at the same time (not for themselves), then the votes are shown one by one ----
        if (!alive(id)) return;
        emit("phase", "", "vote");
        emit("thinkall", "", "");
        final Map<String, Integer> votes = new HashMap<>();
        for (Ai ai : on) votes.put(ai.id, 0);
        final StringBuilder opts = new StringBuilder();
        for (Ai ai : on) if (last.containsKey(ai.id)) opts.append("- ").append(ai.id).append(" = ").append(ai.name).append("\n");
        final String logS = log.toString();
        final Map<String, String> vout = new ConcurrentHashMap<>();
        List<Thread> vts = new ArrayList<>();
        for (final Ai ai : on) {
            Thread th = new Thread(() -> {
                String p = "Topic: " + topic + "\n\nFull debate:\n" + logS + "\nNow vote. Which ONE AI gave the best, most correct and most useful answer overall? "
                        + "You may NOT vote for yourself (" + ai.id + "). Candidates:\n" + opts
                        + "Write the first line exactly as 'VOTE: <id>' and then one short sentence of reason. " + lang;
                String o = call(ai, p, new String[1]);
                if (o != null) vout.put(ai.id, o);
            });
            th.start();
            vts.add(th);
        }
        for (Thread th : vts) {
            try {
                th.join();
            } catch (InterruptedException ignored) {
            }
        }
        for (Ai ai : on) {
            if (!alive(id)) return;
            String out = vout.get(ai.id);
            String pick = null;
            if (out != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)VOTE\\s*[:：]\\s*([a-z]+)").matcher(out);
                if (m.find()) pick = m.group(1).toLowerCase(Locale.ROOT);
            }
            if (pick == null || !votes.containsKey(pick) || pick.equals(ai.id)) {
                emit("fail", ai.id, "ভোট গণনা হয়নি");
            } else {
                votes.put(pick, votes.get(pick) + 1);
                say(id, "vote", ai, out, pick, null);
            }
        }

        Ai winner = null;
        int best = -1;
        boolean tie = false;
        for (Ai ai : on) {
            int v = votes.get(ai.id);
            if (v > best) { best = v; winner = ai; tie = false; }
            else if (v == best) tie = true;
        }
        try {
            JSONObject res = new JSONObject();
            for (Ai ai : on) res.put(ai.id, votes.get(ai.id));
            emit(new JSONObject().put("t", "result").put("ai", winner == null ? "" : winner.id).put("votes", res).put("tie", tie));
        } catch (Exception ignored) {
        }
        sleep(4200);
        if (winner == null || !alive(id)) return;

        // ---- the winner writes the final answer ----
        emit("think", winner.id, "");
        String fp = "Topic from the user: " + topic + "\n\nFull debate:\n" + log
                + "\nYou won the vote. Write the ONE final best answer for the user: combine the correct points from everyone, "
                + "fix the mistakes, mention real disagreements briefly. Clear and ready to use. " + lang;
        String fin = call(winner, fp, new String[1]);
        if (!alive(id)) return;
        if (fin == null) fin = last.get(winner.id);
        if (fin == null) fin = "";
        say(id, "final", winner, fin, null, null);
        emit("done", "", "");
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    // ---------- provider calls ----------

    private String call(Ai ai, String prompt, String[] err) {
        String key = prefs().getString("key_" + ai.id, "");
        String model = prefs().getString("model_" + ai.id, ai.defModel);
        if (model == null || model.isEmpty()) model = ai.defModel;
        try {
            String url;
            JSONObject body = new JSONObject();
            Map<String, String> h = new HashMap<>();
            switch (ai.id) {
                case "claude":
                    url = "https://api.anthropic.com/v1/messages";
                    h.put("x-api-key", key);
                    h.put("anthropic-version", "2023-06-01");
                    body.put("model", model).put("max_tokens", 1200)
                            .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", prompt)));
                    break;
                case "gemini":
                    url = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + key;
                    body.put("contents", new JSONArray().put(new JSONObject()
                            .put("parts", new JSONArray().put(new JSONObject().put("text", prompt)))));
                    break;
                case "deepseek":
                    url = "https://api.deepseek.com/chat/completions";
                    h.put("Authorization", "Bearer " + key);
                    body.put("model", model).put("max_tokens", 1200)
                            .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", prompt)));
                    break;
                default:
                    url = "https://api.openai.com/v1/chat/completions";
                    h.put("Authorization", "Bearer " + key);
                    body.put("model", model)
                            .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", prompt)));
            }
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(90000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            for (Map.Entry<String, String> e : h.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
            OutputStream os = c.getOutputStream();
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            os.close();
            int code = c.getResponseCode();
            InputStream is = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
                br.close();
            }
            if (code < 200 || code >= 300) {
                String m = sb.toString();
                err[0] = ai.name + " HTTP " + code + (m.length() > 160 ? " " + m.substring(0, 160) : " " + m);
                return null;
            }
            JSONObject j = new JSONObject(sb.toString());
            String text;
            if (ai.id.equals("claude")) {
                JSONArray ca = j.getJSONArray("content");
                StringBuilder t = new StringBuilder();
                for (int i = 0; i < ca.length(); i++) t.append(ca.getJSONObject(i).optString("text", ""));
                text = t.toString();
            } else if (ai.id.equals("gemini")) {
                JSONArray ps = j.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts");
                StringBuilder t = new StringBuilder();
                for (int i = 0; i < ps.length(); i++) t.append(ps.getJSONObject(i).optString("text", ""));
                text = t.toString();
            } else {
                text = j.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "");
            }
            text = text.trim();
            if (text.isEmpty()) {
                err[0] = ai.name + " খালি উত্তর দিয়েছে";
                return null;
            }
            return text;
        } catch (Exception e) {
            err[0] = ai.name + ": " + e.getClass().getSimpleName() + " " + e.getMessage();
            return null;
        }
    }
}
