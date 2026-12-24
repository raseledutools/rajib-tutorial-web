package com.rajibtutorial.ytpremium;

import android.content.ContentValues;
import android.content.Context;
import android.text.Editable;
import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.InputConnection;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Keyboard panel: a native chat of the AI pages, with their pictures, files and code. */
final class AiFiles extends LinearLayout {

    interface Host {
        void toChat(String text);
        void sendFile(Uri file, String mime);
        void note(String text);
        void beforeSend();
        void close();
    }

    private static final int MAX = 8 * 1024 * 1024;
    private static final Handler UI = new Handler(Looper.getMainLooper());

    /** keeps blob links alive and reports clicks on download links */
    private static final String HOOK = "if(!window.__rf){window.__rf={out:{},dl:[]};"
            + "var rv=URL.revokeObjectURL.bind(URL);URL.revokeObjectURL=function(u){setTimeout(function(){rv(u)},60000)};"
            + "var ck=HTMLAnchorElement.prototype.click;HTMLAnchorElement.prototype.click=function(){"
            + "if(this.href&&(this.hasAttribute('download')||this.href.indexOf('blob:')===0||this.href.indexOf('data:')===0)){"
            + "window.__rf.name=this.download||'';if(window.__rf.cap){window.__rf.dl.push({u:this.href,n:this.download||''});return;}}return ck.call(this);};}";

