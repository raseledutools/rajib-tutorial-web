package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** "Save in which folder?" - (no folder) / the Library folders / a new folder. Remembers the last choice. */
final class FolderPick {
    private FolderPick() {}

    interface Cb { void on(String folderOrNull); }

    /** `suggest` (may be null) is offered and pre-selected, e.g. the playlist name; `onCancel` (may be null) runs when nothing was chosen */
    static void ask(final Activity a, String suggest, final Cb cb, final Runnable onCancel) {
        final SharedPreferences sp = a.getSharedPreferences("ytp", Context.MODE_PRIVATE);
        final List<String> folders = new ArrayList<>(Lib.folders(a));
        String sug = suggest == null ? "" : Lib.clean(suggest);
        if (!sug.isEmpty() && !folders.contains(sug)) folders.add(0, sug);
        String pre = sug.isEmpty() ? sp.getString("lastFolder", "") : sug;

        final List<String> labels = new ArrayList<>();
        labels.add("(no folder)");
        labels.addAll(folders);
        labels.add("\uFF0B  New folder\u2026");
        int cur = folders.indexOf(pre) + 1;                 // -1 + 1 = 0: no folder

        final boolean[] done = {false};
        new AlertDialog.Builder(a).setTitle("Save in which folder?")
            .setSingleChoiceItems(labels.toArray(new String[0]), cur, (d, w) -> {
                done[0] = true;
                d.dismiss();
                if (w == labels.size() - 1) { newFolder(a, sp, cb, onCancel); return; }
                finish(a, sp, w == 0 ? null : folders.get(w - 1), cb);
            })
            .setNegativeButton("Cancel", null)
            .setOnDismissListener(d -> { if (!done[0] && onCancel != null) onCancel.run(); })
            .show();
    }

    private static void finish(Activity a, SharedPreferences sp, String folder, Cb cb) {
        if (folder != null) Lib.createFolder(a, folder);
        sp.edit().putString("lastFolder", folder == null ? "" : folder).apply();
        cb.on(folder);
    }

    private static void newFolder(final Activity a, final SharedPreferences sp, final Cb cb, final Runnable onCancel) {
        final EditText et = new EditText(a);
        et.setHint("Folder name");
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        FrameLayout box = new FrameLayout(a);
        int p = (int) (20 * a.getResources().getDisplayMetrics().density);
        box.setPadding(p, p / 2, p, 0);
        box.addView(et, new FrameLayout.LayoutParams(-1, -2));
        final boolean[] done = {false};
        new AlertDialog.Builder(a).setTitle("New folder").setView(box)
            .setPositiveButton("Create", (d, w) -> {
                String n = Lib.clean(et.getText().toString());
                if (n.isEmpty() || !Lib.createFolder(a, n)) {
                    Toast.makeText(a, "Could not create that folder", Toast.LENGTH_SHORT).show();
                    return;
                }
                done[0] = true;
                finish(a, sp, n, cb);
            })
            .setNegativeButton("Cancel", null)
            .setOnDismissListener(d -> { if (!done[0] && onCancel != null) onCancel.run(); })
            .show();
    }
}
