package com.rajibtutorial.ytpremium;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Reads the chat messages that are on screen in native chat apps (WhatsApp, Telegram, Messenger ...)
 * so the keyboard's Reply button can answer the whole conversation. It only reads while a chat app is
 * open, skips password and text-entry boxes, and keeps the text in memory only (never saved, never sent
 * anywhere until the person taps an AI button).
 */
public class ChatReader extends AccessibilityService {
    private static volatile String last = "";
    private static volatile long at;
    private static volatile String fromApp = "";

    static String app() { return fromApp; }
    private static volatile boolean on;

    static boolean enabled() { return on; }

    /** the recent conversation, one line per message ("Them: ..." / "Me: ..."), or "" when stale */
    static String chat() { return System.currentTimeMillis() - at < 10 * 60 * 1000L ? last : ""; }

    @Override
    protected void onServiceConnected() { on = true; super.onServiceConnected(); }

    @Override
    public boolean onUnbind(android.content.Intent i) { on = false; last = ""; return super.onUnbind(i); }

    private long busyUntil;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        long now = System.currentTimeMillis();
        if (now < busyUntil) return;
        busyUntil = now + 400;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            CharSequence pkg = root.getPackageName();
            if (pkg == null || pkg.toString().equals(getPackageName())) return;
            java.util.List<Object[]> found = new java.util.ArrayList<>();
            Rect screen = new Rect();
            root.getBoundsInScreen(screen);
            walk(root, found, screen.width(), 0);
            java.util.Collections.sort(found, (a, b) -> (Integer) a[0] - (Integer) b[0]);
            StringBuilder sb = new StringBuilder();
            int from = Math.max(0, found.size() - 14);
            for (int i = from; i < found.size(); i++) sb.append(found.get(i)[1]).append('\n');
            if (sb.length() > 0) { last = sb.toString().trim(); at = now; fromApp = pkg.toString(); }
        } catch (Exception ignored) {
        } finally { root.recycle(); }
    }

    private void walk(AccessibilityNodeInfo n, java.util.List<Object[]> out, int width, int depth) {
        if (n == null || depth > 40 || out.size() > 120) return;
        if (n.isPassword() || n.isEditable()) return;
        CharSequence t = n.getText();
        if (t != null && n.isVisibleToUser() && t.length() > 0 && t.length() < 1500 && n.getChildCount() == 0) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            String s = t.toString().trim();
            if (!s.isEmpty() && !looksLikeClock(s)) out.add(new Object[]{r.top, (r.left > width * 0.3f && r.right > width * 0.75f ? "Me: " : "Them: ") + s});
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c != null) { walk(c, out, width, depth + 1); c.recycle(); }
        }
    }

    private boolean looksLikeClock(String s) { return s.length() <= 8 && s.matches("[0-9: .APMapm]+"); }

    @Override
    public void onInterrupt() { }
}
