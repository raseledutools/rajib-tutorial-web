package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Native search screen: recent searches + suggestions that also work offline (history and cached suggestions).
 * Choosing / submitting a query opens it in the YouTube page of MainActivity.
 */
public class SearchActivity extends Activity {

    private static final int BG = 0xFF0F0F0F;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private EditText input;
    private LinearLayout list;
    private TextView hint;
    private Runnable pending;
    private int seq;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG); } catch (Exception ignored) { }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        setContentView(root);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(36), dp(12), dp(8));
        TextView back = new TextView(this);
        back.setText("←");
        back.setTextColor(Color.WHITE);
        back.setTextSize(22);
        back.setGravity(Gravity.CENTER);
        back.setBackground(Ui.round(this, Ui.CARD2, 22));
        back.setOnClickListener(v -> finish());
        Ui.press(back);
        top.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        input = new EditText(this);
        input.setHint("Search YouTube");
        input.setHintTextColor(0xFF888888);
        input.setTextColor(Color.WHITE);
        input.setSingleLine(true);
        input.setBackground(Ui.round(this, Ui.CARD2, 22));
        input.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 10));
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setOnEditorActionListener((v, a, e) -> { go(input.getText().toString()); return true; });
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { onType(e.toString()); }
        });
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(0, -2, 1f);
        inLp.leftMargin = Ui.dp(this, 8);
        top.addView(input, inLp);
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));

        hint = new TextView(this);
        hint.setTextColor(0xFF888888);
        hint.setTextSize(12);
        hint.setPadding(dp(18), dp(4), dp(18), dp(4));
        root.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, dp(24));
        sv.addView(list, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        render(SearchHistory.offline(this, "", 30), "");
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private void onType(final String text) {
        final int my = ++seq;
        render(SearchHistory.offline(this, text, 12), text);          // instant, works with no network
        if (pending != null) ui.removeCallbacks(pending);
        if (text.trim().length() < 2) return;
        pending = () -> new Thread(() -> {
            final List<String> online = SearchHistory.fetchOnline(getApplicationContext(), text);
            if (online.isEmpty()) return;
            ui.post(() -> {
                if (my != seq || isFinishing()) return;
                List<String> merged = new ArrayList<>(SearchHistory.offline(this, text, 4));   // matching history stays on top
                for (String s : online) {
                    boolean dup = false;
                    for (String m : merged) if (m.equalsIgnoreCase(s)) { dup = true; break; }
                    if (!dup) merged.add(s);
                }
                render(merged, text);
            });
        }).start();
        ui.postDelayed(pending, 250);
    }

    private void render(List<String> items, String text) {
        list.removeAllViews();
        boolean empty = text.trim().isEmpty();
        hint.setText(empty ? (items.isEmpty() ? "No searches yet" : "Recent searches (saved on this phone)") : "Suggestions");
        for (final String q : items) {
            final boolean isHist = SearchHistory.all(this).contains(q);
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(18), 0, dp(6), 0);
            TextView t = new TextView(this);
            t.setText((isHist ? "🕘   " : "🔍   ") + q);
            t.setTextColor(Color.WHITE);
            t.setTextSize(16);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            r.addView(t, new LinearLayout.LayoutParams(0, dp(50), 1f));
            t.setGravity(Gravity.CENTER_VERTICAL);
            r.setOnClickListener(v -> go(q));
            TextView fill = new TextView(this);       // put the text in the box to refine it
            fill.setText("↖");
            fill.setTextColor(0xFFAAAAAA);
            fill.setTextSize(18);
            fill.setGravity(Gravity.CENTER);
            fill.setOnClickListener(v -> { input.setText(q); input.setSelection(q.length()); });
            r.addView(fill, new LinearLayout.LayoutParams(dp(44), dp(44)));
            if (isHist) r.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this).setTitle("Remove from history?").setMessage(q)
                    .setPositiveButton("Remove", (d, w) -> { SearchHistory.remove(this, q); render(SearchHistory.offline(this, input.getText().toString(), 30), input.getText().toString()); })
                    .setNegativeButton("Cancel", null).show();
                return true;
            });
            list.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
        if (empty && !items.isEmpty()) {
            TextView clr = new TextView(this);
            clr.setText("Clear search history");
            clr.setTextColor(0xFFFF5252);
            clr.setTextSize(14);
            clr.setPadding(dp(18), dp(16), dp(18), dp(16));
            clr.setOnClickListener(v -> { SearchHistory.clear(this); render(new ArrayList<String>(), ""); });
            list.addView(clr, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void go(String q) {
        String s = q == null ? "" : q.trim();
        if (s.isEmpty()) return;
        SearchHistory.add(this, s);
        Intent i = new Intent(this, MainActivity.class);
        i.setAction(Intent.ACTION_VIEW);
        i.setData(Uri.parse(SearchHistory.searchUrl(s)));
        i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(i);
        finish();
    }
}
