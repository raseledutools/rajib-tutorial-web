package com.rajibtutorial.ytpremium;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.graphics.drawable.GradientDrawable;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Opens a web version of a messaging app (Telegram Web, WhatsApp Web) full screen.
 * Extras: "url", "title", "desktop" (true = desktop browser identity, needed by WhatsApp Web), "hosts" (comma list of host suffixes that stay inside the app).
 * Login lives in the WebView cookies / storage, so it is kept between launches. No push notifications: a WebView cannot receive them.
 */
public class WebAppActivity extends Activity {
    private static final int REQ_FILE = 7801, REQ_PERM = 7802;
    private static final String DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    private FrameLayout root;
    private WebView web;
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;
    private WebChromeClient chrome;
    private ValueCallback<Uri[]> chooser;
    private PermissionRequest pendingPerm;
    private String[] hosts = new String[0];
    private boolean phoneView;
    private boolean phoneLayout = true;
    private View sidePanel;
    // ── AI layer (button-only: nothing is read or sent to the AI until the person taps) ──
    private SharedPreferences sp;
    private ChatGptWeb ai;
    private FrameLayout aiLayer, popupLayer;
    private TextView aiFab, aiDone;
    private final java.util.concurrent.atomic.AtomicBoolean aiLock = new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final String[][] TONES = {
        {"natural", "Natural (default)"}, {"funny", "Funny"}, {"formal", "Formal"}, {"short", "Short"}, {"support", "Supportive"}
    };
    private static final String[][] LANGS = {
        {"auto", "Auto (chat er moto)"}, {"bn", "Bangla"}, {"en", "English"}, {"mix", "Bangla + English mix"}
    };
    // Phone view for desktop-only sites (WhatsApp Web): keep the viewport at the phone width, forever (the page re-writes it),
    // let nothing force a desktop minimum width, and give the chat list / chat pane the whole screen.
    // key, button label, how the reply should sound
    private static final String[][] REPLY_TYPES = {
        {"formal", "🎩 Formal", "polite, respectful and formal"},
        {"informal", "😎 Informal", "casual and friendly, like talking to a close friend"},
        {"funny", "😂 Joke", "funny: a light joke or witty one-liner, never mean or offensive"},
        {"sweet", "💖 Sweet", "warm, caring and affectionate"},
        {"short", "⚡ Short", "very short, 3-8 words"},
        {"agree", "👍 Agree", "agree / confirm / say okay in a natural way"},
        {"decline", "🙅 Polite no", "politely say no or decline without hurting the other person"},
        {"support", "🤝 Support", "encouraging, supportive and comforting"},
        {"sarcastic", "😏 Sarcastic", "playfully sarcastic and witty, not hurtful"}
    };
    private static final int[][] CHIP_COLORS = {
        {0xFF7C4DFF, 0xFF448AFF}, {0xFF00B8D4, 0xFF2979FF}, {0xFFD500F9, 0xFF7C4DFF}, {0xFFFF4081, 0xFF7C4DFF}, {0xFF2979FF, 0xFF00E5FF}
    };
    private String replyType;                                   // set by a chip, used once by the next "reply" action
    private LinearLayout aiPanel;

    private static final String VP_JS = "(function(){if(window.__ytpVp)return;window.__ytpVp=1;"
        + "function fix(){var m=document.querySelector('meta[name=viewport]');"
        + "if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m);}"
        + "var c='width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no';if(m.content!==c)m.content=c;"
        + "if(!document.getElementById('ytp-phone')){var s=document.createElement('style');s.id='ytp-phone';"
        + "s.textContent='html,body{min-width:0!important;max-width:100vw!important;overflow-x:hidden!important}"
        + "#app,#app>div{min-width:0!important;max-width:100vw!important}';(document.head||document.documentElement).appendChild(s);}}"
        + "fix();try{new MutationObserver(fix).observe(document.documentElement,{childList:true,subtree:true,attributes:true,attributeFilter:['content']});}catch(e){}"
        + "setInterval(fix,1500);})()";

