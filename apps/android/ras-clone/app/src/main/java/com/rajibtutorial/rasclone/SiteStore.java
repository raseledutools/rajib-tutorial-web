package com.rajibtutorial.rasclone;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Saved websites ("website clones"): name + address, kept on the phone. */
final class SiteStore {

    static final class Site {
        String id;
        String name;
        String url;
    }

    private SiteStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("sites", Context.MODE_PRIVATE);
    }

    static List<Site> all(Context c) {
        List<Site> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("list", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Site s = new Site();
                s.id = o.getString("id");
                s.name = o.getString("name");
                s.url = o.getString("url");
                out.add(s);
            }
        } catch (Exception ignored) {
            // empty or damaged list: start again from nothing
        }
        return out;
    }

    private static void save(Context c, List<Site> list) {
        try {
            JSONArray a = new JSONArray();
            for (Site s : list) {
                a.put(new JSONObject().put("id", s.id).put("name", s.name).put("url", s.url));
            }
            sp(c).edit().putString("list", a.toString()).apply();
        } catch (Exception ignored) {
            // JSON of plain strings cannot fail
        }
    }

    static Site add(Context c, String name, String url) {
        List<Site> list = all(c);
        Site s = new Site();
        s.id = UUID.randomUUID().toString();
        s.name = name;
        s.url = url;
        list.add(s);
        save(c, list);
        return s;
    }

    static void rename(Context c, String id, String name) {
        List<Site> list = all(c);
        for (Site s : list) if (s.id.equals(id)) s.name = name;
        save(c, list);
    }

    static void remove(Context c, String id) {
        List<Site> list = all(c);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).id.equals(id)) list.remove(i);
        save(c, list);
    }

    /** "example.com/page" -> "https://example.com/page"; null if nothing usable was typed. */
    static String normalize(String input) {
        if (input == null) return null;
        String u = input.trim();
        if (u.isEmpty() || u.contains(" ")) return null;
        if (!u.contains("://")) u = "https://" + u;
        if (!u.startsWith("http://") && !u.startsWith("https://")) return null;
        return u;
    }

    static String hostOf(String url) {
        try {
            String h = android.net.Uri.parse(url).getHost();
            return h == null ? url : h.replaceFirst("^www\\.", "");
        } catch (Exception e) {
            return url;
        }
    }
}
