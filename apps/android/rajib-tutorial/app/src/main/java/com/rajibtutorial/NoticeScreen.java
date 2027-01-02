package com.rajibtutorial;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Routine / notice of one exam: a list of notice cards, tap one to read it. */
final class NoticeScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final NativeHomeActivity a;
    private final String pkgId, examId;
    private LinearLayout root;
    private boolean detail = false;
    private int picked = -1;                       // all-notices mode: which card is open

    private boolean all() { return pkgId.isEmpty(); }

    /** All-notices mode: {title, body, exam name, package name} of every exam that has a notice. */
    private java.util.List<String[]> collect() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (Store.Resource p : Store.xpkgs()) for (Store.XExam x : p.exams) {
            String raw = x.notice.trim();
            if (raw.isEmpty()) continue;
            int nl = raw.indexOf('\n');
            out.add(new String[]{nl < 0 ? raw : raw.substring(0, nl).trim(), nl < 0 ? "" : raw.substring(nl + 1).trim(), x.title, p.title});
        }
        return out;
    }

    private View noticeCard(String title, String sub, View.OnClickListener l) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.bg(a, Ui.WHITE, 22, 0xFFEDE9EE));
        c.setElevation(Ui.dp(a, 2));
        c.setPadding(Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16));
        c.addView(Ui.tv(a, "Routine", 13, 0xFF6B7280, false));
        c.addView(Ui.tv(a, title, 18, 0xFF1F2430, false), Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 0));
        if (sub != null && !sub.isEmpty()) c.addView(Ui.tv(a, sub, 12.5f, 0xFF8A8F99, false), Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 0));
        Ui.pressFx(c);
        c.setOnClickListener(l);
        return c;
    }

    private void renderAll() {
        java.util.List<String[]> list = collect();
        if (picked >= list.size()) picked = -1;
        if (list.isEmpty()) {
            root.addView(Ui.tv(a, "No routine or notice has been added yet.", 14.5f, 0xFF6B7280, false), Ui.lpm(a, MATCH, WRAP, 6, 18, 0, 0));
            return;
        }
        if (picked < 0) {
            for (int i = 0; i < list.size(); i++) {
                final int k = i;
                String[] n = list.get(i);
                root.addView(noticeCard(n[0], n[2] + (n[3].isEmpty() ? "" : "  ·  " + n[3]), v -> { picked = k; detail = true; render(); }), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
            }
            return;
        }
        String[] n = list.get(picked);
        root.addView(Ui.tv(a, n[0], 26, 0xFF1F2430, true), Ui.lpm(a, MATCH, WRAP, 6, 6, 0, 6));
        root.addView(Ui.tv(a, n[2] + (n[3].isEmpty() ? "" : "  ·  " + n[3]), 13, 0xFF8A8F99, false), Ui.lpm(a, MATCH, WRAP, 6, 0, 0, 14));
        if (!n[1].isEmpty()) {
            TextView t = Ui.tv(a, n[1], 17, 0xFF1F2430, false);
            t.setLineSpacing(0, 1.35f);
            t.setTextIsSelectable(true);
            root.addView(t, Ui.lpm(a, MATCH, WRAP, 6, 0, 0, 0));
        }
    }

    NoticeScreen(NativeHomeActivity host, String pkg, String exam) { a = host; pkgId = pkg; examId = exam; }

    @Override
    View build() {
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(0xFFFAF7FB);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 30));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));
        render();
        return sv;
    }

    @Override
    boolean onBack() {
        if (!detail) return false;
        detail = false;
        picked = -1;
        render();
        return true;
    }

    private void render() {
        root.removeAllViews();
        View back = PackageDetailScreen.header(a, "Routine / notice");
        root.addView(back, Ui.lpm(a, MATCH, WRAP, -8, 0, 0, 14));
        if (all()) { renderAll(); return; }
        Store.Resource p = Store.findResource(pkgId);
        Store.XExam ex = null;
        if (p != null) for (Store.XExam x : p.exams) if (x.id.equals(examId)) ex = x;
        String raw = ex == null ? "" : ex.notice.trim();
        if (raw.isEmpty()) {
            root.addView(Ui.tv(a, "No routine or notice has been added for this exam yet.", 14.5f, 0xFF6B7280, false), Ui.lpm(a, MATCH, WRAP, 6, 18, 0, 0));
            return;
        }
        int nl = raw.indexOf('\n');
        String title = nl < 0 ? raw : raw.substring(0, nl).trim();
        String body = nl < 0 ? "" : raw.substring(nl + 1).trim();
        if (!detail) {
            LinearLayout c = new LinearLayout(a);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setBackground(Ui.bg(a, Ui.WHITE, 22, 0xFFEDE9EE));
            c.setPadding(Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16));
            c.addView(Ui.tv(a, "Routine", 13, 0xFF6B7280, false));
            c.addView(Ui.tv(a, title, 18, 0xFF1F2430, false), Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 0));
            Ui.pressFx(c);
            c.setOnClickListener(v -> { detail = true; render(); });
            root.addView(c);
            return;
        }
        root.addView(Ui.tv(a, title, 26, 0xFF1F2430, true), Ui.lpm(a, MATCH, WRAP, 6, 6, 0, 14));
        if (!body.isEmpty()) {
            TextView t = Ui.tv(a, body, 17, 0xFF1F2430, false);
            t.setLineSpacing(0, 1.35f);
            t.setTextIsSelectable(true);
            root.addView(t, Ui.lpm(a, MATCH, WRAP, 6, 0, 0, 0));
        }
    }
}
