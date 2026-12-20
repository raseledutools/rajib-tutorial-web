package com.rajibtutorial;

import android.content.Intent;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** One exam package: name, price (+ struck-through price), the exams inside, Buy now, WhatsApp help. */
final class PackageDetailScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final int DARK_GREEN = 0xFF0B3D2E;

    private final NativeHomeActivity a;
    private final String pkgId;
    private LinearLayout root;

    PackageDetailScreen(NativeHomeActivity host, String id) { a = host; pkgId = id; }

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
    void refresh() { if (root != null) render(); }

    /** Back arrow + title row used by the light pages. */
    static View header(final NativeHomeActivity a, String title) {
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.tv(a, "←", 24, 0xFF1F2430, false);
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(v -> a.onBackPressed());
        head.addView(back, new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)));
        head.addView(Ui.tv(a, title, 20, 0xFF1F2430, false), Ui.lpm(a, WRAP, WRAP, 14, 0, 0, 0));
        return head;
    }

    private void render() {
        root.removeAllViews();
        final Store.Resource p = Store.findResource(pkgId);
        root.addView(header(a, "Packages"), Ui.lpm(a, MATCH, WRAP, -8, 0, 0, 14));
        if (p == null) {
            root.addView(Ui.tv(a, "This package is no longer available.", 14, Ui.SUB, false));
            return;
        }
        final int price = Store.parsePrice(p.price), orig = Store.parsePrice(p.orig);
        final boolean owned = Store.ownsPackage(p);

        root.addView(Ui.tv(a, p.title, 27, 0xFF1F2430, true), Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 0));
        root.addView(Ui.tv(a, price > 0 ? Store.priceLabel(price) : "Free", 32, 0xFF1F2430, true), Ui.lpm(a, MATCH, WRAP, 0, 10, 0, 0));
        if (orig > price && price > 0) {
            TextView old = Ui.tv(a, Store.priceLabel(orig), 17, 0xFF6B7280, false);
            old.setPaintFlags(old.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            root.addView(old, Ui.lpm(a, WRAP, WRAP, 0, 2, 0, 0));
        }
        if (!p.note.isEmpty()) root.addView(Ui.tv(a, p.note, 14, 0xFF4B5563, false), Ui.lpm(a, MATCH, WRAP, 0, 12, 0, 0));

        View adminBar = AdminEdit.toolbar(a, "this package",
            new String[]{"✎ Edit package", "+ Add exam", "🗑 Delete package"},
            new Runnable[]{() -> a.dialogs.examPackage(p.id), () -> a.dialogs.exam(p.id, -1), () -> a.dialogs.confirmDelPackage(p.id)});
        if (adminBar != null) root.addView(adminBar, Ui.lpm(a, MATCH, WRAP, 0, 16, 0, 0));
        root.addView(Ui.tv(a, "Exams in this package (" + p.exams.size() + ")", 20, 0xFF1F2430, true), Ui.lpm(a, MATCH, WRAP, 0, 22, 0, 12));
        if (p.exams.isEmpty()) root.addView(Ui.tv(a, "No exams in this package yet.", 14, Ui.SUB, false));
        for (final Store.XExam x : p.exams) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
            boolean open = owned || x.free;
            TextView ic = Ui.tv(a, open ? "✓" : "🔒", open ? 15 : 13, 0xFF1F2430, true);
            ic.setGravity(Gravity.CENTER);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setStroke(Ui.dp(a, 1.5f), 0xFF1F2430);
            ic.setBackground(ring);
            row.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 28), Ui.dp(a, 28)));
            LinearLayout mid = new LinearLayout(a);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.addView(Ui.tv(a, x.title, 16.5f, 0xFF1F2430, false));
            String kind = "mcq".equals(x.type) ? "MCQ" : "written".equals(x.type) ? "Written" : "Link";
            String w = x.when();
            mid.addView(Ui.tv(a, kind + (w.isEmpty() ? "" : " · " + w) + (x.free && price > 0 ? " · Free" : ""), 13, 0xFF6B7280, false), Ui.lpm(a, MATCH, WRAP, 0, 2, 0, 0));
            row.addView(mid, Ui.lpm(a, 0, WRAP, 18, 0, 0, 0));
            ((LinearLayout.LayoutParams) mid.getLayoutParams()).weight = 1f;
            row.setOnClickListener(v -> a.openExamDetail(p.id, x.id));
            final int xi = AdminEdit.examIdx(p.id, x.id);
            root.addView(AdminEdit.wrap(a, row, () -> a.dialogs.exam(p.id, xi), () -> a.dialogs.confirmDelExam(p.id, xi)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 6));
        }

        // Buy now bar
        if (price > 0 && !owned) {
            LinearLayout buy = new LinearLayout(a);
            buy.setGravity(Gravity.CENTER_VERTICAL);
            buy.setBackground(Ui.bg(a, DARK_GREEN, 22, 0));
            buy.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
            LinearLayout l = new LinearLayout(a);
            l.setOrientation(LinearLayout.VERTICAL);
            l.addView(Ui.tv(a, "Buy now", 19, Ui.WHITE, true));
            l.addView(Ui.tv(a, "bKash / Nagad / Rocket", 12, 0xB3FFFFFF, false));
            buy.addView(l, new LinearLayout.LayoutParams(0, WRAP, 1f));
            LinearLayout logos = new LinearLayout(a);
            logos.setGravity(Gravity.CENTER);
            logos.setBackground(Ui.bg(a, Ui.WHITE, 16, 0));
            logos.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
            String[] names = {"bKash", "Nagad", "Rocket"};
            int[] cols = {0xFFE2136E, 0xFFEE3524, 0xFF8C3494};
            for (int i = 0; i < names.length; i++) {
                TextView t = Ui.tv(a, names[i], 12, cols[i], true);
                t.setPadding(Ui.dp(a, 6), 0, Ui.dp(a, 6), 0);
                logos.addView(t);
            }
            buy.addView(logos, new LinearLayout.LayoutParams(WRAP, WRAP));
            Ui.pressFx(buy);
            buy.setOnClickListener(v -> a.dialogs.payPackage(p));
            root.addView(buy, Ui.lpm(a, MATCH, WRAP, 0, 22, 0, 12));
        } else if (price > 0) {
            TextView ok = Ui.tv(a, "✔  You have this package", 15, 0xFF15803D, true);
            ok.setGravity(Gravity.CENTER);
            ok.setBackground(Ui.bg(a, 0xFFDCFCE7, 20, 0));
            ok.setPadding(0, Ui.dp(a, 16), 0, Ui.dp(a, 16));
            root.addView(ok, Ui.lpm(a, MATCH, WRAP, 0, 22, 0, 12));
        }

        if (price > 0) {
            TextView wa = Ui.tv(a, "💬  Payment problem? WhatsApp us", 15, 0xFF16A34A, true);
            wa.setPadding(Ui.dp(a, 6), Ui.dp(a, 12), 0, Ui.dp(a, 12));
            wa.setOnClickListener(v -> {
                try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Store.WHATSAPP))); }
                catch (Exception e) { a.toast("Could not open WhatsApp"); }
            });
            root.addView(wa);
        }
    }
}
