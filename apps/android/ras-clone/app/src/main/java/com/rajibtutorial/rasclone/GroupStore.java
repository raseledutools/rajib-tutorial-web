package com.rajibtutorial.rasclone;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * AI group chat: the groups this phone has joined (id, name, code, token) and the calls to the
 * server's /room routes (backend/server.js). The AI keys live on the server, never on the phone.
 */
final class GroupStore {

    private static final String DEFAULT_SERVER = "https://rasfocus-backend.onrender.com";

    private GroupStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("ai_groups", Context.MODE_PRIVATE);
    }

    /** Same server address as the single chat screen's settings. */
    static String server(Context c) {
        String s = c.getSharedPreferences("chat_ui", Context.MODE_PRIVATE).getString("server_url", DEFAULT_SERVER);
        s = s == null || s.trim().isEmpty() ? DEFAULT_SERVER : s.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    static void setServer(Context c, String url) {
        c.getSharedPreferences("chat_ui", Context.MODE_PRIVATE).edit().putString("server_url", url).apply();
    }

    static String myName(Context c) {
        return sp(c).getString("my_name", "");
    }

    static void setMyName(Context c, String name) {
        sp(c).edit().putString("my_name", name).apply();
    }

    static JSONArray groups(Context c) {
        try {
            return new JSONArray(sp(c).getString("groups", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    static JSONObject group(Context c, String id) {
        JSONArray a = groups(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject g = a.optJSONObject(i);
            if (g != null && id.equals(g.optString("roomId"))) return g;
        }
        return null;
    }

    /** Saves the answer of /room/create or /room/join (newest first). */
    static void saveGroup(Context c, JSONObject g) {
        JSONArray a = groups(c), out = new JSONArray();
        out.put(g);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !o.optString("roomId").equals(g.optString("roomId"))) out.put(o);
        }
        sp(c).edit().putString("groups", out.toString()).apply();
    }

    static void removeGroup(Context c, String id) {
        JSONArray a = groups(c), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !o.optString("roomId").equals(id)) out.put(o);
        }
        sp(c).edit().putString("groups", out.toString()).apply();
    }

    /** Blocking HTTP call; run it on a background thread. Throws with a readable message on failure. */
    static JSONObject call(Context c, String method, String path, String token, JSONObject body) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(server(c) + path).openConnection();
        try {
            h.setRequestMethod(method);
            h.setConnectTimeout(20000);
            h.setReadTimeout(70000); // a sleeping free server can take a while to wake up
            if (token != null) h.setRequestProperty("x-room-token", token);
            if (body != null) {
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream os = h.getOutputStream()) {
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            if (in != null) {
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
            }
            JSONObject json;
            try {
                json = new JSONObject(new String(buf.toByteArray(), StandardCharsets.UTF_8));
            } catch (Exception e) {
                throw new Exception("সার্ভার ঠিক উত্তর দেয়নি (" + code + ")");
            }
            if (code >= 400) throw new Exception(json.optString("error", "সার্ভার সমস্যা (" + code + ")"));
            return json;
        } finally {
            h.disconnect();
        }
    }
}
