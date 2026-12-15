package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Native Home feed and native Search results (NewPipe extractor -> ListView), shown over the WebView.
 * A tap opens the native watch screen directly - no YouTube web page is loaded for the list.
 */
final class NativeFeed extends LinearLayout {
    interface Host {
        void openSearch();
        boolean hideShorts();
        void openChannel(String url);
    }

    private static final class Row {
        String id, title, sub, up, upUrl;
        long dur;
        boolean sh;
    }

    /** a Short / Reel: short-form flag from the extractor when it has one, else a one-minute video */
    static boolean isShort(StreamInfoItem s) {
        try {
            if ((Boolean) StreamInfoItem.class.getMethod("isShortFormContent").invoke(s)) return true;
        } catch (Throwable ignored) { }
        long d = s.getDuration();
        return d > 0 && d <= 60;
    }

    /** the sidebar switch changed: drop the Shorts already on screen (or load more if nothing is left) */
    void applyShortsFilter() {
        if (host.hideShorts()) {
            for (int i = rows.size() - 1; i >= 0; i--) if (rows.get(i).sh) rows.remove(i);
            adapter.notifyDataSetChanged();
            if (rows.isEmpty() && !done && !loading) loadMore();
        }
    }

    // ── sidebar modes: Clean feed / News feed / Hide feed / Black & white / Only video ──

    private boolean pref(String k) {
        if (k.equals("cleanFeed") && AdultGuard.masterOn(act) && !Kids.on(act)) return true;   // Adult block ON => native feed is always filtered
        return act.getSharedPreferences("ytp", 0).getBoolean(k, false);
    }

    /** the sidebar switches changed (or the feed was just built): re-apply them */
    void applyModes(boolean reload) {
        gray(this, pref("grayFeed"));
        bar.setVisibility(pref("onlyVideo") ? GONE : VISIBLE);
        if (!reload) return;
        if (getVisibility() == VISIBLE && query.isEmpty()) reset("");
        else if (pref("cleanFeed")) {
            for (int i = rows.size() - 1; i >= 0; i--) if (isBlocked(act, rows.get(i).title, rows.get(i).up)) rows.remove(i);
            adapter.notifyDataSetChanged();
        }
    }

    static void gray(View v, boolean on) {
        if (on) {
            android.graphics.ColorMatrix cm = new android.graphics.ColorMatrix();
            cm.setSaturation(0f);
            android.graphics.Paint pt = new android.graphics.Paint();
            pt.setColorFilter(new android.graphics.ColorMatrixColorFilter(cm));
            v.setLayerType(View.LAYER_TYPE_HARDWARE, pt);
        } else v.setLayerType(View.LAYER_TYPE_NONE, null);
    }

    private static final String[] EXTRA_BAD = {"sexy", "hot", "hot scene", "bhabi", "bhabhi", "boudi", "boudir", "garam", "uncut",
        "adult", "romantic", "kiss", "kissing", "bikini", "nude", "lingerie", "bed scene", "mms", "leaked", "web series hot",
        "বউদি", "বৌদি", "ভাবি", "গরম লাগে", "হট", "সেক্সি", "উত্তেজক", "রোমান্টিক", "চুমু", "বিকিনি", "খোলামেলা", "আনকাট"};
    private static ArrayList<Pattern> badPats;
    private static long badBuilt;

