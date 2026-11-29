package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Library on disk: saved videos (.mp4) and saved audio (.m4a) live in the app's Movies folder.
 * A "folder" is a real sub-folder of it (one level), a "tag" is a word stored next to the video id.
 */
final class Lib {
    private Lib() {}

    static final class Item {
        final File file;
        final String id, name, folder;     // folder == null: not in a folder
        final boolean audio;
        final long size, modified;
        final List<String> tags;

        Item(File file, String id, String name, String folder, boolean audio, List<String> tags) {
            this.file = file;
            this.id = id;
            this.name = name;
            this.folder = folder;
            this.audio = audio;
            this.size = file.length();
            this.modified = file.lastModified();
            this.tags = tags;
        }

        /** key the tags are stored under */
        String key() { return id.isEmpty() ? file.getName() : id; }
    }

    private static final Pattern ID = Pattern.compile("\\[([A-Za-z0-9_-]{6,20})\\]\\.(mp4|m4a)$");
    private static final String PREFS = "ytp_lib";

    static File root(Context c) { return YtSaver.dir(c); }

    // ── folders ─────────────────────────────────────────────────────────────

    static String clean(String n) {
        String s = n == null ? "" : n.replaceAll("[\\\\/:*?\"<>|\\r\\n\\[\\]]", " ").replaceAll("\\s+", " ").trim();
        while (s.startsWith(".")) s = s.substring(1).trim();
        return s.length() > 40 ? s.substring(0, 40).trim() : s;
    }

