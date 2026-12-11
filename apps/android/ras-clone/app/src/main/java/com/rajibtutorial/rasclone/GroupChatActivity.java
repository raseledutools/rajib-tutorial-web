package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One AI group: people and AIs (Claude / Gemini / ChatGPT) in the same chat. Messages come from the
 * server's /room routes, refreshed every few seconds while the screen is open. An AI answers when it
 * is @mentioned; the chips above the input put a mention in with one tap.
 */
public class GroupChatActivity extends Activity {

    private static final int BG = GroupListActivity.BG;
    private static final int SURFACE = GroupListActivity.SURFACE;
    private static final int TEXT = GroupListActivity.TEXT;
    private static final int MUTED = GroupListActivity.MUTED;
    private static final int MINE = 0xFF3B6FE0;
    private static final long POLL_MS = 2500;

    private static final String[] KINDS = {"claude", "gemini", "openai"};
    private static final String[] KIND_LABELS = {"Claude", "Gemini", "ChatGPT"};
    private static final String[] KIND_MODELS = {"claude-sonnet-5-5", "gemini-flash-latest", "gpt-5-mini"};
    private static final String[] KEY_PAGES = {
            "https://console.anthropic.com/settings/keys",
            "https://aistudio.google.com/apikey",
            "https://platform.openai.com/api-keys"};

    private static final class Msg {
        long t;
        String type, fromId, name, kind, text;
    }

    private final List<Msg> messages = new ArrayList<>();
    private final Set<Long> seen = new HashSet<>();
    private final SimpleDateFormat clock = new SimpleDateFormat("h:mm a", Locale.getDefault());
    private final Handler ui = new Handler(Looper.getMainLooper());

    private String roomId, token;
    private String meId = "";
    private boolean owner;
    private long lastT;
    private volatile boolean polling;
    private boolean resumed, sending;
    private JSONArray members = new JSONArray(), bots = new JSONArray();

    private TextView titleView, subView;
    private ListView list;
    private BaseAdapter adapter;
    private LinearLayout chips;
    private EditText input;
    private TextView sendBtn;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            poll();
            if (resumed) ui.postDelayed(this, POLL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        roomId = getIntent().getStringExtra("room");
        JSONObject g = roomId == null ? null : GroupStore.group(this, roomId);
        if (g == null) {
            finish();
            return;
        }
        token = g.optString("token");
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(SURFACE);
        setContentView(buildUi(g.optString("name")));
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        ui.removeCallbacks(tick);
    }

    // ---------- UI ----------

