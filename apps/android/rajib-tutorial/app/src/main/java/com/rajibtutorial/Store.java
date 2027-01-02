package com.rajibtutorial;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** App-wide state + business rules, ported 1:1 from the web version (index.html). */
final class Store {
    private Store() {}

    static final String LIVE_DOC = "_live_settings";
    /** Admin-edited static pages (About, Terms, Privacy, Refund, FAQ) are kept in this one document. */
    static final String INFO_DOC = "_info_pages";
    /** kind -> {heading, body} pairs. A kind that is missing shows the built-in text. */
    static volatile Map<String, List<String[]>> infoPages = new java.util.HashMap<>();

    static String[][] pageItems(String kind, String[][] fallback) {
        List<String[]> l = infoPages.get(kind);
        return l == null ? fallback : l.toArray(new String[0][]);
    }
    static final String[] SEMESTERS = {
        "1st Semester", "2nd Semester", "3rd Semester", "4th Semester",
        "5th Semester", "6th Semester", "7th Semester", "8th Semester"
    };
    // Course filter / group options shown in the Courses tab menu (☰)
    static final String[] COURSE_GROUPS = {
        "Subject Based Preparation (Volume i)", "Question Bank Solution (Volume ii)", "VIVA Preparation", "Non Department"
    };
    /** Admin-managed three-line (☰) menu of the Courses tab: category -> list of entries, kept in this one document. */
    static final String MENU_DOC = "_course_menu";
    static volatile Map<String, List<String>> courseMenu = new java.util.HashMap<>();
    /** Built-in entries used until the admin creates their own for a category. */
    static String[] defaultMenu(String cat) {
        if ("job".equals(cat)) return new String[]{"Subject Based", "Question Bank Based", "Viva Based"};
        if ("duet".equals(cat)) return new String[]{"Non Department", "Department"};
        return new String[]{"Electrical", "Electronics", "Computer", "Civil", "Mechanical", "Power", "Non Tech"};
    }
    /** Entries shown in the ☰ menu of a category (admin list if one was saved, otherwise the built-ins). */
    static List<String> menuFor(String cat) {
        List<String> l = courseMenu.get(cat);
        return l != null ? new ArrayList<>(l) : new ArrayList<>(java.util.Arrays.asList(defaultMenu(cat)));
    }
    static final String[] SUBJECTS = {
        "Subject Based Preparation (Volume i)", "Question Bank Solution (Volume ii)", "VIVA Preparation", "Non Department",
        "Basic Electricity", "Electrical Circuits", "Electronics", "Digital Electronics",
        "Electrical Machines", "Power Systems", "Power Electronics", "Control Systems",
        "Microprocessor & Microcontroller", "Measurement & Instrumentation",
        "Electrical Installation & Wiring", "Mathematics", "Physics", "Computer & ICT", "Other"
    };
    // Course categories (stored as `category` on each course doc; missing -> "diploma")
    static final String[][] CATS = {
        {"job", "EEE Job Preparation", "Job exam preparation", "💼"},
        {"duet", "EEE DUET Admission", "University admission preparation", "🎓"},
        {"diploma", "Diploma", "Diploma courses (Semesters 1–7)", "📘"}
    };
    static String[] catOf(String id) { for (String[] k : CATS) if (k[0].equals(id)) return k; return CATS[2]; }
    static boolean isCat(String id) { for (String[] k : CATS) if (k[0].equals(id)) return true; return false; }
    static int semRank(String x) { for (int i = 0; i < SEMESTERS.length; i++) if (SEMESTERS[i].equals(x)) return i; return 99; }

    static final String ADMIN_PW = "1111";
    static final String BACKEND = "https://rasfocus-backend.onrender.com";
    static final String WHATSAPP = "https://wa.me/8801566054963";
    static final String WHATSAPP_NUM = "01566054963";
    static final String EMBED_ORIGIN = "https://raseledutools.github.io/rajib-tutorial-web/";

    // ── Models ──────────────────────────────────────────────
    static final class Video {
        String id = "", title = "", url = "";
        int durationMinutes = 0;
        int previewMin = 0;                 // free preview for people who have not bought the course (0 = locked)
        String section = "";                // folder title inside Materials
        String type = "video";              // video | note | quiz | live
        long at = 0;                        // live class start (epoch millis)
    }

    static final class Course {
        String id = "", courseName = "", title = "", className = "", subject = "", description = "";
        String category = "diploma";        // job | duet | diploma (same as the web `category` field)
        int price = 0;                      // taka, 0 = no price set
        int oldPrice = 0;                   // struck-through price on the card
        String image = "";                  // cover picture link
        List<Video> videos = new ArrayList<>();
        List<String> instructorIds = new ArrayList<>();   // empty = show all teachers
        List<String[]> routine = new ArrayList<>();       // {title, time}
        List<Video> materials = new ArrayList<>();        // note / quiz / live lessons (videos stay in `videos`)
        List<String> freeIds = new ArrayList<>();         // lessons open without buying
    }