    /** the conversation as a list of turns: who spoke, the words, then pictures, files and code */
    private static final String SCAN = "(function(id){" + HOOK
            + "var q={chatgpt:'[data-testid^=\"conversation-turn-\"],[data-message-author-role]',claude:'[data-test-render-count],[data-testid=\"user-message\"],.font-claude-response',gemini:'user-query,model-response'}[id];\n"
            + "var BODY={chatgpt:'.markdown,[data-message-author-role=\"user\"] .whitespace-pre-wrap',claude:'[data-testid=\"user-message\"],.standard-markdown,.progressive-markdown',gemini:'user-query .query-text,message-content'}[id];\n"
            + "var SKIP='button,[role=button],[role=menu],nav,header,footer,svg,style,script,pre,form,details,model-thoughts,.thoughts-container,[data-testid*=\"thinking\"],[aria-hidden=\"true\"],[contenteditable=\"true\"],textarea,.sr-only,.cdk-visually-hidden';\n"
            + "var all=[].slice.call(document.querySelectorAll(q)).filter(function(e){for(var p=e.parentElement;p;p=p.parentElement)if(p.matches(q))return false;return true;});\n"
            + "function tx(root){var out='';function nl(){if(out&&!/\\n$/.test(out))out+='\\n';}\n"
            + "function walk(x){if(x.nodeType===3){var v=x.nodeValue.replace(/\\s+/g,' ');if(!out||/\\s$/.test(out))v=v.replace(/^ /,'');out+=v;return;}\n"
            + "if(x.nodeType!==1||(x!==root&&x.matches(SKIP)))return;var g=x.tagName;if(g==='BR'){out+='\\n';return;}\n"
            + "var b=/^(P|DIV|UL|OL|LI|H[1-6]|TABLE|TR|BLOCKQUOTE|SECTION|ARTICLE)$/.test(g);if(b)nl();if(g==='LI')out+='• ';\n"
            + "if((g==='TD'||g==='TH')&&x.previousElementSibling)out+=' | ';for(var c=x.firstChild;c;c=c.nextSibling)walk(c);if(b)nl();}\n"
            + "walk(root);return out.replace(/[ \\t]+\\n/g,'\\n').trim();}\n"
            + "function imgs(e,add){e.querySelectorAll('img').forEach(function(i){var u=i.currentSrc||i.src;if(!u||/favicon|avatar|\\/profile|gstatic\\.com\\/(images|lamda)|\\.svg($|\\?)/i.test(u))return;\n"
            + "i.loading='eager';var w=i.naturalWidth||+i.getAttribute('width'),h=i.naturalHeight||+i.getAttribute('height');\n"
            + "if((w&&w<100)||(h&&h<60))return;add({t:'img',u:u,n:''});});}\n"
            + "var n=0,out=[];document.querySelectorAll('[data-rf]').forEach(function(x){x.removeAttribute('data-rf')});\n"
            + "var FX='pdf|zip|rar|7z|docx?|xlsx?|pptx?|csv|tsv|txt|md|apk|json|html?|css|py|ipynb|js|jsx|ts|java|kt|cpp|xml|svg|mp3|wav|mp4|epub';\n"
            + "var EXT=new RegExp('\\\\.('+FX+')($|\\\\?|\\\\s)','i'),NAME=new RegExp('^[^\\\\\\\\/\\\\n]{1,80}\\\\.('+FX+')$','i'),TYPE=new RegExp('·\\\\s*('+FX+')$','i');\n"
            + "var OFF='pre,nav,aside,form,header,[contenteditable=\"true\"],side-navigation-content,bard-sidenav';\n"
            + "function files(root,add){\n"
            + "function mark(el,t,name){if(el.hasAttribute('data-rf'))return;el.setAttribute('data-rf',++n);add({t:t,u:''+n,n:name.slice(0,60)});}\n"
            + "root.querySelectorAll('a[href]').forEach(function(a){var h=a.href;if(a.closest(OFF))return;if(a.hasAttribute('download')||/^(blob:|sandbox:)|\\/files?\\//i.test(h)||EXT.test(h)){a.setAttribute('data-rf',0);add({t:'file',u:h,n:a.download||a.textContent.trim().slice(0,60)});}});\n"
            + "root.querySelectorAll('button,[role=button]').forEach(function(b){if(b.closest(OFF))return;var s=((b.getAttribute('aria-label')||b.getAttribute('title')||'')+' '+b.textContent).trim();\n"
            + "if(/download|ডাউনলোড/i.test(s+' '+(b.getAttribute('data-testid')||'')))mark(b,'btn',s||'Download');\n"
            + "else if(EXT.test(s)||/artifact|preview contents|open (document|file)/i.test(s+' '+b.className))mark(b,'card',s);});\n"
            + "var w=document.createTreeWalker(root,4),x;while((x=w.nextNode())){var v=x.nodeValue.trim();if(v.length>100||!(NAME.test(v)||TYPE.test(v)))continue;\n"
            + "var c=x.parentElement.closest('a,button,[role=button],[tabindex],[class*=\"cursor-pointer\"]');\n"
            + "if(c&&c!==root&&root.contains(c)&&!c.closest(OFF)&&!c.querySelector('[data-rf]'))mark(c,'card',NAME.test(v)?v:c.textContent.trim());}}\n"
            + "all.slice(-20).forEach(function(e){\n"
            + "var me=e.matches('user-query,[data-testid=\"user-message\"]')||!!e.querySelector('[data-testid=\"user-message\"],[data-message-author-role=\"user\"]')||e.getAttribute('data-turn')==='user'||e.getAttribute('data-message-author-role')==='user';\n"
            + "var bodies=e.matches(BODY)?[e]:[].slice.call(e.querySelectorAll(BODY)).filter(function(x){if(x.closest('details,model-thoughts,.thoughts-container,[data-testid*=\"thinking\"]'))return false;for(var p=x.parentElement;p&&p!==e;p=p.parentElement)if(p.matches(BODY))return false;return true;});\n"
            + "var t=(bodies.length?bodies:[e]).map(tx).filter(Boolean).join('\\n'),parts=[],seen={};\n"
            + "function add(o){var k=o.t+o.u;if(!seen[k]){seen[k]=1;parts.push(o);}}\n"
            + "e.querySelectorAll('pre').forEach(function(p){var x=(p.querySelector('code')||p).textContent.replace(/\\n+$/,'');if(x.trim())add({t:'code',u:x.slice(0,50000),n:x.trim().split('\\n')[0].slice(0,40)});});\n"
            + "imgs(e,add);\n"
            + "e.querySelectorAll('canvas').forEach(function(c){if(c.width>=200){try{add({t:'img',u:c.toDataURL(),n:''});}catch(x){}}});\n"
            + "files(e.closest('[data-testid^=\\\"conversation-turn-\\\"],[data-test-render-count]')||e,add);\n"
            + "if(e.querySelector('iframe,.artifact-block-cell'))add({t:'card',u:'',n:'চার্ট / আর্টিফ্যাক্ট'});\n"
            + "if(t||parts.length)out.push({me:me,x:t.slice(0,8000),p:parts});});\n"
            + "if(!out.length){var root=document.querySelector('main')||document.body,fp=[],got={};\n"
            + "imgs(root,function(o){if(!got[o.u]){got[o.u]=1;fp.push(o);}});\n"
            + "var M='.markdown,[class*=\"markdown\"],[class*=\"prose\"]';\n"
            + "var bl=[].slice.call(root.querySelectorAll(M)).filter(function(x){if(x.closest('form,[contenteditable=\"true\"]'))return false;for(var p=x.parentElement;p&&p!==root;p=p.parentElement)if(p.matches(M))return false;return true;});\n"
            + "var ft=bl.slice(-20).map(tx).filter(Boolean).join('\\n\\n');\n"
            + "if(!ft&&/\\/(c|chat|app)\\/./.test(location.pathname))ft=tx(root);\n"
            + "if(ft||fp.length)out.push({me:false,x:ft.slice(-8000),p:fp});}\n"
            + "var rest=[];files(document.body,function(o){rest.push(o);});\n"
            + "rest=rest.filter(function(o){var el=o.t==='file'?[].slice.call(document.querySelectorAll('a[href]')).filter(function(a){return a.href===o.u})[0]:document.querySelector('[data-rf=\"'+o.u+'\"]');\n"
            + "return !out.some(function(m){return m.p.some(function(p){return p.t===o.t&&p.u===o.u})})&&!!el;});\n"
            + "if(rest.length)out.push({me:false,x:'',p:rest.slice(-12)});\n"
            + "return JSON.stringify(out);\n"
            + "})";

