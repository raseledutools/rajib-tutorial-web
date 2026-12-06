package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.CookieManager;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Kids profile: while it is ON every Adult-block layer is on, Shorts and Explore are off, search can be switched off,
 * the daily limit is the (smaller) kids limit, YouTube's Restricted Mode is requested, and Settings need the parent PIN every time.
 */
final class Kids {
    private Kids() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("ytp", Context.MODE_PRIVATE); }

    static boolean on(Context c) { return sp(c).getBoolean("kidsMode", false); }
    static int limit(Context c) { return sp(c).getInt("kidsLimit", 30); }
    static boolean searchOn(Context c) { return sp(c).getBoolean("kidsSearch", true); }

    static void set(Context c, boolean on) {
        sp(c).edit().putBoolean("kidsMode", on).apply();
        applyRestricted(on);
    }

    /** YouTube "Restricted Mode" for the web page (best effort: the PREF cookie flag f2=8000000) */
    static void applyRestricted(boolean on) {
        try {
            CookieManager cm = CookieManager.getInstance();
            String all = cm.getCookie("https://m.youtube.com");
            String pref = "";
            if (all != null) for (String part : all.split(";")) {
                part = part.trim();
                if (part.startsWith("PREF=")) pref = part.substring(5);
            }
            Map<String, String> m = new LinkedHashMap<>();
            if (!pref.isEmpty()) for (String kv : pref.split("&")) {
                int e = kv.indexOf('=');
                if (e > 0) m.put(kv.substring(0, e), kv.substring(e + 1));
            }
            if (on) m.put("f2", "8000000");
            else if ("8000000".equals(m.get("f2"))) m.remove("f2");
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : m.entrySet()) {
                if (sb.length() > 0) sb.append('&');
                sb.append(e.getKey()).append('=').append(e.getValue());
            }
            cm.setCookie("https://m.youtube.com", "PREF=" + sb + "; Domain=.youtube.com; Path=/; Secure; Max-Age=31536000");
            cm.flush();
        } catch (Exception ignored) { }
    }

    private static final String[] EDU_TOPICS = {
        "educational videos for kids", "learn alphabet and numbers for kids", "science for kids experiments",
        "kids learning shapes colors", "nursery rhymes and learning songs", "how things work for kids", "animals for kids learn" };

    /** Kids home: a list of educational videos (YouTube search, Restricted Mode applies) instead of the normal home feed */
    static String homeUrl(Context c) {
        String q = EDU_TOPICS[(int) ((System.currentTimeMillis() / 3600000L) % EDU_TOPICS.length)];
        return "https://m.youtube.com/results?search_query=" + android.net.Uri.encode(q) + "&sp=EgIQAQ%253D%253D";
    }

    /** search words for "videos like this one, but educational and for a child" */
    static String eduQuery(String title) {
        String t = title == null ? "" : title.replaceAll("[^\\p{L}\\p{N} ]", " ").trim();
        String[] w = t.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < w.length && i < 5; i++) if (!w[i].isEmpty()) sb.append(w[i]).append(' ');
        return sb.length() == 0 ? EDU_TOPICS[0] : sb + "for kids educational learning";
    }

    /** blocking: educational videos related to `title` (NewPipe search). Call off the main thread. */
    static java.util.List<org.schabi.newpipe.extractor.stream.StreamInfoItem> educational(String title) throws Exception {
        YtResolver.ensureInit();
        org.schabi.newpipe.extractor.StreamingService yt = org.schabi.newpipe.extractor.ServiceList.YouTube;
        java.util.List<String> f = java.util.Collections.singletonList("videos");
        org.schabi.newpipe.extractor.search.SearchInfo si = org.schabi.newpipe.extractor.search.SearchInfo.getInfo(
            yt, yt.getSearchQHFactory().fromQuery(eduQuery(title), f, ""));
        java.util.List<org.schabi.newpipe.extractor.stream.StreamInfoItem> out = new java.util.ArrayList<>();
        for (org.schabi.newpipe.extractor.InfoItem it : si.getRelatedItems())
            if (it instanceof org.schabi.newpipe.extractor.stream.StreamInfoItem) out.add((org.schabi.newpipe.extractor.stream.StreamInfoItem) it);
        return out;
    }
}
