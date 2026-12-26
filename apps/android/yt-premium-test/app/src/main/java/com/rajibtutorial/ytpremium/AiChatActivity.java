package com.rajibtutorial.ytpremium;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.ActivityNotFoundException;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.speech.RecognizerIntent;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.graphics.Matrix;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One native chat page for every AI (ChatGPT, Gemini, Claude): whichever AI is chosen in the settings answers here,
 * drawn like the Claude app. The AI's own web page works hidden underneath; this page reads it block by block
 * (words with their styling, code, tables, pictures, files) so nothing is lost, and sends what you type back into it.
 */
public class AiChatActivity extends Activity {

    // Claude-app look
    private static int BG, SURFACE, BUBBLE, TEXT, MUTED, LINK, EDGE;          // set by applyColours()
    private static final int ACCENT = 0xFFD97757, CODE_BG = 0xFF1B1B1A, CODE_HEAD = 0xFF2B2B29;
    private boolean light;

    private static final Handler UI = new Handler(Looper.getMainLooper());

    private ChatGptWeb ai;
    private FrameLayout webLayer, popupLayer, stage;
    private LinearLayout screen, list;
    private ScrollView scroll;
    private EditText input;
    private TextView title, sub, sendBtn, modelChip;
    private FrameLayout drawer;
    private SharedPreferences main;
    private String id, scanJs, drawn = "";
    private boolean pageMode, sending, released, sentOnce, hasTurns;
    private long lastChange;
    private final List<String> sigs = new ArrayList<>();           // what each drawn turn looked like: only changed turns are redrawn
    private LinearLayout footer, welcomeBox;
    private LinearLayout typing;
    private ImageView fab;
    private ObjectAnimator pulse;
    private boolean busy;                                    // the AI is writing right now (its own stop button is on the page)
    private long lastBusyCheck;
    private static final class Att {                          // one file waiting to be sent
        byte[] data;
        String name, mime;
        android.graphics.Bitmap thumb;
    }
    private final List<Att> atts = new ArrayList<>();
    private LinearLayout attRow;
    private HorizontalScrollView attScroll;
    private static File shot;                                 // the photo the camera is writing
    private TextView doing;                                   // "writing… 12s"
    private TextView steps;                                   // opened by tapping that line
    private boolean stepsOpen;
    private long workStart;
    private float fs = 1f;                                   // text size
    private static final int REQ_FILE = 71, REQ_VOICE = 72, REQ_CAMERA = 73, REQ_CAMERA_PERM = 74, REQ_TALK = 75, REQ_MIC_PERM = 76;
    private String limitJs;
    private long lastLimitCheck, limitShownAt, lastSwitch;
    private String handoffTo = "";
    private String pendingHandoff;                           // the summary waiting for the next AI's page to be ready
    private long handoffAt;
    private TextView banner;
    private Runnable bannerAction;
    private final Map<String, Object[]> pictures = new HashMap<>();   // url -> {bytes, mime}

    private final AiFiles.Host host = new AiFiles.Host() {
        @Override public void toChat(String text) { copy(text); }
        @Override public void sendFile(Uri file, String mime) { }
        @Override public void note(String text) { toast(text); }
        @Override public void beforeSend() { }
        @Override public void close() { finish(); }
    };

    /** a counter that the page itself raises on every change: asking for it is cheap, so it is checked often */
    private static final String WATCH = "(function(){if(!window.__rfObs){window.__rfV=0;try{window.__rfObs=new MutationObserver(function(){window.__rfV++});"
            + "window.__rfObs.observe(document.documentElement,{childList:true,subtree:true,characterData:true});}catch(e){window.__rfObs=1;}}return ''+window.__rfV;})()";