    private View buildUi(String name) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(10), dp(6), dp(10));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        titleView = new TextView(this);
        titleView.setText(name);
        titleView.setTextColor(TEXT);
        titleView.setTextSize(18);
        titleView.setSingleLine(true);
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        names.addView(titleView);
        subView = new TextView(this);
        subView.setText("লোড হচ্ছে…");
        subView.setTextColor(MUTED);
        subView.setTextSize(12);
        subView.setSingleLine(true);
        names.addView(subView);
        header.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        TextView menu = new TextView(this);
        menu.setText("⋮");
        menu.setTextColor(TEXT);
        menu.setTextSize(22);
        menu.setGravity(Gravity.CENTER);
        menu.setOnClickListener(v -> showMenu());
        header.addView(menu, new LinearLayout.LayoutParams(dp(44), dp(44)));
        root.addView(header);

        FrameLayout body = new FrameLayout(this);
        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setPadding(dp(10), dp(4), dp(10), dp(8));
        list.setClipToPadding(false);
        list.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
        adapter = new Adapter();
        list.setAdapter(adapter);
        TextView empty = new TextView(this);
        empty.setText("এখনো কোনো মেসেজ নেই।\nAI-কে ডাকতে @claude বা @gemini লিখুন।");
        empty.setTextColor(MUTED);
        empty.setGravity(Gravity.CENTER);
        empty.setTextSize(14);
        body.addView(empty);
        body.addView(list);
        list.setEmptyView(empty);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setBackgroundColor(SURFACE);
        chips = new LinearLayout(this);
        chips.setPadding(dp(8), dp(8), dp(8), 0);
        hs.addView(chips);
        root.addView(hs);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(SURFACE);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        input = new EditText(this);
        input.setHint("মেসেজ লিখুন… (@ দিয়ে ডাকুন)");
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMaxLines(5);
        input.setTextSize(15.5f);
        input.setBackground(GroupListActivity.round(0xFF26272B, dp(22)));
        input.setPadding(dp(16), dp(10), dp(16), dp(10));
        bar.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        sendBtn = new TextView(this);
        sendBtn.setText("পাঠান");
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setPadding(dp(16), 0, dp(16), 0);
        sendBtn.setBackground(GroupListActivity.round(MINE, dp(22)));
        sendBtn.setOnClickListener(v -> send());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, dp(44));
        sp.leftMargin = dp(8);
        bar.addView(sendBtn, sp);
        root.addView(bar);
        return root;
    }

    private void renderChips() {
        chips.removeAllViews();
        chips.addView(chip("@সবাই", 0xFF8B6CF6, "সবাই"));
        for (int i = 0; i < bots.length(); i++) {
            JSONObject b = bots.optJSONObject(i);
            if (b != null) chips.addView(chip("🤖 " + b.optString("name"), kindColor(b.optString("kind")), b.optString("handle")));
        }
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m != null && !meId.equals(m.optString("id")))
                chips.addView(chip(m.optString("name"), 0xFF3A3C42, m.optString("handle")));
        }
        if (owner && bots.length() == 0) {
            TextView add = chip("＋ AI যোগ করুন", 0xFF2E7D4F, null);
            add.setOnClickListener(v -> askAddBot());
            chips.addView(add);
        }
    }

    private TextView chip(String label, int color, String handle) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(13);
        t.setPadding(dp(12), dp(6), dp(12), dp(6));
        t.setBackground(GroupListActivity.round(color, dp(16)));
        if (handle != null) t.setOnClickListener(v -> mention(handle));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private void mention(String handle) {
        String cur = input.getText().toString();
        String add = "@" + handle + " ";
        if (!cur.isEmpty() && !cur.endsWith(" ")) add = " " + add;
        input.append(add);
        input.requestFocus();
        input.setSelection(input.getText().length());
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return messages.size(); }
        @Override public Object getItem(int i) { return messages.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            Msg m = messages.get(pos);
            LinearLayout row = new LinearLayout(GroupChatActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));
            row.setLayoutParams(new ListView.LayoutParams(-1, -2));

            if ("system".equals(m.type)) {
                row.setGravity(Gravity.CENTER_HORIZONTAL);
                TextView s = new TextView(GroupChatActivity.this);
                s.setText(m.text);
                s.setTextColor(MUTED);
                s.setTextSize(12);
                s.setGravity(Gravity.CENTER);
                s.setPadding(dp(12), dp(4), dp(12), dp(4));
                s.setBackground(GroupListActivity.round(0xFF1F2024, dp(10)));
                row.addView(s);
                return row;
            }

            boolean mine = "user".equals(m.type) && meId.equals(m.fromId);
            boolean bot = "bot".equals(m.type);
            row.setGravity(mine ? Gravity.END : Gravity.START);

            if (!mine) {
                TextView who = new TextView(GroupChatActivity.this);
                who.setText(bot ? "🤖 " + m.name : m.name);
                who.setTextSize(12.5f);
                who.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                who.setTextColor(bot ? kindColor(m.kind) : personColor(m.fromId));
                who.setPadding(dp(8), 0, 0, dp(2));
                row.addView(who);
            }
            TextView bubble = new TextView(GroupChatActivity.this);
            bubble.setText(m.text);
            bubble.setTextSize(15.5f);
            bubble.setTextIsSelectable(true);
            bubble.setTextColor(mine ? Color.WHITE : TEXT);
            bubble.setLineSpacing(0, 1.1f);
            bubble.setBackground(GroupListActivity.round(mine ? MINE : SURFACE, dp(16)));
            bubble.setPadding(dp(14), dp(9), dp(14), dp(9));
            bubble.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.82f));
            row.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
            TextView time = new TextView(GroupChatActivity.this);
            time.setText(clock.format(new Date(m.t)));
            time.setTextSize(10.5f);
            time.setTextColor(MUTED);
            time.setPadding(dp(8), dp(2), dp(8), 0);
            row.addView(time);
            return row;
        }
    }

    // ---------- server ----------

    private void poll() {
        if (polling) return;
        polling = true;
        final long after = lastT;
        new Thread(() -> {
            try {
                JSONObject r = GroupStore.call(this, "GET", "/room/" + roomId + "/state?after=" + after, token, null);
                runOnUiThread(() -> apply(r));
            } catch (Exception e) {
                final String msg = e.getMessage();
                runOnUiThread(() -> {
                    subView.setText("সংযোগ নেই — আবার চেষ্টা হচ্ছে");
                    if (msg != null && (msg.contains("গ্রুপ পাওয়া যায়নি") || msg.contains("আপনি নেই"))) {
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        GroupStore.removeGroup(this, roomId);
                        finish();
                    }
                });
            } finally {
                polling = false;
            }
        }).start();
    }

    private void apply(JSONObject r) {
        meId = r.optString("me", meId);
        owner = r.optBoolean("owner");
        titleView.setText(r.optString("name"));
        JSONArray nm = r.optJSONArray("members"), nb = r.optJSONArray("bots");
        boolean peopleChanged = nm != null && nb != null
                && (!nm.toString().equals(members.toString()) || !nb.toString().equals(bots.toString()));
        if (nm != null) members = nm;
        if (nb != null) bots = nb;
        if (peopleChanged || chips.getChildCount() == 0) renderChips();

        JSONArray thinking = r.optJSONArray("thinking");
        if (thinking != null && thinking.length() > 0) {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < thinking.length(); i++) s.append(i == 0 ? "" : ", ").append(thinking.optString(i));
            subView.setText(s + " লিখছে…");
        } else {
            subView.setText(members.length() + " জন · " + bots.length() + "টা AI");
        }

        JSONArray ms = r.optJSONArray("messages");
        boolean added = false;
        if (ms != null) {
            for (int i = 0; i < ms.length(); i++) {
                JSONObject o = ms.optJSONObject(i);
                if (o == null) continue;
                long t = o.optLong("t");
                if (!seen.add(t)) continue;
                JSONObject f = o.optJSONObject("from");
                Msg m = new Msg();
                m.t = t;
                m.text = o.optString("text");
                m.type = f == null ? "system" : f.optString("type");
                m.fromId = f == null ? "" : f.optString("id");
                m.name = f == null ? "" : f.optString("name");
                m.kind = f == null ? "" : f.optString("kind");
                messages.add(m);
                lastT = Math.max(lastT, t);
                added = true;
            }
        }
        if (added) {
            adapter.notifyDataSetChanged();
            list.post(() -> list.setSelection(messages.size() - 1));
        }
    }

    private void send() {
        final String text = input.getText().toString().trim();
        if (text.isEmpty() || sending) return;
        sending = true;
        sendBtn.setAlpha(0.5f);
        input.setText("");
        new Thread(() -> {
            String err = null;
            try {
                GroupStore.call(this, "POST", "/room/" + roomId + "/send", token, new JSONObject().put("text", text));
            } catch (Exception e) {
                err = e.getMessage();
            }
            final String fe = err;
            runOnUiThread(() -> {
                sending = false;
                sendBtn.setAlpha(1f);
                if (fe != null) {
                    input.setText(text);
                    Toast.makeText(this, fe, Toast.LENGTH_LONG).show();
                } else {
                    poll();
                }
            });
        }).start();
    }

    private void post(String path, JSONObject body, String done, Runnable after) {
        new Thread(() -> {
            try {
                GroupStore.call(this, "POST", path, token, body);
                runOnUiThread(() -> {
                    if (done != null) Toast.makeText(this, done, Toast.LENGTH_SHORT).show();
                    if (after != null) after.run();
                    poll();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    // ---------- menu ----------

    private void showMenu() {
        final List<String> items = new ArrayList<>();
        if (owner) items.add("🤖 AI যোগ করুন");
        items.add("👥 সদস্য ও AI");
        items.add("🔗 গ্রুপের কোড শেয়ার করুন");
        items.add(owner ? "🗑 গ্রুপ মুছে ফেলুন" : "🚪 গ্রুপ ছাড়ুন");
        new AlertDialog.Builder(this).setItems(items.toArray(new String[0]), (d, w) -> {
            String s = items.get(w);
            if (s.contains("AI যোগ")) askAddBot();
            else if (s.contains("সদস্য")) showPeople();
            else if (s.contains("কোড")) shareCode();
            else askLeave();
        }).show();
    }

    private void shareCode() {
        JSONObject g = GroupStore.group(this, roomId);
        String code = g == null ? "" : g.optString("code");
        String text = "Ras Clone-এ আমার AI গ্রুপে আসুন। AI গ্রুপ চ্যাট → কোড দিয়ে যোগ দিন → " + code;
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "কোড শেয়ার"));
    }

    private void showPeople() {
        final List<String> labels = new ArrayList<>();
        final List<String> botIds = new ArrayList<>();
        for (int i = 0; i < bots.length(); i++) {
            JSONObject b = bots.optJSONObject(i);
            if (b == null) continue;
            String model = b.optString("model");
            labels.add("🤖 " + b.optString("name") + "  @" + b.optString("handle")
                    + (model.isEmpty() ? "" : "  (" + model + ")"));
            botIds.add(b.optString("id"));
        }
        for (int i = 0; i < members.length(); i++) {
            JSONObject m = members.optJSONObject(i);
            if (m == null) continue;
            labels.add("👤 " + m.optString("name") + "  @" + m.optString("handle") + (m.optBoolean("owner") ? "  · মালিক" : ""));
            botIds.add(null);
        }
        new AlertDialog.Builder(this)
                .setTitle(owner ? "সদস্য ও AI (AI সরাতে চাপুন)" : "সদস্য ও AI")
                .setItems(labels.toArray(new String[0]), (d, w) -> {
                    String id = botIds.get(w);
                    if (!owner || id == null) return;
                    new AlertDialog.Builder(this).setTitle("এই AI সরাবেন?").setMessage(labels.get(w))
                            .setPositiveButton("সরান", (x, y) -> {
                                try {
                                    post("/room/" + roomId + "/bot/remove", new JSONObject().put("botId", id), "সরানো হয়েছে", null);
                                } catch (Exception ignored) {
                                }
                            })
                            .setNegativeButton("থাক", null).show();
                })
                .setPositiveButton("ঠিক আছে", null).show();
    }

    private void askAddBot() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        final RadioGroup kinds = new RadioGroup(this);
        kinds.setOrientation(RadioGroup.HORIZONTAL);
        for (int i = 0; i < KINDS.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(1000 + i);
            rb.setText(KIND_LABELS[i]);
            kinds.addView(rb);
        }
        kinds.check(1000);
        box.addView(kinds);

        final EditText name = new EditText(this);
        name.setHint("নাম (খালি রাখলে Claude)");
        name.setSingleLine(true);
        box.addView(name);
        final EditText key = new EditText(this);
        key.setHint("API key");
        key.setSingleLine(true);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(key);
        final EditText model = new EditText(this);
        model.setHint("মডেল (খালি = " + KIND_MODELS[0] + ")");
        model.setSingleLine(true);
        box.addView(model);
        TextView help = new TextView(this);
        help.setText("নিচের «কী আনুন» চাপলে সেই কোম্পানির পেজ খুলবে — সেখানে নিজের অ্যাকাউন্টে সাইন ইন করে একটা API key বানিয়ে এখানে পেস্ট করুন। Gemini-র key ফ্রি।");
        help.setTextSize(12.5f);
        help.setPadding(dp(4), dp(8), dp(4), 0);
        box.addView(help);

        kinds.setOnCheckedChangeListener((g, id) -> {
            int k = Math.max(0, id - 1000);
            name.setHint("নাম (খালি রাখলে " + KIND_LABELS[k] + ")");
            model.setHint("মডেল (খালি = " + KIND_MODELS[k] + ")");
        });

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("AI যোগ করুন")
                .setView(box)
                .setPositiveButton("যোগ করুন", null)
                .setNeutralButton("কী আনুন", null)
                .setNegativeButton("থাক", null)
                .create();
        dlg.setOnShowListener(x -> {
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                int k = Math.max(0, kinds.getCheckedRadioButtonId() - 1000);
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(KEY_PAGES[k])));
                } catch (Exception e) {
                    Toast.makeText(this, KEY_PAGES[k], Toast.LENGTH_LONG).show();
                }
            });
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                int k = Math.max(0, kinds.getCheckedRadioButtonId() - 1000);
                String kv = key.getText().toString().trim();
                if (kv.length() < 10) {
                    Toast.makeText(this, "API key দিন", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    JSONObject b = new JSONObject().put("kind", KINDS[k])
                            .put("name", name.getText().toString().trim())
                            .put("key", kv)
                            .put("model", model.getText().toString().trim());
                    post("/room/" + roomId + "/bot", b, KIND_LABELS[k] + " যোগ হয়েছে", null);
                } catch (Exception ignored) {
                }
                dlg.dismiss();
            });
        });
        dlg.show();
    }

    private void askLeave() {
        new AlertDialog.Builder(this)
                .setTitle(owner ? "গ্রুপটা সবার জন্য মুছে যাবে" : "গ্রুপ ছাড়বেন?")
                .setPositiveButton(owner ? "মুছুন" : "ছাড়ুন", (d, w) ->
                        post("/room/" + roomId + "/leave", new JSONObject(), null, () -> {
                            GroupStore.removeGroup(this, roomId);
                            finish();
                        }))
                .setNegativeButton("থাক", null).show();
    }

    // ---------- helpers ----------

    private static int kindColor(String kind) {
        if ("claude".equals(kind)) return 0xFFD97757;
        if ("gemini".equals(kind)) return 0xFF4C8DF6;
        if ("openai".equals(kind)) return 0xFF10A37F;
        return 0xFF8B6CF6;
    }

    private static int personColor(String id) {
        int[] c = {0xFFE5A54B, 0xFF5CC8C8, 0xFFE07AB8, 0xFF9AD05C, 0xFFB39DFF, 0xFFF08A6E};
        return c[Math.floorMod(id == null ? 0 : id.hashCode(), c.length)];
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
