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
    private static final String[][] MODELS = {{"gemini-3.1-flash-lite", "minimal"}, {"gemini-3.8-flash", "low"}};
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build();

    private final List<String[]> files = new ArrayList<>();   // {base64, mime type} for the next question

    /** the key saved on this phone, else the one built into the app; empty when there is none */
    static String key(Context c) {
        String k = c.getSharedPreferences("ytp", Context.MODE_PRIVATE).getString(GeminiKeyActivity.PREF, "");
        return k.isEmpty() ? c.getString(R.string.ytp_gemini_key) : k;
    }

    synchronized void clear() { files.clear(); }

    synchronized void attach(String b64, String mime) { files.add(new String[]{b64, mime}); }

    /** blocking, never on the UI thread. Returns null and fills err[0] when there is no answer. */
    String ask(String key, String prompt, String[] err, ChatGptWeb.Alive alive, java.util.function.Consumer<String> partial) {
        try {
            JSONArray parts = new JSONArray();
            synchronized (this) {
                for (String[] f : files)
                    parts.put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", f[1]).put("data", f[0])));
                files.clear();
            }
            parts.put(new JSONObject().put("text", prompt));
            for (String[] m : MODELS) {
                JSONObject body = new JSONObject()
                        .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
                        .put("generationConfig", new JSONObject().put("thinkingConfig", new JSONObject().put("thinkingLevel", m[1])));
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
                        if (c == 429 || c == 404 || c >= 500) continue;     // busy or gone: try the next model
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
                    return out.toString();
                } catch (java.io.IOException slow) {                // no answer in time: try the next model
                    if (out.length() > 0) return out.toString();
                    err[0] = "Gemini সাড়া দিচ্ছে না, internet check করে আবার চাপুন (" + slow.getClass().getSimpleName() + ")";
                }
            }
        } catch (Exception e) {
            err[0] = "Internet connection check korun (" + e.getClass().getSimpleName() + ")";
        }
        return null;
    }
}
