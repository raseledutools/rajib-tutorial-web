package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.content.MutableContextWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Keeps the AI pages alive between visits to the chat screen, like a native app that stays in memory:
 * opening the screen again shows the same conversation at once, with nothing to load.
 */
final class AiChatHost {
    private AiChatHost() { }

    static ChatGptWeb ai;
    static FrameLayout web, popup;
    static MutableContextWrapper ctx;
    static FrameLayout home;                 // the keyboard's own view, where the pages sit while the chat screen is closed
    static int homeHeight;
    static boolean owned;                    // the chat screen is showing the pages right now

    static synchronized ChatGptWeb get(Context c) {
        if (ai == null) {
            ctx = new MutableContextWrapper(c.getApplicationContext());
            web = new FrameLayout(ctx);
            popup = new FrameLayout(ctx);
            popup.setVisibility(View.GONE);
            ai = new ChatGptWeb(ctx, web, popup);
        }
        return ai;
    }

    static boolean exists() { return ai != null; }

    /** the keyboard keeps the pages under its keys; the chat screen borrows them and gives them back */
    static void setHome(FrameLayout root, int heightPx) {
        home = root;
        homeHeight = heightPx;
        goHome();
    }

    static void goHome() {
        if (web == null || home == null || owned) return;
        detach(web);
        home.addView(web, 0, new FrameLayout.LayoutParams(-1, homeHeight));
    }

    static void leaveHome(FrameLayout root) {
        if (home == root) { if (!owned) detach(web); home = null; }
    }

    /** loads the chosen AI's page in the background so the chat screen opens ready */
    static void prewarm(Context c, String id) {
        get(c).start(java.util.Collections.singletonList(id));
    }

    static void detach(View v) {
        if (v != null && v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
    }
}
