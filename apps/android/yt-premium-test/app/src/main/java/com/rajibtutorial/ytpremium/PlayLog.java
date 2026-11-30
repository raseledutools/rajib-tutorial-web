package com.rajibtutorial.ytpremium;

import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** Small playback / background log (kept in memory and in a file) so a "sound stopped" problem can be traced and shared. */
final class PlayLog {
    private PlayLog() {}

    private static final int MAX_LINES = 400;
    private static final ArrayDeque<String> BUF = new ArrayDeque<>();
    private static final SimpleDateFormat F = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
    private static File file;

    static synchronized void init(Context c) {
        try {
            file = new File(c.getFilesDir(), "playlog.txt");
            if (file.exists() && file.length() > 120_000) file.delete();
        } catch (Exception ignored) { }
    }

    static synchronized void add(String s) {
        String line = F.format(new Date()) + "  " + s;
        BUF.addLast(line);
        while (BUF.size() > MAX_LINES) BUF.removeFirst();
        if (file != null) {
            try (FileWriter w = new FileWriter(file, true)) { w.write(line + "\n"); } catch (Exception ignored) { }
        }
    }

    /** the last lines, newest last */
    static synchronized String text(int lastLines) {
        Object[] a = BUF.toArray();
        StringBuilder sb = new StringBuilder();
        for (int i = Math.max(0, a.length - lastLines); i < a.length; i++) sb.append(a[i]).append('\n');
        return sb.length() == 0 ? "(empty)" : sb.toString();
    }

    static synchronized void clear() {
        BUF.clear();
        try { if (file != null) file.delete(); } catch (Exception ignored) { }
    }
}
