package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Search history (newest first, last 50) + an offline cache of YouTube's search suggestions.
 * Suggestions are fetched when online and kept on disk, so typing still suggests something with no network.
 */
final class SearchHistory {
    private SearchHistory() {}

    private static final String PREF = "ytp_search", K_HIST = "hist", K_SUG = "sug";
    private static final int MAX_HIST = 50, MAX_SUG_KEYS = 200;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static String norm(String q) {
        return q == null ? "" : q.replaceAll("\\s+", " ").trim();
    }

    // ── history ─────────────────────────────────────────────────────────────

    static synchronized List<String> all(Context c) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString(K_HIST, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) { }
        return out;
    }

    private static void writeHist(Context c, List<String> l) {
        sp(c).edit().putString(K_HIST, new JSONArray(l).toString()).apply();
    }

    static synchronized void add(Context c, String query) {
        String q = norm(query);
        if (c == null || q.isEmpty() || q.length() > 120) return;
        List<String> l = all(c);
        for (int i = 0; i < l.size(); i++) if (l.get(i).equalsIgnoreCase(q)) { l.remove(i); break; }
        l.add(0, q);
        while (l.size() > MAX_HIST) l.remove(l.size() - 1);
        writeHist(c, l);
    }

    static synchronized void remove(Context c, String query) {
        List<String> l = all(c);
        for (int i = 0; i < l.size(); i++) if (l.get(i).equalsIgnoreCase(query)) { l.remove(i); break; }
        writeHist(c, l);
    }

    static synchronized void clear(Context c) {
        sp(c).edit().remove(K_HIST).apply();
    }

    // ── suggestions (offline cache) ─────────────────────────────────────────

    private static JSONObject cache(Context c) {
        try { return new JSONObject(sp(c).getString(K_SUG, "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    /** what can be suggested for this text without any network: history first, then cached suggestions */
    static synchronized List<String> offline(Context c, String text, int max) {
        String t = norm(text).toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if (t.isEmpty()) {
            List<String> h = all(c);
            return h.size() > max ? new ArrayList<>(h.subList(0, max)) : h;
        }
        for (String h : all(c)) if (h.toLowerCase(Locale.ROOT).contains(t) && !out.contains(h)) out.add(h);
        try {
            JSONObject cc = cache(c);
            // exact cached answer for this text, else the longest cached shorter prefix filtered by the text
            JSONArray exact = cc.optJSONArray(t);
            if (exact != null) {
                for (int i = 0; i < exact.length(); i++) addUnique(out, exact.getString(i));
            } else {
                for (int n = t.length() - 1; n >= 1; n--) {
                    JSONArray a = cc.optJSONArray(t.substring(0, n));
                    if (a == null) continue;
                    for (int i = 0; i < a.length(); i++) {
                        String s = a.getString(i);
                        if (s.toLowerCase(Locale.ROOT).contains(t)) addUnique(out, s);
                    }
                    break;
                }
            }
        } catch (Exception ignored) { }
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    private static void addUnique(List<String> l, String s) {
        for (String x : l) if (x.equalsIgnoreCase(s)) return;
        l.add(s);
    }

    /** blocking network call: fetch suggestions, store them in the cache, return them (empty on failure) */
    static List<String> fetchOnline(Context c, String text) {
        List<String> out = new ArrayList<>();
        String t = norm(text);
        if (t.isEmpty()) return out;
        HttpURLConnection h = null;
        try {
            URL u = new URL("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q=" + URLEncoder.encode(t, "UTF-8"));
            h = (HttpURLConnection) u.openConnection();
            h.setConnectTimeout(4000);
            h.setReadTimeout(4000);
            if (h.getResponseCode() != 200) return out;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null && sb.length() < 20000) sb.append(line);
            }
            JSONArray a = new JSONArray(sb.toString()).getJSONArray(1);
            for (int i = 0; i < a.length() && i < 10; i++) out.add(a.getString(i));
            store(c, t.toLowerCase(Locale.ROOT), out);
        } catch (Exception ignored) {
        } finally {
            if (h != null) h.disconnect();
        }
        return out;
    }

    private static synchronized void store(Context c, String key, List<String> sug) {
        if (sug.isEmpty()) return;
        try {
            JSONObject cc = cache(c);
            if (cc.length() >= MAX_SUG_KEYS) cc = new JSONObject();      // simple bound: start over when full
            cc.put(key, new JSONArray(sug));
            sp(c).edit().putString(K_SUG, cc.toString()).apply();
        } catch (Exception ignored) { }
    }

    static String searchUrl(String q) {
        try { return "https://m.youtube.com/results?search_query=" + URLEncoder.encode(norm(q), "UTF-8"); }
        catch (Exception e) { return "https://m.youtube.com/"; }
    }
}
