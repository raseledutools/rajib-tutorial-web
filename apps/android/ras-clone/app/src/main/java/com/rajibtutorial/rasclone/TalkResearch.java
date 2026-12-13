package com.rajibtutorial.rasclone;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * News headlines from public RSS search feeds (no API key), used by the TV talk show: the host's research file
 * and the "today's hot topics" list. Plain Java, worker thread only.
 */
final class TalkResearch {

    static final class News {
        final String title, source, date, summary;

        News(String title, String source, String date, String summary) {
            this.title = title;
            this.source = source;
            this.date = date;
            this.summary = summary;
        }

        /** One line for a prompt or the on-screen log. */
        String line() {
            StringBuilder b = new StringBuilder("• ").append(title);
            if (!source.isEmpty() || !date.isEmpty()) {
                b.append(" (").append(source).append(source.isEmpty() || date.isEmpty() ? "" : ", ").append(date).append(')');
            }
            if (!summary.isEmpty()) b.append(" — ").append(summary);
            return b.toString();
        }
    }

    private static final String GOOGLE = "https://news.google.com/rss/search?q=";
    private static final String GOOGLE_BN = "&hl=bn&gl=BD&ceid=BD:bn";
    private static final String GOOGLE_EN = "&hl=en&gl=BD&ceid=BD:en";

    private TalkResearch() {
    }

    /** Recent news about the topic (Bangla and English sources). Empty when offline. */
    static List<News> search(String topic, int max) {
        List<News> out = new ArrayList<>();
        for (String query : queries(topic)) {
            String q = enc(query);
            merge(out, fetch(GOOGLE + q + "%20when%3A30d" + GOOGLE_BN), max);
            merge(out, fetch(GOOGLE + q + "%20when%3A30d" + GOOGLE_EN), max);
            merge(out, fetch("https://www.bing.com/news/search?q=" + q + "&format=rss"), max);
            if (out.size() >= 5) break;
        }
        return out;
    }

    /**
     * From exact to loose: all the words, then any two neighbouring key words. A news search wants every word
     * to match, so a whole sentence alone often finds nothing.
     */
    static List<String> queries(String topic) {
        List<String> key = new ArrayList<>();
        for (String w : shorten(topic).split(" ")) {
            if (w.length() > 1 && !w.matches("এবং|আর|কি|কী|না|এর|ওপর|উপর|জন্য|নাকি|কোথায়|ভালো|the|and|for|what|how")) key.add(w);
        }
        List<String> out = new ArrayList<>();
        out.add(shorten(topic));
        if (key.size() > 2) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i + 1 < key.size(); i += 2) {
                b.append(b.length() > 0 ? " OR " : "").append('(').append(key.get(i)).append(' ').append(key.get(i + 1)).append(')');
            }
            out.add("বাংলাদেশ (" + b + ")");
        }
        if (!key.isEmpty()) out.add("বাংলাদেশ " + key.get(0));
        return out;
    }

    /** Today's Bangladesh political headlines, to pick a topic from. */
    static List<News> hot(int max) {
        List<News> out = new ArrayList<>();
        merge(out, fetch(GOOGLE + enc("বাংলাদেশ রাজনীতি") + "%20when%3A2d" + GOOGLE_BN), max);
        if (out.size() < 4) merge(out, fetch(GOOGLE + enc("Bangladesh politics") + "%20when%3A3d" + GOOGLE_EN), max);
        return out;
    }

    /** A long question finds nothing in a news search: keep its first words only. */
    static String shorten(String topic) {
        String t = topic.replaceAll("[?？!:;,।\"'()—–|]", " ").replaceAll("\\s+", " ").trim();
        String[] w = t.split(" ");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < w.length && i < 7; i++) b.append(i > 0 ? " " : "").append(w[i]);
        return b.toString();
    }

    private static void merge(List<News> into, List<News> add, int max) {
        for (News n : add) {
            if (into.size() >= max) return;
            boolean seen = false;
            for (News m : into) if (m.title.equalsIgnoreCase(n.title)) seen = true;
            if (!seen) into.add(n);
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return "";
        }
    }

    private static List<News> fetch(String url) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(8000);
            h.setReadTimeout(10000);
            h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) RasClone");
            if (h.getResponseCode() != 200) return new ArrayList<>();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0 && o.size() < 2 * 1024 * 1024) o.write(b, 0, n);
            }
            return parse(o.toString("UTF-8"));
        } catch (Exception e) {
            return new ArrayList<>();
        } finally {
            if (h != null) h.disconnect();
        }
    }

    private static final Pattern ITEM = Pattern.compile("<item[\\s>](.*?)</item>", Pattern.DOTALL);
    private static final Pattern DATE = Pattern.compile("\\d{1,2} [A-Z][a-z]{2} \\d{4}");

    static List<News> parse(String xml) {
        List<News> out = new ArrayList<>();
        Matcher m = ITEM.matcher(xml);
        while (m.find() && out.size() < 20) {
            String it = m.group(1);
            String title = tag(it, "title");
            if (title.isEmpty()) continue;
            String source = tag(it, "source");
            if (source.isEmpty()) source = tag(it, "News:Source");
            // Google News repeats the source at the end of the title
            if (!source.isEmpty() && title.endsWith(" - " + source)) title = title.substring(0, title.length() - source.length() - 3);
            Matcher d = DATE.matcher(tag(it, "pubDate"));
            String desc = tag(it, "description");
            // Google News descriptions are only a list of links; keep real summaries
            if (desc.startsWith(title) || desc.length() < 40) desc = "";
            if (desc.length() > 220) desc = desc.substring(0, 220) + "…";
            out.add(new News(title, source, d.find() ? d.group() : "", desc));
        }
        return out;
    }

    private static String tag(String xml, String name) {
        Matcher m = Pattern.compile("<" + name + "(?:\\s[^>]*)?>(.*?)</" + name + ">", Pattern.DOTALL).matcher(xml);
        if (!m.find()) return "";
        String t = m.group(1).replace("<![CDATA[", "").replace("]]>", "");
        t = t.replace("&lt;", "<").replace("&gt;", ">");   // escaped HTML inside the description
        t = t.replaceAll("<[^>]+>", " ").replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&apos;", "'").replace("&amp;", "&");
        return t.replaceAll("\\s+", " ").trim();
    }
}
