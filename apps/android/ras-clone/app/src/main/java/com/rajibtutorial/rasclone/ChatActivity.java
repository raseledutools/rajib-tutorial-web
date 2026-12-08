package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Our own chat screen, written in plain Java (no XML, no extra libraries).
 * Ras Clone opens this instead of the real Claude app when that app is cloned.
 * Messages are kept on the phone only.
 */
public class ChatActivity extends Activity {

    /** Package whose clone opens this screen instead of the real app. */
    static final String CLAUDE_PKG = "com.anthropic.claude";

    private static final String PREFS = "chat_ui";
    private static final String KEY = "messages";
    private static final int MAX_MESSAGES = 500;

    private static final int COLOR_BG = 0xFFF5F5F7;
    private static final int COLOR_HEADER = 0xFF2B2B3A;
    private static final int COLOR_MINE = 0xFF3B82F6;
    private static final int COLOR_OTHER = 0xFFE5E7EB;

    private static final class Msg {
        String text;
        boolean mine;
        long time;
    }

    private final List<Msg> messages = new ArrayList<>();
    private final SimpleDateFormat clock = new SimpleDateFormat("h:mm a", Locale.getDefault());
    private BaseAdapter adapter;
    private ListView list;
    private EditText input;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        load();
        setContentView(buildUi());
        scrollToEnd();
    }

    /**
     * Hook for a reply. Return the reply text, or null for no reply.
     * Right now the screen only stores what you write; connect your own
     * server or logic here.
     */
    protected String reply(String userText) {
        return null;
    }

    // ---------- UI ----------

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BG);

        // header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(COLOR_HEADER);
        header.setPadding(dp(16), dp(12), dp(8), dp(12));

        TextView title = new TextView(this);
        title.setText("চ্যাট");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button clear = new Button(this);
        clear.setText("মুছুন");
        clear.setAllCaps(false);
        clear.setTextColor(Color.WHITE);
        clear.setBackgroundColor(Color.TRANSPARENT);
        clear.setOnClickListener(v -> confirmClear());
        header.addView(clear, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // messages
        FrameLayout body = new FrameLayout(this);
        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setPadding(dp(8), dp(8), dp(8), dp(8));
        list.setClipToPadding(false);
        adapter = new MessageAdapter();
        list.setAdapter(adapter);

        TextView empty = new TextView(this);
        empty.setText("কিছু লিখে পাঠান");
        empty.setTextColor(0xFF9CA3AF);
        empty.setTextSize(16);
        empty.setGravity(Gravity.CENTER);
        body.addView(empty);
        body.addView(list);
        list.setEmptyView(empty);
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // input bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Color.WHITE);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));

        input = new EditText(this);
        input.setHint("মেসেজ লিখুন…");
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMaxLines(5);
        input.setTextSize(16);
        input.setBackground(round(0xFFF3F4F6, dp(22)));
        input.setPadding(dp(16), dp(10), dp(16), dp(10));
        bar.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button send = new Button(this);
        send.setText("পাঠান");
        send.setAllCaps(false);
        send.setTextColor(Color.WHITE);
        send.setBackground(round(COLOR_MINE, dp(22)));
        send.setOnClickListener(v -> send());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        sp.leftMargin = dp(8);
        bar.addView(send, sp);

        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    private final class MessageAdapter extends BaseAdapter {
        @Override public int getCount() { return messages.size(); }
        @Override public Object getItem(int i) { return messages.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            Msg m = messages.get(position);

            LinearLayout row = new LinearLayout(ChatActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));
            row.setGravity(m.mine ? Gravity.END : Gravity.START);

            TextView bubble = new TextView(ChatActivity.this);
            bubble.setText(m.text);
            bubble.setTextSize(16);
            bubble.setTextIsSelectable(true);
            bubble.setTextColor(m.mine ? Color.WHITE : Color.BLACK);
            bubble.setBackground(round(m.mine ? COLOR_MINE : COLOR_OTHER, dp(16)));
            bubble.setPadding(dp(14), dp(10), dp(14), dp(10));
            bubble.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.78f));

            TextView time = new TextView(ChatActivity.this);
            time.setText(clock.format(new Date(m.time)));
            time.setTextSize(11);
            time.setTextColor(0xFF9CA3AF);
            time.setPadding(dp(6), dp(2), dp(6), 0);

            row.addView(bubble, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(time, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setLayoutParams(new ListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return row;
        }
    }

    // ---------- actions ----------

    private void send() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        input.setText("");
        add(text, true);
        String answer = reply(text);
        if (answer != null && !answer.trim().isEmpty()) add(answer.trim(), false);
        save();
        adapter.notifyDataSetChanged();
        scrollToEnd();
    }

    private void add(String text, boolean mine) {
        Msg m = new Msg();
        m.text = text;
        m.mine = mine;
        m.time = System.currentTimeMillis();
        messages.add(m);
        while (messages.size() > MAX_MESSAGES) messages.remove(0);
    }

    private void confirmClear() {
        if (messages.isEmpty()) return;
        new AlertDialog.Builder(this)
                .setTitle("সব মেসেজ মুছবেন?")
                .setPositiveButton("মুছুন", (d, w) -> {
                    messages.clear();
                    save();
                    adapter.notifyDataSetChanged();
                })
                .setNegativeButton("থাক", null)
                .show();
    }

    private void scrollToEnd() {
        if (list != null && !messages.isEmpty()) list.post(() -> list.setSelection(messages.size() - 1));
    }

    // ---------- storage ----------

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private void load() {
        messages.clear();
        try {
            JSONArray arr = new JSONArray(prefs().getString(KEY, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Msg m = new Msg();
                m.text = o.getString("t");
                m.mine = o.getBoolean("m");
                m.time = o.getLong("d");
                messages.add(m);
            }
        } catch (Exception ignored) {
            messages.clear();
        }
    }

    private void save() {
        try {
            JSONArray arr = new JSONArray();
            for (Msg m : messages) {
                JSONObject o = new JSONObject();
                o.put("t", m.text);
                o.put("m", m.mine);
                o.put("d", m.time);
                arr.put(o);
            }
            prefs().edit().putString(KEY, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    // ---------- helpers ----------

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }
}
