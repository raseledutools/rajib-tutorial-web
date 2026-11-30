package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Equalizer, bass boost and volume boost for the native player. The effects are attached to the ExoPlayer's audio session,
 * so they also work in the mini player, the floating window and with the screen off. Settings are remembered.
 */
final class AudioFx {
    private AudioFx() {}

    private static Equalizer eq;
    private static LoudnessEnhancer le;
    private static BassBoost bb;
    private static int session;
    private static Context app;

    private static SharedPreferences sp() { return app.getSharedPreferences("ytp", Context.MODE_PRIVATE); }

    /** main thread: (re)attach the effects to the player's audio session */
    static void attach(Context c, int sessionId) {
        app = c.getApplicationContext();
        if (sessionId == 0) return;                                    // C.AUDIO_SESSION_ID_UNSET
        if (sessionId == session && (eq != null || le != null)) { apply(); return; }
        release();
        session = sessionId;
        try { eq = new Equalizer(0, sessionId); } catch (Throwable t) { eq = null; }
        try { le = new LoudnessEnhancer(sessionId); } catch (Throwable t) { le = null; }
        try { bb = new BassBoost(0, sessionId); } catch (Throwable t) { bb = null; }
        apply();
    }

    private static void release() {
        try { if (eq != null) eq.release(); } catch (Throwable ignored) { }
        try { if (le != null) le.release(); } catch (Throwable ignored) { }
        try { if (bb != null) bb.release(); } catch (Throwable ignored) { }
        eq = null; le = null; bb = null; session = 0;
    }

    private static int[] levels() {
        int n = eq == null ? 0 : eq.getNumberOfBands();
        int[] out = new int[n];
        String[] p = sp().getString("eqBands", "").split(",");
        for (int i = 0; i < n; i++) {
            try { out[i] = i < p.length && !p[i].isEmpty() ? Integer.parseInt(p[i].trim()) : 0; } catch (Exception e) { out[i] = 0; }
        }
        return out;
    }

