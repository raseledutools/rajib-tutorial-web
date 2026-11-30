package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;

/** One native Settings screen for everything that used to live only in the sidebar. */
public class SettingsActivity extends Activity {

    private static final int BG = Ui.BG;
    private static final int[] QUALITIES = {360, 480, 720, 1080};
    private SharedPreferences sp;
    private LinearLayout col;
    private TextView qualSub, cacheSub, battSub, autoDelSub, limitSub, citySub, pinSub, kidsSub, kidsLimSub;

    /** picture height the automatic quality may use */
    static int maxHeight(Context c) {
        SharedPreferences p = c.getSharedPreferences("ytp", Context.MODE_PRIVATE);
        if (p.getBoolean("dataSaver", false)) return 360;
        return p.getInt("maxQ", 720);
    }

    /** push the saved settings into the running parts of the app */
    static void apply(Context c) {
        YtResolver.maxH = maxHeight(c);
        MainActivity.AD_ON = c.getSharedPreferences("ytp", Context.MODE_PRIVATE).getBoolean("adBlock", true);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("ytp", MODE_PRIVATE);
        try { getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG); } catch (Exception ignored) { }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        setContentView(root);

        root.addView(Ui.topBar(this, "Settings"), new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, 0, 0, dp(30));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        section("Account");
        row("Google account", "Sign in with Google: your subscriptions and playlists", v -> startActivity(new Intent(this, AccountActivity.class)));

        section("Kids profile");
        kidsSub = row("Kids mode", "", v -> toggleKids());
        refreshKids();
        kidsLimSub = row("Kids daily limit", "", v -> pickKidsLimit());
        refreshKidsLim();
        toggle("Kids can search", "Off = search is blocked while Kids mode is ON", "kidsSearch", true, null);

        section("Playback");
        toggle("Native player", "Videos open in the fast native player (off = the YouTube web player)", "nativePlayer", true, null);
        toggle("Background play", "Keep playing when you leave the app or lock the screen", "bgPlay", true, null);
        toggle("Autoplay next", "When a video ends, play the first \"Up next\" video", "autoNext", true, null);

        section("Quality and data");
        toggle("Data saver", "Automatic quality stays at 360p", "dataSaver", false, () -> { apply(this); NativePlayer.clearCache(); refreshQual(); });
        qualSub = row("Max quality", "", v -> pickQuality());
        refreshQual();
        toggle("Auto audio-only in background", "Turns the picture off (saves data and battery) while the floating window is a bubble or the screen is off", "autoAudioBg", true,
            () -> { if (!sp.getBoolean("autoAudioBg", true)) { NativePlayer.setAutoAudio(NativePlayer.AUTO_BUBBLE, false); NativePlayer.setAutoAudio(NativePlayer.AUTO_SCREEN, false); NativePlayer.setAutoAudio(NativePlayer.AUTO_BG, false); } });

        section("Downloads");
        toggle("Download only on Wi-Fi", "Saves wait (and running ones pause) while you are on mobile data", "wifiOnly", false, YtSaver::pump);

        toggle("Detect copied links", "When you open the app and a video link is copied, ask “Save this link?”", "clipDetect", true, null);
        toggle("Share asks quality / audio", "Share → Save offline shows a small menu: best, choose quality, or audio only (off = saves best quality at once)", "shareAsk", false, null);
        autoDelSub = row("Auto-delete watched", "", v -> pickAutoDelete());
        refreshAutoDel();
        row("Storage manager", "See what uses space, delete the biggest videos", v -> startActivity(new Intent(this, StorageActivity.class)));

        section("Ads and safety");
        toggle("Ad block", "Blocks ad requests and skips ads in both players", "adBlock", true, () -> apply(this));
        row("Adult block", "Layers, your own keywords, Quran and hadith reminders", v -> startActivity(new Intent(this, AdultBlockActivity.class)));

