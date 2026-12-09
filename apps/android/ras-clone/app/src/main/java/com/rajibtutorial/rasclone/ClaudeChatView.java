package com.rajibtutorial.rasclone;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.List;

/**
 * Our own "Chat with Claude" screen as one reusable view (used full screen and in the floating window).
 * The words go through a hidden claude.ai page that injected JavaScript drives; the login of the chosen
 * account is put into that page before it loads.
 */
class ClaudeChatView extends FrameLayout {

    interface Host {
        void onMic();
    }

    private static final String SITE = "https://claude.ai";
    private static final String HOME = "https://claude.ai/new";

    private static final int BG = 0xFF131313;
    private static final int USER_BUBBLE = 0xFF2A2A2A;
    private static final int PILL = 0xFF1F1F1F;
    private static final int ORANGE = 0xFFD97757;

    /** Injected into claude.ai: types into the page's chat box, clicks send, streams the reply back. */
    private static final String PAGE_JS = "\n"
            + "(function(){if(window.rcSend)return;\n"
            + "function ed(){return document.querySelector('div[contenteditable=\"true\"].ProseMirror')||document.querySelector('[contenteditable=\"true\"]')||document.querySelector('textarea');}\n"
            + "function btn(w){var b=document.querySelectorAll('button');for(var i=0;i<b.length;i++){var a=(b[i].getAttribute('aria-label')||'').toLowerCase();if(a.indexOf(w)>=0&&(w==='stop'||!b[i].disabled))return b[i];}return null;}\n"
            + "function asst(){var n=document.querySelectorAll('.font-claude-response,.font-claude-message');if(n.length)return n;return document.querySelectorAll('[data-testid=\"assistant-message\"],[data-is-streaming]');}\n"
            + "var SKIP='.sr-only,button,svg,time,[aria-hidden=\"true\"]';\n"
            + "function clean(root){var out=[];(function w(n){\n"
            + "if(n.nodeType===3){out.push(n.nodeValue);return;}\n"
            + "if(n.nodeType!==1)return;\n"
            + "if(n.matches&&n.matches(SKIP))return;\n"
            + "var t=n.tagName;\n"
            + "if(t==='BR'){out.push('\\n');return;}\n"
            + "var blk=/^(P|DIV|LI|UL|OL|H[1-6]|PRE|BLOCKQUOTE|TR|SECTION)$/.test(t);\n"
            + "if(blk)out.push('\\n');\n"
            + "for(var c=n.firstChild;c;c=c.nextSibling)w(c);\n"
            + "if(blk)out.push('\\n');})(root);\n"
            + "var s=out.join('').replace(/[\\uE000-\\uF8FF\\uFFFD]/g,'').replace(/[ \\t]+\\n/g,'\\n').replace(/\\n{3,}/g,'\\n\\n').trim();\n"
            + "s=s.replace(/^Claude responded:\\s*/i,'');\n"
            + "s=s.replace(/\\n+\\s*(just now|\\d+ (seconds?|minutes?|hours?) ago)\\s*$/i,'');\n"
            + "var p=s.split(/\\n\\n+/),m=Math.floor(p.length/2);\n"
            + "if(p.length>=2&&p.length%2===0&&p.slice(0,m).join('\\n\\n')===p.slice(m).join('\\n\\n'))s=p.slice(0,m).join('\\n\\n');\n"
            + "return s;}\n"
            + "var timer=null;\n"
            + "function poll(before){var last='',stable=0,started=false,t0=Date.now();\n"
            + "if(timer)clearInterval(timer);\n"
            + "timer=setInterval(function(){var n=asst();\n"
            + "var txt=n.length>before?clean(n[n.length-1]):'';\n"
            + "var streaming=!!btn('stop');if(txt)started=true;\n"
            + "if(txt!==last){last=txt;stable=0;RC.reply(txt,false);}else{stable++;}\n"
            + "if(started&&!streaming&&stable>=4){clearInterval(timer);RC.reply(txt,true);}\n"
            + "if(Date.now()-t0>180000){clearInterval(timer);RC.reply(last,true);}},400);}\n"
            + "window.rcSend=function(text){var e=ed();if(!e){RC.status('noeditor');return;}\n"
            + "var before=asst().length;e.focus();\n"
            + "if(e.tagName==='TEXTAREA'){var s=Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set;s.call(e,text);e.dispatchEvent(new Event('input',{bubbles:true}));}\n"
            + "else{document.execCommand('selectAll',false,null);document.execCommand('insertText',false,text);}\n"
            + "var tries=0;\n"
            + "(function click(){\n"
            + "if(btn('stop')){poll(before);return;}\n"
            + "var b=btn('send');\n"
            + "if(b){b.click();poll(before);return;}\n"
            + "if(++tries>=40){RC.status('nosend');return;}\n"
            + "if(tries===12){e.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));}\n"
            + "setTimeout(click,150);})();};\n"
            + "})();\n";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Host host;
    private AccountStore.Account account;