    /** Clean feed: Adult block words (all layers, plus the user's own words and channels) and a few more, matched on title + channel.
     *  It reads text only - it cannot see a thumbnail. */
    static synchronized boolean isBlocked(android.content.Context c, String title, String up) {
        if (badPats == null || System.currentTimeMillis() - badBuilt > 30000) {
            ArrayList<String> ws = new ArrayList<>();
            for (AdultGuard.Layer l : AdultGuard.LAYERS) { Collections.addAll(ws, l.words); ws.addAll(AdultGuard.custom(c, l)); }
            Collections.addAll(ws, EXTRA_BAD);
            ws.addAll(AdultGuard.channels(c));
            ArrayList<Pattern> out = new ArrayList<>();
            for (String w : ws) {
                w = w == null ? "" : w.toLowerCase(Locale.ROOT).trim();
                if (w.isEmpty()) continue;
                boolean ascii = w.matches("[a-z0-9 +]+");
                try { out.add(Pattern.compile(ascii ? "(?<![a-z0-9])" + Pattern.quote(w) + "(?![a-z0-9])" : Pattern.quote(w))); } catch (Exception ignored) { }
            }
            badPats = out;
            badBuilt = System.currentTimeMillis();
        }
        String t = ((title == null ? "" : title) + " | " + (up == null ? "" : up)).toLowerCase(Locale.ROOT);
        for (Pattern p : badPats) if (p.matcher(t).find()) return true;
        return false;
    }

    private static final String[] POOL = {"trending now", "new this week", "popular music", "technology news",
        "science explained", "documentary", "podcast highlights", "comedy sketches"};
    private static final Pattern VID = Pattern.compile("(?:[?&]v=|youtu\\.be/|/shorts/)([A-Za-z0-9_-]{11})");

    private final Activity act;
    private final Host host;
    private final ListView list;
    private final TextView head, status, backBtn;
    private final LinearLayout bar;
    private final ArrayList<Row> rows = new ArrayList<>();
    private final HashSet<String> seen = new HashSet<>();
    private final ArrayList<String> queue = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final BaseAdapter adapter;
    private final int screenW;

    private String query = "";                        // "" = Home feed
    private int gen = 0;
    private boolean loading, done;
    private Page next;
    private SearchQueryHandler handler;
    private long loadedAt = 0;

