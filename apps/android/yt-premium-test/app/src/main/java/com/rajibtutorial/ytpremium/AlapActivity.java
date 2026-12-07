package com.rajibtutorial.ytpremium;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.MotionEvent;
import android.view.InputDevice;
import android.view.ViewGroup.LayoutParams;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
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
import android.webkit.WebResourceResponse;
import android.media.AudioManager;
import java.io.ByteArrayInputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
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
    /** the site's viewport tag says device-width (= mobile layout); force a 1280px desktop layout */
    private static final String VIEWPORT_JS = "(function(){try{var h=document.head||document.documentElement;if(!h)return;var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';h.appendChild(m);}if(m.getAttribute('content')!=='width=1280')m.setAttribute('content','width=1280');}catch(e){}})();";
    private volatile boolean dialClicked = false;

    private WebView web;
    private PermissionRequest pendingWebPerm;
    private volatile String currentUrl = "";

    // ── native UI state ──
    private static final int[] AV_COLORS = {0xFF25D366, 0xFF128C7E, 0xFF34B7F1, 0xFFFF7043, 0xFFAB47BC,
            0xFF5C6BC0, 0xFFEC407A, 0xFF26A69A, 0xFF8D6E63, 0xFF7CB342};
    private static final int GREEN2 = 0xFF00A884;
    private int cBg, cTx, cSub, cLine, cBar, cHdr, cHdrTx;
    private FrameLayout root;
    private LinearLayout nativeLayer, contactsPane, dialerPane, callLayer;
    private TextView backChip, tabC, tabD, emptyView, dialDisplay, dialName;
    private View indC, indD;
    private EditText search;
    private ListView listView;
    private ContactAdapter adapter;
    private final List<Contact> all = new ArrayList<>();
    private final List<Object> shown = new ArrayList<>();
    private TextView callAvatar, callNameTv, callNumTv, callStatus, callTimer;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean pageReady = false, webShown = false, inCall = false;
    private String pendingNum = null;
    private final java.util.ArrayDeque<String> consoleLog = new java.util.ArrayDeque<>();
    private LinearLayout loginLayer;
    private EditText loginPhone, loginOtp;
    private TextView loginMsg, loginBtn;
    private int loginStep = 0;
    private boolean loginShown = false;
    private String loginNum = null;
    private long loginSentAt = 0;
    private long callStart;
    private boolean callActive = false;
    private long callDialAt = 0;
    private long connectSince = 0;
    private int idleCount = 0;

    private static class Contact {
        final String name, number;
        Contact(String n, String m) { name = n; number = m; }
    }

    @Override
    protected void onCreate(android.os.Bundle b) {
        super.onCreate(b);

        initColors();
        root = new FrameLayout(this);
        root.setBackgroundColor(cHdr);
        root.setFitsSystemWindows(true);
        web = new WebView(this);
        try {   // log WebSocket / Worker / WebRTC signalling from the very first script of the page
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)) {
                androidx.webkit.WebViewCompat.addDocumentStartJavaScript(web, readAsset("alap-hook.js"), java.util.Collections.singleton("https://web.alaap.gov.bd"));
            }
        } catch (Throwable ignored) { }
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildNativeLayer();
        buildCallLayer();
        buildBackChip();
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 21) getWindow().setStatusBarColor(cHdr);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        // the site shows "Browser Not Supported" for non-Chrome browsers: present the WebView as plain Chrome
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "").replace("Version/4.0 ", ""));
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
        // no forced dark theme: it hides text / icons on the Alap page
        if (Build.VERSION.SDK_INT >= 33) s.setAlgorithmicDarkeningAllowed(false);
        else if (Build.VERSION.SDK_INT >= 29) s.setForceDark(WebSettings.FORCE_DARK_OFF);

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

            /** billing API (call history) is blocked by CORS inside the WebView: fetch it natively, add the CORS header, keep a copy for the native Calls tab */
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                try {
                    Uri u = r.getUrl();
                    if (u != null && "billing.alaap.gov.bd".equals(u.getHost()) && "GET".equalsIgnoreCase(r.getMethod())) return proxyBilling(r);
                } catch (Exception ignored) { }
                return null;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                currentUrl = url == null ? "" : url;
                if (isAlapUrl(currentUrl)) {
                    v.evaluateJavascript(VIEWPORT_JS, null);
                    injectPanel();
                    pageReady = true;
                    if (pendingNum != null) { String n = pendingNum; pendingNum = null; dialInWeb(n); }
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(android.webkit.ConsoleMessage m) {
                android.webkit.ConsoleMessage.MessageLevel lv = m.messageLevel();
                if (lv == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                    String src = m.sourceId() == null ? "" : m.sourceId();
                    int sl = src.lastIndexOf('/');
                    synchronized (consoleLog) {
                        consoleLog.add(m.message() + " (" + (sl >= 0 ? src.substring(sl + 1) : src) + ":" + m.lineNumber() + ")");
                        while (consoleLog.size() > 30) consoleLog.removeFirst();
                    }
                }
                return true;
            }

            @Override
            public void onProgressChanged(WebView v, int p) {
                if (p >= 15 && isAlapUrl(v.getUrl())) v.evaluateJavascript(VIEWPORT_JS, null);
            }

            @Override
            public void onPermissionRequest(final PermissionRequest req) {
                runOnUiThread(() -> handleWebPermission(req));
            }
        });

        // the real desktop site always runs (hidden behind the native UI); the Java bridge talks to it
        mobileUa = s.getUserAgentString();
        s.setUserAgentString(DESKTOP_UA);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);

        askRuntimePermissions();
        loadContacts();
        web.loadUrl(HOME);
        ui.postDelayed(loginPoll, 2500);
        ui.postDelayed(webPoll, 5000);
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
            loadContacts();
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
        String custom = getSharedPreferences("ytp_alap_custom", MODE_PRIVATE).getString("js", "");
        if (!custom.trim().isEmpty()) {
            web.evaluateJavascript("(function(){try{\n" + custom + "\n}catch(e){console.error('custom js: '+e)}})();", null);
        }
    }

    private void showCustomJs() {
        final android.content.SharedPreferences sp = getSharedPreferences("ytp_alap_custom", MODE_PRIVATE);
        final EditText in = new EditText(this);
        in.setText(sp.getString("js", ""));
        in.setHint("// আপনার JavaScript (Alap পেজে চলবে, AlapBridge ব্যবহার করা যাবে)");
        in.setTypeface(Typeface.MONOSPACE);
        in.setTextSize(12);
        in.setGravity(Gravity.TOP);
        in.setMinLines(10);
        in.setHorizontallyScrolling(false);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(in);
        new AlertDialog.Builder(this).setTitle("🧩 Custom JS (Alap পেজ)").setView(sv)
            .setPositiveButton("Save & run", (d, w) -> {
                sp.edit().putString("js", in.getText().toString()).apply();
                injectCustomNow();
                Toast.makeText(this, "Saved — এখন চলছে", Toast.LENGTH_SHORT).show();
            })
            .setNeutralButton("Clear", (d, w) -> { sp.edit().remove("js").apply(); Toast.makeText(this, "মুছে ফেলা হয়েছে (reload এ কার্যকর)", Toast.LENGTH_SHORT).show(); })
            .setNegativeButton("Cancel", null).show();
    }

    private void injectCustomNow() {
        String custom = getSharedPreferences("ytp_alap_custom", MODE_PRIVATE).getString("js", "");
        if (custom.trim().isEmpty()) return;
        web.evaluateJavascript("(function(){try{\n" + custom + "\n}catch(e){console.error('custom js: '+e)}})();", null);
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
        public boolean isNative() { return true; }

        @JavascriptInterface
        public void dialClicked() { if (isAlapUrl(currentUrl)) dialClicked = true; }

        /** a real touch on the hidden page (trusted gesture), fx/fy = position as a fraction of the view */
        @JavascriptInterface
        public void tap(final double fx, final double fy) {
            if (!isAlapUrl(currentUrl)) return;
            runOnUiThread(() -> {
                final float x = (float) (fx * web.getWidth()), y = (float) (fy * web.getHeight());
                final long t = SystemClock.uptimeMillis();
                MotionEvent d = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
                d.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                web.dispatchTouchEvent(d);
                d.recycle();
                ui.postDelayed(() -> {
                    MotionEvent u = MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0);
                    u.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                    web.dispatchTouchEvent(u);
                    u.recycle();
                }, 70);
            });
        }

        /** contacts + call history read from the (hidden) Alap page */
        @JavascriptInterface
        public void pushWeb(final String json) {
            if (!isAlapUrl(currentUrl) || json == null) return;
            runOnUiThread(() -> onWebData(json));
        }

        /** the hidden web page needs the person (login, or a button we could not find) */
        @JavascriptInterface
        public void needWeb() {
            if (!isAlapUrl(currentUrl)) return;
            runOnUiThread(() -> { finishCallUi(); showWeb(); });
        }

        @JavascriptInterface
        public void loginResult(final String step, final String res) {
            if (!isAlapUrl(currentUrl)) return;
            runOnUiThread(() -> onLoginResult(step, res));
        }

        @JavascriptInterface
        public void toast(final String msg) {
            if (!isAlapUrl(currentUrl)) return;
            runOnUiThread(() -> Toast.makeText(AlapActivity.this, msg, Toast.LENGTH_LONG).show());
        }
    }


    // ═════════════════════════ native WhatsApp-style UI ═════════════════════════

    private void initColors() {
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        cBg = dark ? 0xFF111B21 : 0xFFFFFFFF;
        cTx = dark ? 0xFFE9EDEF : 0xFF111B21;
        cSub = dark ? 0xFF8696A0 : 0xFF667781;
        cLine = dark ? 0xFF222D34 : 0xFFE9EDEF;
        cBar = dark ? 0xFF202C33 : 0xFFF0F2F5;
        cHdr = dark ? 0xFF202C33 : 0xFF008069;
        cHdrTx = dark ? 0xFFE9EDEF : 0xFFFFFFFF;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private TextView tv(String text, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable shape(int color, boolean oval, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        if (oval) g.setShape(GradientDrawable.OVAL); else g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView iconBtn(String glyph, View.OnClickListener l) {
        TextView t = tv(glyph, 22, cHdrTx, false);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(l);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        return t;
    }

    private void buildNativeLayer() {
        nativeLayer = new LinearLayout(this);
        nativeLayer.setOrientation(LinearLayout.VERTICAL);
        nativeLayer.setBackgroundColor(cBg);

        // header
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setBackgroundColor(cHdr);
        hdr.setPadding(dp(16), dp(10), dp(6), dp(6));
        TextView title = tv("আলাপ", 21, cHdrTx, true);
        hdr.addView(title, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        hdr.addView(iconBtn("⟳", v -> { loadContacts(); scrapeWeb(true); Toast.makeText(this, "Contacts refresh হচ্ছে…", Toast.LENGTH_SHORT).show(); }));
        hdr.addView(iconBtn("⋮", v -> new AlertDialog.Builder(this)
                .setItems(new String[]{"Alap ওয়েব দেখান (লগইন / সেটিং)", "Dialer সেটআপ (৩ ট্যাপে শেখান)", "Contacts refresh", "🧩 Custom JS (নিজের মতো সাজান)", "🔍 Page info (সমস্যা দেখার জন্য)"}, (d, i) -> {
                    if (i == 3) { showCustomJs(); return; }
                    if (i == 4) { showPageInfo(); return; }
                    if (i == 0) showWeb();
                    else if (i == 1) {
                        showWeb();
                        web.evaluateJavascript("try{window.__alapxTeach&&window.__alapxTeach()}catch(e){}", null);
                    } else { loadContacts(); scrapeWeb(true); }
                }).show()));
        nativeLayer.addView(hdr, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // tabs
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackgroundColor(cHdr);
        LinearLayout t1 = new LinearLayout(this), t2 = new LinearLayout(this);
        tabC = tv("CALLS", 13, cHdrTx, true);
        tabD = tv("CONTACTS", 13, cHdrTx, true);
        indC = new View(this); indD = new View(this);
        setupTab(t1, tabC, indC, 0);
        setupTab(t2, tabD, indD, 1);
        tabs.addView(t1, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        tabs.addView(t2, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        nativeLayer.addView(tabs, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // panes
        FrameLayout body = new FrameLayout(this);
        buildCallsPane();
        buildContactsPane();
        buildDialerPane();
        body.addView(callsPane, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        body.addView(contactsPane, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        body.addView(dialerPane, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        fab = tv("📞", 26, 0xFFFFFFFF, false);
        fab.setGravity(Gravity.CENTER);
        fab.setBackground(shape(GREEN2, true, 0));
        fab.setElevation(dp(6));
        fab.setOnClickListener(v -> selectTab(2));
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM | Gravity.END);
        fp.setMargins(0, 0, dp(18), dp(22));
        body.addView(fab, fp);
        nativeLayer.addView(body, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(nativeLayer, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        buildLoginLayer();
        selectTab(0);
    }

    // ── native login (number + OTP) driving the hidden Alap login form ──

    private void buildLoginLayer() {
        loginLayer = new LinearLayout(this);
        loginLayer.setOrientation(LinearLayout.VERTICAL);
        loginLayer.setGravity(Gravity.CENTER_HORIZONTAL);
        loginLayer.setBackgroundColor(cBg);
        loginLayer.setPadding(dp(28), dp(70), dp(28), dp(28));
        loginLayer.setVisibility(View.GONE);
        loginLayer.setClickable(true);

        TextView logo = tv("📞", 44, 0xFFFFFFFF, false);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(shape(GREEN2, true, 0));
        loginLayer.addView(logo, new LinearLayout.LayoutParams(dp(96), dp(96)));

        TextView ttl = tv("আলাপ এ লগইন", 24, cTx, true);
        ttl.setGravity(Gravity.CENTER);
        ttl.setPadding(0, dp(22), 0, dp(6));
        loginLayer.addView(ttl, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        loginMsg = tv("", 14, cSub, false);
        loginMsg.setGravity(Gravity.CENTER);
        loginMsg.setPadding(0, 0, 0, dp(22));
        loginLayer.addView(loginMsg, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        loginPhone = new EditText(this);
        loginPhone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        loginPhone.setHint("01XXXXXXXXX");
        loginPhone.setTextColor(cTx);
        loginPhone.setHintTextColor(cSub);
        loginPhone.setTextSize(20);
        loginPhone.setGravity(Gravity.CENTER);
        loginLayer.addView(loginPhone, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        loginOtp = new EditText(this);
        loginOtp.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        loginOtp.setHint("OTP কোড");
        loginOtp.setTextColor(cTx);
        loginOtp.setHintTextColor(cSub);
        loginOtp.setTextSize(24);
        loginOtp.setGravity(Gravity.CENTER);
        loginOtp.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(8)});
        loginLayer.addView(loginOtp, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        loginBtn = tv("", 16, 0xFFFFFFFF, true);
        loginBtn.setGravity(Gravity.CENTER);
        loginBtn.setPadding(0, dp(14), 0, dp(14));
        loginBtn.setBackground(shape(GREEN2, false, 24));
        loginBtn.setOnClickListener(v -> loginAction());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(26);
        loginLayer.addView(loginBtn, bp);

        TextView alt = tv("Alap ওয়েব পেজে নিজে লগইন করুন", 13, GREEN2, false);
        alt.setGravity(Gravity.CENTER);
        alt.setPadding(0, dp(22), 0, dp(8));
        alt.setOnClickListener(v -> showWeb());
        loginLayer.addView(alt, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        root.addView(loginLayer, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setLoginStep(0);
    }

    private void setLoginStep(int step) {
        loginStep = step;
        loginPhone.setVisibility(step == 0 ? View.VISIBLE : View.GONE);
        loginOtp.setVisibility(step == 1 ? View.VISIBLE : View.GONE);
        loginBtn.setEnabled(true);
        if (step == 0) {
            loginMsg.setText("আপনার মোবাইল নম্বর দিন, OTP পাঠানো হবে");
            loginBtn.setText("OTP পাঠান");
        } else {
            loginSentAt = SystemClock.elapsedRealtime();
            loginMsg.setText((loginNum == null ? "আপনার নম্বরে" : loginNum + " নম্বরে") + " পাঠানো OTP দিন");
            loginBtn.setText("লগইন");
        }
    }

    private void showLogin(int step) {
        loginShown = true;
        if (!webShown) loginLayer.setVisibility(View.VISIBLE);
        setLoginStep(step);
    }

    private void hideLogin() {
        loginShown = false;
        loginLayer.setVisibility(View.GONE);
    }

    private void loginAction() {
        if (!pageReady) { Toast.makeText(this, "Alap লোড হচ্ছে, একটু অপেক্ষা করুন", Toast.LENGTH_SHORT).show(); return; }
        if (loginStep == 0) {
            String n = FreeCall.normalize(loginPhone.getText().toString());
            if (n.isEmpty()) { Toast.makeText(this, "সঠিক মোবাইল নম্বর দিন (01XXXXXXXXX)", Toast.LENGTH_SHORT).show(); return; }
            loginNum = n;
            loginBtn.setEnabled(false);
            loginBtn.setText("পাঠানো হচ্ছে…");
            web.evaluateJavascript("try{window.__alapxLoginPhone&&window.__alapxLoginPhone(" + JSONObject.quote(n) + ")}catch(e){}", null);
            ui.postDelayed(() -> { if (loginStep == 0) setLoginStep(0); }, 6000);
        } else {
            String code = loginOtp.getText().toString().trim();
            if (code.length() < 4) { Toast.makeText(this, "OTP কোড দিন", Toast.LENGTH_SHORT).show(); return; }
            loginBtn.setEnabled(false);
            loginBtn.setText("যাচাই হচ্ছে…");
            web.evaluateJavascript("try{window.__alapxLoginOtp&&window.__alapxLoginOtp(" + JSONObject.quote(code) + ")}catch(e){}", null);
            ui.postDelayed(() -> { if (loginStep == 1) { loginBtn.setEnabled(true); loginBtn.setText("লগইন"); } }, 8000);
        }
    }

    private void onLoginResult(String step, String res) {
        if ("ok".equals(res)) {
            if ("phone".equals(step)) { showLogin(1); }
            return;
        }
        Toast.makeText(this, "লগইন ফর্ম নিজে থেকে চালানো যায়নি — Alap পেজে লগইন করুন", Toast.LENGTH_LONG).show();
        setLoginStep(loginStep);
        showWeb();
    }

    private void onLoginState(String st) {
        if ("in".equals(st)) {
            if (loginShown) hideLogin();
            if (loginNum != null && FreeCall.enabled(this) && FreeCall.myNumber(this).isEmpty()) {
                FreeCall.register(this, loginNum, ok -> { });
            }
            loginNum = null;
        } else if ("otp".equals(st)) {
            if (!loginShown) showLogin(1); else if (loginStep == 0) setLoginStep(1);
        } else if ("phone".equals(st)) {
            if (!loginShown) showLogin(0);
            else if (loginStep == 1 && SystemClock.elapsedRealtime() - loginSentAt > 9000) {
                setLoginStep(0);
                loginMsg.setText("OTP পাঠানো যায়নি — নম্বর ঠিক আছে কিনা দেখে আবার চেষ্টা করুন");
            }
        }
    }

    private final Runnable loginPoll = new Runnable() {
        @Override public void run() {
            ui.postDelayed(this, 2000);
            if (!pageReady || webShown || inCall) return;
            web.evaluateJavascript("(function(){try{return window.__alapxLoginState?window.__alapxLoginState():'unknown'}catch(e){return 'unknown'}})()",
                v -> onLoginState(v == null ? "" : v.replace("\"", "")));
        }
    };

    private void setupTab(LinearLayout box, TextView label, View indicator, int idx) {
        box.setOrientation(LinearLayout.VERTICAL);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, dp(10), 0, dp(9));
        indicator.setBackgroundColor(0xFF25D366);
        box.addView(label, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        box.addView(indicator, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(3)));
        box.setOnClickListener(v -> selectTab(idx));
    }

    /** 0 = Calls (history), 1 = Contacts, 2 = Dialer (opened by the green button) */
    private void selectTab(int i) {
        if (i != 2 && callsPane != null) scrapeWeb(false);
        curTab = i;
        if (i != 2) lastTab = i;
        callsPane.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        contactsPane.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
        dialerPane.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
        fab.setVisibility(i == 2 ? View.GONE : View.VISIBLE);
        tabC.setAlpha(lastTab == 0 ? 1f : 0.65f);
        tabD.setAlpha(lastTab == 1 ? 1f : 0.65f);
        indC.setVisibility(lastTab == 0 ? View.VISIBLE : View.INVISIBLE);
        indD.setVisibility(lastTab == 1 ? View.VISIBLE : View.INVISIBLE);
    }

    // ── data from the hidden Alap desktop page ──

    private long lastScrape = 0;
    private final List<Contact> webContacts = new ArrayList<>();

    private android.content.SharedPreferences webPrefs() { return getSharedPreferences("ytp_alap_web", MODE_PRIVATE); }

    private final Runnable webPoll = new Runnable() {
        @Override public void run() {
            ui.postDelayed(this, 60000);
            scrapeWeb(false);
        }
    };

    private void scrapeWeb(boolean force) {
        long now = SystemClock.elapsedRealtime();
        if (!pageReady || webShown || inCall || loginShown) return;
        if (!force && now - lastScrape < 12000) return;
        lastScrape = now;
        web.evaluateJavascript("try{window.__alapxScrape&&window.__alapxScrape()}catch(e){}", null);
    }

    private void onWebData(String json) {
        try {
            JSONObject o = new JSONObject(json);
            JSONArray c = o.optJSONArray("contacts"), h = o.optJSONArray("history");
            android.content.SharedPreferences.Editor ed = webPrefs().edit();
            if (c != null && c.length() > 0) ed.putString("contacts", c.toString());
            if (h != null) ed.putString("history", h.toString());
            ed.apply();
        } catch (Exception ignored) { }
        loadContacts();
        loadCallLog();
    }

    private WebResourceResponse proxyBilling(WebResourceRequest r) throws Exception {
        String url = r.getUrl().toString();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestMethod("GET");
        Map<String, String> rh = r.getRequestHeaders();
        String origin = "https://" + HOST;
        if (rh != null) {
            if (rh.get("User-Agent") != null) c.setRequestProperty("User-Agent", rh.get("User-Agent"));
            if (rh.get("Accept") != null) c.setRequestProperty("Accept", rh.get("Accept"));
            if (rh.get("Origin") != null) origin = rh.get("Origin");
        }
        c.setRequestProperty("Origin", "https://" + HOST);
        c.setRequestProperty("Referer", "https://" + HOST + "/");
        String ck = CookieManager.getInstance().getCookie(url);
        if (ck != null) c.setRequestProperty("Cookie", ck);
        int code = c.getResponseCode();
        if (code < 200 || code > 599 || (code >= 300 && code < 400)) return null;
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
        }
        byte[] bytes = bo.toByteArray();
        String ct = c.getContentType();
        String mime = ct == null ? "application/json" : ct.split(";")[0].trim();
        Map<String, String> hd = new HashMap<>();
        hd.put("Access-Control-Allow-Origin", origin);
        hd.put("Access-Control-Allow-Credentials", "true");
        hd.put("Access-Control-Allow-Headers", "*");
        hd.put("Access-Control-Allow-Methods", "GET, OPTIONS");
        if (url.contains("clientCallHistory")) saveApiHistory(url, new String(bytes, "UTF-8"));
        return new WebResourceResponse(mime, "UTF-8", code, code < 300 ? "OK" : "Error", hd, new ByteArrayInputStream(bytes));
    }

    private void saveApiHistory(String url, String body) {
        try {
            Uri u = Uri.parse(url);
            String type = String.valueOf(u.getQueryParameter("callType")).toUpperCase(java.util.Locale.US);
            String me = key10(u.getQueryParameter("user") == null ? "" : u.getQueryParameter("user"));
            boolean in = type.startsWith("IN");
            JSONArray out = new JSONArray();
            collectCalls(new org.json.JSONTokener(body).nextValue(), in, me, out, 0);
            webPrefs().edit().putString("api_sample", body.length() > 2500 ? body.substring(0, 2500) : body)
                .putString(in ? "api_in" : "api_out", out.toString()).apply();
            runOnUiThread(this::loadCallLog);
        } catch (Exception ignored) { }
    }

    private static String phoneDigits(Object v) {
        if (v == null || v == JSONObject.NULL) return "";
        String d = String.valueOf(v).replaceAll("[^\\d]", "");
        return d.length() >= 10 && d.length() <= 15 ? d : "";
    }

    private void collectCalls(Object node, boolean incoming, String me, JSONArray out, int depth) throws Exception {
        if (depth > 6 || out.length() >= 150) return;
        if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) collectCalls(a.get(i), incoming, me, out, depth + 1);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject o = (JSONObject) node;
        java.util.Iterator<String> it = o.keys();
        boolean nested = false;
        while (it.hasNext()) { Object v = o.opt(it.next()); if (v instanceof JSONArray || v instanceof JSONObject) { nested = true; collectCalls(v, incoming, me, out, depth + 1); } }
        if (nested) return;
        String best = "", first = "";
        long t = 0, dur = 0;
        String hint = incoming ? "(?i).*(from|src|caller|source|calling|orig).*" : "(?i).*(to|dest|callee|called|receiver|dst|term).*";
        it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            Object v = o.opt(k);
            String kl = k.toLowerCase(java.util.Locale.US);
            if (kl.matches(".*(dur|billsec|talk|length|seconds).*")) {
                long d = (long) o.optDouble(k, 0);
                dur = kl.contains("milli") || kl.endsWith("ms") ? d / 1000 : d;
                continue;
            }
            if (kl.matches(".*(time|date|start|stamp|connect|begin).*")) {
                long x = (long) o.optDouble(k, 0);
                if (x > 1000000000000L) t = x; else if (x > 1000000000L) t = x * 1000;
                continue;
            }
            String d = phoneDigits(v);
            if (d.isEmpty() || key10(d).equals(me)) continue;
            if (first.isEmpty()) first = d;
            if (best.isEmpty() && k.matches(hint)) best = d;
        }
        String num = best.isEmpty() ? first : best;
        if (num.isEmpty()) return;
        JSONObject e = new JSONObject();
        e.put("number", num.startsWith("880") ? "+" + num : num);
        e.put("t", t);
        e.put("dur", dur);
        e.put("dir", incoming ? "in" : "out");
        out.put(e);
    }

    private static String key10(String n) {
        String d = n == null ? "" : n.replaceAll("[^\\d]", "");
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private void mergeWebContacts(List<Contact> list) {
        java.util.HashSet<String> have = new java.util.HashSet<>();
        for (Contact x : list) have.add(key10(x.number));
        try {
            JSONArray a = new JSONArray(webPrefs().getString("contacts", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String num = o.optString("number"), nm = o.optString("name");
                if (num.isEmpty() || !have.add(key10(num))) continue;
                list.add(new Contact(nm.trim().isEmpty() ? num : nm.trim(), num.startsWith("+") ? num : (num.startsWith("880") ? "+" + num : num)));
            }
        } catch (Exception ignored) { }
        java.util.Collections.sort(list, (a, b) -> a.name.compareToIgnoreCase(b.name));
    }

    // ── calls tab (call history, WhatsApp style) ──

    private LinearLayout callsPane;
    private ListView callsList;
    private TextView callsEmpty, fab;
    private final List<JSONObject> callLog = new ArrayList<>();
    private CallLogAdapter callAdapter;
    private int curTab = 0, lastTab = 0;
    private String curName, curNumber;

    private void buildCallsPane() {
        callsPane = new LinearLayout(this);
        callsPane.setOrientation(LinearLayout.VERTICAL);
        callsPane.setBackgroundColor(cBg);
        callsEmpty = tv("এখনো কোনো কল নেই\n\nনিচের 📞 চাপুন বা Contacts থেকে কল দিন", 15, cSub, false);
        callsEmpty.setGravity(Gravity.CENTER);
        callsEmpty.setPadding(dp(30), dp(90), dp(30), 0);
        callsPane.addView(callsEmpty, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        callsList = new ListView(this);
        callsList.setDivider(null);
        callsList.setBackgroundColor(cBg);
        callAdapter = new CallLogAdapter();
        callsList.setAdapter(callAdapter);
        callsList.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < callLog.size()) startCall(callLog.get(pos).optString("name"), callLog.get(pos).optString("number"));
        });
        callsPane.addView(callsList, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        loadCallLog();
    }

    private android.content.SharedPreferences logPrefs() { return getSharedPreferences("ytp_alap_calls", MODE_PRIVATE); }

    private void loadCallLog() {
        callLog.clear();
        try {
            JSONArray a = new JSONArray(logPrefs().getString("log", "[]"));
            for (int i = 0; i < a.length(); i++) callLog.add(a.getJSONObject(i));
        } catch (Exception ignored) { }
        boolean haveApi = false;
        try {   // call history of the Alap account itself (billing API, read natively)
            for (String k : new String[]{"api_in", "api_out"}) {
                JSONArray w = new JSONArray(webPrefs().getString(k, "[]"));
                for (int i = 0; i < w.length(); i++) {
                    JSONObject o = w.getJSONObject(i);
                    String num = o.optString("number");
                    boolean dup = false;
                    for (JSONObject x : callLog) {
                        if (!x.has("api") && key10(x.optString("number")).equals(key10(num)) && Math.abs(x.optLong("t") - o.optLong("t")) < 180000) { dup = true; break; }
                    }
                    if (dup) continue;
                    String nm = "";
                    for (Contact c : all) if (key10(c.number).equals(key10(num))) { nm = c.name; break; }
                    o.put("name", nm.isEmpty() ? num : nm);
                    o.put("api", true);
                    callLog.add(o);
                    haveApi = true;
                }
            }
            java.util.Collections.sort(callLog, (x, y) -> Long.compare(y.optLong("t"), x.optLong("t")));
        } catch (Exception ignored) { }
        if (!haveApi) try {   // fallback: call history read from the hidden page
            JSONArray w = new JSONArray(webPrefs().getString("history", "[]"));
            for (int i = 0; i < w.length(); i++) {
                JSONObject o = w.getJSONObject(i);
                String raw = o.optString("raw");
                o.put("raw", raw.isEmpty() ? "Alap" : raw);
                o.put("t", 0); o.put("dur", 0);
                callLog.add(o);
            }
        } catch (Exception ignored) { }
        refreshCalls();
    }

    private void addCallLog(String name, String number, long durSec) {
        try {
            JSONObject o = new JSONObject();
            o.put("name", name); o.put("number", number); o.put("t", System.currentTimeMillis()); o.put("dur", durSec);
            callLog.add(0, o);
            while (callLog.size() > 100) callLog.remove(callLog.size() - 1);
            JSONArray a = new JSONArray();
            for (JSONObject x : callLog) if (!x.has("raw") && !x.has("api")) a.put(x);
            logPrefs().edit().putString("log", a.toString()).apply();
        } catch (Exception ignored) { }
        refreshCalls();
    }

    private void refreshCalls() {
        if (callsList == null) return;
        callsEmpty.setVisibility(callLog.isEmpty() ? View.VISIBLE : View.GONE);
        callsList.setVisibility(callLog.isEmpty() ? View.GONE : View.VISIBLE);
        callAdapter.notifyDataSetChanged();
    }

    private String callSub(JSONObject o) {
        if (o.has("raw")) return "🌐  " + o.optString("raw");
        if (o.optLong("t") <= 0) { long d0 = o.optLong("dur"); return ("in".equals(o.optString("dir")) ? "↙  " : "↗  ") + (d0 <= 0 ? "সংযোগ হয়নি" : (d0 / 60) + " মি " + (d0 % 60) + " সে"); }
        long t = o.optLong("t");
        java.util.Calendar now = java.util.Calendar.getInstance(), c = java.util.Calendar.getInstance();
        c.setTimeInMillis(t);
        String day;
        if (now.get(java.util.Calendar.YEAR) == c.get(java.util.Calendar.YEAR) && now.get(java.util.Calendar.DAY_OF_YEAR) == c.get(java.util.Calendar.DAY_OF_YEAR)) day = "আজ";
        else {
            now.add(java.util.Calendar.DAY_OF_YEAR, -1);
            if (now.get(java.util.Calendar.YEAR) == c.get(java.util.Calendar.YEAR) && now.get(java.util.Calendar.DAY_OF_YEAR) == c.get(java.util.Calendar.DAY_OF_YEAR)) day = "গতকাল";
            else day = new java.text.SimpleDateFormat("d MMM", java.util.Locale.US).format(new java.util.Date(t));
        }
        String tm = new java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(new java.util.Date(t));
        long d = o.optLong("dur");
        String dur = d <= 0 ? "সংযোগ হয়নি" : (d / 60) + " মি " + (d % 60) + " সে";
        return ("in".equals(o.optString("dir")) ? "↙  " : "↗  ") + day + ", " + tm + "  ·  " + dur;
    }

    private class CallLogAdapter extends BaseAdapter {
        @Override public int getCount() { return callLog.size(); }
        @Override public Object getItem(int i) { return callLog.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            JSONObject o = callLog.get(pos);
            String name = o.optString("name"), number = o.optString("number");
            LinearLayout row = new LinearLayout(AlapActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(6), dp(10), dp(6));
            TextView av = tv(firstChar(name), 20, 0xFFFFFFFF, true);
            av.setGravity(Gravity.CENTER);
            av.setBackground(shape(avColor(number), true, 0));
            row.addView(av, new LinearLayout.LayoutParams(dp(48), dp(48)));
            LinearLayout info = new LinearLayout(AlapActivity.this);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView nm = tv(name, 16, cTx, false);
            nm.setSingleLine(true);
            nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            TextView sb = tv(callSub(o), 13, (o.optLong("dur") <= 0 && !o.has("raw")) ? 0xFFE53935 : cSub, false);
            sb.setSingleLine(true);
            info.addView(nm); info.addView(sb);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            ip.leftMargin = dp(14);
            row.addView(info, ip);
            TextView call = tv("📞", 20, GREEN2, false);
            call.setGravity(Gravity.CENTER);
            row.addView(call, new LinearLayout.LayoutParams(dp(40), dp(40)));
            return row;
        }
    }

    // ── contacts tab ──

    private void buildContactsPane() {
        contactsPane = new LinearLayout(this);
        contactsPane.setOrientation(LinearLayout.VERTICAL);

        search = new EditText(this);
        search.setHint("নাম বা নম্বর খুঁজুন");
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(cTx);
        search.setHintTextColor(cSub);
        search.setBackground(shape(cBar, false, 22));
        search.setPadding(dp(16), dp(9), dp(16), dp(9));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { filter(); }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        sp.setMargins(dp(12), dp(8), dp(12), dp(6));
        contactsPane.addView(search, sp);

        emptyView = tv("", 14, cSub, false);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(24), dp(40), dp(24), dp(10));
        emptyView.setVisibility(View.GONE);
        contactsPane.addView(emptyView);

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setBackgroundColor(cBg);
        adapter = new ContactAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((p, v, pos, id) -> {
            Object o = shown.get(pos);
            if (o instanceof Contact) startCall(((Contact) o).name, ((Contact) o).number);
        });
        contactsPane.addView(listView, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
    }

    private void loadContacts() {
        new Thread(() -> {
            final List<Contact> list = queryContacts();
            mergeWebContacts(list);
            runOnUiThread(() -> { all.clear(); all.addAll(list); filter(); refreshFree(); askMyNumber(); });
        }).start();
    }

    private List<Contact> queryContacts() {
        List<Contact> out = new ArrayList<>();
        if (!has(Manifest.permission.READ_CONTACTS)) return out;
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        Cursor c = null;
        try {
            c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                    null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC");
            while (c != null && c.moveToNext()) {
                String name = c.getString(0), num = c.getString(1);
                if (num == null) continue;
                String digits = num.replaceAll("[^\\d+]", "");
                if (digits.length() < 3 || !seen.add(digits)) continue;
                out.add(new Contact(name == null || name.trim().isEmpty() ? digits : name.trim(), digits));
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        java.util.Collections.sort(out, (a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    private void filter() {
        String term = search == null ? "" : search.getText().toString().trim().toLowerCase();
        String termDigits = term.replaceAll("[^\\d]", "");
        shown.clear();
        String last = "";
        for (Contact c : all) {
            if (!term.isEmpty() && !c.name.toLowerCase().contains(term)
                    && (termDigits.isEmpty() || !c.number.contains(termDigits))) continue;
            if (term.isEmpty()) {
                String ch = firstChar(c.name);
                if (!ch.equals(last)) { last = ch; shown.add(ch); }
            }
            shown.add(c);
        }
        adapter.notifyDataSetChanged();
        if (!has(Manifest.permission.READ_CONTACTS)) {
            emptyView.setText("Contacts দেখাতে অনুমতি দিন (Settings → Apps → Permissions)");
            emptyView.setVisibility(View.VISIBLE);
        } else if (shown.isEmpty()) {
            emptyView.setText(all.isEmpty() ? "কোনো contact নেই" : "কিছু পাওয়া যায়নি");
            emptyView.setVisibility(View.VISIBLE);
        } else {
            emptyView.setVisibility(View.GONE);
        }
        updateDialName();
    }

    private static String firstChar(String name) {
        String t = name == null ? "" : name.trim();
        if (t.isEmpty()) return "#";
        return t.substring(0, t.offsetByCodePoints(0, 1)).toUpperCase();
    }

    private int avColor(String key) {
        int h = 0;
        for (int i = 0; i < key.length(); i++) h = h * 31 + key.charAt(i);
        return AV_COLORS[(h & 0x7fffffff) % AV_COLORS.length];
    }

    private class ContactAdapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return shown.get(i) instanceof String ? 0 : 1; }
        @Override public boolean isEnabled(int i) { return shown.get(i) instanceof Contact; }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            Object o = shown.get(pos);
            if (o instanceof String) {
                TextView h = cv instanceof TextView ? (TextView) cv : tv("", 14, GREEN2, true);
                h.setText((String) o);
                h.setPadding(dp(18), dp(12), dp(16), dp(4));
                return h;
            }
            Contact c = (Contact) o;
            LinearLayout row; TextView av, nm, nu;
            if (cv instanceof LinearLayout) {
                row = (LinearLayout) cv;
                av = (TextView) row.getChildAt(0);
                LinearLayout info = (LinearLayout) row.getChildAt(1);
                nm = (TextView) info.getChildAt(0);
                nu = (TextView) info.getChildAt(1);
            } else {
                row = new LinearLayout(this_());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(14), dp(6), dp(10), dp(6));
                av = tv("", 20, 0xFFFFFFFF, true);
                av.setGravity(Gravity.CENTER);
                row.addView(av, new LinearLayout.LayoutParams(dp(48), dp(48)));
                LinearLayout info = new LinearLayout(this_());
                info.setOrientation(LinearLayout.VERTICAL);
                nm = tv("", 16, cTx, false); nm.setSingleLine(true);
                nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
                nu = tv("", 13, cSub, false); nu.setSingleLine(true);
                info.addView(nm); info.addView(nu);
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
                ip.leftMargin = dp(14);
                row.addView(info, ip);
                TextView call = tv("📞", 20, GREEN2, false);
                call.setGravity(Gravity.CENTER);
                call.setClickable(false);
                row.addView(call, new LinearLayout.LayoutParams(dp(40), dp(40)));
            }
            av.setText(firstChar(c.name));
            av.setBackground(shape(avColor(c.number), true, 0));
            nm.setText(c.name);
            nu.setText(FreeCall.isFree(AlapActivity.this, c.number) ? c.number + "   \uD83D\uDFE2 Free" : c.number);
            return row;
        }
    }

    private Activity this_() { return this; }

    // ── dialer tab ──

    private void buildDialerPane() {
        dialerPane = new LinearLayout(this);
        dialerPane.setOrientation(LinearLayout.VERTICAL);
        dialerPane.setGravity(Gravity.CENTER_HORIZONTAL);
        dialerPane.setBackgroundColor(cBg);

        TextView dBack = tv("←", 26, cTx, false);
        dBack.setPadding(dp(18), dp(12), dp(18), dp(4));
        dBack.setOnClickListener(v -> selectTab(lastTab));
        LinearLayout.LayoutParams dbp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        dbp.gravity = Gravity.START;
        dialerPane.addView(dBack, dbp);

        dialDisplay = tv("", 30, cTx, false);
        dialDisplay.setGravity(Gravity.CENTER);
        dialDisplay.setSingleLine(true);
        dialDisplay.setPadding(dp(16), dp(22), dp(16), dp(2));
        dialerPane.addView(dialDisplay, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        dialName = tv(" ", 14, GREEN2, false);
        dialName.setGravity(Gravity.CENTER);
        dialName.setPadding(0, 0, 0, dp(10));
        dialerPane.addView(dialName, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        String[][] keys = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"*", "0", "#"}};
        for (String[] r : keys) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (String k : r) {
                TextView b = tv(k, 26, cTx, false);
                b.setGravity(Gravity.CENTER);
                b.setOnClickListener(v -> { dialDisplay.append(k); updateDialName(); });
                row.addView(b, new LinearLayout.LayoutParams(0, dp(64), 1f));
            }
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            rp.setMargins(dp(24), 0, dp(24), 0);
            dialerPane.addView(row, rp);
        }

        LinearLayout last = new LinearLayout(this);
        last.setOrientation(LinearLayout.HORIZONTAL);
        last.setGravity(Gravity.CENTER_VERTICAL);
        last.addView(new View(this), new LinearLayout.LayoutParams(0, dp(10), 1f));
        TextView call = tv("📞", 26, 0xFFFFFFFF, false);
        call.setGravity(Gravity.CENTER);
        call.setBackground(shape(GREEN2, true, 0));
        call.setOnClickListener(v -> {
            String n = dialDisplay.getText().toString();
            if (n.isEmpty()) return;
            startCall(contactNameFor(n), n);
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(68), dp(68));
        cp.setMargins(dp(8), dp(10), dp(8), 0);
        last.addView(call, cp);
        TextView del = tv("⌫", 24, cSub, false);
        del.setGravity(Gravity.CENTER);
        del.setOnClickListener(v -> {
            CharSequence t = dialDisplay.getText();
            if (t.length() > 0) { dialDisplay.setText(t.subSequence(0, t.length() - 1)); updateDialName(); }
        });
        del.setOnLongClickListener(v -> { dialDisplay.setText(""); updateDialName(); return true; });
        last.addView(del, new LinearLayout.LayoutParams(0, dp(68), 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(24), 0, dp(24), 0);
        dialerPane.addView(last, lp);
    }

    private String contactNameFor(String number) {
        String d = number.replaceAll("[^\\d]", "");
        if (d.length() < 6) return number;
        String tail = d.length() > 10 ? d.substring(d.length() - 10) : d;
        for (Contact c : all) if (c.number.replaceAll("[^\\d]", "").endsWith(tail)) return c.name;
        return number;
    }

    private void updateDialName() {
        if (dialName == null || dialDisplay == null) return;
        String n = dialDisplay.getText().toString();
        String name = n.isEmpty() ? "" : contactNameFor(n);
        dialName.setText(name.equals(n) ? " " : name);
    }

    // ── call screen ──

    private void buildCallLayer() {
        callLayer = new LinearLayout(this);
        callLayer.setOrientation(LinearLayout.VERTICAL);
        callLayer.setGravity(Gravity.CENTER_HORIZONTAL);
        callLayer.setBackgroundColor(0xFF0B141A);
        callLayer.setVisibility(View.GONE);
        callLayer.setClickable(true);

        callStatus = tv("কল করা হচ্ছে…", 15, 0xFF8696A0, false);
        callStatus.setPadding(0, dp(48), 0, dp(4));
        callStatus.setGravity(Gravity.CENTER);
        callLayer.addView(callStatus, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        callTimer = tv("00:00", 15, 0xFF8696A0, false);
        callTimer.setGravity(Gravity.CENTER);
        callLayer.addView(callTimer, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        callAvatar = tv("", 54, 0xFFFFFFFF, true);
        callAvatar.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(140), dp(140));
        ap.topMargin = dp(40);
        callLayer.addView(callAvatar, ap);

        callNameTv = tv("", 26, 0xFFE9EDEF, true);
        callNameTv.setGravity(Gravity.CENTER);
        callNameTv.setPadding(dp(20), dp(22), dp(20), dp(2));
        callLayer.addView(callNameTv, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        callNumTv = tv("", 15, 0xFF8696A0, false);
        callNumTv.setGravity(Gravity.CENTER);
        callLayer.addView(callNumTv, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        callLayer.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1f));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        TextView webBtn = tv("🌐", 24, 0xFFFFFFFF, false);
        webBtn.setGravity(Gravity.CENTER);
        webBtn.setBackground(shape(0xFF2A3942, true, 0));
        webBtn.setOnClickListener(v -> showWeb());
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(dp(60), dp(60));
        wp.rightMargin = dp(40);
        btns.addView(webBtn, wp);
        TextView end = tv("📞", 28, 0xFFFFFFFF, false);
        end.setGravity(Gravity.CENTER);
        end.setRotation(135f);
        end.setBackground(shape(0xFFE53935, true, 0));
        end.setOnClickListener(v -> endCall());
        btns.addView(end, new LinearLayout.LayoutParams(dp(72), dp(72)));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        bp.bottomMargin = dp(56);
        callLayer.addView(btns, bp);

        root.addView(callLayer, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!inCall) return;
            if (callActive) {
                long s = (SystemClock.elapsedRealtime() - callStart) / 1000;
                callTimer.setText(String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60));
            }
            ui.postDelayed(this, 1000);
        }
    };

    /** the call counts only while the Alap page itself shows a live call (hang-up control visible) */
    private final Runnable callWatch = new Runnable() {
        @Override public void run() {
            if (!inCall) return;
            ui.postDelayed(this, 1000);
            web.evaluateJavascript("(function(){try{return window.__alapxCallState?window.__alapxCallState():'idle'}catch(e){return 'idle'}})()", v -> {
                if (!inCall) return;
                boolean active = v != null && v.contains("active");
                String phase = !active ? "" : v.contains("connecting") || v.contains("calling") || v.contains("dialing") ? "c" : v.contains("ringing") ? "r" : "";
                long since = SystemClock.elapsedRealtime() - callDialAt;
                if (active) {
                    idleCount = 0;
                    if (!callActive) { callActive = true; callStart = SystemClock.elapsedRealtime(); }
                    if (!phase.isEmpty()) {   // the page is still setting the call up: no timer yet
                        callStart = SystemClock.elapsedRealtime();
                        callStatus.setText("c".equals(phase) ? "Connecting…" : "Ringing…");
                        if ("c".equals(phase)) {
                            if (connectSince == 0) connectSince = SystemClock.elapsedRealtime();
                            else if (SystemClock.elapsedRealtime() - connectSince > 25000) { failCall("Alap এ কল Connecting… এ আটকে আছে"); return; }
                        } else connectSince = 0;
                    } else {
                        connectSince = 0;
                        callStatus.setText("কল চলছে");
                    }
                } else if (!callActive) {
                    if (since > (dialClicked ? 155000 : 20000)) failCall("Alap এ কল শুরু হয়নি — Alap পেজ দেখুন (লগইন আছে কিনা, মাইক্রোফোন অনুমতি)");
                } else if (++idleCount >= 2) {
                    finishCallUi();
                }
            });
        }
    };

    private void setCallAudio(boolean on) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) am.setMode(on ? AudioManager.MODE_IN_COMMUNICATION : AudioManager.MODE_NORMAL);
        } catch (Exception ignored) { }
    }

    private void failCall(String msg) {
        finishCallUi();
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        showWeb();
        // show what the dial script did, so a failure can be diagnosed
        web.evaluateJavascript("(function(){try{return (window.__alapxLog||[]).join('\\n')+'\\n'+((window.__alapxPcs||[]).length+' peer connection(s)')}catch(e){return 'log error '+e}})()", val -> {
            String log;
            try { log = String.valueOf(new org.json.JSONTokener(val).nextValue()); } catch (Exception e) { log = String.valueOf(val); }
            StringBuilder cons = new StringBuilder();
            synchronized (consoleLog) { for (String l : consoleLog) cons.append(l).append('\n'); }
            if (cons.length() > 0) log += "\n--- console errors ---\n" + cons;
            final String shown = log;
            new AlertDialog.Builder(AlapActivity.this).setTitle("Dial log")
                .setMessage(shown)
                .setPositiveButton("Copy", (d, w) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("dial log", shown));
                    Toast.makeText(AlapActivity.this, "Copied", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Close", null).show();
        });
    }

    private void finishCallUi() {
        if (inCall && curNumber != null) {
            addCallLog(curName, curNumber, callActive ? (SystemClock.elapsedRealtime() - callStart) / 1000 : 0);
            curNumber = null;
            if (curTab == 2) selectTab(lastTab == 1 ? 1 : 0);
        }
        inCall = false;
        callActive = false;
        try { web.evaluateJavascript("window.__alapxCancel=true;window.__alapxPlacedAt=0", null); } catch (Exception ignored) { }
        setCallAudio(false);
        ui.removeCallbacks(tick);
        ui.removeCallbacks(callWatch);
        callLayer.setVisibility(View.GONE);
    }

    private void startCall(String name, String number) {
        if (number == null || number.trim().isEmpty() || inCall) return;
        if (FreeCall.isFree(this, number)) {
            // app user -> FREE internet call. The in-app internet-call engine is not shipped yet, so offer Paid for now.
            new AlertDialog.Builder(this)
                .setTitle("\uD83D\uDFE2 Free call")
                .setMessage(name + " এই app এর user, তাই কলটি Free (internet) হবে।\n\nFree call engine এখনো চালু হয়নি — এখন Alap দিয়ে Paid কল করবেন?")
                .setPositiveButton("Paid কল করুন", (d, w) -> beginPaidCall(name, number))
                .setNegativeButton("Cancel", null).show();
            return;
        }
        beginPaidCall(name, number);
    }

    private void refreshFree() {
        List<String> nums = new ArrayList<>();
        for (Contact c : all) nums.add(c.number);
        FreeCall.refresh(this, nums, () -> { if (adapter != null) adapter.notifyDataSetChanged(); });
    }

    private void askMyNumber() {
        if (!FreeCall.enabled(this) || FreeCall.askedForNumber(this) || !FreeCall.myNumber(this).isEmpty()) return;
        FreeCall.markAsked(this);
        final EditText in = new EditText(this);
        in.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        in.setHint("01XXXXXXXXX");
        new AlertDialog.Builder(this)
            .setTitle("আপনার নম্বর দিন")
            .setMessage("নম্বরটি register করলে অন্য app user রা আপনাকে Free (internet) কল করতে পারবে।")
            .setView(in)
            .setPositiveButton("Register", (d, w) -> FreeCall.register(this, in.getText().toString(), ok ->
                Toast.makeText(this, ok ? "Register হয়েছে" : "নম্বর ঠিক নয় বা server পাওয়া যায়নি", Toast.LENGTH_LONG).show()))
            .setNegativeButton("এখন না", null).show();
    }

    private void beginPaidCall(String name, String number) {
        if (inCall) return;
        if (!has(Manifest.permission.RECORD_AUDIO)) { askRuntimePermissions(); return; }
        inCall = true;
        curName = name;
        curNumber = number;
        callStart = SystemClock.elapsedRealtime();
        callAvatar.setText(firstChar(name));
        callAvatar.setBackground(shape(avColor(number), true, 0));
        callNameTv.setText(name);
        callNumTv.setText(number + "  ·  Paid (Alap)");
        callStatus.setText("কল করা হচ্ছে…");
        callTimer.setText("");
        callActive = false;
        idleCount = 0;
        callDialAt = SystemClock.elapsedRealtime();
        connectSince = 0;
        dialClicked = false;
        setCallAudio(true);
        callLayer.setVisibility(View.VISIBLE);
        ui.removeCallbacks(tick);
        ui.removeCallbacks(callWatch);
        ui.post(tick);
        ui.postDelayed(callWatch, 1500);
        dialInWeb(number);
    }

    private void dialInWeb(String number) {
        if (!pageReady) { pendingNum = number; return; }
        web.evaluateJavascript("try{window.__alapxDial&&window.__alapxDial(" + JSONObject.quote(number) + ")}catch(e){}", null);
    }

    private void endCall() {
        if (!inCall) return;
        finishCallUi();
        web.evaluateJavascript("(function(){try{return !!(window.__alapxHangup&&window.__alapxHangup())}catch(e){return false}})()", value -> {
            if (!"true".equals(value)) {
                Toast.makeText(this, "Call বন্ধ করতে Alap পেজে end বাটন চাপুন", Toast.LENGTH_LONG).show();
                showWeb();
            }
        });
    }

    // ── page info (what the hidden Alap page really contains) ──

    private void showPageInfo() {
        web.evaluateJavascript(readAsset("alap-debug.js"), v -> {
            String txt;
            try {
                Object o = new org.json.JSONTokener(v == null ? "\"\"" : v).nextValue();
                txt = String.valueOf(o);
            } catch (Exception e) { txt = String.valueOf(v); }
            StringBuilder cl = new StringBuilder("\n--- console errors ---\n");
            synchronized (consoleLog) { for (String l : consoleLog) cl.append(l).append('\n'); }
            cl.append("\n--- call history api sample ---\n").append(webPrefs().getString("api_sample", "(none yet: open Calls tab and wait)"));
            final String info = txt + cl;
            TextView t = new TextView(this);
            t.setText(info);
            t.setTextSize(11);
            t.setTypeface(Typeface.MONOSPACE);
            t.setTextIsSelectable(true);
            t.setPadding(dp(14), dp(10), dp(14), dp(10));
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            sv.addView(t);
            new AlertDialog.Builder(this).setTitle("Page info").setView(sv)
                .setPositiveButton("Copy", (d, w) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("alap-page-info", info));
                    Toast.makeText(this, "Copy হয়েছে — chat এ paste করুন", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Close", null).show();
        });
    }

    // ── desktop-mode login on the real website ──

    private boolean desktopMode = true;
    private String mobileUa = null;
    private static final String DESKTOP_UA =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    private void setDesktop(boolean on) {
        WebSettings st = web.getSettings();
        if (mobileUa == null) mobileUa = st.getUserAgentString();
        desktopMode = on;
        st.setUserAgentString(on ? DESKTOP_UA : mobileUa);
        st.setUseWideViewPort(on);
        st.setLoadWithOverviewMode(on);
        st.setSupportZoom(true);
        st.setBuiltInZoomControls(on);
        st.setDisplayZoomControls(false);
        pageReady = false;
        web.loadUrl(HOME);
    }

    private void openDesktopLogin() {
        showWeb();
        Toast.makeText(this, "আসল সাইটে লগইন করুন, শেষ হলে ← ফিরে যান চাপুন", Toast.LENGTH_LONG).show();
    }

    // ── show / hide the real Alap page (login, or manual control) ──

    private void buildBackChip() {
        backChip = tv("←  ফিরে যান", 14, 0xFFFFFFFF, true);
        backChip.setPadding(dp(16), dp(9), dp(16), dp(9));
        backChip.setBackground(shape(0xE6008069, false, 20));
        backChip.setVisibility(View.GONE);
        backChip.setOnClickListener(v -> hideWeb());
        backChip.setOnLongClickListener(v -> { showPageInfo(); return true; });
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        p.gravity = Gravity.BOTTOM | Gravity.END;   // right side: the site's own logout icon sits bottom-left
        p.setMargins(0, 0, dp(14), dp(18));
        root.addView(backChip, p);
    }

    private void showWeb() {
        webShown = true;
        nativeLayer.setVisibility(View.GONE);
        callLayer.setVisibility(View.GONE);
        if (loginLayer != null) loginLayer.setVisibility(View.GONE);
        backChip.setVisibility(View.VISIBLE);
    }

    private void hideWeb() {
        webShown = false;
        nativeLayer.setVisibility(View.VISIBLE);
        callLayer.setVisibility(inCall ? View.VISIBLE : View.GONE);
        if (loginLayer != null) loginLayer.setVisibility(loginShown ? View.VISIBLE : View.GONE);
        backChip.setVisibility(View.GONE);
    }

    // ── lifecycle ───────────────────────────────────────────────────────────

    @Override
    public void onBackPressed() {
        if (webShown) { hideWeb(); return; }
        if (inCall) { endCall(); return; }
        if (curTab == 2) { selectTab(lastTab); return; }
        finish();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        web.removeJavascriptInterface("AlapBridge");
        web.destroy();
        super.onDestroy();
    }
}
