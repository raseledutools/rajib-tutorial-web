package com.rajibtutorial;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.Map;

/** Admin panel: one place to create, upload and manage everything the app shows. */
final class AdminScreen extends Screen {
    private final NativeHomeActivity a;
    private LinearLayout root;

    AdminScreen(NativeHomeActivity host) { a = host; }

    @Override
    View build() {
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(Ui.BG2);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 24));
        sv.addView(root);
        refresh();
        return sv;
    }

    @Override
    void refresh() {
        if (root == null) return;
        root.removeAllViews();
        head("Courses");
        item(R.drawable.ic_h_cap, 0xFF2563EB, "Courses & videos", Store.courses.size(), "+ Course", () -> a.dialogs.course(null), a::openManage);

        head("Upload resources");
        res(R.drawable.ic_h_bookopen, 0xFFEA7B2C, "Book Store", Store.R_BOOK, () -> a.openBooks(false));
        res(R.drawable.ic_h_book, 0xFF0E9F8E, "E-Book", Store.R_EBOOK, () -> a.openBooks(true));
        res(R.drawable.ic_h_qbank, 0xFF1D6FE0, "Question Bank", Store.R_QBANK, () -> a.openResources(Store.R_QBANK));
        res(R.drawable.ic_h_exam, 0xFF7C3AED, "Recent Questions", Store.R_RECENT, () -> a.openResources(Store.R_RECENT));
        res(R.drawable.ic_h_job, 0xFFDB2777, "Job Circular", Store.R_CIRCULAR, () -> a.openResources(Store.R_CIRCULAR));
        res(R.drawable.ic_m_blog, 0xFF17915A, "Blogs", Store.R_BLOG, () -> a.openResources(Store.R_BLOG));
        res(R.drawable.ic_m_link, 0xFF0E9F8E, "Important links", Store.R_LINK, () -> a.openResources(Store.R_LINK));
        res(R.drawable.ic_h_duet, 0xFF15803D, "Teacher Panel", Store.R_TEACHER, a::goHome);

        head("Home banners");
        List<Map<String, Object>> ads = Dialogs.banners();
        item(R.drawable.ic_h_campaign, 0xFFE8622C, "Ads & offers", ads.size(), "+ Banner", () -> a.dialogs.banner(-1), null);
        for (int i = 0; i < ads.size(); i++) {
            final int k = i;
            Map<String, Object> m = ads.get(i);
            String off = Boolean.FALSE.equals(m.get("on")) ? "  (hidden)" : "";
            root.addView(Ui.btn(a, "Edit: " + m.get("t") + off, Ui.B_GHOST, v -> a.dialogs.banner(k)),
                Ui.lpm(a, -1, -2, 0, 0, 0, 6));
        }

        head("Students & settings");
        item(R.drawable.ic_h_target, 0xFF7C3AED, "Premium members", Store.members.size(), "+ Member", () -> a.dialogs.member(null), a::openMembers);
        item(R.drawable.ic_h_faq, 0xFF2563EB, "Notifications", -1, null, null, a::openNotify);
        item(R.drawable.ic_m_chat, 0xFF17915A, "Feedback inbox", -1, null, null, a::openFeedbackInbox);
        item(R.drawable.ic_h_play, 0xFFDB2777, "Live class, exam & payment", -1, null, null, () -> a.dialogs.liveSettings());
        item(R.drawable.ic_m_shield, 0xFF0E7C86, "Server A / B control", -1, null, null, a::openServer);
    }

    private void head(String s) {
        root.addView(Ui.tv(a, s, 15, Ui.TEXT, true), Ui.lpm(a, -1, -2, 4, 10, 0, 8));
    }

    private void res(int icon, int color, String name, String type, Runnable open) {
        int n = 0;
        for (Store.Resource r : Store.resources) if (type.equals(r.type)) n++;
        item(icon, color, name, n, "+ Add", () -> a.dialogs.resource(type, null, ""), open);
    }

    /** Card: icon, name, item count, and a create button. Tapping the card opens the list. */
    private void item(int icon, int color, String name, int count, String add, Runnable create, Runnable open) {
        LinearLayout c = new LinearLayout(a);
        c.setGravity(android.view.Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
        c.setBackground(Ui.bg(a, Ui.BG, 16, 0x1A000000));
        c.addView(MenuIcon.box(a, icon, color), Ui.lpm(a, Ui.dp(a, 40), Ui.dp(a, 40), 0, 0, 12, 0));
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(Ui.tv(a, name, 14.5f, Ui.TEXT, true));
        if (count >= 0) t.addView(Ui.tv(a, count + (open == null ? " total" : " total · tap to manage"), 11.5f, Ui.SUB, false));
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        if (add != null) c.addView(Ui.smallBtn(a, add, Ui.ACCENT, v -> create.run()));
        else c.addView(Ui.tv(a, "›", 22, Ui.SUB, false));
        if (open != null) { Ui.pressFx(c); c.setOnClickListener(v -> open.run()); }
        root.addView(c, Ui.lpm(a, -1, -2, 0, 0, 0, 8));
    }
}
