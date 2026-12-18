package com.rajibtutorial;

import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/** Search courses, books, E-Books, circulars, question banks and blogs in one box. */
final class SearchScreen extends Screen {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final NativeHomeActivity a;
    private EditText et;
    private LinearLayout list;

    SearchScreen(NativeHomeActivity host) { a = host; }

    @Override
    View build() {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG2);
        root.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), 0);

        et = new EditText(a);
        et.setHint("🔍  Search courses, books, exams");
        et.setTextSize(15);
        et.setTextColor(Ui.TEXT);
        et.setHintTextColor(Ui.SUB);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setBackground(Ui.bg(a, Ui.WHITE, 14, Ui.LINE));
        et.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));
        et.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int i, int c, int n) {}
            public void onTextChanged(CharSequence s, int i, int b, int c) {}
            public void afterTextChanged(Editable s) { render(); }
        });
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(et, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView close = Ui.tv(a, "✕", 20, Ui.TEXT, false);
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> {
            InputMethodManager im = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(et.getWindowToken(), 0);
            a.goHome();
        });
        bar.addView(close, new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)));
        root.addView(bar, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));

        ScrollView sv = new ScrollView(a);
        list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, Ui.dp(a, 20));
        sv.addView(list, new ScrollView.LayoutParams(MATCH, WRAP));
        root.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        render();
        et.post(() -> {
            et.requestFocus();
            InputMethodManager im = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.showSoftInput(et, 0);
        });
        return root;
    }

    @Override
    void refresh() { if (list != null) render(); }

    private static String kind(String type) {
        if (Store.R_BOOK.equals(type)) return "Book";
        if (Store.R_EBOOK.equals(type)) return "E-Book";
        if (Store.R_CIRCULAR.equals(type)) return "Job Circular";
        if (Store.R_QBANK.equals(type)) return "Question Bank";
        if (Store.R_RECENT.equals(type)) return "Recent Question";
        if (Store.R_BLOG.equals(type)) return "Blog";
        return "Link";
    }

    private void render() {
        list.removeAllViews();
        String q = et.getText().toString().trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            TextView t = Ui.tv(a, "🔍\nType to search courses and books.", 14, Ui.SUB, false);
            t.setGravity(Gravity.CENTER);
            list.addView(t, Ui.lpm(a, MATCH, WRAP, 0, 60, 0, 0));
            return;
        }
        int n = 0;
        for (final Store.Course c : Store.courses) {
            String name = c.courseName != null && !c.courseName.isEmpty() ? c.courseName : c.title;
            if (!(name + " " + c.title).toLowerCase(Locale.ROOT).contains(q)) continue;
            n++;
            list.addView(row("🎓", name, "Course  •  " + c.videos.size() + " videos", () -> a.openCourse(c.id)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        }
        for (final Store.Resource r : Store.resources) {
            if (Store.R_XPKG.equals(r.type)) continue;
            if (!(r.title + " " + r.note).toLowerCase(Locale.ROOT).contains(q)) continue;
            n++;
            list.addView(row("📄", r.title, kind(r.type) + (r.note.isEmpty() ? "" : "  •  " + r.note),
                () -> { if (!Links.open(a, r.url)) a.toast("Could not open the link"); }), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        }
        if (n == 0) {
            TextView t = Ui.tv(a, "No results for “" + et.getText().toString().trim() + "”", 14, Ui.SUB, false);
            t.setGravity(Gravity.CENTER);
            list.addView(t, Ui.lpm(a, MATCH, WRAP, 0, 50, 0, 0));
        }
    }

    private View row(String emoji, String title, String sub, final Runnable go) {
        LinearLayout c = Ui.card(a);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        TextView ic = Ui.tv(a, emoji, 20, Ui.WHITE, false);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(Ui.grad(a, Ui.TEAL2, Ui.TEAL3, 12));
        c.addView(ic, Ui.lpm(a, Ui.dp(a, 42), Ui.dp(a, 42), 0, 0, 12, 0));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.ellipsized(a, title.isEmpty() ? "Untitled" : title, 14.5f, Ui.TEXT, true, 2));
        col.addView(Ui.ellipsized(a, sub, 12, Ui.SUB, false, 1), Ui.lpm(a, MATCH, WRAP, 0, 2, 0, 0));
        c.addView(col, new LinearLayout.LayoutParams(0, WRAP, 1f));
        c.addView(Ui.tv(a, "›", 22, Ui.ACCENT2, true));
        Ui.pressFx(c);
        c.setOnClickListener(v -> go.run());
        return c;
    }
}