        section("Look and filters");
        toggle("AMOLED black theme", "Pure black screens (close and reopen the app to apply)", "amoled", false,
            () -> Toast.makeText(this, "Close and reopen the app to apply", Toast.LENGTH_LONG).show());
        toggle("Block Shorts", "Hides Shorts on the pages and stops Shorts from opening", "blockShorts", false, null);
        toggle("Focus mode", "No home feed, Shorts, related videos or comments — only search", "focusMode", false, null);

        section("Focus and limits");
        limitSub = row("Daily watch limit", "", v -> pickLimit());
        refreshLimit();
        row("Watch time report", "Last 7 days in a chart", v -> startActivity(new Intent(this, StatsActivity.class)));
        toggle("Prayer time reminder", "At prayer time a reminder comes and the video pauses", "prayerPause", true, null);
        citySub = row("Prayer city and times", "", v -> showPrayer());
        refreshCity();
        toggle("Daily hadith (7 AM)", "One verse or hadith notification every morning", "dailyHadith", true, null);

        section("Security");
        pinSub = row("PIN lock", "", v -> pinMenu());
        refreshPin();

        section("Background reliability");
        battSub = row("Battery optimisation", "", v -> {
            if (BatteryGuide.isFree(this)) BatteryGuide.openAppInfo(this); else BatteryGuide.request(this);
        });
        refreshBatt();

        section("Library");
        row("Search", "Recent searches and offline suggestions", v -> startActivity(new Intent(this, SearchActivity.class)));
        row("Clear search history", "Removes the recent searches list", v ->
            new AlertDialog.Builder(this).setTitle("Clear search history?")
                .setPositiveButton("Clear", (d, w) -> { SearchHistory.clear(this); Toast.makeText(this, "Search history cleared", Toast.LENGTH_SHORT).show(); })
                .setNegativeButton("Cancel", null).show());
        row("Watch history", "Continue watching, resume where you stopped", v -> startActivity(new Intent(this, HistoryActivity.class)));
        row("Saved videos", "Downloads, offline playback", v -> startActivity(new Intent(this, SavedActivity.class)));
        row("Clear watch history", "Removes the list and the resume positions", v ->
            new AlertDialog.Builder(this).setTitle("Clear watch history?")
                .setPositiveButton("Clear", (d, w) -> { History.clear(this); Toast.makeText(this, "History cleared", Toast.LENGTH_SHORT).show(); })
                .setNegativeButton("Cancel", null).show());

        section("Storage");
        cacheSub = row("Clear cache", "", v -> {
            clearCache();
            refreshCache();
            Toast.makeText(this, "Cache cleared", Toast.LENGTH_SHORT).show();
        });
        refreshCache();

        section("Help");
        row("Playback log", "If the sound stops by itself, open this and share it", v -> showPlayLog());

