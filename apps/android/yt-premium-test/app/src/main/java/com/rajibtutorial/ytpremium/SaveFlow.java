package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The "Save" button of both screens: quality + audio-only choice, queue, and the pause / cancel menu of a running download. */
final class SaveFlow {
    private SaveFlow() {}

    private static boolean busy;

    private static String fmtSize(long b) {
        if (b <= 0) return "size unknown";
        if (b >= 1024L * 1024 * 1024) return String.format(Locale.US, "%.2f GB", b / 1073741824.0);
        return String.format(Locale.US, "%.1f MB", b / 1048576.0);
    }

    static void show(final Activity a, final String id, String rawTitle) { show(a, id, rawTitle, null); }

    /** `onEnd` (may be null) runs when the whole flow is over (dialog closed / failed) - used by the Share chooser to close its window */
    static void show(final Activity a, final String id, String rawTitle, final Runnable onEnd) {
        if (id == null || id.isEmpty()) { if (onEnd != null) onEnd.run(); return; }
        if (YtSaver.isDownloading(id)) { manage(a, id); if (onEnd != null) onEnd.run(); return; }
        final boolean hasVideo = YtSaver.find(a, id) != null, hasAudio = YtSaver.findAudio(a, id) != null;
        if (hasVideo && hasAudio) { a.startActivity(new Intent(a, SavedActivity.class)); if (onEnd != null) onEnd.run(); return; }
        if (busy) { if (onEnd != null) onEnd.run(); return; }
        busy = true;
        final String ttl0 = rawTitle == null ? "" : rawTitle.replaceAll("\\s*-\\s*YouTube\\s*$", "");
        final AlertDialog wait = new AlertDialog.Builder(a).setTitle("Save").setMessage("Getting qualities…").setCancelable(false).show();
        new Thread(() -> {
            try {
                final String url = "https://www.youtube.com/watch?v=" + id;
                String tt = ttl0;
                if (tt.isEmpty()) { try { tt = YtResolver.streamInfo(id).getName(); } catch (Exception ignored) { } }
                final String ttl = tt == null ? "" : tt;
                final List<YtResolver.Opt> opts = hasVideo ? new ArrayList<YtResolver.Opt>() : YtResolver.options(url);
                YtResolver.Opt au = null;
                if (!hasAudio) { try { au = YtResolver.audioOption(url); } catch (Exception ignored) { } }
                final YtResolver.Opt audio = au;
                a.runOnUiThread(() -> {
                    busy = false;
                    try { wait.dismiss(); } catch (Exception ignored) { }
                    if (a.isFinishing()) return;
                    choose(a, id, ttl, opts, audio, hasVideo, onEnd);
                });
            } catch (final Exception e) {
                a.runOnUiThread(() -> {
                    busy = false;
                    try { wait.dismiss(); } catch (Exception ignored) { }
                    Toast.makeText(a, "Could not get qualities: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    if (onEnd != null) onEnd.run();
                });
            }
        }).start();
    }

    private static void choose(final Activity a, final String id, final String ttl, final List<YtResolver.Opt> opts, final YtResolver.Opt audio, boolean hasVideo, final Runnable onEnd) {
        final List<String> labels = new ArrayList<>();
        final List<YtResolver.Opt> picks = new ArrayList<>();
        final List<Boolean> isAudio = new ArrayList<>();
        for (YtResolver.Opt o : opts) { labels.add(o.label + "     •     " + fmtSize(o.bytes)); picks.add(o); isAudio.add(false); }
        if (audio != null) { labels.add("🎵  " + audio.label + "     •     " + fmtSize(audio.bytes)); picks.add(audio); isAudio.add(true); }
        if (labels.isEmpty()) { a.startActivity(new Intent(a, SavedActivity.class)); if (onEnd != null) onEnd.run(); return; }
        String title = hasVideo ? "Video is saved — save the audio" : "Save — choose quality";
        if (YtSaver.wifiOnly(a) && !YtSaver.onWifi(a)) title += "\n(Wi-Fi only is on: it starts when you are on Wi-Fi)";
        final boolean[] next = {false};                 // a quality was picked: the folder question follows, so the flow is not over yet
        new AlertDialog.Builder(a).setTitle(title).setItems(labels.toArray(new String[0]), (d, which) -> {
            next[0] = true;
            final YtResolver.Opt o = picks.get(which);
            final boolean au = isAudio.get(which);
            FolderPick.ask(a, null, folder -> {
                final Context app = a.getApplicationContext();
                YtSaver.start(app, id, ttl, o.res, au, au ? 0 : o.height(), folder, (vid, pct) -> {
                    if (pct == 100) Toast.makeText(app, (au ? "Audio saved ✓" : "Saved ✓") + " — open ☰ → Library", Toast.LENGTH_SHORT).show();
                    else if (pct == -1) Toast.makeText(app, YtSaver.lastError(vid), Toast.LENGTH_LONG).show();
                });
                int st = YtSaver.state(id);
                Toast.makeText(app, st == YtSaver.ST_WIFI ? "Waiting for Wi-Fi…" : st == YtSaver.ST_QUEUED ? "Added to the download queue" : (au ? "Saving audio…" : "Saving " + o.label + "…"), Toast.LENGTH_SHORT).show();
                if (onEnd != null) onEnd.run();
            }, onEnd);
        }).setNegativeButton("Cancel", null).setOnDismissListener(dd -> { if (!next[0] && onEnd != null) onEnd.run(); }).show();
    }

    /** the Save button while this video is in the queue */
    private static void manage(final Activity a, final String id) {
        final int st = YtSaver.state(id);
        final boolean paused = st == YtSaver.ST_PAUSED;
        String[] items = {paused ? "▶  Resume" : "⏸  Pause", "✕  Cancel download", "📁  Open Library"};
        new AlertDialog.Builder(a).setTitle(YtSaver.titleOf(id)).setItems(items, (d, w) -> {
            if (w == 0) { if (paused) YtSaver.resume(id); else YtSaver.pause(id); }
            else if (w == 1) { YtSaver.cancel(id); Toast.makeText(a, "Download cancelled", Toast.LENGTH_SHORT).show(); }
            else a.startActivity(new Intent(a, SavedActivity.class));
        }).setNegativeButton("Close", null).show();
    }
}
