package com.rajibtutorial;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Live Exam filter: the selection (kept while the app runs) and the bottom sheet that edits it. */
final class ExamFilter {
    private ExamFilter() {}

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static final String[] CATS = {"Departmental", "Non Departmental", "Free Daily Model", "General"};
    static final String[] TYPES = {"MCQ", "Written", "Link"};
    private static final String[] LABELS = {"Category", "Subject", "Topic", "Type", "Packages"};
    private static final String[] ALL = {"All categories", "All subjects", "All topics", "All types", "All packages"};

    /** Current selection: category, subject, topic, type, package. "" = all. */
    private static final String[] sel = {"", "", "", "", ""};

    static boolean active() {
        for (String s : sel) if (!s.isEmpty()) return true;
        return false;
    }

    static void clear() { for (int i = 0; i < sel.length; i++) sel[i] = ""; }

    static String catOf(ExamData.Exam e) {
        if (Store.SEC_DEPT.equals(e.section)) return CATS[0];
        if (Store.SEC_NONDEPT.equals(e.section)) return CATS[1];
        if (Store.SEC_DAILY.equals(e.section)) return CATS[2];
        return CATS[3];
    }

    static String typeOf(ExamData.Exam e) {
        return "mcq".equals(e.type) ? TYPES[0] : "written".equals(e.type) ? TYPES[1] : TYPES[2];
    }

    private static boolean same(String a, String b) { return a.trim().equalsIgnoreCase(b.trim()); }

    static boolean match(ExamData.Exam e) {
        if (!sel[0].isEmpty() && !catOf(e).equals(sel[0])) return false;
        if (!sel[1].isEmpty() && !same(e.subject, sel[1])) return false;
        if (!sel[2].isEmpty() && !same(e.topic, sel[2])) return false;
        if (!sel[3].isEmpty() && !typeOf(e).equals(sel[3])) return false;
        if (!sel[4].isEmpty() && !same(e.category, sel[4])) return false;
        return true;
    }

    static List<ExamData.Exam> apply(List<ExamData.Exam> all) {
        if (!active()) return all;
        List<ExamData.Exam> out = new ArrayList<>();
        for (ExamData.Exam e : all) if (match(e)) out.add(e);
        return out;
    }

    /** Choices for one dropdown (without the "All …" entry). */
    private static List<String> options(int i, List<ExamData.Exam> all, String[] d) {
        List<String> out = new ArrayList<>();
        if (i == 0) { for (String s : CATS) out.add(s); return out; }
        if (i == 3) { for (String s : TYPES) out.add(s); return out; }
        Set<String> set = new LinkedHashSet<>();
        for (ExamData.Exam e : all) {
            String v = i == 1 ? e.subject : i == 2 ? e.topic : e.category;
            v = v.trim();
            if (v.isEmpty()) continue;
            if (i == 2 && !d[1].isEmpty() && !same(e.subject, d[1])) continue;   // topics of the chosen subject only
            set.add(v);
        }
        out.addAll(set);
        return out;
    }