    private String lastVer = "";
    private long lastFull, lastHeader;
    private boolean scanning;
    private View pending;                                    // the message just sent, shown at once before the page has it
    private String pendingText = "";
    private long pendingAt;
    private final List<JSONObject> prev = new ArrayList<>();
    private JSONArray cur = new JSONArray();

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (released) return;
            long now = System.currentTimeMillis();
            if (!pageMode) watch(now);
            if (pending != null && now - pendingAt > 20000) dropPending();
            if (!pageMode && now - lastBusyCheck > 500) { lastBusyCheck = now; checkBusy(); }
            if (!pageMode && now - lastLimitCheck > 2500) { lastLimitCheck = now; checkLimit(); }
            if (pendingHandoff != null) tryHandoff(now);
            if (now - lastHeader > 1000) { lastHeader = now; header(); if (!pageMode && !viaApi()) noteChat(); }
            if (!pageMode && now - lastAsk > 1200) { lastAsk = now; checkAsk(); }
            thinking();
            UI.postDelayed(this, 200);
        }
    };

    // ---------- questions and permission requests from the AI's page ----------

    private LinearLayout askCard;
    private String askJs, askShown = "";
    private long lastAsk;

    private void checkAsk() {
        ChatGptWeb.Site s = viaApi() ? null : ai.site(id);
        if (s == null || s.web == null) { showAsk(""); return; }
        if (askJs == null) {
            try (java.io.InputStream in = getAssets().open("ai_ask.js")) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
                askJs = o.toString("UTF-8").trim();
            } catch (Exception e) { return; }
        }
        final String asked = id;
        s.web.evaluateJavascript(askJs + "(-1,'')", v -> { if (!released && asked.equals(id) && askCard != null) showAsk(AiFiles.str(v)); });
    }

    private void showAsk(String json) {
        if (json == null || "null".equals(json)) json = "";
        if (json.equals(askShown)) return;
        askShown = json;
        askCard.removeAllViews();
        askCard.setVisibility(View.GONE);
        try {
            if (json.isEmpty()) return;
            JSONObject a = new JSONObject(json);
            JSONArray opts = a.getJSONArray("o");
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            android.graphics.drawable.GradientDrawable back = Ui.round(this, SURFACE, 18);
            back.setStroke(dp(1), ACCENT);
            col.setBackground(back);
            col.setPadding(dp(6), dp(6), dp(6), dp(6));
            if (!a.optString("q").isEmpty()) col.addView(ClaudeUi.row(this, a.optString("q"), TEXT, 14.5f));
            for (int i = 0; i < opts.length(); i++) {
                final int pick = i;
                final String label = opts.getJSONObject(i).getString("t");
                TextView t = ClaudeUi.row(this, (opts.getJSONObject(i).optBoolean("on") ? "✓  " : "") + label, TEXT, 15);
                t.setBackground(Ui.round(this, BUBBLE, 12));
                t.setOnClickListener(v -> answerAsk(pick, label));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
                p.topMargin = dp(6);
                col.addView(t, p);
            }
            TextView page = ClaudeUi.row(this, "আসল পেজে দেখুন / নিজে লিখুন  ›", MUTED, 13.5f);
            page.setOnClickListener(v -> pageMode());
            col.addView(page);
            final int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.42f);
            ScrollView sv = new ScrollView(this) {
                @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST)); }
            };
            sv.addView(col);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(dp(10), dp(4), dp(10), 0);
            askCard.addView(sv, lp);
            askCard.setVisibility(View.VISIBLE);
        } catch (Exception ignored) { }
    }

    /** only your tap presses anything on the page */
    private void answerAsk(int pick, String label) {
        ChatGptWeb.Site s = ai.site(id);
        if (s == null || s.web == null || askJs == null) return;
        s.web.evaluateJavascript(askJs + "(" + pick + "," + JSONObject.quote(label) + ")", v -> {
            if (!"ok".equals(AiFiles.str(v))) toast("পেজ বদলে গেছে, আবার দেখুন");
            askShown = "?";
            UI.postDelayed(this::checkAsk, 400);
        });
    }

    private void watch(final long now) {
        if (scanning) return;
        if (viaApi()) {
            if (now - lastFull > 600) { lastFull = now; scan(); }
            return;
        }
        ChatGptWeb.Site s = ai.site(id);
        if (s == null || s.web == null) return;
        final String asked = id;
        s.web.evaluateJavascript(WATCH, v -> {
            if (released || !asked.equals(id)) return;
            String ver = AiFiles.str(v);
            if (!ver.equals(lastVer) || System.currentTimeMillis() - lastFull > 2500) {
                lastVer = ver;
                lastFull = System.currentTimeMillis();
                scan();
            }
        });
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        applyColours();
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        main = getSharedPreferences("ytp", MODE_PRIVATE);
        id = AiProvider.id(main);                                  // the AI chosen in the settings
        scanJs = asset("ai_scan.js");
        limitJs = asset("ai_limit.js");
        fs = main.getFloat("chat_fs", 1f);

        ChatFonts.load(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);
        ai = AiChatHost.get(this);                                // the pages live on between visits
        AiChatHost.ctx.setBaseContext(this);
        webLayer = AiChatHost.web;
        popupLayer = AiChatHost.popup;
        AiChatHost.detach(webLayer);
        AiChatHost.detach(popupLayer);
        AiChatHost.owned = true;                                 // the pages move here from under the keyboard
        root.addView(webLayer, new FrameLayout.LayoutParams(-1, -1));      // the AI pages, hidden under the chat
        screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(BG);
        root.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        root.addView(popupLayer, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        buildHeader();
        stage = new FrameLayout(this);
        screen.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(8), dp(16), dp(20));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(list, new ViewGroup.LayoutParams(-1, -2));
        stage.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        footer = new LinearLayout(this);                           // always the last row: the "writing…" sign
        typing = new LinearLayout(this);
        typing.setGravity(Gravity.CENTER_VERTICAL);
        typing.addView(new DotsView(this, true), new LinearLayout.LayoutParams(dp(30), dp(20)));
        TextView writing = doing = new TextView(this);
        writing.setText("লিখছে…");
        writing.setTextColor(MUTED);
        writing.setTextSize(15);
        writing.setTypeface(ChatFonts.sans);
        writing.setPadding(dp(10), 0, 0, 0);
        typing.addView(writing);
        typing.setPadding(0, dp(14), 0, dp(4));
        typing.setVisibility(View.GONE);
        steps = new TextView(this);
        steps.setTextColor(MUTED);
        steps.setTextSize(13.5f);
        steps.setTypeface(ChatFonts.sans);
        steps.setBackground(Ui.round(this, BUBBLE, 12));
        steps.setPadding(dp(14), dp(10), dp(14), dp(10));
        steps.setVisibility(View.GONE);
        typing.setOnClickListener(v -> { stepsOpen = !stepsOpen; thinking(); });
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.addView(typing);
        footer.addView(steps, new LinearLayout.LayoutParams(-1, -2));
        list.addView(footer, new LinearLayout.LayoutParams(-1, -2));
        welcomeBox = new LinearLayout(this);
        stage.addView(welcomeBox, new FrameLayout.LayoutParams(-1, -1));
        fab = ClaudeUi.button(this, "12,5 12,19;6,13 12,19 18,13", TEXT, null);
        fab.setBackground(Ui.round(this, BUBBLE, 22));
        fab.setElevation(dp(4));
        fab.setVisibility(View.GONE);
        fab.setOnClickListener(v -> scroll.smoothScrollTo(0, list.getHeight()));
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        fp.bottomMargin = dp(10);
        stage.addView(fab, fp);
        scroll.getViewTreeObserver().addOnScrollChangedListener(() -> {
            if (fab != null) fab.setVisibility(hasTurns && !atEnd(160) ? View.VISIBLE : View.GONE);
        });
        banner = new TextView(this);
        banner.setTypeface(ChatFonts.sans);
        banner.setTextColor(0xFFFFE9DF);
        banner.setTextSize(14);
        banner.setBackground(Ui.round(this, 0xFF5A3A2E, 14));
        banner.setPadding(dp(14), dp(10), dp(14), dp(10));
        banner.setVisibility(View.GONE);
        banner.setOnClickListener(v -> {
            Runnable a = bannerAction;
            banner.setVisibility(View.GONE);
            bannerAction = null;
            if (a != null) a.run();
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.setMargins(dp(12), dp(4), dp(12), dp(4));
        screen.addView(banner, bp);
        buildComposer();

        List<String> open = rotation();                          // the AIs chosen for switching stay open in the background
        if (!open.contains(id)) open.add(id);
        for (String[] a : AiProvider.list())                      // so do the other logins of this same AI that were used before
            if (main.getBoolean("chat_used_" + a[0], false) && AiProvider.base(a[0]).equals(AiProvider.base(id)) && !open.contains(a[0])) open.add(a[0]);
        main.edit().putBoolean("chat_used_" + id, true).apply();
        ai.start(open);
        welcome();
        UI.post(poll);
    }

    // ---------- pieces of the screen ----------

    /** 0 = like the phone, 1 = light, 2 = dark */
    private void applyColours() {
        int choice = getSharedPreferences("ytp", MODE_PRIVATE).getInt("chat_theme", 0);
        boolean night = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        light = choice == 1 || choice == 0 && !night;
        BG = light ? 0xFFFAF9F5 : 0xFF1A1A1A;
        SURFACE = light ? 0xFFFFFFFF : 0xFF212121;
        BUBBLE = light ? 0xFFF0EEE6 : 0xFF2C2C2C;
        TEXT = light ? 0xFF1F1E1D : 0xFFF0EEE6;
        MUTED = light ? 0xFF73726C : 0xFF9C9A92;
        LINK = light ? 0xFF2462A8 : 0xFF7FB4E8;
        EDGE = light ? 0xFFDEDCD1 : 0xFF3A3A3A;
        Md.light = ClaudeUi.light = light;
        int flags = 0;                                          // dark status bar icons on the light page
        if (light && android.os.Build.VERSION.SDK_INT >= 23) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (light && android.os.Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    private void themeMenu() {
        final int now = main.getInt("chat_theme", 0);
        String[] names = {"ফোনের মতো", "লাইট", "ডার্ক"};
        names[now >= 0 && now < 3 ? now : 0] += "   ✓";
        ClaudeUi.sheet(this, "থিম", names, (d, w) -> { main.edit().putInt("chat_theme", w).apply(); recreate(); });
    }

    private void buildHeader() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(BG);
        bar.setPadding(dp(4), 0, dp(4), 0);
        ImageView back = ClaudeUi.button(this, ClaudeUi.MENU, TEXT, v -> openDrawer());
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(52)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        mid.setOnClickListener(v -> chooseAi());
        title = new TextView(this);
        title.setTextColor(TEXT);
        title.setTextSize(17);
        title.setTypeface(ChatFonts.sans);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub = new TextView(this);
        sub.setTypeface(ChatFonts.sans);
        sub.setTextColor(MUTED);
        sub.setTextSize(12);
        mid.addView(title);
        mid.addView(sub);
        bar.addView(mid, new LinearLayout.LayoutParams(0, dp(52), 1f));
        TextView vid = new TextView(this);                       // the video built by GitHub Actions
        vid.setText("▶ ভিডিও");
        vid.setTextColor(TEXT);
        vid.setTextSize(13);
        vid.setGravity(Gravity.CENTER);
        vid.setPadding(dp(10), 0, dp(10), 0);
        vid.setBackground(Ui.round(this, BUBBLE, 18));
        vid.setOnClickListener(v -> startActivity(new Intent(this, VideoActivity.class)));
        bar.addView(vid, new LinearLayout.LayoutParams(-2, dp(34)));
        bar.addView(ClaudeUi.button(this, ClaudeUi.EDIT, TEXT, v -> newChat()), new LinearLayout.LayoutParams(dp(44), dp(52)));
        bar.addView(ClaudeUi.button(this, ClaudeUi.MORE, TEXT, v -> menu()), new LinearLayout.LayoutParams(dp(36), dp(52)));
        screen.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        View line = new View(this);
        line.setBackgroundColor(BG);
        screen.addView(line, new LinearLayout.LayoutParams(-1, 1));
        header();
    }

    private void header() {
        String name = AiProvider.name(main);
        for (String[] a : AiProvider.ALL) if (a[0].equals(id)) name = a[1];
        title.setText(name + " ▾");
        if (modelChip != null) modelChip.setText(name + " ▾");
        boolean viaApi = id.equals("gemini") && !GeminiApi.key(this).isEmpty();
        boolean ready = viaApi || ai != null && ai.isReady(id);
        sub.setText(isLimited(id) ? "⚠ লিমিট শেষ" : ready ? "● সংযুক্ত" : "○ লগইন লাগতে পারে: ⋮ → আসল পেজ");
        sub.setVisibility(ready && !isLimited(id) ? View.GONE : View.VISIBLE);
        sub.setTextColor(isLimited(id) ? 0xFFE8A06A : ready ? 0xFF7BC47F : MUTED);
    }

    private void buildComposer() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(BG);
        outer.setPadding(dp(10), dp(4), dp(10), dp(10));
        attScroll = new HorizontalScrollView(this);
        attScroll.setHorizontalScrollBarEnabled(false);
        attRow = new LinearLayout(this);
        attRow.setPadding(dp(4), 0, dp(4), dp(6));
        attScroll.addView(attRow);
        attScroll.setVisibility(View.GONE);
        outer.addView(attScroll, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable pill = Ui.round(this, SURFACE, 30);
        pill.setStroke(dp(1), EDGE);
        card.setBackground(pill);
        card.setPadding(dp(8), dp(6), dp(8), dp(8));
        input = new EditText(this);
        input.setHint("কিছু জিজ্ঞাসা করুন…");
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setTextSize(17);
        input.setTypeface(ChatFonts.sans);
        input.setMaxLines(6);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setBackground(null);
        input.setPadding(dp(10), dp(10), dp(10), dp(10));
        card.addView(input, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView plus = ClaudeUi.button(this, ClaudeUi.PLUS, TEXT, v -> pickAttachment());
        plus.setBackground(Ui.round(this, BUBBLE, 22));
        row.addView(plus, new LinearLayout.LayoutParams(dp(40), dp(40)));
        modelChip = new TextView(this);
        modelChip.setTextColor(TEXT);
        modelChip.setTextSize(14.5f);
        modelChip.setTypeface(ChatFonts.sans);
        modelChip.setSingleLine(true);
        modelChip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        modelChip.setGravity(Gravity.CENTER);
        modelChip.setBackground(Ui.round(this, BUBBLE, 22));
        modelChip.setPadding(dp(12), 0, dp(12), 0);
        modelChip.setOnClickListener(v -> chooseAi());
        FrameLayout room = new FrameLayout(this);
        room.addView(modelChip, new FrameLayout.LayoutParams(-2, dp(40), Gravity.START));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        cp.leftMargin = cp.rightMargin = dp(6);
        row.addView(room, cp);
        wave = ClaudeUi.button(this, "4,10 4,14;8,7 8,17;12,4 12,20;16,8 16,16;20,10 20,14", TEXT, v -> toggleTalk());
        wave.setContentDescription("ভয়েস কথা");
        wave.setBackground(Ui.round(this, BUBBLE, 22));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(dp(40), dp(40));
        wp.rightMargin = dp(6);
        row.addView(wave, wp);
        ImageView mic = ClaudeUi.button(this, ClaudeUi.MIC, TEXT, v -> listen());
        mic.setBackground(Ui.round(this, BUBBLE, 22));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(40), dp(40));
        mp.rightMargin = dp(6);
        row.addView(mic, mp);
        sendBtn = new TextView(this);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setOnClickListener(v -> { if (busy) stop(); else send(); });
        row.addView(sendBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { updateSendBtn(); }
        });
        outer.addView(card, new LinearLayout.LayoutParams(-1, -2));
        askCard = new LinearLayout(this);                        // the AI's questions and permission requests
        askCard.setOrientation(LinearLayout.VERTICAL);
        askCard.setVisibility(View.GONE);
        screen.addView(askCard, new LinearLayout.LayoutParams(-1, -2));
        screen.addView(outer, new LinearLayout.LayoutParams(-1, -2));
        header();                                                // puts the AI's name on the button
        updateSendBtn();
    }

    /** ↑ send, ■ stop (while the AI is writing) */
    private void updateSendBtn() {
        boolean empty = input.getText().toString().trim().isEmpty() && atts.isEmpty();
        android.graphics.drawable.LayerDrawable bg = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                Ui.round(this, busy || !empty ? ACCENT : light ? 0xFFCFCCC2 : 0xFF55544F, 22), ClaudeUi.icon(busy ? ClaudeUi.STOP : ClaudeUi.UP, Color.WHITE)});
        bg.setLayerInset(1, dp(10), dp(10), dp(10), dp(10));
        sendBtn.setBackground(bg);
    }

    private void checkBusy() {
        if (viaApi()) { setBusy(sending); return; }
        ChatGptWeb.Site s = ai.site(id);
        JSONArray a = s == null || s.web == null ? null : s.cfg.optJSONArray("stop");
        if (a == null || a.length() == 0) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length(); i++) sb.append(i > 0 ? "," : "").append(a.optString(i));
        final String asked = id;
        s.web.evaluateJavascript("!!document.querySelector(" + JSONObject.quote(sb.toString()) + ")", v -> {
            if (!released && asked.equals(id)) setBusy("true".equals(v));
        });
    }

    private void setBusy(boolean b) {
        if (busy == b) return;
        busy = b;
        updateSendBtn();
        if (!b) lastChange = 0;
    }

    private void stop() {
        ChatGptWeb.Site s = ai.site(id);
        if (s != null) ai.clickStop(s);
        toast("থামানো হচ্ছে");
    }

    // ---------- attach, voice ----------

    private void pickAttachment() {
        ClaudeUi.sheet(this, "যোগ করুন", new String[]{"📷  ক্যামেরা", "🖼  ছবি", "📎  ফাইল"}, (d, w) -> {
            if (w == 0) openCamera();
            else pick(w == 1 ? "image/*" : "*/*");
        });
    }

    private void pick(String type) {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, REQ_FILE); } catch (ActivityNotFoundException e) { toast("ফাইল বাছার অ্যাপ নেই"); }
    }

    private void openCamera() {
        if (android.os.Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_CAMERA_PERM);
            return;
        }
        try {
            File dir = new File(getCacheDir(), "aicam");
            dir.mkdirs();
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) f.delete();
            shot = new File(dir, "photo_" + System.currentTimeMillis() + ".jpg");
            Uri u = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", shot);
            Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT, u)
                    .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(ClipData.newRawUri("photo", u));
            startActivityForResult(i, REQ_CAMERA);
        } catch (Exception e) { toast("ক্যামেরা খোলা গেল না"); }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_MIC_PERM) {
            if (results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) siteTalk();
            else toast("মাইকের অনুমতি দেওয়া হয়নি");
            return;
        }
        if (req != REQ_CAMERA_PERM) return;
        if (results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) openCamera();
        else toast("ক্যামেরার অনুমতি দেওয়া হয়নি");
    }

    /** the camera's photo, made smaller and turned the right way up */
    private void takePhoto(final File f) {
        new Thread(() -> {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                o.inSampleSize = 1;
                while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 2200) o.inSampleSize *= 2;
                o.inJustDecodeBounds = false;
                android.graphics.Bitmap bmp = BitmapFactory.decodeFile(f.getPath(), o);
                int turn = new android.media.ExifInterface(f.getPath()).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                int deg = turn == 6 ? 90 : turn == 3 ? 180 : turn == 8 ? 270 : 0;
                if (deg != 0) {
                    Matrix m = new Matrix();
                    m.postRotate(deg);
                    bmp = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                }
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, bo);
                final Att a = new Att();
                a.data = bo.toByteArray();
                a.name = f.getName();
                a.mime = "image/jpeg";
                a.thumb = thumbOf(a.data);
                f.delete();
                UI.post(() -> addAttachment(a));
            } catch (Exception e) { UI.post(() -> toast("ছবি পাওয়া যায়নি")); }
        }).start();
    }

    private static android.graphics.Bitmap thumbOf(byte[] data) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth <= 0) return null;
        o.inSampleSize = Math.max(1, Math.min(o.outWidth, o.outHeight) / 160);
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o);
    }

    private void addAttachment(Att a) {
        if (released) return;
        if (atts.size() >= 10) { toast("একবারে ১০টার বেশি নয়"); return; }
        atts.add(a);
        drawAttachments();
    }

    /** small previews above the text box; tap ✕ to take one out */
    private void drawAttachments() {
        attRow.removeAllViews();
        for (final Att a : atts) {
            FrameLayout f = new FrameLayout(this);
            if (a.thumb != null) {
                ImageView im = new ImageView(this);
                im.setImageBitmap(a.thumb);
                im.setScaleType(ImageView.ScaleType.CENTER_CROP);
                im.setBackground(Ui.round(this, BUBBLE, 12));
                im.setClipToOutline(true);
                f.addView(im, new FrameLayout.LayoutParams(dp(72), dp(72)));
            } else {
                TextView t = new TextView(this);
                t.setTypeface(ChatFonts.sans);
                t.setText(a.name);
                t.setTextColor(TEXT);
                t.setTextSize(12);
                t.setMaxLines(3);
                t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                t.setBackground(Ui.round(this, BUBBLE, 12));
                t.setPadding(dp(8), dp(6), dp(8), dp(6));
                f.addView(t, new FrameLayout.LayoutParams(dp(110), dp(72)));
            }
            TextView x = new TextView(this);
            x.setText("✕");
            x.setTextColor(Color.WHITE);
            x.setTextSize(11);
            x.setGravity(Gravity.CENTER);
            x.setBackground(Ui.round(this, 0xCC000000, 11));
            x.setOnClickListener(v -> { atts.remove(a); drawAttachments(); });
            FrameLayout.LayoutParams xp = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP | Gravity.END);
            xp.setMargins(0, dp(3), dp(3), 0);
            f.addView(x, xp);
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-2, -2);
            fp.rightMargin = dp(8);
            attRow.addView(f, fp);
        }
        attScroll.setVisibility(atts.isEmpty() ? View.GONE : View.VISIBLE);
        updateSendBtn();
    }

    private void clearAttachment() {
        atts.clear();
        drawAttachments();
    }

    private void listen() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "বলুন…");
        try { startActivityForResult(i, REQ_VOICE); } catch (ActivityNotFoundException e) { toast("ভয়েস টাইপিং এই ফোনে নেই"); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_CAMERA) {
            if (res == RESULT_OK && shot != null && shot.length() > 0) takePhoto(shot);
            return;
        }
        if (req == REQ_TALK) {
            ArrayList<String> r = res == RESULT_OK && data != null ? data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
            if (!talking || r == null || r.isEmpty()) { endTalk(); return; }
            answerBefore = lastAnswer();
            input.setText(r.get(0));
            waitingAnswer = true;
            send();
            return;
        }
        if (res != RESULT_OK || data == null) return;
        if (req == REQ_VOICE) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) {
                String cur = input.getText().toString();
                input.setText(cur.isEmpty() ? r.get(0) : cur + " " + r.get(0));
                input.setSelection(input.length());
            }
        } else if (req == REQ_FILE) {
            final List<Uri> uris = new ArrayList<>();
            if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
            new Thread(() -> { for (Uri u : uris) readFile(u); }).start();
        }
    }

    private void readFile(Uri u) {
        try {
            String name = "file";
            try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
                if (c != null && c.moveToFirst()) { int ix = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (ix >= 0) name = c.getString(ix); }
            }
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                    if (bo.size() > 20 * 1024 * 1024) { UI.post(() -> toast("ফাইল ২০ MB এর বেশি")); return; }
                }
            }
            final Att a = new Att();
            a.name = name;
            a.mime = getContentResolver().getType(u) == null ? "application/octet-stream" : getContentResolver().getType(u);
            a.data = bo.toByteArray();
            if (a.mime.startsWith("image/")) a.thumb = thumbOf(a.data);
            UI.post(() -> addAttachment(a));
        } catch (Exception e) { UI.post(() -> toast("ফাইল পড়া গেল না")); }
    }

    // ---------- limit reached: carry the chat over to another AI / account ----------

    private static final long LIMIT_HOURS = 4;

    private boolean isLimited(String pid) {
        long t = main.getLong("chat_lim_" + pid, 0);
        return t > 0 && System.currentTimeMillis() - t < LIMIT_HOURS * 3600_000L;
    }

    private List<String> rotation() {
        List<String> out = new ArrayList<>();
        String csv = main.getString("chat_rot", "");
        for (String[] a : AiProvider.list()) if (("," + csv + ",").contains("," + a[0] + ",")) out.add(a[0]);
        return out;
    }

    private void checkLimit() {
        if (viaApi()) return;
        ChatGptWeb.Site s = ai.site(id);
        if (s == null || s.web == null) return;
        final String asked = id;
        s.web.evaluateJavascript(limitJs, v -> {
            if (released || !asked.equals(id) || pageMode) return;
            if (v != null && v.contains("y")) onLimit();
        });
    }

    /** this AI says its free limit is over */
    private void onLimit() {
        long now = System.currentTimeMillis();
        if (now - limitShownAt < 60000) return;                  // already dealt with
        limitShownAt = now;
        main.edit().putLong("chat_lim_" + id, now).apply();
        header();
        final String was = nameOf(id);
        showBanner("⚠ " + was + "-এর লিমিট শেষ। লগইন করা অন্য AI খুঁজছি…", null);
        findNext(next -> {
            if (released) return;
            if (next == null) {
                showBanner("⚠ " + was + "-এর লিমিট শেষ। লগইন করা অন্য AI পাওয়া যায়নি। ⋮ → AI বদলে অন্যটায় (বা ২য় অ্যাকাউন্টে) একবার লগইন করুন", null);
            } else if (rotation().size() >= 2) {
                handoff(next, true);
            } else {
                showBanner("⚠ " + was + "-এর লিমিট শেষ। " + nameOf(next) + "-এ (লগইন আছে) কথা চালিয়ে যাবেন? চাপুন", () -> handoff(next, false));
            }
        });
    }

    private boolean isUsable(String c) {
        return (c.equals("gemini") && !GeminiApi.key(this).isEmpty()) || ai.isReady(c);
    }

    /**
     * Who to move to: first the other account of the same AI, then the other AIs. Only those that were used before and are
     * really signed in right now; their pages are opened in the background and given a few seconds to show it.
     */
    private void findNext(final java.util.function.Consumer<String> done) {
        List<String> rot = rotation();
        List<String> pool = new ArrayList<>();
        if (rot.size() >= 2) pool.addAll(rot);
        else for (String[] a : AiProvider.list()) pool.add(a[0]);
        List<String> order = new ArrayList<>();
        String base = AiProvider.base(id);
        for (String c : pool) if (!c.equals(id) && AiProvider.base(c).equals(base)) order.add(c);
        for (String c : pool) if (!c.equals(id) && !order.contains(c)) order.add(c);
        final List<String> cands = new ArrayList<>();
        for (String c : order) if (!isLimited(c) && (rot.contains(c) || main.getBoolean("chat_used_" + c, false))) cands.add(c);
        if (cands.isEmpty()) { done.accept(null); return; }
        ai.start(cands);
        final long t0 = System.currentTimeMillis();
        final Runnable[] r = new Runnable[1];
        r[0] = () -> {
            if (released) return;
            for (String c : cands) if (isUsable(c)) { done.accept(c); return; }
            if (System.currentTimeMillis() - t0 > 12000) { done.accept(null); return; }
            UI.postDelayed(r[0], 700);
        };
        UI.postDelayed(r[0], 1200);
    }

    private void showBanner(String text, Runnable action) {
        banner.setText(text);
        bannerAction = action;
        banner.setVisibility(View.VISIBLE);
    }

    /** moves the talk to another AI: a summary of this chat (and the unanswered question) is sent as its first message */
    private void handoff(String to, boolean auto) {
        String summary = buildHandoff();
        lastSwitch = System.currentTimeMillis();
        switchTo(to);
        handoffTo = to;
        pendingHandoff = summary;
        handoffAt = lastSwitch;
        showBanner((auto ? "🔁 " : "↪ ") + nameOf(to) + "-এ কথা নিয়ে যাচ্ছি…", null);
    }

    private void tryHandoff(long now) {
        if (sending || pageMode) return;
        if (!id.equals(handoffTo)) { pendingHandoff = null; return; }       // the person went somewhere else: never send into the wrong AI
        if (isUsable(id) && now - handoffAt > 1500) {
            String text = pendingHandoff;
            pendingHandoff = null;
            input.setText(text);
            send();
            showBanner("✓ " + nameOf(id) + "-এ পাঠানো হয়েছে", null);
            UI.postDelayed(() -> { if (!released && bannerAction == null) banner.setVisibility(View.GONE); }, 4000);
        } else if (now - handoffAt > 9000) {                      // that AI is not signed in: keep the summary for the person
            input.setText(pendingHandoff);
            pendingHandoff = null;
            showBanner("⚠ " + nameOf(id) + "-এ লগইন নেই। 👁 চেপে লগইন করুন, তারপর ↑ চাপুন (সারাংশ বাক্সে রাখা আছে)", null);
        }
    }

    /** the main points of this chat, as one message another AI can pick up from */
    private String buildHandoff() {
        JSONArray t = cur == null ? new JSONArray() : cur;
        int n = t.length();
        String lastQuestion = "";
        int upTo = n;
        JSONObject last = n > 0 ? t.optJSONObject(n - 1) : null;
        if (last != null && last.optBoolean("me")) { lastQuestion = turnText(last, 1500); upTo = n - 1; }
        StringBuilder tr = new StringBuilder();
        for (int i = Math.max(0, upTo - 10); i < upTo; i++) {
            JSONObject o = t.optJSONObject(i);
            if (o == null) continue;
            String x = turnText(o, 900);
            if (!x.isEmpty()) tr.append(o.optBoolean("me") ? "আমি: " : "AI: ").append(x).append("\n\n");
        }
        String body = tr.toString();
        if (body.length() > 6000) body = "…" + body.substring(body.length() - 6000);
        StringBuilder out = new StringBuilder("আগের একটা AI-র সাথে আমার কথা হচ্ছিল, তার লিমিট শেষ হয়ে গেছে। এখান থেকে চালিয়ে যাও।\n");
        if (!body.trim().isEmpty()) out.append("\nএখন পর্যন্ত কথার মূল অংশ:\n").append(body.trim()).append("\n");
        if (!lastQuestion.isEmpty()) out.append("\nআমার শেষ প্রশ্ন, এর উত্তর দাও: ").append(lastQuestion);
        else out.append("\nএটা মাথায় রেখে আমার পরের প্রশ্নের উত্তর দিও।");
        return out.toString().trim();
    }

    /** one turn as short plain text: words in full, code only by its first lines */
    private String turnText(JSONObject turn, int max) {
        JSONArray b = turn.optJSONArray("b");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; b != null && i < b.length(); i++) {
            JSONObject o = b.optJSONObject(i);
            if (o == null) continue;
            String ty = o.optString("t");
            if (ty.equals("md")) sb.append(o.optString("x")).append("\n");
            else if (ty.equals("code")) {
                String c = o.optString("x");
                sb.append("[কোড ").append(o.optString("lang")).append(": ").append(c.length() > 300 ? c.substring(0, 300) + "…" : c).append("]\n");
            }
        }
        String r = Md.clean(sb.toString());
        return r.length() > max ? r.substring(0, max) + "…" : r;
    }

    private void pickHandoff() {
        final List<String[]> all = AiProvider.list();
        List<String> names = new ArrayList<>();
        final List<String> ids = new ArrayList<>();
        for (String[] a : all) if (!a[0].equals(id)) { ids.add(a[0]); names.add(a[1] + (isLimited(a[0]) ? "  ⚠" : "")); }
        ClaudeUi.sheet(this, "এই চ্যাট কোথায় নেবেন?", names.toArray(new String[0]), (d, w) -> handoff(ids.get(w), false));
    }

    private void rotationMenu() {
        final List<String[]> all = AiProvider.list();
        final String[] names = new String[all.size()];
        final boolean[] on = new boolean[all.size()];
        List<String> cur0 = rotation();
        for (int i = 0; i < names.length; i++) { names[i] = all.get(i)[1]; on[i] = cur0.contains(all.get(i)[0]); }
        new AlertDialog.Builder(this).setTitle("লিমিট শেষ হলে এগুলোর মধ্যে ঘুরবে")
                .setMultiChoiceItems(names, on, (d, w, c) -> on[w] = c)
                .setPositiveButton("সেভ", (d, w) -> {
                    StringBuilder sb = new StringBuilder();
                    List<String> ids = new ArrayList<>();
                    for (int i = 0; i < on.length; i++) if (on[i]) { sb.append(sb.length() > 0 ? "," : "").append(all.get(i)[0]); ids.add(all.get(i)[0]); }
                    main.edit().putString("chat_rot", sb.toString()).apply();
                    if (!ids.contains(id)) ids.add(id);
                    ai.start(ids);                              // open their pages in the background so that we can tell who is signed in
                    toast(ids.size() >= 3 || sb.indexOf(",") >= 0 ? "অটো সুইচ চালু। না-লগইন AI গুলোতে একবার 👁 দিয়ে লগইন করে রাখুন" : "অন্তত দুটো বাছুন");
                })
                .setNegativeButton("বাতিল", null).show();
    }

    // ---------- the ⋮ menu: old chats, text size, report ----------

    private void menu() {
        ClaudeUi.sheet(this, null, new String[]{"🕘  পুরনো চ্যাট", "↪  অন্য AI-তে নিয়ে যাও", "🔁  অটো সুইচ (লিমিট শেষ হলে)", "🏠  হোম স্ক্রিনে শর্টকাট", "🔠  লেখার সাইজ", "🌐  আসল পেজ", "🔧  রিপোর্ট কপি", "🌓  থিম (লাইট / ডার্ক)"}, (d, w) -> {
            if (w == 0) openDrawer();
            else if (w == 1) pickHandoff();
            else if (w == 2) rotationMenu();
            else if (w == 3) pinShortcut();
            else if (w == 4) sizeMenu();
            else if (w == 5) pageMode();
            else if (w == 7) themeMenu();
            else report();
        });
    }

    /** puts an "AI Chat" icon on the home screen (the app's icon menu and the swipe-down panel have it too) */
    private void pinShortcut() {
        try {
            if (!androidx.core.content.pm.ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
                toast("এই লঞ্চারে নেই। অ্যাপ আইকন চেপে ধরলে \"AI Chat\" আসবে, আর উপর থেকে নামানো প্যানেলেও টাইল আছে");
                return;
            }
            Intent open = new Intent(this, AiChatActivity.class).setAction(Intent.ACTION_VIEW);
            androidx.core.content.pm.ShortcutInfoCompat info = new androidx.core.content.pm.ShortcutInfoCompat.Builder(this, "ai_chat_home")
                    .setShortLabel("AI Chat")
                    .setLongLabel("AI Chat")
                    .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(this, R.drawable.ic_shortcut_chat))
                    .setIntent(open)
                    .build();
            androidx.core.content.pm.ShortcutManagerCompat.requestPinShortcut(this, info, null);
        } catch (Throwable e) {
            toast("শর্টকাট বসানো গেল না");
        }
    }

    private void sizeMenu() {
        final float[] v = {0.88f, 1f, 1.15f, 1.3f};
        ClaudeUi.sheet(this, "লেখার সাইজ", new String[]{"ছোট", "স্বাভাবিক", "বড়", "আরও বড়"}, (d, w) -> {
            fs = v[w];
            main.edit().putFloat("chat_fs", fs).apply();
            drawn = "";
            clearTurns();
            welcome();
            lastVer = "";
        });
    }

    // ---------- the side bar: old chats with stars, own names and days ----------

    private final List<String[]> chats = new ArrayList<>();       // {url, title} as the AI's page lists them
    private LinearLayout chatList;
    private String chatQuery = "";

    private JSONObject stored(String key) {
        try { return new JSONObject(main.getString(key + id, "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    /** what you added to a chat here: n = your name for it, s = star, h = hidden, d = when last open */
    private JSONObject meta(String url) {
        JSONObject o = stored("chatmeta_").optJSONObject(url);
        return o == null ? new JSONObject() : o;
    }

    private void setMeta(String url, String key, Object value) {
        try {
            JSONObject all = stored("chatmeta_"), o = all.optJSONObject(url);
            if (o == null) o = new JSONObject();
            o.put(key, value);
            all.put(url, o);
            main.edit().putString("chatmeta_" + id, all.toString()).apply();
        } catch (Exception ignored) { }
    }

    private static boolean isChatUrl(String u) { return u != null && u.matches(".*/(c|chat|app)/[\\w-]{6,}.*"); }

    private static long dayStart(int back) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, 0);
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        c.add(java.util.Calendar.DATE, -back);
        return c.getTimeInMillis();
    }

    private String currentUrl() {
        ChatGptWeb.Site site = ai.site(id);
        String u = site == null || site.web == null ? null : site.web.getUrl();
        return u == null ? "" : u.split("[?#]")[0];
    }

    /** remembers that this chat was open today, for the "today / yesterday" groups */
    private void noteChat() {
        String u = currentUrl();
        if (isChatUrl(u) && meta(u).optLong("d") < System.currentTimeMillis() - 600000) setMeta(u, "d", System.currentTimeMillis());
    }

    private void loadCache() {
        chats.clear();
        try {
            JSONArray a = new JSONArray(main.getString("chats_" + id, "[]"));
            for (int i = 0; i < a.length(); i++) chats.add(new String[]{a.getJSONObject(i).optString("u"), a.getJSONObject(i).optString("t")});
        } catch (Exception ignored) { }
    }

    private void history() {
        final ChatGptWeb.Site site = ai.site(id);
        if (site == null || site.web == null) return;
        final String asked = id;
        String js = "(function(id){var sel={chatgpt:'a[href*=\"/c/\"]',claude:'a[href*=\"/chat/\"]',gemini:'a[href*=\"/app/\"]'}[id];var seen={},o=[];"
                + "document.querySelectorAll(sel).forEach(function(a){var h=a.href.split(/[?#]/)[0],t=(a.innerText||a.textContent||'').trim().split('\\n')[0];"
                + "if(!t||seen[h]||/\\/(chat|app)\\/?$/.test(h))return;seen[h]=1;o.push({u:h,t:t.slice(0,70)});});return JSON.stringify(o.slice(0,60));})('" + AiProvider.base(id) + "')";
        site.web.evaluateJavascript(js, v -> {
            if (released || !asked.equals(id)) return;
            try {
                JSONArray a = new JSONArray(AiFiles.str(v));
                if (a.length() == 0) return;                                  // keep what was saved last time
                List<String[]> old = new ArrayList<>(chats);
                chats.clear();
                java.util.Set<String> have = new java.util.HashSet<>();
                for (int i = 0; i < a.length(); i++) {
                    String u = a.getJSONObject(i).optString("u");
                    chats.add(new String[]{u, Md.clean(a.getJSONObject(i).optString("t"))});
                    have.add(u);
                }
                for (String[] c : old) if (!have.contains(c[0]) && meta(c[0]).optBoolean("s")) chats.add(c);   // starred ones stay
                JSONArray save = new JSONArray();
                for (String[] c : chats) save.put(new JSONObject().put("u", c[0]).put("t", c[1]));
                main.edit().putString("chats_" + id, save.toString()).apply();
                listChats();
            } catch (Exception ignored) { }
        });
    }

    private boolean allChats;

    private void listChats() {
        if (chatList == null) return;
        chatList.removeAllViews();
        List<View> starred = new ArrayList<>(), recents = new ArrayList<>();
        String open = currentUrl(), q = chatQuery.trim().toLowerCase();
        for (final String[] c : chats) {
            JSONObject m = meta(c[0]);
            if (m.optBoolean("h")) continue;
            final String name = m.optString("n").isEmpty() ? c[1] : m.optString("n");
            if (!q.isEmpty() && !name.toLowerCase().contains(q)) continue;
            TextView t = drawerRow(ClaudeUi.CHAT, name);
            if (c[0].equals(open)) t.setBackground(Ui.round(this, light ? 0xFFE8E6DC : 0xFF3D3D3D, 16));
            t.setOnClickListener(x -> openChat(c[0]));
            t.setOnLongClickListener(x -> { chatOptions(c[0], name); return true; });
            (m.optBoolean("s") ? starred : recents).add(t);
        }
        for (View v : starred) chatList.addView(v, drawerLp());
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(ClaudeUi.row(this, "Recents", MUTED, 15), new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView filter = ClaudeUi.button(this, ClaudeUi.FILTER, MUTED, v -> {
            boolean show = searchBox.getVisibility() != View.VISIBLE;
            searchBox.setVisibility(show ? View.VISIBLE : View.GONE);
            if (!show) searchBox.setText("");
            else searchBox.requestFocus();
        });
        filter.setContentDescription("খুঁজুন");
        head.addView(filter, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout.LayoutParams hp = drawerLp();
        hp.topMargin = dp(8);
        chatList.addView(head, hp);
        int shown = allChats || !q.isEmpty() ? recents.size() : Math.min(10, recents.size());
        for (int i = 0; i < shown; i++) chatList.addView(recents.get(i), drawerLp());
        if (shown < recents.size()) {
            TextView all = ClaudeUi.row(this, "View all  ›", MUTED, 15);
            all.setOnClickListener(v -> { allChats = true; listChats(); });
            chatList.addView(all, drawerLp());
        }
        if (starred.isEmpty() && recents.isEmpty())
            chatList.addView(ClaudeUi.row(this, q.isEmpty() ? "তালিকা পাওয়া যায়নি: ⋮ → আসল পেজ থেকে মেনু খুলুন" : "কিছু মেলেনি", MUTED, 14), drawerLp());
    }

    private LinearLayout.LayoutParams drawerLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.leftMargin = p.rightMargin = dp(12);
        return p;
    }

    /** an icon and one line of words, like the rows of the Claude app's side bar */
    private TextView drawerRow(String icon, String words) {
        TextView t = ClaudeUi.row(this, words, TEXT, 16);
        android.graphics.drawable.Drawable d = ClaudeUi.icon(icon, MUTED);
        d.setBounds(0, 0, dp(20), dp(20));
        t.setCompoundDrawables(d, null, null, null);
        t.setCompoundDrawablePadding(dp(18));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    /** the round button at the bottom left: your name's first letter */
    private void accountSheet() {
        ClaudeUi.sheet(this, null, new String[]{"⚙  মেনু", "✏  আপনার নাম", "←  চ্যাট থেকে বের হোন"}, (d, w) -> {
            if (w == 0) { closeDrawer(); menu(); }
            else if (w == 2) finish();
            else {
                final EditText e = new EditText(this);
                e.setSingleLine(true);
                e.setText(main.getString("chat_name", ""));
                new android.app.AlertDialog.Builder(this).setTitle("আপনার নাম").setView(e)
                        .setPositiveButton("সেভ", (x, y) -> { main.edit().putString("chat_name", e.getText().toString().trim()).apply(); closeDrawer(); })
                        .setNegativeButton("বাতিল", null).show();
            }
        });
    }

    private void openChat(String url) {
        ChatGptWeb.Site site = ai.site(id);
        closeDrawer();
        if (site == null || site.web == null) return;
        site.web.loadUrl(url);
        setMeta(url, "d", System.currentTimeMillis());
        drawn = "";
        clearTurns();
        welcome();
        chatMode();
    }

    /** long press on a chat */
    private void chatOptions(final String url, final String name) {
        final boolean star = meta(url).optBoolean("s");
        ClaudeUi.sheet(this, name, new String[]{star ? "☆  তারা সরান" : "★  তারা দিন", "✏  নাম বদলান", "🗑  Delete করতে আসল পেজে যান", "🙈  তালিকা থেকে লুকান"}, (d, w) -> {
            if (w == 0) setMeta(url, "s", !star);
            else if (w == 1) { rename(url, name); return; }
            else if (w == 2) { openChat(url); pageMode(); return; }
            else setMeta(url, "h", true);
            listChats();
        });
    }

    private void rename(final String url, String name) {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(name);
        new android.app.AlertDialog.Builder(this).setTitle("চ্যাটের নাম (শুধু এই ফোনে)").setView(e)
                .setPositiveButton("সেভ", (d, w) -> { setMeta(url, "n", e.getText().toString().trim()); listChats(); })
                .setNegativeButton("বাতিল", null).show();
    }

    private void openSitePage(String url) {
        ChatGptWeb.Site site = ai.site(id);
        closeDrawer();
        if (site == null || site.web == null) return;
        site.web.loadUrl(url);
        pageMode();
    }

    private EditText searchBox;

    private void openDrawer() {
        closeDrawer();
        ((android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(), 0);
        drawer = new FrameLayout(this);
        drawer.setBackgroundColor(0x66000000);
        drawer.setOnClickListener(v -> closeDrawer());
        int width = (int) (getResources().getDisplayMetrics().widthPixels * 0.85f);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable back = new android.graphics.drawable.GradientDrawable();
        back.setColor(light ? 0xFFF5F4ED : 0xFF121212);
        float r = dp(28);
        back.setCornerRadii(new float[]{0, 0, r, r, r, r, 0, 0});
        back.setStroke(dp(1), EDGE);
        panel.setBackground(back);
        panel.setClickable(true);
        searchBox = new EditText(this);
        searchBox.setTypeface(ChatFonts.sans);
        searchBox.setHint("চ্যাট খুঁজুন");
        searchBox.setHintTextColor(MUTED);
        searchBox.setTextColor(TEXT);
        searchBox.setTextSize(15);
        searchBox.setSingleLine(true);
        searchBox.setBackground(Ui.round(this, SURFACE, 14));
        searchBox.setPadding(dp(14), dp(10), dp(14), dp(10));
        searchBox.setVisibility(View.GONE);
        chatQuery = "";
        allChats = false;
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { chatQuery = e.toString(); listChats(); }
        });
        LinearLayout.LayoutParams fl = drawerLp();
        fl.topMargin = dp(10);
        panel.addView(searchBox, fl);
        LinearLayout inside = new LinearLayout(this);
        inside.setOrientation(LinearLayout.VERTICAL);
        inside.setPadding(0, dp(6), 0, dp(6));
        if ("claude".equals(AiProvider.base(id))) {
            TextView projects = drawerRow(ClaudeUi.FOLDER, "Projects"), made = drawerRow(ClaudeUi.SHAPES, "Artifacts");
            projects.setOnClickListener(v -> openSitePage("https://claude.ai/projects"));
            made.setOnClickListener(v -> openSitePage("https://claude.ai/artifacts"));
            inside.addView(projects, drawerLp());
            inside.addView(made, drawerLp());
        }
        chatList = new LinearLayout(this);
        chatList.setOrientation(LinearLayout.VERTICAL);
        inside.addView(chatList);
        ScrollView sv = new ScrollView(this);
        sv.addView(inside);
        panel.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setPadding(dp(18), dp(8), dp(18), dp(14));
        String who = main.getString("chat_name", "");
        TextView me = new TextView(this);
        me.setText(who.isEmpty() ? "☺" : who.substring(0, who.offsetByCodePoints(0, 1)).toUpperCase());
        me.setTextColor(Color.WHITE);
        me.setTextSize(17);
        me.setGravity(Gravity.CENTER);
        me.setTypeface(ChatFonts.sans);
        me.setBackground(Ui.round(this, ACCENT, 25));
        me.setContentDescription("মেনু");
        me.setOnClickListener(v -> accountSheet());
        foot.addView(me, new LinearLayout.LayoutParams(dp(50), dp(50)));
        foot.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        TextView add = new TextView(this);
        add.setText("＋  New chat");
        add.setTextColor(light ? Color.WHITE : 0xFF121212);
        add.setTextSize(16);
        add.setTypeface(ChatFonts.sans);
        add.setGravity(Gravity.CENTER);
        add.setPadding(dp(24), 0, dp(26), 0);
        add.setBackground(Ui.round(this, light ? 0xFF1F1E1D : Color.WHITE, 25));
        add.setOnClickListener(v -> { closeDrawer(); newChat(); });
        foot.addView(add, new LinearLayout.LayoutParams(-2, dp(50)));
        panel.addView(foot, new LinearLayout.LayoutParams(-1, -2));
        drawer.addView(panel, new FrameLayout.LayoutParams(width, -1, Gravity.START));
        ((FrameLayout) screen.getParent()).addView(drawer, new FrameLayout.LayoutParams(-1, -1));
        android.view.animation.DecelerateInterpolator ease = new android.view.animation.DecelerateInterpolator(1.6f);
        drawer.setAlpha(0f);
        drawer.animate().alpha(1f).setDuration(200).start();
        panel.setTranslationX(-width);
        panel.animate().translationX(0).setDuration(240).setInterpolator(ease).start();
        screen.animate().translationX(width).setDuration(240).setInterpolator(ease).start();     // the chat slides aside
        loadCache();
        listChats();
        history();
    }

    private void closeDrawer() {
        final FrameLayout old = drawer;
        drawer = null;
        chatList = null;
        if (old == null) return;
        View panel = old.getChildAt(0);
        panel.animate().translationX(-panel.getWidth()).setDuration(180).start();
        screen.animate().translationX(0).setDuration(180).start();
        old.setClickable(false);
        old.animate().alpha(0f).setDuration(180).withEndAction(() -> { ViewGroup p = (ViewGroup) old.getParent(); if (p != null) p.removeView(old); }).start();
    }

    private void welcome() {
        welcomeBox.removeAllViews();
        ((LinearLayout) welcomeBox).setOrientation(LinearLayout.VERTICAL);
        ((LinearLayout) welcomeBox).setGravity(Gravity.CENTER);
        TextView star = new TextView(this);
        star.setText("✺");
        star.setTextColor(ACCENT);
        star.setTextSize(46);
        star.setGravity(Gravity.CENTER);
        welcomeBox.addView(star, new LinearLayout.LayoutParams(-1, -2));
        TextView hi = new TextView(this);
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        hi.setText(hour >= 5 && hour < 12 ? "সুপ্রভাত" : hour >= 12 && hour < 16 ? "শুভ দুপুর" : hour >= 16 && hour < 18 ? "শুভ বিকাল"
                : hour >= 18 && hour < 22 ? "শুভ সন্ধ্যা" : "শুভ রাত্রি");
        hi.setTextColor(TEXT);
        hi.setTextSize(27);
        hi.setTypeface(ChatFonts.serif);
        hi.setGravity(Gravity.CENTER);
        hi.setPadding(0, dp(8), 0, dp(4));
        welcomeBox.addView(hi, new LinearLayout.LayoutParams(-1, -2));
        hi.setPadding(0, dp(8), 0, dp(20));
        String[][] chips = {{"লেখো", "আমাকে একটা সুন্দর "}, {"আইডিয়া", "আমাকে কিছু আইডিয়া দাও: "}, {"কোড", "আমাকে কোড লিখে দাও: "},
                {"অনুবাদ", "এটা অনুবাদ করো: "}, {"বুঝিয়ে বলো", "সহজ করে বুঝিয়ে বলো: "}};
        LinearLayout line = null;
        for (int i = 0; i < chips.length; i++) {
            final String[] c = chips[i];
            if (i == 0 || i == 3) {
                line = new LinearLayout(this);
                line.setGravity(Gravity.CENTER);
                welcomeBox.addView(line, new LinearLayout.LayoutParams(-1, -2));
            }
            TextView t = new TextView(this);
            t.setTypeface(ChatFonts.sans);
            t.setText(c[0]);
            t.setTextColor(TEXT);
            t.setTextSize(14);
            t.setSingleLine(true);
            t.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable pill = Ui.round(this, BG, 18);
            pill.setStroke(dp(1), EDGE);
            t.setBackground(pill);
            t.setPadding(dp(16), 0, dp(16), 0);
            t.setOnClickListener(v -> {
                input.setText(c[1]);
                input.setSelection(input.length());
                input.requestFocus();
                ((android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(input, 0);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(38));
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            line.addView(t, lp);
        }
        if (sentOnce) {                                            // sent something but nothing shows: let the page structure be reported
            TextView r = new TextView(this);
            r.setText("🔧 উত্তর আসছে না? রিপোর্ট কপি করুন");
            r.setTextColor(ACCENT);
            r.setTextSize(13.5f);
            r.setPadding(dp(10), dp(18), dp(10), dp(10));
            r.setOnClickListener(v -> report());
            welcomeBox.addView(r);
        }
        welcomeBox.setVisibility(hasTurns ? View.GONE : View.VISIBLE);
    }

    /** copies the names of the page's elements (no chat words) so the reading can be fixed for that site */
    private void report() {
        ChatGptWeb.Site s = ai.site(id);
        if (s == null || s.web == null) return;
        s.web.evaluateJavascript(AiFiles.LAYOUT, r -> {
            copy(id + "\n" + AiFiles.str(r));
            toast("রিপোর্ট কপি হয়েছে, পেস্ট করে পাঠান");
        });
    }

    private boolean atEnd(int slackDp) {
        return scroll.getChildAt(0) == null ? true : scroll.getScrollY() + scroll.getHeight() >= scroll.getChildAt(0).getHeight() - dp(slackDp);
    }

    private void clearTurns() {
        while (list.getChildCount() > 1) list.removeViewAt(0);
        sigs.clear();
        prev.clear();
        pending = null;
        lastVer = "";
        hasTurns = false;
        welcomeBox.setVisibility(View.VISIBLE);
    }

    // ---------- choosing the AI, a new chat, the real page ----------

    private void chooseAi() {
        final List<String[]> all = AiProvider.list();
        String[] names = new String[all.size()];
        int cur = 0;
        for (int i = 0; i < names.length; i++) {
            names[i] = all.get(i)[1] + (isLimited(all.get(i)[0]) ? "  ⚠" : "");
            if (all.get(i)[0].equals(id)) cur = i;
        }
        names[cur] += "   ✓";
        ClaudeUi.sheet(this, "কোন AI", names, (d, w) -> {
            String pick = all.get(w)[0];
            if (!pick.equals(id)) switchTo(pick);
        });
    }

    /** makes another AI (or another account of it) the one used everywhere: the keyboard, the other screens and this page */
    private void switchTo(String pick) {
        main.edit().putString(AiProvider.KEY, pick).putBoolean("chat_used_" + pick, true).apply();
        id = pick;
        ai.start(java.util.Collections.singletonList(id));
        drawn = "";
        lastVer = "";
        clearTurns();
        welcome();
        chatMode();
        header();
    }

    private String nameOf(String pid) {
        for (String[] a : AiProvider.ALL) if (a[0].equals(pid)) return a[1];
        return pid;
    }

    private void newChat() {
        ChatGptWeb.Site s = ai.site(id);
        if (s == null || s.web == null) return;
        if (id.equals("gemini") && !GeminiApi.key(this).isEmpty()) { AiFiles.API.clear(); ai.prepare("gemini", () -> true); }
        else s.web.loadUrl(s.home);
        drawn = "";
        clearTurns();
        welcome();
        chatMode();
    }

    private void pageMode() {
        ChatGptWeb.Site s = ai.site(id);
        if (s == null) return;
        ai.show(id);                                   // the keyboard may be used on this page (login)
        pageMode = true;
        screen.setVisibility(View.GONE);
        popupLayer.bringToFront();
        toast("আসল পেজ: লগইন বা পুরনো চ্যাট। ফিরতে ← চাপুন");
    }

    private void chatMode() {
        endLive();
        pageMode = false;
        ai.quietAll();
        screen.setVisibility(View.VISIBLE);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    public void onBackPressed() {
        if (drawer != null) { closeDrawer(); return; }
        if (pageMode) {
            if (!ai.onBack(id)) chatMode();
            return;
        }
        super.onBackPressed();
    }

    // ---------- sending ----------

    private boolean viaApi() { return id.equals("gemini") && !GeminiApi.key(this).isEmpty(); }

    private void send() {
        if (busy && !sending) { stop(); return; }
        String typed = input.getText().toString().trim();
        if ((typed.isEmpty() && atts.isEmpty()) || sending) return;
        final String msg = typed.isEmpty() ? "এই ফাইলটা দেখো" : typed;
        final String asked = id;
        final List<Att> files = new ArrayList<>(atts);
        StringBuilder sh = new StringBuilder(msg);
        for (Att a : files) sh.append("\n📎 ").append(a.name);
        final String shown = sh.toString();
        if (viaApi()) {
            sentOnce = true;
            lastChange = System.currentTimeMillis();
            clearAttachment();
            sending = true;
            AiFiles.API.add(new String[]{"me", shown});
            input.setText("");
            drawn = "";
            scan();
            new Thread(() -> {
                String[] err = {""};
                String r = null;
                String e = null;
                for (Att a : files) if (e == null) e = ai.attachFile("gemini", Base64.encodeToString(a.data, Base64.NO_WRAP), a.mime, a.name, () -> true);
                if (e != null) err[0] = e; else r = ai.ask("gemini", msg, err, () -> true);
                final String ans = r;
                UI.post(() -> {
                    AiFiles.API.add(new String[]{"ai", ans == null ? err[0] : ans});
                    sending = false;
                    if (!released) scan();
                    if (ans == null && err[0].contains("limit")) onLimit();
                });
            }).start();
            return;
        }
        ChatGptWeb.Site s = ai.site(id);
        if (s == null || s.web == null) { toast("AI পেজ খুলছে, একটু পরে আবার চাপুন"); ai.start(java.util.Collections.singletonList(id)); return; }
        sentOnce = true;
        lastChange = System.currentTimeMillis();
        sending = true;
        clearAttachment();
        showPending(shown);                                      // like a native app: the message is there the moment you tap
        input.setText("");
        if (files.isEmpty()) { dispatch(asked, msg); return; }
        new Thread(() -> {
            String err = null;
            for (Att a : files) if (err == null) err = ai.attachFile(asked, Base64.encodeToString(a.data, Base64.NO_WRAP), a.mime, a.name, () -> !released);
            final String e = err;
            UI.post(() -> {
                if (released) return;
                if (e != null) { sending = false; dropPending(); input.setText(msg); atts.addAll(files); drawAttachments(); toast(e); return; }
                dispatch(asked, msg);
            });
        }).start();
    }

    private void dispatch(final String asked, final String msg) {
        ai.mirror(asked, msg);
        UI.postDelayed(() -> ai.pressSend(asked, ok -> {
            sending = false;
            if (released) return;
            if (ok) { lastChange = System.currentTimeMillis(); lastVer = ""; }
            else {
                dropPending();
                input.setText(msg);
                input.setSelection(input.length());
                toast("পাঠানো গেল না: আগে লগইন করুন");
                pageMode();
            }
        }), 120);
    }

    private void showPending(String msg) {
        dropPending();
        pendingText = msg;
        pendingAt = System.currentTimeMillis();
        JSONArray b = new JSONArray();
        try { b.put(new JSONObject().put("t", "md").put("x", msg)); } catch (Exception ignored) { }
        pending = turnView(null, true, b, -1);
        list.addView(pending, Math.max(0, list.getChildCount() - 1), new LinearLayout.LayoutParams(-1, -2));
        hasTurns = true;
        welcomeBox.setVisibility(View.GONE);
        pending.setAlpha(0f);
        pending.setTranslationY(dp(10));
        pending.animate().alpha(1f).translationY(0f).setDuration(160).start();
        scroll.post(() -> scroll.smoothScrollTo(0, list.getHeight()));
    }

    private void dropPending() {
        if (pending != null) { list.removeView(pending); pending = null; }
        if (sigs.isEmpty() && list.getChildCount() <= 1) { hasTurns = false; welcomeBox.setVisibility(View.VISIBLE); }
    }

    // ---------- reading the AI page ----------

    private String replySel(String site) {
        ChatGptWeb.Site s = ai.site(site);
        JSONArray a = s == null ? null : s.cfg.optJSONArray("reply");
        StringBuilder sb = new StringBuilder();
        if (a != null) for (int i = 0; i < a.length(); i++) sb.append(i > 0 ? "," : "").append(a.optString(i));
        return sb.toString();
    }

    private void scan() {
        if (viaApi()) {
            JSONArray turns = new JSONArray();
            for (String[] m : AiFiles.API) {
                try {
                    turns.put(new JSONObject().put("me", m[0].equals("me")).put("b", new JSONArray().put(new JSONObject().put("t", "md").put("x", m[1]))));
                } catch (Exception ignored) { }
            }
            draw(null, turns);
            return;
        }
        final String asked = id;
        ChatGptWeb.Site s = ai.site(id);
        if (s == null || s.web == null) return;
        final WebView w = s.web;
        scanning = true;
        w.evaluateJavascript(AiFiles.HOOK + ";(" + scanJs.trim() + ")('" + AiProvider.base(asked) + "'," + JSONObject.quote(replySel(asked)) + ")", v -> {
            scanning = false;
            if (released || pageMode || !asked.equals(id)) return;
            String json = AiFiles.str(v);
            if (json.isEmpty() || json.equals(drawn)) return;
            JSONArray turns;
            try { turns = new JSONArray(json); } catch (Exception e) { return; }
            drawn = json;
            draw(w, turns);
        });
    }

    /** only the turns that changed are redrawn, so nothing flickers while an answer grows */
    private void draw(WebView w, JSONArray turns) {
        if (turns.length() == 0) return;                          // keep the welcome page until there is a chat
        boolean quiet = false;
        if (pending != null && turns.length() > sigs.size()) { list.removeView(pending); pending = null; quiet = true; }   // the page has the message now
        cur = turns;
        boolean stick = !hasTurns || atEnd(140);
        boolean changed = false;
        for (int i = 0; i < turns.length(); i++) {
            JSONObject t = turns.optJSONObject(i);
            if (t == null) continue;
            JSONArray b = t.optJSONArray("b");
            if (b == null) continue;
            String sig = t.toString();
            boolean fresh = i >= sigs.size();
            if (!fresh && sigs.get(i).equals(sig)) continue;
            if (!fresh && patch(list.getChildAt(i), prev.get(i), t)) {      // the answer only grew: add the new words in place
                sigs.set(i, sig);
                prev.set(i, t);
                changed = true;
                continue;
            }
            View v = turnView(w, t.optBoolean("me"), b, i);
            if (fresh) {
                list.addView(v, i, new LinearLayout.LayoutParams(-1, -2));
                sigs.add(sig);
                prev.add(t);
                if (!quiet) {
                    v.setAlpha(0f);
                    v.setTranslationY(dp(10));
                    v.animate().alpha(1f).translationY(0f).setDuration(200).start();
                }
            } else {
                JSONArray had = prev.get(i).optJSONArray("b");
                if (!t.optBoolean("me") && had != null && b.length() > had.length() && v.getTag() instanceof List) {
                    List<?> views = (List<?>) v.getTag();
                    for (int k = had.length(); k < views.size(); k++) {
                        View part = (View) views.get(k);
                        part.setAlpha(0f);
                        part.animate().alpha(1f).setDuration(300).start();
                    }
                }
                list.removeViewAt(i);
                list.addView(v, i, new LinearLayout.LayoutParams(-1, -2));
                sigs.set(i, sig);
                prev.set(i, t);
            }
            changed = true;
        }
        while (sigs.size() > turns.length()) {
            list.removeViewAt(sigs.size() - 1);
            sigs.remove(sigs.size() - 1);
            prev.remove(prev.size() - 1);
            changed = true;
        }
        if (changed) {
            lastChange = System.currentTimeMillis();
            if (!hasTurns) { hasTurns = true; welcomeBox.setVisibility(View.GONE); }
            if (stick) scroll.post(() -> scroll.scrollTo(0, list.getHeight()));
        }
    }

    /** same answer with more words at the end: only the last paragraph's text is replaced */
    @SuppressWarnings("unchecked")
    private boolean patch(View holder, JSONObject oldT, JSONObject nu) {
        if (holder == null || oldT.optBoolean("me") || nu.optBoolean("me")) return false;
        JSONArray ob = oldT.optJSONArray("b"), nb = nu.optJSONArray("b");
        if (ob == null || nb == null || ob.length() != nb.length() || nb.length() == 0 || !(holder.getTag() instanceof List)) return false;
        int last = nb.length() - 1;
        for (int i = 0; i < last; i++) if (!String.valueOf(ob.opt(i)).equals(String.valueOf(nb.opt(i)))) return false;
        JSONObject lo = ob.optJSONObject(last), ln = nb.optJSONObject(last);
        if (lo == null || ln == null || !"md".equals(lo.optString("t")) || !"md".equals(ln.optString("t"))) return false;
        List<View> bv = (List<View>) holder.getTag();
        View v = last < bv.size() ? bv.get(last) : null;
        if (!(v instanceof TextView)) return false;
        fadeIn((TextView) v, Md.render(this, ln.optString("x"), LINK));
        return true;
    }

    private static final class Fade extends android.text.style.CharacterStyle implements android.text.style.UpdateAppearance {
        float alpha;
        @Override public void updateDrawState(android.text.TextPaint p) { p.setAlpha((int) (p.getAlpha() * alpha)); }
    }

    /** shows the new text with only the words that were not there before fading in */
    private void fadeIn(final TextView t, CharSequence next) {
        String before = t.getText().toString(), after = next.toString();
        int same = 0, max = Math.min(before.length(), after.length());
        while (same < max && before.charAt(same) == after.charAt(same)) same++;
        t.setText(next, TextView.BufferType.SPANNABLE);
        if (same >= after.length() || !(t.getText() instanceof android.text.Spannable)) return;
        final android.text.Spannable text = (android.text.Spannable) t.getText();
        final Fade fade = new Fade();
        final int from = same, to = text.length();
        text.setSpan(fade, from, to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        android.animation.ValueAnimator run = android.animation.ValueAnimator.ofFloat(0f, 1f);
        run.setDuration(420);
        run.addUpdateListener(a -> {
            if (t.getText() != text) { a.cancel(); return; }
            fade.alpha = (float) a.getAnimatedValue();
            text.setSpan(fade, from, to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);      // setting it again redraws
            if (fade.alpha >= 1f) text.removeSpan(fade);
        });
        run.start();
    }

    /** the words of one turn as plain text (code in fences), for copy and share */
    private String wholeOf(int idx) {
        JSONObject t = cur == null ? null : cur.optJSONObject(idx);
        JSONArray b = t == null ? null : t.optJSONArray("b");
        StringBuilder all = new StringBuilder();
        if (b != null) for (int i = 0; i < b.length(); i++) {
            JSONObject o = b.optJSONObject(i);
            if (o == null) continue;
            if (o.optString("t").equals("md")) all.append(o.optString("x")).append("\n\n");
            else if (o.optString("t").equals("code")) all.append("```").append(o.optString("lang")).append("\n").append(o.optString("x")).append("\n```\n\n");
        }
        return all.toString().trim();
    }

    /** the "writing…" sign: while a message is going out or the answer is still changing */
    /** the steps of the answer being written, as far as the AI page shows them */
    private String currentSteps() {
        StringBuilder sb = new StringBuilder("AI: " + nameOf(id));
        JSONObject t = cur == null || cur.length() == 0 ? null : cur.optJSONObject(cur.length() - 1);
        JSONArray b = t == null || t.optBoolean("me") ? null : t.optJSONArray("b");
        for (int i = 0; b != null && i < b.length(); i++) {
            JSONObject o = b.optJSONObject(i);
            if (o != null && "step".equals(o.optString("t"))) sb.append("\n• ").append(o.optString("x"));
        }
        return sb.toString();
    }

    // ---------- voice talk: you speak, it is sent, the answer is read aloud, then it listens again ----------

    private boolean talking, waitingAnswer;
    private String answerBefore = "";
    private android.speech.tts.TextToSpeech tts;
    private ImageView wave;

    private String lastAnswer() {
        int n = cur == null ? 0 : cur.length();
        JSONObject t = n == 0 ? null : cur.optJSONObject(n - 1);
        return t == null || t.optBoolean("me") ? "" : wholeOf(n - 1);
    }

    private void toggleTalk() {
        if (talking) { endTalk(); toast("ভয়েস কথা বন্ধ"); return; }
        if (!viaApi()) { siteTalk(); return; }                  // the AI's own voice, live, on its own page
        talking = true;
        wave.setBackground(Ui.round(this, ACCENT, 22));
        if (tts == null) tts = new android.speech.tts.TextToSpeech(getApplicationContext(), status -> { });
        talkListen();
    }

    private boolean liveVoice;                                // the AI site's voice mode is on
    private int liveRound;

    /** ChatGPT and Claude: open the real page and press its voice button, so their own voice is heard live */
    private void siteTalk() {
        if (id.equals("gemini")) {
            ClaudeUi.sheet(this, "Gemini-র ওয়েব পেজে লাইভ ভয়েস নেই", new String[]{"Gemini অ্যাপ খুলুন", "অন্য AI বাছুন"}, (d, w) -> {
                if (w == 1) { chooseAi(); return; }
                Intent g = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.bard");
                if (g == null) toast("Gemini অ্যাপ ফোনে নেই"); else startActivity(g);
            });
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC_PERM);
            return;
        }
        if (ai.site(id) == null) return;
        final String asked = id;
        final int round = ++liveRound;
        final ChatGptWeb a = ai;
        pageMode();
        toast("ভয়েস মোড চালু হচ্ছে… থামাতে ← চাপুন");
        new Thread(() -> {
            final String fail = a.prepare(asked, () -> !released && round == liveRound);
            UI.post(() -> {
                if (released || round != liveRound || !pageMode) return;
                if (fail != null) toast(fail); else pressLive(round, asked, 0);
            });
        }).start();
    }

    private void pressLive(final int round, final String asked, final int tries) {
        if (released || round != liveRound || !pageMode || !asked.equals(id)) return;
        ai.pressVoice(asked, v -> {
            if (released || round != liveRound) return;
            if ("ok".equals(v)) liveVoice = true;
            else if (tries < 8) UI.postDelayed(() -> pressLive(round, asked, tries + 1), 800);
            else toast("Voice বাটন খুঁজে পাইনি, পেজের বাটনটা নিজে চাপুন");
            if (!"ok".equals(v) && tries >= 8) liveVoice = true;       // pressed by hand: still release the mic on leaving
        });
    }

    /** reloading the page surely releases the microphone, and keeps the same chat */
    private void endLive() {
        liveRound++;
        if (!liveVoice) return;
        liveVoice = false;
        ChatGptWeb.Site site = ai.site(id);
        if (site != null && site.web != null) site.web.reload();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (liveVoice) chatMode();
    }

    private void talkListen() {
        if (!talking || released) return;
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "বলুন…");
        try { startActivityForResult(i, REQ_TALK); } catch (ActivityNotFoundException e) { endTalk(); toast("ভয়েস টাইপিং এই ফোনে নেই"); }
    }

    private void endTalk() {
        talking = waitingAnswer = false;
        if (tts != null) tts.stop();
        if (wave != null) wave.setBackground(Ui.round(this, BUBBLE, 22));
    }

    private void speakAnswer() {
        if (!waitingAnswer || tts == null) return;
        String full = lastAnswer();
        if (full.isEmpty() || full.equals(answerBefore)) return;
        waitingAnswer = false;
        String say = Md.clean(full.replaceAll("(?s)```.*?```", " ").replaceAll("[*#`>|_]", ""));
        if (say.length() > 3500) say = say.substring(0, 3500);
        tts.setLanguage(say.matches("(?s).*[\\u0980-\\u09FF].*") ? new java.util.Locale("bn", "BD") : java.util.Locale.US);
        tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
            @Override public void onStart(String u) { }
            @Override public void onDone(String u) { UI.post(() -> talkListen()); }
            @Override public void onError(String u) { UI.post(() -> endTalk()); }
        });
        java.util.HashMap<String, String> p = new java.util.HashMap<>();
        p.put(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "answer");
        if (say.isEmpty() || tts.speak(say, android.speech.tts.TextToSpeech.QUEUE_FLUSH, p) != android.speech.tts.TextToSpeech.SUCCESS) talkListen();
    }

    private void thinking() {
        boolean on = sending || busy || (hasTurns && System.currentTimeMillis() - lastChange < 2800);
        if (on && typing.getChildCount() > 0) typing.getChildAt(0).invalidate();
        if (on) {
            if (typing.getVisibility() != View.VISIBLE) workStart = System.currentTimeMillis();
            long sec = (System.currentTimeMillis() - workStart) / 1000;
            String line = (sending ? "পাঠানো হচ্ছে" : busy ? "উত্তর তৈরি হচ্ছে" : "লিখছে") + "  " + (sec < 60 ? sec + "s" : sec / 60 + "m " + sec % 60 + "s") + (stepsOpen ? "  ⌄" : "  ›");
            if (!line.contentEquals(doing.getText())) doing.setText(line);
        }
        steps.setVisibility(on && stepsOpen ? View.VISIBLE : View.GONE);
        if (on && stepsOpen) {
            String d = currentSteps();
            if (!d.contentEquals(steps.getText())) steps.setText(d);
        }
        if (!on) speakAnswer();
        if (on == (typing.getVisibility() == View.VISIBLE)) return;
        typing.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            if (atEnd(160)) scroll.post(() -> scroll.smoothScrollTo(0, list.getHeight()));
        }
    }

    // ---------- drawing ----------

    private View turnView(WebView w, boolean me, JSONArray blocks, final int idx) {
        if (me) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < blocks.length(); i++) {
                JSONObject o = blocks.optJSONObject(i);
                if (o != null && o.optString("t").equals("md")) sb.append(sb.length() > 0 ? "\n" : "").append(o.optString("x"));
            }
            if (sb.length() == 0) return new View(this);
            TextView t = new TextView(this);
            t.setTypeface(ChatFonts.sans);
            t.setText(Md.clean(sb.toString()));
            t.setTextColor(TEXT);
            t.setTextSize(16 * fs);
            t.setLineSpacing(0, 1.15f);
            t.setTypeface(ChatFonts.sans);
            final String mine = sb.toString();
            t.setOnLongClickListener(v -> {
                ClaudeUi.sheet(this, null, new String[]{"কপি", "এডিট"}, (d, w2) -> {
                    if (w2 == 0) { copy(mine); toast("কপি হয়েছে"); }
                    else { input.setText(mine); input.setSelection(input.length()); input.requestFocus(); }
                });
                return true;
            });
            android.graphics.drawable.GradientDrawable mb = Ui.round(this, BUBBLE, 20);
            mb.setStroke(dp(1), 0xFF3A3A3A);
            t.setBackground(mb);
            t.setPadding(dp(18), dp(14), dp(18), dp(14));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.gravity = Gravity.END;
            p.topMargin = dp(18);
            p.leftMargin = dp(48);
            LinearLayout holder = new LinearLayout(this);
            holder.setOrientation(LinearLayout.VERTICAL);
            holder.addView(t, p);
            return holder;
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(18), 0, 0);
        List<View> bv = new ArrayList<>();
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject o = blocks.optJSONObject(i);
            int before = col.getChildCount();
            if (o != null) {
                switch (o.optString("t")) {
                    case "step": step(col, o.optString("x"), o.optString("d")); break;
                    case "md": words(col, o.optString("x")); break;
                    case "code": code(col, o.optString("lang"), o.optString("x")); break;
                    case "table": table(col, o.optJSONArray("rows")); break;
                    case "img": picture(col, w, o.optString("u")); break;
                    case "card": card(col, w, o); break;
                    default: file(col, w, o); break;
                }
            }
            bv.add(col.getChildCount() > before ? col.getChildAt(col.getChildCount() - 1) : null);
        }
        if (col.getChildCount() == 0) return new View(this);
        col.setTag(bv);
        // under the answer: copy / share (read when tapped, so they follow an answer that is still growing)
        LinearLayout acts = new LinearLayout(this);
        if (idx >= 0) {
            acts.addView(iconAction(ClaudeUi.COPY, v -> { String t = wholeOf(idx); if (!t.isEmpty()) { copy(t); toast("কপি হয়েছে"); } }));
            acts.addView(iconAction(ClaudeUi.RETRY, v -> {
                for (int j = idx - 1; j >= 0; j--) {
                    JSONObject o = cur.optJSONObject(j);
                    if (o != null && o.optBoolean("me")) {
                        JSONArray bb = o.optJSONArray("b");
                        StringBuilder q = new StringBuilder();
                        for (int k = 0; bb != null && k < bb.length(); k++) if ("md".equals(bb.optJSONObject(k).optString("t"))) q.append(bb.optJSONObject(k).optString("x")).append("\n");
                        if (q.length() > 0 && !sending) { input.setText(q.toString().trim()); send(); }
                        return;
                    }
                }
            }));
            acts.addView(iconAction(ClaudeUi.SHARE, v -> {
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, wholeOf(idx));
                startActivity(Intent.createChooser(i, "শেয়ার"));
            }));
            col.addView(acts, new LinearLayout.LayoutParams(-2, dp(36)));
        }
        return col;
    }

    private TextView action(String label, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setTypeface(ChatFonts.sans);
        t.setText(label);
        t.setTextColor(MUTED);
        t.setTextSize(13);
        t.setTypeface(ChatFonts.sans);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(0, 0, dp(16), 0);
        t.setOnClickListener(l);
        return t;
    }

    private View iconAction(String strokes, View.OnClickListener l) {
        ImageView v = ClaudeUi.button(this, strokes, MUTED, l);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(36)));
        v.setPadding(dp(10), dp(8), dp(10), dp(8));
        return v;
    }

    private final java.util.Set<String> openSteps = new java.util.HashSet<>();

    /** one thinking / running-command row: dots, what it is doing, and the details when tapped */
    private void step(LinearLayout col, final String label, final String detail) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        row.addView(new DotsView(this, false), new LinearLayout.LayoutParams(dp(30), dp(20)));
        final TextView name = new TextView(this);
        name.setTextColor(MUTED);
        name.setTextSize(15.5f * fs);
        name.setTypeface(ChatFonts.sans);
        name.setPadding(dp(10), 0, 0, 0);
        row.addView(name, new LinearLayout.LayoutParams(-2, -2));
        final TextView more = new TextView(this);
        more.setText(detail);
        more.setTextColor(MUTED);
        more.setTextSize(13 * fs);
        more.setTypeface(ChatFonts.mono);
        more.setTextIsSelectable(true);
        more.setBackground(Ui.round(this, SURFACE, 12));
        more.setPadding(dp(12), dp(10), dp(12), dp(10));
        final boolean has = !detail.isEmpty();
        boolean open = has && openSteps.contains(label);
        more.setVisibility(open ? View.VISIBLE : View.GONE);
        name.setText(label + (has ? (open ? "  ⌄" : "  ›") : ""));
        row.setOnClickListener(v -> {
            if (!has) return;
            boolean show = more.getVisibility() != View.VISIBLE;
            if (show) openSteps.add(label); else openSteps.remove(label);
            more.setVisibility(show ? View.VISIBLE : View.GONE);
            name.setText(label + (show ? "  ⌄" : "  ›"));
        });
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(row);
        box.addView(more, new LinearLayout.LayoutParams(-1, -2));
        col.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    private void words(LinearLayout col, String md) {
        if (md.trim().isEmpty()) return;
        TextView t = new TextView(this);
        t.setTypeface(ChatFonts.sans);
        t.setText(Md.render(this, md, LINK));
        t.setTextColor(TEXT);
        t.setTextSize(15.5f * fs);
        t.setLineSpacing(0, 1.12f);
        t.setTypeface(ChatFonts.serif);
        t.setLinkTextColor(LINK);
        t.setTextIsSelectable(true);
        t.setMovementMethod(LinkMovementMethod.getInstance());      // links stay tappable
        col.addView(t, rowLp(4));
    }

    private void code(LinearLayout col, final String lang, final String src) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.round(this, CODE_BG, 12));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackground(Ui.round(this, CODE_HEAD, 12));
        head.setPadding(dp(12), 0, dp(6), 0);
        TextView l = new TextView(this);
        l.setText(lang.isEmpty() ? "code" : lang);
        l.setTextColor(MUTED);
        l.setTextSize(12.5f);
        head.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        String lw = lang.toLowerCase();
        // the page does not always say what the code is, so look at how it starts too
        String start = src.trim().toLowerCase();
        final boolean isSvg = lw.equals("svg") || start.startsWith("<svg");
        if (isSvg || lw.equals("html") || start.startsWith("<!doctype html") || start.startsWith("<html")) {
            TextView pv = action("▶ প্রিভিউ", v -> preview(src, isSvg));
            pv.setTextColor(ACCENT);
            head.addView(pv, new LinearLayout.LayoutParams(-2, dp(38)));
        }
        head.addView(action("⧉ কপি", v -> { copy(src); toast("কোড কপি হয়েছে"); }), new LinearLayout.LayoutParams(-2, dp(38)));
        head.addView(action("💾 সেভ", v -> toast(AiFiles.save(this, src.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "code_" + System.currentTimeMillis() + "." + codeExt(lw), "text/plain"))), new LinearLayout.LayoutParams(-2, dp(38)));
        box.addView(head, new LinearLayout.LayoutParams(-1, dp(38)));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        TextView body = new TextView(this);
        body.setText(Hl.color(src, lang));
        body.setTypeface(ChatFonts.mono);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13 * fs);
        body.setTextColor(0xFFE6E4DC);
        body.setTextIsSelectable(true);
        body.setPadding(dp(14), dp(10), dp(14), dp(12));
        hs.addView(body);
        box.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        col.addView(box, rowLp(8));
    }

    private static String codeExt(String lang) {
        switch (lang) {
            case "python": case "py": return "py";
            case "javascript": case "js": return "js";
            case "typescript": case "ts": return "ts";
            case "java": return "java";
            case "kotlin": case "kt": return "kt";
            case "html": return "html";
            case "css": return "css";
            case "json": return "json";
            case "xml": return "xml";
            case "bash": case "sh": case "shell": return "sh";
            case "c": return "c";
            case "cpp": case "c++": return "cpp";
            case "sql": return "sql";
            case "svg": return "svg";
            case "markdown": case "md": return "md";
            default: return "txt";
        }
    }

    /** the code running as a page, full screen; it cannot read files and its links do not leave the preview */
    private void preview(String src, boolean svg) {
        final WebView wv = new WebView(this);
        wv.getSettings().setJavaScriptEnabled(true);
        wv.getSettings().setDomStorageEnabled(true);
        wv.getSettings().setAllowFileAccess(false);
        wv.getSettings().setAllowContentAccess(false);
        wv.setBackgroundColor(Color.WHITE);
        wv.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) { return true; }
        });
        wv.setWebChromeClient(new android.webkit.WebChromeClient());          // alert() and confirm() work
        final String page = svg ? "<html><head><meta name='viewport' content='width=device-width'></head><body style='margin:0;background:#fff'>" + src + "</body></html>" : src;
        final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(BG);
        col.setFitsSystemWindows(true);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = ClaudeUi.button(this, ClaudeUi.BACK, TEXT, v -> d.dismiss());
        back.setContentDescription("বন্ধ");
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView name = ClaudeUi.row(this, "প্রিভিউ", TEXT, 17);
        bar.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView again = ClaudeUi.button(this, ClaudeUi.RETRY, TEXT, v -> wv.loadDataWithBaseURL("https://preview.local/", page, "text/html", "UTF-8", null));
        again.setContentDescription("আবার চালাও");
        bar.addView(again, new LinearLayout.LayoutParams(dp(48), dp(48)));
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        col.addView(wv, new LinearLayout.LayoutParams(-1, 0, 1f));
        d.setContentView(col);
        d.setOnDismissListener(x -> { col.removeView(wv); wv.destroy(); });
        wv.loadDataWithBaseURL("https://preview.local/", page, "text/html", "UTF-8", null);
        d.show();
    }

    private void table(LinearLayout col, JSONArray rows) {
        if (rows == null || rows.length() == 0) return;
        TableLayout tl = new TableLayout(this);
        tl.setBackground(Ui.round(this, SURFACE, 10));
        tl.setPadding(dp(2), dp(2), dp(2), dp(2));
        for (int r = 0; r < rows.length(); r++) {
            JSONArray cells = rows.optJSONArray(r);
            if (cells == null) continue;
            TableRow tr = new TableRow(this);
            if (r % 2 == 0) tr.setBackgroundColor(0x22FFFFFF);
            for (int c = 0; c < cells.length(); c++) {
                TextView t = new TextView(this);
                t.setTypeface(ChatFonts.sans);
                t.setText(Md.render(this, cells.optString(c), LINK));
                t.setTextColor(TEXT);
                t.setTextSize(14 * fs);
                if (r == 0) t.setTypeface(Typeface.DEFAULT_BOLD);
                t.setTextIsSelectable(true);
                t.setPadding(dp(10), dp(7), dp(10), dp(7));
                t.setMaxWidth(dp(240));
                tr.addView(t);
            }
            tl.addView(tr);
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.addView(tl);
        col.addView(hs, rowLp(8));
    }

    private void picture(final LinearLayout col, final WebView w, final String u) {
        final LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        col.addView(frame, rowLp(8));
        Object[] have = pictures.get(u);
        if (have != null) { drawPicture(frame, (byte[]) have[0], (String) have[1]); return; }
        frame.addView(note("🖼 ছবি আসছে…"));
        if (w == null) return;
        AiFiles.read(this, w, u, (data, mime) -> {
            if (released) return;
            frame.removeAllViews();
            if (data == null) { frame.addView(note("🖼 ছবি আনা গেল না। 👁 চেপে পেজে দেখুন")); return; }
            pictures.put(u, new Object[]{data, mime});
            drawPicture(frame, data, mime);
        });
    }

    private void drawPicture(final LinearLayout frame, final byte[] data, final String mime) {
        frame.removeAllViews();
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, opt);
        if (opt.outWidth <= 0) { frame.addView(note("🖼 ছবিটা এখানে দেখানো গেল না। 👁 চেপে দেখুন")); return; }
        final String real = opt.outMimeType == null ? mime : opt.outMimeType;
        opt.inSampleSize = Math.max(1, opt.outWidth / 1100);
        opt.inJustDecodeBounds = false;
        final android.graphics.Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, opt);
        ImageView im = new ImageView(this);
        im.setAdjustViewBounds(true);
        im.setScaleType(ImageView.ScaleType.FIT_CENTER);
        im.setImageBitmap(bmp);
        im.setBackground(Ui.round(this, CODE_BG, 12));
        im.setClipToOutline(true);
        im.setOnClickListener(v -> {
            ZoomImage big = new ZoomImage(this);
            big.setBackgroundColor(Color.BLACK);
            big.setImageBitmap(bmp);
            AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen).setView(big).create();
            big.setOnClickListener(x -> { if (big.isFit()) d.dismiss(); });
            d.show();
        });
        frame.addView(im, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(this);
        row.addView(action("💾 সেভ", v -> toast(AiFiles.save(this, data, "ai_" + System.currentTimeMillis() + "." + AiFiles.ext(real), real))), new LinearLayout.LayoutParams(-2, dp(36)));
        frame.addView(row);
    }

    private void card(LinearLayout col, final WebView w, final JSONObject o) {
        final String u = o.optString("u");
        TextView t = chip("🗂 " + o.optString("n") + "   ›");
        t.setOnClickListener(v -> {
            pageMode();
            if (w != null && !u.isEmpty()) w.evaluateJavascript("var b=document.querySelector('[data-rf=\"" + u + "\"]');if(b)b.click();", null);
        });
        col.addView(t, rowLp(6));
    }

    private void file(LinearLayout col, final WebView w, final JSONObject o) {
        final String type = o.optString("t"), u = o.optString("u"), n = Md.clean(o.optString("n"));
        TextView t = chip("📎 " + (n.isEmpty() ? "ফাইল" : n) + "   ⬇");
        t.setOnClickListener(v -> getFile(w, type, u, n, false));
        String ln = n.toLowerCase();
        boolean web = ln.endsWith(".html") || ln.endsWith(".htm") || ln.endsWith(".svg");
        if (!web) { col.addView(t, rowLp(6)); return; }
        LinearLayout row = new LinearLayout(this);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView pv = chip("▶ প্রিভিউ");
        pv.setTextColor(ACCENT);
        pv.setOnClickListener(v -> getFile(w, type, u, n, true));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, -2);
        pp.leftMargin = dp(8);
        row.addView(pv, pp);
        col.addView(row, rowLp(6));
    }

    /** saves the file, or (for html / svg) opens it as a live preview */
    private void getFile(WebView w, String type, String u, String n, boolean preview) {
        if (w == null) return;
        toast(preview ? "প্রিভিউ আসছে…" : "ডাউনলোড হচ্ছে…");
        if (type.equals("file")) { deliver(w, u, n, preview); return; }
        w.evaluateJavascript(AiFiles.HOOK + "window.__rf.dl=[];window.__rf.cap=1;var b=document.querySelector('[data-rf=\"" + u + "\"]');if(b)b.click();", null);
        waitClick(w, 0, n, preview);
    }

    private void deliver(WebView w, String url, String name, boolean preview) {
        if (!preview) { AiFiles.fetchAndSave(this, w, url, name, host); return; }
        AiFiles.read(this, w, url, (data, mime) -> {
            if (released) return;
            if (data == null) { toast("প্রিভিউ আনা গেল না"); return; }
            preview(new String(data, java.nio.charset.StandardCharsets.UTF_8), name.toLowerCase().endsWith(".svg"));
        });
    }

    /** a download button builds its link only after the click */
    private void waitClick(final WebView w, final int tries, final String name, final boolean preview) {
        UI.postDelayed(() -> {
            if (released) return;
            w.evaluateJavascript("(window.__rf&&window.__rf.dl.length)?JSON.stringify(window.__rf.dl.shift()):''", v -> {
                try {
                    JSONObject d = new JSONObject(AiFiles.str(v));
                    w.evaluateJavascript("window.__rf&&(window.__rf.cap=0)", null);
                    deliver(w, d.getString("u"), d.optString("n").isEmpty() ? name : d.optString("n"), preview);
                } catch (Exception e) {
                    if (tries < 14) waitClick(w, tries + 1, name, preview);
                    else { w.evaluateJavascript("window.__rf&&(window.__rf.cap=0)", null); toast("ফাইল পাওয়া গেল না: 👁 চেপে পেজ থেকে নামান"); }
                }
            });
        }, 500);
    }

    private TextView chip(String s) {
        TextView t = new TextView(this);
        t.setTypeface(ChatFonts.sans);
        t.setText(Md.clean(s));
        t.setTextColor(TEXT);
        t.setTextSize(14.5f);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        t.setBackground(Ui.round(this, SURFACE, 12));
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        return t;
    }

    private TextView note(String s) {
        TextView t = new TextView(this);
        t.setTypeface(ChatFonts.sans);
        t.setText(s);
        t.setTextColor(MUTED);
        t.setTextSize(14);
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }

    private LinearLayout.LayoutParams rowLp(int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(topDp);
        return p;
    }

    // ---------- small helpers ----------

    private int dp(float v) { return Ui.dp(this, v); }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private void copy(String s) {
        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("ai", s));
    }

    private String asset(String name) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open(name), "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null) sb.append(l).append('\n');
            return sb.toString();
        } catch (Exception e) { return "(function(){return '[]'})"; }
    }

    @Override
    protected void onPause() {
        if (ai != null) ai.flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        endLive();
        released = true;
        UI.removeCallbacks(poll);
        if (tts != null) tts.shutdown();
        AiChatHost.detach(webLayer);
        AiChatHost.detach(popupLayer);
        AiChatHost.owned = false;
        AiChatHost.goHome();                                      // back under the keyboard, still on the same chat
        if (AiChatHost.ctx != null) AiChatHost.ctx.setBaseContext(getApplicationContext());   // do not hold this screen in memory
        if (ai != null) { ai.quietAll(); ai.flush(); }
        super.onDestroy();
    }

    /** a picture that can be pinched and dragged */
    static final class ZoomImage extends ImageView {
        private final Matrix m = new Matrix();
        private final ScaleGestureDetector sd;
        private float base = 1f, scale = 1f, lx, ly;
        private boolean moved;

        ZoomImage(Context c) {
            super(c);
            setScaleType(ScaleType.MATRIX);
            sd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector d) {
                    float f = d.getScaleFactor();
                    float ns = Math.max(1f, Math.min(6f, scale * f));
                    f = ns / scale;
                    scale = ns;
                    m.postScale(f, f, d.getFocusX(), d.getFocusY());
                    setImageMatrix(m);
                    return true;
                }
            });
        }

        boolean isFit() { return scale <= 1.01f && !moved; }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            fit();
        }

        @Override public void setImageBitmap(android.graphics.Bitmap b) {
            super.setImageBitmap(b);
            fit();
        }

        private void fit() {
            if (getDrawable() == null || getWidth() == 0) return;
            float dw = getDrawable().getIntrinsicWidth(), dh = getDrawable().getIntrinsicHeight();
            base = Math.min(getWidth() / dw, getHeight() / dh);
            m.reset();
            m.postScale(base, base);
            m.postTranslate((getWidth() - dw * base) / 2f, (getHeight() - dh * base) / 2f);
            scale = 1f;
            setImageMatrix(m);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            sd.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: lx = e.getX(); ly = e.getY(); moved = false; break;
                case MotionEvent.ACTION_MOVE:
                    if (!sd.isInProgress() && scale > 1.01f && e.getPointerCount() == 1) {
                        m.postTranslate(e.getX() - lx, e.getY() - ly);
                        setImageMatrix(m);
                        moved = true;
                    }
                    lx = e.getX();
                    ly = e.getY();
                    break;
                case MotionEvent.ACTION_UP:
                    if (scale <= 1.01f && !moved) performClick();
                    break;
                default: break;
            }
            return true;
        }

        @Override public boolean performClick() { return super.performClick(); }
    }
}
