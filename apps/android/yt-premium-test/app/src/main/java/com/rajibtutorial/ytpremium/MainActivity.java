package com.rajibtutorial.ytpremium;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.Locale;

/**
 * YouTube inside a WebView, behaving like a native app:
 *  - ad blocking, "Open app" banners hidden, Save button next to Subscribe (assets/ytp.js)
 *  - Back button / swipe down on a playing video  -> the video shrinks into a mini player (native ExoPlayer) while you keep browsing
 *  - Home button  -> floating window over other apps;  screen lock / background -> audio keeps playing (native ExoPlayer + foreground service)
 *  - sidebar with Home, Saved videos, Apps update
 */
public class MainActivity extends Activity {

    private static final String HOME = "https://m.youtube.com/";
    private static final String[] AD_HOSTS = {
        "googlesyndication.com", "doubleclick.net", "googleadservices.com", "adservice.google.com",
        "imasdk.googleapis.com", "googletagservices.com", "2mdn.net", "adsafeprotected.com", "moatads.com"
    };
    /** YouTube's own ad / ad-tracking endpoints (same host as the site, so they can only be told apart by path) */
    private static final String[] AD_PATHS = { "/pagead/", "/api/stats/ads", "/ptracking", "/get_midroll_info", "/pcs/activeview" };
    static volatile boolean AD_ON = true;

    static volatile boolean ALIVE;
    /** set by the native watch screen's "Open in web": the next watch page is not taken over by the native player */
    static volatile long bypassNativeUntil;
    private static WeakReference<MainActivity> LIVE;

    private WebView web;
    private FrameLayout root, fsBox;
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;
    private WebChromeClient chrome;
    private LinearLayout bar;
    private String pageJs = "";
    private String natJs = "";
    private AlertDialog dlDialog;
    private boolean updateShown;

    private FrameLayout drawer;
    private LinearLayout panel;
    private android.widget.ScrollView panelScroll;     // the sidebar scrolls when the items do not fit the screen
    private TextView updItem, floatItem, bgAudioItem, battItem, adultItem, playerItem, adItem, sleepItem, focusItem;
    private String adsJs = "";
    private boolean docStartAds;
    private long nativeAt;
    private volatile String tapId = "", tapTitle = "";

    private LinearLayout mini;
    private View skeleton, offlineBox;
    private android.widget.ProgressBar miniProg;
    private boolean loadFailed;
    private LinearLayout nav;
    private TextView[] navIcon, navLabel;
    private boolean navOn = true, miniOn;
    private static final int BG = Ui.BG;
    private TextureView miniTv;
    private TextView miniTitle, miniPlay;
    private final Handler ui = new Handler(Looper.getMainLooper());

    // what the web player reports (ytp.js -> YTP.info)
    private volatile String webId = null;
    private volatile String webTitle = "";
    private volatile double webPos = 0;
    private volatile boolean webPlaying = false;
    private volatile long webInfoAt = 0, lastPlayAt = 0, handoffAt = 0;
    private volatile String prefetched = "";
    private volatile String infoPrefetched = "";

    private boolean leaving, stopped, resumeToWeb, slideIn, qualityBusy;

    /** Play/Pause button of the background-playback notification. */
    /** Back / Forward from the notification: the native player seeks itself, the web page's <video> is driven through JS */
    static void seekBy(final long deltaMs) {
        if (NativePlayer.active()) { new Handler(Looper.getMainLooper()).post(() -> NativePlayer.seekBy(deltaMs)); return; }
        final MainActivity a = LIVE == null ? null : LIVE.get();
        if (a == null) return;
        a.runOnUiThread(() -> { if (a.web != null) a.web.evaluateJavascript("window.__ytpSeek&&window.__ytpSeek(" + (deltaMs / 1000.0) + ")", null); });
    }

