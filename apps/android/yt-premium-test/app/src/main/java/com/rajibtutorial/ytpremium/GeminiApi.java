package com.rajibtutorial.ytpremium;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** Gemini answered through its API, used in place of the hidden gemini.google.com page. */
final class GeminiApi {
    private static final String[][] MODELS = {{"gemini-3.1-flash-lite", "minimal"}, {"gemini-3.8-flash", "low"},
            {"gemini-3.5-flash-lite", ""}, {"gemini-flash-latest", ""}};   // spares, with their own default thinking
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build();

    private final List<String[]> files = new ArrayList<>();   // {base64, mime type} for the next question

    /** the key saved on this phone, else the one built into the app; empty when there is none */
    static String key(Context c) {
        String k = c.getSharedPreferences("ytp", Context.MODE_PRIVATE).getString(GeminiKeyActivity.PREF, "");
        return k.isEmpty() ? c.getString(R.string.ytp_gemini_key) : k;
    }

    /** the chat so far, {"user"|"model", text}: sent with every question so Gemini remembers what was said */
    private final List<String[]> history = new ArrayList<>();
    private static final int MAX_HISTORY_CHARS = 80000;

    synchronized void clear() { files.clear(); }

    /** a new chat: forget the files and everything said before */
    synchronized void reset() { files.clear(); history.clear(); }

    private synchronized JSONArray contents(JSONArray nowParts) throws org.json.JSONException {
        JSONArray all = new JSONArray();
        for (String[] h : history)
            all.put(new JSONObject().put("role", h[0]).put("parts", new JSONArray().put(new JSONObject().put("text", h[1]))));
        return all.put(new JSONObject().put("role", "user").put("parts", nowParts));
    }

    private synchronized void remember(String asked, String answered, boolean withFile) {
        history.add(new String[]{"user", withFile ? asked + "\n(এর সাথে একটা ফাইল ছিল)" : asked});
        history.add(new String[]{"model", answered});
        int total = 0;
        for (String[] h : history) total += h[1].length();
        while (total > MAX_HISTORY_CHARS && history.size() > 2) { total -= history.get(0)[1].length(); history.remove(0); }
        if (!history.isEmpty() && history.get(0)[0].equals("model")) history.remove(0);        // a chat must start with the user
    }

    synchronized void attach(String b64, String mime) { files.add(new String[]{b64, mime}); }

    /** the type to send a file as, null when the API cannot read it */
    private static String accepted(String mime) {
        String m = mime == null ? "" : mime.toLowerCase(java.util.Locale.ROOT).split(";")[0].trim();
        if (m.equals("image/jpg")) return "image/jpeg";
        if (m.matches("image/(png|jpeg|webp|heic|heif)|application/pdf|(audio|video)/.+")) return m;
        if (m.startsWith("text/") || m.matches("application/(json|xml|javascript|x-sh|csv|x-yaml|sql)")) return "text/plain";
        return null;
    }

    /** blocking, never on the UI thread. Returns null and fills err[0] when there is no answer. */
    String ask(String key, String prompt, String[] err, ChatGptWeb.Alive alive, java.util.function.Consumer<String> partial) {
        try {
            JSONArray parts = new JSONArray();
            boolean hadFile = false;
            synchronized (this) {
                for (String[] f : files) {
                    String mime = accepted(f[1]);
                    if (mime == null) {   // sending it anyway fails the whole question with error 400
                        err[0] = "Gemini এই ধরনের ফাইল পড়তে পারে না (" + f[1] + ")। PDF, ছবি বা text ফাইল দিন।";
                        files.clear();
                        return null;
                    }
                    parts.put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", mime).put("data", f[0])));
                }
                hadFile = !files.isEmpty();
                files.clear();
            }
            parts.put(new JSONObject().put("text", prompt));
            boolean busy = false;
            for (int n = 0; n < MODELS.length * 2; n++) {
                if (n == MODELS.length) {           // every model failed: once more, only if some were just busy
                    if (!busy) break;
                    Thread.sleep(3000);
                }
                if (!alive.ok()) return null;
                String[] m = MODELS[n % MODELS.length];
                JSONObject body = new JSONObject()
                        .put("contents", contents(parts));
                if (!m[1].isEmpty()) body.put("generationConfig", new JSONObject().put("thinkingConfig", new JSONObject().put("thinkingLevel", m[1])));
                Request q = new Request.Builder()
                        .url("https://generativelanguage.googleapis.com/v1beta/models/" + m[0] + ":streamGenerateContent?alt=sse")
                        .header("x-goog-api-key", key)
                        .post(RequestBody.create(body.toString(), MediaType.parse("application/json")))
                        .build();
                StringBuilder out = new StringBuilder();
                try (Response r = HTTP.newCall(q).execute()) {
                    if (!r.isSuccessful() || r.body() == null) {
                        int c = r.code();
                        String said = "";
                        try { said = new JSONObject(r.body().string()).getJSONObject("error").getString("message"); } catch (Exception ignored) { }
                        err[0] = c == 429 ? "Gemini free limit শেষ, একটু পরে চেষ্টা করুন" : "Gemini error " + c + ": " + said;
                        if (c >= 500) busy = true;
                        if (c == 400 || c == 429 || c == 404 || c >= 500) continue;     // refused, busy or gone: try the next model
                        return null;
                    }
                    String line;
                    while ((line = r.body().source().readUtf8Line()) != null) {
                        if (!alive.ok()) return null;
                        if (!line.startsWith("data:")) continue;
                        JSONArray c = new JSONObject(line.substring(5)).optJSONArray("candidates");
                        JSONObject content = c == null || c.length() == 0 ? null : c.getJSONObject(0).optJSONObject("content");
                        JSONArray ps = content == null ? null : content.optJSONArray("parts");
                        if (ps == null) continue;
                        for (int i = 0; i < ps.length(); i++)
                            if (!ps.getJSONObject(i).optBoolean("thought")) out.append(ps.getJSONObject(i).optString("text"));
                        if (partial != null && out.length() > 0) partial.accept(out.toString());
                    }
                    if (out.length() == 0) { err[0] = "Gemini কোনো উত্তর দেয়নি"; return null; }
                    err[0] = "";
                    remember(prompt, out.toString(), hadFile);
                    return out.toString();
                } catch (java.io.IOException slow) {                // no answer in time: try the next model
                    if (out.length() > 0) { remember(prompt, out.toString(), hadFile); return out.toString(); }
                    err[0] = "Gemini সাড়া দিচ্ছে না, internet check করে আবার চাপুন (" + slow.getClass().getSimpleName() + ")";
                }
            }
        } catch (Exception e) {
            err[0] = "Internet connection check korun (" + e.getClass().getSimpleName() + ")";
        }
        return null;
    }
}
