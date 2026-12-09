package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Claude home: Claude 1 .. Claude 5, each its own login and its own process, so several can run at once.
 * Tap = full page. Long-press = floating window, rename, structure report, log out.
 */
public class AccountsActivity extends Activity {

    private static final int BG = 0xFF131313;
    private static final int CARD = 0xFF1F1F1F;
    private static final int ORANGE = 0xFFD97757;

    private BaseAdapter adapter;
    private Switch always;
    private Switch lock;
    private Switch fast;
    private LinearLayout rootView;
    private boolean updatingSwitch;
    private boolean unlocking;
    private static final int REQ_LOCK = 883;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        setTitle("Claude");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);
        root.setPadding(dp(16), dp(8), dp(16), dp(8));
        rootView = root;

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView star = new TextView(this);
        star.setText("✳");
        star.setTextColor(ORANGE);
        star.setTextSize(34);
        head.addView(star);
        TextView title = new TextView(this);
        title.setText("  Claude");
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        title.setTypeface(Typeface.SERIF);
        head.addView(title);
        root.addView(head);

        TextView hint = new TextView(this);
        hint.setText("ট্যাপ = পূর্ণ পেজ। লং-প্রেস = ভাসমান উইন্ডো, নাম বদল, লগ আউট। প্রতিটির লগইন আলাদা, একসাথে কয়েকটা চলে।");
        hint.setTextColor(0xFF8A8A8A);
        hint.setTextSize(13);
        hint.setPadding(0, dp(4), 0, dp(10));
        root.addView(hint);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(pillButton("🫧 ভাসমান বাটন চালু", v -> startHub()),
                new LinearLayout.LayoutParams(0, -2, 1));
        View gap = new View(this);
        actions.addView(gap, new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(pillButton("🎨 লুকানো বাটন", v -> editLook()),
                new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(actions);

        always = new Switch(this);
        always.setText("সবসময় ভাসমান বাটন (ফোন চালু হলেই)");
        always.setTextColor(Color.WHITE);
        always.setTextSize(14);
        always.setPadding(dp(4), dp(12), dp(4), dp(4));
        always.setChecked(AccountStore.always(this));
        always.setOnCheckedChangeListener((b, on) -> {
            if (updatingSwitch) return;
            AccountStore.setAlways(this, on);
            if (on) startHub();
            else stopService(new Intent(this, FloatingHubService.class));
        });
        root.addView(always);

        fast = new Switch(this);
        fast.setText("দ্রুত মোড (সব Claude আগে থেকে লোড রাখে, বেশি মেমরি লাগে)");
        fast.setTextColor(Color.WHITE);
        fast.setTextSize(14);
        fast.setPadding(dp(4), dp(8), dp(4), dp(4));
        fast.setChecked(AccountStore.fast(this));
        fast.setOnCheckedChangeListener((b, on) -> {
            if (updatingSwitch) return;
            AccountStore.setFast(this, on);
            Toast.makeText(this, on ? "পরের বার ভাসমান বাটন চালু হলে সব লোড হবে" : "শুধু শেষবারেরটা লোড থাকবে",
                    Toast.LENGTH_LONG).show();
        });
        root.addView(fast);

        lock = new Switch(this);
        lock.setText("অ্যাপ লক (ফোনের স্ক্রিন লক দিয়ে)");
        lock.setTextColor(Color.WHITE);
        lock.setTextSize(14);
        lock.setPadding(dp(4), dp(8), dp(4), dp(4));
        lock.setChecked(AccountStore.lockOn(this));
        lock.setOnCheckedChangeListener((b, on) -> {
            if (updatingSwitch) return;
            if (on && UnlockActivity.credentialIntent(this) == null) {
                Toast.makeText(this, "আগে ফোনে স্ক্রিন লক (PIN/প্যাটার্ন/ফিঙ্গারপ্রিন্ট) সেট করুন", Toast.LENGTH_LONG).show();
                updatingSwitch = true;
                b.setChecked(false);
                updatingSwitch = false;
                return;
            }
            AccountStore.setLockOn(this, on);
            AccountStore.markUnlocked(this);
        });
        root.addView(lock);

        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setDividerHeight(dp(8));
        lv.setPadding(0, dp(12), 0, dp(12));
        lv.setClipToPadding(false);
        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return AccountStore.SLOTS;
            }

            @Override
            public Object getItem(int i) {
                return i + 1;
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View old, ViewGroup parent) {
                LinearLayout row = new LinearLayout(AccountsActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(18), dp(18), dp(18), dp(18));
                GradientDrawable g = new GradientDrawable();
                g.setColor(CARD);
                g.setCornerRadius(dp(16));
                row.setBackground(g);
                TextView n = new TextView(AccountsActivity.this);
                n.setText(AccountStore.name(AccountsActivity.this, i + 1));
                n.setTextColor(Color.WHITE);
                n.setTextSize(19);
                n.setTypeface(Typeface.SERIF);
                row.addView(n);
                return row;
            }
        };
        lv.setAdapter(adapter);
        lv.setOnItemClickListener((p, v, pos, id) -> openFull(pos + 1));
        lv.setOnItemLongClickListener((p, v, pos, id) -> {
            options(pos + 1);
            return true;
        });
        root.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private TextView pillButton(String text, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(8), dp(12), dp(8), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF2E2E2E);
        g.setCornerRadius(dp(24));
        b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }

    @Override
    protected void onResume() {
        super.onResume();
        adapter.notifyDataSetChanged();
        updatingSwitch = true;
        always.setChecked(AccountStore.always(this));
        lock.setChecked(AccountStore.lockOn(this));
        fast.setChecked(AccountStore.fast(this));
        updatingSwitch = false;
        if (AccountStore.needsUnlock(this)) {
            rootView.setVisibility(View.INVISIBLE);
            Intent cred = UnlockActivity.credentialIntent(this);
            if (cred == null) {
                AccountStore.markUnlocked(this);
                rootView.setVisibility(View.VISIBLE);
            } else if (!unlocking) {
                unlocking = true;
                startActivityForResult(cred, REQ_LOCK);
            }
        } else {
            rootView.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_LOCK) {
            unlocking = false;
            if (res == RESULT_OK) {
                AccountStore.markUnlocked(this);
                rootView.setVisibility(View.VISIBLE);
            } else {
                finish();
            }
            return;
        }
        super.onActivityResult(req, res, data);
    }

    private void openFull(int slot) {
        AccountStore.setLast(this, "full", slot);
        startActivity(SlotRegistry.fullIntent(this, slot, null, AccountStore.name(this, slot),
                AccountStore.lookCss(this), AccountStore.lookJs(this)));
    }

    private void options(final int slot) {
        new AlertDialog.Builder(this)
                .setTitle(AccountStore.name(this, slot))
                .setItems(new String[]{"ভাসমান উইন্ডোতে খুলুন", "নাম বদলান", "স্ট্রাকচার রিপোর্ট (আমাকে পাঠাতে)",
                        "লগ আউট (এই Claude-এর লগইন মুছুন)"},
                        (d, which) -> {
                            if (which == 0) openFloating(slot);
                            else if (which == 1) rename(slot);
                            else if (which == 2) {
                                startActivity(SlotRegistry.fullIntent(this, slot, null, AccountStore.name(this, slot),
                                        AccountStore.lookCss(this), AccountStore.lookJs(this))
                                        .putExtra(SlotActivity.EXTRA_DUMP, true));
                            } else {
                                startActivity(SlotRegistry.fullIntent(this, slot, null, AccountStore.name(this, slot), "", "")
                                        .putExtra(SlotActivity.EXTRA_LOGOUT, true));
                            }
                        })
                .show();
    }

    private void rename(final int slot) {
        final EditText name = new EditText(this);
        name.setText(AccountStore.name(this, slot));
        new AlertDialog.Builder(this)
                .setTitle("নাম বদলান")
                .setView(name)
                .setPositiveButton("ঠিক আছে", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (!n.isEmpty()) AccountStore.setName(this, slot, n);
                    adapter.notifyDataSetChanged();
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    /** Rules (CSS/JS) that hide buttons on claude.ai. Empty = the built-in look. */
    private void editLook() {
        final String[] preset = SiteStore.presetFor("https://claude.ai");
        boolean none = AccountStore.lookCss(this).isEmpty() && AccountStore.lookJs(this).isEmpty();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        TextView h1 = new TextView(this);
        h1.setText("CSS (যা লুকাবেন, যেমন  .কোনো-ক্লাস{display:none!important} )");
        box.addView(h1);
        final EditText css = new EditText(this);
        css.setMinLines(4);
        css.setGravity(Gravity.TOP);
        css.setText(none ? preset[0] : AccountStore.lookCss(this));
        box.addView(css);
        TextView h2 = new TextView(this);
        h2.setText("JavaScript (পেজ বদলালেই আবার চলে)");
        box.addView(h2);
        final EditText js = new EditText(this);
        js.setMinLines(4);
        js.setGravity(Gravity.TOP);
        js.setText(none ? preset[1] : AccountStore.lookJs(this));
        box.addView(js);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("claude.ai — লুকানো বাটন")
                .setView(sv)
                .setPositiveButton("সেভ", (d, w) -> {
                    AccountStore.setLook(this, css.getText().toString(), js.getText().toString());
                    Toast.makeText(this, "সেভ হয়েছে। Claude আবার খুলুন", Toast.LENGTH_LONG).show();
                })
                .setNeutralButton("প্রিসেটে ফেরা", (d, w) -> {
                    AccountStore.setLook(this, "", "");
                    Toast.makeText(this, "প্রিসেট ফিরেছে", Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    private boolean ensureOverlayPermission() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "অন্য অ্যাপের ওপর দেখানোর অনুমতি দিন, তারপর আবার চাপুন", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return false;
        }
        return true;
    }

    private void openFloating(int slot) {
        if (!ensureOverlayPermission()) return;
        AccountStore.setLast(this, "float", slot);
        startService(SlotRegistry.floatIntent(this, slot, SlotFloatService.ACTION_SHOW,
                AccountStore.name(this, slot), AccountStore.lookCss(this), AccountStore.lookJs(this)));
    }

    /** Starts the floating button that stays over every screen. */
    private void startHub() {
        if (!ensureOverlayPermission()) return;
        Intent i = new Intent(this, FloatingHubService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        Toast.makeText(this, "ভাসমান বাটন চালু হয়েছে", Toast.LENGTH_SHORT).show();
    }
}