    static List<String> folders(Context c) {
        List<String> out = new ArrayList<>();
        File[] fs = root(c).listFiles();
        if (fs != null) for (File f : fs) if (f.isDirectory() && !f.getName().startsWith(".")) out.add(f.getName());
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** the folder's directory, created when missing */
    static File folderDir(Context c, String name) {
        File d = new File(root(c), clean(name));
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    static boolean createFolder(Context c, String name) {
        String s = clean(name);
        if (s.isEmpty()) return false;
        File d = new File(root(c), s);
        return d.isDirectory() || d.mkdirs();
    }

    /** only an empty folder can be removed (the videos in it are never deleted by accident) */
    static boolean deleteFolder(Context c, String name) {
        File d = new File(root(c), clean(name));
        File[] l = d.listFiles();
        if (!d.isDirectory() || (l != null && l.length > 0)) return false;
        return d.delete();
    }

    /** moves a saved file into a folder (null = back to the main list); returns the new file or null */
    static File move(Context c, File f, String folder) {
        File dir = folder == null ? root(c) : folderDir(c, folder);
        File dst = new File(dir, f.getName());
        if (dst.equals(f)) return f;
        if (dst.exists()) return null;
        return f.renameTo(dst) ? dst : null;
    }

    // ── export to the phone's public Download folder ─────────────────────────

    static final String EXPORT_DIR = "YT Premium";

    /**
     * Copies a saved file to Download/YT Premium[/folder]/ so it shows in every file manager.
     * Returns 1 = copied, 0 = already there, -1 = failed. Blocking: call off the main thread.
     */
    static int exportToDownloads(Context c, File f, String folder) {
        String sub = EXPORT_DIR + (folder == null || folder.isEmpty() ? "" : "/" + folder);
        String name = f.getName();
        String mime = name.endsWith(".m4a") ? "audio/mp4" : "video/mp4";
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                android.content.ContentResolver cr = c.getContentResolver();
                android.net.Uri col = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                String rel = "Download/" + sub + "/";
                try (android.database.Cursor q = cr.query(col, new String[]{android.provider.MediaStore.MediaColumns._ID},
                        android.provider.MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + android.provider.MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                        new String[]{name, rel}, null)) {
                    if (q != null && q.moveToFirst()) return 0;
                }
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, rel);
                v.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1);
                android.net.Uri u = cr.insert(col, v);
                if (u == null) return -1;
                try (java.io.InputStream in = new java.io.FileInputStream(f);
                     java.io.OutputStream out = cr.openOutputStream(u)) {
                    if (out == null) { cr.delete(u, null, null); return -1; }
                    copy(in, out);
                } catch (Exception e) {
                    cr.delete(u, null, null);
                    return -1;
                }
                v.clear();
                v.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(u, v, null, null);
                return 1;
            }
            File dir = new File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), sub);
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            File dst = new File(dir, name);
            if (dst.exists() && dst.length() == f.length()) return 0;
            try (java.io.InputStream in = new java.io.FileInputStream(f); java.io.OutputStream out = new java.io.FileOutputStream(dst)) {
                copy(in, out);
            }
            android.media.MediaScannerConnection.scanFile(c, new String[]{dst.getPath()}, new String[]{mime}, null);
            return 1;
        } catch (Exception e) {
            return -1;
        }
    }

    private static void copy(java.io.InputStream in, java.io.OutputStream out) throws java.io.IOException {
        byte[] buf = new byte[256 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.flush();
    }

    // ── scanning ────────────────────────────────────────────────────────────

    static List<Item> scan(Context c) {
        List<Item> out = new ArrayList<>();
        File root = root(c);
        scanDir(c, root, null, out);
        File[] fs = root.listFiles();
        if (fs != null) for (File f : fs) if (f.isDirectory() && !f.getName().startsWith(".")) scanDir(c, f, f.getName(), out);
        Collections.sort(out, (a, b) -> Long.compare(b.modified, a.modified));
        return out;
    }

    private static void scanDir(Context c, File dir, String folder, List<Item> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String n = f.getName();
            if (!f.isFile() || n.startsWith(".tmp_") || f.length() <= 0) continue;
            boolean mp4 = n.endsWith(".mp4"), m4a = n.endsWith(".m4a");
            if (!mp4 && !m4a) continue;
            Matcher m = ID.matcher(n);
            String id = m.find() ? m.group(1) : "";
            int i = n.lastIndexOf(" [");
            String name = i > 0 ? n.substring(0, i) : n.substring(0, n.length() - 4);
            Item it = new Item(f, id, name, folder, m4a, new ArrayList<String>());
            it.tags.addAll(tags(c, it.key()));
            out.add(it);
        }
    }

    /** cheap lookup (no tags, no sizes): the saved file of this video with this extension, or null */
    static File find(Context c, String id, String ext) {
        String tail = "[" + id + "]." + ext;
        File root = root(c);
        File[] fs = root.listFiles();
        if (fs == null) return null;
        for (File f : fs) if (f.isFile() && f.getName().endsWith(tail) && !f.getName().startsWith(".tmp_") && f.length() > 0) return f;
        for (File d : fs) {
            if (!d.isDirectory() || d.getName().startsWith(".")) continue;
            File[] in = d.listFiles();
            if (in == null) continue;
            for (File f : in) if (f.isFile() && f.getName().endsWith(tail) && f.length() > 0) return f;
        }
        return null;
    }

    // ── tags ────────────────────────────────────────────────────────────────

    private static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static List<String> tags(Context c, String key) {
        List<String> out = new ArrayList<>();
        String s = sp(c).getString("tags:" + key, "");
        if (s != null && !s.isEmpty()) for (String t : s.split(",")) if (!t.isEmpty()) out.add(t);
        return out;
    }

    /** "math, lecture 3, #music" -> stored as lower-case words, no duplicates, at most 8 */
    static void setTags(Context c, String key, String input) {
        List<String> out = new ArrayList<>();
        if (input != null) {
            for (String t : input.split("[,\\n]")) {
                String x = t.replace("#", " ").replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
                if (x.isEmpty()) continue;
                if (x.length() > 20) x = x.substring(0, 20).trim();
                if (!out.contains(x) && out.size() < 8) out.add(x);
            }
        }
        SharedPreferences.Editor e = sp(c).edit();
        if (out.isEmpty()) e.remove("tags:" + key);
        else e.putString("tags:" + key, android.text.TextUtils.join(",", out));
        e.apply();
    }

    static String joinTags(List<String> tags) { return android.text.TextUtils.join(", ", tags); }

    static List<String> allTags(List<Item> items) {
        List<String> out = new ArrayList<>();
        for (Item it : items) for (String t : it.tags) if (!out.contains(t)) out.add(t);
        Collections.sort(out);
        return out;
    }
}
