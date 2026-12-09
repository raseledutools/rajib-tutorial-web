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
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * claude.ai's own chat page, logged in as the chosen account, with the buttons you do not need hidden.
 * Used full screen and inside the floating window.
 */
class ClaudeChatView extends FrameLayout {

    interface Host {
        /** Opens the phone's file picker for the page; returns false if that is not possible here. */
        boolean chooseFile(Intent picker);
    }

    private static final String SITE = "https://claude.ai";
    private static final String HOME = "https://claude.ai/new";

    private final Host host;
    private AccountStore.Account account;
    private WebView web;
    private ValueCallback<Uri[]> chooser;

    ClaudeChatView(Context c, String accountId, boolean fitSystemWindows, Host host) {
        super(c);
        this.host = host;
        this.account = AccountStore.find(c, accountId);
        setFitsSystemWindows(fitSystemWindows);
        buildWeb();
        addView(web, new LayoutParams(-1, -1));
    }

    // ---------- used by the hosts ----------

    void start() {
        applyAccountCookies();
        if (account == null || account.cookies.isEmpty()) {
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

    /** @return true if the back press was used up here (page history went back). */
    boolean handleBack() {
        if (web != null && web.canGoBack()) {
            web.goBack();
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
        start();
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
            Log.e("RasClone", "account cookies failed", t);
        }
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
                inject(v);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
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
        String css = AccountStore.lookCss(getContext());
        String js = AccountStore.lookJs(getContext());
        if (css.isEmpty() && js.isEmpty()) {
            String[] preset = SiteStore.presetFor(SITE);
            css = preset[0];
            js = preset[1];
        }
        if (!css.isEmpty() || !js.isEmpty()) v.evaluateJavascript(SiteActivity.buildInject(css, js), null);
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
