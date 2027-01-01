package com.rajibtutorial;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * New native Home — layout copied from the reference app screenshots
 * (header, greeting, 8 round-icon shortcuts, "My Learning" cards, banner, bottom bar),
 * coloured in a pink / coral (Claude-icon) palette.
 * All content (courses, live class, resources, FAQ) still comes from the control panel via Store.
 */
final class PinkHomeScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static final int PINK = 0xFFE5486F, CORAL = 0xFFD97757;
    // theme (light / dark) — resolved in applyTheme()
    private int BG, INK, MUTED, SOFT, LINEC, NAVBG;
    private boolean dark;
    private FrameLayout host;

    /** "system" | "light" | "dark" (older installs only stored a dark on/off flag). */
    static String themeMode(Context c) {
        SharedPreferences sp = c.getSharedPreferences("rf_home", Context.MODE_PRIVATE);
        return sp.getString("mode", sp.getBoolean("dark", false) ? "dark" : "light");
    }

    static boolean isDark(Context c) {
        String m = themeMode(c);
        if ("system".equals(m)) {
            return (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        }
        return "dark".equals(m);
    }

    /** Re-draws the home in the current theme (used by More → Appearance). */
    void rebuild() {
        if (host == null) return;
        host.removeAllViews();
        host.addView(buildInner(), new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    
    private void applyTheme() {
        dark = isDark(a);
        BG    = dark ? 0xFF17121A : 0xFFFFFFFF;
        INK   = dark ? 0xFFF6EAEE : 0xFF2A1B20;
        MUTED = dark ? 0xFFB9A4AC : 0xFF8A737B;
        SOFT  = dark ? 0xFF2B1D25 : 0xFFFFF1F4;
        LINEC = dark ? 0x33FFFFFF : 0x33E5486F;
        NAVBG = dark ? 0xFF1E1620 : 0xFFFFFFFF;
    }

    private static final int[] SC_ICONS = {R.drawable.ic_h_job, R.drawable.ic_h_qbank, R.drawable.ic_h_exam, R.drawable.ic_h_campaign,
        R.drawable.ic_h_duet, R.drawable.ic_h_cap, R.drawable.ic_h_bookopen, R.drawable.ic_h_faq};
    private static final int[] LN_ICONS = {R.drawable.ic_h_play, R.drawable.ic_h_book, R.drawable.ic_h_exam, R.drawable.ic_h_target};

    private ImageView icon(int res, float sizeDp, int tint) {
        ImageView v = new ImageView(a);
        v.setImageResource(res);
        v.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setLayoutParams(new ViewGroup.LayoutParams(Ui.dp(a, sizeDp), Ui.dp(a, sizeDp)));
        return v;
    }

    // label, emoji, gradient start, gradient end
    private static final Object[][] SHORTCUTS = {
        {"Job Care",          "💼", 0xFF17915A, 0xFF22C55E},
        {"Question\nBank (Non)",    "📖", 0xFF1D6FE0, 0xFF38BDF8},
        {"Live Exam",         "📝", 0xFFE8622C, 0xFFFB923C},
        {"Job\nCircular",     "📢", 0xFF7C4DDB, 0xFFA78BFA},
        {"DUET\nAdmission",   "🏫", 0xFF0E9F8E, 0xFF2DD4BF},
        {"Academic",          "🎓", 0xFFDB2777, 0xFFF472B6},
        {"Book Store",        "📚", 0xFF15803D, 0xFF34A870},
        {"FAQ",               "❓", 0xFF2563EB, 0xFF4FA3F7},
    };
    // label, emoji, gradient start, gradient end
    private static final Object[][] LEARNING = {
        {"My\nCourse",   "▶",  0xFF7C4DDB, 0xFFB197FC},
        {"My\nBook",     "📘", 0xFF15803D, 0xFF34C77B},
        {"My\nExam",     "📝", 0xFFEA6A1F, 0xFFFDA04A},
        {"My\nProgress", "🎯", 0xFF1D6FE0, 0xFF4FB3F7},
    };

    private final NativeHomeActivity a;
    private ScrollView sv;
    private TextView greetTv, liveTitle, liveSub;
    private LinearLayout adBox, sections;
    private View liveBanner;

    PinkHomeScreen(NativeHomeActivity host) { a = host; }

    // ── build ───────────────────────────────────────────────
    @Override
    View build() {
        host = new FrameLayout(a);
        host.addView(buildInner(), new FrameLayout.LayoutParams(MATCH, MATCH));
        FrameLayout wrap = new FrameLayout(a);
        wrap.addView(host, new FrameLayout.LayoutParams(MATCH, MATCH));
        TextView wa = Ui.tv(a, "💬", 24, Ui.WHITE, false);        // floating WhatsApp button
        wa.setGravity(Gravity.CENTER);
        wa.setBackground(Ui.circle(0xFF25D366));
        wa.setElevation(Ui.dp(a, 6));
        Ui.pressFx(wa);
        wa.setOnClickListener(v -> { if (!Links.open(a, Store.WHATSAPP)) a.toast("Could not open WhatsApp"); });
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(Ui.dp(a, 54), Ui.dp(a, 54), Gravity.BOTTOM | Gravity.END);
        wp.setMargins(0, 0, Ui.dp(a, 14), Ui.dp(a, 14));
        wrap.addView(wa, wp);
        return wrap;
    }

    private void toggleTheme() {
        String nm = isDark(a) ? "light" : "dark";
        a.getSharedPreferences("rf_home", Context.MODE_PRIVATE).edit().putString("mode", nm).putBoolean("dark", "dark".equals(nm)).apply();
        host.removeAllViews();
        host.addView(buildInner(), new FrameLayout.LayoutParams(MATCH, MATCH));
        a.homeChrome(true);
        a.refreshNav();
    }

    private View buildInner() {
        applyTheme();
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);

        page.addView(header(), new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 56)));

        View line = new View(a);                                   // thin gradient line under the header
        line.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Glass.GREEN, Glass.BLUE, Glass.ORANGE}));
        page.addView(line, new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 2)));

        sv = new ScrollView(a);
        sv.setFillViewport(true);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));
        page.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // greeting
        greetTv = Ui.tv(a, "Hello", 22, PINK, true);
        root.addView(greetTv, Ui.lpm(a, MATCH, WRAP, 20, 18, 20, 0));
        root.addView(Ui.tv(a, "Ready to learn something new?", 15, INK, false), Ui.lpm(a, MATCH, WRAP, 20, 2, 20, 14));

        // 2 x 4 round-icon shortcuts
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 4; c++) {
                final int idx = r * 4 + c;
                row.addView(shortcut(idx), new LinearLayout.LayoutParams(0, WRAP, 1f));
            }
            root.addView(row, Ui.lpm(a, MATCH, WRAP, 10, 0, 10, 14));
        }

        // My Learning
        LinearLayout lh = new LinearLayout(a);
        lh.setOrientation(LinearLayout.HORIZONTAL);
        lh.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout lic = new FrameLayout(a);
        lic.setBackground(Ui.grad(a, PINK, CORAL, 10));
        ImageView lii = icon(R.drawable.ic_h_learn, 20, Ui.WHITE);
        lic.addView(lii, new FrameLayout.LayoutParams(Ui.dp(a, 20), Ui.dp(a, 20), Gravity.CENTER));
        lh.addView(lic, Ui.lpm(a, Ui.dp(a, 36), Ui.dp(a, 36), 0, 0, 10, 0));
        lh.addView(Ui.tv(a, "My Learning", 19, INK, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView all = Ui.tv(a, "See all ›", 14, PINK, true);
        Ui.pressFx(all);
        all.setOnClickListener(v -> a.openCoursesTab());
        lh.addView(all);
        root.addView(lh, Ui.lpm(a, MATCH, WRAP, 20, 8, 20, 12));

        LinearLayout lrow = new LinearLayout(a);
        lrow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < LEARNING.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(a, 112), 1f);
            p.setMargins(Ui.dp(a, i == 0 ? 0 : 5), 0, Ui.dp(a, i == LEARNING.length - 1 ? 0 : 5), 0);
            lrow.addView(learningCard(i), p);
        }
        root.addView(lrow, Ui.lpm(a, MATCH, WRAP, 16, 0, 16, 16));

        // ad / offer banners (website: Admin → Ad Offers)
        adBox = new LinearLayout(a);
        adBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(adBox, Ui.lpm(a, MATCH, WRAP, 16, 0, 16, 0));

        // banner (live class from the control panel)
        LinearLayout banner = new LinearLayout(a);
        banner.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{PINK, CORAL});
        bg.setCornerRadius(Ui.dp(a, 18));
        banner.setBackground(bg);
        banner.setPadding(Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16));
        banner.setElevation(Ui.dp(a, 3));
        banner.addView(Ui.pill(a, "LIVE", Ui.WHITE, 0x40FFFFFF));
        liveTitle = Ui.tv(a, "Live Class", 20, Ui.WHITE, true);
        banner.addView(liveTitle, Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        liveSub = Ui.tv(a, "Join the class", 13, 0xE6FFFFFF, false);
        banner.addView(liveSub, Ui.lpm(a, MATCH, WRAP, 0, 3, 0, 0));
        Ui.pressFx(banner);
        banner.setOnClickListener(v -> a.openLive(false));
        liveBanner = banner;
        root.addView(banner, Ui.lpm(a, MATCH, WRAP, 16, 0, 16, 18));

        // YouTube Premium Test APK: latest build from the fixed "ytp-latest" release
        TextView ytp = Ui.tv(a, "⬇ YouTube Premium Test APK", 16, Ui.WHITE, true);
        ytp.setGravity(Gravity.CENTER);
        ytp.setBackground(Ui.grad(a, PINK, CORAL, 14));
        ytp.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 14));
        Ui.pressFx(ytp);
        ytp.setOnClickListener(v -> {
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                        "https://github.com/raseledutools/rajib-tutorial-web/releases/download/ytp-latest/YouTubePremiumTest.apk")));
            } catch (android.content.ActivityNotFoundException e) {
                android.widget.Toast.makeText(a, "No browser found", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(ytp, Ui.lpm(a, MATCH, WRAP, 16, 0, 16, 18));

        sections = new LinearLayout(a);
        sections.setOrientation(LinearLayout.VERTICAL);
        root.addView(sections, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 84));

        refresh();
        return page;
    }

    // ── pieces ──────────────────────────────────────────────
    private View header() {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(dark ? 0x40FFFFFF : 0x99FFFFFF);          // frosted glass header
        bar.setPadding(Ui.dp(a, 6), 0, Ui.dp(a, 6), 0);

        bar.addView(iconBtn(R.drawable.ic_h_menu, 24, v -> a.showDrawer()), new LinearLayout.LayoutParams(Ui.dp(a, 42), MATCH));

        ImageView logo = new ImageView(a);                 // emblem + "RAJIB E-FACE" wordmark
        logo.setImageResource(dark ? R.drawable.logo_word_dark : R.drawable.logo_word);
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        logo.setContentDescription("Rajib E-Face");
        bar.addView(logo, Ui.lpm(a, 0, Ui.dp(a, 38), 4, 0, 4, 0));
        ((LinearLayout.LayoutParams) logo.getLayoutParams()).weight = 1f;

        bar.addView(iconBtn(R.drawable.ic_h_qr, 23, v -> a.startActivity(new Intent(a, StudyToolsActivity.class).putExtra("qr", true))),
            new LinearLayout.LayoutParams(Ui.dp(a, 38), MATCH));
        bar.addView(iconBtn(R.drawable.ic_h_search, 23, v -> a.openSearch()), new LinearLayout.LayoutParams(Ui.dp(a, 38), MATCH));
        bar.addView(iconBtn(dark ? R.drawable.ic_h_sun : R.drawable.ic_h_moon, 23, v -> toggleTheme()),
            new LinearLayout.LayoutParams(Ui.dp(a, 38), MATCH));
        return bar;
    }

    private View iconBtn(int res, float sizeDp, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(a);
        f.addView(icon(res, sizeDp, INK), new FrameLayout.LayoutParams(Ui.dp(a, sizeDp), Ui.dp(a, sizeDp), Gravity.CENTER));
        Ui.pressFx(f);
        f.setOnClickListener(l);
        return f;
    }

    private View shortcut(final int idx) {
        Object[] d = SHORTCUTS[idx];
        int c1 = (Integer) d[2], c2 = (Integer) d[3];
        LinearLayout cell = new LinearLayout(a);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);

        FrameLayout tile = new FrameLayout(a);                     // gradient squircle
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        g.setCornerRadius(Ui.dp(a, 24));
        tile.setBackground(g);
        tile.setElevation(Ui.dp(a, 3));
        FrameLayout ring = new FrameLayout(a);                     // white circle with a soft coloured ring
        GradientDrawable rg = new GradientDrawable();
        rg.setShape(GradientDrawable.OVAL);
        rg.setColor(Ui.WHITE);
        rg.setStroke(Ui.dp(a, 3), (c1 & 0x00FFFFFF) | 0x59000000);
        ring.setBackground(rg);
        ring.addView(icon(SC_ICONS[idx], 25, c1), new FrameLayout.LayoutParams(Ui.dp(a, 25), Ui.dp(a, 25), Gravity.CENTER));
        tile.addView(ring, new FrameLayout.LayoutParams(Ui.dp(a, 46), Ui.dp(a, 46), Gravity.CENTER));
        cell.addView(tile, new LinearLayout.LayoutParams(Ui.dp(a, 66), Ui.dp(a, 66)));

        TextView lb = Ui.tv(a, (String) d[0], 12.5f, INK, true);
        lb.setGravity(Gravity.CENTER);
        lb.setMaxLines(2);
        cell.addView(lb, Ui.lpm(a, MATCH, WRAP, 2, 6, 2, 0));

        Ui.pressFx(cell);
        cell.setOnClickListener(v -> onShortcut(idx));
        return cell;
    }

    private View learningCard(final int idx) {
        Object[] d = LEARNING[idx];
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{(Integer) d[2], (Integer) d[3]});
        g.setCornerRadius(Ui.dp(a, 18));
        c.setBackground(g);
        c.setElevation(Ui.dp(a, 3));
        c.setPadding(Ui.dp(a, 6), Ui.dp(a, 12), Ui.dp(a, 6), Ui.dp(a, 8));
        FrameLayout box = new FrameLayout(a);                      // translucent rounded icon box
        box.setBackground(Ui.bg(a, 0x38FFFFFF, 14, 0x66FFFFFF));
        box.addView(icon(LN_ICONS[idx], 22, Ui.WHITE), new FrameLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22), Gravity.CENTER));
        c.addView(box, new LinearLayout.LayoutParams(Ui.dp(a, 46), Ui.dp(a, 46)));
        TextView t = Ui.tv(a, (String) d[0], 13, Ui.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setGravity(Gravity.CENTER | Gravity.BOTTOM);
        c.addView(t, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        Ui.pressFx(c);
        c.setOnClickListener(v -> onLearning(idx));
        return c;
    }

    // ── ad banner ───────────────────────────────────────────
    private static final int[][] AD_THEMES = {{0xFFF26A0F, 0xFFFF7719}, {0xFF7C3AED, 0xFFDB2777}, {0xFF2563EB, 0xFF06B6D4},
        {0xFF16A34A, 0xFF84CC16}, {0xFFF59E0B, 0xFFEF4444}, {0xFF111827, 0xFF4B5563}};
    private Runnable adTick;

    private static String str(Map<?, ?> m, String k) {
        Object v = m.get(k);
        return v == null ? "" : v.toString().trim();
    }

    private static Map<?, ?> builtIn(String title, String text, String button, int colour, Runnable go) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("t", title);
        m.put("d", text);
        m.put("b", button);
        m.put("c", colour);
        m.put("go", go);
        return m;
    }

    private void renderAds() {
        if (adBox == null) return;
        if (adTick != null) adBox.removeCallbacks(adTick);
        adBox.removeAllViews();
        final List<Map<?, ?>> list = new ArrayList<>();
        if (Store.live.ads instanceof List)
            for (Object o : (List<?>) Store.live.ads) {
                if (!(o instanceof Map) || list.size() >= 6) continue;
                Map<?, ?> m = (Map<?, ?>) o;
                if (!Boolean.FALSE.equals(m.get("on")) && !str(m, "t").isEmpty()) list.add(m);
            }
        if (list.isEmpty()) {
            list.add(builtIn("Our Courses", "Job preparation · DUET admission · Academic support", "See courses", 0, a::openCoursesTab));
            list.add(builtIn("Live Exam", "Practice. Improve. Get ready.", "Take an exam", 1, () -> a.openLive(true)));
            list.add(builtIn("Book Store", "Books and E-Books for your preparation", "Browse books", 3, () -> a.openBooks(false)));
        }

        final android.widget.ViewFlipper flip = new android.widget.ViewFlipper(a);
        for (Map<?, ?> m : list) flip.addView(adSlide(m));
        android.view.animation.Animation in = new android.view.animation.TranslateAnimation(1, 1f, 1, 0f, 1, 0f, 1, 0f);
        android.view.animation.Animation out = new android.view.animation.TranslateAnimation(1, 0f, 1, -1f, 1, 0f, 1, 0f);
        in.setDuration(350);
        out.setDuration(350);
        flip.setInAnimation(in);
        flip.setOutAnimation(out);
        FrameLayout frame = new FrameLayout(a);
        frame.setBackground(Ui.grad(a, PINK, CORAL, 20));
        frame.setPadding(Ui.dp(a, 3), Ui.dp(a, 3), Ui.dp(a, 3), Ui.dp(a, 3));
        frame.addView(flip, new FrameLayout.LayoutParams(MATCH, MATCH));
        adBox.addView(frame, new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 144)));

        final TextView dots = Ui.tv(a, "", 14, PINK, true);
        dots.setGravity(Gravity.CENTER);
        adBox.addView(dots, Ui.lpm(a, MATCH, WRAP, 0, 2, 0, Store.adminIn ? 4 : 10));
        if (Store.adminIn) {                                  // admin: add / manage banners right from the home page
            LinearLayout bar = new LinearLayout(a);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.addView(Ui.smallBtn(a, "+ Banner photo", Ui.ACCENT, v -> a.dialogs.banner(-1)));
            bar.addView(Ui.smallBtn(a, "Manage banners", Ui.ACCENT, v -> a.openAdmin()), Ui.lpm(a, WRAP, WRAP, 8, 0, 0, 0));
            adBox.addView(bar, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        }
        if (list.size() < 2) return;
        final Runnable paint = () -> {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < list.size(); i++) b.append(i == flip.getDisplayedChild() ? "● " : "○ ");
            dots.setText(b.toString().trim());
        };
        paint.run();
        for (final int step : new int[]{-1, 1}) {
            TextView arrow = Ui.tv(a, step < 0 ? "‹" : "›", 22, PINK, true);
            arrow.setGravity(Gravity.CENTER);
            arrow.setBackground(Ui.circle(0xF2FFFFFF));
            arrow.setOnClickListener(v -> {
                if (step < 0) flip.showPrevious(); else flip.showNext();
                paint.run();
            });
            frame.addView(arrow, new FrameLayout.LayoutParams(Ui.dp(a, 34), Ui.dp(a, 34),
                Gravity.CENTER_VERTICAL | (step < 0 ? Gravity.START : Gravity.END)));
        }
        adTick = new Runnable() {
            @Override public void run() {
                flip.showNext();
                paint.run();
                adBox.postDelayed(this, 5000);
            }
        };
        adBox.postDelayed(adTick, 5000);
    }

    private View adSlide(Map<?, ?> m) {
        int c = m.get("c") instanceof Number ? ((Number) m.get("c")).intValue() : 0;
        if (c < 0 || c >= AD_THEMES.length) c = 0;
        if (str(m, "d").isEmpty() && str(m, "b").isEmpty() && !Store.safeUrl(str(m, "i")).isEmpty()) {
            View full = HomeCards.cover(a, str(m, "t"), str(m, "i"), AD_THEMES[c][0], AD_THEMES[c][1]);
            final String link = Store.safeUrl(str(m, "u"));
            if (!link.isEmpty()) full.setOnClickListener(v -> { if (!Links.open(a, link)) a.toast("Could not open the link"); });
            return full;
        }
        LinearLayout card = new LinearLayout(a);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.grad(a, AD_THEMES[c][0], AD_THEMES[c][1], 18));
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.pill(a, "Ad · Offer", Ui.WHITE, 0x40FFFFFF));
        col.addView(Ui.ellipsized(a, str(m, "t"), 17, Ui.WHITE, true, 2), Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 0));
        if (!str(m, "d").isEmpty()) col.addView(Ui.ellipsized(a, str(m, "d"), 12.5f, Ui.WHITE, false, 2));
        final String url = Store.safeUrl(str(m, "u"));
        final Object go = m.get("go");
        if ((go != null || !url.isEmpty()) && !str(m, "b").isEmpty())
            col.addView(Ui.tv(a, str(m, "b") + " →", 13, Ui.WHITE, true), Ui.lpm(a, WRAP, WRAP, 0, 6, 0, 0));
        card.addView(col, new LinearLayout.LayoutParams(0, WRAP, 1f));

        final String img = Store.safeUrl(str(m, "i"));
        if (!img.isEmpty()) {
            final ImageView pic = new ImageView(a);
            pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
            card.addView(pic, Ui.lpm(a, Ui.dp(a, 96), Ui.dp(a, 96), 8, 0, 0, 0));
            new Thread(() -> {
                try {
                    java.net.URLConnection con = new java.net.URL(img).openConnection();
                    con.setConnectTimeout(10000);
                    con.setReadTimeout(10000);
                    try (java.io.InputStream in = con.getInputStream()) {
                        final android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeStream(in);
                        if (bm != null) pic.post(() -> pic.setImageBitmap(bm));
                    }
                } catch (Exception | OutOfMemoryError ignored) { }   // the text banner still shows
            }).start();
        }
        if (go instanceof Runnable) {
            Ui.pressFx(card);
            card.setOnClickListener(v -> ((Runnable) go).run());
        } else if (!url.isEmpty()) {
            Ui.pressFx(card);
            card.setOnClickListener(v -> { if (!Links.open(a, url)) a.toast("Could not open the link"); });
        }
        return card;
    }

    // ── actions ─────────────────────────────────────────────
    private void onShortcut(int idx) {
        switch (idx) {
            case 0: a.openCourses("job"); break;
            case 1: a.openResources(Store.R_QBANK); break;
            case 2: a.openLive(true); break;
            case 3: a.openResources(Store.R_CIRCULAR); break;
            case 4: a.openCourses("duet"); break;
            case 5: a.openCourses("diploma"); break;
            case 6: a.openBooks(false); break;
            default: a.openInfo("faq");
        }
    }

    private void onLearning(int idx) {
        switch (idx) {
            case 0: a.openCoursesTab(); break;
            case 1: a.openBooks(true); break;
            case 2: a.openLive(true); break;
            default: a.openQb();
        }
    }

    // ── data ────────────────────────────────────────────────
    @Override
    void refresh() {
        if (greetTv == null) return;
        Store.Member m = Store.curMember();
        String name = m != null && m.name != null ? m.name.trim() : "";
        greetTv.setText(name.isEmpty() ? "Hello" : "Hello, " + name);
        String ct = Store.live.classTitle;
        liveTitle.setText(ct != null && !ct.trim().isEmpty() ? ct : "Live Class");
        String ctime = Store.live.classTime;
        liveSub.setText(ctime != null && !ctime.trim().isEmpty() ? ctime : "Tap to join the class");
        liveBanner.setVisibility(Store.safeUrl(Store.live.classUrl).isEmpty() ? View.GONE : View.VISIBLE);
        renderAds();
        renderSections();
    }

    // ── home sections (same order as the reference app) ─────
    private void renderSections() {
        if (sections == null) return;
        sections.removeAllViews();
        courseSection("💼", "Job Care", "job", 0xFF7A1F45, 0xFFB93A63, true);
        courseSection("🏛", "DUET Admission", "duet", SOFT, SOFT, false);
        courseSection("🎓", "Academic Care", "diploma", 0xFF8E3B2F, 0xFFC05F45, true);
        bookSection("📕", "Book Store", Store.R_BOOK, dark ? 0xFF2D211C : 0xFFFFEFE6, dark ? 0xFF2D211C : 0xFFFFEFE6, false);
        bookSection("📱", "E-Book", Store.R_EBOOK, 0xFF151B54, 0xFF137C8C, true);
        teacherSection();
    }

    /** Rounded panel with "icon  title  See all ›" and a sideways-scrolling row; returns the row. */
    private LinearLayout section(String icon, String title, int c1, int c2, boolean onDark, Runnable seeAll) {
        int fg = onDark ? Ui.WHITE : INK;
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.grad(a, c1, c2, 22));
        panel.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 14));
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        int res = R.drawable.ic_h_cap, col = 0xFF2563EB;
        if (title.equals("Job Care")) { res = R.drawable.ic_h_job; col = 0xFF17915A; }
        else if (title.equals("DUET Admission")) { res = R.drawable.ic_h_duet; col = 0xFF0E9F8E; }
        else if (title.equals("Academic Care")) col = 0xFFDB2777;
        else if (title.equals("Book Store")) { res = R.drawable.ic_h_bookopen; col = 0xFF15803D; }
        else if (title.equals("E-Book")) { res = R.drawable.ic_h_book; col = 0xFF7C4DDB; }
        View ic = MenuIcon.box(a, res, col);
        head.addView(ic, Ui.lpm(a, Ui.dp(a, 36), Ui.dp(a, 36), 0, 0, 10, 0));
        head.addView(Ui.tv(a, title, 18, fg, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        if (seeAll != null) {
            TextView all = Ui.tv(a, "See all ›", 14, onDark ? Ui.WHITE : PINK, true);
            Ui.pressFx(all);
            all.setOnClickListener(v -> seeAll.run());
            head.addView(all);
        }
        panel.addView(head, Ui.lpm(a, MATCH, WRAP, 14, 0, 14, 12));
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(a);
        row.setPadding(Ui.dp(a, 9), 0, Ui.dp(a, 9), 0);
        hs.addView(row, new ViewGroup.LayoutParams(WRAP, WRAP));
        panel.addView(hs);
        sections.addView(panel, Ui.lpm(a, MATCH, WRAP, 14, 0, 14, 16));
        return row;
    }

    private void addCard(LinearLayout row, View card) {
        int w = (a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 66)) / 2;
        row.addView(card, Ui.lpm(a, w, WRAP, 5, 0, 5, 0));
    }

    private void emptyNote(LinearLayout row, boolean onDark) {
        row.addView(Ui.tv(a, a.loading ? "Loading…" : "Coming soon.", 13, onDark ? Ui.WHITE : MUTED, false),
            Ui.lpm(a, WRAP, WRAP, 6, 4, 6, 4));
    }

    private void courseSection(String icon, String title, String cat, int c1, int c2, boolean onDark) {
        LinearLayout row = section(icon, title, c1, c2, onDark, () -> a.openCourses(cat));
        for (Store.Course c : Store.courses)
            if (cat.equals(c.category)) addCard(row, HomeCards.course(a, c, dark ? 0xFF211822 : Ui.WHITE, INK, MUTED));
        if (row.getChildCount() == 0) emptyNote(row, onDark);
    }

    private void bookSection(String icon, String title, final String type, int c1, int c2, boolean onDark) {
        LinearLayout row = section(icon, title, c1, c2, onDark, () -> a.openBooks(Store.R_EBOOK.equals(type)));
        if (Store.R_EBOOK.equals(type))                       // navy → purple → teal panel
            ((View) row.getParent().getParent()).setBackground(glow(22, 0xFF151B54, 0xFF5B3A9E, 0xFF137C8C));
        int w = (a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 66)) / 2;
        for (final Store.Resource r : Store.resources) {
            if (!type.equals(r.type)) continue;
            android.widget.FrameLayout card = new android.widget.FrameLayout(a);
            View back = new View(a);                          // white card that the cover sticks out of
            back.setBackground(Ui.bg(a, dark ? 0xFF211822 : Ui.WHITE, 16, 0));
            android.widget.FrameLayout.LayoutParams bp = new android.widget.FrameLayout.LayoutParams(MATCH, MATCH);
            bp.topMargin = Ui.dp(a, 52);
            card.addView(back, bp);
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 10), Ui.dp(a, 12));
            int cw = (int) (w * .74f);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(cw, (int) (cw * 1.42f));
            cp.gravity = Gravity.CENTER_HORIZONTAL;
            box.addView(HomeCards.cover(a, r.title, r.image, CORAL, PINK), cp);
            TextView name = Ui.ellipsized(a, r.title, 14, INK, true, 2);
            name.setMinLines(2);
            box.addView(name, Ui.lpm(a, MATCH, WRAP, 0, 10, 0, 0));
            String by = r.author.isEmpty() ? r.note : r.author;
            box.addView(Ui.ellipsized(a, by, 12.5f, MUTED, false, 1), Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 0));
            box.addView(Ui.tv(a, r.price.isEmpty() ? "" : "৳" + r.price, 15, dark ? 0xFF6EE7B7 : 0xFF0B6B45, true),
                Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 0));
            card.addView(box);
            Ui.pressFx(card);
            if (Store.adminIn) {
                card.setOnLongClickListener(v -> { a.dialogs.confirmDelResource(r.id); return true; });
                card.setOnClickListener(v -> a.dialogs.resource(type, r.id, ""));
            } else {
                card.setOnClickListener(v -> {
                    if (r.url.isEmpty()) a.dialogs.contactAdmin();          // printed book: order it
                    else if (!Links.open(a, r.url)) a.toast("Could not open the file");
                });
            }
            addCard(row, card);
        }
        if (Store.adminIn) row.addView(Ui.smallBtn(a, "+ Add book", Ui.ACCENT, v -> a.dialogs.resource(type, null, "")));
        else if (row.getChildCount() == 0) emptyNote(row, onDark);
    }

    private android.graphics.drawable.GradientDrawable glow(float radius, int... colors) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR, colors);
        g.setCornerRadius(Ui.dp(a, (int) radius));
        return g;
    }

    private void teacherSection() {
        int panel = dark ? 0xFF201A2A : 0xFFF1EEF8;
        LinearLayout row = section("👨‍🏫", "Teacher Panel", panel, panel, dark, null);
        int w = (a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 66)) / 2;
        for (final Store.Resource r : Store.resources) {
            if (!Store.R_TEACHER.equals(r.type)) continue;
            android.widget.FrameLayout card = new android.widget.FrameLayout(a);
            card.setBackground(glow(18, 0xFF12A866, 0xFF2F80ED, 0xFFF5A623));      // gradient border
            card.setPadding(Ui.dp(a, 2), Ui.dp(a, 2), Ui.dp(a, 2), Ui.dp(a, 2));
            android.widget.FrameLayout photo = HomeCards.cover(a, "", r.url, 0xFF334155, 0xFF1E293B);
            LinearLayout text = new LinearLayout(a);                               // floats over the photo
            text.setOrientation(LinearLayout.VERTICAL);
            text.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xE6000000}));
            text.setPadding(Ui.dp(a, 10), Ui.dp(a, 36), Ui.dp(a, 10), Ui.dp(a, 12));
            text.addView(Ui.ellipsized(a, r.title, 15, Ui.WHITE, true, 1));
            text.addView(Ui.ellipsized(a, r.note, 12, 0xFFE5E7EB, false, 1));
            photo.addView(text, new android.widget.FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM));
            card.addView(photo, new android.widget.FrameLayout.LayoutParams(MATCH, (int) (w * 1.45f)));
            if (Store.adminIn) {
                Ui.pressFx(card);
                card.setOnLongClickListener(v -> { a.dialogs.confirmDelResource(r.id); return true; });
                card.setOnClickListener(v -> a.dialogs.resource(Store.R_TEACHER, r.id, ""));
            }
            addCard(row, card);
        }
        if (Store.adminIn) row.addView(Ui.smallBtn(a, "+ Add teacher", Ui.ACCENT, v -> a.dialogs.resource(Store.R_TEACHER, null, "")));
        else if (row.getChildCount() == 0) emptyNote(row, dark);
    }
}
