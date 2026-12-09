package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** Saved websites: add any page, open it like an app, or put its icon on the home screen. */
public class SitesActivity extends Activity {

    private final List<SiteStore.Site> sites = new ArrayList<>();
    private ArrayAdapter<SiteStore.Site> adapter;
    private TextView empty;

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(12));
        root.setFitsSystemWindows(true);

        Button add = new Button(this);
        add.setText("＋ ওয়েবসাইট যোগ করুন");
        add.setOnClickListener(v -> askNewSite());
        root.addView(add);

        empty = new TextView(this);
        empty.setText("কোনো ওয়েবসাইট সেভ করা নেই। উপরের বাটনে ঠিকানা দিন।");
        empty.setPadding(dp(4), dp(12), dp(4), dp(12));
        root.addView(empty);

        adapter = new ArrayAdapter<SiteStore.Site>(this, android.R.layout.simple_list_item_2, android.R.id.text1, sites) {
            @Override
            public android.view.View getView(int pos, android.view.View convert, android.view.ViewGroup parent) {
                android.view.View v = super.getView(pos, convert, parent);
                SiteStore.Site s = getItem(pos);
                ((TextView) v.findViewById(android.R.id.text1)).setText(s.name);
                ((TextView) v.findViewById(android.R.id.text2)).setText(s.url);
                return v;
            }
        };
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            SiteStore.Site s = sites.get(pos);
            startActivity(SiteActivity.intentFor(this, s));
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            options(sites.get(pos));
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
        empty.setVisibility(sites.isEmpty() ? android.view.View.VISIBLE : android.view.View.GONE);
    }

    private void askNewSite() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText url = new EditText(this);
        url.setHint("ঠিকানা, যেমন example.com");
        url.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(url);
        // a copied link is filled in automatically
        try {
            android.content.ClipboardManager cb = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cb != null && cb.hasPrimaryClip() && cb.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cb.getPrimaryClip().getItemAt(0).coerceToText(this);
                String copied = t == null ? null : SiteStore.normalize(t.toString());
                if (copied != null) url.setText(copied);
            }
        } catch (Throwable ignored) {
            // clipboard not readable: the user types the link
        }
        final EditText name = new EditText(this);
        name.setHint("নাম (না দিলে ঠিকানা থেকে নেবে)");
        box.addView(name);
        new AlertDialog.Builder(this)
                .setTitle("ওয়েবসাইট ক্লোন")
                .setView(box)
                .setPositiveButton("সেভ ও খুলুন", (d, w) -> {
                    String u = SiteStore.normalize(url.getText().toString());
                    if (u == null) {
                        Toast.makeText(this, "ঠিকানাটা ঠিক নয়", Toast.LENGTH_LONG).show();
                        return;
                    }
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) n = SiteStore.hostOf(u);
                    SiteStore.Site s = SiteStore.add(this, n, u);
                    reload();
                    startActivity(SiteActivity.intentFor(this, s));
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    private void options(final SiteStore.Site s) {
        new AlertDialog.Builder(this)
                .setTitle(s.name)
                .setItems(new String[]{"হোম স্ক্রিনে আইকন", "নাম বদলান", "দেখতে বদলান (CSS/JS)",
                        "স্ট্রাকচার রিপোর্ট (আমাকে পাঠাতে)", "মুছে ফেলুন"}, (d, which) -> {
                    if (which == 0) pin(s);
                    else if (which == 1) rename(s);
                    else if (which == 2) editLook(s);
                    else if (which == 3) startActivity(SiteActivity.dumpIntentFor(this, s));
                    else confirmDelete(s);
                })
                .show();
    }

    /** Per-site CSS and JavaScript that are injected into the page every time it loads. */
    private void editLook(final SiteStore.Site s) {
        final String[] preset = SiteStore.presetFor(s.url);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        TextView h1 = new TextView(this);
        h1.setText("CSS (যা লুকাবেন/বদলাবেন)");
        box.addView(h1);
        final EditText css = new EditText(this);
        css.setMinLines(4);
        css.setGravity(Gravity.TOP);
        css.setText(s.css.isEmpty() ? preset[0] : s.css);
        box.addView(css);
        TextView h2 = new TextView(this);
        h2.setText("JavaScript (পেজ বদলালেই আবার চলে, তাই একই কাজ দুবার করলেও যেন ক্ষতি না হয়)");
        box.addView(h2);
        final EditText js = new EditText(this);
        js.setMinLines(4);
        js.setGravity(Gravity.TOP);
        js.setText(s.js.isEmpty() ? preset[1] : s.js);
        box.addView(js);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this)
                .setTitle(s.name + " — দেখতে বদলান")
                .setView(sv)
                .setPositiveButton("সেভ", (d, w) -> {
                    SiteStore.setInject(this, s.id, css.getText().toString(), js.getText().toString());
                    reload();
                    Toast.makeText(this, "সেভ হয়েছে। সাইট আবার খুলুন", Toast.LENGTH_LONG).show();
                })
                .setNeutralButton("প্রিসেট", (d, w) -> {
                    SiteStore.setInject(this, s.id, preset[0], preset[1]);
                    reload();
                    Toast.makeText(this, "প্রিসেট বসানো হয়েছে", Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    private void rename(final SiteStore.Site s) {
        final EditText name = new EditText(this);
        name.setText(s.name);
        new AlertDialog.Builder(this)
                .setTitle("নাম বদলান")
                .setView(name)
                .setPositiveButton("ঠিক আছে", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (!n.isEmpty()) SiteStore.rename(this, s.id, n);
                    reload();
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    private void confirmDelete(final SiteStore.Site s) {
        new AlertDialog.Builder(this)
                .setTitle(s.name + " মুছবেন?")
                .setMessage("শুধু সেভ করা ঠিকানা মুছবে। হোম স্ক্রিনের আইকন আলাদাভাবে সরাতে হবে।")
                .setPositiveButton("মুছুন", (d, w) -> {
                    SiteStore.remove(this, s.id);
                    reload();
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    /** Home-screen icon: the site's own favicon when it can be fetched, else a letter. */
    private void pin(final SiteStore.Site s) {
        final Context app = getApplicationContext();
        new Thread(() -> {
            Bitmap icon = favicon(s.url);
            if (icon == null) icon = letter(s.name);
            final Bitmap fin = icon;
            runOnUiThread(() -> requestPin(app, s, fin));
        }).start();
    }

    private void requestPin(Context c, SiteStore.Site s, Bitmap icon) {
        ShortcutManager sm = Build.VERSION.SDK_INT >= 26 ? c.getSystemService(ShortcutManager.class) : null;
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(c, "এই ফোনের হোম স্ক্রিনে শর্টকাট যোগ করা যায় না", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            ShortcutInfo info = new ShortcutInfo.Builder(c, "site#" + s.id)
                    .setShortLabel(s.name)
                    .setIcon(Icon.createWithBitmap(icon))
                    .setIntent(SiteActivity.intentFor(c, s))
                    .build();
            sm.requestPinShortcut(info, null);
        } catch (Exception e) {
            Toast.makeText(c, "শর্টকাট হয়নি: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static Bitmap favicon(String url) {
        try {
            String host = SiteStore.hostOf(url);
            HttpURLConnection h = (HttpURLConnection) new URL(
                    "https://www.google.com/s2/favicons?sz=128&domain=" + host).openConnection();
            h.setConnectTimeout(6000);
            h.setReadTimeout(6000);
            try (InputStream in = h.getInputStream()) {
                return BitmapFactory.decodeStream(in);
            } finally {
                h.disconnect();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap letter(String name) {
        int size = 192;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFF1565C0);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        paint.setColor(0xFFFFFFFF);
        paint.setTextSize(100);
        paint.setFakeBoldText(true);
        paint.setTextAlign(Paint.Align.CENTER);
        String l = name.isEmpty() ? "W" : name.substring(0, 1).toUpperCase();
        canvas.drawText(l, size / 2f, size / 2f + 34, paint);
        return bmp;
    }
}
