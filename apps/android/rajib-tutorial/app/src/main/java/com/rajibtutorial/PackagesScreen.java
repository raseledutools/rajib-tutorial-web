package com.rajibtutorial;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** Exam packages: one big coloured card per package (title, price, arrow). */
final class PackagesScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    // fill-start, fill-end, accent (price + icon tile), circle tint
    private static final int[][] THEMES = {
        {0xFF14532D, 0xFF166534, 0xFF2DD4BF, 0x3322C55E},
        {0xFF1E3A8A, 0xFF2563EB, 0xFFBAE6FD, 0x333B82F6},
        {0xFF3B2A12, 0xFF5A3D14, 0xFFFACC15, 0x33F59E0B},
        {0xFF2E1065, 0xFF4C1D95, 0xFFE9D5FF, 0x33A855F7},
        {0xFF064E3B, 0xFF065F46, 0xFF34D399, 0x3310B981},
    };
    private static final int[] ICONS = {R.drawable.ic_c_doc, R.drawable.ic_h_qbank, R.drawable.ic_h_cap, R.drawable.ic_h_exam, R.drawable.ic_c_doc};

    private final NativeHomeActivity a;
    private final String section;     // "" = normal packages | Store.SEC_DEPT | Store.SEC_NONDEPT

    PackagesScreen(NativeHomeActivity host) { this(host, ""); }
    PackagesScreen(NativeHomeActivity host, String section) { a = host; this.section = section == null ? "" : section; }

    @Override
    View build() {
        boolean dk = PinkHomeScreen.isDark(a);
        int ink = dk ? 0xFFF6F1FA : 0xFF1F2430, muted = dk ? 0xFFB9A4AC : 0xFF6B7280;
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(dk ? 0xFF0B0A10 : 0xFFFFFFFF);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 28));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.tv(a, "‹", 28, ink, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(Ui.circle(dk ? 0xFF1E3A32 : 0xFFE6F2EE));
        back.setOnClickListener(v -> a.onBackPressed());
        head.addView(back, new LinearLayout.LayoutParams(Ui.dp(a, 46), Ui.dp(a, 46)));
        head.addView(Ui.tv(a, Store.SEC_DEPT.equals(section) ? "Departmental Section" : Store.SEC_NONDEPT.equals(section) ? "Non Departmental Section" : Store.SEC_DAILY.equals(section) ? "Free Daily Model" : "Packages", 24, ink, true), Ui.lpm(a, WRAP, WRAP, 14, 0, 0, 0));
        root.addView(head, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 16));

        List<ExamData.Pkg> pkgs = ExamData.packages(section);
        if (Store.adminIn) root.addView(AdminEdit.addBtn(a, "+ Add exam package", () -> a.dialogs.examPackage(null)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        if (pkgs.isEmpty()) {
            root.addView(Ui.tv(a, section.isEmpty() ? "No packages available yet." : "No exam courses in this section yet.", 14, muted, false), Ui.lpm(a, MATCH, WRAP, 4, 20, 0, 0));
            return sv;
        }
        for (int i = 0; i < pkgs.size(); i++) {
            final String pid = pkgs.get(i).id;
            root.addView(AdminEdit.wrap(a, card(pkgs.get(i), i), () -> a.dialogs.examPackage(pid), () -> a.dialogs.confirmDelPackage(pid)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));
        }
        return sv;
    }

    private View card(final ExamData.Pkg p, int i) {
        int[] t = THEMES[i % THEMES.length];
        FrameLayout card = new FrameLayout(a);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{t[0], t[1]});
        g.setCornerRadius(Ui.dp(a, 26));
        g.setStroke(Ui.dp(a, 1), (t[2] & 0xFFFFFF) | 0x55000000);
        card.setBackground(g);
        card.setClipToOutline(true);

        View circ = new View(a);
        circ.setBackground(Ui.circle(t[3]));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(Ui.dp(a, 170), Ui.dp(a, 170), Gravity.END | Gravity.CENTER_VERTICAL);
        cp.setMargins(0, 0, Ui.dp(a, -50), 0);
        card.addView(circ, cp);

        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18));
        ImageView ic = new ImageView(a);
        ic.setImageResource(ICONS[i % ICONS.length]);
        ic.setColorFilter(0xFF14211C);
        ic.setPadding(Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18));
        ic.setBackground(Ui.bg(a, t[2], 18, 0));
        row.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 66), Ui.dp(a, 66)));

        LinearLayout mid = new LinearLayout(a);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.tv(a, p.title, 18, Ui.WHITE, true);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mid.addView(title);
        if (!section.isEmpty()) {
            String info = (p.dept.isEmpty() ? "" : p.dept + " · ");
            if (Store.SEC_NONDEPT.equals(section)) info += p.mcqCount + " MCQ";
            else info += p.mcqCount + " MCQ · " + p.writtenCount + " Written" + (Store.SEC_DAILY.equals(section) ? " · Free" : "");
            mid.addView(Ui.tv(a, info, 12.5f, 0xCCFFFFFF, true), Ui.lpm(a, WRAP, WRAP, 0, 2, 0, 0));
        }
        mid.addView(Ui.tv(a, p.price > 0 ? Store.priceLabel(p.price) : "Free", 30, t[2], true), Ui.lpm(a, WRAP, WRAP, 0, 2, 0, 0));
        row.addView(mid, Ui.lpm(a, 0, WRAP, 16, 0, 8, 0));
        ((LinearLayout.LayoutParams) mid.getLayoutParams()).weight = 1f;

        TextView go = Ui.tv(a, "→", 20, Ui.WHITE, true);
        go.setGravity(Gravity.CENTER);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(0x14FFFFFF);
        ring.setStroke(Ui.dp(a, 1), 0x88FFFFFF);
        go.setBackground(ring);
        row.addView(go, new LinearLayout.LayoutParams(Ui.dp(a, 46), Ui.dp(a, 46)));
        card.addView(row, new FrameLayout.LayoutParams(MATCH, WRAP));

        card.setOnClickListener(v -> {
            Store.Resource r = Store.findResource(p.id);
            if (r != null) { a.dialogs.packageExams(r); return; }
            if (p.url.isEmpty()) { a.toast("Package details coming soon"); return; }
            try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(p.url))); }
            catch (Exception e) { a.toast("Could not open the link"); }
        });
        return card;
    }
}
