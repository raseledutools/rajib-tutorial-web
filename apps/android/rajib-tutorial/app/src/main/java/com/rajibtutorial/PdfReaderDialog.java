package com.rajibtutorial;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.pdf.PdfRenderer;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Full-screen PDF reader (WPS-like):
 *  - bottom tab bar: Read · Text · Reading mode · Go to · More
 *  - header + tab bar fade away after 3 s, while scrolling, and come back on tap
 *  - pure Reading mode: no header/footer, no text selection, warm paper colour; tap shows an exit pill
 */
final class PdfReaderDialog {

    private static final int MAX_SHOWN = 200_000;
    private static final long AUTO_HIDE_MS = 3000;

    private final StudyToolsActivity a;
    private final File pdf;
    private final String name;
    private final StudyToolsActivity.Saved saved;
    private final Runnable onClose;

    private Dialog d;
    private FrameLayout content;
    private LinearLayout topBar, bottomBar;
    private TextView ind, exitPill;
    private PdfReaderView view;
    private final TextView[] tabIcon = new TextView[5];
    private final TextView[] tabLbl = new TextView[5];

    private boolean chrome = true, reading = false, textMode = false;
    /** 1 = toolbars + status bar (first screen), 2 = scrolling: toolbars gone, page badge, 3 = deep scroll: full page. */
    private int stage = 1;
    private float scrollAcc = 0f;
    private TextView badge;
    private int sbH, navInset;
    private FrameLayout.LayoutParams bottomLp, badgeLp;
    private String fullText;
    private float textSize = 16f;

    private final Handler hh = new Handler(Looper.getMainLooper());
    private final Runnable hideR = this::hideChrome;
    private final Runnable hidePillR = () -> { if (exitPill != null) exitPill.setVisibility(View.GONE); };

    private PdfReaderDialog(StudyToolsActivity a, File pdf, String name, StudyToolsActivity.Saved saved, Runnable onClose) {
        this.a = a;
        this.pdf = pdf;
        this.name = name;
        this.saved = saved;
        this.onClose = onClose;
    }

    static void show(StudyToolsActivity a, File pdf, String name, StudyToolsActivity.Saved saved) {
        show(a, pdf, name, saved, null);
    }

    static void show(StudyToolsActivity a, File pdf, String name, StudyToolsActivity.Saved saved, Runnable onClose) {
        new PdfReaderDialog(a, pdf, name, saved, onClose).open();
    }

    /** The reader works on a scratch copy in the app cache; remove it the moment the reader closes. */
    private void dropTempCopy() {
        try {
            String p = pdf.getCanonicalPath();
            if (p.startsWith(a.getCacheDir().getCanonicalPath())) //noinspection ResultOfMethodCallIgnored
                pdf.delete();
        } catch (Exception ignored) { }
    }

    // ═════════════════════════ build ═════════════════════════
    private void open() {
        PdfRenderer renderer;
        ParcelFileDescriptor pfd;
        try {
            pfd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY);
            renderer = new PdfRenderer(pfd);
        } catch (Exception e) {
            a.showError(new Exception("Can't open this PDF. It may be damaged or password-protected."));
            dropTempCopy();
            if (onClose != null) onClose.run();
            return;
        }