    static final class Member {
        String id = "", name = "", mobile = "", expiry = "", batch = "", photo = "";
        boolean isMember = false;
        Boolean allCourses = null;          // null = field not set
        List<String> courseIds = null;      // null = field not set
        List<String> allowedDevices = new ArrayList<>();
        Map<String, Object> activeDevice = null;
        String sessionToken = "", sessionDevice = "", passHash = "";
    }

    static final class Live {
        String classTitle = "", classTime = "", classUrl = "";
        String examTitle = "", examTime = "", examUrl = "";
        String premiumUrl = "", premiumInfo = "";
        String payBkash = "", payNagad = "", payRocket = "";   // manual-payment numbers shown in the buy dialog
        Object ads = null;   // home-page ad offers (managed by the website admin panel); carried through unchanged so saving here never wipes them
    }

    // ── State ───────────────────────────────────────────────
    static List<Course> courses = new ArrayList<>();
    static List<Member> members = new ArrayList<>();
    static Live live = new Live();
    static boolean adminIn = false;
    static String sessionMobile = null, sessionToken = null;
    static String deviceId = "";
    static String pendingToast = null;

    private static SharedPreferences prefs;
    private static boolean inited = false;
    static Context appCtx;                  // application context (offline cache writes)

    interface Cb<T> { void done(T res, Exception err); }

    private static final ExecutorService EX = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static <T> void async(final Callable<T> job, final Cb<T> cb) {
        EX.execute(() -> {
            T r = null;
            Exception e = null;
            try { r = job.call(); } catch (Exception ex) { e = ex; }
            final T fr = r;
            final Exception fe = e;
            if (cb != null) MAIN.post(() -> cb.done(fr, fe));
        });
    }

    static void init(Context ctx) {
        if (inited) return;
        inited = true;
        appCtx = ctx.getApplicationContext();
        prefs = appCtx.getSharedPreferences("rt_native", Context.MODE_PRIVATE);
        String d = prefs.getString("rt_device_id", null);
        if (d == null) {
            d = "dev_" + Long.toString(System.currentTimeMillis(), 36) + "_" + UUID.randomUUID().toString().substring(0, 6);
            prefs.edit().putString("rt_device_id", d).apply();
        }
        deviceId = d;
        sessionMobile = prefs.getString("rt_mobile", null);
        sessionToken = prefs.getString("rt_token", null);
        if (sessionMobile != null && sessionToken == null) sessionMobile = null;
    }

    private static void saveSession() {
        SharedPreferences.Editor ed = prefs.edit();
        if (sessionMobile != null) ed.putString("rt_mobile", sessionMobile).putString("rt_token", sessionToken);
        else ed.remove("rt_mobile").remove("rt_token");
        ed.apply();
    }

    // ── Helpers ─────────────────────────────────────────────
    static String esc(String s) { return s == null ? "" : s; }

    static String safeUrl(String u) {
        u = u == null ? "" : u.trim();
        String l = u.toLowerCase(Locale.US);
        return (l.startsWith("http://") || l.startsWith("https://")) ? u : "";
    }

    static String normMobile(String v) {
        String d = v == null ? "" : v.replaceAll("\\D", "");
        if (d.startsWith("880")) d = "0" + d.substring(3);
        return d;
    }

    static String todayStr() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    static String deviceLabel() {
        return "Android · " + (Build.MODEL == null ? "App" : Build.MODEL);
    }

    static String lessonsLabel(int n) { return n + (n == 1 ? " lesson" : " lessons"); }

    static String ytEmbed(String url, boolean autoplay) {
        if (url == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "(?:youtube\\.com/(?:embed/|shorts/|live/)|youtu\\.be/|youtube\\.com/watch\\?(?:[^#\\s]*&)?v=)([A-Za-z0-9_-]{11})").matcher(url);
        if (!m.find()) return null;
        return "https://www.youtube.com/embed/" + m.group(1) + "?autoplay=" + (autoplay ? "1" : "0")
            + "&rel=0&modestbranding=1&iv_load_policy=3&playsinline=1&color=white&enablejsapi=0&fs=0";
    }

    static String platformOf(String u) {
        try {
            String h = new java.net.URL(u).getHost().replaceFirst("^www\\.", "");
            if (h.contains("youtu")) return "YouTube Live";
            if (h.contains("meet.google")) return "Google Meet";
            if (h.contains("zoom")) return "Zoom";
            if (h.contains("facebook") || h.contains("fb.watch")) return "Facebook Live";
            return h;
        } catch (Exception e) {
            return "Online";
        }
    }

    private static String str(Map<String, Object> m, String k) {
        Object o = m.get(k);
        return o instanceof String ? (String) o : "";
    }

    @SuppressWarnings("unchecked")
    private static List<String> strList(Object o) {
        if (!(o instanceof List)) return null;
        List<String> out = new ArrayList<>();
        for (Object x : (List<Object>) o) if (x instanceof String) out.add((String) x);
        return out;
    }

