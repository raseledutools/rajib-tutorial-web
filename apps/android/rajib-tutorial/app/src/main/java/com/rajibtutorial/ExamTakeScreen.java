package com.rajibtutorial;

import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * In-app exam for students. MCQ: answer on screen, scored instantly (one attempt).
 * Written: read the question photos, upload photos of the written answer; admin reviews them and gives marks.
 */
final class ExamTakeScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final NativeHomeActivity a;
    private final String pkgId, examId;
    private LinearLayout root;
    private Store.XExam ex;
    private Map<String, Object> sub;            // this student's saved submission (null = none yet)
    private boolean loaded = false, quiz = false, busy = false;
    private final Handler ui = new Handler(Looper.getMainLooper());

    // MCQ state
    private List<Mcq.Q> qs = new ArrayList<>();
    private int[] ans;
    private int cur = 0, left = 0;
    private TextView timerTv;
    private int[] reviewAns;                    // set when the result is shown
    private Runnable tick;

    // written state
    private final List<String> mine = new ArrayList<>();
    private boolean editing = false, uploading = false;

    ExamTakeScreen(NativeHomeActivity host, String pkg, String exam) { a = host; pkgId = pkg; examId = exam; }

    private String subId() { return "_res_xsub_" + examId + "_" + Store.sessionMobile; }
    private boolean canSave() { return Store.sessionMobile != null; }
    private boolean preview() { return Store.sessionMobile == null && Store.adminIn; }

    @Override
    View build() {
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(Ui.BG2);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 30));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));
        Store.Resource p = Store.findResource(pkgId);
        if (p != null) for (Store.XExam x : p.exams) if (x.id.equals(examId)) ex = x;
        if (ex == null) {
            root.addView(Ui.tv(a, "This exam is no longer available.", 14, Ui.SUB, false));
            return sv;
        }
        qs = "mcq".equals(ex.type) ? Mcq.parse(ex.mcq).ok : new ArrayList<Mcq.Q>();
        root.addView(Ui.tv(a, "Loading…", 14, Ui.SUB, false));
        if (!canSave()) { loaded = true; render(); return sv; }
        Store.async(() -> Fs.get(subId()), (Fs.Doc d, Exception e) -> {
            sub = d == null ? null : d.data;
            loaded = true;
            render();
        });
        return sv;
    }

    @Override
    boolean onBack() {
        if (!quiz) return false;
        a.dialogs.confirm("Leave the exam?", "Your answers so far will be lost and the exam will not be submitted.", () -> {
            quiz = false;
            stopTimer();
            a.onBackPressed();
        });
        return true;
    }

    @Override
    void release() { stopTimer(); }

    @Override
    void onPause() { }

    private void stopTimer() { if (tick != null) ui.removeCallbacks(tick); }

    // ── render ──
    private void render() {
        if (!loaded || ex == null) return;
        root.removeAllViews();
        if ("mcq".equals(ex.type)) {
            header();
            if (reviewAns != null) result(reviewAns);
            else if (sub != null) result(parseAns(str(sub, "ans"), qs.size()));
            else if (quiz) question();
            else mcqIntro();
        } else {
            written();
        }
    }

    private void header() {
        LinearLayout card = Ui.card(a);
        String st = ex.st() == 0 ? "● LIVE" : ex.st() == 1 ? "UPCOMING" : "ENDED";
        card.addView(Ui.pill(a, st, ex.st() == 0 ? Ui.WHITE : Ui.SUB, ex.st() == 0 ? Ui.RED : Ui.CARD2));
        card.addView(Ui.tv(a, ex.title, 20, Ui.TEXT, true), Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        if (!ex.subtitle.isEmpty()) card.addView(Ui.tv(a, ex.subtitle, 13.5f, Ui.SUB, false));
        StringBuilder meta = new StringBuilder("mcq".equals(ex.type) ? "MCQ exam" : "Written exam");
        if (!ex.when().isEmpty()) meta.append("  ·  🕒 ").append(ex.when());
        if (ex.minutes > 0) meta.append("  ·  ⏱ ").append(ex.minutes).append(" min");
        if ("mcq".equals(ex.type)) meta.append("  ·  ").append(qs.size()).append(" questions");
        card.addView(Ui.tv(a, meta.toString(), 12.5f, Ui.SUB, false), Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        root.addView(card, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
    }

    private boolean needLogin() {
        if (canSave() || preview()) return false;
        root.addView(Ui.tv(a, "🔒  Log in to take part in this exam.", 14, Ui.TEXT, true), Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 8));
        root.addView(Ui.btn(a, "Log in", Ui.B_PRIMARY, v -> a.dialogs.memberLogin()));
        return true;
    }

    // ── MCQ ──
    private void mcqIntro() {
        if (qs.isEmpty()) { root.addView(Ui.tv(a, "No questions have been added yet.", 14, Ui.SUB, false)); return; }
        if (ex.st() == 1) { root.addView(Ui.tv(a, "This exam has not started yet." + (ex.when().isEmpty() ? "" : "\nSchedule: " + ex.when()), 14, Ui.SUB, false)); return; }
        if (ex.st() == 2) { root.addView(Ui.tv(a, "This exam has ended.", 14, Ui.SUB, false)); return; }
        if (needLogin()) return;
        LinearLayout rules = Ui.card(a);
        rules.addView(Ui.tv(a, "Before you start", 15, Ui.TEXT, true));
        String r = "• " + qs.size() + " questions, 1 mark each\n"
            + (ex.neg > 0 ? "• Wrong answer: −" + fmt(ex.neg) + " mark\n" : "• No negative marking\n")
            + (ex.minutes > 0 ? "• Time limit: " + ex.minutes + " minutes — it submits automatically when time ends\n" : "")
            + "• You can attempt this exam only once"
            + (preview() ? "\n• Admin preview: your result will not be saved" : "");
        TextView t = Ui.tv(a, r, 13.5f, Ui.SUB, false);
        t.setLineSpacing(0, 1.2f);
        rules.addView(t, Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 0));
        root.addView(rules, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        root.addView(Ui.btn(a, "Start exam", Ui.B_PRIMARY, v -> startQuiz()));
    }

    private void startQuiz() {
        ans = new int[qs.size()];
        java.util.Arrays.fill(ans, -1);
        cur = 0;
        quiz = true;
        left = ex.minutes * 60;
        stopTimer();
        if (left > 0) {
            tick = new Runnable() {
                @Override public void run() {
                    if (!quiz) return;
                    left--;
                    if (timerTv != null) timerTv.setText("⏱  " + hms(left));
                    if (left <= 0) { a.toast("Time is up — submitting"); submit(); return; }
                    ui.postDelayed(this, 1000);
                }
            };
            ui.postDelayed(tick, 1000);
        }
        render();
    }

    private void question() {
        final Mcq.Q q = qs.get(cur);
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        timerTv = Ui.tv(a, ex.minutes > 0 ? "⏱  " + hms(left) : "Question " + (cur + 1), 24, left > 0 && left <= 60 ? Ui.RED : 0xFF1F2430, false);
        top.addView(timerTv, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView badge = Ui.tv(a, ex.st() == 0 ? "Live" : "Practice", 16, 0xFF4B5563, false);
        badge.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 18), Ui.dp(a, 8));
        badge.setBackground(Ui.bg(a, 0xFFECE8EE, 20, 0));
        top.addView(badge);
        root.addView(top, Ui.lpm(a, MATCH, WRAP, 4, 4, 4, 10));

        // progress
        root.addView(Ui.tv(a, "Question " + (cur + 1) + " of " + qs.size(), 13.5f, Ui.SUB, true), Ui.lpm(a, MATCH, WRAP, 4, 0, 0, 6));
        LinearLayout bar = new LinearLayout(a);
        bar.setBackground(Ui.bg(a, 0xFFE5E1E8, 6, 0));
        View fill = new View(a);
        fill.setBackground(Ui.bg(a, 0xFF14532D, 6, 0));
        bar.addView(fill, new LinearLayout.LayoutParams(0, Ui.dp(a, 6), cur + 1));
        bar.addView(new View(a), new LinearLayout.LayoutParams(0, Ui.dp(a, 6), qs.size() - cur - 1));
        root.addView(bar, Ui.lpm(a, MATCH, Ui.dp(a, 6), 4, 0, 4, 14));

        LinearLayout qc = new LinearLayout(a);
        qc.setOrientation(LinearLayout.VERTICAL);
        qc.setBackground(Ui.bg(a, 0xFFF6F2F7, 22, 0xFFEDE9EE));
        qc.setPadding(Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18));
        TextView qt = Ui.tv(a, q.q, 18, 0xFF1F2430, true);
        qt.setLineSpacing(0, 1.25f);
        qc.addView(qt);
        root.addView(qc, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        for (int i = 0; i < q.opts.size(); i++) {
            final int k = i;
            boolean on = ans[cur] == i;
            LinearLayout o = new LinearLayout(a);
            o.setGravity(Gravity.CENTER_VERTICAL);
            o.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
            o.setBackground(Ui.bg(a, on ? 0xFFE6F2EE : Ui.WHITE, 18, on ? 0xFF14532D : 0xFFE5E1E8));
            TextView lt = Ui.tv(a, Mcq.letter(i), 15, on ? Ui.WHITE : 0xFF1F2430, true);
            lt.setGravity(Gravity.CENTER);
            lt.setBackground(Ui.circle(on ? 0xFF14532D : 0xFFECE8EE));
            o.addView(lt, new LinearLayout.LayoutParams(Ui.dp(a, 34), Ui.dp(a, 34)));
            TextView ot = Ui.tv(a, q.opts.get(i), 16, 0xFF1F2430, on);
            o.addView(ot, Ui.lpm(a, 0, WRAP, 12, 0, 0, 0));
            ((LinearLayout.LayoutParams) ot.getLayoutParams()).weight = 1f;
            Ui.pressFx(o);
            o.setOnClickListener(v -> { ans[cur] = ans[cur] == k ? -1 : k; render(); });
            root.addView(o, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        }

        LinearLayout nav = new LinearLayout(a);
        if (cur > 0) nav.addView(Ui.btn(a, "‹ Previous", Ui.B_OUTLINE, v -> { cur--; render(); }), weight(0, 6));
        if (cur < qs.size() - 1) nav.addView(Ui.btn(a, "Next ›", Ui.B_PRIMARY, v -> { cur++; render(); }), weight(cur > 0 ? 6 : 0, 0));
        root.addView(nav, Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 12));

        int answered = 0;
        for (int x : ans) if (x >= 0) answered++;
        final int unanswered = qs.size() - answered;
        TextView submit = Ui.tv(a, "Submit exam  (" + answered + "/" + qs.size() + " answered)", 17, Ui.WHITE, true);
        submit.setGravity(Gravity.CENTER);
        submit.setBackground(Ui.bg(a, PackageDetailScreen.DARK_GREEN, 40, 0));
        submit.setPadding(0, Ui.dp(a, 18), 0, Ui.dp(a, 18));
        Ui.pressFx(submit);
        submit.setOnClickListener(v -> {
            if (unanswered > 0) a.dialogs.confirm("Submit now?", unanswered + " question" + (unanswered == 1 ? " is" : "s are") + " still unanswered.", this::submit);
            else submit();
        });
        root.addView(submit);
    }

    private LinearLayout.LayoutParams weight(int l, int r) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1f);
        p.setMargins(Ui.dp(a, l), 0, Ui.dp(a, r), 0);
        return p;
    }

    private void submit() {
        if (busy || !quiz) return;
        stopTimer();
        final int[] fin = ans.clone();
        double[] sc = score(fin);
        if (!canSave()) { quiz = false; reviewAns = fin; render(); return; }
        busy = true;
        final Map<String, Object> d = new LinkedHashMap<>();
        d.put("type", "xsub");
        d.put("kind", "mcq");
        d.put("examId", examId);
        d.put("pkgId", pkgId);
        d.put("examTitle", ex.title);
        d.put("mobile", Store.sessionMobile);
        Store.Member me = Store.curMember();
        d.put("name", me == null || me.name.isEmpty() ? Store.sessionMobile : me.name);
        d.put("at", Long.valueOf(System.currentTimeMillis()));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fin.length; i++) sb.append(i == 0 ? "" : ",").append(fin[i]);
        d.put("ans", sb.toString());
        d.put("correct", Long.valueOf((long) sc[1]));
        d.put("wrong", Long.valueOf((long) sc[2]));
        d.put("total", Long.valueOf(qs.size()));
        d.put("score", Double.valueOf(sc[0]));
        Store.async(() -> { Fs.set(subId(), d); return Boolean.TRUE; }, (Boolean ok, Exception e) -> {
            busy = false;
            if (e != null) { a.toast("Could not save — check your internet and press Submit again"); if (left <= 0) ui.postDelayed(this::submit, 3000); return; }
            quiz = false;
            sub = d;
            reviewAns = null;
            render();
        });
    }

    /** {score, correct, wrong} */
    private double[] score(int[] given) {
        int c = 0, w = 0;
        for (int i = 0; i < qs.size() && i < given.length; i++) {
            if (given[i] < 0) continue;
            if (given[i] == qs.get(i).ans) c++; else w++;
        }
        return new double[]{Math.max(0, c - w * ex.neg), c, w};
    }

    private void result(int[] given) {
        double[] sc = score(given);
        int total = qs.size();
        LinearLayout card = Ui.card(a);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView big = Ui.tv(a, fmt(sc[0]) + " / " + total, 34, Ui.ACCENT2, true);
        big.setGravity(Gravity.CENTER);
        card.addView(big);
        TextView line = Ui.tv(a, "✔ " + (int) sc[1] + " correct   ✘ " + (int) sc[2] + " wrong   – " + (total - (int) sc[1] - (int) sc[2]) + " skipped", 13.5f, Ui.SUB, true);
        line.setGravity(Gravity.CENTER);
        card.addView(line, Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 0));
        if (sub == null && preview()) {
            TextView n = Ui.tv(a, "Admin preview — not saved", 12, Ui.SUB, false);
            n.setGravity(Gravity.CENTER);
            card.addView(n, Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 0));
        }
        if (ex.pass > 0) {
            boolean passed = sc[0] >= ex.pass;
            TextView pf = Ui.tv(a, passed ? "🎉  Passed (pass mark " + ex.pass + ")" : "Not passed — pass mark is " + ex.pass, 15, passed ? Ui.GREEN : Ui.RED, true);
            pf.setGravity(Gravity.CENTER);
            card.addView(pf, Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        }
        root.addView(card, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));
        if (!preview()) root.addView(Ui.btn(a, "🏆  View leaderboard", Ui.B_OUTLINE, v -> a.openLeaderboard(pkgId, examId)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));
        root.addView(Ui.tv(a, "Review", 16, Ui.TEXT, true), Ui.lpm(a, MATCH, WRAP, 2, 0, 0, 8));
        for (int i = 0; i < total; i++) {
            Mcq.Q q = qs.get(i);
            int g = i < given.length ? given[i] : -1;
            boolean right = g == q.ans;
            LinearLayout c = Ui.card(a);
            c.addView(Ui.tv(a, (i + 1) + ". " + q.q, 14.5f, Ui.TEXT, true));
            String mine = g < 0 ? "Not answered" : "Your answer: " + Mcq.letter(g) + ") " + q.opts.get(g);
            c.addView(Ui.tv(a, (g < 0 ? "– " : right ? "✔ " : "✘ ") + mine, 13.5f, g < 0 ? Ui.SUB : right ? Ui.GREEN : Ui.RED, true), Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 0));
            if (!right) c.addView(Ui.tv(a, "Correct: " + Mcq.letter(q.ans) + ") " + q.opts.get(q.ans), 13.5f, Ui.GREEN, true), Ui.lpm(a, MATCH, WRAP, 0, 2, 0, 0));
            if (!q.exp.isEmpty()) c.addView(Ui.tv(a, "💡 " + q.exp, 12.5f, Ui.SUB, false), Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 0));
            root.addView(c, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        }
        if (preview() && sub == null) root.addView(Ui.btn(a, "Try again", Ui.B_OUTLINE, v -> { reviewAns = null; render(); }));
    }

    // ── Written ──
    private TextView wTimer;
    private boolean wTimerOn = false;

    private static String hms(int sec) {
        sec = Math.max(0, sec);
        return String.format(java.util.Locale.US, "%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60);
    }

    private void startWrittenTimer() {
        if (wTimerOn || ex.minutes <= 0 || sub != null) return;
        wTimerOn = true;
        left = ex.minutes * 60;
        stopTimer();
        tick = new Runnable() {
            @Override public void run() {
                if (sub != null && !editing) return;
                left--;
                if (wTimer != null) wTimer.setText("⏱  " + hms(left));
                if (left <= 0) {
                    a.toast("Time is up");
                    if (!mine.isEmpty() && !busy && !uploading) submitWritten(); else render();
                    return;
                }
                ui.postDelayed(this, 1000);
            }
        };
        ui.postDelayed(tick, 1000);
    }

    private TextView softBtn(String text, View.OnClickListener l) {
        TextView b = Ui.tv(a, text, 17, 0xFF1F2430, false);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.bg(a, 0xFFFAF7FB, 40, 0xFFD9D4DD));
        b.setPadding(0, Ui.dp(a, 18), 0, Ui.dp(a, 18));
        Ui.pressFx(b);
        b.setOnClickListener(l);
        return b;
    }

    private void written() {
        final boolean live = ex.st() == 0;
        if (ex.st() == 1) {
            root.addView(Ui.tv(a, ex.title, 20, Ui.TEXT, true), Ui.lpm(a, MATCH, WRAP, 2, 0, 0, 8));
            root.addView(Ui.tv(a, "The question paper opens when the exam starts." + (ex.when().isEmpty() ? "" : "\nSchedule: " + ex.when()), 14, Ui.SUB, false));
            return;
        }
        if (sub == null) startWrittenTimer();

        // timer + mode
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        wTimer = Ui.tv(a, "⏱  " + (ex.minutes > 0 ? hms(left > 0 || wTimerOn ? left : ex.minutes * 60) : "--:--:--"), 24, 0xFF1F2430, false);
        top.addView(wTimer, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView badge = Ui.tv(a, live ? "Live" : "Practice", 16, 0xFF4B5563, false);
        badge.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 18), Ui.dp(a, 8));
        badge.setBackground(Ui.bg(a, 0xFFECE8EE, 20, 0));
        top.addView(badge);
        root.addView(top, Ui.lpm(a, MATCH, WRAP, 4, 6, 4, 14));

        // questions
        LinearLayout qc = new LinearLayout(a);
        qc.setOrientation(LinearLayout.VERTICAL);
        qc.setBackground(Ui.bg(a, 0xFFF6F2F7, 24, 0xFFEDE9EE));
        qc.setPadding(Ui.dp(a, 18), Ui.dp(a, 20), Ui.dp(a, 18), Ui.dp(a, 18));
        qc.addView(Ui.tv(a, "লিখিত প্রশ্ন", 26, 0xFF1F2430, true), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        List<String[]> wq = ex.wqList();
        for (int i = 0; i < wq.size(); i++) {
            qc.addView(Ui.tv(a, String.format(java.util.Locale.US, "%02d", i + 1), 21, 0xFF1F2430, false), Ui.lpm(a, MATCH, WRAP, 0, 12, 0, 4));
            if (!wq.get(i)[0].isEmpty()) {
                TextView qt = Ui.tv(a, wq.get(i)[0], 17, 0xFF1F2430, false);
                qt.setLineSpacing(0, 1.25f);
                qc.addView(qt, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
            }
            for (String u : lines(wq.get(i)[1])) qc.addView(qImage(u), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        }
        List<String> qimgs = ex.imgList();
        for (String u : qimgs) qc.addView(qImage(u), Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 8));
        if (wq.isEmpty() && qimgs.isEmpty()) qc.addView(Ui.tv(a, "No questions have been added yet.", 14, Ui.SUB, false));
        root.addView(qc, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 18));

        if (preview()) { root.addView(Ui.tv(a, "Admin preview — students upload photos of their written answers here.", 13.5f, Ui.SUB, false)); return; }
        boolean graded = sub != null && !str(sub, "marks").isEmpty();
        if (sub != null && !editing) {
            LinearLayout c = Ui.card(a);
            c.addView(Ui.tv(a, graded ? "Marks: " + str(sub, "marks") : "✔ Submitted — waiting for the teacher to check", 16, graded ? Ui.ACCENT2 : Ui.GREEN, true));
            if (!str(sub, "remark").isEmpty()) c.addView(Ui.tv(a, "Teacher’s remark: " + str(sub, "remark"), 13.5f, Ui.TEXT, false), Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 0));
            root.addView(c, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
            for (final String u : lines(str(sub, "imgs"))) root.addView(thumb(u, false), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
            if (!graded && live) root.addView(Ui.btn(a, "Replace my answer photos", Ui.B_OUTLINE, v -> { mine.clear(); mine.addAll(lines(str(sub, "imgs"))); editing = true; render(); }));
            return;
        }
        if (needLogin()) return;
        if (ex.minutes > 0 && wTimerOn && left <= 0) {
            root.addView(Ui.tv(a, "⏰  Time is up — answers can no longer be submitted.", 15, Ui.RED, true));
            return;
        }
        root.addView(Ui.tv(a, "Upload photos of your written answers.", 17, 0xFF4B5563, false), Ui.lpm(a, MATCH, WRAP, 2, 0, 0, 14));
        root.addView(softBtn(uploading ? "Uploading…" : "Gallery", v -> addPhoto(false)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        root.addView(softBtn("Camera", v -> addPhoto(true)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));
        root.addView(Ui.tv(a, mine.size() + " photo" + (mine.size() == 1 ? "" : "s") + " added", 16, 0xFF1F2430, false), Ui.lpm(a, MATCH, WRAP, 4, 0, 0, 10));
        for (int i = 0; i < mine.size(); i++) root.addView(thumb(mine.get(i), true), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        TextView submit = Ui.tv(a, busy ? "Submitting…" : "Submit written", 18, Ui.WHITE, true);
        submit.setGravity(Gravity.CENTER);
        submit.setBackground(Ui.bg(a, PackageDetailScreen.DARK_GREEN, 40, 0));
        submit.setPadding(0, Ui.dp(a, 20), 0, Ui.dp(a, 20));
        Ui.pressFx(submit);
        submit.setOnClickListener(v -> submitWritten());
        root.addView(submit, Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
    }

    private View qImage(final String u) {
        ImageView iv = new ImageView(a);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setBackgroundColor(Ui.WHITE);
        iv.setMinimumHeight(Ui.dp(a, 120));
        HomeCards.load(iv, u);
        iv.setOnClickListener(v -> zoom(a, u));
        return iv;
    }

    private View thumb(final String url, final boolean removable) {
        FrameLayout f = new FrameLayout(a);
        ImageView iv = new ImageView(a);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setBackground(Ui.bg(a, Ui.CARD2, 12, Ui.BORDER));
        iv.setMinimumHeight(Ui.dp(a, 120));
        HomeCards.load(iv, url);
        iv.setOnClickListener(v -> zoom(a, url));
        f.addView(iv, new FrameLayout.LayoutParams(MATCH, WRAP));
        if (removable) {
            TextView x = Ui.tv(a, "✕", 16, Ui.WHITE, true);
            x.setGravity(Gravity.CENTER);
            x.setBackground(Ui.circle(0xCC000000));
            x.setOnClickListener(v -> { mine.remove(url); render(); });
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(a, 34), Ui.dp(a, 34), Gravity.END | Gravity.TOP);
            p.setMargins(0, Ui.dp(a, 6), Ui.dp(a, 6), 0);
            f.addView(x, p);
        }
        return f;
    }

    private void addPhoto(boolean camera) {
        if (uploading) return;
        NativeHomeActivity.PickCb cb = uri -> {
            uploading = true;
            render();
            final android.content.Context app = a.getApplicationContext();
            Store.async(() -> {
                Cloud.Meta meta = Cloud.meta(app, uri);
                if (meta.size > Cloud.MAX_BYTES) throw new Exception("File is too large");
                return Cloud.upload(app, uri, meta, pct -> { });
            }, (Cloud.Result r, Exception e) -> {
                uploading = false;
                if (e != null || r == null) { a.toast("Upload failed — try again"); render(); return; }
                mine.add(r.url);
                render();
            });
        };
        if (camera) a.capturePhoto(cb); else a.pickFile("image/*", cb);
    }

    private void submitWritten() {
        if (busy || uploading) return;
        if (mine.isEmpty()) { a.toast("Add at least one photo of your answer"); return; }
        busy = true;
        render();
        final Map<String, Object> d = new LinkedHashMap<>();
        d.put("type", "xsub");
        d.put("kind", "written");
        d.put("examId", examId);
        d.put("pkgId", pkgId);
        d.put("examTitle", ex.title);
        d.put("mobile", Store.sessionMobile);
        Store.Member me = Store.curMember();
        d.put("name", me == null || me.name.isEmpty() ? Store.sessionMobile : me.name);
        d.put("at", Long.valueOf(System.currentTimeMillis()));
        d.put("imgs", join(mine));
        d.put("late", Boolean.valueOf(ex.st() != 0));
        d.put("marks", "");
        d.put("remark", "");
        Store.async(() -> { Fs.set(subId(), d); return Boolean.TRUE; }, (Boolean ok, Exception e) -> {
            busy = false;
            if (e != null) { a.toast("Could not submit — check your internet and try again"); render(); return; }
            sub = d;
            editing = false;
            mine.clear();
            a.toast("Answer submitted");
            render();
        });
    }

    // ── helpers ──
    static void zoom(final NativeHomeActivity a, String url) {
        final Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout f = new FrameLayout(a);
        f.setBackgroundColor(0xFF000000);
        ZoomImageView z = new ZoomImageView(a);
        f.addView(z, new FrameLayout.LayoutParams(MATCH, MATCH));
        HomeCards.load(z, url);
        TextView x = Ui.tv(a, "✕", 20, Ui.WHITE, true);
        x.setGravity(Gravity.CENTER);
        x.setBackground(Ui.circle(0x99000000));
        x.setOnClickListener(v -> d.dismiss());
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44), Gravity.END | Gravity.TOP);
        p.setMargins(0, Ui.dp(a, 36), Ui.dp(a, 14), 0);
        f.addView(x, p);
        d.setContentView(f);
        d.show();
    }

    static List<String> lines(String s) {
        List<String> l = new ArrayList<>();
        if (s != null) for (String x : s.split("\n")) if (!x.trim().isEmpty()) l.add(x.trim());
        return l;
    }

    static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) sb.append(sb.length() == 0 ? "" : "\n").append(s);
        return sb.toString();
    }

    static String str(Map<String, Object> m, String k) {
        Object o = m == null ? null : m.get(k);
        return o instanceof String ? (String) o : "";
    }

    static int[] parseAns(String s, int n) {
        int[] r = new int[n];
        java.util.Arrays.fill(r, -1);
        String[] p = s.split(",");
        for (int i = 0; i < n && i < p.length; i++) {
            try { r[i] = Integer.parseInt(p[i].trim()); } catch (Exception ignored) { }
        }
        return r;
    }

    static String fmt(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.format(java.util.Locale.US, "%.2f", v);
    }

    private static String clock(int s) {
        s = Math.max(0, s);
        return String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60);
    }
}
