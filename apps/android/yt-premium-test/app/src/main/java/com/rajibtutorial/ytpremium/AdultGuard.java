package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Pattern;

/**
 * Adult block with layers. Every layer has built-in keywords plus the user's own keywords and its own on/off switch.
 * When a search matches an enabled layer the search is replaced by a Bangla page of Quran verses, hadith and scholars' words.
 */
final class AdultGuard {
    private AdultGuard() {}

    static final class Layer {
        final String id, emoji, name, desc;
        final boolean defOn;
        final int bit;
        final String[] words;
        Layer(String id, String emoji, String name, String desc, boolean defOn, int bit, String... words) {
            this.id = id; this.emoji = emoji; this.name = name; this.desc = desc; this.defOn = defOn; this.bit = bit; this.words = words;
        }
    }

    static final int HARD = 1, ROM = 2, REV = 4, DATE = 8, MY = 16, ALL = 31;

    static final Layer[] LAYERS = {
        new Layer("hard", "🔞", "Hardcore block", "সরাসরি অশ্লীল / পর্ন সংক্রান্ত শব্দ", true, HARD,
            "porn", "xxx", "xx video", "sex", "nude", "naked", "nsfw", "hentai", "erotic", "onlyfans", "blowjob", "boobs", "milf",
            "xvideos", "xnxx", "xhamster", "redtube", "blue film", "adult video", "chodachudi", "bangla choti", "18+",
            "পর্ন", "পর্নো", "চটি", "সেক্স", "নগ্ন", "ন্যাংটা", "যৌন", "ব্লু ফিল্ম"),
        new Layer("rom", "💋", "Romantic block", "চুম্বন, ঘনিষ্ঠ ও উত্তেজক রোমান্টিক দৃশ্য", true, ROM,
            "kissing", "kiss scene", "lip lock", "love scene", "romantic scene", "intimate scene", "bed scene", "hot scene",
            "romance", "honeymoon", "bedroom scene", "ঘনিষ্ঠ দৃশ্য", "চুমু", "রোমান্টিক সিন", "রোমান্টিক দৃশ্য", "বেডরুম", "হানিমুন"),
        new Layer("rev", "👙", "Revealing block", "খোলামেলা পোশাক, আইটেম গান ও উত্তেজক নাচ", false, REV,
            "bikini", "swimsuit", "lingerie", "hot dance", "item song", "belly dance", "twerk", "sexy dance", "hot model",
            "cleavage", "backless", "বিকিনি", "আইটেম গান", "হট ড্যান্স", "খোলামেলা", "হট মডেল"),
        new Layer("date", "💑", "Dating & couple block", "ডেটিং, প্রেমিক-প্রেমিকা ও কাপল কনটেন্ট", false, DATE,
            "dating", "girlfriend", "boyfriend", "gf bf", "couple prank", "couple vlog", "love story", "ডেটিং", "গার্লফ্রেন্ড", "বয়ফ্রেন্ড", "প্রেমিকা", "কাপল ভ্লগ"),
        new Layer("my", "✍️", "My words", "আপনার নিজের যোগ করা শব্দ (এখানে নিজের শব্দ লিখুন)", true, MY),
    };

