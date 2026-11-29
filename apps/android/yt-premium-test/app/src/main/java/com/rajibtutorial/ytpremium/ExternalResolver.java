package com.rajibtutorial.ytpremium;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a shared link into something the download queue can save.
 *  - YouTube links: only the video id is needed (the normal YtResolver does the rest).
 *  - Facebook / fb.watch / anything else: the page is fetched and the direct video file link is read from it
 *    (Facebook's "browser_native_hd_url" / "sd_src" fields, then og:video, then a plain <video src>).
 *    Only videos that open without logging in can be found.
 */
final class ExternalResolver {
    private ExternalResolver() {}

    static final class Result {
        String title = "";
        YtResolver.Res res;
    }

    private static final String UA_DESKTOP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
    private static final String UA_MOBILE = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36";
    private static final int MAX_PAGE = 3 * 1024 * 1024;

    private static final Pattern URL_IN_TEXT = Pattern.compile("https?://[^\\s<>\"']+");
    private static final Pattern YT_ID = Pattern.compile("(?:[?&]v=|youtu\\.be/|/shorts/|/embed/|/live/|/v/)([A-Za-z0-9_-]{11})");
    private static final String[] FB_KEYS = {"browser_native_hd_url", "hd_src_no_ratelimit", "hd_src", "playable_url_quality_hd",
        "browser_native_sd_url", "sd_src_no_ratelimit", "sd_src", "playable_url"};

    /** first http(s) link inside shared text, without trailing punctuation; null when there is none */
    static String firstUrl(String text) {
        if (text == null) return null;
        Matcher m = URL_IN_TEXT.matcher(text);
        if (!m.find()) return null;
        String u = m.group();
        while (u.length() > 8 && ".,;:!?)]}".indexOf(u.charAt(u.length() - 1)) >= 0) u = u.substring(0, u.length() - 1);
        return u;
    }

    static boolean isYoutube(String url) {
        try {
            String h = new URL(url).getHost().toLowerCase(Locale.ROOT);
            return h.equals("youtu.be") || h.equals("youtube.com") || h.endsWith(".youtube.com");
        } catch (Exception e) { return false; }
    }

    /** the 11-character YouTube video id of a link, or null (playlist / channel links have none) */
    static String youtubeId(String url) {
        if (url == null) return null;
        Matcher m = YT_ID.matcher(url);
        return m.find() ? m.group(1) : null;
    }

    /** stable Library id for a non-YouTube link: ext_ + 10 hex chars (matches the Library's [id] file-name tag) */
    static String idFor(String url) {
        try {
            String clean = url;
            int i = clean.indexOf('#');
            if (i > 0) clean = clean.substring(0, i);
            byte[] d = MessageDigest.getInstance("MD5").digest(clean.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder("ext_");
            for (int k = 0; k < 5; k++) sb.append(String.format(Locale.US, "%02x", d[k]));
            return sb.toString();
        } catch (Exception e) {
            return "ext_" + Integer.toHexString(url.hashCode());
        }
    }

    // ── resolving ───────────────────────────────────────────────────────────

    static Result resolve(String pageUrl) throws Exception {
        String lower = pageUrl.toLowerCase(Locale.ROOT);
        String path = new URL(pageUrl).getPath().toLowerCase(Locale.ROOT);
        if (path.matches(".*\\.(mp4|m4v|mov|webm)$")) {          // already a direct video file
            Result r = new Result();
            r.res = new YtResolver.Res(pageUrl, null);
            r.title = path.substring(path.lastIndexOf('/') + 1).replaceAll("\\.[a-z0-9]+$", "");
            return r;
        }
        boolean fb = lower.contains("facebook.com") || lower.contains("fb.watch") || lower.contains("fb.com");
        String[][] attempts = fb
            ? new String[][]{{pageUrl, UA_DESKTOP}, {toMobileFb(pageUrl), UA_MOBILE}}
            : new String[][]{{pageUrl, UA_DESKTOP}, {pageUrl, UA_MOBILE}};
        IOException last = null;
        for (String[] a : attempts) {
            try {
                Page p = fetch(a[0], a[1]);
                String video = findVideo(p.html, p.finalUrl, fb);
                if (video != null) {
                    Result r = new Result();
                    r.res = new YtResolver.Res(video, null);
                    r.title = findTitle(p.html);
                    if (r.title.isEmpty()) r.title = fb ? "Facebook video" : hostOf(p.finalUrl) + " video";
                    return r;
                }
            } catch (IOException e) {
                last = e;
            }
        }
        if (last != null) throw last;
        throw new IOException(fb
            ? "Could not find this Facebook video (it may be private or need a login)"
            : "No downloadable video found on this page");
    }

    private static String toMobileFb(String u) {
        return u.replaceFirst("^(https?://)(?:www\\.|web\\.|m\\.)?facebook\\.com", "$1m.facebook.com");
    }

    private static String hostOf(String u) {
        try { return new URL(u).getHost().replaceFirst("^www\\.", ""); } catch (Exception e) { return "Web"; }
    }

    private static final class Page {
        String html, finalUrl;
    }

    /** GET with manual redirect following (fb.watch and share links redirect across hosts) */
    private static Page fetch(String url, String ua) throws IOException {
        String cur = url;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(12000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", ua);
            c.setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*;q=0.8");
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            try {
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) throw new IOException("Bad redirect");
                    cur = new URL(new URL(cur), loc).toString();
                    continue;
                }
                if (code != 200) throw new IOException("Server error " + code);
                String ct = c.getContentType();
                if (ct != null && ct.toLowerCase(Locale.ROOT).startsWith("video/")) {      // the link itself is the video
                    Page p = new Page();
                    p.html = "<meta property=\"og:video\" content=\"" + cur + "\">";
                    p.finalUrl = cur;
                    return p;
                }
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) != -1 && bo.size() < MAX_PAGE) bo.write(buf, 0, n);
                }
                Page p = new Page();
                p.html = bo.toString("UTF-8");
                p.finalUrl = cur;
                return p;
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    // ── reading the page ────────────────────────────────────────────────────

    private static String findVideo(String html, String base, boolean fb) {
        if (html == null || html.isEmpty()) return null;
        if (fb) {
            for (String k : FB_KEYS) {
                Matcher m = Pattern.compile("[\"']?" + k + "[\"']?\\s*[:=]\\s*[\"'](https?:[^\"']+)[\"']").matcher(html);
                while (m.find()) {
                    String u = unescape(m.group(1));
                    if (u != null && u.startsWith("http")) return u;
                }
            }
        }
        Matcher og = Pattern.compile("<meta[^>]+(?:property|name)=[\"']og:video(?::secure_url|:url)?[\"'][^>]*content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        while (og.find()) { String u = mediaUrl(og.group(1), base); if (u != null) return u; }
        Matcher og2 = Pattern.compile("<meta[^>]+content=[\"']([^\"']+)[\"'][^>]*(?:property|name)=[\"']og:video(?::secure_url|:url)?[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        while (og2.find()) { String u = mediaUrl(og2.group(1), base); if (u != null) return u; }
        Matcher tag = Pattern.compile("<(?:video|source)[^>]+src=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        while (tag.find()) { String u = mediaUrl(tag.group(1), base); if (u != null) return u; }
        return null;
    }

    /** accepts only links that look like a video file (not an embed page or a .m3u8 playlist) */
    private static String mediaUrl(String raw, String base) {
        try {
            String u = htmlUnescape(raw);
            u = new URL(new URL(base), u).toString();
            String p = new URL(u).getPath().toLowerCase(Locale.ROOT);
            return p.matches(".*\\.(mp4|m4v|mov|webm)$") ? u : null;
        } catch (Exception e) { return null; }
    }

    private static String findTitle(String html) {
        if (html == null) return "";
        Matcher m = Pattern.compile("<meta[^>]+property=[\"']og:title[\"'][^>]*content=[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        String t = "";
        if (m.find()) t = htmlUnescape(m.group(1));
        if (t.trim().isEmpty()) {
            Matcher m2 = Pattern.compile("<title[^>]*>([^<]*)</title>", Pattern.CASE_INSENSITIVE).matcher(html);
            if (m2.find()) t = htmlUnescape(m2.group(1));
        }
        t = t.replaceAll("\\s+", " ").trim();
        return t.equalsIgnoreCase("facebook") || t.equalsIgnoreCase("log in to facebook") ? "" : t;
    }

    /** a JSON string body (\/ and \\u0026 escapes) -> plain text */
    private static String unescape(String s) {
        try { return new JSONObject("{\"u\":\"" + s.replace("\"", "") + "\"}").getString("u"); }
        catch (Exception e) { return s.replace("\\/", "/").replace("\\u0025", "%").replace("\\u0026", "&"); }
    }

    private static String htmlUnescape(String s) {
        return s == null ? "" : s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&#x27;", "'");
    }
}
