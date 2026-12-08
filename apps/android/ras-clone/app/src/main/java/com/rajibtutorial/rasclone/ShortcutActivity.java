package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import top.niunaijun.blackbox.BlackBoxCore;

/** Opened by a home-screen icon: starts that clone directly, without showing the clone list. */
public class ShortcutActivity extends Activity {

    static final String EXTRA_PKG = "pkg";
    static final String EXTRA_USER = "user";
    /** true = stop the clone first, then start it again (fresh start). */
    static final String EXTRA_RESTART = "restart";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String pkg = getIntent().getStringExtra(EXTRA_PKG);
        int userId = getIntent().getIntExtra(EXTRA_USER, 0);
        final boolean restart = getIntent().getBooleanExtra(EXTRA_RESTART, false);
        if (pkg == null) {
            finish();
            return;
        }
        Toast.makeText(this, "চালু হচ্ছে…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            if (restart) {
                try {
                    BlackBoxCore.get().stopPackage(pkg, userId);
                    Thread.sleep(800);
                } catch (Throwable t) {
                    Log.e("RasClone", "restart stop failed", t);
                }
            }
            boolean ok = false;
            // after a cold start the engine process may need a moment
            for (int attempt = 0; attempt < 4 && !ok; attempt++) {
                try {
                    ok = BlackBoxCore.get().launchApk(pkg, userId);
                    if (!ok) Thread.sleep(1000);
                } catch (Throwable t) {
                    Log.e("RasClone", "shortcut launch failed", t);
                }
            }
            final boolean started = ok;
            runOnUiThread(() -> {
                if (!started) Toast.makeText(this, "চালু করা গেল না। Ras Clone খুলে চেষ্টা করুন।", Toast.LENGTH_LONG).show();
                finish();
            });
        }).start();
    }
}
