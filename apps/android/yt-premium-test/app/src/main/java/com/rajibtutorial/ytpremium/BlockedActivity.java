package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** Shows the Bangla block page (also used as a preview from the Adult block screen). */
public class BlockedActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().setStatusBarColor(Ui.BG); getWindow().setNavigationBarColor(Ui.BG); } catch (Exception ignored) { }
        WebView w = new WebView(this);
        w.setBackgroundColor(Color.parseColor("#0F0F0F"));
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, android.webkit.WebResourceRequest r) { finish(); return true; }
        });
        setContentView(w);
        w.loadDataWithBaseURL(null, AdultGuard.blockHtml(AdultGuard.byId(getIntent().getStringExtra("layer"))), "text/html", "utf-8", null);
    }
}
