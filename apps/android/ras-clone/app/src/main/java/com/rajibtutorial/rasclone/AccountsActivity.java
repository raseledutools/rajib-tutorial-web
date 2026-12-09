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
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Claude home: a long list (Claude 1, Claude 2, ...), each its own login. Tap to chat. */
public class AccountsActivity extends Activity {

    private static final int BG = 0xFF131313;
    private static final int CARD = 0xFF1F1F1F;
    private static final int ORANGE = 0xFFD97757;

    private final List<AccountStore.Account> accounts = new ArrayList<>();
    private BaseAdapter adapter;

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
        hint.setText("অ্যাকাউন্টে ট্যাপ করলে চ্যাট খুলবে। লং-প্রেসে আরও অপশন।");
        hint.setTextColor(0xFF8A8A8A);
        hint.setTextSize(13);
        hint.setPadding(0, dp(4), 0, dp(10));
        root.addView(hint);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(pillButton("＋ অ্যাকাউন্ট যোগ", v -> askName(null)),
                new LinearLayout.LayoutParams(0, -2, 1));
        View gap = new View(this);
        actions.addView(gap, new LinearLayout.LayoutParams(dp(8), 1));
        actions.addView(pillButton("🫧 ভাসমান বাটন", v -> startFloating(null)),
                new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(actions);
        TextView look = pillButton("🎨 লুকানো বাটন / দেখতে বদলান", v -> editLook());
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
        llp.setMargins(0, dp(8), 0, 0);
        root.addView(look, llp);

        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setDividerHeight(dp(8));
        lv.setPadding(0, dp(12), 0, dp(12));
        lv.setClipToPadding(false);
        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return accounts.size();
            }

            @Override
            public Object getItem(int i) {
                return accounts.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View old, ViewGroup parent) {
                AccountStore.Account a = accounts.get(i);
                LinearLayout row = new LinearLayout(AccountsActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(18), dp(16), dp(18), dp(16));
                GradientDrawable g = new GradientDrawable();
                g.setColor(CARD);
                g.setCornerRadius(dp(16));
                row.setBackground(g);
                TextView n = new TextView(AccountsActivity.this);
                n.setText(a.name);
                n.setTextColor(Color.WHITE);
                n.setTextSize(19);
                n.setTypeface(Typeface.SERIF);
                row.addView(n);
                TextView s = new TextView(AccountsActivity.this);
                s.setText(a.cookies.isEmpty() ? "লগইন করা নেই" : "লগইন আছে ✓");
                s.setTextColor(a.cookies.isEmpty() ? 0xFF8A8A8A : 0xFF7BC47F);
                s.setTextSize(13);
                row.addView(s);
                return row;
            }
        };
        lv.setAdapter(adapter);
        lv.setOnItemClickListener((p, v, pos, id) -> openChat(accounts.get(pos)));
        lv.setOnItemLongClickListener((p, v, pos, id) -> {
            options(accounts.get(pos));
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
        accounts.clear();
        accounts.addAll(AccountStore.all(this));
        adapter.notifyDataSetChanged();
    }

    private void openChat(AccountStore.Account a) {
        AccountStore.setLast(this, a.id);
        startActivity(new Intent(this, ClaudeWebChatActivity.class)
                .putExtra(ClaudeWebChatActivity.EXTRA_ACCOUNT, a.id));
    }

    private void options(final AccountStore.Account a) {
        new AlertDialog.Builder(this)
                .setTitle(a.name)
                .setItems(new String[]{"ভাসমান উইন্ডোতে খুলুন", "নাম বদলান", "স্ট্রাকচার রিপোর্ট (আমাকে পাঠাতে)",
                        "লগইন মুছুন (লগ আউট)", "অ্যাকাউন্ট মুছুন"},
                        (d, which) -> {
                            if (which == 0) startFloating(a);
                            else if (which == 1) askName(a);
                            else if (which == 2) {
                                AccountStore.setLast(this, a.id);
                                startActivity(new Intent(this, ClaudeWebChatActivity.class)
                                        .putExtra(ClaudeWebChatActivity.EXTRA_ACCOUNT, a.id)
                                        .putExtra(ClaudeWebChatActivity.EXTRA_DUMP, true));
                            } else if (which == 3) {
                                AccountStore.forgetLogin(this, a.id);
                                onResume();
                            } else {
                                AccountStore.remove(this, a.id);
                                onResume();
                            }
                        })
                .show();
    }

    /** Rules (CSS/JS) that hide buttons on claude.ai for every account. Empty = the built-in look. */
    private void editLook() {
        final String[] preset = SiteStore.presetFor("https://claude.ai");
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        TextView h1 = new TextView(this);
        h1.setText("CSS (যা লুকাবেন, যেমন  .কোনো-ক্লাস{display:none!important} )");
        box.addView(h1);
        final EditText css = new EditText(this);
        css.setMinLines(4);
        css.setGravity(Gravity.TOP);
        css.setText(AccountStore.lookCss(this).isEmpty() && AccountStore.lookJs(this).isEmpty()
                ? preset[0] : AccountStore.lookCss(this));
        box.addView(css);
        TextView h2 = new TextView(this);
        h2.setText("JavaScript (পেজ বদলালেই আবার চলে)");
        box.addView(h2);
        final EditText js = new EditText(this);
        js.setMinLines(4);
        js.setGravity(Gravity.TOP);
        js.setText(AccountStore.lookCss(this).isEmpty() && AccountStore.lookJs(this).isEmpty()
                ? preset[1] : AccountStore.lookJs(this));
        box.addView(js);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this)
                .setTitle("claude.ai — লুকানো বাটন")
                .setView(sv)
                .setPositiveButton("সেভ", (d, w) -> {
                    AccountStore.setLook(this, css.getText().toString(), js.getText().toString());
                    Toast.makeText(this, "সেভ হয়েছে। চ্যাট আবার খুলুন", Toast.LENGTH_LONG).show();
                })
                .setNeutralButton("প্রিসেটে ফেরা", (d, w) -> {
                    AccountStore.setLook(this, "", "");
                    Toast.makeText(this, "প্রিসেট ফিরেছে", Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    private void askName(final AccountStore.Account existing) {
        final EditText name = new EditText(this);
        name.setHint("যেমন: Claude 6 বা অফিস");
        if (existing != null) name.setText(existing.name);
        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "নতুন অ্যাকাউন্ট" : "নাম বদলান")
                .setView(name)
                .setPositiveButton("ঠিক আছে", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) return;
                    if (existing == null) AccountStore.add(this, n);
                    else AccountStore.rename(this, existing.id, n);
                    onResume();
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    /** Floating bubble over every screen; needs the "display over other apps" permission once. */
    private void startFloating(AccountStore.Account a) {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "অন্য অ্যাপের ওপর দেখানোর অনুমতি দিন, তারপর আবার চাপুন", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        String id = a != null ? a.id : AccountStore.last(this);
        if (id == null && !accounts.isEmpty()) id = accounts.get(0).id;
        Intent i = new Intent(this, FloatingChatService.class).putExtra(ClaudeWebChatActivity.EXTRA_ACCOUNT, id);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        Toast.makeText(this, "ভাসমান বাটন চালু হয়েছে", Toast.LENGTH_SHORT).show();
    }
}