    private WebView web;
    private LinearLayout ui;
    private LinearLayout list;
    private ScrollView scroll;
    private LinearLayout greeting;
    private EditText input;
    private TextView sendBtn;
    private TextView nameLabel;
    private TextView current;
    private ScrollView menuPanel;
    private LinearLayout menuItems;
    private TextView backBar;
    private boolean busy;

    ClaudeChatView(Context c, String accountId, boolean fitSystemWindows, Host host) {
        super(c);
        this.host = host;
        this.account = AccountStore.find(c, accountId);
        setFitsSystemWindows(fitSystemWindows);
        setBackgroundColor(BG);
        buildWeb();
        addView(web, new LayoutParams(-1, -1));
        buildUi();
        addView(ui, new LayoutParams(-1, -1));
        buildMenu();
        backBar = new TextView(c);
        backBar.setText("← চ্যাটে ফিরুন");
        backBar.setTextColor(Color.WHITE);
        backBar.setTextSize(15);
        backBar.setBackgroundColor(0xFF262626);
        backBar.setPadding(dp(16), dp(10), dp(16), dp(10));
        backBar.setVisibility(GONE);
        backBar.setOnClickListener(v -> toggleWeb(false));
        addView(backBar, new LayoutParams(-1, -2, Gravity.TOP));
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    // ---------- life cycle used by the hosts ----------

    void start() {
        applyAccountCookies();
        nameLabel.setText(account == null ? "" : account.name);
        if (account == null || account.cookies.isEmpty()) {
            toggleWeb(true);
            Toast.makeText(getContext(), "এই অ্যাকাউন্টে লগইন করুন (ইমেইল দিয়ে)", Toast.LENGTH_LONG).show();
        }
        web.loadUrl(HOME);
    }

    /** Keeps the latest login of this account (tokens get refreshed while you use it). */
    void persist() {
        if (account == null) return;
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.flush();
            String cur = cm.getCookie(SITE);
            if (cur != null && !cur.isEmpty()) {
                account.cookies = cur;
                AccountStore.saveCookies(getContext(), account.id, cur);
            }
        } catch (Throwable ignored) {
            // cookie jar not available: keep what we had
        }
    }

    void destroy() {
        persist();
        if (web != null) {
            web.destroy();
            web = null;
        }
    }

    void appendInput(String text) {
        input.append(text);
    }

    /** @return true if the back press was used up here. */
    boolean handleBack() {
        if (menuPanel.getVisibility() == VISIBLE) {
            menuPanel.setVisibility(GONE);
            return true;
        }
        if (ui.getVisibility() != VISIBLE) {
            toggleWeb(false);
            return true;
        }
        return false;
    }

    void switchAccount(String id) {
        persist();
        AccountStore.Account next = AccountStore.find(getContext(), id);
        if (next == null) return;
        account = next;
        AccountStore.setLast(getContext(), next.id);
        newChatView();
        start();
    }

    // ---------- login of the chosen account ----------

    private void applyAccountCookies() {
        try {
            CookieManager cm = CookieManager.getInstance();
            String cur = cm.getCookie(SITE);
            if (cur != null) {
                for (String kv : cur.split(";")) {
                    int i = kv.indexOf('=');
                    if (i <= 0) continue;
                    String n = kv.substring(0, i).trim();
                    cm.setCookie(SITE, n + "=; Max-Age=0; Path=/");
                    cm.setCookie(SITE, n + "=; Max-Age=0; Domain=claude.ai; Path=/");
                    cm.setCookie(SITE, n + "=; Max-Age=0; Domain=.claude.ai; Path=/");
                }
            }
            WebStorage.getInstance().deleteOrigin(SITE);
            if (account != null && !account.cookies.isEmpty()) {
                for (String kv : account.cookies.split(";")) {
                    String t = kv.trim();
                    if (t.indexOf('=') > 0) cm.setCookie(SITE, t + "; Max-Age=31536000; Path=/; Secure");
                }
            }
            cm.flush();
        } catch (Throwable t) {
            android.util.Log.e("RasClone", "account cookies failed", t);
        }
    }

    // ---------- hidden claude.ai page ----------

    private class Bridge {
        @JavascriptInterface
        public void reply(final String text, final boolean done) {
            main.post(() -> onReply(text, done));
        }

        @JavascriptInterface
        public void status(final String code) {
            main.post(() -> onStatus(code));
        }
    }