    /** tag, data-* and class names of the page's elements, with no words from the chat */
    private static final String LAYOUT = "(function(){var seen={};[].slice.call(document.querySelectorAll('main *,body > *')).forEach(function(e){"
            + "var a=[].slice.call(e.attributes).filter(function(x){return x.name.indexOf('data-')===0}).map(function(x){return x.name+(/testid|role|turn$/.test(x.name)?'='+x.value.replace(/[0-9a-f-]{8,}/g,''):'')});"
            + "var c=String(e.getAttribute('class')||'').split(' ').filter(function(x){return /markdown|prose|message|turn|response|image/i.test(x)});"
            + "if(a.length||c.length||e.tagName==='IMG')seen[e.tagName.toLowerCase()+' '+a.join(' ')+' '+c.join('.')+(e.tagName==='IMG'?' '+e.naturalWidth+'x'+e.naturalHeight:'')]=1;});"
            + "return location.hostname+'\\n'+Object.keys(seen).slice(0,80).join('\\n');})()";

    /** Gemini answers from the API have no web page, so their chat is kept here */
    private static final List<String[]> API = new ArrayList<>();   // {"me" or "ai", text}

    /** the chat's own text box: the keyboard edits it like any other */
    private final class Box extends BaseInputConnection {
        Box(View v) { super(v, true); }
        private boolean shown(boolean ok) { showInput(); return ok; }
        @Override public boolean commitText(CharSequence t, int p) { return shown(super.commitText(t, p)); }
        @Override public boolean setComposingText(CharSequence t, int p) { return shown(super.setComposingText(t, p)); }
        @Override public boolean deleteSurroundingText(int a, int b) { return shown(super.deleteSurroundingText(a, b)); }
        @Override public boolean performEditorAction(int action) { send(); return true; }
        @Override public boolean sendKeyEvent(KeyEvent k) {
            if (k.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (k.getKeyCode() == KeyEvent.KEYCODE_ENTER) send();
            else if (k.getKeyCode() == KeyEvent.KEYCODE_DEL) {
                Editable e = getEditable();
                if (e != null && e.length() > 0) e.delete(Character.offsetByCodePoints(e, e.length(), -1), e.length());
                showInput();
            }
            return true;
        }
    }

