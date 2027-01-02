package com.rajibtutorial;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** "See all" page of the Live Exam tab: dark green header, Live / Upcoming / Archive / Free tabs, full exam cards. */
final class ExamListScreen extends Screen {
    static final int T_LIVE = 0, T_UPCOMING = 1, T_ARCHIVE = 2, T_FREE = 3;
    static int lastTab = 0;

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final String[] TABS = {"Live", "Upcoming", "Archive", "Free"};

    private final NativeHomeActivity a;
    private final ExamCards cards;
    private int tab;
    private LinearLayout page;

    ExamListScreen(NativeHomeActivity host, int tab) {
        a = host;
        cards = new ExamCards(host);
        this.tab = Math.max(0, Math.min(3, tab));
        lastTab = this.tab;
    }

    @Override
    View build() {
        page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF062A21, 0xFF0A5A42, 0xFF0C7352});
        page.setBackground(g);
        render();
        return page;
    }

    @Override
    void refresh() { if (page != null) render(); }

    // ── helpers ──
    private TextView circleBtn(String glyph, boolean on, View.OnClickListener l) {
        TextView t = Ui.tv(a, glyph, 19, Ui.WHITE, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.circle(on ? 0x66FFFFFF : 0x26FFFFFF));
        Ui.pressFx(t);
        t.setOnClickListener(l);
        return t;
    }

    private void switchTab(int t) { tab = t; lastTab = t; render(); }

    // ── screen ──
    private void render() {
        page.removeAllViews();

        // header
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 6));
        head.addView(circleBtn("‹", false, v -> a.onBackPressed()), new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)));
        TextView title = Ui.tv(a, "Live Exam", 20, Ui.WHITE, true);
        title.setMaxLines(2);
        head.addView(title, Ui.lpm(a, 0, WRAP, 12, 0, 6, 0));
        ((LinearLayout.LayoutParams) title.getLayoutParams()).weight = 1f;
        String[] glyphs = {"⚙", "📢", "🗓", "🏆"};
        for (int i = 0; i < glyphs.length; i++) {
            final int which = i;
            TextView b = circleBtn(glyphs[i], which == 0 && ExamFilter.active(), v -> {
                if (which == 0) ExamFilter.show(a, PinkHomeScreen.isDark(a), this::render);
                else if (which == 1) a.openNoticeAll();
                else if (which == 2) switchTab(T_UPCOMING);
                else a.toast("Coming soon");
            });
            head.addView(b, Ui.lpm(a, 44, 44, 8, 0, 0, 0));
        }
        page.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

        // tabs
        LinearLayout tabs = new LinearLayout(a);
        tabs.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 8));
        for (int i = 0; i < TABS.length; i++) {
            final int k = i;
            TextView t = Ui.tv(a, TABS[i], 15, Ui.WHITE, k == tab);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setPadding(Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10));
            if (k == tab) t.setBackground(Ui.bg(a, 0xFF1FA84F, 24, 0));
            else t.setAlpha(0.9f);
            Ui.pressFx(t);
            t.setOnClickListener(v -> { if (k != tab) switchTab(k); });
            tabs.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
        }
        page.addView(tabs, new LinearLayout.LayoutParams(MATCH, WRAP));

        // exams of this tab
        List<ExamData.Exam> all = ExamFilter.apply(ExamData.exams());
        List<ExamData.Exam> items = new ArrayList<>();
        for (ExamData.Exam e : all) {
            boolean in = tab == T_LIVE ? e.status == ExamData.LIVE
                : tab == T_UPCOMING ? e.status == ExamData.UPCOMING
                : tab == T_ARCHIVE ? e.status == ExamData.PREVIOUS : e.free;
            if (in) items.add(e);
        }

        if (ExamFilter.active()) {
            LinearLayout fb = new LinearLayout(a);
            fb.setGravity(Gravity.CENTER_VERTICAL);
            fb.setBackground(Ui.bg(a, 0x26FFFFFF, 16, 0));
            fb.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
            fb.addView(Ui.tv(a, "Filter is on", 13.5f, Ui.WHITE, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
            TextView x = Ui.tv(a, "Clear  ✕", 13, Ui.WHITE, true);
            x.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
            x.setOnClickListener(v -> { ExamFilter.clear(); render(); });
            fb.addView(x);
            page.addView(fb, Ui.lpm(a, MATCH, WRAP, 16, 0, 16, 6));
        }

        if (items.isEmpty()) {
            LinearLayout empty = new LinearLayout(a);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            ImageView ic = new ImageView(a);
            ic.setImageResource(R.drawable.ic_h_exam);
            ic.setColorFilter(Ui.WHITE);
            empty.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 64), Ui.dp(a, 64)));
            TextView tx = Ui.tv(a, ExamFilter.active() ? "No exams match the filter." : "No exams in this tab.", 18, Ui.WHITE, false);
            tx.setGravity(Gravity.CENTER);
            empty.addView(tx, Ui.lpm(a, WRAP, WRAP, 0, 18, 0, 0));
            page.addView(empty, new LinearLayout.LayoutParams(MATCH, 0, 1f));
            return;
        }

        ScrollView sv = new ScrollView(a);
        sv.setFillViewport(false);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 28));
        sv.addView(list, new ScrollView.LayoutParams(MATCH, WRAP));
        for (ExamData.Exam e : items) list.addView(cards.card(e), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 14));
        page.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
    }
}
