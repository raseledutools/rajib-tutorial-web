package com.rajibtutorial;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.webkit.WebView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Course detail page (shown before purchase): banner + Preview, price, stats, About / Materials / Instructors / Routine, Buy now bar. */
final class CourseDetailScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final String[][] TABS = {{"About"}, {"Materials"}, {"Instructors"}, {"Routine"}};

    private final NativeHomeActivity a;
    private final Store.Course c;
    private static final int GREEN = 0xFF0B5D43, BLUE = 0xFF2457D6;
    private static final int[] TAB_ICONS = {R.drawable.ic_c_doc, R.drawable.ic_c_book, R.drawable.ic_c_person, R.drawable.ic_c_calendar};
    private int tab = 1;
    private final java.util.Set<String> open = new java.util.HashSet<>();
    private LinearLayout tabBar, body;
    private int bg, card, ink, muted, line;

    // ── inline player (copied 1:1 from the old course page) ──
    private static final int COL_SAVED = 0xFF16A34A;
    private ScrollView sv;
    private FrameLayout playerFrame;
    private LinearLayout playerInfo;
    private TextView playerTitle, playerMeta, offNote;
    private String courseTitle = "";
    private final Map<String, OffIcon> icons = new HashMap<>();
    private WebView web;
    private LessonPlayerView video;
    private boolean released = false, inlineSuspended = false;
    private final VideoCache.ProgressListener dl;
    private FrameLayout fsLayer;
    private TextView fsClose;
    private int fsPrevOrientation;
    private boolean resumeVideo = false, fsWasPlaying = false;
    private int fsPos = 0;

    CourseDetailScreen(NativeHomeActivity host, Store.Course course) {
        a = host;
        c = course;
        dl = (id, pct) -> {
            if (released) return;
            if (pct == -1) a.toast(VideoCache.lastError(id));
            else if (pct == -2) a.toast("Download cancelled");
            else if (pct == 100) a.toast("✅ Saved for offline · " + VideoCache.OFFLINE_DAYS + " days");
            offTick(id, pct >= 100 || pct < 0);
        };
    }

    private int pct() { return c.oldPrice > c.price && c.oldPrice > 0 ? (c.oldPrice - c.price) * 100 / c.oldPrice : 0; }

    @Override
    View build() {
        boolean dk = PinkHomeScreen.isDark(a);
        bg = dk ? 0xFF17121A : 0xFFFFFFFF;
        card = dk ? 0xFF241C28 : 0xFFF6F1F3;
        ink = dk ? 0xFFF6EAEE : 0xFF2A1B20;
        muted = dk ? 0xFFB9A4AC : 0xFF8A737B;
        line = dk ? 0x33FFFFFF : 0x22E5486F;

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        sv = new ScrollView(a);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 20));
        sv.addView(col, new ScrollView.LayoutParams(MATCH, WRAP));
        root.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // top bar: back
        TextView back = round("‹", 22);
        back.setOnClickListener(v -> a.onBackPressed());
        LinearLayout top = new LinearLayout(a);
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40)));
        top.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        final android.content.SharedPreferences sp = a.getSharedPreferences("fav_courses", 0);
        final TextView heart = round(sp.getBoolean(c.id, false) ? "♥" : "♡", 18);
        heart.setOnClickListener(v -> {
            boolean on = !sp.getBoolean(c.id, false);
            sp.edit().putBoolean(c.id, on).apply();
            heart.setText(on ? "♥" : "♡");
        });
        top.addView(heart, new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40)));
        TextView share = round("⤴", 18);
        share.setOnClickListener(v -> a.startActivity(android.content.Intent.createChooser(
            new android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, (c.courseName.isEmpty() ? c.title : c.courseName) + "\n" + Store.EMBED_ORIGIN), "Share")));
        top.addView(share, Ui.lpm(a, Ui.dp(a, 40), Ui.dp(a, 40), 8, 0, 0, 0));
        col.addView(top, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));

        // player frame: shows the cover + Preview until a lesson is played, then the video itself (same 16:9 frame as the old page)
        courseTitle = !c.courseName.isEmpty() ? c.courseName : c.title;
        String title = courseTitle;
        playerFrame = new FrameLayout(a);
        playerFrame.setClipToOutline(true);
        playerFrame.setBackground(Ui.bg(a, 0xFF111111, 18, 0));
        int w = a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 32);
        col.addView(playerFrame, new LinearLayout.LayoutParams(MATCH, w * 9 / 16));
        showCover();

        playerInfo = new LinearLayout(a);
        playerInfo.setOrientation(LinearLayout.VERTICAL);
        playerInfo.setVisibility(View.GONE);
        playerTitle = Ui.ellipsized(a, "–", 16, ink, true, 2);
        playerMeta = Ui.tv(a, "", 12.5f, muted, false);
        offNote = Ui.tv(a, "", 12.5f, muted, false);
        offNote.setVisibility(View.GONE);
        playerInfo.addView(playerTitle);
        playerInfo.addView(playerMeta);
        playerInfo.addView(offNote, Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 0));
        col.addView(playerInfo, Ui.lpm(a, MATCH, WRAP, 0, 10, 0, 0));

        col.addView(Ui.tv(a, title, 22, ink, true), Ui.lpm(a, MATCH, WRAP, 0, 16, 0, 6));
        String d = c.description.trim();
        if (!d.isEmpty()) {
            TextView dt = Ui.ellipsized(a, d, 14, ink, false, 7);
            dt.setLineSpacing(Ui.dp(a, 4), 1f);
            col.addView(dt, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        }

        col.addView(priceRow(28), Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 14));

        // stats chips
        LinearLayout stats = new LinearLayout(a);
        stats.setGravity(Gravity.CENTER_VERTICAL);
        stats.setBackground(Ui.bg(a, card, 16, 0));
        stats.setPadding(Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12));
        stat(stats, R.drawable.ic_c_play, c.videos.size() + " videos");
        stat(stats, R.drawable.ic_c_quiz, count("quiz") + " quizzes");
        stat(stats, R.drawable.ic_c_doc, count("note") + " documents");
        col.addView(stats, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));

        tabBar = new LinearLayout(a);
        col.addView(tabBar, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        col.addView(body, new LinearLayout.LayoutParams(MATCH, WRAP));

        // bottom bar: price + Buy now
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(bg);
        bar.setElevation(Ui.dp(a, 8));
        bar.setPadding(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 12));
        bar.addView(priceRow(20), new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView buy = Ui.tv(a, c.price > 0 ? "🛒  Buy now" : "Open course", 15, Ui.WHITE, true);
        buy.setGravity(Gravity.CENTER);
        buy.setPadding(Ui.dp(a, 26), Ui.dp(a, 14), Ui.dp(a, 26), Ui.dp(a, 14));
        buy.setBackground(ripple(Ui.bg(a, 0xFF0C2A1E, 26, 0)));
        buy.setOnClickListener(v -> { if (c.price > 0) a.dialogs.payCourse(c); else playFirst(); });
        bar.addView(buy, new LinearLayout.LayoutParams(WRAP, WRAP));
        if (!Store.courseAllowed(c)) root.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));

        VideoCache.purgeExpired(a);
        render();
        return root;
    }

    private TextView round(String s, float sp) {
        TextView t = Ui.tv(a, s, sp, ink, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.circle(card));
        Ui.pressFx(t);
        return t;
    }

    private View priceRow(float sp) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.tv(a, c.price > 0 ? money(c.price) : "Free", sp, ink, true));
        if (c.oldPrice > c.price) {
            TextView old = Ui.tv(a, money(c.oldPrice), sp * 0.55f, muted, false);
            old.setPaintFlags(old.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            r.addView(old, Ui.lpm(a, WRAP, WRAP, 8, 0, 0, 0));
        }
        if (pct() > 0) {
            TextView off = Ui.tv(a, pct() + "% ছাড়", 12, ink, true);
            off.setPadding(Ui.dp(a, 10), Ui.dp(a, 5), Ui.dp(a, 10), Ui.dp(a, 5));
            off.setBackground(Ui.bg(a, card, 14, 0));
            r.addView(off, Ui.lpm(a, WRAP, WRAP, 10, 0, 0, 0));
        }
        return r;
    }

    private void render() {
        icons.clear();
        tabBar.removeAllViews();
        for (int i = 0; i < TABS.length; i++) {
            final int k = i;
            boolean on = i == tab;
            TextView t = Ui.tv(a, TABS[i][0], 11.5f, on ? Ui.WHITE : ink, true);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine();
            top(t, TAB_ICONS[i], on ? Ui.WHITE : ink);
            t.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, on ? new int[]{GREEN, BLUE} : new int[]{card, card});
            g.setCornerRadius(Ui.dp(a, 14));
            t.setBackground(ripple(g));
            t.setOnClickListener(v -> { tab = k; render(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1f);
            p.setMargins(Ui.dp(a, 3), 0, Ui.dp(a, 3), 0);
            tabBar.addView(t, p);
        }
        body.removeAllViews();
        if (tab == 0) about();
        else if (tab == 1) materials();
        else if (tab == 2) instructors();
        else routine();
    }

    private LinearLayout box() {
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(Ui.bg(a, card, 16, 0));
        b.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14));
        return b;
    }

    private void about() {
        LinearLayout b = box();
        b.addView(Ui.tv(a, "📄  About this course", 16, ink, true), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        String d = c.description.trim();
        TextView t = Ui.tv(a, d.isEmpty() ? "No description yet." : d, 14, ink, false);
        t.setLineSpacing(Ui.dp(a, 4), 1f);
        b.addView(t);
        body.addView(b, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private void materials() {
        java.util.LinkedHashMap<String, java.util.List<Store.Video>> folders = folders(c);
        View adminBar = AdminEdit.toolbar(a, "this course",
            new String[]{"+ Add lesson", "✎ Edit course", "🗑 Delete course"},
            new Runnable[]{() -> LessonDialog.show(a, c, null, ""), () -> a.dialogs.course(c.id), () -> a.dialogs.confirmDelCourse(c.id)});
        if (adminBar != null) body.addView(adminBar, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        if (folders.isEmpty()) { empty("📂", "No lessons yet"); return; }
        body.addView(Ui.tv(a, "Materials", 19, ink, true), Ui.lpm(a, MATCH, WRAP, 2, 8, 0, 12));
        for (final java.util.Map.Entry<String, java.util.List<Store.Video>> f : folders.entrySet()) {
            final boolean isOpen = open.contains(f.getKey());
            LinearLayout b = box();
            LinearLayout head = new LinearLayout(a);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(Ui.dp(a, 4), Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 8));
            head.addView(icon(R.drawable.ic_c_folder, ink), Ui.lpm(a, Ui.dp(a, 24), Ui.dp(a, 24), 0, 0, 16, 0));
            head.addView(Ui.tv(a, f.getKey(), 16, ink, false), new LinearLayout.LayoutParams(0, WRAP, 1f));
            ImageView chev = icon(R.drawable.ic_c_chevron, ink);
            chev.setRotation(isOpen ? 180 : 0);
            head.addView(chev, new LinearLayout.LayoutParams(Ui.dp(a, 24), Ui.dp(a, 24)));
            head.setBackground(ripple(Ui.bg(a, card, 12, 0)));
            head.setOnClickListener(v -> { if (!open.remove(f.getKey())) open.add(f.getKey()); render(); });
            b.addView(head);
            if (isOpen) for (Store.Video v : f.getValue()) b.addView(lesson(v));
            body.addView(b, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        }
    }

    /** Folder name → lessons (videos first, then notes / quizzes / live), in the order folders first appear. */
    static java.util.LinkedHashMap<String, java.util.List<Store.Video>> folders(Store.Course c) {
        java.util.LinkedHashMap<String, java.util.List<Store.Video>> m = new java.util.LinkedHashMap<>();
        java.util.List<Store.Video> all = new java.util.ArrayList<>(c.videos);
        all.addAll(c.materials);
        for (Store.Video v : all) {
            String k = v.section.isEmpty() ? "Lessons" : v.section;
            if (!m.containsKey(k)) m.put(k, new java.util.ArrayList<>());
            m.get(k).add(v);
        }
        return m;
    }

    static String when(long at) {
        return at <= 0 ? "Date not set" : new java.text.SimpleDateFormat("EEE, d MMM yyyy · h:mm a", java.util.Locale.US).format(new java.util.Date(at));
    }

    private View lesson(final Store.Video v) {
        final boolean preview = !Store.courseAllowed(c) && !c.freeIds.contains(v.id) && v.type.equals("video") && v.previewMin > 0;
        final boolean unlocked = Store.courseAllowed(c) || c.freeIds.contains(v.id) || preview;
        int color = 0xFF2563EB, ic = R.drawable.ic_c_play;
        String sub = "Video" + (v.durationMinutes > 0 ? "  ·  " + v.durationMinutes + " min" : "")
            + (Store.courseAllowed(c) && savable(v) && VideoCache.isDownloaded(a, v.id) ? "  ·  Offline · " + VideoCache.daysLeft(a, v.id) + "d left" : "");
        if (preview) sub = "Video  ·  Free preview " + v.previewMin + " min";
        final boolean playing = a.curVideo != null && a.curVideo.id.equals(v.id);
        if (v.type.equals("note")) { color = 0xFF0E8A5F; ic = R.drawable.ic_c_doc; sub = "Note"; }
        else if (v.type.equals("quiz")) { color = 0xFFC2740A; ic = R.drawable.ic_c_quiz; sub = "Quiz"; }
        else if (v.type.equals("live")) {
            color = 0xFFD92D20; ic = R.drawable.ic_c_live;
            long now = System.currentTimeMillis();
            boolean running = v.at > 0 && now >= v.at && now < v.at + 2 * 3600_000L;
            sub = (running ? "🔴 Live now" : v.at > 0 && now > v.at ? "Live class ended" : "Live class") + "\n" + when(v.at);
        }
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10));
        ImageView i = icon(ic, color);
        i.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
        i.setBackground(Ui.bg(a, (color & 0x00FFFFFF) | 0x1F000000, 12, 0));
        row.addView(i, Ui.lpm(a, Ui.dp(a, 44), Ui.dp(a, 44), 0, 0, 14, 0));
        LinearLayout txt = new LinearLayout(a);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.addView(Ui.ellipsized(a, v.title, 16, ink, false, 2));
        txt.addView(Ui.tv(a, sub, 12.5f, color, false));
        row.addView(txt, new LinearLayout.LayoutParams(0, WRAP, 1f));
        if (v.type.equals("video") && unlocked && Store.courseAllowed(c) && savable(v)) {
            // offline button beside the video lesson: ☁ save · ring while downloading · ✓ saved
            OffIcon oi = new OffIcon(a);
            oi.bind(a, v.id);
            oi.setOnClickListener(x -> offToggle(v));
            icons.put(v.id, oi);
            row.addView(oi, Ui.lpm(a, Ui.dp(a, 40), Ui.dp(a, 40), 0, 0, 6, 0));
            if (VideoCache.isDownloading(v.id)) VideoCache.setListener(v.id, dl);   // a download started earlier keeps reporting here
        }
        row.addView(icon(unlocked ? R.drawable.ic_c_unlock : R.drawable.ic_c_lock, ink), new LinearLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22)));
        row.setBackground(ripple(Ui.bg(a, playing ? ((PinkHomeScreen.PINK & 0xFFFFFF) | 0x33000000) : card, 12, 0)));
        row.setOnClickListener(x -> {
            if (!unlocked) a.dialogs.premiumGate(Store.isPremium() ? "noaccess" : "login", c);
            else if (v.type.equals("video")) play(v.id);
            else if (v.url.isEmpty()) a.toast(v.type.equals("live") ? "Class link will be added before it starts" : "No link added yet");
            else FileViewer.open(a, v.url, v.title);
        });
        return AdminEdit.wrap(a, row, () -> LessonDialog.show(a, c, v, v.section), () -> LessonDialog.delete(a, c, v));
    }

    private int count(String type) {
        int n = 0;
        for (Store.Video v : c.materials) if (v.type.equals(type)) n++;
        return n;
    }

    private ImageView icon(int res, int color) {
        ImageView i = new ImageView(a);
        i.setImageResource(res);
        i.setColorFilter(color);
        return i;
    }

    private void top(TextView t, int res, int color) {
        android.graphics.drawable.Drawable d = a.getResources().getDrawable(res).mutate();
        d.setTint(color);
        d.setBounds(0, 0, Ui.dp(a, 20), Ui.dp(a, 20));
        t.setCompoundDrawables(null, d, null, null);
    }

    private void stat(LinearLayout row, int res, String text) {
        LinearLayout s = new LinearLayout(a);
        s.setGravity(Gravity.CENTER);
        s.addView(icon(res, ink), Ui.lpm(a, Ui.dp(a, 14), Ui.dp(a, 14), 0, 0, 4, 0));
        TextView t = Ui.tv(a, text, 12f, ink, false);
        t.setSingleLine(true);                        // always one line: shrink the text instead of wrapping
        t.setEllipsize(null);
        if (android.os.Build.VERSION.SDK_INT >= 26) t.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        s.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
        row.addView(s, new LinearLayout.LayoutParams(0, WRAP, 1f));
    }

    private android.graphics.drawable.Drawable ripple(android.graphics.drawable.Drawable d) {
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33457A90), d, null);
    }

    private static String money(int p) { return "\u09F3" + String.format(java.util.Locale.US, "%,d", p); }

    private void instructors() {
        boolean any = false;
        for (Store.Resource r : Store.resources) {
            if (!Store.R_TEACHER.equals(r.type) || (!c.instructorIds.isEmpty() && !c.instructorIds.contains(r.id))) continue;
            any = true;
            LinearLayout row = box();
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout av = new FrameLayout(a);
            av.setBackground(Ui.circle(PinkHomeScreen.PINK));
            av.setClipToOutline(true);
            TextView ini = Ui.tv(a, r.title.isEmpty() ? "?" : r.title.substring(0, 1).toUpperCase(), 20, Ui.WHITE, true);
            ini.setGravity(Gravity.CENTER);
            av.addView(ini, new FrameLayout.LayoutParams(MATCH, MATCH));
            if (!r.image.isEmpty()) {
                ImageView pic = new ImageView(a);
                pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
                av.addView(pic, new FrameLayout.LayoutParams(MATCH, MATCH));
                HomeCards.load(pic, r.image);
            }
            row.addView(av, Ui.lpm(a, Ui.dp(a, 56), Ui.dp(a, 56), 0, 0, 14, 0));
            LinearLayout txt = new LinearLayout(a);
            txt.setOrientation(LinearLayout.VERTICAL);
            txt.addView(Ui.tv(a, r.title, 16, ink, true));
            String sub = r.note.isEmpty() ? r.info() : r.note;
            if (!sub.isEmpty()) txt.addView(Ui.tv(a, sub, 13, muted, false));
            row.addView(txt, new LinearLayout.LayoutParams(0, WRAP, 1f));
            body.addView(row, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        }
        if (!any) empty("👤", "Instructor information not available.");
    }

    private void routine() {
        java.util.List<String[]> all = new java.util.ArrayList<>();
        for (Store.Video v : c.materials) if (v.type.equals("live")) all.add(new String[]{"🔴 " + v.title, when(v.at)});
        all.addAll(c.routine);
        if (all.isEmpty()) { empty("📅", "Routine not available."); return; }
        for (String[] r : all) {
            LinearLayout b = box();
            b.addView(Ui.tv(a, r[0], 15, ink, true));
            b.addView(Ui.tv(a, r[1], 13, muted, false));
            body.addView(b, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        }
    }

    private void empty(String icon, String msg) {
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, Ui.dp(a, 50), 0, Ui.dp(a, 50));
        TextView i = Ui.tv(a, icon, 44, ink, false);
        i.setGravity(Gravity.CENTER);
        b.addView(i);
        TextView t = Ui.tv(a, msg, 15, muted, false);
        t.setGravity(Gravity.CENTER);
        b.addView(t, Ui.lpm(a, WRAP, WRAP, 0, 10, 0, 0));
        body.addView(b, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    // ═══════════════ Player (copied from the old course page) ═══════════════

    private void showCover() {
        clearPlayer();
        playerFrame.addView(HomeCards.cover(a, courseTitle, c.image, PinkHomeScreen.PINK, PinkHomeScreen.CORAL), new FrameLayout.LayoutParams(MATCH, MATCH));
        TextView play = Ui.tv(a, "▶", 24, 0xFF2A1B20, true);
        play.setGravity(Gravity.CENTER);
        play.setBackground(Ui.circle(0xE6FFFFFF));
        playerFrame.addView(play, new FrameLayout.LayoutParams(Ui.dp(a, 60), Ui.dp(a, 60), Gravity.CENTER));
        TextView pv = Ui.tv(a, "▶ Preview", 13, 0xFF2A1B20, true);
        pv.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
        pv.setBackground(Ui.bg(a, 0xE6FFFFFF, 20, 0));
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM | Gravity.START);
        pp.setMargins(Ui.dp(a, 10), 0, 0, Ui.dp(a, 10));
        playerFrame.addView(pv, pp);
        View.OnClickListener preview = v -> playFirst();
        play.setOnClickListener(preview);
        pv.setOnClickListener(preview);
    }

    /** Preview / Open course: plays the first lesson this person may watch. */
    void playFirst() {
        Store.Video first = null;
        for (Store.Video v : c.videos) {
            if (Store.courseAllowed(c) || c.freeIds.contains(v.id)) { first = v; break; }
        }
        if (first == null && !c.videos.isEmpty()) first = c.videos.get(0);
        if (first == null) { a.toast("No video lessons yet"); return; }
        play(first.id);
    }

    private void clearPlayer() {
        resumeVideo = false;
        if (video != null) {
            try { video.stopPlayback(); } catch (Exception ignored) { }
            video = null;
        }
        if (web != null) { Media.destroy(web); web = null; }
        if (playerFrame != null) playerFrame.removeAllViews();
    }

    private void showPlaceholder(String msg) {
        clearPlayer();
        TextView t = Ui.tv(a, "▶\n" + msg, 13, 0xFFCFC9D6, false);
        t.setGravity(Gravity.CENTER);
        playerFrame.addView(t, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    void stopWithMessage(String msg) {
        if (a.curVideo != null) {
            a.curVideo = null;
            showPlaceholder(msg);
            playerTitle.setText("–");
            playerMeta.setText("");
            playerInfo.setVisibility(View.GONE);
        }
        render();
    }

    void play(final String vid) {
        Store.Video want = null;
        for (Store.Video v : c.videos) if (v.id.equals(vid)) want = v;
        if (want == null) return;
        if (!Store.courseAllowed(c) && !c.freeIds.contains(vid) && want.previewMin <= 0) {
            a.pendingVid = vid;
            a.dialogs.premiumGate(Store.isPremium() ? "noaccess" : "login", c);
            return;
        }
        final Store.Video fw = want;
        open.add(fw.section.isEmpty() ? "Lessons" : fw.section);      // make sure its folder is open
        sv.post(() -> sv.smoothScrollTo(0, 0));                       // bring the player into view
        if (Store.sessionMobile != null && !Store.adminIn) {
            Store.checkSession(true, (String msg, Exception e) -> {
                if (released) return;
                if (msg != null && !msg.isEmpty()) { a.forceLogout(msg); return; }
                startPlay(fw, true);
            });
        } else {
            startPlay(fw, true);
        }
    }

    private void startPlay(final Store.Video v, final boolean autoplay) {
        // saved lessons only play while the app has been online within the last 24 hours (OfflineGuard)
        if (VideoCache.getLocalPath(a, v.id) != null && !OfflineGuard.isValid(a)) {
            a.curVideo = v;
            render();
            showPlaceholder(OfflineCache.online(a) ? "Checking connection…" : OfflineGuard.LOCK_MSG);
            OfflineGuard.ensure(a, ok -> {
                if (released || a.curVideo != v) return;
                startPlay2(v, autoplay, !ok);
            });
            return;
        }
        startPlay2(v, autoplay, false);
    }

    private void startPlay2(Store.Video v, boolean autoplay, boolean locked) {
        a.curVideo = v;
        resumeVideo = false;
        render();
        clearPlayer();
        handler.removeCallbacks(previewTick);
        playerTitle.setText(v.title);
        playerMeta.setText(v.durationMinutes > 0 ? v.durationMinutes + " min" : "");
        playerInfo.setVisibility(View.VISIBLE);
        if (isLimited(v) && usedSec(v) >= limitSec(v)) { showPreviewEnded(); updateOffNote(); return; }   // preview time already used up
        final boolean haveLocal = !locked && VideoCache.getLocalPath(a, v.id) != null;
        String embed = Store.ytEmbed(v.url, autoplay);
        if (embed != null && haveLocal) embed = null;   // saved YouTube lesson: play the local file
        if (locked && !OfflineCache.online(a) && VideoCache.getLocalPath(a, v.id) != null) {
            showPlaceholder(OfflineGuard.LOCK_MSG);
        } else if (embed != null && !OfflineCache.online(a)) {
            showPlaceholder("This YouTube lesson isn't saved on this phone.\nConnect to the internet, or save it offline first.");
        } else if (embed == null && !v.url.isEmpty() && !haveLocal && !OfflineCache.online(a)) {
            showPlaceholder("You're offline and this lesson isn't saved yet.\nTap the ☁ button on the lesson while you have internet.");
        } else if (embed != null) {
            web = Media.newPlayerWebView(a);
            playerFrame.addView(web, new FrameLayout.LayoutParams(MATCH, MATCH));
            Media.setFullscreenHandler(web, this::openFullscreen);   // fullscreen button inside the player bar
            Media.load(web, embed);
            PlayerNotif.attach(a, Media.webCtl(web), v.title, PlayerNotif.ytThumb(v.url), v.id);
        } else if (!v.url.isEmpty()) {
            // Direct video (or a saved YouTube lesson) — encrypted offline copy if available, else stream
            video = new LessonPlayerView(a);
            playerFrame.addView(video, new FrameLayout.LayoutParams(MATCH, MATCH));
            video.setOnFullscreen(this::openFullscreen);
            video.setOnError(() -> a.toast(video != null ? video.lastError() : "Could not play this video"));
            if (haveLocal) video.playLocal(v.id, autoplay);
            else video.playUrl(v.url, autoplay);
            PlayerNotif.attach(a, video.ctl(), v.title, PlayerNotif.ytThumb(v.url), v.id);
        } else {
            showPlaceholder("No video link set for this lesson");
        }
        playerTitle.setText(v.title);
        playerMeta.setText(v.durationMinutes > 0 ? v.durationMinutes + " min" : "");
        playerInfo.setVisibility(View.VISIBLE);
        updateOffNote();
        if (isLimited(v) && (video != null || web != null)) handler.postDelayed(previewTick, 1000);
    }

    private void openFullscreen() {
        Store.Video v = a.curVideo;
        if (v == null || v.url.isEmpty()) { a.toast("Select a lesson first"); return; }
        if (fsLayer != null) { closeFullscreen(); return; }
        final View pv = web != null ? web : video;
        if (pv == null) {                     // no live player (placeholder) -> separate-screen fullscreen
            Intent i = new Intent(a, PlayerActivity.class);
            boolean local = VideoCache.getLocalPath(a, v.id) != null && OfflineGuard.isValid(a);
            i.putExtra("url", v.url);
            if (local) i.putExtra("vid", v.id);
            i.putExtra("title", v.title);
            inlineSuspended = true;
            showPlaceholder("Playing in fullscreen…");
            a.startActivity(i);
            return;
        }
        saveState();

        ArrayList<View> kids = new ArrayList<>();
        for (int k = 0; k < playerFrame.getChildCount(); k++) kids.add(playerFrame.getChildAt(k));
        playerFrame.removeAllViews();

        fsLayer = new FrameLayout(a);
        fsLayer.setBackgroundColor(Color.BLACK);
        for (View k : kids) {
            ViewGroup.LayoutParams lp = k.getLayoutParams();
            fsLayer.addView(k, lp != null ? lp : new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        fsClose = new TextView(a);
        fsClose.setText("✕");
        fsClose.setTextColor(Color.WHITE);
        fsClose.setTextSize(20);
        fsClose.setGravity(Gravity.CENTER);
        fsClose.setBackgroundColor(0x88000000);
        int sz = Ui.dp(a, 44);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(sz, sz);
        cl.gravity = Gravity.TOP | Gravity.START;
        cl.setMargins(Ui.dp(a, 8), Ui.dp(a, 8), 0, 0);
        fsLayer.addView(fsClose, cl);
        fsClose.setOnClickListener(x -> closeFullscreen());

        TextView t = Ui.tv(a, "▶\nPlaying in fullscreen…", 13, 0xFFCFC9D6, false);
        t.setGravity(Gravity.CENTER);
        playerFrame.addView(t, new FrameLayout.LayoutParams(MATCH, MATCH));

        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        decor.addView(fsLayer, new FrameLayout.LayoutParams(MATCH, MATCH));
        if (web != null) Media.setFullscreenState(web, true);
        if (video != null) video.setFullscreenState(true);
        fsPrevOrientation = a.getRequestedOrientation();
        a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        hideBars(decor);
        afterMove();
    }

    private void closeFullscreen() {
        if (fsLayer == null) return;
        saveState();
        ArrayList<View> kids = new ArrayList<>();
        for (int k = 0; k < fsLayer.getChildCount(); k++) {
            View ch = fsLayer.getChildAt(k);
            if (ch != fsClose) kids.add(ch);
        }
        fsLayer.removeAllViews();
        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        decor.removeView(fsLayer);
        fsLayer = null;
        fsClose = null;

        playerFrame.removeAllViews();
        for (View k : kids) {
            ViewGroup.LayoutParams lp = k.getLayoutParams();
            playerFrame.addView(k, lp != null ? lp : new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        if (web != null) Media.setFullscreenState(web, false);
        if (video != null) video.setFullscreenState(false);
        a.setRequestedOrientation(fsPrevOrientation);
        decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        afterMove();
    }

    private void saveState() {
        if (video != null) {
            try { fsPos = video.getCurrentPosition(); fsWasPlaying = video.isPlaying(); resumeVideo = true; }
            catch (Exception ignored) { }
        }
        if (web != null) web.evaluateJavascript("window.__fsPrep&&window.__fsPrep()", null);
    }

    private void afterMove() {
        if (web != null) {
            web.onResume();
            web.evaluateJavascript("window.__fsRestore&&window.__fsRestore()", null);
        }
        if (video != null) {
            playerFrame.postDelayed(() -> {
                try { if (video != null && fsWasPlaying && !video.isPlaying()) video.start(); } catch (Exception ignored) { }
            }, 1500);
        }
    }

    private void hideBars(View decor) {
        decor.setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    void refresh() {
        if (tabBar == null) return;
        render();
        updateOffNote();
    }

    @Override
    boolean onBack() {
        if (fsLayer != null) { closeFullscreen(); return true; }
        return false;
    }

    @Override
    void onResume() {
        paused = false;
        if (inlineSuspended && a.curVideo != null && !released) {
            inlineSuspended = false;
            startPlay(a.curVideo, false);
        }
    }

    @Override
    void onPause() {
        paused = true;
        if (web != null) web.onPause();
        if (video != null && video.isPlaying()) video.pause();
    }

    @Override
    void release() {
        released = true;
        handler.removeCallbacks(previewTick);
        for (Store.Video rv : c.videos) if (VideoCache.isDownloading(rv.id)) VideoCache.setListener(rv.id, null);
        if (fsLayer != null) closeFullscreen();
        if (playerFrame != null) clearPlayer();
    }

    // ── Free preview: admin sets minutes per video; buyers are never limited ──

    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean paused = false;
    private final Runnable previewTick = new Runnable() {
        @Override public void run() {
            Store.Video v = a.curVideo;
            if (released || v == null || !isLimited(v)) return;
            boolean counting = !paused && (video != null ? video.isPlaying() : web != null);
            if (counting) addUsed(v);
            if (usedSec(v) >= limitSec(v)) { previewEnded(); return; }
            handler.postDelayed(this, 1000);
        }
    };

    /** True when this person watches the lesson only as a timed preview (not bought, not a fully free lesson). */
    private boolean isLimited(Store.Video v) {
        return v != null && v.previewMin > 0 && !Store.courseAllowed(c) && !c.freeIds.contains(v.id);
    }

    private int limitSec(Store.Video v) { return v.previewMin * 60; }

    private android.content.SharedPreferences usedPrefs() { return a.getSharedPreferences("preview_used", 0); }

    private int usedSec(Store.Video v) { return usedPrefs().getInt(c.id + ":" + v.id, 0); }

    private void addUsed(Store.Video v) { usedPrefs().edit().putInt(c.id + ":" + v.id, usedSec(v) + 1).apply(); }

    private void previewEnded() {
        if (fsLayer != null) closeFullscreen();
        showPreviewEnded();
    }

    /** Replaces the player with "preview finished" + a Buy now button. */
    private void showPreviewEnded() {
        clearPlayer();
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(0xFF0F0C1A);
        box.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 8));
        TextView t = Ui.tv(a, "⏰  Free preview finished\nBuy the course to keep watching", 14, 0xFFEDE7F3, true);
        t.setGravity(Gravity.CENTER);
        box.addView(t, new LinearLayout.LayoutParams(WRAP, WRAP));
        String price = c.price > 0 ? "   ·   " + Store.priceLabel(c.price) : "";
        TextView buy = Ui.btn(a, "🛒  Buy now" + price, Ui.B_PRIMARY, v -> a.dialogs.payCourse(c));
        box.addView(buy, Ui.lpm(a, WRAP, WRAP, 0, 12, 0, 0));
        playerFrame.addView(box, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    // ── Offline save: ☁ button on each video lesson ─────────────────────────

    private static boolean savable(Store.Video v) {
        return v != null && v.url != null && v.url.matches("(?i)^https?://.*");
    }

    private static String mb(long bytes) { return String.format(Locale.US, "%.1f MB", bytes / 1048576.0); }

    private static String days(int n) { return n + (n == 1 ? " day" : " days"); }

    /** Start / cancel / remove, depending on the lesson's current state. */
    private void offToggle(final Store.Video v) {
        if (v == null) { a.toast("Play a lesson first"); return; }
        if (!savable(v)) { a.toast("This lesson can't be saved offline"); return; }
        if (!Store.courseAllowed(c)) { a.toast("Log in as a Premium member to save lessons"); return; }

        if (VideoCache.isDownloading(v.id)) {                 // downloading → cancel
            if (!VideoCache.isCancelling(v.id)) VideoCache.cancel(v.id);
            offTick(v.id, false);
            return;
        }
        if (VideoCache.isDownloaded(a, v.id)) {               // saved → ask, then remove
            final Ui.Modal[] m = new Ui.Modal[1];
            m[0] = new Ui.Modal(a, "Remove offline copy?",
                "\"" + v.title + "\" will need internet again until you save it once more.");
            m[0].actions("Cancel", "Remove", Ui.B_RED, () -> {
                m[0].dismiss();
                VideoCache.delete(a, v.id);
                a.toast("Offline copy removed");
                offTick(v.id, true);
            });
            m[0].show();
            return;
        }
        if (!OfflineCache.online(a)) { a.toast("No internet — can't download now"); return; }
        a.toast(VideoCache.isYouTube(v.url) ? "Saving YouTube lesson…" : "Saving for offline…");
        VideoCache.startDownload(a, v.id, v.url, dl);
        offTick(v.id, false);
    }

    /** Refresh the indicator of one lesson (and the status line when it is the playing lesson). */
    private void offTick(String id, boolean rebuildRows) {
        if (released || tabBar == null) return;
        OffIcon ic = icons.get(id);
        if (ic != null) ic.bind(a, id);
        if (a.curVideo != null && a.curVideo.id.equals(id)) updateOffNote();
        if (rebuildRows) render();      // saved / removed: the "N days left" text under the title changes too
    }

    /** Status line under the player: downloading % or saved info for the playing lesson. */
    private void updateOffNote() {
        if (offNote == null) return;
        Store.Video v = a.curVideo;
        if (v == null || !savable(v) || !Store.courseAllowed(c)) { offNote.setVisibility(View.GONE); return; }
        if (VideoCache.isDownloading(v.id)) {
            String t;
            if (VideoCache.isCancelling(v.id)) t = "Cancelling…";
            else {
                int p = VideoCache.getProgress(v.id);
                long b = VideoCache.getBytes(v.id);
                t = p > 0 ? "⏳  " + p + "%" : (b > 0 ? "⏳  " + mb(b) : (VideoCache.isResolving(v.id) ? "⏳  Getting video…" : "⏳  Starting…"));
            }
            offNote.setText(t + " — downloading… tap the ☁ ring on the lesson to cancel");
            offNote.setTextColor(muted);
            offNote.setVisibility(View.VISIBLE);
        } else if (VideoCache.isDownloaded(a, v.id)) {
            int d = Math.max(1, VideoCache.daysLeft(a, v.id));
            offNote.setText("✅ Saved on this phone (" + mb(VideoCache.sizeOf(a, v.id)) + ") — plays without internet, removes itself in " + days(d));
            offNote.setTextColor(COL_SAVED);
            offNote.setVisibility(View.VISIBLE);
        } else {
            offNote.setVisibility(View.GONE);
        }
    }
}
