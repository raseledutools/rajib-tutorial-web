package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Talks to chatgpt.com through a hidden WebView — no API key, no server (same technique as Ras Clone's AI group chat).
 * The person logs in once (see {@link #show}); {@link #prepare} and {@link #ask} block, so call them from a worker thread.
 */
final class ChatGptWeb {

    private static final String TAG = "RasArenaWeb";
    private static final long TIMEOUT_MS = 150 * 1000;

    interface Alive {
        boolean ok();
    }

    static final class Site {
        final String id, name, home;
        final JSONObject cfg = new JSONObject();
        WebView web;
        volatile boolean ready;
        final Object lock = new Object();   // one question at a time per site
        Job job;
        String profile;                     // another account of the same site lives in its own WebView profile

        Site(String id, String name, String home, String[] input, String[] send, String[] reply, String[] stop) {
            this.id = id;
            this.name = name;
            this.home = home;
            try {
                cfg.put("input", new JSONArray(input)).put("send", new JSONArray(send))
                        .put("reply", new JSONArray(reply)).put("stop", new JSONArray(stop));
            } catch (Exception ignored) {
            }
        }

        /** the same site again for a second account */
        Site(Site b, String suffix, String label) {
            this.id = b.id + suffix;
            this.name = b.name + " " + label;
            this.home = b.home;
            this.profile = "acct" + suffix;
            try {
                java.util.Iterator<String> it = b.cfg.keys();
                while (it.hasNext()) { String k = it.next(); cfg.put(k, b.cfg.get(k)); }
            } catch (Exception ignored) {
            }
        }
    }

    private static final class Job {
        String prompt;
        int before, attempts, stable, same, resends, retype, polls;
        boolean sawBusy;
        long created = System.currentTimeMillis(), started;
        String last = "", diag = "", result, error;
        boolean probedAfter;
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicBoolean cancelled = new AtomicBoolean();
        java.util.function.Consumer<String> onPartial;   // the answer so far (not from the page-text fallback)
    }

    private final Context act;
    private final FrameLayout webLayer, popupLayer;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Site> sites = new ArrayList<>();
    private WebView popup;
    private boolean polling;

    ChatGptWeb(Context act, FrameLayout webLayer, FrameLayout popupLayer) {
        this.act = act;
        this.webLayer = webLayer;
        this.popupLayer = popupLayer;
        sites.add(new Site("chatgpt", "ChatGPT", "https://chatgpt.com/",
                new String[]{"#prompt-textarea", "div.ProseMirror[contenteditable=\"true\"]", "textarea"},
                new String[]{"#composer-submit-button", "button[data-testid=\"send-button\"]", "button[aria-label=\"Send prompt\"]", "form button[type=\"submit\"]", "button[aria-label*=\"Send\"]"},
                new String[]{"[data-message-author-role=\"assistant\"]", "article[data-turn=\"assistant\"]", "[data-testid^=\"conversation-turn-\"] .markdown", "div.markdown.prose"},
                new String[]{"button[data-testid=\"stop-button\"]", "button[aria-label*=\"Stop\"]"}));
        // Gemini and Claude: same hidden-WebView technique. Selectors are best guesses (untested) - if a site changes its page, only these lists need fixing.
        sites.add(new Site("gemini", "Gemini", "https://gemini.google.com/app",
                new String[]{"rich-textarea div.ql-editor[contenteditable=\"true\"]", "div.ql-editor[contenteditable=\"true\"]", "div[contenteditable=\"true\"][role=\"textbox\"]"},
                new String[]{"button.send-button", "button[aria-label*=\"Send\"]", "button[mattooltip*=\"Send\"]"},
                new String[]{"model-response message-content", "message-content.model-response-text", ".model-response-text"},
                new String[]{"button[aria-label*=\"Stop\"]", "button.stop"}));
        sites.add(new Site("claude", "Claude", "https://claude.ai/new",
                new String[]{"div.ProseMirror[contenteditable=\"true\"]", "div[contenteditable=\"true\"][role=\"textbox\"]", "textarea"},
                new String[]{"button[aria-label=\"Send message\"]", "button[aria-label*=\"Send\"]"},
                new String[]{"div.font-claude-response", "[data-is-streaming]", "div.font-claude-message"},
                new String[]{"button[aria-label*=\"Stop\"]"}));
        for (Site b : new ArrayList<>(sites)) sites.add(new Site(b, "2", "২"));
    }

    /** the cookies of the profile this page belongs to (a second account has its own) */
    private static CookieManager cookies(WebView w) {
        if (AiProvider.multi()) {
            try { return androidx.webkit.WebViewCompat.getProfile(w).getCookieManager(); } catch (Throwable ignored) { }
        }
        return CookieManager.getInstance();
    }

    private final java.util.Map<WebView, String> profiles = new java.util.WeakHashMap<>();

    /** Gemini goes through its API when there is a key; ChatGPT and Claude always use their page */
    private boolean viaApi(String id) { return "gemini".equals(id) && !GeminiApi.key(act).isEmpty(); }

    private final GeminiApi gemini = new GeminiApi();

    // ---------- keyboard AI mode: the visible page is typed into from our own keys ----------

    private static final String JS_BOX = "function box(c){for(var i=0;i<c.input.length;i++){var e=document.querySelector(c.input[i]);if(e)return e;}return null;}";

    /** the page's chat box always shows exactly this text */
    void mirror(String id, String text) {
        Site s = site(id);
        if (s == null || s.web == null) return;
        s.web.evaluateJavascript("(function(c,t){" + JS_BOX + "var e=box(c);if(!e)return;e.focus();"
                + "if(e.tagName==='TEXTAREA'){Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set.call(e,t);"
                + "e.dispatchEvent(new Event('input',{bubbles:true}));return;}"
                + "var r=document.createRange();r.selectNodeContents(e);var sel=window.getSelection();sel.removeAllRanges();sel.addRange(r);"
                + "document.execCommand('delete',false,null);var p=t.split('\\n');for(var k=0;k<p.length;k++){"
                + "if(k>0)document.execCommand('insertLineBreak');if(p[k])document.execCommand('insertText',false,p[k]);}})("
                + s.cfg + "," + JSONObject.quote(text) + ")", null);
    }

    /** presses the page's send button; done gets false when there is no chat box (not logged in) */
    void pressSend(String id, java.util.function.Consumer<Boolean> done) {
        Site s = site(id);
        if (s == null || s.web == null) { done.accept(false); return; }
        s.web.evaluateJavascript("(function(c){" + JS_BOX + JS_SEND + "var e=box(c);if(!e)return 'n';"
                + "var n=0;setTimeout(function go(){var b=fs(c);if(b){tp(b);return;}if(++n<12)setTimeout(go,150);},120);return 'y';})("
                + s.cfg + ")", v -> done.accept(v != null && v.contains("y")));
    }

    /** the text of the newest answer on the page, "" when there is none */
    void lastReply(String id, java.util.function.Consumer<String> done) {
        Site s = site(id);
        if (s == null || s.web == null) { done.accept(""); return; }
        s.web.evaluateJavascript("(function(c){" + JS_ALL + JS_TEXT + "var l=all(c.reply);return l.length?tx(l[l.length-1]):'';})("
                + s.cfg + ")", v -> done.accept(str(v)));
    }

    Site site(String id) {
        for (Site s : sites) if (s.id.equals(id)) return s;
        return null;
    }

    // ---------- the site's own voice ----------

    /** presses "Read aloud" under the newest answer (directly or inside its ⋯ menu); done gets false when there is no such button */
    void readAloud(String id, final java.util.function.Consumer<Boolean> done) {
        if (viaApi(id)) { done.accept(false); return; }           // no page: the phone's voice reads it
        final Site s = site(id);
        if (s == null || s.web == null) { done.accept(false); return; }
        final String head = "(function(){function hit(e){['pointerdown','mousedown','pointerup','mouseup'].forEach(function(t){"
                + "e.dispatchEvent(new (t.indexOf('pointer')==0&&window.PointerEvent?PointerEvent:MouseEvent)(t,{bubbles:true,button:0}));});e.click();}"
                + "function last(sel,re){var b=document.querySelectorAll(sel);for(var i=b.length-1;i>=0;i--){var x=b[i],"
                + "l=((x.getAttribute('aria-label')||'')+'|'+(x.getAttribute('data-testid')||'')+'|'+(x.textContent||'').slice(0,30)).split('|');"
                + "for(var k=0;k<l.length;k++)if(re.test(l[k].trim()))return x;}return null;}"
                + "var R=/^(read aloud|read response aloud|listen|play|voice-play-turn-action-button|পড়ে শোনান)$/i;";
        s.web.evaluateJavascript(head + "var r=last('button,[role=button],[role=menuitem]',R);if(r){hit(r);return 1;}"
                + "var m=last('button',/^(more actions|more|show more options)$/i);if(m){hit(m);return 2;}return 0;})()", a -> {
            if ("1".equals(a)) done.accept(true);
            else if ("2".equals(a)) ui.postDelayed(() -> s.web.evaluateJavascript(
                    head + "var r=last('[role=menuitem],button',R);if(r){hit(r);return 1;}return 0;})()", c -> done.accept("1".equals(c))), 700);
            else done.accept(false);
        });
    }

    // ---------- the site's voice mode, run inside the hidden page ----------

    /** touches the site's voice button like a finger; done gets "ok", or "no:" and the buttons the page has */
    void pressVoice(String id, final java.util.function.Consumer<String> done) {
        final Site s = site(id);
        if (s == null || s.web == null) { done.accept("no:"); return; }
        final WebView w = s.web;
        w.evaluateJavascript("(function(){var b=document.querySelectorAll('button,[role=button]'),seen=[];"
                + "for(var i=0;i<b.length;i++){var r=b[i].getBoundingClientRect();if(!r.width||!r.height||b[i].disabled)continue;"
                + "var l=(b[i].getAttribute('aria-label')||'')+' '+(b[i].getAttribute('data-testid')||'');"
                + "if(/voice mode|start voice|use voice|voice-mode|speech-button/i.test(l)&&!/dictat|stop|end /i.test(l)){"
                + "b[i].scrollIntoView({block:'center'});r=b[i].getBoundingClientRect();"
                + "return 'xy:'+(r.left+r.width/2)/window.innerWidth+':'+(r.top+r.height/2)/window.innerHeight;}"
                + "if(l.trim())seen.push(l.trim());}return 'no:'+seen.slice(-8).join(', ');})()", out -> {
            String v = str(out);
            if (!v.startsWith("xy:")) { done.accept(v); return; }
            String[] p = v.split(":");
            float x = Float.parseFloat(p[1]) * w.getWidth(), y = Float.parseFloat(p[2]) * w.getHeight();
            long t = android.os.SystemClock.uptimeMillis();
            for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
                android.view.MotionEvent e = android.view.MotionEvent.obtain(t, action == android.view.MotionEvent.ACTION_UP ? t + 60 : t, action, x, y, 0);
                w.dispatchTouchEvent(e);
                e.recycle();
            }
            done.accept("ok");
        });
    }

    /** how many answers the page shows and the text of the newest one */
    void replyState(String id, final java.util.function.BiConsumer<Integer, String> done) {
        Site s = site(id);
        if (s == null || s.web == null) return;
        s.web.evaluateJavascript("(function(c){" + JS_ALL + JS_TEXT + "var l=all(c.reply);return JSON.stringify({n:l.length,t:l.length?tx(l[l.length-1]):''});})("
                + s.cfg + ")", v -> {
            try {
                JSONObject o = new JSONObject(str(v));
                done.accept(o.optInt("n"), cleanReply(o.optString("t")));
            } catch (Exception ignored) {
            }
        });
    }

    /** leaves voice mode: loading the home page again surely releases the microphone */
    void endVoice(String id) {
        Site s = site(id);
        if (s == null || s.web == null) return;
        s.ready = false;
        s.web.loadUrl(s.home);
    }

    // ---------- pages ----------

    /** Opens the page of an AI (kept alive behind the arena). Call on the UI thread. */
    void ensureWeb(Site s) {
        if (s.web != null) return;
        s.web = makeWeb(s.profile);
        s.web.loadUrl(s.home);
        webLayer.addView(s.web, new FrameLayout.LayoutParams(-1, -1));
    }

    /** Opens every switched-on AI page and keeps checking which ones are logged in. */
    void start(List<String> onIds) {
        for (Site s : sites) if (onIds.contains(s.id)) ensureWeb(s);
        if (!polling) {
            polling = true;
            ui.postDelayed(this::poll, 4000);
        }
    }

    private void poll() {
        if (!polling) return;
        for (final Site s : sites) {
            if (s.web == null) continue;
            s.web.evaluateJavascript("(function(c){for(var i=0;i<c.input.length;i++){if(document.querySelector(c.input[i]))return 'y';}return 'n';})("
                    + s.cfg + ")", v -> s.ready = v != null && v.contains("y"));
        }
        ui.postDelayed(this::poll, 4000);
    }

    boolean isReady(String id) {
        Site s = site(id);
        return s != null && s.ready;
    }

    void show(String id) {
        Site s = site(id);
        if (s == null) return;
        ensureWeb(s);
        quietAll();
        setQuiet(s.web, false);   // the person logs in here: the keyboard must work
        s.web.bringToFront();
    }

    /** Back to the background: no page may bring up the keyboard any more. */
    void quietAll() {
        for (Site x : sites) setQuiet(x.web, true);
    }

    private static void setQuiet(WebView w, boolean q) {
        if (w instanceof QuietWebView) ((QuietWebView) w).quiet = q;
    }

    void reload(String id) {
        Site s = site(id);
        if (s != null && s.web != null) s.web.reload();
    }

    /** Back button: closes a sign-in popup first. Returns true when it was used. */
    boolean onBack(String shownId) {
        if (popup != null) {
            if (popup.canGoBack()) popup.goBack();
            else closePopup();
            return true;
        }
        Site s = shownId == null ? null : site(shownId);
        if (s != null && s.web != null && s.web.canGoBack()) {
            s.web.goBack();
            return true;
        }
        return false;
    }

    void flush() {
        try {
            CookieManager.getInstance().flush();
            for (Site s : sites) if (s.profile != null && s.web != null) cookies(s.web).flush();
        } catch (Throwable ignored) {
        }
    }

    void destroy() {
        polling = false;
        ui.removeCallbacksAndMessages(null);
        closePopup();
        for (Site s : sites) {
            if (s.job != null) s.job.cancelled.set(true);
            if (s.web != null) {
                try {
                    webLayer.removeView(s.web);
                    s.web.destroy();
                } catch (Throwable ignored) {
                }
                s.web = null;
            }
        }
        flush();
    }

    // ---------- public blocking API ----------

    /**
     * Starts a fresh chat on the site and waits until its chat box is there (= logged in).
     * Returns null when ready, or an error text.
     */
    String prepare(final String id, Alive alive) {
        final Site s = site(id);
        if (s == null) return "অজানা AI";
        if (viaApi(id)) { gemini.reset(); return null; }          // no page to open: a new chat just forgets the old one
        synchronized (s.lock) {
            if (s.web != null && s.ready) {                       // page is already open and logged in: new chat inside the page, no reload
                final CountDownLatch fl = new CountDownLatch(1);
                final boolean[] ok = {false};
                ui.post(() -> {
                    if (s.web == null) { fl.countDown(); return; }
                    s.web.evaluateJavascript("(function(){var b=document.querySelector('[data-testid=\"create-new-chat-button\"],a[aria-label=\"New chat\"],a[href=\"/\"]');"
                            + "if(b&&b.click)b.click();return 'y';})()", v -> { ok[0] = v != null && v.contains("y"); fl.countDown(); });
                });
                try { fl.await(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
                if (ok[0]) { sleep(250); return null; }
            }
            ui.post(() -> {
                ensureWeb(s);
                s.ready = false;
                // mark the old document, so its chat box is never mistaken for the new page's
                s.web.evaluateJavascript("window.__rcOld=1", v -> s.web.loadUrl(s.home));
            });
            int seen = 0;
            long t0 = System.currentTimeMillis();
            while (alive.ok() && System.currentTimeMillis() - t0 < 70000) {
                sleep(500);
                if (System.currentTimeMillis() - t0 < 2500) continue;
                final CountDownLatch cl = new CountDownLatch(1);
                final boolean[] found = {false};
                ui.post(() -> {
                    if (s.web == null) {
                        cl.countDown();
                        return;
                    }
                    s.web.evaluateJavascript("(function(c){if(window.__rcOld||document.readyState==='loading')return 'n';"
                            + "for(var i=0;i<c.input.length;i++){if(document.querySelector(c.input[i]))return 'y';}return 'n';})("
                            + s.cfg + ")", v -> {
                        found[0] = v != null && v.contains("y");
                        cl.countDown();
                    });
                });
                try {
                    cl.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
                // twice in a row: the page has stopped redrawing itself
                seen = found[0] ? seen + 1 : 0;
                if (seen >= 2) {
                    s.ready = true;
                    return null;
                }
            }
        }
        final String[] info = {""};
        final CountDownLatch il = new CountDownLatch(1);
        ui.post(() -> {
            if (s.web == null) {
                il.countDown();
                return;
            }
            s.web.evaluateJavascript("location.href.slice(0,70)+' | '+document.readyState+' | '"
                    + "+((document.body&&document.body.innerText)||'').replace(/\\s+/g,' ').slice(0,600)", v -> {
                info[0] = str(v);
                il.countDown();
            });
        });
        try {
            il.await(3, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        String low = info[0].toLowerCase(Locale.ROOT);
        if (low.contains("verify you are human") || low.contains("just a moment") || low.contains("checking your browser")
                || low.contains("captcha") || low.contains("are you a robot") || low.contains("security check")) {
            return s.name + " — সাইট verify চাইছে। 🤖 বাটন চেপে ধরে «AI লগইন» খুলুন, নিজে হাতে verify শেষ করে «✓ হয়ে গেছে» চাপুন, তারপর আবার চেষ্টা করুন।";
        }
        String shortInfo = info[0].length() > 140 ? info[0].substring(0, 140) : info[0];
        return s.name + " — চ্যাট বক্স পাওয়া যায়নি। 🤖 বাটন চেপে ধরে «AI লগইন» খুলে লগইন করুন। [" + shortInfo + "]";
    }

    /** Sends the prompt to the AI's page and returns its reply text, or null (error text in err[0]). */
    String ask(String id, String prompt, String[] err, Alive alive) {
        return ask(id, prompt, err, alive, null);
    }

    String ask(String id, String prompt, String[] err, Alive alive, java.util.function.Consumer<String> partial) {
        if (viaApi(id)) {
            String r = gemini.ask(GeminiApi.key(act), prompt, err, alive, partial);
            final String why = err[0];   // the keyboard's status line cuts long errors off
            if (r == null && why != null && !why.isEmpty())
                ui.post(() -> android.widget.Toast.makeText(act, why, android.widget.Toast.LENGTH_LONG).show());
            return r;
        }
        final Site s = site(id);
        if (s == null) {
            err[0] = "অজানা AI";
            return null;
        }
        synchronized (s.lock) {
            final Job j = new Job();
            j.prompt = prompt;
            j.onPartial = partial;
            s.job = j;
            ui.post(() -> {
                ensureWeb(s);
                trySend(s, j);
            });
            try {
                while (!j.done.await(500, TimeUnit.MILLISECONDS)) {
                    if (!alive.ok()) {
                        j.cancelled.set(true);
                        ui.post(() -> clickStop(s));
                        err[0] = "বাতিল";
                        s.job = null;
                        return null;
                    }
                }
            } catch (InterruptedException e) {
                j.cancelled.set(true);
            }
            s.job = null;
            if (j.result == null) err[0] = j.error == null ? s.name + " ব্যর্থ" : j.error;
            return j.result;
        }
    }

    /** Puts an image into the open chat's composer (the page's hidden file input) and waits until the upload shows. Returns null = ok, or an error text. */
    String attachImage(String id, final String b64, final String mime, Alive alive) {
        return attachFile(id, b64, mime, "image.jpg", alive);
    }

    /** same as attachImage, for any file under its own name */
    String attachFile(String id, final String b64, final String mime, final String fileName, Alive alive) {
        final Site s = site(id);
        if (s == null) return "অজানা AI";
        if (viaApi(id)) { gemini.attach(b64, mime); return null; }
        final String js = "(function(b,m,n){var i=document.querySelector('input[type=file]');if(!i)return 'noinput';try{var bin=atob(b),u=new Uint8Array(bin.length);"
                + "for(var k=0;k<bin.length;k++)u[k]=bin.charCodeAt(k);var f=new File([u],n,{type:m});var dt=new DataTransfer();dt.items.add(f);"
                + "i.files=dt.files;i.dispatchEvent(new Event('change',{bubbles:true}));return 'ok';}catch(x){return 'err';}})("
                + JSONObject.quote(b64) + "," + JSONObject.quote(mime) + "," + JSONObject.quote(fileName) + ")";
        final String[] res = {""};
        final CountDownLatch l = new CountDownLatch(1);
        ui.post(() -> {
            if (s.web == null) { l.countDown(); return; }
            s.web.evaluateJavascript(js, v -> { res[0] = str(v); l.countDown(); });
        });
        try { l.await(10, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        if (!"ok".equals(res[0])) return s.name + " te chhobi attach kora jayni [" + res[0] + "]";
        long t0 = System.currentTimeMillis();
        while (alive.ok() && System.currentTimeMillis() - t0 < 25000) {
            sleep(700);
            final String[] seen = {"n"};
            final CountDownLatch cl = new CountDownLatch(1);
            ui.post(() -> {
                if (s.web == null) { cl.countDown(); return; }
                s.web.evaluateJavascript("(function(){return document.querySelector('[data-testid*=\"attach\"],[aria-label*=\"Remove\"],[aria-label*=\"remove\"],img[src^=\"blob:\"]')?'y':'n';})()",
                        v -> { seen[0] = str(v); cl.countDown(); });
            });
            try { cl.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            if ("y".equals(seen[0])) { sleep(1500); return null; }
        }
        return "chhobi upload hoyni (somoy sesh)";
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }

    // ---------- driving the page (same technique as the AI group chat) ----------

    private static final String JS_ALL = "function oc(h,n){if(!n)return 0;var c=0,i=-1;while((i=h.indexOf(n,i+1))>=0)c++;return c;}function all(l){for(var i=0;i<l.length;i++){var e=document.querySelectorAll(l[i]);if(e.length)return e;}return [];}";

    /** tx(el): the answer as plain text the way it looks: line breaks, list numbers and code kept, buttons left out */
    private static final String JS_TEXT = ""
            + "function tx(root){var out='';function nl(n){if(!out)return;var m=out.length-out.replace(/\\n+$/,'').length;while(m++<n)out+='\\n';}"
            + "function walk(x){if(x.nodeType===3){var v=x.nodeValue.replace(/\\s+/g,' ');if(!out||/\\s$/.test(out))v=v.replace(/^ /,'');out+=v;return;}"
            + "if(x.nodeType!==1)return;var g=x.tagName;if(/^(BUTTON|SVG|STYLE|SCRIPT)$/i.test(g)||x.getAttribute('aria-hidden')==='true'||/sr-only/.test(String(x.getAttribute('class')||'')))return;"
            + "if(g==='BR'){out+='\\n';return;}if(g==='PRE'){nl(2);var c=x.querySelector('code')||x;out+=c.textContent.replace(/\\n+$/,'');nl(2);return;}"
            + "if(g==='LI'){nl(1);var p=x.parentElement,d=0,q=p;while(q&&q!==root){if(q.tagName==='LI')d++;q=q.parentElement;}out+=new Array(d+1).join('  ');"
            + "if(p&&p.tagName==='OL'){out+=((parseInt(p.getAttribute('start'))||1)+Array.prototype.indexOf.call(p.children,x))+'. ';}else out+='• ';"
            + "for(var k=x.firstChild;k;k=k.nextSibling){if(k.nodeType===1&&k.tagName==='P'){for(var m=k.firstChild;m;m=m.nextSibling)walk(m);}else walk(k);}return;}"
            + "var list=(g==='UL'||g==='OL'),para=/^(P|H[1-6]|TABLE|BLOCKQUOTE|HR)$/.test(g)||(list&&!(x.parentElement&&x.parentElement.tagName==='LI'));"
            + "var block=para||list||/^(DIV|TR|SECTION|ARTICLE)$/.test(g);if(para)nl(2);else if(block)nl(1);if((g==='TD'||g==='TH')&&x.previousElementSibling)out+=' | ';"
            + "for(var c=x.firstChild;c;c=c.nextSibling)walk(c);if(para)nl(2);else if(block)nl(1);}"
            + "walk(root);return out.replace(/[ \\t]+\\n/g,'\\n').trim();}";

    /** fs(c): finds the visible, enabled send button (selectors first, then any send-like button near the input). tp(b): full pointer/mouse click sequence. */
    private static final String JS_SEND = "function vis(x){return x&&x.getClientRects&&x.getClientRects().length>0&&!x.disabled&&x.getAttribute('aria-disabled')!=='true';}"
            + "function fs(c){for(var i=0;i<c.send.length;i++){var l=document.querySelectorAll(c.send[i]);for(var j=0;j<l.length;j++){var x=l[j];if(x.tagName!=='BUTTON'){var y=x.querySelector&&x.querySelector('button');if(y)x=y;}if(vis(x))return x;}}"
            + "var e=null;for(var i=0;i<c.input.length&&!e;i++)e=document.querySelector(c.input[i]);var p=e;"
            + "for(var d=0;p&&d<8;d++){p=p.parentElement;if(!p)break;var bs=p.querySelectorAll('button,[role=button]');var best=null;"
            + "for(var k=0;k<bs.length;k++){var z=bs[k];var t=((z.getAttribute('aria-label')||'')+' '+String(z.className||'')+' '+(z.innerText||'')).toLowerCase();"
            + "if(/stop|mic|voice|upload|attach|plus|menu|tool|থামা|মাইক/.test(t))continue;"
            + "if(/send|submit|arrow_upward|পাঠ|প্রম্পট|প্রেরণ/.test(t)&&vis(z))best=z;}if(best)return best;}return ds(e);}"
            // DeepSeek: the send button has no text or label - it is the right-most enabled icon button of the composer
            + "function ds(e){if(!e||location.hostname.indexOf('deepseek')<0)return null;var p=e;"
            + "for(var d=0;p&&d<6;d++){p=p.parentElement;if(!p)break;var bs=p.querySelectorAll('button,[role=button],.ds-icon-button');var best=null,bx=-1;"
            + "for(var k=0;k<bs.length;k++){var z=bs[k];if(!vis(z)||(z.innerText||'').trim()||/disabled/i.test(String(z.getAttribute('class')||'')))continue;"
            + "var x=z.getBoundingClientRect().right;if(x>bx){bx=x;best=z;}}if(best)return best;}return null;}"
            + "function tp(b){try{b.scrollIntoView({block:'center'});}catch(x){}var r=b.getBoundingClientRect();"
            + "var o={bubbles:true,cancelable:true,view:window,clientX:r.left+r.width/2,clientY:r.top+r.height/2,button:0};"
            + "['pointerdown','mousedown','pointerup','mouseup','click'].forEach(function(n){try{var C=(n.indexOf('pointer')===0&&window.PointerEvent)?PointerEvent:MouseEvent;b.dispatchEvent(new C(n,o));}catch(x){}});}";

    private void trySend(final Site s, final Job j) {
        if (j.cancelled.get() || s.job != j) return;
        if (s.web == null) {
            finish(s, j, null, s.name + " পেজ খোলা নেই");
            return;
        }
        String js = "(function(c,t,pt,k){function q(l){for(var i=0;i<l.length;i++){var e=document.querySelector(l[i]);if(e)return e;}return null;}"
                + JS_ALL + JS_SEND
                + "var e=q(c.input);if(!e)return 'noinput';var n=all(c.reply).length;e.focus();"
                + "var bt0=(document.body?document.body.innerText:'');if(window.__rcKey!==k){window.__rcKey=k;window.__rcTc=pt?oc(bt0,pt):0;}"
                + "if(e.tagName==='TEXTAREA'){var s=Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set;"
                + "s.call(e,t);e.dispatchEvent(new Event('input',{bubbles:true}));}"
                + "else{var r=document.createRange();r.selectNodeContents(e);var sel=window.getSelection();sel.removeAllRanges();sel.addRange(r);"
                + "document.execCommand('delete',false,null);"
                + "var pr=t.split('\\n');for(var k=0;k<pr.length;k++){if(k>0)document.execCommand('insertLineBreak');if(pr[k])document.execCommand('insertText',false,pr[k]);}"
                + "if(!(e.innerText||'').trim()){try{var dt=new DataTransfer();dt.setData('text/plain',t);"
                + "e.dispatchEvent(new ClipboardEvent('paste',{clipboardData:dt,bubbles:true,cancelable:true}));}catch(x){}}"
                + "if(!(e.innerText||'').trim()){e.innerHTML='<p></p>';e.firstChild.textContent=t;"
                + "e.dispatchEvent(new InputEvent('input',{bubbles:true,inputType:'insertText',data:t}));}}"
                + "if(!((e.tagName==='TEXTAREA'?e.value:(e.innerText||''))+'').trim())return 'noinsert:'+n;"
                + "var tries=0;setTimeout(function go(){var b=fs(c);if(b){tp(b);return;}"
                + "if(++tries<24){setTimeout(go,170);return;}"
                + "['keydown','keypress','keyup'].forEach(function(k){e.dispatchEvent(new KeyboardEvent(k,{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));});},150);"
                + "return 'ok:'+n;})(" + s.cfg + "," + JSONObject.quote(j.prompt) + "," + JSONObject.quote(promptTail(j.prompt)) + "," + j.created + ")";
        s.web.evaluateJavascript(js, v -> {
            if (s.job != j || j.cancelled.get()) return;
            String r = str(v);
            j.diag = "send=" + r;
            if (r.startsWith("ok:")) {
                j.before = Integer.parseInt(r.substring(3));
                j.started = System.currentTimeMillis();
                ui.postDelayed(() -> check(s, j), 400);
                ui.postDelayed(() -> verifySend(s, j), 4500);
            } else if (r.startsWith("noinsert:") && j.attempts % 2 == 1) {
                j.attempts++;
                nativeType(s, j, Integer.parseInt(r.substring(9)));
            } else if (++j.attempts < 25) {
                ui.postDelayed(() -> trySend(s, j), 1000);
            } else {
                finish(s, j, null, s.name + "-এর পেজে লেখা বসানো যায়নি [" + j.diag + "]। 🤖 বাটন চেপে ধরে লগইন দেখুন।");
            }
        });
    }

    /** Last resort: type through the WebView's own input connection, like a keyboard. */
    private void nativeType(final Site s, final Job j, final int before) {
        String focus = "(function(c){for(var i=0;i<c.input.length;i++){var e=document.querySelector(c.input[i]);if(e){e.focus();return 'f';}}return 'n';})(" + s.cfg + ")";
        s.web.evaluateJavascript(focus, v -> {
            if (s.job != j || j.cancelled.get()) return;
            try {
                s.web.requestFocus();
                android.view.inputmethod.InputConnection ic = s.web.onCreateInputConnection(new android.view.inputmethod.EditorInfo());
                if (ic != null) ic.commitText(j.prompt, 1);
            } catch (Exception ex) {
                Log.e(TAG, "native type", ex);
            }
            ui.postDelayed(() -> nativeSend(s, j, before), 700);
        });
    }

    private void nativeSend(final Site s, final Job j, final int before) {
        if (s.job != j || j.cancelled.get()) return;
        String js = "(function(c){function q(l){for(var i=0;i<l.length;i++){var e=document.querySelector(l[i]);if(e)return e;}return null;}"
                + JS_SEND
                + "var e=q(c.input);var len=e?((e.tagName==='TEXTAREA'?e.value:(e.innerText||''))+'').trim().length:-1;"
                + "if(len>0){var b=fs(c);if(b){tp(b);return 'clicked:'+len;}return 'nobtn:'+len;}"
                + "return 'empty:'+len;})(" + s.cfg + ")";
        s.web.evaluateJavascript(js, v -> {
            if (s.job != j || j.cancelled.get()) return;
            String r = str(v);
            if (r.startsWith("clicked:") || r.startsWith("nobtn:")) {
                if (r.startsWith("nobtn:")) nativeEnter(s, j);
                j.before = before;
                j.started = System.currentTimeMillis();
                ui.postDelayed(() -> check(s, j), 400);
                ui.postDelayed(() -> verifySend(s, j), 4500);
            } else if (j.attempts < 25) {
                ui.postDelayed(() -> trySend(s, j), 1000);
            } else {
                finish(s, j, null, s.name + "-এ লেখা বসানো যায়নি (নেটিভ টাইপিংও কাজ করেনি) [" + r + "]");
            }
        });
    }

    private void nativeEnter(final Site s, final Job j) {
        String focus = "(function(c){for(var i=0;i<c.input.length;i++){var e=document.querySelector(c.input[i]);if(e){e.focus();return 'f';}}return 'n';})(" + s.cfg + ")";
        s.web.evaluateJavascript(focus, v -> {
            if (s.job != j || j.cancelled.get()) return;
            s.web.requestFocus();
            s.web.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER));
            s.web.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER));
        });
    }

    /** Real touch on the send button (trusted event), for pages that ignore script clicks. */
    private void nativeTap(final Site s, final Job j) {
        String js = "(function(c){" + JS_SEND + "var b=fs(c);if(!b)return '';try{b.scrollIntoView({block:'center'});}catch(x){}"
                + "var r=b.getBoundingClientRect();return JSON.stringify({x:r.left+r.width/2,y:r.top+r.height/2,d:window.devicePixelRatio||1});})(" + s.cfg + ")";
        s.web.evaluateJavascript(js, v -> {
            if (s.job != j || j.cancelled.get()) return;
            try {
                String r = str(v);
                if (r == null || r.isEmpty()) {
                    nativeEnter(s, j);
                    return;
                }
                JSONObject o = new JSONObject(r);
                final float x = (float) (o.getDouble("x") * o.getDouble("d"));
                final float y = (float) (o.getDouble("y") * o.getDouble("d"));
                final long t = android.os.SystemClock.uptimeMillis();
                android.view.MotionEvent dn = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
                dn.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                s.web.dispatchTouchEvent(dn);
                dn.recycle();
                ui.postDelayed(() -> {
                    android.view.MotionEvent up = android.view.MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, x, y, 0);
                    up.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                    s.web.dispatchTouchEvent(up);
                    up.recycle();
                }, 80);
            } catch (Exception ex) {
                Log.e(TAG, "native tap", ex);
            }
        });
    }

    /** The text was typed but the AI never started answering: press send again. */
    private void verifySend(final Site s, final Job j) {
        if (s.job != j || j.cancelled.get() || !j.last.isEmpty()) return;
        String js = "(function(c){function q(l){for(var i=0;i<l.length;i++){var e=document.querySelector(l[i]);if(e)return e;}return null;}"
                + JS_ALL
                + "var e=q(c.input);var len=-1;if(e){len=((e.tagName==='TEXTAREA'?e.value:(e.innerText||''))+'').trim().length;}"
                + "return JSON.stringify({len:len,n:all(c.reply).length,busy:!!q(c.stop)});})(" + s.cfg + ")";
        s.web.evaluateJavascript(js, v -> {
            if (s.job != j || j.cancelled.get()) return;
            try {
                JSONObject o = new JSONObject(str(v));
                boolean stuck = o.optInt("len") > 0 && !o.optBoolean("busy") && o.optInt("n") <= j.before;
                if (!stuck) return;
                if (j.resends >= 6) {
                    finish(s, j, null, s.name + "-এ মেসেজ পাঠানো যায়নি (সেন্ড বাটন কাজ করেনি)");
                    return;
                }
                j.resends++;
                if (j.resends == 2 || j.resends == 4) {
                    nativeTap(s, j);
                } else if (j.resends == 3) {
                    nativeEnter(s, j);
                } else {
                    s.web.evaluateJavascript("(function(c){function q(l){for(var i=0;i<l.length;i++){var e=document.querySelector(l[i]);if(e)return e;}return null;}"
                            + JS_SEND
                            + "var e=q(c.input);var b=fs(c);"
                            + "if(b){tp(b);return 'clicked';}"
                            + "if(e){e.focus();['keydown','keypress','keyup'].forEach(function(k){e.dispatchEvent(new KeyboardEvent(k,{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));});return 'enter';}"
                            + "return 'none';})(" + s.cfg + ")", null);
                }
                ui.postDelayed(() -> verifySend(s, j), 4000);
            } catch (Exception e) {
                Log.e(TAG, "verify " + s.id, e);
            }
        });
    }

    private void check(final Site s, final Job j) {
        if (s.job != j || j.cancelled.get()) return;
        String js = "(function(c,pt,k){function q(l){for(var i=0;i<l.length;i++){var e=document.querySelector(l[i]);if(e)return e;}return null;}"
                + JS_ALL
                + "var r=all(c.reply);var last=r.length?r[r.length-1]:null;"
                + "var bt=(document.body?document.body.innerText:'');var ix=pt?bt.lastIndexOf(pt):-1;var fb=ix>=0?bt.slice(ix+pt.length,ix+pt.length+20000):'';"
                + "if(fb){var ui={};document.querySelectorAll('button,[role=button],[role=menu],[role=menuitem],nav,aside,header,footer,fieldset,bard-sidenav,input-area-v2,model-selector,bard-mode-switcher').forEach(function(u){"
                + "(u.innerText||'').split(String.fromCharCode(10)).forEach(function(l){l=l.trim();if(l&&l.length<80)ui[l]=1;});});"
                + "fb=fb.split(String.fromCharCode(10)).filter(function(l){return !ui[l.trim()];}).join(String.fromCharCode(10));}"
                + "var tcd=pt?oc(bt,pt)-(window.__rcKey===k?window.__rcTc:0):0;"
                // DeepSeek still reasoning: no page-text fallback, or the reasoning gets taken as the answer
                + "if(!r.length&&document.querySelector('.ds-think-content')){fb='';tcd=0;}"
                + "return JSON.stringify({fb:fb,tcd:tcd,n:r.length,text:last?(last.innerText||last.textContent||'').trim():'',busy:!!q(c.stop),"
                + "roles:document.querySelectorAll('[data-message-author-role]').length,art:document.querySelectorAll('article').length});})("
                + s.cfg + "," + JSONObject.quote(promptTail(j.prompt)) + "," + j.created + ")";
        s.web.evaluateJavascript(js, v -> {
            if (s.job != j || j.cancelled.get()) return;
            try {
                JSONObject o = new JSONObject(str(v));
                int n = o.optInt("n");
                String text = cleanReply(o.optString("text"));
                boolean viaFb = false;
                if ((n <= j.before || text.isEmpty()) && o.optInt("tcd") > 0) {
                    String fbt = cleanFallback(o.optString("fb"));
                    if (fbt.length() >= 30) {   // shorter than this is a label, not an answer
                        text = fbt;
                        viaFb = true;
                    }
                }
                boolean busy = o.optBoolean("busy");
                if (busy) j.sawBusy = true;
                j.diag = "n=" + n + ", before=" + j.before + ", busy=" + busy + ", len=" + text.length()
                        + ", roles=" + o.optInt("roles") + ", art=" + o.optInt("art") + ", tcd=" + o.optInt("tcd");
                if ((n > j.before || viaFb) && !text.isEmpty()) {
                    if (text.equals(j.last)) j.same++;
                    else j.same = 0;
                    if (!busy && text.equals(j.last)) j.stable++;
                    else j.stable = 0;
                    j.last = text;
                    if (!viaFb && j.onPartial != null) {
                        try { j.onPartial.accept(text); } catch (Throwable ignored) { }
                    }
                    // a "stop" button that never goes away must not block the reply forever
                    if (j.stable >= (viaFb ? 28 : j.sawBusy ? 2 : 6) || j.same >= 56) {
                        finish(s, j, text, null);
                        return;
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "check " + s.id, e);
            }
            long age = System.currentTimeMillis() - j.started;
            if (j.last.isEmpty() && age > 25000 && j.retype < 2 && j.diag.startsWith("n=0")
                    && j.diag.contains("busy=false") && j.diag.contains("roles=0") && j.diag.contains("art=0")) {
                j.retype++;
                j.attempts = 1;
                trySend(s, j);
                ui.postDelayed(() -> nativeEnter(s, j), 3500);
                return;
            }
            if (j.last.isEmpty() && age > 75000 && j.diag.startsWith("n=0")) {
                finish(s, j, null, s.name + " — পাঠানোর ৭৫ সেকেন্ড পরও উত্তর শুরু হয়নি [" + j.diag + "]");
                return;
            }
            if (age > TIMEOUT_MS) {
                finish(s, j, j.last.isEmpty() ? null : j.last, s.name + " সময়মতো উত্তর দেয়নি [" + j.diag + "]");
            } else {
                ui.postDelayed(() -> check(s, j), 250);
            }
        });
    }

    private void finish(Site s, Job j, String text, String error) {
        if (j.done.getCount() == 0) return;
        j.result = text;
        j.error = text != null ? null : error;
        j.done.countDown();
    }

    void clickStop(Site s) {
        if (s.web == null) return;
        s.web.evaluateJavascript("(function(c){for(var i=0;i<c.stop.length;i++){var e=document.querySelector(c.stop[i]);"
                + "if(e&&e.click){e.click();return 'x';}}return '';})(" + s.cfg + ")", null);
    }

    // ---------- text helpers ----------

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

    private static String cleanFallback(String fb) {
        if (fb == null) return "";
        String low = fb.toLowerCase(Locale.ROOT);
        int cut = low.indexOf("can make mistakes");
        if (cut < 0) cut = fb.indexOf("ভুল করতে পারে");
        if (cut >= 0) cut = fb.lastIndexOf('\n', cut) + 1;   // drop the whole footer line
        if (cut >= 0) fb = fb.substring(0, cut).replaceAll("(?i)\\s*chatgpt\\s*$", "");
        StringBuilder sb = new StringBuilder();
        for (String ln : fb.split("\n")) {
            String x = ln.trim();
            if (x.matches("(?i)(ask anything|message chatgpt|attach|search|voice|upgrade|copy|share|edit message|good response|bad response|read aloud|more actions|try again|regenerate|switch model|thinking|chatgpt is typing|stop streaming)")) continue;
            if (x.matches("(?i)((claude|gemini)\\s*)?(sonnet|opus|haiku|fable)(\\s*[0-9.]+)?(\\s*(extended|thinking|adaptive))?")) continue;
            if (x.matches("(?i)(gemini\\s*)?([0-9.]+\\s*)?(flash|pro|flash-lite|fast|thinking|auto|deep ?think)(\\s*[0-9.]+)?")) continue;
            if (x.matches("(?i)(extended|adaptive|tools|chats?|new chat|recent|deep research|canvas|show thinking|analyzing|just a (sec|moment).*)")) continue;
            sb.append(ln).append("\n");
        }
        return cleanReply(sb.toString());
    }

    private static String cleanReply(String t) {
        if (t == null) return "";
        t = t.replace("\r", "").replaceAll("[\\p{Co}\\uFFFC\\uFFFD\\u200B\\u2060\\uFEFF]", "")
                .replaceFirst("(?is)^\\s*(claude responded|gemini said|chatgpt said)\\s*:?\\s*", "");
        StringBuilder sb = new StringBuilder();
        for (String ln : t.split("\n", -1)) {
            String x = ln.trim();
            if (!x.isEmpty() && x.matches("[\\p{Co}\\p{Cn}\\p{Cf}\\uFFFC\\uFFFD\\s]*")) continue;
            if (x.matches("(?i)(just now|\\d+\\s*(seconds?|minutes?|hours?) ago|\\d{1,2}:\\d{2}\\s*(am|pm)?)")) continue;
            if (x.matches("(?i)(www\\.)?[a-z0-9-]+(\\.[a-z0-9-]+)+(\\s*\\+\\d+)?") || x.matches("(?i)searched the web|\\+\\d+")) continue;
            sb.append(ln).append("\n");
        }
        t = sb.toString().replaceAll("\n{3,}", "\n\n").trim();
        // Claude shows a cut-off preview ("…") before the full text: keep only the full text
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

    private static String str(String jsValue) {
        try {
            Object o = new JSONTokener(jsValue).nextValue();
            return o == null || o == JSONObject.NULL ? "" : String.valueOf(o);
        } catch (Exception e) {
            return "";
        }
    }

    // ---------- WebView setup (same as the group chat, so the same logins work) ----------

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
        st.setSupportMultipleWindows(true);
        st.setJavaScriptCanOpenWindowsAutomatically(true);
        st.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        if (android.os.Build.VERSION.SDK_INT >= 23) st.setOffscreenPreRaster(true);
        if (android.os.Build.VERSION.SDK_INT >= 26) w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);   // keep the hidden page at full speed
        st.setUserAgentString(WebSettings.getDefaultUserAgent(act)
                .replace("; wv", "")
                .replaceAll(" Version/\\d+\\.\\d+", ""));
        CookieManager cm = cookies(w);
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
                for (Site s : sites) {
                    if (s.web != view) continue;
                    webLayer.removeView(view);
                    try {
                        view.destroy();
                    } catch (Throwable ignored) {
                    }
                    s.web = null;
                    s.ready = false;
                    ensureWeb(s);
                    final Job j = s.job;
                    if (j != null) {
                        j.attempts = 0;
                        j.retype = 0;
                        j.last = "";
                        ui.postDelayed(() -> { if (s.job == j) trySend(s, j); }, 8000);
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
                    act.startActivity((scheme.equals("intent")
                            ? android.content.Intent.parseUri(uri.toString(), android.content.Intent.URI_INTENT_SCHEME)
                            : new android.content.Intent(android.content.Intent.ACTION_VIEW, uri)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable t) {
                    Log.e(TAG, "link not opened: " + uri, t);
                }
                return true;
            }
        };
    }

    /**
     * The AI pages work hidden behind the arena, and they focus their own chat box (autofocus, and our own e.focus() before typing).
     * A WebView that says "I am not a text editor" never makes the keyboard appear. Only the page the person opened to log in
     * (see {@link #show}) is allowed to use the keyboard.
     */
    private static final class QuietWebView extends WebView {
        volatile boolean quiet = true;

        QuietWebView(android.content.Context c) {
            super(c);
        }

        @Override
        public boolean onCheckIsTextEditor() {
            return !quiet && super.onCheckIsTextEditor();
        }
    }

    private WebView makeWeb(String profile) {
        WebView w = new QuietWebView(act);
        if (profile != null && AiProvider.multi()) {
            try { androidx.webkit.WebViewCompat.setProfile(w, profile); profiles.put(w, profile); } catch (Throwable ignored) { }
        }
        configure(w);
        w.setWebViewClient(makeClient());
        w.setDownloadListener((url, ua, disposition, mime, length) -> AiFiles.download(act, w, url, disposition, mime));
        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final android.webkit.PermissionRequest req) {     // microphone for voice chat
                String host = req.getOrigin() == null ? "" : String.valueOf(req.getOrigin().getHost());
                boolean ours = host.matches("(.*\\.)?(claude\\.ai|chatgpt\\.com|openai\\.com)|gemini\\.google\\.com");
                boolean allowed = android.os.Build.VERSION.SDK_INT < 23
                        || act.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
                for (String r : req.getResources()) {
                    if (ours && allowed && android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) {
                        req.grant(new String[]{r});
                        return;
                    }
                }
                req.deny();
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message msg) {
                closePopup();
                WebView pw = new WebView(act);
                String pf = profiles.get(view);
                if (pf != null && AiProvider.multi()) {                // a sign-in window opened by a second account stays in that account
                    try { androidx.webkit.WebViewCompat.setProfile(pw, pf); profiles.put(pw, pf); } catch (Throwable ignored) { }
                }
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
                popupLayer.setVisibility(android.view.View.VISIBLE);
                popupLayer.addView(pw, new FrameLayout.LayoutParams(-1, -1));
                WebView.WebViewTransport t = (WebView.WebViewTransport) msg.obj;
                t.setWebView(pw);
                msg.sendToTarget();
                return true;
            }
        });
        return w;
    }

    void closePopup() {
        if (popup == null) return;
        WebView p = popup;
        popup = null;
        popupLayer.removeView(p);
        popupLayer.setVisibility(android.view.View.GONE);
        try {
            p.destroy();
        } catch (Throwable ignored) {
        }
        flush();
    }
}
