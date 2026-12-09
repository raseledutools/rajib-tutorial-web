package com.rajibtutorial.rasclone;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Settings of the Claude slots (Claude 1 .. Claude 5). Every slot runs in its own process with its own
 * web data, so each keeps its own login and several can run at the same time. Main process only.
 */
final class AccountStore {

    static final int SLOTS = 5;

    private AccountStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("claude_slots", Context.MODE_PRIVATE);
    }

    static String name(Context c, int slot) {
        return sp(c).getString("name" + slot, "Claude " + slot);
    }

    static void setName(Context c, int slot, String name) {
        sp(c).edit().putString("name" + slot, name).apply();
    }

    /** Your own hiding rules for claude.ai (empty = built-in look). */
    static String lookCss(Context c) {
        return sp(c).getString("look_css", "");
    }

    static String lookJs(Context c) {
        return sp(c).getString("look_js", "");
    }

    static void setLook(Context c, String css, String js) {
        sp(c).edit().putString("look_css", css).putString("look_js", js).apply();
    }

    /** How the user last left Claude: "full" (full page) or "float", and in which slot. */
    static String lastMode(Context c) {
        return sp(c).getString("last_mode", "");
    }

    static int lastSlot(Context c) {
        return sp(c).getInt("last_slot", 0);
    }

    static void setLast(Context c, String mode, int slot) {
        sp(c).edit().putString("last_mode", mode).putInt("last_slot", slot).apply();
    }

    /** Floating button stays on all the time (also after the phone restarts). */
    static boolean always(Context c) {
        return sp(c).getBoolean("always", false);
    }

    static void setAlways(Context c, boolean on) {
        sp(c).edit().putBoolean("always", on).apply();
    }

    /** Fast mode: every Claude is loaded in the background, so each opens at once (uses more memory). */
    static boolean fast(Context c) {
        return sp(c).getBoolean("fast", false);
    }

    static void setFast(Context c, boolean on) {
        sp(c).edit().putBoolean("fast", on).apply();
    }

    // ---------- app lock (phone's own screen lock) ----------

    private static final long UNLOCK_MS = 2 * 60 * 1000;

    static boolean lockOn(Context c) {
        return sp(c).getBoolean("lock", false);
    }

    static void setLockOn(Context c, boolean on) {
        sp(c).edit().putBoolean("lock", on).apply();
    }

    static void markUnlocked(Context c) {
        sp(c).edit().putLong("unlocked_at", System.currentTimeMillis()).apply();
    }

    /** True when the lock is on and the last unlock is older than two minutes. */
    static boolean needsUnlock(Context c) {
        return lockOn(c) && System.currentTimeMillis() - sp(c).getLong("unlocked_at", 0) > UNLOCK_MS;
    }
}
