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

    /** every http(s) link in a pasted text (one per line or separated by spaces), without duplicates */
    static java.util.List<String> allUrls(String text) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (text == null) return out;
        Matcher m = URL_IN_TEXT.matcher(text);
        while (m.find()) {
            String u = m.group();
            while (u.length() > 8 && ".,;:!?)]}".indexOf(u.charAt(u.length() - 1)) >= 0) u = u.substring(0, u.length() - 1);
            if (!out.contains(u)) out.add(u);
        }
        return out;
    }

    /** a YouTube playlist page (/playlist?list=...); a watch?v=..&list=.. link counts as the single video */
    static boolean isPlaylist(String url) {
        if (!isYoutube(url) || !url.contains("list=")) return false;
        try {
            String p = new URL(url).getPath();
            return p.startsWith("/playlist") || youtubeId(url) == null;
        } catch (Exception e) { return false; }
    }

    private static final Pattern LIST_ID = Pattern.compile("[?&]list=([A-Za-z0-9_-]{10,})");

    /** a watch?v=..&list=.. link: one video that sits inside a playlist */
    static boolean videoInPlaylist(String url) {
        return isYoutube(url) && youtubeId(url) != null && LIST_ID.matcher(url).find() && !isPlaylist(url);
    }

    /** https://www.youtube.com/playlist?list=ID for any link that names a playlist, else null */
    static String playlistUrl(String url) {
        if (!isYoutube(url)) return null;
        Matcher m = LIST_ID.matcher(url);
        return m.find() ? "https://www.youtube.com/playlist?list=" + m.group(1) : null;
    }

    /** links worth offering "Save this link?" for: YouTube video / playlist, Facebook, direct video file */
    static boolean looksSavable(String url) {
        if (url == null) return false;
        try {
            String h = new URL(url).getHost().toLowerCase(Locale.ROOT), p = new URL(url).getPath().toLowerCase(Locale.ROOT);
            if (isYoutube(url)) return youtubeId(url) != null || isPlaylist(url);
            if (h.equals("fb.watch") || h.equals("fb.com") || h.endsWith("facebook.com")) return p.length() > 3;
            return p.matches(".*\\.(mp4|m4v|mov|webm)$");
        } catch (Exception e) { return false; }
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

    private static final Pattern FB_ID = Pattern.compile("(?:/videos/(?:[^/?#]+/)?|/reel/|/reels/|[?&]v=|/watch/\\?v=|video_id=)(\\d{6,})");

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

        // pages to try, in order; a Facebook page that names the video id adds the embed pages (they work without a login)
        java.util.ArrayDeque<String[]> todo = new java.util.ArrayDeque<>();
        todo.add(new String[]{pageUrl, UA_DESKTOP});
        todo.add(new String[]{fb ? toMobileFb(pageUrl) : pageUrl, UA_MOBILE});
        boolean embedAdded = false;
        StringBuilder why = new StringBuilder();
        int tries = 0;
        while (!todo.isEmpty() && tries++ < 6) {
            String[] a2 = todo.poll();
            try {
                Page p = fetch(a2[0], a2[1]);
                if (fb && !embedAdded) {
                    Matcher im = FB_ID.matcher(p.finalUrl);
                    String vid = im.find() ? im.group(1) : null;
                    if (vid == null) { Matcher im2 = FB_ID.matcher(pageUrl); if (im2.find()) vid = im2.group(1); }
                    if (vid != null) {
                        embedAdded = true;
                        todo.add(new String[]{"https://www.facebook.com/video/embed?video_id=" + vid, UA_DESKTOP});
                        todo.add(new String[]{"https://www.facebook.com/plugins/video.php?show_text=false&href="
                            + java.net.URLEncoder.encode("https://www.facebook.com/watch/?v=" + vid, "UTF-8"), UA_DESKTOP});
                    }
                }
                java.util.List<String> cands = findVideos(p.html, p.finalUrl, fb);
                if (cands.isEmpty()) { why.append("no video on ").append(hostOf(a2[0])).append("; "); continue; }
                String ok = firstWorking(cands, why);
                if (ok == null) continue;
                Result r = new Result();
                r.res = new YtResolver.Res(ok, null);
                r.title = findTitle(p.html);
                if (r.title.isEmpty()) r.title = fb ? "Facebook video" : hostOf(p.finalUrl) + " video";
                return r;
            } catch (IOException e) {
                why.append(e.getMessage()).append("; ");
            }
        }
        String detail = why.length() > 0 ? "  [" + why.toString().trim() + "]" : "";
        throw new IOException((fb
            ? "Could not get this Facebook video (private, login needed, or Facebook blocked the request)"
            : "No downloadable video found on this page") + detail);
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
            c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8");
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            c.setRequestProperty("Upgrade-Insecure-Requests", "1");
            c.setRequestProperty("Sec-Fetch-Mode", "navigate");
            try {
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) throw new IOException("Bad redirect");
                    cur = new URL(new URL(cur), loc).toString();
                    continue;
                }
                if (code != 200) throw new IOException("page " + code + " (" + hostOf(cur) + ")");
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
        throw new IOException("too many redirects");
    }

    /** asks the file server for 1 byte, so a refused link (400 / 403 / expired) is skipped here, not in the middle of a download */
    private static String firstWorking(java.util.List<String> cands, StringBuilder why) {
        int n = 0;
        for (String u : cands) {
            if (n++ >= 5) break;
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(u).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("User-Agent", UA_DESKTOP);
                c.setRequestProperty("Referer", "https://www.facebook.com/");
                c.setRequestProperty("Range", "bytes=0-0");
                int code = c.getResponseCode();
                if (code == 200 || code == 206) return u;
                why.append("file ").append(code).append(" (").append(hostOf(u)).append("); ");
            } catch (Exception e) {
                why.append("file ").append(String.valueOf(e.getMessage())).append("; ");
            } finally {
                if (c != null) c.disconnect();
            }
        }
        return null;
    }

    // ── reading the page ────────────────────────────────────────────────────

    private static void add(java.util.List<String> l, String u) {
        if (u != null && !u.isEmpty() && !l.contains(u)) l.add(u);
    }

    /** every direct video file link found on the page, best first */
    private static java.util.List<String> findVideos(String html, String base, boolean fb) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (html == null || html.isEmpty()) return out;
        if (fb) {
            for (String k : FB_KEYS) {
                Matcher m = Pattern.compile("[\"']?" + k + "[\"']?\\s*[:=]\\s*[\"'](https?:[^\"']+)[\"']").matcher(html);
                while (m.find()) {
                    String u = unescape(m.group(1));
                    if (u != null && u.startsWith("http")) add(out, htmlUnescape(u));
                }
            }
        }
        Matcher og = Pattern.compile("<meta[^>]+(?:property|name)=[\"']og:video(?::secure_url|:url)?[\"'][^>]*content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        while (og.find()) add(out, mediaUrl(og.group(1), base));
        Matcher og2 = Pattern.compile("<meta[^>]+content=[\"']([^\"']+)[\"'][^>]*(?:property|name)=[\"']og:video(?::secure_url|:url)?[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        while (og2.find()) add(out, mediaUrl(og2.group(1), base));
        Matcher tag = Pattern.compile("<(?:video|source)[^>]+src=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html);
        while (tag.find()) add(out, mediaUrl(tag.group(1), base));
        return out;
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