    private void forcePhoneView() {
        if (!phoneView || web == null) return;
        web.evaluateJavascript(VP_JS, null);
        final String wa = readAsset("wa-phone.js");
        web.evaluateJavascript(wa, null);
        web.postDelayed(() -> { if (web != null) web.evaluateJavascript(wa, null); }, 3000);
        web.postDelayed(() -> { if (web != null) web.evaluateJavascript(VP_JS, null); }, 800);
        web.postDelayed(() -> { if (web != null) web.evaluateJavascript(VP_JS, null); }, 3000);
    }

    @SuppressLint({"SetJavaScriptEnabled"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Kids.on(this)) {
            Toast.makeText(this, "Kids mode is ON — this is not available", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Intent in = getIntent();
        String url = in == null ? null : in.getStringExtra("url");
        if (url == null) { finish(); return; }
        final boolean desktop = in.getBooleanExtra("desktop", false);
        String h = in.getStringExtra("hosts");
        if (h != null && !h.isEmpty()) hosts = h.toLowerCase(Locale.ROOT).split(",");
        String title = in.getStringExtra("title");
        if (title != null) setTitle(title);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);
        setContentView(root);
        try {
            getWindow().setStatusBarColor(Color.WHITE);
            getWindow().setNavigationBarColor(Color.WHITE);
            if (Build.VERSION.SDK_INT >= 26) root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            else if (Build.VERSION.SDK_INT >= 23) root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        } catch (Exception ignored) { }

        web = new WebView(this);
        web.setBackgroundColor(Color.WHITE);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setAllowFileAccess(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        phoneView = desktop;
        if (desktop) {                                          // WhatsApp Web refuses phone browsers: look like a desktop Chrome and show the wide page
            s.setUserAgentString(DESKTOP_UA);
            s.setUseWideViewPort(true);                         // obey <meta viewport>: VP_JS keeps it at device-width, so the site uses its own phone-style layout
            s.setLoadWithOverviewMode(false);
            web.setInitialScale(0);
            s.setSupportZoom(false);
        } else {
            s.setUserAgentString(WebSettings.getDefaultUserAgent(this).replace("; wv", "").replaceAll("\\s+Version/[0-9.]+", ""));
            s.setSupportZoom(false);
        }
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String sc = u.getScheme();
                if (sc == null || !(sc.equals("https") || sc.equals("http"))) return true;
                if (inApp(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }   // other sites open in the browser
                return true;
            }

            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) { forcePhoneView(); }

            @Override
            public void onPageCommitVisible(WebView v, String url) { forcePhoneView(); }

            @Override
            public void onPageFinished(WebView v, String url) { CookieManager.getInstance().flush(); forcePhoneView(); embedAiButton(); }
        });