    private final ChatGptWeb ai;
    private final Host host;
    private final LinearLayout list;
    private final FrameLayout stage;
    private final ScrollView scroll;
    private final TextView input;
    private final Box box;
    private final TextView[] tabs = new TextView[3];
    private final Map<String, Object[]> pictures = new HashMap<>();   // url -> {bytes, mime}
    private String id = "chatgpt", drawn = "";
    private WebView lent;
    private ViewGroup home;
    private boolean released, sending;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (released) return;
            if (lent == null) scan();
            UI.postDelayed(this, 2000);
        }
    };

    AiFiles(Context c, ChatGptWeb ai, Host host) {
        super(c);
        this.ai = ai;
        this.host = host;
        setOrientation(VERTICAL);
        LinearLayout head = new LinearLayout(c);
        String[][] sites = {{"chatgpt", "ChatGPT"}, {"gemini", "Gemini"}, {"claude", "Claude"}};
        for (int i = 0; i < 3; i++) {
            final String s = sites[i][0];
            tabs[i] = button(head, sites[i][1], v -> select(s));
        }
        button(head, "👁", v -> { if (lent == null) page(); else chat(); });
        button(head, "✕", v -> host.close());
        addView(head, new LayoutParams(-1, Ui.dp(c, 36)));
        stage = new FrameLayout(c);
        addView(stage, new LayoutParams(-1, 0, 1f));
        list = new LinearLayout(c);
        list.setOrientation(VERTICAL);
        scroll = new ScrollView(c);
        scroll.addView(list);
        LinearLayout foot = new LinearLayout(c);
        input = text("");
        input.setMaxLines(3);
        input.setEllipsize(android.text.TextUtils.TruncateAt.START);
        input.setBackground(Ui.round(c, 0xFF38393C, 18));
        foot.addView(input, new LayoutParams(0, -2, 1f));
        TextView go = text("➤");
        go.setTextSize(20);
        go.setOnClickListener(v -> { host.beforeSend(); send(); });
        foot.addView(go, new LayoutParams(-2, -2));
        addView(foot, new LayoutParams(-1, -2));
        box = new Box(input);
        showInput();
        select(id);
        UI.postDelayed(poll, 2000);
    }

    InputConnection input() { return box; }

    private void showInput() {
        Editable e = box.getEditable();
        input.setText(e == null || e.length() == 0 ? "▏মেসেজ লিখুন…" : e.toString() + "▏");
    }

    private boolean viaApi() { return id.equals("gemini") && !GeminiApi.key(getContext()).isEmpty(); }

    private void select(String s) {
        id = s;
        String[] ids = {"chatgpt", "gemini", "claude"};
        for (int i = 0; i < 3; i++) tabs[i].setBackground(Ui.round(getContext(), ids[i].equals(id) ? 0xFF5B6A8F : 0xFF3C3D40, 8));
        chat();
    }

    private void chat() {
        giveBack();
        stage.removeAllViews();
        stage.addView(scroll);
        list.removeAllViews();
        drawn = "";
        list.addView(text("লোড হচ্ছে…"));
        scan();
    }

    private void send() {
        final Editable e = box.getEditable();
        if (sending || e == null || e.toString().trim().isEmpty()) return;
        final String msg = e.toString(), asked = id;
        if (lent != null) chat();
        if (viaApi()) {
            sending = true;
            API.add(new String[]{"me", msg});
            e.clear();
            showInput();
            drawn = "";
            scan();
            new Thread(() -> {
                String[] err = {""};
                String r = ai.ask("gemini", msg, err, () -> true);
                UI.post(() -> {
                    API.add(new String[]{"ai", r == null ? err[0] : r});
                    sending = false;
                    if (!released) scan();
                });
            }).start();
            return;
        }
        if (web() == null) return;
        sending = true;
        ai.mirror(asked, msg);
        UI.postDelayed(() -> ai.pressSend(asked, ok -> {
            sending = false;
            if (released) return;
            if (ok) { e.clear(); showInput(); }
            else host.note("পাঠানো গেল না, 👁 চেপে লগইন দেখুন");
        }), 250);
    }

    private TextView button(LinearLayout row, String label, View.OnClickListener l) {
        TextView t = text(label);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(l);
        row.addView(t, new LayoutParams(0, -1, label.length() > 2 ? 2f : 1f));
        return t;
    }

    private TextView text(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextColor(0xFFE3E3E3);
        t.setTextSize(14);
        t.setPadding(Ui.dp(getContext(), 8), Ui.dp(getContext(), 6), Ui.dp(getContext(), 8), Ui.dp(getContext(), 6));
        return t;
    }

    private WebView web() {
        ChatGptWeb.Site s = ai.site(id);
        if (s == null) return null;
        ai.ensureWeb(s);
        return s.web;
    }

    /** gives a borrowed page back to the keyboard */
    private void giveBack() {
        if (lent != null) {
            stage.removeView(lent);
            if (lent.getParent() == null) home.addView(lent, new FrameLayout.LayoutParams(-1, -1));
            lent = null;
        }
    }

    void release() {
        released = true;
        UI.removeCallbacks(poll);
        giveBack();
    }

    /** the real page: login, choosing an old chat, artifacts and charts */
    private void page() {
        WebView w = web();
        if (w == null) return;
        ViewGroup parent = (ViewGroup) w.getParent();
        if (parent == null) return;
        stage.removeAllViews();
        home = parent;
        home.removeView(w);
        lent = w;
        stage.addView(w, new FrameLayout.LayoutParams(-1, -1));
    }

    private void scan() {
        if (viaApi()) {
            String state = "api" + API.size();
            if (state.equals(drawn)) return;
            drawn = state;
            list.removeAllViews();
            for (String[] m : API) words(m[0].equals("me"), m[1]);
            if (API.isEmpty()) list.addView(text("নিচে মেসেজ লিখে ➤ চাপুন"));
            bottom();
            return;
        }
        final String asked = id;
        final WebView w = web();
        if (w == null) return;
        w.evaluateJavascript(SCAN + "('" + asked + "')", v -> {
            if (released || !asked.equals(id) || lent != null) return;
            String json = str(v);
            if (json.equals(drawn)) return;
            drawn = json;
            list.removeAllViews();
            try {
                JSONArray a = new JSONArray(json);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject turn = a.getJSONObject(i);
                    words(turn.optBoolean("me"), turn.optString("x"));
                    JSONArray p = turn.getJSONArray("p");
                    for (int k = 0; k < p.length(); k++) item(w, p.getJSONObject(k));
                }
            } catch (Exception ignored) { }
            if (list.getChildCount() == 0) {
                list.addView(text("এখনো কিছু নেই। লগইন বা পুরনো চ্যাটের জন্য 👁 চাপুন।"));
                TextView report = text("🔧 পেজে উত্তর আছে কিন্তু এখানে নেই? চেপে রিপোর্ট কপি করুন");
                report.setOnClickListener(x -> w.evaluateJavascript(LAYOUT, r -> {
                    ((android.content.ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE))
                            .setPrimaryClip(android.content.ClipData.newPlainText("page", str(r)));
                    host.note("রিপোর্ট কপি হয়েছে, পেস্ট করে পাঠান");
                }));
                list.addView(report);
            }
            bottom();
        });
    }

    private void bottom() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    /** one chat bubble; hold it to put the words into the app's box */
    private void words(boolean me, final String s) {
        if (s.isEmpty()) return;
        TextView t = text(s);
        t.setBackground(Ui.round(getContext(), me ? 0xFF3B4A6B : 0xFF2C2D30, 14));
        t.setOnLongClickListener(v -> { host.toChat(s); return true; });
        LayoutParams p = new LayoutParams(-2, -2);
        p.gravity = me ? Gravity.END : Gravity.START;
        p.setMargins(Ui.dp(getContext(), me ? 40 : 4), Ui.dp(getContext(), 4), Ui.dp(getContext(), me ? 4 : 24), 0);
        list.addView(t, p);
    }

    private void picture(final LinearLayout box, final byte[] data, final String mime) {
        box.removeAllViews();
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, opt);
        if (opt.outWidth <= 0) {   // not a bitmap the phone can draw (SVG, a login page...)
            TextView t = text("🖼 ছবিটা এখানে দেখানো গেল না, চেপে পেজে দেখুন");
            t.setOnClickListener(v -> page());
            box.addView(t);
            return;
        }
        final String real = opt.outMimeType == null ? mime : opt.outMimeType;
        opt.inSampleSize = Math.max(1, opt.outWidth / 700);
        opt.inJustDecodeBounds = false;
        ImageView im = new ImageView(getContext());
        im.setAdjustViewBounds(true);
        im.setImageBitmap(BitmapFactory.decodeByteArray(data, 0, data.length, opt));
        box.addView(im, new LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(getContext());
        final String name = "ai_" + System.currentTimeMillis() + "." + ext(real);
        button(row, "অ্যাপে পাঠান", v -> {
            try {
                File f = new File(getContext().getCacheDir(), "ai_send");
                try (OutputStream out = new FileOutputStream(f)) { out.write(data); }
                host.sendFile(Uri.fromFile(f), real);
            } catch (Exception e) { host.note("পাঠানো গেল না"); }
        });
        button(row, "💾 সেভ", v -> host.note(save(getContext(), data, name, real)));
        box.addView(row, new LayoutParams(-1, Ui.dp(getContext(), 40)));
    }

    private void item(final WebView w, final JSONObject o) {
        final String type = o.optString("t"), u = o.optString("u"), n = o.optString("n");
        if (type.equals("code")) {
            TextView t = text("📄 " + n);
            t.setOnClickListener(v -> host.toChat(u));
            list.addView(t);
        } else if (type.equals("img")) {
            final LinearLayout frame = new LinearLayout(getContext());
            frame.setOrientation(VERTICAL);
            list.addView(frame);
            Object[] have = pictures.get(u);
            if (have != null) { picture(frame, (byte[]) have[0], (String) have[1]); return; }
            frame.addView(text("🖼 লোড হচ্ছে…"));
            read(getContext(), w, u, (data, mime) -> {
                if (released) return;
                if (data == null) { frame.removeAllViews(); frame.addView(text("🖼 ছবি আনা গেল না, 👁 চেপে দেখুন")); return; }
                pictures.put(u, new Object[]{data, mime});
                picture(frame, data, mime);
                bottom();
            });
        } else if (type.equals("card")) {
            TextView t = text("🗂 " + n);
            t.setOnClickListener(v -> {
                page();
                if (!u.isEmpty()) w.evaluateJavascript("var b=document.querySelector('[data-rf=\\\"" + u + "\\\"]');if(b)b.click();", null);
            });
            list.addView(t);
        } else {
            TextView t = text("📎 " + (n.isEmpty() ? "ফাইল" : n));
            t.setOnClickListener(v -> {
                host.note("ডাউনলোড হচ্ছে…");
                if (type.equals("file")) { fetchAndSave(getContext(), w, u, n, host); return; }
                w.evaluateJavascript(HOOK + "window.__rf.dl=[];window.__rf.cap=1;var b=document.querySelector('[data-rf=\"" + u + "\"]');if(b)b.click();", null);
                waitClick(w, 0);
            });
            list.addView(t);
        }
    }

    /** a download button builds its link only after the click */
    private void waitClick(final WebView w, final int tries) {
        UI.postDelayed(() -> {
            if (released) return;
            w.evaluateJavascript("(window.__rf&&window.__rf.dl.length)?JSON.stringify(window.__rf.dl.shift()):''", v -> {
                try {
                    if (!str(v).isEmpty() || tries >= 14) w.evaluateJavascript("window.__rf&&(window.__rf.cap=0)", null);
                    JSONObject d = new JSONObject(str(v));
                    fetchAndSave(getContext(), w, d.getString("u"), d.optString("n"), host);
                } catch (Exception e) {
                    if (tries < 14) waitClick(w, tries + 1);
                    else host.note("Downloads দেখুন, না থাকলে 👁 পেজ খুলে নামান");
                }
            });
        }, 500);
    }

    private static void fetchAndSave(Context c, WebView w, String url, String name, Host host) {
        read(c, w, url, (data, mime) -> {
            if (data == null) { host.note("ফাইল আনা গেল না (৮ MB পর্যন্ত)"); return; }
            String n = name.contains(".") ? name : "ai_" + System.currentTimeMillis() + "." + ext(mime);
            host.note(save(c, data, n, mime));
        });
    }

    /** used by the pages' DownloadListener */
    static void download(Context c, WebView w, String url, String disposition, String mime) {
        String name = android.webkit.URLUtil.guessFileName(url, disposition, mime);
        w.evaluateJavascript("(window.__rf&&window.__rf.name)||''", v -> read(c, w, url, (data, m) -> {
            String n = str(v).isEmpty() ? name : str(v);
            android.widget.Toast.makeText(c, data == null ? "ডাউনলোড হলো না" : save(c, data, n, m), android.widget.Toast.LENGTH_LONG).show();
        }));
    }

    private interface Got {
        void done(byte[] data, String mime);
    }

    /** reads a link with the page's own login; falls back to a direct request when the page may not */
    private static void read(Context c, WebView w, String url, Got got) {
        if (url.startsWith("data:")) {
            int c0 = url.indexOf(',');
            try {
                got.done(Base64.decode(url.substring(c0 + 1), Base64.DEFAULT), url.substring(5, c0).split(";")[0]);
            } catch (Exception e) { got.done(null, null); }
            return;
        }
        final String key = "k" + System.nanoTime();
        final String ua = WebSettings.getDefaultUserAgent(c);
        w.evaluateJavascript(HOOK + "(function(u,k){function get(c){return fetch(u,{credentials:c}).then(function(r){if(!r.ok)throw 0;return r.blob()})}"
                + "function canvas(){try{var i=[].slice.call(document.images).filter(function(x){return (x.currentSrc||x.src)===u})[0];"
                + "var c=document.createElement('canvas');c.width=i.naturalWidth;c.height=i.naturalHeight;c.getContext('2d').drawImage(i,0,0);"
                + "var d=c.toDataURL();window.__rf.out[k]=d.length>100?d:'err'}catch(x){window.__rf.out[k]='err'}}"
                + "get('include').catch(function(){return get('omit')}).then(function(b){if(b.size>" + MAX + ")throw 0;var f=new FileReader();"
                + "f.onload=function(){window.__rf.out[k]=f.result};f.readAsDataURL(b)}).catch(canvas)})(" + JSONObject.quote(url) + ",'" + key + "')", null);
        final int[] tries = {0};
        UI.postDelayed(new Runnable() {
            @Override public void run() {
                w.evaluateJavascript("(function(k){var o=window.__rf&&window.__rf.out[k];if(o)delete window.__rf.out[k];return o||''})('" + key + "')", v -> {
                    String s = str(v);
                    int comma = s.indexOf(',');
                    if (s.startsWith("data:") && comma > 0) {
                        String m = s.substring(5, comma).split(";")[0];
                        got.done(Base64.decode(s.substring(comma + 1), Base64.DEFAULT), m.isEmpty() ? "application/octet-stream" : m);
                    } else if ((s.equals("err") || tries[0] > 20) && url.startsWith("http")) direct(url, ua, got);
                    else if (s.equals("err") || ++tries[0] > 40) got.done(null, null);
                    else UI.postDelayed(this, 500);
                });
            }
        }, 300);
    }

    private static void direct(String url, String ua, Got got) {
        final String cookie = CookieManager.getInstance().getCookie(url);
        new Thread(() -> {
            byte[] data = null;
            String mime = null;
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(15000);
                h.setReadTimeout(20000);
                h.setRequestProperty("User-Agent", ua);
                if (cookie != null) h.setRequestProperty("Cookie", cookie);
                if (h.getResponseCode() == 200) try (InputStream in = h.getInputStream()) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] b = new byte[8192];
                    int n;
                    while ((n = in.read(b)) > 0 && out.size() <= MAX) out.write(b, 0, n);
                    if (out.size() <= MAX) data = out.toByteArray();
                    mime = h.getContentType() == null ? "application/octet-stream" : h.getContentType().split(";")[0];
                }
            } catch (Exception ignored) { }
            final byte[] d = data;
            final String m = mime;
            UI.post(() -> got.done(d, m));
        }).start();
    }

    private static String save(Context c, byte[] data, String name, String mime) {
        name = name.replaceAll("[\\\\/:*?\"<>|\\n]", "_");
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put("_display_name", name);
                v.put("mime_type", mime);
                v.put("relative_path", Environment.DIRECTORY_DOWNLOADS);
                Uri u = c.getContentResolver().insert(Uri.parse("content://media/external/downloads"), v);
                try (OutputStream out = c.getContentResolver().openOutputStream(u)) { out.write(data); }
                return "Downloads এ সেভ হলো: " + name;
            }
            File f = new File(c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), name);
            try (OutputStream out = new FileOutputStream(f)) { out.write(data); }
            return "সেভ হলো: " + f.getPath();
        } catch (Exception e) { return "সেভ করা গেল না"; }
    }

    private static String ext(String mime) {
        String e = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
        return e == null ? "bin" : e;
    }

    private static String str(String js) {
        try {
            Object o = new JSONTokener(js).nextValue();
            return o == null || o == JSONObject.NULL ? "" : String.valueOf(o);
        } catch (Exception e) { return ""; }
    }
}
