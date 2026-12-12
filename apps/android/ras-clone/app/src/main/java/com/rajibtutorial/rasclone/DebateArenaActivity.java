package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import java.util.Map;

/**
 * 3D debate arena (standalone). The person gives a topic first; ChatGPT, Gemini, Claude and DeepSeek
 * argue in rounds (each one reads the others), then every AI votes for the best answer (not its own),
 * and the winner writes the final answer. Everything is shown live in assets/arena.html (CSS 3D, offline).
 * Uses each provider's own API key, saved only on this phone.
 */
public class DebateArenaActivity extends Activity {

    private static final String PREFS = "arena";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebView web;
    private volatile int runId = 0;

    private static final class Ai {
        final String id, name, defModel;
        Ai(String id, String name, String defModel) { this.id = id; this.name = name; this.defModel = defModel; }
    }

    private static final Ai[] AIS = {
            new Ai("chatgpt", "ChatGPT", "gpt-4o-mini"),
            new Ai("gemini", "Gemini", "gemini-2.0-flash"),
            new Ai("claude", "Claude", "claude-sonnet-5-5"),
            new Ai("deepseek", "DeepSeek", "deepseek-chat"),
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
        web.loadUrl("file:///android_asset/arena.html");
    }

    @Override
    public void onBackPressed() {
        runId++;
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        runId++;
        ui.removeCallbacksAndMessages(null);
        if (web != null) web.destroy();
        super.onDestroy();
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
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
                    String m = x.optString("model", "").trim();
                    e.putString("model_" + id, m);
                    e.putBoolean("on_" + id, x.optBoolean("on", true));
                }
                e.putInt("rounds", Math.max(1, Math.min(4, o.optInt("rounds", 2))));
                e.apply();
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void start(String topic) {
            final String t = topic == null ? "" : topic.trim();
            if (t.isEmpty()) return;
            final int id = ++runId;
            new Thread(() -> runDebate(id, t), "arena").start();
        }

        @JavascriptInterface
        public void stop() {
            runId++;
            emit("stopped", "", "");
        }

        @JavascriptInterface
        public void close() {
            ui.post(DebateArenaActivity.this::finish);
        }
    }

    // ---------- the debate ----------

    private boolean alive(int id) {
        return id == runId && !isFinishing();
    }

    private void runDebate(int id, String topic) {
        List<Ai> on = new ArrayList<>();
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

        for (int r = 1; r <= rounds; r++) {
            for (Ai ai : on) {
                if (!alive(id)) return;
                emit("round", ai.id, String.valueOf(r));
                emit("think", ai.id, "");
                String prompt = r == 1
                        ? "Topic from the user: " + topic + "\n\nGive your best, honest answer or position in at most 120 words. "
                        + "Be concrete. " + lang
                        : "Topic from the user: " + topic + "\n\nDebate so far:\n" + log
                        + "\nYou are " + ai.name + ". Read the other AIs carefully. In at most 120 words: point out what is wrong or missing in their answers, "
                        + "admit what they got right, and give your improved answer. " + lang;
                String out = call(ai, prompt);
                if (!alive(id)) return;
                if (out == null) {
                    emit("fail", ai.id, lastError);
                    continue;
                }
                log.append("[").append(ai.name).append(" · round ").append(r).append("]\n").append(out).append("\n\n");
                last.put(ai.id, out);
                emit("say", ai.id, out);
                sleep(900);
            }
        }

        // ---- vote: every AI picks the best answer that is not its own ----
        emit("phase", "", "vote");
        Map<String, Integer> votes = new HashMap<>();
        for (Ai ai : on) votes.put(ai.id, 0);
        StringBuilder opts = new StringBuilder();
        for (Ai ai : on) if (last.containsKey(ai.id)) opts.append("- ").append(ai.id).append(" = ").append(ai.name).append("\n");
        for (Ai ai : on) {
            if (!alive(id)) return;
            emit("think", ai.id, "");
            String p = "Topic: " + topic + "\n\nFull debate:\n" + log + "\nNow vote. Which ONE AI gave the best, most correct and most useful answer overall? "
                    + "You may NOT vote for yourself (" + ai.id + "). Candidates:\n" + opts
                    + "Write the first line exactly as 'VOTE: <id>' and then one short sentence of reason. " + lang;
            String out = call(ai, p);
            if (!alive(id)) return;
            String pick = null;
            if (out != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)VOTE\\s*[:：]\\s*([a-z]+)").matcher(out);
                if (m.find()) pick = m.group(1).toLowerCase();
            }
            if (pick == null || !votes.containsKey(pick) || pick.equals(ai.id)) {
                emit("vote", ai.id, "");
            } else {
                votes.put(pick, votes.get(pick) + 1);
                try {
                    emit(new JSONObject().put("t", "vote").put("ai", ai.id).put("to", pick).put("x", out == null ? "" : out));
                } catch (Exception ignored) {
                }
            }
            sleep(1200);
        }

        Ai winner = null;
        int best = -1;
        boolean tie = false;
        for (Ai ai : on) {
            int v = votes.get(ai.id);
            if (v > best) { best = v; winner = ai; tie = false; }
            else if (v == best) tie = true;
        }
        JSONObject res = new JSONObject();
        try {
            for (Ai ai : on) res.put(ai.id, votes.get(ai.id));
            emit(new JSONObject().put("t", "result").put("ai", winner == null ? "" : winner.id).put("votes", res).put("tie", tie));
        } catch (Exception ignored) {
        }
        sleep(2500);
        if (winner == null) return;

        // ---- the winner writes the final answer ----
        if (!alive(id)) return;
        emit("think", winner.id, "");
        String fp = "Topic from the user: " + topic + "\n\nFull debate:\n" + log
                + "\nYou won the vote. Write the ONE final best answer for the user: combine the correct points from everyone, "
                + "fix the mistakes, mention real disagreements briefly. Clear and ready to use. " + lang;
        String fin = call(winner, fp);
        if (!alive(id)) return;
        if (fin == null) fin = last.get(winner.id);
        emit("final", winner.id, fin == null ? "" : fin);
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    // ---------- provider calls ----------

    private volatile String lastError = "";

    private String call(Ai ai, String prompt) {
        String key = prefs().getString("key_" + ai.id, "");
        String model = prefs().getString("model_" + ai.id, ai.defModel);
        if (model.isEmpty()) model = ai.defModel;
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
                lastError = ai.name + " HTTP " + code + (m.length() > 160 ? " " + m.substring(0, 160) : " " + m);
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
                lastError = ai.name + " খালি উত্তর দিয়েছে";
                return null;
            }
            return text;
        } catch (Exception e) {
            lastError = ai.name + ": " + e.getClass().getSimpleName() + " " + e.getMessage();
            return null;
        }
    }
}