        chrome = new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest req) {          // microphone / camera for voice messages, calls, photos
                runOnUiThread(() -> handlePerm(req));
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback cb) {
                if (customView != null) { cb.onCustomViewHidden(); return; }
                customView = view;
                customCb = cb;
                web.setVisibility(View.GONE);
                root.addView(view, new FrameLayout.LayoutParams(-1, -1));
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;
                root.removeView(customView);
                web.setVisibility(View.VISIBLE);
                if (customCb != null) customCb.onCustomViewHidden();
                customView = null;
                customCb = null;
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = cb;
                try {
                    startActivityForResult(params.createIntent(), REQ_FILE);
                } catch (Exception e) {
                    chooser = null;
                    return false;
                }
                return true;
            }
        };
        web.setWebChromeClient(chrome);

        if (b != null) web.restoreState(b);
        else web.loadUrl(url);
        if (desktop && b == null)
            Toast.makeText(this, "QR / phone number diye login: onno phone er WhatsApp > Linked devices", Toast.LENGTH_LONG).show();
        sp = getSharedPreferences("ytp", MODE_PRIVATE);
        initAiButton();
        if (desktop) addSideHandle();
        root.postDelayed(() -> {                                 // load the AI page early, so its saved login is ready before the first tap
            if (!isFinishing() && web != null) ai().start(java.util.Collections.singletonList(AiProvider.id(sp)));
        }, 4000);
    }

    // ═════════════ AI: Smart reply, Polish, TL;DR, Bangla, Scam check, Fact-check ═════════════

    /** small tab on the left edge: side panel with the real ChatGPT page, AI menu and view switch */
    private void addSideHandle() {
        TextView h = chip("›", 0xCC7C4DFF, 0xCC448AFF, 16, v -> showSidePanel());
        h.setPadding(0, 0, 0, 0);
        root.addView(h, new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 56), Gravity.START | Gravity.CENTER_VERTICAL));
    }

    private void showSidePanel() {
        final FrameLayout shade = new FrameLayout(this);
        shade.setBackgroundColor(0x88000000);
        shade.setOnClickListener(v -> root.removeView(shade));
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackgroundColor(0xFF140F2E);
        p.setClickable(true);
        p.setPadding(Ui.dp(this, 12), Ui.dp(this, 40), Ui.dp(this, 12), Ui.dp(this, 12));
        final String[] names = {"💬 ChatGPT (login / open)", "🤖 AI menu", "📱 Phone / PC view", "🔄 Reload", "⌨ AI Keyboard chalu koro"};
        for (int i = 0; i < names.length; i++) {
            final int n = i;
            TextView t = chip(names[i], 0xFF2B2250, 0xFF3A2F6B, 14, v -> {
                root.removeView(shade);
                if (n == 0) { sp.edit().putString(AiProvider.KEY, "chatgpt").apply(); showAiLogin(); }
                else if (n == 1) showAiMenu();
                else if (n == 2) { phoneLayout = !phoneLayout; web.evaluateJavascript("window.__ytpPhone&&window.__ytpPhone(" + phoneLayout + ")", null); }
                else if (n == 3) web.reload();
                else startActivity(new Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS));
            });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
            l.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            p.addView(t, l);
        }
        shade.addView(p, new FrameLayout.LayoutParams(Ui.dp(this, 250), -1, Gravity.START));
        sidePanel = shade;
        root.addView(shade, new FrameLayout.LayoutParams(-1, -1));
    }

    private ChatGptWeb ai() {
        if (ai == null) {
            aiLayer = new FrameLayout(this);
            root.addView(aiLayer, 0, new FrameLayout.LayoutParams(-1, -1));        // behind the chat page, works in the background
            popupLayer = new FrameLayout(this);
            popupLayer.setVisibility(View.GONE);
            root.addView(popupLayer, new FrameLayout.LayoutParams(-1, -1));
            ai = new ChatGptWeb(this, aiLayer, popupLayer);
        }
        return ai;
    }

    /** the AI button lives inside the chat's own message bar (chat-ai.js puts it there); this is only the bridge it taps */
    private void initAiButton() {
        web.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface public void open() { runOnUiThread(WebAppActivity.this::toggleAiPanel); }
            @android.webkit.JavascriptInterface public void menu() { runOnUiThread(WebAppActivity.this::showAiMenu); }
        }, "YtpAi");
        embedAiButton();
    }

    private void embedAiButton() {
        if (web == null) return;
        final String js = readAsset("chat-ai.js") + ";window.__ytpEmbed&&window.__ytpEmbed()";
        web.evaluateJavascript(js, null);
        web.postDelayed(() -> { if (web != null) web.evaluateJavascript(js, null); }, 1500);
        web.postDelayed(() -> { if (web != null) web.evaluateJavascript(js, null); }, 5000);
    }

    private void aiBusy(boolean on) {
        if (web != null) web.evaluateJavascript("window.__ytpEmbedBusy&&window.__ytpEmbedBusy(" + on + ")", null);
    }

    // ═════════════ AI reply panel: pick the kind of reply, the AI answers in a Bangla + English mix ═════════════

    private TextView chip(String label, int c1, int c2, float textSp, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(textSp);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(Ui.dp(this, 6), Ui.dp(this, 11), Ui.dp(this, 6), Ui.dp(this, 11));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{c1, c2});
        g.setCornerRadius(Ui.dp(this, 20));
        g.setStroke(Ui.dp(this, 1), 0x55FFFFFF);
        t.setBackground(g);
        t.setOnClickListener(l);
        return t;
    }

    private void toggleAiPanel() {
        if (aiPanel != null && aiPanel.getParent() != null) hideAiPanel(); else showAiPanel();
    }

    private void hideAiPanel() {
        if (aiPanel != null && aiPanel.getParent() != null) root.removeView(aiPanel);
        if (aiFab != null) aiFab.setVisibility(View.VISIBLE);
    }

    private void showAiPanel() {
        hideAiPanel();
        final int d8 = Ui.dp(this, 8), d4 = Ui.dp(this, 4);
        aiPanel = new LinearLayout(this);
        aiPanel.setOrientation(LinearLayout.VERTICAL);
        aiPanel.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 16));
        float r = Ui.dp(this, 24);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xF51E1640, 0xF50C1024});
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        bg.setStroke(Ui.dp(this, 1), 0x557C4DFF);
        aiPanel.setBackground(bg);
        aiPanel.setElevation(Ui.dp(this, 16));
        aiPanel.setClickable(true);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(this);
        t1.setText("✨ AI Reply");
        t1.setTextColor(Color.WHITE);
        t1.setTextSize(18);
        t1.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        TextView t2 = new TextView(this);
        t2.setText("Last messages + photos → Bangla-English mix reply");
        t2.setTextColor(0xFFB9B3E6);
        t2.setTextSize(12);
        titles.addView(t1);
        titles.addView(t2);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView x = new TextView(this);
        x.setText("✕");
        x.setTextColor(0xFFB9B3E6);
        x.setTextSize(20);
        x.setPadding(d8 * 2, d8, d8, d8);
        x.setOnClickListener(v -> hideAiPanel());
        head.addView(x);
        aiPanel.addView(head, new LinearLayout.LayoutParams(-1, -2));

        final TextView photos = chip(photosLabel(), 0xFF2B2250, 0xFF2B2250, 12, null);
        photos.setOnClickListener(v -> { sp.edit().putBoolean("chatImgs", !sp.getBoolean("chatImgs", true)).apply(); photos.setText(photosLabel()); });
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-2, -2);
        pl.setMargins(0, d8, 0, d8);
        aiPanel.addView(photos, pl);

        LinearLayout row = null;
        for (int i = 0; i < REPLY_TYPES.length; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                aiPanel.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            final String key = REPLY_TYPES[i][0];
            int[] c = CHIP_COLORS[i % CHIP_COLORS.length];
            TextView ch = chip(REPLY_TYPES[i][1], c[0], c[1], 14, v -> { hideAiPanel(); replyType = key; aiAction("reply"); });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
            cl.setMargins(d4, d4, d4, d4);
            row.addView(ch, cl);
        }

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        String[][] tl = {{"📝 TL;DR", "tldr"}, {"🔤 Bujhao", "bn"}, {"🛡 Scam", "scam"}, {"⚙ More", "menu"}};
        for (final String[] it : tl) {
            TextView tv = chip(it[0], 0xFF2B2250, 0xFF3A2F6B, 12, v -> { hideAiPanel(); if ("menu".equals(it[1])) showAiMenu(); else aiAction(it[1]); });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
            cl.setMargins(d4, d8, d4, 0);
            tools.addView(tv, cl);
        }
        aiPanel.addView(tools, new LinearLayout.LayoutParams(-1, -2));

        root.addView(aiPanel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        if (aiFab != null) aiFab.setVisibility(View.GONE);
    }

    private String photosLabel() { return sp.getBoolean("chatImgs", true) ? "📷 Photos: ON (sent to AI)" : "📷 Photos: OFF"; }

    private String readAsset(String name) {
        try (java.io.InputStream in = getAssets().open(name)) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    private static String jsStr(String v) {
        if (v == null || v.equals("null")) return "";
        try {
            Object o = new JSONTokener(v).nextValue();
            return o == null || o == JSONObject.NULL ? "" : String.valueOf(o);
        } catch (Exception e) { return ""; }
    }

    private int dlg() { return android.R.style.Theme_DeviceDefault_Light_Dialog_Alert; }

    private void aiToast(String m) { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); }

    private String styleLine() {
        String t = sp.getString("chatTone", "natural"), l = sp.getString("chatLang", "auto");
        StringBuilder s = new StringBuilder();
        if (t.equals("funny")) s.append("Tone: light, witty and funny, never mean. ");
        else if (t.equals("formal")) s.append("Tone: polite and formal. ");
        else if (t.equals("short")) s.append("Tone: very short, 3-10 words. ");
        else if (t.equals("support")) s.append("Tone: warm, encouraging and supportive. ");
        if (l.equals("bn")) s.append("Language: Bangla script only. ");
        else if (l.equals("en")) s.append("Language: English only. ");
        else if (l.equals("mix")) s.append("Language: natural mix of Bangla and English. ");
        if (s.length() > 0) s.insert(0, "\nStyle settings (these override any earlier length/language instruction): ");
        return s.toString();
    }

    /** act: reply, polish, tldr, bn, scam, fact. The chat is read ONLY now, because the person tapped. */
    private void aiAction(final String act) {
        if (web == null) return;
        if (aiLock.get()) { replyType = null; aiToast("AI ekhon bishto, ektu por abar chapo"); return; }
        final boolean wantImg = "reply".equals(act) && sp.getBoolean("chatImgs", true);
        web.evaluateJavascript(readAsset("chat-ai.js") + ";window.__ytpChat(" + wantImg + ")", v -> {
            try { handleGrab(act, new JSONObject(jsStr(v))); }
            catch (Exception e) { replyType = null; aiToast("Chat porte parini. Age ekta chat kholo, tarpor abar chapo"); }
        });
    }

    private void handleGrab(String act, JSONObject o) {
        JSONArray chat = o.optJSONArray("chat");
        JSONArray links = o.optJSONArray("links");
        String box = o.optString("boxText").trim();
        String st = styleLine();
        StringBuilder sb = new StringBuilder();
        if (chat != null) for (int i = 0; i < chat.length(); i++) sb.append("- ").append(chat.optString(i).replace('\n', ' ')).append("\n");
        String content = sb.toString().trim();

        if ("polish".equals(act)) {
            if (box.length() < 2) { aiToast("Age message box e kichu likho, tarpor Polish chapo"); return; }
            runTask("Polish this chat message I wrote. Keep my meaning and my language, fix grammar and spelling, make it natural. Reply with ONLY the message text.\n\n" + box + st, this::fillBox, true);
            return;
        }
        if (content.length() < 5) { aiToast("Age chat ta khulo, tarpor abar chapo"); return; }
        switch (act) {
            case "tldr":
                runTask("Summarize the following chat in Bangla (Bangla script): 3-5 short bullet points - what was discussed, decisions, and anything I need to answer. 'Me' is me, 'Them' is the other side. Reply with ONLY the summary.\n\n" + content, r -> showResult("📝 Chat TL;DR", r), false);
                return;
            case "bn":
                runTask("Translate the following chat into simple Bangla (Bangla script) and explain what it means. If it is already Bangla, give a one-line gist. Reply with ONLY the Bangla text.\n\n" + content, r -> showResult("🔤 Bangla te", r), false);
                return;
            case "scam": {
                StringBuilder lk = new StringBuilder();
                if (links != null) for (int i = 0; i < links.length(); i++) lk.append(links.optString(i)).append("\n");
                runTask("Is this chat likely a scam, phishing or fraud? You cannot open links, so judge from the text and the link patterns. Answer in Bangla: first line the verdict (Scam / Suspicious / Probably safe), then 2-4 short reasons, then what I should do.\n\n" + content
                    + (lk.length() > 0 ? "\n\nLINKS:\n" + lk : ""), r -> showResult("🛡 Scam check", r), false);
                return;
            }
            case "fact":
                runTask("Fact-check the main claim(s) in the following. Answer in Bangla. For each claim: Sotti / Mithya / Mishro / Jachai kora jay ni, with a short reason. Say clearly when you are unsure or your information may be outdated.\n\n" + content,
                    r -> showResult("🔎 Fact-check", r + "\n\n⚠ " + AiProvider.name(sp) + " vul dite pare - jachai korun (nirbhorjogyo source dekhun)."), false);
                return;
            default: {
                final String rt = replyType;
                replyType = null;
                java.util.ArrayList<String> imgs = new java.util.ArrayList<>();
                JSONArray ia = o.optJSONArray("images");
                if (ia != null) for (int i = 0; i < ia.length(); i++) if (!ia.optString(i).isEmpty()) imgs.add(ia.optString(i));
                String how = null;
                if (rt != null) for (String[] t : REPLY_TYPES) if (t[0].equals(rt)) how = t[2];
                if (how == null) {
                    runTask("Below are the last messages of a chat (oldest to newest; 'Me' is me, 'Them' is the other person; the last one is most likely from them). Suggest ONE reply I can send. Match the chat's language and tone, sound like a real person, 1-2 short sentences, no AI-sounding phrases. Reply with ONLY the message text.\n\n" + content + st, this::fillBox, true);
                    return;
                }
                runTask("Below are the last messages of a chat (oldest to newest; 'Me' is me, 'Them' is the other person; the last one is most likely from them; [photo] marks a photo)."
                    + (imgs.isEmpty() ? "" : " The photo(s) from this chat are attached to this message: look at them and use what they show.")
                    + " Write ONE reply that I can send to the last message.\nReply style: " + how + ".\n"
                    + "Language: a natural mix of Bangla and English, the way young Bangladeshis really chat. Use the same script the chat uses (Bangla script or Roman letters).\n"
                    + "1-3 short sentences, sound like a real person, no AI-sounding phrases, no quotation marks, no explanation. Reply with ONLY the message text.\n\n" + content, this::fillBox, true, imgs);
            }
        }
    }

    private static String tidy(String r) {
        return r == null ? "" : r.trim().replaceAll("^[\"“”']+|[\"“”']+$", "").trim();
    }

    private void runTask(final String prompt, final java.util.function.Consumer<String> onOk, final boolean draft) {
        runTask(prompt, onOk, draft, null);
    }

    private void runTask(final String prompt, final java.util.function.Consumer<String> onOk, final boolean draft, final java.util.List<String> images) {
        if (!aiLock.compareAndSet(false, true)) { aiToast("AI ekhon bishto, ektu por abar chapo"); return; }
        Toast.makeText(this, "AI bhabche…", Toast.LENGTH_SHORT).show();
        aiBusy(true);
        final ChatGptWeb a = ai();
        final String id = AiProvider.id(sp);
        new Thread(() -> {
            ChatGptWeb.Alive alive = () -> !isFinishing();
            String[] err = {""};
            String reply = null;
            String pe = a.prepare(id, alive);
            if (pe == null && images != null) {                  // chat photos go to the AI together with the question
                for (String img : images) {
                    pe = a.attachImage(id, img, "image/jpeg", alive);
                    if (pe != null) break;
                    try { Thread.sleep(1200); } catch (InterruptedException ignored) { }
                }
            }
            if (pe == null) reply = a.ask(id, prompt, err, alive);
            else err[0] = pe;
            final String r = reply == null ? null : (draft ? tidy(reply) : reply.trim());
            final String e = err[0];
            runOnUiThread(() -> {
                aiLock.set(false);
                aiBusy(false);
                if (isFinishing()) return;
                if (r == null || r.isEmpty()) aiError(e);
                else onOk.accept(r);
            });
        }).start();
    }

    private void aiError(String msg) {
        new AlertDialog.Builder(this, dlg())
            .setTitle(AiProvider.name(sp) + " theke uttor ashe ni")
            .setMessage((msg == null || msg.isEmpty() ? "Unknown error" : msg) + "\n\nProthom bar " + AiProvider.name(sp) + " e login lagbe (🤖 e long-press > AI login).")
            .setPositiveButton("AI login", (d, w) -> showAiLogin())
            .setNegativeButton("Close", null).show();
    }

    /** the draft goes into the message box; it is NOT sent, the person taps Send */
    private void fillBox(String text) {
        if (text == null || text.isEmpty() || web == null) return;
        try {
            ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("reply", text));
        } catch (Exception ignored) { }
        web.evaluateJavascript(readAsset("chat-ai.js") + ";window.__ytpFill(" + JSONObject.quote(text) + ")", v -> {
            if (!"typed".equals(jsStr(v))) Toast.makeText(this, "Message box paini. Reply copy kora ache, box e paste koro", Toast.LENGTH_LONG).show();
        });
    }

    private void showResult(final String title, final String body) {
        new AlertDialog.Builder(this, dlg()).setTitle(title).setMessage(body)
            .setPositiveButton("Copy", (d, w) -> {
                try { ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("ai", body)); } catch (Exception ignored) { }
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Close", null).show();
    }

    private void showAiMenu() {
        String tn = "", ln = "";
        for (String[] t : TONES) if (t[0].equals(sp.getString("chatTone", "natural"))) tn = t[1];
        for (String[] l : LANGS) if (l[0].equals(sp.getString("chatLang", "auto"))) ln = l[1];
        final String[] items = {"✍ Smart reply (draft)", "✨ Polish my message", "🎭 Tone: " + tn, "🌐 Language: " + ln, "📝 Chat TL;DR",
                                "🔤 Bangla te bujhao", "🛡 Scam check", "🔎 Fact-check", "🧩 AI provider: " + AiProvider.name(sp), "🔑 AI login (" + AiProvider.name(sp) + ")"};
        new AlertDialog.Builder(this, dlg()).setTitle("🤖 AI").setItems(items, (d, w) -> {
            switch (w) {
                case 0: aiAction("reply"); break;
                case 1: aiAction("polish"); break;
                case 2: pickPref("🎭 Tone", TONES, "chatTone", "natural"); break;
                case 3: pickPref("🌐 Language", LANGS, "chatLang", "auto"); break;
                case 4: aiAction("tldr"); break;
                case 5: aiAction("bn"); break;
                case 6: aiAction("scam"); break;
                case 7: aiAction("fact"); break;
                case 8: pickProvider(); break;
                default: showAiLogin();
            }
        }).show();
    }

    private void pickPref(String title, final String[][] opts, final String key, String def) {
        String cur = sp.getString(key, def);
        String[] names = new String[opts.length];
        int idx = 0;
        for (int i = 0; i < opts.length; i++) { names[i] = opts[i][1]; if (opts[i][0].equals(cur)) idx = i; }
        new AlertDialog.Builder(this, dlg()).setTitle(title).setSingleChoiceItems(names, idx, (d, w) -> {
            sp.edit().putString(key, opts[w][0]).apply();
            d.dismiss();
            Toast.makeText(this, "Save hoyeche: " + opts[w][1], Toast.LENGTH_SHORT).show();
        }).show();
    }

    private void pickProvider() {
        String cur = AiProvider.id(sp);
        final String[] names = new String[AiProvider.ALL.length];
        int idx = 0;
        for (int i = 0; i < names.length; i++) { names[i] = AiProvider.ALL[i][1]; if (AiProvider.ALL[i][0].equals(cur)) idx = i; }
        new AlertDialog.Builder(this, dlg()).setTitle("🧩 AI provider").setSingleChoiceItems(names, idx, (d, w) -> {
            sp.edit().putString(AiProvider.KEY, AiProvider.ALL[w][0]).apply();
            d.dismiss();
            Toast.makeText(this, names[w] + " select kora hoyeche. Prothom bar login lagbe (🔑 AI login)", Toast.LENGTH_LONG).show();
        }).show();
    }

    private void showAiLogin() {
        ChatGptWeb a = ai();
        a.start(java.util.Collections.singletonList(AiProvider.id(sp)));
        a.show(AiProvider.id(sp));
        aiLayer.bringToFront();
        popupLayer.bringToFront();
        if (aiDone == null) {
            aiDone = new TextView(this);
            aiDone.setText("✓ " + AiProvider.name(sp) + " login hoye gese");
            aiDone.setTextColor(Color.WHITE);
            aiDone.setTextSize(13);
            aiDone.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            aiDone.setGravity(Gravity.CENTER);
            aiDone.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
            aiDone.setBackground(Ui.round(this, 0xF01877F2, 18));
            aiDone.setOnClickListener(v -> hideAiLogin());
            FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, Ui.dp(this, 36), Gravity.TOP | Gravity.END);
            l.setMargins(0, Ui.dp(this, 10), Ui.dp(this, 10), 0);
            root.addView(aiDone, l);
        }
        aiDone.bringToFront();
    }

    private void hideAiLogin() {
        if (ai == null) return;
        ai.quietAll();
        ai.closePopup();
        root.removeView(aiLayer);
        root.addView(aiLayer, 0, new FrameLayout.LayoutParams(-1, -1));
        if (aiDone != null) { root.removeView(aiDone); aiDone = null; }
        ai.flush();
        if (aiFab != null) aiFab.bringToFront();
        Toast.makeText(this, AiProvider.name(sp) + " login save hoyeche. Ekhon chat e 🤖 chapo", Toast.LENGTH_LONG).show();
    }

    private boolean inApp(String host) {
        String h = host == null ? "" : host.toLowerCase(Locale.ROOT);
        for (String x : hosts) {
            x = x.trim();
            if (!x.isEmpty() && (h.equals(x) || h.endsWith("." + x))) return true;
        }
        return false;
    }

    private void handlePerm(PermissionRequest req) {
        ArrayList<String> need = new ArrayList<>();
        for (String r : req.getResources()) {
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r) && !has(android.Manifest.permission.RECORD_AUDIO)) need.add(android.Manifest.permission.RECORD_AUDIO);
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r) && !has(android.Manifest.permission.CAMERA)) need.add(android.Manifest.permission.CAMERA);
        }
        if (need.isEmpty() || Build.VERSION.SDK_INT < 23) { req.grant(req.getResources()); return; }
        if (pendingPerm != null) pendingPerm.deny();
        pendingPerm = req;
        requestPermissions(need.toArray(new String[0]), REQ_PERM);
    }

    private boolean has(String p) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code != REQ_PERM || pendingPerm == null) return;
        PermissionRequest r = pendingPerm;
        pendingPerm = null;
        boolean ok = true;
        for (int g : res) if (g != PackageManager.PERMISSION_GRANTED) ok = false;
        if (ok) r.grant(r.getResources()); else r.deny();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE) {
            if (chooser != null) chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            chooser = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onBackPressed() {
        if (customView != null) { chrome.onHideCustomView(); return; }
        if (aiPanel != null && aiPanel.getParent() != null) { hideAiPanel(); return; }
        if (aiDone != null) { if (ai != null && ai.onBack(AiProvider.id(sp))) return; hideAiLogin(); return; }
        if (sidePanel != null && sidePanel.getParent() != null) { root.removeView(sidePanel); return; }
        if (web != null && phoneView) {                          // open chat -> chat list first
            web.evaluateJavascript("!!(window.__ytpBack&&window.__ytpBack())", v -> {
                if ("true".equals(v) || isFinishing()) return;
                if (web != null && web.canGoBack()) web.goBack(); else finish();
            });
            return;
        }
        if (web != null && web.canGoBack()) { web.goBack(); return; }
        super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); if (web != null) web.saveState(out); }
    @Override protected void onPause() { if (web != null) web.onPause(); CookieManager.getInstance().flush(); super.onPause(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }

    @Override
    protected void onDestroy() {
        if (ai != null) { ai.destroy(); ai = null; }
        if (web != null) {
            if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
            web.stopLoading();
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
