package com.rajibtutorial;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Exam page: green header with title, four stat cards, exam information, Routine / notice, Leaderboard, Start exam. */
final class ExamDetailScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int INK = 0xFF1F2430, MUTED = 0xFF6B7280, GREEN = 0xFF14532D;

    private final NativeHomeActivity a;
    private final String pkgId, examId;
    private LinearLayout page;

    ExamDetailScreen(NativeHomeActivity host, String pkg, String exam) { a = host; pkgId = pkg; examId = exam; }

    @Override
    View build() {
        page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(GREEN);
        render();
        return page;
    }

    @Override
    void refresh() { if (page != null) render(); }

    private int questionCount(Store.XExam x) {
        if ("mcq".equals(x.type)) return Mcq.parse(x.mcq).ok.size();
        if ("written".equals(x.type)) { int n = x.wqList().size(); return n > 0 ? n : x.imgList().size(); }
        return x.questions;
    }

    private void render() {
        page.removeAllViews();
        final Store.Resource p = Store.findResource(pkgId);
        Store.XExam found = null;
        if (p != null) for (Store.XExam x : p.exams) if (x.id.equals(examId)) found = x;
        final Store.XExam ex = found;
        if (ex == null) {
            page.setBackgroundColor(0xFFFAF7FB);
            page.addView(PackageDetailScreen.header(a, "Live Exam"), Ui.lpm(a, MATCH, WRAP, 10, 14, 0, 0));
            page.addView(Ui.tv(a, "This exam is no longer available.", 14, Ui.SUB, false), Ui.lpm(a, MATCH, WRAP, 20, 20, 0, 0));
            return;
        }
        final boolean locked = !(Store.ownsPackage(p) || ex.free);

        // ── green header ──
        FrameLayout head = new FrameLayout(a);
        head.setBackground(Ui.grad(a, 0xFF14532D, 0xFF0F4426, 0));
        LinearLayout hl = new LinearLayout(a);
        hl.setOrientation(LinearLayout.VERTICAL);
        hl.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 130), Ui.dp(a, 34));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.tv(a, "‹", 26, Ui.WHITE, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(Ui.circle(0x33FFFFFF));
        back.setOnClickListener(v -> a.onBackPressed());
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(a, 42), Ui.dp(a, 42)));
        top.addView(Ui.tv(a, "Live Exam", 18, Ui.WHITE, false), Ui.lpm(a, WRAP, WRAP, 12, 0, 0, 0));
        hl.addView(top);
        hl.addView(Ui.tv(a, ex.title, 26, Ui.WHITE, true), Ui.lpm(a, MATCH, WRAP, 6, 18, 0, 0));
        String sub = !ex.subtitle.isEmpty() ? ex.subtitle : p == null ? "" : p.title;
        if (!sub.isEmpty()) hl.addView(Ui.tv(a, sub, 16, 0xCCFFFFFF, false), Ui.lpm(a, MATCH, WRAP, 6, 10, 0, 0));
        head.addView(hl, new FrameLayout.LayoutParams(MATCH, WRAP));
        // paper-and-pencil illustration (drawn, no image file needed)
        FrameLayout art = new FrameLayout(a);
        TextView paper = Ui.tv(a, "📝", 44, INK, false);
        paper.setGravity(Gravity.CENTER);
        paper.setBackground(Ui.bg(a, 0xFFF3F4F6, 16, 0));
        paper.setRotation(-4f);
        art.addView(paper, new FrameLayout.LayoutParams(Ui.dp(a, 86), Ui.dp(a, 104)));
        TextView star = Ui.tv(a, "✦", 22, 0xFFFBBF24, true);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.START | Gravity.TOP);
        sp.setMargins(0, Ui.dp(a, 6), 0, 0);
        art.addView(star, sp);
        FrameLayout.LayoutParams ap = new FrameLayout.LayoutParams(Ui.dp(a, 110), Ui.dp(a, 110), Gravity.END | Gravity.CENTER_VERTICAL);
        ap.setMargins(0, Ui.dp(a, 30), Ui.dp(a, 16), 0);
        head.addView(art, ap);
        page.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

        // ── white sheet ──
        ScrollView sv = new ScrollView(a);
        GradientDrawable sheet = new GradientDrawable();
        sheet.setColor(0xFFFAF7FB);
        float r = Ui.dp(a, 28);
        sheet.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sv.setBackground(sheet);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18));
        sv.addView(body, new ScrollView.LayoutParams(MATCH, WRAP));
        page.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        ((LinearLayout.LayoutParams) sv.getLayoutParams()).topMargin = -Ui.dp(a, 24);

        int q = questionCount(ex);
        int total = ex.total > 0 ? ex.total : "mcq".equals(ex.type) ? q : 0;
        LinearLayout row1 = new LinearLayout(a);
        row1.addView(stat("📋", "Questions", q > 0 ? String.valueOf(q) : "—", 0xFFE6F2EE), statLp(0, 5));
        row1.addView(stat("⏱", "Duration", ex.minutes > 0 ? ex.minutes + " min" : "—", 0xFFE3EEFB), statLp(5, 0));
        body.addView(row1, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        LinearLayout row2 = new LinearLayout(a);
        row2.addView(stat("🏅", "Total marks", total > 0 ? String.valueOf(total) : "—", 0xFFEDE7FB), statLp(0, 5));
        row2.addView(stat("🎯", "Pass marks", ex.pass > 0 ? String.valueOf(ex.pass) : "—", 0xFFFDE8E1), statLp(5, 0));
        body.addView(row2, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        // exam information
        LinearLayout info = card();
        LinearLayout ih = new LinearLayout(a);
        ih.setGravity(Gravity.CENTER_VERTICAL);
        TextView iic = Ui.tv(a, "📄", 16, INK, false);
        iic.setGravity(Gravity.CENTER);
        iic.setBackground(Ui.circle(0xFFE6F2EE));
        ih.addView(iic, new LinearLayout.LayoutParams(Ui.dp(a, 38), Ui.dp(a, 38)));
        ih.addView(Ui.tv(a, "Exam information", 19, INK, true), Ui.lpm(a, WRAP, WRAP, 14, 0, 0, 0));
        info.addView(ih, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        String type = "mcq".equals(ex.type) ? "MCQ" : "written".equals(ex.type) ? "Written" : "External link";
        infoRow(info, "☰", "Type", type, true);
        String startTxt = ex.startAt > 0 ? Store.fmtTime(ex.startAt) : ex.time.isEmpty() ? "—" : ex.time;
        infoRow(info, "🗓", "Starts", startTxt, true);
        infoRow(info, "🗓", "Ends", ex.endAt > 0 ? Store.fmtTime(ex.endAt) : "—", true);
        infoRow(info, "⊖", "Negative marking", ex.neg > 0 ? "−" + ExamTakeScreen.fmt(ex.neg) + " per wrong" : "No", false);
        body.addView(info, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        body.addView(navRow("📢", "Routine / notice", 0xFFE8F1EA, v -> a.openNotice(pkgId, examId)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        body.addView(navRow("📊", "Leaderboard", 0xFFE6ECFA, v -> a.openLeaderboard(pkgId, examId)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        if (locked) {
            TextView lk = Ui.tv(a, "🔒  This exam is in a paid package. Buy the package to take it.", 13.5f, 0xFFB45309, true);
            lk.setPadding(Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4));
            body.addView(lk);
        }

        // ── Start exam bar ──
        LinearLayout bar = new LinearLayout(a);
        bar.setBackgroundColor(0xFFFAF7FB);
        bar.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 16));
        LinearLayout go = new LinearLayout(a);
        go.setGravity(Gravity.CENTER_VERTICAL);
        go.setBackground(Ui.bg(a, PackageDetailScreen.DARK_GREEN, 40, 0));
        go.setPadding(Ui.dp(a, 24), Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8));
        TextView gt = Ui.tv(a, locked ? "Buy package to unlock" : ex.st() == 1 ? "Not started yet" : "link".equals(ex.type) ? "Open exam link" : "Start exam", 18, Ui.WHITE, true);
        gt.setGravity(Gravity.CENTER);
        go.addView(gt, new LinearLayout.LayoutParams(0, Ui.dp(a, 48), 1f));
        TextView arrow = Ui.tv(a, "→", 20, Ui.WHITE, true);
        arrow.setGravity(Gravity.CENTER);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(Ui.dp(a, 1), 0x99FFFFFF);
        arrow.setBackground(ring);
        go.addView(arrow, new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48)));
        Ui.pressFx(go);
        go.setOnClickListener(v -> {
            if (locked) { a.dialogs.payPackage(p); return; }
            if (ex.st() == 1) { a.toast("This exam starts " + (ex.when().isEmpty() ? "later" : ex.when())); return; }
            if ("link".equals(ex.type)) {
                String u = Store.safeUrl(ex.url);
                if (u.isEmpty()) { a.toast("Exam link not set yet"); return; }
                try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) { a.toast("Could not open the link"); }
                return;
            }
            a.openExam(pkgId, examId);
        });
        bar.addView(go, new LinearLayout.LayoutParams(MATCH, WRAP));
        page.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private LinearLayout.LayoutParams statLp(float l, float r) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1f);
        p.setMargins(Ui.dp(a, l), 0, Ui.dp(a, r), 0);
        return p;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.bg(a, Ui.WHITE, 22, 0xFFEDE9EE));
        c.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 8));
        return c;
    }

    private View stat(String glyph, String label, String value, int tint) {
        LinearLayout c = new LinearLayout(a);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(Ui.bg(a, Ui.WHITE, 20, 0xFFEDE9EE));
        c.setPadding(Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14));
        TextView ic = Ui.tv(a, glyph, 18, INK, false);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(Ui.circle(tint));
        c.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 42), Ui.dp(a, 42)));
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        TextView l = Ui.tv(a, label, 12.5f, MUTED, false);
        l.setMaxLines(1);
        l.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.addView(l);
        t.addView(Ui.tv(a, value, 21, INK, true));
        c.addView(t, Ui.lpm(a, 0, WRAP, 10, 0, 0, 0));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1f;
        return c;
    }

    private void infoRow(LinearLayout into, String glyph, String label, String value, boolean line) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 14));
        r.addView(Ui.tv(a, glyph, 15, MUTED, false), new LinearLayout.LayoutParams(Ui.dp(a, 26), WRAP));
        r.addView(Ui.tv(a, label, 16, MUTED, false), Ui.lpm(a, WRAP, WRAP, 6, 0, 0, 0));
        TextView v = Ui.tv(a, value, 16, INK, true);
        v.setGravity(Gravity.END);
        r.addView(v, new LinearLayout.LayoutParams(0, WRAP, 1f));
        into.addView(r);
        if (line) {
            View ln = new View(a);
            ln.setBackgroundColor(0xFFECE8EE);
            into.addView(ln, new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 1)));
        }
    }

    private View navRow(String glyph, String label, int tint, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(Ui.bg(a, tint & 0x00FFFFFF | 0x99000000, 22, 0));
        r.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16));
        TextView ic = Ui.tv(a, glyph, 17, INK, false);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(Ui.circle(0x99FFFFFF));
        r.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 42), Ui.dp(a, 42)));
        r.addView(Ui.tv(a, label, 18, INK, true), Ui.lpm(a, 0, WRAP, 14, 0, 0, 0));
        ((LinearLayout.LayoutParams) r.getChildAt(1).getLayoutParams()).weight = 1f;
        r.addView(Ui.tv(a, "›", 24, MUTED, false));
        Ui.pressFx(r);
        r.setOnClickListener(l);
        return r;
    }
}
