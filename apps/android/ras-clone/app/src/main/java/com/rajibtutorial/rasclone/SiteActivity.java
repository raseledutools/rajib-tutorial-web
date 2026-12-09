package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;

/**
 * A saved website opened like an app: full screen, no address bar, its own recents entry.
 * Runs on the phone's Chromium WebView engine, so pages load as fast as in Chrome.
 */
public class SiteActivity extends Activity {

    static final String EXTRA_URL = "url";
    static final String EXTRA_NAME = "name";
    static final String EXTRA_ID = "id";
    static final String EXTRA_DUMP = "dump";
    private static final int REQ_FILE = 71;

    private WebView web;
    private ProgressBar bar;
    private ValueCallback<Uri[]> chooser;
    private String injectScript = "";

    static final String DUMP_JS = "(function(){var out=[],n=0;"
            + "function vis(e){var r=e.getBoundingClientRect();if(r.width<2||r.height<2)return false;"
            + "var cs=getComputedStyle(e);return cs.display!='none'&&cs.visibility!='hidden';}"
            + "function walk(e,d){if(n>500||d>14||!vis(e))return;var a=[];"
            + "['id','role','aria-label','data-testid','placeholder','type'].forEach(function(k){"
            + "var v=e.getAttribute&&e.getAttribute(k);if(v)a.push(k+'='+String(v).slice(0,40));});"
            + "var cls=(typeof e.className=='string'?e.className:'').split(/\\s+/).slice(0,4).join('.');"
            + "var own='';for(var c=e.firstChild;c;c=c.nextSibling)if(c.nodeType==3)own+=c.nodeValue;"
            + "own=own.trim().slice(0,40);var r=e.getBoundingClientRect();"
            + "if(a.length||own||d<4){out.push(new Array(d+1).join(' ')+e.tagName.toLowerCase()"
            + "+(cls?'.'+cls:'')+(a.length?' ['+a.join(' ')+']':'')+(own?' \"'+own+'\"':'')"
            + "+' @'+Math.round(r.left)+','+Math.round(r.top)+' '+Math.round(r.width)+'x'+Math.round(r.height));n++;}"
            + "for(var k=e.firstElementChild;k;k=k.nextElementSibling)walk(k,d+1);}"
            + "walk(document.body,0);return location.href+'\\n'+out.join('\\n');})()";

    /** Keeps our style tag on the page and re-runs the site's own tweaks whenever the page changes. */
    static String buildInject(String css, String js) {
        // style tag: cheap, kept on every change. The site's JS: at most once a second (long chats
        // change the page constantly while Claude writes), with one trailing run so nothing is missed.
        return "(function(){var CSS=" + org.json.JSONObject.quote(css) + ";var last=0,pend=null;"
                + "function style(){try{var s=document.getElementById('rc-style');"
                + "if(!s){s=document.createElement('style');s.id='rc-style';"
                + "(document.head||document.documentElement).appendChild(s);}"
                + "if(s.textContent!==CSS)s.textContent=CSS;}catch(e){}}"
                + "function apply(){style();var n=Date.now();"
                + "if(last&&n-last<1000){if(!pend)pend=setTimeout(function(){pend=null;apply();},1000-(n-last));return;}"
                + "last=n;try{(function(){" + js + "\n})();}catch(e){}}"
                + "apply();"
                + "if(!window.__rcObs&&document.documentElement){window.__rcObs=true;var t=null;"
                + "new MutationObserver(function(){if(t)return;t=setTimeout(function(){t=null;apply();},300);})"
                + ".observe(document.documentElement,{childList:true,subtree:true});}"
                + "})();";
    }

    static Intent intentFor(Context c, SiteStore.Site s) {
        return intentFor(c, s.name, s.url).putExtra(EXTRA_ID, s.id);
    }

    static Intent dumpIntentFor(Context c, SiteStore.Site s) {
        return intentFor(c, s).putExtra(EXTRA_DUMP, true);
    }

