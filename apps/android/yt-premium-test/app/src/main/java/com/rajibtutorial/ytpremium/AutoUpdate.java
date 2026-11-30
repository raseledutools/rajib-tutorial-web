package com.rajibtutorial.ytpremium;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.os.Build;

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

/**
 * Auto update on Wi-Fi: when a new version is announced the APK is downloaded in the background (only on an unmetered
 * network — WorkManager waits for Wi-Fi) and handed to the system installer through a PackageInstaller session.
 * Android 12+ installs it without a prompt when this app installed the previous version through the same route
 * (the very first time, or on older Android, you get a "Tap to install" notification instead).
 */
public class AutoUpdate extends Worker {
    static final String KEY = "autoUpdate";

    public AutoUpdate(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    static boolean enabled(Context c) { return c.getSharedPreferences("ytp", Context.MODE_PRIVATE).getBoolean(KEY, true); }

    /** called when a newer release is found; the job runs as soon as the phone is on Wi-Fi */
    static void enqueue(Context c, Updater.Latest l) {
        try {
            if (!enabled(c)) return;
            c.getSharedPreferences("ytp_update", Context.MODE_PRIVATE).edit()
                .putInt("autoCode", l.code).putString("autoTag", l.tag).putString("autoUrl", l.url).apply();
            Data in = new Data.Builder().putInt("code", l.code).putString("url", l.url).build();
            OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(AutoUpdate.class)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .setInputData(in).build();
            WorkManager.getInstance(c.getApplicationContext())
                .enqueueUniqueWork("ytp_auto_update_" + l.code, ExistingWorkPolicy.KEEP, req);
        } catch (Throwable ignored) { }
    }

    @NonNull @Override
    public Result doWork() {
        Context c = getApplicationContext();
        int code = getInputData().getInt("code", 0);
        String url = getInputData().getString("url");
        if (url == null || code <= Updater.installedCode(c) || !enabled(c)) return Result.success();
        try {
            File apk = Updater.apkFile(c);
            SharedPreferences p = c.getSharedPreferences("ytp_update", Context.MODE_PRIVATE);
            if (!(apk.exists() && p.getInt("autoDl", 0) == code && apk.length() > 0)) {
                File part = new File(apk.getAbsolutePath() + ".part");
                HttpURLConnection h = Updater.open(url);
                h.setInstanceFollowRedirects(true);
                h.setReadTimeout(30000);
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
                fallback(c, code);                       // "install unknown apps" not allowed yet: the notification opens the normal flow
                return Result.success();
            }
            install(c, apk);
            return Result.success();
        } catch (Exception e) {
            if (getRunAttemptCount() < 4) return Result.retry();
            fallback(c, code);
            return Result.failure();
        }
    }

    static void fallback(Context c, int code) {
        SharedPreferences p = c.getSharedPreferences("ytp_update", Context.MODE_PRIVATE);
        Notifs.update(c, p.getString("autoTag", "ytp-v" + code), code, p.getString("autoUrl", ""), null);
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
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = Build.VERSION.SDK_INT >= 33 ? i.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class) : (Intent) i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm == null) return;
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { c.startActivity(confirm); } catch (Throwable ignored) { }     // works while the app is on screen
                Notifs.init(c);
                PendingIntent pend = PendingIntent.getActivity(c, 11, confirm, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                int code = c.getSharedPreferences("ytp_update", Context.MODE_PRIVATE).getInt("autoCode", 0);
                android.app.Notification n = new NotificationCompat.Builder(c, Notifs.CH_UPDATE)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Update 1." + code + " is downloaded")
                    .setContentText("Tap to install")
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(pend)
                    .addAction(android.R.drawable.stat_sys_download_done, "Install", pend)
                    .build();
                try { androidx.core.app.NotificationManagerCompat.from(c).notify(4711, n); } catch (SecurityException ignored) { }
            } else if (st != PackageInstaller.STATUS_SUCCESS) {
                fallback(c, c.getSharedPreferences("ytp_update", Context.MODE_PRIVATE).getInt("autoCode", 0));
            }
        }
    }
}
