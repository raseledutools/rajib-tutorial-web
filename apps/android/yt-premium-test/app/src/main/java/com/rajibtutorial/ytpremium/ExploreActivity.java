package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.kiosk.KioskExtractor;
import org.schabi.newpipe.extractor.kiosk.KioskInfo;
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler;
import org.schabi.newpipe.extractor.search.SearchExtractor;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Explore tab: Trending, Music, Gaming, Movies, Live, Podcasts (YouTube's own lists) and a few topics (found by search).
 * Tap a video and it plays like everywhere else in the app.
 */
public class ExploreActivity extends Activity {

    /** {label, kind:value}  k: = YouTube list, s: = search words (also the fallback when a list is empty) */
    private static final String[][] CATS = {
        {"🔥  Trending", "k:Trending", "trending videos today"},
        {"🎵  Music", "k:trending_music", "new music videos"},
        {"🎮  Gaming", "k:trending_gaming", "gaming highlights"},
        {"🎬  Movies", "k:trending_movies_and_shows", "official movie trailers"},
        {"🔴  Live", "k:live", "live now"},
        {"🎙  Podcasts", "k:trending_podcasts_episodes", "podcast full episode"},
        {"📰  News", "s:latest news today", ""},
        {"⚽  Sports", "s:sports highlights", ""},
        {"💡  Learning", "s:learn something new", ""},
        {"💻  Tech", "s:latest tech news review", ""},
        {"😂  Comedy", "s:funny comedy", ""},
    };

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout list, chips;
    private TextView status;
    private int sel = -1, seq;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().setStatusBarColor(Ui.BG); getWindow().setNavigationBarColor(Ui.BG); } catch (Exception ignored) { }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);
        root.addView(Ui.topBar(this, "Explore"), new LinearLayout.LayoutParams(-1, -2));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(dp(10), dp(2), dp(10), dp(10));
        hs.addView(chips, new HorizontalScrollView.LayoutParams(-2, -2));
        root.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < CATS.length; i++) {
            final int idx = i;
            TextView c = new TextView(this);
            c.setText(CATS[i][0]);
            c.setTextSize(14);
            c.setGravity(Gravity.CENTER);
            c.setPadding(dp(14), 0, dp(14), 0);
            Ui.press(c);
            c.setOnClickListener(v -> select(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(36));
            lp.rightMargin = dp(8);
            chips.addView(c, lp);
        }

        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        status = new TextView(this);
        status.setTextColor(0xFFAAAAAA);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(20), dp(40), dp(20), dp(20));
        col.addView(status, new LinearLayout.LayoutParams(-1, -2));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), 0, dp(12), dp(24));
        col.addView(list, new LinearLayout.LayoutParams(-1, -2));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        select(0);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        seq++;
        ui.removeCallbacksAndMessages(null);
    }

    private int dp(int v) { return Ui.dp(this, v); }

    private void select(int idx) {
        if (idx == sel && list.getChildCount() > 0) return;
        sel = idx;
        for (int i = 0; i < chips.getChildCount(); i++) {
            TextView c = (TextView) chips.getChildAt(i);
            boolean on = i == idx;
            c.setTextColor(on ? Color.BLACK : Color.WHITE);
            c.setBackground(Ui.round(this, on ? 0xFFFFFFFF : 0xFF2A2A2A, 18));
        }
        load(idx);
    }

    private void load(final int idx) {
        final int my = ++seq;
        list.removeAllViews();
        status.setText("Loading…");
        status.setVisibility(View.VISIBLE);
        new Thread(() -> {
            List<StreamInfoItem> items = new ArrayList<>();
            String err = null;
            try {
                YtResolver.ensureInit();
                String kind = CATS[idx][1];
                if (kind.startsWith("k:")) {
                    try { items = kiosk(kind.substring(2)); } catch (Exception e) { err = String.valueOf(e.getMessage()); }
                    if (items.isEmpty() && !CATS[idx][2].isEmpty()) items = search(CATS[idx][2]);     // the list is down: search instead
                } else items = search(kind.substring(2));
            } catch (Exception e) {
                err = String.valueOf(e.getMessage());
            }
            final List<StreamInfoItem> res = items;
            final String er = err;
            ui.post(() -> {
                if (my != seq || isFinishing()) return;
                show(res, er);
            });
        }).start();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static List<StreamInfoItem> kiosk(String id) throws Exception {
        KioskExtractor ex = ServiceList.YouTube.getKioskList().getExtractorById(id, null);
        ex.fetchPage();
        KioskInfo ki = KioskInfo.getInfo(ex);
        List<StreamInfoItem> l = ki.getRelatedItems();
        return l == null ? new ArrayList<StreamInfoItem>() : l;
    }

    private static List<StreamInfoItem> search(String q) throws Exception {
        SearchQueryHandler h = ServiceList.YouTube.getSearchQHFactory().fromQuery(q, Collections.singletonList("videos"), "");
        SearchExtractor se = ServiceList.YouTube.getSearchExtractor(h);
        se.fetchPage();
        List<StreamInfoItem> out = new ArrayList<>();
        for (InfoItem it : se.getInitialPage().getItems()) if (it instanceof StreamInfoItem) out.add((StreamInfoItem) it);
        return out;
    }

    private void show(List<StreamInfoItem> items, String err) {
        list.removeAllViews();
        if (items.isEmpty()) {
            status.setText((err == null ? "Nothing to show right now." : "Could not load this list.\nCheck your internet and try again.") + "\n\n(tap here to retry)");
            status.setVisibility(View.VISIBLE);
            status.setOnClickListener(v -> load(sel));
            return;
        }
        status.setVisibility(View.GONE);
        int n = 0;
        for (StreamInfoItem s : items) {
            if (n >= 40) break;
            String id = NativeWatchActivity.idOf(s.getUrl());
            if (id == null) continue;
            n++;
            list.addView(card(id, s));
        }
    }

    private View card(final String id, StreamInfoItem s) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(0, dp(8), 0, dp(10));
        Ui.press(c);
        int w = getResources().getDisplayMetrics().widthPixels - dp(24);
        FrameLayout th = new FrameLayout(this);
        th.setBackground(Ui.round(this, 0xFF222222, 14));
        th.setClipToOutline(true);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        th.addView(img, new FrameLayout.LayoutParams(-1, -1));
        long dur = s.getDuration();
        if (dur > 0) {
            TextView t = new TextView(this);
            t.setText(time(dur));
            t.setTextColor(Color.WHITE);
            t.setTextSize(12);
            t.setBackground(Ui.round(this, 0xCC000000, 6));
            t.setPadding(dp(5), dp(1), dp(5), dp(1));
            FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
            tp.setMargins(0, 0, dp(8), dp(8));
            th.addView(t, tp);
        }
        c.addView(th, new LinearLayout.LayoutParams(w, w * 9 / 16));
        Thumbs.load(img, Thumbs.of(id));

        TextView t1 = new TextView(this);
        t1.setText(s.getName());
        t1.setTextColor(Color.WHITE);
        t1.setTextSize(15);
        t1.setMaxLines(2);
        t1.setEllipsize(TextUtils.TruncateAt.END);
        t1.setPadding(dp(2), dp(8), dp(2), 0);
        c.addView(t1, new LinearLayout.LayoutParams(-1, -2));
        String sub = s.getUploaderName() == null ? "" : s.getUploaderName();
        if (s.getViewCount() > 0) sub += (sub.isEmpty() ? "" : "  •  ") + Ryd.fmt(s.getViewCount()) + " views";
        TextView t2 = new TextView(this);
        t2.setText(sub);
        t2.setTextColor(0xFFAAAAAA);
        t2.setTextSize(12);
        t2.setPadding(dp(2), dp(2), dp(2), 0);
        c.addView(t2, new LinearLayout.LayoutParams(-1, -2));
        final String ttl = s.getName();
        c.setOnClickListener(v -> open(id, ttl));
        return c;
    }

    private void open(String id, String title) {
        if (getSharedPreferences("ytp", MODE_PRIVATE).getBoolean("nativePlayer", true)) {
            NativeWatchActivity.open(this, id, title, 0);
        } else {
            Intent i = new Intent(this, MainActivity.class);
            i.setAction(Intent.ACTION_VIEW);
            i.setData(Uri.parse("https://m.youtube.com/watch?v=" + id));
            i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(i);
            finish();
        }
    }

    private static String time(long sec) {
        long h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s) : String.format(java.util.Locale.US, "%d:%02d", m, s);
    }
}
