package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;

/** When the app comes to the front and the clipboard holds a video link: one tap offers "Save this link?". Asked once per link. */
final class ClipWatch {
    private ClipWatch() {}

    static boolean enabled(Context c) {
        return c.getSharedPreferences("ytp", Context.MODE_PRIVATE).getBoolean("clipDetect", true);
    }

    /** call when the window has focus (Android 10+ only lets the focused app read the clipboard) */
    static void check(final Activity a) {
        if (a == null || a.isFinishing() || !enabled(a)) return;
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null || cm.getPrimaryClip().getItemCount() == 0) return;
            CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(a);
            final String url = ExternalResolver.firstUrl(t == null ? null : t.toString());
            if (url == null || !ExternalResolver.looksSavable(url)) return;
            SharedPreferences sp = a.getSharedPreferences("ytp", Context.MODE_PRIVATE);
            if (url.equals(sp.getString("lastClip", ""))) return;          // already offered
            sp.edit().putString("lastClip", url).apply();

            boolean yt = ExternalResolver.isYoutube(url);
            String id = yt ? ExternalResolver.youtubeId(url) : ExternalResolver.idFor(url);
            if (id != null && !ExternalResolver.isPlaylist(url) && (YtSaver.find(a, id) != null || YtSaver.isDownloading(id))) return;

            String shown = url.length() > 80 ? url.substring(0, 77) + "…" : url;
            new AlertDialog.Builder(a)
                .setTitle(ExternalResolver.isPlaylist(url) ? "Save this playlist?" : "Save this link?")
                .setMessage(shown + "\n\nIt will be saved to the offline Library.")
                .setPositiveButton("Save", (d, w) -> ShareSaveActivity.beginAsk(a, java.util.Collections.singletonList(url), null))
                .setNegativeButton("Not now", null)
                .show();
        } catch (Exception ignored) { }
    }
}
