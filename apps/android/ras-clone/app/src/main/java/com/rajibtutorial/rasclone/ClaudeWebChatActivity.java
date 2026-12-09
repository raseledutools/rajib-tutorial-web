package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Full-screen claude.ai for one account; the work is done by ClaudeChatView. */
public class ClaudeWebChatActivity extends Activity {

    static final String EXTRA_ACCOUNT = "account";
    static final String EXTRA_DUMP = "dump";
    private static final int REQ_FILE = 72;

    private ClaudeChatView chat;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xFF131313);
        getWindow().setNavigationBarColor(0xFF131313);
        String id = getIntent().getStringExtra(EXTRA_ACCOUNT);
        if (id == null) id = AccountStore.last(this);
        chat = new ClaudeChatView(this, id, true, picker -> {
            try {
                startActivityForResult(picker, REQ_FILE);
                return true;
            } catch (Throwable t) {
                return false;
            }
        });
        setTitle("Claude");
        setContentView(chat);
        if (getIntent().getBooleanExtra(EXTRA_DUMP, false)) chat.enableDump();
        chat.start();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE) {
            chat.onFileResult(res, data);
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    protected void onPause() {
        chat.persist();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (!chat.handleBack()) super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        chat.destroy();
        super.onDestroy();
    }
}
