package com.rajibtutorial;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Courses tab: header, three care tabs, subject filter, "Buy all courses", 2-column grid (dark-teal glass style). */
final class CoursesScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final String[][] TABS = {{"job", "Job Care"}, {"duet", "Admission\nCare"}, {"diploma", "Academic\nCare"}};
    private static final int[] TAB_ICONS = {R.drawable.ic_h_job, R.drawable.ic_h_cap, R.drawable.ic_h_bookopen};
    /** Dark teal used for the selected tab, chip and "Buy all courses" button (matches the reference design). */
    static final int DARK = 0xFF0E2A26;

    private final NativeHomeActivity a;
    private LinearLayout root;
    private String cat, subject = "";
    private boolean dk;
    private int cardBg, ink, muted, glass, onDark;

    CoursesScreen(NativeHomeActivity host, String category) { a = host; cat = category; }

    @Override
    View build() {
        dk = PinkHomeScreen.isDark(a);
        cardBg = dk ? 0xFF241C28 : 0xFFFFFFFF;
        ink = dk ? 0xFFF3ECEF : 0xFF14201E;
        muted = dk ? 0xFFB3A8AD : 0xFF6B6F6E;
        glass = dk ? 0x22FFFFFF : 0xB3FFFFFF;          // translucent "glass" chips
        onDark = Ui.WHITE;
        ScrollView sv = new ScrollView(a);
        sv.setBackground(Ui.grad(a, dk ? 0xFF241B27 : 0xFFEADCE2, dk ? 0xFF17121A : 0xFFFFFFFF, 0));
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 24));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));
        render();
        return sv;
    }

    @Override
    void refresh() { if (root != null) render(); }

    private TextView centered(String s, float size, int color, boolean bold) {
        TextView t = Ui.tv(a, s, size, color, bold);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private ImageView icon(int res, int tint, float dp) {
        ImageView v = new ImageView(a);
        v.setImageResource(res);
        v.setColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_IN);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, dp), Ui.dp(a, dp)));
        return v;
    }

    /** Round touch target (44dp) with a centred icon, used for search / menu in the header. */
    private FrameLayout iconBtn(int res, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(a);
        ImageView v = icon(res, ink, 22);
        f.addView(v, new FrameLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22), Gravity.CENTER));
        Ui.pressFx(f);
        f.setOnClickListener(l);
        return f;
    }

    private void render() {
        root.removeAllViews();

        // ── Header: titles on the left, search + menu vertically centred on the right ──
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(a);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView eyebrow = Ui.tv(a, "EXPLORE & LEARN", 11.5f, muted, true);
        eyebrow.setLetterSpacing(0.12f);
        titles.addView(eyebrow);
        titles.addView(Ui.tv(a, "Courses", 28, ink, true), Ui.lpm(a, WRAP, WRAP, 0, 2, 0, 0));
        TextView sub = Ui.tv(a, "Learn new skills and boost your future", 13.5f, muted, false);
        sub.setMaxWidth(Ui.dp(a, 230));
        titles.addView(sub, Ui.lpm(a, WRAP, WRAP, 0, 4, 0, 0));
        head.addView(titles, new LinearLayout.LayoutParams(0, WRAP, 1f));
        head.addView(iconBtn(R.drawable.ic_h_search, v -> a.openSearch()), new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)));
        head.addView(iconBtn(R.drawable.ic_h_menu, v -> pickSubject()), new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)));
        root.addView(head);

        // ── Three care tabs: equal width, icon above label, icons on one line ──
        LinearLayout tabs = new LinearLayout(a);
        for (int i = 0; i < TABS.length; i++) {
            final String[] t = TABS[i];
            boolean on = t[0].equals(cat);
            int fg = on ? onDark : ink;
            LinearLayout v = new LinearLayout(a);
            v.setOrientation(LinearLayout.VERTICAL);
            v.setGravity(Gravity.CENTER);
            v.setBackground(Ui.bg(a, on ? DARK : glass, 22, 0));
            v.addView(icon(TAB_ICONS[i], fg, 24));
            TextView lb = centered(t[1], 13, fg, on);
            lb.setMinLines(2);
            v.addView(lb, Ui.lpm(a, WRAP, WRAP, 0, 6, 0, 0));
            Ui.pressFx(v);
            v.setOnClickListener(x -> { cat = t[0]; subject = ""; render(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(a, 92), 1f);
            p.setMargins(i == 0 ? 0 : Ui.dp(a, 5), 0, i == TABS.length - 1 ? 0 : Ui.dp(a, 5), 0);
            tabs.addView(v, p);
        }
        root.addView(tabs, Ui.lpm(a, MATCH, WRAP, 0, 18, 0, 16));

        // ── Filter row: "All" chip + subject dropdown, same height and baseline ──
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean allOn = subject.isEmpty();
        TextView all = centered("All", 15, allOn ? onDark : ink, true);
        all.setBackground(Ui.bg(a, allOn ? DARK : glass, 22, 0));
        Ui.pressFx(all);
        all.setOnClickListener(v -> { subject = ""; render(); });
        row.addView(all, Ui.lpm(a, Ui.dp(a, 64), Ui.dp(a, 44), 0, 0, 10, 0));
        LinearLayout sel = new LinearLayout(a);
        sel.setGravity(Gravity.CENTER_VERTICAL);
        sel.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 14), 0);
        sel.setBackground(Ui.bg(a, allOn ? glass : DARK, 22, 0));
        int sf = allOn ? ink : onDark;
        sel.addView(icon(R.drawable.ic_h_qbank, sf, 18));
        TextView st = Ui.tv(a, allOn ? "Select subject" : subject, 15, sf, true);
        st.setSingleLine(true);
        st.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sel.addView(st, new LinearLayout.LayoutParams(0, WRAP, 1f));
        ((LinearLayout.LayoutParams) st.getLayoutParams()).setMargins(Ui.dp(a, 10), 0, Ui.dp(a, 8), 0);
        sel.addView(Ui.tv(a, "▾", 15, sf, false));
        Ui.pressFx(sel);
        sel.setOnClickListener(v -> pickSubject());
        row.addView(sel, new LinearLayout.LayoutParams(0, Ui.dp(a, 44), 1f));
        root.addView(row, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));

        // ── Buy all courses: full-width dark pill with bag icon ──
        LinearLayout buy = new LinearLayout(a);
        buy.setGravity(Gravity.CENTER);
        buy.setBackground(Ui.bg(a, DARK, 28, 0));
        buy.addView(icon(R.drawable.ic_h_bag, onDark, 20));
        buy.addView(Ui.tv(a, "Buy all courses", 16, onDark, true), Ui.lpm(a, WRAP, WRAP, 10, 0, 0, 0));
        Ui.pressFx(buy);
        buy.setOnClickListener(v -> a.dialogs.pay());
        root.addView(buy, Ui.lpm(a, MATCH, Ui.dp(a, 54), 0, 0, 0, 16));
        if (Store.adminIn) root.addView(AdminEdit.addBtn(a, "+ Add new course", () -> a.dialogs.course(null)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));

        List<Store.Course> list = new ArrayList<>();
        for (Store.Course c : Store.courses)
            if (cat.equals(c.category) && (subject.isEmpty() || subject.equals(c.subject))) list.add(c);
        if (list.isEmpty()) {
            root.addView(centered(a.loading ? "Loading…" : "No courses here yet.", 14, muted, false), Ui.lpm(a, MATCH, WRAP, 0, 30, 0, 0));
            return;
        }
        for (int i = 0; i < list.size(); i += 2) {
            LinearLayout r = new LinearLayout(a);
            for (int k = 0; k < 2; k++) {
                View cell = i + k < list.size() ? HomeCards.course(a, list.get(i + k), cardBg, ink, muted) : new View(a);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1f);
                p.setMargins(Ui.dp(a, 5), 0, Ui.dp(a, 5), 0);
                r.addView(cell, p);
            }
            root.addView(r, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 16));
        }
    }

    private void pickSubject() {
        final List<String> subs = Store.menuFor(cat);
        for (Store.Course c : Store.courses)
            if (cat.equals(c.category) && !c.subject.isEmpty() && !subs.contains(c.subject) && !isOtherMenu(c.subject)) subs.add(c.subject);
        final List<String> menu = Store.menuFor(cat);   // the entries the admin can rename / delete
        final android.app.Dialog dlg = new android.app.Dialog(a);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        float r = Ui.dp(a, 28);
        GradientDrawable g = new GradientDrawable();
        g.setColor(dk ? 0xFF2A2230 : 0xFFF6F0F3);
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
            final int mi = menu.indexOf(sName);
            if (Store.adminIn && mi >= 0) {
                item.addView(AdminEdit.round(a, "✎", 0xE62563EB, () -> { dlg.dismiss(); a.dialogs.courseMenuItem(cat, menu, mi, () -> render()); }),
                    Ui.lpm(a, Ui.dp(a, 32), Ui.dp(a, 32), 10, 0, 6, 0));
                item.addView(AdminEdit.round(a, "🗑", 0xE6E11D48, () -> {
                    dlg.dismiss();
                    a.dialogs.confirm("Delete menu option?", "\"" + sName + "\" will be removed from this menu. Courses keep their subject.", () -> {
                        List<String> next = new ArrayList<>(menu);
                        next.remove(mi);
                        if (sName.equals(subject)) subject = "";
                        a.dialogs.saveCourseMenu(cat, next, () -> render());
                    });
                }), new LinearLayout.LayoutParams(Ui.dp(a, 32), Ui.dp(a, 32)));
            }
            Ui.pressFx(item);
            item.setOnClickListener(v -> { subject = sName; dlg.dismiss(); render(); });
            sheet.addView(item, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        if (Store.adminIn)
            sheet.addView(AdminEdit.addBtn(a, "+ Create menu option", () -> { dlg.dismiss(); a.dialogs.courseMenuItem(cat, menu, -1, () -> render()); }),
                Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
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

    /** True when the subject belongs to another category's menu (so it is not listed in this one). */
    private boolean isOtherMenu(String s) {
        for (String k : new String[]{"job", "duet", "diploma"}) if (!k.equals(cat) && Store.menuFor(k).contains(s)) return true;
        return false;
    }
}
