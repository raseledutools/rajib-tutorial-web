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
    private LinearLayout root, header;
    private final ExamCards cards;
    private boolean dk;
    private int ink, muted, cardBg, cardLine, heading;
    private final Set<Integer> expanded = new HashSet<>();

    ExamScreen(NativeHomeActivity host) { a = host; cards = new ExamCards(host); }

    @Override
    View build() {
        dk = PinkHomeScreen.isDark(a);
        ink = dk ? 0xFFF6EAEE : 0xFF1F2430;
        muted = dk ? 0xFFB9A4AC : 0xFF6B7280;
        cardBg = dk ? 0xFF211A26 : 0xFFFFFFFF;
        cardLine = dk ? 0xFF33283A : 0xFFEDE9EE;
        heading = dk ? 0xFF8AB4FF : 0xFF2250C8;
        LinearLayout outer = new LinearLayout(a);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(dk ? 0xFF17121A : 0xFFFFFFFF);
        header = new LinearLayout(a);                       // title + the three buttons stay fixed while the page scrolls
        header.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 6));
        outer.addView(header, new LinearLayout.LayoutParams(MATCH, WRAP));
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 16), Ui.dp(a, 6), Ui.dp(a, 16), Ui.dp(a, 24));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));
        outer.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        render();
        return outer;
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
        header.removeAllViews();
        List<ExamData.Exam> all = ExamFilter.apply(ExamData.exams());

        // title row (fixed header)
        LinearLayout top = header;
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
        section(3, "Free exams", "🎟", 0xFF34D399, 0xFF059669, all, -1, (ExamFilter.active() ? "No exams match the filter." : "No free exams."));

        howTo();
        notices();
        packageStrip();
    }

    private void section(final int key, String name, String glyph, int c1, int c2, List<ExamData.Exam> all, int status, String emptyText) {
        List<ExamData.Exam> items = new java.util.ArrayList<>();
        for (ExamData.Exam e : all) if (status < 0 ? e.free : e.status == status) items.add(e);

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
            sa.setOnClickListener(v -> a.openExamList(key));      // key 0/1/2/3 = Live / Upcoming / Archive / Free tab
            head.addView(sa);
        }
        root.addView(head, Ui.lpm(a, MATCH, WRAP, 0, 22, 0, 10));

        if (items.isEmpty()) { root.addView(Ui.tv(a, emptyText, 13.5f, muted, false)); return; }
        int shown = Math.min(3, items.size());
        for (int i = 0; i < shown; i++) root.addView(cards.card(items.get(i)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
    }

    // ── How to take an exam / Routine & Notice / Subscription packages (bottom of the page) ──
    private LinearLayout sectionHead(String name, String glyph, int c1, int c2, final Runnable seeAll) {
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView ic = Ui.tv(a, glyph, 20, Ui.WHITE, false);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(grad(c1, c2, 14));
        head.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)));
        TextView t = Ui.tv(a, name, 21, heading, true);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(t, Ui.lpm(a, 0, WRAP, 12, 0, 8, 0));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1f;
        if (seeAll != null) {
            TextView sa = Ui.tv(a, "See all  ›", 14, ink, true);
            sa.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 8));
            sa.setOnClickListener(v -> seeAll.run());
            head.addView(sa);
        }
        return head;
    }

    private void howTo() {
        root.addView(sectionHead("How to take an exam", "💡", 0xFF2DD4BF, 0xFF0F766E, null), Ui.lpm(a, MATCH, WRAP, 0, 24, 0, 10));
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.bg(a, cardBg, 24, cardLine));
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 10));
        String[][] steps = {
            {"Pick a package / free exam", "Premium exams need a subscription; free exams are open to everyone."},
            {"Tap \"Start\"", "The timer starts and cannot be paused, so be ready before you start."},
            {"Answer and submit", "Pick the right option for MCQ; write your answers for the written part."},
            {"See result and leaderboard", "Score right after submitting; with a written part the result is published after checking."}
        };
        int[][] cc = {{0xFF22C55E, 0xFF15803D}, {0xFF38A0F0, 0xFF2563EB}, {0xFFFB923C, 0xFFEA580C}, {0xFFA78BFA, 0xFF6D5BD0}};
        for (int i = 0; i < steps.length; i++) {
            LinearLayout row = new LinearLayout(a);
            row.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
            TextView n = Ui.tv(a, String.valueOf(i + 1), 17, Ui.WHITE, true);
            n.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, cc[i]);
            g.setShape(GradientDrawable.OVAL);
            n.setBackground(g);
            row.addView(n, Ui.lpm(a, 46, 46, 0, 2, 14, 0));
            LinearLayout t = new LinearLayout(a);
            t.setOrientation(LinearLayout.VERTICAL);
            t.addView(Ui.tv(a, steps[i][0], 17, ink, true));
            TextView d = Ui.tv(a, steps[i][1], 14, muted, false);
            d.setLineSpacing(0, 1.15f);
            t.addView(d, Ui.lpm(a, MATCH, WRAP, 0, 2, 0, 0));
            row.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
            card.addView(row);
        }
        root.addView(card, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 0));
    }

    private void notices() {
        root.addView(sectionHead("Routine & Notice", "📢", 0xFF38A0F0, 0xFF2563EB, () -> a.openNoticeAll()), Ui.lpm(a, MATCH, WRAP, 0, 26, 0, 10));
        List<Object[]> items = new java.util.ArrayList<>();
        for (Store.Resource p : Store.xpkgs()) for (Store.XExam x : p.exams) {
            if (x.notice.trim().isEmpty()) continue;
            items.add(new Object[]{p, x, Long.valueOf(x.startAt > 0 ? x.startAt : p.at)});
        }
        java.util.Collections.sort(items, (o1, o2) -> Long.compare((Long) o2[2], (Long) o1[2]));
        if (items.isEmpty()) { root.addView(Ui.tv(a, "No routine or notice yet.", 13.5f, muted, false)); return; }
        for (int i = 0; i < Math.min(3, items.size()); i++) {
            final Store.Resource p = (Store.Resource) items.get(i)[0];
            final Store.XExam x = (Store.XExam) items.get(i)[1];
            long ts = (Long) items.get(i)[2];
            String raw = x.notice.trim();
            int nl = raw.indexOf('\n');
            String title = nl < 0 ? raw : raw.substring(0, nl).trim();

            LinearLayout card = new LinearLayout(a);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(Ui.bg(a, cardBg, 22, cardLine));
            card.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14));
            LinearLayout badge = new LinearLayout(a);
            badge.setOrientation(LinearLayout.VERTICAL);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(grad(0xFF22C55E, 0xFF15803D, 18));
            if (ts > 0) {
                java.util.Date dt = new java.util.Date(ts);
                badge.addView(Ui.tv(a, new java.text.SimpleDateFormat("d", java.util.Locale.ENGLISH).format(dt), 22, Ui.WHITE, true));
                badge.addView(Ui.tv(a, new java.text.SimpleDateFormat("MMM", java.util.Locale.ENGLISH).format(dt), 13, Ui.WHITE, true));
            } else {
                badge.addView(Ui.tv(a, "📢", 24, Ui.WHITE, false));
            }
            card.addView(badge, new LinearLayout.LayoutParams(Ui.dp(a, 66), Ui.dp(a, 66)));
            LinearLayout t = new LinearLayout(a);
            t.setOrientation(LinearLayout.VERTICAL);
            TextView tt = Ui.tv(a, title, 17, ink, true);
            tt.setMaxLines(2);
            tt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.addView(tt);
            t.addView(Ui.tv(a, "Routine", 14, 0xFF16A34A, true), Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 0));
            card.addView(t, Ui.lpm(a, 0, WRAP, 16, 0, 8, 0));
            ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1f;
            card.addView(Ui.tv(a, "›", 26, muted, false));
            Ui.pressFx(card);
            card.setOnClickListener(v -> a.openNotice(p.id, x.id));
            root.addView(card, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        }
    }

    private void packageStrip() {
        final List<ExamData.Pkg> pk = ExamData.packages();
        root.addView(sectionHead("Subscription packages", "🏅", 0xFFFB923C, 0xFFEA580C, () -> a.openPackages()), Ui.lpm(a, MATCH, WRAP, 0, 26, 0, 6));
        root.addView(Ui.tv(a, "Full access to live exams", 14, muted, false), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        if (pk.isEmpty()) { root.addView(Ui.tv(a, "No packages yet.", 13.5f, muted, false)); return; }
        int[][] th = {{0xFF38A0F0, 0xFF1D4ED8}, {0xFFFBBF24, 0xFFEA580C}, {0xFF34D399, 0xFF059669}, {0xFFA78BFA, 0xFF6D5BD0}};
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(a);
        hs.addView(row, new android.widget.HorizontalScrollView.LayoutParams(WRAP, WRAP));
        for (int i = 0; i < Math.min(6, pk.size()); i++) {
            final ExamData.Pkg p = pk.get(i);
            final Store.Resource r = Store.findResource(p.id);
            int[] c = th[i % th.length];
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.bg(a, cardBg, 24, cardLine));

            LinearLayout top = new LinearLayout(a);
            top.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable tg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, c);
            float rr = Ui.dp(a, 24);
            tg.setCornerRadii(new float[]{rr, rr, rr, rr, 0, 0, 0, 0});
            top.setBackground(tg);
            top.setPadding(Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 16));
            TextView nm = Ui.tv(a, p.title.toUpperCase(java.util.Locale.ROOT), 19, Ui.WHITE, true);
            nm.setMaxLines(2);
            nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            top.addView(nm);
            LinearLayout pr = new LinearLayout(a);
            pr.setGravity(Gravity.BOTTOM);
            int orig = r == null ? 0 : Store.parsePrice(r.orig);
            pr.addView(Ui.tv(a, p.price > 0 ? Store.priceLabel(p.price) : "Free", 32, Ui.WHITE, true));
            if (orig > p.price && p.price > 0) {
                TextView o = Ui.tv(a, Store.priceLabel(orig), 15, 0xCCFFFFFF, false);
                o.setPaintFlags(o.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
                pr.addView(o, Ui.lpm(a, WRAP, WRAP, 8, 0, 0, 4));
            }
            View sp = new View(a);
            pr.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
            pr.addView(Ui.tv(a, "/ " + p.examCount + " exam" + (p.examCount == 1 ? "" : "s"), 14.5f, Ui.WHITE, true), Ui.lpm(a, WRAP, WRAP, 6, 0, 0, 4));
            top.addView(pr, Ui.lpm(a, MATCH, WRAP, 0, 12, 0, 0));
            card.addView(top, new LinearLayout.LayoutParams(MATCH, WRAP));

            LinearLayout body = new LinearLayout(a);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 18));
            body.addView(Ui.tv(a, "Selected exams", 16, ink, true));
            String[] pts = {"Access to the exams in this package", "Detailed results and answer explanations"};
            for (String pt : pts) {
                LinearLayout cr = new LinearLayout(a);
                cr.setGravity(Gravity.CENTER_VERTICAL);
                TextView ck = Ui.tv(a, "✓", 13, Ui.WHITE, true);
                ck.setGravity(Gravity.CENTER);
                ck.setBackground(Ui.circle(0xFF16A34A));
                cr.addView(ck, new LinearLayout.LayoutParams(Ui.dp(a, 24), Ui.dp(a, 24)));
                cr.addView(Ui.tv(a, pt, 14.5f, ink, false), Ui.lpm(a, 0, WRAP, 12, 0, 0, 0));
                ((LinearLayout.LayoutParams) cr.getChildAt(1).getLayoutParams()).weight = 1f;
                body.addView(cr, Ui.lpm(a, MATCH, WRAP, 0, 12, 0, 0));
            }
            View fill = new View(a);
            body.addView(fill, new LinearLayout.LayoutParams(MATCH, 0, 1f));
            final boolean owned = r != null && Store.ownsPackage(r);
            TextView buy = Ui.tv(a, owned ? "Open" : p.price > 0 ? "Buy now" : "Open", 17, Ui.WHITE, true);
            buy.setGravity(Gravity.CENTER);
            buy.setBackground(grad(c[0], c[1], 24));
            buy.setPadding(0, Ui.dp(a, 15), 0, Ui.dp(a, 15));
            Ui.pressFx(buy);
            buy.setOnClickListener(v -> { if (!owned && p.price > 0 && r != null) a.dialogs.payPackage(r); else a.openPackage(p.id); });
            body.addView(buy, Ui.lpm(a, MATCH, WRAP, 0, 18, 0, 0));
            card.addView(body, new LinearLayout.LayoutParams(MATCH, 0, 1f));

            Ui.pressFx(card);
            card.setOnClickListener(v -> a.openPackage(p.id));
            row.addView(card, Ui.lpm(a, Ui.dp(a, 280), MATCH, 0, 0, 14, 0));
        }
        root.addView(hs, new LinearLayout.LayoutParams(MATCH, WRAP));
    }
}
