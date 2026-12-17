package com.rajibtutorial;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Book Store (Physical Books / E-Books) — banner, two tabs and a 2-column book grid.
 * Items are control-panel resources (type "book" / "ebook"): title, link (buy / read) and a note (price, author).
 * The admin can add, edit and delete them right here.
 */
final class BooksScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int[][] COVERS = {
        {0xFF0E7C86, 0xFF1FB5A8}, {0xFFD97757, 0xFFF2A97A}, {0xFF6D4AF0, 0xFF9B82F7},
        {0xFF17915A, 0xFF5AA717}, {0xFFE5486F, 0xFFF08A7A}, {0xFF2563EB, 0xFF60A5FA}};

    private final NativeHomeActivity a;
    private boolean ebook;
    private LinearLayout root, tabs, grid;
    private TextView bannerTitle, bannerSub;

    BooksScreen(NativeHomeActivity host, boolean ebook) { a = host; this.ebook = ebook; }

    @Override
    View build() {
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(Ui.BG2);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 24));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));

        LinearLayout banner = new LinearLayout(a);
        banner.setOrientation(LinearLayout.VERTICAL);
        banner.setBackground(Ui.grad(a, Ui.TEAL2, Ui.TEAL3, 18));
        banner.setPadding(Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16));
        banner.addView(Ui.pill(a, "📚  Rajib Book Store", Ui.WHITE, 0x40FFFFFF));
        bannerTitle = Ui.tv(a, "Books", 24, Ui.WHITE, true);
        banner.addView(bannerTitle, Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        bannerSub = Ui.tv(a, "", 13, 0xE6FFFFFF, false);
        banner.addView(bannerSub, Ui.lpm(a, MATCH, WRAP, 0, 2, 0, 0));
        root.addView(banner, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        tabs = new LinearLayout(a);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(tabs, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        root.addView(grid, new LinearLayout.LayoutParams(MATCH, WRAP));
        render();
        return sv;
    }

    @Override
    void refresh() { if (grid != null) render(); }

    private String type() { return ebook ? Store.R_EBOOK : Store.R_BOOK; }

    private void tab(String label, final boolean forEbook) {
        boolean on = ebook == forEbook;
        TextView t = Ui.tv(a, label, 13.5f, on ? Ui.WHITE : Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(on ? Ui.grad(a, Ui.TEAL2, Ui.TEAL3, 22) : Ui.bg(a, Ui.WHITE, 22, Ui.LINE));
        t.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 10));
        Ui.pressFx(t);
        t.setOnClickListener(v -> { ebook = forEbook; render(); });
        tabs.addView(t, Ui.lpm(a, 0, WRAP, 0, 0, forEbook ? 0 : 8, 0));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1;
    }

    private void render() {
        bannerTitle.setText(ebook ? "E-Books" : "Books");
        bannerSub.setText(ebook ? "Read anytime, right on your phone" : "Quality books for your learning");
        tabs.removeAllViews();
        tab("📖  Physical Books", false);
        tab("📱  E-Books", true);
        if (Store.adminIn) {
            TextView add = Ui.smallBtn(a, "+ Add", Ui.ACCENT, v -> a.dialogs.resource(type(), null, ""));
            tabs.addView(add, Ui.lpm(a, WRAP, WRAP, 8, 0, 0, 0));
        }

        grid.removeAllViews();
        List<Store.Resource> items = new ArrayList<>();
        for (Store.Resource r : Store.resources) if (type().equals(r.type)) items.add(r);
        if (items.isEmpty()) {
            TextView t = Ui.tv(a, Store.adminIn ? "Nothing here yet. Tap “+ Add” to add the first book."
                : "No books yet. Please check back soon.", 13.5f, Ui.SUB, false);
            t.setGravity(Gravity.CENTER);
            grid.addView(t, Ui.lpm(a, MATCH, WRAP, 0, 28, 0, 12));
            return;
        }
        for (int i = 0; i < items.size(); i += 2) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int k = 0; k < 2; k++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1f);
                p.setMargins(Ui.dp(a, k == 0 ? 0 : 6), 0, Ui.dp(a, k == 0 ? 6 : 0), 0);
                if (i + k < items.size()) row.addView(card(items.get(i + k), i + k), p);
                else row.addView(new View(a), p);
            }
            grid.addView(row, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        }
    }

    private View card(final Store.Resource r, int idx) {
        LinearLayout c = Ui.card(a);
        c.setPadding(0, 0, 0, Ui.dp(a, 10));
        int[] col = COVERS[idx % COVERS.length];
        FrameLayout cover = new FrameLayout(a);
        cover.setBackground(Ui.grad(a, col[0], col[1], 14));
        TextView em = Ui.tv(a, ebook ? "📱" : "📘", 34, Ui.WHITE, false);
        cover.addView(em, new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER));
        TextView ct = Ui.ellipsized(a, r.title, 12, Ui.WHITE, true, 3);
        ct.setGravity(Gravity.CENTER);
        cover.addView(ct, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM));
        ct.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), Ui.dp(a, 8));
        android.widget.ImageView photo = new android.widget.ImageView(a);
        photo.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        cover.addView(photo, new FrameLayout.LayoutParams(MATCH, MATCH));
        HomeCards.load(photo, r.image);
        c.addView(cover, Ui.lpm(a, MATCH, Ui.dp(a, 140), 6, 6, 6, 0));

        LinearLayout in = new LinearLayout(a);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10), 0);
        in.addView(Ui.ellipsized(a, r.title.isEmpty() ? "Untitled" : r.title, 13.5f, Ui.TEXT, true, 2));
        if (!r.info().isEmpty()) in.addView(Ui.ellipsized(a, r.info(), 12.5f, Ui.ACCENT2, true, 2), Ui.lpm(a, MATCH, WRAP, 0, 3, 0, 0));
        if (Store.adminIn) {
            LinearLayout acts = new LinearLayout(a);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            acts.addView(Ui.smallBtn(a, "Edit", Ui.TEXT, v -> a.dialogs.resource(type(), r.id, "")), Ui.lpm(a, WRAP, WRAP, 0, 0, 6, 0));
            acts.addView(Ui.smallBtn(a, "Delete", Ui.RED, v -> a.dialogs.confirmDelResource(r.id)));
            in.addView(acts, Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        }
        c.addView(in);
        Ui.pressFx(c);
        c.setOnClickListener(v -> { if (!Links.open(a, r.url)) a.toast("Could not open the link"); });
        return c;
    }
}
