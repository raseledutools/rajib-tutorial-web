package com.rajibtutorial;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Courses tab: header, three care tabs, subject filter, "Buy all courses", 2-column grid. */
final class CoursesScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final String[][] TABS = {{"job", "Job Care"}, {"duet", "Admission\nCare"}, {"diploma", "Academic\nCare"}};

    private final NativeHomeActivity a;
    private LinearLayout root;
    private String cat, subject = "";
    private int bg, ink, muted, line;

    CoursesScreen(NativeHomeActivity host, String category) { a = host; cat = category; }

    @Override
    View build() {
        boolean dk = PinkHomeScreen.isDark(a);
        bg = dk ? 0xFF17121A : 0xFFFFFFFF;
        ink = dk ? 0xFFF6EAEE : 0xFF2A1B20;
        muted = dk ? 0xFFB9A4AC : 0xFF8A737B;
        line = dk ? 0x33FFFFFF : 0x33E5486F;
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(bg);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 24));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));
        render();
        return sv;
    }

    @Override
    void refresh() { if (root != null) render(); }

    private TextView centered(String s, float size, int color) {
        TextView t = Ui.tv(a, s, size, color, true);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private GradientDrawable brand(int radius) {
        return Ui.grad(a, PinkHomeScreen.PINK, PinkHomeScreen.CORAL, radius);
    }

    private void render() {
        root.removeAllViews();

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.TOP);
        LinearLayout titles = new LinearLayout(a);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.tv(a, "EXPLORE & LEARN", 11, muted, true));
        titles.addView(Ui.tv(a, "Courses", 24, ink, true));
        titles.addView(Ui.tv(a, "Learn new skills and boost your future", 13, muted, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView search = centered("🔍", 18, ink);
        search.setOnClickListener(v -> a.openSearch());
        head.addView(search, new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40)));
        TextView filter = centered("☰", 20, ink);
        filter.setOnClickListener(v -> pickSubject());
        head.addView(filter, new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40)));
        root.addView(head);

        LinearLayout tabs = new LinearLayout(a);
        for (final String[] t : TABS) {
            boolean on = t[0].equals(cat);
            TextView v = centered(t[1], 12.5f, on ? Ui.WHITE : ink);
            v.setBackground(on ? brand(14) : Ui.bg(a, bg, 14, line));
            Ui.pressFx(v);
            v.setOnClickListener(x -> { cat = t[0]; subject = ""; render(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(a, 60), 1f);
            p.setMargins(Ui.dp(a, 4), 0, Ui.dp(a, 4), 0);
            tabs.addView(v, p);
        }
        root.addView(tabs, Ui.lpm(a, MATCH, WRAP, 0, 14, 0, 12));

        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView all = centered("All", 14, subject.isEmpty() ? Ui.WHITE : ink);
        all.setBackground(subject.isEmpty() ? brand(12) : Ui.bg(a, bg, 12, line));
        all.setOnClickListener(v -> { subject = ""; render(); });
        row.addView(all, Ui.lpm(a, Ui.dp(a, 56), Ui.dp(a, 42), 0, 0, 10, 0));
        TextView sel = Ui.tv(a, (subject.isEmpty() ? "Select subject" : subject) + "  ▾", 14, subject.isEmpty() ? muted : ink, false);
        sel.setGravity(Gravity.CENTER_VERTICAL);
        sel.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), 0);
        sel.setBackground(Ui.bg(a, bg, 12, line));
        sel.setOnClickListener(v -> pickSubject());
        row.addView(sel, new LinearLayout.LayoutParams(0, Ui.dp(a, 42), 1f));
        root.addView(row, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        TextView buy = centered("🛍  Buy all courses", 15, Ui.WHITE);
        buy.setBackground(brand(26));
        Ui.pressFx(buy);
        buy.setOnClickListener(v -> a.dialogs.pay());
        root.addView(buy, Ui.lpm(a, MATCH, Ui.dp(a, 50), 0, 0, 0, 14));
        if (Store.adminIn) root.addView(AdminEdit.addBtn(a, "+ Add new course", () -> a.dialogs.course(null)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));

        List<Store.Course> list = new ArrayList<>();
        for (Store.Course c : Store.courses)
            if (cat.equals(c.category) && (subject.isEmpty() || subject.equals(c.subject))) list.add(c);
        if (list.isEmpty()) {
            root.addView(centered(a.loading ? "Loading…" : "No courses here yet.", 14, muted), Ui.lpm(a, MATCH, WRAP, 0, 30, 0, 0));
            return;
        }
        for (int i = 0; i < list.size(); i += 2) {
            LinearLayout r = new LinearLayout(a);
            for (int k = 0; k < 2; k++) {
                View cell = i + k < list.size() ? HomeCards.course(a, list.get(i + k), bg, ink, muted) : new View(a);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1f);
                p.setMargins(Ui.dp(a, 5), 0, Ui.dp(a, 5), 0);
                r.addView(cell, p);
            }
            root.addView(r, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 16));
        }
    }

    private void pickSubject() {
        final List<String> subs = new ArrayList<>();
        for (String d : Store.COURSE_GROUPS) subs.add(d);
        for (Store.Course c : Store.courses)
            if (cat.equals(c.category) && !c.subject.isEmpty() && !subs.contains(c.subject)) subs.add(c.subject);
        final android.app.Dialog dlg = new android.app.Dialog(a);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        boolean dk = PinkHomeScreen.isDark(a);
        float r = Ui.dp(a, 24);
        GradientDrawable g = new GradientDrawable();
        g.setColor(dk ? 0xFF2A2230 : 0xFFF7EFF3);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(g);
        sheet.setPadding(Ui.dp(a, 20), Ui.dp(a, 14), Ui.dp(a, 20), Ui.dp(a, 24));
        for (final String sName : subs) {
            boolean sel = sName.equals(subject);
            LinearLayout item = new LinearLayout(a);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(0, Ui.dp(a, 16), 0, Ui.dp(a, 16));
            TextView t = Ui.tv(a, sName, 17, ink, sel);
            item.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
            if (sel) item.addView(Ui.tv(a, "✓", 20, ink, true), new LinearLayout.LayoutParams(WRAP, WRAP));
            Ui.pressFx(item);
            item.setOnClickListener(v -> { subject = sName; dlg.dismiss(); render(); });
            sheet.addView(item, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        ScrollView sc = new ScrollView(a);
        sc.addView(sheet);
        dlg.setContentView(sc);
        android.view.Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            w.setLayout(MATCH, WRAP);
            w.setGravity(Gravity.BOTTOM);
        }
        dlg.show();
    }
}
