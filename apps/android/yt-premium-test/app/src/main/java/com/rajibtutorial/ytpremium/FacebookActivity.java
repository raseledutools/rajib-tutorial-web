package com.rajibtutorial.ytpremium;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.widget.LinearLayout;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Facebook mode: the whole app becomes Facebook (m.facebook.com in a full-screen WebView).
 * The small "YouTube" button switches back; the choice is remembered ("fbMode" in the "ytp" preferences).
 */
public class FacebookActivity extends Activity {
    static volatile boolean ALIVE;
    private static final String HOME = "https://m.facebook.com/";
    private static final int REQ_FILE = 7701;

    private FrameLayout root;
    private WebView web;
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;
    private ValueCallback<Uri[]> chooser;
    private WebChromeClient chrome;
    private SwipeRefreshLayout swipe;
    private TextView[] tabs;
    private volatile boolean atTop = true;
    private String filterJs;
    private SharedPreferences sp;

    private static final String[] TAB_URL = {
        "https://m.facebook.com/", "https://m.facebook.com/friends/", "https://m.facebook.com/watch/",
        "https://m.facebook.com/notifications/", "https://m.facebook.com/bookmarks/"
    };
    private static final String[] TAB_LABEL = {"🏠\nHome", "👥\nFriends", "🎬\nWatch", "🔔\nAlerts", "☰\nMenu"};
    // setting key, label, default
    private static final String[][] OPTS = {
        {"fbHideAds", "Hide Sponsored posts", "1"},
        {"fbHideReels", "Hide Reels", "1"},
        {"fbHideStories", "Hide Stories", "1"},
        {"fbHideSuggested", "Hide \"Suggested for you\" / \"People you may know\"", "1"},
        {"fbSaver", "Autoplay off & data saver", "0"}
    };

    private class Bridge {
        @JavascriptInterface public void atTop(boolean v) { atTop = v; }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Kids.on(this)) {                                   // Kids mode keeps the app on the filtered YouTube
            getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("fbMode", false).apply();
            Toast.makeText(this, "Kids mode is ON — Facebook mode is not available", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        ALIVE = true;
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
        sp = getSharedPreferences("ytp", MODE_PRIVATE);
        filterJs = readAsset("fb-filter.js");

        LinearLayout col = new LinearLayout(this);              // [ pull-to-refresh + web ] over [ tab bar ]
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        swipe = new SwipeRefreshLayout(this);
        swipe.addView(web, new ViewGroup.LayoutParams(-1, -1));
        swipe.setOnRefreshListener(() -> web.reload());
        swipe.setOnChildScrollUpCallback((parent, child) -> !atTop || web.getScrollY() > 0);
        col.addView(swipe, new LinearLayout.LayoutParams(-1, 0, 1f));
        col.addView(buildTabBar(), new LinearLayout.LayoutParams(-1, Ui.dp(this, 54)));

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setSupportZoom(false);
        s.setUserAgentString(WebSettings.getDefaultUserAgent(this).replace("; wv", "").replaceAll("\\s+Version/[0-9.]+", ""));
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.addJavascriptInterface(new Bridge(), "FbBridge");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
                atTop = true;
                injectFilter();
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                CookieManager.getInstance().flush();           // keep the Facebook login on disk (survives app update / process kill)
                swipe.setRefreshing(false);
                injectFilter();
                markTab(url);
            }

            @Override
            public void doUpdateVisitedHistory(WebView v, String url, boolean isReload) {
                atTop = true;
                markTab(url);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String sc = u.getScheme();
                if (sc == null || !(sc.equals("https") || sc.equals("http"))) return true;   // no intent: / market: jumps
                if (isFacebookHost(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }   // other sites open in the browser
                return true;
            }
        });

        chrome = new WebChromeClient() {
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

        TextView yt = new TextView(this);                      // back to YouTube
        yt.setText("▶ YouTube");
        yt.setTextColor(Color.WHITE);
        yt.setTextSize(13);
        yt.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        yt.setGravity(Gravity.CENTER);
        yt.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        yt.setBackground(Ui.round(this, 0xE6CC0000, 18));
        yt.setOnClickListener(v -> switchToYouTube());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, Ui.dp(this, 36), Gravity.BOTTOM | Gravity.START);
        lp.setMargins(Ui.dp(this, 12), 0, 0, Ui.dp(this, 54 + 14));   // sits above the tab bar
        root.addView(yt, lp);

        if (b != null) web.restoreState(b);
        else {
            Uri d = getIntent() == null ? null : getIntent().getData();
            String start = d != null && isFacebookHost(d.getHost()) ? d.toString() : HOME;
            Map<String, String> h = new HashMap<>();
            if (opt("fbSaver", "0")) h.put("Save-Data", "on");
            web.loadUrl(start, h);
        }
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    private boolean opt(String key, String def) { return sp.getBoolean(key, "1".equals(def)); }