    NativeFeed(Activity a, Host h) {
        super(a);
        act = a;
        host = h;
        screenW = a.getResources().getDisplayMetrics().widthPixels;
        setOrientation(VERTICAL);
        setBackgroundColor(Ui.BG);

        bar = new LinearLayout(a);
        bar.setOrientation(HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(2), dp(6), dp(2));
        backBtn = icon("←");
        backBtn.setOnClickListener(v -> showHome());
        bar.addView(backBtn, new LayoutParams(-2, dp(44)));
        head = new TextView(a);
        head.setTextColor(Color.WHITE);
        head.setTextSize(18);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setSingleLine(true);
        head.setEllipsize(TextUtils.TruncateAt.END);
        head.setPadding(dp(8), 0, dp(8), 0);
        bar.addView(head, new LayoutParams(0, -2, 1f));
        TextView refresh = icon("↻");
        refresh.setOnClickListener(v -> reload());
        bar.addView(refresh, new LayoutParams(-2, dp(44)));
        TextView search = icon("🔍");
        search.setOnClickListener(v -> host.openSearch());
        bar.addView(search, new LayoutParams(-2, dp(44)));
        addView(bar, new LayoutParams(-1, -2));

        FrameLayout body = new FrameLayout(a);
        list = new ListView(a);
        list.setDivider(null);
        list.setBackgroundColor(Ui.BG);
        list.setCacheColorHint(Ui.BG);
        list.setVerticalScrollBarEnabled(false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }
            @Override public void onScroll(AbsListView v, int first, int visible, int total) {
                if (total > 0 && first + visible >= total - 3) loadMore();
            }
        });
        body.addView(list, new FrameLayout.LayoutParams(-1, -1));
        status = new TextView(a);
        status.setTextColor(0xFFAAAAAA);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(24), dp(24), dp(24), dp(24));
        status.setVisibility(GONE);
        status.setOnClickListener(v -> {
            if (loading && rows.isEmpty()) reset(query);           // a slow search: start it again
            else if (!loading) { status.setText("Loading…"); loadMore(); }
        });
        body.addView(status, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        addView(body, new LayoutParams(-1, 0, 1f));
        applyModes(false);
    }

    // ── public API ──

    /** Home feed. If it is already showing, this refreshes it (tap Home again = refresh). */
    void showHome() {
        boolean wasHome = getVisibility() == VISIBLE && query.isEmpty();
        setVisibility(VISIBLE);
        if (wasHome || rows.isEmpty() || !query.isEmpty() || System.currentTimeMillis() - loadedAt > 15 * 60 * 1000L) reset("");
    }

    void showSearch(String q) {
        setVisibility(VISIBLE);
        reset(q == null ? "" : q.trim());
    }

    void hide() { setVisibility(GONE); }

    /** back button: from search results go back to Home; false = nothing to go back to */
    boolean onBack() {
        if (!query.isEmpty()) { showHome(); return true; }
        return false;
    }

    // ── loading ──

    private void reload() { reset(query); }

    private void reset(String q) {
        gen++;
        query = q;
        rows.clear();
        seen.clear();
        queue.clear();
        next = null;
        handler = null;
        done = false;
        loading = false;
        loadedAt = System.currentTimeMillis();
        if (q.isEmpty() && !pref("hideFeed")) queue.addAll(homeQueries());
        head.setText(q.isEmpty() ? "Home" : q);
        backBtn.setVisibility(q.isEmpty() ? GONE : VISIBLE);
        adapter.notifyDataSetChanged();
        list.setSelection(0);
        if (q.isEmpty() && pref("hideFeed")) {
            done = true;
            status.setText("Feed hidden.\nসার্চ করো 🔍, অথবা sidebar থেকে \"Hide feed\" বন্ধ করো।");
            status.setVisibility(VISIBLE);
            return;
        }
        if (!q.isEmpty() && pref("cleanFeed") && isBlocked(act, q, "")) {
            done = true;
            status.setText("Clean feed: এই সার্চ বন্ধ করা আছে।");
            status.setVisibility(VISIBLE);
            return;
        }
        status.setText("Loading…");
        status.setVisibility(VISIBLE);
        loadMore();
    }

    /** Home = a few "more like what you watched" searches from the history, mixed with general topics */
    private List<String> homeQueries() {
        ArrayList<String> out = new ArrayList<>();
        if (pref("newsFeed")) {            // today's news (the date in the query keeps the results fresh)
            String d = new java.text.SimpleDateFormat("d MMMM yyyy", Locale.ENGLISH).format(new java.util.Date());
            Collections.addAll(out, "আজকের খবর " + d, "bangla news today " + d, "Bangladesh news " + d, "সর্বশেষ সংবাদ আজ",
                "breaking news today", "world news today " + d, "jamuna tv news", "somoy tv news", "ekattor tv news", "channel 24 news");
            return out;
        }
        final boolean clean = pref("cleanFeed");
        ArrayList<String> fromHist = new ArrayList<>();
        try {
            ArrayList<History.Item> h = new ArrayList<>(History.all(act));
            Collections.sort(h, (x, y) -> Long.compare(y.ts, x.ts));
            for (History.Item it : h) {
                String q = words(it.title, 5);
                if (!q.isEmpty() && !fromHist.contains(q) && !(clean && isBlocked(act, it.title, ""))) fromHist.add(q);
                if (fromHist.size() >= 3) break;
            }
        } catch (Exception ignored) { }
        int base = (int) ((System.currentTimeMillis() / 3600000L) % POOL.length);
        int hi = 0, pi = 0;
        while (out.size() < 6) {
            if (hi < fromHist.size()) out.add(fromHist.get(hi++));
            out.add(POOL[(base + pi++) % POOL.length]);
        }
        return out;
    }

    private static String words(String t, int n) {
        if (t == null) return "";
        String[] w = t.replaceAll("[^\\p{L}\\p{N} ]", " ").trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < w.length && i < n; i++) if (!w[i].isEmpty()) sb.append(w[i]).append(' ');
        return sb.toString().trim();
    }

    private void loadMore() {
        if (loading || done) return;
        loading = true;
        final int g = gen;
        final String q = query;
        final SearchQueryHandler h0 = handler;
        final Page n0 = next;
        final String hq = q.isEmpty() && !queue.isEmpty() ? queue.remove(0) : null;
        if (q.isEmpty() && hq == null) { loading = false; done = true; finish0(); return; }
        if (rows.isEmpty()) ui.postDelayed(() -> {
            if (g == gen && loading && rows.isEmpty()) { status.setText("Slow network… tap to try again"); status.setVisibility(VISIBLE); }
        }, 10000);
        new Thread(() -> {
            List<InfoItem> items = null;
            SearchQueryHandler h1 = h0;
            Page n1 = n0;
            String err = null;
            for (int attempt = 0; attempt < 2 && items == null; attempt++) {     // YouTube often fails once and works the second time
            err = null;
            try {
                YtResolver.ensureInit();
                StreamingService yt = ServiceList.YouTube;
                List<String> filt = Collections.singletonList("videos");
                if (!q.isEmpty()) {
                    if (h1 == null) {
                        h1 = yt.getSearchQHFactory().fromQuery(q, filt, "");
                        SearchInfo si = SearchInfo.getInfo(yt, h1);
                        items = si.getRelatedItems();
                        n1 = si.getNextPage();
                    } else if (n1 != null) {
                        ListExtractor.InfoItemsPage<InfoItem> p = SearchInfo.getMoreItems(yt, h1, n1);
                        items = p.getItems();
                        n1 = p.getNextPage();
                    }
                } else {
                    SearchInfo si = SearchInfo.getInfo(yt, yt.getSearchQHFactory().fromQuery(hq, filt, ""));
                    items = si.getRelatedItems();
                }
            } catch (Throwable e) {
                err = String.valueOf(e.getMessage());
                if (attempt == 0) { h1 = h0; try { Thread.sleep(400); } catch (InterruptedException ignored) { } }
            }
            if (items == null && n1 == n0 && attempt == 0 && err == null) break;   // nothing to fetch (end of results)
            }
            final List<InfoItem> fi = items;
            final SearchQueryHandler fh = h1;
            final Page fn = n1;
            final String fe = err;
            ui.post(() -> {
                if (g != gen) return;
                loading = false;
                if (fe != null) {
                    if (!q.isEmpty() || rows.isEmpty()) { status.setText("Couldn't load. Tap to retry."); status.setVisibility(VISIBLE); }
                    if (q.isEmpty() && hq != null) queue.add(0, hq);
                    return;
                }
                handler = fh;
                next = fn;
                int added = 0, cap = q.isEmpty() ? 10 : 100;
                if (fi != null) for (InfoItem it : fi) {
                    if (!(it instanceof StreamInfoItem) || added >= cap || rows.size() >= 400) continue;
                    StreamInfoItem s = (StreamInfoItem) it;
                    String id = idOf(s.getUrl());
                    long d = s.getDuration();
                    if (id == null || seen.contains(id)) continue;
                    boolean sh = isShort(s);
                    if (host.hideShorts() && sh) continue;
                    String upn = s.getUploaderName() == null ? "" : s.getUploaderName();
                    if (pref("cleanFeed") && isBlocked(act, s.getName(), upn)) continue;
                    seen.add(id);
                    Row r = new Row();
                    r.id = id;
                    r.title = String.valueOf(s.getName());
                    r.dur = d;
                    r.sh = sh;
                    r.up = upn;
                    r.upUrl = s.getUploaderUrl() == null ? "" : s.getUploaderUrl();
                    String sub = s.getUploaderName() == null ? "" : s.getUploaderName();
                    if (s.getViewCount() > 0) sub += (sub.isEmpty() ? "" : " • ") + views(s.getViewCount());
                    r.sub = sub;
                    rows.add(r);
                    added++;
                }
                if (!q.isEmpty()) { if (fn == null) done = true; }
                else if (queue.isEmpty()) done = true;
                adapter.notifyDataSetChanged();
                if (added > 0 && q.isEmpty() ? rows.size() <= 12 : rows.size() <= 25)
                    for (int k = 0; k < Math.min(2, rows.size()); k++) NativePlayer.hint(rows.get(k).id);   // the first videos are ready when tapped
                finish0();
                if (added == 0 && !done) ui.post(this::loadMore);
            });
        }).start();
    }

    private void finish0() {
        if (!rows.isEmpty()) status.setVisibility(GONE);
        else if (done) { status.setText("Nothing found."); status.setVisibility(VISIBLE); }
    }

    // ── list ──

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View v, ViewGroup parent) {
            Holder h;
            if (v == null) {
                LinearLayout card = new LinearLayout(act);
                card.setOrientation(VERTICAL);
                card.setPadding(0, 0, 0, dp(16));
                FrameLayout th = new FrameLayout(act);
                th.setBackgroundColor(0xFF222222);
                h = new Holder();
                h.img = new ImageView(act);
                h.img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                th.addView(h.img, new FrameLayout.LayoutParams(-1, -1));
                h.dur = new TextView(act);
                h.dur.setTextColor(Color.WHITE);
                h.dur.setTextSize(11);
                h.dur.setBackgroundColor(0xCC000000);
                h.dur.setPadding(dp(4), dp(1), dp(4), dp(1));
                FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
                dlp.setMargins(0, 0, dp(8), dp(8));
                th.addView(h.dur, dlp);
                card.addView(th, new LayoutParams(-1, screenW * 9 / 16));
                h.t1 = new TextView(act);
                h.t1.setTextColor(Color.WHITE);
                h.t1.setTextSize(15);
                h.t1.setMaxLines(2);
                h.t1.setEllipsize(TextUtils.TruncateAt.END);
                h.t1.setPadding(dp(12), dp(8), dp(12), 0);
                card.addView(h.t1, new LayoutParams(-1, -2));
                h.t2 = new TextView(act);
                h.t2.setTextColor(0xFFAAAAAA);
                h.t2.setTextSize(12);
                h.t2.setSingleLine(true);
                h.t2.setEllipsize(TextUtils.TruncateAt.END);
                h.t2.setPadding(dp(12), dp(2), dp(12), 0);
                card.addView(h.t2, new LayoutParams(-1, -2));
                card.setTag(h);
                v = card;
            } else h = (Holder) v.getTag();
            final Row r = rows.get(i);
            Thumbs.load(h.img, "https://i.ytimg.com/vi/" + r.id + "/hqdefault.jpg");
            h.dur.setVisibility(r.dur > 0 ? VISIBLE : GONE);
            h.dur.setText(time(r.dur));
            h.t1.setText(r.title);
            h.t2.setText(r.sub);
            final String cu = r.upUrl;
            if (cu != null && cu.startsWith("http")) h.t2.setOnClickListener(x -> host.openChannel(cu));       // tap the channel name = open the channel
            else { h.t2.setOnClickListener(null); h.t2.setClickable(false); }
            v.setOnClickListener(x -> {
                NativePlayer.prefetch(r.id);                       // start resolving the stream before the watch screen is even up
                YtResolver.prefetchInfo(r.id);
                NativeWatchActivity.open(act, r.id, r.title, 0);
            });
            return v;
        }
    }

    private static final class Holder {
        ImageView img;
        TextView dur, t1, t2;
    }

    // ── small helpers ──

    private TextView icon(String s) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(20);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), 0, dp(12), 0);
        return t;
    }

    private int dp(int v) { return (int) (v * act.getResources().getDisplayMetrics().density + 0.5f); }

    private static String idOf(String url) {
        if (url == null) return null;
        Matcher m = VID.matcher(url);
        return m.find() ? m.group(1) : null;
    }

    private static String time(long sec) {
        long h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, s) : String.format(Locale.US, "%d:%02d", m, s);
    }

    private static String views(long n) {
        if (n >= 1_000_000_000L) return String.format(Locale.US, "%.1fB views", n / 1e9);
        if (n >= 1_000_000L) return String.format(Locale.US, "%.1fM views", n / 1e6);
        if (n >= 1_000L) return String.format(Locale.US, "%.1fK views", n / 1e3);
        return n + " views";
    }
}
