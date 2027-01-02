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

import java.util.ArrayList;
import java.util.List;

/** "See all" page of the Live Exam tab: dark green header, Live / Upcoming / Archive / Free tabs, full exam cards. */
final class ExamListScreen extends Screen {
    static final int T_LIVE = 0, T_UPCOMING = 1, T_ARCHIVE = 2, T_FREE = 3;
    static int lastTab = 0;

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final String[] TABS = {"Live", "Upcoming", "Archive", "Free"};

    private final NativeHomeActivity a;
    private int tab;
    private LinearLayout page;

    ExamListScreen(NativeHomeActivity host, int tab) {
        a = host;
        this.tab = Math.max(0, Math.min(3, tab));
        lastTab = this.tab;
    }

    @Override
    View build() {
        page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF062A21, 0xFF0A5A42, 0xFF0C7352});
        page.setBackground(g);
        render();
        return page;
    }

    @Override
    void refresh() { if (page != null) render(); }

    // ── helpers ──
    private GradientDrawable grad(int c1, int c2, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        g.setCornerRadius(Ui.dp(a, radiusDp));
        return g;
    }

    private TextView chip(String text, int fg, int bgc) {
        TextView t = Ui.tv(a, text, 12, fg, true);
        t.setPadding(Ui.dp(a, 11), Ui.dp(a, 6), Ui.dp(a, 11), Ui.dp(a, 6));
        t.setBackground(Ui.bg(a, bgc, 20, 0));
        t.setSingleLine(true);
        return t;
    }

    private TextView circleBtn(String glyph, boolean on, View.OnClickListener l) {
        TextView t = Ui.tv(a, glyph, 19, Ui.WHITE, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.circle(on ? 0x66FFFFFF : 0x26FFFFFF));
        Ui.pressFx(t);
        t.setOnClickListener(l);
        return t;
    }

    private void switchTab(int t) { tab = t; lastTab = t; render(); }

    // ── screen ──
    private void render() {
        page.removeAllViews();

        // header
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 6));
        head.addView(circleBtn("‹", false, v -> a.onBackPressed()), new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)));
        TextView title = Ui.tv(a, "Live Exam", 20, Ui.WHITE, true);
        title.setMaxLines(2);
        head.addView(title, Ui.lpm(a, 0, WRAP, 12, 0, 6, 0));
        ((LinearLayout.LayoutParams) title.getLayoutParams()).weight = 1f;
        String[] glyphs = {"⚙", "📢", "🗓", "🏆"};
        for (int i = 0; i < glyphs.length; i++) {
            final int which = i;
            TextView b = circleBtn(glyphs[i], which == 0 && ExamFilter.active(), v -> {
                if (which == 0) ExamFilter.show(a, PinkHomeScreen.isDark(a), this::render);
                else if (which == 1) a.openNoticeAll();
                else if (which == 2) switchTab(T_UPCOMING);
                else a.toast("Coming soon");
            });
            head.addView(b, Ui.lpm(a, 44, 44, 8, 0, 0, 0));
        }
        page.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

        // tabs
        LinearLayout tabs = new LinearLayout(a);
        tabs.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 8));
        for (int i = 0; i < TABS.length; i++) {
            final int k = i;
            TextView t = Ui.tv(a, TABS[i], 15, Ui.WHITE, k == tab);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setPadding(Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10));
            if (k == tab) t.setBackground(Ui.bg(a, 0xFF1FA84F, 24, 0));
            else t.setAlpha(0.9f);
            Ui.pressFx(t);
            t.setOnClickListener(v -> { if (k != tab) switchTab(k); });
            tabs.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
        }
        page.addView(tabs, new LinearLayout.LayoutParams(MATCH, WRAP));

        // exams of this tab
        List<ExamData.Exam> all = ExamFilter.apply(ExamData.exams());
        List<ExamData.Exam> items = new ArrayList<>();
        for (ExamData.Exam e : all) {
            boolean in = tab == T_LIVE ? e.status == ExamData.LIVE
                : tab == T_UPCOMING ? e.status == ExamData.UPCOMING
                : tab == T_ARCHIVE ? e.status == ExamData.PREVIOUS : e.free;
            if (in) items.add(e);
        }

        if (ExamFilter.active()) {
            LinearLayout fb = new LinearLayout(a);
            fb.setGravity(Gravity.CENTER_VERTICAL);
            fb.setBackground(Ui.bg(a, 0x26FFFFFF, 16, 0));
            fb.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
            fb.addView(Ui.tv(a, "Filter is on", 13.5f, Ui.WHITE, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
            TextView x = Ui.tv(a, "Clear  ✕", 13, Ui.WHITE, true);
            x.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
            x.setOnClickListener(v -> { ExamFilter.clear(); render(); });
            fb.addView(x);
            page.addView(fb, Ui.lpm(a, MATCH, WRAP, 16, 0, 16, 6));
        }

        if (items.isEmpty()) {
            LinearLayout empty = new LinearLayout(a);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            ImageView ic = new ImageView(a);
            ic.setImageResource(R.drawable.ic_h_exam);
            ic.setColorFilter(Ui.WHITE);
            empty.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 64), Ui.dp(a, 64)));
            TextView tx = Ui.tv(a, ExamFilter.active() ? "No exams match the filter." : "No exams in this tab.", 18, Ui.WHITE, false);
            tx.setGravity(Gravity.CENTER);
            empty.addView(tx, Ui.lpm(a, WRAP, WRAP, 0, 18, 0, 0));
            page.addView(empty, new LinearLayout.LayoutParams(MATCH, 0, 1f));
            return;
        }

        ScrollView sv = new ScrollView(a);
        sv.setFillViewport(false);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 28));
        sv.addView(list, new ScrollView.LayoutParams(MATCH, WRAP));
        for (ExamData.Exam e : items) list.addView(card(e), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));
        page.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
    }

    private boolean locked(ExamData.Exam e) {
        if (e.pkgId.isEmpty()) return false;
        return !(Store.ownsPackage(Store.findResource(e.pkgId)) || e.free);
    }

    private void details(ExamData.Exam e) {
        if (!e.pkgId.isEmpty()) { a.openExamDetail(e.pkgId, e.id); return; }
        openLink(e);
    }

    private void openLink(ExamData.Exam e) {
        if (e.url.isEmpty()) { a.toast("Exam link not set yet"); return; }
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(e.url))); }
        catch (Exception ex) { a.toast("Could not open the link"); }
    }

    private void practice(ExamData.Exam e) {
        if (e.pkgId.isEmpty() || "link".equals(e.type)) { if (e.pkgId.isEmpty()) openLink(e); else details(e); return; }
        if (locked(e)) { a.openExamDetail(e.pkgId, e.id); return; }      // the detail page shows Buy package
        a.openExam(e.pkgId, e.id);
    }

    private View button(String text, int fg, Object bg, View.OnClickListener l) {
        TextView b = Ui.tv(a, text, 16, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(a, 8), Ui.dp(a, 15), Ui.dp(a, 8), Ui.dp(a, 15));
        b.setBackground((android.graphics.drawable.Drawable) bg);
        Ui.pressFx(b);
        b.setOnClickListener(l);
        return b;
    }

    private View card(final ExamData.Exam e) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.bg(a, Ui.WHITE, 28, 0));
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16));

        // status / free / category chips
        LinearLayout chips = new LinearLayout(a);
        if (e.status == ExamData.LIVE) chips.addView(chip("●  LIVE", 0xFFE11D48, 0xFFFFE4E8), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        else if (e.status == ExamData.UPCOMING) chips.addView(chip("●  UPCOMING", 0xFF3B5BDB, 0xFFE8EDFB), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        else chips.addView(chip("●  PREVIOUS", 0xFF4B5563, 0xFFEEF0F3), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        if (e.free) chips.addView(chip("Free", 0xFF2E7D4F, 0xFFE5F5EA), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        else chips.addView(chip("🔒 Paid", 0xFFB45309, 0xFFFEF3C7), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        String cat = !e.dept.isEmpty() ? e.dept : Store.SEC_DEPT.equals(e.section) ? "Departmental" : Store.SEC_NONDEPT.equals(e.section) ? "Non Departmental" : Store.SEC_DAILY.equals(e.section) ? "Daily Model" : "";
        if (!cat.isEmpty()) chips.addView(chip(cat, 0xFF3B5BDB, 0xFFE8EDFB), Ui.lpm(a, WRAP, WRAP, 0, 0, 0, 0));
        card.addView(chips);

        // title + icon
        LinearLayout tr = new LinearLayout(a);
        tr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tl = new LinearLayout(a);
        tl.setOrientation(LinearLayout.VERTICAL);
        tl.addView(Ui.tv(a, e.title, 20, 0xFF1F2430, true));
        if (!e.category.isEmpty()) tl.addView(Ui.tv(a, "(" + e.category + ")", 14.5f, 0xFF6B7280, false), Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 0));
        tr.addView(tl, new LinearLayout.LayoutParams(0, WRAP, 1f));
        ImageView go = new ImageView(a);
        go.setImageResource(R.drawable.ic_h_exam);
        go.setColorFilter(Ui.WHITE);
        go.setPadding(Ui.dp(a, 15), Ui.dp(a, 15), Ui.dp(a, 15), Ui.dp(a, 15));
        go.setBackground(grad(0xFF22C55E, 0xFF15803D, 18));
        tr.addView(go, Ui.lpm(a, 56, 56, 12, 0, 0, 0));
        card.addView(tr, Ui.lpm(a, MATCH, WRAP, 0, 14, 0, 0));

        // meta chips
        LinearLayout meta = new LinearLayout(a);
        String kind = "mcq".equals(e.type) ? "MCQ" : "written".equals(e.type) ? "Written" : "Link";
        meta.addView(chip("📋  " + kind, 0xFF4B5563, 0xFFF3F4F6), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        if (e.minutes > 0) meta.addView(chip("⏱  " + e.minutes + " min", 0xFF4B5563, 0xFFF3F4F6), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        if (e.total > 0) meta.addView(chip("🎯  " + e.total + " marks", 0xFF4B5563, 0xFFF3F4F6), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        else if (e.questions > 0) meta.addView(chip("❓  " + e.questions + " Q", 0xFF4B5563, 0xFFF3F4F6), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        card.addView(meta, Ui.lpm(a, MATCH, WRAP, 0, 14, 0, 0));

        // start / end box
        String when1 = e.startAt > 0 ? "Start: " + Store.fmtTime(e.startAt) : !e.time.isEmpty() ? "Schedule: " + e.time : "";
        String when2 = e.endAt > 0 ? "End: " + Store.fmtTime(e.endAt) : "";
        if (!when1.isEmpty() || !when2.isEmpty()) {
            int fg = e.status == ExamData.LIVE ? 0xFFC81E4A : e.status == ExamData.UPCOMING ? 0xFF2F55C8 : 0xFF4B5563;
            int bgc = e.status == ExamData.LIVE ? 0xFFFDECEE : e.status == ExamData.UPCOMING ? 0xFFEAF0FE : 0xFFF3F4F6;
            LinearLayout tb = new LinearLayout(a);
            tb.setOrientation(LinearLayout.VERTICAL);
            tb.setBackground(Ui.bg(a, bgc, 16, 0));
            tb.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
            if (!when1.isEmpty()) tb.addView(Ui.tv(a, "▶  " + when1, 14.5f, fg, false));
            if (!when2.isEmpty()) tb.addView(Ui.tv(a, "⏹  " + when2, 14.5f, fg, false), Ui.lpm(a, MATCH, WRAP, 0, 5, 0, 0));
            card.addView(tb, Ui.lpm(a, MATCH, WRAP, 0, 12, 0, 0));
        }

        // buttons
        if (e.status == ExamData.UPCOMING) {
            card.addView(button("View details  →", Ui.WHITE, grad(0xFF38A0F0, 0xFF2563EB, 22), v -> details(e)), Ui.lpm(a, MATCH, WRAP, 0, 14, 0, 0));
        } else if (e.status == ExamData.LIVE) {
            card.addView(button(locked(e) ? "🔒  Buy package to unlock" : "Start exam  →", Ui.WHITE, grad(0xFF22C55E, 0xFF15803D, 22), v -> {
                if (!e.pkgId.isEmpty()) a.openExamDetail(e.pkgId, e.id); else openLink(e);
            }), Ui.lpm(a, MATCH, WRAP, 0, 14, 0, 0));
        } else {
            LinearLayout row = new LinearLayout(a);
            View d = button("Details", 0xFF1F2430, Ui.bg(a, 0, 22, 0xFF9CA3AF), v -> details(e));
            View p = button("Practice", Ui.WHITE, grad(0xFF22C55E, 0xFF15803D, 22), v -> practice(e));
            row.addView(d, Ui.lpm(a, 0, WRAP, 0, 0, 5, 0));
            row.addView(p, Ui.lpm(a, 0, WRAP, 5, 0, 0, 0));
            ((LinearLayout.LayoutParams) d.getLayoutParams()).weight = 1f;
            ((LinearLayout.LayoutParams) p.getLayoutParams()).weight = 1f;
            card.addView(row, Ui.lpm(a, MATCH, WRAP, 0, 14, 0, 0));
            if (!e.pkgId.isEmpty()) {
                card.addView(button("🏆  Leaderboard", Ui.WHITE, grad(0xFFF59E0B, 0xFFE11D48, 22), v -> a.openLeaderboard(e.pkgId, e.id)), Ui.lpm(a, MATCH, WRAP, 0, 10, 0, 0));
            }
        }

        card.setOnClickListener(v -> details(e));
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
