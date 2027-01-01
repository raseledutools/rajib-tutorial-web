package com.rajibtutorial;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import java.io.File;

/** In-app update for the native screen: check at launch, download with progress, open the installer. */
final class AppUpdater {
    private final Activity a;
    private final UpdateChecker checker;
    private AlertDialog dialog;
    private ProgressBar bar;
    private TextView status;
    private File apk;
    private boolean visible, installWhenBack, downloading;

    AppUpdater(Activity activity) {
        a = activity;
        checker = new UpdateChecker(a);
        checker.setUpdateListener((version, url) -> offer(version, url));
        checker.setProgressListener(new UpdateChecker.DownloadProgressListener() {
            @Override public void onProgress(int percent, long done, long total) {
                a.runOnUiThread(() -> {
                    if (bar != null) bar.setProgress(percent);
                    if (status != null) status.setText("Downloading… " + percent + "%");
                });
            }

            @Override public void onReadyToInstall(File file) {
                a.runOnUiThread(() -> {
                    downloading = false;
                    apk = file;
                    if (bar != null) bar.setProgress(100);
                    if (status != null) status.setText("✅ Download complete");
                    if (dialog != null && dialog.isShowing())
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.VISIBLE);
                    if (visible) install(file); else installWhenBack = true;
                });
            }

            @Override public void onError(String reason) {
                a.runOnUiThread(() -> {
                    downloading = false;
                    if (status != null) status.setText("❌ Something went wrong. Please try again.");
                });
            }
        });
    }

    /** Called once when the app opens. */
    void checkAtLaunch() {
        UpdateChecker.cleanupApks(a);
        checker.checkForUpdate();
    }

    private void offer(String version, String url) {
        if (a.isFinishing() || downloading || (dialog != null && dialog.isShowing())) return;
        dialog = new AlertDialog.Builder(a)
            .setTitle("🎉 Update available")
            .setMessage("Rajib E-Face v1." + version.replace("v", "") + " is available.")
            .setPositiveButton("Update now", (d, w) -> download(url, version))
            .setNegativeButton("Later", null)
            .show();
    }

    void download(String url, String version) {
        if (downloading || a.isFinishing()) return;
        if (dialog != null) dialog.dismiss();
        downloading = true;
        apk = null;

        int pad = Ui.dp(a, 20);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad, pad, 0);
        bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        status = new TextView(a);
        status.setText("Starting…");
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        col.addView(status);

        dialog = new AlertDialog.Builder(a)
            .setTitle("App update")
            .setView(col)
            .setCancelable(false)
            .setPositiveButton("Install now", null)
            .setNegativeButton("Hide", null)
            .show();
        View install = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        install.setVisibility(View.GONE);
        install.setOnClickListener(v -> { if (apk != null) install(apk); });   // keeps the dialog open
        checker.startDownload(url, version);
    }

    void onResume() {
        visible = true;
        if (installWhenBack && apk != null) {
            installWhenBack = false;
            install(apk);
            return;
        }
        File waiting = AutoUpdate.takePending(a);   // background auto-update waiting for its install screen
        if (waiting != null) { apk = waiting; install(waiting); }
    }

    void onPause() { visible = false; }

    private void install(File file) {
        try {
            if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
                Toast.makeText(a, "Allow installs from this app, then come back", Toast.LENGTH_LONG).show();
                apk = file;
                installWhenBack = true;
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + a.getPackageName())));
                return;
            }
            Uri uri = androidx.core.content.FileProvider.getUriForFile(a, a.getPackageName() + ".provider", file);
            a.startActivity(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Exception e) {
            Toast.makeText(a, "Could not install: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
