package com.rajibtutorial.ytpremium;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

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
    private static volatile String post = "";     // the last social screen that had no typing box: the post before its comments opened
    private static volatile long postAt;
    private static volatile String postApp = "";
    private boolean sawBox;

    /** the post screen seen before the comment box opened, or "" when stale or from another app */
    static String post() {
        return postApp.equals(fromApp) && System.currentTimeMillis() - postAt < 10 * 60 * 1000L ? post : "";
    }

    static String app() { return fromApp; }

    private static final String[] CHAT_APPS = {"com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram",
        "com.facebook.orca", "com.facebook.mlite", "com.facebook.katana", "com.facebook.lite", "com.instagram.android", "com.google.android.apps.messaging",
        "com.viber.voip", "com.imo.android.imoim", "org.thoughtcrime.securesms", "com.discord", "com.snapchat.android"};

    static boolean isChatApp(String p) { return p != null && java.util.Arrays.asList(CHAT_APPS).contains(p); }

    interface Done { void run(int lines); }

    /** scroll up a few pages to collect older messages, then scroll back down */
    static void deepRead(Done d) { if (inst == null) d.run(0); else inst.deep(d); }
    static boolean enabled() { return on; }

    /** after the person holds the mic key: taps the voice mode button of the AI app that was just opened */
    static void pressVoiceButton(String pkg) { if (inst != null) inst.pressVoice(pkg, 0); }

    private void pressVoice(final String pkg, final int tries) {
        h.postDelayed(() -> {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null && pkg.contentEquals(String.valueOf(root.getPackageName())) && tapVoice(root, 0)) return;
            if (tries < 20) pressVoice(pkg, tries + 1);
            else android.widget.Toast.makeText(this, "Voice বাটন পাইনি, নিজে চাপুন", android.widget.Toast.LENGTH_LONG).show();
        }, 500);
    }

    private boolean tapVoice(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 40) return false;
        String l = (n.getContentDescription() + " " + n.getText()).toLowerCase(java.util.Locale.US);
        if (n.isVisibleToUser() && l.matches("(?s).*(voice mode|voice chat|start voice|use voice|gemini live|go live).*")) {
            for (AccessibilityNodeInfo c = n; c != null; c = c.getParent())
                if (c.isClickable()) return c.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        for (int i = 0; i < n.getChildCount(); i++) if (tapVoice(n.getChild(i), depth + 1)) return true;
        return false;
    }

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

    interface Post { void got(String text, String shot); }

    /** opens "See more", reads the post and the comments on screen, and takes one picture of the screen (Android 11+) */
    static void readPost(final boolean chatApp, final Post done) {
        final ChatReader s = inst;
        if (s == null) { done.got("", null); return; }
        if (!chatApp) s.expand(s.appRoot(), 0);
        s.h.postDelayed(() -> {
            s.snapshot(true);
            String p = chatApp ? "" : post(), c = chat();          // in a chat app an older screen may be another chat
            final String text = p.isEmpty() || c.contains(p) ? c : p + "\n\n[On screen now]\n" + c;
            if (Build.VERSION.SDK_INT < 30) { done.got(text, null); return; }
            try {
                s.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, s.getMainExecutor(), new TakeScreenshotCallback() {
                    @Override public void onSuccess(ScreenshotResult r) { done.got(text, jpeg(r)); }
                    @Override public void onFailure(int code) { done.got(text, null); }
                });
            } catch (Exception e) { done.got(text, null); }        // service not yet allowed to take pictures
        }, 700);
    }

    @android.annotation.TargetApi(30)
    private static String jpeg(ScreenshotResult r) {
        try (android.hardware.HardwareBuffer hb = r.getHardwareBuffer()) {
            android.graphics.Bitmap hard = android.graphics.Bitmap.wrapHardwareBuffer(hb, r.getColorSpace());
            if (hard == null) return null;
            android.graphics.Bitmap bm = hard.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
            float k = 1600f / Math.max(bm.getWidth(), bm.getHeight());
            if (k < 1) bm = android.graphics.Bitmap.createScaledBitmap(bm, Math.round(bm.getWidth() * k), Math.round(bm.getHeight() * k), true);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out);
            return android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP);
        } catch (Exception e) { return null; }
    }

    /** taps the first "See more" on screen so the whole post can be read */
    private boolean expand(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 40) return false;
        CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
        if (n.isVisibleToUser() && t != null && t.length() < 20 && t.toString().trim().matches("(?i)(…|\\.\\.\\.)?\\s*(see more|আরও দেখুন|আরো দেখুন)")) {
            if (n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
            AccessibilityNodeInfo p = n.getParent();
            return p != null && p.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        for (int i = 0; i < n.getChildCount(); i++) if (expand(n.getChild(i), depth + 1)) return true;
        return false;
    }

    /** read the screen right now (the Reply button calls this so the text is fresh) */
    static void refresh() { if (inst != null) inst.snapshot(true); }

    @Override
    protected void onServiceConnected() { on = true; inst = this; super.onServiceConnected(); }

    @Override
    public boolean onUnbind(android.content.Intent i) { on = false; inst = null; last = ""; older = ""; hint = ""; post = ""; keep.clear(); return super.onUnbind(i); }

    private long busyUntil;
    private boolean up, deeping;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());

    private AccessibilityNodeInfo biggestScroll(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 30) return null;
        AccessibilityNodeInfo best = null;
        long area = 0;
        if (n.isScrollable() && n.isVisibleToUser() && !n.isEditable()) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            best = n;
            area = (long) r.width() * r.height();
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = biggestScroll(n.getChild(i), depth + 1);
            if (c == null) continue;
            Rect r = new Rect();
            c.getBoundsInScreen(r);
            long a = (long) r.width() * r.height();
            if (a > area) { best = c; area = a; }
        }
        return best;
    }

    private void deep(final Done d) {
        if (deeping) return;
        deeping = true;
        final int[] moved = {0};
        final Runnable[] back = new Runnable[1];
        final Runnable[] fwd = new Runnable[1];
        fwd[0] = () -> {                                   // going up: read after every page
            AccessibilityNodeInfo root = getRootInActiveWindow();
            AccessibilityNodeInfo sc = root == null ? null : biggestScroll(root, 0);
            boolean ok = sc != null && moved[0] < 6 && sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
            if (ok) {
                moved[0]++;
                up = true;
                h.postDelayed(() -> { snapshot(true); h.postDelayed(fwd[0], 100); }, 600);
            } else h.post(back[0]);
        };
        back[0] = new Runnable() {                         // coming back down to where the person was
            int left = -1;
            @Override public void run() {
                if (left < 0) left = moved[0];
                up = false;
                AccessibilityNodeInfo root = getRootInActiveWindow();
                AccessibilityNodeInfo sc = root == null ? null : biggestScroll(root, 0);
                if (left > 0 && sc != null) {
                    sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                    left--;
                    h.postDelayed(this, 300);
                } else h.postDelayed(() -> { snapshot(true); deeping = false; d.run(keep.size()); }, 700);
            }
        };
        fwd[0].run();
    }
    private final java.util.LinkedList<String> keep = new java.util.LinkedList<>();

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e != null && e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !deeping && e.getPackageName() != null
                && !e.getPackageName().toString().equals(getPackageName())) { keep.clear(); older = ""; }      // a new screen: do not mix in the old chat
        snapshot(false);
    }

    private boolean pending;

    /** the app's own window, even when the keyboard is the active one */
    private AccessibilityNodeInfo appRoot() {
        AccessibilityNodeInfo r = getRootInActiveWindow();
        if (r != null && r.getPackageName() != null && !r.getPackageName().toString().equals(getPackageName())) return r;
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo x = w.getRoot();
                if (x != null && x.getPackageName() != null && !x.getPackageName().toString().equals(getPackageName())) return x;
            }
        } catch (Exception ignored) { }
        return r;
    }

    private void snapshot(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now < busyUntil) {                       // too soon: read once more right after, so the last change is never missed
            if (!pending) { pending = true; h.postDelayed(() -> { pending = false; snapshot(true); }, busyUntil - now + 30); }
            return;
        }
        busyUntil = now + 400;
        AccessibilityNodeInfo root = appRoot();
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
            sawBox = false;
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
            if (!up && !keep.isEmpty()) {                      // nothing in common with what was read before: it is another chat
                boolean same = false;
                for (String s : lines) if (keep.contains(s)) { same = true; break; }
                if (!same) { keep.clear(); older = ""; }
            }
            int from = Math.max(0, lines.size() - 40);
            lines = lines.subList(from, lines.size());
            StringBuilder cur = new StringBuilder();
            for (String s : lines) cur.append(s).append('\n');
            StringBuilder old = new StringBuilder();
            java.util.List<String> past = new java.util.ArrayList<>();
            for (String s : keep) if (!lines.contains(s)) past.add(s);
            for (int i = Math.max(0, past.size() - 60); i < past.size(); i++) old.append(past.get(i)).append('\n');
            java.util.List<String> fresh = new java.util.ArrayList<>();
            for (String s : lines) if (!keep.contains(s)) fresh.add(s);
            if (up) keep.addAll(0, fresh); else keep.addAll(fresh);      // scrolling up finds older lines: they go in front
            while (keep.size() > 250) keep.removeFirst();
            last = cur.toString().trim();
            older = old.toString().trim();
            hint = box[0];
            at = now;
            if (social && !sawBox) { post = last; postApp = p; postAt = now; }
        } catch (Exception ignored) {
        } finally { root.recycle(); }
    }

    private void walk(AccessibilityNodeInfo n, java.util.List<Object[]> out, int width, int depth, boolean social, String[] box) {
        if (n == null || depth > 40 || out.size() > 160) return;
        if (n.isPassword()) return;
        if (n.isEditable()) {                                   // never read what is typed; only keep the box's hint
            if (n.isVisibleToUser()) sawBox = true;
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
