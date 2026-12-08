package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.core.system.user.BUserInfo;
import top.niunaijun.blackbox.entity.pm.InstallResult;

/** Clone list: add a copy of an installed app, tap to open it, long-press to delete it. */
public class MainActivity extends Activity {

    private static final int MAX_COPIES = 20;

    private static final class Item {
        String pkg;
        String title;
        Drawable icon;
        int userId;
    }

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Item> clones = new ArrayList<>();
    private ArrayAdapter<Item> adapter;
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(12));
        root.setFitsSystemWindows(true);

        Button add = new Button(this);
        add.setText("＋ নতুন ক্লোন");
        add.setOnClickListener(v -> pickApp());
        root.addView(add);

        Button perm = new Button(this);
        perm.setText("Permission দিন (ক্যামেরা, মাইক, ফাইল)");
        perm.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        root.addView(perm);

        status = new TextView(this);
        status.setPadding(dp(4), dp(8), dp(4), dp(8));
        root.addView(status);

        adapter = appAdapter(clones);
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> open(clones.get(pos)));
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            confirmDelete(clones.get(pos));
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        io.shutdown();
        super.onDestroy();
    }

    private ArrayAdapter<Item> appAdapter(List<Item> items) {
        return new ArrayAdapter<Item>(this, android.R.layout.simple_list_item_1, items) {
            @Override
            public View getView(int position, View convert, ViewGroup parent) {
                TextView t = (TextView) super.getView(position, convert, parent);
                Item it = getItem(position);
                t.setText(it.title);
                Drawable icon = it.icon;
                if (icon != null) icon.setBounds(0, 0, dp(40), dp(40));
                t.setCompoundDrawables(icon, null, null, null);
                t.setCompoundDrawablePadding(dp(14));
                t.setGravity(Gravity.CENTER_VERTICAL);
                return t;
            }
        };
    }

    private Item describe(String pkg) {
        Item it = new Item();
        it.pkg = pkg;
        it.title = pkg;
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            it.title = String.valueOf(pm.getApplicationLabel(info));
            it.icon = pm.getApplicationIcon(info);
        } catch (PackageManager.NameNotFoundException ignored) {
            // original app was removed from the phone; the clone still works
        }
        return it;
    }

    private void refresh() {
        io.execute(() -> {
            List<Item> found = new ArrayList<>();
            String error = null;
            try {
                for (BUserInfo user : BlackBoxCore.get().getUsers()) {
                    for (ApplicationInfo app : BlackBoxCore.get().getInstalledApplications(0, user.id)) {
                        Item it = describe(app.packageName);
                        it.userId = user.id;
                        it.title = it.title + "  (কপি " + (user.id + 1) + ")";
                        found.add(it);
                    }
                }
            } catch (Throwable t) {
                error = "ইঞ্জিন চালু হয়নি: " + t;
            }
            final String message = error != null ? error
                    : found.isEmpty() ? "এখনো কোনো ক্লোন নেই।"
                    : "চাপলে চালু হবে, চেপে ধরে রাখলে মুছবে।";
            ui.post(() -> {
                clones.clear();
                clones.addAll(found);
                adapter.notifyDataSetChanged();
                status.setText(message);
            });
        });
    }

    private void pickApp() {
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<Item> apps = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        seen.add(getPackageName());
        for (ResolveInfo r : getPackageManager().queryIntentActivities(launcher, 0)) {
            String pkg = r.activityInfo.packageName;
            if (seen.add(pkg)) apps.add(describe(pkg));
        }
        apps.sort((a, b) -> a.title.compareToIgnoreCase(b.title));
        new AlertDialog.Builder(this)
                .setTitle("কোন অ্যাপ ক্লোন করবেন?")
                .setAdapter(appAdapter(apps), (d, which) -> addClone(apps.get(which).pkg))
                .show();
    }

    private void addClone(String pkg) {
        status.setText("ক্লোন হচ্ছে, অপেক্ষা করুন…");
        io.execute(() -> {
            String message;
            try {
                int userId = 0;
                while (userId < MAX_COPIES && BlackBoxCore.get().isInstalled(pkg, userId)) userId++;
                if (userId == MAX_COPIES) {
                    message = "সর্বোচ্চ " + MAX_COPIES + "টা কপি হয়ে গেছে";
                } else {
                    BlackBoxCore.get().createUser(userId);
                    InstallResult result = BlackBoxCore.get().installPackageAsUser(pkg, userId);
                    message = result.success ? "ক্লোন হয়েছে" : "হয়নি: " + result.msg;
                }
            } catch (Throwable t) {
                message = "হয়নি: " + t;
            }
            final String m = message;
            ui.post(() -> {
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                refresh();
            });
        });
    }

    private void open(Item it) {
        Toast.makeText(this, "চালু হচ্ছে…", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            boolean ok = false;
            try {
                ok = BlackBoxCore.get().launchApk(it.pkg, it.userId);
            } catch (Throwable t) {
                android.util.Log.e("RasClone", "launch failed", t);
            }
            if (!ok) ui.post(() -> Toast.makeText(this, "অ্যাপটা চালু করা গেল না", Toast.LENGTH_LONG).show());
        });
    }

    private void confirmDelete(Item it) {
        new AlertDialog.Builder(this)
                .setTitle(it.title)
                .setMessage("এই কপি আর এর সব ডেটা মুছে যাবে।")
                .setPositiveButton("মুছুন", (d, w) -> io.execute(() -> {
                    try {
                        BlackBoxCore.get().uninstallPackageAsUser(it.pkg, it.userId);
                    } catch (Throwable t) {
                        android.util.Log.e("RasClone", "delete failed", t);
                    }
                    ui.post(this::refresh);
                }))
                .setNegativeButton("থাক", null)
                .show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
