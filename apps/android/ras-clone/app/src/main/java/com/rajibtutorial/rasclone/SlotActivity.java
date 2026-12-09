package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/**
 * Full-page Claude for one slot. Each slot runs in its own process, so its login is its own and
 * several slots can be open at the same time.
 */
public abstract class SlotActivity extends Activity {

    static final String EXTRA_URL = "url";
    static final String EXTRA_NAME = "name";
    static final String EXTRA_CSS = "css";
    static final String EXTRA_JS = "js";
    static final String EXTRA_DUMP = "dump";
    static final String EXTRA_LOGOUT = "logout";
    static final String EXTRA_PASTE = "paste";
    private static final int REQ_FILE = 72;

    abstract int slot();

    private ClaudeChatView chat;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xFF131313);
        getWindow().setNavigationBarColor(0xFF131313);
        Intent in = getIntent();
        String name = in.getStringExtra(EXTRA_NAME);
        if (name == null) name = "Claude " + slot();
        setTitle(name);
        setTaskDescription(new ActivityManager.TaskDescription(name));

        chat = new ClaudeChatView(this, true, picker -> {
            try {
                startActivityForResult(picker, REQ_FILE);
                return true;
            } catch (Throwable t) {
                return false;
            }
        });
        if (in.getBooleanExtra(EXTRA_LOGOUT, false)) {
            chat.logout();
            Toast.makeText(this, name + ": লগ আউট হয়েছে", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        chat.setLook(in.getStringExtra(EXTRA_CSS), in.getStringExtra(EXTRA_JS));
        setContentView(chat);
        if (in.getBooleanExtra(EXTRA_DUMP, false)) chat.enableDump();
        chat.load(in.getStringExtra(EXTRA_URL));
        chat.pasteNow(in.getStringExtra(EXTRA_PASTE));
        tellMainProcess();
    }

    @Override
    protected void onNewIntent(Intent in) {
        super.onNewIntent(in);
        setIntent(in);
        String url = in.getStringExtra(EXTRA_URL);
        if (url != null && chat != null) chat.load(url);
        if (chat != null) chat.pasteNow(in.getStringExtra(EXTRA_PASTE));
        tellMainProcess();
    }

    /** "The user is in full-page mode in this slot" — remembered for next time. */
    private void tellMainProcess() {
        sendBroadcast(new Intent(this, StateReceiver.class).putExtra("mode", "full").putExtra("slot", slot()));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE) {
            if (chat != null) chat.onFileResult(res, data);
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    protected void onPause() {
        if (chat != null) chat.flush();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (chat == null || !chat.handleBack()) super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (chat != null) chat.destroy();
        super.onDestroy();
    }
}
