package com.rajibtutorial;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Ranking of one exam: MCQ by score, written exams by the marks the teacher gave. */
final class LeaderboardScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final NativeHomeActivity a;
    private final String pkgId, examId;
    private LinearLayout root;
    private Store.XExam ex;
    private boolean loading = true;
    private List<Fs.Doc> docs = new ArrayList<>();

    LeaderboardScreen(NativeHomeActivity host, String pkg, String exam) { a = host; pkgId = pkg; examId = exam; }

    @Override
    View build() {
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(0xFFFAF7FB);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 30));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));
        Store.Resource p = Store.findResource(pkgId);
        if (p != null) for (Store.XExam x : p.exams) if (x.id.equals(examId)) ex = x;
        render();
        load();
        return sv;
    }

    @Override
    void refresh() { load(); }

    private static double num(Map<String, Object> m, String k) {
        Object o = m.get(k);
        if (o instanceof Number) return ((Number) o).doubleValue();
        try { return o == null ? -1 : Double.parseDouble(String.valueOf(o).trim()); } catch (Exception e) { return -1; }
    }

    private void load() {
        loading = true;
        render();
        Store.async(() -> Fs.latestWithPrefix("_res_xsub_" + examId + "_", 300), (List<Fs.Doc> l, Exception e) -> {
            loading = false;
            if (e != null) a.toast("Could not load the leaderboard");
            docs = new ArrayList<>();
            final boolean mcq = ex != null && "mcq".equals(ex.type);
            if (l != null) for (Fs.Doc d : l) {
                boolean ok = mcq ? d.data.get("score") instanceof Number : num(d.data, "marks") >= 0;
                if (ok) docs.add(d);
            }
            Collections.sort(docs, (x, y) -> Double.compare(num(y.data, mcq ? "score" : "marks"), num(x.data, mcq ? "score" : "marks")));
            render();
        });
    }

    private void render() {
        root.removeAllViews();
        root.addView(PackageDetailScreen.header(a, "Leaderboard"), Ui.lpm(a, MATCH, WRAP, -8, 0, 0, 10));
        if (ex != null) root.addView(Ui.tv(a, ex.title, 15, 0xFF6B7280, false), Ui.lpm(a, MATCH, WRAP, 6, 0, 0, 14));
        if (loading) { root.addView(Ui.tv(a, "Loading…", 14, 0xFF6B7280, false), Ui.lpm(a, MATCH, WRAP, 6, 0, 0, 0)); return; }
        if (docs.isEmpty()) {
            root.addView(Ui.tv(a, "No results yet. Rankings appear here as students finish (written exams: after the teacher gives marks).", 14.5f, 0xFF6B7280, false), Ui.lpm(a, MATCH, WRAP, 6, 0, 0, 0));
            return;
        }
        final boolean mcq = ex != null && "mcq".equals(ex.type);
        for (int i = 0; i < docs.size(); i++) {
            Map<String, Object> d = docs.get(i).data;
            boolean me = Store.sessionMobile != null && Store.sessionMobile.equals(ExamTakeScreen.str(d, "mobile"));
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.bg(a, me ? 0xFFE6F2EE : Ui.WHITE, 18, me ? 0xFF14532D : 0xFFEDE9EE));
            row.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
            String rank = i == 0 ? "🥇" : i == 1 ? "🥈" : i == 2 ? "🥉" : String.valueOf(i + 1);
            TextView rk = Ui.tv(a, rank, i < 3 ? 22 : 16, 0xFF1F2430, true);
            rk.setGravity(Gravity.CENTER);
            row.addView(rk, new LinearLayout.LayoutParams(Ui.dp(a, 40), WRAP));
            String nm = ExamTakeScreen.str(d, "name");
            if (nm.isEmpty()) nm = "Student";
            TextView name = Ui.tv(a, nm + (me ? "  (you)" : ""), 16, 0xFF1F2430, true);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(0, WRAP, 1f));
            String sc = mcq ? ExamTakeScreen.fmt(num(d, "score")) + " / " + (int) num(d, "total") : ExamTakeScreen.str(d, "marks");
            row.addView(Ui.tv(a, sc, 17, 0xFF14532D, true));
            root.addView(row, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        }
    }
}
