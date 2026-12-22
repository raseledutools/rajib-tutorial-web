package com.rajibtutorial.ytpremium;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Reads the text that is on screen in chat apps, Facebook / Instagram and browsers so the keyboard's
 * Reply button knows what it is answering: which app, the post, the comments, and who the typing box
 * is replying to. Text that scrolled past is remembered for a few minutes, so more than one screen of
 * comments can be used. It skips password and text-entry boxes, keeps everything in memory only
 * (never saved, never sent anywhere until the person taps an AI button).
 */
public class ChatReader extends AccessibilityService {
    private static volatile String last = "", older = "", hint = "";
    private static volatile long at;
    private static volatile String fromApp = "";
    private static volatile boolean on;
    private static ChatReader inst;

    static String app() { return fromApp; }
    static boolean enabled() { return on; }

    /** apps with posts and comments (no left / right chat bubbles) */
    static boolean social() {
        String p = fromApp;
        return p.equals("com.facebook.katana") || p.equals("com.facebook.lite") || p.equals("com.instagram.android") || p.equals("com.facebook.mlite")
                || p.contains("chrome") || p.contains("firefox") || p.contains("brave") || p.contains("sbrowser") || p.contains("opera") || p.contains("emmx") || p.contains("kiwi");
    }

    static String appName() {
        String p = fromApp;
        if (p.startsWith("com.whatsapp")) return "WhatsApp";
        if (p.startsWith("org.telegram") || p.equals("org.thunderdog.challegram")) return "Telegram";
        if (p.equals("com.facebook.orca") || p.equals("com.facebook.mlite")) return "Messenger";
        if (p.equals("com.facebook.katana") || p.equals("com.facebook.lite")) return "Facebook";
        if (p.equals("com.instagram.android")) return "Instagram";
        if (p.equals("com.google.android.apps.messaging")) return "Messages";
        if (p.equals("com.viber.voip")) return "Viber";
        if (p.equals("com.discord")) return "Discord";
        if (p.equals("com.snapchat.android")) return "Snapchat";
        if (p.contains("chrome") || p.contains("firefox") || p.contains("brave") || p.contains("sbrowser") || p.contains("opera") || p.contains("emmx") || p.contains("kiwi")) return "a web browser";
        return p;
    }

    /** the typing box's own hint, e.g. "Reply to Rahim..." or "Write a comment..." */
    static String hint() { return System.currentTimeMillis() - at < 10 * 60 * 1000L ? hint : ""; }

    /** what is on screen now, with what scrolled past just before it, or "" when stale */
    static String chat() {
        if (System.currentTimeMillis() - at >= 10 * 60 * 1000L) return "";
        return (older.isEmpty() ? "" : older + "\n") + last;
    }

    /** read the screen right now (the Reply button calls this so the text is fresh) */
    static void refresh() { if (inst != null) inst.snapshot(true); }

    @Override
    protected void onServiceConnected() { on = true; inst = this; super.onServiceConnected(); }

    @Override
    public boolean onUnbind(android.content.Intent i) { on = false; inst = null; last = ""; older = ""; hint = ""; keep.clear(); return super.onUnbind(i); }

    private long busyUntil;
    private final java.util.LinkedList<String> keep = new java.util.LinkedList<>();

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) { snapshot(false); }

    private void snapshot(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now < busyUntil) return;
        busyUntil = now + 400;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            CharSequence pkg = root.getPackageName();
            if (pkg == null || pkg.toString().equals(getPackageName())) return;
            String p = pkg.toString();
            if (!p.equals(fromApp)) { keep.clear(); older = ""; }
            fromApp = p;
            boolean social = social();
            java.util.List<Object[]> found = new java.util.ArrayList<>();
            String[] box = {""};
            Rect screen = new Rect();
            root.getBoundsInScreen(screen);
            walk(root, found, screen.width(), 0, social, box);
            java.util.Collections.sort(found, (a, b) -> (Integer) a[0] - (Integer) b[0]);
            java.util.List<String> lines = new java.util.ArrayList<>();
            for (Object[] f : found) {
                String s = (String) f[1];
                if (!lines.contains(s)) lines.add(s);
            }
            for (int i = lines.size() - 1; i >= 0; i--) {          // a label that is only part of a longer line is dropped
                String s = lines.get(i);
                if (s.length() < 12) continue;
                for (int j = 0; j < lines.size(); j++) if (j != i && lines.get(j).length() > s.length() && lines.get(j).contains(s)) { lines.remove(i); break; }
            }
            if (lines.isEmpty()) return;
            int from = Math.max(0, lines.size() - 40);
            lines = lines.subList(from, lines.size());
            StringBuilder cur = new StringBuilder();
            for (String s : lines) cur.append(s).append('\n');
            StringBuilder old = new StringBuilder();
            java.util.List<String> past = new java.util.ArrayList<>();
            for (String s : keep) if (!lines.contains(s)) past.add(s);
            for (int i = Math.max(0, past.size() - 25); i < past.size(); i++) old.append(past.get(i)).append('\n');
            for (String s : lines) if (!keep.contains(s)) keep.add(s);
            while (keep.size() > 120) keep.removeFirst();
            last = cur.toString().trim();
            older = old.toString().trim();
            hint = box[0];
            at = now;
        } catch (Exception ignored) {
        } finally { root.recycle(); }
    }

    private void walk(AccessibilityNodeInfo n, java.util.List<Object[]> out, int width, int depth, boolean social, String[] box) {
        if (n == null || depth > 40 || out.size() > 160) return;
        if (n.isPassword()) return;
        if (n.isEditable()) {                                   // never read what is typed; only keep the box's hint
            if (Build.VERSION.SDK_INT >= 26 && n.getHintText() != null && box[0].isEmpty()) box[0] = n.getHintText().toString().trim();
            return;
        }
        CharSequence t = n.getText(), d = n.getContentDescription();
        boolean hasText = t != null && t.length() > 0;
        if (n.isVisibleToUser()) {
            String s = null;
            if (hasText && t.length() < 1500 && n.getChildCount() == 0) s = t.toString().trim();
            else if (!hasText && d != null && d.length() >= 12 && d.length() < 1500) s = d.toString().trim();   // Facebook puts whole comments in the description
            if (s != null && !s.isEmpty() && !looksLikeClock(s)) {
                Rect r = new Rect();
                n.getBoundsInScreen(r);
                String who = social ? "" : (r.left > width * 0.3f && r.right > width * 0.75f ? "Me: " : "Them: ");
                out.add(new Object[]{r.top, who + s});
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c != null) { walk(c, out, width, depth + 1, social, box); c.recycle(); }
        }
    }

    private boolean looksLikeClock(String s) { return s.length() <= 8 && s.matches("[0-9: .APMapm]+"); }

    @Override
    public void onInterrupt() { }
}
