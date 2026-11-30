package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.security.MessageDigest;
import java.security.SecureRandom;

/** PIN lock for Settings and Adult block (a few minutes stay unlocked after a correct PIN). */
final class PinLock {
    private PinLock() {}

    private static long until;                                   // elapsedRealtime until which it stays unlocked
    private static final long OPEN_MS = 3 * 60 * 1000L;

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("ytp", Context.MODE_PRIVATE); }

    static boolean has(Context c) { return !sp(c).getString("pinHash", "").isEmpty(); }
    static boolean unlocked() { return SystemClock.elapsedRealtime() < until; }

    private static String hash(String pin, String salt) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest((salt + ":" + pin).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    static void set(Context c, String pin) {
        byte[] r = new byte[8];
        new SecureRandom().nextBytes(r);
        StringBuilder salt = new StringBuilder();
        for (byte b : r) salt.append(String.format("%02x", b));
        sp(c).edit().putString("pinSalt", salt.toString()).putString("pinHash", hash(pin, salt.toString())).apply();
        until = SystemClock.elapsedRealtime() + OPEN_MS;
    }

    static boolean check(Context c, String pin) {
        SharedPreferences p = sp(c);
        String h = p.getString("pinHash", "");
        return !h.isEmpty() && h.equals(hash(pin, p.getString("pinSalt", "")));
    }

    static void remove(Context c) { sp(c).edit().remove("pinHash").remove("pinSalt").apply(); }

    private static EditText field(Context c, String hint) {
        EditText e = new EditText(c);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint(hint);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xFF888888);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});
        return e;
    }

    private static View pad(Context c, View... vs) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(c, 22);
        l.setPadding(p, Ui.dp(c, 8), p, 0);
        for (View v : vs) l.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return l;
    }

    /** runs ok now when there is no PIN / it is unlocked, otherwise asks for the PIN first (the screen stays hidden meanwhile) */
    static void guard(final Activity a, final Runnable ok, final boolean finishOnCancel) {
        if (!has(a) || (unlocked() && !Kids.on(a))) { ok.run(); return; }
        final View decor = a.getWindow().getDecorView();
        decor.setVisibility(View.INVISIBLE);
        final EditText et = field(a, "PIN");
        final AlertDialog d = new AlertDialog.Builder(a).setTitle("PIN দিন").setView(pad(a, et)).setCancelable(false)
            .setPositiveButton("OK", null)
            .setNegativeButton("Cancel", (x, w) -> { if (finishOnCancel) a.finish(); else decor.setVisibility(View.VISIBLE); })
            .create();
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (check(a, et.getText().toString())) {
                until = SystemClock.elapsedRealtime() + OPEN_MS;
                d.dismiss();
                decor.setVisibility(View.VISIBLE);
                ok.run();
            } else {
                et.setText("");
                et.setError("ভুল PIN");
            }
        });
    }

    /** always asks for the PIN (parent action), the screen stays visible */
    static void ask(final Activity a, final Runnable ok) {
        if (!has(a)) { ok.run(); return; }
        final EditText et = field(a, "PIN");
        final AlertDialog d = new AlertDialog.Builder(a).setTitle("Parent PIN").setView(pad(a, et))
            .setPositiveButton("OK", null).setNegativeButton("Cancel", null).create();
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (check(a, et.getText().toString())) { d.dismiss(); ok.run(); }
            else { et.setText(""); et.setError("ভুল PIN"); }
        });
    }

    /** asks for a new PIN twice; done runs after it is saved */
    static void askNew(final Activity a, final Runnable done) {
        final EditText p1 = field(a, "নতুন PIN (৪-৮ সংখ্যা)");
        final EditText p2 = field(a, "আবার লিখুন");
        final AlertDialog d = new AlertDialog.Builder(a).setTitle("PIN সেট করুন").setView(pad(a, p1, p2))
            .setPositiveButton("Save", null).setNegativeButton("Cancel", null).create();
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String x = p1.getText().toString();
            if (x.length() < 4) { p1.setError("কমপক্ষে ৪ সংখ্যা"); return; }
            if (!x.equals(p2.getText().toString())) { p2.setError("মিলছে না"); return; }
            set(a, x);
            d.dismiss();
            Toast.makeText(a, "PIN সেট হয়েছে", Toast.LENGTH_SHORT).show();
            if (done != null) done.run();
        });
    }
}
