package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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
import java.util.HashMap;
import java.util.Map;

/**
 * One native chat page for every AI (ChatGPT, Gemini, Claude): whichever AI is chosen in the settings answers here,
 * drawn like the Claude app. The AI's own web page works hidden underneath; this page reads it block by block
 * (words with their styling, code, tables, pictures, files) so nothing is lost, and sends what you type back into it.
 */
public class AiChatActivity extends Activity {

    // Claude-app look
    private static final int BG = 0xFF262624, SURFACE = 0xFF30302E, BUBBLE = 0xFF3A3935, TEXT = 0xFFF0EEE6, MUTED = 0xFF9C9A92,
            ACCENT = 0xFFD97757, CODE_BG = 0xFF1B1B1A, CODE_HEAD = 0xFF2B2B29, LINK = 0xFF7FB4E8;

    private static final Handler UI = new Handler(Looper.getMainLooper());

    private ChatGptWeb ai;
    private FrameLayout webLayer, popupLayer, stage;
    private LinearLayout screen, list;
    private ScrollView scroll;
    private EditText input;
    private TextView title, sub, sendBtn;
    private SharedPreferences main;
    private String id, scanJs, drawn = "";
    private boolean pageMode, sending, released;
    private final Map<String, Object[]> pictures = new HashMap<>();   // url -> {bytes, mime}

