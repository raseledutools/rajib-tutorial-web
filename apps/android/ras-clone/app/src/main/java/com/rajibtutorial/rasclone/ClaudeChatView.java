package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * claude.ai's own page with the buttons you do not need hidden. The login is kept by the slot's own
 * web data (each slot runs in its own process), so nothing has to be swapped when you switch.
 */
class ClaudeChatView extends FrameLayout {

    static final String HOME = "https://claude.ai/new";
    private static final String SITE = "https://claude.ai";

    interface Host {
        /** Opens the phone's file picker for the page; returns false if that is not possible here. */
        boolean chooseFile(Intent picker);
    }

    private final Host host;
    private WebView web;
    private ValueCallback<Uri[]> chooser;
    private String css = "";
    private String js = "";
    private boolean loaded;
    private String pending;

    ClaudeChatView(Context c, boolean fitSystemWindows, Host host) {
        super(c);
        this.host = host;
        setFitsSystemWindows(fitSystemWindows);
        buildWeb();
        addView(web, new LayoutParams(-1, -1));
    }

    void setLook(String css, String js) {
        this.css = css == null ? "" : css;
        this.js = js == null ? "" : js;
    }

    void load(String url) {
        if (web != null) web.loadUrl(url == null ? HOME : url);
    }

    String currentUrl() {
        String u = web == null ? null : web.getUrl();
        return u == null ? HOME : u;
    }

    /** Puts text into the chat box (no sending). Waits for the page if it is still loading. */
    void pasteNow(String text) {
        if (text == null || text.isEmpty()) return;
        if (!loaded || web == null) {
            pending = text;
            return;
        }
        web.evaluateJavascript("(function(t){var n=0;(function go(){"
                + "var e=document.querySelector('div[contenteditable=\"true\"].ProseMirror')"
                + "||document.querySelector('[contenteditable=\"true\"]')||document.querySelector('textarea');"
                + "if(!e){if(++n<60)setTimeout(go,250);return;}"
                + "e.focus();"
                + "if(e.tagName==='TEXTAREA'){var d=Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set;"
                + "d.call(e,(e.value?e.value+'\\n':'')+t);e.dispatchEvent(new Event('input',{bubbles:true}));}"
                + "else{var r=document.createRange();r.selectNodeContents(e);r.collapse(false);"
                + "var s=window.getSelection();s.removeAllRanges();s.addRange(r);"
                + "document.execCommand('insertText',false,t);}})();})(" + org.json.JSONObject.quote(text) + ")", null);
    }

    void flush() {
        try {
            CookieManager.getInstance().flush();
        } catch (Throwable ignored) {
            // cookie jar not available
        }
    }

    void logout() {
        CookieManager cm = CookieManager.getInstance();
        cm.removeAllCookies(null);
        cm.flush();
        android.webkit.WebStorage.getInstance().deleteAllData();
    }

    void destroy() {
        flush();
        if (web != null) {
            web.destroy();
            web = null;
        }
    }

    /** @return true if the back press was used up here (page history went back). */
    boolean handleBack() {
        if (web != null && web.canGoBack()) {
            web.goBack();
            return true;
        }
        return false;
    }

    void onFileResult(int resultCode, Intent data) {
        if (chooser != null) {
            chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data));
            chooser = null;
        }
    }

    /** Adds a small button that copies the page's structure, so hiding rules can be written exactly. */
    void enableDump() {
        Button b = new Button(getContext());
        b.setText("📋 স্ট্রাকচার কপি");
        b.setAllCaps(false);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        lp.setMargins(16, 16, 16, 160);
        b.setOnClickListener(v -> web.evaluateJavascript(SiteActivity.DUMP_JS, value -> {
            try {
                String text = String.valueOf(new org.json.JSONTokener(value).nextValue());
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("structure", text));
                Toast.makeText(getContext(), "কপি হয়েছে — চ্যাটে পেস্ট করুন", Toast.LENGTH_LONG).show();
            } catch (Throwable t) {
                Log.e("RasClone", "dump failed", t);
            }
        }));
        addView(b, lp);
    }

    // ---------- the page ----------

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

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
                loaded = false;
                inject(v);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                loaded = true;
                if (pending != null) {
                    String t = pending;
                    pending = null;
                    pasteNow(t);
                }
                inject(v);
                matchBars();
                v.postDelayed(ClaudeChatView.this::matchBars, 1500);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (host == null) return false;
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = cb;
                try {
                    if (host.chooseFile(params.createIntent())) return true;
                } catch (Throwable t) {
                    Log.e("RasClone", "file picker failed", t);
                }
                chooser = null;
                return false;
            }
        });
    }

    /** CSS/JS that hides the buttons you do not use (your own rules, else the built-in claude.ai look). */
    private void inject(WebView v) {
        String c = css;
        String j = js;
        if (c.isEmpty() && j.isEmpty()) {
            String[] preset = SiteStore.presetFor(SITE);
            c = preset[0];
            j = preset[1];
        }
        if (!c.isEmpty() || !j.isEmpty()) v.evaluateJavascript(SiteActivity.buildInject(c, j), null);
    }

    /** Paints the status and navigation bars in the page's own colour (full-screen host only). */
    private void matchBars() {
        if (web == null || !(getContext() instanceof Activity)) return;
        final Activity a = (Activity) getContext();
        web.evaluateJavascript("(function(){var e=document.body;var c=e?getComputedStyle(e).backgroundColor:'';"
                + "if(!c||c.indexOf('rgba(0, 0, 0, 0)')===0){c=getComputedStyle(document.documentElement).backgroundColor;}"
                + "return c;})()", value -> {
            try {
                String v = String.valueOf(new org.json.JSONTokener(value).nextValue());
                Matcher m = Pattern.compile("rgba?\\((\\d+),\\s*(\\d+),\\s*(\\d+)(?:,\\s*([\\d.]+))?\\)").matcher(v);
                if (!m.find()) return;
                if (m.group(4) != null && Float.parseFloat(m.group(4)) == 0f) return;
                int r = Integer.parseInt(m.group(1));
                int g = Integer.parseInt(m.group(2));
                int b = Integer.parseInt(m.group(3));
                int color = 0xFF000000 | (r << 16) | (g << 8) | b;
                a.getWindow().setStatusBarColor(color);
                a.getWindow().setNavigationBarColor(color);
                setBackgroundColor(color);
                boolean light = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0 > 0.6;
                int flags = a.getWindow().getDecorView().getSystemUiVisibility();
                if (android.os.Build.VERSION.SDK_INT >= 23) {
                    flags = light ? (flags | android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
                                  : (flags & ~android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
                }
                a.getWindow().getDecorView().setSystemUiVisibility(flags);
            } catch (Throwable t) {
                Log.e("RasClone", "bar colour failed", t);
            }
        });
    }
}
