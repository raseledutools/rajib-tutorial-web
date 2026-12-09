package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.widget.Toast;

import java.util.ArrayList;

/** Full-screen "Chat with Claude" for one account; the work is done by ClaudeChatView. */
public class ClaudeWebChatActivity extends Activity {

    static final String EXTRA_ACCOUNT = "account";
    private static final int REQ_SPEECH = 91;
    private static final int BG = 0xFF131313;

    private ClaudeChatView chat;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        String id = getIntent().getStringExtra(EXTRA_ACCOUNT);
        if (id == null) id = AccountStore.last(this);
        chat = new ClaudeChatView(this, id, true, this::listen);
        setTitle("Chat with Claude");
        setContentView(chat);
        chat.start();
    }

    private void listen() {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            startActivityForResult(i, REQ_SPEECH);
        } catch (Throwable t) {
            Toast.makeText(this, "এই ফোনে ভয়েস ইনপুট নেই", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_SPEECH && res == RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) chat.appendInput(r.get(0));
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
