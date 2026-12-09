package com.rajibtutorial.rasclone;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * A saved website opened like a native app: full screen, no address bar, its own recents card.
 * Runs on the phone's Chromium WebView engine.
 *
 * Speed: early load, last-page snapshot (instant open), ad/tracker blocking, offline cache,
 * engine pre-warm (App). Native feel: splash, bar colours, pull-to-refresh, popups, permissions,
 * JS dialogs, fullscreen video, native downloads, offline screen with auto-retry.
 */
public class SiteActivity extends Activity {

    static final String EXTRA_URL = "url";
    static final String EXTRA_NAME = "name";
    static final String EXTRA_ID = "id";
    static final String EXTRA_DUMP = "dump";
    /** Set right after a site is added: offers its home-screen icon once the page is open. */
    static final String EXTRA_PIN = "pin";
    private static final int REQ_FILE = 71;
    private static final int REQ_PERM = 72;
    private static final int REQ_GEO = 73;
    private static final int REQ_STORAGE = 74;

    /** Third-party ad / tracker hosts that are never loaded (sub-resources only, never the page itself). */
    private static final boolean BLOCK_ADS = true;
    private static final String[] AD_HOSTS = {
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
            "google-analytics.com", "2mdn.net", "adnxs.com", "adsrvr.org", "taboola.com", "outbrain.com",
            "criteo.com", "criteo.net", "scorecardresearch.com", "quantserve.com", "hotjar.com",
            "pubmatic.com", "rubiconproject.com", "openx.net", "adsafeprotected.com", "popads.net",
            "propellerads.com", "mgid.com", "advertising.com", "casalemedia.com", "smartadserver.com",
            "amazon-adsystem.com", "moatads.com", "adform.net", "yieldmo.com", "ads.yahoo.com"
    };

    /** Browser-looking bits removed: scrollbars, tap flash, long-press image menu, overscroll bounce. */
    private static final String NATIVE_CSS = "*{-webkit-tap-highlight-color:transparent}"
            + "html,body{overscroll-behavior-y:contain}::-webkit-scrollbar{display:none}"
            + "a,img{-webkit-touch-callout:none}";

    /** Tells the app whether the touched spot is scrolled to the very top (for pull-to-refresh). */
    private static final String PTR_JS = "(function(){if(window.__rcPtr)return;window.__rcPtr=1;"
            + "function atTop(e){while(e&&e!==document.documentElement){if(e.scrollTop>0)return false;e=e.parentElement;}"
            + "var s=document.scrollingElement||document.documentElement;return s.scrollTop<=0;}"
            + "document.addEventListener('touchstart',function(ev){try{RcBridge.atTop(atTop(ev.target));}catch(x){}},"
            + "{capture:true,passive:true});})();";

    private final Handler ui = new Handler(Looper.getMainLooper());

    private WebView web;
    private WebView popup;
    private WebChromeClient chrome;
    private FrameLayout root;
    private PullLayout pull;
    private ProgressBar bar;
    private FrameLayout splash;
    private TextView popupClose;
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;
    private int prevUi;

    private ValueCallback<Uri[]> chooser;
    private PermissionRequest pendingPerm;
    private GeolocationPermissions.Callback geoCb;
    private String geoOrigin;
    private String[] pendingDl;

    private String url;
    private String title;
    private String siteKey;
    private SiteStore.Site site;
    private String injectScript = "";
    private String failedUrl;
    private int savedColor;
    private Bitmap taskIcon;

