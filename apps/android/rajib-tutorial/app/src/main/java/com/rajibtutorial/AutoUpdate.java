package com.rajibtutorial;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Environment;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Auto update on Wi-Fi (same system as the YouTube Premium app): when a newer release is found the APK is downloaded in
 * the background (WorkManager waits for an unmetered network, so mobile data is never used) and handed to the system
 * installer through a PackageInstaller session.
 * Android 12+ installs it without any prompt once this app has installed a previous version through this route; the very
 * first time (and on older Android) a "Tap to install" notification appears instead. If anything fails, the normal
 * "update available" notification (tap = in-app download + install) is shown, so an update can never get lost.
 */
public class AutoUpdate extends Worker {
    private static final String PREFS = "rt_auto_update";
    /** one fixed file name; UpdateChecker.cleanupApks() removes it on the next app start (it is "RajibTutorial*.apk") */
    private static final String APK_FILE = "RajibTutorial-auto.apk";

    public AutoUpdate(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    static boolean enabled(Context c) { return AppSettings.autoUpdate(c); }

    static int codeOf(String tag) {
        try { return Integer.parseInt(tag.replaceAll("[^0-9]", "")); } catch (Exception e) { return 0; }
    }

    static int installedCode(Context c) {
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            return BuildConfig.VERSION_CODE;
        }
    }

    static File apkFile(Context c) {
        File d = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (d == null) d = c.getCacheDir();
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return new File(d, APK_FILE);
    }

    /** true while a downloaded update is waiting for its install screen (keeps the APK from being cleaned up) */
    static boolean hasPending(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int code = p.getInt("pendingCode", 0);
        return code > installedCode(c) && apkFile(c).exists();
    }

    /** an update was downloaded but Android did not allow its install screen from the background: show it as soon as the app is opened */
    static File takePending(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int code = p.getInt("pendingCode", 0);
        if (code == 0) return null;
        File apk = apkFile(c);
        if (code <= installedCode(c) || !apk.exists() || apk.length() == 0) { p.edit().remove("pendingCode").apply(); return null; }
        p.edit().remove("pendingCode").apply();
        return apk;
    }

    /** called whenever a newer release is found; the job runs as soon as the phone is on Wi-Fi (once per version) */
    static void enqueue(Context c, String tag, String url) {
        try {
            int code = codeOf(tag);
            if (!enabled(c) || code <= installedCode(c) || url == null || url.isEmpty()) return;
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("autoCode", code).putString("autoTag", tag).putString("autoUrl", url).apply();
            Data in = new Data.Builder().putInt("code", code).putString("tag", tag).putString("url", url).build();
            OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(AutoUpdate.class)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .setInputData(in).build();
            WorkManager.getInstance(c.getApplicationContext())
                .enqueueUniqueWork("rt_auto_update_" + code, ExistingWorkPolicy.KEEP, req);
        } catch (Throwable ignored) { }
    }

    @NonNull @Override
    public Result doWork() {
        Context c = getApplicationContext();
        int code = getInputData().getInt("code", 0);
        String tag = getInputData().getString("tag");
        String url = getInputData().getString("url");
        if (url == null || code <= installedCode(c) || !enabled(c)) return Result.success();
        try {
            File apk = apkFile(c);
            SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (!(apk.exists() && p.getInt("autoDl", 0) == code && apk.length() > 0)) {
                File part = new File(apk.getAbsolutePath() + ".part");
                HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                h.setInstanceFollowRedirects(true);
                h.setConnectTimeout(15000);
                h.setReadTimeout(30000);
                h.setRequestProperty("User-Agent", "RajibTutorial-updater");
                try {
                    if (h.getResponseCode() != 200) throw new Exception("HTTP " + h.getResponseCode());
                    long total = h.getContentLengthLong();
                    try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
                        byte[] buf = new byte[32768];
                        int n;
                        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                    }
                    if (total > 0 && part.length() < total) throw new Exception("connection lost");
                } finally { h.disconnect(); }
                if (apk.exists()) apk.delete();
                if (!part.renameTo(apk)) throw new Exception("could not save");
                p.edit().putInt("autoDl", code).apply();
            }
            if (Build.VERSION.SDK_INT >= 26 && !c.getPackageManager().canRequestPackageInstalls()) {
                fallback(c, tag, url);                   // "install unknown apps" not allowed yet: the notification opens the normal flow
                return Result.success();
            }
            install(c, apk);
            return Result.success();
        } catch (Exception e) {
            if (getRunAttemptCount() < 4) return Result.retry();
            fallback(c, tag, url);
            return Result.failure();
        }
    }

    /** the normal "Update available" notification: tap = download inside the app + install prompt */
    static void fallback(Context c, String tag, String url) {
        try {
            if (tag == null || url == null) return;
            new UpdateChecker(c).showUpdateNotification(tag, "", url);
        } catch (Throwable ignored) { }
    }

    private static void install(Context c, File apk) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(sp);
        PackageInstaller.Session s = pi.openSession(id);
        try {
            try (OutputStream out = s.openWrite("update.apk", 0, apk.length()); InputStream in = new FileInputStream(apk)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                s.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pend = PendingIntent.getBroadcast(c, id, new Intent(c, Result2.class), flags);
            s.commit(pend.getIntentSender());
        } catch (Exception e) {
            s.abandon();
            throw e;
        } finally {
            s.close();
        }
    }

    /** the system's answer to the install session */
    public static class Result2 extends BroadcastReceiver {
        @SuppressWarnings({"deprecation", "unchecked"})
        @Override public void onReceive(Context c, Intent i) {
            int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
            SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = Build.VERSION.SDK_INT >= 33 ? i.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class) : (Intent) i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm == null) return;
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                p.edit().putInt("pendingCode", p.getInt("autoCode", 0)).apply();         // the app asks again the next time it is opened
                try { c.startActivity(confirm); } catch (Throwable ignored) { }       // opens at once while the app is on screen or has "display over other apps"
                new UpdateChecker(c);                                                // makes sure the notification channel exists
                PendingIntent pend = PendingIntent.getActivity(c, 11, confirm, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                int code = p.getInt("autoCode", 0);
                NotificationCompat.Builder nb = new NotificationCompat.Builder(c, UpdateChecker.CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setColor(0xE8365D)
                    .setContentTitle("Rajib Tutorial 1." + code + " is downloaded")
                    .setContentText("Tap to install")
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setAutoCancel(true)
                    .setContentIntent(pend)
                    .addAction(android.R.drawable.stat_sys_download_done, "Install", pend);
                boolean fullScreen = true;
                if (Build.VERSION.SDK_INT >= 34) {
                    android.app.NotificationManager nm = c.getSystemService(android.app.NotificationManager.class);
                    fullScreen = nm != null && nm.canUseFullScreenIntent();
                }
                if (fullScreen) nb.setFullScreenIntent(pend, true);                  // the install screen pops up by itself (screen off / idle), else a heads-up banner
                try { androidx.core.app.NotificationManagerCompat.from(c).notify(2002, nb.build()); } catch (SecurityException ignored) { }
            } else if (st != PackageInstaller.STATUS_SUCCESS) {
                fallback(c, p.getString("autoTag", null), p.getString("autoUrl", null));
            }
        }
    }
}
