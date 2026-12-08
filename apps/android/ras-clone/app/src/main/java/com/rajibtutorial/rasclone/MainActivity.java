package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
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

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.core.GmsCore;
import top.niunaijun.blackbox.core.system.user.BUserInfo;
import top.niunaijun.blackbox.entity.pm.InstallResult;

/** Clone list: add a copy of an installed app, tap to open it, long-press to delete it. */
public class MainActivity extends Activity {

    private static final int MAX_COPIES = 20;

    private static final class Item {
        String pkg;
        String title;
        String name;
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

        Button report = new Button(this);
        report.setText("রিপোর্ট কপি");
        report.setOnClickListener(v -> copyReport());
        root.addView(report);

        Button update = new Button(this);
        update.setText("আপডেট (v" + versionName() + ")");
        update.setOnClickListener(v -> Updater.start(this));
        root.addView(update);

        status = new TextView(this);
        status.setPadding(dp(4), dp(8), dp(4), dp(8));
        root.addView(status);

        adapter = appAdapter(clones);
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> open(clones.get(pos)));
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            showOptions(clones.get(pos));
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
        it.name = pkg;
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            it.title = String.valueOf(pm.getApplicationLabel(info));
            it.name = it.title;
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
                String problem = engineProblem();
                if (problem != null) throw new IllegalStateException(problem);
                for (BUserInfo user : BlackBoxCore.get().getUsers()) {
                    for (ApplicationInfo app : BlackBoxCore.get().getInstalledApplications(0, user.id)) {
                        // Google services added for sign-in are not clones of their own
                        if (GmsCore.isGoogleAppOrService(app.packageName)) continue;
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
                    : "চাপলে চালু হবে। চেপে ধরলে: হোমে আইকন বা মুছুন।";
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
            int added = -1;
            try {
                String problem = engineProblem();
                if (problem != null) throw new IllegalStateException("ইঞ্জিন চালু হয়নি। রিপোর্ট কপি করে পাঠান।");
                // not isInstalled(): when its service fails it answers from the phone's own app list
                int userId = 0;
                while (userId < MAX_COPIES && hasClone(pkg, userId)) userId++;
                if (userId == MAX_COPIES) {
                    message = "সর্বোচ্চ " + MAX_COPIES + "টা কপি হয়ে গেছে";
                } else {
                    BlackBoxCore.get().createUser(userId);
                    InstallResult result = BlackBoxCore.get().installPackageAsUser(pkg, userId);
                    message = result.success ? "ক্লোন হয়েছে" : "হয়নি: " + result.msg;
                    if (result.success) added = userId;
                }
            } catch (Throwable t) {
                message = "হয়নি: " + t;
            }
            final String m = message;
            final int newUser = added;
            ui.post(() -> {
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                if (newUser >= 0 && !isFinishing()) {
                    Item it = describe(pkg);
                    Shortcuts.pin(this, pkg, it.name, it.icon, newUser);
                }
                refresh();
            });
        });
    }

    private boolean hasClone(String pkg, int userId) {
        for (ApplicationInfo app : BlackBoxCore.get().getInstalledApplications(0, userId)) {
            if (pkg.equals(app.packageName)) return true;
        }
        return false;
    }

    /** asks the engine's background process for a service; null = it is working */
    private String engineProblem() {
        try {
            Bundle ask = new Bundle();
            ask.putString("_B_|_server_name_", "user_manager");
            Bundle reply = getContentResolver().call(
                    Uri.parse("content://" + getPackageName() + ".blackbox.SystemCallProvider"), "VM", null, ask);
            if (reply == null) return "no reply from engine process";
            if (reply.getBinder("_B_|_server_") == null) return "engine has no service: " + reply.getString("error");
            return null;
        } catch (Throwable t) {
            return t.toString();
        }
    }

    /** phone details + this app's own warning/error log lines, copied to the clipboard */
    private void copyReport() {
        Toast.makeText(this, "রিপোর্ট বানানো হচ্ছে…", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            StringBuilder log = new StringBuilder();
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-v", "brief", "*:W"});
                try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = in.readLine()) != null) {
                        log.append(line).append('\n');
                        if (log.length() > 40000) log.delete(0, log.length() - 20000);
                    }
                }
            } catch (Exception e) {
                log.append("logcat failed: ").append(e);
            }
            String tail = log.substring(Math.max(0, log.length() - 20000));
            String text = "RasClone report\n" + Build.MANUFACTURER + " " + Build.MODEL
                    + ", Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                    + "engine: " + engineProblem() + "\n\n" + tail;
            ui.post(() -> {
                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                        .setPrimaryClip(ClipData.newPlainText("RasClone report", text));
                Toast.makeText(this, "কপি হয়েছে। চ্যাটে পেস্ট করুন।", Toast.LENGTH_LONG).show();
            });
        });
    }

    private void open(Item it) {
        // a clone of the Claude app opens our own chat screen instead of the real one
        if (ChatActivity.CLAUDE_PKG.equals(it.pkg)) {
            startActivity(new Intent(this, ChatActivity.class));
            return;
        }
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

    private void showOptions(Item it) {
        io.execute(() -> {
            boolean google = hasClone(it.pkg, it.userId) && hasClone(GmsCore.GMS_PKG, it.userId);
            ui.post(() -> {
                if (isFinishing()) return;
                new AlertDialog.Builder(this)
                        .setTitle(it.title)
                        .setItems(new String[]{
                                "হোম স্ক্রিনে আইকন যোগ",
                                google ? "Google সার্ভিস সরান" : "Google সার্ভিস যোগ করুন (পরীক্ষামূলক)",
                                "মুছুন"}, (d, which) -> {
                            if (which == 0) Shortcuts.pin(this, it.pkg, it.name, it.icon, it.userId);
                            else if (which == 2) confirmDelete(it);
                            else if (google) setGoogle(it, false);
                            else confirmGoogle(it);
                        })
                        .show();
            });
        });
    }

    private void confirmGoogle(Item it) {
        new AlertDialog.Builder(this)
                .setTitle("Google সার্ভিস যোগ করবেন?")
                .setMessage("সব ফোনে কাজ করে না। মূল Gmail না দিয়ে বাড়তি অ্যাকাউন্ট দিয়ে পরীক্ষা করুন। "
                        + "অ্যাপ বন্ধ হতে থাকলে এখান থেকেই সরিয়ে দিন।")
                .setPositiveButton("যোগ করুন", (d, w) -> setGoogle(it, true))
                .setNegativeButton("থাক", null)
                .show();
    }

    private void setGoogle(Item it, boolean add) {
        status.setText(add ? "Google সার্ভিস যোগ হচ্ছে, কয়েক মিনিট লাগতে পারে…" : "সরানো হচ্ছে…");
        io.execute(() -> {
            String message;
            try {
                BlackBoxCore.get().stopPackage(it.pkg, it.userId);
                if (!add) {
                    message = BlackBoxCore.get().uninstallGms(it.userId) ? "সরানো হয়েছে" : "সরানো যায়নি";
                } else if (!BlackBoxCore.get().isSupportGms()) {
                    message = "এই ফোনে Google সার্ভিস পাওয়া যায়নি";
                } else {
                    InstallResult result = BlackBoxCore.get().installGms(it.userId);
                    if (!result.success) message = "হয়নি: " + result.msg;
                    else if (!hasClone(GmsCore.GMS_PKG, it.userId)) message = "হয়নি। রিপোর্ট কপি করে পাঠান।";
                    else message = "যোগ হয়েছে। এবার অ্যাপ খুলে Google দিয়ে সাইন ইন করুন।";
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

    private void confirmDelete(Item it) {
        new AlertDialog.Builder(this)
                .setTitle(it.title)
                .setMessage("এই কপি আর এর সব ডেটা মুছে যাবে।")
                .setPositiveButton("মুছুন", (d, w) -> io.execute(() -> {
                    try {
                        BlackBoxCore.get().uninstallPackageAsUser(it.pkg, it.userId);
                        Shortcuts.disable(this, it.pkg, it.userId);
                    } catch (Throwable t) {
                        android.util.Log.e("RasClone", "delete failed", t);
                    }
                    ui.post(this::refresh);
                }))
                .setNegativeButton("থাক", null)
                .show();
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
