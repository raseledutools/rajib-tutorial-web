package com.rajibtutorial;

import android.os.CountDownTimer;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One recent held question paper with three tabs:
 * Practice (tap an option, right / wrong shows at once), Exam (timed, result after submit), Read (answers already marked).
 */
final class RecentQbDetailScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final String LET = "কখগঘঙচ";
    private static final int PAGE = 20;
    private static final int BLUE = 0xFF2563EB;

    private interface Pick { void on(int opt); }

    private final NativeHomeActivity a;
    private final String pkgId;
    private Store.Resource res;
    private Store.XExam ex;
    private final List<Mcq.Q> qs = new ArrayList<>();
    private boolean dk;
    private int bg, ink, muted, cardBg, line;
    private LinearLayout page, tabsRow, body;
    private ScrollView sv;
    private int tab = 0;
    private int pIdx = 0;
    private int[] pAns = new int[0];
    private int eState = 0, ePage = 0, revN = PAGE, rdN = PAGE;
    private int[] eAns = new int[0];
    private boolean warned = false;
    private long endAtMs = 0;
    private CountDownTimer timer;
    private TextView timerTv;

    RecentQbDetailScreen(NativeHomeActivity host, String pkg) { a = host; pkgId = pkg; }

    @Override
    View build() {
        dk = PinkHomeScreen.isDark(a);
        bg = dk ? 0xFF17121A : 0xFFFFFFFF;
        ink = dk ? 0xFFF6EAEE : 0xFF1F2430;
        muted = dk ? 0xFFB9A4AC : 0xFF6B7280;
        cardBg = dk ? 0xFF211A26 : 0xFFFFFFFF;
        line = dk ? 0xFF33283A : 0xFFE5E7EB;
        page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(bg);
        res = Store.findResource(pkgId);
        ex = res == null ? null : RecentQbScreen.examOf(res);
        qs.clear();
        if (ex != null) qs.addAll(Mcq.parse(ex.mcq).ok);
        pAns = new int[qs.size()];
        Arrays.fill(pAns, -1);
        eAns = new int[qs.size()];
        Arrays.fill(eAns, -1);

        // header
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 6));
        TextView back = Ui.tv(a, "‹", 28, ink, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(Ui.circle(dk ? 0xFF1E3A32 : 0xFFE6F2EE));
        back.setOnClickListener(v -> a.onBackPressed());
        head.addView(back, new LinearLayout.LayoutParams(Ui.dp(a, 46), Ui.dp(a, 46)));
        LinearLayout ht = new LinearLayout(a);
        ht.setOrientation(LinearLayout.VERTICAL);
        ht.addView(Ui.tv(a, res == null ? "Question paper" : res.title, 18, ink, true));
        String sub = "";
        if (res != null) {
            sub = res.author;
            String held = RecentQbScreen.heldText(res);
            if (!held.isEmpty()) sub += (sub.isEmpty() ? "" : " · ") + held;
        }
        if (!sub.isEmpty()) ht.addView(Ui.tv(a, sub, 12.5f, muted, false));
        head.addView(ht, Ui.lpm(a, 0, WRAP, 12, 0, 0, 0));
        ((LinearLayout.LayoutParams) ht.getLayoutParams()).weight = 1f;
        if (Store.adminIn && res != null) head.addView(AdminEdit.round(a, "✎", 0xFF2563EB, () -> a.dialogs.recentPaper(pkgId)), Ui.lpm(a, Ui.dp(a, 36), Ui.dp(a, 36), 8, 0, 0, 0));
        page.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

        if (res == null || qs.isEmpty()) {
            page.addView(Ui.tv(a, "This question paper is not available.", 14, muted, false), Ui.lpm(a, MATCH, WRAP, 20, 20, 20, 0));
            return page;
        }

        tabsRow = new LinearLayout(a);
        tabsRow.setPadding(Ui.dp(a, 14), Ui.dp(a, 6), Ui.dp(a, 14), Ui.dp(a, 8));
        page.addView(tabsRow, new LinearLayout.LayoutParams(MATCH, WRAP));
        sv = new ScrollView(a);
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 28));
        sv.addView(body, new ScrollView.LayoutParams(MATCH, WRAP));
        page.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        renderTabs();
        renderBody();
        return page;
    }

    @Override
    void release() {
        if (timer != null) { timer.cancel(); timer = null; }
    }

    // ── tabs ──
    private void renderTabs() {
        tabsRow.removeAllViews();
        String[] names = {"📝 Practice", "⏱ Exam", "📖 Read"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            boolean on = i == tab;
            TextView t = Ui.tv(a, names[i], 14, on ? Ui.WHITE : ink, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(a, 11), 0, Ui.dp(a, 11));
            t.setBackground(Ui.bg(a, on ? BLUE : (dk ? 0x22FFFFFF : 0xFFF1F3F7), 14, 0));
            t.setOnClickListener(v -> { tab = k; renderTabs(); scrollTop(); renderBody(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1f);
            p.setMargins(Ui.dp(a, 3), 0, Ui.dp(a, 3), 0);
            tabsRow.addView(t, p);
        }
    }

    private void scrollTop() { if (sv != null) sv.post(() -> sv.scrollTo(0, 0)); }

    private void renderBody() {
        body.removeAllViews();
        timerTv = null;
        if (tab == 0) renderPractice();
        else if (tab == 1) renderExam();
        else renderRead();
    }

    // ── shared pieces ──
    private View optionRow(int i, String text, int state, boolean reveal) {
        // state: 0 neutral, 1 correct, 2 wrong, 3 selected
        int fill = cardBg, stroke = line, fg = ink;
        if (state == 1) { fill = dk ? 0x3322C55E : 0xFFE7F6EC; stroke = 0xFF22C55E; }
        else if (state == 2) { fill = dk ? 0x33E11D48 : 0xFFFDECEA; stroke = 0xFFE11D48; }
        else if (state == 3) { fill = dk ? 0x333B82F6 : 0xFFE0E7FF; stroke = BLUE; }
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(Ui.bg(a, fill, 14, stroke));
        r.setPadding(Ui.dp(a, 12), Ui.dp(a, 11), Ui.dp(a, 12), Ui.dp(a, 11));
        TextView lt = Ui.tv(a, i < LET.length() ? String.valueOf(LET.charAt(i)) : String.valueOf(i + 1), 14, state == 0 ? muted : stroke, true);
        lt.setGravity(Gravity.CENTER);
        lt.setBackground(Ui.bg(a, dk ? 0x22FFFFFF : 0xFFF4F4F7, 16, 0));
        r.addView(lt, new LinearLayout.LayoutParams(Ui.dp(a, 32), Ui.dp(a, 32)));
        TextView tx = Ui.tv(a, text, 15, fg, false);
        r.addView(tx, Ui.lpm(a, 0, WRAP, 12, 0, 6, 0));
        ((LinearLayout.LayoutParams) tx.getLayoutParams()).weight = 1f;
        if (reveal && state == 1) r.addView(Ui.tv(a, "✔", 18, 0xFF22C55E, true));
        else if (reveal && state == 2) r.addView(Ui.tv(a, "✘", 18, 0xFFE11D48, true));
        return r;
    }

    /** chosen = option picked (-1 none). reveal = show right / wrong. pick == null = not tappable. */
    private View questionCard(int idx, int chosen, boolean reveal, final Pick pick) {
        final Mcq.Q q = qs.get(idx);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.bg(a, cardBg, 20, line));
        card.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 10));
        card.addView(Ui.tv(a, (idx + 1) + ".  " + q.q, 16.5f, ink, true), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        for (int i = 0; i < q.opts.size(); i++) {
            final int k = i;
            int st = 0;
            if (reveal) st = i == q.ans ? 1 : i == chosen ? 2 : 0;
            else if (i == chosen) st = 3;
            View o = optionRow(i, q.opts.get(i), st, reveal);
            if (pick != null) { Ui.pressFx(o); o.setOnClickListener(v -> pick.on(k)); }
            card.addView(o, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        }
        if (reveal) {
            String an = q.ans >= 0 && q.ans < q.opts.size() ? (q.ans < LET.length() ? String.valueOf(LET.charAt(q.ans)) : String.valueOf(q.ans + 1)) + ") " + q.opts.get(q.ans) : "";
            card.addView(Ui.tv(a, "✔ সঠিক উত্তর: " + an, 13.5f, 0xFF15803D, true), Ui.lpm(a, MATCH, WRAP, 2, 2, 0, 4));
            if (q.exp != null && !q.exp.trim().isEmpty()) card.addView(Ui.tv(a, "💡 " + q.exp, 13, muted, false), Ui.lpm(a, MATCH, WRAP, 2, 0, 0, 6));
        }
        return card;
    }

    private View navBtn(String text, boolean primary, View.OnClickListener l) {
        TextView b = Ui.btn(a, text, primary ? Ui.B_PRIMARY : Ui.B_OUTLINE, l);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP, 1f));
        return b;
    }

    private View navRow(View left, View right) {
        LinearLayout r = new LinearLayout(a);
        if (left != null) { ((LinearLayout.LayoutParams) left.getLayoutParams()).setMargins(0, 0, Ui.dp(a, 6), 0); r.addView(left); }
        if (right != null) { ((LinearLayout.LayoutParams) right.getLayoutParams()).setMargins(Ui.dp(a, 6), 0, 0, 0); r.addView(right); }
        return r;
    }

    private static String clock(int s) {
        s = Math.max(0, s);
        int h = s / 3600, m = (s % 3600) / 60, ss = s % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, ss) : String.format(java.util.Locale.US, "%02d:%02d", m, ss);
    }

    // ── Practice ──
    private void renderPractice() {
        final int n = qs.size();
        int right = 0, wrong = 0;
        for (int i = 0; i < n; i++) if (pAns[i] >= 0) { if (pAns[i] == qs.get(i).ans) right++; else wrong++; }
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.tv(a, "Question " + (pIdx + 1) + " / " + n, 14, muted, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        top.addView(Ui.tv(a, "✔ " + right + "   ✘ " + wrong, 14, ink, true));
        body.addView(top, Ui.lpm(a, MATCH, WRAP, 2, 0, 2, 8));
        LinearLayout bar = new LinearLayout(a);
        View done = new View(a);
        done.setBackgroundColor(BLUE);
        View rest = new View(a);
        rest.setBackgroundColor(dk ? 0x33FFFFFF : 0xFFE5E7EB);
        bar.addView(done, new LinearLayout.LayoutParams(0, Ui.dp(a, 4), pIdx + 1));
        bar.addView(rest, new LinearLayout.LayoutParams(0, Ui.dp(a, 4), Math.max(0, n - pIdx - 1)));
        body.addView(bar, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        final int cur = pIdx;
        body.addView(questionCard(cur, pAns[cur], pAns[cur] >= 0, pAns[cur] >= 0 ? null : opt -> { pAns[cur] = opt; renderBody(); }), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        View prev = pIdx > 0 ? navBtn("‹ Previous", false, v -> { pIdx--; scrollTop(); renderBody(); }) : null;
        View next = pIdx < n - 1 ? navBtn("Next ›", true, v -> { pIdx++; scrollTop(); renderBody(); }) : null;
        if (prev != null || next != null) body.addView(navRow(prev, next), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        if (pIdx == n - 1 && pAns[pIdx] >= 0) {
            LinearLayout fin = new LinearLayout(a);
            fin.setOrientation(LinearLayout.VERTICAL);
            fin.setBackground(Ui.bg(a, dk ? 0x3322C55E : 0xFFE7F6EC, 18, 0));
            fin.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
            fin.addView(Ui.tv(a, "🎉 Practice finished", 17, ink, true));
            fin.addView(Ui.tv(a, "Correct " + right + " · Wrong " + wrong + " · Skipped " + (n - right - wrong), 14, muted, true), Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 10));
            fin.addView(Ui.btn(a, "Practice again", Ui.B_PRIMARY, v -> { Arrays.fill(pAns, -1); pIdx = 0; scrollTop(); renderBody(); }));
            body.addView(fin, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        }
    }

    // ── Exam ──
    private void renderExam() {
        final int n = qs.size();
        if (eState == 0) {
            LinearLayout c = new LinearLayout(a);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setBackground(Ui.bg(a, cardBg, 22, line));
            c.setPadding(Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18));
            c.addView(Ui.tv(a, "Take this paper as an exam", 19, ink, true));
            int marks = ex.total > 0 ? ex.total : n;
            String info = "❓ Questions: " + n + "\n🏅 Total marks: " + marks
                + "\n⏱ Time: " + (ex.minutes > 0 ? ex.minutes + " minutes (auto-submits)" : "no time limit")
                + "\n⊖ Negative marking: " + (ex.neg > 0 ? "−" + ExamTakeScreen.fmt(ex.neg) + " per wrong answer" : "none")
                + "\n\nAnswers are not shown during the exam. Mark every question, then submit to see your result.";
            c.addView(Ui.tv(a, info, 14.5f, muted, false), Ui.lpm(a, MATCH, WRAP, 0, 10, 0, 14));
            c.addView(Ui.btn(a, "Start exam", Ui.B_PRIMARY, v -> startExam()));
            body.addView(c);
            return;
        }
        if (eState == 2) { renderResult(); return; }

        int answered = 0;
        for (int v : eAns) if (v >= 0) answered++;
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.tv(a, "Answered " + answered + " / " + n, 14, ink, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        if (ex.minutes > 0) {
            timerTv = Ui.tv(a, "⏱ " + clock((int) ((endAtMs - System.currentTimeMillis()) / 1000)), 14, 0xFFE11D48, true);
            top.addView(timerTv, Ui.lpm(a, WRAP, WRAP, 0, 0, 10, 0));
        }
        TextView sub = Ui.tv(a, "Submit", 13.5f, Ui.WHITE, true);
        sub.setBackground(Ui.bg(a, 0xFF15803D, 20, 0));
        sub.setPadding(Ui.dp(a, 14), Ui.dp(a, 7), Ui.dp(a, 14), Ui.dp(a, 7));
        sub.setOnClickListener(v -> submitExam(false));
        top.addView(sub);
        body.addView(top, Ui.lpm(a, MATCH, WRAP, 2, 0, 2, 10));

        int from = ePage * PAGE, to = Math.min(n, from + PAGE);
        for (int i = from; i < to; i++) {
            final int k = i;
            body.addView(questionCard(i, eAns[i], false, opt -> { eAns[k] = opt; warned = false; renderBody(); }), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        }
        int pages = (n + PAGE - 1) / PAGE;
        View prev = ePage > 0 ? navBtn("‹ Previous", false, v -> { ePage--; scrollTop(); renderBody(); }) : null;
        View next = ePage < pages - 1 ? navBtn("Next ›", true, v -> { ePage++; scrollTop(); renderBody(); })
            : navBtn("Submit exam", true, v -> submitExam(false));
        body.addView(navRow(prev, next), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        body.addView(Ui.tv(a, "Page " + (ePage + 1) + " of " + pages, 12.5f, muted, false), Ui.lpm(a, MATCH, WRAP, 4, 4, 0, 0));
    }

    private void startExam() {
        Arrays.fill(eAns, -1);
        ePage = 0;
        warned = false;
        eState = 1;
        if (timer != null) { timer.cancel(); timer = null; }
        if (ex.minutes > 0) {
            long ms = ex.minutes * 60000L;
            endAtMs = System.currentTimeMillis() + ms;
            timer = new CountDownTimer(ms, 1000) {
                @Override public void onTick(long left) {
                    if (timerTv != null) timerTv.setText("⏱ " + clock((int) (left / 1000)));
                }
                @Override public void onFinish() { submitExam(true); }
            }.start();
        }
        scrollTop();
        renderBody();
    }

    private void submitExam(boolean auto) {
        if (eState != 1) return;
        if (!auto) {
            int un = 0;
            for (int v : eAns) if (v < 0) un++;
            if (un > 0 && !warned) { warned = true; a.toast(un + " question" + (un == 1 ? "" : "s") + " not answered — tap Submit again to finish"); return; }
        }
        if (timer != null) { timer.cancel(); timer = null; }
        eState = 2;
        revN = PAGE;
        if (auto) a.toast("Time is over — exam submitted");
        scrollTop();
        if (tab == 1) renderBody();
    }

    private void renderResult() {
        int n = qs.size(), c = 0, w = 0;
        for (int i = 0; i < n; i++) if (eAns[i] >= 0) { if (eAns[i] == qs.get(i).ans) c++; else w++; }
        double score = Math.max(0, c - w * ex.neg);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(Ui.grad(a, 0xFF0EA5B0, 0xFF1D4ED8, 24));
        card.setPadding(Ui.dp(a, 18), Ui.dp(a, 22), Ui.dp(a, 18), Ui.dp(a, 22));
        card.addView(Ui.tv(a, "Your result", 14, 0xDDFFFFFF, true));
        TextView sc = Ui.tv(a, ExamTakeScreen.fmt(score) + " / " + n, 38, Ui.WHITE, true);
        sc.setGravity(Gravity.CENTER);
        card.addView(sc, Ui.lpm(a, WRAP, WRAP, 0, 4, 0, 4));
        card.addView(Ui.tv(a, (n == 0 ? 0 : c * 100 / n) + "% correct", 14, 0xDDFFFFFF, true));
        body.addView(card, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        LinearLayout row = new LinearLayout(a);
        String[] lb = {"✔ Correct", "✘ Wrong", "– Skipped"};
        int[] nv = {c, w, n - c - w};
        int[] cl = {0xFF15803D, 0xFFE11D48, 0xFF6B7280};
        for (int i = 0; i < 3; i++) {
            LinearLayout t = new LinearLayout(a);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER);
            t.setBackground(Ui.bg(a, cardBg, 16, line));
            t.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 12));
            TextView num = Ui.tv(a, String.valueOf(nv[i]), 22, cl[i], true);
            num.setGravity(Gravity.CENTER);
            t.addView(num);
            TextView l = Ui.tv(a, lb[i], 12, muted, true);
            l.setGravity(Gravity.CENTER);
            t.addView(l);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1f);
            p.setMargins(Ui.dp(a, 3), 0, Ui.dp(a, 3), 0);
            row.addView(t, p);
        }
        body.addView(row, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        TextView again = Ui.btn(a, "Take the exam again", Ui.B_OUTLINE, v -> { eState = 0; scrollTop(); renderBody(); });
        body.addView(again, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));
        body.addView(Ui.tv(a, "Review your answers", 18, ink, true), Ui.lpm(a, MATCH, WRAP, 2, 0, 0, 8));
        int shown = Math.min(n, revN);
        for (int i = 0; i < shown; i++) body.addView(questionCard(i, eAns[i], true, null), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        if (shown < n) body.addView(Ui.btn(a, "Show more (" + (n - shown) + " left)", Ui.B_OUTLINE, v -> { revN += PAGE; renderBody(); }), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
    }

    // ── Read ──
    private void renderRead() {
        int n = qs.size();
        body.addView(Ui.tv(a, n + " questions · correct answers are already marked ✔", 13, muted, true), Ui.lpm(a, MATCH, WRAP, 2, 0, 0, 10));
        int shown = Math.min(n, rdN);
        for (int i = 0; i < shown; i++) body.addView(questionCard(i, -1, true, null), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        if (shown < n) body.addView(Ui.btn(a, "Show more (" + (n - shown) + " left)", Ui.B_OUTLINE, v -> { rdN += PAGE; renderBody(); }), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
    }
}
