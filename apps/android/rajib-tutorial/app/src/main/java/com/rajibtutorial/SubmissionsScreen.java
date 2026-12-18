package com.rajibtutorial;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Admin: everything students submitted for one exam (MCQ scores, written answer photos) + marking. */
final class SubmissionsScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final NativeHomeActivity a;
    private final String pkgId, examId;
    private LinearLayout root;
    private Store.XExam ex;
    private List<Fs.Doc> docs = new ArrayList<>();
    private boolean loading = true;

    SubmissionsScreen(NativeHomeActivity host, String pkg, String exam) { a = host; pkgId = pkg; examId = exam; }

    @Override
    View build() {
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(Ui.BG2);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 24));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));
        Store.Resource p = Store.findResource(pkgId);
        if (p != null) for (Store.XExam x : p.exams) if (x.id.equals(examId)) ex = x;
        load();
        return sv;
    }

    @Override
    void refresh() { load(); }

    private void load() {
        loading = true;
        render();
        Store.async(() -> Fs.latestWithPrefix("_res_xsub_" + examId + "_", 300), (List<Fs.Doc> l, Exception e) -> {
            loading = false;
            if (e != null) a.toast("Could not load submissions");
            docs = l == null ? new ArrayList<Fs.Doc>() : l;
            final boolean mcq = ex != null && "mcq".equals(ex.type);
            Collections.sort(docs, (x, y) -> mcq ? Double.compare(num(y.data, "score"), num(x.data, "score")) : Long.compare((long) num(y.data, "at"), (long) num(x.data, "at")));
            render();
        });
    }

    private void render() {
        root.removeAllViews();
        root.addView(Ui.btn(a, "‹ Back", Ui.B_GHOST, v -> a.onBackPressed()));
        if (ex == null) { root.addView(Ui.tv(a, "Exam not found.", 14, Ui.SUB, false)); return; }
        root.addView(Ui.tv(a, ex.title, 20, Ui.TEXT, true), Ui.lpm(a, MATCH, WRAP, 2, 8, 0, 0));
        boolean mcq = "mcq".equals(ex.type);
        int pending = 0;
        for (Fs.Doc d : docs) if (!mcq && ExamTakeScreen.str(d.data, "marks").isEmpty()) pending++;
        root.addView(Ui.tv(a, loading ? "Loading…" : docs.size() + " submission" + (docs.size() == 1 ? "" : "s")
            + (mcq ? " · highest score first" : " · " + pending + " not checked yet"), 13, Ui.SUB, false), Ui.lpm(a, MATCH, WRAP, 2, 2, 0, 10));
        if (!loading && docs.isEmpty()) root.addView(Ui.tv(a, "No one has submitted yet.", 14, Ui.SUB, false));
        int rank = 0;
        for (final Fs.Doc d : docs) {
            rank++;
            LinearLayout c = Ui.card(a);
            c.setOrientation(LinearLayout.HORIZONTAL);
            c.setGravity(android.view.Gravity.CENTER_VERTICAL);
            LinearLayout t = new LinearLayout(a);
            t.setOrientation(LinearLayout.VERTICAL);
            String name = ExamTakeScreen.str(d.data, "name");
            t.addView(Ui.tv(a, (mcq ? rank + ".  " : "") + (name.isEmpty() ? ExamTakeScreen.str(d.data, "mobile") : name), 15, Ui.TEXT, true));
            t.addView(Ui.tv(a, ExamTakeScreen.str(d.data, "mobile") + " · " + CourseDetailScreen.when((long) num(d.data, "at")), 12, Ui.SUB, false));
            c.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
            String right;
            if (mcq) right = ExamTakeScreen.fmt(num(d.data, "score")) + " / " + (long) num(d.data, "total");
            else right = ExamTakeScreen.str(d.data, "marks").isEmpty() ? "To check" : ExamTakeScreen.str(d.data, "marks");
            c.addView(Ui.tv(a, right, 15, mcq || !ExamTakeScreen.str(d.data, "marks").isEmpty() ? Ui.ACCENT2 : Ui.RED, true));
            Ui.pressFx(c);
            c.setOnClickListener(v -> detail(d));
            root.addView(c, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        }
    }

    private void detail(final Fs.Doc d) {
        final boolean mcq = "mcq".equals(ex.type);
        String name = ExamTakeScreen.str(d.data, "name");
        final Ui.Modal m = new Ui.Modal(a, name.isEmpty() ? ExamTakeScreen.str(d.data, "mobile") : name,
            ExamTakeScreen.str(d.data, "mobile") + " · " + CourseDetailScreen.when((long) num(d.data, "at")));
        final Ui.Field marks = Ui.field(a, "Marks", "e.g. 38 / 50", Ui.IN_PLAIN);
        final Ui.Field remark = Ui.field(a, "Remark for the student (optional)", "e.g. Good work, improve the diagram", Ui.IN_MULTI);
        if (mcq) {
            m.add(Ui.tv(a, "Score: " + ExamTakeScreen.fmt(num(d.data, "score")) + " / " + (long) num(d.data, "total")
                + "\n✔ " + (long) num(d.data, "correct") + " correct   ✘ " + (long) num(d.data, "wrong") + " wrong", 15, Ui.TEXT, true));
        } else {
            for (final String u : ExamTakeScreen.lines(ExamTakeScreen.str(d.data, "imgs"))) {
                android.widget.ImageView iv = new android.widget.ImageView(a);
                iv.setAdjustViewBounds(true);
                iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                iv.setBackground(Ui.bg(a, Ui.CARD2, 12, Ui.BORDER));
                iv.setMinimumHeight(Ui.dp(a, 120));
                HomeCards.load(iv, u);
                iv.setOnClickListener(v -> ExamTakeScreen.zoom(a, u));
                m.addSpaced(iv, 8);
            }
            m.addSpaced(Ui.tv(a, "Tap a photo to zoom.", 12, Ui.SUB, false), 4);
            marks.et.setText(ExamTakeScreen.str(d.data, "marks"));
            remark.et.setText(ExamTakeScreen.str(d.data, "remark"));
            m.addSpaced(marks.root, 12).add(remark.root);
            m.col("Save marks", Ui.B_PRIMARY, v -> {
                final Map<String, Object> u = new LinkedHashMap<>();
                u.put("marks", marks.text());
                u.put("remark", remark.text());
                u.put("gradedAt", Long.valueOf(System.currentTimeMillis()));
                Store.async(() -> { Fs.update(d.id, u); return Boolean.TRUE; }, (Boolean ok, Exception e) -> {
                    if (e != null) { a.toast("Save failed"); return; }
                    a.toast("Saved");
                    m.dismiss();
                    load();
                });
            });
        }
        m.col(mcq ? "Delete result (student can retake)" : "Delete submission (student can submit again)", Ui.B_RED, v ->
            a.dialogs.confirm("Delete this submission?", "The student will be able to take / submit this exam again.", () ->
                Store.async(() -> { Fs.delete(d.id); return Boolean.TRUE; }, (Boolean ok, Exception e) -> {
                    if (e != null) { a.toast("Delete failed"); return; }
                    m.dismiss();
                    load();
                })));
        m.col("Close", Ui.B_GHOST, v -> m.dismiss());
        m.show();
    }

    private static double num(Map<String, Object> m, String k) {
        Object o = m.get(k);
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }
}
