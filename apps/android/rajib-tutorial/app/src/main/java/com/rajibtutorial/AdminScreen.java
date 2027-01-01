package com.rajibtutorial;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.Map;

/** Admin panel: one place to create, upload and manage everything the app shows. */
final class AdminScreen extends Screen {
    private final NativeHomeActivity a;
    private LinearLayout root;
    static String editId = null;            // course open in the editor, null = course list
    static String pkgId = null;             // exam package open in the editor, null = none
    private static String cat = "job";
    private static int tab = 0;

    AdminScreen(NativeHomeActivity host) { a = host; }

    @Override
    View build() {
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(Ui.BG2);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 24));
        sv.addView(root);
        refresh();
        return sv;
    }

    @Override
    boolean onBack() {
        if (pkgId != null) { pkgId = null; refresh(); return true; }
        if (editId == null) return false;
        editId = null;
        refresh();
        return true;
    }

    @Override
    void refresh() {
        if (root == null) return;
        root.removeAllViews();
        if (pkgId != null) {
            Store.Resource p = Store.findResource(pkgId);
            if (p != null) { pkgEditor(p); return; }
            pkgId = null;
        }
        Store.Course c = editId == null ? null : Store.findCourse(editId);
        if (c == null) list(); else editor(c);
    }

    /** Course list, laid out like the student catalogue: category tabs, then course cards. */
    private void list() {
        LinearLayout tabs = new LinearLayout(a);
        for (final String[] k : Store.CATS) tabs.addView(chip(k[1], k[0].equals(cat), () -> { cat = k[0]; refresh(); }), weight());
        root.addView(tabs);
        root.addView(Ui.btn(a, "+ New course", Ui.B_PRIMARY, v -> a.dialogs.course(null)), Ui.lpm(a, -1, -2, 0, 10, 0, 12));
        for (final Store.Course c : Store.courses) {
            if (!cat.equals(c.category)) continue;
            LinearLayout card = Ui.card(a);
            card.addView(Ui.tv(a, c.courseName.isEmpty() ? c.title : c.courseName, 16, Ui.TEXT, true));
            card.addView(Ui.tv(a, (c.subject.isEmpty() ? "" : c.subject + " · ") + Store.lessonsLabel(c.videos.size())
                + " · " + (c.price > 0 ? Store.priceLabel(c.price) : "Free"), 12, Ui.SUB, false));
            Ui.pressFx(card);
            card.setOnClickListener(v -> { editId = c.id; tab = 0; refresh(); });
            root.addView(card, Ui.lpm(a, -1, -2, 0, 0, 0, 8));
        }
        examPackages();
        other();
    }

    /** Exam packages grouped by where they show up, then the Recent Held Question Bank papers grouped by year. */
    private void examPackages() {
        head("Exam packages");
        root.addView(Ui.btn(a, "+ New exam package", Ui.B_PRIMARY, v -> a.dialogs.examPackage(null)), Ui.lpm(a, -1, -2, 0, 0, 0, 4));
        List<Store.Resource> pk = Store.xpkgs();
        String[] secs = {"", Store.SEC_DEPT, Store.SEC_NONDEPT, Store.SEC_DAILY};
        String[] names = {"📦 Normal packages", "🏛 Departmental Section", "📘 Non Departmental Section", "🆓 Free Daily Model"};
        int shown = 0;
        for (int k = 0; k < secs.length; k++) {
            boolean title = false;
            for (final Store.Resource p : pk) {
                if (!secs[k].equals(p.section)) continue;
                if (!title) { root.addView(Ui.tv(a, names[k], 13.5f, Ui.ACCENT2, true), Ui.lpm(a, -1, -2, 4, 12, 0, 0)); title = true; }
                shown++;
                LinearLayout card = Ui.card(a);
                card.addView(Ui.tv(a, p.title, 16, Ui.TEXT, true));
                int price = Store.parsePrice(p.price);
                card.addView(Ui.tv(a, p.exams.size() + " exam" + (p.exams.size() == 1 ? "" : "s") + " · " + (price > 0 ? Store.priceLabel(price) : "Free")
                    + (p.dept.isEmpty() ? "" : " · " + p.dept), 12, Ui.SUB, false));
                Ui.pressFx(card);
                card.setOnClickListener(v -> { pkgId = p.id; refresh(); });
                root.addView(card, Ui.lpm(a, -1, -2, 0, 8, 0, 0));
            }
        }
        if (shown == 0) root.addView(Ui.tv(a, "No exam packages yet.", 12.5f, Ui.SUB, false), Ui.lpm(a, -1, -2, 4, 8, 0, 8));
        recentPapers();
    }

    private void recentPapers() {
        head("🗂 Recent Held Question Bank");
        root.addView(Ui.btn(a, "+ New question paper", Ui.B_PRIMARY, v -> a.dialogs.recentPaper(null)), Ui.lpm(a, -1, -2, 0, 0, 0, 4));
        List<Store.Resource> all = RecentQbScreen.entries();
        if (all.isEmpty()) { root.addView(Ui.tv(a, "No question papers yet.", 12.5f, Ui.SUB, false), Ui.lpm(a, -1, -2, 4, 8, 0, 8)); return; }
        java.util.Collections.sort(all, new java.util.Comparator<Store.Resource>() {
            @Override public int compare(Store.Resource x, Store.Resource y) {
                int c = RecentQbScreen.yearOf(y).compareTo(RecentQbScreen.yearOf(x));
                return c != 0 ? c : Long.compare(RecentQbScreen.heldAt(y), RecentQbScreen.heldAt(x));
            }
        });
        String last = null;
        for (final Store.Resource r : all) {
            String y = RecentQbScreen.yearOf(r);
            if (!y.equals(last)) {
                root.addView(Ui.tv(a, (y.isEmpty() ? "No year" : y + " সালের কোশ্চেন"), 13.5f, Ui.ACCENT2, true), Ui.lpm(a, -1, -2, 4, 12, 0, 0));
                last = y;
            }
            Store.XExam x = RecentQbScreen.examOf(r);
            String sub = (r.author.isEmpty() ? "" : r.author + " · ")
                + (x == null ? "no questions yet" : x.questions + " Q · " + (x.total > 0 ? x.total : x.questions) + " marks")
                + (RecentQbScreen.heldText(r).isEmpty() ? "" : " · " + RecentQbScreen.heldText(r));
            final String id = r.id;
            row(r.title, sub, () -> a.dialogs.recentPaper(id), () -> a.dialogs.confirmDelPackage(id));
        }
    }

    private void pkgEditor(final Store.Resource p) {
        root.addView(Ui.btn(a, "‹ All packages", Ui.B_GHOST, v -> { pkgId = null; refresh(); }));
        root.addView(Ui.tv(a, p.title, 20, Ui.TEXT, true), Ui.lpm(a, -1, -2, 0, 8, 0, 0));
        int price = Store.parsePrice(p.price);
        root.addView(Ui.tv(a, price > 0 ? Store.priceLabel(price) : "Free", 15, Ui.ACCENT2, true));
        if (!p.section.isEmpty()) root.addView(Ui.tv(a, Store.SEC_DEPT.equals(p.section) ? "🏛 Departmental Section" + (p.dept.isEmpty() ? "" : " · " + p.dept) + " — MCQ + Written exams" : Store.SEC_DAILY.equals(p.section) ? "🆓 Free Daily Model — always free, MCQ + Written exams" : Store.SEC_RECENT.equals(p.section) ? "🗂 Recent Held Question Bank · " + p.year + (p.author.isEmpty() ? "" : " · " + p.author) + " — add ONE MCQ exam inside (Starts = date held, Total marks, Duration)" : "📘 Non Departmental Section — MCQ exams only", 13, Ui.SUB, true), Ui.lpm(a, -1, -2, 0, 4, 0, 0));
        root.addView(Ui.tv(a, p.note.isEmpty() ? "No description yet." : p.note, 14, Ui.TEXT, false), Ui.lpm(a, -1, -2, 0, 8, 0, 0));
        action("✎ Edit name, price, cover, description", () -> a.dialogs.examPackage(p.id));
        action("🗑 Delete package", () -> a.dialogs.confirmDelPackage(p.id));
        head("Exams in this package");
        action("+ Add exam", () -> a.dialogs.exam(p.id, -1));
        if (p.exams.isEmpty()) root.addView(Ui.tv(a, "No exams yet.", 12.5f, Ui.SUB, false), Ui.lpm(a, -1, -2, 4, 8, 0, 0));
        for (int i = 0; i < p.exams.size(); i++) {
            final int k = i;
            Store.XExam x = p.exams.get(i);
            String st = x.st() == 0 ? "Live" : x.st() == 1 ? "Upcoming" : "Previous";
            String kind = "mcq".equals(x.type) ? "MCQ" : "written".equals(x.type) ? "Written" : "Link";
            final String xid = x.id;
            Runnable viewSubs = "link".equals(x.type) ? null : () -> a.openSubmissions(p.id, xid);
            row(x.title, kind + " · " + st + (x.when().isEmpty() ? "" : " · " + x.when()) + (x.free ? " · Free" : " · Paid"),
                viewSubs, () -> a.dialogs.duplicateExam(p.id, k),
                () -> a.dialogs.exam(p.id, k), () -> a.dialogs.confirmDelExam(p.id, k));
        }
    }

    /** Editor mirrors the course page: cover, title, price, then About / Materials / Instructors / Routine. */
    private void editor(final Store.Course c) {
        root.addView(Ui.btn(a, "‹ All courses", Ui.B_GHOST, v -> { editId = null; refresh(); }));
        android.widget.FrameLayout cover = new android.widget.FrameLayout(a);
        cover.addView(HomeCards.cover(a, c.title, c.image, PinkHomeScreen.PINK, PinkHomeScreen.CORAL), new android.widget.FrameLayout.LayoutParams(-1, -1));
        root.addView(cover, Ui.lpm(a, -1, (a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 24)) * 9 / 16, 0, 8, 0, 8));
        root.addView(Ui.tv(a, c.courseName.isEmpty() ? c.title : c.courseName, 20, Ui.TEXT, true));
        root.addView(Ui.tv(a, c.price > 0 ? Store.priceLabel(c.price) : "Free", 15, Ui.ACCENT2, true));
        LinearLayout tabs = new LinearLayout(a);
        String[] names = {"About", "Materials", "Instructors", "Routine"};
        for (int i = 0; i < 4; i++) { final int k = i; tabs.addView(chip(names[i], i == tab, () -> { tab = k; refresh(); }), weight()); }
        root.addView(tabs, Ui.lpm(a, -1, -2, 0, 12, 0, 12));
        if (tab == 0) {
            root.addView(Ui.tv(a, c.description.isEmpty() ? "No description yet." : c.description, 14, Ui.TEXT, false));
            action("✎ Edit title, price, cover, description", () -> a.dialogs.course(c.id));
            action("🗑 Delete course", () -> a.dialogs.confirmDelCourse(c.id));
        } else if (tab == 1) {
            action("+ Add lesson (video / note / quiz / live)", () -> LessonDialog.show(a, c, null, ""));
            for (final Map.Entry<String, List<Store.Video>> f : CourseDetailScreen.folders(c).entrySet()) {
                head("📁 " + f.getKey());
                for (final Store.Video v : f.getValue()) {
                    String sub = v.type.equals("live") ? "Live · " + CourseDetailScreen.when(v.at) : v.type.substring(0, 1).toUpperCase() + v.type.substring(1);
                    row(v.title, sub + (c.freeIds.contains(v.id) ? " · Free" : v.previewMin > 0 ? " · Preview " + v.previewMin + " min" : " · Locked"),
                        () -> LessonDialog.show(a, c, v, v.section), () -> LessonDialog.delete(a, c, v));
                }
                action("+ Add to " + f.getKey(), () -> LessonDialog.show(a, c, null, f.getValue().get(0).section));
            }
        } else if (tab == 2) {
            action("+ Add new teacher", () -> a.dialogs.resource(Store.R_TEACHER, null, ""));
            root.addView(Ui.tv(a, "Tap to select teachers for this course. None selected = all are shown.", 12, Ui.SUB, false));
            for (final Store.Resource r : Store.resources) {
                if (!Store.R_TEACHER.equals(r.type)) continue;
                action((c.instructorIds.contains(r.id) ? "☑ " : "☐ ") + r.title, () -> {
                    List<String> ids = new java.util.ArrayList<>(c.instructorIds);
                    if (!ids.remove(r.id)) ids.add(r.id);
                    save(c.id, "instructorIds", ids);
                });
            }
        } else {
            action("+ Add routine entry", () -> routineForm(c, -1));
            for (int i = 0; i < c.routine.size(); i++) {
                final int k = i;
                row(c.routine.get(i)[0], c.routine.get(i)[1], () -> routineForm(c, k), () -> {
                    List<String[]> l = new java.util.ArrayList<>(c.routine);
                    l.remove(k);
                    saveRoutine(c.id, l);
                });
            }
        }
    }

    private void routineForm(final Store.Course c, final int at) {
        final Ui.Modal m = new Ui.Modal(a, at < 0 ? "Add routine" : "Edit routine", "Class or exam schedule.");
        final Ui.Field t = Ui.field(a, "Title *", "e.g. Class 1: Ohm's Law", Ui.IN_TEXT);
        final Ui.Field w = Ui.field(a, "Date / time *", "e.g. Saturday 8:00 PM", Ui.IN_TEXT);
        if (at >= 0) { t.et.setText(c.routine.get(at)[0]); w.et.setText(c.routine.get(at)[1]); }
        m.add(t.root).add(w.root);
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            if (t.text().isEmpty() || w.text().isEmpty()) { a.toast("Please fill both fields"); return; }
            List<String[]> l = new java.util.ArrayList<>(c.routine);
            String[] e = {t.text(), w.text()};
            if (at < 0) l.add(e); else l.set(at, e);
            m.dismiss();
            saveRoutine(c.id, l);
        });
        m.show();
    }

    private void saveRoutine(String id, List<String[]> l) {
        List<Object> out = new java.util.ArrayList<>();
        for (String[] r : l) {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("title", r[0]);
            m.put("time", r[1]);
            out.add(m);
        }
        save(id, "routine", out);
    }

    private void save(final String id, String key, Object value) {
        final Map<String, Object> d = new java.util.LinkedHashMap<>();
        d.put(key, value);
        Store.async(() -> { Fs.update(id, d); return Boolean.TRUE; }, (Boolean ok, Exception e) -> {
            if (e != null) a.toast("Save failed"); else a.reload();
        });
    }

    /** Everything that is not a course. */
    private void other() {
        head("Other uploads");
        res(R.drawable.ic_h_bookopen, 0xFFEA7B2C, "Book Store", Store.R_BOOK, () -> a.openBooks(false));
        res(R.drawable.ic_h_book, 0xFF0E9F8E, "E-Book", Store.R_EBOOK, () -> a.openBooks(true));
        res(R.drawable.ic_h_qbank, 0xFF1D6FE0, "Question Bank", Store.R_QBANK, () -> a.openResources(Store.R_QBANK));
        res(R.drawable.ic_h_exam, 0xFF7C3AED, "Recent Questions", Store.R_RECENT, () -> a.openResources(Store.R_RECENT));
        res(R.drawable.ic_h_job, 0xFFDB2777, "Job Circular", Store.R_CIRCULAR, () -> a.openResources(Store.R_CIRCULAR));
        res(R.drawable.ic_m_blog, 0xFF17915A, "Blogs", Store.R_BLOG, () -> a.openResources(Store.R_BLOG));
        res(R.drawable.ic_m_link, 0xFF0E9F8E, "Important links", Store.R_LINK, () -> a.openResources(Store.R_LINK));
        head("Home banners");
        List<Map<String, Object>> ads = Dialogs.banners();
        item(R.drawable.ic_h_campaign, 0xFFE8622C, "Ads & offers", ads.size(), "+ Banner", () -> a.dialogs.banner(-1), null);
        for (int i = 0; i < ads.size(); i++) {
            final int k = i;
            Map<String, Object> m = ads.get(i);
            String off = Boolean.FALSE.equals(m.get("on")) ? "  (hidden)" : "";
            root.addView(Ui.btn(a, "Edit: " + (m.get("t") == null || String.valueOf(m.get("t")).trim().isEmpty() ? "Photo banner " + (k + 1) : m.get("t")) + off, Ui.B_GHOST, v -> a.dialogs.banner(k)),
                Ui.lpm(a, -1, -2, 0, 0, 0, 6));
        }

        head("Students & settings");
        item(R.drawable.ic_h_target, 0xFF7C3AED, "Premium members", Store.members.size(), "+ Member", () -> a.dialogs.member(null), a::openMembers);
        item(R.drawable.ic_h_faq, 0xFF2563EB, "Notifications", -1, null, null, a::openNotify);
        item(R.drawable.ic_m_chat, 0xFF17915A, "Feedback inbox", -1, null, null, a::openFeedbackInbox);
        item(R.drawable.ic_h_play, 0xFFDB2777, "Live class, exam & payment", -1, null, null, () -> a.dialogs.liveSettings());
        item(R.drawable.ic_m_shield, 0xFF0E7C86, "Server A / B control", -1, null, null, a::openServer);
    }

    private TextView chip(String s, boolean on, Runnable r) {
        TextView t = Ui.tv(a, s, 12.5f, on ? Ui.WHITE : Ui.TEXT, true);
        t.setGravity(android.view.Gravity.CENTER);
        t.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
        t.setBackground(on ? Ui.grad(a, PinkHomeScreen.PINK, PinkHomeScreen.CORAL, 14) : Ui.bg(a, Ui.BG, 14, 0x1A000000));
        t.setOnClickListener(v -> r.run());
        return t;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
        p.setMargins(Ui.dp(a, 2), 0, Ui.dp(a, 2), 0);
        return p;
    }

    private void action(String s, Runnable r) {
        root.addView(Ui.btn(a, s, Ui.B_OUTLINE, v -> r.run()), Ui.lpm(a, -1, -2, 0, 8, 0, 0));
    }

    private void row(String title, String sub, Runnable edit, Runnable del) { row(title, sub, null, edit, del); }

    /** {@code view} (optional): adds a 📥 button that opens the submissions. */
    private void row(String title, String sub, Runnable view, Runnable edit, Runnable del) { row(title, sub, view, null, edit, del); }

    /** {@code copy} (optional): adds a ⧉ button that duplicates the item. */
    private void row(String title, String sub, Runnable view, Runnable copy, Runnable edit, Runnable del) {
        LinearLayout r = Ui.card(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(Ui.tv(a, title, 14, Ui.TEXT, true));
        t.addView(Ui.tv(a, sub, 12, Ui.SUB, false));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (view != null) r.addView(Ui.smallBtn(a, "📥", Ui.GREEN, v -> view.run()), Ui.lpm(a, -2, -2, 0, 0, 6, 0));
        if (copy != null) r.addView(Ui.smallBtn(a, "⧉", Ui.ACCENT, v -> copy.run()), Ui.lpm(a, -2, -2, 0, 0, 6, 0));
        r.addView(Ui.smallBtn(a, "✎", Ui.ACCENT, v -> edit.run()));
        r.addView(Ui.smallBtn(a, "🗑", Ui.RED, v -> del.run()), Ui.lpm(a, -2, -2, 6, 0, 0, 0));
        root.addView(r, Ui.lpm(a, -1, -2, 0, 8, 0, 0));
    }

    private void head(String s) {
        root.addView(Ui.tv(a, s, 15, Ui.TEXT, true), Ui.lpm(a, -1, -2, 4, 10, 0, 8));
    }

    private void res(int icon, int color, String name, String type, Runnable open) {
        int n = 0;
        for (Store.Resource r : Store.resources) if (type.equals(r.type)) n++;
        item(icon, color, name, n, "+ Add", () -> a.dialogs.resource(type, null, ""), open);
    }

    /** Card: icon, name, item count, and a create button. Tapping the card opens the list. */
    private void item(int icon, int color, String name, int count, String add, Runnable create, Runnable open) {
        LinearLayout c = new LinearLayout(a);
        c.setGravity(android.view.Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
        c.setBackground(Ui.bg(a, Ui.BG, 16, 0x1A000000));
        c.addView(MenuIcon.box(a, icon, color), Ui.lpm(a, Ui.dp(a, 40), Ui.dp(a, 40), 0, 0, 12, 0));
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(Ui.tv(a, name, 14.5f, Ui.TEXT, true));
        if (count >= 0) t.addView(Ui.tv(a, count + (open == null ? " total" : " total · tap to manage"), 11.5f, Ui.SUB, false));
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (add != null) c.addView(Ui.smallBtn(a, add, Ui.ACCENT, v -> create.run()));
        else c.addView(Ui.tv(a, "›", 22, Ui.SUB, false));
        if (open != null) { Ui.pressFx(c); c.setOnClickListener(v -> open.run()); }
        root.addView(c, Ui.lpm(a, -1, -2, 0, 0, 0, 8));
    }
}
