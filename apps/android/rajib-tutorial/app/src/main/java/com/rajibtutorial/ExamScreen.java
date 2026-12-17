package com.rajibtutorial;

import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Live Exam tab: banner, login card, four counters, Live / Upcoming / Previous sections. */
final class ExamScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final NativeHomeActivity a;
    private LinearLayout root;
    private int ink, muted;

    ExamScreen(NativeHomeActivity host) { a = host; }

    @Override
    View build() {
        boolean dk = PinkHomeScreen.isDark(a);
        ink = dk ? 0xFFF6EAEE : 0xFF2A1B20;
        muted = dk ? 0xFFB9A4AC : 0xFF8A737B;
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(dk ? 0xFF17121A : 0xFFFFFFFF);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 24));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));
        render();
        return sv;
    }

    @Override
    void refresh() { if (root != null) render(); }

    private LinearLayout panel(int c1, int c2) {
        LinearLayout p = new LinearLayout(a);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackground(Ui.grad(a, c1, c2, 18));
        p.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
        return p;
    }

    private void render() {
        root.removeAllViews();
        root.addView(Ui.tv(a, "Live Exam", 22, ink, true), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        LinearLayout banner = panel(PinkHomeScreen.PINK, PinkHomeScreen.CORAL);
        banner.addView(Ui.pill(a, "● LIVE", Ui.WHITE, 0x40FFFFFF));
        banner.addView(Ui.tv(a, "Rajib E-Face Live Exam", 22, Ui.WHITE, true), Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        banner.addView(Ui.tv(a, "Practice. Improve. Get ready.", 13, Ui.WHITE, true));
        banner.addView(Ui.tv(a, "Regular practice is the key to success", 13, 0xE6FFFFFF, false));
        root.addView(banner, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        if (Store.sessionMobile == null && !Store.adminIn) {
            LinearLayout login = panel(0xFFD97757, 0xFFF2A97A);
            login.setOrientation(LinearLayout.HORIZONTAL);
            login.setGravity(Gravity.CENTER_VERTICAL);
            login.addView(Ui.tv(a, "🔒  Log in to take part in exams.", 13.5f, Ui.WHITE, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
            TextView b = Ui.tv(a, "Log in →", 13, PinkHomeScreen.PINK, true);
            b.setBackground(Ui.bg(a, Ui.WHITE, 20, 0));
            b.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
            b.setOnClickListener(v -> a.dialogs.memberLogin());
            login.addView(b);
            root.addView(login, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        }

        final String url = Store.safeUrl(Store.live.examUrl);
        boolean on = !url.isEmpty();
        String[] labels = {(on ? "1" : "0") + "\nLive", "0\nUpcoming", "0\nPrevious", (on ? "1" : "0") + "\nFree (open)"};
        int[] colors = {0xFFEC4899, 0xFFD97757, 0xFFC2416B, 0xFFE5486F};
        LinearLayout counts = new LinearLayout(a);
        for (int i = 0; i < 4; i++) {
            TextView t = Ui.tv(a, labels[i], 12, Ui.WHITE, true);
            t.setGravity(Gravity.CENTER);
            t.setBackground(Ui.bg(a, colors[i], 14, 0));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(a, 66), 1f);
            p.setMargins(Ui.dp(a, 3), 0, Ui.dp(a, 3), 0);
            counts.addView(t, p);
        }
        root.addView(counts, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));

        section("Live exams");
        if (on) {
            LinearLayout c = panel(PinkHomeScreen.CORAL, PinkHomeScreen.PINK);
            String title = Store.live.examTitle.isEmpty() ? "Live Exam" : Store.live.examTitle;
            c.addView(Ui.tv(a, title, 16, Ui.WHITE, true));
            if (!Store.live.examTime.isEmpty()) c.addView(Ui.tv(a, Store.live.examTime, 13, Ui.WHITE, false));
            c.addView(Ui.tv(a, "View details →", 14, Ui.WHITE, true), Ui.lpm(a, MATCH, WRAP, 0, 10, 0, 0));
            c.setOnClickListener(v -> {
                try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
                catch (Exception e) { a.toast("Could not open the link"); }
            });
            root.addView(c);
        } else empty("No exams right now.");
        section("Upcoming exams");
        empty("No upcoming exams.");
        section("Previous exams");
        empty("No previous exams.");
    }

    private void section(String name) {
        root.addView(Ui.tv(a, name, 17, ink, true), Ui.lpm(a, MATCH, WRAP, 0, 16, 0, 8));
    }

    private void empty(String text) {
        root.addView(Ui.tv(a, text, 13.5f, muted, false));
    }
}
