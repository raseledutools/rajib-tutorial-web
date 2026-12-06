package com.rajibtutorial.ytpremium;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.ContactsContract;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Alap (web.alaap.gov.bd) inside the app.
 *  - loads the Alap web client in a WebView that looks like Chrome (Alap refuses other browsers)
 *  - injects assets/alap.js on every page load: an "All Contacts" panel with a call button per contact
 *  - the panel reads the phone's own contacts through the AlapBridge JavaScript interface
 *    (only answers while the page shown is web.alaap.gov.bd)
 *  - grants the microphone to the page so voice calls work
 */
public class AlapActivity extends Activity {

    private static final String HOME = "https://web.alaap.gov.bd/";
    private static final String HOST = "web.alaap.gov.bd";
    private static final int REQ_PERMS = 41;

    private WebView web;
    private PermissionRequest pendingWebPerm;
    private volatile String currentUrl = "";

    @Override
    protected void onCreate(android.os.Bundle b) {
        super.onCreate(b);

        FrameLayout root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        // Alap says "Browser Not Supported" unless the user agent is Chrome or Firefox
        String ua = s.getUserAgentString();
        if (ua != null) {
            s.setUserAgentString(ua.replace("; wv", "").replaceAll("Version/\\d+\\.\\d+\\s*", ""));
        }
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.addJavascriptInterface(new Bridge(), "AlapBridge");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }

            @Override
            public void onPageStarted(WebView v, String url, Bitmap icon) {
                currentUrl = url == null ? "" : url;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                currentUrl = url == null ? "" : url;
                if (isAlapUrl(currentUrl)) injectPanel();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest req) {
                runOnUiThread(() -> handleWebPermission(req));
            }
        });

        askRuntimePermissions();
        web.loadUrl(HOME);
    }

    // ── permissions ─────────────────────────────────────────────────────────

    private boolean has(String p) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    private void askRuntimePermissions() {
        if (Build.VERSION.SDK_INT < 23) return;
        List<String> need = new ArrayList<>();
        if (!has(Manifest.permission.RECORD_AUDIO)) need.add(Manifest.permission.RECORD_AUDIO);
        if (!has(Manifest.permission.READ_CONTACTS)) need.add(Manifest.permission.READ_CONTACTS);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    /** the page asks for the microphone (voice call) */
    private void handleWebPermission(PermissionRequest req) {
        if (!isAlapUrl(currentUrl)) { req.deny(); return; }
        List<String> ok = new ArrayList<>();
        for (String r : req.getResources()) {
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) ok.add(r);
        }
        if (ok.isEmpty()) { req.deny(); return; }
        if (has(Manifest.permission.RECORD_AUDIO)) {
            req.grant(ok.toArray(new String[0]));
        } else {
            pendingWebPerm = req;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_PERMS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code != REQ_PERMS) return;
        if (pendingWebPerm != null) {
            PermissionRequest r = pendingWebPerm;
            pendingWebPerm = null;
            if (has(Manifest.permission.RECORD_AUDIO)) r.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
            else r.deny();
        }
        if (has(Manifest.permission.READ_CONTACTS)) {
            web.evaluateJavascript("try{window.__alapxRefresh&&window.__alapxRefresh()}catch(e){}", null);
        }
    }

    // ── script injection ────────────────────────────────────────────────────

    private boolean isAlapUrl(String url) {
        if (url == null) return false;
        try { return HOST.equals(Uri.parse(url).getHost()); } catch (Exception e) { return false; }
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private void injectPanel() {
        String code = readAsset("alap.js");
        if (code.isEmpty()) return;
        String js = "(function(){if(window.__alapxInjected)return;window.__alapxInjected=true;\n" + code + "\n})();";
        web.evaluateJavascript(js, null);
    }

    // ── JavaScript bridge (phone contacts) ──────────────────────────────────

    private class Bridge {
        @JavascriptInterface
        public String getContacts() {
            JSONArray out = new JSONArray();
            if (!isAlapUrl(currentUrl) || !has(Manifest.permission.READ_CONTACTS)) return out.toString();
            Cursor c = null;
            try {
                c = getContentResolver().query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{
                                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                                ContactsContract.CommonDataKinds.Phone.NUMBER},
                        null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC");
                if (c != null) {
                    while (c.moveToNext()) {
                        String num = c.getString(1);
                        if (num == null || num.trim().isEmpty()) continue;
                        JSONObject o = new JSONObject();
                        o.put("name", c.getString(0) == null ? "" : c.getString(0));
                        o.put("number", num);
                        out.put(o);
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
            }
            return out.toString();
        }

        @JavascriptInterface
        public void toast(final String msg) {
            if (!isAlapUrl(currentUrl)) return;
            runOnUiThread(() -> Toast.makeText(AlapActivity.this, msg, Toast.LENGTH_SHORT).show());
        }
    }

    // ── lifecycle ───────────────────────────────────────────────────────────

    @Override
    public void onBackPressed() {
        finish();
    }

    @Override
    protected void onDestroy() {
        web.removeJavascriptInterface("AlapBridge");
        web.destroy();
        super.onDestroy();
    }
}
