package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.schabi.newpipe.extractor.stream.StreamInfo;

/**
 * Share target: "Share" in Facebook / YouTube / any app -> pick this app -> the video goes straight into the
 * offline Library. No screen is shown; the user stays where they were. Progress and the result are notifications.
 */
public class ShareSaveActivity extends Activity {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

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
        begin(app, url);
        finish();                                   // back to the app the link came from
        overridePendingTransition(0, 0);
    }

    private static void toast(final Context c, final String m) {
        MAIN.post(() -> Toast.makeText(c, m, Toast.LENGTH_LONG).show());
    }

    /** shared by the Share target and the sidebar's "Paste link & save" */
    static void begin(final Context app, final String url) {
        final boolean yt = ExternalResolver.isYoutube(url);
        final String ytId = yt ? ExternalResolver.youtubeId(url) : null;
        if (yt && ytId == null) { toast(app, "This YouTube link is not a single video"); return; }
        final String id = yt ? ytId : ExternalResolver.idFor(url);

        if (YtSaver.find(app, id) != null) {
            toast(app, "Already saved offline ✓");
            Intent i = new Intent(app, SavedActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { app.startActivity(i); } catch (Exception ignored) { }
            return;
        }
        if (YtSaver.isDownloading(id)) { toast(app, "Already downloading"); return; }

        toast(app, "Saving offline…  (see the notification)");
        DlService.PENDING.incrementAndGet();
        DlService.start(app);
        new Thread(() -> {
            try {
                final YtSaver.Listener done = (vid, pct) -> {
                    if (pct == 100) Toast.makeText(app, "Saved offline ✓ — open ☰ → Library", Toast.LENGTH_LONG).show();
                    else if (pct == -1) Toast.makeText(app, YtSaver.lastError(vid), Toast.LENGTH_LONG).show();
                };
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
}
