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

        root.addView(label("EXPLORE RAJIB E-FACE"));
        LinearLayout ex = group();
        ex.addView(row("🎓", 0xFF2563EB, "Courses", a::openCoursesTab));
        ex.addView(row("⏱", 0xFF7C3AED, "Live Exam", () -> a.openLive(true)));
        ex.addView(row("📕", 0xFFEA7B2C, "Book Store", () -> a.openBooks(false)));
        ex.addView(row("📱", 0xFF0E9F8E, "E-Book", () -> a.openBooks(true)));
        ex.addView(row("💼", 0xFFE5486F, "Job Circular", () -> a.openResources(Store.R_CIRCULAR)));
        ex.addView(row("📝", 0xFF17915A, "Blogs", () -> a.openResources(Store.R_BLOG)));
        root.addView(ex);

        root.addView(label("HELP & POLICIES"));
        LinearLayout hp = group();
        hp.addView(row("ℹ️", 0xFF0E7C86, "About Rajib E-Face", () -> a.openInfo("about")));
        hp.addView(row("📞", 0xFFEA7B2C, "Contact us", () -> a.openInfo("contact")));
        hp.addView(row("💬", 0xFF17915A, "WhatsApp support", () -> { if (!Links.open(a, Store.WHATSAPP)) a.toast("Could not open WhatsApp"); }));
        hp.addView(row("❓", 0xFF2563EB, "FAQ", () -> a.openInfo("faq")));
        hp.addView(row("🔗", 0xFF0E9F8E, "Important links", () -> a.openResources(Store.R_LINK)));
        hp.addView(row("📜", 0xFFDB2777, "Terms and conditions", () -> a.openInfo("terms")));
        hp.addView(row("🛡", 0xFF17915A, "Privacy policy", () -> a.openInfo("privacy")));
        hp.addView(row("🔄", 0xFF7C3AED, "Refund policy", () -> a.openInfo("refund")));
        root.addView(hp);

        root.addView(label("SETTINGS"));
        LinearLayout st = group();
        st.addView(row("🎨", 0xFF0E7C86, "Appearance & Language", this::appearance));
        root.addView(st);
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
            c.addView(Ui.btn(a, "Logout", Ui.B_GHOST, v -> a.memberLogout()), Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 0));
        } else {
            c.addView(Ui.tv(a, "🔒", 30, Ui.TEXT, false));
            c.addView(Ui.tv(a, "Sign in to view your account", 17, Ui.TEXT, true), Ui.lpm(a, WRAP, WRAP, 0, 6, 0, 0));
            TextView sub = Ui.tv(a, "Premium access, devices and profile settings are available after you sign in.", 13, Ui.SUB, false);
            sub.setGravity(Gravity.CENTER);
            c.addView(sub, Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 12));
            c.addView(Ui.btn(a, "Sign in", Ui.B_PRIMARY, v -> a.dialogs.memberLogin()), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 0));
            c.addView(Ui.btn(a, "Create account", Ui.B_GHOST, v -> a.dialogs.contactAdmin()), Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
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

    private View iconBox(String emoji, int color) {
        TextView ic = Ui.tv(a, emoji, 17, Ui.WHITE, false);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(Ui.grad(a, color, (color & 0x00FFFFFF) | 0xCC000000, 11));
        ic.setLayoutParams(Ui.lpm(a, Ui.dp(a, 38), Ui.dp(a, 38), 0, 0, 12, 0));
        return ic;
    }

    private View row(String emoji, int color, String text, final Runnable go) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        r.addView(iconBox(emoji, color));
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
