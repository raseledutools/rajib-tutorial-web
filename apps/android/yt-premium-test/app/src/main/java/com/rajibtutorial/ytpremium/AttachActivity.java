package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Holds the one picture or file that the next long press of Enter takes to the AI, and lets the person pick it. */
public class AttachActivity extends Activity {
    private static final int MAX = 8 * 1024 * 1024;
    private static String name, mime;
    private static long at;

    private static File file(Context c) { return new File(c.getCacheDir(), "kb_attach"); }

    /** copies the content into the app's cache; false when unreadable or over 8 MB */
    static boolean hold(Context c, Uri u) {
        clear(c);
        try (InputStream in = c.getContentResolver().openInputStream(u); OutputStream out = new FileOutputStream(file(c))) {
            byte[] b = new byte[8192];
            int n, total = 0;
            while ((n = in.read(b)) > 0) {
                if ((total += n) > MAX) return false;
                out.write(b, 0, n);
            }
        } catch (Exception e) { return false; }
        String t = c.getContentResolver().getType(u);
        if (t == null && u.getPath() != null)
            t = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(u.getPath().substring(u.getPath().lastIndexOf('.') + 1));
        mime = t == null ? "application/octet-stream" : t;
        name = mime.startsWith("image/") ? "image." + mime.substring(6) : "file";
        try (Cursor q = c.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst() && q.getString(0) != null) name = q.getString(0);
        } catch (Exception ignored) { }
        at = System.currentTimeMillis();
        return true;
    }

    /** {base64, mime, name} of the held file, or null; it expires after 5 minutes so an old one is never sent by surprise */
    static String[] held(Context c) {
        if (name == null || System.currentTimeMillis() - at > 5 * 60000) return null;
        try (FileInputStream in = new FileInputStream(file(c))) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return new String[]{android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP), mime, name};
        } catch (Exception e) { return null; }
    }

    static void clear(Context c) {
        name = null;
        file(c).delete();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) return;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i, 1); } catch (Exception e) { finish(); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res == RESULT_OK && data != null && data.getData() != null)
            Toast.makeText(this, hold(this, data.getData()) ? "📎 যুক্ত হলো। প্রশ্ন লিখে Enter চেপে ধরুন" : "ফাইলটা নেওয়া গেল না (৮ MB পর্যন্ত)", Toast.LENGTH_LONG).show();
        finish();
    }
}