    static Intent intentFor(Context c, String name, String url) {
        return new Intent(c, SiteActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .setData(Uri.parse(url))
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_NAME, name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String url = getIntent().getStringExtra(EXTRA_URL);
        String name = getIntent().getStringExtra(EXTRA_NAME);
        if (url == null) {
            finish();
            return;
        }
        if (name != null) setTitle(name);

        String css = "";
        String js = "";
        SiteStore.Site saved = SiteStore.find(this, getIntent().getStringExtra(EXTRA_ID));
        if (saved != null) {
            css = saved.css;
            js = saved.js;
        }
        if (css.isEmpty() && js.isEmpty()) {
            String[] preset = SiteStore.presetFor(url);
            css = preset[0];
            js = preset[1];
        }
        if (!css.isEmpty() || !js.isEmpty()) injectScript = buildInject(css, js);

        FrameLayout root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        root.addView(bar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (3 * getResources().getDisplayMetrics().density)));
        if (getIntent().getBooleanExtra(EXTRA_DUMP, false)) {
            android.widget.Button b = new android.widget.Button(this);
            b.setText("📋 স্ট্রাকচার কপি");
            b.setAllCaps(false);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.BOTTOM | android.view.Gravity.START);
            lp.setMargins(16, 16, 16, 140);
            b.setOnClickListener(v -> web.evaluateJavascript(DUMP_JS, value -> {
                try {
                    Object o = new org.json.JSONTokener(value).nextValue();
                    String text = String.valueOf(o);
                    android.content.ClipboardManager cm2 = (android.content.ClipboardManager)
                            getSystemService(Context.CLIPBOARD_SERVICE);
                    cm2.setPrimaryClip(android.content.ClipData.newPlainText("structure", text));
                    android.widget.Toast.makeText(this, "কপি হয়েছে — চ্যাটে পেস্ট করুন", android.widget.Toast.LENGTH_LONG).show();
                } catch (Throwable t) {
                    Log.e("RasClone", "dump failed", t);
                }
            }));
            root.addView(b, lp);
        }
        setContentView(root);

        WebSettings st = web.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setDatabaseEnabled(true);
        st.setLoadWithOverviewMode(true);
        st.setUseWideViewPort(true);
        st.setMediaPlaybackRequiresUserGesture(false);
        st.setCacheMode(WebSettings.LOAD_DEFAULT);
        // present as normal Chrome (some sites, Google sign-in included, refuse the "wv" marker)
        st.setUserAgentString(WebSettings.getDefaultUserAgent(this)
                .replace("; wv", "")
                .replaceAll(" Version/\\d+\\.\\d+", ""));
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.setDownloadListener((u, ua, cd, mime, len) -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
            } catch (Throwable t) {
                Log.e("RasClone", "download hand-off failed", t);
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String u, android.graphics.Bitmap icon) {
                if (!injectScript.isEmpty()) view.evaluateJavascript(injectScript, null);
            }

            @Override
            public void onPageFinished(WebView view, String u) {
                if (!injectScript.isEmpty()) view.evaluateJavascript(injectScript, null);
                matchBarsToPage();
                view.postDelayed(SiteActivity.this::matchBarsToPage, 1500);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri uri = req.getUrl();
                String scheme = uri.getScheme() == null ? "" : uri.getScheme();
                if (scheme.equals("http") || scheme.equals("https")) return false;
                try {
                    Intent i = scheme.equals("intent")
                            ? Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                            : new Intent(Intent.ACTION_VIEW, uri);
                    startActivity(i);
                } catch (Throwable t) {
                    Log.e("RasClone", "site link not opened: " + uri, t);
                }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                bar.setProgress(p);
                bar.setVisibility(p >= 100 ? android.view.View.GONE : android.view.View.VISIBLE);
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = cb;
                try {
                    startActivityForResult(params.createIntent(), REQ_FILE);
                } catch (Throwable t) {
                    chooser = null;
                    return false;
                }
                return true;
            }
        });
        web.loadUrl(url);
    }

    /** Paints the status and navigation bars in the page's own background colour, like a native app. */
    private void matchBarsToPage() {
        if (web == null) return;
        web.evaluateJavascript("(function(){var e=document.body;var c=e?getComputedStyle(e).backgroundColor:'';"
                + "if(!c||c.indexOf('rgba(0, 0, 0, 0)')===0){c=getComputedStyle(document.documentElement).backgroundColor;}"
                + "return c;})()", value -> {
            try {
                String v = String.valueOf(new org.json.JSONTokener(value).nextValue());
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("rgba?\\((\\d+),\\s*(\\d+),\\s*(\\d+)(?:,\\s*([\\d.]+))?\\)").matcher(v);
                if (!m.find()) return;
                if (m.group(4) != null && Float.parseFloat(m.group(4)) == 0f) return;
                int r = Integer.parseInt(m.group(1));
                int g = Integer.parseInt(m.group(2));
                int b = Integer.parseInt(m.group(3));
                int color = 0xFF000000 | (r << 16) | (g << 8) | b;
                getWindow().setStatusBarColor(color);
                getWindow().setNavigationBarColor(color);
                ((ViewGroup) findViewById(android.R.id.content)).setBackgroundColor(color);
                boolean light = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0 > 0.6;
                int flags = getWindow().getDecorView().getSystemUiVisibility();
                if (android.os.Build.VERSION.SDK_INT >= 23) {
                    flags = light ? (flags | android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
                                  : (flags & ~android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
                }
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    flags = light ? (flags | android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
                                  : (flags & ~android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
                }
                getWindow().getDecorView().setSystemUiVisibility(flags);
            } catch (Throwable t) {
                Log.e("RasClone", "bar colour failed", t);
            }
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE && chooser != null) {
            chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            chooser = null;
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    protected void onPause() {
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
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