    static void togglePlayback() {
        if (NativePlayer.active()) { new Handler(Looper.getMainLooper()).post(NativePlayer::toggle); return; }
        final MainActivity a = LIVE == null ? null : LIVE.get();
        if (a == null) return;
        a.runOnUiThread(() -> { if (a.web != null) a.web.evaluateJavascript("window.__ytpToggle&&window.__ytpToggle()", null); });
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ALIVE = true;
        LIVE = new WeakReference<>(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Notifs.init(this);
        YtSaver.restore(getApplicationContext());       // the download queue of the last run carries on
        pageJs = readAsset("ytp.js");
        natJs = readAsset("ytp-natural.js");
        adsJs = readAsset("ytp-ads.js");
        AD_ON = getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("adBlock", true);
        SettingsActivity.apply(this);

        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        setContentView(root);
        try { getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG); } catch (Exception ignored) { }

        crashReporter();
        web = new SwipeWebView(this);
        web.setBackgroundColor(BG);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        fsBox = new SwipeFrame(this);
        fsBox.setBackgroundColor(Color.BLACK);
        fsBox.setVisibility(View.GONE);
        root.addView(fsBox, new FrameLayout.LayoutParams(-1, -1));
        skeleton = new SkeletonView(this);                    // shimmering placeholder instead of a blank page while YouTube loads
        root.addView(skeleton, new FrameLayout.LayoutParams(-1, -1));
        buildOffline();
        ui.postDelayed(this::hideSkeleton, 9000);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        // the WebView's real, current Chrome version, minus the "; wv" / "Version/x" markers that make YouTube treat it as a lesser browser
        s.setUserAgentString(WebSettings.getDefaultUserAgent(this).replace("; wv", "").replaceAll("\\s+Version/[0-9.]+", ""));
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new Bridge(), "YTP");
        try {   // the ad-data cleaner must run before YouTube's own scripts
            if (!adsJs.isEmpty() && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(web, adsJs, new java.util.HashSet<>(java.util.Arrays.asList(
                    "https://m.youtube.com", "https://www.youtube.com", "https://youtube.com")));
                docStartAds = true;
            }
        } catch (Throwable ignored) { }

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (AD_ON && isAdRequest(r.getUrl())) return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                return null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String sc = u.getScheme();
                if (sc == null || !(sc.equals("https") || sc.equals("http"))) return true;   // no intent:/market: jumps
                String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
                boolean ok = h.equals("youtube.com") || h.endsWith(".youtube.com") || h.equals("youtu.be")
                    || h.endsWith(".google.com") || h.equals("google.com") || h.endsWith(".gstatic.com");
                if (ok && blockIfAdult(v, u.toString())) return true;
                return !ok;                                    // links that leave YouTube are not followed
            }

            @Override public void onPageStarted(WebView v, String url, Bitmap icon) { loadFailed = false; noteNav(url); recordSearch(url); if (interceptWatch(url)) return; if (feedArmed && feed != null && feed.isShown() && !isHomeUrl(url)) feed.hide(); updateNav(url); if (!blockIfAdult(v, url)) inject(); }
            @Override public void onPageFinished(WebView v, String url) {
                feedArmed = true; inject(); hideSkeleton(); if (!loadFailed) showOffline(false);
            }
            // YouTube is a single-page app: video -> video and search navigation only fire this
            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean isReload) { noteNav(url); if (!isReload) recordSearch(url); if (interceptWatch(url)) return; if (feedArmed && feed != null && feed.isShown() && !isHomeUrl(url)) feed.hide(); updateNav(url); if (!blockIfAdult(v, url)) inject(); }

            @SuppressWarnings("deprecation")
            @Override
            public void onReceivedError(WebView v, int code, String desc, String failingUrl) {
                // only main-frame errors reach this overload on Android 6+
                boolean net = code == ERROR_HOST_LOOKUP || code == ERROR_CONNECT || code == ERROR_TIMEOUT || code == ERROR_IO;
                if (net) { loadFailed = true; showOffline(true); }
                else Toast.makeText(MainActivity.this, "Page error: " + desc, Toast.LENGTH_LONG).show();
            }
        });

        chrome = new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback cb) {
                if (customView != null) { cb.onCustomViewHidden(); return; }
                customView = view;
                customCb = cb;
                web.setVisibility(View.GONE);
                fsBox.setVisibility(View.VISIBLE);
                fsBox.addView(view);
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                if (bar != null) bar.setVisibility(View.GONE);
                if (mini != null) mini.setVisibility(View.GONE);
                if (nav != null) nav.setVisibility(View.GONE);
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;
                fsBox.removeView(customView);
                fsBox.setVisibility(View.GONE);
                web.setVisibility(View.VISIBLE);
                if (customCb != null) customCb.onCustomViewHidden();
                customView = null;
                customCb = null;
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                if (bar != null) bar.setVisibility(View.VISIBLE);
                updateNav(web.getUrl());
                if (NativePlayer.active() && !resumeToWeb) showMini();
            }
        };
        web.setWebChromeClient(chrome);

        buildNav();
        buildFeed();
        buildButtons();
        buildMini();
        buildDrawer();
        if (Kids.on(this)) Kids.applyRestricted(true);
        startGuard();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);      // the battery guide follows in onRequestPermissionsResult
        } else {
            ui.postDelayed(() -> BatteryGuide.maybeShow(this), 2500);                         // first launch: guided battery prompt
        }

        UpdateWorker.schedule(this);
        YtpPushService.subscribe(this);              // instant update push (FCM topic)
        UpdateReceiver.schedule(this, 60 * 1000L);   // Doze-proof alarm chain (see UpdateReceiver)
        checkUpdate(false);
        new Thread(YtResolver::warmUp).start();
        new Thread(() -> {                                   // Settings -> Auto-delete watched
            long freed = AutoClean.run(getApplicationContext());
            if (freed > 0) ui.post(() -> Toast.makeText(this, String.format(Locale.US, "Cleaned watched videos — freed %.1f MB", freed / 1048576.0), Toast.LENGTH_LONG).show());
        }).start();

        String start = Kids.on(this) ? Kids.homeUrl(this) : HOME;
        Intent in = getIntent();
        if (b == null && in != null && in.hasCategory(Intent.CATEGORY_LAUNCHER))
            getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("fbMode", false).apply();
        if (in != null && in.getData() != null && String.valueOf(in.getData()).startsWith("https://")) start = in.getData().toString();
        honorOpenExtra(in);
        if (fbModeOn() && (in == null || in.getData() == null)) { needYtLoad = true; hideSkeleton(); openFacebook(); }   // Facebook mode: the app opens as Facebook
        else if (HOME.equals(start) && feedEnabled()) { feed.showHome(); hideSkeleton(); }   // native Home: the web page is loaded only when a web tab needs it (less data and CPU at start)
        else web.loadUrl(start);
        handleIntent(in);
        if (b == null) showGateway(in);
    }

    /** opened from the app icon: show the gateway page on top (not for links, widgets, notifications or Kids mode) */
    private void showGateway(Intent in) {
        if (in == null || !in.hasCategory(Intent.CATEGORY_LAUNCHER) || Kids.on(this)) return;
        startActivity(new Intent(this, HomeActivity.class));
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == 1) ui.postDelayed(() -> BatteryGuide.maybeShow(this), 800);
    }

    /** remember every YouTube search (for the native Search screen's history / offline suggestions) */
    private void recordSearch(String url) {
        if (url == null || !url.contains("/results")) return;
        try {
            Uri u = Uri.parse(url);
            String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            if (!(h.equals("youtube.com") || h.endsWith(".youtube.com"))) return;
            if (u.getPath() == null || !u.getPath().startsWith("/results")) return;
            String q = u.getQueryParameter("search_query");
            if (q != null && !q.trim().isEmpty() && !isAdultQuery(q)) SearchHistory.add(getApplicationContext(), q);
        } catch (Exception ignored) { }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
    }

    private static boolean isAdRequest(Uri u) {
        String host = u.getHost();
        if (host == null) return false;
        host = host.toLowerCase(Locale.ROOT);
        for (String h : AD_HOSTS) if (host.endsWith(h)) return true;
        if (host.equals("youtube.com") || host.endsWith(".youtube.com")) {
            String p = u.getPath() == null ? "" : u.getPath();
            for (String a : AD_PATHS) if (p.contains(a)) return true;
        }
        return false;
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private void inject() {
        if (!docStartAds && !adsJs.isEmpty()) web.evaluateJavascript(adsJs, null);   // fallback on WebViews without document-start scripts
        if (!pageJs.isEmpty()) web.evaluateJavascript(pageJs, null);
        if (!natJs.isEmpty()) web.evaluateJavascript(natJs, null);
        web.evaluateJavascript(filterJs(), null);
    }

    // ── Shorts block / Focus mode / AMOLED look for the web page ────────────────
    // ── Native Home feed + Search results (NativeFeed); off while Kids mode, adult guard or Focus mode are on, so those keep their WebView filters ──
    private NativeFeed feed;
    private TextView feedItem;
    private boolean feedArmed;

    private boolean feedEnabled() {
        android.content.SharedPreferences p = getSharedPreferences("ytp", MODE_PRIVATE);
        return feed != null && !Kids.on(this) && !p.getBoolean("focusMode", false) && (allowActive() || (p.getBoolean("nativeFeed", true) && !naturalOn()));   // Natural feed + Allowlist = the native feed built from the allowed channels   // Adult block no longer forces the web page: the native feed filters adult titles/channels itself (see NativeFeed.pref)
    }

    private void buildFeed() {
        feed = new NativeFeed(this, new NativeFeed.Host() {
            @Override public void openSearch() { startActivity(new Intent(MainActivity.this, SearchActivity.class)); }
            @Override public boolean hideShorts() { return shortsOff(); }
            @Override public void openChannel(String url) { feed.hide(); web.loadUrl(url); }
            @Override public java.util.List<String> allow() { return allowActive() ? allowWords() : java.util.Collections.<String>emptyList(); }
        });
        feed.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);
        lp.bottomMargin = dp(56);
        root.addView(feed, lp);
    }

    private static boolean isHomeUrl(String url) {
        try {
            Uri u = Uri.parse(url);
            String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            String path = u.getPath() == null ? "" : u.getPath();
            return (h.equals("youtube.com") || h.endsWith(".youtube.com")) && (path.isEmpty() || path.equals("/"));
        } catch (Exception e) { return true; }
    }

    // ── Natural feed: Home & Search are the real YouTube page (your own account recommendations, Shorts, everything), none of the app's feed filters ──
    private TextView naturalItem;

    /** Natural feed is ON and the Allowlist has at least one channel */
    private boolean allowActive() {
        return naturalOn() && getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("naturalAllowOn", false) && !allowWords().isEmpty();
    }

    /** Home is made from a different source now (native allowlist feed or the real page): switch to it */
    private void refreshHomeSource() {
        if (feed == null || web == null) return;
        if (feedEnabled()) feed.refreshHome();
        else { feed.hide(); web.loadUrl(HOME); }
    }

    // ── Facebook mode: the whole app is Facebook (FacebookActivity); the choice is remembered, the ▶ YouTube button there brings YouTube back ──
    private boolean needYtLoad;
    private long fbStartedAt;

    private boolean fbModeOn() { return getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("fbMode", false) && !Kids.on(this); }

    private void openFacebook() {
        fbStartedAt = System.currentTimeMillis();
        Intent i = new Intent(this, FacebookActivity.class);
        if (FacebookActivity.ALIVE) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);   // already open (e.g. from its home shortcut): just bring it forward
        startActivity(i);
    }

    /** a YouTube home shortcut asks for YouTube even if Facebook mode was the last choice */
    private void honorOpenExtra(Intent in) {
        if (in != null && "yt".equals(in.getStringExtra("ytp_open")))
            getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("fbMode", false).apply();
    }

    private void enterFacebook() {
        if (Kids.on(this)) { Toast.makeText(this, "Kids mode is ON — Facebook mode is not available", Toast.LENGTH_LONG).show(); return; }
        getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("fbMode", true).apply();
        openFacebook();
    }

    private boolean naturalOn() {
        android.content.SharedPreferences p = getSharedPreferences("ytp", MODE_PRIVATE);
        return p.getBoolean("naturalFeed", false) && !Kids.on(this) && !p.getBoolean("focusMode", false);   // Kids mode / Focus mode still win
    }

    private void updateNaturalItem() {
        if (naturalItem != null) Ui.state(naturalItem, getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("naturalFeed", false) ? "🌿   Natural feed: ON" : "🌿   Natural feed: OFF");
    }

    private TextView naturalShortsItem;

    private void updateNaturalShortsItem() {
        if (naturalShortsItem != null) Ui.state(naturalShortsItem, getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("naturalHideShorts", false) ? "🌿   Natural feed · Hide Shorts: ON" : "🌿   Natural feed · Hide Shorts: OFF");
    }

    private void toggleNaturalShorts() {
        if (natGate(this::toggleNaturalShorts)) return;
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        boolean now = !sp.getBoolean("naturalHideShorts", false);
        sp.edit().putBoolean("naturalHideShorts", now).apply();
        updateNaturalShortsItem();
        if (web != null) { web.evaluateJavascript(filterJs(), null); if (naturalOn()) web.reload(); }
        Toast.makeText(this, now ? "Natural feed: Shorts hidden" : "Natural feed: Shorts shown", Toast.LENGTH_SHORT).show();
    }

    // ── Natural feed extras: Clean feed / Mute words / Black & white / No comments+related / No extra shelves / Schedule / Daily limit ──
    private static final String[][] NAT = {
        {"naturalClean", "Clean feed", "Natural · Clean feed ON — adult-looking videos are hidden (title and channel)"},
        {"naturalGray", "Black & white", "Natural · Black & white ON"},
        {"naturalNoCmts", "No comments / related", "Natural · comments and related videos hidden"},
        {"naturalNoShelves", "No extra shelves", "Natural · extra shelves (Posts, Mixes, news, shelves) hidden"},
        {"naturalNoPreview", "No autoplay preview", "Natural · feed videos no longer autoplay a preview"},
        {"naturalCardBtns", "Card buttons ⬇ 🚫", "Natural · each video card has ⬇ Save and 🚫 Hide channel"},
    };
    private final java.util.HashMap<String, TextView> natItems = new java.util.HashMap<>();
    private TextView natMuteItem, natSchedItem, natLimitItem, natAllowItem, natTopicItem, natPinItem;
    private long natUnlockUntil;

    private void updateNatItems() {
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        for (String[] m : NAT) {
            TextView t = natItems.get(m[0]);
            if (t != null) Ui.state(t, "🌿   Natural · " + m[1] + (sp.getBoolean(m[0], m[0].equals("naturalCardBtns")) ? ": ON" : ": OFF"));
        }
        if (natMuteItem != null) { int n = muteWords().size(); Ui.state(natMuteItem, "🌿   Natural · Mute words" + (n > 0 ? ": " + n : ": none")); }
        if (natSchedItem != null) {
            boolean on = sp.getBoolean("naturalSchedOn", false);
            Ui.state(natSchedItem, "🌿   Natural · Schedule" + (on ? ": " + hhmm(sp.getInt("naturalSchedStart", 1320)) + "–" + hhmm(sp.getInt("naturalSchedEnd", 360)) : ": OFF"));
        }
        if (natAllowItem != null) { int n = allowWords().size(); Ui.state(natAllowItem, "🌿   Natural · Allowlist" + (sp.getBoolean("naturalAllowOn", false) && n > 0 ? ": ON (" + n + ")" : ": OFF")); }
        if (natTopicItem != null) { int n = topicList().size(); Ui.state(natTopicItem, "🌿   Natural · Topic chips" + (n > 0 ? ": " + n : ": none")); }
        if (natPinItem != null) Ui.state(natPinItem, "🌿   Natural · PIN lock" + (sp.getBoolean("naturalPinLock", false) ? ": ON" : ": OFF"));
        if (natLimitItem != null) { int m = sp.getInt("naturalLimitMin", 0); Ui.state(natLimitItem, "🌿   Natural · Daily limit" + (m > 0 ? ": " + m + " min" : ": OFF")); }
    }

    private static String hhmm(int m) { return String.format(Locale.US, "%02d:%02d", m / 60, m % 60); }

    private void toggleNat(final String key, final String msg) {
        if (natGate(() -> toggleNat(key, msg))) return;
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        boolean now = !sp.getBoolean(key, key.equals("naturalCardBtns"));
        sp.edit().putBoolean(key, now).apply();
        updateNatItems();
        applyNatChange(key.equals("naturalClean") || key.equals("naturalCardBtns"));
        Toast.makeText(this, now ? msg : "OFF", Toast.LENGTH_SHORT).show();
    }

    /** re-apply the page filters after a Natural feed extra changed (reload when the video scanner has to start over) */
    private void applyNatChange(boolean reload) {
        if (web == null) return;
        web.evaluateJavascript(filterJs(), null);
        if (reload && naturalOn()) web.reload();
    }

    private java.util.List<String> wordList(String key, boolean lower) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        String raw = getSharedPreferences("ytp", MODE_PRIVATE).getString(key, "");
        for (String w : raw.split("[\\n,]")) { w = w.trim(); if (lower) w = w.toLowerCase(Locale.ROOT); if (!w.isEmpty()) out.add(w); }
        return out;
    }
    private java.util.List<String> muteWords() { return wordList("naturalMute", true); }
    private java.util.List<String> allowWords() { return wordList("naturalAllow", true); }
    private java.util.List<String> topicList() { return wordList("naturalTopics", false); }

    /** called from the page (Bridge.nblock) for each video card of the real feed */
    private boolean naturalBlocked(String text) {
        if (text == null || !naturalOn()) return false;
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        if (sp.getBoolean("naturalClean", false) && NativeFeed.isBlocked(this, text, "")) return true;
        String low = text.toLowerCase(Locale.ROOT);
        if (sp.getBoolean("naturalAllowOn", false)) {                 // Allowlist: only these channels are shown
            java.util.List<String> al = allowWords();
            if (!al.isEmpty()) { boolean ok = false; for (String w : al) if (low.contains(w)) { ok = true; break; } if (!ok) return true; }
        }
        for (String w : muteWords()) if (low.contains(w)) return true;
        return false;
    }

    private boolean naturalLocked() {
        if (!naturalOn()) return false;
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        if (sp.getBoolean("naturalSchedOn", false)) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            int now = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE);
            int a = sp.getInt("naturalSchedStart", 1320), b = sp.getInt("naturalSchedEnd", 360);
            if (a <= b ? (now >= a && now < b) : (now >= a || now < b)) return true;
        }
        int lim = sp.getInt("naturalLimitMin", 0);
        return lim > 0 && Guardian.seconds(this, Guardian.day(0)) >= lim * 60L;
    }

    private void showMuteDialog() {
        if (natGate(this::showMuteDialog)) return;
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("word or channel, one per line");
        et.setMinLines(4);
        et.setGravity(Gravity.TOP);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(0xFF888888);
        et.setText(getSharedPreferences("ytp", MODE_PRIVATE).getString("naturalMute", ""));
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et, new FrameLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
            .setTitle("Natural feed · Mute words")
            .setMessage("Videos whose title or channel has any of these words are hidden from the real feed.")
            .setView(box)
            .setPositiveButton("Save", (d, w) -> {
                getSharedPreferences("ytp", MODE_PRIVATE).edit().putString("naturalMute", et.getText().toString()).apply();
                updateNatItems();
                applyNatChange(true);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void showSchedDialog() {
        if (natGate(this::showSchedDialog)) return;
        final android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        new AlertDialog.Builder(this)
            .setTitle("Natural feed · Schedule")
            .setMessage("In this time window the Home feed is locked (no feed, search still works).")
            .setItems(new String[]{"Set times", "Turn OFF"}, (d, which) -> {
                if (which == 1) { sp.edit().putBoolean("naturalSchedOn", false).apply(); updateNatItems(); applyNatChange(false); return; }
                int a = sp.getInt("naturalSchedStart", 1320);
                new android.app.TimePickerDialog(this, (tp, h1, m1) -> {
                    int b = sp.getInt("naturalSchedEnd", 360);
                    final int start = h1 * 60 + m1;
                    new android.app.TimePickerDialog(this, (tp2, h2, m2) -> {
                        sp.edit().putBoolean("naturalSchedOn", true).putInt("naturalSchedStart", start).putInt("naturalSchedEnd", h2 * 60 + m2).apply();
                        updateNatItems();
                        applyNatChange(false);
                        Toast.makeText(this, "Natural feed locked " + hhmm(start) + "–" + hhmm(h2 * 60 + m2), Toast.LENGTH_SHORT).show();
                    }, b / 60, b % 60, true).show();
                }, a / 60, a % 60, true).show();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void showNatLimitDialog() {
        if (natGate(this::showNatLimitDialog)) return;
        final android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        final int[] mins = {0, 15, 30, 45, 60, 90, 120};
        String[] names = new String[mins.length];
        int cur = 0;
        for (int i = 0; i < mins.length; i++) { names[i] = mins[i] == 0 ? "Off" : mins[i] + " min / day"; if (mins[i] == sp.getInt("naturalLimitMin", 0)) cur = i; }
        new AlertDialog.Builder(this)
            .setTitle("Natural feed · Daily limit")
            .setSingleChoiceItems(names, cur, (d, w) -> { sp.edit().putInt("naturalLimitMin", mins[w]).apply(); updateNatItems(); applyNatChange(false); d.dismiss(); })
            .setNegativeButton("Cancel", null)
            .show();
    }

    /** what the page script (ytp-natural.js) should do right now */
    private String natFlagsJs() {
        android.content.SharedPreferences p = getSharedPreferences("ytp", MODE_PRIVATE);
        boolean on = naturalOn();
        boolean allow = p.getBoolean("naturalAllowOn", false) && !allowWords().isEmpty();
        boolean f = on && (p.getBoolean("naturalClean", false) || !muteWords().isEmpty() || allow);
        boolean bt = on && p.getBoolean("naturalCardBtns", true);
        boolean np = on && p.getBoolean("naturalNoPreview", false);
        org.json.JSONArray t = new org.json.JSONArray();
        if (on) for (String w : topicList()) t.put(w);
        return "window.__ytpN={f:" + f + ",b:" + bt + ",np:" + np + ",t:" + t + "};";
    }

    // ── PIN lock for the Natural feed switches (3 minutes stay open after a correct PIN) ──
    private boolean natPinNeeded() {
        return getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("naturalPinLock", false) && PinLock.has(this)
            && android.os.SystemClock.elapsedRealtime() >= natUnlockUntil;
    }

    /** true = the PIN is being asked; the action runs again after a correct PIN */
    private boolean natGate(final Runnable again) {
        if (!natPinNeeded()) return false;
        PinLock.ask(this, () -> { natUnlockUntil = android.os.SystemClock.elapsedRealtime() + 3 * 60 * 1000L; again.run(); });
        return true;
    }

    private void toggleNatPin() {
        final android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        if (!sp.getBoolean("naturalPinLock", false)) {
            Runnable on = () -> { sp.edit().putBoolean("naturalPinLock", true).apply(); natUnlockUntil = 0; updateNatItems(); Toast.makeText(this, "Natural feed settings need the PIN now", Toast.LENGTH_SHORT).show(); };
            if (PinLock.has(this)) on.run(); else PinLock.askNew(this, on);
        } else {
            PinLock.ask(this, () -> { sp.edit().putBoolean("naturalPinLock", false).apply(); updateNatItems(); Toast.makeText(this, "Natural PIN lock OFF", Toast.LENGTH_SHORT).show(); });
        }
    }

    private void showAllowDialog() {
        if (natGate(this::showAllowDialog)) return;
        final android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("channel name, one per line");
        et.setMinLines(4);
        et.setGravity(Gravity.TOP);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(0xFF888888);
        et.setText(sp.getString("naturalAllow", ""));
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et, new FrameLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
            .setTitle("Natural feed · Allowlist")
            .setMessage("Only videos whose title or channel text has one of these names are shown. Everything else is hidden (Home, Search and related).")
            .setView(box)
            .setPositiveButton("Save & ON", (d, w) -> {
                sp.edit().putString("naturalAllow", et.getText().toString()).putBoolean("naturalAllowOn", !et.getText().toString().trim().isEmpty()).apply();
                updateNatItems();
                applyNatChange(false);
                refreshHomeSource();
                Toast.makeText(this, allowWords().isEmpty() ? "Add at least one channel" : "Allowlist ON — Home shows only these channels", Toast.LENGTH_SHORT).show();
            })
            .setNeutralButton("Turn OFF", (d, w) -> { sp.edit().putBoolean("naturalAllowOn", false).apply(); updateNatItems(); applyNatChange(false); refreshHomeSource(); })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void showTopicsDialog() {
        if (natGate(this::showTopicsDialog)) return;
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("Bangla News\nStudy\nTech");
        et.setMinLines(4);
        et.setGravity(Gravity.TOP);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(0xFF888888);
        et.setText(getSharedPreferences("ytp", MODE_PRIVATE).getString("naturalTopics", ""));
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et, new FrameLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
            .setTitle("Natural feed · Topic chips")
            .setMessage("One topic per line. They appear as chips on top of Home; tap one to see that topic. Empty = no chips.")
            .setView(box)
            .setPositiveButton("Save", (d, w) -> {
                getSharedPreferences("ytp", MODE_PRIVATE).edit().putString("naturalTopics", et.getText().toString()).apply();
                updateNatItems();
                applyNatChange(false);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    /** the 🚫 button on a video card: confirm (and fix) the channel name, then it goes to Mute words */
    private void showMuteChannelDialog(final String ch) {
        if (natGate(() -> showMuteChannelDialog(ch))) return;
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setText(ch == null ? "" : ch);
        et.setSingleLine(true);
        et.setTextColor(Color.WHITE);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et, new FrameLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
            .setTitle("Hide this channel?")
            .setMessage("Check the name — it is added to Natural · Mute words.")
            .setView(box)
            .setPositiveButton("Hide", (d, w) -> {
                String name = et.getText().toString().trim();
                if (name.isEmpty()) return;
                android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
                String cur = sp.getString("naturalMute", "");
                sp.edit().putString("naturalMute", cur.trim().isEmpty() ? name : cur.trim() + "\n" + name).apply();
                updateNatItems();
                web.evaluateJavascript(filterJs(), null);
                web.evaluateJavascript("Array.prototype.forEach.call(document.querySelectorAll('[data-ytpn]'),function(e){e.removeAttribute('data-ytpn')});", null);   // scan the cards on screen again
                Toast.makeText(this, "Hidden: " + name, Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void toggleNatural() {
        if (natGate(this::toggleNatural)) return;
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        boolean now = !sp.getBoolean("naturalFeed", false);
        sp.edit().putBoolean("naturalFeed", now).apply();
        updateNaturalItem();
        if (web != null) web.evaluateJavascript(filterJs(), null);
        if (feed != null) {
            if (now) { if (feedEnabled()) feed.refreshHome(); else { feed.hide(); web.loadUrl(HOME); } }   // real YouTube Home (or the allowlist feed)
            else if (feedEnabled()) feed.showHome();                      // back to the app's native feed
            else web.reload();
        }
        Toast.makeText(this, now ? "Natural feed ON — Home is the real YouTube feed" : "Natural feed OFF", Toast.LENGTH_SHORT).show();
    }

    private void toggleFeed() {
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        boolean now = !sp.getBoolean("nativeFeed", true);
        sp.edit().putBoolean("nativeFeed", now).apply();
        updateFeedItem();
        if (feed != null) { if (now && feedEnabled()) feed.showHome(); else { feed.hide(); if (web.getUrl() == null) web.loadUrl(HOME); } }
        Toast.makeText(this, now ? "Home and Search are native" : "Home and Search use the YouTube web page", Toast.LENGTH_SHORT).show();
    }

    private void updateFeedItem() {
        if (feedItem != null) Ui.state(feedItem, getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("nativeFeed", true) ? "🧭   Home & Search: Native" : "🌐   Home & Search: Web");
    }

    private TextView shortsItem;

    // ── native-mode switches: Clean feed / News feed / Hide feed / Black & white / Only video ──
    private static final String[][] MODES = {
        {"cleanFeed", "🧼   Clean feed (no adult)", "Clean feed ON — adult-looking videos are filtered from the feed (by title and channel)"},
        {"newsFeed", "📰   News feed only", "News feed ON — Home shows today's news"},
        {"hideFeed", "🙈   Hide feed", "Feed hidden — only search"},
        {"grayFeed", "⬛   Black & white", "Black & white ON"},
        {"onlyVideo", "🎥   Only video", "Only video ON — buttons hidden. সাইডবার খুলতে বাম কিনারা থেকে সোয়াইপ করো"},
    };
    private final java.util.HashMap<String, TextView> modeItems = new java.util.HashMap<>();

    private void updateModeItems() {
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        for (String[] m : MODES) {
            TextView t = modeItems.get(m[0]);
            if (t != null) Ui.state(t, m[1] + (sp.getBoolean(m[0], false) ? ": ON" : ": OFF"));
        }
    }

    private void toggleMode(String key, String msg) {
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        boolean now = !sp.getBoolean(key, false);
        android.content.SharedPreferences.Editor ed = sp.edit().putBoolean(key, now);
        if (now && (key.equals("newsFeed") || key.equals("cleanFeed"))) ed.putBoolean("hideFeed", false);
        if (now && key.equals("hideFeed")) ed.putBoolean("newsFeed", false);
        ed.apply();
        updateModeItems();
        if (feed != null) {
            if (feedEnabled()) feed.applyModes(true); else feed.hide();
        }
        if (web != null && web.getUrl() != null) { updateNav(web.getUrl()); }
        relayout();
        Toast.makeText(this, now ? msg : "OFF", Toast.LENGTH_SHORT).show();
    }

    private boolean onlyVideoOn() { return getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("onlyVideo", false); }

    private void updateShortsItem() {
        if (shortsItem != null) Ui.state(shortsItem, getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("blockShorts", false) ? "🎞   Hide Shorts / Reels: ON" : "🎞   Hide Shorts / Reels: OFF");
    }

    private void toggleShorts() {
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        boolean now = !sp.getBoolean("blockShorts", false);
        sp.edit().putBoolean("blockShorts", now).apply();
        updateShortsItem();
        if (feed != null) feed.applyShortsFilter();
        Toast.makeText(this, now ? "Shorts / Reels hidden" : "Shorts / Reels shown (Home refresh করলে আবার আসবে)", Toast.LENGTH_SHORT).show();
    }

    private boolean shortsOff() {
        android.content.SharedPreferences p = getSharedPreferences("ytp", MODE_PRIVATE);
        if (naturalOn()) return p.getBoolean("naturalHideShorts", false);   // Natural feed: Shorts follow its own switch (default = shown, like real YouTube)
        return p.getBoolean("blockShorts", false) || p.getBoolean("focusMode", false) || Kids.on(this);
    }

    private String filterJs() {
        android.content.SharedPreferences p = getSharedPreferences("ytp", MODE_PRIVATE);
        StringBuilder css = new StringBuilder();
        if (shortsOff()) css.append("ytm-reel-shelf-renderer,ytm-shorts-lockup-view-model,ytm-shorts-lockup-view-model-v2,a[href^=\"/shorts\"],"
            + "ytm-rich-section-renderer:has(ytm-reel-shelf-renderer),grid-shelf-view-model{display:none!important}");
        if (p.getBoolean("focusMode", false)) css.append(
            "ytm-browse[page-subtype=\"home\"] ytm-rich-grid-renderer,ytm-browse[page-subtype=\"home\"] ytm-feed-filter-chip-bar-renderer,"
            + "ytm-browse[page-subtype=\"home\"] ytm-rich-section-renderer{display:none!important}"
            + "ytm-browse[page-subtype=\"home\"]::before{content:\"🎯 Focus mode is ON — search for what you need\";display:block;color:#fff;text-align:center;padding:70px 24px;font-size:18px}"
            + "ytm-item-section-renderer[section-identifier=\"related-items\"],ytm-comments-entry-point-header-renderer{display:none!important}");
        if (p.getBoolean("amoled", false)) css.append(
            "html,body,ytm-app,#app,ytm-browse,ytm-watch,ytm-search{background:#000!important}"
            + ":root{--yt-spec-base-background:#000!important;--yt-spec-general-background-a:#000!important;--yt-spec-general-background-b:#000!important}");
        if (naturalOn()) {
            if (p.getBoolean("naturalGray", false)) css.append("html{filter:grayscale(1)!important}");
            if (p.getBoolean("naturalNoCmts", false)) css.append("ytm-item-section-renderer[section-identifier=\"related-items\"],ytm-comments-entry-point-header-renderer,ytm-comment-section-renderer{display:none!important}");
            if (p.getBoolean("naturalNoShelves", false)) css.append("ytm-rich-section-renderer,ytm-shelf-renderer,ytm-post-renderer,ytm-backstage-post-thread-renderer{display:none!important}");
            if (naturalLocked()) css.append(
                "ytm-browse[page-subtype=\"home\"] ytm-rich-grid-renderer,ytm-browse[page-subtype=\"home\"] ytm-feed-filter-chip-bar-renderer,"
                + "ytm-browse[page-subtype=\"home\"] ytm-rich-section-renderer{display:none!important}"
                + "ytm-browse[page-subtype=\"home\"]::before{content:\"🌿 Natural feed is locked now (schedule / daily limit) — search for what you need\";display:block;color:#fff;text-align:center;padding:70px 24px;font-size:18px}");
        }
        return "(function(){var s=document.getElementById('ytp-filter');if(!s){s=document.createElement('style');s.id='ytp-filter';"
            + "(document.head||document.documentElement).appendChild(s);}s.textContent=" + org.json.JSONObject.quote(css.toString()) + ";})();"
            + natFlagsJs();
    }

    private boolean shortsBlocked(final WebView v, String url) {
        if (url == null || !shortsOff()) return false;
        try {
            Uri u = Uri.parse(url);
            String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            if (!(h.equals("youtube.com") || h.endsWith(".youtube.com"))) return false;
            String path = u.getPath() == null ? "" : u.getPath();
            if (!path.startsWith("/shorts")) return false;
        } catch (Exception e) {
            return false;
        }
        v.post(() -> { v.stopLoading(); v.loadUrl(HOME); Toast.makeText(this, "Shorts blocked (Settings → Block Shorts)", Toast.LENGTH_SHORT).show(); });
        return true;
    }

    private void toggleFocus() {
        android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        boolean now = !sp.getBoolean("focusMode", false);
        sp.edit().putBoolean("focusMode", now).apply();
        updateFocusItem();
        web.evaluateJavascript(filterJs(), null);
        web.reload();
        Toast.makeText(this, now ? "Focus mode ON — no home feed, Shorts, related videos or comments" : "Focus mode OFF", Toast.LENGTH_LONG).show();
    }

    private void updateFocusItem() {
        if (focusItem != null) Ui.state(focusItem, getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("focusMode", false) ? "🎯   Focus mode: ON" : "🎯   Focus mode: OFF");
    }

    // ── JS bridge (used only by the injected ytp.js) ────────────────────────

    private static boolean idOk(String id) { return id != null && id.matches("[A-Za-z0-9_-]{6,20}"); }

    private boolean trusted() {
        String u = web.getUrl();
        if (u == null) return false;
        try {
            Uri p = Uri.parse(u);
            String h = p.getHost() == null ? "" : p.getHost().toLowerCase(Locale.ROOT);
            return "https".equals(p.getScheme()) && (h.equals("youtube.com") || h.endsWith(".youtube.com"));
        } catch (Exception e) {
            return false;
        }
    }

    private final class Bridge {
        @JavascriptInterface
        public boolean adBlock() { return AD_ON; }

        /** Natural feed: true = hide this video card (Clean feed / Mute words) */
        @JavascriptInterface
        public boolean nblock(String text) { return naturalBlocked(text); }

        /** Natural feed card buttons: "save" = the app's Save flow, "mute" = hide that channel */
        @JavascriptInterface
        public void cardAct(final String kind, final String id, final String title, final String ch) {
            runOnUiThread(() -> {
                if (!trusted()) return;
                if ("save".equals(kind)) { if (idOk(id)) doSave(id, title); }
                else if ("mute".equals(kind)) showMuteChannelDialog(ch);
            });
        }

        /** finger down on a video link: remember its title for the native screen, and get the stream ready right away */
        @JavascriptInterface
        public void tap(String id, String title) {
            if (!idOk(id)) return;
            tapId = id;
            tapTitle = title == null ? "" : title;
            if (nativeMode()) NativePlayer.prefetch(id);
        }

        /** a video that has been on screen for a moment in the feed */
        @JavascriptInterface
        public void hint(String id) {
            if (idOk(id) && nativeMode()) NativePlayer.hint(id);
        }

        /** SponsorBlock segments for the web player's page: "" = still loading, "[]" = none, else [[start,end,"category"],...] */
        @JavascriptInterface
        public String sb(String id) {
            if (!idOk(id)) return "[]";
            SponsorBlock.init(MainActivity.this);
            return SponsorBlock.json(id);
        }

        /** likes / dislikes line for the page ("" until known) */
        @JavascriptInterface
        public String ryd(String id) {
            return idOk(id) ? Ryd.text(id) : "";
        }

        @JavascriptInterface
        public String state(String id) {
            if (!idOk(id)) return "idle";
            if (YtSaver.isDownloading(id)) return "p:" + Math.max(0, YtSaver.progress(id));
            return YtSaver.find(MainActivity.this, id) != null ? "saved" : "idle";
        }

        @JavascriptInterface
        public void save(final String id, final String title) {
            runOnUiThread(() -> { if (trusted() && idOk(id)) doSave(id, title); });
        }

        @JavascriptInterface
        public void openSaved() {
            runOnUiThread(() -> { if (trusted()) startActivity(new Intent(MainActivity.this, SavedActivity.class)); });
        }

        /** every ~0.7 s from the page: which video, where it is, is it playing */
        @JavascriptInterface
        public void info(String id, String title, double pos, boolean p) {
            boolean ok = idOk(id);
            long now = System.currentTimeMillis();
            webId = ok ? id : null;
            webTitle = title == null ? "" : title;
            webPos = pos;
            webPlaying = ok && p;
            webInfoAt = now;
            if (webPlaying) lastPlayAt = now;
            if (ok && !id.equals(infoPrefetched)) {
                infoPrefetched = id;
                YtResolver.prefetchInfo(id);        // Save's quality list is ready before the button is tapped
            }
            if (ok && p && !id.equals(prefetched)) {
                prefetched = id;
                NativePlayer.prefetch(id);          // get the stream links ready so a hand-over is instant
                runOnUiThread(MainActivity.this::askOverlayOnce);
            }
            // a different video started on the web page: the mini player's video is obsolete
            if (ok && p && NativePlayer.active() && !id.equals(NativePlayer.id()) && now - handoffAt > 3000 && now - nativeAt > 6000) {
                runOnUiThread(() -> {
                    if (stopped || !NativePlayer.active() || webId == null || webId.equals(NativePlayer.id())) return;
                    NativePlayer.stop();
                    resumeToWeb = false;
                    hideMini();
                });
            }
        }

        /** swipe down on the player */
        @JavascriptInterface
        public void minimize() {
            runOnUiThread(() -> { if (trusted() && onWatchPage() && webActive() && customView == null) minimize(); });
        }
    }

    private void doSave(final String id, String title) {
        SaveFlow.show(this, id, title);
    }

    private static String fmtSize(long b) {
        if (b <= 0) return "size unknown";
        if (b >= 1024L * 1024 * 1024) return String.format(Locale.US, "%.2f GB", b / 1073741824.0);
        return String.format(Locale.US, "%.1f MB", b / 1048576.0);
    }

    // ── web player <-> native player ────────────────────────────────────────

    private boolean onWatchPage() {
        String u = web.getUrl();
        return u != null && u.contains("/watch");
    }

    private boolean webActive() {
        long now = System.currentTimeMillis();
        return webId != null && (webPlaying || now - lastPlayAt < 2000) && now - webInfoAt < 6000;
    }

    private long basePos() {
        return (long) (webPos * 1000) + (webPlaying ? Math.max(0, System.currentTimeMillis() - webInfoAt) : 0);
    }

    private static String cleanTitle(String t) {
        return t == null ? "" : t.replaceAll("\\s*-\\s*YouTube\\s*$", "");
    }

    private static String watchUrl(String id, long posMs) {
        long sec = posMs / 1000;
        return HOME + "watch?v=" + id + (sec > 2 ? "&t=" + sec + "s" : "");
    }

    private void pauseWeb(String id) {
        if (id != null && webId != null && !id.equals(webId)) return;   // the web page already moved on
        web.evaluateJavascript("(function(){window.__ytpUserPause=true;var v=document.querySelector('video');if(v)v.pause();})()", null);
    }

    /** The web video continues in the native player. Nothing changes if the stream cannot be resolved (the web video simply keeps playing). */
    private void handoff(final boolean showMini, final boolean backToWeb) {
        final String id = webId;
        if (id == null) return;
        final String ttl = cleanTitle(webTitle);
        final long p0 = basePos(), t0 = System.currentTimeMillis();
        handoffAt = t0;
        NativePlayer.start(this, id, ttl, () -> p0 + (System.currentTimeMillis() - t0), (ok, err) -> {
            if (!ok) {
                PlayLog.add("handoff failed: " + err);
                if (earlyAborted) { earlyAborted = false; return; }                      // drag already cancelled: nothing to undo
                if (earlyHandoff && !pendingShowMini) { earlyFailed = true; return; }   // still dragging: the page keeps playing
                final boolean wantMini = showMini || pendingShowMini;
                ghostWantDrop = true; dropGhost();
                pendingShowMini = false;
                if (wantMini && !isFinishing()) {            // the page was already left: bring the video back
                    web.loadUrl(watchUrl(id, p0 + (System.currentTimeMillis() - t0)));
                    Toast.makeText(this, "Mini player unavailable: " + err, Toast.LENGTH_LONG).show();
                }
                return;
            }
            handoffAt = System.currentTimeMillis();
            PlayLog.add("handoff to native player ready");
            if (earlyAborted) {                                // the drag was cancelled before the stream was ready
                earlyAborted = false;
                earlyHandoff = false;
                NativePlayer.stop();
                webResume();
                return;
            }
            pauseWeb(id);
            resumeToWeb = backToWeb;
            if (earlyHandoff) earlyDone = true;
            attachGhost();
            if (stopped) { if (leaving) showFloat(); }
            else if (showMini || pendingShowMini) { pendingShowMini = false; showMini(); }
        });
    }

    /** Back button / swipe down while a video plays: native mini player, and the page goes back to where you were. */
    private void minimize() {
        try {
            if (ghost == null) ghostCreate();
            if (ghost != null) ghostAnimateTo(1f);
            commitMinimize();
        } catch (Exception e) {
            Toast.makeText(this, "Minimize failed: " + e, Toast.LENGTH_LONG).show();
        }
    }

    /** the video goes on natively, the page goes back and is scrolled to where it was before the video was opened */
    private void commitMinimize() {
        slideIn = true;
        if (earlyHandoff) {                                    // the native player already started while the finger was dragging
            earlyHandoff = false;
            if (earlyDone) readyToShow = true; else pendingShowMini = true;
        } else handoff(true, false);
        final int y = browseY;
        web.animate().cancel();
        web.setAlpha(0.75f);                                   // the old page is visible all the time, just slightly dimmed until it is back at its place
        if (web.canGoBack()) web.goBack(); else web.loadUrl(HOME);
        restoreScroll(y, this::revealWeb);
        ui.postDelayed(this::revealWeb, 1300);
    }

    private void revealWeb() {
        if (web.getAlpha() >= 1f) return;
        web.animate().setStartDelay(0).alpha(1f).setDuration(220).start();
    }

    // ── scroll position of the page the video was opened from ───────────────

    private final long[] sT = new long[96];
    private final int[] sY = new int[96];
    private int sN, browseY, scrollGen;
    private boolean prevWatch;
    private long touchAt;

    private void recordScroll(int y) {
        int i = (sN++) % sT.length;
        sT[i] = System.currentTimeMillis();
        sY[i] = y;
    }

    /** scroll position the page had at time t (or the oldest one we still know) */
    private int scrollAt(long t) {
        int best = 0; long bt = -1, oldest = Long.MAX_VALUE; int oy = 0;
        for (int i = 0; i < sT.length; i++) {
            if (sT[i] == 0) continue;
            if (sT[i] <= t && sT[i] > bt) { bt = sT[i]; best = sY[i]; }
            if (sT[i] < oldest) { oldest = sT[i]; oy = sY[i]; }
        }
        return bt >= 0 ? best : oy;
    }

    /** called on every navigation: when a /watch page is entered, remember where the page before it was scrolled to */
    private void noteNav(String url) {
        boolean w = url != null && url.contains("/watch");
        if (w && !prevWatch) browseY = scrollAt(System.currentTimeMillis() - 350);
        prevWatch = w;
    }

    /** keeps putting the page back at y until it has really stayed there (the page loads and re-lays out after goBack) */
    private void restoreScroll(final int y, final Runnable done) {
        final int gen = ++scrollGen;
        final long t0 = System.currentTimeMillis();
        if (y <= 0) { ui.postDelayed(done, 160); return; }
        final int[] ok = {0};
        ui.post(new Runnable() {
            @Override public void run() {
                if (gen != scrollGen) return;
                if (touchAt > t0 || System.currentTimeMillis() - t0 > 3000) { done.run(); return; }
                float d = getResources().getDisplayMetrics().density;
                if (web.getContentHeight() * d >= y + web.getHeight() - 2) {
                    if (Math.abs(web.getScrollY() - y) > 4) { web.scrollTo(0, y); ok[0] = 0; } else ok[0]++;
                    if (ok[0] >= 6) { done.run(); return; }
                }
                ui.postDelayed(this, 80);
            }
        });
    }

    // ── the playing picture follows the finger down and shrinks into the mini card ──

    private View ghost;
    private TextureView ghostTv;
    private boolean ghostLanded, ghostWantDrop;
    private boolean earlyHandoff, earlyDone, earlyFailed, earlyAborted, pendingShowMini, readyToShow;
    private float ghostP, gTx, gTy, gTop, gSx, gSy;
    private android.animation.ValueAnimator ghostAnim;

    private boolean ghostCreate() {
        if (ghost != null) { root.removeView(ghost); ghost = null; }
        final int w = web.getWidth();
        final int h = (int) Math.min(web.getHeight() * 0.6f, w * 9f / 16f);
        if (w <= 0 || h <= 0) return false;
        final FrameLayout g = new FrameLayout(this);
        g.setBackgroundColor(0xFF000000);
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
        try {                                                  // snapshot of the real picture (shown until the live video is ready)
            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            web.draw(new android.graphics.Canvas(bm));
            iv.setImageBitmap(bm);
        } catch (Throwable ignored) { }
        g.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        ghostTv = new TextureView(this);                       // the live (native) video, on top of the snapshot
        ghostTv.setVisibility(View.INVISIBLE);
        g.addView(ghostTv, new FrameLayout.LayoutParams(-1, -1));
        g.setClipToOutline(true);
        g.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(10)); }
        });
        g.setElevation(dp(16));
        root.addView(g, new FrameLayout.LayoutParams(w, h));
        int navH = (navOn && nav != null) ? dp(56) : 0;
        gTop = web.getTop();
        gTx = root.getWidth() - dp(8) - dp(160) + dp(6);      // the picture of the card: bottom right, 148 x 83 dp
        gTy = root.getHeight() - navH - dp(153) + dp(6);
        gSx = dp(148) / (float) w;
        gSy = dp(83) / (float) h;
        g.setPivotX(0);
        g.setPivotY(0);
        g.setTranslationY(gTop);
        ghost = g;
        ghostP = 0f;
        ghostLanded = false;
        ghostWantDrop = false;
        ui.postDelayed(() -> { if (ghost != null && ghostLanded) dropGhost(); }, 7000);   // safety
        return true;
    }

    /** p = 0 (normal) ... 1 (card's place): picture shrinks gradually, moves to the corner, the page fades */
    private void ghostSet(float p) {
        if (ghost == null) return;
        p = Math.max(0f, Math.min(1f, p));
        ghostP = p;
        ghost.setScaleX(1f + (gSx - 1f) * p);
        ghost.setScaleY(1f + (gSy - 1f) * p);
        ghost.setTranslationX(gTx * p);
        ghost.setTranslationY(gTop + (gTy - gTop) * p);
        web.setAlpha(1f - 0.25f * p);                          // page stays visible (never black)
    }

    /** to = 1: land on the card (and wait there); to = 0: back to normal, the ghost goes away */
    private void ghostAnimateTo(final float to) {
        if (ghost == null) return;
        if (ghostAnim != null) ghostAnim.cancel();
        final boolean commit = to >= 1f;
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(ghostP, to);
        a.setDuration(commit ? Math.max(140, Math.round(340 * (1f - ghostP))) : 180);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator(commit ? 1.3f : 1.6f));
        a.addUpdateListener(x -> ghostSet((Float) x.getAnimatedValue()));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator an) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator an) {
                if (cancelled) return;
                if (commit) { ghostLanded = true; if (readyToShow) { readyToShow = false; showMini(); } if (ghostWantDrop) dropGhost(); }
                else {
                    View g = ghost;
                    ghost = null;
                    if (g != null) root.removeView(g);
                    web.setAlpha(1f);
                    cancelEarly();
                }
            }
        });
        ghostAnim = a;
        a.start();
    }

    /** the shrunk picture waits at the card's place, then fades out as soon as the card is shown */
    private void dropGhost() {
        final View g = ghost;
        if (g == null) return;
        if (!ghostLanded) { ghostWantDrop = true; return; }
        ghost = null;
        g.animate().alpha(0f).setDuration(200).withEndAction(() -> {
            try { if (NativePlayer.player() != null && ghostTv != null) NativePlayer.player().clearVideoTextureView(ghostTv); } catch (Exception ignored) { }
            root.removeView(g);
        }).start();
    }

    /** the live video shows inside the shrinking picture as soon as the native player is ready */
    private void attachGhost() {
        if (ghost == null || ghostTv == null || NativePlayer.player() == null) return;
        ghostTv.setVisibility(View.VISIBLE);
        NativePlayer.player().setVideoTextureView(ghostTv);
    }

    private void webResume() {
        web.evaluateJavascript("(function(){window.__ytpUserPause=false;var v=document.querySelector('video');if(v)v.play();})()", null);
    }

    /** the finger let go too early: the picture goes back, the native player stops and the web video plays on */
    private void cancelEarly() {
        if (!earlyHandoff) return;
        earlyHandoff = false;
        if (earlyDone) { NativePlayer.stop(); webResume(); earlyDone = false; }
        else if (!earlyFailed) earlyAborted = true;
        earlyFailed = false;
    }

    private void commitDrag() {
        if (earlyHandoff && earlyFailed) {                     // the stream could not be resolved: the video simply stays on the page
            earlyHandoff = false;
            earlyFailed = false;
            ghostAnimateTo(0f);
            return;
        }
        ghostAnimateTo(1f);
        commitMinimize();
    }

    /** Swipe down on the playing video: the picture follows the finger and shrinks gradually; let go far enough (or flick) = mini card, otherwise it springs back. */
    private final class SwipeWebView extends WebView {
        private float sx, sy;
        private boolean armed, fired, edgeArmed, dragging;
        private android.view.VelocityTracker vt;
        SwipeWebView(Context c) { super(c); }

        @Override protected void onScrollChanged(int l, int t, int ol, int ot) {
            super.onScrollChanged(l, t, ol, ot);
            String u = getUrl();
            if (u == null || !u.contains("/watch")) recordScroll(t);
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                touchAt = System.currentTimeMillis();
                if (vt != null) vt.recycle();
                vt = android.view.VelocityTracker.obtain();
            }
            if (vt != null) vt.addMovement(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    fired = false;
                    dragging = false;
                    sx = e.getX();
                    sy = e.getY();
                    armed = customView == null && ghost == null && onWatchPage() && webActive() && sy < getWidth() * 9f / 16f + dp(8);
                    edgeArmed = customView == null && sx <= dp(48) && (drawer == null || drawer.getVisibility() != View.VISIBLE);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (fired) return true;
                    if (edgeArmed) {
                        float ex = e.getX() - sx, ey = Math.abs(e.getY() - sy);
                        if (ex > dp(56) && ex > ey * 1.5f) {
                            fired = true;
                            edgeArmed = false;
                            MotionEvent c2 = MotionEvent.obtain(e);
                            c2.setAction(MotionEvent.ACTION_CANCEL);
                            super.dispatchTouchEvent(c2);
                            c2.recycle();
                            ui.post(() -> openDrawer());
                            return true;
                        }
                    }
                    if (dragging) {
                        float dy = e.getY() - sy;
                        ghostSet((dy - dp(14)) / Math.max(1f, (gTy - gTop) * 0.6f));
                        return true;
                    }
                    if (armed) {
                        float dy = e.getY() - sy, dx = e.getX() - sx;
                        if (dy > dp(14) && Math.abs(dx) < dy * 0.8f) {
                            if (ghostCreate()) {
                                dragging = true;
                                earlyHandoff = true; earlyDone = false; earlyFailed = false; earlyAborted = false; pendingShowMini = false;
                                handoff(false, false);        // the native player starts right now, so the picture keeps playing while it shrinks
                                MotionEvent c = MotionEvent.obtain(e);
                                c.setAction(MotionEvent.ACTION_CANCEL);
                                super.dispatchTouchEvent(c);
                                c.recycle();
                                return true;
                            }
                            armed = false;
                        }
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    armed = false;
                    edgeArmed = false;
                    if (dragging) {
                        dragging = false;
                        float vy = 0;
                        if (vt != null) { vt.computeCurrentVelocity(1000); vy = vt.getYVelocity(); }
                        if (e.getActionMasked() == MotionEvent.ACTION_UP && (ghostP > 0.2f || vy > 1000)) {
                            commitDrag();
                        } else ghostAnimateTo(0f);
                        return true;
                    }
                    if (fired) { fired = false; return true; }
                    break;
                default: break;
            }
            return super.dispatchTouchEvent(e);
        }
    }

    /** If the app ever closes by itself, the reason is shown the next time it opens. */
    private void crashReporter() {
        final File f = new File(getFilesDir(), "crash.txt");
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(sw.toString().getBytes("UTF-8")); }
            } catch (Exception ignored) { }
            if (old != null) old.uncaughtException(t, e);
        });
        if (!f.exists()) return;
        String txt = "";
        try (java.util.Scanner sc = new java.util.Scanner(f, "UTF-8")) { txt = sc.useDelimiter("\\A").hasNext() ? sc.next() : ""; } catch (Exception ignored) { }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
        if (txt.isEmpty()) return;
        final String full = txt;
        final String shown = txt.length() > 1500 ? txt.substring(0, 1500) + "…" : txt;
        ui.post(() -> new AlertDialog.Builder(this)
            .setTitle("The app closed last time")
            .setMessage(shown)
            .setPositiveButton("OK", null)
            .setNeutralButton("Copy", (d, w) -> {
                ClipboardManager cb = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cb != null) cb.setPrimaryClip(ClipData.newPlainText("crash", full));
            })
            .show());
    }

    /** mini player or floating window tapped: back to the full YouTube page of that video */
    // ── Player setting: Native (own ExoPlayer screen) or WebView (YouTube's own web player) ──

    private boolean nativeMode() { return getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("nativePlayer", true); }

    private void updatePlayerItem() {
        if (playerItem != null) Ui.state(playerItem, nativeMode() ? "🎬   Player: Native" : "🌐   Player: WebView");
    }

    private void updateAdItem() {
        if (adItem != null) Ui.state(adItem, AD_ON ? "🛡   Ad block: ON" : "🛡   Ad block: OFF");
    }

    /** one switch for both players: network-level blocking of ad requests + ad data removal + auto Skip button */
    private void toggleAdBlock() {
        AD_ON = !AD_ON;
        getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("adBlock", AD_ON).apply();
        updateAdItem();
        Toast.makeText(this, AD_ON ? "Ad block ON" : "Ad block OFF — reload the page to see ads again", Toast.LENGTH_SHORT).show();
    }

    private void togglePlayerMode() {
        boolean now = !nativeMode();
        getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("nativePlayer", now).apply();
        updatePlayerItem();
        Toast.makeText(this, now ? "Videos open in the native player" : "Videos open in the WebView player", Toast.LENGTH_SHORT).show();
    }

    /** Native mode: a tap on a video (the page goes to /watch) opens the native watch screen instead; the page goes back to the list. */
    private boolean interceptWatch(String url) {
        if (url == null || !nativeMode()) return false;
        long now = System.currentTimeMillis();
        if (now < bypassNativeUntil) return false;
        Uri u;
        try { u = Uri.parse(url); } catch (Exception e) { return false; }
        String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
        if (!(h.equals("youtube.com") || h.endsWith(".youtube.com")) || !"/watch".equals(u.getPath())) return false;
        String id = u.getQueryParameter("v");
        if (!idOk(id)) return false;
        if (now - nativeAt < 1500) return true;          // the same navigation reported twice
        nativeAt = now;
        long t = 0;
        try {
            String ts = u.getQueryParameter("t");
            if (ts != null) t = Long.parseLong(ts.replaceAll("[^0-9]", "")) * 1000;
        } catch (Exception ignored) { }
        final String vid = id;
        final long start = t;
        // the web page must not start (or keep) playing, and must not be taken over by the hand-over logic
        webId = null;
        webPlaying = false;
        web.stopLoading();
        web.evaluateJavascript("(function(){window.__ytpUserPause=true;var v=document.querySelector('video');if(v)v.pause();})()", null);
        final int by = browseY;                           // where the page was scrolled to before the tap
        ui.post(() -> {
            if (web.canGoBack()) web.goBack(); else web.loadUrl(HOME);
            restoreScroll(by, () -> { });
            NativeWatchActivity.open(MainActivity.this, vid, vid.equals(tapId) ? tapTitle : "", start);
        });
        return true;
    }

    private void expand() {
        if (nativeMode() && NativePlayer.active()) {                 // mini player tapped: back to the native watch screen, same second
            String nid = NativePlayer.id();
            long npos = NativePlayer.posMs();
            hideMini();
            FloatingWindow.hide();
            NativeWatchActivity.open(this, nid, NativePlayer.title(), npos);
            return;
        }
        String id = NativePlayer.id();
        long pos = NativePlayer.posMs();
        NativePlayer.stop();
        resumeToWeb = false;
        hideMini();
        FloatingWindow.hide();
        if (id != null) web.loadUrl(watchUrl(id, pos));
    }

    /** the app came back to the front after a lock / background hand-over: carry on in the web player, same second */
    private void returnToWeb() {
        String id = NativePlayer.id();
        long pos = NativePlayer.posMs();
        boolean playing = NativePlayer.isPlaying();
        NativePlayer.stop();
        resumeToWeb = false;
        hideMini();
        if (id == null) return;
        if (id.equals(webId)) {
            web.evaluateJavascript("(function(){var v=document.querySelector('video');if(!v)return;try{v.currentTime=" + (pos / 1000.0) + ";}catch(e){}"
                + (playing ? "window.__ytpUserPause=false;var p=v.play();if(p&&p.catch)p.catch(function(){});" : "") + "})()", null);
        } else {
            web.loadUrl(watchUrl(id, pos));
        }
    }

    // ── two independent switches (sidebar) ──────────────────────────────────
    //  Background audio ON  : audio keeps playing on Home and with the screen locked, no floating window
    //  Floating window ON   : Home shows the floating window with the audio playing (needs "Display over other apps")
    //  both OFF             : the video pauses when you press Home or lock the screen
    boolean bgAudioOn() { return getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("bgPlay", true); }
    boolean floatOn() { return getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("floatOn", false); }

    private void updateAudioFloatItems() {
        if (bgAudioItem != null) Ui.state(bgAudioItem, bgAudioOn() ? "🎧   Background audio: ON" : "🎧   Background audio: OFF");
        if (floatItem != null) {
            boolean on = floatOn();
            Ui.state(floatItem, !on ? "🪟   Floating window: OFF" : (FloatingWindow.can(this) ? "🪟   Floating window: ON" : "🪟   Floating window: allow permission"));
        }
    }

    private void toggleBgAudio() {
        boolean now = !bgAudioOn();
        getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("bgPlay", now).apply();
        updateAudioFloatItems();
        Toast.makeText(this, now ? "Background audio ON — keeps playing on Home and when locked, no floating window"
            : (floatOn() ? "Background audio OFF — audio still plays while the floating window is on" : "Background audio OFF — the video pauses when you leave"), Toast.LENGTH_LONG).show();
    }

    private void toggleFloat() {
        boolean now = !floatOn();
        getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("floatOn", now).apply();
        updateAudioFloatItems();
        if (now && !FloatingWindow.can(this)) { openOverlaySettings(); return; }
        Toast.makeText(this, now ? "Floating window ON — press Home while a video plays (audio keeps playing)" : "Floating window OFF", Toast.LENGTH_LONG).show();
    }

    /** the screen is off / locked */
    private boolean screenOff() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && !pm.isInteractive();
    }

    /** both switches OFF: stop the sound when the app is left (Home) or the screen locks */
    private void pauseForLeave() {
        if (NativePlayer.active()) NativePlayer.pause();
        else if (web != null) web.evaluateJavascript("(function(){window.__ytpUserPause=true;var v=document.querySelector('video');if(v)v.pause();})()", null);
    }

    private void showFloat() {
        if (!floatOn() || !NativePlayer.active() || !FloatingWindow.can(this)) return;
        PlayLog.add("floating window shown");
        hideMini();
        FloatingWindow.show(getApplicationContext());
    }

    // ── loading skeleton and "no connection" screen ─────────────────────────

    private void hideSkeleton() {
        if (skeleton == null) return;
        final View sk = skeleton;
        skeleton = null;
        sk.animate().alpha(0f).setDuration(220).withEndAction(() -> root.removeView(sk)).start();
    }

    private void buildOffline() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(BG);
        box.setVisibility(View.GONE);
        box.setClickable(true);
        TextView t = new TextView(this);
        t.setText("📡\nNo connection");
        t.setTextColor(Color.WHITE);
        t.setTextSize(20);
        t.setGravity(Gravity.CENTER);
        box.addView(t, new LinearLayout.LayoutParams(-2, -2));
        TextView sub = new TextView(this);
        sub.setText("Check your internet and try again.\nSaved videos still play offline.");
        sub.setTextColor(0xFFAAAAAA);
        sub.setTextSize(14);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(8), 0, dp(18));
        box.addView(sub, new LinearLayout.LayoutParams(-2, -2));
        TextView retry = new TextView(this);
        retry.setText("↻   Retry");
        retry.setTextColor(Color.WHITE);
        retry.setTextSize(15);
        retry.setGravity(Gravity.CENTER);
        retry.setPadding(dp(26), 0, dp(26), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFCC0000);
        g.setCornerRadius(dp(22));
        retry.setBackground(g);
        retry.setOnClickListener(v -> {
            showOffline(false);
            loadFailed = false;
            String u = web.getUrl();
            if (u == null || u.startsWith("about:")) web.loadUrl(HOME); else web.reload();
        });
        box.addView(retry, new LinearLayout.LayoutParams(-2, dp(44)));
        TextView saved = new TextView(this);
        saved.setText("📁   Saved videos");
        saved.setTextColor(0xFFDDDDDD);
        saved.setTextSize(14);
        saved.setGravity(Gravity.CENTER);
        saved.setOnClickListener(v -> startActivity(new Intent(this, SavedActivity.class)));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, dp(44));
        sp.topMargin = dp(8);
        box.addView(saved, sp);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);
        lp.bottomMargin = dp(56);
        root.addView(box, lp);
        offlineBox = box;
    }

    private void showOffline(boolean on) {
        if (offlineBox == null) return;
        offlineBox.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) hideSkeleton();
    }

    // ── mini player bar (bottom, like the native YouTube app) ───────────────

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @SuppressLint("ClickableViewAccessibility")
    private void buildMini() {
        mini = new LinearLayout(this);
        mini.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2C2C31, 0xFF151517});
        cardBg.setCornerRadius(dp(22));
        cardBg.setStroke(dp(1), 0x33FFFFFF);
        mini.setBackground(cardBg);
        mini.setClipToOutline(true);
        mini.setVisibility(View.GONE);
        mini.setElevation(dp(14));

        // rounded picture (148 x 83 dp, inset 6 dp)
        FrameLayout vbox = new FrameLayout(this);
        vbox.setBackgroundColor(0xFF000000);
        vbox.setClipToOutline(true);
        vbox.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(16)); }
        });
        miniTv = new TextureView(this);
        vbox.addView(miniTv, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(dp(148), dp(83));
        vlp.setMargins(dp(6), dp(6), dp(6), 0);
        mini.addView(vbox, vlp);

        miniProg = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        miniProg.setMax(1000);
        miniProg.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFFFF2D2D));
        miniProg.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x33FFFFFF));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, dp(3));
        plp.setMargins(dp(14), dp(5), dp(14), 0);
        mini.addView(miniProg, plp);

        miniTitle = new TextView(this);
        miniTitle.setTextColor(0xFFEEEEEE);
        miniTitle.setTextSize(11.5f);
        miniTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        miniTitle.setSingleLine(true);
        miniTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        miniTitle.setGravity(Gravity.CENTER_VERTICAL);
        miniTitle.setPadding(dp(12), 0, dp(12), 0);
        mini.addView(miniTitle, new LinearLayout.LayoutParams(-1, dp(22)));

        // controls:  ✕   ( ⏸ )   ⤢
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        mini.addView(row, new LinearLayout.LayoutParams(-1, dp(34)));

        TextView close = new TextView(this);
        close.setText("✕");
        close.setTextColor(0xFFBBBBBB);
        close.setTextSize(15);
        close.setGravity(Gravity.CENTER);
        Ui.press(close);
        close.setOnClickListener(v -> { NativePlayer.stop(); resumeToWeb = false; hideMini(); });
        row.addView(close, new LinearLayout.LayoutParams(0, -1, 1f));

        miniPlay = new TextView(this);
        miniPlay.setText("⏸");
        miniPlay.setTextColor(0xFF111111);
        miniPlay.setTextSize(13);
        miniPlay.setGravity(Gravity.CENTER);
        GradientDrawable pb = new GradientDrawable();
        pb.setShape(GradientDrawable.OVAL);
        pb.setColor(0xFFFFFFFF);
        miniPlay.setBackground(pb);
        Ui.press(miniPlay);
        miniPlay.setOnClickListener(v -> { NativePlayer.toggle(); miniPlay.setText(NativePlayer.isPlaying() ? "⏸" : "▶"); });
        row.addView(miniPlay, new LinearLayout.LayoutParams(dp(30), dp(30)));

        TextView open = new TextView(this);
        open.setText("⤢");
        open.setTextColor(0xFFBBBBBB);
        open.setTextSize(17);
        open.setGravity(Gravity.CENTER);
        Ui.press(open);
        open.setOnClickListener(v -> expand());
        row.addView(open, new LinearLayout.LayoutParams(0, -1, 1f));

        // tap = open the video; drag (from the picture, title or progress line) = move the card to ANY place on the screen
        final float[] st = new float[4];
        final boolean[] dragging = new boolean[1];
        final int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        mini.setOnTouchListener((v, e) -> {
            int a2 = e.getActionMasked();
            if (a2 == MotionEvent.ACTION_DOWN) {
                st[0] = e.getRawX(); st[1] = e.getRawY(); st[2] = mini.getTranslationX(); st[3] = mini.getTranslationY();
                dragging[0] = false;
                mini.animate().cancel();
                return true;
            }
            float dx = e.getRawX() - st[0], dy = e.getRawY() - st[1];
            if (a2 == MotionEvent.ACTION_MOVE) {
                if (!dragging[0] && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                    dragging[0] = true;
                    mini.setScaleX(1.04f); mini.setScaleY(1.04f);          // small "lifted" feel while moving
                    mini.setElevation(dp(24));
                }
                if (dragging[0]) {
                    mini.setTranslationX(clampMiniX(st[2] + dx));
                    mini.setTranslationY(clampMiniY(st[3] + dy));
                }
                return true;
            }
            if (a2 == MotionEvent.ACTION_UP || a2 == MotionEvent.ACTION_CANCEL) {
                mini.setScaleX(1f); mini.setScaleY(1f);
                mini.setElevation(dp(14));
                if (dragging[0]) { miniOffX = mini.getTranslationX(); miniOffY = mini.getTranslationY(); }   // stays exactly where it was dropped
                else if (a2 == MotionEvent.ACTION_UP) expand();
                return true;
            }
            return true;
        });
        FrameLayout.LayoutParams miniLp = new FrameLayout.LayoutParams(dp(160), dp(153), Gravity.BOTTOM | Gravity.END);
        miniLp.rightMargin = dp(8);
        root.addView(mini, miniLp);
    }

    /** where the user dropped the mini card, as an offset from its default spot (bottom right, above the tab bar) */
    private float miniOffX, miniOffY;

    private float clampMiniX(float tx) {
        int rw = root.getWidth(), mw = mini.getWidth() > 0 ? mini.getWidth() : dp(160);
        if (rw <= 0) return tx;
        return Math.max(-(rw - dp(8) - mw), Math.min(dp(8), tx));            // from the left edge to the right edge
    }

    private float clampMiniY(float ty) {
        int rh = root.getHeight(), mh = mini.getHeight() > 0 ? mini.getHeight() : dp(153);
        if (rh <= 0) return ty;
        int navH = (navOn && nav != null && customView == null) ? dp(56) : 0;
        return Math.max(-(rh - navH - mh - dp(24)), Math.min(navH + dp(8), ty));   // from the top of the screen to the bottom edge
    }

    /** keep the card on screen after the tab bar / rotation changed */
    private void keepMiniInside() {
        if (mini == null || mini.getVisibility() != View.VISIBLE) return;
        miniOffX = clampMiniX(miniOffX); miniOffY = clampMiniY(miniOffY);
        mini.setTranslationX(miniOffX); mini.setTranslationY(miniOffY);
    }

    private final Runnable miniTick = new Runnable() {
        @Override public void run() {
            if (mini == null || mini.getVisibility() != View.VISIBLE) return;
            if (!NativePlayer.active()) { hideMini(); return; }
            miniPlay.setText(NativePlayer.isPlaying() ? "⏸" : "▶");
            androidx.media3.exoplayer.ExoPlayer pl = NativePlayer.player();
            if (pl != null && miniProg != null) {
                long d = pl.getDuration();
                if (d > 0) miniProg.setProgress((int) Math.min(1000, pl.getCurrentPosition() * 1000 / d));
            }
            ui.postDelayed(this, 500);
        }
    };

    private void layoutForMini(boolean on) {
        miniOn = on;
        relayout();
    }

    /** web page, mini player and the round ☰ button all sit above the bottom tab bar (when it is shown) */
    private void relayout() {
        if (web == null) return;
        int navH = (navOn && nav != null && customView == null) ? dp(56) : 0;
        int miniH = 0;                                  // the card floats over the page
        int miniLift = miniOn ? dp(161) : 0;
        FrameLayout.LayoutParams wp = (FrameLayout.LayoutParams) web.getLayoutParams();
        wp.bottomMargin = navH + miniH;
        web.setLayoutParams(wp);
        if (mini != null) {
            FrameLayout.LayoutParams mp = (FrameLayout.LayoutParams) mini.getLayoutParams();
            mp.bottomMargin = navH;
            mini.setLayoutParams(mp);
            mini.post(this::keepMiniInside);
        }
        if (feed != null && feed.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) feed.getLayoutParams();
            fp.bottomMargin = navH;
            feed.setLayoutParams(fp);
        }
        if (bar != null) {
            FrameLayout.LayoutParams bp = (FrameLayout.LayoutParams) bar.getLayoutParams();
            bp.bottomMargin = dp(40) + navH + miniLift;
            bar.setLayoutParams(bp);
        }
    }

    // ── bottom tab bar (Home / Shorts / Subscriptions / You), like the native YouTube app ──

    private static final String[] TAB_ICON = {"⌂", "▶", "f", "⚙", "◉"};
    private static final String[] TAB_NAME = {"Home", "Shorts", "Facebook", "Settings", "You"};
    private static final String[] TAB_URL = {HOME, HOME + "shorts", HOME, HOME + "feed/subscriptions", HOME + "feed/you"};

    private void buildNav() {
        nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(BG);
        nav.setElevation(dp(6));
        navIcon = new TextView[TAB_ICON.length];
        navLabel = new TextView[TAB_ICON.length];
        for (int i = 0; i < TAB_ICON.length; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            TextView ic = new TextView(this);
            ic.setText(TAB_ICON[i]);
            ic.setTextSize(20);
            ic.setGravity(Gravity.CENTER);
            TextView lb = new TextView(this);
            lb.setText(TAB_NAME[i]);
            lb.setTextSize(10);
            lb.setGravity(Gravity.CENTER);
            lb.setSingleLine(true);
            if (i == 4) {                                         // the You tab can show the Google profile picture
                youBox = new FrameLayout(this);
                youBox.addView(ic, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
                item.addView(youBox, new LinearLayout.LayoutParams(-2, -2));
            } else item.addView(ic, new LinearLayout.LayoutParams(-2, -2));
            item.addView(lb, new LinearLayout.LayoutParams(-2, -2));
            Ui.press(item);
            item.setOnClickListener(v -> {
                if (Kids.on(this) && (idx == 2 || idx == 4)) { Toast.makeText(this, "Kids mode-এ এটা বন্ধ", Toast.LENGTH_SHORT).show(); return; }
                if (idx == 4) {                                   // You tab = Google account (sign in, subscriptions, playlists)
                    if (drawer != null && drawer.getVisibility() == View.VISIBLE) closeDrawer();
                    startActivity(new Intent(this, AccountActivity.class));
                    return;
                }
                if (idx == 2) {                                   // Facebook tab = switch to Facebook mode
                    if (drawer != null && drawer.getVisibility() == View.VISIBLE) closeDrawer();
                    enterFacebook();
                    return;
                }
                if (idx == 3) {                                   // Settings tab = open / close the sidebar
                    if (drawer != null && drawer.getVisibility() == View.VISIBLE) closeDrawer(); else openDrawer();
                    return;
                }
                if (drawer != null && drawer.getVisibility() == View.VISIBLE) closeDrawer();
                if (idx == 1 && shortsOff()) { Toast.makeText(this, "Shorts are blocked (Settings → Block Shorts / Focus mode)", Toast.LENGTH_SHORT).show(); return; }
                if (idx == 0 && feedEnabled()) { feed.showHome(); return; }       // native Home (tap again = refresh)
                if (feed != null) feed.hide();
                String cur = web.getUrl();
                String target = idx == 0 && Kids.on(this) ? Kids.homeUrl(this) : TAB_URL[idx];
                boolean same = cur != null && (cur.equals(target) || (idx == 0 && !Kids.on(this) && cur.replaceAll("[?#].*$", "").replaceAll("/+$", "").equals(HOME.replaceAll("/+$", ""))));
                if (same) { web.scrollTo(0, 0); web.reload(); }          // tapping the tab you are on = refresh it
                else web.loadUrl(target);
            });
            navIcon[i] = ic;
            navLabel[i] = lb;
            nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        root.addView(nav, new FrameLayout.LayoutParams(-1, dp(56), Gravity.BOTTOM));
        highlightTab(0);
        refreshYouTab();
    }

    private FrameLayout youBox;
    private View youAvatar;

    /** You tab: Google profile picture (letter tile until it loads) when signed in, plain icon otherwise */
    private void refreshYouTab() {
        if (youBox == null || navIcon == null) return;
        if (youAvatar != null) { youBox.removeView(youAvatar); youAvatar = null; }
        boolean in = YtAuth.signedIn(this);
        navIcon[4].setVisibility(in ? View.INVISIBLE : View.VISIBLE);
        if (in) {
            String nm = YtAuth.name(this).isEmpty() ? YtAuth.email(this) : YtAuth.name(this);
            youAvatar = Ui.avatar(this, 26, nm, YtAuth.photo(this));
            youBox.addView(youAvatar, new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        }
    }

    private void highlightTab(int sel) {
        if (navIcon == null) return;
        for (int i = 0; i < navIcon.length; i++) {
            int c = i == sel ? Color.WHITE : 0xFF909090;
            navIcon[i].setTextColor(c);
            navLabel[i].setTextColor(c);
            navLabel[i].setTypeface(null, i == sel ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            navIcon[i].setScaleX(i == sel ? 1.12f : 1f);
            navIcon[i].setScaleY(i == sel ? 1.12f : 1f);
        }
    }

    /** show the tab bar everywhere except on the watch page (the player owns the screen there) and in fullscreen */
    private void updateNav(String url) {
        if (nav == null || url == null) return;
        String u = url.toLowerCase(Locale.ROOT);
        int q = u.indexOf('?');
        String path = u.replaceFirst("^https?://[^/]+", "");
        if (q >= 0) path = path.substring(0, Math.max(0, path.indexOf('?')));
        boolean watch = path.startsWith("/watch");
        int sel = path.startsWith("/shorts") ? 1
            : (path.startsWith("/feed/you") || path.startsWith("/feed/library") || path.startsWith("/playlist") || path.startsWith("/feed/history")) ? 4
            : 0;
        highlightTab(sel);
        boolean show = !watch && customView == null && !onlyVideoOn();
        if (show != navOn || nav.getVisibility() != (show ? View.VISIBLE : View.GONE)) {
            navOn = show;
            nav.setVisibility(show ? View.VISIBLE : View.GONE);
            relayout();
        }
    }

    private void showMini() {
        if (mini == null || !NativePlayer.active() || customView != null) return;
        miniTitle.setText(NativePlayer.title());
        final boolean wasVisible = mini.getVisibility() == View.VISIBLE;
        if (slideIn) { miniOffX = 0; miniOffY = 0; }          // coming from the web page's shrinking picture: it lands at the default spot
        mini.setVisibility(View.VISIBLE);
        mini.setTranslationX(miniOffX);
        mini.setAlpha(1f);
        layoutForMini(true);
        if (slideIn || !wasVisible) {
            boolean fromWeb = slideIn;
            slideIn = false;
            mini.setAlpha(0f);                       // the card fades in right where the shrinking picture lands
            mini.setTranslationY(miniOffY + (fromWeb ? 0 : dp(10)));
            mini.animate().alpha(1f).translationY(miniOffY).setStartDelay(0).setDuration(fromWeb ? 220 : 160)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f)).start();
            if (fromWeb) { ghostWantDrop = true; dropGhost(); }
        } else {
            mini.setTranslationY(miniOffY);
        }
        if (NativePlayer.player() != null) NativePlayer.player().setVideoTextureView(miniTv);
        ui.removeCallbacks(miniTick);
        ui.post(miniTick);
    }

    private void hideMini() {
        if (mini == null) return;
        ui.removeCallbacks(miniTick);
        if (NativePlayer.player() != null) NativePlayer.player().clearVideoTextureView(miniTv);
        mini.setVisibility(View.GONE);
        layoutForMini(false);
    }

    /** swipe down on the fullscreen video = same as Back: leave fullscreen and shrink into the mini player */
    private final class SwipeFrame extends FrameLayout {
        private float sx, sy;
        private boolean fired;
        SwipeFrame(Context c) { super(c); }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: sx = e.getX(); sy = e.getY(); fired = false; break;
                case MotionEvent.ACTION_MOVE: {
                    float dy = e.getY() - sy, dx = e.getX() - sx;
                    if (!fired && dy > dp(90) && Math.abs(dx) < dy * 0.6f) {
                        fired = true;
                        post(() -> {
                            chrome.onHideCustomView();
                            if (webActive()) minimize();
                        });
                        return true;
                    }
                    break;
                }
                default: break;
            }
            return false;
        }
    }

    // ── permissions the floating window / background play need ──────────────

    private void openOverlaySettings() {
        try {
            if (Build.VERSION.SDK_INT >= 23) startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            Toast.makeText(this, "Open Settings → Apps → this app → Display over other apps", Toast.LENGTH_LONG).show();
        }
    }

    private boolean batteryFree() {
        if (Build.VERSION.SDK_INT < 23) return true;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm == null || pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void openBatterySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Exception ignored) { }
        }
    }

    private void askOverlayOnce() {
        if (isFinishing() || FloatingWindow.can(this)) return;
        SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        if (sp.getBoolean("askedOverlay", false)) return;
        sp.edit().putBoolean("askedOverlay", true).apply();
        new AlertDialog.Builder(this)
            .setTitle("Floating window")
            .setMessage("To keep the video in a floating window when you press Home, allow “Display over other apps” for this app.")
            .setPositiveButton("Allow", (d, w) -> openOverlaySettings())
            .setNegativeButton("Not now", null)
            .show();
    }

    // ── adult block (sidebar toggle): searching adult words shows a block page ─────────────────────────

    private boolean adultOn() { return AdultGuard.masterOn(this); }

    private boolean isAdultQuery(String q) { return AdultGuard.isExplicit(this, q); }

    /** True (and the block page is shown) when Adult block is ON and this URL is a search for adult words. */
    private boolean blockIfAdult(final WebView v, String url) {
        if (shortsBlocked(v, url) || kidsSearchBlocked(v, url)) return true;
        if (url == null || !adultOn()) return false;
        AdultGuard.Layer layer;
        try {
            Uri u = Uri.parse(url);
            String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            if (!(h.equals("youtube.com") || h.endsWith(".youtube.com"))) return false;
            String path = u.getPath() == null ? "" : u.getPath();
            String q = null;
            if (path.startsWith("/results")) q = u.getQueryParameter("search_query");
            else if (path.startsWith("/hashtag/")) q = path.substring(9);
            layer = AdultGuard.channelBlocked(this, path) ? AdultGuard.LAYERS[AdultGuard.LAYERS.length - 1] : AdultGuard.match(this, q);
            if (layer == null) return false;
            AdultGuard.logBlock(this);
        } catch (Exception e) {
            return false;
        }
        final String html = AdultGuard.blockHtml(layer);
        v.post(() -> {
            v.stopLoading();
            v.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
        });
        return true;
    }

    private void updateAdultItem() {
        if (adultItem != null) Ui.state(adultItem, adultOn() ? "🔞   Adult block: ON" : "🔞   Adult block: OFF");
    }

    private void toggleAdult() {
        boolean on = !adultOn();
        getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("adultBlock", on).apply();
        updateAdultItem();
        Toast.makeText(this, on ? "Adult block ON — adult searches will be blocked" : "Adult block OFF", Toast.LENGTH_SHORT).show();
        if (on) blockIfAdult(web, web.getUrl());          // already on an adult search page
    }

    // ── buttons + sidebar ───────────────────────────────────────────────────

    private TextView round(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xB3222222);
        t.setBackground(g);
        return t;
    }

    private void buildButtons() {
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);

        // no menu button: swipe in from the left edge to open the sidebar

        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        fp.setMargins(0, 0, dp(8), dp(96));
        root.addView(bar, fp);
    }

    private TextView drawerItem(String text, View.OnClickListener l, boolean closeAfter) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(18), 0, dp(18), 0);
        t.setOnClickListener(v -> { if (closeAfter) closeDrawer(); l.onClick(v); });
        t.setBackground(Ui.round(this, 0xFF232323, 14));
        t.setSingleLine(true);
        Ui.press(t);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, dp(48));
        ilp.setMargins(dp(10), dp(3), dp(10), dp(3));
        panel.addView(t, ilp);
        return t;
    }

    private LinearLayout headBox;

    /** sidebar top: Google profile picture + name / e-mail (tap = account screen), or "Sign in with Google" */
    private void refreshHead() {
        if (headBox == null) return;
        headBox.removeAllViews();
        boolean in = YtAuth.signedIn(this);
        String nm = in ? (YtAuth.name(this).isEmpty() ? YtAuth.email(this) : YtAuth.name(this)) : "Sign in with Google";
        headBox.addView(Ui.avatar(this, 54, in ? nm : "G", in ? YtAuth.photo(this) : ""), new LinearLayout.LayoutParams(dp(54), dp(54)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView a = new TextView(this);
        a.setText(nm);
        a.setTextColor(Color.WHITE);
        a.setTextSize(17);
        a.setTypeface(null, android.graphics.Typeface.BOLD);
        a.setSingleLine(true);
        a.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(a, new LinearLayout.LayoutParams(-1, -2));
        TextView b = new TextView(this);
        b.setText(in ? YtAuth.email(this) : "YouTube Premium Test  ·  v1." + Updater.installedCode(this));
        b.setTextColor(0xFF9A9A9A);
        b.setTextSize(12);
        b.setSingleLine(true);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(b, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = dp(14);
        headBox.addView(tx, tl);
    }

    private void drawerDivider() {
        View d = new View(this);
        d.setBackgroundColor(0xFF2C2C2C);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.setMargins(dp(22), dp(8), dp(22), dp(8));
        panel.addView(d, lp);
    }

    private void buildDrawer() {
        drawer = new FrameLayout(this);
        drawer.setBackgroundColor(0x99000000);
        drawer.setVisibility(View.GONE);
        drawer.setClickable(true);
        drawer.setOnClickListener(v -> closeDrawer());

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClickable(true);                       // taps on the panel must not close it

        TextView title = new TextView(this);
        title.setText("YouTube Premium Test");
        title.setTextColor(Color.WHITE);
        title.setTextSize(18);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(dp(22), dp(46), dp(16), dp(2));
        panel.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView ver = new TextView(this);
        ver.setText("v1." + Updater.installedCode(this));
        ver.setTextColor(0xFF9A9A9A);
        ver.setTextSize(12);
        ver.setPadding(dp(22), 0, dp(16), dp(14));
        panel.addView(ver, new LinearLayout.LayoutParams(-1, -2));
        drawerDivider();

        headerCount = panel.getChildCount();
        populateDrawer();

        int w = Math.min(dp(290), (int) (getResources().getDisplayMetrics().widthPixels * 0.82f));
        root.addView(drawer, new FrameLayout.LayoutParams(-1, -1));
        panelScroll = new android.widget.ScrollView(this);
        {   // dark sidebar, rounded on the right edge
            GradientDrawable pg = new GradientDrawable();
            pg.setColor(0xFF1B1B1B);
            float pr = dp(26);
            pg.setCornerRadii(new float[]{0, 0, pr, pr, pr, pr, 0, 0});
            panelScroll.setBackground(pg);
        }
        panelScroll.setVerticalScrollBarEnabled(false);
        panelScroll.setFillViewport(true);
        panelScroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        panelScroll.setNestedScrollingEnabled(true);
        panel.setPadding(0, 0, 0, dp(80));            // room under the last item so it can be scrolled clear of the screen edge
        panelScroll.addView(panel, new android.widget.ScrollView.LayoutParams(-1, -2));
        drawer.addView(panelScroll, new FrameLayout.LayoutParams(w, -1, Gravity.START));
    }

    /** sidebar: paste a YouTube playlist link - open it inside the app, or save the whole playlist offline */
    private void showPlaylistDialog() {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("https://www.youtube.com/playlist?list=...");
        et.setSingleLine(true);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(0xFF888888);
        try {                                           // a playlist link that was just copied is filled in already
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                String pl = firstPlaylistUrl(t == null ? null : t.toString());
                if (pl != null) et.setText(pl);
            }
        } catch (Exception ignored) { }
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et, new FrameLayout.LayoutParams(-1, -2));
        final AlertDialog d = new AlertDialog.Builder(this)
            .setTitle("Playlist link paste")
            .setMessage("Paste a YouTube playlist link. Open plays it here in the app; Choose lists every video so you can tick the ones to save offline.")
            .setView(box)
            .setPositiveButton("Open", null)
            .setNeutralButton("Paste", null)
            .setNegativeButton("Choose", null)
            .create();
        d.show();
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {       // stays open so the pasted link can be checked
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                CharSequence t = cm != null && cm.hasPrimaryClip() ? cm.getPrimaryClip().getItemAt(0).coerceToText(this) : null;
                if (t == null || t.length() == 0) { Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show(); return; }
                String pl = firstPlaylistUrl(t.toString());
                et.setText(pl != null ? pl : t.toString().trim());
                et.setSelection(et.getText().length());
            } catch (Exception e) { Toast.makeText(this, "Could not read the clipboard", Toast.LENGTH_SHORT).show(); }
        });
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String pl = firstPlaylistUrl(et.getText().toString());
            if (pl == null) { Toast.makeText(this, "That is not a YouTube playlist link", Toast.LENGTH_SHORT).show(); return; }
            d.dismiss();
            web.loadUrl(pl);
        });
        d.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            String pl = firstPlaylistUrl(et.getText().toString());
            if (pl == null) { Toast.makeText(this, "That is not a YouTube playlist link", Toast.LENGTH_SHORT).show(); return; }
            d.dismiss();
            startActivity(new Intent(this, PlaylistPickActivity.class).putExtra(PlaylistPickActivity.EXTRA_URL, pl));
        });
    }

    /** the first link in `text` that names a YouTube playlist, as https://www.youtube.com/playlist?list=ID, else null */
    private static String firstPlaylistUrl(String text) {
        if (text == null) return null;
        for (String u : ExternalResolver.allUrls(text)) {
            String pl = ExternalResolver.playlistUrl(u);
            if (pl != null) return pl;
        }
        return null;
    }

    /** sidebar: paste any video link (YouTube, Facebook ...) and save it straight to the offline Library */
    private void showPasteDialog() {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("Paste one or many links");
        et.setSingleLine(false);
        et.setMinLines(3);
        et.setMaxLines(6);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(0xFF888888);
        try {                                           // a link that was just copied is filled in already
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                java.util.List<String> us = ExternalResolver.allUrls(t == null ? null : t.toString());
                if (!us.isEmpty()) et.setText(android.text.TextUtils.join("\n", us));
            }
        } catch (Exception ignored) { }
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et, new FrameLayout.LayoutParams(-1, -2));
        final AlertDialog d = new AlertDialog.Builder(this)
            .setTitle("Paste link and save")
            .setMessage("YouTube (video or playlist), Facebook or a direct video link. Several links: one per line. All go to the offline Library.")
            .setView(box)
            .setPositiveButton("Save", null)
            .setNeutralButton("Paste", null)
            .setNegativeButton("Cancel", null)
            .create();
        d.show();
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {       // stays open so the pasted text can be checked
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                CharSequence t = cm != null && cm.hasPrimaryClip() ? cm.getPrimaryClip().getItemAt(0).coerceToText(this) : null;
                if (t == null || t.length() == 0) { Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show(); return; }
                java.util.List<String> us = ExternalResolver.allUrls(t.toString());
                String add = us.isEmpty() ? t.toString() : android.text.TextUtils.join("\n", us);
                String cur = et.getText().toString().trim();
                et.setText(cur.isEmpty() ? add : cur + "\n" + add);
                et.setSelection(et.getText().length());
            } catch (Exception e) { Toast.makeText(this, "Could not read the clipboard", Toast.LENGTH_SHORT).show(); }
        });
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            java.util.List<String> us = ExternalResolver.allUrls(et.getText().toString());
            if (us.isEmpty()) { Toast.makeText(this, "That is not a link — paste a full http(s) link", Toast.LENGTH_SHORT).show(); return; }
            d.dismiss();
            if (us.size() > 1) Toast.makeText(this, "Adding " + us.size() + " links to the queue…", Toast.LENGTH_SHORT).show();
            ShareSaveActivity.beginAsk(this, us, null);
        });
    }

    private int headerCount;
    private boolean drawerKids;

    /** the sidebar items (a short list while Kids mode is ON) */
    private void populateDrawer() {
        drawerKids = Kids.on(this);
        if (drawerKids) {
            TextView kt = new TextView(this);
            kt.setText("🧒  Kids mode is ON");
            kt.setTextColor(0xFF4CD964);
            kt.setTextSize(14);
            kt.setTypeface(null, android.graphics.Typeface.BOLD);
            kt.setPadding(dp(22), 0, dp(16), dp(10));
            panel.addView(kt, new LinearLayout.LayoutParams(-1, -2));
            drawerItem("🏠   Home (শিক্ষামূলক)", v -> web.loadUrl(Kids.homeUrl(this)), true);
            drawerItem("📁   Library (saved videos)", v -> startActivity(new Intent(this, SavedActivity.class)), true);
            drawerItem("🕘   Watch history", v -> startActivity(new Intent(this, HistoryActivity.class)), true);
            if (Kids.searchOn(this)) drawerItem("🔍   Search", v -> startActivity(new Intent(this, SearchActivity.class)), true);
            drawerItem("📊   Watch time", v -> startActivity(new Intent(this, StatsActivity.class)), true);
            drawerDivider();
            drawerItem("🔓   Exit Kids mode (parent PIN)", v -> exitKids(), true);
            drawerItem("⚙   Settings (parent PIN)", v -> startActivity(new Intent(this, SettingsActivity.class)), true);
            return;
        }
        drawerItem("🧩   Gateway", v -> startActivity(new Intent(this, HomeActivity.class)), true);
        drawerItem("🏠   Home", v -> web.loadUrl(HOME), true);
        drawerItem("📁   Library (saved videos)", v -> startActivity(new Intent(this, SavedActivity.class)), true);
        drawerItem("🕘   Watch history", v -> startActivity(new Intent(this, HistoryActivity.class)), true);
        drawerItem("🔍   Search and history", v -> startActivity(new Intent(this, SearchActivity.class)), true);
        drawerItem("📊   Watch time", v -> startActivity(new Intent(this, StatsActivity.class)), true);
        drawerDivider();
        drawerItem("⬇   Paste link and save", v -> showPasteDialog(), true);
        drawerItem("📋   Playlist link paste", v -> showPlaylistDialog(), true);
        drawerDivider();
        playerItem = drawerItem("🎬   Player: Native", v -> togglePlayerMode(), false);   // stays open so the change is visible
        updatePlayerItem();
        feedItem = drawerItem("🧭   Home & Search: Native", v -> toggleFeed(), false);
        updateFeedItem();
        naturalItem = drawerItem("🌿   Natural feed: OFF", v -> toggleNatural(), false);
        updateNaturalItem();
        naturalShortsItem = drawerItem("🌿   Natural feed · Hide Shorts: OFF", v -> toggleNaturalShorts(), false);
        updateNaturalShortsItem();
        natItems.clear();
        for (final String[] m : NAT) natItems.put(m[0], drawerItem("🌿   Natural · " + m[1] + ": OFF", v -> toggleNat(m[0], m[2]), false));
        natMuteItem = drawerItem("🌿   Natural · Mute words", v -> showMuteDialog(), false);
        natSchedItem = drawerItem("🌿   Natural · Schedule: OFF", v -> showSchedDialog(), false);
        natLimitItem = drawerItem("🌿   Natural · Daily limit: OFF", v -> showNatLimitDialog(), false);
        natAllowItem = drawerItem("🌿   Natural · Allowlist: OFF", v -> showAllowDialog(), false);
        natTopicItem = drawerItem("🌿   Natural · Topic chips: none", v -> showTopicsDialog(), false);
        natPinItem = drawerItem("🌿   Natural · PIN lock: OFF", v -> toggleNatPin(), false);
        updateNatItems();
        shortsItem = drawerItem("🎞   Hide Shorts / Reels: OFF", v -> toggleShorts(), false);
        updateShortsItem();
        modeItems.clear();
        for (final String[] m : MODES) modeItems.put(m[0], drawerItem(m[1] + ": OFF", v -> toggleMode(m[0], m[2]), false));
        updateModeItems();
        adItem = drawerItem("🛡   Ad block: ON", v -> toggleAdBlock(), false);
        updateAdItem();
        bgAudioItem = drawerItem("🎧   Background audio", v -> toggleBgAudio(), false);
        floatItem = drawerItem("🪟   Floating window", v -> toggleFloat(), false);
        updateAudioFloatItems();
        sleepItem = drawerItem("⏲   Sleep timer", v -> pickSleep(), false);
        updateSleepItem();
        focusItem = drawerItem("🎯   Focus mode", v -> toggleFocus(), false);
        updateFocusItem();
        drawerItem("📘   Facebook mode", v -> enterFacebook(), true);
        drawerItem("📲   Home shortcut: YouTube", v -> Shortcuts.pin(this, false), true);
        drawerItem("📲   Home shortcut: Facebook", v -> Shortcuts.pin(this, true), true);
        drawerItem("📲   Home shortcut: Telegram", v -> Shortcuts.pinWeb(this, false), true);
        drawerItem("📲   Home shortcut: WhatsApp", v -> Shortcuts.pinWeb(this, true), true);
        drawerItem("🧒   Kids mode", v -> enterKids(), true);
        battItem = drawerItem("🔋   Background play fix", v -> {
            if (batteryFree()) Toast.makeText(this, "Already allowed to run in the background", Toast.LENGTH_SHORT).show();
            else BatteryGuide.request(this);
        }, true);
        drawerDivider();
        drawerItem("🔞   Adult block", v -> startActivity(new Intent(this, AdultBlockActivity.class)), true);
        drawerItem("📞   Alap", v -> startActivity(new Intent(this, AlapActivity.class)), true);   // Alap web calling + all phone contacts
        drawerItem("🖥   Server", v -> startActivity(new Intent(this, com.rajibtutorial.ytpremium.chat.ServerActivity.class)), true);   // group chat server (built-in / LAN / remote)
        drawerItem("🧬   App Clone", v -> openAppClone(), true);   // separate Ras Clone APK
        updItem = drawerItem("⟳   Apps update", v -> checkUpdate(true), true);
        drawerItem("⚙   Settings", v -> startActivity(new Intent(this, SettingsActivity.class)), true);

    }

    /** opens the Ras Clone app; if it is not installed yet, downloads its APK in the browser */
    private void openAppClone() {
        Intent i = getPackageManager().getLaunchIntentForPackage("com.rajibtutorial.rasclone");
        if (i == null) {
            Toast.makeText(this, "Ras Clone ডাউনলোড হচ্ছে — নামলে ইনস্টল করুন", Toast.LENGTH_LONG).show();
            i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                    "https://github.com/raseledutools/rajib-tutorial-web/releases/download/clone-latest/RasClone.apk"));
            i.setPackage(browserPackage());
        }
        try { startActivity(i); }
        catch (Exception e) { Toast.makeText(this, "খোলা গেল না", Toast.LENGTH_SHORT).show(); }
    }

    /** the default browser, so a github.com link never lands back inside this app */
    private String browserPackage() {
        android.content.pm.ResolveInfo r = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("http://example.com")), 0);
        return r == null || "android".equals(r.activityInfo.packageName) ? null : r.activityInfo.packageName;
    }

    private void rebuildDrawer() {
        if (panel == null) return;
        while (panel.getChildCount() > headerCount) panel.removeViewAt(headerCount);
        populateDrawer();
    }

    // ── Kids profile ────────────────────────────────────────────────────────────
    private void enterKids() {
        if (!PinLock.has(this)) {
            Toast.makeText(this, "আগে একটা parent PIN সেট করুন", Toast.LENGTH_LONG).show();
            PinLock.askNew(this, this::enterKids);
            return;
        }
        new AlertDialog.Builder(this).setTitle("Kids mode চালু করবেন?")
            .setMessage("সব Adult block স্তর চালু, Shorts ও Explore বন্ধ, YouTube Restricted Mode, কম daily limit (" + Kids.limit(this) + " মিনিট)। Settings খুলতে parent PIN লাগবে।")
            .setPositiveButton("Turn on", (d, w) -> setKids(true))
            .setNegativeButton("Cancel", null).show();
    }

    private void exitKids() { PinLock.ask(this, () -> setKids(false)); }

    private void setKids(boolean on) {
        Kids.set(this, on);
        rebuildDrawer();
        closeDrawer();
        web.evaluateJavascript(filterJs(), null);
        web.loadUrl(on ? Kids.homeUrl(this) : HOME);
        Toast.makeText(this, on ? "Kids mode ON" : "Kids mode OFF", Toast.LENGTH_LONG).show();
    }

    private boolean kidsSearchBlocked(final WebView v, String url) {
        if (url == null || !Kids.on(this) || Kids.searchOn(this)) return false;
        try {
            Uri u = Uri.parse(url);
            String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            if (!(h.equals("youtube.com") || h.endsWith(".youtube.com"))) return false;
            String path = u.getPath() == null ? "" : u.getPath();
            if (!(path.startsWith("/results") || path.startsWith("/hashtag/"))) return false;
        } catch (Exception e) {
            return false;
        }
        final String html = AdultGuard.simpleHtml("🔒", "Kids mode: search is off", "বাবা-মাকে বলুন সার্চ চালু করে দিতে।");
        v.post(() -> { v.stopLoading(); v.loadDataWithBaseURL(null, html, "text/html", "utf-8", null); });
        return true;
    }

    private void openDrawer() {
        if (drawer == null || drawer.getVisibility() == View.VISIBLE) return;
        updateAdultItem();
        updatePlayerItem();
        updateAdItem();
        updateAudioFloatItems();
        refreshHead();
        updateSleepItem();
        updateFocusItem();
        if (battItem != null) Ui.state(battItem, batteryFree() ? "🔋   Background play: OK" : "🔋   Background play fix: tap to allow");
        panelScroll.setTranslationX(-dp(300));
        drawer.setVisibility(View.VISIBLE);
        panelScroll.scrollTo(0, 0);
        panelScroll.animate().translationX(0).setDuration(180).start();
    }

    // ── sleep timer + guard loop (watch time, daily limit, prayer reminder) ─────────────────────────
    private long lastGuard;
    private final Runnable guardLoop = new Runnable() {
        @Override public void run() {
            guardTick();
            ui.postDelayed(this, 10000);
        }
    };

    private void startGuard() {
        Guardian.Daily.schedule(getApplicationContext());
        ui.removeCallbacks(guardLoop);
        ui.removeCallbacks(bgWebWatch);
        ui.postDelayed(guardLoop, 10000);
    }

    private void guardTick() {
        long now = android.os.SystemClock.elapsedRealtime();
        final long sec = lastGuard == 0 ? 0 : Math.min(30000, now - lastGuard) / 1000;
        lastGuard = now;
        if (NativePlayer.isPlaying()) { handleGuard(true, sec); return; }
        if (web == null) { handleGuard(false, sec); return; }
        try {
            web.evaluateJavascript("(function(){var v=document.querySelector('video');return !!(v&&!v.paused&&!v.ended)})()",
                val -> handleGuard("true".equals(val), sec));
        } catch (Exception e) { handleGuard(false, sec); }
    }

    private void handleGuard(boolean playing, long sec) {
        String act = Guardian.tick(this, playing, sec);
        if (act == null) return;
        pauseForLeave();
        String msg = act.equals("SLEEP") ? "ঘুমের টাইমার শেষ, ভিডিও বন্ধ"
            : act.equals("LIMIT") ? "আজকের watch limit শেষ, ভিডিও বন্ধ"
            : act.substring(act.indexOf(':') + 1) + " নামাযের সময়, ভিডিও বন্ধ";
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private void updateSleepItem() {
        if (sleepItem == null) return;
        long left = getSharedPreferences("ytp", MODE_PRIVATE).getLong("sleepEnd", 0) - System.currentTimeMillis();
        Ui.state(sleepItem, left > 0 ? "⏲   Sleep timer: " + ((left + 59999) / 60000) + " min left" : "⏲   Sleep timer: OFF");
    }

    private void pickSleep() {
        final int[] mins = {0, 15, 30, 45, 60, 90};
        String[] names = {"Off", "15 minutes", "30 minutes", "45 minutes", "1 hour", "1.5 hours"};
        new AlertDialog.Builder(this).setTitle("Sleep timer — stop the video after")
            .setItems(names, (d, w) -> {
                getSharedPreferences("ytp", MODE_PRIVATE).edit().putLong("sleepEnd", mins[w] == 0 ? 0 : System.currentTimeMillis() + mins[w] * 60000L).apply();
                updateSleepItem();
                Toast.makeText(this, mins[w] == 0 ? "Sleep timer off" : "Video will stop in " + names[w], Toast.LENGTH_SHORT).show();
            }).setNegativeButton("Cancel", null).show();
    }

    private float dgx, dgy;
    private boolean dgClaim;

    /** with the sidebar open, a left swipe anywhere drags it shut (follows the finger) */
    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (drawer != null && panelScroll != null && drawer.getVisibility() == View.VISIBLE) {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                dgx = ev.getRawX();
                dgy = ev.getRawY();
                dgClaim = false;
            } else if (a == MotionEvent.ACTION_MOVE) {
                float dx = ev.getRawX() - dgx, dy = Math.abs(ev.getRawY() - dgy);
                if (!dgClaim && dx < -dp(36) && -dx > dy * 3f) {
                    dgClaim = true;
                    MotionEvent c = MotionEvent.obtain(ev);
                    c.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(c);
                    c.recycle();
                }
                if (dgClaim) { panelScroll.setTranslationX(Math.min(0f, dx)); return true; }
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (dgClaim) {
                    dgClaim = false;
                    if (ev.getRawX() - dgx < -dp(90)) closeDrawer();
                    else panelScroll.animate().translationX(0).setDuration(120).start();
                    return true;
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void closeDrawer() {
        if (drawer == null || drawer.getVisibility() != View.VISIBLE) return;
        panelScroll.animate().translationX(-dp(300)).setDuration(150).withEndAction(() -> drawer.setVisibility(View.GONE)).start();
    }

    // ── updates ─────────────────────────────────────────────────────────────

    private void checkUpdate(final boolean manual) {
        new Thread(() -> {
            try {
                final Updater.Latest l = Updater.latest();
                final int mine = Updater.installedCode(this);
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    if (updItem != null) updItem.setText(l.code > mine ? "⟳   Apps update  •  new 1." + l.code : "⟳   Apps update");
                    if (l.code > mine) {
                        if (manual || !updateShown) { updateShown = true; showUpdateDialog(l.versionName(), l.url, l.changelog); }
                    } else if (manual) {
                        Toast.makeText(this, "Up to date (1." + mine + ")", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                if (manual) runOnUiThread(() -> Toast.makeText(this, "Update check failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void showUpdateDialog(final String ver, final String url, String changelog) {
        String msg = "YouTube Premium Test " + ver + " is ready.";
        if (changelog != null && !changelog.isEmpty()) msg += "\n\nWhat's new:\n" + changelog;
        new AlertDialog.Builder(this)
            .setTitle("Update available")
            .setMessage(msg)
            .setPositiveButton("Update now", (d, w) -> startUpdate(url, ver))
            .setNegativeButton("Later", null)
            .show();
    }

    private void startUpdate(String url, final String ver) {
        if (dlDialog != null && dlDialog.isShowing()) return;
        dlDialog = new AlertDialog.Builder(this).setTitle("Updating to " + ver).setMessage("Downloading… 0%").setCancelable(false).create();
        dlDialog.show();
        Updater.download(this, url, new Updater.DlListener() {
            @Override public void onProgress(int p) { if (dlDialog != null) dlDialog.setMessage("Downloading… " + p + "%"); }
            @Override public void onReady(File apk) {
                if (dlDialog != null) dlDialog.dismiss();
                if (!Updater.install(MainActivity.this, apk)) {
                    Toast.makeText(MainActivity.this, "Allow “Install unknown apps” for this app, then open ☰ → Apps update again", Toast.LENGTH_LONG).show();
                }
            }
            @Override public void onError(String why) {
                if (dlDialog != null) dlDialog.dismiss();
                Toast.makeText(MainActivity.this, "Update failed: " + why, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void handleIntent(Intent in) {
        if (in == null) return;
        if (Intent.ACTION_SEND.equals(in.getAction())) {            // Share -> "YouTube Premium Test"
            String t = in.getStringExtra(Intent.EXTRA_TEXT);
            if (t != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("https://(?:www\\.|m\\.)?(?:youtube\\.com|youtu\\.be)/\\S+").matcher(t);
                if (m.find()) web.loadUrl(m.group());
            }
        }
        if (in.getBooleanExtra("checkUpdate", false)) { in.removeExtra("checkUpdate"); checkUpdate(true); }
        String apk = in.getStringExtra(Notifs.EXTRA_APK_URL);
        if (apk != null && apk.startsWith("https://")) {
            String v = in.getStringExtra(Notifs.EXTRA_VERSION);
            in.removeExtra(Notifs.EXTRA_APK_URL);
            startUpdate(apk, v == null ? "" : v);
        }
    }

    @Override protected void onNewIntent(Intent in) {
        super.onNewIntent(in);
        setIntent(in);
        honorOpenExtra(in);
        showGateway(in);
        Uri d = in == null ? null : in.getData();
        if (d != null && "https".equals(d.getScheme()) && d.getHost() != null
            && (d.getHost().endsWith("youtube.com") || d.getHost().equals("youtu.be"))) {
            String sq = d.getPath() != null && d.getPath().startsWith("/results") ? d.getQueryParameter("search_query") : null;
            if (sq != null && !sq.trim().isEmpty() && feedEnabled()) feed.showSearch(sq.trim());     // native search results
            else { if (feed != null) feed.hide(); web.loadUrl(d.toString()); }
        }
        handleIntent(in);
    }

    // ── lifecycle ───────────────────────────────────────────────────────────

    private void setBg(boolean on) {
        if (web != null) web.evaluateJavascript("window.__ytpBg=" + on, null);
    }

    @Override protected void onResume() {
        refreshYouTab();
        if (fbModeOn()) { if (!FacebookActivity.ALIVE && System.currentTimeMillis() - fbStartedAt > 3000) openFacebook(); }
        else if (needYtLoad && web != null) {                  // back from Facebook mode: YouTube was never loaded yet
            needYtLoad = false;
            if (feedEnabled()) { feed.showHome(); hideSkeleton(); } else web.loadUrl(HOME);
        }
        if (drawer != null && Kids.on(this) != drawerKids) {
            Kids.applyRestricted(Kids.on(this));
            rebuildDrawer();
            if (web != null) { web.evaluateJavascript(filterJs(), null); web.loadUrl(HOME); }
        }
        super.onResume();
        stopped = false;
        leaving = false;
        SettingsActivity.apply(this);          // Settings may have changed Ad block / quality limit
        updateAdItem();
        updatePlayerItem();
        setBg(false);
        NativePlayer.leftApp(this, false);
        web.onResume();
        web.resumeTimers();
        KeepAliveService.start(this);
        FloatingWindow.hide();
        if (NativePlayer.expandRequested) {
            NativePlayer.expandRequested = false;
            if (NativePlayer.active()) { if (resumeToWeb) returnToWeb(); else expand(); }
        } else if (NativePlayer.active()) {
            if (resumeToWeb) returnToWeb(); else showMini();
        }
    }

    @Override protected void onPause() {
        super.onPause();
        setBg(true);                 // fallback: a pause YouTube does by itself while hidden is undone
        web.onResume();              // keep the page "running" while the screen is off / another app is on top
        web.resumeTimers();
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        PlayLog.add("Home pressed (bgAudio=" + bgAudioOn() + ", floating=" + floatOn() + ", native=" + NativePlayer.active() + ")");
        leaving = true;              // Home / recents (not the power button): show the floating window
    }

    @Override protected void onStop() {
        super.onStop();
        stopped = true;
        if (!bgAudioOn() && !floatOn() && !isChangingConfigurations() && (leaving || screenOff())) { pauseForLeave(); return; }
        setBg(true);
        web.onResume();
        web.resumeTimers();
        PlayLog.add("onStop leaving=" + leaving + " native=" + NativePlayer.active() + " webPlaying=" + webActive());
        if (NativePlayer.active()) {
            // the sound comes from the native player: the page must not make (or fight over) any sound of its own
            web.evaluateJavascript("(function(){window.__ytpUserPause=true;var v=document.querySelector('video');if(v&&!v.paused)v.pause();})()", null);
            if (leaving) {
                showFloat();
                if (!KeepAliveService.running) KeepAliveService.start(this);
                if (FloatingWindow.showing()) NativePlayer.markLeft(true); else NativePlayer.leftApp(this, true);     // no floating window: sound only
            }
        } else if (webActive()) {
            handoff(false, true);    // audio (and the floating window after Home) now comes from the native player
        }
        ui.removeCallbacks(bgWebWatch);
        ui.postDelayed(bgWebWatch, 3000);
    }

    /** the app is in the background and the sound comes from the web page: if YouTube paused it by itself, play again (a pause by the user is kept) */
    private final Runnable bgWebWatch = new Runnable() {
        @Override public void run() {
            if (!stopped) return;                                         // back on screen
            if ((bgAudioOn() || floatOn()) && !NativePlayer.active() && web != null) {
                try {
                    web.evaluateJavascript("(function(){var v=document.querySelector('video');if(v&&v.paused&&!v.ended&&v.currentTime>0&&!window.__ytpUserPause){var p=v.play();if(p&&p.catch)p.catch(function(){});return 'resumed';}return '';})()",
                        val -> { if (val != null && val.contains("resumed")) PlayLog.add("web player was paused by the page: resumed"); });
                } catch (Exception ignored) { }
            }
            ui.postDelayed(this, 3000);
        }
    };

    @Override public void onBackPressed() {
        if (drawer != null && drawer.getVisibility() == View.VISIBLE) closeDrawer();
        else if (customView != null) chrome.onHideCustomView();
        else if (feed != null && feed.isShown()) { if (!feed.onBack()) moveTaskToBack(true); }
        else if (onWatchPage() && webActive()) minimize();
        else if (web.canGoBack()) web.goBack();
        else moveTaskToBack(true);   // keep playing in the background instead of killing the video
    }

    @Override protected void onDestroy() {
        ui.removeCallbacks(guardLoop);
        ALIVE = false;
        ui.removeCallbacks(miniTick);
        if (!NativePlayer.active()) { FloatingWindow.hide(); KeepAliveService.stop(this); }
        else hideMini();
        if (dlDialog != null && dlDialog.isShowing()) dlDialog.dismiss();
        web.stopLoading();
        web.destroy();
        super.onDestroy();
    }
}
