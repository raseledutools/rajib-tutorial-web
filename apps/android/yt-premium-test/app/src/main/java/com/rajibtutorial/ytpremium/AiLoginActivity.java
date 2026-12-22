package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;

/** Full screen sign-in for the keyboard's AI mode; the keyboard shares these cookies. */
public class AiLoginActivity extends Activity {
    private ChatGptWeb ai;
    private String id;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this), web = new FrameLayout(this), popup = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        popup.setVisibility(android.view.View.GONE);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        root.addView(popup, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        ai = new ChatGptWeb(this, web, popup);
        id = "chatgpt".equals(getIntent().getStringExtra("id")) ? "chatgpt" : "claude";
        ai.show(id);
    }

    @Override
    public void onBackPressed() {
        if (ai == null || !ai.onBack(id)) super.onBackPressed();
    }

    @Override
    protected void onPause() {
        if (ai != null) ai.flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (ai != null) ai.destroy();
        super.onDestroy();
    }
}
