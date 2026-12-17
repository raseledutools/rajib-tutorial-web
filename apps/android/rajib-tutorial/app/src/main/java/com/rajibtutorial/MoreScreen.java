package com.rajibtutorial;

import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** "More" tab: account card, Explore list, Help & Policies, Settings (appearance). */
final class MoreScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final NativeHomeActivity a;
    private LinearLayout root;

    MoreScreen(NativeHomeActivity host) { a = host; }

    @Override
    View build() {
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(Ui.BG2);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 24));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));
        render();
        return sv;
    }

    @Override
    void refresh() { if (root != null) render(); }

    private void render() {
        root.removeAllViews();
        root.addView(account(), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 16));

        if (Store.sessionMobile != null && Store.curMember() != null) {
            root.addView(label("MY PROFILE"));
            LinearLayout pr = group();
            pr.addView(row(R.drawable.ic_m_info, 0xFF2563EB, "Edit Profile", this::editName));
            root.addView(pr);

            root.addView(label("MY LEARNING"));
            LinearLayout ml = group();
            ml.addView(row(R.drawable.ic_h_cap, 0xFF17915A, "My Course", this::myCourses));
            ml.addView(row(R.drawable.ic_h_book, 0xFF0E9F8E, "My Book", () -> a.openBooks(true)));
            ml.addView(row(R.drawable.ic_h_bookopen, 0xFF0E7C86, "Offline downloads", a::openOffline));
            root.addView(ml);

            root.addView(label("PURCHASES & PAYMENTS"));
            LinearLayout pp = group();
            pp.addView(row(R.drawable.ic_m_refund, 0xFFEA7B2C, "Payment History", this::payments));
            root.addView(pp);
        }

        root.addView(label("EXPLORE RAJIB E-FACE"));
        LinearLayout ex = group();
        ex.addView(row(R.drawable.ic_h_cap, 0xFF2563EB, "Courses", a::openCoursesTab));
        ex.addView(row(R.drawable.ic_h_exam, 0xFF7C3AED, "Live Exam", () -> a.openLive(true)));
        ex.addView(row(R.drawable.ic_h_bookopen, 0xFFEA7B2C, "Book Store", () -> a.openBooks(false)));
        ex.addView(row(R.drawable.ic_h_book, 0xFF0E9F8E, "E-Book", () -> a.openBooks(true)));
        ex.addView(row(R.drawable.ic_h_job, 0xFFDB2777, "Job Circular", () -> a.openResources(Store.R_CIRCULAR)));
        ex.addView(row(R.drawable.ic_m_blog, 0xFF17915A, "Blogs", () -> a.openResources(Store.R_BLOG)));
        root.addView(ex);

        root.addView(label("HELP & POLICIES"));
        LinearLayout hp = group();
        hp.addView(row(R.drawable.ic_m_info, 0xFF7C3AED, "About Rajib E-Face", () -> a.openInfo("about")));
        hp.addView(row(R.drawable.ic_m_phone, 0xFFEA7B2C, "Contact us", () -> a.openInfo("contact")));
        hp.addView(row(R.drawable.ic_m_chat, 0xFF17915A, "WhatsApp support", () -> { if (!Links.open(a, Store.WHATSAPP)) a.toast("Could not open WhatsApp"); }));
        hp.addView(row(R.drawable.ic_h_faq, 0xFF2563EB, "FAQ", () -> a.openInfo("faq")));
        hp.addView(row(R.drawable.ic_m_link, 0xFF0E9F8E, "Important links", () -> a.openResources(Store.R_LINK)));
        hp.addView(row(R.drawable.ic_m_terms, 0xFFDB2777, "Terms and conditions", () -> a.openInfo("terms")));
        hp.addView(row(R.drawable.ic_m_shield, 0xFF7C3AED, "Privacy policy", () -> a.openInfo("privacy")));
        hp.addView(row(R.drawable.ic_m_refund, 0xFFEA7B2C, "Refund policy", () -> a.openInfo("refund")));
        root.addView(hp);

        root.addView(label("SETTINGS"));
        LinearLayout st = group();
        st.addView(row(R.drawable.ic_m_palette, 0xFF0E7C86, "Appearance & Language", this::appearance));
        if (Store.sessionMobile != null)
            st.addView(row(R.drawable.ic_m_shield, 0xFFDB2777, "Delete account", () -> new android.app.AlertDialog.Builder(a)
                .setTitle("Delete account").setMessage("Send a deletion request to the admin on WhatsApp?")
                .setPositiveButton("Open WhatsApp", (d, i) -> Links.open(a, Store.WHATSAPP))
                .setNegativeButton("Cancel", null).show()));
        root.addView(st);
        if (Store.sessionMobile != null)
            root.addView(Ui.btn(a, "Log out", Ui.B_GHOST, v -> a.memberLogout()), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 0));
    }

    private void myCourses() {
        java.util.List<String> names = new java.util.ArrayList<>(), ids = new java.util.ArrayList<>();
        for (Store.Course c : Store.courses) if (Store.courseAllowed(c)) { names.add(c.title); ids.add(c.id); }
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(a).setTitle("My Course");
        if (ids.isEmpty()) b.setMessage("No active package on this number. Please contact the admin.").setPositiveButton("OK", null);
        else b.setItems(names.toArray(new String[0]), (d, i) -> a.openCourse(ids.get(i)));
        b.show();
    }

    private void editName() {
        final String mobile = Store.sessionMobile;
        final Store.Member m = Store.curMember();
        if (mobile == null || m == null) return;
        final android.widget.EditText et = new android.widget.EditText(a);
        et.setText(m.name);
        new android.app.AlertDialog.Builder(a).setTitle("Edit name").setView(et).setNegativeButton("Cancel", null)
            .setPositiveButton("Save", (d, i) -> {
                final String name = et.getText().toString().trim();
                if (name.isEmpty()) return;
                new Thread(() -> {
                    try {
                        java.util.Map<String, Object> u = new java.util.LinkedHashMap<>();
                        u.put("name", name);
                        Fs.update("_member_" + mobile, u);
                        a.runOnUiThread(() -> { m.name = name; render(); });
                    } catch (Exception e) { a.runOnUiThread(() -> a.toast("Could not save. Please try again.")); }
                }).start();
            }).show();
    }

    private void payments() {
        final String mobile = Store.sessionMobile;
        new Thread(() -> {
            try {
                StringBuilder sb = new StringBuilder();
                for (PayRequests.Req r : PayRequests.latest(200))
                    if (r.mobile.equals(mobile))
                        sb.append(r.courseTitle).append("\n").append(r.amount).append(" Tk · ").append(r.trx).append(" · ").append(r.status).append("\n\n");
                final String text = sb.length() == 0 ? "No payment requests found." : sb.toString().trim();
                a.runOnUiThread(() -> new android.app.AlertDialog.Builder(a).setTitle("Payment History").setMessage(text).setPositiveButton("OK", null).show());
            } catch (Exception e) { a.runOnUiThread(() -> a.toast("Could not load. Please try again.")); }
        }).start();
    }

    private View account() {
        LinearLayout c = Ui.card(a);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18), Ui.dp(a, 18));
        Store.Member m = Store.curMember();
        if (Store.sessionMobile != null && m != null) {
            String name = m.name != null && !m.name.trim().isEmpty() ? m.name.trim() : "Member";
            TextView av = Ui.tv(a, name.substring(0, 1).toUpperCase(), 24, Ui.WHITE, true);
            av.setGravity(Gravity.CENTER);
            av.setBackground(Ui.circle(Ui.TEAL2));
            c.addView(av, new LinearLayout.LayoutParams(Ui.dp(a, 56), Ui.dp(a, 56)));
            c.addView(Ui.tv(a, name, 18, Ui.TEXT, true), Ui.lpm(a, WRAP, WRAP, 0, 8, 0, 0));
            c.addView(Ui.tv(a, Store.sessionMobile, 13, Ui.SUB, false), Ui.lpm(a, WRAP, WRAP, 0, 2, 0, 8));
            if (Store.isPremium()) c.addView(Ui.pill(a, "⭐ PRO", Ui.ACCENT2, Ui.ACCENT_SOFT), Ui.lpm(a, WRAP, WRAP, 0, 0, 0, 10));
            else c.addView(Ui.btn(a, "Buy a package", Ui.B_PRIMARY, v -> a.dialogs.pay()), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 0));
        } else {
            c.addView(Ui.tv(a, "🔒", 30, Ui.TEXT, false));
            c.addView(Ui.tv(a, "Sign in to view your account", 17, Ui.TEXT, true), Ui.lpm(a, WRAP, WRAP, 0, 6, 0, 0));
            TextView sub = Ui.tv(a, "Premium access, devices and profile settings are available after you sign in.", 13, Ui.SUB, false);
            sub.setGravity(Gravity.CENTER);
            c.addView(sub, Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 12));
            c.addView(Ui.btn(a, "Sign in", Ui.B_PRIMARY, v -> a.dialogs.memberLogin()), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 0));
            c.addView(Ui.btn(a, "Create account", Ui.B_GHOST, v -> a.dialogs.memberRegister()), Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        }
        return c;
    }

    private TextView label(String t) {
        TextView v = Ui.tv(a, t, 11.5f, Ui.SUB, true);
        v.setLetterSpacing(0.08f);
        v.setPadding(Ui.dp(a, 4), 0, 0, 0);
        LinearLayout.LayoutParams p = Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 8);
        v.setLayoutParams(p);
        return v;
    }

    private LinearLayout group() {
        LinearLayout g = Ui.card(a);
        g.setPadding(Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4));
        LinearLayout.LayoutParams p = Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 16);
        g.setLayoutParams(p);
        return g;
    }

    private View row(int icon, int color, String text, final Runnable go) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        r.addView(MenuIcon.box(a, icon, color), Ui.lpm(a, Ui.dp(a, 38), Ui.dp(a, 38), 0, 0, 12, 0));
        r.addView(Ui.tv(a, text, 14.5f, Ui.TEXT, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        r.addView(Ui.tv(a, "›", 22, Ui.SUB, false));
        Ui.pressFx(r);
        r.setOnClickListener(v -> go.run());
        return r;
    }

    /** Theme choice plus the app's own settings pages. */
    private void appearance() {
        String[] items = {"System theme", "Light theme", "Dark theme", "App settings", "Offline lessons", "Notifications"};
        new android.app.AlertDialog.Builder(a).setTitle("Appearance & Language").setItems(items, (d, i) -> {
            if (i < 3) { a.setThemeMode(new String[]{"system", "light", "dark"}[i]); a.openMore(); }
            else if (i == 3) a.openSettings();
            else if (i == 4) a.openOffline();
            else a.openInbox();
        }).show();
    }
}
