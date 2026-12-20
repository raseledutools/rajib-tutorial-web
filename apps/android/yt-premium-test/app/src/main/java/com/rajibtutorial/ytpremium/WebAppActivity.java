package com.rajibtutorial.ytpremium;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Opens a web version of a messaging app (Telegram Web, WhatsApp Web) full screen.
 * Extras: "url", "title", "desktop" (true = desktop browser identity, needed by WhatsApp Web), "hosts" (comma list of host suffixes that stay inside the app).
 * Login lives in the WebView cookies / storage, so it is kept between launches. No push notifications: a WebView cannot receive them.
 */
public class WebAppActivity extends Activity {
    private static final int REQ_FILE = 7801, REQ_PERM = 7802;
    private static final String DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    private FrameLayout root;
    private WebView web;
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;
    private WebChromeClient chrome;
    private ValueCallback<Uri[]> chooser;
    private PermissionRequest pendingPerm;
    private String[] hosts = new String[0];
    private boolean phoneView;
    private static final String VP_JS = "(function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m);}"
        + "m.content='width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no';})()";

    private void forcePhoneView() {
        if (!phoneView || web == null) return;
        web.evaluateJavascript(VP_JS, null);
        web.postDelayed(() -> { if (web != null) web.evaluateJavascript(VP_JS, null); }, 1500);
        web.postDelayed(() -> { if (web != null) web.evaluateJavascript(VP_JS, null); }, 4000);
    }

    @SuppressLint({"SetJavaScriptEnabled"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Kids.on(this)) {
            Toast.makeText(this, "Kids mode is ON — this is not available", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Intent in = getIntent();
        String url = in == null ? null : in.getStringExtra("url");
        if (url == null) { finish(); return; }
        final boolean desktop = in.getBooleanExtra("desktop", false);
        String h = in.getStringExtra("hosts");
        if (h != null && !h.isEmpty()) hosts = h.toLowerCase(Locale.ROOT).split(",");
        String title = in.getStringExtra("title");
        if (title != null) setTitle(title);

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
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setAllowFileAccess(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        phoneView = desktop;
        if (desktop) {                                          // WhatsApp Web refuses phone browsers: look like a desktop Chrome and show the wide page
            s.setUserAgentString(DESKTOP_UA);
            s.setUseWideViewPort(false);                        // page width = phone width, so the site switches to its own phone-style layout
            s.setLoadWithOverviewMode(false);
            s.setSupportZoom(false);
        } else {
            s.setUserAgentString(WebSettings.getDefaultUserAgent(this).replace("; wv", "").replaceAll("\\s+Version/[0-9.]+", ""));
            s.setSupportZoom(false);
        }
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String sc = u.getScheme();
                if (sc == null || !(sc.equals("https") || sc.equals("http"))) return true;
                if (inApp(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }   // other sites open in the browser
                return true;
            }

            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) { forcePhoneView(); }

            @Override
            public void onPageFinished(WebView v, String url) { CookieManager.getInstance().flush(); forcePhoneView(); }
        });

        chrome = new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest req) {          // microphone / camera for voice messages, calls, photos
                runOnUiThread(() -> handlePerm(req));
            }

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

        if (b != null) web.restoreState(b);
        else web.loadUrl(url);
        if (desktop && b == null)
            Toast.makeText(this, "QR / phone number diye login: onno phone er WhatsApp > Linked devices", Toast.LENGTH_LONG).show();
    }

    private boolean inApp(String host) {
        String h = host == null ? "" : host.toLowerCase(Locale.ROOT);
        for (String x : hosts) {
            x = x.trim();
            if (!x.isEmpty() && (h.equals(x) || h.endsWith("." + x))) return true;
        }
        return false;
    }

    private void handlePerm(PermissionRequest req) {
        ArrayList<String> need = new ArrayList<>();
        for (String r : req.getResources()) {
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r) && !has(android.Manifest.permission.RECORD_AUDIO)) need.add(android.Manifest.permission.RECORD_AUDIO);
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r) && !has(android.Manifest.permission.CAMERA)) need.add(android.Manifest.permission.CAMERA);
        }
        if (need.isEmpty() || Build.VERSION.SDK_INT < 23) { req.grant(req.getResources()); return; }
        if (pendingPerm != null) pendingPerm.deny();
        pendingPerm = req;
        requestPermissions(need.toArray(new String[0]), REQ_PERM);
    }

    private boolean has(String p) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code != REQ_PERM || pendingPerm == null) return;
        PermissionRequest r = pendingPerm;
        pendingPerm = null;
        boolean ok = true;
        for (int g : res) if (g != PackageManager.PERMISSION_GRANTED) ok = false;
        if (ok) r.grant(r.getResources()); else r.deny();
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
        super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); if (web != null) web.saveState(out); }
    @Override protected void onPause() { if (web != null) web.onPause(); CookieManager.getInstance().flush(); super.onPause(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }

    @Override
    protected void onDestroy() {
        if (web != null) {
            if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
            web.stopLoading();
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
