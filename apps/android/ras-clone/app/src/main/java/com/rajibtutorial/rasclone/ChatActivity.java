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
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Our own chat screen, written in plain Java (no XML, no extra libraries).
 * Ras Clone opens this instead of the real Claude app when that app is cloned.
 * Messages are kept on the phone; replies come from our own server's /chat route
 * (backend/server.js), which holds the Anthropic key. Set the server address and
 * chat key once with the gear button.
 */
public class ChatActivity extends Activity {

    /** Package whose clone opens this screen instead of the real app. */
    static final String CLAUDE_PKG = "com.anthropic.claude";

    private static final String PREFS = "chat_ui";
    private static final String KEY = "messages";
    private static final int MAX_MESSAGES = 500;
    private static final String DEFAULT_SERVER = "https://rasfocus-backend.onrender.com";
    private static final String PREF_SERVER = "server_url";
    private static final String PREF_CHAT_KEY = "chat_key";
    private static final int HISTORY = 10;          // messages sent along for context
    private static final int MAX_CHARS = 1200;      // per message sent (server body limit is 20 KB)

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
    private TextView titleView;
    private Button sendBtn;
    private boolean waiting;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        load();
        setContentView(buildUi());
        scrollToEnd();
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
        titleView = title;
        title.setText("চ্যাট");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button gear = new Button(this);
        gear.setText("সেটিংস");
        gear.setAllCaps(false);
        gear.setTextColor(Color.WHITE);
        gear.setBackgroundColor(Color.TRANSPARENT);
        gear.setOnClickListener(v -> showSettings());
        header.addView(gear, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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
        sendBtn = send;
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
        if (waiting) return;
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        if (prefs().getString(PREF_CHAT_KEY, "").isEmpty()) {
            Toast.makeText(this, "আগে সেটিংসে Chat key দিন", Toast.LENGTH_LONG).show();
            showSettings();
            return;
        }
        input.setText("");
        add(text, true);
        save();
        adapter.notifyDataSetChanged();
        scrollToEnd();
        setWaiting(true);

        final JSONArray history = buildHistory();
        final String server = prefs().getString(PREF_SERVER, DEFAULT_SERVER);
        final String key = prefs().getString(PREF_CHAT_KEY, "");
        new Thread(() -> {
            String answer = null, error = null;
            try {
                answer = fetchReply(server, key, history);
            } catch (Exception e) {
                error = e.getMessage() == null ? "সার্ভারে যাওয়া গেল না" : e.getMessage();
            }
            final String a = answer, err = error;
            runOnUiThread(() -> {
                setWaiting(false);
                if (a != null) {
                    add(a, false);
                    save();
                    adapter.notifyDataSetChanged();
                    scrollToEnd();
                } else {
                    Toast.makeText(this, err, Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void setWaiting(boolean on) {
        waiting = on;
        sendBtn.setEnabled(!on);
        sendBtn.setAlpha(on ? 0.5f : 1f);
        titleView.setText(on ? "চ্যাট · উত্তর লিখছে…" : "চ্যাট");
    }

    /** Last few messages as [{role, content}], oldest first. */
    private JSONArray buildHistory() {
        JSONArray arr = new JSONArray();
        int from = Math.max(0, messages.size() - HISTORY);
        try {
            for (int i = from; i < messages.size(); i++) {
                Msg m = messages.get(i);
                String t = m.text.length() > MAX_CHARS ? m.text.substring(0, MAX_CHARS) : m.text;
                arr.put(new JSONObject().put("role", m.mine ? "user" : "assistant").put("content", t));
            }
        } catch (Exception ignored) {
        }
        return arr;
    }

    /** Blocking call to POST <server>/chat. Runs on a background thread. */
    private static String fetchReply(String server, String key, JSONArray history) throws Exception {
        String base = server.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/chat").openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(70000); // a sleeping free server can take a while to wake up
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("x-chat-key", key);
            byte[] body = new JSONObject().put("messages", history).toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = c.getOutputStream()) {
                os.write(body);
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            if (in != null) {
                byte[] chunk = new byte[4096];
                int n;
                while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
            }
            String text = new String(buf.toByteArray(), StandardCharsets.UTF_8);
            JSONObject json;
            try {
                json = new JSONObject(text);
            } catch (Exception e) {
                throw new Exception("সার্ভার ঠিক উত্তর দেয়নি (" + code + ")");
            }
            if (code >= 400) throw new Exception(json.optString("error", "সার্ভার সমস্যা (" + code + ")"));
            String reply = json.optString("reply", "").trim();
            if (reply.isEmpty()) throw new Exception("খালি উত্তর এসেছে");
            return reply;
        } finally {
            c.disconnect();
        }
    }

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        final EditText url = new EditText(this);
        url.setHint("সার্ভারের ঠিকানা");
        url.setSingleLine(true);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setText(prefs().getString(PREF_SERVER, DEFAULT_SERVER));
        box.addView(url);

        final EditText key = new EditText(this);
        key.setHint("Chat key");
        key.setSingleLine(true);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setText(prefs().getString(PREF_CHAT_KEY, ""));
        box.addView(key);

        new AlertDialog.Builder(this)
                .setTitle("সেটিংস")
                .setView(box)
                .setPositiveButton("সেভ", (d, w) -> {
                    String u = url.getText().toString().trim();
                    if (u.isEmpty()) u = DEFAULT_SERVER;
                    prefs().edit()
                            .putString(PREF_SERVER, u)
                            .putString(PREF_CHAT_KEY, key.getText().toString().trim())
                            .apply();
                })
                .setNegativeButton("থাক", null)
                .show();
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
