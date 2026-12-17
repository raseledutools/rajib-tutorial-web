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
    private static final String[][] TABS = {{"📄", "About"}, {"📖", "Materials"}, {"👤", "Instructors"}, {"📅", "Routine"}};

    private final NativeHomeActivity a;
    private final Store.Course c;
    private int tab = 0;
    private boolean folderOpen = true;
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
        col.addView(back, Ui.lpm(a, Ui.dp(a, 40), Ui.dp(a, 40), 0, 0, 0, 10));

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
        stats.addView(Ui.tv(a, "▶  " + c.videos.size() + (c.videos.size() == 1 ? " video" : " videos"), 14, ink, false));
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
        buy.setBackground(Ui.grad(a, PinkHomeScreen.PINK, PinkHomeScreen.CORAL, 26));
        Ui.pressFx(buy);
        buy.setOnClickListener(v -> { if (c.price > 0) a.dialogs.payCourse(c); else a.openCourseNow(c.id); });
        bar.addView(buy, new LinearLayout.LayoutParams(WRAP, WRAP));
        root.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));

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
        r.addView(Ui.tv(a, c.price > 0 ? Store.priceLabel(c.price) : "Free", sp, ink, true));
        if (c.oldPrice > c.price) {
            TextView old = Ui.tv(a, Store.priceLabel(c.oldPrice), sp * 0.55f, muted, false);
            old.setPaintFlags(old.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            r.addView(old, Ui.lpm(a, WRAP, WRAP, 8, 0, 0, 0));
        }
        if (pct() > 0) {
            TextView off = Ui.tv(a, pct() + "% OFF", 12, PinkHomeScreen.PINK, true);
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
            TextView t = Ui.tv(a, TABS[i][0] + "\n" + TABS[i][1], 12, on ? Ui.WHITE : ink, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
            t.setBackground(on ? Ui.grad(a, PinkHomeScreen.PINK, PinkHomeScreen.CORAL, 14) : Ui.bg(a, card, 14, 0));
            Ui.pressFx(t);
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
        if (c.videos.isEmpty()) { empty("📂", "No lessons yet"); return; }
        LinearLayout b = box();
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.tv(a, "📁", 18, ink, false), Ui.lpm(a, WRAP, WRAP, 0, 0, 12, 0));
        TextView h = Ui.tv(a, "Lessons (" + c.videos.size() + ")", 16, ink, true);
        head.addView(h, new LinearLayout.LayoutParams(0, WRAP, 1f));
        head.addView(Ui.tv(a, folderOpen ? "⌃" : "⌄", 18, ink, true));
        Ui.pressFx(head);
        head.setOnClickListener(v -> { folderOpen = !folderOpen; render(); });
        b.addView(head);
        if (folderOpen) {
            String last = "";
            for (final Store.Video v : c.videos) {
                if (!v.section.isEmpty() && !v.section.equals(last))
                    b.addView(Ui.tv(a, v.section, 14, PinkHomeScreen.PINK, true), Ui.lpm(a, MATCH, WRAP, 0, 14, 0, 0));
                last = v.section;
                LinearLayout row = new LinearLayout(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, Ui.dp(a, 12), 0, 0);
                TextView ic = Ui.tv(a, "▶", 14, 0xFF2563EB, true);
                ic.setGravity(Gravity.CENTER);
                ic.setBackground(Ui.bg(a, 0x222563EB, 12, 0));
                row.addView(ic, Ui.lpm(a, Ui.dp(a, 42), Ui.dp(a, 42), 0, 0, 12, 0));
                LinearLayout txt = new LinearLayout(a);
                txt.setOrientation(LinearLayout.VERTICAL);
                txt.addView(Ui.ellipsized(a, v.title, 15, ink, false, 2));
                txt.addView(Ui.tv(a, "Video" + (v.durationMinutes > 0 ? " · " + v.durationMinutes + " min" : ""), 12, 0xFF2563EB, false));
                row.addView(txt, new LinearLayout.LayoutParams(0, WRAP, 1f));
                row.addView(Ui.tv(a, "🔒", 16, muted, false));
                row.setOnClickListener(x -> a.toast("🔒 Buy the course to unlock"));
                b.addView(row);
            }
        }
        body.addView(b, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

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
        if (c.routine.isEmpty()) { empty("📅", "Routine not available."); return; }
        for (String[] r : c.routine) {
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
