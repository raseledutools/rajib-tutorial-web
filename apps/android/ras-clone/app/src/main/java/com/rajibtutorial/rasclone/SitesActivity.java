package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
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

import java.util.ArrayList;
import java.util.List;

/** Saved websites: add any page, open it like an app, or put its icon on the home screen. */
public class SitesActivity extends Activity {

    private final List<SiteStore.Site> sites = new ArrayList<>();
    private ArrayAdapter<SiteStore.Site> adapter;
    private TextView empty;

    private static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(this, 12), dp(this, 12), dp(this, 12), dp(this, 12));
        root.setFitsSystemWindows(true);

        Button add = new Button(this);
        add.setText("＋ ওয়েবসাইট যোগ করুন");
        add.setOnClickListener(v -> askNewSite(this, this::reload));
        root.addView(add);

        empty = new TextView(this);
        empty.setText("কোনো ওয়েবসাইট সেভ করা নেই। উপরের বাটনে ঠিকানা দিন।");
        empty.setPadding(dp(this, 4), dp(this, 12), dp(this, 4), dp(this, 12));
        root.addView(empty);

        adapter = new ArrayAdapter<SiteStore.Site>(this, 0, sites) {
            @Override
            public View getView(int pos, View convert, ViewGroup parent) {
                LinearLayout row;
                if (convert instanceof LinearLayout) {
                    row = (LinearLayout) convert;
                } else {
                    row = new LinearLayout(SitesActivity.this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(SitesActivity.this, 6), dp(SitesActivity.this, 8),
                            dp(SitesActivity.this, 6), dp(SitesActivity.this, 8));
                    row.addView(new ImageView(SitesActivity.this),
                            new LinearLayout.LayoutParams(dp(SitesActivity.this, 44), dp(SitesActivity.this, 44)));
                    LinearLayout texts = new LinearLayout(SitesActivity.this);
                    texts.setOrientation(LinearLayout.VERTICAL);
                    texts.setPadding(dp(SitesActivity.this, 12), 0, 0, 0);
                    TextView name = new TextView(SitesActivity.this);
                    name.setTextSize(16);
                    name.setSingleLine(true);
                    texts.addView(name);
                    TextView url = new TextView(SitesActivity.this);
                    url.setTextSize(12);
                    url.setAlpha(0.6f);
                    url.setSingleLine(true);
                    url.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    texts.addView(url);
                    row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
                }
                SiteStore.Site s = getItem(pos);
                IconCache.bind(SitesActivity.this, (ImageView) row.getChildAt(0), s);
                LinearLayout texts = (LinearLayout) row.getChildAt(1);
                ((TextView) texts.getChildAt(0)).setText(s.name);
                ((TextView) texts.getChildAt(1)).setText(s.url);
                return row;
            }
        };
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> startActivity(SiteActivity.intentFor(this, sites.get(pos))));
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            options(this, sites.get(pos), this::reload);
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        sites.clear();
        sites.addAll(SiteStore.all(this));
        adapter.notifyDataSetChanged();
        empty.setVisibility(sites.isEmpty() ? View.VISIBLE : View.GONE);
        IconCache.sync(this, sites);
    }

    /** Shared by the home page and this list. {@code after} runs once a site was added. */
    static void askNewSite(final Activity a, final Runnable after) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 20), dp(a, 8), dp(a, 20), 0);
        final EditText url = new EditText(a);
        url.setHint("ঠিকানা, যেমন example.com");
        url.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(url);
        // a copied link is filled in automatically
        try {
            android.content.ClipboardManager cb = (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cb != null && cb.hasPrimaryClip() && cb.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cb.getPrimaryClip().getItemAt(0).coerceToText(a);
                String copied = t == null ? null : SiteStore.normalize(t.toString());
                if (copied != null) url.setText(copied);
            }
        } catch (Throwable ignored) {
            // clipboard not readable: the user types the link
        }
        final EditText name = new EditText(a);
        name.setHint("নাম (না দিলে ঠিকানা থেকে নেবে)");
        box.addView(name);
        final android.widget.CheckBox pin = new android.widget.CheckBox(a);
        pin.setText("হোম স্ক্রিনে আইকন যোগ করুন");
        pin.setChecked(true);
        box.addView(pin);
        new AlertDialog.Builder(a)
                .setTitle("ওয়েবসাইট ক্লোন")
                .setView(box)
                .setPositiveButton("সেভ ও খুলুন", (d, w) -> {
                    String u = SiteStore.normalize(url.getText().toString());
                    if (u == null) {
                        Toast.makeText(a, "ঠিকানাটা ঠিক নয়", Toast.LENGTH_LONG).show();
                        return;
                    }
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) n = SiteStore.hostOf(u);
                    SiteStore.Site s = SiteStore.add(a, n, u);
                    if (after != null) after.run();
                    a.startActivity(SiteActivity.intentFor(a, s).putExtra(SiteActivity.EXTRA_PIN, pin.isChecked()));
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    static void options(final Activity a, final SiteStore.Site s, final Runnable after) {
        new AlertDialog.Builder(a)
                .setTitle(s.name)
                .setItems(new String[]{"হোম স্ক্রিনে আইকন", "নাম বদলান", "দেখতে বদলান (CSS/JS)",
                        "স্ট্রাকচার রিপোর্ট (আমাকে পাঠাতে)", "মুছে ফেলুন"}, (d, which) -> {
                    if (which == 0) Shortcuts.pinSite(a, s);
                    else if (which == 1) rename(a, s, after);
                    else if (which == 2) editLook(a, s, after);
                    else if (which == 3) a.startActivity(SiteActivity.dumpIntentFor(a, s));
                    else confirmDelete(a, s, after);
                })
                .show();
    }

    /** Per-site CSS and JavaScript that are injected into the page every time it loads. */
    private static void editLook(final Activity a, final SiteStore.Site s, final Runnable after) {
        final String[] preset = SiteStore.presetFor(s.url);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 16), dp(a, 8), dp(a, 16), 0);
        TextView h1 = new TextView(a);
        h1.setText("CSS (যা লুকাবেন/বদলাবেন)");
        box.addView(h1);
        final EditText css = new EditText(a);
        css.setMinLines(4);
        css.setGravity(Gravity.TOP);
        css.setText(s.css.isEmpty() ? preset[0] : s.css);
        box.addView(css);
        TextView h2 = new TextView(a);
        h2.setText("JavaScript (পেজ বদলালেই আবার চলে, তাই একই কাজ দুবার করলেও যেন ক্ষতি না হয়)");
        box.addView(h2);
        final EditText js = new EditText(a);
        js.setMinLines(4);
        js.setGravity(Gravity.TOP);
        js.setText(s.js.isEmpty() ? preset[1] : s.js);
        box.addView(js);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a)
                .setTitle(s.name + " — দেখতে বদলান")
                .setView(sv)
                .setPositiveButton("সেভ", (d, w) -> {
                    SiteStore.setInject(a, s.id, css.getText().toString(), js.getText().toString());
                    if (after != null) after.run();
                    Toast.makeText(a, "সেভ হয়েছে। সাইট আবার খুলুন", Toast.LENGTH_LONG).show();
                })
                .setNeutralButton("প্রিসেট", (d, w) -> {
                    SiteStore.setInject(a, s.id, preset[0], preset[1]);
                    if (after != null) after.run();
                    Toast.makeText(a, "প্রিসেট বসানো হয়েছে", Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    private static void rename(final Activity a, final SiteStore.Site s, final Runnable after) {
        final EditText name = new EditText(a);
        name.setText(s.name);
        new AlertDialog.Builder(a)
                .setTitle("নাম বদলান")
                .setView(name)
                .setPositiveButton("ঠিক আছে", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (!n.isEmpty()) {
                        SiteStore.rename(a, s.id, n);
                        Shortcuts.updateSite(a, SiteStore.find(a, s.id));
                    }
                    if (after != null) after.run();
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    private static void confirmDelete(final Activity a, final SiteStore.Site s, final Runnable after) {
        new AlertDialog.Builder(a)
                .setTitle(s.name + " মুছবেন?")
                .setMessage("সেভ করা ঠিকানা মুছবে এবং হোম স্ক্রিনের আইকন কাজ করা বন্ধ করবে (আইকনটা আপনি হোম স্ক্রিন থেকে সরিয়ে দিন)।")
                .setPositiveButton("মুছুন", (d, w) -> {
                    SiteStore.remove(a, s.id);
                    Shortcuts.disableSite(a, s.id);
                    if (after != null) after.run();
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }
}
