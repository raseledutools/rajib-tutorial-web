package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** Google account screen: native sign-in, profile picture, then the account's YouTube subscriptions and playlists (YouTube Data API). */
public class AccountActivity extends Activity {

    private LinearLayout col, headHolder;
    private String token;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().setStatusBarColor(Ui.BG); getWindow().setNavigationBarColor(Ui.BG); } catch (Exception ignored) { }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);
        root.addView(Ui.topBar(this, "Google account"), new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 30));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        render();
    }

    private int dp(int v) { return Ui.dp(this, v); }

    private void render() {
        col.removeAllViews();
        if (!YtAuth.configured(this)) {
            message("Google sign-in is not set up", "Paste the Web client ID into res/values/strings.xml → google_web_client_id.");
            return;
        }
        if (!YtAuth.signedIn(this)) {
            LinearLayout box = card();
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            box.setPadding(dp(20), dp(28), dp(20), dp(24));
            box.addView(Ui.avatar(this, 76, "G", ""), new LinearLayout.LayoutParams(dp(76), dp(76)));
            TextView t = text("Sign in with Google", 18, Color.WHITE, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(14), 0, dp(4));
            box.addView(t, new LinearLayout.LayoutParams(-1, -2));
            TextView s = text("See your subscriptions and playlists inside the app.", 13, 0xFFAAAAAA, false);
            s.setGravity(Gravity.CENTER);
            box.addView(s, new LinearLayout.LayoutParams(-1, -2));
            TextView btn = pill("Sign in", Ui.ACCENT);
            btn.setOnClickListener(v -> YtAuth.signIn(this, new YtAuth.Cb<String>() {
                @Override public void ok(String mail) { runOnUiThread(() -> render()); }
                @Override public void fail(String m) { toast("Sign-in failed: " + m); }
            }));
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(46));
            bl.topMargin = dp(18);
            box.addView(btn, bl);
            return;
        }
        headHolder = card();
        headHolder.setOrientation(LinearLayout.HORIZONTAL);
        headHolder.setGravity(Gravity.CENTER_VERTICAL);
        buildHead();
        final TextView loading = label("Loading…");
        YtAuth.accessToken(this, new YtAuth.Cb<String>() {
            @Override public void ok(String t) { token = t; load(loading); }
            @Override public void fail(String m) { toast("Access failed: " + m); runOnUiThread(() -> loading.setText("Could not get YouTube access")); }
        });
    }

    private void buildHead() {
        headHolder.removeAllViews();
        String n = YtAuth.name(this).isEmpty() ? YtAuth.email(this) : YtAuth.name(this);
        headHolder.addView(Ui.avatar(this, 64, n, YtAuth.photo(this)), new LinearLayout.LayoutParams(dp(64), dp(64)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView a = text(n, 18, Color.WHITE, true);
        a.setSingleLine(true);
        a.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(a, new LinearLayout.LayoutParams(-1, -2));
        TextView e = text(YtAuth.email(this), 13, 0xFFAAAAAA, false);
        e.setSingleLine(true);
        e.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(e, new LinearLayout.LayoutParams(-1, -2));
        TextView out = pill("Sign out", Ui.CARD2);
        out.setOnClickListener(v -> { YtAuth.signOut(this); render(); });
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-2, dp(34));
        ol.topMargin = dp(8);
        out.setPadding(dp(16), 0, dp(16), 0);
        tx.addView(out, ol);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = dp(16);
        headHolder.addView(tx, tl);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == YtAuth.REQ_AUTH && res == RESULT_OK && data != null) {
            try { token = YtAuth.tokenFromResult(this, data); render(); } catch (Exception e) { toast("Access failed: " + e.getMessage()); }
        }
    }

    private void load(final TextView loading) {
        new Thread(() -> {
            try {
                // the YouTube channel picture is the fallback when Google did not hand over a profile picture at sign-in
                try {
                    if (YtAuth.photo(this).isEmpty()) {
                        JSONArray ch = get("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true");
                        if (ch.length() > 0) {
                            String u = pickThumb(ch.getJSONObject(0).optJSONObject("snippet"), "high", "medium", "default");
                            if (!u.isEmpty()) { YtAuth.setPhoto(this, u); runOnUiThread(this::buildHead); }
                        }
                    }
                } catch (Exception ignored) { }
                final JSONArray subs = get("https://www.googleapis.com/youtube/v3/subscriptions?part=snippet&mine=true&maxResults=50&order=alphabetical");
                final JSONArray lists = get("https://www.googleapis.com/youtube/v3/playlists?part=snippet&mine=true&maxResults=50");
                runOnUiThread(() -> {
                    col.removeView(loading);
                    if (lists.length() > 0) section("Playlists");
                    for (int i = 0; i < lists.length(); i++) {
                        JSONObject o = lists.optJSONObject(i);
                        if (o == null) continue;
                        JSONObject sn = o.optJSONObject("snippet");
                        final String id = o.optString("id");
                        String title = sn == null ? "" : sn.optString("title");
                        row(Ui.thumb(this, 88, 50, 10, title, pickThumb(sn, "medium", "default")), title, "Playlist",
                            v -> open("https://www.youtube.com/playlist?list=" + id));
                    }
                    section("Subscriptions");
                    if (subs.length() == 0) label("No subscriptions found");
                    for (int i = 0; i < subs.length(); i++) {
                        JSONObject o = subs.optJSONObject(i);
                        if (o == null) continue;
                        JSONObject sn = o.optJSONObject("snippet");
                        if (sn == null || sn.optJSONObject("resourceId") == null) continue;
                        final String ch = sn.optJSONObject("resourceId").optString("channelId");
                        String title = sn.optString("title");
                        row(Ui.avatar(this, 48, title, pickThumb(sn, "medium", "default")), title, "Channel",
                            v -> open("https://www.youtube.com/channel/" + ch));
                    }
                });
            } catch (final Exception e) {
                runOnUiThread(() -> loading.setText("YouTube API error: " + e.getMessage()));
            }
        }).start();
    }

    private static String pickThumb(JSONObject sn, String... sizes) {
        if (sn == null) return "";
        JSONObject th = sn.optJSONObject("thumbnails");
        if (th == null) return "";
        for (String s : sizes) {
            JSONObject o = th.optJSONObject(s);
            if (o != null && !o.optString("url").isEmpty()) {
                String u = o.optString("url");
                return u.startsWith("//") ? "https:" + u : u;
            }
        }
        return "";
    }

    private JSONArray get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("Authorization", "Bearer " + token);
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        int code = c.getResponseCode();
        BufferedReader r = new BufferedReader(new InputStreamReader(code < 400 ? c.getInputStream() : c.getErrorStream()));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line);
        r.close();
        if (code >= 400) throw new Exception("HTTP " + code + " " + sb.substring(0, Math.min(160, sb.length())));
        JSONArray items = new JSONObject(sb.toString()).optJSONArray("items");
        return items == null ? new JSONArray() : items;
    }

    private void open(String url) {
        startActivity(new Intent(this, MainActivity.class).setAction(Intent.ACTION_VIEW).setData(Uri.parse(url)));
    }

    private void toast(String m) { runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show()); }

    // ── building blocks ──────────────────────────────────────────────────────

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private TextView pill(String s, int bg) {
        TextView t = text(s, 15, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(this, bg, 23));
        Ui.press(t);
        return t;
    }

    /** a rounded dark card added to the list (returns it so content can be put inside) */
    private LinearLayout card() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(dp(16), dp(16), dp(16), dp(16));
        r.setBackground(Ui.round(this, Ui.CARD, 18));
        col.addView(r, Ui.cardLp(this));
        return r;
    }

    private void message(String title, String sub) {
        LinearLayout r = card();
        r.addView(text(title, 16, Color.WHITE, true), new LinearLayout.LayoutParams(-1, -2));
        TextView s = text(sub, 13, 0xFFAAAAAA, false);
        s.setPadding(0, dp(4), 0, 0);
        r.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    /** list row: picture on the left, title + small caption */
    private void row(View pic, String title, String sub, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(12), dp(10), dp(14), dp(10));
        r.setBackground(Ui.round(this, Ui.CARD, 16));
        r.addView(pic, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(title, 15, Color.WHITE, true);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        tx.addView(t, new LinearLayout.LayoutParams(-1, -2));
        tx.addView(text(sub, 12, 0xFF8A8A8A, false), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = dp(12);
        r.addView(tx, tl);
        if (l != null) { r.setOnClickListener(l); Ui.press(r); }
        col.addView(r, Ui.cardLp(this));
    }

    private void section(String t) {
        TextView h = text(t.toUpperCase(java.util.Locale.ROOT), 12, 0xFFFF5252, true);
        h.setLetterSpacing(0.08f);
        h.setPadding(dp(18), dp(20), dp(18), dp(6));
        col.addView(h, new LinearLayout.LayoutParams(-1, -2));
    }

    private TextView label(String t) {
        TextView v = text(t, 14, 0xFFAAAAAA, false);
        v.setPadding(dp(18), dp(16), dp(18), 0);
        col.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return v;
    }
}
