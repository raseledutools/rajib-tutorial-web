package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

/**
 * "Share" or "select text" in any app -> pick a Claude -> the text lands in its chat box (not sent).
 */
public class ShareActivity extends Activity {

    private static final int REQ_UNLOCK = 882;
    private String text;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent in = getIntent();
        CharSequence t = in.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (t == null) t = in.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        text = t == null ? "" : t.toString().trim();
        if (text.isEmpty()) {
            finish();
            return;
        }
        if (AccountStore.needsUnlock(this)) {
            Intent cred = UnlockActivity.credentialIntent(this);
            if (cred != null) {
                startActivityForResult(cred, REQ_UNLOCK);
                return;
            }
        }
        choose();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_UNLOCK && res == RESULT_OK) {
            AccountStore.markUnlocked(this);
            choose();
        } else {
            finish();
        }
    }

    private void choose() {
        String[] names = new String[AccountStore.SLOTS];
        for (int i = 0; i < names.length; i++) names[i] = AccountStore.name(this, i + 1);
        new AlertDialog.Builder(this)
                .setTitle("কোন Claude-এ পাঠাবেন?")
                .setItems(names, (d, which) -> send(which + 1))
                .setOnCancelListener(d -> finish())
                .show();
    }

    private void send(int slot) {
        String name = AccountStore.name(this, slot);
        String css = AccountStore.lookCss(this);
        String js = AccountStore.lookJs(this);
        boolean canFloat = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        if (canFloat) {
            AccountStore.setLast(this, "float", slot);
            startService(SlotRegistry.floatIntent(this, slot, SlotFloatService.ACTION_SHOW, name, css, js)
                    .putExtra(SlotActivity.EXTRA_PASTE, text));
        } else {
            AccountStore.setLast(this, "full", slot);
            startActivity(SlotRegistry.fullIntent(this, slot, null, name, css, js)
                    .putExtra(SlotActivity.EXTRA_PASTE, text));
            Toast.makeText(this, "ভাসমান অনুমতি নেই, তাই পূর্ণ পেজে খোলা হলো", Toast.LENGTH_SHORT).show();
        }
        finish();
    }
}