    private final AiFiles.Host host = new AiFiles.Host() {
        @Override public void toChat(String text) { copy(text); }
        @Override public void sendFile(Uri file, String mime) { }
        @Override public void note(String text) { toast(text); }
        @Override public void beforeSend() { }
        @Override public void close() { finish(); }
    };

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (released) return;
            if (!pageMode) scan();
            header();
            UI.postDelayed(this, 1500);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        main = getSharedPreferences("ytp", MODE_PRIVATE);
        id = AiProvider.id(main);                                  // the AI chosen in the settings
        scanJs = asset("ai_scan.js");

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);
        webLayer = new FrameLayout(this);
        popupLayer = new FrameLayout(this);
        popupLayer.setVisibility(View.GONE);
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
        list.setPadding(dp(14), dp(8), dp(14), dp(16));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(list, new ViewGroup.LayoutParams(-1, -2));
        stage.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        buildComposer();

        ai = new ChatGptWeb(this, webLayer, popupLayer);
        ai.start(java.util.Collections.singletonList(id));
        welcome();
        UI.postDelayed(poll, 800);
    }

    // ---------- pieces of the screen ----------

    private void buildHeader() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(BG);
        bar.setPadding(dp(4), 0, dp(4), 0);
        TextView back = icon("←", v -> onBackPressed());
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(52)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        mid.setOnClickListener(v -> chooseAi());
        title = new TextView(this);
        title.setTextColor(TEXT);
        title.setTextSize(17);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        sub = new TextView(this);
        sub.setTextColor(MUTED);
        sub.setTextSize(12);
        mid.addView(title);
        mid.addView(sub);
        bar.addView(mid, new LinearLayout.LayoutParams(0, dp(52), 1f));
        bar.addView(icon("＋", v -> newChat()), new LinearLayout.LayoutParams(dp(44), dp(52)));
        bar.addView(icon("👁", v -> { if (pageMode) chatMode(); else pageMode(); }), new LinearLayout.LayoutParams(dp(44), dp(52)));
        screen.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        View line = new View(this);
        line.setBackgroundColor(0xFF3A3935);
        screen.addView(line, new LinearLayout.LayoutParams(-1, 1));
        header();
    }

    private void header() {
        String name = AiProvider.name(main);
        for (String[] a : AiProvider.ALL) if (a[0].equals(id)) name = a[1];
        title.setText(name + " ▾");
        boolean viaApi = id.equals("gemini") && !GeminiApi.key(this).isEmpty();
        boolean ready = viaApi || ai != null && ai.isReady(id);
        sub.setText(ready ? "● সংযুক্ত" : "○ লগইন লাগতে পারে, 👁 চাপুন");
        sub.setTextColor(ready ? 0xFF7BC47F : MUTED);
    }

    private TextView icon(String s, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(TEXT);
        t.setTextSize(21);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(l);
        return t;
    }

    private void buildComposer() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.BOTTOM);
        wrap.setBackgroundColor(BG);
        wrap.setPadding(dp(10), dp(6), dp(10), dp(10));
        input = new EditText(this);
        input.setHint("কিছু জিজ্ঞাসা করুন…");
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setTextSize(16);
        input.setMaxLines(6);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setBackground(Ui.round(this, SURFACE, 24));
        input.setPadding(dp(16), dp(12), dp(16), dp(12));
        wrap.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        sendBtn = new TextView(this);
        sendBtn.setText("↑");
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setTextSize(22);
        sendBtn.setTypeface(Typeface.DEFAULT_BOLD);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setBackground(Ui.round(this, 0xFF5A5954, 24));
        sendBtn.setOnClickListener(v -> send());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(48), dp(48));
        p.leftMargin = dp(8);
        wrap.addView(sendBtn, p);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) {
                sendBtn.setBackground(Ui.round(AiChatActivity.this, e.toString().trim().isEmpty() ? 0xFF5A5954 : ACCENT, 24));
            }
        });
        screen.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
    }

    private void welcome() {
        list.removeAllViews();
        TextView star = new TextView(this);
        star.setText("✺");
        star.setTextColor(ACCENT);
        star.setTextSize(44);
        star.setGravity(Gravity.CENTER);
        star.setPadding(0, dp(70), 0, dp(10));
        list.addView(star, new LinearLayout.LayoutParams(-1, -2));
        TextView hi = new TextView(this);
        hi.setText("আজ কী করতে পারি?");
        hi.setTextColor(TEXT);
        hi.setTextSize(26);
        hi.setTypeface(Typeface.SERIF);
        hi.setGravity(Gravity.CENTER);
        list.addView(hi, new LinearLayout.LayoutParams(-1, -2));
        TextView note = new TextView(this);
        note.setText("সেটিংসে যে AI বাছা আছে, তার উত্তর সব কিছু সহ এখানে দেখা যাবে।\nউপরে নাম চেপে AI বদলান।");
        note.setTextColor(MUTED);
        note.setTextSize(14);
        note.setGravity(Gravity.CENTER);
        note.setPadding(dp(20), dp(12), dp(20), 0);
        list.addView(note, new LinearLayout.LayoutParams(-1, -2));
    }

    // ---------- choosing the AI, a new chat, the real page ----------

    private void chooseAi() {
        final String[] names = new String[AiProvider.ALL.length];
        int cur = 0;
        for (int i = 0; i < names.length; i++) {
            names[i] = AiProvider.ALL[i][1];
            if (AiProvider.ALL[i][0].equals(id)) cur = i;
        }
        new AlertDialog.Builder(this).setTitle("কোন AI")
                .setSingleChoiceItems(names, cur, (d, w) -> {
                    d.dismiss();
                    String pick = AiProvider.ALL[w][0];
                    if (pick.equals(id)) return;
                    main.edit().putString(AiProvider.KEY, pick).apply();      // the same setting the keyboard and the other screens use
                    id = pick;
                    ai.start(java.util.Collections.singletonList(id));
                    drawn = "";
                    welcome();
                    chatMode();
                    header();
                }).show();
    }

    private void newChat() {
        ChatGptWeb.Site s = ai.site(id);
        if (s == null || s.web == null) return;
        if (id.equals("gemini") && !GeminiApi.key(this).isEmpty()) AiFiles.API.clear();
        else s.web.loadUrl(s.home);
        drawn = "";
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
        pageMode = false;
        ai.quietAll();
        screen.setVisibility(View.VISIBLE);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    public void onBackPressed() {
        if (pageMode) {
            if (!ai.onBack(id)) chatMode();
            return;
        }
        super.onBackPressed();
    }

    // ---------- sending ----------

    private boolean viaApi() { return id.equals("gemini") && !GeminiApi.key(this).isEmpty(); }

    private void send() {
        final String msg = input.getText().toString().trim();
        if (msg.isEmpty() || sending) return;
        final String asked = id;
        if (viaApi()) {
            sending = true;
            AiFiles.API.add(new String[]{"me", msg});
            input.setText("");
            drawn = "";
            scan();
            new Thread(() -> {
                String[] err = {""};
                String r = ai.ask("gemini", msg, err, () -> true);
                UI.post(() -> {
                    AiFiles.API.add(new String[]{"ai", r == null ? err[0] : r});
                    sending = false;
                    if (!released) scan();
                });
            }).start();
            return;
        }
        ChatGptWeb.Site s = ai.site(id);
        if (s == null || s.web == null) { toast("AI পেজ খুলছে, একটু পরে আবার চাপুন"); ai.start(java.util.Collections.singletonList(id)); return; }
        sending = true;
        ai.mirror(asked, msg);
        UI.postDelayed(() -> ai.pressSend(asked, ok -> {
            sending = false;
            if (released) return;
            if (ok) { input.setText(""); UI.postDelayed(this::scan, 700); }
            else { toast("পাঠানো গেল না: আগে লগইন করুন"); pageMode(); }
        }), 250);
    }

    // ---------- reading the AI page ----------

    private void scan() {
        if (viaApi()) {
            String state = "api" + AiFiles.API.size();
            if (state.equals(drawn)) return;
            drawn = state;
            list.removeAllViews();
            for (String[] m : AiFiles.API) {
                boolean me = m[0].equals("me");
                JSONArray b = new JSONArray();
                try { b.put(new JSONObject().put("t", "md").put("x", m[1])); } catch (Exception ignored) { }
                turn(null, me, b);
            }
            if (AiFiles.API.isEmpty()) welcome();
            bottom();
            return;
        }
        final String asked = id;
        ChatGptWeb.Site s = ai.site(id);
        if (s == null || s.web == null) return;
        final WebView w = s.web;
        w.evaluateJavascript(AiFiles.HOOK + ";(" + scanJs.trim() + ")('" + asked + "')", v -> {
            if (released || pageMode || !asked.equals(id)) return;
            String json = AiFiles.str(v);
            if (json.isEmpty() || json.equals(drawn)) return;
            JSONArray turns;
            try { turns = new JSONArray(json); } catch (Exception e) { return; }
            if (turns.length() == 0) return;                          // keep the welcome page until there is a chat
            drawn = json;
            boolean atEnd = scroll.getChildAt(0) != null
                    && scroll.getScrollY() + scroll.getHeight() >= scroll.getChildAt(0).getHeight() - dp(80);
            list.removeAllViews();
            for (int i = 0; i < turns.length(); i++) {
                JSONObject t = turns.optJSONObject(i);
                if (t == null) continue;
                JSONArray b = t.optJSONArray("b");
                if (b != null) turn(w, t.optBoolean("me"), b);
            }
            if (atEnd) bottom();
        });
    }

    private void bottom() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    // ---------- drawing ----------

    private void turn(WebView w, boolean me, JSONArray blocks) {
        if (me) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < blocks.length(); i++) {
                JSONObject o = blocks.optJSONObject(i);
                if (o != null && o.optString("t").equals("md")) sb.append(sb.length() > 0 ? "\n" : "").append(o.optString("x"));
            }
            if (sb.length() == 0) return;
            TextView t = new TextView(this);
            t.setText(sb.toString());
            t.setTextColor(TEXT);
            t.setTextSize(16);
            t.setLineSpacing(0, 1.15f);
            t.setTextIsSelectable(true);
            t.setBackground(Ui.round(this, BUBBLE, 18));
            t.setPadding(dp(14), dp(10), dp(14), dp(10));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.gravity = Gravity.END;
            p.topMargin = dp(14);
            p.leftMargin = dp(48);
            list.addView(t, p);
            return;
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = dp(14);
        list.addView(col, cp);
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < blocks.length(); i++) {
            JSONObject o = blocks.optJSONObject(i);
            if (o == null) continue;
            String type = o.optString("t");
            switch (type) {
                case "md": words(col, o.optString("x")); all.append(o.optString("x")).append("\n\n"); break;
                case "code": code(col, o.optString("lang"), o.optString("x")); all.append("```").append(o.optString("lang")).append("\n").append(o.optString("x")).append("\n```\n\n"); break;
                case "table": table(col, o.optJSONArray("rows")); break;
                case "img": picture(col, w, o.optString("u")); break;
                case "card": card(col, w, o); break;
                default: file(col, w, o); break;
            }
        }
        if (col.getChildCount() == 0) { list.removeView(col); return; }
        // under the answer: copy / share
        LinearLayout acts = new LinearLayout(this);
        final String whole = all.toString().trim();
        if (!whole.isEmpty()) {
            acts.addView(action("⧉ কপি", v -> { copy(whole); toast("কপি হয়েছে"); }));
            acts.addView(action("↗ শেয়ার", v -> {
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, whole);
                startActivity(Intent.createChooser(i, "শেয়ার"));
            }));
            TextView star = new TextView(this);
            star.setText("✺");
            star.setTextColor(ACCENT);
            star.setTextSize(18);
            star.setPadding(dp(14), 0, 0, 0);
            acts.addView(star);
            col.addView(acts, new LinearLayout.LayoutParams(-2, dp(36)));
        }
    }

    private TextView action(String label, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(MUTED);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(0, 0, dp(16), 0);
        t.setOnClickListener(l);
        return t;
    }

    private void words(LinearLayout col, String md) {
        if (md.trim().isEmpty()) return;
        TextView t = new TextView(this);
        t.setText(Md.render(this, md, LINK));
        t.setTextColor(TEXT);
        t.setTextSize(16.5f);
        t.setLineSpacing(0, 1.25f);
        t.setTypeface(Typeface.SERIF);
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
        if (lw.equals("html") || lw.equals("svg") || (lw.isEmpty() && src.trim().toLowerCase().startsWith("<!doctype html"))) {
            TextView pv = action("▶ প্রিভিউ", v -> preview(src, lw.equals("svg")));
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
        body.setText(src);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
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

    private void preview(String src, boolean svg) {
        WebView wv = new WebView(this);
        wv.getSettings().setJavaScriptEnabled(true);
        wv.getSettings().setAllowFileAccess(false);
        wv.setBackgroundColor(Color.WHITE);
        String page = svg ? "<html><body style='margin:0;background:#fff'>" + src + "</body></html>" : src;
        wv.loadDataWithBaseURL("https://preview.local/", page, "text/html", "UTF-8", null);
        AlertDialog d = new AlertDialog.Builder(this).setTitle("প্রিভিউ").setView(wv).setPositiveButton("বন্ধ", null).create();
        d.setOnDismissListener(x -> wv.destroy());
        d.show();
        if (d.getWindow() != null) d.getWindow().setLayout(-1, (int) (getResources().getDisplayMetrics().heightPixels * 0.8f));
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
                t.setText(Md.render(this, cells.optString(c), LINK));
                t.setTextColor(TEXT);
                t.setTextSize(14);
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
            ImageView big = new ImageView(this);
            big.setImageBitmap(bmp);
            big.setBackgroundColor(Color.BLACK);
            big.setScaleType(ImageView.ScaleType.FIT_CENTER);
            new AlertDialog.Builder(this).setView(big).setPositiveButton("বন্ধ", null).show();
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
        final String type = o.optString("t"), u = o.optString("u"), n = o.optString("n");
        TextView t = chip("📎 " + (n.isEmpty() ? "ফাইল" : n) + "   ⬇");
        t.setOnClickListener(v -> {
            if (w == null) return;
            toast("ডাউনলোড হচ্ছে…");
            if (type.equals("file")) { AiFiles.fetchAndSave(this, w, u, n, host); return; }
            w.evaluateJavascript(AiFiles.HOOK + "window.__rf.dl=[];window.__rf.cap=1;var b=document.querySelector('[data-rf=\"" + u + "\"]');if(b)b.click();", null);
            waitClick(w, 0);
        });
        col.addView(t, rowLp(6));
    }

    /** a download button builds its link only after the click */
    private void waitClick(final WebView w, final int tries) {
        UI.postDelayed(() -> {
            if (released) return;
            w.evaluateJavascript("(window.__rf&&window.__rf.dl.length)?JSON.stringify(window.__rf.dl.shift()):''", v -> {
                try {
                    if (!AiFiles.str(v).isEmpty() || tries >= 14) w.evaluateJavascript("window.__rf&&(window.__rf.cap=0)", null);
                    JSONObject d = new JSONObject(AiFiles.str(v));
                    AiFiles.fetchAndSave(this, w, d.getString("u"), d.optString("n"), host);
                } catch (Exception e) {
                    if (tries < 14) waitClick(w, tries + 1);
                    else toast("Downloads দেখুন; না থাকলে 👁 চেপে পেজ থেকে নামান");
                }
            });
        }, 500);
    }

    private TextView chip(String s) {
        TextView t = new TextView(this);
        t.setText(s);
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
        released = true;
        UI.removeCallbacks(poll);
        if (ai != null) ai.destroy();
        super.onDestroy();
    }
}
