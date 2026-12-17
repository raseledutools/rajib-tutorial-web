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
import java.util.Locale;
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
        {"Job Care",          "💼", 0xFFE5486F, 0xFFF08A7A},
        {"Question\nBank (Non)",    "📖", 0xFFD97757, 0xFFF2A97A},
        {"Live Exam",         "📝", 0xFFEC4899, 0xFFF9A8D4},
        {"Job\nCircular",     "📢", 0xFFC2416B, 0xFFE8788F},
        {"DUET\nAdmission",   "🏫", 0xFFF0617F, 0xFFF7A08C},
        {"Academic",          "🎓", 0xFFDB2777, 0xFFF472B6},
        {"Book Store",        "📚", 0xFFCC5B45, 0xFFEE9A73},
        {"FAQ",               "❓", 0xFFE0567F, 0xFFF3A2B5},
    };
    // label, emoji, gradient start, gradient end
    private static final Object[][] LEARNING = {
        {"My\nCourse",   "▶",  0xFFE5486F, 0xFFF38DA3},
        {"My\nBook",     "📘", 0xFFD97757, 0xFFF4B089},
        {"My\nExam",     "📝", 0xFFEC4899, 0xFFF8B4D9},
        {"My\nProgress", "🎯", 0xFFC2416B, 0xFFEA8AA2},
    };

    private final NativeHomeActivity a;
    private ScrollView sv;
    private TextView greetTv, liveTitle, liveSub, countTv;
    private LinearLayout listWrap, chipBar, adBox;
    private View coursesAnchor, faqAnchor;
    private String filterCat = "";          // "" = all | job | duet | diploma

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
        page.setBackgroundColor(BG);

        page.addView(header(), new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 56)));

        View line = new View(a);                                   // thin gradient line under the header
        line.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{PINK, CORAL}));
        page.addView(line, new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 2)));

        sv = new ScrollView(a);
        sv.setFillViewport(true);
        sv.setBackgroundColor(BG);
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
        root.addView(banner, Ui.lpm(a, MATCH, WRAP, 16, 0, 16, 18));

        // courses
        coursesAnchor = Ui.tv(a, "Courses", 19, INK, true);
        root.addView(coursesAnchor, Ui.lpm(a, MATCH, WRAP, 20, 4, 20, 0));
        countTv = Ui.tv(a, "", 12.5f, MUTED, false);
        root.addView(countTv, Ui.lpm(a, MATCH, WRAP, 20, 2, 20, 10));
        chipBar = new LinearLayout(a);
        chipBar.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(chipBar, new ViewGroup.LayoutParams(WRAP, WRAP));
        root.addView(hs, Ui.lpm(a, MATCH, WRAP, 16, 0, 16, 8));
        listWrap = new LinearLayout(a);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        root.addView(listWrap, Ui.lpm(a, MATCH, WRAP, 16, 0, 16, 0));

        // FAQ
        faqAnchor = Ui.tv(a, "FAQ", 19, INK, true);
        root.addView(faqAnchor, Ui.lpm(a, MATCH, WRAP, 20, 22, 20, 10));
        for (String[] f : HomeScreen.FAQ) root.addView(faqItem(f[0], f[1]), Ui.lpm(a, MATCH, WRAP, 16, 0, 16, 8));
        View sp = new View(a);
        root.addView(sp, new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 84)));

        refresh();
        return page;
    }

    // ── pieces ──────────────────────────────────────────────
    private View header() {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(BG);
        bar.setPadding(Ui.dp(a, 6), 0, Ui.dp(a, 6), 0);

        bar.addView(iconBtn(R.drawable.ic_h_menu, 24, v -> a.showDrawer()), new LinearLayout.LayoutParams(Ui.dp(a, 42), MATCH));

        ImageView logo = new ImageView(a);
        logo.setImageResource(R.drawable.ref_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        bar.addView(logo, Ui.lpm(a, Ui.dp(a, 34), Ui.dp(a, 34), 4, 0, 8, 0));
        TextView name = Ui.ellipsized(a, "Rajib E-Face", 16, INK, true, 1);
        bar.addView(name, new LinearLayout.LayoutParams(0, WRAP, 1f));

        bar.addView(iconBtn(R.drawable.ic_h_qr, 23, v -> a.startActivity(new Intent(a, StudyToolsActivity.class))),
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

    private View faqItem(String q, String ans) {
        final LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.bg(a, SOFT, 14, LINEC));
        c.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
        LinearLayout h = new LinearLayout(a);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.addView(Ui.tv(a, q, 14, INK, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        final TextView sign = Ui.tv(a, "＋", 18, PINK, true);
        h.addView(sign);
        final TextView body = Ui.tv(a, ans, 13, MUTED, false);
        body.setLineSpacing(0, 1.2f);
        body.setVisibility(View.GONE);
        c.addView(h);
        c.addView(body, Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        Ui.pressFx(c);
        c.setOnClickListener(v -> {
            boolean open = body.getVisibility() == View.VISIBLE;
            body.setVisibility(open ? View.GONE : View.VISIBLE);
            sign.setText(open ? "＋" : "－");
        });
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
        if (list.isEmpty()) return;

        final android.widget.ViewFlipper flip = new android.widget.ViewFlipper(a);
        for (Map<?, ?> m : list) flip.addView(adSlide(m));
        adBox.addView(flip, new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 150)));

        final TextView dots = Ui.tv(a, "", 14, PINK, true);
        dots.setGravity(Gravity.CENTER);
        adBox.addView(dots, Ui.lpm(a, MATCH, WRAP, 0, 2, 0, 10));
        if (list.size() < 2) return;
        final Runnable paint = () -> {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < list.size(); i++) b.append(i == flip.getDisplayedChild() ? "● " : "○ ");
            dots.setText(b.toString().trim());
        };
        paint.run();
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
        if (!url.isEmpty() && !str(m, "b").isEmpty())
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
        if (!url.isEmpty()) {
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

    private void setFilter(String cat) {
        filterCat = cat;
        renderList();
        scrollTo(coursesAnchor);
    }

    private void scrollTo(final View v) {
        if (sv != null && v != null) sv.post(() -> sv.smoothScrollTo(0, Math.max(0, v.getTop() - Ui.dp(a, 8))));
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
        renderAds();
        renderList();
    }

    private void chip(String label, final String cat) {
        boolean on = filterCat.equals(cat);
        TextView c = Ui.tv(a, label, 13, on ? Ui.WHITE : PINK, true);
        c.setGravity(Gravity.CENTER);
        c.setBackground(on ? Ui.grad(a, PINK, CORAL, 20) : Ui.bg(a, BG, 20, PINK));
        c.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 8));
        Ui.pressFx(c);
        c.setOnClickListener(v -> { filterCat = cat; renderList(); });
        chipBar.addView(c, Ui.lpm(a, WRAP, WRAP, 0, 0, 8, 0));
    }

    private void renderList() {
        if (listWrap == null) return;
        chipBar.removeAllViews();
        chip("All", "");
        chip("Job Care", "job");
        chip("DUET Admission", "duet");
        chip("Academic", "diploma");

        listWrap.removeAllViews();
        if (a.loading && Store.courses.isEmpty()) {
            countTv.setText("Loading…");
            return;
        }
        int n = 0;
        for (final Store.Course c : Store.courses) {
            if (!filterCat.isEmpty() && !filterCat.equals(c.category)) continue;
            n++;
            listWrap.addView(courseCard(c), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        }
        countTv.setText(String.format(Locale.US, "%d course%s", n, n == 1 ? "" : "s"));
        if (n == 0) {
            TextView e = Ui.tv(a, "No courses here yet.", 13.5f, MUTED, false);
            e.setGravity(Gravity.CENTER);
            listWrap.addView(e, Ui.lpm(a, MATCH, WRAP, 0, 16, 0, 16));
        }
    }

    private View courseCard(final Store.Course c) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.bg(a, dark ? 0xFF211822 : Ui.WHITE, 16, LINEC));
        card.setElevation(Ui.dp(a, 2));
        card.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        FrameLayout ic = new FrameLayout(a);
        ic.setBackground(Ui.grad(a, PINK, CORAL, 14));
        ic.addView(icon(R.drawable.ic_h_cap, 26, Ui.WHITE), new FrameLayout.LayoutParams(Ui.dp(a, 26), Ui.dp(a, 26), Gravity.CENTER));
        card.addView(ic, Ui.lpm(a, Ui.dp(a, 52), Ui.dp(a, 52), 0, 0, 12, 0));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        String title = c.courseName != null && !c.courseName.isEmpty() ? c.courseName : c.title;
        col.addView(Ui.ellipsized(a, title, 15, INK, true, 2));
        String sub = c.videos.size() + " video" + (c.videos.size() == 1 ? "" : "s");
        if (c.price > 0) sub += "  •  ৳" + c.price;
        col.addView(Ui.tv(a, sub, 12, MUTED, false), Ui.lpm(a, WRAP, WRAP, 0, 3, 0, 0));
        card.addView(col, new LinearLayout.LayoutParams(0, WRAP, 1f));
        card.addView(Ui.tv(a, "›", 22, PINK, true));
        Ui.pressFx(card);
        card.setOnClickListener(v -> a.openCourse(c.id));
        return card;
    }
}