    private static void saveLevels(int[] l) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.length; i++) sb.append(i == 0 ? "" : ",").append(l[i]);
        sp().edit().putString("eqBands", sb.toString()).apply();
    }

    static void apply() {
        if (app == null) return;
        SharedPreferences p = sp();
        if (eq != null) {
            try {
                boolean on = p.getBoolean("eqOn", false);
                if (on) {
                    short lo = eq.getBandLevelRange()[0], hi = eq.getBandLevelRange()[1];
                    int[] l = levels();
                    for (int i = 0; i < l.length; i++) eq.setBandLevel((short) i, (short) Math.max(lo, Math.min(hi, l[i])));
                }
                eq.setEnabled(on);
            } catch (Throwable ignored) { }
        }
        if (le != null) {
            try {
                int boost = p.getInt("boost", 0);                       // 0..100 % -> 0..12 dB
                le.setTargetGain(boost * 12);
                le.setEnabled(boost > 0);
            } catch (Throwable ignored) { }
        }
        if (bb != null) {
            try {
                int bass = p.getInt("bass", 0);
                if (bb.getStrengthSupported()) { bb.setStrength((short) (bass * 10)); bb.setEnabled(bass > 0); }
            } catch (Throwable ignored) { }
        }
    }

    // ── dialog ──

    private static int dp(Context c, int v) { return Ui.dp(c, v); }

    static void show(final Activity a) {
        if (app == null) app = a.getApplicationContext();
        final LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(a, 20), dp(a, 18), dp(a, 20), dp(a, 8));

        TextView title = new TextView(a);
        title.setText("🎚  Equalizer & volume boost");
        title.setTextColor(Color.WHITE);
        title.setTextSize(18);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));

        // equalizer on / off
        final Switch sw = new Switch(a);
        sw.setText("Equalizer");
        sw.setTextColor(Color.WHITE);
        sw.setTextSize(15);
        sw.setChecked(sp().getBoolean("eqOn", false));
        LinearLayout.LayoutParams swl = new LinearLayout.LayoutParams(-1, -2);
        swl.topMargin = dp(a, 14);
        col.addView(sw, swl);

        final LinearLayout bands = new LinearLayout(a);
        bands.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout presets = new LinearLayout(a);
        presets.setOrientation(LinearLayout.HORIZONTAL);

        if (eq == null) {
            TextView t = new TextView(a);
            t.setText("The equalizer needs a video to be playing first (or this phone does not support it). Start a video and open this again.");
            t.setTextColor(0xFFAAAAAA);
            t.setTextSize(13);
            t.setPadding(0, dp(a, 8), 0, dp(a, 8));
            col.addView(t, new LinearLayout.LayoutParams(-1, -2));
            sw.setEnabled(false);
        } else {
            HorizontalScrollView hs = new HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(presets, new HorizontalScrollView.LayoutParams(-2, -2));
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
            hl.topMargin = dp(a, 8);
            col.addView(hs, hl);
            presets.addView(chip(a, "Flat", v -> {
                int[] z = new int[eq.getNumberOfBands()];
                setAll(a, sw, bands, z);
            }));
            try {
                for (short i = 0; i < eq.getNumberOfPresets(); i++) {
                    final short pi = i;
                    presets.addView(chip(a, eq.getPresetName(i), v -> {
                        try {
                            eq.usePreset(pi);
                            int[] l = new int[eq.getNumberOfBands()];
                            for (int b = 0; b < l.length; b++) l[b] = eq.getBandLevel((short) b);
                            setAll(a, sw, bands, l);
                        } catch (Throwable ignored) { }
                    }));
                }
            } catch (Throwable ignored) { }
            col.addView(bands, new LinearLayout.LayoutParams(-1, -2));
            buildBands(a, bands, levels());
        }
        sw.setOnCheckedChangeListener((b, on) -> { sp().edit().putBoolean("eqOn", on).apply(); apply(); });

        // volume boost + bass boost
        col.addView(slider(a, "Volume boost", "boost", 100, "%"), top(a, 18));
        col.addView(slider(a, "Bass boost", "bass", 100, "%"), top(a, 10));
        TextView note = new TextView(a);
        note.setText("Volume boost over 60% can make some videos sound distorted.");
        note.setTextColor(0xFF888888);
        note.setTextSize(12);
        note.setPadding(0, dp(a, 6), 0, 0);
        col.addView(note, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(a);
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        new AlertDialog.Builder(a).setView(sv).setPositiveButton("Done", null).show();
    }

    private static LinearLayout.LayoutParams top(Context c, int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(c, dp);
        return lp;
    }

    private static TextView chip(Context c, String t, android.view.View.OnClickListener l) {
        TextView v = new TextView(c);
        v.setText(t);
        v.setTextColor(Color.WHITE);
        v.setTextSize(13);
        v.setGravity(Gravity.CENTER);
        v.setBackground(Ui.round(c, 0xFF2E2E2E, 17));
        v.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        v.setOnClickListener(l);
        Ui.press(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(c, 34));
        lp.rightMargin = dp(c, 8);
        v.setLayoutParams(lp);
        return v;
    }

    private static void setAll(Activity a, Switch sw, LinearLayout bands, int[] l) {
        saveLevels(l);
        sp().edit().putBoolean("eqOn", true).apply();
        if (!sw.isChecked()) sw.setChecked(true);
        apply();
        buildBands(a, bands, l);
    }

    private static void buildBands(final Activity a, LinearLayout box, final int[] lv) {
        box.removeAllViews();
        if (eq == null) return;
        final int lo = eq.getBandLevelRange()[0], hi = eq.getBandLevelRange()[1];
        for (int i = 0; i < lv.length; i++) {
            final int bi = i;
            int hz = eq.getCenterFreq((short) i) / 1000;
            final TextView lab = new TextView(a);
            lab.setTextColor(0xFFDDDDDD);
            lab.setTextSize(12);
            lab.setText(freq(hz) + "   " + db(lv[i]));
            box.addView(lab, top(a, 10));
            SeekBar sb = new SeekBar(a);
            sb.setMax(hi - lo);
            sb.setProgress(Math.max(0, Math.min(hi - lo, lv[i] - lo)));
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                    lab.setText(freq(eq == null ? 0 : eq.getCenterFreq((short) bi) / 1000) + "   " + db(p + lo));
                    if (!user) return;
                    lv[bi] = p + lo;
                    saveLevels(lv);
                    sp().edit().putBoolean("eqOn", true).apply();
                    apply();
                }
                @Override public void onStartTrackingTouch(SeekBar s) { }
                @Override public void onStopTrackingTouch(SeekBar s) { }
            });
            box.addView(sb, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private static String freq(int hz) { return hz >= 1000 ? (hz % 1000 == 0 ? (hz / 1000) + " kHz" : String.format(java.util.Locale.US, "%.1f kHz", hz / 1000.0)) : hz + " Hz"; }

    private static String db(int mb) { return (mb > 0 ? "+" : "") + String.format(java.util.Locale.US, "%.1f", mb / 100.0) + " dB"; }

    private static LinearLayout slider(final Activity a, final String name, final String key, int max, final String unit) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.VERTICAL);
        final TextView lab = new TextView(a);
        lab.setTextColor(Color.WHITE);
        lab.setTextSize(14);
        int cur = sp().getInt(key, 0);
        lab.setText(name + ": " + cur + unit);
        r.addView(lab, new LinearLayout.LayoutParams(-1, -2));
        SeekBar sb = new SeekBar(a);
        sb.setMax(max);
        sb.setProgress(cur);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                lab.setText(name + ": " + p + unit);
                if (!user) return;
                sp().edit().putInt(key, p).apply();
                apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        r.addView(sb, new LinearLayout.LayoutParams(-1, -2));
        return r;
    }
}
