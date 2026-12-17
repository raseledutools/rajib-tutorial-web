package com.rajibtutorial;

import android.graphics.Typeface;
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

    CourseDetailScreen(NativeHomeActivity host, Store.Course course) { a = host; c = course; }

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

        ScrollView sv = new ScrollView(a);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 20));
        sv.addView(col, new ScrollView.LayoutParams(MATCH, WRAP));
        root.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // top bar: back
        TextView back = round("‹", 22);
        back.setOnClickListener(v -> a.openCourses(c.category));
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

        // banner with play + Preview
        String title = !c.courseName.isEmpty() ? c.courseName : c.title;
        FrameLayout banner = new FrameLayout(a);
        banner.setClipToOutline(true);
        banner.setBackground(Ui.bg(a, 0xFF111111, 18, 0));
        banner.addView(HomeCards.cover(a, title, c.image, PinkHomeScreen.PINK, PinkHomeScreen.CORAL), new FrameLayout.LayoutParams(MATCH, MATCH));
        TextView play = Ui.tv(a, "▶", 24, 0xFF2A1B20, true);
        play.setGravity(Gravity.CENTER);
        play.setBackground(Ui.circle(0xE6FFFFFF));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(Ui.dp(a, 60), Ui.dp(a, 60), Gravity.CENTER);
        banner.addView(play, pl);
        TextView pv = Ui.tv(a, "▶ Preview", 13, 0xFF2A1B20, true);
        pv.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
        pv.setBackground(Ui.bg(a, 0xE6FFFFFF, 20, 0));
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM | Gravity.START);
        pp.setMargins(Ui.dp(a, 10), 0, 0, Ui.dp(a, 10));
        banner.addView(pv, pp);
        View.OnClickListener preview = v -> { a.playStoreMode = false; a.openCourseNow(c.id); };
        play.setOnClickListener(preview);
        pv.setOnClickListener(preview);
        int w = a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 32);
        col.addView(banner, new LinearLayout.LayoutParams(MATCH, w * 9 / 16));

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
        stats.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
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
        buy.setOnClickListener(v -> { if (c.price > 0) a.dialogs.payCourse(c); else a.openCourseNow(c.id); });
        bar.addView(buy, new LinearLayout.LayoutParams(WRAP, WRAP));
        if (!Store.courseAllowed(c)) root.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));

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
        final boolean unlocked = Store.courseAllowed(c) || c.freeIds.contains(v.id);
        int color = 0xFF2563EB, ic = R.drawable.ic_c_play;
        String sub = "Video";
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
        row.addView(icon(unlocked ? R.drawable.ic_c_unlock : R.drawable.ic_c_lock, ink), new LinearLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22)));
        row.setBackground(ripple(Ui.bg(a, card, 12, 0)));
        row.setOnClickListener(x -> {
            if (!unlocked) a.dialogs.premiumGate(Store.sessionMobile != null ? "noaccess" : "login", c);
            else if (v.type.equals("video")) a.openLesson(c.id, v.id);
            else if (v.url.isEmpty()) a.toast(v.type.equals("live") ? "Class link will be added before it starts" : "No link added yet");
            else FileViewer.open(a, v.url, v.title);
        });
        return row;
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
        s.addView(icon(res, ink), Ui.lpm(a, Ui.dp(a, 16), Ui.dp(a, 16), 0, 0, 6, 0));
        s.addView(Ui.tv(a, text, 12.5f, ink, false));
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
}
