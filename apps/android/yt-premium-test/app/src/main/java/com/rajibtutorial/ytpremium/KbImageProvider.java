package com.rajibtutorial.ytpremium;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

/** Hands the one image being pasted by the keyboard to the app that receives it (read only). */
public class KbImageProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { String t = u.getQueryParameter("t"); return t == null ? "image/png" : t; }

    @Override
    public ParcelFileDescriptor openFile(Uri u, String mode) throws java.io.FileNotFoundException {
        return ParcelFileDescriptor.open(new java.io.File(getContext().getCacheDir(), "kb_paste"), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
