package com.rajibtutorial;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Paint;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Cover-image loader and the course card shared by Home and the Courses tab. */
final class HomeCards {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(12 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount() / 1024; }
    };

    /** Loads a web image into the view; on any failure the background behind it stays visible. */
    static void load(final ImageView v, String link) {
        final String url = Store.safeUrl(link);
        if (url.isEmpty()) return;
        v.setTag(url);
        Bitmap hit = CACHE.get(url);
        if (hit != null) { v.setImageBitmap(hit); return; }
        POOL.execute(() -> {
            try {
                java.net.URLConnection con = new java.net.URL(url).openConnection();
                con.setConnectTimeout(10000);
                con.setReadTimeout(15000);
                byte[] data;
                try (java.io.InputStream in = con.getInputStream()) {
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0 && out.size() < 8 * 1024 * 1024) out.write(buf, 0, n);
                    data = out.toByteArray();
                }
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, o);
                o.inSampleSize = 1;
                while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 900) o.inSampleSize *= 2;
                o.inJustDecodeBounds = false;
                final Bitmap bm = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                if (bm == null) return;
                CACHE.put(url, bm);
                v.post(() -> { if (url.equals(v.getTag())) v.setImageBitmap(bm); });
            } catch (Exception | OutOfMemoryError ignored) { }
        });
    }

    /** Coloured box with the title, covered by the image when there is one. */
    static FrameLayout cover(Context c, String title, String image, int c1, int c2) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.grad(c, c1, c2, 14));
        f.setClipToOutline(true);
        TextView t = Ui.ellipsized(c, title, 14, Ui.WHITE, true, 3);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
        f.addView(t, new FrameLayout.LayoutParams(MATCH, MATCH));
        ImageView pic = new ImageView(c);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(pic, new FrameLayout.LayoutParams(MATCH, MATCH));
        load(pic, image);
        return f;
    }

    static View course(final NativeHomeActivity a, final Store.Course c, int bg, int ink, int muted) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.bg(a, bg, 16, 0x22888888));
        box.setClipToOutline(true);
        String title = !c.courseName.isEmpty() ? c.courseName : c.title;
        box.addView(cover(a, title, c.image, PinkHomeScreen.PINK, PinkHomeScreen.CORAL), new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 100)));
        TextView name = Ui.ellipsized(a, title, 14, ink, true, 2);
        name.setMinLines(2);
        box.addView(name, Ui.lpm(a, MATCH, WRAP, 10, 8, 10, 4));

        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(Ui.tv(a, c.price > 0 ? "৳" + c.price : "Free", 14, ink, true));
        TextView old = Ui.tv(a, c.oldPrice > c.price ? "৳" + c.oldPrice : "", 12, muted, false);
        old.setPaintFlags(old.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        row.addView(old, Ui.lpm(a, 0, WRAP, 6, 0, 0, 0));
        ((LinearLayout.LayoutParams) old.getLayoutParams()).weight = 1;
        final SharedPreferences fav = a.getSharedPreferences("rf_fav", Context.MODE_PRIVATE);
        final TextView mark = Ui.tv(a, "🔖", 15, ink, false);
        mark.setAlpha(fav.getBoolean(c.id, false) ? 1f : 0.3f);
        mark.setPadding(Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
        mark.setOnClickListener(v -> {
            boolean on = !fav.getBoolean(c.id, false);
            fav.edit().putBoolean(c.id, on).apply();
            mark.setAlpha(on ? 1f : 0.3f);
        });
        row.addView(mark);
        box.addView(row, Ui.lpm(a, MATCH, WRAP, 10, 0, 8, 8));
        Ui.pressFx(box);
        box.setOnClickListener(v -> a.openCourse(c.id));
        return AdminEdit.wrap(a, box, () -> a.dialogs.course(c.id), () -> a.dialogs.confirmDelCourse(c.id));
    }
}
