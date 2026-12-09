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
        String css = "";
        String js = "";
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
                s.css = o.optString("css", "");
                s.js = o.optString("js", "");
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
                a.put(new JSONObject().put("id", s.id).put("name", s.name).put("url", s.url)
                        .put("css", s.css).put("js", s.js));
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
        final Context app = c.getApplicationContext();
        IconCache.async(() -> IconCache.resolve(app, s, false)); // real icon ready before the list is drawn
        return s;
    }

    static void rename(Context c, String id, String name) {
        List<Site> list = all(c);
        for (Site s : list) if (s.id.equals(id)) s.name = name;
        save(c, list);
    }

    static void setInject(Context c, String id, String css, String js) {
        List<Site> list = all(c);
        for (Site s : list) {
            if (s.id.equals(id)) {
                s.css = css;
                s.js = js;
            }
        }
        save(c, list);
    }

    static Site find(Context c, String id) {
        if (id == null) return null;
        for (Site s : all(c)) if (s.id.equals(id)) return s;
        return null;
    }

    /** Built-in look for known sites: {css, js}. Empty strings when there is no preset. */
    static String[] presetFor(String url) {
        String host = hostOf(url);
        if (host.equals("claude.ai") || host.endsWith(".claude.ai")) {
            String css = "::-webkit-scrollbar{display:none!important}"
                    + "html,body{-webkit-tap-highlight-color:transparent;overscroll-behavior:none}";
            // hide web-only extras by their visible text (class names change, words rarely do)
            String js = "function hx(xp,up){var r=document.evaluate(xp,document,null,"
                    + "XPathResult.ORDERED_NODE_SNAPSHOT_TYPE,null);"
                    + "for(var i=0;i<r.snapshotLength;i++){var e=r.snapshotItem(i);"
                    + "if(up&&e.closest){var b=e.closest(up);if(b)e=b;}"
                    + "e.style.setProperty('display','none','important');}}"
                    // small print under the chat box
                    + "hx(\"//*[not(*)][contains(normalize-space(.),'can make mistakes')]\");"
                    // model picker (Sonnet 5.5 / Medium ...)
                    + "hx(\"//*[not(*)][starts-with(normalize-space(.),'Sonnet ') or starts-with(normalize-space(.),'Opus ')"
                    + " or starts-with(normalize-space(.),'Haiku ') or starts-with(normalize-space(.),'Fable ')"
                    + " or starts-with(normalize-space(.),'Mythos ')]\",'button');"
                    // app-download and cookie banners
                    + "hx(\"//*[not(*)][normalize-space(.)='Get the app' or normalize-space(.)='Download the app'"
                    + " or normalize-space(.)='Accept all cookies' or normalize-space(.)='Cookie settings']\",'button,a');";
            return new String[]{css, js};
        }
        return new String[]{"", ""};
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
