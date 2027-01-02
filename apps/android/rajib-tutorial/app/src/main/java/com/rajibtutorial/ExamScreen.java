package com.rajibtutorial;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Live Exam tab: banner, packages strip, four counters, Live / Upcoming / Previous exam cards. */
final class ExamScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final NativeHomeActivity a;
    private LinearLayout root;
    private boolean dk;
    private int ink, muted, cardBg, cardLine, heading;
    private final Set<Integer> expanded = new HashSet<>();

    ExamScreen(NativeHomeActivity host) { a = host; }

    @Override
    View build() {
        dk = PinkHomeScreen.isDark(a);
        ink = dk ? 0xFFF6EAEE : 0xFF1F2430;
        muted = dk ? 0xFFB9A4AC : 0xFF6B7280;
        cardBg = dk ? 0xFF211A26 : 0xFFFFFFFF;
        cardLine = dk ? 0xFF33283A : 0xFFEDE9EE;
        heading = dk ? 0xFF8AB4FF : 0xFF2250C8;
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(dk ? 0xFF17121A : 0xFFFFFFFF);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 24));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));
        render();
        return sv;
    }

    @Override
    void refresh() { if (root != null) render(); }

    // ── helpers ──
    private GradientDrawable grad(int c1, int c2, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        g.setCornerRadius(Ui.dp(a, radiusDp));
        return g;
    }

    private ImageView icon(int res, int tint) {
        ImageView i = new ImageView(a);
        i.setImageResource(res);
        i.setColorFilter(tint);
        return i;
    }

    private TextView chip(String text, int fg, int bgc) {
        TextView t = Ui.tv(a, text, 11.5f, fg, true);
        t.setPadding(Ui.dp(a, 11), Ui.dp(a, 5), Ui.dp(a, 11), Ui.dp(a, 5));
        t.setBackground(Ui.bg(a, bgc, 20, 0));
        return t;
    }

    private LinearLayout.LayoutParams sectionLp(int l, int r) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1f);
        p.setMargins(Ui.dp(a, l), 0, Ui.dp(a, r), 0);
        return p;
    }

    private View sectionBtn(String glyph, String line1, String line2, int c1, int c2, final String section) {
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(grad(c1, c2, 20));
        b.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14));
        b.addView(Ui.tv(a, glyph, 26, Ui.WHITE, false));
        b.addView(Ui.tv(a, line1, 15, Ui.WHITE, true), Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 0));
        b.addView(Ui.tv(a, line2, 12.5f, 0xCCFFFFFF, true));
        Ui.pressFx(b);
        b.setOnClickListener(v -> a.openSection(section));
        return b;
    }

    private View wideBtn(String glyph, String line1, String line2, int c1, int c2, View.OnClickListener l) {
        LinearLayout b = new LinearLayout(a);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(grad(c1, c2, 20));
        b.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16));
        b.addView(Ui.tv(a, glyph, 28, Ui.WHITE, false));
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(Ui.tv(a, line1, 16, Ui.WHITE, true));
        t.addView(Ui.tv(a, line2, 12.5f, 0xCCFFFFFF, true), Ui.lpm(a, MATCH, WRAP, 0, 2, 0, 0));
        b.addView(t, Ui.lpm(a, 0, WRAP, 14, 0, 8, 0));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1f;
        b.addView(Ui.tv(a, "›", 26, Ui.WHITE, true));
        Ui.pressFx(b);
        b.setOnClickListener(l);
        return b;
    }

    // ── screen ──
    private void render() {
        root.removeAllViews();
        List<ExamData.Exam> all = ExamFilter.apply(ExamData.exams());

        // title row
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.tv(a, "Live Exam", 22, ink, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        String[] glyphs = {"⚙", "📢", "🏆"};
        for (int gi = 0; gi < glyphs.length; gi++) {
            final int which = gi;
            TextView t = Ui.tv(a, glyphs[gi], 20, muted, false);
            t.setAlpha(which == 2 ? 0.45f : 0.9f);
            t.setGravity(Gravity.CENTER);
            if (which == 0 && ExamFilter.active()) t.setBackground(Ui.circle(dk ? 0x33FFFFFF : 0xFFD7EFEA));   // filter is on
            Ui.pressFx(t);
            t.setOnClickListener(v -> {
                if (which == 0) ExamFilter.show(a, dk, this::render);
                else if (which == 1) a.openNoticeAll();
                else a.toast("Coming soon");
            });
            top.addView(t, new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40)));
        }
        root.addView(top, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));

        View adminBar = AdminEdit.toolbar(a, "edit anything right here",
            new String[]{"+ Package", "+ Question paper", "⚙ Live settings"},
            new Runnable[]{() -> a.dialogs.examPackage(null), () -> a.dialogs.recentPaper(null), () -> a.dialogs.liveSettings()});
        if (adminBar != null) root.addView(adminBar, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        if (ExamFilter.active()) {
            LinearLayout fb = new LinearLayout(a);
            fb.setGravity(Gravity.CENTER_VERTICAL);
            fb.setBackground(Ui.bg(a, dk ? 0x2234D399 : 0xFFE3F4EF, 16, 0));
            fb.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10));
            fb.addView(Ui.tv(a, "Filter is on — " + all.size() + " exam" + (all.size() == 1 ? "" : "s") + " match", 13.5f, ink, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
            TextView x = Ui.tv(a, "Clear  ✕", 13, 0xFF145A4E, true);
            x.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
            x.setOnClickListener(v -> { ExamFilter.clear(); render(); });
            fb.addView(x);
            root.addView(fb, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        }

        // exam sections (top of the page, where the big banner used to be)
        LinearLayout secs = new LinearLayout(a);
        secs.addView(sectionBtn("🏛", "Departmental", "Section", 0xFF6D5BD0, 0xFF2563EB, Store.SEC_DEPT), sectionLp(0, 6));
        secs.addView(sectionBtn("📘", "Non Departmental", "Section", 0xFF059669, 0xFF0B4F4A, Store.SEC_NONDEPT), sectionLp(6, 0));
        root.addView(secs, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        // Recent Held Question Bank: year-wise past questions (Practice / Exam / Read)
        View recent = wideBtn("🗂", "Recent Held Question Bank", "2026 · 2025 · 2024 — past exam questions, practice & read", 0xFF0EA5B0, 0xFF1D4ED8, v -> a.openRecentQb(""));
        root.addView(recent, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        View daily = sectionBtn("🆓", "Free Daily Model", "Practice a free model test every day", 0xFFF59E0B, 0xFFE11D74, Store.SEC_DAILY);
        root.addView(daily, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        // packages strip
        LinearLayout pk = new LinearLayout(a);
        pk.setGravity(Gravity.CENTER_VERTICAL);
        pk.setBackground(grad(0xFFF59E0B, 0xFFEA580C, 22));
        pk.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14));
        TextView medal = Ui.tv(a, "🏅", 26, Ui.WHITE, false);
        medal.setGravity(Gravity.CENTER);
        medal.setBackground(Ui.bg(a, 0x33FFFFFF, 16, 0));
        pk.addView(medal, new LinearLayout.LayoutParams(Ui.dp(a, 58), Ui.dp(a, 58)));
        TextView pt = Ui.tv(a, "Get a package to unlock more exams", 15, Ui.WHITE, true);
        pt.setMaxLines(2);
        pk.addView(pt, Ui.lpm(a, 0, WRAP, 12, 0, 10, 0));
        ((LinearLayout.LayoutParams) pt.getLayoutParams()).weight = 1f;
        TextView see = Ui.tv(a, "See packages  →", 13.5f, 0xFF1F2430, true);
        see.setBackground(Ui.bg(a, Ui.WHITE, 24, 0));
        see.setPadding(Ui.dp(a, 14), Ui.dp(a, 11), Ui.dp(a, 14), Ui.dp(a, 11));
        see.setOnClickListener(v -> a.openPackages());
        pk.addView(see, new LinearLayout.LayoutParams(WRAP, WRAP));
        root.addView(pk, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        if (Store.sessionMobile == null && !Store.adminIn) {
            LinearLayout login = new LinearLayout(a);
            login.setGravity(Gravity.CENTER_VERTICAL);
            login.setBackground(grad(0xFFD97757, 0xFFF2A97A, 18));
            login.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));
            login.addView(Ui.tv(a, "🔒  Log in to take part in exams.", 13.5f, Ui.WHITE, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
            TextView b = Ui.tv(a, "Log in →", 13, PinkHomeScreen.PINK, true);
            b.setBackground(Ui.bg(a, Ui.WHITE, 20, 0));
            b.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
            b.setOnClickListener(v -> a.dialogs.memberLogin());
            login.addView(b);
            root.addView(login, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        }

        // four counters
        int[][] tc = {{0xFFF472B6, 0xFFE11D74}, {0xFF38BDF8, 0xFF2563EB}, {0xFFA78BFA, 0xFF6D5BD0}, {0xFF34D399, 0xFF059669}};
        int[] nums = {ExamData.count(all, ExamData.LIVE), ExamData.count(all, ExamData.UPCOMING),
            ExamData.count(all, ExamData.PREVIOUS), ExamData.countFree(all)};
        String[] names = {"Live", "Upcoming", "Previous", "Free (open)"};
        LinearLayout counts = new LinearLayout(a);
        for (int i = 0; i < 4; i++) {
            LinearLayout t = new LinearLayout(a);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER);
            t.setBackground(grad(tc[i][0], tc[i][1], 18));
            TextView n = Ui.tv(a, String.valueOf(nums[i]), 26, Ui.WHITE, true);
            n.setGravity(Gravity.CENTER);
            TextView l = Ui.tv(a, names[i], 11.5f, Ui.WHITE, true);
            l.setGravity(Gravity.CENTER);
            l.setMaxLines(1);
            t.addView(n);
            t.addView(l);
            final int tabNo = i;
            Ui.pressFx(t);
            t.setOnClickListener(v -> a.openExamList(tabNo));     // counters: Live / Upcoming / Previous / Free
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(a, 80), 1f);
            p.setMargins(Ui.dp(a, 3), 0, Ui.dp(a, 3), 0);
            counts.addView(t, p);
        }
        root.addView(counts, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 6));

        section(0, "Live exams", "📡", 0xFFF472B6, 0xFFE11D74, all, ExamData.LIVE, (ExamFilter.active() ? "No exams match the filter." : "No exams right now."));
        section(1, "Upcoming exams", "🗓", 0xFF38BDF8, 0xFF2563EB, all, ExamData.UPCOMING, (ExamFilter.active() ? "No exams match the filter." : "No upcoming exams."));
        section(2, "Previous exams", "🕘", 0xFFA78BFA, 0xFF6D5BD0, all, ExamData.PREVIOUS, (ExamFilter.active() ? "No exams match the filter." : "No previous exams."));
    }

    private void section(final int key, String name, String glyph, int c1, int c2, List<ExamData.Exam> all, int status, String emptyText) {
        List<ExamData.Exam> items = new java.util.ArrayList<>();
        for (ExamData.Exam e : all) if (e.status == status) items.add(e);

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView ic = Ui.tv(a, glyph, 20, Ui.WHITE, false);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(grad(c1, c2, 14));
        head.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)));
        head.addView(Ui.tv(a, name, 21, heading, true), Ui.lpm(a, 0, WRAP, 12, 0, 0, 0));
        ((LinearLayout.LayoutParams) head.getChildAt(1).getLayoutParams()).weight = 1f;
        if (!items.isEmpty()) {
            TextView sa = Ui.tv(a, "See all  ›", 14, ink, true);
            sa.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 8));
            sa.setOnClickListener(v -> a.openExamList(key));      // key 0/1/2 = Live / Upcoming / Archive tab
            head.addView(sa);
        }
        root.addView(head, Ui.lpm(a, MATCH, WRAP, 0, 22, 0, 10));

        if (items.isEmpty()) { root.addView(Ui.tv(a, emptyText, 13.5f, muted, false)); return; }
        int shown = Math.min(3, items.size());
        for (int i = 0; i < shown; i++) root.addView(examCard(items.get(i)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
    }

    private View examCard(final ExamData.Exam e) {
        LinearLayout card = new LinearLayout(a);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.bg(a, cardBg, 22, cardLine));
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16));
        card.setElevation(Ui.dp(a, dk ? 0 : 2));

        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout chips = new LinearLayout(a);
        if (e.status == ExamData.LIVE) chips.addView(chip("●  LIVE", 0xFFE11D48, dk ? 0x33E11D48 : 0xFFFFE4E8), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        else if (e.status == ExamData.UPCOMING) chips.addView(chip("UPCOMING", 0xFFB45309, dk ? 0x33F59E0B : 0xFFFEF3C7), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        else chips.addView(chip("ENDED", muted, dk ? 0x33FFFFFF : 0xFFF1F1F4), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        if (!e.pkgId.isEmpty()) {
            String kind = "mcq".equals(e.type) ? "MCQ" : "written".equals(e.type) ? "Written" : "Link";
            chips.addView(chip(kind, 0xFF7C3AED, dk ? 0x33A855F7 : 0xFFF3E8FF), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        }
        if (e.free) chips.addView(chip("Free", 0xFF15803D, dk ? 0x3322C55E : 0xFFDCFCE7), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        else chips.addView(chip("🔒 Paid", 0xFFB45309, dk ? 0x33F59E0B : 0xFFFEF3C7), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        if (!e.category.isEmpty()) chips.addView(chip(e.category, 0xFF1D4ED8, dk ? 0x333B82F6 : 0xFFE0E7FF), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        left.addView(chips);
        left.addView(Ui.tv(a, e.title, 19, ink, true), Ui.lpm(a, MATCH, WRAP, 0, 12, 0, 0));
        if (!e.subtitle.isEmpty()) left.addView(Ui.tv(a, e.subtitle, 14, muted, false), Ui.lpm(a, MATCH, WRAP, 0, 2, 0, 0));
        LinearLayout meta = new LinearLayout(a);
        if (!e.time.isEmpty()) meta.addView(chip("🕒  " + e.time, muted, dk ? 0x22FFFFFF : 0xFFF4F4F7), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        if (e.minutes > 0) meta.addView(chip("⏱  " + e.minutes + " min", muted, dk ? 0x22FFFFFF : 0xFFF4F4F7), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        if (e.questions > 0) meta.addView(chip("❓  " + e.questions + " Q", muted, dk ? 0x22FFFFFF : 0xFFF4F4F7), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        if (meta.getChildCount() > 0) left.addView(meta, Ui.lpm(a, MATCH, WRAP, 0, 12, 0, 0));
        card.addView(left, new LinearLayout.LayoutParams(0, WRAP, 1f));

        ImageView go = icon(R.drawable.ic_h_exam, Ui.WHITE);
        go.setPadding(Ui.dp(a, 15), Ui.dp(a, 15), Ui.dp(a, 15), Ui.dp(a, 15));
        go.setBackground(e.status == ExamData.LIVE ? grad(0xFF22C55E, 0xFF15803D, 18) : e.status == ExamData.UPCOMING ? grad(0xFF38BDF8, 0xFF2563EB, 18) : grad(0xFF9CA3AF, 0xFF6B7280, 18));
        card.addView(go, Ui.lpm(a, 56, 56, 12, 0, 0, 0));

        card.setOnClickListener(v -> {
            if (!e.pkgId.isEmpty()) { a.openExamDetail(e.pkgId, e.id); return; }
            if (e.url.isEmpty()) { a.toast("Exam link not set yet"); return; }
            try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(e.url))); }
            catch (Exception ex) { a.toast("Could not open the link"); }
        });
        return AdminEdit.wrap(a, card, () -> adminExam(e, false), () -> adminExam(e, true));
    }

    /** Admin: edit / delete the exam behind a card (link exams live in the Live settings). */
    private void adminExam(ExamData.Exam e, boolean delete) {
        int i = e.pkgId.isEmpty() ? -1 : AdminEdit.examIdx(e.pkgId, e.id);
        if (i < 0) { a.dialogs.liveSettings(); return; }
        if (delete) a.dialogs.confirmDelExam(e.pkgId, i);
        else a.dialogs.exam(e.pkgId, i);
    }
}