    /** The bottom sheet. onApply runs after Apply / Clear so the page can redraw. */
    static void show(final NativeHomeActivity a, final boolean dk, final Runnable onApply) {
        final List<ExamData.Exam> all = ExamData.exams();
        final String[] d = sel.clone();
        final int sheetBg = dk ? 0xFF211A26 : 0xFFFAF6F8;
        final int ink = dk ? 0xFFF6EAEE : 0xFF1F2430;
        final int muted = dk ? 0xFFB9A4AC : 0xFF6B7280;
        final int line = dk ? 0xFF4A3D52 : 0xFFD9D2D8;
        final int green = 0xFF145A4E;

        final Dialog dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(sheetBg);
        float r = Ui.dp(a, 30);
        sbg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(sbg);
        sheet.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 26));

        View handle = new View(a);
        handle.setBackground(Ui.bg(a, dk ? 0xFF5B4E63 : 0xFF3F3A40, 3, 0));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(Ui.dp(a, 38), Ui.dp(a, 4));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.setMargins(0, 0, 0, Ui.dp(a, 22));
        sheet.addView(handle, hp);
        sheet.addView(Ui.tv(a, "Filter", 19, ink, true), Ui.lpm(a, MATCH, WRAP, 4, 0, 0, 4));

        LinearLayout fields = new LinearLayout(a);
        fields.setOrientation(LinearLayout.VERTICAL);
        final TextView[] vals = new TextView[5];
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            FrameLayout wrap = new FrameLayout(a);
            LinearLayout box = new LinearLayout(a);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setBackground(Ui.bg(a, 0, 20, line));
            box.setPadding(Ui.dp(a, 20), Ui.dp(a, 20), Ui.dp(a, 16), Ui.dp(a, 14));
            TextView val = Ui.tv(a, d[i].isEmpty() ? ALL[i] : d[i], 17, ink, false);
            val.setSingleLine(true);
            val.setEllipsize(android.text.TextUtils.TruncateAt.END);
            vals[i] = val;
            box.addView(val, new LinearLayout.LayoutParams(0, WRAP, 1f));
            box.addView(Ui.tv(a, "▾", 16, ink, false));
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(MATCH, WRAP);
            bp.topMargin = Ui.dp(a, 8);
            wrap.addView(box, bp);
            TextView lab = Ui.tv(a, LABELS[i], 12.5f, muted, false);
            lab.setBackgroundColor(sheetBg);
            lab.setPadding(Ui.dp(a, 6), 0, Ui.dp(a, 6), 0);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(WRAP, WRAP);
            lp.leftMargin = Ui.dp(a, 16);
            wrap.addView(lab, lp);
            Ui.pressFx(box);
            box.setOnClickListener(v -> {
                final List<String> opts = options(idx, all, d);
                if (opts.isEmpty()) { a.toast("Nothing to choose here yet"); return; }
                final String[] items = new String[opts.size() + 1];
                items[0] = ALL[idx];
                for (int k = 0; k < opts.size(); k++) items[k + 1] = opts.get(k);
                new AlertDialog.Builder(a).setTitle(LABELS[idx]).setItems(items, (dd, which) -> {
                    d[idx] = which == 0 ? "" : items[which];
                    vals[idx].setText(d[idx].isEmpty() ? ALL[idx] : d[idx]);
                    if (idx == 1) { d[2] = ""; vals[2].setText(ALL[2]); }   // topic list depends on the subject
                }).show();
            });
            fields.addView(wrap, Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 0));
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(fields, new ScrollView.LayoutParams(MATCH, WRAP));
        sheet.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        LinearLayout row = new LinearLayout(a);
        TextView clear = Ui.tv(a, "Clear", 17, ink, true);
        clear.setGravity(Gravity.CENTER);
        clear.setBackground(Ui.bg(a, 0, 30, line));
        clear.setPadding(0, Ui.dp(a, 17), 0, Ui.dp(a, 17));
        Ui.pressFx(clear);
        clear.setOnClickListener(v -> { ExamFilter.clear(); dlg.dismiss(); onApply.run(); });
        TextView apply = Ui.tv(a, "Apply", 17, Ui.WHITE, true);
        apply.setGravity(Gravity.CENTER);
        apply.setBackground(Ui.bg(a, green, 30, 0));
        apply.setPadding(0, Ui.dp(a, 17), 0, Ui.dp(a, 17));
        Ui.pressFx(apply);
        apply.setOnClickListener(v -> {
            System.arraycopy(d, 0, sel, 0, sel.length);
            dlg.dismiss();
            onApply.run();
        });
        row.addView(clear, Ui.lpm(a, 0, WRAP, 0, 0, 7, 0));
        row.addView(apply, Ui.lpm(a, 0, WRAP, 7, 0, 0, 0));
        ((LinearLayout.LayoutParams) clear.getLayoutParams()).weight = 1f;
        ((LinearLayout.LayoutParams) apply.getLayoutParams()).weight = 1.15f;
        sheet.addView(row, Ui.lpm(a, MATCH, WRAP, 0, 20, 0, 0));

        dlg.setContentView(sheet);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(MATCH, WRAP);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0.5f);
        }
        dlg.show();
    }
}
