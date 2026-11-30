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

    static boolean masterOn(Context c) { return sp(c).getBoolean("adultBlock", false); }
    static void setMaster(Context c, boolean on) { sp(c).edit().putBoolean("adultBlock", on).apply(); }
    static boolean layerOn(Context c, Layer l) { return sp(c).getBoolean("abL_" + l.id, l.defOn); }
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

    /** the first enabled layer this search belongs to, or null (also null while the whole Adult block is OFF) */
    static Layer match(Context c, String query) {
        if (query == null || !masterOn(c)) return null;
        String q = query.toLowerCase(Locale.ROOT).trim();
        if (q.isEmpty()) return null;
        for (Layer l : LAYERS) if (layerOn(c, l) && layerHit(c, l, q)) return l;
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
        sb.append("<p style='color:#bbb;line-height:1.6;margin-top:18px'>এখনই চোখ ফিরিয়ে নিন, একটু ওযু করে নিন, আল্লাহর কাছে সাহায্য চান।</p>")
          .append("<a href='https://m.youtube.com/' style='display:inline-block;margin-top:10px;padding:13px 34px;border-radius:26px;background:#272727;color:#fff;text-decoration:none;font-weight:bold'>হোমে ফিরে যান</a>")
          .append("</div></body></html>");
        return sb.toString();
    }
}
