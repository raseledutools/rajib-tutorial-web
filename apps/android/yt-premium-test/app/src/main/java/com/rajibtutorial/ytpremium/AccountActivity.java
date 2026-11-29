package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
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

/** Google account screen: native sign-in, then the account's YouTube subscriptions and playlists (YouTube Data API). */
public class AccountActivity extends Activity {

    private LinearLayout col;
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

    private void render() {
        col.removeAllViews();
        if (!YtAuth.configured(this)) {
            card("Google sign-in is not set up", "Create an Android + Web OAuth client in Google Cloud (consent screen in Testing, add your Gmail as a test user, enable YouTube Data API v3), then paste the Web client ID into res/values/strings.xml → google_web_client_id.", null);
            return;
        }
        if (!YtAuth.signedIn(this)) {
            card("Sign in with Google", "Shows your subscriptions and playlists inside the app.", btn ->
                YtAuth.signIn(this, new YtAuth.Cb<String>() {
                    @Override public void ok(String mail) { runOnUiThread(() -> render()); }
                    @Override public void fail(String m) { toast("Sign-in failed: " + m); }
                }));
            return;
        }
        String n = YtAuth.name(this);
        card(n.isEmpty() ? YtAuth.email(this) : n, YtAuth.email(this) + "  ·  tap to sign out", v -> { YtAuth.signOut(this); render(); });
        TextView loading = label("Loading…");
        YtAuth.accessToken(this, new YtAuth.Cb<String>() {
            @Override public void ok(String t) { token = t; load(loading); }
            @Override public void fail(String m) { toast("Access failed: " + m); runOnUiThread(() -> loading.setText("Could not get YouTube access")); }
        });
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
                final JSONArray subs = get("https://www.googleapis.com/youtube/v3/subscriptions?part=snippet&mine=true&maxResults=50&order=alphabetical");
                final JSONArray lists = get("https://www.googleapis.com/youtube/v3/playlists?part=snippet&mine=true&maxResults=50");
                runOnUiThread(() -> {
                    col.removeView(loading);
                    section("Playlists");
                    for (int i = 0; i < lists.length(); i++) {
                        JSONObject o = lists.optJSONObject(i);
                        if (o == null) continue;
                        final String id = o.optString("id");
                        card(o.optJSONObject("snippet").optString("title"), "Playlist", v -> open("https://www.youtube.com/playlist?list=" + id));
                    }
                    section("Subscriptions");
                    for (int i = 0; i < subs.length(); i++) {
                        JSONObject o = subs.optJSONObject(i);
                        if (o == null) continue;
                        JSONObject sn = o.optJSONObject("snippet");
                        final String ch = sn.optJSONObject("resourceId").optString("channelId");
                        card(sn.optString("title"), "Channel", v -> open("https://www.youtube.com/channel/" + ch));
                    }
                });
            } catch (final Exception e) {
                runOnUiThread(() -> loading.setText("YouTube API error: " + e.getMessage()));
            }
        }).start();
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
        Intent i = new Intent(this, MainActivity.class).setAction(Intent.ACTION_VIEW).setData(Uri.parse(url));
        startActivity(i);
    }

    private void toast(String m) { runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show()); }

    private void section(String t) {
        TextView h = new TextView(this);
        h.setText(t.toUpperCase(java.util.Locale.ROOT));
        h.setTextColor(0xFFFF5252);
        h.setTextSize(12);
        h.setTypeface(null, Typeface.BOLD);
        h.setPadding(Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 6));
        col.addView(h, new LinearLayout.LayoutParams(-1, -2));
    }

    private TextView label(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(0xFFAAAAAA);
        v.setTextSize(14);
        v.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), 0);
        col.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return v;
    }

    private void card(String title, String sub, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        r.setBackground(Ui.round(this, Ui.CARD, 16));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(16);
        r.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextColor(0xFFAAAAAA);
        s.setTextSize(13);
        r.addView(s, new LinearLayout.LayoutParams(-1, -2));
        if (l != null) { r.setOnClickListener(l); Ui.press(r); }
        col.addView(r, Ui.cardLp(this));
    }
}
