package com.rajibtutorial;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Live Exam → "Recent Held Question Bank".
 * year == "" : the year buttons (2026 / 2025 / 2024 …).  year == "2026" : the long list of question papers held that year
 * (post name, organization, questions, marks, date). Tapping one opens {@link RecentQbDetailScreen} (Practice / Exam / Read).
 * Each paper is an exam package of section {@link Store#SEC_RECENT} holding one MCQ exam, so the admin panel needs no new storage.
 */
final class RecentQbScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final int[][] THEMES = {
        {0xFF0EA5B0, 0xFF1D4ED8}, {0xFF6D5BD0, 0xFFE11D74}, {0xFF059669, 0xFF0B4F4A},
        {0xFFF59E0B, 0xFFEA580C}, {0xFF2563EB, 0xFF4C1D95},
    };

    private final NativeHomeActivity a;
    private final String year;

    RecentQbScreen(NativeHomeActivity host, String year) { a = host; this.year = year == null ? "" : year; }

    // ── data helpers (shared with the detail screen) ──
    static List<Store.Resource> entries() {
        List<Store.Resource> out = new ArrayList<>();
        for (Store.Resource r : Store.xpkgs()) if (Store.SEC_RECENT.equals(r.section)) out.add(r);
        return out;
    }

    /** The MCQ exam that holds the questions of one paper (null when the admin has not added it yet). */
    static Store.XExam examOf(Store.Resource r) {
        for (Store.XExam x : r.exams) if ("mcq".equals(x.type)) return x;
        return null;
    }

    static long heldAt(Store.Resource r) {
        Store.XExam x = examOf(r);
        return x != null && x.startAt > 0 ? x.startAt : r.at;
    }

    static String yearOf(Store.Resource r) {
        if (r.year != null && !r.year.trim().isEmpty()) return r.year.trim();
        long t = heldAt(r);
        if (t <= 0) return "";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return String.valueOf(c.get(Calendar.YEAR));
    }

    static String heldText(Store.Resource r) {
        Store.XExam x = examOf(r);
        if (x != null && x.startAt > 0) return new java.text.SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(new java.util.Date(x.startAt));
        if (x != null && !x.time.isEmpty()) return x.time;
        return "";
    }

    @Override
    View build() {
        boolean dk = PinkHomeScreen.isDark(a);
        int ink = dk ? 0xFFF6EAEE : 0xFF1F2430, muted = dk ? 0xFFB9A4AC : 0xFF6B7280;
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(dk ? 0xFF17121A : 0xFFFFFFFF);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 28));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.tv(a, "‹", 28, ink, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(Ui.circle(dk ? 0xFF1E3A32 : 0xFFE6F2EE));
        back.setOnClickListener(v -> a.onBackPressed());
        head.addView(back, new LinearLayout.LayoutParams(Ui.dp(a, 46), Ui.dp(a, 46)));
        LinearLayout ht = new LinearLayout(a);
        ht.setOrientation(LinearLayout.VERTICAL);
        ht.addView(Ui.tv(a, year.isEmpty() ? "Recent Held Question Bank" : year + " সালের কোশ্চেন", 21, ink, true));
        ht.addView(Ui.tv(a, year.isEmpty() ? "Pick a year" : "Pick a question paper", 12.5f, muted, false));
        head.addView(ht, Ui.lpm(a, WRAP, WRAP, 14, 0, 0, 0));
        root.addView(head, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 16));

        if (Store.adminIn) root.addView(AdminEdit.addBtn(a, "+ New question paper", () -> a.dialogs.recentPaper(null)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));
        List<Store.Resource> all = entries();
        if (year.isEmpty()) years(root, all, ink, muted);
        else list(root, all, dk, ink, muted);
        return sv;
    }

    private void years(LinearLayout root, List<Store.Resource> all, int ink, int muted) {
        TreeSet<String> ys = new TreeSet<>(Collections.reverseOrder());
        int now = Calendar.getInstance().get(Calendar.YEAR);
        for (int i = 0; i < 3; i++) ys.add(String.valueOf(now - i));
        for (Store.Resource r : all) { String y = yearOf(r); if (!y.isEmpty()) ys.add(y); }
        int i = 0;
        for (final String y : ys) {
            int n = 0;
            for (Store.Resource r : all) if (y.equals(yearOf(r))) n++;
            int[] t = THEMES[i % THEMES.length];
            i++;
            LinearLayout card = new LinearLayout(a);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(Ui.grad(a, t[0], t[1], 22));
            card.setPadding(Ui.dp(a, 18), Ui.dp(a, 20), Ui.dp(a, 18), Ui.dp(a, 20));
            card.addView(Ui.tv(a, "🗂", 30, Ui.WHITE, false));
            LinearLayout mid = new LinearLayout(a);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.addView(Ui.tv(a, y + " সালের কোশ্চেন", 20, Ui.WHITE, true));
            mid.addView(Ui.tv(a, n == 0 ? "No question paper yet" : n + " টি প্রশ্নপত্র", 13, 0xDDFFFFFF, true), Ui.lpm(a, WRAP, WRAP, 0, 2, 0, 0));
            card.addView(mid, Ui.lpm(a, 0, WRAP, 14, 0, 8, 0));
            ((LinearLayout.LayoutParams) mid.getLayoutParams()).weight = 1f;
            card.addView(Ui.tv(a, "›", 28, Ui.WHITE, true));
            Ui.pressFx(card);
            card.setOnClickListener(v -> a.openRecentQb(y));
            root.addView(card, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        }
    }

    private void list(LinearLayout root, List<Store.Resource> all, boolean dk, int ink, int muted) {
        List<Store.Resource> items = new ArrayList<>();
        for (Store.Resource r : all) if (year.equals(yearOf(r))) items.add(r);
        Collections.sort(items, new Comparator<Store.Resource>() {
            @Override public int compare(Store.Resource x, Store.Resource y) { return Long.compare(heldAt(y), heldAt(x)); }
        });
        if (items.isEmpty()) {
            root.addView(Ui.tv(a, year + " সালের কোনো প্রশ্নপত্র এখনো যোগ করা হয়নি।", 14, muted, false), Ui.lpm(a, MATCH, WRAP, 4, 20, 0, 0));
            return;
        }
        root.addView(Ui.tv(a, items.size() + " question paper" + (items.size() == 1 ? "" : "s"), 13, muted, true), Ui.lpm(a, MATCH, WRAP, 2, 0, 0, 8));
        for (final Store.Resource r : items) root.addView(paper(r, dk, ink, muted), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
    }

    private TextView chip(String text, int fg, int bgc) {
        TextView t = Ui.tv(a, text, 11.5f, fg, true);
        t.setPadding(Ui.dp(a, 10), Ui.dp(a, 5), Ui.dp(a, 10), Ui.dp(a, 5));
        t.setBackground(Ui.bg(a, bgc, 20, 0));
        return t;
    }

    private View paper(final Store.Resource r, boolean dk, int ink, int muted) {
        Store.XExam x = examOf(r);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.bg(a, dk ? 0xFF211A26 : 0xFFFFFFFF, 20, dk ? 0xFF33283A : 0xFFEDE9EE));
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
        card.setElevation(Ui.dp(a, dk ? 0 : 2));
        card.addView(Ui.tv(a, r.title, 17, ink, true));
        if (!r.author.isEmpty()) card.addView(Ui.tv(a, "🏢  " + r.author, 13.5f, muted, false), Ui.lpm(a, MATCH, WRAP, 0, 3, 0, 0));
        LinearLayout meta = new LinearLayout(a);
        int soft = dk ? 0x22FFFFFF : 0xFFF4F4F7;
        if (x != null) {
            if (x.questions > 0) meta.addView(chip("❓ " + x.questions + " Q", muted, soft), Ui.lpm(a, WRAP, WRAP, 0, 0, 6, 0));
            int marks = x.total > 0 ? x.total : x.questions;
            if (marks > 0) meta.addView(chip("🏅 " + marks + " marks", muted, soft), Ui.lpm(a, WRAP, WRAP, 0, 0, 6, 0));
            if (x.minutes > 0) meta.addView(chip("⏱ " + x.minutes + " min", muted, soft), Ui.lpm(a, WRAP, WRAP, 0, 0, 6, 0));
        }
        String held = heldText(r);
        if (!held.isEmpty()) meta.addView(chip("🗓 " + held, 0xFF1D4ED8, dk ? 0x333B82F6 : 0xFFE0E7FF), Ui.lpm(a, WRAP, WRAP, 0, 0, 6, 0));
        if (meta.getChildCount() > 0) {
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(meta);
            card.addView(hs, Ui.lpm(a, MATCH, WRAP, 0, 10, 0, 0));
        }
        if (x == null) card.addView(Ui.tv(a, "Questions not added yet", 12.5f, 0xFFB45309, true), Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        Ui.pressFx(card);
        card.setOnClickListener(v -> {
            if (examOf(r) == null) { a.toast("Questions not added yet"); return; }
            a.openRecentQbDetail(r.id);
        });
        return AdminEdit.wrap(a, card, () -> a.dialogs.recentPaper(r.id), () -> a.dialogs.confirmDelPackage(r.id));
    }
}
