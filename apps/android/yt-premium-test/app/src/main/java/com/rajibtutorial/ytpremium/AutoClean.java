package com.rajibtutorial.ytpremium;

import android.content.Context;

import java.util.List;
import java.util.Map;

/** Settings -> "Auto-delete watched": saved videos watched to the end are removed N days later to free storage. */
final class AutoClean {
    private AutoClean() {}

    static int days(Context c) { return c.getSharedPreferences("ytp", Context.MODE_PRIVATE).getInt("autoDelDays", 0); }

    /** saved items that were watched to the end (any age) */
    static List<Lib.Item> watchedItems(Context c) {
        List<Lib.Item> out = new java.util.ArrayList<>();
        Map<String, Long> w = History.watched(c);
        for (Lib.Item it : Lib.scan(c)) if (!it.id.isEmpty() && w.containsKey(it.id) && !YtSaver.isDownloading(it.id)) out.add(it);
        return out;
    }

    /** deletes what is due; returns the bytes freed. Background thread. */
    static long run(Context c) {
        int d = days(c);
        if (d <= 0) return 0;
        long limit = System.currentTimeMillis() - d * 86400000L, freed = 0;
        Map<String, Long> w = History.watched(c);
        for (Lib.Item it : Lib.scan(c)) {
            Long at = it.id.isEmpty() ? null : w.get(it.id);
            if (at == null || at > limit || YtSaver.isDownloading(it.id)) continue;
            long sz = it.size;
            if (it.file.delete()) {
                freed += sz;
                Lib.setTags(c, it.key(), "");
                History.unmarkWatched(c, it.id);
            }
        }
        return freed;
    }
}
