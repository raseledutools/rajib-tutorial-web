package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;

/**
 * "Chat with Claude" in our own look. The screen you see is plain Java views; the words go through
 * a hidden claude.ai page (WebView) that is driven by injected JavaScript: your text is typed into
 * the page's chat box, sent, and the reply is read back and shown in our bubbles.
 * Log in to claude.ai once with the 🔑 button; the login is kept like in any browser.
 */
public class ClaudeWebChatActivity extends Activity {

    private static final String HOME = "https://claude.ai/new";
    private static final int REQ_SPEECH = 91;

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

    private WebView web;
    private FrameLayout root;
    private LinearLayout ui;
    private LinearLayout list;
    private ScrollView scroll;
    private LinearLayout greeting;
    private EditText input;
    private TextView sendBtn;
    private TextView current;
    private boolean busy;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    /** Called from the page's JavaScript. */
    private class Bridge {
        @JavascriptInterface
        public void reply(final String text, final boolean done) {
            runOnUiThread(() -> onReply(text, done));
        }

        @JavascriptInterface
        public void status(final String code) {
            runOnUiThread(() -> onStatus(code));
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        setTitle("Chat with Claude");

        root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(BG);

        buildWeb();
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        buildUi();
        root.addView(ui, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        web.loadUrl(HOME);
    }

    // ---------- hidden claude.ai page ----------

    private void buildWeb() {
        web = new WebView(this);
        WebSettings st = web.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setDatabaseEnabled(true);
        st.setMediaPlaybackRequiresUserGesture(false);
        st.setUserAgentString(WebSettings.getDefaultUserAgent(this)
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
        ui = new LinearLayout(this);
        ui.setOrientation(LinearLayout.VERTICAL);
        ui.setBackgroundColor(BG);

        // top bar
        FrameLayout bar = new FrameLayout(this);
        TextView menu = icon("≡", 28);
        menu.setOnClickListener(v -> showMenu());
        bar.addView(menu, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.START | Gravity.CENTER_VERTICAL));
        TextView key = icon("🔑", 20);
        key.setOnClickListener(v -> toggleWeb(true));
        bar.addView(key, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.END | Gravity.CENTER_VERTICAL));
        ui.addView(bar, new LinearLayout.LayoutParams(-1, dp(56)));

        // messages (empty state shows the greeting)
        FrameLayout middle = new FrameLayout(this);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(8), dp(16), dp(8));
        scroll.addView(list, new ViewGroup.LayoutParams(-1, -2));
        middle.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        greeting = new LinearLayout(this);
        greeting.setOrientation(LinearLayout.VERTICAL);
        greeting.setGravity(Gravity.CENTER);
        TextView star = new TextView(this);
        star.setText("✳");
        star.setTextColor(ORANGE);
        star.setTextSize(56);
        star.setGravity(Gravity.CENTER);
        greeting.addView(star);
        TextView hello = new TextView(this);
        hello.setText("Coffee and Claude time?");
        hello.setTextColor(Color.WHITE);
        hello.setTextSize(30);
        hello.setTypeface(Typeface.SERIF);
        hello.setGravity(Gravity.CENTER);
        hello.setPadding(dp(16), dp(8), dp(16), 0);
        greeting.addView(hello);
        middle.addView(greeting, new FrameLayout.LayoutParams(-1, -1));
        ui.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1));

        // input pill: [ text ............ mic  send ]
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(16), dp(6), dp(6), dp(6));
        GradientDrawable pb = new GradientDrawable();
        pb.setColor(PILL);
        pb.setCornerRadius(dp(30));
        pb.setStroke(dp(1), 0xFF3A3A3A);
        pill.setBackground(pb);

        input = new EditText(this);
        input.setHint("Chat with Claude");
        input.setHintTextColor(0xFF8A8A8A);
        input.setTextColor(Color.WHITE);
        input.setTextSize(17);
        input.setBackground(null);
        input.setMaxLines(5);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        pill.addView(input, new LinearLayout.LayoutParams(0, -2, 1));

        TextView mic = circle("🎙", 0xFF2E2E2E, Color.WHITE);
        mic.setOnClickListener(v -> listen());
        pill.addView(mic, new LinearLayout.LayoutParams(dp(44), dp(44)));

        sendBtn = circle("↑", Color.WHITE, 0xFF111111);
        sendBtn.setOnClickListener(v -> send());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(44), dp(44));
        slp.setMargins(dp(8), 0, 0, 0);
        pill.addView(sendBtn, slp);

        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.setMargins(dp(12), dp(4), dp(12), dp(12));
        ui.addView(pill, plp);
    }

    private TextView icon(String t, int size) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(Color.WHITE);
        v.setTextSize(size);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private TextView circle(String t, int fill, int fg) {
        TextView v = icon(t, 20);
        v.setTextColor(fg);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        v.setBackground(g);
        return v;
    }

    // ---------- chat flow ----------

    private void send() {
        if (busy) return;
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        input.setText("");
        greeting.setVisibility(View.GONE);
        addUser(text);
        current = addAssistant("…");
        busy = true;
        web.evaluateJavascript("(window.rcSend?window.rcSend(" + JSONObject.quote(text)
                + "):RC.status('notready'))", null);
        scrollDown();
    }

    private void addUser(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(17);
        t.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(USER_BUBBLE);
        g.setCornerRadius(dp(22));
        t.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = Gravity.END;
        lp.setMargins(dp(48), dp(10), 0, dp(10));
        list.addView(t, lp);
    }

    private TextView addAssistant(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(0xFFEDEDED);
        t.setTextSize(18);
        t.setTypeface(Typeface.SERIF);
        t.setLineSpacing(0, 1.25f);
        t.setTextIsSelectable(true);
        t.setPadding(dp(4), dp(8), dp(4), dp(12));
        list.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private void onReply(String text, boolean done) {
        if (current != null && text != null && !text.isEmpty()) current.setText(text);
        if (done) {
            busy = false;
            if (current != null && "…".contentEquals(current.getText())) {
                current.setText("(উত্তর পড়া যায়নি — 🔑 চাপে claude.ai পেজ দেখুন)");
            }
        }
        scrollDown();
    }

    private void onStatus(String code) {
        busy = false;
        String msg;
        if ("noeditor".equals(code) || "notready".equals(code)) {
            msg = "claude.ai-র চ্যাট বক্স পাওয়া যায়নি। 🔑 চেপে লগইন করুন বা পেজ লোড হতে দিন।";
            toggleWeb(true);
        } else {
            msg = "পাঠানোর বাটন পাওয়া যায়নি। 🔑 চেপে পেজটা দেখুন।";
        }
        if (current != null) current.setText("(" + msg + ")");
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private void scrollDown() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    // ---------- menu, login view, speech ----------

    private void showMenu() {
        new AlertDialog.Builder(this)
                .setItems(new String[]{"নতুন চ্যাট", "claude.ai পেজ দেখুন (লগইন)"}, (d, which) -> {
                    if (which == 0) newChat();
                    else toggleWeb(true);
                })
                .show();
    }

    private void newChat() {
        list.removeAllViews();
        greeting.setVisibility(View.VISIBLE);
        current = null;
        busy = false;
        web.loadUrl(HOME);
    }

    /** show=true: reveal the real claude.ai page underneath (to log in); false: back to our screen. */
    private void toggleWeb(boolean show) {
        ui.setVisibility(show ? View.GONE : View.VISIBLE);
        if (show) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
        }
    }

    private void listen() {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            startActivityForResult(i, REQ_SPEECH);
        } catch (Throwable t) {
            Toast.makeText(this, "এই ফোনে ভয়েস ইনপুট নেই", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_SPEECH && res == RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) input.append(r.get(0));
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onBackPressed() {
        if (ui.getVisibility() != View.VISIBLE) {
            toggleWeb(false);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
