package com.rajibtutorial;

import android.app.DownloadManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class UpdateChecker {

    static final String CHANNEL_ID   = "rt_update_v2";
    private static final String CHANNEL_NAME = "App updates";
    private static final int    NOTIF_ID     = 2001;
    private static final String PREFS_NAME   = "UpdatePrefs";
    private static final String KEY_LAST_TAG = "last_tag";

    /** Notification tap -> MainActivity with these extras -> in-app download + install prompt. */
    static final String EXTRA_APK_URL = "apk_url";
    static final String EXTRA_VERSION = "version";
    /** One fixed file name: every update overwrites the same file, so storage never fills up. */
    private static final String APK_FILE = "RajibTutorial-update.apk";

    private static final String API_URL =
        "https://api.github.com/repos/" + BuildConfig.GITHUB_OWNER +
        "/" + BuildConfig.GITHUB_REPO + "/releases/latest";

    // ── Callbacks ─────────────────────────────────────────────────────────
    public interface UpdateListener {
        void onUpdateAvailable(String version, String apkUrl);
    }

    /** Result callbacks for the sidebar "Check for Update" button (always on the main thread). */
    public interface ManualCheckListener {
        void onUpToDate(int installedCode);
        void onUpdateFound(String version, String apkUrl, String notes);
        void onError(String reason);
    }

    public interface DownloadProgressListener {
        void onProgress(int percent, long downloadedBytes, long totalBytes);
        /** apkFile hazir — Activity থেকে install intent চালাও */
        void onReadyToInstall(java.io.File apkFile);
        void onError(String reason);
    }

    private final Context              context;
    private       UpdateListener       updateListener;
    private       DownloadProgressListener progressListener;

    public UpdateChecker(Context context) {
        this.context = context;
        createNotificationChannel();
    }

    public void setUpdateListener(UpdateListener l)           { this.updateListener  = l; }
    public void setProgressListener(DownloadProgressListener l) { this.progressListener = l; }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Notifications about new Rajib Tutorial versions");
            ch.enableVibration(true);
            ch.setShowBadge(true);
            NotificationManager nm = context.getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    // ── Update check ──────────────────────────────────────────────────────
    public void checkForUpdate() { checkForUpdate(null); }

    private void postMain(Runnable r) { new Handler(Looper.getMainLooper()).post(r); }

    /** manual != null → user pressed the button: report every outcome and skip the notification. */
    public void checkForUpdate(final ManualCheckListener manual) {
        new Thread(() -> {
            try {
                String[] latest = fetchLatest();
                String tagName     = latest[0];
                String apkUrl      = latest[1];
                String releaseBody = latest[2];

                int remoteCode = 0;
                try { remoteCode = Integer.parseInt(tagName.replace("v","").trim()); }
                catch (Exception ignored) {}

                // ── Device এ actually installed versionCode পড়ো ──
                // BuildConfig.VERSION_CODE CI build এ সঠিক নাও হতে পারে
                int installedCode = BuildConfig.VERSION_CODE;
                try {
                    installedCode = context.getPackageManager()
                        .getPackageInfo(context.getPackageName(), 0).versionCode;
                } catch (Exception ignored) {}

                // remote version installed এর চেয়ে বেশি না হলে skip
                if (remoteCode <= installedCode) {
                    final int fInstalled = installedCode;
                    if (manual != null) postMain(() -> manual.onUpToDate(fInstalled));
                    return;
                }
                if (apkUrl.isEmpty()) {
                    if (manual != null) postMain(() -> manual.onError("Update file not found"));
                    return;
                }

                if (manual == null) AutoUpdate.enqueue(context, tagName, apkUrl);   // Wi-Fi: download + install by itself

                SharedPreferences prefs   = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                String            lastTag = prefs.getString(KEY_LAST_TAG, "");
                boolean           isNew   = !tagName.equals(lastTag);

                final String fApkUrl = apkUrl;
                final String fTag    = tagName;
                final String fBody   = releaseBody;

                new Handler(Looper.getMainLooper()).post(() -> {
                    // In-app banner — সবসময় দেখাও (version > installed)
                    if (updateListener != null) updateListener.onUpdateAvailable(fTag, fApkUrl);

                    if (manual != null) manual.onUpdateFound(fTag, fApkUrl, fBody);

                    // Notification — শুধু প্রথমবার (এই version এর জন্য), manual check এ নয়
                    if (isNew && manual == null) {
                        showUpdateNotification(fTag, fBody, fApkUrl);
                        prefs.edit().putString(KEY_LAST_TAG, fTag).apply();
                    }
                });

            } catch (Exception e) {
                e.printStackTrace();
                final String why = (e.getMessage() != null && !e.getMessage().isEmpty())
                    ? e.getMessage() : e.getClass().getSimpleName();
                if (manual != null) postMain(() -> manual.onError(why));
            }
        }).start();
    }

    /**
     * Background check used by UpdateWorker (runs even when the app is closed).
     * Blocking call — must NOT run on the main thread. Shows the "update available" notification
     * once per new release (same last_tag guard as the in-app check, so no duplicates).
     * Returns false only when the network lookup failed (WorkManager then retries later).
     */
    /**
     * Shows the "update available" notification straight from the FCM push (the push carries the release tag),
     * with no network call, so it works even when GitHub is slow or the phone has just woken up.
     * Returns true when there is nothing left to do (notified, already notified, or not newer).
     */
    boolean notifyForTag(String tag) {
        try {
            if (tag == null || tag.trim().isEmpty()) return false;
            tag = tag.trim();
            int remoteCode = Integer.parseInt(tag.replace("v", "").trim());
            int installedCode = BuildConfig.VERSION_CODE;
            try { installedCode = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode; }
            catch (Exception ignored) { }
            if (remoteCode <= installedCode) return true;
            AutoUpdate.enqueue(context, tag, REPO_URL + "/releases/download/" + tag + "/RajibTutorial.apk");
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (tag.equals(prefs.getString(KEY_LAST_TAG, ""))) return true;
            showUpdateNotification(tag, "", REPO_URL + "/releases/download/" + tag + "/RajibTutorial.apk");
            prefs.edit().putString(KEY_LAST_TAG, tag).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    boolean checkAndNotifyBlocking() {
        try {
            String[] latest = fetchLatest();
            String tagName = latest[0], apkUrl = latest[1], body = latest[2];
            int remoteCode = 0;
            try { remoteCode = Integer.parseInt(tagName.replace("v", "").trim()); }
            catch (Exception ignored) {}
            int installedCode = BuildConfig.VERSION_CODE;
            try {
                installedCode = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).versionCode;
            } catch (Exception ignored) {}
            if (remoteCode <= installedCode || apkUrl.isEmpty()) return true;
            AutoUpdate.enqueue(context, tagName, apkUrl);                          // Wi-Fi: download + install by itself

            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (tagName.equals(prefs.getString(KEY_LAST_TAG, ""))) return true;   // already notified
            showUpdateNotification(tagName, body, apkUrl);
            prefs.edit().putString(KEY_LAST_TAG, tagName).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static final String REPO_URL =
        "https://github.com/" + BuildConfig.GITHUB_OWNER + "/" + BuildConfig.GITHUB_REPO;

    /**
     * Latest release lookup → {tag, apkUrl, body}.
     * 1) github.com/.../releases/latest redirect — GitHub API rate limit এর আওতায় পড়ে না
     *    (shared mobile IP তে api.github.com 60/ঘণ্টা limit এ সহজেই 403 দেয়)।
     * 2) ব্যর্থ হলে api.github.com fallback। দুটোই ব্যর্থ হলে কারণসহ Exception।
     */
    private String[] fetchLatest() throws Exception {
        String why1;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(REPO_URL + "/releases/latest").openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10_000);
            c.setReadTimeout(10_000);
            int code = c.getResponseCode();
            String loc = c.getHeaderField("Location");
            c.disconnect();
            if (code >= 300 && code < 400 && loc != null && loc.contains("/tag/")) {
                String tag = loc.substring(loc.lastIndexOf("/tag/") + 5);
                int q = tag.indexOf('?'); if (q >= 0) tag = tag.substring(0, q);
                return new String[]{ tag, REPO_URL + "/releases/download/" + tag + "/RajibTutorial.apk", "" };
            }
            why1 = (code == 404) ? "No release found" : "HTTP " + code;
        } catch (Exception e) {
            why1 = e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : "");
        }

        HttpURLConnection conn = (HttpURLConnection) new URL(API_URL).openConnection();
        conn.setRequestProperty("Accept", "application/vnd.github.v3+json");
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(10_000);
        int code = conn.getResponseCode();
        if (code != 200) {
            throw new Exception(why1 + " / API HTTP " + code + (code == 403 ? " (rate limit)" : ""));
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        } finally { conn.disconnect(); }

        JSONObject json = new JSONObject(sb.toString());
        String apkUrl = "";
        JSONArray assets = json.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (a.getString("name").endsWith(".apk")) { apkUrl = a.getString("browser_download_url"); break; }
            }
        }
        return new String[]{ json.getString("tag_name"), apkUrl, json.optString("body", "") };
    }

    // ── Download APK — progress callback সহ ──────────────────────────────
    private DownloadManager.Request buildRequest(String apkUrl, String version,
                                                 String fileName, boolean hidden) {
        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(apkUrl))
            .setTitle("Rajib Tutorial " + version)
            .setDescription("Downloading update…")
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)
            .setMimeType("application/vnd.android.package-archive");
        req.setNotificationVisibility(hidden
            ? DownloadManager.Request.VISIBILITY_HIDDEN
            : DownloadManager.Request.VISIBILITY_VISIBLE);
        return req;
    }

    /** Deletes all downloaded update APKs (old version-named ones included). */
    static void cleanupApks(Context ctx) {
        try {
            File dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            File[] fs = dir == null ? null : dir.listFiles();
            if (fs == null) return;
            for (File f : fs) {
                String n = f.getName();
                if (n.startsWith("RajibTutorial") && n.endsWith(".apk")) {
                    if (n.equals("RajibTutorial-auto.apk") && AutoUpdate.hasPending(ctx)) continue;   // still waiting for its install screen
                    f.delete();
                }
            }
        } catch (Exception ignored) { }
    }

    public void startDownload(String apkUrl, String version) {
        final String fileName = APK_FILE;
        cleanupApks(context);   // remove every old update file first (same name is reused)

        final DownloadManager dm = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) {
            if (progressListener != null) progressListener.onError("DownloadManager unavailable");
            return;
        }

        long id;
        try {
            // VISIBILITY_HIDDEN এর জন্য DOWNLOAD_WITHOUT_NOTIFICATION permission লাগে
            id = dm.enqueue(buildRequest(apkUrl, version, fileName, true));
        } catch (Exception hiddenFailed) {
            try {
                // Permission/OS সমস্যা হলে system notification সহ চেষ্টা করো — crash করবে না
                id = dm.enqueue(buildRequest(apkUrl, version, fileName, false));
            } catch (Exception e) {
                if (progressListener != null)
                    progressListener.onError("Could not start the download: " + e.getMessage());
                return;
            }
        }
        final long downloadId = id;

        // Progress polling
        final Handler handler = new Handler(Looper.getMainLooper());
        Runnable poll = new Runnable() {
            @Override public void run() {
                Cursor c = null;
                try {
                    c = dm.query(new DownloadManager.Query().setFilterById(downloadId));
                    if (c == null || !c.moveToFirst()) {
                        // download মুছে ফেলা/cancel হয়েছে
                        if (progressListener != null) progressListener.onError("Download not found");
                        return;
                    }
                    int statusIdx = c.getColumnIndex(DownloadManager.COLUMN_STATUS);
                    int status    = statusIdx >= 0 ? c.getInt(statusIdx) : -1;

                    if (status == DownloadManager.STATUS_RUNNING ||
                        status == DownloadManager.STATUS_PAUSED) {

                        int totalIdx      = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES);
                        int downloadedIdx = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR);
                        long total        = totalIdx      >= 0 ? c.getLong(totalIdx)      : -1;
                        long downloaded   = downloadedIdx >= 0 ? c.getLong(downloadedIdx) : 0;

                        int percent = (total > 0) ? (int)((downloaded * 100L) / total) : 0;
                        if (progressListener != null)
                            progressListener.onProgress(percent, downloaded, total);
                        handler.postDelayed(this, 300);

                    } else if (status == DownloadManager.STATUS_SUCCESSFUL) {
                        if (progressListener != null) progressListener.onProgress(100, 0, 0);
                        handler.postDelayed(() -> triggerInstall(context, fileName), 400);

                    } else if (status == DownloadManager.STATUS_FAILED) {
                        int reasonIdx = c.getColumnIndex(DownloadManager.COLUMN_REASON);
                        int reason    = reasonIdx >= 0 ? c.getInt(reasonIdx) : -1;
                        if (progressListener != null)
                            progressListener.onError("Download failed: " + reason);
                    } else {
                        handler.postDelayed(this, 500); // PENDING
                    }
                } catch (Exception e) {
                    if (progressListener != null) progressListener.onError(String.valueOf(e.getMessage()));
                } finally {
                    if (c != null) c.close();
                }
            }
        };
        handler.postDelayed(poll, 500);
    }

    private void triggerInstall(Context ctx, String fileName) {
        File apkFile = new File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName);
        if (!apkFile.exists() || apkFile.length() < 1000) {
            if (progressListener != null) progressListener.onError("Update file not found");
            return;
        }
        // Activity context দরকার — callback দিয়ে MainActivity কে জানাই
        if (progressListener != null) progressListener.onReadyToInstall(apkFile);
    }

    // ── Professional notification ──────────────────────────────────────────
    void showUpdateNotification(String version, String body, String apkUrl) {
        // Tap opens the app, which downloads inside the app (progress bar) and then shows the install prompt.
        Intent dlIntent = new Intent(context, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_APK_URL, apkUrl)
            .putExtra(EXTRA_VERSION, version);
        PendingIntent dlPi = PendingIntent.getActivity(context, 0, dlIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent dismissIntent = new Intent(context, DownloadReceiver.class);
        dismissIntent.putExtra("dismiss", true);
        PendingIntent dismissPi = PendingIntent.getBroadcast(context, 1, dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String vNum  = version.replace("v","");
        String vName = "1." + vNum;

        String cleanBody = body
            .replaceAll("##\\s*","").replaceAll("\\*\\*([^*]+)\\*\\*","$1")
            .replaceAll(">\\s*","").replaceAll("-\\s*","• ").trim();
        if (cleanBody.length() > 180) cleanBody = cleanBody.substring(0,180) + "…";

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setColor(0xE8365D)
            .setContentTitle("Rajib Tutorial " + vName + " is available")
            .setContentText("Tap to download and install the new version")
            .setStyle(new NotificationCompat.BigTextStyle()
                .setBigContentTitle("🎉 Rajib Tutorial " + vName + " is here!")
                .bigText(cleanBody.isEmpty()
                    ? "This version includes bug fixes and improvements."
                    : cleanBody + "\n\nTap the button below to download and install.")
                .setSummaryText("Version " + vName))
            .addAction(android.R.drawable.stat_sys_download, "⬇️  Update now", dlPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Later", dismissPi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(dlPi);

        try { NotificationManagerCompat.from(context).notify(NOTIF_ID, builder.build()); }
        catch (SecurityException e) { e.printStackTrace(); }
    }

    // ── Old notifications still in the tray: tapping them now opens the app too (no external download) ──
    public static class DownloadReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            if (intent.getBooleanExtra("dismiss", false)) return;
            String apkUrl  = intent.getStringExtra(EXTRA_APK_URL);
            String version = intent.getStringExtra(EXTRA_VERSION);
            if (apkUrl == null || apkUrl.isEmpty()) return;
            try {
                ctx.startActivity(new Intent(ctx, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_APK_URL, apkUrl)
                    .putExtra(EXTRA_VERSION, version));
            } catch (Exception ignored) { }
        }
    }
}
