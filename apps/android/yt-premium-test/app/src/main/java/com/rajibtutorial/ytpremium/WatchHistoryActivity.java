package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Facebook watch history: a list with thumbnails, grouped by day, searchable. Tap = open the video in Facebook (result "url"). */
public class WatchHistoryActivity extends Activity {
    private static final int BG = Ui.BG;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService ex = Executors.newFixedThreadPool(2);
    private LinearLayout list;
    private TextView summary, clearBtn;
    private String query = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG); } catch (Exception ignored) { }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        setContentView(root);
        root.addView(Ui.topBar(this, "Watch history"), new LinearLayout.LayoutParams(-1, -2));

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 8));
        EditText search = new EditText(this);
        search.setHint("🔍  Search");
        search.setHintTextColor(0xFF8A8A8A);
        search.setTextColor(Color.WHITE);
        search.setTextSize(14);
        search.setSingleLine(true);
        search.setBackground(Ui.round(this, Ui.CARD2, 20));
        search.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            public void onTextChanged(CharSequence s, int a, int c, int d) { }
            public void afterTextChanged(Editable s) { query = s.toString().trim().toLowerCase(Locale.ROOT); render(); }
        });
        tools.addView(search, new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f));
        clearBtn = new TextView(this);
        clearBtn.setText("🗑 Clear");
        clearBtn.setTextColor(0xFFFF6B6B);
        clearBtn.setTextSize(13);
        clearBtn.setTypeface(null, Typeface.BOLD);
        clearBtn.setGravity(Gravity.CENTER);
        clearBtn.setBackground(Ui.round(this, Ui.CARD2, 20));
        clearBtn.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        clearBtn.setOnClickListener(v -> confirmClear());
        Ui.press(clearBtn);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, Ui.dp(this, 40));
        cl.leftMargin = Ui.dp(this, 8);
        tools.addView(clearBtn, cl);
        root.addView(tools, new LinearLayout.LayoutParams(-1, -2));

        summary = new TextView(this);
        summary.setTextColor(0xFF9A9A9A);
        summary.setTextSize(12);
        summary.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), Ui.dp(this, 6));
        root.addView(summary, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 24));
        sv.addView(list, new FrameLayout.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        render();
    }

    private void confirmClear() {
        if (WatchStore.all(this).length() == 0) return;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Clear watch history?")
            .setMessage("Shob video history muche jabe.")
            .setPositiveButton("Clear", (d, w) -> { WatchStore.clear(this); render(); })
            .setNegativeButton("Cancel", null).show();
    }

    private static String dayKey(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return c.get(Calendar.YEAR) + "-" + c.get(Calendar.DAY_OF_YEAR);
    }

    private String dayLabel(long t) {
        if (dayKey(t).equals(dayKey(System.currentTimeMillis()))) return "Today";
        if (dayKey(t).equals(dayKey(System.currentTimeMillis() - 86400000L))) return "Yesterday";
        return new SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new Date(t));
    }

    private static String clock(long t) { return new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(t)); }

    private void render() {
        list.removeAllViews();
        JSONArray all = WatchStore.all(this);
        String lastDay = "";
        int shown = 0;
        for (int i = 0; i < all.length(); i++) {
            final JSONObject o = all.optJSONObject(i);
            if (o == null) continue;
            String t = o.optString("t"), a = o.optString("a");
            if (!query.isEmpty() && !(t + " " + a).toLowerCase(Locale.ROOT).contains(query)) continue;
            long at = o.optLong("at");
            String dl = dayLabel(at);
            if (!dl.equals(lastDay)) {
                lastDay = dl;
                TextView h = new TextView(this);
                h.setText(dl);
                h.setTextColor(Color.WHITE);
                h.setTextSize(15);
                h.setTypeface(null, Typeface.BOLD);
                h.setPadding(Ui.dp(this, 6), Ui.dp(this, 14), 0, Ui.dp(this, 6));
                list.addView(h, new LinearLayout.LayoutParams(-1, -2));
            }
            list.addView(row(o, a, at), rowLp());
            shown++;
        }
        summary.setText(all.length() == 0 ? "" : shown + " video" + (query.isEmpty() ? "" : " (search)"));
        clearBtn.setVisibility(all.length() == 0 ? View.GONE : View.VISIBLE);
        if (shown == 0) {
            TextView e = new TextView(this);
            e.setText(all.length() == 0 ? "🕘\n\nKono history nei.\nFacebook e video 10 second dekhle ekhane ashbe." : "Kichu pawa jayni");
            e.setTextColor(0xFF8A8A8A);
            e.setTextSize(14);
            e.setGravity(Gravity.CENTER);
            e.setPadding(Ui.dp(this, 20), Ui.dp(this, 80), Ui.dp(this, 20), 0);
            list.addView(e, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.bottomMargin = Ui.dp(this, 8);
        return l;
    }

    private View row(final JSONObject o, String author, long at) {
        final String url = o.optString("u");
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(Ui.round(this, Ui.CARD, 14));
        r.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8));
        r.addView(thumb(o), new LinearLayout.LayoutParams(Ui.dp(this, 128), Ui.dp(this, 72)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
        TextView title = new TextView(this);
        String t = o.optString("t");
        title.setText(t.isEmpty() ? "Facebook video" : t);
        title.setTextColor(Color.WHITE);
        title.setTextSize(14);
        title.setTypeface(null, Typeface.BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView sub = new TextView(this);
        sub.setText((author.isEmpty() ? "" : author + " · ") + clock(at));
        sub.setTextColor(0xFF9A9A9A);
        sub.setTextSize(12);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = Ui.dp(this, 4);
        col.addView(sub, sl);
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

        final TextView more = new TextView(this);
        more.setText("⋮");
        more.setTextColor(0xFFBBBBBB);
        more.setTextSize(20);
        more.setGravity(Gravity.CENTER);
        more.setOnClickListener(v -> menu(more, url));
        r.addView(more, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 48)));

        r.setOnClickListener(v -> open(url));
        r.setOnLongClickListener(v -> { menu(more, url); return true; });
        Ui.press(r);
        return r;
    }

    private View thumb(JSONObject o) {
        final Activity c = this;
        FrameLayout f = new FrameLayout(this);
        TextView ph = new TextView(this);
        ph.setText("▶");
        ph.setTextColor(0xFF777777);
        ph.setTextSize(22);
        ph.setGravity(Gravity.CENTER);
        ph.setBackground(Ui.round(this, 0xFF2C2C2C, 10));
        f.addView(ph, new FrameLayout.LayoutParams(-1, -1));
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline out) { out.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(c, 10)); }
        });
        f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        final String tf = o.optString("tf"), th = o.optString("th");
        if (!tf.isEmpty()) {
            final File file = new File(WatchStore.dir(this), tf);
            ex.execute(() -> {
                BitmapFactory.Options op = new BitmapFactory.Options();
                op.inSampleSize = 2;
                final Bitmap bm = BitmapFactory.decodeFile(file.getAbsolutePath(), op);
                if (bm != null) ui.post(() -> iv.setImageBitmap(bm));
            });
        } else if (th.startsWith("http")) {
            Thumbs.load(iv, th);
        }
        return f;
    }

    private void menu(View anchor, final String url) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "Open");
        m.getMenu().add(0, 2, 1, "Copy link");
        m.getMenu().add(0, 3, 2, "Remove from history");
        m.setOnMenuItemClickListener(it -> {
            if (it.getItemId() == 1) open(url);
            else if (it.getItemId() == 2) {
                try { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("link", url)); } catch (Exception ignored) { }
                Toast.makeText(this, "Link copied", Toast.LENGTH_SHORT).show();
            } else { WatchStore.remove(this, url); render(); }
            return true;
        });
        m.show();
    }

    private void open(String url) {
        setResult(RESULT_OK, new Intent().putExtra("url", url));
        finish();
    }

    @Override protected void onDestroy() { ex.shutdownNow(); super.onDestroy(); }
}