        section("Backup");
        row("Backup settings", "Save all settings to a file", v -> startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, "ytp-settings.json"), REQ_EXPORT));
        row("Restore settings", "Load settings from a backup file", v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT));

        section("About");
        toggle("Auto update on Wi-Fi", "When a new version comes, download it on Wi-Fi and install it by itself (first time: one tap)", "autoUpdate", true, null);
        row("Check for update", "Version 1." + Updater.installedCode(this) + "  ·  tap to look for a newer one", v -> {
            startActivity(new Intent(this, MainActivity.class).putExtra("checkUpdate", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            finish();
        });

        PinLock.guard(this, () -> { }, true);
    }

    // ── daily limit, prayer city, PIN ───────────────────────────────────────

    private void showPlayLog() {
        final TextView t = new TextView(this);
        t.setText(PlayLog.text(70));
        t.setTextSize(11);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextColor(0xFFDDDDDD);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(t);
        new AlertDialog.Builder(this).setTitle("Playback log").setView(sv)
            .setPositiveButton("Share", (d, w) -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, PlayLog.text(300)), "Share log")))
            .setNeutralButton("Clear", (d, w) -> PlayLog.clear())
            .setNegativeButton("Close", null).show();
    }

    private static final int REQ_EXPORT = 31, REQ_IMPORT = 32;

    /** account, PIN and counters are not part of a backup */
    private static boolean skipKey(String k) {
        return k.equals("gEmail") || k.equals("gName") || k.equals("gPhoto") || k.equals("pinHash") || k.equals("pinSalt")
            || k.equals("sleepEnd") || k.equals("prHandled") || k.equals("limNote") || k.startsWith("wt_") || k.startsWith("abCnt_");
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            if (req == REQ_EXPORT) {
                org.json.JSONObject o = new org.json.JSONObject();
                for (java.util.Map.Entry<String, ?> e : sp.getAll().entrySet()) {
                    if (skipKey(e.getKey())) continue;
                    Object v = e.getValue();
                    String t = v instanceof Boolean ? "b" : v instanceof Integer ? "i" : v instanceof Long ? "l" : v instanceof Float ? "f" : v instanceof String ? "s" : null;
                    if (t == null) continue;
                    o.put(e.getKey(), new org.json.JSONObject().put("t", t).put("v", v));
                }
                try (java.io.OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                    out.write(o.toString(1).getBytes("UTF-8"));
                }
                Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show();
            } else if (req == REQ_IMPORT) {
                StringBuilder sb = new StringBuilder();
                try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(getContentResolver().openInputStream(data.getData()), "UTF-8"))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line).append('\n');
                }
                org.json.JSONObject o = new org.json.JSONObject(sb.toString());
                SharedPreferences.Editor ed = sp.edit();
                java.util.Iterator<String> it = o.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    if (skipKey(k)) continue;
                    org.json.JSONObject x = o.getJSONObject(k);
                    String t = x.getString("t");
                    if (t.equals("b")) ed.putBoolean(k, x.getBoolean("v"));
                    else if (t.equals("i")) ed.putInt(k, x.getInt("v"));
                    else if (t.equals("l")) ed.putLong(k, x.getLong("v"));
                    else if (t.equals("f")) ed.putFloat(k, (float) x.getDouble("v"));
                    else if (t.equals("s")) ed.putString(k, x.getString("v"));
                }
                ed.apply();
                apply(this);
                Toast.makeText(this, "Settings restored — reopen the app", Toast.LENGTH_LONG).show();
                recreate();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void refreshKids() {
        kidsSub.setText(Kids.on(this) ? "ON  ·  adult block (all layers), no Shorts/Explore, Restricted Mode  ·  tap to turn off (parent PIN)"
            : "Off  ·  a safe profile for children, protected by the parent PIN");
    }

    private void refreshKidsLim() { kidsLimSub.setText(Kids.limit(this) + " minutes a day while Kids mode is ON"); }

    private void pickKidsLimit() {
        final int[] v = {15, 30, 45, 60, 90};
        String[] names = {"15 minutes", "30 minutes", "45 minutes", "1 hour", "1.5 hours"};
        int cur = 1;
        for (int i = 0; i < v.length; i++) if (v[i] == Kids.limit(this)) cur = i;
        new AlertDialog.Builder(this).setTitle("Kids daily limit")
            .setSingleChoiceItems(names, cur, (d, w) -> { sp.edit().putInt("kidsLimit", v[w]).apply(); refreshKidsLim(); d.dismiss(); })
            .setNegativeButton("Cancel", null).show();
    }

    private void toggleKids() {
        if (Kids.on(this)) {
            PinLock.ask(this, () -> { Kids.set(this, false); refreshKids(); Toast.makeText(this, "Kids mode OFF", Toast.LENGTH_SHORT).show(); });
            return;
        }
        if (!PinLock.has(this)) {
            Toast.makeText(this, "আগে একটা parent PIN সেট করুন (Security → PIN lock)", Toast.LENGTH_LONG).show();
            PinLock.askNew(this, this::toggleKids);
            return;
        }
        Kids.set(this, true);
        refreshKids();
        Toast.makeText(this, "Kids mode ON — Settings now ask for the PIN every time", Toast.LENGTH_LONG).show();
    }

    @Override protected void onStop() {
        super.onStop();
        if (Kids.on(this) && !isChangingConfigurations()) finish();       // a child must not find Settings still open
    }

    private static final int[] LIMITS = {0, 30, 60, 90, 120, 180};

    private void refreshLimit() {
        int m = sp.getInt("limitMin", 0);
        limitSub.setText(m == 0 ? "Off  ·  tap to set a limit for each day" : m + " minutes a day  ·  today " + Guardian.fmtSec(Guardian.seconds(this, Guardian.day(0))));
    }

    private void pickLimit() {
        String[] names = {"Off", "30 minutes", "1 hour", "1.5 hours", "2 hours", "3 hours"};
        int cur = 0;
        for (int i = 0; i < LIMITS.length; i++) if (LIMITS[i] == sp.getInt("limitMin", 0)) cur = i;
        new AlertDialog.Builder(this).setTitle("Daily watch limit")
            .setSingleChoiceItems(names, cur, (d, w) -> { sp.edit().putInt("limitMin", LIMITS[w]).apply(); refreshLimit(); d.dismiss(); })
            .setNegativeButton("Cancel", null).show();
    }

    private void refreshCity() { citySub.setText(Prayer.CITY[Prayer.city(this)] + "  ·  tap to see today's times"); }

    private void showPrayer() {
        new AlertDialog.Builder(this).setTitle(Prayer.CITY[Prayer.city(this)] + " — আজকের সময়")
            .setMessage(Prayer.todayText(this))
            .setPositiveButton("OK", null)
            .setNeutralButton("Change city", (d, w) ->
                new AlertDialog.Builder(this).setTitle("City")
                    .setSingleChoiceItems(Prayer.CITY, Prayer.city(this), (d2, i) -> { sp.edit().putInt("city", i).apply(); refreshCity(); d2.dismiss(); showPrayer(); })
                    .setNegativeButton("Cancel", null).show())
            .show();
    }

    private void refreshPin() { pinSub.setText(PinLock.has(this) ? "ON  ·  Settings and Adult block ask for the PIN" : "Off  ·  protect Settings and Adult block with a PIN"); }

    private void pinMenu() {
        if (!PinLock.has(this)) { PinLock.askNew(this, this::refreshPin); return; }
        new AlertDialog.Builder(this).setTitle("PIN lock")
            .setItems(new String[]{"Change PIN", "Remove PIN"}, (d, w) -> {
                if (w == 0) PinLock.askNew(this, this::refreshPin);
                else if (Kids.on(this)) Toast.makeText(this, "আগে Kids mode বন্ধ করুন", Toast.LENGTH_SHORT).show();
                else { PinLock.remove(this); refreshPin(); Toast.makeText(this, "PIN সরানো হয়েছে", Toast.LENGTH_SHORT).show(); }
            }).setNegativeButton("Cancel", null).show();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshBatt();
    }

    private static final int[] DEL_DAYS = {0, 1, 3, 7, 30};

    private void refreshAutoDel() {
        int d = AutoClean.days(this);
        autoDelSub.setText(d <= 0 ? "Off — saved videos are kept until you delete them"
            : "Videos you watched to the end are deleted " + d + " day" + (d == 1 ? "" : "s") + " later");
    }

    private void pickAutoDelete() {
        String[] items = {"Off", "1 day after watching", "3 days after watching", "7 days after watching", "30 days after watching"};
        int cur = 0;
        for (int i = 0; i < DEL_DAYS.length; i++) if (DEL_DAYS[i] == AutoClean.days(this)) cur = i;
        new AlertDialog.Builder(this).setTitle("Auto-delete watched")
            .setSingleChoiceItems(items, cur, (d, w) -> {
                sp.edit().putInt("autoDelDays", DEL_DAYS[w]).apply();
                refreshAutoDel();
                d.dismiss();
            }).show();
    }

    private void refreshBatt() {
        if (battSub == null) return;
        battSub.setText(BatteryGuide.isFree(this)
            ? "Unrestricted — update notifications and background play are reliable (tap for App info)"
            : "Restricted — update notifications may arrive late. Tap to allow");
    }

    // ── building blocks ─────────────────────────────────────────────────────

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private void section(String t) {
        TextView h = new TextView(this);
        h.setText(t.toUpperCase(Locale.ROOT));
        h.setTextColor(0xFFFF5252);
        h.setTextSize(12);
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        h.setLetterSpacing(0.08f);
        h.setPadding(dp(22), dp(22), dp(18), dp(6));
        col.addView(h, new LinearLayout.LayoutParams(-1, -2));
    }

    /** a tappable row; returns the subtitle TextView so it can be updated */
    private TextView row(String title, String sub, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(dp(16), dp(14), dp(16), dp(14));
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
        s.setPadding(0, dp(2), 0, 0);
        r.addView(s, new LinearLayout.LayoutParams(-1, -2));
        if (l != null) {
            r.setOnClickListener(l);
            Ui.press(r);
        }
        col.addView(r, Ui.cardLp(this));
        return s;
    }

    private void toggle(String title, String sub, final String key, boolean def, final Runnable after) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(16), dp(14), dp(16), dp(14));
        r.setBackground(Ui.round(this, Ui.CARD, 16));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(16);
        tx.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextColor(0xFFAAAAAA);
        s.setTextSize(13);
        s.setPadding(0, dp(2), 0, 0);
        tx.addView(s, new LinearLayout.LayoutParams(-1, -2));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
        final Switch sw = new Switch(this);
        sw.setChecked(sp.getBoolean(key, def));
        sw.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean(key, on).apply();
            if (after != null) after.run();
        });
        r.addView(sw, new LinearLayout.LayoutParams(-2, -2));
        r.setOnClickListener(v -> sw.toggle());
        Ui.press(r);
        col.addView(r, Ui.cardLp(this));
    }

    // ── actions ─────────────────────────────────────────────────────────────

    private void refreshQual() {
        boolean saver = sp.getBoolean("dataSaver", false);
        qualSub.setText(saver ? "360p (Data saver is on)" : sp.getInt("maxQ", 720) + "p  —  the picture height \"Auto\" may use");
    }

    private void pickQuality() {
        String[] items = new String[QUALITIES.length];
        int cur = 2;
        for (int i = 0; i < items.length; i++) {
            items[i] = QUALITIES[i] + "p";
            if (QUALITIES[i] == sp.getInt("maxQ", 720)) cur = i;
        }
        new AlertDialog.Builder(this).setTitle("Max quality")
            .setSingleChoiceItems(items, cur, (d, w) -> {
                sp.edit().putInt("maxQ", QUALITIES[w]).apply();
                apply(this);
                NativePlayer.clearCache();
                refreshQual();
                d.dismiss();
            }).show();
    }

    private static long size(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long n = 0;
        File[] fs = f.listFiles();
        if (fs != null) for (File c : fs) n += size(c);
        return n;
    }

    private static void wipe(File f) {
        if (f == null || !f.exists()) return;
        File[] fs = f.listFiles();
        if (fs != null) for (File c : fs) { if (c.isDirectory()) wipe(c); //noinspection ResultOfMethodCallIgnored
            c.delete(); }
    }

    private void refreshCache() {
        long n = size(getCacheDir()) + size(getExternalCacheDir());
        cacheSub.setText(String.format(Locale.US, "%.1f MB of temporary data", n / 1048576.0));
    }

    private void clearCache() {
        wipe(getCacheDir());
        wipe(getExternalCacheDir());
        NativePlayer.clearCache();
    }
}
