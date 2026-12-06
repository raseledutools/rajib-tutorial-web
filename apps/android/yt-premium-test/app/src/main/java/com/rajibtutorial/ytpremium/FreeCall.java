package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Free-call registry client. A number that is registered by an app user is a FREE (internet) call,
 * every other number is a PAID call through Alap. Numbers leave the phone only as SHA-256 hashes.
 */
public final class FreeCall {
    private static final String PREF = "ytp_freecall";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private FreeCall() { }

    /** Bangladesh mobile number in 8801XXXXXXXXX form, or "" when it is not one. */
    public static String normalize(String raw) {
        String d = raw == null ? "" : raw.replaceAll("[^\\d]", "");
        if (d.matches("^8801[3-9]\\d{8}$")) return d;
        if (d.matches("^01[3-9]\\d{8}$")) return "88" + d;
        if (d.matches("^1[3-9]\\d{8}$")) return "880" + d;
        return "";
    }

    static String hash(String normalized) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("ytp-call:" + normalized).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String base(Context c) {
        String u = c.getString(R.string.ytp_call_backend).trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences(PREF, Context.MODE_PRIVATE); }

    /** false when the build has no backend URL: everything is then treated as Paid. */
    public static boolean enabled(Context c) { return !base(c).isEmpty(); }

    public static String myNumber(Context c) { return sp(c).getString("my", ""); }

    public static boolean askedForNumber(Context c) { return sp(c).getBoolean("asked", false); }

    public static void markAsked(Context c) { sp(c).edit().putBoolean("asked", true).apply(); }

    public static boolean isFree(Context c, String number) {
        String n = normalize(number);
        if (n.isEmpty() || n.equals(myNumber(c))) return false;
        return sp(c).getStringSet("free", new HashSet<String>()).contains(hash(n));
    }

    private static String post(String url, JSONObject body) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(8000);
        con.setReadTimeout(12000);
        con.setRequestMethod("POST");
        con.setRequestProperty("Content-Type", "application/json");
        con.setDoOutput(true);
        try (OutputStream o = con.getOutputStream()) { o.write(body.toString().getBytes("UTF-8")); }
        int code = con.getResponseCode();
        java.io.InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream();
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while (in != null && (n = in.read(buf)) > 0) bo.write(buf, 0, n);
        if (code >= 400) throw new Exception("HTTP " + code);
        return bo.toString("UTF-8");
    }

    /** Registers this phone's own number (unverified for now). cb gets true on success, on the main thread. */
    public static void register(final Context c, final String number, final java.util.function.Consumer<Boolean> cb) {
        final String n = normalize(number);
        if (n.isEmpty() || !enabled(c)) { cb.accept(false); return; }
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            boolean ok = false;
            try {
                post(base(app) + "/phone/register", new JSONObject().put("mobile", n));
                sp(app).edit().putString("my", n).apply();
                ok = true;
            } catch (Exception ignored) { }
            final boolean res = ok;
            MAIN.post(() -> cb.accept(res));
        }).start();
    }

    /** Asks the server which of these contact numbers are app users, caches the answer, then runs done on the main thread. */
    public static void refresh(final Context c, final List<String> numbers, final Runnable done) {
        if (!enabled(c)) return;
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                Set<String> all = new HashSet<>();
                for (String raw : numbers) {
                    String n = normalize(raw);
                    if (!n.isEmpty()) all.add(hash(n));
                }
                List<String> ids = new java.util.ArrayList<>(all);
                Set<String> free = new HashSet<>();
                for (int i = 0; i < ids.size(); i += 400) {
                    JSONArray arr = new JSONArray(ids.subList(i, Math.min(ids.size(), i + 400)));
                    JSONObject r = new JSONObject(post(base(app) + "/phone/lookup", new JSONObject().put("hashes", arr)));
                    JSONArray reg = r.optJSONArray("registered");
                    for (int k = 0; reg != null && k < reg.length(); k++) free.add(reg.getString(k));
                }
                sp(app).edit().putStringSet("free", free).apply();
                MAIN.post(done);
            } catch (Exception ignored) { }
        }).start();
    }
}