    static Map<String, Object> videoMap(Video v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", v.id);
        m.put("title", v.title);
        m.put("cloudinaryUrl", v.url);
        m.put("url", v.url);
        m.put("durationMinutes", Integer.valueOf(v.durationMinutes));
        m.put("section", v.section);
        m.put("previewMin", Integer.valueOf(v.previewMin));
        return m;
    }

    static List<Object> videoMaps(List<Video> vids) {
        List<Object> out = new ArrayList<>();
        for (Video v : vids) out.add(videoMap(v));
        return out;
    }

    static Live copyLive(Live l) {
        Live n = new Live();
        n.classTitle = l.classTitle; n.classTime = l.classTime; n.classUrl = l.classUrl;
        n.examTitle = l.examTitle; n.examTime = l.examTime; n.examUrl = l.examUrl;
        n.premiumUrl = l.premiumUrl; n.premiumInfo = l.premiumInfo;
        n.payBkash = l.payBkash; n.payNagad = l.payNagad; n.payRocket = l.payRocket;
        return n;
    }

    static Map<String, Object> liveMap(Live l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("classTitle", l.classTitle); m.put("classTime", l.classTime); m.put("classUrl", l.classUrl);
        m.put("examTitle", l.examTitle); m.put("examTime", l.examTime); m.put("examUrl", l.examUrl);
        m.put("premiumUrl", l.premiumUrl); m.put("premiumInfo", l.premiumInfo);
        m.put("payBkash", l.payBkash); m.put("payNagad", l.payNagad); m.put("payRocket", l.payRocket);
        if (l.ads != null) m.put("ads", l.ads);
        return m;
    }

    static int parsePrice(Object o) {
        try {
            if (o instanceof Number) return Math.max(0, ((Number) o).intValue());
            if (o instanceof String) return Math.max(0, Integer.parseInt(((String) o).replaceAll("\\D", "")));
        } catch (Exception ignored) { }
        return 0;
    }

    /** "19 Sep 2026, 07:47 PM" */
    static String fmtTime(long ms) {
        return new java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", java.util.Locale.ENGLISH).format(new java.util.Date(ms));
    }

    /** Can the signed-in student open the paid exams of this package? (free package / admin / member with all courses / bought it) */
    static boolean ownsPackage(Resource p) {
        if (p == null) return false;
        if (adminIn || parsePrice(p.price) <= 0) return true;
        Member m = curMember();
        if (m == null || !memberValid(m)) return false;
        return hasAll(m) || (m.courseIds != null && m.courseIds.contains(p.id));
    }

    static String priceLabel(int p) { return "\u09F3" + p; }

    static Member parseMember(Fs.Doc d) {
        Member m = new Member();
        m.id = d.id;
        m.name = str(d.data, "name");
        m.photo = str(d.data, "photo");
        m.passHash = str(d.data, "passHash");
        m.mobile = str(d.data, "mobile");
        m.expiry = str(d.data, "expiry");
        m.batch = str(d.data, "batch").trim();
        m.isMember = Boolean.TRUE.equals(d.data.get("isMember"));
        Object ac = d.data.get("allCourses");
        m.allCourses = ac instanceof Boolean ? (Boolean) ac : null;
        m.courseIds = strList(d.data.get("courseIds"));
        List<String> ad = strList(d.data.get("allowedDevices"));
        m.allowedDevices = ad == null ? new ArrayList<String>() : ad;
        @SuppressWarnings("unchecked")
        Map<String, Object> dev = d.data.get("activeDevice") instanceof Map
            ? (Map<String, Object>) d.data.get("activeDevice") : null;
        m.activeDevice = dev;
        m.sessionToken = str(d.data, "sessionToken");
        m.sessionDevice = str(d.data, "sessionDevice");
        return m;
    }

    // ── Circulars & question banks (admin-managed links) ─────
    static final String R_CIRCULAR = "circular", R_QBANK = "qbank", R_RECENT = "recent";
    static final String R_BOOK = "book", R_EBOOK = "ebook", R_BLOG = "blog", R_LINK = "link", R_TEACHER = "teacher";
    /** Exam package: stored as a `_res_` doc (type "exampkg") so the website ignores it; its exams live in the `exams` list. */
    static final String R_XPKG = "exampkg";
    static final String[] QB_CATS = {"BUET", "PSC", "Other"};

    static final class Resource {
        String id = "", type = "", category = "", title = "", url = "", note = "", image = "", author = "", price = "", orig = "";
        /** "Author · ৳750" for list screens; old items only have a note. */
        String info() {
            String s = author;
            if (!price.isEmpty()) s += (s.isEmpty() ? "" : " · ") + "৳" + price;
            return s.isEmpty() ? note : s;
        }
        long at = 0;
        String section = "";                        // only for R_XPKG: "" = normal package | "dept" = Departmental Section | "nondept" = Non Departmental Section
        String dept = "";                           // only for "dept" packages: department name (e.g. EEE)
        String year = "";                           // only for "recent" entries (Recent Held Question Bank): year held, e.g. 2026
        List<XExam> exams = new ArrayList<>();      // only for type R_XPKG
    }

