package com.rajibtutorial;

import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Admin: add / edit / delete one lesson (video, note, quiz or live class) inside a course folder. */
final class LessonDialog {
    private static final String[] TYPES = {"video", "note", "quiz", "live"};
    private static final String[] LABELS = {"Video", "Note", "Quiz", "Live"};

    static void show(final NativeHomeActivity a, final Store.Course c, final Store.Video old, String folder) {
        final Ui.Modal m = new Ui.Modal(a, old == null ? "Add lesson" : "Edit lesson", "Pick a type, then fill in the details.");
        final String[] type = {old == null ? "video" : old.type};
        final long[] at = {old == null ? 0 : old.at};
        final boolean[] free = {old != null && c.freeIds.contains(old.id)};

        final LinearLayout types = new LinearLayout(a);
        final Ui.Field sec = Ui.field(a, "Folder", "e.g. DC Mix Circuit", Ui.IN_TEXT);
        final Ui.Field title = Ui.field(a, "Lesson title *", "e.g. DC-01", Ui.IN_TEXT);
        final Ui.Field url = Ui.field(a, "Link", "YouTube / PDF / Drive / Form / Meet link", Ui.IN_URL);
        final TextView date = Ui.btn(a, "", Ui.B_OUTLINE, null);
        final TextView lock = Ui.btn(a, "", Ui.B_GHOST, null);
        final Ui.Field prev = Ui.field(a, "Free preview minutes (video only)", "0 = locked · e.g. 5 = anyone can watch 5 min", Ui.IN_NUM);
        if (old != null && old.previewMin > 0) prev.et.setText(String.valueOf(old.previewMin));
        sec.et.setText(folder);
        if (old != null) { title.et.setText(old.title); url.et.setText(old.url); }

        final Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            types.removeAllViews();
            for (int i = 0; i < TYPES.length; i++) {
                final String k = TYPES[i];
                types.addView(Ui.btn(a, LABELS[i], k.equals(type[0]) ? Ui.B_PRIMARY : Ui.B_GHOST, v -> { type[0] = k; draw[0].run(); }),
                    new LinearLayout.LayoutParams(0, -2, 1f));
            }
            prev.root.setVisibility(type[0].equals("video") ? android.view.View.VISIBLE : android.view.View.GONE);
            date.setVisibility(type[0].equals("live") ? android.view.View.VISIBLE : android.view.View.GONE);
            date.setText("📅 " + (at[0] > 0 ? CourseDetailScreen.when(at[0]) : "Set class date & time *"));
            lock.setText(free[0] ? "🔓 Free for everyone" : "🔒 Only for buyers");
        };
        date.setOnClickListener(v -> {
            final Calendar k = Calendar.getInstance();
            if (at[0] > 0) k.setTimeInMillis(at[0]);
            new android.app.DatePickerDialog(a, (dp, y, mo, d) ->
                new android.app.TimePickerDialog(a, (tp, h, min) -> {
                    k.set(y, mo, d, h, min, 0);
                    at[0] = k.getTimeInMillis();
                    draw[0].run();
                }, k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE), false).show(),
                k.get(Calendar.YEAR), k.get(Calendar.MONTH), k.get(Calendar.DAY_OF_MONTH)).show();
        });
        lock.setOnClickListener(v -> { free[0] = !free[0]; draw[0].run(); });
        draw[0].run();

        m.add(types).add(sec.root);
        for (final String f : CourseDetailScreen.folders(c).keySet())   // tap to reuse a folder
            m.add(Ui.btn(a, "📁 " + f, Ui.B_GHOST, v -> sec.et.setText(f.equals("Lessons") ? "" : f)));
        m.add(title.root).add(url.root).add(date).add(lock).add(prev.root);

        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            Store.Video n = new Store.Video();
            n.id = old != null ? old.id : "les_" + Long.toString(System.currentTimeMillis(), 36);
            n.type = type[0];
            n.title = title.text();
            n.url = url.text();
            n.section = sec.text();
            n.at = n.type.equals("live") ? at[0] : 0;
            n.durationMinutes = old != null && n.type.equals("video") ? old.durationMinutes : 0;
            try { n.previewMin = n.type.equals("video") ? Math.max(0, Integer.parseInt(prev.text())) : 0; } catch (Exception ignored) { n.previewMin = 0; }
            if (n.title.isEmpty()) { a.toast("Please enter a title"); return; }
            if (n.type.equals("video") && n.url.isEmpty()) { a.toast("Please add the video link"); return; }
            if (n.type.equals("live") && n.at <= 0) { a.toast("Please set the class date & time"); return; }
            m.dismiss();
            save(a, c, old, n, free[0]);
        });
        m.show();
    }

    static void delete(final NativeHomeActivity a, final Store.Course c, final Store.Video v) {
        new android.app.AlertDialog.Builder(a).setTitle("Delete lesson?").setMessage(v.title)
            .setPositiveButton("Delete", (d, w) -> save(a, c, v, null, false))
            .setNegativeButton("Cancel", null).show();
    }

    /** Replaces `old` with `n` (either may be null), keeping its position when the list does not change. */
    private static void save(final NativeHomeActivity a, final Store.Course c, Store.Video old, Store.Video n, boolean free) {
        List<Store.Video> videos = new ArrayList<>(c.videos), mats = new ArrayList<>(c.materials);
        List<String> ids = new ArrayList<>(c.freeIds);
        int vi = -1, mi = -1;
        if (old != null) {
            for (int i = 0; i < videos.size(); i++) if (videos.get(i).id.equals(old.id)) vi = i;
            for (int i = 0; i < mats.size(); i++) if (mats.get(i).id.equals(old.id)) mi = i;
            if (vi >= 0) videos.remove(vi);
            if (mi >= 0) mats.remove(mi);
            ids.remove(old.id);
        }
        if (n != null) {
            if (n.type.equals("video")) videos.add(vi >= 0 ? vi : videos.size(), n);
            else mats.add(mi >= 0 ? mi : mats.size(), n);
            if (free) ids.add(n.id);
        }
        List<Object> out = new ArrayList<>();
        for (Store.Video v : mats) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", v.id); x.put("type", v.type); x.put("title", v.title);
            x.put("url", v.url); x.put("section", v.section); x.put("at", Long.valueOf(v.at));
            out.add(x);
        }
        final Map<String, Object> d = new LinkedHashMap<>();
        d.put("videos", Store.videoMaps(videos));
        d.put("materials", out);
        d.put("freeIds", ids);
        Store.async(() -> { Fs.update(c.id, d); return Boolean.TRUE; }, (Boolean ok, Exception e) -> {
            if (e != null) a.toast("Save failed"); else { a.toast("Saved"); a.reload(); }
        });
    }
}
