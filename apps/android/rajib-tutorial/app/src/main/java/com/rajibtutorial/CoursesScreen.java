package com.rajibtutorial;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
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
                View cell = i + k < list.size() ? card(list.get(i + k)) : new View(a);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1f);
                p.setMargins(Ui.dp(a, 5), 0, Ui.dp(a, 5), 0);
                r.addView(cell, p);
            }
            root.addView(r, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 16));
        }
    }

    private void pickSubject() {
        final List<String> subs = new ArrayList<>();
        for (Store.Course c : Store.courses)
            if (cat.equals(c.category) && !c.subject.isEmpty() && !subs.contains(c.subject)) subs.add(c.subject);
        if (subs.isEmpty()) { a.toast("No subjects yet"); return; }
        new AlertDialog.Builder(a).setTitle("Select subject")
            .setItems(subs.toArray(new String[0]), (d, i) -> { subject = subs.get(i); render(); })
            .show();
    }

    private View card(final Store.Course c) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        final String title = !c.courseName.isEmpty() ? c.courseName : c.title;

        FrameLayout thumb = new FrameLayout(a);
        thumb.setBackground(brand(14));
        TextView tt = centered(title, 15, Ui.WHITE);
        tt.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        tt.setMaxLines(3);
        thumb.addView(tt, new FrameLayout.LayoutParams(MATCH, MATCH));
        final SharedPreferences fav = a.getSharedPreferences("rf_fav", Context.MODE_PRIVATE);
        final TextView heart = centered(fav.getBoolean(c.id, false) ? "♥" : "♡", 18, PinkHomeScreen.PINK);
        heart.setBackground(Ui.circle(Ui.WHITE));
        heart.setOnClickListener(v -> {
            boolean on = !fav.getBoolean(c.id, false);
            fav.edit().putBoolean(c.id, on).apply();
            heart.setText(on ? "♥" : "♡");
        });
        thumb.addView(heart, new FrameLayout.LayoutParams(Ui.dp(a, 30), Ui.dp(a, 30), Gravity.TOP | Gravity.END));
        box.addView(thumb, new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 104)));

        box.addView(Ui.ellipsized(a, title, 14, ink, true, 2), Ui.lpm(a, MATCH, WRAP, 2, 6, 2, 4));
        LinearLayout price = new LinearLayout(a);
        price.setGravity(Gravity.CENTER_VERTICAL);
        price.addView(Ui.tv(a, c.price > 0 ? "৳" + c.price : "Free", 14, ink, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView cart = centered("🛒", 16, ink);
        if (c.price > 0) cart.setOnClickListener(v -> a.dialogs.payCourse(c));
        else cart.setVisibility(View.INVISIBLE);
        price.addView(cart, new LinearLayout.LayoutParams(Ui.dp(a, 34), Ui.dp(a, 30)));
        box.addView(price);

        Ui.pressFx(box);
        box.setOnClickListener(v -> a.openCourse(c.id));
        return box;
    }
}