    /** One exam inside an exam package. status: 0 live, 1 upcoming, 2 previous. */
    static final class XExam {
        String id = "", title = "", subtitle = "", time = "", url = "";
        int minutes = 0, questions = 0, status = 0;
        boolean free = true;
        String type = "link";               // link | mcq | written
        String mcq = "";                    // MCQ questions in the admin text format (see Mcq)
        String imgs = "";                   // written exam: question photo links, one per line
        double neg = 0;                     // MCQ negative marking per wrong answer
        int total = 0, pass = 0;            // total / pass marks shown on the exam page
        long startAt = 0, endAt = 0;        // real start / end time (ms). 0 = not set -> `status` is used
        String notice = "";                 // routine / notice: first line = title, the rest = body
        String subject = "", topic = "";    // used by the Live Exam filter
        String wq = "";                     // written questions typed by the admin (see wqList)

        /** Effective status: from the real start/end time when both are set, else the one the admin picked. */
        int st() {
            if (startAt > 0 && endAt > startAt) {
                long n = System.currentTimeMillis();
                return n < startAt ? 1 : n <= endAt ? 0 : 2;
            }
            return status;
        }

        /** "19 Sep 2026, 07:47 PM" or the old free-text schedule. */
        String when() { return startAt > 0 ? fmtTime(startAt) : time; }

        /** Typed written questions: blocks separated by a line "---"; lines starting "img:" are photos. Returns {text, imageLinks(\n)}. */
        List<String[]> wqList() {
            List<String[]> out = new ArrayList<>();
            if (wq == null || wq.trim().isEmpty()) return out;
            for (String blk : wq.split("(?m)^\\s*---\\s*$")) {
                StringBuilder t = new StringBuilder(), im = new StringBuilder();
                for (String ln : blk.split("\n")) {
                    String l = ln.trim();
                    if (l.toLowerCase(java.util.Locale.ROOT).startsWith("img:")) { String u = safeUrl(l.substring(4).trim()); if (!u.isEmpty()) im.append(im.length() == 0 ? "" : "\n").append(u); }
                    else if (!l.isEmpty() || t.length() > 0) t.append(t.length() == 0 ? "" : "\n").append(ln.replaceAll("\\s+$", ""));
                }
                if (t.toString().trim().isEmpty() && im.length() == 0) continue;
                out.add(new String[]{t.toString().trim(), im.toString()});
            }
            return out;
        }
        List<String> imgList() {
            List<String> l = new ArrayList<>();
            for (String s : imgs.split("\n")) if (!s.trim().isEmpty()) l.add(s.trim());
            return l;
        }
    }