    private void buildWeb() {
        web = new WebView(getContext());
        WebSettings st = web.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setDatabaseEnabled(true);
        st.setMediaPlaybackRequiresUserGesture(false);
        st.setUserAgentString(WebSettings.getDefaultUserAgent(getContext())
                .replace("; wv", "")
                .replaceAll(" Version/\\d+\\.\\d+", ""));
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new Bridge(), "RC");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                v.evaluateJavascript(PAGE_JS, null);
            }
        });
    }

    // ---------- our own screen ----------

    private void buildUi() {
        Context c = getContext();
        ui = new LinearLayout(c);
        ui.setOrientation(LinearLayout.VERTICAL);
        ui.setBackgroundColor(BG);

        FrameLayout bar = new FrameLayout(c);
        TextView menu = icon("≡", 28);
        menu.setOnClickListener(v -> toggleMenu());
        bar.addView(menu, new LayoutParams(dp(52), dp(52), Gravity.START | Gravity.CENTER_VERTICAL));
        nameLabel = new TextView(c);
        nameLabel.setTextColor(0xFF9A9A9A);
        nameLabel.setTextSize(14);
        bar.addView(nameLabel, new LayoutParams(-2, -2, Gravity.CENTER));
        TextView key = icon("🔑", 20);
        key.setOnClickListener(v -> toggleWeb(true));
        bar.addView(key, new LayoutParams(dp(52), dp(52), Gravity.END | Gravity.CENTER_VERTICAL));
        ui.addView(bar, new LinearLayout.LayoutParams(-1, dp(52)));

        FrameLayout middle = new FrameLayout(c);
        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(14), dp(6), dp(14), dp(6));
        scroll.addView(list, new ViewGroup.LayoutParams(-1, -2));
        middle.addView(scroll, new LayoutParams(-1, -1));

        greeting = new LinearLayout(c);
        greeting.setOrientation(LinearLayout.VERTICAL);
        greeting.setGravity(Gravity.CENTER);
        TextView star = new TextView(c);
        star.setText("✳");
        star.setTextColor(ORANGE);
        star.setTextSize(48);
        star.setGravity(Gravity.CENTER);
        greeting.addView(star);
        TextView hello = new TextView(c);
        hello.setText("Coffee and Claude time?");
        hello.setTextColor(Color.WHITE);
        hello.setTextSize(26);
        hello.setTypeface(Typeface.SERIF);
        hello.setGravity(Gravity.CENTER);
        hello.setPadding(dp(12), dp(6), dp(12), 0);
        greeting.addView(hello);
        middle.addView(greeting, new LayoutParams(-1, -1));
        ui.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout pill = new LinearLayout(c);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(14), dp(5), dp(5), dp(5));
        GradientDrawable pb = new GradientDrawable();
        pb.setColor(PILL);
        pb.setCornerRadius(dp(28));
        pb.setStroke(dp(1), 0xFF3A3A3A);
        pill.setBackground(pb);

        input = new EditText(c);
        input.setHint("Chat with Claude");
        input.setHintTextColor(0xFF8A8A8A);
        input.setTextColor(Color.WHITE);
        input.setTextSize(16);
        input.setBackground(null);
        input.setMaxLines(5);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        pill.addView(input, new LinearLayout.LayoutParams(0, -2, 1));

        if (host != null) {
            TextView mic = circle("🎙", 0xFF2E2E2E, Color.WHITE);
            mic.setOnClickListener(v -> host.onMic());
            pill.addView(mic, new LinearLayout.LayoutParams(dp(40), dp(40)));
        }
        sendBtn = circle("↑", Color.WHITE, 0xFF111111);
        sendBtn.setOnClickListener(v -> send());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(40), dp(40));
        slp.setMargins(dp(6), 0, 0, 0);
        pill.addView(sendBtn, slp);

        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.setMargins(dp(10), dp(4), dp(10), dp(10));
        ui.addView(pill, plp);
    }

    private TextView icon(String t, int size) {
        TextView v = new TextView(getContext());
        v.setText(t);
        v.setTextColor(Color.WHITE);
        v.setTextSize(size);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private TextView circle(String t, int fill, int fg) {
        TextView v = icon(t, 18);
        v.setTextColor(fg);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        v.setBackground(g);
        return v;
    }

    // ---------- menu (inside the view, so it also works in the floating window) ----------

    private void buildMenu() {
        Context c = getContext();
        menuPanel = new ScrollView(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF262626);
        g.setCornerRadius(dp(14));
        menuPanel.setBackground(g);
        menuPanel.setElevation(dp(8));
        menuItems = new LinearLayout(c);
        menuItems.setOrientation(LinearLayout.VERTICAL);
        menuItems.setPadding(dp(6), dp(6), dp(6), dp(6));
        menuPanel.addView(menuItems);
        menuPanel.setVisibility(GONE);
        LayoutParams lp = new LayoutParams(dp(230), -2, Gravity.TOP | Gravity.START);
        lp.setMargins(dp(8), dp(50), 0, 0);
        addView(menuPanel, lp);
    }

    private void toggleMenu() {
        if (menuPanel.getVisibility() == VISIBLE) {
            menuPanel.setVisibility(GONE);
            return;
        }
        menuItems.removeAllViews();
        menuItem("নতুন চ্যাট", v -> {
            menuPanel.setVisibility(GONE);
            newChatView();
            web.loadUrl(HOME);
        });
        menuItem("claude.ai পেজ দেখুন (লগইন)", v -> {
            menuPanel.setVisibility(GONE);
            toggleWeb(true);
        });
        TextView h = new TextView(getContext());
        h.setText("অ্যাকাউন্ট বদলান");
        h.setTextColor(0xFF8A8A8A);
        h.setTextSize(12);
        h.setPadding(dp(12), dp(10), dp(12), dp(2));
        menuItems.addView(h);
        List<AccountStore.Account> all = AccountStore.all(getContext());
        for (final AccountStore.Account a : all) {
            boolean here = account != null && a.id.equals(account.id);
            menuItem((here ? "● " : "○ ") + a.name + (a.cookies.isEmpty() ? "  (লগইন নেই)" : ""), v -> {
                menuPanel.setVisibility(GONE);
                if (!here) switchAccount(a.id);
            });
        }
        menuPanel.setVisibility(VISIBLE);
    }

    private void menuItem(String label, OnClickListener l) {
        TextView t = new TextView(getContext());
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setPadding(dp(12), dp(11), dp(12), dp(11));
        t.setOnClickListener(l);
        menuItems.addView(t);
    }

    // ---------- chat flow ----------

    private void send() {
        if (busy) return;
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        input.setText("");
        greeting.setVisibility(GONE);
        addUser(text);
        current = addAssistant("…");
        busy = true;
        web.evaluateJavascript("(window.rcSend?window.rcSend(" + JSONObject.quote(text)
                + "):RC.status('notready'))", null);
        scrollDown();
    }

    private void addUser(String text) {
        TextView t = new TextView(getContext());
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(16);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(USER_BUBBLE);
        g.setCornerRadius(dp(20));
        t.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = Gravity.END;
        lp.setMargins(dp(40), dp(8), 0, dp(8));
        list.addView(t, lp);
    }

    private TextView addAssistant(String text) {
        TextView t = new TextView(getContext());
        t.setText(text);
        t.setTextColor(0xFFEDEDED);
        t.setTextSize(17);
        t.setTypeface(Typeface.SERIF);
        t.setLineSpacing(0, 1.2f);
        t.setTextIsSelectable(true);
        t.setPadding(dp(4), dp(6), dp(4), dp(10));
        list.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private void onReply(String text, boolean done) {
        if (current != null && text != null && !text.isEmpty()) current.setText(text);
        if (done) {
            busy = false;
            if (current != null && "…".contentEquals(current.getText())) {
                current.setText("(উত্তর পড়া যায়নি — 🔑 চেপে claude.ai পেজ দেখুন)");
            }
        }
        scrollDown();
    }

    private void onStatus(String code) {
        busy = false;
        String msg;
        if ("noeditor".equals(code) || "notready".equals(code)) {
            msg = "claude.ai-র চ্যাট বক্স পাওয়া যায়নি। লগইন করুন বা পেজ লোড হতে দিন।";
            toggleWeb(true);
        } else {
            msg = "পাঠানোর বাটন পাওয়া যায়নি। 🔑 চেপে পেজটা দেখুন।";
        }
        if (current != null) current.setText("(" + msg + ")");
        Toast.makeText(getContext(), msg, Toast.LENGTH_LONG).show();
    }

    private void newChatView() {
        list.removeAllViews();
        greeting.setVisibility(VISIBLE);
        current = null;
        busy = false;
        nameLabel.setText(account == null ? "" : account.name);
    }

    private void scrollDown() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    /** show=true: reveal the real claude.ai page underneath (to log in); false: back to our screen. */
    private void toggleWeb(boolean show) {
        ui.setVisibility(show ? GONE : VISIBLE);
        backBar.setVisibility(show ? VISIBLE : GONE);
        menuPanel.setVisibility(GONE);
        if (show) {
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(getWindowToken(), 0);
        } else {
            persist();
        }
    }
}
