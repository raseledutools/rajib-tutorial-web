package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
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
        String label;
        String sub;
    }

    private static final int BG = 0xFF0F1012;
    private static final int SURFACE = 0xFF1A1B1E;
    private static final int TEXT = 0xFFF2F3F5;
    private static final int MUTED = 0xFF8D929B;
    private static final int ACCENT = 0xFFD97757;

    private TextView emptyView;
    private LinearLayout webGrid;
    private static boolean webWarm = false;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Item> clones = new ArrayList<>();
    private ArrayAdapter<Item> adapter;
    private TextView status;
    private AlertDialog lockDialog;
    /** true after the PIN was entered, until this screen goes to the background */
    private static boolean unlocked = false;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);

        // ---- everything scrolls together: header + the list of clones ----
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(18), dp(10), dp(18), dp(4));

        // top bar: logo, name, settings
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView logo = new TextView(this);
        logo.setText("R");
        logo.setTextColor(Color.WHITE);
        logo.setTextSize(20);
        logo.setTypeface(Typeface.DEFAULT_BOLD);
        logo.setGravity(Gravity.CENTER);
        GradientDrawable lg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFE8895F, 0xFFB5543A});
        lg.setCornerRadius(dp(14));
        logo.setBackground(lg);
        top.addView(logo, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(12), 0, 0, 0);
        TextView appName = new TextView(this);
        appName.setText("Ras Clone");
        appName.setTextColor(TEXT);
        appName.setTextSize(22);
        appName.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        names.addView(appName);
        TextView ver = new TextView(this);
        ver.setText("সংস্করণ " + versionName());
        ver.setTextColor(MUTED);
        ver.setTextSize(12);
        names.addView(ver);
        top.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        TextView gear = roundIcon("⚙");
        gear.setOnClickListener(v -> showMenu());
        top.addView(gear, new LinearLayout.LayoutParams(dp(44), dp(44)));
        header.addView(top);

        // feature cards
        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(128), 1);
        clp.setMargins(0, dp(20), dp(6), 0);
        cards.addView(featureCard("💬", "Claude", "৫টা আলাদা অ্যাকাউন্ট\nভাসমান উইন্ডো",
                0xFFE8895F, 0xFFB5543A, v -> startActivity(new Intent(this, AccountsActivity.class))), clp);
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(0, dp(128), 1);
        clp2.setMargins(dp(6), dp(20), 0, 0);
        cards.addView(featureCard("🌐", "ওয়েব অ্যাপ", "যেকোনো সাইট\nঅ্যাপের মতো",
                0xFF4C7DFF, 0xFF2E4FB8, v -> startActivity(new Intent(this, SitesActivity.class))), clp2);
        header.addView(cards);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, dp(96));
        glp.setMargins(0, dp(12), 0, 0);
        header.addView(featureCard("👥", "AI গ্রুপ চ্যাট", "Claude, Gemini, ChatGPT এক চ্যাটে · @নাম দিয়ে ডাকুন",
                0xFF8B6CF6, 0xFF5B3FC4, v -> startActivity(new Intent(this, GroupChatActivity.class))), glp);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, dp(96));
        dlp.setMargins(0, dp(12), 0, 0);
        header.addView(featureCard("🎬", "3D বিতর্ক আরেনা", "ChatGPT, Gemini, Claude, DeepSeek তর্ক করে ভোটে সেরা উত্তর ঠিক করবে",
                0xFFE5484D, 0xFF8E1F3A, v -> startActivity(new Intent(this, DebateArenaActivity.class))), dlp);

        // web clones: app-style grid with each site's real, auto-synced icon
        LinearLayout webHead = new LinearLayout(this);
        webHead.setGravity(Gravity.CENTER_VERTICAL);
        webHead.setPadding(0, dp(26), 0, dp(8));
        TextView webTitle = new TextView(this);
        webTitle.setText("ওয়েব ক্লোন");
        webTitle.setTextColor(TEXT);
        webTitle.setTextSize(17);
        webTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        webHead.addView(webTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView webAdd = new TextView(this);
        webAdd.setText("＋ নতুন সাইট");
        webAdd.setTextColor(Color.WHITE);
        webAdd.setTextSize(14);
        webAdd.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        webAdd.setGravity(Gravity.CENTER);
        webAdd.setPadding(dp(16), dp(9), dp(16), dp(9));
        webAdd.setBackground(ripple(fill(0xFF4C7DFF, 20)));
        webAdd.setOnClickListener(v -> SitesActivity.askNewSite(this, this::renderSites));
        webHead.addView(webAdd);
        header.addView(webHead);
        webGrid = new LinearLayout(this);
        webGrid.setOrientation(LinearLayout.VERTICAL);
        header.addView(webGrid);
        renderSites();

        // section title + add button
        LinearLayout section = new LinearLayout(this);
        section.setGravity(Gravity.CENTER_VERTICAL);
        section.setPadding(0, dp(26), 0, dp(6));
        TextView secTitle = new TextView(this);
        secTitle.setText("আপনার ক্লোন");
        secTitle.setTextColor(TEXT);
        secTitle.setTextSize(17);
        secTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        section.addView(secTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView add = new TextView(this);
        add.setText("＋ নতুন ক্লোন");
        add.setTextColor(Color.WHITE);
        add.setTextSize(14);
        add.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        add.setGravity(Gravity.CENTER);
        add.setPadding(dp(16), dp(9), dp(16), dp(9));
        add.setBackground(ripple(fill(ACCENT, 20)));
        add.setOnClickListener(v -> pickApp());
        section.addView(add);
        header.addView(section);

        status = new TextView(this);
        status.setTextColor(MUTED);
        status.setTextSize(12);
        status.setPadding(0, 0, 0, dp(8));
        header.addView(status);

        emptyView = new TextView(this);
        emptyView.setText("এখনো কোনো ক্লোন নেই\n\"＋ নতুন ক্লোন\" চেপে ফোনের যেকোনো অ্যাপের কপি বানান");
        emptyView.setTextColor(MUTED);
        emptyView.setTextSize(14);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setLineSpacing(0, 1.2f);
        emptyView.setPadding(dp(16), dp(30), dp(16), dp(30));
        emptyView.setBackground(fill(SURFACE, 18));
        emptyView.setVisibility(View.GONE);
        header.addView(emptyView);

        adapter = cloneAdapter(clones);
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, dp(24));
        list.addHeaderView(header, null, false);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            Object o = p.getItemAtPosition(pos);
            if (o instanceof Item) open((Item) o);
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            Object o = p.getItemAtPosition(pos);
            if (o instanceof Item) showOptions((Item) o);
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, -1));
        setContentView(root);
        // load the browser engine once while the home page is idle, so the first site opens at once
        if (!webWarm) {
            webWarm = true;
            ui.postDelayed(() -> {
                try {
                    new android.webkit.WebView(getApplicationContext()).destroy();
                } catch (Throwable ignored) {
                    // warm-up only; sites still open normally
                }
            }, 1200);
        }
    }

    // ---------- web clones ----------

    private void renderSites() {
        if (webGrid == null) return;
        webGrid.removeAllViews();
        final List<SiteStore.Site> sites = SiteStore.all(this);
        if (sites.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("এখনো কোনো ওয়েবসাইট নেই\n\"＋ নতুন সাইট\" চেপে যেকোনো সাইট অ্যাপের মতো যোগ করুন");
            t.setTextColor(MUTED);
            t.setTextSize(14);
            t.setGravity(Gravity.CENTER);
            t.setLineSpacing(0, 1.2f);
            t.setPadding(dp(16), dp(24), dp(16), dp(24));
            t.setBackground(fill(SURFACE, 18));
            webGrid.addView(t);
            return;
        }
        final int cols = 4;
        for (int i = 0; i < sites.size(); i += cols) {
            LinearLayout row = new LinearLayout(this);
            for (int j = 0; j < cols; j++) {
                if (i + j < sites.size()) {
                    row.addView(siteTile(sites.get(i + j)), new LinearLayout.LayoutParams(0, -2, 1));
                } else {
                    row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
                }
            }
            webGrid.addView(row);
        }
        IconCache.sync(this, sites);
    }

    private View siteTile(final SiteStore.Site s) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(2), dp(12), dp(2), dp(10));
        tile.setBackground(ripple(fill(SURFACE, 16)));
        ImageView icon = new ImageView(this);
        IconCache.bind(this, icon, s);
        tile.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView label = new TextView(this);
        label.setText(s.name);
        label.setTextColor(TEXT);
        label.setTextSize(11.5f);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setPadding(dp(4), dp(8), dp(4), 0);
        tile.addView(label, new LinearLayout.LayoutParams(-1, -2));
        tile.setOnClickListener(v -> startActivity(SiteActivity.intentFor(this, s)));
        tile.setOnLongClickListener(v -> {
            SitesActivity.options(this, s, this::renderSites);
            return true;
        });
        return withMargin(tile);
    }

    private View withMargin(View v) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        f.setPadding(dp(3), dp(3), dp(3), dp(3));
        f.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -2));
        return f;
    }

    // ---------- design helpers ----------

    private GradientDrawable fill(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private RippleDrawable ripple(GradientDrawable content) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, null);
    }

    private TextView roundIcon(String glyph) {
        TextView t = new TextView(this);
        t.setText(glyph);
        t.setTextColor(TEXT);
        t.setTextSize(18);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(SURFACE);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), g, null));
        return t;
    }

    private View featureCard(String icon, String title, String sub, int from, int to, View.OnClickListener l) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(14), dp(14));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{from, to});
        g.setCornerRadius(dp(20));
        c.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), g, null));
        c.setElevation(dp(2));
        TextView i = new TextView(this);
        i.setText(icon);
        i.setTextSize(26);
        c.addView(i);
        View spacer = new View(this);
        c.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(17);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        c.addView(t);
        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextColor(0xCCFFFFFF);
        s.setTextSize(11.5f);
        s.setLineSpacing(0, 1.1f);
        c.addView(s);
        c.setOnClickListener(l);
        return c;
    }

    /** Rows of the clone list: icon, name, small grey line, arrow. */
    private ArrayAdapter<Item> cloneAdapter(List<Item> items) {
        return new ArrayAdapter<Item>(this, 0, items) {
            @Override
            public View getView(int position, View convert, ViewGroup parent) {
                Item it = getItem(position);
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(14), dp(12), dp(14), dp(12));
                row.setBackground(ripple(fill(SURFACE, 16)));
                ImageView icon = new ImageView(MainActivity.this);
                if (it.icon != null) icon.setImageDrawable(it.icon);
                row.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));
                LinearLayout texts = new LinearLayout(MainActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(dp(14), 0, dp(8), 0);
                TextView name = new TextView(MainActivity.this);
                name.setText(it.label != null ? it.label : it.title);
                name.setTextColor(TEXT);
                name.setTextSize(16);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                texts.addView(name);
                TextView sub = new TextView(MainActivity.this);
                sub.setText(it.sub != null ? it.sub : it.pkg);
                sub.setTextColor(MUTED);
                sub.setTextSize(12);
                sub.setSingleLine(true);
                sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                texts.addView(sub);
                row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
                TextView arrow = new TextView(MainActivity.this);
                arrow.setText("›");
                arrow.setTextColor(MUTED);
                arrow.setTextSize(24);
                row.addView(arrow);
                FrameLayoutHolder holder = new FrameLayoutHolder(MainActivity.this, row);
                return holder;
            }
        };
    }

    /** Adds the gap between rows (a ListView divider would also draw above the first row). */
    private static final class FrameLayoutHolder extends android.widget.FrameLayout {
        FrameLayoutHolder(Context c, View child) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            setPadding((int) (18 * d), (int) (4 * d), (int) (18 * d), (int) (4 * d));
            addView(child, new LayoutParams(-1, -2));
        }
    }

    /** Rare actions live behind the gear, so the page stays clean. */
    private void showMenu() {
        String[] items = {"Permission দিন (ক্যামেরা, মাইক, ফাইল)", "অ্যাপ লক (PIN)", "রিপোর্ট কপি",
                "আপডেট (v" + versionName() + ")"};
        new AlertDialog.Builder(this)
                .setTitle("সেটিংস")
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName())));
                    } else if (which == 1) {
                        lockSettings();
                    } else if (which == 2) {
                        copyReport();
                    } else {
                        Updater.start(this);
                    }
                })
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        requireLock();
        refresh();
        renderSites();
    }

    @Override
    protected void onStop() {
        unlocked = false; // ask for the PIN again when coming back
        super.onStop();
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
                        String custom = cloneName(it.pkg, user.id);
                        if (custom != null) it.name = custom;
                        it.label = custom != null ? custom : it.title;
                        it.sub = custom != null ? it.title : "কপি " + (user.id + 1);
                        it.title = custom != null ? custom + "  (" + it.title + ")"
                                : it.title + "  (কপি " + (user.id + 1) + ")";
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
                emptyView.setVisibility(found.isEmpty() ? View.VISIBLE : View.GONE);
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
                java.util.List<String> labels = new ArrayList<>();
                labels.add("হোম স্ক্রিনে আইকন যোগ");
                labels.add(google ? "Google সার্ভিস সরান" : "Google সার্ভিস যোগ করুন (পরীক্ষামূলক)");
                labels.add("মুছুন");
                labels.add("নাম বদলান");
                if (google) labels.add("Google অ্যাকাউন্ট যোগ (ওয়েব লগইন)");
                new AlertDialog.Builder(this)
                        .setTitle(it.title)
                        .setItems(labels.toArray(new String[0]), (d, which) -> {
                            if (which == 0) Shortcuts.pin(this, it.pkg, it.name, it.icon, it.userId);
                            else if (which == 2) confirmDelete(it);
                            else if (which == 3) renameClone(it);
                            else if (which == 4) addGoogleAccount(it);
                            else if (google) setGoogle(it, false);
                            else confirmGoogle(it);
                        })
                        .show();
            });
        });
    }

    /** Opens the clone's own Google (GMS) login page; the account is saved only inside this clone. */
    private void addGoogleAccount(Item it) {
        io.execute(() -> {
            String message = null;
            try {
                top.niunaijun.blackbox.fake.frameworks.BAccountManager.get().addAccountForUser("com.google", it.userId);
            } catch (Throwable t) {
                android.util.Log.e("RasClone", "add google account failed", t);
                // Fallback: open Google's own sign-in web page in our WebView
                openGoogleWebLogin(it.userId);
                return;
            }
            final String m = message;
            if (m != null) ui.post(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
        });
    }

    /** Shows Google's sign-in web page in WebLoginActivity (WebView); the redirect goes back to the clone. */
    private void openGoogleWebLogin(int userId) {
        ui.post(() -> {
            android.content.Intent i = new android.content.Intent(this, WebLoginActivity.class);
            i.putExtra("rc_url", "https://accounts.google.com/ServiceLogin?service=mail&continue=https%3A%2F%2Fmyaccount.google.com%2F");
            i.putExtra("rc_user", userId);
            startActivity(i);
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

    // ---------- clone names ----------

    private SharedPreferences prefs() {
        return getSharedPreferences("rasclone_ui", Context.MODE_PRIVATE);
    }

    private static String nameKey(String pkg, int userId) {
        return "name:" + pkg + "#" + userId;
    }

    /** The name the person gave this copy, or null if none. */
    private String cloneName(String pkg, int userId) {
        String v = prefs().getString(nameKey(pkg, userId), null);
        return v == null || v.trim().isEmpty() ? null : v.trim();
    }

    private void renameClone(Item it) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("নতুন নাম (খালি রাখলে আগের নাম)");
        String cur = cloneName(it.pkg, it.userId);
        if (cur != null) input.setText(cur);
        new AlertDialog.Builder(this)
                .setTitle("ক্লোনের নাম")
                .setView(input)
                .setPositiveButton("সেভ", (d, w) -> {
                    String n = input.getText().toString().trim();
                    SharedPreferences.Editor e = prefs().edit();
                    if (n.isEmpty()) e.remove(nameKey(it.pkg, it.userId));
                    else e.putString(nameKey(it.pkg, it.userId), n);
                    e.apply();
                    refresh();
                })
                .setNegativeButton("থাক", null)
                .show();
    }

    // ---------- app lock (PIN for this clone list) ----------

    private static String pinHash(String pin) {
        try {
            byte[] b = MessageDigest.getInstance("SHA-256")
                    .digest(("rasclone:" + pin).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return pin;
        }
    }

    private EditText pinField() {
        EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        in.setHint("PIN");
        return in;
    }

    private void requireLock() {
        if (unlocked || prefs().getString("pin", null) == null) return;
        if (lockDialog != null && lockDialog.isShowing()) return;
        EditText in = pinField();
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("PIN দিন")
                .setView(in)
                .setCancelable(false)
                .setPositiveButton("খুলুন", null)
                .setNegativeButton("বন্ধ", (d, w) -> finish())
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String saved = prefs().getString("pin", null);
            if (saved != null && saved.equals(pinHash(in.getText().toString()))) {
                unlocked = true;
                dlg.dismiss();
            } else {
                in.setText("");
                Toast.makeText(this, "PIN ঠিক নয়", Toast.LENGTH_SHORT).show();
            }
        }));
        lockDialog = dlg;
        dlg.show();
    }

    private void lockSettings() {
        boolean has = prefs().getString("pin", null) != null;
        if (!has) {
            setPin();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("অ্যাপ লক")
                .setItems(new String[]{"PIN বদলান", "লক বন্ধ করুন"}, (d, which) -> {
                    if (which == 0) setPin();
                    else {
                        prefs().edit().remove("pin").apply();
                        Toast.makeText(this, "লক বন্ধ হয়েছে", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void setPin() {
        EditText in = pinField();
        in.setHint("নতুন PIN (কমপক্ষে ৪ সংখ্যা)");
        new AlertDialog.Builder(this)
                .setTitle("PIN ঠিক করুন")
                .setView(in)
                .setPositiveButton("সেভ", (d, w) -> {
                    String pin = in.getText().toString();
                    if (pin.length() < 4) {
                        Toast.makeText(this, "কমপক্ষে ৪ সংখ্যা দিন", Toast.LENGTH_LONG).show();
                        return;
                    }
                    prefs().edit().putString("pin", pinHash(pin)).apply();
                    unlocked = true;
                    Toast.makeText(this, "লক চালু হয়েছে", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("থাক", null)
                .show();
    }
}
