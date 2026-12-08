package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import top.niunaijun.blackbox.BlackBoxCore;

/**
 * Login page shown for a clone (Google / OAuth). When the page redirects back to the app
 * (custom scheme or an app link the clone can handle), the redirect is delivered to the clone.
 */
public class WebLoginActivity extends Activity {
    private WebView web;
    private int userId;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        userId = getIntent().getIntExtra("rc_user", 0);
        String url = getIntent().getStringExtra("rc_url");
        if (url == null) {
            finish();
            return;
        }

        web = new WebView(this);
        setContentView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        WebSettings st = web.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setSupportMultipleWindows(false);
        // Google refuses sign-in in an embedded WebView (the "wv" marker); present as normal Chrome.
        st.setUserAgentString(WebSettings.getDefaultUserAgent(this)
                .replace("; wv", "")
                .replaceAll(" Version/\\d+\\.\\d+", ""));
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return handle(req.getUrl());
            }
        });
        web.loadUrl(url);
    }

    private boolean handle(Uri uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme();
        try {
            if (!scheme.equals("http") && !scheme.equals("https")) {
                Intent i = scheme.equals("intent")
                        ? Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                        : new Intent(Intent.ACTION_VIEW, uri);
                return deliver(i);
            }
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
            String u = uri.toString().toLowerCase();
            boolean google = host.endsWith("google.com") || host.endsWith("gstatic.com");
            if (!google && (u.contains("callback") || u.contains("code=") || u.contains("token="))) {
                Intent i = new Intent(Intent.ACTION_VIEW, uri);
                ResolveInfo ri = BlackBoxCore.getBPackageManager().resolveActivity(i, 0, null, userId);
                if (ri != null) return deliver(i);
            }
        } catch (Throwable t) {
            Log.e("RasClone", "web login redirect failed", t);
        }
        return false;
    }

    private boolean deliver(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        BlackBoxCore.get().startActivity(i, userId);
        finish();
        return true;
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
