package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Watch history + resume positions (newest first, last 100 videos). */
final class History {
    private History() {}

    static final class Item {
        String id = "", title = "";
        long pos, dur, ts;
    }

    private static final String PREF = "ytp_hist", KEY = "items", WATCHED = "ytp_watched";
    private static final int MAX = 100;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static synchronized List<Item> all(Context c) {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Item it = new Item();
                it.id = o.getString("id");
                it.title = o.optString("t", "");
                it.pos = o.optLong("p", 0);
                it.dur = o.optLong("d", 0);
                it.ts = o.optLong("ts", 0);
                out.add(it);
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static void write(Context c, List<Item> l) {
        try {
            JSONArray a = new JSONArray();
            for (Item it : l) {
                JSONObject o = new JSONObject();
                o.put("id", it.id);
                o.put("t", it.title);
                o.put("p", it.pos);
                o.put("d", it.dur);
                o.put("ts", it.ts);
                a.put(o);
            }
            sp(c).edit().putString(KEY, a.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** Remember where this video is. Within 10 s of the end the resume position is reset to 0 (= watched). */
    static synchronized void save(Context c, String id, String title, long pos, long dur) {
        if (c == null || id == null || id.isEmpty() || pos < 0) return;
        List<Item> l = all(c);
        String t = title == null ? "" : title;
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id.equals(id)) {
                if (t.isEmpty()) t = l.get(i).title;
                l.remove(i);
                break;
            }
        }
        Item it = new Item();
        it.id = id;
        it.title = t;
        it.dur = dur > 0 ? dur : 0;
        it.ts = System.currentTimeMillis();
        it.pos = (dur > 0 && pos > dur - 10000) ? 0 : pos;
        if (dur > 0 && pos > dur - 10000) c.getApplicationContext().getSharedPreferences(WATCHED, Context.MODE_PRIVATE)
            .edit().putLong(id, it.ts).apply();                      // finished: Settings -> Auto-delete watched uses this
        l.add(0, it);
        while (l.size() > MAX) l.remove(l.size() - 1);
        write(c, l);
    }

    /** Where to continue this video (0 = from the start). */
    static synchronized long resume(Context c, String id) {
        if (c == null || id == null) return 0;
        for (Item it : all(c)) if (it.id.equals(id)) return it.pos > 5000 ? it.pos : 0;
        return 0;
    }

    static synchronized void remove(Context c, String id) {
        List<Item> l = all(c);
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(id)) { l.remove(i); break; }
        write(c, l);
    }

    static synchronized void clear(Context c) {
        sp(c).edit().remove(KEY).apply();
    }

    /** video id -> time (ms) it was last watched to the end */
    static java.util.Map<String, Long> watched(Context c) {
        java.util.Map<String, Long> out = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, ?> e : c.getApplicationContext().getSharedPreferences(WATCHED, Context.MODE_PRIVATE).getAll().entrySet())
            if (e.getValue() instanceof Long) out.put(e.getKey(), (Long) e.getValue());
        return out;
    }

    static void unmarkWatched(Context c, String id) {
        c.getApplicationContext().getSharedPreferences(WATCHED, Context.MODE_PRIVATE).edit().remove(id).apply();
    }
}
