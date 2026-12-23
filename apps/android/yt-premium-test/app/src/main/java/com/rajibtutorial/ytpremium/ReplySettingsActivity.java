package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Switches and notes for the keyboard's Reply and AI buttons. Everything stays on this phone. */
public class ReplySettingsActivity extends Activity {
    private SharedPreferences sp;
    private EditText profile, bossBox, myBox;
    private TextView samples;

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView label(LinearLayout col, String text, int size, int color, int top) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, dp(top), 0, 0);
        col.addView(t);
        return t;
    }

    private void sw(LinearLayout col, final String key, String title, String note, boolean def) {
        Switch s = new Switch(this);
        s.setText(title);
        s.setTextColor(Color.WHITE);
        s.setTextSize(16);
        s.setChecked(sp.getBoolean(key, def));
        s.setPadding(0, dp(14), 0, 0);
        s.setOnCheckedChangeListener((b, on) -> sp.edit().putBoolean(key, on).apply());
        col.addView(s);
        label(col, note, 12, 0xFF9A9A9A, 2);
    }

    private EditText box(LinearLayout col, String key, String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(0xFF666666);
        e.setTextColor(Color.WHITE);
        e.setTextSize(14);
        e.setText(sp.getString(key, ""));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setMinLines(3);
        e.setGravity(Gravity.TOP);
        e.setBackgroundColor(0xFF1E1E1E);
        e.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        col.addView(e, lp);
        return e;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("ytp_reply", MODE_PRIVATE);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF0F0F0F);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(36), dp(18), dp(40));
        sv.addView(col);
        label(col, "Reply আর AI সেটিংস", 22, Color.WHITE, 0);
        label(col, "সব সুইচ আর লেখা শুধু এই ফোনে থাকে।", 12, 0xFF9A9A9A, 4);

        label(col, "কোন AI কাজ করবে", 16, Color.WHITE, 14);
        final SharedPreferences main = getSharedPreferences("ytp", MODE_PRIVATE);
        android.widget.RadioGroup group = new android.widget.RadioGroup(this);
        for (int i = 0; i < AiProvider.ALL.length; i++) {
            android.widget.RadioButton rb = new android.widget.RadioButton(this);
            rb.setId(i + 1);
            rb.setText(AiProvider.ALL[i][1]);
            rb.setTextColor(Color.WHITE);
            group.addView(rb);
            if (AiProvider.ALL[i][0].equals(AiProvider.id(main))) group.check(i + 1);
        }
        group.setOnCheckedChangeListener((g, id) -> { if (id > 0) main.edit().putString(AiProvider.KEY, AiProvider.ALL[id - 1][0]).apply(); });
        col.addView(group);
        label(col, "যেটা বাছবেন, সেটায় লগইন থাকতে হবে।", 12, 0xFF9A9A9A, 2);
        sw(col, "ai_mode", "🤖 AI mode (Claude + ChatGPT)", "কিবোর্ডেই দুটো পেজ একসাথে দেখা যায়। যেটা হাইলাইট থাকে সেখানে টাইপ হয়। ➤ পাঠায়, ⧉ শেষ উত্তর চ্যাট বক্সে বসায়, 🔑 লগইন।", true);
        sw(col, "post_btn", "📄 পোস্ট পড়ার বাটন", "কমেন্ট বা রিপ্লাই লেখার সময় কিবোর্ডের উপরে পোস্টটা পড়া যায়। Chat reader চালু থাকতে হবে।", true);
        sw(col, "human", "মানুষের মতো (humanize)", "রোবটের মতো না, ছোট আর স্বাভাবিক করে লেখে। “Sure!” বা “I hope this helps” থাকে না।", true);
        sw(col, "mixed", "বাংলা + English মিশিয়ে", "অফিসের কথা English-এ, বাকিটা বাংলায়। চ্যাটের হরফই ধরে (বাংলা বা Banglish)।", true);
        sw(col, "three", "একসাথে ৩টা উত্তর দেখাও", "Reply চাপলে ৩ রকম উত্তর আসবে, যেটা ভালো লাগে সেটা চাপো।", true);
        sw(col, "learn_style", "আমার লেখার ধরন শিখো", "চ্যাট অ্যাপে তুমি যা পাঠাও তার শেষ ১৫টা মেসেজ ফোনে রাখে, যাতে উত্তর তোমার মতো শোনায়।", true);
        samples = label(col, "", 12, 0xFFB0B0B0, 4);
        TextView clear = label(col, "🗑 নমুনা মুছে ফেলো", 14, 0xFFFF6B6B, 6);
        clear.setOnClickListener(v -> { sp.edit().remove("samples").apply(); showSamples(); });
        sw(col, "use_profile", "পেজ / ব্যবসার তথ্য ব্যবহার করো", "নিচের তথ্য জানা থাকলে উত্তরে ভুল বা এলোমেলো কথা কমবে।", true);
        profile = box(col, "profile", "যেমন: পেজের নাম, কী বিক্রি করি, দাম, ঠিকানা, ফোন, অফিস টাইম, নিয়ম…");
        sw(col, "voice_bn", "ভয়েসে English শব্দ বাংলা হরফে", "বাংলা ভয়েস টাইপিংয়ে English শব্দ বললে (button, office, meeting…) সেটা “বাটন, অফিস, মিটিং” লেখা হবে।", true);
        sw(col, "prewarm", "AI আগে থেকে তৈরি রাখো (দ্রুত উত্তর)", "চ্যাট অ্যাপ খুললে AI পেজ পিছনে খুলে রাখে, তাই প্রথম উত্তর কম দেরিতে আসে। ডেটা আর ব্যাটারি সামান্য বেশি লাগে।", true);
        sw(col, "boss_btn", "👔 Boss reply বাটন", "স্টাফ উল্টাপাল্টা বললে বস হিসেবে শান্ত কিন্তু শক্ত উত্তর দেয়। গালি, হুমকি বা অপমান থাকে না।", true);
        bossBox = box(col, "boss_profile", "যেমন: আমি অফিসের মালিক/ম্যানেজার, কাজের নিয়ম, অফিস টাইম, স্টাফের কাছে কী চাই…");
        label(col, "⭐ আমার নিজের AI বাটন", 16, Color.WHITE, 14);
        label(col, "প্রতি লাইনে একটা: নাম = নির্দেশ। সর্বোচ্চ ৬টা।", 12, 0xFF9A9A9A, 2);
        myBox = box(col, "my_buttons", "যেমন: দাম = কাস্টমারকে ভদ্রভাবে দাম জানাও");
        sw(col, "deep", "📖 পড়ো বাটন (অনেক চ্যাট/কমেন্ট)", "চাপলে কিবোর্ড নিজে উপরে স্ক্রল করে পুরোনো মেসেজ পড়ে, তারপর আগের জায়গায় ফেরে। Accessibility চালু থাকতে হবে।", true);
        label(col, "Accessibility সেটিংসে “Ras AI Keyboard chat reader” চালু না থাকলে চ্যাট বা কমেন্ট পড়া যাবে না।", 12, 0xFF9A9A9A, 18);
        setContentView(sv);
        showSamples();
    }

    private void showSamples() {
        String s = sp.getString("samples", "");
        int n = s.isEmpty() ? 0 : s.split("\u0001").length;
        samples.setText(n + "টা নমুনা জমা আছে");
    }

    @Override
    protected void onPause() {
        sp.edit().putString("profile", profile.getText().toString().trim()).putString("boss_profile", bossBox.getText().toString().trim()).putString("my_buttons", myBox.getText().toString().trim()).apply();
        super.onPause();
    }
}
