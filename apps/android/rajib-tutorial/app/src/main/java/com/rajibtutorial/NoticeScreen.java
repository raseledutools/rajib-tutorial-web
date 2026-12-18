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
        render();
        return true;
    }

    private void render() {
        root.removeAllViews();
        View back = PackageDetailScreen.header(a, "Routine / notice");
        root.addView(back, Ui.lpm(a, MATCH, WRAP, -8, 0, 0, 14));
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