    // ── settings ─────────────────────────────────────────────────────────────
    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("ytp", Context.MODE_PRIVATE); }

    static boolean masterOn(Context c) { return Kids.on(c) || sp(c).getBoolean("adultBlock", false); }
    static void setMaster(Context c, boolean on) {
        SharedPreferences.Editor e = sp(c).edit().putBoolean("adultBlock", on);
        if (!on) e.putString("abOff", Guardian.day(0));
        else if (!sp(c).getString("abOff", "").isEmpty()) e.putString("abSince", Guardian.day(0)).putInt("abMile", 0).remove("abOff");
        e.apply();
    }
    static boolean layerOn(Context c, Layer l) { return Kids.on(c) || sp(c).getBoolean("abL_" + l.id, l.defOn); }
    static void setLayer(Context c, Layer l, boolean on) { sp(c).edit().putBoolean("abL_" + l.id, on).apply(); }

    static List<String> custom(Context c, Layer l) {
        List<String> out = new ArrayList<>();
        String s = sp(c).getString("abK_" + l.id, "");
        for (String w : s.split("\n")) if (!w.trim().isEmpty()) out.add(w.trim());
        return out;
    }

    private static void saveCustom(Context c, Layer l, List<String> ws) {
        sp(c).edit().putString("abK_" + l.id, android.text.TextUtils.join("\n", ws)).apply();
    }

    /** false when empty, too long, or already there */
    static boolean addWord(Context c, Layer l, String raw) {
        String w = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replace("\n", " ");
        if (w.isEmpty() || w.length() > 40) return false;
        List<String> ws = custom(c, l);
        if (ws.contains(w) || ws.size() >= 200) return false;
        for (String d : l.words) if (d.equals(w)) return false;
        ws.add(w);
        saveCustom(c, l, ws);
        return true;
    }

    static void removeWord(Context c, Layer l, String w) {
        List<String> ws = custom(c, l);
        ws.remove(w);
        saveCustom(c, l, ws);
    }

    // ── matching ─────────────────────────────────────────────────────────────
    private static boolean hit(String q, String k) {
        if (k.isEmpty()) return false;
        boolean ascii = true;
        for (int i = 0; i < k.length(); i++) if (k.charAt(i) > 127) { ascii = false; break; }
        if (!ascii) return q.contains(k);
        // English: the word (or phrase) may continue (sexy, kissing...), but must not sit inside another word (essex)
        return Pattern.compile("(?<![a-z0-9])" + Pattern.quote(k) + "[a-z0-9]*").matcher(q).find();
    }

    private static boolean layerHit(Context c, Layer l, String q) {
        for (String k : l.words) if (hit(q, k)) return true;
        for (String k : custom(c, l)) if (hit(q, k)) return true;
        return false;
    }

    // night window: every layer switches on by itself between two hours
    static boolean nightOn(Context c) { return sp(c).getBoolean("abNight", false); }
    static void setNight(Context c, boolean on) { sp(c).edit().putBoolean("abNight", on).apply(); }
    static int nightFrom(Context c) { return sp(c).getInt("abNightFrom", 0); }
    static int nightTo(Context c) { return sp(c).getInt("abNightTo", 5); }
    static void setNightHours(Context c, int from, int to) { sp(c).edit().putInt("abNightFrom", from).putInt("abNightTo", to).apply(); }

    static boolean inNight(Context c) {
        if (!nightOn(c)) return false;
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), a = nightFrom(c), b = nightTo(c);
        return a <= b ? (h >= a && h < b) : (h >= a || h < b);
    }

    // blocked channels (@handle, channel id, or a name that should never be searched)
    static List<String> channels(Context c) {
        List<String> out = new ArrayList<>();
        for (String w : sp(c).getString("abCh", "").split("\n")) if (!w.trim().isEmpty()) out.add(w.trim());
        return out;
    }

    static boolean addChannel(Context c, String raw) {
        String w = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        int slash = w.lastIndexOf('/');
        if (slash >= 0) w = w.substring(slash + 1);
        while (w.startsWith("@")) w = w.substring(1);
        if (w.isEmpty() || w.length() > 60) return false;
        List<String> l = channels(c);
        if (l.contains(w) || l.size() >= 200) return false;
        l.add(w);
        sp(c).edit().putString("abCh", android.text.TextUtils.join("\n", l)).apply();
        return true;
    }

    static void removeChannel(Context c, String w) {
        List<String> l = channels(c);
        l.remove(w);
        sp(c).edit().putString("abCh", android.text.TextUtils.join("\n", l)).apply();
    }

    /** a YouTube page path of a blocked channel (while the Adult block is ON) */
    static boolean channelBlocked(Context c, String path) {
        if (path == null || !masterOn(c)) return false;
        String p = path.toLowerCase(Locale.ROOT);
        for (String h : channels(c)) {
            if (p.startsWith("/@" + h) || p.startsWith("/c/" + h) || p.startsWith("/user/" + h) || p.startsWith("/channel/" + h)) return true;
        }
        return false;
    }


    // ── streak: clean days in a row (no block page), best streak, milestones ─────────────────────
    static final int[] MILES = {1, 3, 7, 14, 21, 30, 40, 60, 90, 100, 180, 365};
    private static String streakNote;                           // shown once on the next block page

    private static void ensureSince(Context c) {
        if (sp(c).getString("abSince", "").isEmpty()) sp(c).edit().putString("abSince", Guardian.day(0)).apply();
    }

    static int streak(Context c) {
        ensureSince(c);
        String since = sp(c).getString("abSince", Guardian.day(0));
        int n = 0;
        for (int i = 0; i < 3650; i++) {
            String d = Guardian.day(i);
            if (d.compareTo(since) < 0) break;
            if (sp(c).getInt("abCnt_" + d, 0) > 0) break;
            n++;
        }
        if (n > sp(c).getInt("abBest", 0)) sp(c).edit().putInt("abBest", n).apply();
        return n;
    }

    static int best(Context c) { streak(c); return sp(c).getInt("abBest", 0); }

    static int prevMile(int s) {
        int p = 0;
        for (int m : MILES) if (m <= s) p = m;
        return p;
    }

    static int nextMile(int s) {
        for (int m : MILES) if (m > s) return m;
        return s + 100;
    }

    /** a congratulation text when a new milestone was reached since the last check, else null (checked every morning) */
    static String checkMilestone(Context c) {
        if (!masterOn(c)) return null;
        int s = streak(c), last = sp(c).getInt("abMile", 0);
        if (s < last) { sp(c).edit().putInt("abMile", 0).apply(); last = 0; }
        int hit = 0;
        for (int m : MILES) if (m <= s && m > last) hit = m;
        if (hit == 0) return null;
        sp(c).edit().putInt("abMile", hit).apply();
        return "মাশাআল্লাহ! টানা " + hit + " দিন আপনি ব্লক পেজ এড়িয়ে চলেছেন। আল্লাহ আপনাকে আরও দৃঢ় রাখুন। (আল্লাহ বলেন: যে আল্লাহর ভয়ে নিজেকে সংযত রাখে, জান্নাতই তার ঠিকানা — সূরা নাযিআত ৭৯:৪০-৪১)";
    }

    // how often the block page came up
    private static long lastLog;

    static void logBlock(Context c) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastLog < 3000) return;
        lastLog = now;
        int before = streak(c);
        streakNote = before > 0 ? "আপনি " + before + " দিনের streak এ ছিলেন। হতাশ হবেন না — আল্লাহ তাওবাকারীদের ভালোবাসেন (সূরা বাকারা ২:২২২)। আজ থেকেই আবার শুরু করুন।" : null;
        String k = "abCnt_" + Guardian.day(0);
        sp(c).edit().putInt(k, sp(c).getInt(k, 0) + 1).apply();
    }

    static int blocks(Context c, int days) {
        int n = 0;
        for (int i = 0; i < days; i++) n += sp(c).getInt("abCnt_" + Guardian.day(i), 0);
        return n;
    }

    /** the first enabled layer this search belongs to, or null (also null while the whole Adult block is OFF) */
    static Layer match(Context c, String query) {
        if (query == null || !masterOn(c)) return null;
        String q = query.toLowerCase(Locale.ROOT).trim();
        if (q.isEmpty()) return null;
        boolean night = inNight(c);
        for (Layer l : LAYERS) if ((night || layerOn(c, l)) && layerHit(c, l, q)) return l;
        for (String ch : channels(c)) if (hit(q, ch)) return LAYERS[LAYERS.length - 1];
        return null;
    }

    /** hardcore words are never saved to search history, whatever the switches say */
    static boolean isExplicit(Context c, String query) {
        if (query == null) return false;
        return layerHit(c, LAYERS[0], query.toLowerCase(Locale.ROOT).trim());
    }

    static Layer byId(String id) {
        for (Layer l : LAYERS) if (l.id.equals(id)) return l;
        return LAYERS[0];
    }

    // ── Bangla Quran / hadith / scholars ────────────────────────────────────
    private static final class Q {
        final int mask; final String kind, text, src;
        Q(int mask, String kind, String text, String src) { this.mask = mask; this.kind = kind; this.text = text; this.src = src; }
    }

    private static final String QU = "কুরআনের আয়াত", HA = "হাদীস", SC = "মনীষীদের উক্তি", HO = "আশার বাণী";

    private static final Q[] QS = {
        new Q(ALL, QU, "মুমিন পুরুষদের বলুন, তারা যেন তাদের দৃষ্টি অবনত রাখে এবং তাদের লজ্জাস্থানের হেফাজত করে। এটাই তাদের জন্য অধিক পবিত্র। তারা যা করে, নিশ্চয়ই আল্লাহ সে বিষয়ে সম্যক অবহিত।", "সূরা আন-নূর ২৪:৩০"),
        new Q(HARD | ROM | DATE, QU, "তোমরা ব্যভিচারের কাছেও যেয়ো না। নিশ্চয়ই তা অশ্লীল কাজ ও নিকৃষ্ট পথ।", "সূরা বনী ইসরাঈল ১৭:৩২"),
        new Q(ALL, QU, "তিনি চোখের খিয়ানত এবং অন্তরের গোপন বিষয় সম্পর্কে জানেন।", "সূরা গাফির ৪০:১৯"),
        new Q(HARD | ROM, QU, "তোমরা প্রকাশ্য ও গোপন সব ধরনের অশ্লীলতার কাছেও যেয়ো না।", "সূরা আনআম ৬:১৫১"),
        new Q(ALL, QU, "আর যে ব্যক্তি তার রবের সামনে দাঁড়ানোকে ভয় করেছে এবং নিজেকে কু-প্রবৃত্তি থেকে বিরত রেখেছে, জান্নাতই হবে তার ঠিকানা।", "সূরা আন-নাযিআত ৭৯:৪০-৪১"),

        new Q(ALL, HA, "আল্লাহ আদম সন্তানের জন্য যিনার একটি অংশ লিখে রেখেছেন, যা সে অবশ্যই পাবে। চোখের যিনা হলো (হারামের দিকে) তাকানো, কানের যিনা শোনা, জিহ্বার যিনা কথা বলা, হাতের যিনা ধরা, পায়ের যিনা চলা। আর অন্তর কামনা ও আকাঙ্ক্ষা করে, লজ্জাস্থান তা সত্য বা মিথ্যা প্রমাণ করে।", "সহীহ বুখারী ৬২৪৩, সহীহ মুসলিম ২৬৫৭"),
        new Q(HARD | ROM | REV, HA, "জারীর ইবনে আবদুল্লাহ (রা.) বলেন, আমি রাসূলুল্লাহ ﷺ-কে হঠাৎ দৃষ্টি পড়ে যাওয়া সম্পর্কে জিজ্ঞেস করলে তিনি আমাকে দৃষ্টি ফিরিয়ে নিতে নির্দেশ দিলেন।", "সহীহ মুসলিম ২১৫৯"),
        new Q(HARD | ROM | REV, HA, "হে আলী! দৃষ্টির পর দৃষ্টি দিয়ো না। কারণ প্রথম দৃষ্টি তোমার (ক্ষমাযোগ্য), কিন্তু দ্বিতীয়টি তোমার জন্য নয়।", "সুনান আবু দাউদ ২১৪৯, জামে তিরমিযী ২৭৭৭ (হাসান)"),
        new Q(ROM | DATE, HA, "হে যুবকগণ! তোমাদের মধ্যে যে বিয়ের সামর্থ্য রাখে, সে যেন বিয়ে করে। কেননা তা দৃষ্টিকে অবনত রাখে এবং লজ্জাস্থানের হেফাজত করে। আর যার সামর্থ্য নেই, সে যেন রোজা রাখে; কারণ রোজা তার জন্য ঢালস্বরূপ।", "সহীহ বুখারী ৫০৬৬, সহীহ মুসলিম ১৪০০"),
        new Q(ROM | DATE, HA, "কোনো পুরুষ যখন কোনো (বেগানা) নারীর সাথে নির্জনে মিলিত হয়, তখন তাদের তৃতীয়জন হয় শয়তান।", "জামে তিরমিযী ২১৬৫ (সহীহ)"),
        new Q(ALL, HA, "যে ব্যক্তি আমার জন্য তার দুই চোয়ালের মাঝের জিনিস (জিহ্বা) এবং দুই পায়ের মাঝের জিনিসের (লজ্জাস্থান) জিম্মাদার হবে, আমি তার জন্য জান্নাতের জিম্মাদার হবো।", "সহীহ বুখারী ৬৪৭৪"),
        new Q(ALL, HA, "কিয়ামতের দিন আল্লাহ সাত শ্রেণির মানুষকে তাঁর ছায়ায় আশ্রয় দেবেন... (তাদের একজন) সেই ব্যক্তি, যাকে কোনো সম্ভ্রান্ত ও রূপসী নারী (পাপের দিকে) আহ্বান করে, আর সে বলে—‘আমি আল্লাহকে ভয় করি’।", "সহীহ বুখারী ৬৬০, সহীহ মুসলিম ১০৩১"),
        new Q(ALL, HA, "তুমি আল্লাহর ভয়ে যা কিছু ছেড়ে দেবে, আল্লাহ তোমাকে তার চেয়ে উত্তম কিছু দান করবেন।", "মুসনাদে আহমাদ ২৩০৭৪ (সহীহ)"),
        new Q(REV | ROM | DATE, HA, "ঈমানের ষাটের অধিক শাখা আছে, আর লজ্জা ঈমানের একটি শাখা।", "সহীহ বুখারী ৯, সহীহ মুসলিম ৩৫"),
        new Q(ALL, HA, "জান্নাতকে কষ্টকর বিষয় দিয়ে ঘিরে রাখা হয়েছে, আর জাহান্নামকে ঘিরে রাখা হয়েছে প্রবৃত্তির কামনা-বাসনা দিয়ে।", "সহীহ বুখারী ৬৪৮৭, সহীহ মুসলিম ২৮২২"),
        new Q(MY | ALL, HA, "দুটি নিয়ামতের ব্যাপারে অনেক মানুষ প্রতারিত—সুস্থতা ও অবসর সময়।", "সহীহ বুখারী ৬৪১২"),

        new Q(ALL, SC, "তোমাদের হিসাব নেওয়ার আগে তোমরা নিজেরাই নিজেদের হিসাব নাও।", "উমর ইবনুল খাত্তাব (রা.) থেকে বর্ণিত, জামে তিরমিযী ২৪৫৯-এর আগে উদ্ধৃত"),
        new Q(ALL, SC, "বর্ণিত আছে, ইমাম শাফেয়ী (রহ.) তাঁর শিক্ষক ওয়াকী (রহ.)-এর কাছে স্মরণশক্তির দুর্বলতার অভিযোগ করলে তিনি গুনাহ ছেড়ে দেওয়ার উপদেশ দিলেন, আর বললেন—ইলম আল্লাহর নূর, আর আল্লাহর নূর গুনাহগারকে দেওয়া হয় না।", "ইমাম শাফেয়ী (রহ.) এর দীওয়ান (বর্ণনা)"),
        new Q(ALL, SC, "ইমাম ইবনুল কাইয়্যিম (রহ.) আল-জাওয়াবুল কাফি গ্রন্থে গুনাহের ক্ষতির কথা বলেছেন—এর ফলে অন্তরে অন্ধকার ও একাকিত্ব আসে, ইলমের নূর থেকে মানুষ বঞ্চিত হয়, ইবাদতে অনীহা তৈরি হয় এবং রিযিকে বরকত কমে যায়।", "আল-জাওয়াবুল কাফি (সারমর্ম)"),
        new Q(HARD | ROM | REV, SC, "ইবনুল কাইয়্যিম (রহ.)-এর ভাষ্যের সারকথা: দৃষ্টি হলো কামনার অগ্রদূত। যে নিজের দৃষ্টিকে হেফাজত করে, সে নিজের অন্তরকে বহু অশান্তি থেকে বাঁচিয়ে নেয়।", "রাওযাতুল মুহিব্বীন (সারমর্ম)"),

        new Q(ALL, HO, "বলুন, হে আমার বান্দারা, যারা নিজেদের ওপর বাড়াবাড়ি করেছ! তোমরা আল্লাহর রহমত থেকে নিরাশ হয়ো না। নিশ্চয়ই আল্লাহ সমস্ত গুনাহ ক্ষমা করে দেন।", "সূরা আয-যুমার ৩৯:৫৩"),
        new Q(ALL, HO, "হে মুমিনগণ! তোমরা সবাই আল্লাহর কাছে তাওবা করো, যাতে তোমরা সফলকাম হও।", "সূরা আন-নূর ২৪:৩১"),
        new Q(ALL, HO, "তুমি যেখানেই থাকো আল্লাহকে ভয় করো। গুনাহের পর নেক কাজ করো, তা গুনাহকে মুছে দেবে।", "জামে তিরমিযী ১৯৮৭ (হাসান)"),
        new Q(ALL, HO, "গুনাহ থেকে তাওবাকারী ব্যক্তি ঐ ব্যক্তির মতো, যার কোনো গুনাহই নেই।", "সুনান ইবনে মাজাহ ৪২৫০ (হাসান)"),
    };


    // ── something nice to read: jokes, short stories, fun facts ──────────────────
    private static final String[] JOKES = {
        "শিক্ষক: বলো তো, পৃথিবী গোল কেন?\nছাত্র: স্যার, চারকোনা হলে কোণায় কোণায় ধুলো জমত, আর আম্মু ঝাড়ু দিতে দিতেই বুড়ো হয়ে যেত!",
        "নাসিরুদ্দিন হোজ্জা রাতে বাড়ির সামনে কী যেন খুঁজছিলেন। প্রতিবেশী জিজ্ঞেস করল, ‘কী হারিয়েছেন?’\n‘চাবি।’ ‘কোথায় হারিয়েছেন?’ ‘ঘরের ভেতরে।’\n‘তাহলে এখানে খুঁজছেন কেন?’\nহোজ্জা বললেন, ‘এখানে আলো বেশি যে!’",
        "কেউ হোজ্জাকে জিজ্ঞেস করল, ‘আপনার বয়স কত?’ ‘চল্লিশ।’ দশ বছর পর আবার একই প্রশ্ন করলে তিনি বললেন, ‘চল্লিশ।’\n‘সে কী! দশ বছর আগেও তো চল্লিশ বলেছিলেন!’\nহোজ্জা গম্ভীর হয়ে বললেন, ‘আমি সত্যবাদী মানুষ, একবার যা বলি, বারবার তা-ই বলি।’",
        "বাবা: পরীক্ষায় ফেল করলি কেন?\nছেলে: বাবা, প্রশ্নগুলো ঠিকই ছিল, কিন্তু উত্তরগুলো সব ভুল ছাপা হয়েছিল!",
        "ছাত্র: স্যার, আমাকে খাতায় শূন্য দিলেন কেন?\nশিক্ষক: কারণ এর চেয়ে কম দেওয়ার কোনো উপায় ছিল না!",
        "রোগী: ডাক্তার সাহেব, আমি ভুলে যাওয়ার রোগে ভুগছি।\nডাক্তার: কতদিন ধরে?\nরোগী: কী কতদিন ধরে?",
        "বন্ধু: তোর মোবাইলে চার্জ এত কম থাকে কেন?\nআরেকজন: কী করব ভাই, আমার ফোনটা আমার মতোই—একটু কাজ করলেই ক্লান্ত হয়ে যায়!",
    };

    // title, text, source
    private static final String[][] STORIES = {
        {"গুহার তিন লোক", "আগের যুগে তিনজন লোক সফরে বের হয়ে রাতে এক গুহায় আশ্রয় নিল। হঠাৎ পাহাড় থেকে বিশাল এক পাথর গড়িয়ে এসে গুহার মুখ বন্ধ করে দিল। তারা ঠিক করল, নিজেদের সবচেয়ে খাঁটি নেক আমলের ওসিলা দিয়ে আল্লাহকে ডাকবে।\nদ্বিতীয়জন বলল, ‘হে আল্লাহ, সুযোগ থাকা সত্ত্বেও কেবল তোমার ভয়ে আমি এক মহা অন্যায় থেকে সরে এসেছিলাম। এটা যদি তোমার সন্তুষ্টির জন্য হয়ে থাকে, আমাদের এই বিপদ দূর করো।’ পাথর আরও কিছুটা সরে গেল। তিনজনের দোয়ার পর পুরো পাথর সরে গেল, আর তারা নিরাপদে বেরিয়ে এল।", "সহীহ বুখারী ২২৭২, সহীহ মুসলিম ২৭৪৩"},
        {"ইউসুফ (আ.)-এর পরীক্ষা", "ইউসুফ (আ.) তখন ভরা যৌবনে। যে ঘরে তিনি থাকতেন, সেই ঘরের মালকিন দরজা বন্ধ করে তাঁকে মন্দ কাজের দিকে ডাকল। কেউ দেখার ছিল না, সুযোগও ছিল। কিন্তু তিনি বললেন, ‘আল্লাহর আশ্রয় চাই!’ এই বলে দরজার দিকে ছুটে গেলেন। আল্লাহর ভয়ে পাপ ছেড়ে দেওয়ার পুরস্কার হিসেবে আল্লাহ তাঁকে পরে সম্মান ও মর্যাদা দান করলেন।", "সূরা ইউসুফ ১২:২৩-২৫"},
        {"যুবক ও নবীজি ﷺ", "এক যুবক নবীজি ﷺ-এর কাছে এসে অন্যায় কাজের অনুমতি চাইল। সাহাবীরা রেগে গেলেন। নবীজি ﷺ তাকে কাছে ডেকে শান্তভাবে জিজ্ঞেস করলেন, ‘তুমি কি এটা তোমার মায়ের জন্য পছন্দ করবে?’ সে বলল, ‘না।’ তিনি বললেন, ‘মানুষও তাদের মায়ের জন্য এটা পছন্দ করে না।’ এভাবে মেয়ে, বোন, ফুফু, খালার কথাও বললেন; প্রতিবার সে বলল ‘না’। এরপর নবীজি ﷺ তার বুকে হাত রেখে দোয়া করলেন, ‘হে আল্লাহ, তার গুনাহ মাফ করুন, তার অন্তর পবিত্র করুন, তার লজ্জাস্থান হেফাজত করুন।’ এরপর সেই যুবকের কাছে ঐ কাজের চেয়ে অপছন্দনীয় আর কিছুই ছিল না।", "মুসনাদে আহমাদ ২২২১১ (সহীহ)"},
        {"দুই নেকড়ের গল্প", "এক বৃদ্ধ নাতিকে বললেন, ‘আমার ভেতরে দুটি নেকড়ের লড়াই চলে। একটি ভালো, আরেকটি মন্দ।’ নাতি জিজ্ঞেস করল, ‘কোনটি জিতবে দাদু?’ বৃদ্ধ হেসে বললেন, ‘যেটিকে আমি বেশি খাবার দেব।’\nআজ তুমি কোন নেকড়েকে খাবার দিলে?", "লোককথা"},
        {"বড় পাথর আগে", "এক শিক্ষক একটা কাঁচের জারে আগে বড় পাথর, তারপর ছোট নুড়ি, তারপর বালি ঢাললেন—সবই জারে ধরে গেল। উল্টোভাবে করলে বড় পাথরগুলো আর ঢুকত না। জীবনের বড় পাথর হলো নামায, পরিবার, ইলম আর আখিরাত। এগুলো আগে জায়গা করে নিন, বাকি কাজ আর বিনোদন এর পরে।", "লোককথা"},
    };

    private static final String[] FACTS = {
        "অক্টোপাসের হৃদয় আছে তিনটি!",
        "মধু কখনো নষ্ট হয় না। হাজার বছরের পুরনো মধুও খাওয়ার উপযোগী পাওয়া গেছে।",
        "বৈজ্ঞানিক সংজ্ঞায় কলা একটি বেরি জাতীয় ফল, কিন্তু স্ট্রবেরি বেরি নয়!",
        "একটি বাগানের শামুকের মুখে হাজার হাজার ক্ষুদ্র দাঁত থাকে।",
        "মানুষের হৃদয় প্রতিদিন প্রায় এক লক্ষ বার স্পন্দিত হয়। এই হৃদয়কে পবিত্র রাখাই সবচেয়ে বড় সম্পদ।",
    };

    private static String br(String t) { return esc(t).replace("\n", "<br>"); }

    private static void plain(StringBuilder sb, String label, String title, String body, String src, String color) {
        sb.append("<div style='background:#1a1a1a;border-radius:14px;padding:14px 16px;margin:12px 0;text-align:left;border-left:4px solid ").append(color).append("'>")
          .append("<div style='font-size:12px;color:").append(color).append(";font-weight:bold;margin-bottom:6px'>").append(esc(label)).append("</div>");
        if (title != null) sb.append("<div style='font-size:17px;font-weight:bold;margin-bottom:6px'>").append(esc(title)).append("</div>");
        sb.append("<div style='font-size:16px;line-height:1.75;color:#eee'>").append(br(body)).append("</div>");
        if (src != null) sb.append("<div style='font-size:12px;color:#8a8a8a;margin-top:8px'>— ").append(esc(src)).append("</div>");
        sb.append("</div>");
    }

    /** {text, source} of a random verse / hadith / word of hope, for the daily morning notification */
    static String[] randomReminder() {
        java.util.List<Q> pool = new ArrayList<>();
        for (Q q : QS) if (q.kind.equals(QU) || q.kind.equals(HA) || q.kind.equals(HO)) pool.add(q);
        Q q = pool.get(new Random().nextInt(pool.size()));
        return new String[]{q.text, q.src};
    }

    /** a plain "stopped" page (Kids mode: search is off) */
    static String simpleHtml(String icon, String title, String text) {
        return "<html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
            + "<body style='margin:0;background:#0f0f0f;color:#fff;font-family:sans-serif;text-align:center'><div style='padding:90px 24px'>"
            + "<div style='font-size:64px'>" + icon + "</div><h2>" + esc(title) + "</h2><p style='color:#bbb;line-height:1.7'>" + esc(text) + "</p>"
            + "<a href='https://m.youtube.com/' style='display:inline-block;margin-top:14px;padding:13px 34px;border-radius:26px;background:#272727;color:#fff;text-decoration:none;font-weight:bold'>Home</a>"
            + "</div></body></html>";
    }

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private static Q pick(Random r, String kind, int bit, Q not) {
        List<Q> pool = new ArrayList<>(), any = new ArrayList<>();
        for (Q q : QS) {
            if (!q.kind.equals(kind) || q == not) continue;
            any.add(q);
            if ((q.mask & bit) != 0) pool.add(q);
        }
        if (pool.isEmpty()) pool = any;
        return pool.get(r.nextInt(pool.size()));
    }

    private static void card(StringBuilder sb, Q q, String color) {
        sb.append("<div style='background:#1a1a1a;border-radius:14px;padding:14px 16px;margin:12px 0;text-align:left;border-left:4px solid ").append(color).append("'>")
          .append("<div style='font-size:12px;color:").append(color).append(";font-weight:bold;margin-bottom:6px'>").append(esc(q.kind)).append("</div>")
          .append("<div style='font-size:17px;line-height:1.7;color:#fff'>").append(esc(q.text)).append("</div>")
          .append("<div style='font-size:12px;color:#8a8a8a;margin-top:8px'>— ").append(esc(q.src)).append("</div></div>");
    }

    /** the Bangla "stop" page: 1 verse, 2 hadith, 1 scholar and 1 word of hope, chosen at random for the matched layer */
    static String blockHtml(Layer l) {
        Random r = new Random();
        Q h1 = pick(r, HA, l.bit, null);
        StringBuilder sb = new StringBuilder();
        sb.append("<html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'></head>")
          .append("<body style='margin:0;background:#0f0f0f;color:#fff;font-family:sans-serif'><div style='padding:26px 18px 40px;text-align:center'>")
          .append("<div style='font-size:60px'>🛑</div>")
          .append("<h2 style='margin:8px 0 4px'>থামুন!</h2>")
          .append("<p style='color:#bbb;line-height:1.6;margin:0 0 6px'>আপনি যা খুঁজছেন তা আপনার ঈমান ও অন্তরের জন্য ক্ষতিকর।</p>")
          .append("<p style='color:#777;font-size:12px;margin:0 0 10px'>ব্লক স্তর: ").append(esc(l.emoji + " " + l.name)).append("</p>");
        card(sb, pick(r, QU, l.bit, null), "#4cd964");
        card(sb, h1, "#ffb74d");
        card(sb, pick(r, HA, l.bit, h1), "#ffb74d");
        card(sb, pick(r, SC, l.bit, null), "#64b5f6");
        card(sb, pick(r, HO, l.bit, null), "#ff8a80");
        sb.append("<div style='margin:26px 0 4px;font-size:18px;font-weight:bold;color:#fff'>মনটা একটু হালকা করুন 🌿</div>");
        plain(sb, "😄 কৌতুক", null, JOKES[r.nextInt(JOKES.length)], null, "#ffd54f");
        String[] st = STORIES[r.nextInt(STORIES.length)];
        plain(sb, "📖 একটি গল্প", st[0], st[1], st[2], "#ba68c8");
        plain(sb, "💡 মজার তথ্য", null, FACTS[r.nextInt(FACTS.length)], null, "#4dd0e1");
        if (streakNote != null) {
            sb.append("<div style='background:#2a1a1a;border-radius:14px;padding:14px 16px;margin:16px 0;color:#ffcdd2;line-height:1.7'>🔥 ").append(esc(streakNote)).append("</div>");
            streakNote = null;
        }
        sb.append("<p style='color:#bbb;line-height:1.6;margin-top:18px'>এখনই চোখ ফিরিয়ে নিন, একটু ওযু করে নিন, আল্লাহর কাছে সাহায্য চান।</p>")
          .append("<a href='https://m.youtube.com/' style='display:inline-block;margin-top:10px;padding:13px 34px;border-radius:26px;background:#272727;color:#fff;text-decoration:none;font-weight:bold'>হোমে ফিরে যান</a>")
          .append("</div></body></html>");
        return sb.toString();
    }
}
