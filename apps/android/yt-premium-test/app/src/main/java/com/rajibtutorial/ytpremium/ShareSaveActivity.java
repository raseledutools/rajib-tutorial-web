package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.schabi.newpipe.extractor.stream.StreamInfo;

import java.util.List;

/**
 * Share target: "Share" in Facebook / YouTube / any app -> pick this app -> the video goes straight into the
 * offline Library. No screen is shown (unless Settings -> "Share asks quality / audio" is on, then a small menu).
 * Also used by the sidebar's "Paste link and save" and the clipboard prompt. Handles YouTube playlists too.
 */
public class ShareSaveActivity extends Activity {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int PLAYLIST_MAX = 100;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent in = getIntent();
        String text = null;
        if (in != null) {
            text = in.getStringExtra(Intent.EXTRA_TEXT);
            if (text == null && in.getData() != null) text = in.getData().toString();
        }
        final String url = ExternalResolver.firstUrl(text);
        final Context app = getApplicationContext();
        if (url == null) {
            Toast.makeText(app, "No video link found in what was shared", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Notifs.init(app);
        YtSaver.restore(app);

        if (ExternalResolver.videoInPlaylist(url)) {            // watch?v=..&list=..: ask once - this video or the whole playlist
            beginAsk(this, java.util.Collections.singletonList(url), this::finish);
            return;
        }
        String ytId = ExternalResolver.isYoutube(url) ? ExternalResolver.youtubeId(url) : null;
        boolean ask = getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("shareAsk", false);
        if (ask && ytId != null && !ExternalResolver.isPlaylist(url) && YtSaver.find(app, ytId) == null && !YtSaver.isDownloading(ytId)) {
            chooser(app, url, ytId);
            return;
        }
        begin(app, url, false);
        finish();                                   // back to the app the link came from
        overridePendingTransition(0, 0);
    }

    /** optional menu (Settings -> Share asks quality / audio) */
    private void chooser(final Context app, final String url, final String id) {
        final boolean[] keep = {false};
        AlertDialog d = new AlertDialog.Builder(this).setTitle("Save offline")
            .setItems(new String[]{"⬇  Best quality (auto)", "🎚  Choose quality…", "🎵  Audio only (M4A)"}, (dd, w) -> {
                if (w == 0) begin(app, url, false);
                else if (w == 1) { keep[0] = true; SaveFlow.show(this, id, "", this::finish); }
                else beginAudio(app, id);
            }).create();
        d.setOnDismissListener(x -> { if (!keep[0]) finish(); });
        d.show();
    }

    private static void toast(final Context c, final String m) {
        MAIN.post(() -> Toast.makeText(c, m, Toast.LENGTH_LONG).show());
    }

    private static YtSaver.Listener doneListener(final Context app) {
        return (vid, pct) -> {
            if (pct == 100) Toast.makeText(app, "Saved offline ✓ — open ☰ → Library", Toast.LENGTH_LONG).show();
            else if (pct == -1) Toast.makeText(app, YtSaver.lastError(vid), Toast.LENGTH_LONG).show();
        };
    }

    /** shared by the Share target, the sidebar's "Paste link and save" and the clipboard prompt */
    static void begin(Context app, String url) { begin(app, url, false); }

    /** quiet = one of many pasted links: no per-link toasts */
    static void begin(final Context app, final String url, final boolean quiet) {
        final boolean yt = ExternalResolver.isYoutube(url);
        if (yt && ExternalResolver.isPlaylist(url)) { beginPlaylist(app, url); return; }
        final String ytId = yt ? ExternalResolver.youtubeId(url) : null;
        if (yt && ytId == null) { if (!quiet) toast(app, "This YouTube link is not a single video"); return; }
        final String id = yt ? ytId : ExternalResolver.idFor(url);

        if (YtSaver.find(app, id) != null) {
            if (!quiet) {
                toast(app, "Already saved offline ✓");
                try { app.startActivity(new Intent(app, SavedActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
            }
            return;
        }
        if (YtSaver.isDownloading(id)) { if (!quiet) toast(app, "Already downloading"); return; }

        if (!quiet) toast(app, "Saving offline…  (see the notification)");
        DlService.PENDING.incrementAndGet();
        DlService.start(app);
        new Thread(() -> {
            try {
                final YtSaver.Listener done = doneListener(app);
                if (yt) {
                    String title = "";
                    try {
                        StreamInfo si = YtResolver.streamInfo(id);
                        if (si != null && si.getName() != null) title = si.getName();
                    } catch (Exception ignored) { /* the download itself will report a real problem */ }
                    YtSaver.start(app, id, title, null, false, 0, null, done);
                } else {
                    ExternalResolver.Result r = ExternalResolver.resolve(url);
                    YtSaver.startExternal(app, id, r.title, url, r.res, done);
                }
            } catch (Exception e) {
                String m = e.getMessage() == null ? "Could not get the video" : e.getMessage();
                toast(app, m);
                Notifs.note(app, "Could not save the video", m);
            } finally {
                DlService.PENDING.decrementAndGet();
            }
        }).start();
    }

    /** audio only (M4A) of one YouTube video */
    static void beginAudio(final Context app, final String id) {
        if (YtSaver.findAudio(app, id) != null) { toast(app, "Audio is already saved ✓"); return; }
        if (YtSaver.isDownloading(id)) { toast(app, "Already downloading"); return; }
        toast(app, "Saving audio…  (see the notification)");
        DlService.PENDING.incrementAndGet();
        DlService.start(app);
        new Thread(() -> {
            try {
                String title = "";
                try { StreamInfo si = YtResolver.streamInfo(id); if (si != null && si.getName() != null) title = si.getName(); } catch (Exception ignored) { }
                YtSaver.start(app, id, title, null, true, 0, null, doneListener(app));
            } finally {
                DlService.PENDING.decrementAndGet();
            }
        }).start();
    }

    /** a whole YouTube playlist: every video goes into the queue, saved in a Library folder named like the playlist */
    static void beginPlaylist(final Context app, final String url) {
        toast(app, "Reading the playlist…");
        DlService.PENDING.incrementAndGet();
        DlService.start(app);
        new Thread(() -> {
            try {
                YtResolver.Pl pl = YtResolver.playlist(url, PLAYLIST_MAX);
                if (pl.items.isEmpty()) { toast(app, "This playlist is empty or private"); return; }
                String folder = Lib.clean(pl.name);
                if (folder.isEmpty()) folder = null;
                saveItems(app, folder, pl.items, pl.items.size() >= PLAYLIST_MAX);
            } catch (Exception e) {
                String m = e.getMessage() == null ? "Could not read the playlist" : e.getMessage();
                toast(app, m);
                Notifs.note(app, "Could not read the playlist", m);
            } finally {
                DlService.PENDING.decrementAndGet();
            }
        }).start();
    }

    /** puts the given {videoId, title} videos into the download queue (already saved ones are skipped) and tells how many */
    static void saveItems(final Context app, final String folder, final List<String[]> items, final boolean capped) {
        DlService.PENDING.incrementAndGet();
        DlService.start(app);
        new Thread(() -> {
            try {
                int added = 0, skipped = 0;
                for (String[] it : items) {
                    String id = it[0];
                    if (YtSaver.find(app, id) != null || YtSaver.isDownloading(id)) { skipped++; continue; }
                    YtSaver.start(app, id, it[1], null, false, 0, folder, null);
                    added++;
                }
                toast(app, "Playlist" + (folder != null ? " “" + folder + "”" : "") + ": " + added + " video" + (added == 1 ? "" : "s")
                    + " added to the queue" + (skipped > 0 ? " (" + skipped + " already saved)" : "")
                    + (capped ? " — first " + PLAYLIST_MAX + " only" : ""));
            } finally {
                DlService.PENDING.decrementAndGet();
            }
        }).start();
    }

    /** every link of a pasted text goes into the queue; returns how many links there were */
    static int beginMany(Context app, List<String> urls) {
        for (String u : urls) begin(app, u, urls.size() > 1);
        return urls.size();
    }

    /**
     * Like beginMany, but when a link is a video inside a playlist (watch?v=..&list=..) it first asks:
     * only this video, or the whole playlist. `onEnd` (may be null) runs when the question is over.
     */
    static void beginAsk(Activity a, final List<String> urls, final Runnable onEnd) {
        final Context app = a.getApplicationContext();
        boolean ask = false;
        for (String u : urls) if (ExternalResolver.videoInPlaylist(u)) { ask = true; break; }
        if (!ask) { beginMany(app, urls); if (onEnd != null) onEnd.run(); return; }
        new AlertDialog.Builder(a).setTitle("This video is in a playlist")
            .setItems(new String[]{"⬇  Only this video", "📚  The whole playlist"}, (d, w) -> {
                java.util.List<String> out = new java.util.ArrayList<>();
                for (String u : urls) {
                    String pl = w == 1 && ExternalResolver.videoInPlaylist(u) ? ExternalResolver.playlistUrl(u) : null;
                    String x = pl != null ? pl : u;
                    if (!out.contains(x)) out.add(x);
                }
                beginMany(app, out);
            })
            .setOnDismissListener(d -> { if (onEnd != null) onEnd.run(); })
            .show();
    }
}