    private volatile boolean pageAtTop = true;
    private boolean pageLoaded;
    private boolean showingError;
    private boolean pendingErrorPage;
    private boolean splashGone;
    private ConnectivityManager.NetworkCallback netCb;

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

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            initSite();
        } catch (Throwable t) {
            // never crash the app because one site failed to open
            Log.e("RasClone", "site open failed", t);
            App.saveCrash(this, t);
            Toast.makeText(this, "সাইট খোলা যায়নি", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void initSite() {
        url = getIntent().getStringExtra(EXTRA_URL);
        String name = getIntent().getStringExtra(EXTRA_NAME);
        if (url == null) {
            finish();
            return;
        }
        title = name != null ? name : SiteStore.hostOf(url);
        setTitle(title);

        String id = getIntent().getStringExtra(EXTRA_ID);
        siteKey = (id != null ? id : String.valueOf(url.hashCode())).replaceAll("[^A-Za-z0-9_-]", "_");

        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        savedColor = sp().getInt("bg_" + siteKey, night ? 0xFF121212 : 0xFFFFFFFF);
        getWindow().setBackgroundDrawable(new ColorDrawable(savedColor));
        applyBarColor(savedColor, false);

        String css = "";
        String js = "";
        SiteStore.Site saved = SiteStore.find(this, id);
        if (saved != null) {
            css = saved.css;
            js = saved.js;
        }
        if (css.isEmpty() && js.isEmpty()) {
            String[] preset = SiteStore.presetFor(url);
            css = preset[0];
            js = preset[1];
        }
        injectScript = buildInject(css + "\n" + NATIVE_CSS, js);
        site = saved;
        if (site == null) {
            site = new SiteStore.Site();
            site.id = id;
            site.name = title;
            site.url = url;
        }

        // 1) start loading at once: the network fetch runs while the UI below is still being built
        web = new WebView(this);
        web.setBackgroundColor(savedColor);
        configure(web);
        web.addJavascriptInterface(new Bridge(), "RcBridge");
        web.setDownloadListener((u, ua, cd, mime, len) -> startDownload(u, ua, cd, mime));
        web.setWebViewClient(makeClient(false));
        chrome = makeChrome();
        web.setWebChromeClient(chrome);
        applyCacheMode();
        web.loadUrl(url);

        // 2) layout
        root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(savedColor);
        pull = new PullLayout(this);
        pull.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pull.attachIndicator();
        root.addView(pull, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        root.addView(bar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        if (getIntent().getBooleanExtra(EXTRA_DUMP, false)) {
            android.widget.Button b = new android.widget.Button(this);
            b.setText("📋 স্ট্রাকচার কপি");
            b.setAllCaps(false);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.START);
            lp.setMargins(16, 16, 16, 140);
            b.setOnClickListener(v -> web.evaluateJavascript(DUMP_JS, value -> {
                try {
                    Object o = new org.json.JSONTokener(value).nextValue();
                    String text = String.valueOf(o);
                    android.content.ClipboardManager cm2 = (android.content.ClipboardManager)
                            getSystemService(Context.CLIPBOARD_SERVICE);
                    cm2.setPrimaryClip(android.content.ClipData.newPlainText("structure", text));
                    Toast.makeText(this, "কপি হয়েছে — চ্যাটে পেস্ট করুন", Toast.LENGTH_LONG).show();
                } catch (Throwable t) {
                    Log.e("RasClone", "dump failed", t);
                }
            }));
            root.addView(b, lp);
        }

        popupClose = new TextView(this);
        popupClose.setText("✕");
        popupClose.setTextColor(Color.WHITE);
        popupClose.setTextSize(18);
        popupClose.setGravity(Gravity.CENTER);
        GradientDrawable pbg = new GradientDrawable();
        pbg.setShape(GradientDrawable.OVAL);
        pbg.setColor(0xCC000000);
        popupClose.setBackground(pbg);
        popupClose.setVisibility(View.GONE);
        popupClose.setOnClickListener(v -> closePopup());
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP | Gravity.END);
        plp.setMargins(0, dp(8), dp(8), 0);
        root.addView(popupClose, plp);

        buildSplash();
        setContentView(root);

        // recents card: the site's own icon and colour, like a separate app
        final SiteStore.Site s = site;
        IconCache.async(() -> {
            Bitmap b = IconCache.resolve(getApplicationContext(), s, false);
            if (b != null) runOnUiThread(() -> {
                taskIcon = b;
                updateTask();
            });
        });
        updateTask();
        watchNetwork();
        if (getIntent().getBooleanExtra(EXTRA_PIN, false)) {
            getIntent().removeExtra(EXTRA_PIN);
            ui.postDelayed(() -> Shortcuts.pinSite(this, site), 900);
        }
    }

    /** Same settings for the page and for popups. */
    private void configure(WebView w) {
        WebSettings st = w.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setDatabaseEnabled(true);
        st.setLoadWithOverviewMode(true);
        st.setUseWideViewPort(true);
        st.setMediaPlaybackRequiresUserGesture(false);
        st.setSupportZoom(false);
        st.setBuiltInZoomControls(false);
        st.setDisplayZoomControls(false);
        st.setAllowFileAccess(false);
        st.setGeolocationEnabled(true);
        st.setSupportMultipleWindows(true);
        st.setJavaScriptCanOpenWindowsAutomatically(true);
        if (Build.VERSION.SDK_INT >= 21) st.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        if (Build.VERSION.SDK_INT >= 23) st.setOffscreenPreRaster(true);
        // present as normal Chrome (some sites, Google sign-in included, refuse the "wv" marker)
        st.setUserAgentString(WebSettings.getDefaultUserAgent(this)
                .replace("; wv", "")
                .replaceAll(" Version/\\d+\\.\\d+", ""));
        w.setVerticalScrollBarEnabled(false);
        w.setHorizontalScrollBarEnabled(false);
        w.setOverScrollMode(View.OVER_SCROLL_NEVER);
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(w, true);
    }

    @Override
    protected void onPause() {
        try {
            captureSnapshot();
            CookieManager.getInstance().flush();
            if (web != null) web.onPause();
        } catch (Throwable t) {
            Log.e("RasClone", "pause failed", t);
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            chrome.onHideCustomView();
        } else if (popup != null) {
            if (popup.canGoBack()) popup.goBack();
            else closePopup();
        } else if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        try {
            if (netCb != null) {
                ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(netCb);
            }
        } catch (Throwable ignored) {
            // already gone
        }
        closePopup();
        if (web != null) {
            ViewGroup p = (ViewGroup) web.getParent();
            if (p != null) p.removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------------ web clients

    private WebViewClient makeClient(final boolean isPopup) {
        return new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String u, Bitmap icon) {
                if (isPopup) return;
                if (pendingErrorPage) {
                    pendingErrorPage = false;
                    showingError = true;
                } else {
                    showingError = false;
                }
                pageLoaded = false;
                view.evaluateJavascript(PTR_JS, null);
                if (!injectScript.isEmpty()) view.evaluateJavascript(injectScript, null);
            }

            @Override
            public void onPageCommitVisible(WebView view, String u) {
                if (!isPopup && !showingError) ui.postDelayed(SiteActivity.this::hideSplash, 120);
            }

            @Override
            public void onPageFinished(WebView view, String u) {
                if (isPopup) return;
                pull.stopRefresh();
                if (showingError || pendingErrorPage) return;
                pageLoaded = true;
                view.evaluateJavascript(PTR_JS, null);
                if (!injectScript.isEmpty()) view.evaluateJavascript(injectScript, null);
                matchBarsToPage();
                view.postDelayed(SiteActivity.this::matchBarsToPage, 1500);
                hideSplash();
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (BLOCK_ADS && !req.isForMainFrame() && isAdHost(req.getUrl().getHost())) {
                    return new WebResourceResponse("text/plain", "utf-8", 204, "No Content",
                            new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (!isPopup && req.isForMainFrame() && worthErrorPage(err.getErrorCode())) {
                    showError(view, req.getUrl().toString());
                }
            }

            @Override
            @SuppressWarnings("deprecation")
            public void onReceivedError(WebView view, int code, String desc, String failing) {
                if (!isPopup && Build.VERSION.SDK_INT < 23 && worthErrorPage(code)) showError(view, failing);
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
        };
    }

    private WebChromeClient makeChrome() {
        return new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                bar.setProgress(p);
                bar.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
                if (p >= 60 && Build.VERSION.SDK_INT < 23 && !showingError) hideSplash();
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

            // ---- popups / target=_blank / sign-in windows
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                closePopup();
                WebView pw = new WebView(SiteActivity.this);
                configure(pw);
                pw.setBackgroundColor(Color.WHITE);
                pw.setWebViewClient(makeClient(true));
                pw.setWebChromeClient(new WebChromeClient() {
                    @Override
                    public void onCloseWindow(WebView window) {
                        closePopup();
                    }
                });
                pw.setDownloadListener((u, ua, cd, mime, len) -> startDownload(u, ua, cd, mime));
                popup = pw;
                root.addView(pw, root.indexOfChild(popupClose), new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                popupClose.setVisibility(View.VISIBLE);
                WebView.WebViewTransport t = (WebView.WebViewTransport) resultMsg.obj;
                t.setWebView(pw);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public void onCloseWindow(WebView window) {
                if (window == popup) closePopup();
            }

            // ---- camera / microphone
            @Override
            public void onPermissionRequest(final PermissionRequest req) {
                runOnUiThread(() -> handleWebPermission(req));
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest req) {
                if (pendingPerm == req) pendingPerm = null;
            }

            // ---- location
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
                if (Build.VERSION.SDK_INT < 23
                        || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    cb.invoke(origin, true, false);
                    return;
                }
                geoOrigin = origin;
                geoCb = cb;
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_GEO);
            }

            // ---- fullscreen video
            @Override
            public void onShowCustomView(View v, CustomViewCallback cb) {
                if (customView != null) {
                    cb.onCustomViewHidden();
                    return;
                }
                customView = v;
                customCb = cb;
                v.setBackgroundColor(Color.BLACK);
                root.addView(v, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                prevUi = getWindow().getDecorView().getSystemUiVisibility();
                getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;
                root.removeView(customView);
                customView = null;
                getWindow().getDecorView().setSystemUiVisibility(prevUi);
                if (customCb != null) customCb.onCustomViewHidden();
                customCb = null;
            }

            @Override
            public Bitmap getDefaultVideoPoster() {
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }

            // ---- alert / confirm / prompt dialogs
            @Override
            public boolean onJsAlert(WebView v, String u, String msg, final JsResult r) {
                if (isFinishing()) {
                    r.cancel();
                    return true;
                }
                new AlertDialog.Builder(SiteActivity.this).setTitle(SiteStore.hostOf(u)).setMessage(msg)
                        .setPositiveButton(android.R.string.ok, (d, w) -> r.confirm())
                        .setOnCancelListener(d -> r.cancel()).show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView v, String u, String msg, final JsResult r) {
                if (isFinishing()) {
                    r.cancel();
                    return true;
                }
                new AlertDialog.Builder(SiteActivity.this).setTitle(SiteStore.hostOf(u)).setMessage(msg)
                        .setPositiveButton(android.R.string.ok, (d, w) -> r.confirm())
                        .setNegativeButton(android.R.string.cancel, (d, w) -> r.cancel())
                        .setOnCancelListener(d -> r.cancel()).show();
                return true;
            }

            @Override
            public boolean onJsPrompt(WebView v, String u, String msg, String def, final JsPromptResult r) {
                if (isFinishing()) {
                    r.cancel();
                    return true;
                }
                final EditText in = new EditText(SiteActivity.this);
                in.setText(def);
                new AlertDialog.Builder(SiteActivity.this).setTitle(SiteStore.hostOf(u)).setMessage(msg).setView(in)
                        .setPositiveButton(android.R.string.ok, (d, w) -> r.confirm(in.getText().toString()))
                        .setNegativeButton(android.R.string.cancel, (d, w) -> r.cancel())
                        .setOnCancelListener(d -> r.cancel()).show();
                return true;
            }
        };
    }

    private static boolean isAdHost(String h) {
        if (h == null) return false;
        h = h.toLowerCase(Locale.US);
        for (String a : AD_HOSTS) {
            if (h.equals(a) || h.endsWith("." + a)) return true;
        }
        return false;
    }

    private void closePopup() {
        if (popupClose != null) popupClose.setVisibility(View.GONE);
        if (popup == null) return;
        WebView p = popup;
        popup = null;
        root.removeView(p);
        p.destroy();
    }

    // ------------------------------------------------------------------ permissions

    private static String permFor(String res) {
        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(res)) return Manifest.permission.CAMERA;
        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) return Manifest.permission.RECORD_AUDIO;
        return null;
    }

    private boolean has(String perm) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private void handleWebPermission(PermissionRequest req) {
        if (pendingPerm != null) pendingPerm.deny();
        pendingPerm = null;
        List<String> grant = new ArrayList<>();
        List<String> need = new ArrayList<>();
        for (String r : req.getResources()) {
            if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(r)) {
                grant.add(r);
                continue;
            }
            String p = permFor(r);
            if (p == null) continue;
            if (has(p)) grant.add(r);
            else need.add(p);
        }
        if (need.isEmpty()) {
            if (grant.isEmpty()) req.deny();
            else req.grant(grant.toArray(new String[0]));
            return;
        }
        pendingPerm = req;
        requestPermissions(need.toArray(new String[0]), REQ_PERM);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        boolean ok = res.length > 0;
        for (int r : res) {
            if (r != PackageManager.PERMISSION_GRANTED) ok = false;
        }
        if (req == REQ_PERM) {
            if (pendingPerm != null) {
                List<String> grant = new ArrayList<>();
                for (String r : pendingPerm.getResources()) {
                    String p = permFor(r);
                    if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(r) || (p != null && has(p))) grant.add(r);
                }
                if (grant.isEmpty()) pendingPerm.deny();
                else pendingPerm.grant(grant.toArray(new String[0]));
                pendingPerm = null;
            }
        } else if (req == REQ_GEO) {
            if (geoCb != null) {
                geoCb.invoke(geoOrigin, ok, false);
                geoCb = null;
            }
        } else if (req == REQ_STORAGE) {
            if (pendingDl != null) {
                String[] d = pendingDl;
                pendingDl = null;
                enqueueDownload(d, ok);
            }
        } else {
            super.onRequestPermissionsResult(req, perms, res);
        }
    }

    // ------------------------------------------------------------------ downloads

    private void startDownload(String u, String ua, String cd, String mime) {
        if (u.startsWith("blob:") || u.startsWith("data:")) {
            Toast.makeText(this, "এই ফাইল ডাউনলোড সমর্থিত নয়", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] d = {u, ua, cd, mime};
        if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT < 29 && !has(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            pendingDl = d;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }
        enqueueDownload(d, true);
    }

    private void enqueueDownload(String[] d, boolean publicDir) {
        try {
            String name = URLUtil.guessFileName(d[0], d[2], d[3]);
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(d[0]));
            if (d[3] != null && !d[3].isEmpty()) r.setMimeType(d[3]);
            String ck = CookieManager.getInstance().getCookie(d[0]);
            if (ck != null) r.addRequestHeader("Cookie", ck);
            if (d[1] != null) r.addRequestHeader("User-Agent", d[1]);
            if (web != null && web.getUrl() != null) r.addRequestHeader("Referer", web.getUrl());
            r.setTitle(name);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            if (publicDir) r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            else r.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name);
            ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
            Toast.makeText(this, "ডাউনলোড শুরু: " + name, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Log.e("RasClone", "download failed", t);
            if (publicDir) {
                enqueueDownload(d, false);
            } else {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(d[0])));
                } catch (Throwable t2) {
                    Log.e("RasClone", "download hand-off failed", t2);
                }
            }
        }
    }

    // ------------------------------------------------------------------ offline / errors

    private boolean isOnline() {
        try {
            NetworkInfo ni = ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Online: normal. Offline: show whatever is cached instead of failing. */
    private void applyCacheMode() {
        if (web == null) return;
        web.getSettings().setCacheMode(isOnline() ? WebSettings.LOAD_DEFAULT : WebSettings.LOAD_CACHE_ELSE_NETWORK);
    }

    private void watchNetwork() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            netCb = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network n) {
                    runOnUiThread(() -> {
                        applyCacheMode();
                        if (showingError) retryFailed();
                    });
                }

                @Override
                public void onLost(Network n) {
                    runOnUiThread(SiteActivity.this::applyCacheMode);
                }
            };
            cm.registerNetworkCallback(new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), netCb);
        } catch (Throwable t) {
            Log.e("RasClone", "network watch failed", t);
        }
    }

    /** Offline: any failure. Online: only real connection problems (not aborted loads, downloads, bad schemes). */
    private boolean worthErrorPage(int code) {
        if (!isOnline()) return true;
        return code == WebViewClient.ERROR_HOST_LOOKUP || code == WebViewClient.ERROR_CONNECT
                || code == WebViewClient.ERROR_IO || code == WebViewClient.ERROR_TIMEOUT;
    }

    private void showError(WebView view, String failing) {
        if (failing != null && failing.startsWith("http")) failedUrl = failing;
        else if (failedUrl == null) failedUrl = url;
        pendingErrorPage = true;
        pageLoaded = false;
        hideSplash();
        boolean dark = lum(savedColor) < 0.5;
        String html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
                + "<body style='margin:0;background:" + hex(savedColor) + ";color:" + (dark ? "#e8e8e8" : "#222")
                + ";font-family:sans-serif;display:flex;flex-direction:column;align-items:center;"
                + "justify-content:center;height:100vh;text-align:center'>"
                + "<div style='font-size:64px'>📡</div>"
                + "<h2 style='margin:12px 0 4px'>পেজ লোড হয়নি</h2>"
                + "<p style='opacity:.7;margin:0 24px 20px'>ইন্টারনেট সংযোগ দেখুন — সংযোগ ফিরলে নিজে থেকেই লোড হবে</p>"
                + "<button onclick='RcBridge.retry()' style='border:0;border-radius:24px;padding:12px 28px;"
                + "font-size:16px;background:#4C7DFF;color:#fff'>আবার চেষ্টা করুন</button></body></html>";
        view.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
    }

    private void retryFailed() {
        if (web == null) return;
        showingError = false;
        pendingErrorPage = false;
        applyCacheMode();
        web.loadUrl(failedUrl != null ? failedUrl : url);
    }

    private void reloadPage() {
        if (showingError) retryFailed();
        else {
            applyCacheMode();
            web.reload();
        }
    }

    public final class Bridge {
        @JavascriptInterface
        public void atTop(boolean b) {
            pageAtTop = b;
        }

        @JavascriptInterface
        public void retry() {
            runOnUiThread(SiteActivity.this::retryFailed);
        }
    }

    // ------------------------------------------------------------------ splash + snapshot

    private File snapFile() {
        return new File(getCacheDir(), "snap_" + siteKey + ".jpg");
    }

    private void buildSplash() {
        splash = new FrameLayout(this);
        splash.setBackgroundColor(savedColor);
        splash.setClickable(true);
        Bitmap snap = null;
        File f = snapFile();
        if (f.exists()) {
            try {
                snap = BitmapFactory.decodeFile(f.getPath());
            } catch (Throwable ignored) {
                // no snapshot
            }
        }
        ImageView iv = new ImageView(this);
        if (snap != null) {
            iv.setScaleType(ImageView.ScaleType.FIT_XY);
            iv.setImageBitmap(snap);
            splash.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            IconCache.bind(this, iv, site);
            splash.addView(iv, new FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER));
        }
        root.addView(splash, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ui.postDelayed(this::hideSplash, 7000);
    }

    private void hideSplash() {
        if (splashGone || splash == null) return;
        splashGone = true;
        splash.animate().alpha(0f).setDuration(180).withEndAction(() -> {
            if (root != null) root.removeView(splash);
        }).start();
    }

    /** Remembers what the page looked like, so next time it appears instantly while the real page loads. */
    private void captureSnapshot() {
        if (web == null || !pageLoaded || showingError || popup != null || customView != null
                || !splashGone || web.getWidth() <= 0 || web.getHeight() <= 0) return;
        try {
            final Bitmap b = Bitmap.createBitmap(web.getWidth() / 2, web.getHeight() / 2, Bitmap.Config.RGB_565);
            Canvas c = new Canvas(b);
            c.drawColor(savedColor);
            c.scale(0.5f, 0.5f);
            web.draw(c);
            final File f = snapFile();
            IconCache.async(() -> {
                try (FileOutputStream o = new FileOutputStream(f)) {
                    b.compress(Bitmap.CompressFormat.JPEG, 70, o);
                } catch (Throwable t) {
                    Log.e("RasClone", "snapshot failed", t);
                }
                b.recycle();
            });
        } catch (Throwable t) {
            Log.e("RasClone", "snapshot failed", t);
        }
    }

    // ------------------------------------------------------------------ bars / colours / recents

    private SharedPreferences sp() {
        return getSharedPreferences("rcsite", MODE_PRIVATE);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private static double lum(int c) {
        return (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0;
    }

    private static String hex(int c) {
        return String.format(Locale.US, "#%06X", 0xFFFFFF & c);
    }

    private void updateTask() {
        try {
            setTaskDescription(new ActivityManager.TaskDescription(title, taskIcon, 0xFF000000 | savedColor));
        } catch (Throwable t) {
            Log.e("RasClone", "task description failed", t);
        }
    }

    private void applyBarColor(int color, boolean persist) {
        color = 0xFF000000 | color;
        savedColor = color;
        getWindow().setStatusBarColor(color);
        getWindow().setNavigationBarColor(color);
        View content = findViewById(android.R.id.content);
        if (content != null) content.setBackgroundColor(color);
        boolean light = lum(color) > 0.6;
        int flags = getWindow().getDecorView().getSystemUiVisibility();
        if (Build.VERSION.SDK_INT >= 23) {
            flags = light ? (flags | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
                          : (flags & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        if (Build.VERSION.SDK_INT >= 26) {
            flags = light ? (flags | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
                          : (flags & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        getWindow().getDecorView().setSystemUiVisibility(flags);
        if (persist) sp().edit().putInt("bg_" + siteKey, color).apply();
    }

    /** Paints the status and navigation bars in the page's own background colour, like a native app. */
    private void matchBarsToPage() {
        if (web == null || showingError) return;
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
                applyBarColor(Color.rgb(r, g, b), true);
                if (web != null) web.setBackgroundColor(savedColor);
                updateTask();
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

    // ------------------------------------------------------------------ pull to refresh

    /** Wraps the WebView; a downward drag from the very top reloads the page. */
    private final class PullLayout extends FrameLayout {
        private final float slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        private final float trigger = dp(72);
        private final float max = dp(120);
        private final TextView ind;
        private ObjectAnimator spin;
        private float downX;
        private float downY;
        private float amount;
        private boolean dragging;
        private boolean refreshing;

        PullLayout(Context c) {
            super(c);
            ind = new TextView(c);
            ind.setText("↻");
            ind.setTextSize(22);
            ind.setTextColor(0xFF444444);
            ind.setGravity(Gravity.CENTER);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(Color.WHITE);
            ind.setBackground(bg);
            ind.setElevation(dp(6));
            ind.setAlpha(0f);
        }

        void attachIndicator() {
            addView(ind, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            ind.setTranslationY(-dp(48));
        }

        private boolean enabled() {
            return !refreshing && popup == null && customView == null && !splashBlocking();
        }

        private boolean splashBlocking() {
            return !splashGone;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getX();
                    downY = ev.getY();
                    dragging = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    float dy = ev.getY() - downY;
                    if (!dragging && enabled() && ev.getPointerCount() == 1 && pageAtTop
                            && web != null && web.getScrollY() == 0
                            && dy > slop * 2 && Math.abs(ev.getX() - downX) < dy) {
                        dragging = true;
                        return true;
                    }
                    break;
                default:
                    break;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (!dragging) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    amount = Math.min(max, Math.max(0f, ev.getY() - downY - slop * 2) * 0.5f);
                    ind.setAlpha(Math.min(1f, amount / trigger));
                    ind.setTranslationY(amount - dp(44));
                    ind.setRotation(amount / max * 360f);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    if (ev.getActionMasked() == MotionEvent.ACTION_UP && amount >= trigger) startRefresh();
                    else hideIndicator();
                    amount = 0;
                    return true;
                default:
                    return true;
            }
        }

        private void startRefresh() {
            refreshing = true;
            ind.setAlpha(1f);
            ind.setTranslationY(dp(20));
            spin = ObjectAnimator.ofFloat(ind, "rotation", 0f, 360f);
            spin.setDuration(700);
            spin.setRepeatCount(ValueAnimator.INFINITE);
            spin.setInterpolator(new android.view.animation.LinearInterpolator());
            spin.start();
            reloadPage();
            ui.postDelayed(this::stopRefresh, 10000);
        }

        void stopRefresh() {
            if (!refreshing) return;
            refreshing = false;
            if (spin != null) spin.cancel();
            hideIndicator();
        }

        private void hideIndicator() {
            ind.animate().alpha(0f).translationY(-dp(48)).setDuration(160).start();
        }
    }
}
