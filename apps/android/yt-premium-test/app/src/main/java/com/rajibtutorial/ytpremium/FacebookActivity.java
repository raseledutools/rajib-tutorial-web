package com.rajibtutorial.ytpremium;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.content.MutableContextWrapper;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.webkit.WebResourceResponse;
import androidx.core.content.FileProvider;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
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
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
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
    private static volatile boolean atTop = true;
    private static volatile FacebookActivity CUR;
    private FrameLayout drawerLayer;
    private LinearLayout drawerPanel;
    private ScrollView drawerScroll;
    private boolean drawerOpen;
    private float gx, gy;
    private boolean gTrack;
    private SkeletonView skel;
    private boolean keepOnDestroy;
    private MutableContextWrapper ctxWrap;

    // The Facebook WebView is kept alive while YouTube is on screen, so coming back is instant
    private static WebView KEPT;
    private static MutableContextWrapper KEPT_CTX;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable KILL = () -> {
        if (KEPT != null) { KEPT.destroy(); KEPT = null; KEPT_CTX = null; }
    };
    private static final long KEEP_MS = 10 * 60 * 1000L;
    private static final int REQ_STORAGE = 7702;

    // ChatGPT runs hidden behind the Facebook page (same technique as Ras Clone's AI group chat)
    private ChatGptWeb ai;
    private FrameLayout aiLayer, popupLayer;
    private TextView aiDone;
    private String filterJs;
    private SharedPreferences sp;

    // setting key, label, default
    private static final String[][] OPTS = {
        {"fbHideAds", "Block Ads (ad posts in the feed)", "1"},
        {"fbBlockVideoAds", "Block ads inside videos", "1"},
        {"fbHideReels", "Hide Reels", "1"},
        {"fbHideStories", "Hide Stories", "1"},
        {"fbHideSuggested", "Hide \"Suggested for you\" / \"People you may know\"", "1"},
        {"fbSaver", "Autoplay off & data saver", "0"},
        {"fbBlockTrackers", "Block trackers", "1"},
        {"fbDark", "Dark mode", "0"},
        {"fbDl", "Video download button (⬇)", "1"},
        {"fbAi", "🤖 AI button (comment / reply / caption / chat)", "1"},
        {"fbWordOn", "🔇 Word filter (hide posts with my words)", "0"},
        {"fbBgAudio", "🎧 Background audio (video sound keeps playing when you leave / lock)", "1"},
        {"fbAiHide", "🧠 AI clickbait / rage-bait hide (uses more AI)", "0"}
    };

    /**
     * Called by the YouTube screen once YouTube has loaded: builds the Facebook page in the background (same WebView that
     * onCreate reuses), so opening Facebook later shows the real feed at once - no placeholder cards / splash.
     * Only for people who already used Facebook mode (no extra data for everyone else).
     */
    static void preload(android.content.Context ctx) {
        try {
            final android.content.Context app = ctx.getApplicationContext();
            SharedPreferences p = app.getSharedPreferences("ytp", MODE_PRIVATE);
            if (KEPT != null || ALIVE || !p.getBoolean("fbUsed", false) || Kids.on(app)) return;
            MutableContextWrapper w = new MutableContextWrapper(app);
            WebView v = new WebView(w);
            v.setBackgroundColor(p.getBoolean("fbDark", false) ? 0xFF18191A : Color.WHITE);
            WebSettings s = v.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setDatabaseEnabled(true);
            s.setMediaPlaybackRequiresUserGesture(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            s.setSupportZoom(false);
            s.setCacheMode(WebSettings.LOAD_DEFAULT);
            s.setUserAgentString(WebSettings.getDefaultUserAgent(app).replace("; wv", "").replaceAll("\\s+Version/[0-9.]+", ""));
            CookieManager.getInstance().setAcceptCookie(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(v, true);
            v.loadUrl(HOME);
            KEPT = v;
            KEPT_CTX = w;
            H.removeCallbacks(KILL);
            H.postDelayed(KILL, KEEP_MS);
        } catch (Throwable ignored) { }
    }

    private static class Bridge {
        @JavascriptInterface public void atTop(boolean v) { atTop = v; }
        @JavascriptInterface public void bgState(final boolean playing, final String title) {   // a Facebook video started / paused
            final FacebookActivity a = CUR;
            if (a != null) a.runOnUiThread(() -> a.onBgState(playing, title));
        }
        @JavascriptInterface public void watched(final String url, final String title, final String author, final String thumb) {   // a video played 10+ seconds
            final FacebookActivity a = CUR;
            if (a != null && url != null && url.startsWith("http")) WatchStore.add(a.getApplicationContext(), url, title, author, thumb);
        }
        @JavascriptInterface public void aiComment() {                      // 🤖 button inside the comment box
            final FacebookActivity a = CUR;
            if (a != null) a.runOnUiThread(a::aiComment);
        }
        @JavascriptInterface public void aiWarm() {                         // a comment box is open: get ChatGPT ready in the background
            final FacebookActivity a = CUR;
            if (a != null) a.runOnUiThread(a::warmAi);
        }
        @JavascriptInterface public void aiLogin() {                        // long-press on 🤖: ChatGPT login
            final FacebookActivity a = CUR;
            if (a != null) a.runOnUiThread(a::showAiLogin);
        }
        @JavascriptInterface public void aiMenu() {                         // long-press on 🤖: tone / language / TL;DR / scam / fact-check
            final FacebookActivity a = CUR;
            if (a != null) a.runOnUiThread(a::showAiMenu);
        }
        @JavascriptInterface public void classify(final String json) {      // feed posts for the AI clickbait filter
            final FacebookActivity a = CUR;
            if (a != null) a.runOnUiThread(() -> a.classifyBatch(json));
        }
        @JavascriptInterface public void youtube() {                         // the YouTube button that replaces Marketplace
            final FacebookActivity a = CUR;
            if (a != null) a.runOnUiThread(a::switchToYouTube);
        }
        @JavascriptInterface public void download(final String url) {       // the ⬇ button over a video
            final FacebookActivity a = CUR;
            if (a != null) a.runOnUiThread(() -> a.saveVideo(url));
        }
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
        CUR = this;
        getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("fbUsed", true).apply();   // from now on YouTube preloads Facebook in the background
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);
        setContentView(root);
        try {
            getWindow().setStatusBarColor(Color.WHITE);
            getWindow().setNavigationBarColor(Color.WHITE);
            if (Build.VERSION.SDK_INT >= 26) root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            else if (Build.VERSION.SDK_INT >= 23) root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        } catch (Exception ignored) { }

        final boolean reused = KEPT != null;
        if (reused) {
            H.removeCallbacks(KILL);
            web = KEPT;
            ctxWrap = KEPT_CTX;
            KEPT = null;
            KEPT_CTX = null;
            ctxWrap.setBaseContext(this);
            if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
        } else {
            ctxWrap = new MutableContextWrapper(this);
            web = new WebView(ctxWrap);
        }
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
        if (!reused) {                                          // placeholder cards instead of a white screen on the first load
            skel = new SkeletonView(this);
            skel.setLook(opt("fbDark", "0"));
            FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-1, -1);
            root.addView(skel, sl);
        }

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);       // Facebook starts the video after a short load; a gesture requirement made it stay paused until a second tap. 'Autoplay off' is handled in fb-filter.js
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setSupportZoom(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(WebSettings.getDefaultUserAgent(this).replace("; wv", "").replaceAll("\\s+Version/[0-9.]+", ""));
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.addJavascriptInterface(new Bridge(), "FbBridge");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if ((sp.getBoolean("fbBlockTrackers", true) && isTracker(r.getUrl()))
                    || (sp.getBoolean("fbBlockVideoAds", true) && isVideoAdRequest(r.getUrl())))
                    return new WebResourceResponse("text/plain", "UTF-8", 204, "No Content", new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
                return null;
            }

            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
                atTop = true;
                injectFilter();
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                CookieManager.getInstance().flush();           // keep the Facebook login on disk (survives app update / process kill)
                swipe.setRefreshing(false);
                hideSkeleton();
                injectFilter();
                v.postDelayed(() -> injectFilter(), 1200);      // first load: Facebook draws the banner / tab bar after the page is "finished"
                v.postDelayed(() -> injectFilter(), 3500);
            }

            @Override
            public void doUpdateVisitedHistory(WebView v, String url, boolean isReload) {
                atTop = true;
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
            public void onProgressChanged(WebView v, int progress) {
                if (progress >= 60) hideSkeleton();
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
        web.setOnLongClickListener(v -> {                      // long-press a photo: save to gallery / share
            WebView.HitTestResult hr = web.getHitTestResult();
            int t = hr.getType();
            String u = hr.getExtra();
            if ((t == WebView.HitTestResult.IMAGE_TYPE || t == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)
                && u != null && (u.startsWith("http://") || u.startsWith("https://"))) {
                imageDialog(u);
                return true;
            }
            return false;
        });

        buildDrawer();
        applyTheme();
        if (reused) {
            web.onResume();
            injectFilter();                                     // the page was loaded in the background: filters / YouTube button / no progress bar now
            web.postDelayed(() -> injectFilter(), 600);
            web.postDelayed(() -> injectFilter(), 2500);
        }
        else if (b != null) web.restoreState(b);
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
            + ",saver:" + opt("fbSaver", "0") + ",dark:" + opt("fbDark", "0") + ",dl:" + opt("fbDl", "1") + ",vads:" + opt("fbBlockVideoAds", "1")
            + ",bgAudio:" + opt("fbBgAudio", "1") + ",ai:" + opt("fbAi", "1") + ",wordsOn:" + opt("fbWordOn", "0") + ",words:" + wordsJson() + ",aiHide:" + opt("fbAiHide", "0") + "};";
        web.evaluateJavascript(cfg + filterJs, null);
    }

    /** requests that only exist to fetch ad breaks for videos */
    static boolean isVideoAdRequest(Uri u) {
        String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
        if (!(h.endsWith("facebook.com") || h.endsWith("fbcdn.net") || h.endsWith("fbsbx.com"))) return false;
        String x = ((u.getPath() == null ? "" : u.getPath()) + "?" + (u.getQuery() == null ? "" : u.getQuery())).toLowerCase(Locale.ROOT);
        return x.contains("adbreak") || x.contains("ad_break") || x.contains("instream_ad") || x.contains("instream-ad") || x.contains("/ads/instream");
    }

    static boolean isTracker(Uri u) {
        String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
        String p = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.ROOT);
        if (h.equals("pixel.facebook.com")) return true;
        if (h.equals("connect.facebook.net") && p.contains("fbevents")) return true;
        if ((h.equals("www.facebook.com") || h.equals("m.facebook.com") || h.equals("web.facebook.com")) && (p.equals("/tr") || p.equals("/tr/"))) return true;
        String[] bad = {"google-analytics.com", "googletagmanager.com", "doubleclick.net", "googlesyndication.com",
                        "googleadservices.com", "scorecardresearch.com", "hotjar.com"};
        for (String b : bad) if (h.equals(b) || h.endsWith("." + b)) return true;
        return false;
    }

    /** ⬇ over a video: hands the link to the same offline saver as Share -> Save offline */
    private void saveVideo(String raw) {
        String u = ExternalResolver.firstUrl(raw == null ? "" : raw);
        if (u == null || !ExternalResolver.looksSavable(u)) {
            Toast.makeText(this, "Open the video (tap it) first, then tap ⬇", Toast.LENGTH_LONG).show();
            return;
        }
        android.content.Context app = getApplicationContext();
        Notifs.init(app);
        YtSaver.restore(app);
        ShareSaveActivity.begin(app, u);
    }

    // ── 🤖 AI comment: reads the open post + the last 10 comments, ChatGPT (hidden) writes a comment ──
    private static String jsStr(String v) {
        try {
            Object o = new JSONTokener(v).nextValue();
            return o == null || o == JSONObject.NULL ? "" : String.valueOf(o);
        } catch (Exception e) { return ""; }
    }

    private ChatGptWeb ai() {
        if (ai == null) {
            aiLayer = new FrameLayout(this);
            root.addView(aiLayer, 0, new FrameLayout.LayoutParams(-1, -1));   // behind the Facebook page, so it works in the background
            popupLayer = new FrameLayout(this);
            popupLayer.setVisibility(View.GONE);
            root.addView(popupLayer, new FrameLayout.LayoutParams(-1, -1));
            ai = new ChatGptWeb(this, aiLayer, popupLayer);
        }
        return ai;
    }

    private void showAiLogin() {
        ChatGptWeb a = ai();
        a.start(java.util.Collections.singletonList(AiProvider.id(sp)));
        a.show(AiProvider.id(sp));
        aiLayer.bringToFront();
        popupLayer.bringToFront();
        if (aiDone == null) {
            aiDone = new TextView(this);
            aiDone.setText("✓ " + AiProvider.name(sp) + " login hoye gese");
            aiDone.setTextColor(Color.WHITE);
            aiDone.setTextSize(13);
            aiDone.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            aiDone.setGravity(Gravity.CENTER);
            aiDone.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
            aiDone.setBackground(Ui.round(this, 0xF01877F2, 18));
            aiDone.setOnClickListener(v -> hideAiLogin());
            FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, Ui.dp(this, 36), Gravity.TOP | Gravity.END);
            l.setMargins(0, Ui.dp(this, 10), Ui.dp(this, 10), 0);
            root.addView(aiDone, l);
        }
        aiDone.bringToFront();
    }

    private void hideAiLogin() {
        if (ai == null) return;
        ai.quietAll();
        ai.closePopup();
        root.removeView(aiLayer);
        root.addView(aiLayer, 0, new FrameLayout.LayoutParams(-1, -1));        // back behind the Facebook page
        if (aiDone != null) { root.removeView(aiDone); aiDone = null; }
        ai.flush();
        Toast.makeText(this, AiProvider.name(sp) + " login save hoyeche. Ekhon post e 🤖 chapo", Toast.LENGTH_LONG).show();
    }

    private final java.util.concurrent.atomic.AtomicBoolean aiLock = new java.util.concurrent.atomic.AtomicBoolean(false);
    private volatile long aiBadUntil;

    private static final String[][] TONES = {
        {"natural", "Natural (default)"}, {"funny", "Funny"}, {"formal", "Formal"},
        {"short", "Short"}, {"support", "Supportive"}, {"question", "Ask a question"}
    };
    private static final String[][] LANGS = {
        {"auto", "Auto (post er moto)"}, {"bn", "Bangla"}, {"en", "English"}, {"mix", "Bangla + English mix"}
    };

    private int dlg() {
        return opt("fbDark", "0") ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
    }

    private void aiToast(String m) { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); }

    private String styleLine() {
        String t = sp.getString("fbTone", "natural"), l = sp.getString("fbLang", "auto");
        StringBuilder s = new StringBuilder();
        if (t.equals("funny")) s.append("Tone: light, witty and funny, never mean. ");
        else if (t.equals("formal")) s.append("Tone: polite and formal. ");
        else if (t.equals("short")) s.append("Tone: very short, 5-12 words. ");
        else if (t.equals("support")) s.append("Tone: warm, encouraging and supportive. ");
        else if (t.equals("question")) s.append("Tone: end with one genuine, relevant question. ");
        if (l.equals("bn")) s.append("Language: Bangla script only. ");
        else if (l.equals("en")) s.append("Language: English only. ");
        else if (l.equals("mix")) s.append("Language: natural mix of Bangla and English. ");
        if (s.length() > 0) s.insert(0, "\nStyle settings (these override any earlier length/language instruction): ");
        return s.toString();
    }

    private void aiComment() { aiAction("auto"); }

    /** act: auto (comment / reply / caption / chat reply by what is open), tldr, bn, bday, scam, fact */
    private void aiAction(final String act) {
        if (web == null) return;
        if (aiLock.get()) { aiToast("AI ekhon bishto, ektu por abar chapo"); return; }
        web.evaluateJavascript(aiJs() + ";window.__ytpGrab()", v -> {
            try { handleGrab(act, new JSONObject(jsStr(v))); }
            catch (Exception e) { aiToast("Post porte parini, abar chesta koro"); }
        });
    }

    private static String chatText(JSONArray chat, String tail) {
        StringBuilder sb = new StringBuilder();
        if (chat != null && chat.length() > 0) {
            for (int i = 0; i < chat.length(); i++) sb.append("- ").append(chat.optString(i).replace('\n', ' ')).append("\n");
        } else if (tail != null) sb.append(tail);
        return sb.toString().trim();
    }

    private static String pageText(String post, JSONArray comments, String tail) {
        StringBuilder sb = new StringBuilder("POST:\n").append(post).append("\n");
        if (comments != null && comments.length() > 0) {
            sb.append("\nCOMMENTS:\n");
            for (int i = 0; i < comments.length(); i++) sb.append(i + 1).append(". ").append(comments.optString(i).replace('\n', ' ')).append("\n");
        } else if (tail != null && !tail.isEmpty()) sb.append("\nEND OF PAGE (comments may be in here, ignore menu text):\n").append(tail).append("\n");
        return sb.toString().trim();
    }

    private void handleGrab(String act, JSONObject o) {
        String mode = o.optString("mode", "comment");
        String post = o.optString("post").trim();
        String tail = o.optString("tail");
        String target = o.optString("target").trim();
        String boxText = o.optString("boxText").trim();
        JSONArray comments = o.optJSONArray("comments");
        JSONArray chat = o.optJSONArray("chat");
        JSONArray links = o.optJSONArray("links");
        boolean isChat = "chat".equals(mode);
        String st = styleLine();

        if ("auto".equals(act) && "compose".equals(mode)) {          // post caption writer: polish what is typed, or write from a topic
            if (boxText.length() >= 3) runTask("Polish this Facebook post I wrote. Keep my meaning and my language, fix grammar, make it natural and engaging, no hashtags unless I used them. Reply with ONLY the post text.\n\n" + boxText + st, true, this::fillComment);
            else askTopic(st);
            return;
        }
        String content = isChat ? chatText(chat, tail) : pageText(post, comments, tail);
        if (content.length() < 15) { aiToast("Age post / chat ta khulo, tarpor abar chapo"); return; }

        switch (act) {
            case "tldr":
                runTask("Summarize the following in Bangla (Bangla script): 3-4 short bullet points, and the main opinions in the comments if there are any. Reply with ONLY the summary.\n\n" + content, false, r -> showResult("📝 TL;DR", r));
                return;
            case "bn":
                runTask("Translate the following into simple Bangla (Bangla script) and explain what it means. If it is already Bangla, say so and give a one-line gist. Reply with ONLY the Bangla text.\n\n" + content, false, r -> showResult("🔤 Bangla te", r));
                return;
            case "scam": {
                StringBuilder lk = new StringBuilder();
                if (links != null) for (int i = 0; i < links.length(); i++) lk.append(links.optString(i)).append("\n");
                runTask("Is the following likely a scam, phishing or fraud? You cannot open links, so judge from the text and the link patterns. Answer in Bangla: first line the verdict (Scam / Suspicious / Probably safe), then 2-4 short reasons, then what I should do.\n\n" + content
                    + (lk.length() > 0 ? "\n\nLINKS:\n" + lk : ""), false, r -> showResult("🛡 Scam check", r));
                return;
            }
            case "fact":
                runTask("Fact-check the main claim(s) in the following. Answer in Bangla. For each claim: Sotti / Mithya / Mishro / Jachai kora jay ni, with a short reason. Say clearly when you are unsure or your information may be outdated.\n\n" + content, false,
                    r -> showResult("🔎 Fact-check", r + "\n\n⚠ " + AiProvider.name(sp) + " e browsing off thakle vul dite pare — jachai korun (nirbhorjogyo source dekhun)."));
                return;
            case "bday":
                runTask("This is a friend's birthday post. Write a warm, personal birthday wish as a comment (1-3 sentences), using the person's first name if it appears in the post. Reply with ONLY the comment text.\n\n" + content + st, true, this::fillComment);
                return;
            default:
                break;
        }
        if (isChat) {
            runTask("Below are the last messages of a chat (oldest to newest; the last one is most likely from the other person). Suggest ONE reply I can send. Match the chat's language and tone, sound like a real person, 1-2 short sentences, no AI-sounding phrases. Reply with ONLY the message text.\n\n" + content + st, true, this::fillComment);
            return;
        }
        if (post.length() < 15) { aiToast("Post ta age khulo, tarpor 🤖 chapo"); return; }
        String p = buildPrompt(post, comments, tail);
        if ("reply".equals(mode) && !target.isEmpty())
            p += "\nIMPORTANT: this is a REPLY. I am replying to this specific comment, so write the reply to THAT comment (use the rest of the thread as context):\n\"" + target.replace('\n', ' ') + "\"";
        runTask(p + st, true, this::fillComment);
    }

    private void askTopic(final String st) {
        final EditText et = new EditText(this);
        et.setHint("Ki niye post? (topic)");
        et.setMinLines(2);
        new AlertDialog.Builder(this, dlg()).setTitle("✍ Caption writer").setView(et)
            .setPositiveButton("Likho", (d, w) -> {
                String t = et.getText().toString().trim();
                if (t.isEmpty()) return;
                runTask("Write a Facebook post caption about this topic: " + t + "\nNatural, engaging, 1-3 sentences, at most one emoji, no hashtags. Reply with ONLY the caption." + st, true, this::fillComment);
            })
            .setNegativeButton("Cancel", null).show();
    }

    /** summary of the video on screen, from its subtitles (if the player has any) and the post text; ChatGPT cannot watch the video itself */
    private void videoSummary() {
        if (web == null) return;
        if (aiLock.get()) { aiToast("AI ekhon bishto, ektu por abar chapo"); return; }
        web.evaluateJavascript(aiJs() + ";window.__ytpGrabVideo()", v -> {
            try {
                JSONObject o = new JSONObject(jsStr(v));
                if (!o.optBoolean("has")) { aiToast("Age video ta screen e ano (chalao), tarpor abar chapo"); return; }
                String cues = o.optString("cues").trim(), post = o.optString("post").trim();
                if (cues.length() < 30 && post.length() < 40) { aiToast("Video r caption / subtitle paini. Video ta ekbar chalie abar chapo"); return; }
                final boolean sub = cues.length() >= 30;
                runTask("Summarize this video in Bangla (Bangla script), 3-5 short bullet points. Use ONLY the subtitles and the post text below; you cannot watch the video. "
                    + "If there is not enough information, say so instead of guessing. Reply with ONLY the summary.\n\n"
                    + (sub ? "SUBTITLES:\n" + cues + "\n\n" : "") + "POST TEXT:\n" + post, false,
                    r -> showResult("🎬 Video summary", r + "\n\n⚠ Video sorasori dekha hoyni — " + (sub ? "subtitle o post er lekhar upor" : "shudhu post er lekhar upor") + " based."));
            } catch (Exception e) { aiToast("Video porte parini, abar chesta koro"); }
        });
    }

    /** long-press a photo -> read the text in it with ChatGPT (image is shrunk first so the upload stays small) */
    private void ocrImage(final String url) {
        if (aiLock.get()) { aiToast("AI ekhon bishto, ektu por abar chapo"); return; }
        Toast.makeText(this, "Chhobi nichhi…", Toast.LENGTH_SHORT).show();
        final String ua = web.getSettings().getUserAgentString();
        final String cookie = CookieManager.getInstance().getCookie(url);
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setRequestProperty("User-Agent", ua);
                if (cookie != null) c.setRequestProperty("Cookie", cookie);
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        bo.write(buf, 0, n);
                        if (bo.size() > 25 * 1024 * 1024) throw new Exception("too big");
                    }
                }
                byte[] raw = bo.toByteArray();
                android.graphics.BitmapFactory.Options bo1 = new android.graphics.BitmapFactory.Options();
                bo1.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length, bo1);
                int ss = 1;
                while (Math.max(bo1.outWidth, bo1.outHeight) / (ss * 2) >= 1280) ss *= 2;
                android.graphics.BitmapFactory.Options bo2 = new android.graphics.BitmapFactory.Options();
                bo2.inSampleSize = ss;
                android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length, bo2);
                if (bm == null) throw new Exception("decode");
                ByteArrayOutputStream jo = new ByteArrayOutputStream();
                bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, jo);
                final String b64 = android.util.Base64.encodeToString(jo.toByteArray(), android.util.Base64.NO_WRAP);
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    runTask("Read ALL the text in this image exactly as written (Bangla and/or English), keep the line breaks. Reply with ONLY the text. If there is no text, reply: কোনো লেখা পাওয়া যায়নি", false,
                        r -> showResult("📖 Chhobi r lekha", r), b64);
                });
            } catch (Exception e) {
                toast("Chhobi nite parini");
            }
        }).start();
    }

    private void showResult(final String title, final String body) {
        new AlertDialog.Builder(this, dlg()).setTitle(title).setMessage(body)
            .setPositiveButton("Copy", (d, w) -> {
                try { ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("ai", body)); } catch (Exception ignored) { }
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Close", null).show();
    }

    /** long-press on 🤖, or the sidebar: tone, language and the extra AI tools */
    private void showAiMenu() {
        String tn = "", ln = "";
        for (String[] t : TONES) if (t[0].equals(sp.getString("fbTone", "natural"))) tn = t[1];
        for (String[] l : LANGS) if (l[0].equals(sp.getString("fbLang", "auto"))) ln = l[1];
        final String[] items = {"🎭 Tone: " + tn, "🌐 Language: " + ln, "📝 TL;DR (post / thread)", "🔤 Bangla te bujhao", "🎂 Birthday wish",
                                "🛡 Scam check", "🔎 Fact-check", "🎬 Video summary", "🧩 AI provider: " + AiProvider.name(sp), "🔑 AI login (" + AiProvider.name(sp) + ")"};
        new AlertDialog.Builder(this, dlg()).setTitle("🤖 AI").setItems(items, (d, w) -> {
            switch (w) {
                case 0: pickPref("🎭 Tone", TONES, "fbTone", "natural"); break;
                case 1: pickPref("🌐 Language", LANGS, "fbLang", "auto"); break;
                case 2: aiAction("tldr"); break;
                case 3: aiAction("bn"); break;
                case 4: aiAction("bday"); break;
                case 5: aiAction("scam"); break;
                case 6: aiAction("fact"); break;
                case 7: videoSummary(); break;
                case 8: pickProvider(); break;
                default: showAiLogin();
            }
        }).show();
    }

    /** ChatGPT / Gemini / Claude: after switching, the new AI needs one login (and its page is loaded in the background) */
    // ── 🎧 Background audio ──
    private volatile boolean bgPlaying;

    private void onBgState(boolean playing, String title) {
        bgPlaying = playing;
        if (!opt("fbBgAudio", "1")) return;
        if (playing || FbAudioService.running) FbAudioService.update(getApplicationContext(), title, playing);
    }

    static void bgToggle() {
        final FacebookActivity a = CUR;
        if (a != null) a.runOnUiThread(() -> { if (a.web != null) a.web.evaluateJavascript("window.__ytpBgToggle&&window.__ytpBgToggle()", null); });
    }

    static void bgPause() {
        final FacebookActivity a = CUR;
        if (a != null) a.runOnUiThread(() -> { if (a.web != null) a.web.evaluateJavascript("window.__ytpBgPause&&window.__ytpBgPause()", null); });
    }

    private void toggleBgAudio() {
        boolean now = !opt("fbBgAudio", "1");
        sp.edit().putBoolean("fbBgAudio", now).apply();
        if (!now) { bgPlaying = false; FbAudioService.stop(getApplicationContext()); }
        injectFilter();
        Toast.makeText(this, now ? "Background audio ON: video chalale lock korleo sound cholbe" : "Background audio OFF", Toast.LENGTH_LONG).show();
    }

    // ── 🕘 Watch history: own screen (thumbnails, grouped by day); tapping a video comes back here and opens it ──
    private static final int REQ_WATCH = 9411;

    private void showWatchHistory() {
        startActivityForResult(new Intent(this, WatchHistoryActivity.class), REQ_WATCH);
    }

    private void pickProvider() {
        String cur = AiProvider.id(sp);
        String[] names = new String[AiProvider.ALL.length];
        int idx = 0;
        for (int i = 0; i < names.length; i++) { names[i] = AiProvider.ALL[i][1]; if (AiProvider.ALL[i][0].equals(cur)) idx = i; }
        new AlertDialog.Builder(this, dlg()).setTitle("🧩 AI provider").setSingleChoiceItems(names, idx, (d, w) -> {
            sp.edit().putString(AiProvider.KEY, AiProvider.ALL[w][0]).apply();
            d.dismiss();
            aiWarmed = false;
            Toast.makeText(this, names[w] + " select kora hoyeche. Prothom bar login lagbe (🔑 AI login)", Toast.LENGTH_LONG).show();
            warmAi();
        }).show();
    }

    private void pickPref(String title, final String[][] opts, final String key, String def) {
        String cur = sp.getString(key, def);
        String[] names = new String[opts.length];
        int idx = 0;
        for (int i = 0; i < opts.length; i++) { names[i] = opts[i][1]; if (opts[i][0].equals(cur)) idx = i; }
        new AlertDialog.Builder(this, dlg()).setTitle(title).setSingleChoiceItems(names, idx, (d, w) -> {
            sp.edit().putString(key, opts[w][0]).apply();
            d.dismiss();
            Toast.makeText(this, "Save hoyeche: " + opts[w][1], Toast.LENGTH_SHORT).show();
        }).show();
    }

    private void showWordList() {
        final EditText et = new EditText(this);
        et.setText(sp.getString("fbWords", ""));
        et.setHint("Ek line e ekta shobdo (ba comma diye)");
        et.setMinLines(4);
        et.setGravity(Gravity.TOP);
        new AlertDialog.Builder(this, dlg()).setTitle("🔇 Word filter list").setView(et)
            .setPositiveButton("Save", (d, w) -> {
                sp.edit().putString("fbWords", et.getText().toString()).putBoolean("fbWordOn", true).apply();
                injectFilter();
                if (web != null) web.reload();
            })
            .setNegativeButton("Cancel", null).show();
    }

    private JSONArray wordsJson() {
        JSONArray a = new JSONArray();
        for (String w : sp.getString("fbWords", "").split("[,\\n]")) {
            String t = w.trim().toLowerCase(Locale.ROOT);
            if (t.length() >= 2) a.put(t);
        }
        return a;
    }

    /** classifies a few feed posts with the hidden ChatGPT and tells the page which ones to hide */
    private void classifyBatch(String json) {
        final JSONArray ids = new JSONArray();
        StringBuilder sb = new StringBuilder();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.getJSONObject(i);
                ids.put(p.getInt("id"));
                sb.append(p.getInt("id")).append(" | ").append(p.optString("t").replace('\n', ' ')).append("\n");
            }
        } catch (Exception e) { return; }
        final String sent = ids.toString();
        if (!opt("fbAiHide", "0") || android.os.SystemClock.uptimeMillis() < aiBadUntil || !aiLock.compareAndSet(false, true)) { aiDone("[]", sent, false); return; }
        final String prompt = "Below are Facebook feed posts, one per line as: id | text. Return ONLY a JSON array with the ids of posts that are clickbait, rage-bait, outrage-farming or engagement-bait (like [2,5]). "
            + "Return [] if none. Be conservative: normal news, personal posts, jokes and ordinary opinions are NOT clickbait.\n\n" + sb;
        final ChatGptWeb a = ai();
        new Thread(() -> {
            ChatGptWeb.Alive alive = () -> !isFinishing();
            String[] err = {""};
            String pe = a.prepare(AiProvider.id(sp), alive);
            String reply = pe == null ? a.ask(AiProvider.id(sp), prompt, err, alive) : null;
            String hide = "[]";
            boolean ok = reply != null && !reply.trim().isEmpty();
            if (!ok) aiBadUntil = android.os.SystemClock.uptimeMillis() + 5 * 60 * 1000L;     // not logged in / failed: stop trying for 5 minutes
            else {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[[0-9,\\s]*\\]").matcher(reply);
                while (m.find()) hide = m.group();
            }
            final String h = hide;
            final boolean okk = ok;
            runOnUiThread(() -> { aiLock.set(false); aiDone(h, sent, okk); });
        }).start();
    }

    private void aiDone(String hide, String sent, boolean ok) {
        if (web != null) web.evaluateJavascript("window.__ytpAiDone&&window.__ytpAiDone(" + hide + "," + sent + "," + ok + ")", null);
    }

    private static String buildPrompt(String post, JSONArray comments, String tail) {
        StringBuilder sb = new StringBuilder();
        sb.append("I want to leave a comment on a Facebook post. Below is the post and the last comments under it.\n\nPOST:\n").append(post).append("\n\n");
        if (comments != null && comments.length() > 0) {
            sb.append("LAST COMMENTS (oldest to newest):\n");
            for (int i = 0; i < comments.length(); i++) sb.append(i + 1).append(". ").append(comments.optString(i).replace('\n', ' ')).append("\n");
        } else if (tail != null && !tail.isEmpty()) {
            sb.append("END OF THE PAGE (the comments are somewhere in here, ignore buttons and menu text):\n").append(tail).append("\n");
        }
        sb.append("\nTask: read the whole post, understand what the last comments are saying (tone, opinions, questions), then write ONE comment that sounds like a real, smart young person from Bangladesh wrote it. ")
          .append("Length: medium, about 2-3 sentences (roughly 25-45 words). ")
          .append("Language: a natural mix of Bangla and English, the way educated Bangladeshis really type on Facebook (English words dropped naturally into Bangla sentences). ")
          .append("Use Bangla script if the post is in Bangla script, Banglish (Bangla in English letters) if the post is in Banglish, and mostly English if the post is English. ")
          .append("Make it feel human: casual and a bit opinionated, react to the point or to what others said, no formal or textbook tone, no AI-sounding phrases, no bullet points, at most one emoji. ")
          .append("If the post is a birthday post, write a personal birthday wish instead. ")
          .append("Be respectful: no hashtags, no links, no promotion, no personal attacks, no made-up facts. ")
          .append("Reply with ONLY the comment text, nothing else.");
        return sb.toString();
    }

    private boolean aiWarmed;
    private String aiJsCache;
    private long aiPartialAt;

    private String aiJs() {
        if (aiJsCache == null) aiJsCache = readAsset("fb-ai.js");
        return aiJsCache;
    }

    /** loads the hidden ChatGPT page once, so the first AI comment does not wait for it */
    private void warmAi() {
        if (aiWarmed || isFinishing()) return;
        aiWarmed = true;
        try { ai().start(java.util.Collections.singletonList(AiProvider.id(sp))); } catch (Exception ignored) { }
    }

    private static String tidy(String r) {
        return r == null ? "" : r.trim().replaceAll("^[\"“”']+|[\"“”']+$", "").trim();
    }

    /** words appear in the comment box while ChatGPT is still writing */
    private void typePartial(String text) {
        String c = tidy(text);
        long now = android.os.SystemClock.uptimeMillis();
        if (c.isEmpty() || web == null || now - aiPartialAt < 350) return;
        aiPartialAt = now;
        web.evaluateJavascript(aiJs() + ";window.__ytpPost(" + JSONObject.quote(c) + ", true)", null);
    }

    private void aiBtn(boolean busy) {
        if (web != null) web.evaluateJavascript("window.__ytpAiBusy&&window.__ytpAiBusy(" + busy + ")", null);
    }

    /** one AI job at a time. live = words stream into the open box; otherwise the result is handed to onOk (dialog) */
    private void runTask(final String prompt, final boolean live, final java.util.function.Consumer<String> onOk) {
        runTask(prompt, live, onOk, null);
    }

    private void runTask(final String prompt, final boolean live, final java.util.function.Consumer<String> onOk, final String imgB64) {
        if (!aiLock.compareAndSet(false, true)) { aiToast("AI ekhon bishto, ektu por abar chapo"); return; }
        aiBtn(true);                                           // the button itself shows the "buffering" ring
        if (!live) Toast.makeText(this, "AI bhabche…", Toast.LENGTH_SHORT).show();
        final ChatGptWeb a = ai();
        new Thread(() -> {
            ChatGptWeb.Alive alive = () -> !isFinishing();
            String[] err = {""};
            String reply = null;
            String pe = a.prepare(AiProvider.id(sp), alive);
            if (pe == null && imgB64 != null) pe = a.attachImage(AiProvider.id(sp), imgB64, "image/jpeg", alive);
            if (pe == null) reply = live ? a.ask(AiProvider.id(sp), prompt, err, alive, p -> typePartial(p)) : a.ask(AiProvider.id(sp), prompt, err, alive);
            else err[0] = pe;
            final String r = reply == null ? null : (live ? tidy(reply) : reply.trim());
            final String e = err[0];
            runOnUiThread(() -> {
                aiLock.set(false);
                aiBtn(false);
                if (isFinishing()) return;
                if (r == null || r.isEmpty()) aiError(e);
                else onOk.accept(r);
            });
        }).start();
    }

    private void aiError(String msg) {
        new AlertDialog.Builder(this, opt("fbDark", "0") ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setTitle(AiProvider.name(sp) + " theke uttor ashe ni")
            .setMessage((msg == null || msg.isEmpty() ? "Unknown error" : msg) + "\n\nProthom bar " + AiProvider.name(sp) + " e login lagbe (🤖 button e long-press).")
            .setPositiveButton(AiProvider.name(sp) + " login", (d, w) -> showAiLogin())
            .setNegativeButton("Close", null)
            .show();
    }

    /** puts the AI comment into the comment box; it is NOT sent, the person taps Send */
    private void fillComment(String text) {
        if (text == null || text.isEmpty() || web == null) return;
        try {                                                  // copy too, in case the comment box cannot be found
            ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("comment", text));
        } catch (Exception ignored) { }
        web.evaluateJavascript(readAsset("fb-ai.js") + ";window.__ytpPost(" + JSONObject.quote(text) + ", true)", v -> {
            if (!"typed".equals(jsStr(v)))
                Toast.makeText(this, "Comment box paini. Comment copy kora ache, box e paste koro", Toast.LENGTH_LONG).show();
        });
    }

    private void hideSkeleton() {
        if (skel != null) { root.removeView(skel); skel = null; }
    }

    private void applyTheme() {
        boolean dk = opt("fbDark", "0");
        int bg = dk ? 0xFF18191A : Color.WHITE;
        root.setBackgroundColor(bg);
        if (web != null) web.setBackgroundColor(bg);
        try {
            getWindow().setStatusBarColor(bg);
            getWindow().setNavigationBarColor(dk ? 0xFF242526 : Color.WHITE);
            int f = dk ? 0 : (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            root.setSystemUiVisibility(f);
        } catch (Exception ignored) { }
        if (skel != null) skel.setLook(dk);
    }

    // ── long-press photo: save / share ──
    private void imageDialog(final String url) {
        new AlertDialog.Builder(this, opt("fbDark", "0") ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setItems(new String[]{"Save to gallery", "Share", "📖 Read text (OCR)"}, (d, which) -> {
                if (which == 2) { ocrImage(url); return; }
                if (which == 0) {
                    if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT < 29
                        && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
                        Toast.makeText(this, "Allow storage, then long-press the photo again", Toast.LENGTH_LONG).show();
                        return;
                    }
                    fetchImage(url, false);
                } else fetchImage(url, true);
            })
            .show();
    }

    private void toast(final String m) { runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_SHORT).show()); }

    private void fetchImage(final String url, final boolean share) {
        final String ua = web.getSettings().getUserAgentString();
        final String cookie = CookieManager.getInstance().getCookie(url);
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setRequestProperty("User-Agent", ua);
                if (cookie != null) c.setRequestProperty("Cookie", cookie);
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                String ct = c.getContentType() == null ? "image/jpeg" : c.getContentType().toLowerCase(Locale.ROOT);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        bo.write(buf, 0, n);
                        if (bo.size() > 25 * 1024 * 1024) throw new Exception("too big");
                    }
                }
                String ext = ct.contains("png") ? "png" : ct.contains("webp") ? "webp" : ct.contains("gif") ? "gif" : "jpg";
                String mime = ext.equals("jpg") ? "image/jpeg" : "image/" + ext;
                String name = "FB_" + System.currentTimeMillis() + "." + ext;
                byte[] data = bo.toByteArray();
                if (share) {
                    File dir = new File(getCacheDir(), "fbshare");
                    //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                    File f = new File(dir, name);
                    try (OutputStream o = new FileOutputStream(f)) { o.write(data); }
                    final android.net.Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
                    final String mm = mime;
                    runOnUiThread(() -> {
                        Intent i = new Intent(Intent.ACTION_SEND);
                        i.setType(mm);
                        i.putExtra(Intent.EXTRA_STREAM, uri);
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(i, "Share photo"));
                    });
                } else if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/YT Premium");
                    v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                    android.net.Uri u = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                    if (u == null) throw new Exception("insert failed");
                    try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(data); }
                    v.clear();
                    v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    getContentResolver().update(u, v, null, null);
                    toast("Saved to Pictures/YT Premium");
                } else {
                    File dir = new File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), "YT Premium");
                    //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                    File f = new File(dir, name);
                    try (OutputStream o = new FileOutputStream(f)) { o.write(data); }
                    android.media.MediaScannerConnection.scanFile(this, new String[]{f.getPath()}, new String[]{mime}, null);
                    toast("Saved to Pictures/YT Premium");
                }
            } catch (Exception e) {
                toast("Could not save the photo");
            }
        }).start();
    }

    // ── sidebar: swipe in from the left edge (settings, saved videos, YouTube) ──
    private void buildDrawer() {
        drawerLayer = new FrameLayout(this);
        drawerLayer.setVisibility(View.GONE);
        View scrim = new View(this);
        scrim.setBackgroundColor(0x88000000);
        scrim.setOnClickListener(v -> closeDrawer());
        drawerLayer.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setPadding(0, Ui.dp(this, 36), 0, Ui.dp(this, 12));
        drawerScroll = new ScrollView(this);
        drawerScroll.addView(drawerPanel, new ViewGroup.LayoutParams(-1, -2));
        drawerLayer.addView(drawerScroll, new FrameLayout.LayoutParams(Ui.dp(this, 290), -1, Gravity.START));
        root.addView(drawerLayer, new FrameLayout.LayoutParams(-1, -1));
    }

    private void fillDrawer() {
        boolean dk = opt("fbDark", "0");
        drawerPanel.removeAllViews();
        drawerPanel.setBackgroundColor(dk ? 0xFF242526 : Color.WHITE);
        drawerScroll.setBackgroundColor(dk ? 0xFF242526 : Color.WHITE);
        TextView t = new TextView(this);
        t.setText("Facebook mode");
        t.setTextSize(18);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setTextColor(dk ? 0xFFE4E6EB : 0xFF050505);
        t.setPadding(Ui.dp(this, 22), 0, Ui.dp(this, 16), Ui.dp(this, 14));
        drawerPanel.addView(t, new LinearLayout.LayoutParams(-1, -2));
        drawerItem("🏠   Home", () -> { if (web != null) web.loadUrl(HOME); }, dk);
        drawerToggle("fbHideAds", "🚫   Block ads (posts)", dk);
        drawerToggle("fbBlockVideoAds", "🚫   Block video ads", dk);
        drawerItem("🕘   Watch history", this::showWatchHistory, dk);
        drawerItem("🎧   Background audio: " + (opt("fbBgAudio", "1") ? "ON" : "OFF"), this::toggleBgAudio, dk);
        drawerItem("📁   Saved videos", () -> startActivity(new Intent(this, SavedActivity.class)), dk);
        drawerItem("▶   YouTube", this::switchToYouTube, dk);
        drawerItem("✈   Telegram", () -> openWebApp("Telegram", "https://web.telegram.org/k/", false, "telegram.org,t.me"), dk);
        drawerItem("💬   WhatsApp", () -> openWebApp("WhatsApp", "https://web.whatsapp.com/", true, "whatsapp.com,whatsapp.net"), dk);
        drawerItem("📲   Home shortcut: Facebook", () -> Shortcuts.pin(this, true), dk);
        drawerItem("📲   Home shortcut: YouTube", () -> Shortcuts.pin(this, false), dk);
        drawerItem("📲   Home shortcut: Telegram", () -> Shortcuts.pinWeb(this, false), dk);
        drawerItem("📲   Home shortcut: WhatsApp", () -> Shortcuts.pinWeb(this, true), dk);
        drawerToggle("fbAi", "🤖   AI button", dk, "1");
        drawerItem("🤖   AI menu (tone, language, tools)", this::showAiMenu, dk);
        drawerItem("📝   TL;DR (open post / thread)", () -> aiAction("tldr"), dk);
        drawerItem("🔤   Bangla te bujhao", () -> aiAction("bn"), dk);
        drawerItem("🛡   Scam check", () -> aiAction("scam"), dk);
        drawerItem("🔎   Fact-check", () -> aiAction("fact"), dk);
        drawerItem("🎬   Video summary", this::videoSummary, dk);
        drawerToggle("fbWordOn", "🔇   Word filter", dk, "0");
        drawerItem("🔇   Word filter list", this::showWordList, dk);
        drawerToggle("fbAiHide", "🧠   AI clickbait hide", dk, "0");
        drawerItem("🧩   AI provider: " + AiProvider.name(sp), this::pickProvider, dk);
        drawerItem("🔑   AI login (" + AiProvider.name(sp) + ")", this::showAiLogin, dk);
        drawerItem("⚙   Settings", this::showSettings, dk);
    }

    /** a sidebar switch that stays open so the change is visible; turning it OFF reloads so the hidden posts come back */
    private void drawerToggle(final String key, final String label, final boolean dk) { drawerToggle(key, label, dk, "1"); }

    private void drawerToggle(final String key, final String label, final boolean dk, final String def) {
        final TextView it = new TextView(this);
        it.setTextSize(16);
        it.setPadding(Ui.dp(this, 22), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        final Runnable paint = () -> {
            boolean on = opt(key, def);
            it.setText(label + (on ? ": ON" : ": OFF"));
            it.setTextColor(on ? (dk ? 0xFF4CD964 : 0xFF1A9E3A) : (dk ? 0xFFE4E6EB : 0xFF050505));
        };
        paint.run();
        it.setOnClickListener(v -> {
            sp.edit().putBoolean(key, !opt(key, def)).apply();
            paint.run();
            injectFilter();
            if (!opt(key, def) && web != null && !key.equals("fbAi")) web.reload();
        });
        drawerPanel.addView(it, new LinearLayout.LayoutParams(-1, -2));
    }

    private void drawerItem(String label, final Runnable r, boolean dk) {
        TextView it = new TextView(this);
        it.setText(label);
        it.setTextSize(16);
        it.setTextColor(dk ? 0xFFE4E6EB : 0xFF050505);
        it.setPadding(Ui.dp(this, 22), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        it.setOnClickListener(v -> { closeDrawer(); r.run(); });
        drawerPanel.addView(it, new LinearLayout.LayoutParams(-1, -2));
    }

    private void openDrawer() {
        if (drawerOpen || drawerLayer == null) return;
        fillDrawer();
        drawerOpen = true;
        drawerLayer.setVisibility(View.VISIBLE);
        drawerLayer.bringToFront();
        drawerScroll.setTranslationX(-Ui.dp(this, 290));
        drawerScroll.animate().translationX(0).setDuration(180).start();
    }

    private void closeDrawer() {
        if (!drawerOpen) return;
        drawerOpen = false;
        drawerScroll.animate().translationX(-Ui.dp(this, 290)).setDuration(150)
            .withEndAction(() -> { if (!drawerOpen) drawerLayer.setVisibility(View.GONE); }).start();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (!drawerOpen && customView == null) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    gx = ev.getRawX(); gy = ev.getRawY();
                    gTrack = gx <= Ui.dp(this, 30);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (gTrack) {
                        float dx = ev.getRawX() - gx, dy = Math.abs(ev.getRawY() - gy);
                        if (dx > Ui.dp(this, 56) && dx > dy * 1.5f) {
                            gTrack = false;
                            MotionEvent c = MotionEvent.obtain(ev);
                            c.setAction(MotionEvent.ACTION_CANCEL);
                            super.dispatchTouchEvent(c);
                            c.recycle();
                            openDrawer();
                            return true;
                        } else if (dy > Ui.dp(this, 20) && dy > dx) gTrack = false;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    gTrack = false;
                    break;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void showSettings() {
        final boolean[] on = new boolean[OPTS.length];
        String[] names = new String[OPTS.length];
        for (int i = 0; i < OPTS.length; i++) { on[i] = opt(OPTS[i][0], OPTS[i][2]); names[i] = OPTS[i][1]; }
        new AlertDialog.Builder(this, opt("fbDark", "0") ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setTitle("Facebook mode")
            .setMultiChoiceItems(names, on, (d, which, checked) -> on[which] = checked)
            .setPositiveButton("Apply", (d, w) -> {
                SharedPreferences.Editor e = sp.edit();
                for (int i = 0; i < OPTS.length; i++) e.putBoolean(OPTS[i][0], on[i]);
                e.apply();
                applyTheme();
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

    /** web version of another app in its own full-screen WebView (login is kept in the WebView) */
    private void openWebApp(String title, String url, boolean desktop, String hosts) {
        Intent i = new Intent(this, WebAppActivity.class);
        i.putExtra("title", title).putExtra("url", url).putExtra("desktop", desktop).putExtra("hosts", hosts);
        startActivity(i);
    }

    private void switchToYouTube() {
        getSharedPreferences("ytp", MODE_PRIVATE).edit().putBoolean("fbMode", false).apply();
        Intent yi = new Intent(this, MainActivity.class);       // singleTask: reuses YouTube if it is open (also when Facebook was started from its own home shortcut)
        yi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        yi.putExtra("ytp_open", "yt");
        keepOnDestroy = true;
        startActivity(yi);                                  // keep the page alive so Facebook comes back instantly
        finish();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE) {
            if (chooser != null) chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            chooser = null;
            return;
        }
        if (req == REQ_WATCH) {
            String u = (res == RESULT_OK && data != null) ? data.getStringExtra("url") : null;
            if (u != null && u.startsWith("http") && web != null) web.loadUrl(u);
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onBackPressed() {
        if (drawerOpen) { closeDrawer(); return; }
        if (aiDone != null) { if (ai != null && ai.onBack(AiProvider.id(sp))) return; hideAiLogin(); return; }
        if (customView != null) { chrome.onHideCustomView(); return; }
        if (web != null && web.canGoBack()) { web.goBack(); return; }
        finishAffinity();                                      // Facebook mode stays the choice for the next launch
    }

    @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); if (web != null) web.saveState(out); }
    @Override protected void onPause() {
        // a video is playing and Background audio is ON: leave the page running, the foreground service keeps it alive (also with the screen locked)
        if (web != null && !(opt("fbBgAudio", "1") && bgPlaying)) web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }
    @Override protected void onStop() { CookieManager.getInstance().flush(); super.onStop(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }

    @Override
    protected void onDestroy() {
        ALIVE = false;
        if (CUR == this) CUR = null;
        bgPlaying = false;
        FbAudioService.stop(getApplicationContext());
        if (ai != null) { ai.destroy(); ai = null; }
        if (web != null) {
            if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
            if (keepOnDestroy && KEPT == null) {
                web.setWebViewClient(new WebViewClient());     // drop references to this Activity
                web.setWebChromeClient(new WebChromeClient());
                web.setOnLongClickListener(null);
                web.onPause();
                ctxWrap.setBaseContext(getApplicationContext());
                KEPT = web;
                KEPT_CTX = ctxWrap;
                H.removeCallbacks(KILL);
                H.postDelayed(KILL, KEEP_MS);                  // free the memory if Facebook is not reopened soon
            } else {
                web.stopLoading();
                web.destroy();
            }
            web = null;
        }
        super.onDestroy();
    }
}