        int sbId = a.getResources().getIdentifier("status_bar_height", "dimen", "android");
        sbH = sbId > 0 ? a.getResources().getDimensionPixelSize(sbId) : W.dp(a, 24);
        d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0xFF15171B);

        content = new FrameLayout(a);
        root.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ── header (WPS-style): title · grid · page box · close ──
        topBar = W.row(a);
        topBar.setBackgroundColor(0xFF1F2023);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(W.dp(a, 18), 0, W.dp(a, 6), 0);
        TextView title = W.text(a, name, 19, 0xFFFFFFFF, false);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        topBar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        HeaderIcon grid = new HeaderIcon(a, 0);
        grid.setOnClickListener(v -> goToDialog());
        topBar.addView(grid, W.lp(W.dp(a, 48), W.dp(a, 48)));

        ind = W.text(a, "", 16, 0xFFFFFFFF, false);
        ind.setGravity(Gravity.CENTER);
        ind.setMinWidth(W.dp(a, 36));
        ind.setPadding(W.dp(a, 6), W.dp(a, 5), W.dp(a, 6), W.dp(a, 5));
        android.graphics.drawable.GradientDrawable box = new android.graphics.drawable.GradientDrawable();
        box.setColor(0x00000000);
        box.setStroke(W.dp(a, 2), 0xFFFFFFFF);
        box.setCornerRadius(W.dp(a, 5));
        ind.setBackground(box);
        ind.setOnClickListener(v -> goToDialog());
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.leftMargin = W.dp(a, 10);
        ilp.rightMargin = W.dp(a, 10);
        topBar.addView(ind, ilp);

        HeaderIcon x = new HeaderIcon(a, 1);
        x.setOnClickListener(v -> d.dismiss());
        topBar.addView(x, W.lp(W.dp(a, 48), W.dp(a, 48)));
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, W.dp(a, 56), Gravity.TOP);
        tlp.topMargin = sbH;   // the status bar is visible on the first screen
        root.addView(topBar, tlp);

        // ── bottom tab bar ──
        bottomBar = W.row(a);
        bottomBar.setBackgroundColor(0xF01F2227);
        bottomBar.addView(backTab(), tabLp());
        bottomBar.addView(tab(0, "📖", "Read", v -> { if (reading) exitReading(); showPages(); }), tabLp());
        bottomBar.addView(tab(1, "Aa", "Text", v -> { if (reading) exitReading(); showTextScreen(); }), tabLp());
        bottomBar.addView(tab(2, "👓", "Reading", v -> enterReading()), tabLp());
        bottomBar.addView(tab(3, "🔢", "Go to", v -> goToDialog()), tabLp());
        bottomBar.addView(tab(4, "⋯", "More", v -> moreMenu()), tabLp());
        bottomLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, W.dp(a, 58), Gravity.BOTTOM);
        root.addView(bottomBar, bottomLp);

        // ── exit pill (reading mode) ──
        exitPill = W.text(a, "✕  Exit reading mode", 13.5f, 0xFFFFFFFF, true);
        exitPill.setGravity(Gravity.CENTER);
        exitPill.setPadding(W.dp(a, 18), W.dp(a, 10), W.dp(a, 18), W.dp(a, 10));
        W.ripple(exitPill, 0xE6262A31, 22);
        exitPill.setVisibility(View.GONE);
        exitPill.setOnClickListener(v -> exitReading());
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        plp.topMargin = W.dp(a, 40);
        root.addView(exitPill, plp);

        // ── page-number badge (bottom-left, shown while scrolling) ──
        badge = W.text(a, "1", 22, 0xFFFFFFFF, true);
        badge.setGravity(Gravity.CENTER);
        badge.setMinWidth(W.dp(a, 52));
        badge.setPadding(W.dp(a, 12), W.dp(a, 8), W.dp(a, 12), W.dp(a, 8));
        W.ripple(badge, 0xDD555A62, 8);
        badge.setVisibility(View.GONE);
        badge.setAlpha(0f);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        blp.leftMargin = W.dp(a, 20);
        blp.bottomMargin = W.dp(a, 24);
        badgeLp = blp;
        root.addView(badge, blp);

        // The layout always extends under the navigation bar, so hiding/showing it never moves the page;
        // the bottom bar and badge are lifted by the real nav-bar height while it is visible.
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int nb = ins.getSystemWindowInsetBottom();
            if (nb != navInset) {
                navInset = nb;
                bottomLp.bottomMargin = nb;
                badgeLp.bottomMargin = W.dp(a, 24) + nb;
                bottomBar.setLayoutParams(bottomLp);
                badge.setLayoutParams(badgeLp);
            }
            return ins;
        });

        view = new PdfReaderView(a, renderer, pfd, pdf, new PdfReaderView.Host() {
            @Override public void onPage(int page, int count) {
                if (!textMode) ind.setText(String.valueOf(page));
                badge.setText(String.valueOf(page));
            }
            @Override public void onCopy(String text) { a.copyText(text); }
            @Override public void onShare(String text) {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_TEXT, text);
                    a.startActivity(Intent.createChooser(i, "Share"));
                } catch (Exception e) { a.toast("Can't share"); }
            }
            @Override public void onNote(String msg) { a.toast(msg); }
            @Override public void onTap() {
                if (reading) showPill();
                else if (textMode) { /* text screen keeps its bars */ }
                else if (stage == 1) setStage(3);     // tap on the first screen -> clean full page
                else setStage(1);                     // tap anywhere else -> back to the first screen
            }
            @Override public void onScrollStart() { if (stage == 1) hideChrome(); }
            @Override public void onScrolled(float dy) {
                if (stage != 2) return;
                scrollAcc += Math.abs(dy);
                if (scrollAcc > W.dp(a, 700)) setStage(3);   // scrolled a lot -> full page, status bar gone too
            }
        });

        d.setContentView(root);
        d.setOnKeyListener((dlg, code, ev) -> {
            if (code == KeyEvent.KEYCODE_BACK && ev.getAction() == KeyEvent.ACTION_UP && reading) {
                exitReading();
                return true;
            }
            return false;
        });
        d.setOnDismissListener(x -> {
            hh.removeCallbacksAndMessages(null);
            view.release();
            dropTempCopy();
            if (onClose != null) onClose.run();
        });
        d.show();
        if (d.getWindow() != null) {
            d.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            // Layout stays edge-to-edge so nothing jumps when the status bar is shown/hidden by the stages.
            // The system navigation bar (with its Back button) always stays visible.
            d.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
            d.getWindow().setStatusBarColor(0xFF000000);
            d.getWindow().setNavigationBarColor(0xFF000000);
            applyBars(true);
        }
        showPages();
    }

    /** Thin line icons drawn in code: 0 = 2x2 grid, 1 = close (X). */
    private static final class HeaderIcon extends View {
        private final int type;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF r = new android.graphics.RectF();

        HeaderIcon(android.content.Context c, int type) {
            super(c);
            this.type = type;
            p.setColor(0xFFFFFFFF);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(W.dp(c, 2));
            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            W.ripple(this, 0x22FFFFFF, 24);
        }

        @Override protected void onDraw(android.graphics.Canvas cv) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, u = W.dp(getContext(), 1);
            if (type == 1) {
                float h = 9 * u;
                cv.drawLine(cx - h, cy - h, cx + h, cy + h, p);
                cv.drawLine(cx - h, cy + h, cx + h, cy - h, p);
            } else {
                float s = 8 * u, g = 3 * u;
                for (int i = 0; i < 2; i++)
                    for (int j = 0; j < 2; j++) {
                        float l = cx - g / 2 - s + i * (s + g), t = cy - g / 2 - s + j * (s + g);
                        r.set(l, t, l + s, t + s);
                        cv.drawRoundRect(r, 1.5f * u, 1.5f * u, p);
                    }
            }
        }
    }

    private LinearLayout.LayoutParams tabLp() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
    }

    private View tab(int i, String icon, String label, final View.OnClickListener l) {
        LinearLayout t = W.column(a);
        t.setGravity(Gravity.CENTER);
        TextView ic = W.text(a, icon, 18, 0xCCFFFFFF, true);
        ic.setGravity(Gravity.CENTER);
        TextView lb = W.text(a, label, 10.5f, 0xCCFFFFFF, false);
        lb.setGravity(Gravity.CENTER);
        t.addView(ic);
        t.addView(lb);
        tabIcon[i] = ic;
        tabLbl[i] = lb;
        W.ripple(t, 0x00000000, 0);
        t.setOnClickListener(v -> { scheduleHide(); l.onClick(v); });
        return t;
    }

    /** Always-available Back button at the left of the bottom bar: closes the reader (or leaves reading mode). */
    private View backTab() {
        LinearLayout t = W.column(a);
        t.setGravity(Gravity.CENTER);
        TextView ic = W.text(a, "◀", 18, 0xFFFFFFFF, true);
        ic.setGravity(Gravity.CENTER);
        TextView lb = W.text(a, "Back", 10.5f, 0xFFFFFFFF, false);
        lb.setGravity(Gravity.CENTER);
        t.addView(ic);
        t.addView(lb);
        W.ripple(t, 0x00000000, 0);
        t.setOnClickListener(v -> { if (reading) exitReading(); else d.dismiss(); });
        return t;
    }

    private void highlight(int active) {
        for (int i = 0; i < 5; i++) {
            int c = i == active ? 0xFF6FA3FF : 0xCCFFFFFF;
            tabIcon[i].setTextColor(c);
            tabLbl[i].setTextColor(c);
        }
    }

    // ═════════════════════════ header / footer visibility (3 stages) ═════════════════════════
    /** show = status bar + navigation bar both visible; otherwise both slide away (immersive). */
    private void applyBars(boolean show) {
        if (d == null || d.getWindow() == null) return;
        int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!show) f |= View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        d.getWindow().getDecorView().setSystemUiVisibility(f);
    }

    private void setStage(int s) {
        if (reading || textMode) return;
        stage = s;
        scrollAcc = 0f;
        if (s == 1) {
            chrome = true;
            applyBars(true);
            fadeIn(topBar);
            fadeIn(bottomBar);
            badge.animate().cancel();
            badge.animate().alpha(0f).setDuration(220).withEndAction(() -> { if (stage == 1) badge.setVisibility(View.GONE); }).start();
            view.setThumbWide(true);
        } else {
            chrome = false;
            fadeOut(topBar);
            fadeOut(bottomBar);
            applyBars(s == 2);
            badge.animate().cancel();
            badge.setVisibility(View.VISIBLE);
            badge.animate().alpha(s == 2 ? 1f : 0.45f).setDuration(260).start();
            view.setThumbWide(false);
        }
    }

    private void scheduleHide() { /* the bars stay until the user scrolls or taps (like WPS) */ }

    private void showChrome() {
        if (reading) return;
        if (textMode) { chrome = true; fadeIn(topBar); fadeIn(bottomBar); return; }
        setStage(1);
    }

    private void hideChrome() {
        if (textMode || reading || !chrome) return;
        setStage(2);
    }

    private float hiddenShift(View v) {
        return v == topBar ? -(W.dp(a, 56) + sbH) : (W.dp(a, 58) + navInset);
    }

    private void fadeIn(View v) {
        v.animate().cancel();
        if (v.getVisibility() != View.VISIBLE) {
            v.setAlpha(0f);
            v.setTranslationY(hiddenShift(v) * 0.5f);
            v.setVisibility(View.VISIBLE);
        }
        v.animate().alpha(1f).translationY(0f).setDuration(280)
            .setInterpolator(new DecelerateInterpolator(1.6f)).withEndAction(null).start();
    }

    private void fadeOut(final View v) {
        v.animate().cancel();
        v.animate().alpha(0f).translationY(hiddenShift(v) * 0.5f).setDuration(240)
            .setInterpolator(new AccelerateInterpolator(1.2f)).withEndAction(() -> {
                if (!chrome) v.setVisibility(View.GONE);
            }).start();
    }

    private void showPill() {
        exitPill.setVisibility(View.VISIBLE);
        hh.removeCallbacks(hidePillR);
        hh.postDelayed(hidePillR, 2500);
    }

    // ═════════════════════════ modes ═════════════════════════
    private void showPages() {
        textMode = false;
        content.removeAllViews();
        content.setPadding(0, 0, 0, 0);
        content.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        highlight(0);
        ind.setVisibility(View.VISIBLE);
        ind.setText(String.valueOf(view.currentPage()));
        if (!reading) showChrome();
    }

    private void enterReading() {
        if (textMode) showPages();
        reading = true;
        hh.removeCallbacks(hideR);
        chrome = false;
        topBar.animate().cancel();
        bottomBar.animate().cancel();
        topBar.setVisibility(View.GONE);
        bottomBar.setVisibility(View.GONE);
        view.setReadingMode(true);
        applyBars(false);
        badge.setVisibility(View.GONE);
        view.setThumbWide(false);
        a.toast("Reading mode — tap the screen for the exit button");
    }

    private void exitReading() {
        reading = false;
        view.setReadingMode(false);
        exitPill.setVisibility(View.GONE);
        stage = 3;          // so showChrome() below is a real change
        showChrome();
    }

    private void showTextScreen() {
        if (fullText == null) {
            a.background("Reading text…", u -> {
                StringBuilder sb = new StringBuilder();
                PDDocument doc = null;
                try {
                    doc = PDDocument.load(pdf);
                    PDFTextStripper st = new PDFTextStripper();
                    int n = doc.getNumberOfPages();
                    for (int p = 1; p <= n; p++) {
                        u.msg("Page " + p + " / " + n);
                        st.setStartPage(p);
                        st.setEndPage(p);
                        String t = st.getText(doc).trim();
                        if (t.isEmpty()) continue;
                        if (sb.length() > 0) sb.append("\n\n");
                        sb.append("──── Page ").append(p).append(" ────\n").append(t);
                    }
                } catch (Exception e) {
                    throw new Exception("Couldn't read the text of this PDF.");
                } finally {
                    try { if (doc != null) doc.close(); } catch (Exception ignored) { }
                }
                final String res = sb.toString();
                return () -> { fullText = res; buildTextScreen(); };
            });
            return;
        }
        buildTextScreen();
    }

    private void buildTextScreen() {
        textMode = true;
        applyBars(true);
        badge.setVisibility(View.GONE);
        view.setThumbWide(false);
        hh.removeCallbacks(hideR);
        chrome = true;
        fadeIn(topBar);
        fadeIn(bottomBar);
        ind.setVisibility(View.GONE);
        highlight(1);
        content.removeAllViews();

        final String text = fullText;
        if (text == null || text.isEmpty()) {
            TextView m = W.text(a, "This PDF has no selectable text.\nIt looks like a scanned image.", 15, 0xCCFFFFFF, false);
            m.setGravity(Gravity.CENTER);
            content.addView(m, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return;
        }

        LinearLayout col = W.column(a);
        col.setPadding(0, sbH + W.dp(a, 56), 0, W.dp(a, 58) + navInset);

        LinearLayout tools = W.row(a);
        tools.setBackgroundColor(0xFF1F2227);
        int bp = W.dp(a, 8);
        tools.setPadding(bp, bp, bp, bp);
        final ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(0xFFF7F5F2);
        final TextView tv = W.text(a, text.length() > MAX_SHOWN
            ? text.substring(0, MAX_SHOWN) + "\n\n… (showing the first " + MAX_SHOWN + " characters — Copy all copies everything)"
            : text, textSize, 0xFF1B1F27, false);
        tv.setTextIsSelectable(true);
        tv.setLineSpacing(0, 1.3f);
        int p = W.dp(a, 16);
        tv.setPadding(p, p, p, p * 2);
        sv.addView(tv, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addChip(tools, "Copy all", v -> a.copyText(text));
        addChip(tools, "Share .txt", v -> shareTxt(text));
        addChip(tools, "A−", v -> { textSize = Math.max(11f, textSize - 2f); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize); });
        addChip(tools, "A+", v -> { textSize = Math.min(30f, textSize + 2f); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize); });

        col.addView(tools, W.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        content.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void addChip(LinearLayout row, String label, View.OnClickListener l) {
        TextView b = W.text(a, label, 13, 0xFFFFFFFF, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(W.dp(a, 8), W.dp(a, 9), W.dp(a, 8), W.dp(a, 9));
        W.ripple(b, 0x26FFFFFF, 16);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (row.getChildCount() > 0) lp.leftMargin = W.dp(a, 8);
        row.addView(b, lp);
    }

    // ═════════════════════════ tab actions ═════════════════════════
    private void goToDialog() {
        if (textMode) { a.toast("Switch to Read to jump to a page"); return; }
        final int n = view.pageCount();
        final EditText in = W.input(a, "1 – " + n, InputType.TYPE_CLASS_NUMBER);
        FrameLayout wrap = new FrameLayout(a);
        wrap.setPadding(W.dp(a, 20), W.dp(a, 8), W.dp(a, 20), 0);
        wrap.addView(in);
        new AlertDialog.Builder(a).setTitle("Go to page").setView(wrap)
            .setPositiveButton("Go", (dlg, w) -> {
                try {
                    int p = Integer.parseInt(in.getText().toString().trim());
                    view.goToPage(p);
                } catch (Exception e) { a.toast("Enter a page number"); }
            })
            .setNegativeButton("Cancel", null).show();
    }

    private void moreMenu() {
        final List<String> items = new ArrayList<>();
        items.add("Share PDF");
        items.add("Open with another app");
        if (saved != null) items.add("Open folder");
        new AlertDialog.Builder(a).setItems(items.toArray(new String[0]), (dlg, which) -> {
            String it = items.get(which);
            if (it.startsWith("Share")) {
                if (saved != null) {
                    List<StudyToolsActivity.Saved> one = new ArrayList<>();
                    one.add(saved);
                    a.shareSaved(one);
                } else {
                    a.shareFile(pdf, "application/pdf");
                }
            } else if (it.startsWith("Open with")) {
                if (saved != null) a.openSaved(saved); else a.openFile(pdf, "application/pdf");
            } else {
                a.openFolder();
            }
        }).show();
    }

    private void shareTxt(final String text) {
        a.background("Saving text…", u -> {
            String base = StudyToolsActivity.baseName(name);
            File tmp = a.tempOut(base + ".txt");
            try (FileOutputStream fo = new FileOutputStream(tmp)) {
                fo.write(text.getBytes(StandardCharsets.UTF_8));
            }
            final StudyToolsActivity.Saved s = a.saveFile(tmp, base + ".txt", "text/plain");
            return () -> {
                List<StudyToolsActivity.Saved> one = new ArrayList<>();
                one.add(s);
                a.shareSaved(one);
            };
        });
    }
}
