package com.rajibtutorial.ytpremium;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Keyboard panel: the pictures, files and code of the AI pages, shown inside the keyboard. */
final class AiFiles extends LinearLayout {

    interface Host {
        void toChat(String text);
        void sendFile(Uri file, String mime);
        void note(String text);
        void close();
    }

    private static final int MAX = 8 * 1024 * 1024;
    private static final Handler UI = new Handler(Looper.getMainLooper());

    /** keeps blob links alive and reports clicks on download links */
    private static final String HOOK = "if(!window.__rf){window.__rf={out:{},dl:[]};"
            + "var rv=URL.revokeObjectURL.bind(URL);URL.revokeObjectURL=function(u){setTimeout(function(){rv(u)},60000)};"
            + "var ck=HTMLAnchorElement.prototype.click;HTMLAnchorElement.prototype.click=function(){"
            + "if(this.href&&(this.hasAttribute('download')||this.href.indexOf('blob:')===0||this.href.indexOf('data:')===0)){"
            + "window.__rf.name=this.download||'';if(window.__rf.cap){window.__rf.dl.push({u:this.href,n:this.download||''});return;}}return ck.call(this);};}";

    private static final String SCAN = "(function(){" + HOOK
            + "var r=[],seen={};function add(t,u,n){var k=t+u+n;if(!seen[k]){seen[k]=1;r.push({t:t,u:u,n:n});}}"
            + "var m=document.querySelector('main')||document.body;"
            + "m.querySelectorAll('img').forEach(function(i){if(i.naturalWidth>=200&&i.naturalHeight>=120)add('img',i.currentSrc||i.src,i.alt||'');});"
            + "m.querySelectorAll('canvas').forEach(function(c){if(c.width>=200){try{add('img',c.toDataURL(),'canvas');}catch(e){}}});"
            + "m.querySelectorAll('a[href]').forEach(function(a){var h=a.href;if(a.hasAttribute('download')||/^(blob:|sandbox:)|\\/files?\\/|\\.(pdf|zip|docx?|xlsx?|pptx?|csv|txt|apk|json|py|java|kt)($|\\?)/i.test(h))"
            + "add('file',h,a.download||a.innerText.trim().slice(0,60));});"
            + "var n=0;m.querySelectorAll('button,[role=button]').forEach(function(b){var s=(b.getAttribute('aria-label')||'')+' '+b.innerText;"
            + "if(/download|ডাউনলোড|\\.(pdf|zip|docx|xlsx|pptx|csv)\\b/i.test(s)){b.setAttribute('data-rf',++n);add('btn',''+n,s.trim().slice(0,60));}});"
            + "m.querySelectorAll('pre').forEach(function(p){var x=p.innerText;if(x.trim())add('code',x.slice(0,100000),x.trim().split('\\n')[0].slice(0,50));});"
            + "return JSON.stringify(r);})()";

    private final ChatGptWeb ai;
    private final Host host;
    private final LinearLayout list;
    private final FrameLayout stage;
    private String id = "chatgpt";
    private WebView lent;
    private ViewGroup home;
    private boolean released;

    AiFiles(Context c, ChatGptWeb ai, Host host) {
        super(c);
        this.ai = ai;
        this.host = host;
        setOrientation(VERTICAL);
        LinearLayout head = new LinearLayout(c);
        for (final String[] s : new String[][]{{"chatgpt", "ChatGPT"}, {"gemini", "Gemini"}, {"claude", "Claude"}})
            button(head, s[1], v -> { id = s[0]; scan(); });
        button(head, "⟳", v -> scan());
        button(head, "👁 পেজ", v -> page());
        button(head, "✕", v -> host.close());
        addView(head, new LayoutParams(-1, Ui.dp(c, 40)));
        stage = new FrameLayout(c);
        addView(stage, new LayoutParams(-1, 0, 1f));
        list = new LinearLayout(c);
        list.setOrientation(VERTICAL);
        scan();
    }

    private void button(LinearLayout row, String label, View.OnClickListener l) {
        TextView t = text(label);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(l);
        row.addView(t, new LayoutParams(0, -1, label.length() > 2 ? 2f : 1f));
    }

