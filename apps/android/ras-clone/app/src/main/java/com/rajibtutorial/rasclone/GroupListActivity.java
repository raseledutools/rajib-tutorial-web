package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** The AI groups this phone is in, plus "new group" and "join with a code". */
public class GroupListActivity extends Activity {

    static final int BG = 0xFF0F1012;
    static final int SURFACE = 0xFF1A1B1E;
    static final int TEXT = 0xFFF2F3F5;
    static final int MUTED = 0xFF8D929B;
    static final int ACCENT = 0xFF8B6CF6;

    private LinearLayout listBox;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFitsSystemWindows(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(24));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("AI গ্রুপ চ্যাট");
        title.setTextColor(TEXT);
        title.setTextSize(24);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("এক চ্যাটে মানুষ আর Claude, Gemini, ChatGPT একসাথে। কোনো AI-কে ডাকতে @নাম লিখুন, সবাইকে ডাকতে @সবাই।");
        sub.setTextColor(MUTED);
        sub.setTextSize(13.5f);
        sub.setLineSpacing(0, 1.15f);
        sub.setPadding(0, dp(6), 0, dp(18));
        root.addView(sub);

        LinearLayout actions = new LinearLayout(this);
        TextView create = pill("＋ নতুন গ্রুপ", ACCENT);
        create.setOnClickListener(v -> askCreate());
        actions.addView(create, new LinearLayout.LayoutParams(0, dp(48), 1));
        View gap = new View(this);
        actions.addView(gap, new LinearLayout.LayoutParams(dp(10), 1));
        TextView join = pill("কোড দিয়ে যোগ দিন", SURFACE);
        join.setOnClickListener(v -> askJoin());
        actions.addView(join, new LinearLayout.LayoutParams(0, dp(48), 1));
        root.addView(actions);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(0, dp(18), 0, 0);
        root.addView(listBox);

        TextView server = new TextView(this);
        server.setText("সার্ভার: " + GroupStore.server(this) + "  (বদলাতে চাপুন)");
        server.setTextColor(MUTED);
        server.setTextSize(11.5f);
        server.setPadding(0, dp(24), 0, 0);
        server.setOnClickListener(v -> askServer(server));
        root.addView(server);

        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        listBox.removeAllViews();
        JSONArray a = GroupStore.groups(this);
        if (a.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("এখনো কোনো গ্রুপ নেই। নতুন গ্রুপ খুলে AI যোগ করুন, তারপর কোডটা বন্ধুদের দিন।");
            empty.setTextColor(MUTED);
            empty.setTextSize(14);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(36), dp(20), dp(36));
            empty.setBackground(round(SURFACE, dp(18)));
            listBox.addView(empty);
            return;
        }
        for (int i = 0; i < a.length(); i++) {
            JSONObject g = a.optJSONObject(i);
            if (g == null) continue;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(16), dp(14), dp(16), dp(14));
            row.setBackground(round(SURFACE, dp(16)));
            TextView n = new TextView(this);
            n.setText(g.optString("name"));
            n.setTextColor(TEXT);
            n.setTextSize(16.5f);
            n.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            row.addView(n);
            TextView c = new TextView(this);
            c.setText("কোড " + g.optString("code") + (g.optBoolean("owner") ? " · আপনি মালিক" : ""));
            c.setTextColor(MUTED);
            c.setTextSize(12.5f);
            row.addView(c);
            final String id = g.optString("roomId");
            row.setOnClickListener(v -> open(id));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(10);
            listBox.addView(row, lp);
        }
    }

    private void open(String id) {
        startActivity(new Intent(this, GroupChatActivity.class).putExtra("room", id));
    }

    private void askCreate() {
        LinearLayout box = form();
        EditText room = field(box, "গ্রুপের নাম", "");
        EditText me = field(box, "আপনার নাম", GroupStore.myName(this));
        new AlertDialog.Builder(this).setTitle("নতুন গ্রুপ").setView(box)
                .setPositiveButton("খুলুন", (d, w) -> {
                    try {
                        JSONObject b = new JSONObject()
                                .put("roomName", room.getText().toString().trim())
                                .put("name", me.getText().toString().trim());
                        enter("/room/create", b, me.getText().toString().trim(), true);
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("থাক", null).show();
    }

    private void askJoin() {
        LinearLayout box = form();
        EditText code = field(box, "গ্রুপের কোড", "");
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        EditText me = field(box, "আপনার নাম", GroupStore.myName(this));
        new AlertDialog.Builder(this).setTitle("গ্রুপে যোগ দিন").setView(box)
                .setPositiveButton("যোগ দিন", (d, w) -> {
                    try {
                        JSONObject b = new JSONObject()
                                .put("code", code.getText().toString().trim())
                                .put("name", me.getText().toString().trim());
                        enter("/room/join", b, me.getText().toString().trim(), false);
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("থাক", null).show();
    }

    private void enter(String path, JSONObject body, String myName, boolean owner) {
        if (!myName.isEmpty()) GroupStore.setMyName(this, myName);
        Toast.makeText(this, "অপেক্ষা করুন…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                JSONObject r = GroupStore.call(this, "POST", path, null, body);
                r.put("owner", owner);
                GroupStore.saveGroup(this, r);
                runOnUiThread(() -> {
                    render();
                    open(r.optString("roomId"));
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void askServer(TextView label) {
        LinearLayout box = form();
        EditText url = field(box, "সার্ভারের ঠিকানা", GroupStore.server(this));
        new AlertDialog.Builder(this).setTitle("সার্ভার").setView(box)
                .setPositiveButton("সেভ", (d, w) -> {
                    String u = url.getText().toString().trim();
                    if (!u.isEmpty()) GroupStore.setServer(this, u);
                    label.setText("সার্ভার: " + GroupStore.server(this) + "  (বদলাতে চাপুন)");
                })
                .setNegativeButton("থাক", null).show();
    }

    // ---------- helpers ----------

    private LinearLayout form() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        return box;
    }

    private EditText field(LinearLayout box, String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setText(value);
        box.addView(e);
        return e;
    }

    private TextView pill(String text, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14.5f);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setBackground(round(color, dp(24)));
        return t;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    static GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }
}
