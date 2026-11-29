package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Shows every video of a pasted YouTube playlist with tick boxes; "Save (N)" puts only the ticked ones into the offline Library. */
public class PlaylistPickActivity extends Activity {

    static final String EXTRA_URL = "url";
    private static final int BG = 0xFF0F0F0F;
    private static final int MAX = 100;

    private TextView status, title;
    private LinearLayout list;
    private Button saveBtn, allBtn, noneBtn;
    private final List<CheckBox> boxes = new ArrayList<>();
    private final List<String[]> items = new ArrayList<>();
    private String folder;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG); } catch (Exception ignored) { }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        setContentView(root);

        title = new TextView(this);
        title.setText("\u2190   Playlist");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(16), dp(36), dp(16), dp(10));
        title.setOnClickListener(v -> finish());
        root.addView(title, new LinearLayout.LayoutParams(-1, dp(88)));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(12), 0, dp(12), dp(6));
        allBtn = smallBtn("Select all");
        noneBtn = smallBtn("Clear all");
        allBtn.setOnClickListener(v -> setAll(true));
        noneBtn.setOnClickListener(v -> setAll(false));
        bar.addView(allBtn, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(noneBtn, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        status = new TextView(this);
        status.setText("Reading the playlist\u2026");
        status.setTextColor(0xFFAAAAAA);
        status.setPadding(dp(18), dp(16), dp(18), dp(16));
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), 0, dp(12), dp(12));
        sv.addView(list, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        saveBtn = new Button(this);
        saveBtn.setAllCaps(false);
        saveBtn.setTextColor(Color.WHITE);
        saveBtn.setBackground(Ui.round(this, 0xFFE53935, 16));
        saveBtn.setEnabled(false);
        saveBtn.setText("Save");
        saveBtn.setOnClickListener(v -> save());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52));
        lp.setMargins(dp(12), dp(6), dp(12), dp(12));
        root.addView(saveBtn, lp);

        final String url = getIntent().getStringExtra(EXTRA_URL);
        if (url == null) { finish(); return; }
        new Thread(() -> {
            try {
                final YtResolver.Pl pl = YtResolver.playlist(url, MAX);
                runOnUiThread(() -> show(pl));
            } catch (final Exception e) {
                runOnUiThread(() -> status.setText(e.getMessage() == null ? "Could not read the playlist" : e.getMessage()));
            }
        }).start();
    }

    private Button smallBtn(String t) {
        Button x = new Button(this);
        x.setAllCaps(false);
        x.setText(t);
        x.setTextColor(Color.WHITE);
        x.setBackgroundColor(0x00000000);
        return x;
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private void show(YtResolver.Pl pl) {
        if (isFinishing()) return;
        if (pl.items.isEmpty()) { status.setText("This playlist is empty or private"); return; }
        folder = Lib.clean(pl.name);
        if (folder.isEmpty()) folder = null;
        if (!pl.name.isEmpty()) title.setText("\u2190   " + pl.name);
        status.setText(pl.items.size() + " videos" + (pl.items.size() >= MAX ? " (first " + MAX + " only)" : "") + " \u2014 untick the ones you do not want");
        for (final String[] it : pl.items) {
            items.add(it);
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(8), dp(6), dp(8), dp(6));
            r.setBackground(Ui.round(this, Ui.CARD, 16));

            final CheckBox cb = new CheckBox(this);
            cb.setChecked(true);
            cb.setOnCheckedChangeListener((x, on) -> refreshCount());
            boxes.add(cb);
            r.addView(cb, new LinearLayout.LayoutParams(-2, -2));

            ImageView th = new ImageView(this);
            th.setScaleType(ImageView.ScaleType.CENTER_CROP);
            th.setBackgroundColor(0xFF222222);
            Thumbs.load(th, Thumbs.of(it[0]));
            r.addView(th, new LinearLayout.LayoutParams(dp(112), dp(63)));

            TextView t = new TextView(this);
            t.setText(it[1]);
            t.setTextColor(Color.WHITE);
            t.setTextSize(14);
            t.setMaxLines(3);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(dp(10), 0, 0, 0);
            r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));

            r.setOnClickListener(v -> cb.toggle());
            list.addView(r, Ui.itemLp(this));
        }
        refreshCount();
    }

    private int checked() {
        int n = 0;
        for (CheckBox c : boxes) if (c.isChecked()) n++;
        return n;
    }

    private void refreshCount() {
        int n = checked();
        saveBtn.setText(n == 0 ? "Save" : "Save (" + n + ")");
        saveBtn.setEnabled(n > 0);
    }

    private void setAll(boolean on) {
        for (CheckBox c : boxes) c.setChecked(on);
    }

    private static final String[] Q_LABELS = {"Best available", "1080p", "720p", "480p", "360p", "\uD83C\uDFB5  Audio only (M4A)"};
    private static final int[] Q_HEIGHT = {0, 1080, 720, 480, 360, 0};

    private void save() {
        final List<String[]> pick = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) if (boxes.get(i).isChecked()) pick.add(items.get(i));
        if (pick.isEmpty()) { Toast.makeText(this, "Tick at least one video", Toast.LENGTH_SHORT).show(); return; }
        new android.app.AlertDialog.Builder(this).setTitle("Quality for " + pick.size() + " video" + (pick.size() == 1 ? "" : "s"))
            .setItems(Q_LABELS, (d, w) -> {
                final boolean audio = w == Q_LABELS.length - 1;
                final int height = Q_HEIGHT[w];
                FolderPick.ask(this, folder, f -> {
                    ShareSaveActivity.saveItems(getApplicationContext(), f, pick, false, audio, height);
                    finish();
                }, null);
            }).setNegativeButton("Cancel", null).show();
    }
}