    private TextView text(String s) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextColor(0xFFE3E3E3);
        t.setTextSize(14);
        t.setPadding(Ui.dp(getContext(), 8), Ui.dp(getContext(), 8), Ui.dp(getContext(), 8), Ui.dp(getContext(), 8));
        return t;
    }

    private WebView web() {
        ChatGptWeb.Site s = ai.site(id);
        if (s == null) return null;
        ai.ensureWeb(s);
        return s.web;
    }

    /** gives a borrowed page back to the keyboard */
    private void giveBack() {
        if (lent != null) {
            stage.removeView(lent);
            if (lent.getParent() == null) home.addView(lent, new FrameLayout.LayoutParams(-1, -1));
            lent = null;
        }
    }

    void release() {
        released = true;
        giveBack();
    }

    /** the real page, so anything the list misses (charts, artifacts) can still be seen */
    private void page() {
        WebView w = web();
        if (w == null || lent == w) return;
        giveBack();
        stage.removeAllViews();
        home = (ViewGroup) w.getParent();
        if (home == null) return;
        home.removeView(w);
        lent = w;
        stage.addView(w, new FrameLayout.LayoutParams(-1, -1));
    }

    private void scan() {
        giveBack();
        stage.removeAllViews();
        ScrollView sv = new ScrollView(getContext());
        if (list.getParent() != null) ((ViewGroup) list.getParent()).removeView(list);
        sv.addView(list);
        stage.addView(sv);
        list.removeAllViews();
        list.addView(text("খোঁজা হচ্ছে…"));
        final String asked = id;
        final WebView w = web();
        if (w == null) return;
        w.evaluateJavascript(SCAN, v -> {
            if (released || !asked.equals(id)) return;
            list.removeAllViews();
            try {
                JSONArray a = new JSONArray(str(v));
                for (int i = a.length() - 1; i >= 0; i--) item(w, a.getJSONObject(i));   // newest first
            } catch (Exception ignored) { }
            if (list.getChildCount() == 0)
                list.addView(text("কিছু পাওয়া যায়নি। পেজ লোড হলে ⟳ চাপুন, অথবা 👁 পেজ খুলে চ্যাটটা বেছে নিন।"));
        });
    }

    private void item(final WebView w, final JSONObject o) {
        final String type = o.optString("t"), u = o.optString("u"), n = o.optString("n");
        if (type.equals("code")) {
            TextView t = text("📄 " + n + "\n(চাপলে বক্সে বসবে)");
            t.setOnClickListener(v -> host.toChat(u));
            list.addView(t);
        } else if (type.equals("img")) {
            final LinearLayout box = new LinearLayout(getContext());
            box.setOrientation(VERTICAL);
            box.addView(text("🖼 লোড হচ্ছে…"));
            list.addView(box);
            read(getContext(), w, u, (data, mime) -> {
                box.removeAllViews();
                if (data == null) { box.addView(text("🖼 ছবি আনা গেল না, 👁 পেজ দিয়ে দেখুন")); return; }
                BitmapFactory.Options opt = new BitmapFactory.Options();
                opt.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, opt);
                opt.inSampleSize = Math.max(1, opt.outWidth / 700);
                opt.inJustDecodeBounds = false;
                ImageView im = new ImageView(getContext());
                im.setAdjustViewBounds(true);
                im.setImageBitmap(BitmapFactory.decodeByteArray(data, 0, data.length, opt));
                box.addView(im, new LayoutParams(-1, -2));
                LinearLayout row = new LinearLayout(getContext());
                final String name = "ai_" + System.currentTimeMillis() + "." + ext(mime);
                button(row, "চ্যাটে পাঠান", v -> {
                    try {
                        File f = new File(getContext().getCacheDir(), "ai_send");
                        try (OutputStream out = new FileOutputStream(f)) { out.write(data); }
                        host.sendFile(Uri.fromFile(f), mime);
                    } catch (Exception e) { host.note("পাঠানো গেল না"); }
                });
                button(row, "💾 সেভ", v -> host.note(save(getContext(), data, name, mime)));
                box.addView(row, new LayoutParams(-1, Ui.dp(getContext(), 40)));
            });
        } else {
            TextView t = text("📎 " + (n.isEmpty() ? "ফাইল" : n) + "\n(চাপলে ডাউনলোড)");
            t.setOnClickListener(v -> {
                host.note("ডাউনলোড হচ্ছে…");
                if (type.equals("file")) { fetchAndSave(getContext(), w, u, n, host); return; }
                w.evaluateJavascript(HOOK + "window.__rf.dl=[];window.__rf.cap=1;var b=document.querySelector('[data-rf=\"" + u + "\"]');if(b)b.click();", null);
                waitClick(w, 0);
            });
            list.addView(t);
        }
    }

    /** a download button builds its link only after the click */
    private void waitClick(final WebView w, final int tries) {
        UI.postDelayed(() -> {
            if (released) return;
            w.evaluateJavascript("(window.__rf&&window.__rf.dl.length)?JSON.stringify(window.__rf.dl.shift()):''", v -> {
                try {
                    if (!str(v).isEmpty() || tries >= 14) w.evaluateJavascript("window.__rf&&(window.__rf.cap=0)", null);
                    JSONObject d = new JSONObject(str(v));
                    fetchAndSave(getContext(), w, d.getString("u"), d.optString("n"), host);
                } catch (Exception e) {
                    if (tries < 14) waitClick(w, tries + 1);
                    else host.note("Downloads দেখুন, না থাকলে 👁 পেজ খুলে নামান");
                }
            });
        }, 500);
    }

    private static void fetchAndSave(Context c, WebView w, String url, String name, Host host) {
        read(c, w, url, (data, mime) -> {
            if (data == null) { host.note("ফাইল আনা গেল না (৮ MB পর্যন্ত)"); return; }
            String n = name.contains(".") ? name : "ai_" + System.currentTimeMillis() + "." + ext(mime);
            host.note(save(c, data, n, mime));
        });
    }

    /** used by the pages' DownloadListener */
    static void download(Context c, WebView w, String url, String disposition, String mime) {
        String name = android.webkit.URLUtil.guessFileName(url, disposition, mime);
        w.evaluateJavascript("(window.__rf&&window.__rf.name)||''", v -> read(c, w, url, (data, m) -> {
            String n = str(v).isEmpty() ? name : str(v);
            android.widget.Toast.makeText(c, data == null ? "ডাউনলোড হলো না" : save(c, data, n, m), android.widget.Toast.LENGTH_LONG).show();
        }));
    }

    private interface Got {
        void done(byte[] data, String mime);
    }

    /** reads a link with the page's own login; falls back to a direct request when the page may not */
    private static void read(Context c, WebView w, String url, Got got) {
        final String key = "k" + System.nanoTime();
        final String ua = WebSettings.getDefaultUserAgent(c);
        w.evaluateJavascript(HOOK + "(function(u,k){fetch(u,{credentials:'include'}).then(function(r){if(!r.ok)throw 0;return r.blob()})"
                + ".then(function(b){if(b.size>" + MAX + ")throw 0;var f=new FileReader();f.onload=function(){window.__rf.out[k]=f.result};f.readAsDataURL(b)})"
                + ".catch(function(){window.__rf.out[k]='err'})})(" + JSONObject.quote(url) + ",'" + key + "')", null);
        final int[] tries = {0};
        UI.postDelayed(new Runnable() {
            @Override public void run() {
                w.evaluateJavascript("(function(k){var o=window.__rf&&window.__rf.out[k];if(o)delete window.__rf.out[k];return o||''})('" + key + "')", v -> {
                    String s = str(v);
                    int comma = s.indexOf(',');
                    if (s.startsWith("data:") && comma > 0) {
                        String m = s.substring(5, comma).split(";")[0];
                        got.done(Base64.decode(s.substring(comma + 1), Base64.DEFAULT), m.isEmpty() ? "application/octet-stream" : m);
                    } else if (s.equals("err") && url.startsWith("http")) direct(url, ua, got);
                    else if (s.equals("err") || ++tries[0] > 40) got.done(null, null);
                    else UI.postDelayed(this, 500);
                });
            }
        }, 300);
    }

    private static void direct(String url, String ua, Got got) {
        final String cookie = CookieManager.getInstance().getCookie(url);
        new Thread(() -> {
            byte[] data = null;
            String mime = null;
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(15000);
                h.setReadTimeout(20000);
                h.setRequestProperty("User-Agent", ua);
                if (cookie != null) h.setRequestProperty("Cookie", cookie);
                if (h.getResponseCode() == 200) try (InputStream in = h.getInputStream()) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] b = new byte[8192];
                    int n;
                    while ((n = in.read(b)) > 0 && out.size() <= MAX) out.write(b, 0, n);
                    if (out.size() <= MAX) data = out.toByteArray();
                    mime = h.getContentType() == null ? "application/octet-stream" : h.getContentType().split(";")[0];
                }
            } catch (Exception ignored) { }
            final byte[] d = data;
            final String m = mime;
            UI.post(() -> got.done(d, m));
        }).start();
    }

    private static String save(Context c, byte[] data, String name, String mime) {
        name = name.replaceAll("[\\\\/:*?\"<>|\\n]", "_");
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put("_display_name", name);
                v.put("mime_type", mime);
                v.put("relative_path", Environment.DIRECTORY_DOWNLOADS);
                Uri u = c.getContentResolver().insert(Uri.parse("content://media/external/downloads"), v);
                try (OutputStream out = c.getContentResolver().openOutputStream(u)) { out.write(data); }
                return "Downloads এ সেভ হলো: " + name;
            }
            File f = new File(c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), name);
            try (OutputStream out = new FileOutputStream(f)) { out.write(data); }
            return "সেভ হলো: " + f.getPath();
        } catch (Exception e) { return "সেভ করা গেল না"; }
    }

    private static String ext(String mime) {
        String e = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
        return e == null ? "bin" : e;
    }

    private static String str(String js) {
        try {
            Object o = new JSONTokener(js).nextValue();
            return o == null || o == JSONObject.NULL ? "" : String.valueOf(o);
        } catch (Exception e) { return ""; }
    }
}