    private void injectFilter() {
        if (web == null || filterJs == null || filterJs.isEmpty()) return;
        String cfg = "window.__ytpFbCfg={ads:" + opt("fbHideAds", "1") + ",reels:" + opt("fbHideReels", "1")
            + ",stories:" + opt("fbHideStories", "1") + ",suggested:" + opt("fbHideSuggested", "1")
            + ",saver:" + opt("fbSaver", "0") + "};";
        web.evaluateJavascript(cfg + filterJs, null);
    }

    private View buildTabBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Color.WHITE);
        bar.setElevation(Ui.dp(this, 6));
        tabs = new TextView[TAB_URL.length];
        for (int i = 0; i < TAB_URL.length; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(TAB_LABEL[i]);
            t.setTextSize(11);
            t.setGravity(Gravity.CENTER);
            t.setTextColor(0xFF65676B);
            t.setOnClickListener(v -> openTab(idx));
            tabs[i] = t;
            bar.addView(t, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        TextView gear = new TextView(this);                    // settings: the hide / data-saver switches
        gear.setText("⚙");
        gear.setTextSize(20);
        gear.setGravity(Gravity.CENTER);
        gear.setTextColor(0xFF65676B);
        gear.setOnClickListener(v -> showSettings());
        bar.addView(gear, new LinearLayout.LayoutParams(0, -1, 0.6f));
        markTabIndex(0);
        return bar;
    }

    private void openTab(int idx) {
        if (web == null) return;
        String cur = web.getUrl();
        if (cur != null && idx == tabIndexFor(cur)) {          // tapping the current tab: back to top, then refresh
            web.scrollTo(0, 0);
            web.evaluateJavascript("window.scrollTo(0,0)", null);
            if (atTop) web.reload();
            return;
        }
        markTabIndex(idx);
        Map<String, String> h = new HashMap<>();
        if (opt("fbSaver", "0")) h.put("Save-Data", "on");
        web.loadUrl(TAB_URL[idx], h);
    }

    private static int tabIndexFor(String url) {
        String p = Uri.parse(url).getPath();
        if (p == null || p.isEmpty() || p.equals("/") || p.startsWith("/home.php")) return 0;
        if (p.startsWith("/friends")) return 1;
        if (p.startsWith("/watch") || p.startsWith("/reel")) return 2;
        if (p.startsWith("/notifications")) return 3;
        if (p.startsWith("/bookmarks") || p.startsWith("/menu")) return 4;
        return -1;
    }

    private void markTab(String url) { if (url != null) markTabIndex(tabIndexFor(url)); }

    private void markTabIndex(int idx) {
        if (tabs == null) return;
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setTextColor(i == idx ? 0xFF1877F2 : 0xFF65676B);
            tabs[i].setTypeface(null, i == idx ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
    }

    private void showSettings() {
        final boolean[] on = new boolean[OPTS.length];
        String[] names = new String[OPTS.length];
        for (int i = 0; i < OPTS.length; i++) { on[i] = opt(OPTS[i][0], OPTS[i][2]); names[i] = OPTS[i][1]; }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setTitle("Facebook mode")
            .setMultiChoiceItems(names, on, (d, which, checked) -> on[which] = checked)
            .setPositiveButton("Apply", (d, w) -> {
                SharedPreferences.Editor e = sp.edit();
                for (int i = 0; i < OPTS.length; i++) e.putBoolean(OPTS[i][0], on[i]);
                e.apply();
                if (web != null) web.reload();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    static boolean isFacebookHost(String host) {
        String h = host == null ? "" : host.toLowerCase(Locale.ROOT);
        return h.equals("facebook.com") || h.endsWith(".facebook.com") || h.equals("fb.com") || h.endsWith(".fb.com")
            || h.equals("fb.me") || h.equals("m.me") || h.endsWith(".fbcdn.net") || h.endsWith(".fbsbx.com")
            || h.equals("messenger.com") || h.endsWith(".messenger.com") || h.endsWith(".facebook.net");
    }

    private void switchToYouTube() {
        getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("fbMode", false).apply();
        if (!MainActivity.ALIVE) startActivity(new Intent(this, MainActivity.class));
        finish();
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
        if (web != null && web.canGoBack()) { web.goBack(); return; }
        finishAffinity();                                      // Facebook mode stays the choice for the next launch
    }

    @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); if (web != null) web.saveState(out); }
    @Override protected void onPause() { if (web != null) web.onPause(); CookieManager.getInstance().flush(); super.onPause(); }
    @Override protected void onStop() { CookieManager.getInstance().flush(); super.onStop(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }

    @Override
    protected void onDestroy() {
        ALIVE = false;
        if (web != null) { web.stopLoading(); if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web); web.destroy(); web = null; }
        super.onDestroy();
    }
}