    static Map<String, Object> examMap(XExam x) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", x.id); m.put("title", x.title); m.put("subtitle", x.subtitle); m.put("time", x.time); m.put("url", x.url);
        m.put("minutes", Long.valueOf(x.minutes)); m.put("questions", Long.valueOf(x.questions));
        m.put("status", Long.valueOf(x.status)); m.put("free", Boolean.valueOf(x.free));
        m.put("type", x.type); m.put("mcq", x.mcq); m.put("imgs", x.imgs); m.put("neg", Double.valueOf(x.neg));
        m.put("total", Long.valueOf(x.total)); m.put("pass", Long.valueOf(x.pass));
        m.put("startAt", Long.valueOf(x.startAt)); m.put("endAt", Long.valueOf(x.endAt));
        m.put("notice", x.notice); m.put("wq", x.wq);
        m.put("subject", x.subject); m.put("topic", x.topic);
        return m;
    }

    static List<Object> examMaps(List<XExam> l) {
        List<Object> out = new ArrayList<>();
        for (XExam x : l) out.add(examMap(x));
        return out;
    }

    /** Exam package sections on the Live Exam home. */
    static final String SEC_DEPT = "dept", SEC_NONDEPT = "nondept", SEC_DAILY = "daily", SEC_RECENT = "recent";

    static List<Resource> xpkgs() {
        List<Resource> out = new ArrayList<>();
        for (Resource r : resources) if (R_XPKG.equals(r.type)) out.add(r);
        return out;
    }

    static List<Resource> resources = new ArrayList<>();

    static Resource findResource(String id) {
        for (Resource r : resources) if (r.id.equals(id)) return r;
        return null;
    }

    @SuppressWarnings("unchecked")
    static Resource parseResource(Fs.Doc d) {
        Resource r = new Resource();
        r.id = d.id;
        r.type = str(d.data, "type");
        r.category = str(d.data, "category");
        r.title = str(d.data, "title");
        r.url = str(d.data, "url");
        r.note = str(d.data, "note");
        r.image = str(d.data, "image");
        r.author = str(d.data, "author");
        r.price = str(d.data, "price");
        r.orig = str(d.data, "orig");
        String sec = str(d.data, "section");
        r.section = SEC_DEPT.equals(sec) || SEC_NONDEPT.equals(sec) || SEC_DAILY.equals(sec) || SEC_RECENT.equals(sec) ? sec : "";
        r.year = str(d.data, "year");
        r.dept = str(d.data, "dept");
        Object at = d.data.get("at");
        r.at = at instanceof Number ? ((Number) at).longValue() : 0L;
        Object eo = d.data.get("exams");
        if (eo instanceof List) for (Object o : (List<Object>) eo) {
            if (!(o instanceof Map)) continue;
            Map<String, Object> em = (Map<String, Object>) o;
            XExam x = new XExam();
            x.id = str(em, "id"); x.title = str(em, "title"); x.subtitle = str(em, "subtitle");
            x.time = str(em, "time"); x.url = str(em, "url");
            x.minutes = parsePrice(em.get("minutes")); x.questions = parsePrice(em.get("questions"));
            x.status = Math.min(2, parsePrice(em.get("status")));
            x.free = !Boolean.FALSE.equals(em.get("free"));
            String ty = str(em, "type");
            x.type = ty.equals("mcq") || ty.equals("written") ? ty : "link";
            x.mcq = str(em, "mcq"); x.imgs = str(em, "imgs");
            x.neg = em.get("neg") instanceof Number ? ((Number) em.get("neg")).doubleValue() : 0;
            x.total = parsePrice(em.get("total")); x.pass = parsePrice(em.get("pass"));
            x.startAt = em.get("startAt") instanceof Number ? ((Number) em.get("startAt")).longValue() : 0L;
            x.endAt = em.get("endAt") instanceof Number ? ((Number) em.get("endAt")).longValue() : 0L;
            x.notice = str(em, "notice"); x.wq = str(em, "wq");
            x.subject = str(em, "subject"); x.topic = str(em, "topic");
            r.exams.add(x);
        }
        return r;
    }

    // ── Loading ─────────────────────────────────────────────
    private static final class Loaded {
        List<Course> courses = new ArrayList<>();
        List<Member> members = new ArrayList<>();
        List<Resource> resources = new ArrayList<>();
        Live live = new Live();
        Map<String, List<String>> menu = new java.util.HashMap<>();
    }

    @SuppressWarnings("unchecked")
    static void loadAll(final Cb<Boolean> cb) {
        async(() -> {
            Loaded r = new Loaded();
            for (Fs.Doc d : Fs.list()) {
                if (MENU_DOC.equals(d.id)) {
                    for (String k : new String[]{"job", "duet", "diploma"}) {
                        Object lo = d.data.get(k);
                        if (!(lo instanceof List)) continue;
                        List<String> items = new ArrayList<>();
                        for (Object o : (List<Object>) lo) if (o instanceof String && !((String) o).trim().isEmpty()) items.add(((String) o).trim());
                        r.menu.put(k, items);
                    }
                    continue;
                }
                if (INFO_DOC.equals(d.id)) {
                    Map<String, List<String[]>> ip = new java.util.HashMap<>();
                    for (String k : new String[]{"about", "terms", "privacy", "refund", "faq"}) {
                        Object lo = d.data.get(k);
                        if (!(lo instanceof List)) continue;
                        List<String[]> items = new ArrayList<>();
                        for (Object o : (List<Object>) lo) {
                            if (!(o instanceof Map)) continue;
                            Map<String, Object> im = (Map<String, Object>) o;
                            items.add(new String[]{str(im, "h"), str(im, "b")});
                        }
                        ip.put(k, items);
                    }
                    infoPages = ip;
                    continue;
                }
                if (LIVE_DOC.equals(d.id)) {
                    Object lo = d.data.get("live");
                    if (lo instanceof Map) {
                        Map<String, Object> lm = (Map<String, Object>) lo;
                        r.live.classTitle = str(lm, "classTitle"); r.live.classTime = str(lm, "classTime");
                        r.live.classUrl = str(lm, "classUrl"); r.live.examTitle = str(lm, "examTitle");
                        r.live.examTime = str(lm, "examTime"); r.live.examUrl = str(lm, "examUrl");
                        r.live.premiumUrl = str(lm, "premiumUrl"); r.live.premiumInfo = str(lm, "premiumInfo");
                        r.live.payBkash = str(lm, "payBkash"); r.live.payNagad = str(lm, "payNagad"); r.live.payRocket = str(lm, "payRocket");
                        r.live.ads = lm.get("ads");
                    }
                    continue;
                }
                if (d.id.startsWith("_member_")) { r.members.add(parseMember(d)); continue; }
                if (d.id.startsWith("_res_xsub_")) continue;      // exam submissions: loaded on demand, never with the main list
                if (d.id.startsWith("_res_")) { r.resources.add(parseResource(d)); continue; }
                if (d.id.startsWith("_disc_") || d.id.startsWith("_call_") || d.id.startsWith("_dm_") || d.id.startsWith("_tm_") || d.id.startsWith("_tel_") || d.id.startsWith("_payreq_")) continue;   // Discussion chat / call signalling — not courses
                Course c = new Course();
                c.id = d.id;
                c.courseName = str(d.data, "courseName");
                c.title = str(d.data, "title").isEmpty() ? d.id : str(d.data, "title");
                c.className = str(d.data, "className");
                c.subject = str(d.data, "subject");
                c.description = str(d.data, "description");
                String cg = str(d.data, "category");
                c.category = isCat(cg) ? cg : "diploma";
                c.price = parsePrice(d.data.get("price"));
                c.oldPrice = parsePrice(d.data.get("oldPrice"));
                c.image = str(d.data, "image");
                Object vo = d.data.get("videos");
                if (vo instanceof List) {
                    for (Object o : (List<Object>) vo) {
                        if (!(o instanceof Map)) continue;
                        Map<String, Object> vm = (Map<String, Object>) o;
                        Video v = new Video();
                        v.id = str(vm, "id");
                        v.title = str(vm, "title");
                        v.url = !str(vm, "cloudinaryUrl").isEmpty() ? str(vm, "cloudinaryUrl") : str(vm, "url");
                        Object du = vm.get("durationMinutes");
                        v.durationMinutes = du instanceof Number ? ((Number) du).intValue() : 0;
                        v.section = str(vm, "section");
                        Object pm = vm.get("previewMin");
                        v.previewMin = pm instanceof Number ? ((Number) pm).intValue() : 0;
                        c.videos.add(v);
                    }
                }
                Object mo = d.data.get("materials");
                if (mo instanceof List) for (Object o : (List<Object>) mo) {
                    if (!(o instanceof Map)) continue;
                    Map<String, Object> mm = (Map<String, Object>) o;
                    Video v = new Video();
                    v.id = str(mm, "id"); v.title = str(mm, "title"); v.url = str(mm, "url");
                    v.section = str(mm, "section"); v.type = str(mm, "type");
                    Object at = mm.get("at");
                    v.at = at instanceof Number ? ((Number) at).longValue() : 0L;
                    c.materials.add(v);
                }
                Object fr = d.data.get("freeIds");
                if (fr instanceof List) for (Object o : (List<Object>) fr) if (o instanceof String) c.freeIds.add((String) o);
                Object ins = d.data.get("instructorIds");
                if (ins instanceof List) for (Object o : (List<Object>) ins) if (o instanceof String) c.instructorIds.add((String) o);
                Object rt = d.data.get("routine");
                if (rt instanceof List) for (Object o : (List<Object>) rt)
                    if (o instanceof Map) c.routine.add(new String[]{str((Map<String, Object>) o, "title"), str((Map<String, Object>) o, "time")});
                r.courses.add(c);
            }
            return r;
        }, (Loaded r, Exception e) -> {
            if (e != null || r == null) { cb.done(false, e); return; }
            courses = r.courses;
            members = r.members;
            resources = r.resources;
            java.util.Collections.sort(resources, (x, y) -> Long.compare(y.at, x.at));   // newest first
            live = r.live;
            courseMenu = r.menu;
            String vm = validateSession();
            if (vm != null) pendingToast = vm;
            OfflineCache.saveMain(appCtx);      // keep a local copy so the app also works offline
            cb.done(true, null);
        });
    }

    static Course findCourse(String id) {
        for (Course c : courses) if (c.id.equals(id)) return c;
        return null;
    }

    // ── Batches (independent of semester) ───────────────────
    static String batchKey(String b) { return b == null ? "" : b.trim().toLowerCase(java.util.Locale.ROOT); }

    /** Distinct batch names currently used by members (first-seen spelling), sorted. */
    static List<String> batchNames() {
        java.util.TreeMap<String, String> map = new java.util.TreeMap<>();
        for (Member m : members) {
            String k = batchKey(m.batch);
            if (!k.isEmpty() && !map.containsKey(k)) map.put(k, m.batch.trim());
        }
        return new ArrayList<>(map.values());
    }

    static int batchCount(String batch) {
        String k = batchKey(batch);
        int n = 0;
        if (k.isEmpty()) return 0;
        for (Member m : members) if (k.equals(batchKey(m.batch))) n++;
        return n;
    }

    /** Is a sent notification (target all / batch / user) meant for the logged-in member? */
    static boolean notifForMe(String target, String mobile, String batch) {
        if ("all".equals(target)) return true;
        if (sessionMobile == null) return false;
        if ("batch".equals(target)) {
            Member me = curMember();
            return me != null && !batchKey(batch).isEmpty() && batchKey(batch).equals(batchKey(me.batch));
        }
        if (mobile == null || mobile.isEmpty()) return false;
        return PushManager.normMobile(mobile).equals(PushManager.normMobile(sessionMobile));
    }

    // ── Premium rules ───────────────────────────────────────
    static Member curMember() {
        if (sessionMobile == null) return null;
        for (Member m : members) if (m.id.equals("_member_" + sessionMobile)) return m;
        return null;
    }

    static boolean memberValid(Member m) {
        return m != null && sessionMobile != null && m.isMember && (m.expiry.isEmpty() || todayStr().compareTo(m.expiry) <= 0);
    }

    static boolean hasAll(Member m) {
        return Boolean.TRUE.equals(m.allCourses) || (m.allCourses == null && m.courseIds == null);
    }

    static boolean isPremium() { return memberValid(curMember()); }

    static boolean courseAllowed(Course c) {
        if (adminIn) return true;
        Member m = curMember();
        if (c == null || m == null || !isPremium()) return false;
        return hasAll(m) || (m.courseIds != null && m.courseIds.contains(c.id));
    }

    static String accessLabel(Member m) {
        if (hasAll(m)) return "All courses";
        int n = 0;
        if (m.courseIds != null) for (String id : m.courseIds) if (findCourse(id) != null) n++;
        return n + (n == 1 ? " course" : " courses");
    }

    /** Returns a toast message when the session had to be dropped, else null. */
    static String validateSession() {
        // A free account stays signed in; only a removed account ends the session.
        if (sessionMobile != null && curMember() == null) {
            dropSession();
            return "This account has been removed.";
        }
        return null;
    }

    // ── Member auth / device handling ───────────────────────
    static final class AuthResult {
        String err = null, name = "", otherDevice = "";
        boolean noAccess = false, deviceConflict = false;
    }

    // ── Phone + password (no OTP) ───────────────────────────
    private static String b64(byte[] b) { return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP); }

    private static String hashPass(String pass, byte[] salt) throws Exception {
        javax.crypto.spec.PBEKeySpec k = new javax.crypto.spec.PBEKeySpec(pass.toCharArray(), salt, 60000, 256);
        return b64(salt) + ":" + b64(javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(k).getEncoded());
    }

    /** cb result: "" = ok, a message = show it, null = network trouble. */
    static void checkPassword(final String mobile, final String pass, final Cb<String> cb) {
        async(() -> {
            Fs.Doc d = Fs.get("_member_" + mobile);
            String saved = d == null ? "" : parseMember(d).passHash;
            if (saved.isEmpty()) return "No password is set for this number yet. Tap \"Create an account\".";
            byte[] salt = android.util.Base64.decode(saved.split(":")[0], android.util.Base64.NO_WRAP);
            return hashPass(pass, salt).equals(saved) ? "" : "Wrong phone number or password.";
        }, (String r, Exception e) -> cb.done(e != null ? null : r, null));
    }

    /** Creates the account, or sets the first password on a member the admin already added. Same cb result. */
    static void register(final String name, final String mobile, final String pass, final Cb<String> cb) {
        async(() -> {
            Fs.Doc d = Fs.get("_member_" + mobile);
            Member m = d == null ? null : parseMember(d);
            if (m != null && !m.passHash.isEmpty()) return "This number already has an account. Please sign in.";
            byte[] salt = new byte[16];
            new java.security.SecureRandom().nextBytes(salt);
            Map<String, Object> u = new LinkedHashMap<>();
            u.put("passHash", hashPass(pass, salt));
            if (m == null || m.name.isEmpty()) u.put("name", name);
            if (m == null) {
                u.put("mobile", mobile);
                u.put("isMember", Boolean.FALSE);
                u.put("allCourses", Boolean.FALSE);
                u.put("courseIds", new java.util.ArrayList<Object>());
                u.put("created", Long.valueOf(System.currentTimeMillis()));
                Fs.set("_member_" + mobile, u);
            } else {
                Fs.update("_member_" + mobile, u);
            }
            return "";
        }, (String r, Exception e) -> cb.done(e != null ? null : r, null));
    }

    static void memberAuth(final String mobile, final boolean force, final Cb<AuthResult> cb) {
        async(() -> {
            AuthResult r = new AuthResult();
            Fs.Doc d;
            try {
                d = Fs.get("_member_" + mobile);
            } catch (Exception e) {
                r.err = "We couldn't verify your access right now. Please try again.";
                return new Object[]{r, null};
            }
            Member m = d == null ? null : parseMember(d);
            if (m == null) { r.noAccess = true; return new Object[]{r, null}; }
            if (!m.allowedDevices.isEmpty() && !m.allowedDevices.contains(deviceId)) {
                r.err = "This device is not allowed to log in. Please contact the admin.";
                return new Object[]{r, null};
            }
            boolean otherActive = !force && !m.sessionToken.isEmpty() && !m.sessionDevice.isEmpty()
                && !m.sessionDevice.equals(deviceId);
            if (otherActive) {
                r.deviceConflict = true;
                Object lbl = m.activeDevice == null ? null : m.activeDevice.get("label");
                r.otherDevice = lbl instanceof String ? (String) lbl : "another device";
                return new Object[]{r, null};
            }
            String token = UUID.randomUUID().toString().replace("-", "");
            Map<String, Object> dev = new LinkedHashMap<>();
            dev.put("deviceId", deviceId);
            dev.put("label", deviceLabel());
            dev.put("loginTime", Long.valueOf(System.currentTimeMillis()));
            Map<String, Object> upd = new LinkedHashMap<>();
            upd.put("activeDevice", dev);
            upd.put("sessionToken", token);
            upd.put("sessionDevice", deviceId);
            try {
                Fs.update("_member_" + mobile, upd);
            } catch (Exception e) {
                r.err = "We couldn't verify your access right now. Please try again.";
                return new Object[]{r, null};
            }
            m.activeDevice = dev; m.sessionToken = token; m.sessionDevice = deviceId;
            r.name = m.name.isEmpty() ? "Member" : m.name;
            return new Object[]{r, new Object[]{m, token}};
        }, (Object[] res, Exception e) -> {
            if (e != null || res == null) {
                AuthResult x = new AuthResult();
                x.err = "We couldn't verify your access right now. Please try again.";
                cb.done(x, null);
                return;
            }
            AuthResult r = (AuthResult) res[0];
            if (res[1] != null) {
                Object[] pair = (Object[]) res[1];
                Member m = (Member) pair[0];
                sessionMobile = mobile;
                sessionToken = (String) pair[1];
                saveSession();
                boolean replaced = false;
                for (int i = 0; i < members.size(); i++) {
                    if (members.get(i).id.equals(m.id)) { members.set(i, m); replaced = true; }
                }
                if (!replaced) members.add(m);
                OfflineCache.saveMain(appCtx);
            }
            cb.done(r, null);
        });
    }

    /**
     * Checks the Firestore session record. Cb result: a message when the user
     * must be logged out, "" when everything is fine, null on network trouble.
     */
    static void checkSession(final boolean forPlay, final Cb<String> cb) {
        final String mobile = sessionMobile, token = sessionToken;
        if (mobile == null || adminIn) { cb.done("", null); return; }
        async(() -> {
            Fs.Doc d = Fs.get("_member_" + mobile);
            if (d == null) return forPlay ? "" : "This account has been removed.";
            Member m = parseMember(d);
            if (!m.sessionToken.isEmpty() && !m.sessionToken.equals(token)) {
                return forPlay ? "This video can't be played because your account is logged in on another device."
                               : "Your account was logged in on another device. This session has ended.";
            }
            if (forPlay && !m.allowedDevices.isEmpty() && !m.allowedDevices.contains(deviceId)) {
                return "This device is not allowed to watch videos.";
            }
            return "";
        }, (String r, Exception e) -> cb.done(e != null ? null : r, null));
    }

    static void dropSession() {
        sessionMobile = null; sessionToken = null; saveSession();
    }

    static void memberLogout() {
        final String mobile = sessionMobile;
        dropSession();
        if (mobile == null) return;
        async(() -> {
            Map<String, Object> u = new LinkedHashMap<>();
            u.put("activeDevice", null);
            u.put("sessionToken", null);
            u.put("sessionDevice", null);
            Fs.update("_member_" + mobile, u);
            return Boolean.TRUE;
        }, null);
    }

    // ── bKash payment ───────────────────────────────────────
    /** Returns the bKash URL, or throws an Exception whose message is shown to the user. */
    static String createPayment(String name, String mobile, String plan) throws Exception {
        return createPayment(name, mobile, plan, null);
    }

    /** SSLCommerz (card / mobile banking) for one course. Returns the hosted payment page URL. */
    static String createCardPayment(String name, String mobile, String courseId) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BACKEND + "/api/tutorial/sslcommerz/create").openConnection();
        try {
            c.setConnectTimeout(45000);
            c.setReadTimeout(45000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            JSONObject b = new JSONObject();
            b.put("name", name);
            b.put("mobile", mobile);
            b.put("courseId", courseId);
            OutputStream os = c.getOutputStream();
            os.write(b.toString().getBytes("UTF-8"));
            os.close();
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
            }
            JSONObject d = new JSONObject(sb.toString());
            if (d.optBoolean("success") && d.optString("url", "").length() > 0) return d.getString("url");
            throw new Exception(d.optString("message", "Could not start the payment. Please try again."));
        } finally {
            c.disconnect();
        }
    }

    /** plan "course" + courseId = buy a single course (the server must read the price from the course itself). */
    static String createPayment(String name, String mobile, String plan, String courseId) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BACKEND + "/api/tutorial/bkash/create").openConnection();
        try {
            c.setConnectTimeout(45000);
            c.setReadTimeout(45000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            JSONObject b = new JSONObject();
            b.put("name", name);
            b.put("mobile", mobile);
            b.put("plan", plan);
            if (courseId != null && !courseId.isEmpty()) b.put("courseId", courseId);
            byte[] bytes = b.toString().getBytes("UTF-8");
            OutputStream os = c.getOutputStream();
            os.write(bytes);
            os.close();
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
            }
            JSONObject d = new JSONObject(sb.toString());
            if (d.optBoolean("success") && d.optString("bkashURL", "").length() > 0) return d.getString("bkashURL");
            throw new Exception(d.optString("message", "Could not start the payment. Please try again."));
        } finally {
            c.disconnect();
        }
    }
}
