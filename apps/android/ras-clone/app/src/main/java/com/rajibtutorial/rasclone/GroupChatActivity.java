package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI group chat with no server. claude.ai, gemini.google.com and chatgpt.com stay open in hidden
 * WebViews (logged in once by you, kept in this ":grp" process's own web data). A message typed here
 * is put into each AI's page and sent; the answer is read back from the page and shown in this chat.
 * @claude / @gemini / @chatgpt sends only to that AI, no mention sends to all switched-on AIs.
 * Each AI can have its own instructions ("নির্দেশনা"), given at the start of every new chat.
 */
public class GroupChatActivity extends Activity {

    private static final String TAG = "RasGroup";
    private static final int BG = 0xFF0F1012;
    private static final int SURFACE = 0xFF1A1B1E;
    private static final int TEXT = 0xFFF2F3F5;
    private static final int MUTED = 0xFF8D929B;
    private static final int MINE = 0xFF3B6FE0;
    private static final int MAX_MESSAGES = 400;
    private static final int MAX_PROMPT = 6000;
    private static final long TIMEOUT_MS = 4 * 60 * 1000;
    private static final int MAX_DISC_TURNS = 40;   // safety cap; the real limit is the time the person picks
    private static final long TURN_PAUSE_MS = 3000; // breathing room between two speakers

    private boolean discussing;   // mode 2 discussion running
    private int discTurns, discId, votePending, votesFor, votesAgainst, votesLost;
    private android.speech.tts.TextToSpeech tts;
    private String ttsPending;
    private static final int REQ_VOICE = 77;
    private static final String BUILD = "2026-12-12 · fix-8 (পেজ-টেক্সট ফলব্যাক)";
    private long discDeadline;

    /** One AI website and how to drive its page. Selectors are lists: the first that matches is used. */
    private static final class Bot {
        final String id, name, home;
        final int color;
        final String[] alias;
        final JSONObject cfg = new JSONObject();
        boolean defOn = true;     // experimental AIs start switched off
        boolean ready;            // chat box found on the page = logged in and loaded
        boolean polled;           // the page has been checked at least once
        boolean failed;           // its last job failed (it sits out the discussion until it works again)
        WebView web;
        final ArrayDeque<Job> queue = new ArrayDeque<>();
        Job job;
        Bot(String id, String name, String home, int color, String[] alias,
            String[] input, String[] send, String[] reply, String[] stop) {
            this.id = id;
            this.name = name;
            this.home = home;
            this.color = color;
            this.alias = alias;
            try {
                cfg.put("input", new JSONArray(input)).put("send", new JSONArray(send))
                        .put("reply", new JSONArray(reply)).put("stop", new JSONArray(stop));
            } catch (Exception ignored) {
            }
        }
    }

    private static final class Job {
        int depth;
        String prompt;
        Msg out;
        int before, stable, attempts, same, resends, retype;
        long seenAt;        // messages up to this time are inside the prompt
        long created = System.currentTimeMillis();
        int polls;
        boolean probedAfter;
        final StringBuilder log = new StringBuilder();   // step-by-step trace, shown in the report
        boolean room;       // a turn in the separate "আড্ডা রুম"
        Runnable onDone;    // called when this job has finished (room: schedules the next speaker)
        boolean disc;       // a turn in a mode-2/3 discussion (answering the other AIs)
        boolean vote;       // mode-3 final vote
        String custom, tag; // ready-made prompt (summary, retry, vote) and a label put in front of the answer
        String last = "", diag = "";
        long started;
    }

    private static final class Msg {
        long t;
        int mode;           // mode that was on when this message was written (0 = older chat)
        String who, text;   // who: "me", "sys" or a bot id
        boolean pending;
    }

    private final List<Bot> bots = new ArrayList<>();
    private final List<Msg> messages = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat clock = new SimpleDateFormat("h:mm a", Locale.getDefault());

    private FrameLayout webLayer;
    private LinearLayout chatUi, pageBar, chips;
    private TextView pageTitle, statusView, sendBtn;
    private ListView list;
    private BaseAdapter adapter;
    private EditText input;
    private Bot shown;
    private FrameLayout root;
    private WebView popup;

    // ---- আড্ডা রুম: a separate chat box where the AIs talk to each other until the person stops them ----
    private final List<Msg> room = new ArrayList<>();
    private LinearLayout roomUi;
    private ListView roomList;
    private Adapter roomAdapter;
    private EditText roomInput;
    private TextView roomStatus, roomSendBtn, roomStopBtn;
    private boolean roomRunning, fromRoom;
    private int roomId, roomTurn;
    private String roomTopic = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        bots.add(new Bot("claude", "Claude", "https://claude.ai/new", 0xFFD97757,
                new String[]{"claude", "ক্লড"},
                new String[]{"div.ProseMirror[contenteditable=\"true\"]", "[contenteditable=\"true\"]", "textarea"},
                new String[]{"button[aria-label=\"Send message\"]", "button[aria-label*=\"Send\"]", "button[type=\"submit\"]"},
                new String[]{".font-claude-response", ".font-claude-message", "[data-testid=\"assistant-message\"]"},
                new String[]{"button[aria-label*=\"Stop\"]", "[data-is-streaming=\"true\"]"}));
        bots.add(new Bot("gemini", "Gemini", "https://gemini.google.com/app", 0xFF4C8DF6,
                new String[]{"gemini", "জেমিনি"},
                new String[]{"rich-textarea .ql-editor", "div.ql-editor[contenteditable=\"true\"]", "[contenteditable=\"true\"]", "textarea"},
                new String[]{"button.send-button", "button[aria-label*=\"Send\"]", "button[aria-label*=\"পাঠান\"]"},
                new String[]{"model-response message-content", "model-response .markdown", "model-response"},
                new String[]{"button[aria-label*=\"Stop\"]", "button.stop", ".stop-icon"}));
        bots.add(new Bot("chatgpt", "ChatGPT", "https://chatgpt.com/", 0xFF10A37F,
                new String[]{"chatgpt", "gpt", "openai", "চ্যাটজিপিটি"},
                new String[]{"#prompt-textarea", "div.ProseMirror[contenteditable=\"true\"]", "textarea"},
                new String[]{"#composer-submit-button", "button[data-testid=\"send-button\"]", "button[aria-label=\"Send prompt\"]", "form button[type=\"submit\"]", "button[aria-label*=\"Send\"]"},
                new String[]{"[data-message-author-role=\"assistant\"]", "article[data-turn=\"assistant\"]",
                        "[data-testid^=\"conversation-turn-\"] .markdown", "div.markdown.prose", "said:ChatGPT"},
                new String[]{"button[data-testid=\"stop-button\"]", "button[aria-label*=\"Stop\"]"}));

        Bot deepseek = new Bot("deepseek", "DeepSeek", "https://chat.deepseek.com/", 0xFF4D6BFE,
                new String[]{"deepseek", "ডিপসিক"},
                new String[]{"textarea#chat-input", "textarea"},
                new String[]{"button[data-testid=\"send\"]"},   // none: the Enter key is used
                new String[]{".ds-markdown", "div.ds-markdown--block"},
                new String[]{"div[role=\"button\"][aria-label*=\"Stop\"]"});
        deepseek.defOn = false;
        bots.add(deepseek);
        Bot pplx = new Bot("perplexity", "Perplexity", "https://www.perplexity.ai/", 0xFF20B8CD,
                new String[]{"perplexity", "পারপ্লেক্সিটি"},
                new String[]{"#ask-input", "div[contenteditable=\"true\"]", "textarea"},
                new String[]{"button[aria-label=\"Submit\"]", "button[data-testid=\"submit-button\"]"},
                new String[]{"div[id^=\"markdown-content\"]", ".prose"},
                new String[]{"button[aria-label*=\"Stop\"]"});
        pplx.defOn = false;
        bots.add(pplx);
        Bot grok = new Bot("grok", "Grok", "https://grok.com/", 0xFFC9C9D1,
                new String[]{"grok", "গ্রক"},
                new String[]{"textarea[aria-label*=\"Grok\"]", "div.tiptap.ProseMirror", "[contenteditable=\"true\"]", "textarea"},
                new String[]{"button[aria-label=\"Submit\"]", "button[type=\"submit\"]", "button[aria-label*=\"Send\"]"},
                new String[]{".response-content-markdown", "div.message-bubble .markdown", ".message-bubble"},
                new String[]{"button[aria-label*=\"Stop\"]"});
        grok.defOn = false;
        bots.add(grok);
        Bot copilot = new Bot("copilot", "Copilot", "https://copilot.microsoft.com/", 0xFFB86BFF,
                new String[]{"copilot", "কোপাইলট", "co pilot"},
                new String[]{"textarea#userInput", "textarea[data-testid=\"composer-input\"]", "textarea"},
                new String[]{"button[data-testid=\"submit-button\"]", "button[aria-label=\"Submit message\"]", "button[aria-label*=\"Submit\"]"},
                new String[]{"[data-content=\"ai-message\"]", "[data-testid=\"ai-message\"]", "div[data-testid=\"message-item\"]"},
                new String[]{"button[aria-label*=\"Stop\"]"});
        copilot.defOn = false;
        bots.add(copilot);

        load();
        loadRoom();
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(SURFACE);

        root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(BG);

        // AI pages: live behind the chat, covered by it; shown on top only to log in or look
        webLayer = new FrameLayout(this);
        for (Bot b : bots) if (enabled(b)) ensureWeb(b);
        root.addView(webLayer, new FrameLayout.LayoutParams(-1, -1));

        chatUi = buildChat();
        root.addView(chatUi, new FrameLayout.LayoutParams(-1, -1));

        roomUi = buildRoom();
        roomUi.setVisibility(View.GONE);
        root.addView(roomUi, new FrameLayout.LayoutParams(-1, -1));

        pageBar = new LinearLayout(this);
        pageBar.setGravity(Gravity.CENTER_VERTICAL);
        pageBar.setBackgroundColor(SURFACE);
        pageBar.setPadding(dp(12), dp(6), dp(8), dp(6));
        pageTitle = new TextView(this);
        pageTitle.setTextColor(TEXT);
        pageTitle.setTextSize(15);
        pageBar.addView(pageTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView reload = pill("↻", 0xFF33353B);
        reload.setOnClickListener(v -> { if (shown != null) shown.web.reload(); });
        pageBar.addView(reload, new LinearLayout.LayoutParams(dp(44), dp(38)));
        TextView back = pill("গ্রুপে ফিরুন", MINE);
        back.setOnClickListener(v -> {
            if (popup != null) closePopup();
            else hidePage();
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, dp(38));
        bp.leftMargin = dp(8);
        pageBar.addView(back, bp);
        pageBar.setVisibility(View.GONE);
        root.addView(pageBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        setContentView(root);
        renderChips();
        updateStatus();
        scrollToEnd();
        ui.postDelayed(this::pollReady, 5000);
    }

    /** Pages are opened only for AIs that are switched on. */
    private void ensureWeb(Bot b) {
        if (b.web != null) return;
        b.web = makeWeb();
        String last = prefs().getString("url_" + b.id, b.home);
        b.web.loadUrl(last.startsWith("http") ? last : b.home);
        webLayer.addView(b.web, new FrameLayout.LayoutParams(-1, -1));
    }

    /** Marks which AI pages are loaded with a chat box (logged in). */
    private void pollReady() {
        for (Bot b : bots) {
            if (b.web == null || !enabled(b)) continue;
            b.web.evaluateJavascript("(function(c){for(var i=0;i<c.input.length;i++){if(document.querySelector(c.input[i]))return 'y';}return 'n';})("
                    + b.cfg + ")", v -> {
                boolean r = v != null && v.contains("y");
                b.polled = true;
                if (r != b.ready) {
                    b.ready = r;
                    renderChips();
                }
            });
        }
        ui.postDelayed(this::pollReady, 8000);
    }

    @Override
    public void onBackPressed() {
        if (popup != null) {
            if (popup.canGoBack()) popup.goBack();
            else closePopup();
            return;
        }
        if (shown != null) {
            if (shown.web.canGoBack()) shown.web.goBack();
            else hidePage();
            return;
        }
        if (roomUi != null && roomUi.getVisibility() == View.VISIBLE) {
            closeRoom();
            return;
        }
        // keep the AI pages alive in the background instead of closing them
        moveTaskToBack(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        for (Bot b : bots) rememberUrl(b);
        try {
            CookieManager.getInstance().flush();
        } catch (Throwable ignored) {
        }
        save();
        saveRoom();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (tts != null) tts.shutdown();
        for (Bot b : bots) if (b.web != null) b.web.destroy();
        super.onDestroy();
    }

    // ---------- chat UI ----------

    private LinearLayout buildChat() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setClickable(true); // the pages underneath must not get touches

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(10), dp(6), dp(8));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText(prefs().getString("group_name", "AI গ্রুপ"));
        title.setTextColor(TEXT);
        title.setTextSize(19);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        names.addView(title);
        statusView = new TextView(this);
        statusView.setTextColor(MUTED);
        statusView.setTextSize(12);
        statusView.setSingleLine(true);
        names.addView(statusView);
        header.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        TextView menu = new TextView(this);
        menu.setText("⚙");
        menu.setTextColor(TEXT);
        menu.setTextSize(20);
        menu.setGravity(Gravity.CENTER);
        menu.setOnClickListener(v -> showMenu(title));
        header.addView(menu, new LinearLayout.LayoutParams(dp(44), dp(44)));
        root.addView(header);

        FrameLayout body = new FrameLayout(this);
        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setPadding(dp(10), dp(4), dp(10), dp(8));
        list.setClipToPadding(false);
        adapter = new Adapter(messages, false);
        list.setAdapter(adapter);
        TextView empty = new TextView(this);
        empty.setText("প্রথমবার: ⚙ → প্রতিটা AI → «পেজ খুলুন» দিয়ে লগইন করুন।\n\n"
                + "তারপর লিখুন। মেনশন ছাড়া মেসেজ সব চালু AI-এর কাছে যাবে,\n@claude / @gemini / @chatgpt দিলে শুধু তার কাছে।");
        empty.setTextColor(MUTED);
        empty.setTextSize(14);
        empty.setGravity(Gravity.CENTER);
        empty.setLineSpacing(0, 1.15f);
        empty.setPadding(dp(24), 0, dp(24), 0);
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
        input.setHint("মেসেজ লিখুন…");
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMaxLines(5);
        input.setTextSize(15.5f);
        input.setBackground(round(0xFF26272B, dp(22)));
        input.setPadding(dp(16), dp(10), dp(16), dp(10));
        bar.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        TextView mic = pill("🎤", 0xFF33353B);
        mic.setPadding(0, 0, 0, 0);
        mic.setOnClickListener(v -> startVoice());
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(44), dp(44));
        mp.leftMargin = dp(8);
        bar.addView(mic, mp);
        sendBtn = pill("পাঠান", MINE);
        sendBtn.setPadding(dp(16), 0, dp(16), 0);
        sendBtn.setOnClickListener(v -> send());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, dp(44));
        sp.leftMargin = dp(8);
        bar.addView(sendBtn, sp);
        root.addView(bar);
        return root;
    }

    private void renderChips() {
        chips.removeAllViews();
        if (discussing) chips.addView(chip("⏹ আলাপ বন্ধ", 0xFFD64545, v -> stopDiscussion(true), null));
        if (mode() >= 2) chips.addView(chip(discMinutes() == 0 ? "⏱ চলতেই থাকবে" : "⏱ " + discMinutes() + " মিনিট", 0xFF5A5D66, v -> cycleDiscTime(), null));
        chips.addView(chip(roomRunning ? "🗣 আড্ডা চলছে" : "🗣 আড্ডা রুম", 0xFF8B6CF6, v -> openRoom(), null));
        chips.addView(chip(mode() == 3 ? "⚖ মোড ৩ · বিতর্ক" : mode() == 2 ? "🗣 মোড ২ · আলাপ" : "💬 মোড ১ · সবাই উত্তর",
                0xFF2E7D6B, v -> toggleMode(), null));
        chips.addView(chip("📝 সারসংক্ষেপ", 0xFF8A5A00, v -> summarize(), null));
        chips.addView(chip("⇄ তুলনা", 0xFF5A5D66, v -> showCompare(), null));
        chips.addView(chip("@সবাই", 0xFF8B6CF6, v -> mention("সবাই"), null));
        for (Bot b : bots) {
            boolean on = enabled(b);
            TextView c = chip((on ? (b.ready ? "● " : "⚠ ") : "○ ") + b.name, on ? b.color : 0xFF3A3C42,
                    v -> mention(b.id), v -> {
                        showBotSettings(b);
                        return true;
                    });
            chips.addView(c);
        }
    }

    private TextView chip(String label, int color, View.OnClickListener tap, View.OnLongClickListener hold) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(13);
        t.setPadding(dp(12), dp(6), dp(12), dp(6));
        t.setBackground(round(color, dp(16)));
        t.setOnClickListener(tap);
        if (hold != null) t.setOnLongClickListener(hold);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private void mention(String handle) {
        String cur = input.getText().toString();
        input.append((!cur.isEmpty() && !cur.endsWith(" ") ? " @" : "@") + handle + " ");
        input.requestFocus();
        input.setSelection(input.getText().length());
    }

    private final class Adapter extends BaseAdapter {
        private final List<Msg> src;
        private final boolean isRoom;

        Adapter(List<Msg> src, boolean isRoom) {
            this.src = src;
            this.isRoom = isRoom;
        }

        @Override public int getCount() { return src.size(); }
        @Override public Object getItem(int i) { return src.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            Msg m = src.get(pos);
            LinearLayout row = new LinearLayout(GroupChatActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));
            row.setLayoutParams(new ListView.LayoutParams(-1, -2));
            if ("sys".equals(m.who)) {
                row.setGravity(Gravity.CENTER_HORIZONTAL);
                TextView s = new TextView(GroupChatActivity.this);
                s.setText(m.text);
                s.setTextColor(MUTED);
                s.setTextSize(12);
                s.setGravity(Gravity.CENTER);
                s.setPadding(dp(12), dp(4), dp(12), dp(4));
                s.setBackground(round(0xFF1F2024, dp(10)));
                row.addView(s);
                return row;
            }
            boolean mine = "me".equals(m.who);
            Bot b = bot(m.who);
            row.setGravity(mine ? Gravity.END : Gravity.START);
            if (!mine) {
                TextView who = new TextView(GroupChatActivity.this);
                who.setText(b == null ? m.who : b.name);
                who.setTextSize(12.5f);
                who.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                who.setTextColor(b == null ? MUTED : b.color);
                who.setPadding(dp(8), 0, dp(12), dp(2));
                if (b != null) {
                    who.setText(b.name + " ↗");
                    who.setOnClickListener(v -> showPage(b));
                }
                row.addView(who);
            }
            TextView bubble = new TextView(GroupChatActivity.this);
            bubble.setText(m.pending && m.text.isEmpty() ? "লিখছে…" : m.text);
            bubble.setTextSize(15.5f);
            bubble.setTextIsSelectable(!m.pending);
            bubble.setTextColor(mine ? Color.WHITE : (m.pending ? MUTED : TEXT));
            bubble.setLineSpacing(0, 1.1f);
            bubble.setBackground(round(mine ? MINE : SURFACE, dp(16)));
            bubble.setPadding(dp(14), dp(9), dp(14), dp(9));
            bubble.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.84f));
            row.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
            if (!mine && b != null && !m.pending && !m.text.isEmpty()) {
                LinearLayout acts = new LinearLayout(GroupChatActivity.this);
                acts.setPadding(dp(4), dp(2), 0, 0);
                acts.addView(act("📋", v -> copyText(m.text)));
                acts.addView(act("📤", v -> shareText(m.text)));
                acts.addView(act("🔊", v -> speak(m.text)));
                if (!isRoom) acts.addView(act("🔄", v -> retry(m)));
                acts.addView(act("🌐", v -> showPage(b)));
                row.addView(acts);
            }
            TextView time = new TextView(GroupChatActivity.this);
            time.setText(clock.format(new Date(m.t)));
            time.setTextSize(10.5f);
            time.setTextColor(MUTED);
            time.setPadding(dp(8), dp(2), dp(8), 0);
            row.addView(time);
            return row;
        }
    }

    private void refresh() {
        adapter.notifyDataSetChanged();
        if (roomAdapter != null) roomAdapter.notifyDataSetChanged();
        updateStatus();
    }

    private void scrollToEnd() {
        if (!messages.isEmpty()) list.post(() -> list.setSelection(messages.size() - 1));
    }

    private void updateStatus() {
        StringBuilder busy = new StringBuilder();
        int on = 0;
        for (Bot b : bots) {
            if (enabled(b)) on++;
            if (b.job != null) busy.append(busy.length() == 0 ? "" : ", ").append(b.name);
        }
        String talk = discussing ? "আলাপ চলছে · " : "";
        statusView.setText(busy.length() > 0 ? talk + busy + " লিখছে…"
                : (discussing ? "AI-রা আলাপ করছে…" : on + "টা AI চালু · নাম চাপলে মেনশন, চেপে ধরলে সেটিংস"));
        updateRoomUi();
    }

    // ---------- sending ----------

    private void send() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        input.setText("");
        add("me", text, false);
        Set<Bot> targets = mentioned(text, null);
        if (targets.isEmpty() && !hasAnyMention(text)) {
            for (Bot b : bots) if (enabled(b)) targets.add(b);
        }
        StringBuilder skipped = new StringBuilder();
        for (java.util.Iterator<Bot> it = targets.iterator(); it.hasNext(); ) {
            Bot b = it.next();
            if (b.polled && !b.ready) {
                skipped.append(skipped.length() == 0 ? "" : ", ").append(b.name);
                it.remove();
                final Job pj = new Job();
                jlog(pj, "বাদ দেওয়া হয়েছে: ready=false (চ্যাট বক্স পাওয়া যায়নি)");
                probe(b, pj, "বাদ দেওয়ার সময়", () -> storeDiag(b, pj, false, "বাদ — পেজ লোড/লগইন নেই"));
            }
        }
        if (skipped.length() > 0) add("sys", skipped + " বাদ — পেজ লোড বা লগইন নেই (⚠)। ⚙ → «পেজ খুলুন» দিয়ে দেখুন", false);
        if (targets.isEmpty()) add("sys", "কোনো AI চালু নেই — ⚙ থেকে চালু করুন", false);
        if (mode() >= 2 && targets.size() >= 2) {
            stopDiscussion(false);      // a new question replaces any talk still running
            discussing = true;
            discTurns = 0;
            discDeadline = 0;          // the clock starts when everybody has given a first answer
            renderChips();
        } else if (discussing) {
            stopDiscussion(false);
        }
        for (Bot b : bots) b.failed = false;
        for (Bot b : targets) enqueue(b, 0);
        refresh();
        scrollToEnd();
        save();
    }

    private boolean hasAnyMention(String text) {
        Matcher m = Pattern.compile("@([\\p{L}\\p{M}\\p{N}_]+)").matcher(text);
        while (m.find()) {
            String t = m.group(1).toLowerCase(Locale.ROOT);
            if (t.equals("সবাই") || t.equals("all")) return false;
            for (Bot b : bots) for (String a : b.alias) if (a.equals(t)) return true;
        }
        return false;
    }

    /** AIs named in the text (@claude, @gemini, @chatgpt; @সবাই = all switched-on AIs). */
    private Set<Bot> mentioned(String text, Bot except) {
        Set<Bot> out = new LinkedHashSet<>();
        Matcher m = Pattern.compile("@([\\p{L}\\p{M}\\p{N}_]+)").matcher(text);
        while (m.find()) {
            String t = m.group(1).toLowerCase(Locale.ROOT);
            for (Bot b : bots) {
                if (b == except || !enabled(b)) continue;
                if (t.equals("সবাই") || t.equals("all")) out.add(b);
                for (String a : b.alias) if (a.equals(t)) out.add(b);
            }
        }
        return out;
    }

    private void enqueue(Bot b, int depth) {
        enqueue(b, depth, false);
    }

    private void enqueue(Bot b, int depth, boolean disc) {
        for (Job q : b.queue) if (q.depth == depth && q.disc == disc) return; // one waiting job already covers the new messages
        Job j = new Job();
        j.depth = depth;
        j.disc = disc;
        b.queue.add(j);
        pump(b);
    }

    private void pump(Bot b) {
        if (b.job != null || b.queue.isEmpty()) return;
        ensureWeb(b);
        b.job = b.queue.poll();
        b.job.seenAt = lastMessageTime();
        b.job.prompt = b.job.custom != null ? b.job.custom : buildPrompt(b);
        jlog(b.job, "শুরু · মোড " + mode() + " · depth=" + b.job.depth + (b.job.disc ? " (আলাপ)" : "") + " · প্রম্পট " + b.job.prompt.length()
                + " অক্ষর · ready=" + b.ready + " polled=" + b.polled);
        b.job.started = System.currentTimeMillis();
        updateStatus();
        trySend(b);
    }

    /** Instructions for this turn, repeated every time so a changed mode or direction applies at once. */
    private String turnRules(Bot b, Job j) {
        StringBuilder r = new StringBuilder();
        r.append("[Instructions for ").append(b.name).append("] You are ").append(b.name).append(" in a group chat with ")
                .append(myName()).append(" (the person) and other AIs. Write only your own reply: no name in front, no greeting, no @mentions. ")
                .append("Reply in the language the person writes in. Be concise and clear.");
        int m = mode();
        if (m == 1) {
            r.append(" Answer the person's latest message on your own, as if you were the only AI. Do not mention other AIs. ")
                    .append("About 120 words at most unless the question truly needs more.");
        } else if (m == 2) {
            if (j != null && j.disc) {
                r.append(" The messages below are the other AIs' replies. Answer them directly in at most 4 sentences: agree, disagree or add one new point; ")
                        .append("do not repeat what was already said. Your part: ").append(discussRole(b));
            } else {
                r.append(" Give your own answer first (about 120 words at most). The other AIs will answer too and then you will all discuss. Your part: ")
                        .append(discussRole(b));
            }
        } else {
            if (j != null && j.disc) {
                r.append(" Debate: rebut the other side's latest points in at most 4 sentences and stay in your role: ").append(debateRole(b));
            } else {
                r.append(" Debate: the person's message is the topic. Your role: ").append(debateRole(b))
                        .append(". Argue it in at most 5 sentences and keep this role for the whole debate.");
            }
        }
        if (j != null && j.disc && m >= 2) {
            String topic = "";
            for (Msg x : messages) if ("me".equals(x.who)) topic = x.text;
            if (topic.length() > 600) topic = topic.substring(0, 600) + "…";
            r.append("\nTopic of this discussion (the person's last message; keep discussing it with the other AIs, never ask for a new topic, never stop the talk): ").append(topic);
        }
        String g = prefs().getString("group_direction", "").trim();
        if (!g.isEmpty()) r.append("\nGroup rules: ").append(g);
        String d = prefs().getString("dir_" + b.id, "").trim();
        if (!d.isEmpty()) r.append("\nYour own instructions: ").append(d);
        return r.toString();
    }

    /**
     * Mode 1 forwards only what the person wrote (the AIs answer independently).
     * Modes 2 and 3 also forward what the other AIs said since this AI last looked.
     */
    private String buildPrompt(Bot b) {
        long seen = prefs().getLong("seen_" + b.id, 0);
        boolean others = mode() >= 2;
        StringBuilder lines = new StringBuilder();
        for (Msg m : messages) {
            if (m.t <= seen || m.pending || "sys".equals(m.who) || b.id.equals(m.who)) continue;
            if (!others && !"me".equals(m.who)) continue;
            Bot from = bot(m.who);
            lines.append("me".equals(m.who) ? myName() : (from == null ? m.who : from.name))
                    .append(": ").append(m.text).append("\n\n");
        }
        String body = lines.toString().trim();
        if (body.length() > MAX_PROMPT) body = "…" + body.substring(body.length() - MAX_PROMPT);
        return turnRules(b, b.job) + "\n\n---\n\n" + (body.isEmpty() ? "(continue)" : body);
    }

    /** JS helpers: all() finds reply nodes; "said:Name" finds a turn by its hidden "Name said:" heading (no CSS class needed). */
    private static final String JS_ALL = "function oc(h,n){if(!n)return 0;var c=0,i=-1;while((i=h.indexOf(n,i+1))>=0)c++;return c;}function said(lb){var re=new RegExp('^\\\\s*'+lb+'\\\\s*:?\\\\s*$','i');var any=/^\\s*[A-Za-z]+ said\\s*:?\\s*$/i;var hs=document.querySelectorAll('h1,h2,h3,h4,h5,h6,.sr-only');var all=[],mine=[];for(var i=0;i<hs.length;i++){var t=hs[i].textContent||'';if(any.test(t)){all.push(hs[i]);if(re.test(t))mine.push(hs[i]);}}var out=[];for(var j=0;j<mine.length;j++){var p=mine[j].parentElement;while(p&&p.parentElement&&p.parentElement!==document.body){var q=p.parentElement,n=0;for(var k=0;k<all.length;k++){if(q.contains(all[k]))n++;}if(n>1)break;p=q;}if(p)out.push(p);}return out;}function all(l){for(var i=0;i<l.length;i++){var e=l[i].indexOf('said:')===0?said(l[i].slice(5)):document.querySelectorAll(l[i]);if(e.length)return e;}return [];}";

    private void trySend(Bot b) {
        final Job j = b.job;
        if (j == null) return;
        if (j.attempts == 0) probe(b, j, "পাঠানোর আগে", null);
        String js = "(function(c,t,pt,k){function q(l){for(var i=0;i<l.length;i++){var e=document.querySelector(l[i]);if(e)return e;}return null;}"
                + JS_ALL
                + "var e=q(c.input);if(!e)return 'noinput';var n=all(c.reply).length;e.focus();"
                + "var bt0=(document.body?document.body.innerText:'');if(window.__rcKey!==k){window.__rcKey=k;window.__rcTc=pt?oc(bt0,pt):0;}"
                + "if(e.tagName==='TEXTAREA'){var s=Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set;"
                + "s.call(e,t);e.dispatchEvent(new Event('input',{bubbles:true}));}"
                + "else{var r=document.createRange();r.selectNodeContents(e);var sel=window.getSelection();sel.removeAllRanges();sel.addRange(r);"
                + "document.execCommand('delete',false,null);"
                + "var pr=t.split('\\n');for(var k=0;k<pr.length;k++){if(k>0)document.execCommand('insertLineBreak');if(pr[k])document.execCommand('insertText',false,pr[k]);}"
                + "window.__rcPath='exec:'+(e.innerText||'').trim().length;"
                + "if(!(e.innerText||'').trim()){try{var dt=new DataTransfer();dt.setData('text/plain',t);"
                + "e.dispatchEvent(new ClipboardEvent('paste',{clipboardData:dt,bubbles:true,cancelable:true}));}catch(x){}window.__rcPath+=' paste:'+(e.innerText||'').trim().length;}"
                + "if(!(e.innerText||'').trim()){e.innerHTML='<p></p>';e.firstChild.textContent=t;window.__rcPath+=' html';"
                + "e.dispatchEvent(new InputEvent('input',{bubbles:true,inputType:'insertText',data:t}));}}"
                + "if(!((e.tagName==='TEXTAREA'?e.value:(e.innerText||''))+'').trim())return 'noinsert:'+n;"
                + "var tries=0;setTimeout(function go(){var b=q(c.send);if(b&&!b.disabled&&b.getAttribute('aria-disabled')!=='true'){b.click();return;}"
                + "if(++tries<12){setTimeout(go,350);return;}"
                + "['keydown','keypress','keyup'].forEach(function(k){e.dispatchEvent(new KeyboardEvent(k,{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));});},500);"
                + "return 'ok:'+n;})(" + b.cfg + "," + JSONObject.quote(j.prompt) + "," + JSONObject.quote(promptTail(j.prompt)) + "," + j.created + ")";
        b.web.evaluateJavascript(js, v -> {
            if (b.job != j) return;
            String r = str(v);
            j.diag = "send=" + r;
            jlog(j, "পাঠানো #" + (j.attempts + 1) + ": " + r);
            if (r.startsWith("ok:")) {
                onSent(b, j, Integer.parseInt(r.substring(3)));
            } else if (r.startsWith("noinsert:") && j.attempts % 2 == 1) {
                j.attempts++;
                nativeType(b, j, Integer.parseInt(r.substring(9)));
            } else if (++j.attempts < 25) {
                ui.postDelayed(() -> trySend(b), 1000);
            } else {
                finish(b, null, b.name + "-এর পেজে লেখা বসানো যায়নি [" + j.diag + "]। ⚙ → " + b.name + " → «পেজ খুলুন» দিয়ে লগইন আছে কিনা দেখুন।");
            }
        });
    }

    /** The message left the box: start watching for the reply. */
    private void onSent(Bot b, Job j, int before) {
        j.before = before;
        android.content.SharedPreferences.Editor ed = prefs().edit().putBoolean("primed_" + b.id, true);
        if (j.custom == null) ed.putLong("seen_" + b.id, j.seenAt);
        ed.apply();
        if (j.out == null) j.out = j.room ? addRoom(b.id, "", true) : add(b.id, "", true);
        j.started = System.currentTimeMillis();
        refresh();
        scrollToEnd();
        ui.postDelayed(() -> check(b, j), 2000);
        ui.postDelayed(() -> verifySend(b, j), 4500);
    }

    /**
     * Last resort when the page ignores scripted typing: put the focus in the chat box and type through the
     * WebView's own input connection, exactly like a keyboard would, then press send.
     */
    private void nativeType(Bot b, Job j, int before) {
        jlog(j, "নেটিভ টাইপিং চেষ্টা (কিবোর্ডের মতো InputConnection)");
        String focus = "(function(c){for(var i=0;i<c.input.length;i++){var e=document.querySelector(c.input[i]);if(e){e.focus();return 'f';}}return 'n';})(" + b.cfg + ")";
        b.web.evaluateJavascript(focus, v -> {
            if (b.job != j) return;
            try {
                b.web.requestFocus();
                android.view.inputmethod.InputConnection ic = b.web.onCreateInputConnection(new android.view.inputmethod.EditorInfo());
                if (ic == null) {
                    jlog(j, "InputConnection পাওয়া যায়নি");
                } else {
                    ic.commitText(j.prompt, 1);
                    jlog(j, "commitText করা হয়েছে (" + j.prompt.length() + " অক্ষর)");
                }
            } catch (Exception ex) {
                jlog(j, "নেটিভ টাইপিং এরর: " + ex);
            }
            ui.postDelayed(() -> nativeSend(b, j, before), 700);
        });
    }

    private void nativeSend(Bot b, Job j, int before) {
        if (b.job != j) return;
        String js = "(function(c){function q(l){for(var i=0;i<l.length;i++){var e=document.querySelector(l[i]);if(e)return e;}return null;}"
                + "var e=q(c.input);var len=e?((e.tagName==='TEXTAREA'?e.value:(e.innerText||''))+'').trim().length:-1;"
                + "if(len>0){var b=q(c.send);if(b&&!b.disabled&&b.getAttribute('aria-disabled')!=='true'){b.click();return 'clicked:'+len;}return 'nobtn:'+len;}"
                + "return 'empty:'+len;})(" + b.cfg + ")";
        b.web.evaluateJavascript(js, v -> {
            if (b.job != j) return;
            String r = str(v);
            jlog(j, "নেটিভ টাইপিংয়ের পর: " + r);
            if (r.startsWith("clicked:")) {
                onSent(b, j, before);
            } else if (r.startsWith("nobtn:")) {
                b.web.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER));
                b.web.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER));
                jlog(j, "Enter কী পাঠানো হয়েছে");
                onSent(b, j, before);
            } else if (j.attempts < 25) {
                ui.postDelayed(() -> trySend(b), 1000);
            } else {
                finish(b, null, b.name + "-এ লেখা বসানো যায়নি (নেটিভ টাইপিংও কাজ করেনি) [" + r + "]");
            }
        });
    }

    /** Last line of the prompt (up to 40 chars): the page shows it right before the AI's reply. */
    private static String promptTail(String p) {
        if (p == null) return "";
        String[] ls = p.split("\n");
        for (int i = ls.length - 1; i >= 0; i--) {
            String x = ls[i].trim();
            if (!x.isEmpty()) {
                x = x.length() > 40 ? x.substring(x.length() - 40) : x;
                return x.length() < 4 ? "" : x;
            }
        }
        return "";
    }

    /** Text found after our message on the page: drop the footer and button labels around the reply. */
    private String cleanFallback(Bot b, String fb) {
        if (fb == null) return "";
        String low = fb.toLowerCase(Locale.ROOT);
        int cut = low.indexOf("can make mistakes");
        if (cut < 0) cut = fb.indexOf("ভুল করতে পারে");
        if (cut >= 0) fb = fb.substring(0, cut).replaceAll("(?i)\\s*chatgpt\\s*$", "");
        StringBuilder sb = new StringBuilder();
        for (String ln : fb.split("\n")) {
            String x = ln.trim();
            if (x.matches("(?i)(ask anything|message chatgpt|attach|search|voice|upgrade|copy|share|edit message|good response|bad response|read aloud|more actions|try again|regenerate|switch model|thinking|chatgpt is typing|stop streaming)")) continue;
            sb.append(ln).append("\n");
        }
        return cleanReply(b, sb.toString());
    }

    private void check(Bot b, Job j) {
        if (b.job != j) return;
        String js = "(function(c,pt,k){function q(l){for(var i=0;i<l.length;i++){var e=document.querySelector(l[i]);if(e)return e;}return null;}"
                + JS_ALL
                + "var r=all(c.reply);var last=r.length?r[r.length-1]:null;"
                + "var bt=(document.body?document.body.innerText:'');var ix=pt?bt.lastIndexOf(pt):-1;var fb=ix>=0?bt.slice(ix+pt.length,ix+pt.length+20000):'';"
                + "var tcd=pt?oc(bt,pt)-(window.__rcKey===k?window.__rcTc:0):0;"
                + "return JSON.stringify({fb:fb,tcd:tcd,n:r.length,text:last?(last.innerText||last.textContent||'').trim():'',busy:!!q(c.stop),"
                + "vis:document.visibilityState,roles:document.querySelectorAll('[data-message-author-role]').length,art:document.querySelectorAll('article').length});})(" + b.cfg + "," + JSONObject.quote(promptTail(j.prompt)) + "," + j.created + ")";
        b.web.evaluateJavascript(js, v -> {
            if (b.job != j) return;
            try {
                JSONObject o = new JSONObject(str(v));
                int n = o.optInt("n");
                String text = cleanReply(b, o.optString("text"));
                boolean viaFb = false;
                // the page's own markup did not match: take whatever the page shows after the message we sent
                if ((n <= j.before || text.isEmpty()) && o.optInt("tcd") > 0) {
                    String fbt = cleanFallback(b, o.optString("fb"));
                    if (!fbt.isEmpty()) {
                        text = fbt;
                        viaFb = true;
                    }
                }
                boolean busy = o.optBoolean("busy");
                j.diag = "n=" + n + ", before=" + j.before + ", busy=" + busy + ", len=" + text.length()
                        + ", vis=" + o.optString("vis") + ", roles=" + o.optInt("roles") + ", art=" + o.optInt("art");
                j.diag += ", tcd=" + o.optInt("tcd") + ", fb=" + (viaFb ? text.length() : 0);
                if (j.polls++ < 3 || j.polls % 15 == 0) jlog(j, "পোল: " + j.diag);
                if ((n > j.before || viaFb) && !text.isEmpty()) {
                    if (!text.equals(j.out.text)) {
                        j.out.text = text;
                        adapter.notifyDataSetChanged();
                        if (roomAdapter != null) roomAdapter.notifyDataSetChanged();
                        if (j.room) roomScroll();
                    }
                    if (text.equals(j.last)) j.same++;
                    else j.same = 0;
                    if (!busy && text.equals(j.last)) j.stable++;
                    else j.stable = 0;
                    j.last = text;
                    // a "stop" button that never goes away must not block the reply forever
                    if (j.stable >= 2 || j.same >= 12) {
                        finish(b, text, null);
                        return;
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "check " + b.id, e);
            }
            if (j.out != null && j.out.text.isEmpty() && System.currentTimeMillis() - j.started > 25000 && j.retype < 2
                    && j.diag.startsWith("n=0") && j.diag.contains("busy=false") && j.diag.contains("roles=0") && j.diag.contains("art=0")) {
                j.retype++;
                jlog(j, "পেজে কোনো মেসেজই নেই — আবার লিখে পাঠাচ্ছি #" + j.retype);
                j.out.text = "";
                j.attempts = 1;     // odd: goes through native typing if the script cannot fill the box
                trySend(b);
                ui.postDelayed(() -> nativeEnter(b, j), 3500);
                return;
            }
            if (j.out != null && j.out.text.isEmpty() && System.currentTimeMillis() - j.started > 90000 && !j.diag.contains("busy=true")
                    && j.diag.startsWith("n=0")) {
                finish(b, null, b.name + " — মেসেজ পাঠানোর ৯০ সেকেন্ড পরও কোনো উত্তর শুরু হয়নি [" + j.diag + "]");
                return;
            }
            if (System.currentTimeMillis() - j.started > TIMEOUT_MS) {
                finish(b, j.out.text.isEmpty() ? null : j.out.text, b.name + " সময়মতো উত্তর দেয়নি [" + j.diag + "]");
            } else {
                ui.postDelayed(() -> check(b, j), 1200);
            }
        });
    }

    // ---------- diagnostics (they go into the report) ----------

    private void jlog(Job j, String s) {
        if (j == null || j.log.length() > 6000) return;
        j.log.append("+").append((System.currentTimeMillis() - j.created) / 1000).append("s ").append(s).append("\n");
    }

    /** Looks at the AI page right now (address, chat box, send button, reply counts, first words of the page). */
    private void probe(Bot b, Job j, String label, Runnable then) {
        if (b.web == null) {
            jlog(j, "[" + label + "] পেজ খোলা নেই");
            if (then != null) then.run();
            return;
        }
        String js = "(function(c){" + JS_ALL + "function cnt(l){var o=[];for(var i=0;i<l.length;i++){var n=-1;try{n=l[i].indexOf('said:')===0?said(l[i].slice(5)).length:document.querySelectorAll(l[i]).length;}catch(x){}o.push(l[i]+'='+n);}return o.join(' | ');}"
                + "function first(l){for(var i=0;i<l.length;i++){var e=document.querySelector(l[i]);if(e)return [l[i],e];}return null;}"
                + "var inp=first(c.input),sb=first(c.send);"
                + "var r={url:location.href.slice(0,90),rs:document.readyState,vis:document.visibilityState,focus:document.hasFocus(),"
                + "path:(window.__rcPath||''),active:(document.activeElement?document.activeElement.tagName+'#'+document.activeElement.id:''),"
                + "input:inp?(inp[0]+' <'+inp[1].tagName+'> size='+Math.round(inp[1].getBoundingClientRect().width)+'x'+Math.round(inp[1].getBoundingClientRect().height)+' len='+((inp[1].tagName==='TEXTAREA'?inp[1].value:inp[1].innerText)||'').trim().length):'NONE',"
                + "send:sb?(sb[0]+(sb[1].disabled?' disabled':' enabled')):'NONE',reply:cnt(c.reply),stop:cnt(c.stop),"
                + "msgs:document.querySelectorAll('[data-message-author-role=\"user\"]').length+'u/'+document.querySelectorAll('[data-message-author-role=\"assistant\"]').length+'a',"
                + "page:((document.body?document.body.innerText:'')+'').replace(/\\s+/g,' ').slice(0,100)};"
                + "return JSON.stringify(r);})(" + b.cfg + ")";
        b.web.evaluateJavascript(js, v -> {
            jlog(j, "[" + label + "] " + (v == null ? "null" : str(v)));
            if (then != null) then.run();
        });
    }

    private void storeDiag(Bot b, Job j, boolean ok, String outcome) {
        try {
            JSONArray a = jsonPref("diag");
            JSONArray out = new JSONArray();
            for (int i = Math.max(0, a.length() - 59); i < a.length(); i++) out.put(a.get(i));
            String lg = j.log.toString();
            if (lg.length() > 3500) lg = lg.substring(0, 3500) + "…";
            out.put(new JSONObject().put("t", System.currentTimeMillis()).put("id", b.id).put("n", b.name)
                    .put("m", mode()).put("ok", ok).put("o", outcome).put("l", lg));
            prefs().edit().putString("diag", out.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** Drops the hidden labels, timestamps and doubled first paragraph that scraping the page brings along. */
    private String cleanReply(Bot b, String t) {
        if (t == null) return "";
        t = t.replace("\r", "").replaceAll("[\\p{Co}\\uFFFC\\uFFFD\\u200B\\u2060\\uFEFF]", "").replaceFirst("(?is)^\\s*(claude responded|gemini said|chatgpt said)\\s*:?\\s*", "");
        StringBuilder sb = new StringBuilder();
        for (String ln : t.split("\n", -1)) {
            String x = ln.trim();
            // lines holding only invisible / unassigned / private-use characters show as empty boxes (tofu)
            if (!x.isEmpty() && x.matches("[\\p{Co}\\p{Cn}\\p{Cf}\\uFFFC\\uFFFD\\s]*")) continue;
            if (x.matches("(?i)(just now|\\d+\\s*(seconds?|minutes?|hours?) ago|\\d{1,2}:\\d{2}\\s*(am|pm)?)")) continue;
            if (x.matches("(?i)(www\\.)?[a-z0-9-]+(\\.[a-z0-9-]+)+(\\s*\\+\\d+)?") || x.matches("(?i)searched the web|\\+\\d+")) continue;
            sb.append(ln).append("\n");
        }
        t = sb.toString().replaceAll("\n{3,}", "\n\n").trim();
        // Claude shows a cut-off preview ("…") and a status line before the full text: keep only the full text
        String[] ps = t.split("\n\n+");
        if (ps.length >= 2) {
            String base = ps[0].trim().replaceAll("(…|\\.\\.\\.)$", "").trim();
            if (base.length() >= 8) {
                for (int k = 1; k < ps.length && k <= 4; k++) {
                    if (ps[k].trim().startsWith(base)) {
                        StringBuilder out = new StringBuilder();
                        for (int m = k; m < ps.length; m++) out.append(out.length() == 0 ? "" : "\n\n").append(ps[m].trim());
                        t = out.toString();
                        break;
                    }
                }
            }
        }
        return t;
    }

    private void finish(Bot b, String text, String error) {
        Job j = b.job;
        b.job = null;
        if (j != null) {
            boolean okk = error == null && text != null;
            String outc = error != null ? error : (text == null ? "বাতিল/খালি" : text.length() + " অক্ষর");
            jlog(j, "শেষ: " + (okk ? "✅ " : "❌ ") + outc);
            final Job fj = j;
            if (!okk && b.web != null) probe(b, j, "ব্যর্থ হওয়ার সময়", () -> storeDiag(b, fj, false, outc));
            else storeDiag(b, j, okk, outc);
        }
        if (j != null && j.tag != null && text != null) text = j.tag + "\n" + text;
        if (j != null && j.out != null) {
            if (text == null) {
                messages.remove(j.out);
                room.remove(j.out);
            }
            else {
                j.out.text = text;
                j.out.pending = false;
                j.out.t = System.currentTimeMillis();
            }
        }
        if (error != null) {
            if (j != null && j.room) addRoom("sys", error, false);
            else add("sys", error, false);
        }
        if (j != null && j.vote) voteDone(text);
        if (j != null) b.failed = text == null && error != null;
        if (j != null && j.custom == null && discussing) chainDiscussion(b);
        rememberUrl(b);
        refresh();
        scrollToEnd();
        save();
        saveRoom();
        roomScroll();
        pump(b);
        if (j != null && j.onDone != null) j.onDone.run();
    }

    // ---------- mode 2: the AIs talk to each other ----------

    private int mode() {
        return prefs().getInt("mode", 1);
    }

    private void toggleMode() {
        stopDiscussion(false);
        int m = mode() % 3 + 1;
        prefs().edit().putInt("mode", m).apply();
        add("sys", m == 2
                ? "মোড ২: সবাই উত্তর দেওয়ার পর AI-রা একজন একজন করে নিজেদের মধ্যে আলাপ করবে। ⏱ চাপলে আলাপের সময় বদলায়, «⏹ আলাপ বন্ধ» চাপলে থামে"
                : m == 3 ? "মোড ৩ (বিতর্ক): প্রথম AI পক্ষে, দ্বিতীয় বিপক্ষে, বাকিরা নিরপেক্ষ বিচারক। সময় শেষে সবাই ভোট দেবে"
                : "মোড ১: একটা প্রম্পটে সব AI আলাদা আলাদা উত্তর দেবে", false);
        renderChips();
        refresh();
        scrollToEnd();
        save();
    }

    private int discMinutes() {
        return prefs().getInt("disc_min", 0);   // 0 = keeps going until the person presses stop
    }

    private void cycleDiscTime() {
        int[] opts = {0, 1, 3, 5, 10, 20};
        int cur = discMinutes(), next = opts[0];
        for (int i = 0; i < opts.length; i++) if (opts[i] == cur) next = opts[(i + 1) % opts.length];
        prefs().edit().putInt("disc_min", next).apply();
        if (discussing && discDeadline != 0) discDeadline = next == 0 ? Long.MAX_VALUE : System.currentTimeMillis() + next * 60000L;
        renderChips();
    }

    /**
     * Mode 2 turn-taking. First everyone answers the question; only when all of them are done does the talk start.
     * Then one AI speaks at a time (so it has really read the others), with a short pause in between,
     * until the time the person picked runs out or they press stop.
     */
    private void chainDiscussion(Bot from) {
        if (!discussing) return;
        for (Bot o : bots) if (o.job != null || !o.queue.isEmpty()) return; // someone is still writing
        if (discDeadline == 0) discDeadline = discMinutes() == 0 ? Long.MAX_VALUE : System.currentTimeMillis() + discMinutes() * 60000L;
        if (System.currentTimeMillis() > discDeadline || ++discTurns > (discMinutes() == 0 ? 2000 : MAX_DISC_TURNS)) {
            discussing = false;
            discId++;
            if (mode() == 3) startVote();
            else add("sys", "আলাপের সময় শেষ। নতুন প্রশ্ন করলে আবার শুরু হবে", false);
            renderChips();
            return;
        }
        int i = bots.indexOf(from);
        for (int k = 1; k < bots.size(); k++) {
            Bot next = bots.get((i + k) % bots.size());
            if (next != from && enabled(next) && !next.failed && !(next.polled && !next.ready)) {
                final int id = discId;
                ui.postDelayed(() -> {
                    if (discussing && id == discId) enqueue(next, 1, true);
                }, TURN_PAUSE_MS);
                return;
            }
        }
        discussing = false;
        discId++;
        add("sys", "আলাপ চালানোর মতো আর কোনো AI সচল নেই", false);
        renderChips();
    }

    private void stopDiscussion(boolean announce) {
        if (!discussing) return;
        discussing = false;
        discId++;
        for (Bot b : bots) {
            for (java.util.Iterator<Job> it = b.queue.iterator(); it.hasNext(); ) if (it.next().disc) it.remove();
            Job j = b.job;
            if (j != null && j.disc) {
                clickStop(b);
                String partial = j.out == null ? "" : j.out.text;
                finish(b, partial == null || partial.isEmpty() ? null : partial, null);
            }
        }
        if (announce) add("sys", "আলাপ বন্ধ করা হয়েছে", false);
        if (announce && mode() == 3) startVote();
        renderChips();
        refresh();
        scrollToEnd();
        save();
    }

    private void clickStop(Bot b) {
        b.web.evaluateJavascript("(function(c){for(var i=0;i<c.stop.length;i++){var e=document.querySelector(c.stop[i]);"
                + "if(e&&e.click){e.click();return 'x';}}return '';})(" + b.cfg + ")", null);
    }

    /** The message was typed but the AI never started answering: press send again. */
    private void verifySend(Bot b, Job j) {
        if (b.job != j) return;
        if (j.out != null && !j.out.text.isEmpty()) return;
        if (!j.probedAfter) {
            j.probedAfter = true;
            probe(b, j, "পাঠানোর কিছুক্ষণ পর", null);
        }
        String js = "(function(c){function q(l){for(var i=0;i<l.length;i++){var e=document.querySelector(l[i]);if(e)return e;}return null;}"
                + JS_ALL
                + "var e=q(c.input);var len=-1;if(e){len=((e.tagName==='TEXTAREA'?e.value:(e.innerText||''))+'').trim().length;}"
                + "return JSON.stringify({len:len,n:all(c.reply).length,busy:!!q(c.stop)});})(" + b.cfg + ")";
        b.web.evaluateJavascript(js, v -> {
            if (b.job != j) return;
            try {
                JSONObject o = new JSONObject(str(v));
                boolean stuck = o.optInt("len") > 0 && !o.optBoolean("busy") && o.optInt("n") <= j.before;
                jlog(j, "যাচাই: বক্সে লেখা=" + o.optInt("len") + " উত্তর-নোড=" + o.optInt("n") + " busy=" + o.optBoolean("busy")
                        + (stuck ? " → আবার সেন্ড চাপছি #" + (j.resends + 1) : ""));
                if (!stuck) return;
                if (j.resends >= 4) {
                    finish(b, null, b.name + "-এ মেসেজ পাঠানো যায়নি (সেন্ড বাটন কাজ করেনি)");
                    return;
                }
                j.resends++;
                if (j.resends >= 2) {
                    nativeEnter(b, j);
                    ui.postDelayed(() -> verifySend(b, j), 4000);
                    return;
                }
                b.web.evaluateJavascript("(function(c){function q(l){for(var i=0;i<l.length;i++){var e=document.querySelector(l[i]);if(e)return e;}return null;}"
                        + "var e=q(c.input);var b=q(c.send);"
                        + "if(b&&!b.disabled&&b.getAttribute('aria-disabled')!=='true'){b.click();return 'clicked';}"
                        + "if(e){e.focus();['keydown','keypress','keyup'].forEach(function(k){e.dispatchEvent(new KeyboardEvent(k,{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));});return 'enter';}"
                        + "return 'none';})(" + b.cfg + ")", null);
                ui.postDelayed(() -> verifySend(b, j), 4000);
            } catch (Exception e) {
                Log.e(TAG, "verify " + b.id, e);
            }
        });
    }

    /** A real (trusted) Enter key press: some pages ignore scripted key events and button clicks. */
    private void nativeEnter(Bot b, Job j) {
        String focus = "(function(c){for(var i=0;i<c.input.length;i++){var e=document.querySelector(c.input[i]);if(e){e.focus();return 'f';}}return 'n';})(" + b.cfg + ")";
        b.web.evaluateJavascript(focus, v -> {
            if (b.job != j) return;
            b.web.requestFocus();
            b.web.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER));
            b.web.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER));
            jlog(j, "আসল Enter কী পাঠানো হয়েছে (resend #" + j.resends + ")");
        });
    }

    // ---------- summary, vote, compare ----------

    private String myName() {
        String me = prefs().getString("my_name", "").trim();
        return me.isEmpty() ? "আমি" : me;
    }

    private String transcript(int max) {
        StringBuilder sb = new StringBuilder();
        for (Msg m : messages) {
            if (m.pending || "sys".equals(m.who)) continue;
            Bot from = bot(m.who);
            sb.append("me".equals(m.who) ? myName() : (from == null ? m.who : from.name))
                    .append(": ").append(m.text).append("\n\n");
        }
        String t = sb.toString().trim();
        if (t.length() > max) t = "…" + t.substring(t.length() - max);
        return t;
    }

    private void enqueueCustom(Bot b, String prompt, String tag, boolean vote) {
        Job j = new Job();
        j.depth = 5;
        j.custom = prompt;
        j.tag = tag;
        j.vote = vote;
        b.queue.add(j);
        pump(b);
    }

    private void summarize() {
        stopDiscussion(false);
        String t = transcript(MAX_PROMPT);
        Bot who = null;
        for (Bot b : bots) if (enabled(b)) { who = b; break; }
        if (t.isEmpty() || who == null) {
            android.widget.Toast.makeText(this, "সারসংক্ষেপ করার মতো কিছু নেই", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        add("sys", who.name + " সবার কথা মিলিয়ে সারসংক্ষেপ লিখছে…", false);
        enqueueCustom(who, "[Task] Below is a conversation between a person and several AIs. Combine everything into ONE best final answer: "
                + "remove repetition, keep the correct points, and mention real disagreements briefly. Reply in the person's language.\n\n"
                + t, "📝 সারসংক্ষেপ", false);
        refresh();
        scrollToEnd();
        save();
    }

    /** AIs that are switched on and whose page is loaded with a chat box. */
    private List<Bot> participants() {
        List<Bot> out = new ArrayList<>();
        for (Bot b : bots) if (enabled(b) && !(b.polled && !b.ready)) out.add(b);
        return out;
    }

    private int partIndex(Bot b) {
        int i = participants().indexOf(b);
        return i < 0 ? 3 : i;
    }

    private String debateRole(Bot b) {
        int i = partIndex(b);
        return i == 0 ? "FOR the topic (পক্ষে)" : i == 1 ? "AGAINST the topic (বিপক্ষে)" : "NEUTRAL judge (নিরপেক্ষ)";
    }

    private String discussRole(Bot b) {
        int i = partIndex(b);
        return i == 0 ? "Main answerer: give the clearest, most direct answer."
                : i == 1 ? "Verifier: look for mistakes, gaps and missing angles in what the others said, and add what is missing."
                : i == 2 ? "Synthesizer: compare the views, show where they agree and differ, and move toward a conclusion."
                : "Contributor: add a new useful angle.";
    }

    private String roleLabel(Bot b) {
        int i = partIndex(b);
        String m2 = i == 0 ? "প্রধান উত্তরদাতা" : i == 1 ? "যাচাইকারী" : i == 2 ? "সমন্বয়কারী" : "সহযোগী";
        String m3 = i == 0 ? "পক্ষে" : i == 1 ? "বিপক্ষে" : "নিরপেক্ষ বিচারক";
        return "ডিফল্ট ভূমিকা — মোড ১: স্বাধীন উত্তরদাতা · মোড ২: " + m2 + " · মোড ৩: " + m3;
    }

    private void startVote() {
        add("sys", "বিতর্ক শেষ — এখন প্রতিটা AI ভোট দিচ্ছে", false);
        votesFor = 0;
        votesAgainst = 0;
        votesLost = 0;
        votePending = 0;
        for (Bot b : participants()) {
            votePending++;
            enqueueCustom(b, "[Vote] The debate is over. Weighing ALL arguments made, which side is stronger? "
                    + "Write the first line exactly as 'ভোট: পক্ষে' or 'ভোট: বিপক্ষে', then one sentence of reason in the person's language.",
                    null, true);
        }
        refresh();
        scrollToEnd();
    }

    private void voteDone(String text) {
        if (text != null) {
            Matcher m = Pattern.compile("(?i)(?:ভোট|vote)\\s*[:：]\\s*(বিপক্ষে|পক্ষে|against|for)").matcher(text);
            if (m.find()) {
                String v = m.group(1).toLowerCase(Locale.ROOT);
                if (v.equals("বিপক্ষে") || v.equals("against")) votesAgainst++;
                else votesFor++;
            } else votesLost++;
        } else votesLost++;
        if (--votePending <= 0) {
            votePending = 0;
            add("sys", "🗳 ভোটের ফল — পক্ষে: " + votesFor + " · বিপক্ষে: " + votesAgainst
                    + (votesFor == votesAgainst ? " (সমান)" : votesFor > votesAgainst ? " → পক্ষে জিতেছে" : " → বিপক্ষে জিতেছে")
                    + (votesLost > 0 ? " · গণনা হয়নি: " + votesLost : ""), false);
        }
    }

    private void showCompare() {
        int lastMe = -1;
        for (int i = 0; i < messages.size(); i++) if ("me".equals(messages.get(i).who)) lastMe = i;
        if (lastMe < 0) {
            android.widget.Toast.makeText(this, "আগে একটা প্রশ্ন করুন", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        final int base = lastMe;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(8), dp(8), dp(8), dp(8));
        int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.78f);
        final List<Bot> cols = new ArrayList<>();
        final List<TextView> answers = new ArrayList<>();
        final List<TextView> asks = new ArrayList<>();
        final AlertDialog[] dlg = new AlertDialog[1];
        for (Bot b : bots) {
            if (!enabled(b)) continue;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(8), 0, dp(8), 0);
            TextView nm = new TextView(this);
            nm.setText(b.name);
            nm.setTextColor(b.color);
            nm.setTextSize(16);
            nm.setTypeface(Typeface.DEFAULT_BOLD);
            col.addView(nm);
            TextView ask = new TextView(this);
            ask.setTextSize(12);
            ask.setTextColor(MUTED);
            ask.setVisibility(View.GONE);
            col.addView(ask);
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            TextView tv = new TextView(this);
            tv.setTextSize(14.5f);
            tv.setTextIsSelectable(true);
            tv.setPadding(0, dp(6), 0, dp(6));
            sv.addView(tv);
            col.addView(sv, new LinearLayout.LayoutParams(-1, dp(300)));
            LinearLayout line = new LinearLayout(this);
            line.setGravity(Gravity.CENTER_VERTICAL);
            EditText et = new EditText(this);
            et.setHint(b.name + "-কে আলাদা করে বলুন…");
            et.setTextSize(14);
            et.setMaxLines(3);
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            line.addView(et, new LinearLayout.LayoutParams(0, -2, 1));
            TextView go = pill("➤", b.color);
            go.setPadding(0, 0, 0, 0);
            go.setOnClickListener(v -> {
                String t = et.getText().toString().trim();
                if (t.isEmpty()) return;
                if (b.polled && !b.ready) {
                    android.widget.Toast.makeText(this, b.name + "-এর পেজ লোড/লগইন নেই (⚠)", android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                et.setText("");
                ask.setText("আপনি → " + b.name + ": " + t);
                ask.setVisibility(View.VISIBLE);
                sendPrivate(b, t);
            });
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(42), dp(42));
            gp.leftMargin = dp(6);
            line.addView(go, gp);
            col.addView(line);
            TextView best = pill("⭐ এটাই সেরা", b.color);
            best.setOnClickListener(v -> {
                add("sys", "⭐ সেরা উত্তর: " + b.name, false);
                refresh();
                scrollToEnd();
                save();
                if (dlg[0] != null) dlg[0].dismiss();
            });
            LinearLayout.LayoutParams bpp = new LinearLayout.LayoutParams(-1, dp(40));
            bpp.topMargin = dp(6);
            col.addView(best, bpp);
            row.addView(col, new LinearLayout.LayoutParams(w, -2));
            cols.add(b);
            answers.add(tv);
            asks.add(ask);
        }
        if (cols.isEmpty()) {
            android.widget.Toast.makeText(this, "কোনো AI চালু নেই", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.addView(row);
        dlg[0] = new AlertDialog.Builder(this).setTitle("⇄ তুলনা — সোয়াইপ করুন, নিচের বক্স দিয়ে প্রত্যেককে আলাদা বলুন")
                .setView(hs).setNegativeButton("বন্ধ", null).create();
        dlg[0].getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dlg[0].show();
        // let the text boxes take the keyboard
        dlg[0].getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        final Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (dlg[0] == null || !dlg[0].isShowing()) return;
            for (int k = 0; k < cols.size(); k++) {
                Bot b = cols.get(k);
                String ans = null;
                boolean pending = false;
                for (int i = messages.size() - 1; i > base; i--) {
                    Msg m = messages.get(i);
                    if (b.id.equals(m.who)) {
                        pending = m.pending;
                        ans = m.text;
                        if (!m.text.isEmpty() || m.pending) break;
                    }
                }
                String shown = ans == null ? (b.job != null || !b.queue.isEmpty() ? "লিখছে…" : "(এই প্রশ্নের উত্তর নেই)")
                        : (ans.isEmpty() && pending ? "লিখছে…" : ans);
                TextView tv = answers.get(k);
                if (!shown.contentEquals(tv.getText())) tv.setText(shown);
            }
            ui.postDelayed(tick[0], 1000);
        };
        tick[0].run();
    }

    /** A message to one AI only (from the compare window): the others never see it and no group talk starts. */
    private void sendPrivate(Bot b, String text) {
        stopDiscussion(false);
        add("me", "@" + b.alias[0] + " " + text, false);
        enqueueCustom(b, "[Private message from " + myName() + " to you only; the other AIs do not see it. Reply directly in the person's language.]\n" + text,
                null, false);
        refresh();
        scrollToEnd();
        save();
    }

    // ---------- message actions, voice ----------

    private TextView act(String label, View.OnClickListener tap) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(16);
        t.setPadding(dp(8), dp(4), dp(8), dp(4));
        t.setOnClickListener(tap);
        return t;
    }

    private void copyText(String text) {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("AI", text));
        android.widget.Toast.makeText(this, "কপি হয়েছে", android.widget.Toast.LENGTH_SHORT).show();
    }

    private void shareText(String text) {
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(android.content.Intent.EXTRA_TEXT, text);
        startActivity(android.content.Intent.createChooser(i, "শেয়ার"));
    }

    private void speak(String text) {
        if (tts != null && tts.isSpeaking()) {
            tts.stop();
            return;
        }
        ttsPending = text;
        if (tts == null) {
            tts = new android.speech.tts.TextToSpeech(this, st -> {
                if (st == android.speech.tts.TextToSpeech.SUCCESS && ttsPending != null) speakNow(ttsPending);
            });
        } else {
            speakNow(text);
        }
    }

    private void speakNow(String text) {
        boolean bn = false;
        for (int i = 0; i < text.length() && !bn; i++) bn = text.charAt(i) >= 0x0980 && text.charAt(i) <= 0x09FF;
        int r = tts.setLanguage(bn ? new Locale("bn", "BD") : Locale.getDefault());
        if (r == android.speech.tts.TextToSpeech.LANG_MISSING_DATA || r == android.speech.tts.TextToSpeech.LANG_NOT_SUPPORTED) {
            android.widget.Toast.makeText(this, "এই ভাষার ভয়েস ফোনে নেই", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        tts.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "ai");
    }

    /** Ask the same AI the last question again. */
    private void retry(Msg m) {
        Bot b = bot(m.who);
        if (b == null) return;
        String q = null;
        for (int i = messages.indexOf(m); i >= 0; i--) {
            if ("me".equals(messages.get(i).who)) { q = messages.get(i).text; break; }
        }
        if (q == null) return;
        enqueueCustom(b, q, null, false);
        refresh();
        scrollToEnd();
    }

    private void startVoice() {
        android.content.Intent i = new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "bn-BD");
        i.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "বলুন…");
        try {
            startActivityForResult(i, REQ_VOICE);
        } catch (Exception e) {
            android.widget.Toast.makeText(this, "ভয়েস ইনপুট এই ফোনে চালু নেই", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VOICE && res == RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) {
                String cur = input.getText().toString();
                input.append((cur.isEmpty() || cur.endsWith(" ") ? "" : " ") + r.get(0));
                input.requestFocus();
                input.setSelection(input.getText().length());
            }
        }
    }

    private void pickPreset(EditText dir) {
        final String[] names = {"শিক্ষক", "সমালোচক", "গবেষক", "সংক্ষিপ্ত", "অনুবাদক", "শয়তানের উকিল", "খালি করুন"};
        final String[] texts = {
                "তুমি একজন ধৈর্যশীল শিক্ষক। সহজ ভাষায় ধাপে ধাপে বুঝিয়ে বলবে, দরকারে উদাহরণ দেবে।",
                "তুমি একজন কড়া সমালোচক। অন্যদের উত্তরের ভুল ও দুর্বলতা খুঁজে বের করে যুক্তি দিয়ে দেখাবে।",
                "তুমি একজন গবেষক। তথ্যের উৎস ও অনিশ্চয়তা উল্লেখ করে যাচাই করা তথ্য দেবে।",
                "সবসময় সর্বোচ্চ ৩ বাক্যে সংক্ষেপে উত্তর দেবে।",
                "তুমি অনুবাদক। মেসেজ বাংলা হলে ইংরেজিতে, ইংরেজি হলে বাংলায় অনুবাদ করবে।",
                "তুমি শয়তানের উকিল। সবার মতের বিপক্ষে যুক্তি দিয়ে বিকল্প দৃষ্টিকোণ তুলে ধরবে।",
                ""};
        new AlertDialog.Builder(this).setTitle("রোল প্রিসেট").setItems(names, (d, w) -> dir.setText(texts[w])).show();
    }

    // ---------- templates, history, search, export ----------

    private JSONArray jsonPref(String key) {
        try {
            return new JSONArray(prefs().getString(key, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void showTemplates() {
        JSONArray a = jsonPref("templates");
        List<String> items = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) items.add(a.optString(i));
        items.add("➕ নতুন টেমপ্লেট যোগ করুন");
        items.add("🗑 টেমপ্লেট মুছুন");
        new AlertDialog.Builder(this).setTitle("প্রম্পট টেমপ্লেট").setItems(items.toArray(new String[0]), (d, w) -> {
            if (w < a.length()) {
                input.append(a.optString(w));
                input.requestFocus();
                input.setSelection(input.getText().length());
            } else if (w == a.length()) addTemplate();
            else deleteTemplate();
        }).show();
    }

    private void addTemplate() {
        EditText e = new EditText(this);
        e.setHint("প্রম্পটটা লিখুন");
        e.setMinLines(3);
        e.setGravity(Gravity.TOP);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        LinearLayout box = form();
        box.addView(e);
        new AlertDialog.Builder(this).setTitle("নতুন টেমপ্লেট").setView(box)
                .setPositiveButton("সেভ", (d, w) -> {
                    String t = e.getText().toString().trim();
                    if (t.isEmpty()) return;
                    JSONArray a = jsonPref("templates");
                    a.put(t);
                    prefs().edit().putString("templates", a.toString()).apply();
                }).setNegativeButton("থাক", null).show();
    }

    private void deleteTemplate() {
        JSONArray a = jsonPref("templates");
        if (a.length() == 0) return;
        String[] items = new String[a.length()];
        for (int i = 0; i < items.length; i++) items[i] = a.optString(i);
        new AlertDialog.Builder(this).setTitle("কোনটা মুছবেন?").setItems(items, (d, w) -> {
            JSONArray cur = jsonPref("templates");
            cur.remove(w);
            prefs().edit().putString("templates", cur.toString()).apply();
        }).show();
    }

    private void archiveCurrent() {
        String title = null;
        for (Msg m : messages) if ("me".equals(m.who)) { title = m.text; break; }
        if (title == null) return;
        String t = title.replace("\n", " ");
        if (t.length() > 40) t = t.substring(0, 40) + "…";
        try {
            JSONArray a = jsonPref("archive");
            JSONArray out = new JSONArray();
            for (int i = Math.max(0, a.length() - 29); i < a.length(); i++) out.put(a.get(i));
            out.put(new JSONObject().put("t", System.currentTimeMillis()).put("title", t).put("x", transcript(60000)));
            prefs().edit().putString("archive", out.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private void showArchiveList() {
        JSONArray a = jsonPref("archive");
        if (a.length() == 0) {
            android.widget.Toast.makeText(this, "কোনো পুরনো চ্যাট নেই", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        String[] items = new String[a.length()];
        for (int i = 0; i < items.length; i++) {
            JSONObject o = a.optJSONObject(items.length - 1 - i);
            items[i] = o == null ? "?" : new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(new Date(o.optLong("t")))
                    + " · " + o.optString("title");
        }
        new AlertDialog.Builder(this).setTitle("🗂 পুরনো চ্যাট").setItems(items, (d, w) -> showArchive(items.length - 1 - w)).show();
    }

    private void showArchive(int k) {
        JSONArray a = jsonPref("archive");
        JSONObject o = a.optJSONObject(k);
        if (o == null) return;
        final String text = o.optString("x");
        new AlertDialog.Builder(this).setTitle(o.optString("title")).setMessage(text)
                .setPositiveButton("কপি", (d, w) -> copyText(text))
                .setNeutralButton("মুছুন", (d, w) -> {
                    JSONArray cur = jsonPref("archive");
                    cur.remove(k);
                    prefs().edit().putString("archive", cur.toString()).apply();
                })
                .setNegativeButton("বন্ধ", null).show();
    }

    private void showSearch() {
        EditText q = new EditText(this);
        q.setHint("যা খুঁজবেন");
        q.setSingleLine(true);
        LinearLayout box = form();
        box.addView(q);
        new AlertDialog.Builder(this).setTitle("সার্চ").setView(box)
                .setPositiveButton("খুঁজুন", (d, w) -> runSearch(q.getText().toString().trim()))
                .setNegativeButton("থাক", null).show();
    }

    private String snippet(String text, String ql) {
        String flat = text.replace("\n", " ");
        int i = flat.toLowerCase(Locale.getDefault()).indexOf(ql);
        if (i < 0) i = 0;
        int st = Math.max(0, i - 20), en = Math.min(flat.length(), i + ql.length() + 50);
        return (st > 0 ? "…" : "") + flat.substring(st, en) + (en < flat.length() ? "…" : "");
    }

    private void runSearch(String query) {
        if (query.isEmpty()) return;
        String ql = query.toLowerCase(Locale.getDefault());
        List<String> labels = new ArrayList<>();
        List<Integer> msgIdx = new ArrayList<>(), archIdx = new ArrayList<>();
        for (int i = 0; i < messages.size(); i++) {
            Msg m = messages.get(i);
            if ("sys".equals(m.who) || !m.text.toLowerCase(Locale.getDefault()).contains(ql)) continue;
            Bot from = bot(m.who);
            labels.add("এই চ্যাট · " + ("me".equals(m.who) ? myName() : from == null ? m.who : from.name) + ": " + snippet(m.text, ql));
            msgIdx.add(i);
            archIdx.add(-1);
        }
        JSONArray a = jsonPref("archive");
        for (int k = a.length() - 1; k >= 0; k--) {
            JSONObject o = a.optJSONObject(k);
            if (o == null || !o.optString("x").toLowerCase(Locale.getDefault()).contains(ql)) continue;
            labels.add("🗂 " + o.optString("title") + " · " + snippet(o.optString("x"), ql));
            msgIdx.add(-1);
            archIdx.add(k);
        }
        if (labels.isEmpty()) {
            android.widget.Toast.makeText(this, "কিছু পাওয়া যায়নি", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle(labels.size() + "টা ফল").setItems(labels.toArray(new String[0]), (d, w) -> {
            if (msgIdx.get(w) >= 0) list.setSelection(msgIdx.get(w));
            else showArchive(archIdx.get(w));
        }).show();
    }

    private void showReport() {
        new AlertDialog.Builder(this).setTitle("📊 কোন মোডের রিপোর্ট?")
                .setItems(new String[]{"সব মোড", "মোড ১ · সবাই উত্তর", "মোড ২ · আলাপ", "মোড ৩ · বিতর্ক"}, (d, w) -> {
                    String r = buildReport(w == 0 ? -1 : w);
                    if (r == null) {
                        android.widget.Toast.makeText(this, "এই মোডে কোনো প্রম্পট নেই", android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    new AlertDialog.Builder(this).setTitle("রিপোর্ট").setMessage(r)
                            .setPositiveButton("কপি", (d2, w2) -> copyText(r))
                            .setNeutralButton("শেয়ার", (d2, w2) -> shareText(r))
                            .setNegativeButton("বন্ধ", null).show();
                }).show();
    }

    /** For each mode: what the person asked and what every AI answered. only = -1 for all modes. */
    private String buildReport(int only) {
        SimpleDateFormat df = new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault());
        String[] modeName = {"আগের চ্যাট (মোড অজানা)", "মোড ১ · সবাই উত্তর", "মোড ২ · আলাপ", "মোড ৩ · বিতর্ক"};
        int[] prompts = new int[4];
        int[][] ans = new int[4][bots.size()];
        int cur = -1;
        for (Msg m : messages) {
            if (m.pending) continue;
            int md = Math.max(0, Math.min(3, m.mode));
            if ("me".equals(m.who)) {
                cur = md;
                prompts[cur]++;
            } else if (!"sys".equals(m.who) && cur >= 0) {
                int bi = bots.indexOf(bot(m.who));
                if (bi >= 0) ans[cur][bi]++;
            }
        }
        StringBuilder head = new StringBuilder();
        int total = 0;
        for (int k = 0; k < 4; k++) {
            if (prompts[k] == 0 || (only != -1 && only != k)) continue;
            total += prompts[k];
            head.append(modeName[k]).append(": ").append(prompts[k]).append("টা প্রম্পট");
            for (int i = 0; i < bots.size(); i++) if (ans[k][i] > 0) head.append(" · ").append(bots.get(i).name).append(" ").append(ans[k][i]);
            head.append("\n");
        }
        if (total == 0) return null;
        StringBuilder body = new StringBuilder();
        boolean on = false;
        int n = 0;
        long since = Long.MAX_VALUE;
        for (Msg m : messages) {
            if (m.pending) continue;
            int md = Math.max(0, Math.min(3, m.mode));
            if ("me".equals(m.who)) {
                on = only == -1 || only == md;
                if (!on) continue;
                if (m.t < since) since = m.t;
                body.append("\n━━ ").append(++n).append(". ").append(modeName[md]).append(" · ").append(df.format(new Date(m.t))).append(" ━━\n");
                body.append("প্রম্পট (").append(myName()).append("): ").append(m.text).append("\n");
            } else if (on) {
                if ("sys".equals(m.who)) {
                    body.append("ℹ ").append(m.text).append("\n");
                } else {
                    Bot from = bot(m.who);
                    body.append("\n• ").append(from == null ? m.who : from.name).append(":\n").append(m.text).append("\n");
                }
            }
        }
        StringBuilder env = new StringBuilder();
        env.append("অ্যাপ সংস্করণ: ").append(BUILD).append("\nডিভাইস: Android ").append(android.os.Build.VERSION.RELEASE)
                .append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(") · ").append(android.os.Build.MODEL).append("\n");
        for (Bot b : bots) {
            if (b.web != null) {
                env.append("WebView: ").append(b.web.getSettings().getUserAgentString()).append("\n");
                break;
            }
        }
        env.append("AI অবস্থা: ");
        for (Bot b : bots) {
            env.append(b.name).append(!enabled(b) ? " বন্ধ" : !b.polled ? " যাচাই হয়নি" : b.ready ? " ready" : " NOT-ready (চ্যাট বক্স নেই)").append(" · ");
        }
        env.append("\n");
        StringBuilder dg = new StringBuilder();
        JSONArray da = jsonPref("diag");
        for (int i = 0; i < da.length(); i++) {
            JSONObject o = da.optJSONObject(i);
            if (o == null || o.optLong("t") < since - 60000) continue;
            if (only != -1 && o.optInt("m") != only) continue;
            boolean ok = o.optBoolean("ok");
            dg.append("\n").append(ok ? "✅ " : "❌ ").append(o.optString("n")).append(" · মোড ").append(o.optInt("m")).append(" · ")
                    .append(df.format(new Date(o.optLong("t")))).append(" · ").append(o.optString("o")).append("\n");
            if (!ok) dg.append(o.optString("l"));
        }
        for (Bot b : bots) {
            if (b.job != null) dg.append("\n⏳ ").append(b.name).append(" · এখনো চলছে\n").append(b.job.log);
        }
        return "📊 " + prefs().getString("group_name", "AI গ্রুপ") + " — রিপোর্ট (" + df.format(new Date()) + ")\n\n" + env + "\n" + head + body
                + "\n\n══ 🔧 ডায়াগনস্টিক (কোন AI কেন আসেনি) ══" + dg;
    }

    private void exportChat() {
        String t = transcript(Integer.MAX_VALUE - 10);
        if (t.isEmpty()) {
            android.widget.Toast.makeText(this, "এক্সপোর্ট করার মতো কিছু নেই", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        shareText(prefs().getString("group_name", "AI গ্রুপ") + "\n\n" + t);
    }

    // ---------- settings ----------

    private void showMenu(TextView title) {
        List<String> items = new ArrayList<>();
        for (Bot b : bots) items.add((enabled(b) ? "● " : "○ ") + b.name + " — নির্দেশনা, লগইন");
        items.add("👤 আমার নাম, গ্রুপের নাম ও গ্রুপের নিয়ম");
        items.add("🆕 নতুন চ্যাট (সব AI নতুন করে শুরু)");
        items.add("🧹 মেসেজ মুছুন");
        items.add("📌 প্রম্পট টেমপ্লেট");
        items.add("🔍 সার্চ (এই চ্যাট ও পুরনো চ্যাট)");
        items.add("🗂 পুরনো চ্যাট");
        items.add("📄 চ্যাট এক্সপোর্ট (টেক্সট)");
        items.add("📊 রিপোর্ট (মোড অনুযায়ী প্রম্পট ও উত্তর)");
        items.add("✖ গ্রুপ বন্ধ করুন");
        final int n = bots.size();
        new AlertDialog.Builder(this).setItems(items.toArray(new String[0]), (d, w) -> {
            if (w < n) { showBotSettings(bots.get(w)); return; }
            switch (w - n) {
                case 0: showGroupSettings(title); break;
                case 1: newChat(); break;
                case 2: confirmClear(); break;
                case 3: showTemplates(); break;
                case 4: showSearch(); break;
                case 5: showArchiveList(); break;
                case 6: exportChat(); break;
                case 7: showReport(); break;
                default: finishAndRemoveTask();
            }
        }).show();
    }

    private void showBotSettings(Bot b) {
        LinearLayout box = form();
        CheckBox on = new CheckBox(this);
        on.setText("চালু (গ্রুপে উত্তর দেবে)");
        on.setChecked(enabled(b));
        box.addView(on);
        EditText dir = new EditText(this);
        dir.setHint("কাস্টম নির্দেশনা, যেমন: তুমি একজন কড়া শিক্ষক, সংক্ষেপে বাংলায় উত্তর দেবে");
        dir.setMinLines(3);
        dir.setGravity(Gravity.TOP);
        dir.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        dir.setText(prefs().getString("dir_" + b.id, ""));
        box.addView(dir);
        TextView preset = new TextView(this);
        preset.setText("🎭 রোল প্রিসেট বেছে নিন");
        preset.setTextSize(14);
        preset.setTextColor(0xFF3B6FE0);
        preset.setPadding(0, dp(8), 0, dp(8));
        preset.setOnClickListener(v -> pickPreset(dir));
        box.addView(preset);
        TextView help = new TextView(this);
        help.setText("এই নির্দেশনা প্রতিটা মেসেজের সাথে " + b.name + "-কে পাঠানো হয়, তাই বদলালে পরের মেসেজ থেকেই কাজ করবে। মোড অনুযায়ী ভূমিকা নিজে থেকেই বসে।");
        help.setTextSize(12.5f);
        box.addView(help);
        TextView roleInfo = new TextView(this);
        roleInfo.setText(roleLabel(b));
        roleInfo.setTextSize(12.5f);
        roleInfo.setPadding(0, dp(6), 0, 0);
        box.addView(roleInfo);
        new AlertDialog.Builder(this).setTitle(b.name).setView(box)
                .setPositiveButton("সেভ", (d, w) -> {
                    String nd = dir.getText().toString().trim();
                    boolean changed = !nd.equals(prefs().getString("dir_" + b.id, ""));
                    prefs().edit().putBoolean("on_" + b.id, on.isChecked()).putString("dir_" + b.id, nd).apply();
                    if (on.isChecked()) ensureWeb(b);
                    renderChips();
                    updateStatus();
                })
                .setNeutralButton("পেজ খুলুন (লগইন)", (d, w) -> showPage(b))
                .setNegativeButton("থাক", null).show();
    }

    private void showGroupSettings(TextView title) {
        LinearLayout box = form();
        EditText me = new EditText(this);
        me.setHint("আপনার নাম");
        me.setSingleLine(true);
        me.setText(prefs().getString("my_name", ""));
        box.addView(me);
        EditText name = new EditText(this);
        name.setHint("গ্রুপের নাম");
        name.setSingleLine(true);
        name.setText(prefs().getString("group_name", "AI গ্রুপ"));
        box.addView(name);
        EditText rules = new EditText(this);
        rules.setHint("সব AI-এর জন্য নিয়ম, যেমন: একে অন্যের ভুল ধরিয়ে দাও");
        rules.setMinLines(3);
        rules.setGravity(Gravity.TOP);
        rules.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        rules.setText(prefs().getString("group_direction", ""));
        box.addView(rules);
        new AlertDialog.Builder(this).setTitle("গ্রুপ").setView(box)
                .setPositiveButton("সেভ", (d, w) -> {
                    String r = rules.getText().toString().trim();
                    boolean changed = !r.equals(prefs().getString("group_direction", ""));
                    String n = name.getText().toString().trim();
                    prefs().edit().putString("my_name", me.getText().toString().trim())
                            .putString("group_name", n.isEmpty() ? "AI গ্রুপ" : n)
                            .putString("group_direction", r).apply();
                    title.setText(prefs().getString("group_name", "AI গ্রুপ"));
                })
                .setNegativeButton("থাক", null).show();
    }

    /** The AI starts a fresh chat on its site next time, with the instructions in front again. */
    private void resetBot(Bot b) {
        prefs().edit().putBoolean("primed_" + b.id, false).putLong("seen_" + b.id, lastMessageTime())
                .putString("url_" + b.id, b.home).apply();
        if (b.job == null && b.web != null) b.web.loadUrl(b.home);
    }

    private void newChat() {
        archiveCurrent();
        messages.clear();
        for (Bot b : bots) resetBot(b);
        add("sys", "নতুন চ্যাট শুরু — প্রতিটা AI এখন থেকে নতুন করে শুরু করবে", false);
        refresh();
        scrollToEnd();
        save();
    }

    private void confirmClear() {
        new AlertDialog.Builder(this).setTitle("সব মেসেজ মুছবেন?")
                .setPositiveButton("মুছুন", (d, w) -> {
                    archiveCurrent();
                    messages.clear();
                    for (Bot b : bots) resetBot(b);
                    refresh();
                    save();
                })
                .setNegativeButton("থাক", null).show();
    }

    private void showPage(Bot b) {
        shown = b;
        fromRoom = roomUi != null && roomUi.getVisibility() == View.VISIBLE;
        if (roomUi != null) roomUi.setVisibility(View.GONE);
        ensureWeb(b);
        b.web.bringToFront();
        chatUi.setVisibility(View.GONE);
        pageTitle.setText(b.name + " — নিজস্ব পেজ (শেষে «গ্রুপে ফিরুন»)");
        pageBar.setVisibility(View.VISIBLE);
        pageBar.post(() -> webLayer.setPadding(0, pageBar.getHeight(), 0, 0));
    }

    private void hidePage() {
        if (shown != null) rememberUrl(shown);
        shown = null;
        pageBar.setVisibility(View.GONE);
        webLayer.setPadding(0, 0, 0, 0);
        chatUi.setVisibility(View.VISIBLE);
        chatUi.bringToFront();
        if (fromRoom) {
            fromRoom = false;
            roomUi.setVisibility(View.VISIBLE);
            roomUi.bringToFront();
        }
        pageBar.bringToFront();
        try {
            CookieManager.getInstance().flush();
        } catch (Throwable ignored) {
        }
    }

    // ---------- আড্ডা রুম ----------

    private LinearLayout buildRoom() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackgroundColor(BG);
        r.setClickable(true);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(10), dp(6), dp(8));
        TextView back = pill("← গ্রুপ", 0xFF33353B);
        back.setOnClickListener(v -> closeRoom());
        header.addView(back, new LinearLayout.LayoutParams(-2, dp(38)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(12), 0, 0, 0);
        TextView title = new TextView(this);
        title.setText("🗣 AI আড্ডা রুম");
        title.setTextColor(TEXT);
        title.setTextSize(18);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        names.addView(title);
        roomStatus = new TextView(this);
        roomStatus.setTextColor(MUTED);
        roomStatus.setTextSize(12);
        roomStatus.setSingleLine(true);
        names.addView(roomStatus);
        header.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        TextView clear = pill("🗑", 0xFF33353B);
        clear.setPadding(0, 0, 0, 0);
        clear.setOnClickListener(v -> new android.app.AlertDialog.Builder(GroupChatActivity.this)
                .setMessage("আড্ডা রুমের সব মেসেজ মুছে ফেলবেন? (চলমান আড্ডা বন্ধ হবে)")
                .setPositiveButton("মুছুন", (d, w) -> {
                    stopRoom(null, false);
                    room.clear();
                    saveRoom();
                    refresh();
                })
                .setNegativeButton("থাক", null).show());
        header.addView(clear, new LinearLayout.LayoutParams(dp(44), dp(38)));
        r.addView(header);

        FrameLayout body = new FrameLayout(this);
        roomList = new ListView(this);
        roomList.setDivider(null);
        roomList.setSelector(android.R.color.transparent);
        roomList.setPadding(dp(10), dp(4), dp(10), dp(8));
        roomList.setClipToPadding(false);
        roomAdapter = new Adapter(room, true);
        roomList.setAdapter(roomAdapter);
        TextView empty = new TextView(this);
        empty.setText("এখানে AI-রা নিজেদের মধ্যে কথা বলে।\n\nএকটা বিষয় লিখে ▶ চাপুন। একজন বলবে, পরের জন তার জবাব দেবে — "
                + "আপনি ⏹ না চাপা পর্যন্ত চলতেই থাকবে। চলার মাঝে আপনিও লিখে ঢুকে পড়তে পারেন।\n\n"
                + "অন্তত ২টা AI চালু ও লগইন করা থাকতে হবে।");
        empty.setTextColor(MUTED);
        empty.setTextSize(14);
        empty.setGravity(Gravity.CENTER);
        empty.setLineSpacing(0, 1.15f);
        empty.setPadding(dp(24), 0, dp(24), 0);
        body.addView(empty);
        body.addView(roomList);
        roomList.setEmptyView(empty);
        r.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(SURFACE);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        roomInput = new EditText(this);
        roomInput.setHint("আলোচনার বিষয় বা আপনার কথা…");
        roomInput.setHintTextColor(MUTED);
        roomInput.setTextColor(TEXT);
        roomInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        roomInput.setMaxLines(5);
        roomInput.setTextSize(15.5f);
        roomInput.setBackground(round(0xFF26272B, dp(22)));
        roomInput.setPadding(dp(16), dp(10), dp(16), dp(10));
        bar.addView(roomInput, new LinearLayout.LayoutParams(0, -2, 1));
        roomStopBtn = pill("⏹ বন্ধ", 0xFFD64545);
        roomStopBtn.setPadding(dp(12), 0, dp(12), 0);
        roomStopBtn.setOnClickListener(v -> stopRoom("আড্ডা বন্ধ করা হয়েছে", true));
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-2, dp(44));
        xp.leftMargin = dp(8);
        bar.addView(roomStopBtn, xp);
        roomSendBtn = pill("▶ শুরু", 0xFF2E7D6B);
        roomSendBtn.setPadding(dp(16), 0, dp(16), 0);
        roomSendBtn.setOnClickListener(v -> roomSend());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, dp(44));
        sp.leftMargin = dp(8);
        bar.addView(roomSendBtn, sp);
        r.addView(bar);
        return r;
    }

    private void openRoom() {
        roomUi.setVisibility(View.VISIBLE);
        roomUi.bringToFront();
        pageBar.bringToFront();
        updateRoomUi();
        roomScroll();
    }

    private void closeRoom() {
        roomUi.setVisibility(View.GONE);
    }

    private void roomScroll() {
        if (roomList != null && !room.isEmpty()) roomList.post(() -> roomList.setSelection(room.size() - 1));
    }

    private void updateRoomUi() {
        if (roomStatus == null) return;
        StringBuilder busy = new StringBuilder();
        for (Bot b : bots) {
            Job j = b.job;
            if (j != null && j.room) busy.append(busy.length() == 0 ? "" : ", ").append(b.name);
        }
        roomStatus.setText(roomRunning
                ? "আড্ডা চলছে" + (busy.length() > 0 ? " · " + busy + " লিখছে…" : " · পরের জনের অপেক্ষা…")
                : "থামানো আছে · বিষয় লিখে ▶ চাপুন");
        roomStopBtn.setVisibility(roomRunning ? View.VISIBLE : View.GONE);
        roomSendBtn.setText(roomRunning ? "পাঠান" : "▶ শুরু");
    }

    private void roomSend() {
        String text = roomInput.getText().toString().trim();
        if (text.isEmpty()) return;
        roomInput.setText("");
        addRoom("me", text, false);
        if (!roomRunning) {
            roomTopic = text;
            startRoom();
        }
        refresh();
        roomScroll();
        saveRoom();
    }

    private void startRoom() {
        if (participants().size() < 2) {
            addRoom("sys", "আড্ডার জন্য অন্তত ২টা AI চালু ও লগইন করা থাকতে হবে (⚙ → «পেজ খুলুন»)", false);
            return;
        }
        stopDiscussion(false);
        for (Bot b : bots) b.failed = false;
        roomRunning = true;
        roomId++;
        roomTurn = 0;
        updateRoomUi();
        renderChips();
        roomNext(roomId);
    }

    private void stopRoom(String note, boolean announce) {
        roomRunning = false;
        roomId++;
        for (Bot b : bots) {
            for (java.util.Iterator<Job> it = b.queue.iterator(); it.hasNext(); ) if (it.next().room) it.remove();
            Job j = b.job;
            if (j != null && j.room) {
                clickStop(b);
                String partial = j.out == null ? "" : j.out.text;
                finish(b, partial == null || partial.isEmpty() ? null : partial, null);
            }
        }
        if (note != null) addRoom("sys", note, false);
        updateRoomUi();
        renderChips();
        refresh();
        roomScroll();
        saveRoom();
    }

    /** One turn: the next AI (never the one who just spoke) reads the room and answers. Repeats until stopped. */
    private void roomNext(final int id) {
        if (!roomRunning || id != roomId) return;
        List<Bot> ps = new ArrayList<>();
        for (Bot b : participants()) if (!b.failed) ps.add(b);
        if (ps.size() < 2) {
            stopRoom("আড্ডা থেমে গেছে — ২টা সচল AI পাওয়া যায়নি (কারও পেজে সমস্যা হয়েছে)", false);
            return;
        }
        String lastWho = null;
        for (int i = room.size() - 1; i >= 0; i--) {
            Msg m = room.get(i);
            if (!m.pending && !"sys".equals(m.who)) {
                lastWho = m.who;
                break;
            }
        }
        Bot pick = null;
        for (int k = 0; k < ps.size(); k++) {
            Bot c = ps.get((roomTurn + k) % ps.size());
            if (!c.id.equals(lastWho)) {
                pick = c;
                roomTurn = roomTurn + k + 1;
                break;
            }
        }
        if (pick == null) pick = ps.get(0);
        final Bot speaker = pick;
        if (speaker.job != null || !speaker.queue.isEmpty()) {   // still busy with something else: try again shortly
            ui.postDelayed(() -> roomNext(id), 2000);
            return;
        }
        Job j = new Job();
        j.depth = 6;
        j.room = true;
        j.custom = roomPrompt(speaker, ps);
        j.onDone = () -> {
            if (roomRunning && id == roomId) ui.postDelayed(() -> roomNext(id), TURN_PAUSE_MS);
        };
        speaker.queue.add(j);
        pump(speaker);
        updateRoomUi();
    }

    private String roomPrompt(Bot b, List<Bot> ps) {
        StringBuilder names = new StringBuilder();
        for (Bot o : ps) if (o != b) names.append(names.length() == 0 ? "" : ", ").append(o.name);
        StringBuilder r = new StringBuilder();
        r.append("[Instructions for ").append(b.name).append("] You are ").append(b.name).append(" in a live chat room with ")
                .append(names).append(" (other AIs) and ").append(myName()).append(" (the person watching). Topic: ").append(roomTopic)
                .append("\nKeep the conversation going: respond directly to what the others said last (agree, disagree, correct them or add one NEW point) in at most 4 sentences. ")
                .append("Never repeat earlier points, never end the conversation, never say goodbye, never ask for a new topic, no name in front, no @mentions. ")
                .append("If the person wrote something, answer that first. Reply in the language the person writes in. Your part: ")
                .append(discussRole(b));
        String g = prefs().getString("group_direction", "").trim();
        if (!g.isEmpty()) r.append("\nGroup rules: ").append(g);
        String d = prefs().getString("dir_" + b.id, "").trim();
        if (!d.isEmpty()) r.append("\nYour own instructions: ").append(d);
        StringBuilder t = new StringBuilder();
        int from = Math.max(0, room.size() - 14);
        for (int i = from; i < room.size(); i++) {
            Msg m = room.get(i);
            if (m.pending || "sys".equals(m.who) || m.text == null || m.text.isEmpty()) continue;
            Bot f = bot(m.who);
            String x = m.text.length() > 900 ? m.text.substring(0, 900) + "…" : m.text;
            t.append("me".equals(m.who) ? myName() : (f == null ? m.who : f.name)).append(": ").append(x).append("\n\n");
        }
        String body = t.toString().trim();
        if (body.length() > MAX_PROMPT) body = "…" + body.substring(body.length() - MAX_PROMPT);
        return r + "\n\n---\n\n" + (body.isEmpty() ? roomTopic : body) + "\n\n---\nNow write only your reply.";
    }

    private Msg addRoom(String who, String text, boolean pending) {
        Msg m = new Msg();
        long last = 0;
        for (Msg x : room) if (!x.pending) last = Math.max(last, x.t);
        m.t = Math.max(System.currentTimeMillis(), last + 1);
        m.who = who;
        m.text = text;
        m.pending = pending;
        room.add(m);
        while (room.size() > MAX_MESSAGES) room.remove(0);
        return m;
    }

    private void loadRoom() {
        room.clear();
        try {
            JSONArray a = new JSONArray(prefs().getString("room_messages", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Msg m = new Msg();
                m.t = o.getLong("t");
                m.who = o.getString("w");
                m.text = o.getString("x");
                room.add(m);
            }
        } catch (Exception e) {
            room.clear();
        }
    }

    private void saveRoom() {
        try {
            JSONArray a = new JSONArray();
            for (Msg m : room) {
                if (m.pending) continue;
                a.put(new JSONObject().put("t", m.t).put("w", m.who).put("x", m.text));
            }
            prefs().edit().putString("room_messages", a.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    // ---------- web pages ----------

    /** Same settings as the web clones (SiteActivity), where claude.ai / Google sign-in already works. */
    private void configure(WebView w) {
        WebSettings st = w.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setDatabaseEnabled(true);
        st.setLoadWithOverviewMode(true);
        st.setUseWideViewPort(true);
        st.setMediaPlaybackRequiresUserGesture(false);
        st.setSupportZoom(false);
        st.setAllowFileAccess(false);
        // "Continue with Google" opens a sign-in popup; without these the login is refused
        st.setSupportMultipleWindows(true);
        st.setJavaScriptCanOpenWindowsAutomatically(true);
        st.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        if (android.os.Build.VERSION.SDK_INT >= 23) st.setOffscreenPreRaster(true);
        // present as normal Chrome (Google sign-in refuses the "wv" marker)
        st.setUserAgentString(WebSettings.getDefaultUserAgent(this)
                .replace("; wv", "")
                .replaceAll(" Version/\\d+\\.\\d+", ""));
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(w, true);
    }

    private WebViewClient makeClient() {
        return new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                super.onPageStarted(view, url, icon);
                view.evaluateJavascript("try{Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';},configurable:true});"
                        + "Object.defineProperty(document,'hidden',{get:function(){return false;},configurable:true});"
                        + "document.hasFocus=function(){return true;};}catch(e){}", null);
            }

            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail d) {
                if (view == popup) {
                    closePopup();
                    return true;
                }
                for (Bot b : bots) {
                    if (b.web != view) continue;
                    final Job j = b.job;
                    jlog(j, "WebView রেন্ডারার বন্ধ হয়ে গেছে (crash=" + d.didCrash() + ") — পেজ নতুন করে খুলছি");
                    webLayer.removeView(view);
                    try {
                        view.destroy();
                    } catch (Throwable ignored) {
                    }
                    b.web = null;
                    b.ready = false;
                    b.polled = false;
                    ensureWeb(b);
                    if (shown == b) b.web.bringToFront();
                    if (j != null) {
                        j.attempts = 0;
                        j.polls = 0;
                        j.retype = 0;
                        if (j.out != null) j.out.text = "";
                        ui.postDelayed(() -> { if (b.job == j) trySend(b); }, 8000);
                    }
                    return true;
                }
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest req) {
                android.net.Uri uri = req.getUrl();
                String scheme = uri.getScheme() == null ? "" : uri.getScheme();
                if (scheme.equals("http") || scheme.equals("https")) return false;
                try {
                    startActivity(scheme.equals("intent")
                            ? android.content.Intent.parseUri(uri.toString(), android.content.Intent.URI_INTENT_SCHEME)
                            : new android.content.Intent(android.content.Intent.ACTION_VIEW, uri));
                } catch (Throwable t) {
                    Log.e(TAG, "link not opened: " + uri, t);
                }
                return true;
            }
        };
    }

    private WebView makeWeb() {
        WebView w = new WebView(this);
        configure(w);
        w.setWebViewClient(makeClient());
        w.setWebChromeClient(new WebChromeClient() {
            // popups / sign-in windows (Google, Apple) — shown over the page, like in the web clones
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message msg) {
                closePopup();
                WebView pw = new WebView(GroupChatActivity.this);
                configure(pw);
                pw.setBackgroundColor(Color.WHITE);
                pw.setWebViewClient(makeClient());
                pw.setWebChromeClient(new WebChromeClient() {
                    @Override
                    public void onCloseWindow(WebView window) {
                        closePopup();
                    }
                });
                popup = pw;
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);
                lp.topMargin = pageBar.getVisibility() == View.VISIBLE ? pageBar.getHeight() : 0;
                root.addView(pw, lp);
                if (shown == null) {
                    // a hidden page asked for a window (e.g. a link in an answer): show it with the bar
                    chatUi.setVisibility(View.GONE);
                    pageTitle.setText("পপআপ — শেষ হলে «গ্রুপে ফিরুন»");
                    pageBar.setVisibility(View.VISIBLE);
                    pageBar.post(() -> {
                        FrameLayout.LayoutParams p2 = (FrameLayout.LayoutParams) pw.getLayoutParams();
                        p2.topMargin = pageBar.getHeight();
                        pw.setLayoutParams(p2);
                    });
                }
                pageBar.bringToFront();
                WebView.WebViewTransport t = (WebView.WebViewTransport) msg.obj;
                t.setWebView(pw);
                msg.sendToTarget();
                return true;
            }

            @Override
            public void onCloseWindow(WebView window) {
                if (window == popup) closePopup();
            }
        });
        return w;
    }

    private void closePopup() {
        if (popup == null) return;
        WebView p = popup;
        popup = null;
        root.removeView(p);
        p.destroy();
        try {
            CookieManager.getInstance().flush();
        } catch (Throwable ignored) {
        }
        if (shown == null) hidePage();
    }

    private void rememberUrl(Bot b) {
        String u = b.web == null ? null : b.web.getUrl();
        if (u != null && u.startsWith("http")) prefs().edit().putString("url_" + b.id, u).apply();
    }

    // ---------- storage ----------

    private SharedPreferences prefs() {
        return getSharedPreferences("ai_group", MODE_PRIVATE);
    }

    private boolean enabled(Bot b) {
        return prefs().getBoolean("on_" + b.id, b.defOn);
    }

    private Bot bot(String id) {
        for (Bot b : bots) if (b.id.equals(id)) return b;
        return null;
    }

    private Msg add(String who, String text, boolean pending) {
        Msg m = new Msg();
        m.t = Math.max(System.currentTimeMillis(), lastMessageTime() + 1);
        m.who = who;
        m.text = text;
        m.mode = mode();
        m.pending = pending;
        messages.add(m);
        while (messages.size() > MAX_MESSAGES) messages.remove(0);
        return m;
    }

    private long lastMessageTime() {
        long t = 0;
        for (Msg m : messages) if (!m.pending) t = Math.max(t, m.t);
        return t;
    }

    private void load() {
        messages.clear();
        try {
            JSONArray a = new JSONArray(prefs().getString("messages", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Msg m = new Msg();
                m.t = o.getLong("t");
                m.who = o.getString("w");
                m.text = o.getString("x");
                m.mode = o.optInt("m", 0);
                messages.add(m);
            }
        } catch (Exception e) {
            messages.clear();
        }
    }

    private void save() {
        try {
            JSONArray a = new JSONArray();
            for (Msg m : messages) {
                if (m.pending) continue;
                a.put(new JSONObject().put("t", m.t).put("w", m.who).put("x", m.text).put("m", m.mode));
            }
            prefs().edit().putString("messages", a.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    // ---------- helpers ----------

    private static String str(String jsValue) {
        try {
            Object o = new JSONTokener(jsValue).nextValue();
            return o == null || o == JSONObject.NULL ? "" : String.valueOf(o);
        } catch (Exception e) {
            return "";
        }
    }

    private LinearLayout form() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        return box;
    }

    private TextView pill(String text, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), 0, dp(14), 0);
        t.setBackground(round(color, dp(20)));
        return t;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }
}
