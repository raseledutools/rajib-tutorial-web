package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * "আপডেট" button: compares with the clone-latest release and installs over the current app.
 * Same package and same signing key, so the clones and their data stay.
 */
final class Updater {

    private static final String BASE =
            "https://github.com/raseledutools/rajib-tutorial-web/releases/download/clone-latest/";
    private static volatile boolean busy;

    private Updater() {
    }

    static void start(Activity a) {
        if (busy) {
            toast(a, "আপডেট চলছে…");
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            toast(a, "আগে অনুমতিটা চালু করুন, তারপর আবার আপডেট চাপুন");
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + a.getPackageName())));
            return;
        }
        busy = true;
        toast(a, "দেখা হচ্ছে…");
        new Thread(() -> {
            try {
                run(a);
            } catch (Exception e) {
                toast(a, "আপডেট হয়নি: " + e.getMessage());
            } finally {
                busy = false;
            }
        }).start();
    }

    private static void run(Activity a) throws Exception {
        int latest = latestVersion();
        int mine = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionCode;
        if (latest <= mine) {
            toast(a, "নতুন কোনো আপডেট নেই (v1." + mine + ")");
            return;
        }
        toast(a, "v1." + latest + " নামছে…");
        DownloadManager dm = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(BASE + "RasClone.apk"))
                .setTitle("Ras Clone আপডেট")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(a, Environment.DIRECTORY_DOWNLOADS,
                        "RasClone-" + latest + "-" + System.currentTimeMillis() + ".apk");
        long id = dm.enqueue(request);

        for (int second = 0; second < 600; second++) {
            Thread.sleep(1000);
            try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(id))) {
                if (c == null || !c.moveToFirst()) throw new IllegalStateException("ডাউনলোড বাতিল হয়েছে");
                int state = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                if (state == DownloadManager.STATUS_FAILED) throw new IllegalStateException("ডাউনলোড ব্যর্থ");
                if (state != DownloadManager.STATUS_SUCCESSFUL) continue;
            }
            Intent install = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(dm.getUriForDownloadedFile(id), "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(install);
            return;
        }
        throw new IllegalStateException("অনেক সময় লাগছে, পরে চেষ্টা করুন");
    }

    private static int latestVersion() throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + "version.txt").openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setUseCaches(false);
        try (BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream()))) {
            return Integer.parseInt(in.readLine().trim());
        } finally {
            c.disconnect();
        }
    }

    private static void toast(Activity a, String text) {
        a.runOnUiThread(() -> Toast.makeText(a.getApplicationContext(), text, Toast.LENGTH_LONG).show());
    }
}
