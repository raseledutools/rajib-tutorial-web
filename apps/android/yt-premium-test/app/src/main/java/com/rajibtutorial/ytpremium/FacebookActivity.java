package com.rajibtutorial.ytpremium;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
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

import java.util.Locale;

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
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));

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

        web.setWebViewClient(new WebViewClient() {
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
        lp.setMargins(Ui.dp(this, 12), 0, 0, Ui.dp(this, 14));
        root.addView(yt, lp);

        if (b != null) web.restoreState(b);
        else {
            Uri d = getIntent() == null ? null : getIntent().getData();
            web.loadUrl(d != null && isFacebookHost(d.getHost()) ? d.toString() : HOME);
        }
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
    @Override protected void onPause() { if (web != null) web.onPause(); super.onPause(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }

    @Override
    protected void onDestroy() {
        ALIVE = false;
        if (web != null) { web.stopLoading(); root.removeView(web); web.destroy(); web = null; }
        super.onDestroy();
    }
}
