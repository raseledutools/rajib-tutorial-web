package com.rajibtutorial;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Inline admin tools. When the admin is logged in (Store.adminIn) the normal student pages show the same design with
 * small ✎ edit / 🗑 delete buttons on every card and "+ Add" buttons, so content can be edited right where it is shown.
 * For everybody else every helper returns the plain view, so students never see anything extra.
 */
final class AdminEdit {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private AdminEdit() { }

    /** Round floating button used by the overlays and headers. */
    static TextView round(NativeHomeActivity a, String glyph, int color, final Runnable r) {
        TextView t = Ui.tv(a, glyph, 14, Ui.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.circle(color));
        t.setElevation(Ui.dp(a, 3));
        t.setOnClickListener(v -> r.run());
        return t;
    }

    /** Admin only: the card with ✎ (edit) and 🗑 (delete) buttons floating on its top-right corner. */
    static View wrap(NativeHomeActivity a, View card, Runnable edit, Runnable del) {
        if (!Store.adminIn) return card;
        FrameLayout f = new FrameLayout(a);
        f.addView(card, new FrameLayout.LayoutParams(MATCH, WRAP));
        LinearLayout bar = new LinearLayout(a);
        if (edit != null) bar.addView(round(a, "✎", 0xE62563EB, edit), Ui.lpm(a, Ui.dp(a, 32), Ui.dp(a, 32), 0, 0, 6, 0));
        if (del != null) bar.addView(round(a, "🗑", 0xE6E11D48, del), new LinearLayout.LayoutParams(Ui.dp(a, 32), Ui.dp(a, 32)));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.END);
        p.setMargins(0, Ui.dp(a, 6), Ui.dp(a, 6), 0);
        f.addView(bar, p);
        return f;
    }

    /** Full-width "+ Add …" button (only meaningful for the admin: callers check Store.adminIn). */
    static TextView addBtn(NativeHomeActivity a, String label, final Runnable r) {
        return Ui.btn(a, label, Ui.B_OUTLINE, v -> r.run());
    }

    /** Admin only: a small "edit mode" strip with a row of action buttons; null for everybody else. */
    static View toolbar(NativeHomeActivity a, String hint, String[] labels, Runnable[] acts) {
        if (!Store.adminIn) return null;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.bg(a, 0x142563EB, 14, 0x552563EB));
        box.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
        box.addView(Ui.tv(a, "✏️  Admin edit mode" + (hint.isEmpty() ? "" : " — " + hint), 12.5f, 0xFF2563EB, true));
        LinearLayout row = new LinearLayout(a);
        for (int i = 0; i < labels.length; i++) {
            final Runnable r = acts[i];
            row.addView(Ui.smallBtn(a, labels[i], Ui.ACCENT, v -> r.run()), Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
        }
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        box.addView(hs, Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        return box;
    }

    /** Index of an exam inside its package (what the exam dialogs expect), or -1. */
    static int examIdx(String pkgId, String examId) {
        Store.Resource p = Store.findResource(pkgId);
        if (p == null) return -1;
        for (int i = 0; i < p.exams.size(); i++) if (p.exams.get(i).id.equals(examId)) return i;
        return -1;
    }
}
