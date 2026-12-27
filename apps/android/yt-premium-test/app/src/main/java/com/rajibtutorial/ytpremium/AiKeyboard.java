package com.rajibtutorial.ytpremium;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Keyboard with AI buttons. Text goes to the AI only when an AI button is tapped; nothing is sent to the chat by itself. */
public class AiKeyboard extends InputMethodService {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ChatGptWeb ai;
    private FrameLayout rootView;
    private LinearLayout keys;
    private TextView status;
    private boolean shift, caps, symbols, symbols2, emoji, bangla, busy;
    private boolean autoShift;                 // shift was turned on by auto capital, not by the person
    private final StringBuilder word = new StringBuilder();   // roman letters of the Bangla word being typed
    private long lastShift, lastSpace;
    private boolean clips;                    // clipboard panel open
    private LinearLayout sug;
    private ClipboardManager.OnPrimaryClipChangedListener clipWatch;
    private static final String SEP = "\u0001";
    private static final String SEED = "the to and you that is for it of in on are with this have be not but what all can will just ok okay yes no please thank thanks hello good morning night how where when why today tomorrow bhai about after again also always another any app because been before being best better call can't come could day did does doing done don't down even every find first friend from get give going great happy has help here him home hope how's i'm just keep know last later let like little long look love made make many maybe message money more much must need never new next nice not now number off one only other our out over people phone please problem really right said same see send should some someone something sorry still such sure take talk tell than their them then there these they thing think this those time tonight try until use very video wait want was way week well went were while who with work would year your ami tumi apni kemon achi ache bhalo kothay korbo hobe jabo asbo ekhon pore "
        + "আমি তুমি আপনি ভাই কেমন আছি আছেন ভালো কোথায় করবো হবে যাবো আসবো এখন পরে ধন্যবাদ ঠিক আচ্ছা না হ্যাঁ আজ কাল আমার তোমার আপনার";
    private LinearLayout imgBar;                 // the chip in the top bar: a copied screenshot, image or text
    private TextView imgNote;
    private String clipText, dismissed;          // text waiting in the chip; image the person already used or closed
    private LinearLayout sugRow;                 // suggestions plus the arrow that brings the tools back
    private boolean toolsOpen;                   // grid button: show the tools instead of suggestions / chip
    private final Runnable expireText = () -> { if (clipText != null) hideImage(); };
    private android.widget.ImageView imgThumb;
    private android.net.Uri imgUri;
    private String imgType;
    private TextView pvText;                     // magnified key preview, drawn inside the keyboard window
    private FrameLayout rootV, barBox;           // barBox = the ONE bar above the keys
    private LinearLayout tools, tones;           // tools = AI/Gboard buttons, tones = reply type chips
    private View fbRow;                                      // shown only inside Facebook
    private static final String[][] FB_TONES = {
            {"😊 Friendly", "friendly and easy, like a regular follower of this page"},
            {"👔 Formal", "polite and formal: shuddho language and respectful forms (apni), still short and natural, never like an official letter"},
            {"😎 Informal", "very casual everyday spoken language, short and relaxed"},
            {"🤝 Friend", "as if the person who posted is my close friend: playful, informal forms (tumi or tui, following the post), a little teasing is fine when the post is not sad or serious"},
            {"🏠 Relative", "as if the person who posted is a relative of mine: warm, caring and respectful, without naming any relationship or inventing family details"}};
    private String fbText = "", fbShot;
    private TextView fbGo;
    private boolean fbChat;                                  // the button is in a messaging app, not on Facebook posts

    private String fbLabel() {
        int k = getSharedPreferences("ytp_reply", MODE_PRIVATE).getInt("fb_tone", 0) % FB_TONES.length;
        return (fbChat ? "💬  মেসেজ পড়ে reply লেখো · " : "f  কমেন্ট লেখো · ") + FB_TONES[k][0];
    }
    private android.widget.HorizontalScrollView toolsBox;   // the tools row scrolls sideways, like Gboard's toolbar
    private java.util.List<String> variants;          // the three replies on offer
    private String varTyped, lastBox = "";
    private boolean varPart;
    private int varField;
    private String varShown;                 // the reply of the three that is in the box now
    private long ownEdit, busySince;
    private volatile int aiGen;                // bumps when an AI request is given up, so a late answer is ignored
    private boolean warm;
    private LinearLayout varRow;
    private TextView bossBtn, deepBtn;
    private String lastAi, lastOrig;             // last AI text put in the box and what it replaced (for undo)
    private int emojiCat;                        // emoji panel tab: 0 recent, 1.. categories
    private boolean toneOpen;
    private final Runnable clearStatus = () -> { if (status != null) status.setText(""); };
    private android.database.ContentObserver shots;
    private int field;                       // changes when the person moves to another text box
    private Key micKey;                      // mic button, shows BN / EN in its corner
    private Boolean voiceBn;                 // null = voice follows the keyboard language; long-press the mic to pick one
    private TextView spaceKey;               // the space bar, so the language swap can slide its label

    private FrameLayout extra;                 // above the bar: AI mode or the post reader
    private AiPanel aiPanel;
    private TextView aiModeBtn, postBtn;

    /** in AI mode every key goes into the highlighted AI page instead of the app */
    @Override
    public InputConnection getCurrentInputConnection() {
        if (aiPanel != null) return aiPanel.input();
        if (filesPanel != null) return filesPanel.input();
        InputConnection c = super.getCurrentInputConnection();
        EditorInfo e = getCurrentInputEditorInfo();
        // in this app's own pages every read from the page would freeze the keyboard: see OwnAppConnection
        if (c == null || e == null || !getPackageName().equals(e.packageName)) return c;
        if (own == null || own.base != c) own = new OwnAppConnection(c);
        return own;
    }

    private OwnAppConnection own;

    private void openExtra(View v, float share) {
        extra.removeAllViews();
        extra.addView(v, new FrameLayout.LayoutParams(-1, -1));
        extra.getLayoutParams().height = (int) (getResources().getDisplayMetrics().heightPixels * share);
        extra.setVisibility(View.VISIBLE);
        extra.requestLayout();
    }

    private AiFiles filesPanel;

    /** the one full-screen native chat for all AIs: whichever AI is chosen in the settings answers there */
    private void openChatPage() {
        if (secret()) { status.setText("Password box e AI bondho"); return; }
        closeExtra();
        finishWord();
        startActivity(new android.content.Intent(this, AiChatActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** the native AI chat with its pictures, files and code, inside the keyboard */
    private void toggleFiles() {
        if (filesPanel != null) { closeExtra(); return; }
        if (secret()) { status.setText("Password box e AI bondho"); return; }
        closeExtra();
        finishWord();
        filesPanel = new AiFiles(this, ai, new AiFiles.Host() {
            @Override public void toChat(String text) { closeExtra(); commit(text); }
            @Override public void sendFile(android.net.Uri file, String mime) { closeExtra(); pasteImage(file, mime); }
            @Override public void beforeSend() { finishWord(); }
            @Override public void note(String text) { status.setText(text); }
            @Override public void close() { closeExtra(); }
        });
        openExtra(filesPanel, 0.45f);
        toolsOpen = false;
        refreshBar();
    }

    private void closeExtra() {
        if (filesPanel != null) { finishWord(); filesPanel.release(); filesPanel = null; }
        if (aiPanel != null) {
            finishWord();
            aiPanel.release();
            aiPanel = null;
        }
        if (extra != null) { extra.removeAllViews(); extra.setVisibility(View.GONE); }
    }

    private void toggleAiMode() {
        if (aiPanel != null) { closeExtra(); return; }
        if (secret()) { status.setText("Password box e AI bondho"); return; }
        closeExtra();
        finishWord();
        AiPanel p = new AiPanel(this, new AiPanel.Host() {
            @Override public void beforeSwitch() { finishWord(); }
            @Override public void toChat(String text) {
                InputConnection c = AiKeyboard.super.getCurrentInputConnection();
                if (c != null) { c.commitText(text, 1); ownEdit = System.currentTimeMillis(); }
                closeExtra();
            }
            @Override public void close() { closeExtra(); }
            @Override public void note(String text) { status.setText(text); }
        });
        openExtra(p, 0.42f);
        aiPanel = p;
        toolsOpen = false;
        refreshBar();
    }

    /** read the post while writing a comment or reply */
    private void togglePost() {
        boolean wasPost = extra.getVisibility() == View.VISIBLE && aiPanel == null && filesPanel == null;
        closeExtra();
        if (wasPost) return;
        if (!ChatReader.enabled()) {
            status.setText("Accessibility e “Chat reader” on koro");
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        ChatReader.refresh();
        String before = ChatReader.post(), now = ChatReader.chat();
        String all = (before.isEmpty() ? "" : "📌 কমেন্ট খোলার আগের স্ক্রিন\n\n" + before + "\n\n")
                + (now.isEmpty() ? "" : "💬 এখন স্ক্রিনে\n\n" + now);
        if (all.isEmpty()) { status.setText("Kichu porte parini"); return; }
        TextView t = new TextView(this);
        t.setText(all);
        t.setTextColor(0xFFE3E3E3);
        t.setTextSize(15);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        android.widget.ScrollView s = new android.widget.ScrollView(this);
        s.addView(t);
        openExtra(s, 0.3f);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        clipWatch = this::saveClip;
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).addPrimaryClipChangedListener(clipWatch);
        watchShots();
    }

    private boolean mediaOk() {
        return android.os.Build.VERSION.SDK_INT < 23 || checkSelfPermission(android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : android.Manifest.permission.READ_EXTERNAL_STORAGE)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** a new screenshot is copied to the clipboard by itself, so it can be pasted straight into a chat */
    private void watchShots() {
        if (shots != null || !mediaOk()) return;
        shots = new android.database.ContentObserver(ui) {
            @Override public void onChange(boolean self) { newShot(); }
        };
        getContentResolver().registerContentObserver(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, shots);
    }

    private void newShot() {
        if (!mediaOk()) return;
        try (android.database.Cursor q = getContentResolver().query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{android.provider.MediaStore.Images.Media._ID, android.provider.MediaStore.Images.Media.DISPLAY_NAME,
                        android.provider.MediaStore.Images.Media.DATA, android.provider.MediaStore.Images.Media.DATE_ADDED},
                null, null, "date_added DESC")) {
            if (q == null || !q.moveToFirst()) return;
            String name = (q.getString(1) + " " + q.getString(2)).toLowerCase(java.util.Locale.ROOT);
            boolean fresh = System.currentTimeMillis() / 1000 - q.getLong(3) < 20;
            if (!fresh || !name.contains("screenshot")) return;
            android.net.Uri u = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, q.getLong(0));
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newUri(getContentResolver(), "screenshot", u));
        } catch (Exception ignored) { }
    }

    private java.io.File clipDir() { return new java.io.File(getFilesDir(), "clip_images"); }

    /** newest first */
    private java.io.File[] clipImages() {
        java.io.File[] f = clipDir().listFiles((d, n) -> !n.endsWith(".tmp"));
        if (f == null) return new java.io.File[0];
        java.util.Arrays.sort(f, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return f;
    }

    /** keeps the last 10 copied pictures on this phone; the same picture is stored once */
    private synchronized void keepImage(android.net.Uri u, String type) {
        clipDir().mkdirs();
        java.io.File tmp = new java.io.File(clipDir(), "new.tmp");
        try (java.io.InputStream in = getContentResolver().openInputStream(u); java.io.OutputStream out = new java.io.FileOutputStream(tmp)) {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("MD5");
            byte[] b = new byte[8192];
            int n, total = 0;
            while ((n = in.read(b)) > 0) {
                if ((total += n) > 8 * 1024 * 1024) throw new java.io.IOException("too big");
                out.write(b, 0, n);
                md.update(b, 0, n);
            }
            String ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(type);
            java.io.File f = new java.io.File(clipDir(), new java.math.BigInteger(1, md.digest()).toString(16) + "." + (ext == null ? "jpg" : ext));
            if (tmp.renameTo(f)) f.setLastModified(System.currentTimeMillis());
        } catch (Exception e) { tmp.delete(); return; }
        java.io.File[] all = clipImages();
        for (int i = 10; i < all.length; i++) all[i].delete();
    }

    private void drawImageClips(LinearLayout list) {
        java.io.File[] files = clipImages();
        if (files.length == 0) return;
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        LinearLayout strip = new LinearLayout(this);
        hs.addView(strip);
        for (final java.io.File f : files) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
            o.inSampleSize = 1;
            while (Math.min(o.outWidth, o.outHeight) / o.inSampleSize > 200) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
            if (bm == null) continue;
            android.widget.ImageView v = new android.widget.ImageView(this);
            v.setImageBitmap(bm);
            v.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            v.setOnClickListener(x -> {
                String n = f.getName();
                String type = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(n.substring(n.lastIndexOf('.') + 1));
                clips = false;
                draw();
                pasteImage(android.net.Uri.fromFile(f), type == null ? "image/jpeg" : type);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72));
            lp.setMargins(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
            strip.addView(v, lp);
        }
        list.addView(hs);
    }

    private void showImage(final android.net.Uri u, final String type) {
        if (!secret()) new Thread(() -> keepImage(u, type)).start();
        if (imgBar == null || u.toString().equals(dismissed)) return;
        clipText = null;
        imgUri = u;
        imgType = type;
        new Thread(() -> {
            android.graphics.Bitmap bm = null;
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inSampleSize = 4;
                bm = android.graphics.BitmapFactory.decodeStream(in, null, o);
            } catch (Exception ignored) { }
            final android.graphics.Bitmap b = bm;
            ui.post(() -> {
                if (b == null || u != imgUri) return;
                imgThumb.setImageBitmap(b);
                imgThumb.setVisibility(View.VISIBLE);
                imgNote.setText(u.toString().toLowerCase(java.util.Locale.ROOT).contains("media") ? "স্ক্রিনশট" : "ছবি");
                refreshBar();
            });
        }).start();
    }

    private void hideImage() {
        imgUri = null;
        clipText = null;
        refreshBar();
    }

    /** freshly copied text waits in the middle of the top bar for one minute; a tap pastes it */
    private void showText(String t) {
        if (imgBar == null) return;
        imgUri = null;
        clipText = t;
        imgThumb.setVisibility(View.GONE);
        imgNote.setText(t.replace('\n', ' '));
        ui.removeCallbacks(expireText);
        ui.postDelayed(expireText, 60000);
        refreshBar();
    }

    /** the chip was used, closed, or the person started typing */
    private void dropChip() {
        if (imgUri != null) dismissed = imgUri.toString();
        hideImage();
    }

    /** show the preview only when the copy is an image and was made in the last 2 minutes */
    private void checkImageClip() {
        try {
            ClipData d = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
            if (d == null || d.getItemCount() == 0) { hideImage(); return; }
            android.net.Uri u = d.getItemAt(0).getUri();
            String type = u == null ? null : getContentResolver().getType(u);
            if (type != null && type.startsWith("image/")) { if (!u.equals(imgUri)) showImage(u, type); }
            else if (imgUri != null) hideImage();
        } catch (Exception e) { hideImage(); }
    }

    /** magnified letter above the finger, like Gboard. Drawn inside the keyboard window so it is always visible. */
    private void preview(View v, boolean on) {
        try {
            if (pvText == null) return;
            if (!on || v == null) { pvText.setVisibility(View.GONE); return; }
            String t = ((TextView) v).getText().toString();
            if (t.length() != 1 || rootV == null) return;
            int[] a = new int[2], b = new int[2];
            v.getLocationInWindow(a);
            rootV.getLocationInWindow(b);
            int w = v.getWidth();
            int top = a[1] - b[1];
            int h = Math.min(Ui.dp(this, 42), top - Ui.dp(this, 2));
            if (h < Ui.dp(this, 36)) return;
            int x = Math.max(0, Math.min(a[0] - b[0] + v.getWidth() / 2 - w / 2, rootV.getWidth() - w));
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h);
            p.leftMargin = x;
            p.topMargin = top - h - Ui.dp(this, 2);
            pvText.setLayoutParams(p);
            pvText.setText(t);
            pvText.setVisibility(View.VISIBLE);
            pvText.bringToFront();
        } catch (Exception ignored) { }
    }

    private SharedPreferences store() { return getSharedPreferences("ytp_kb", MODE_PRIVATE); }

    private java.util.List<String> history() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String x : store().getString("clips", "").split(SEP)) if (!x.isEmpty()) out.add(x);
        return out;
    }

    private java.util.List<String> pinned() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String x : store().getString("pins", "").split(SEP)) if (!x.isEmpty()) out.add(x);
        return out;
    }

    /** newest first, 10 items, kept only on this phone; text marked sensitive (passwords) is skipped */
    private void saveClip() {
        ClipboardManager m = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData d = m.getPrimaryClip();
        if (d == null || d.getItemCount() == 0) return;
        CharSequence first = d.getItemAt(0).getUri() == null ? d.getItemAt(0).getText() : null;
        boolean token = first != null && first.toString().trim().matches("(gh[pousr]_|github_pat_)[A-Za-z0-9_]{20,}");
        if (secret() && !token) return;
        android.net.Uri iu = d.getItemAt(0).getUri();
        String it = iu == null ? null : getContentResolver().getType(iu);
        if (it != null && it.startsWith("image/")) { showImage(iu, it); return; }       // an image, not text: preview it
        hideImage();
        android.os.PersistableBundle ex = d.getDescription() == null ? null : d.getDescription().getExtras();
        if (!token && ex != null && ex.getBoolean("android.content.extra.IS_SENSITIVE")) return;
        CharSequence t = d.getItemAt(0).coerceToText(this);
        if (t == null || t.toString().trim().isEmpty() || t.length() > 2000) return;
        java.util.List<String> h = history();
        h.remove(t.toString());
        h.add(0, t.toString());
        store().edit().putString("clips", android.text.TextUtils.join(SEP, h.subList(0, Math.min(10, h.size())))).apply();
        showText(t.toString());
        if (token && imgBar != null) imgNote.setText("GitHub token ••••" + t.toString().trim().substring(t.toString().trim().length() - 4));
    }

    private void drawClips() {
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        drawImageClips(list);
        final java.util.List<String> pins = pinned();
        java.util.List<String> h = new java.util.ArrayList<>(pins);
        for (String x : history()) if (!pins.contains(x)) h.add(x);
        if (h.isEmpty() && clipImages().length == 0) key(row(list), "Ekhono kichu copy koroni", 1f, v -> { });
        for (final String c : h) {
            LinearLayout line = row(list);
            TextView t = key(line, c.replace('\n', ' '), 6f, v -> commit(c));
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
            final boolean on = pins.contains(c);
            TextView pin = key(line, on ? "📌" : "📍", 1f, v -> {
                java.util.List<String> now = pinned();
                if (!now.remove(c)) now.add(0, c);
                v.animate().rotationBy(360).scaleX(1.4f).scaleY(1.4f).setDuration(250).withEndAction(() -> draw()).start();
                store().edit().putString("pins", android.text.TextUtils.join(SEP, now)).apply();
            });
            if (on) pin.setBackground(face(0xFF5B3FD6, 7));
        }
        keys.addView(scroll, new LinearLayout.LayoutParams(-1, Ui.dp(this, 150)));
        LinearLayout r = row(keys);
        key(r, "ABC", 1f, v -> { clips = false; draw(); });
        key(r, "🗑 Muche dao", 1.4f, v -> { store().edit().remove("clips").apply(); for (java.io.File f : clipImages()) f.delete(); draw(); });
        if (!mediaOk()) key(r, "📸 Screenshot auto-copy", 1.8f, v -> startActivity(new android.content.Intent(this, MicPermActivity.class).putExtra("media", true).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)));
    }

    // ── word suggestions: a small built-in list plus the words you type (stored only on this phone) ──
    private boolean canLearn() {
        EditorInfo e = getCurrentInputEditorInfo();
        return !secret() && e != null && (e.imeOptions & 0x1000000) == 0;     // IME_FLAG_NO_PERSONALIZED_LEARNING
    }

    private String lastWord() {
        InputConnection c = getCurrentInputConnection();
        CharSequence b = c == null ? null : c.getTextBeforeCursor(40, 0);
        if (b == null) return "";
        int i = b.length();
        while (i > 0 && (Character.isLetter(b.charAt(i - 1)) || (b.charAt(i - 1) >= 0x0980 && b.charAt(i - 1) <= 0x09FF))) i--;
        return b.subSequence(i, b.length()).toString();
    }

    private void learn(String w) {
        if (w.length() < 2 || !canLearn()) return;
        SharedPreferences w0 = getSharedPreferences("ytp_kb_words", MODE_PRIVATE);
        String k = w.toLowerCase(java.util.Locale.ROOT);
        w0.edit().putInt(k, w0.getInt(k, 0) + 1).apply();
    }

    // ── next-word suggestions (Gboard style): after a word + space, offer what usually comes next ──
    private static final java.util.Map<String, String> NEXT = new java.util.HashMap<>();
    static {
        String[] t = {
            "hi:how,there,everyone", "hello:how,there,everyone", "hey:how,there,man", "how:are,is,to", "how are:you,things,u",
            "are:you,we,they", "are you:ok,sure,there", "is:it,this,there", "was:it,a,the", "what:is,are,do", "what is:the,your,this",
            "where:are,is,do", "when:will,is,are", "why:are,is,did", "who:is,are,was", "i:am,will,have", "i am:a,not,going",
            "you:are,can,have", "you are:a,the,so", "we:are,can,will", "they:are,have,will", "it:is,was,will", "this:is,was,will",
            "that:is,was,you", "the:best,same,first", "a:lot,few,good", "to:be,the,do", "can:you,i,we", "can you:please,help,tell",
            "will:you,be,not", "would:you,be,like", "do:you,not,we", "do you:know,have,want", "did:you,not,we", "have:a,to,been",
            "thank:you,u,god", "thanks:for,a,so", "good:morning,night,evening", "please:help,send,tell", "ok:thanks,then,i",
            "okay:thanks,then,i", "yes:i,we,please", "no:problem,i,thanks", "see:you,the,this", "let:me,us,it", "let me:know,see,check",
            "i will:be,do,try", "i have:a,to,been", "in:the,a,my", "on:the,my,a", "for:the,you,a", "of:the,a,course", "with:you,the,a",
            "and:i,the,then", "but:i,the,it", "if:you,i,we", "my:name,friend,phone", "your:name,phone,account", "just:a,wanted,now",
            "very:much,good,nice", "so:much,good,i", "not:sure,a,the", "need:to,a,your", "want:to,a,you", "going:to,on,home",
            "ami:tumi,ekhon,tomake", "tumi:kemon,ki,kothay", "kemon:acho,achen,achi", "ki:korcho,khobor,holo", "ar:ki,kothay,kono",
            "আমি:তোমাকে,এখন,ভালো", "তুমি:কেমন,কি,কোথায়", "কেমন:আছো,আছেন,আছি", "কি:করছো,খবর,হলো", "ভালো:আছি,লাগছে,থাকো",
            "আপনি:কেমন,কি,কোথায়", "ধন্যবাদ:আপনাকে,তোমাকে,ভাই", "আসসালামু:আলাইকুম", "ওয়ালাইকুম:আসসালাম", "আজ:আমি,কি,আর"
        };
        for (String x : t) { int c = x.lastIndexOf(':'); NEXT.put(x.substring(0, c), x.substring(c + 1)); }
    }
    private static final String[] STARTS = {"I", "The", "What"};
    private static final String[] BN_STARTS = {"আমি", "আপনি", "কি"};
    private static final String[] COMMON = {"the", "and", "to"};
    private static final String[] BN_COMMON = {"আমি", "এবং", "কি"};

    private static boolean wordChar(char c) { return Character.isLetter(c) || (c >= 0x0980 && c <= 0x09FF); }

    /** the word that ends just before the last `skip` characters of the text before the cursor ("" if none) */
    private String wordBefore(int skip) {
        InputConnection c = getCurrentInputConnection();
        CharSequence b = c == null ? null : c.getTextBeforeCursor(80, 0);
        if (b == null) return "";
        int e = b.length() - skip;
        if (e <= 0) return "";
        int i = e;
        while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
        if (i == e) return "";                         // no space between: that is the same word, not a previous one
        int end = i;
        while (i > 0 && wordChar(b.charAt(i - 1))) i--;
        return b.subSequence(i, end).toString();
    }

    private void learnPair(String prev, String w) {
        if (prev.isEmpty() || w.length() < 1 || !canLearn()) return;
        SharedPreferences p0 = getSharedPreferences("ytp_kb_pairs", MODE_PRIVATE);
        String k = prev.toLowerCase(java.util.Locale.ROOT) + SEP + w.toLowerCase(java.util.Locale.ROOT);
        p0.edit().putInt(k, p0.getInt(k, 0) + 1).apply();
    }

    /** suggestions for the empty spot after a finished word (the cursor sits right after a space) */
    private java.util.List<String> nextWords() {
        java.util.List<String> out = new java.util.ArrayList<>();
        InputConnection c = getCurrentInputConnection();
        CharSequence b = c == null ? null : c.getTextBeforeCursor(80, 0);
        if (b == null) return out;
        int i = b.length();
        while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
        if (i == 0) {                                  // empty box: words that usually start a message
            java.util.Collections.addAll(out, bangla ? BN_STARTS : STARTS);
            return out;
        }
        if (i == b.length()) return out;               // no space yet after the punctuation
        char last = b.charAt(i - 1);
        if (last == '.' || last == '?' || last == '!' || last == '\u0964') {      // new sentence
            for (String x : bangla ? BN_STARTS : STARTS) out.add(x);
            return out;
        }
        String prev = wordBefore(0);
        if (prev.isEmpty()) {                          // after a comma, number or emoji
            java.util.Collections.addAll(out, bangla ? BN_COMMON : COMMON);
            return out;
        }
        String lp = prev.toLowerCase(java.util.Locale.ROOT);
        final java.util.Map<String, ?> mine = getSharedPreferences("ytp_kb_pairs", MODE_PRIVATE).getAll();
        final String pre = lp + SEP;
        java.util.List<String> mineList = new java.util.ArrayList<>();
        for (String k : mine.keySet()) if (k.startsWith(pre)) mineList.add(k);
        java.util.Collections.sort(mineList, (a, d) -> (Integer) mine.get(d) - (Integer) mine.get(a));
        for (String k : mineList) { String x = k.substring(pre.length()); if (!out.contains(x)) out.add(x); }
        String two = wordBeforeWord(prev);
        String seed = two.isEmpty() ? null : NEXT.get(two.toLowerCase(java.util.Locale.ROOT) + " " + lp);
        if (seed == null) seed = NEXT.get(lp);
        if (seed != null) for (String x : seed.split(",")) if (!out.contains(x)) out.add(x);
        for (String x : wordChar(prev.charAt(0)) && prev.charAt(0) >= 0x0980 ? BN_COMMON : COMMON)
            if (out.size() < 3 && !out.contains(x)) out.add(x);
        return out;
    }

    /** the word before `w` when `w` is the last word before the cursor (cursor is after a space) */
    private String wordBeforeWord(String w) {
        InputConnection c = getCurrentInputConnection();
        CharSequence b = c == null ? null : c.getTextBeforeCursor(80, 0);
        if (b == null) return "";
        int i = b.length();
        while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
        i -= w.length();
        if (i <= 0) return "";
        int e = i;
        while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
        if (i == e) return "";
        int end = i;
        while (i > 0 && wordChar(b.charAt(i - 1))) i--;
        return b.subSequence(i, end).toString();
    }

    private final Runnable later = this::showSuggestions;

    private void suggest() {
        toolsOpen = false;
        ui.removeCallbacks(later);
        ui.postDelayed(later, 120);
    }

    private void showSuggestions() { showSuggestions0(); refreshBar(); }

    private void showSuggestions0() {
        if (sug == null) return;
        for (int i = 0; i < sug.getChildCount(); i++) sug.getChildAt(i).setVisibility(View.INVISIBLE);
        final String w = word.length() > 0 ? Phonetic.convert(word.toString()) : lastWord();
        if (secret()) return;
        for (int i = 0; i < sug.getChildCount(); i++) ((TextView) sug.getChildAt(i)).setTypeface(null, android.graphics.Typeface.NORMAL);
        InputConnection ic = getCurrentInputConnection();
        if (w.isEmpty() && fixTo != null && ic != null) {                // just corrected: offer the typed word back
            CharSequence b = ic.getTextBeforeCursor(fixTo.length() + 1, 0);
            if (b != null && b.toString().equals(fixTo + " ")) {
                chip(0, fixFrom, false, this::revertFix);
                chip(1, fixTo, true, () -> { fixTo = null; suggest(); });
                return;
            }
        }
        final String fix = w.isEmpty() || symbols ? null : autoFix(w, bangla && (word.length() > 0 || w.charAt(0) >= 0x0980));
        if (fix != null && !fix.equals(w)) {                              // space would change it: show both first
            chip(0, w, false, () -> { keepAsTyped(w); pick(w); });
            chip(1, fix, true, () -> pick(fix));
            if (bangla && word.length() > 0) {
                final String roman = word.toString();
                chip(2, roman, false, () -> pick(roman));
            }
            return;
        }
        if (w.isEmpty()) {                               // finished a word: show what usually comes next
            java.util.List<String> nx = nextWords();
            for (int i = 0; i < Math.min(3, nx.size()); i++) {
                final String shown = nx.get(i);
                TextView t = i < sug.getChildCount() ? (TextView) sug.getChildAt(i) : key(sug, "", 1f, v -> { });
                t.setBackground(null);
                t.setTextSize(18);
                t.setSingleLine(true);
                t.setText(shown);
                t.setVisibility(View.VISIBLE);
                t.setOnClickListener(v -> pick(shown));
            }
            return;
        }
        final String low = w.toLowerCase(java.util.Locale.ROOT);
        final java.util.Map<String, ?> mine = getSharedPreferences("ytp_kb_words", MODE_PRIVATE).getAll();
        java.util.List<String> found = new java.util.ArrayList<>();
        for (String x : mine.keySet()) if (x.startsWith(low) && !x.equals(low)) found.add(x);
        java.util.Collections.sort(found, (a, b) -> (Integer) mine.get(b) - (Integer) mine.get(a));
        for (String x : SEED.split(" ")) if (x.startsWith(low) && !x.equals(low) && !found.contains(x)) found.add(x);
        final boolean composing = bangla && word.length() > 0;
        if (composing) {          // exactly what was typed in English, the Bangla word, then another spelling
            String roman = word.toString();
            String other = Phonetic.convert(roman.replace('o', 'O'));
            found.remove(w);
            found.remove(roman);
            found.remove(other);
            found.add(0, roman);
            String bn = EN2BN.get(roman.toLowerCase(java.util.Locale.ROOT));
            if (bn != null) { found.remove(bn); found.add(1, bn); found.add(2, w); }      // button | বাটন | বুত্তন
            else { found.add(1, w); if (!other.equals(w)) found.add(2, other); }
        } else found.add(0, low);             // the word as typed, then completions
        for (int i = 0; i < Math.min(3, found.size()); i++) {
            String x = found.get(i);
            final String shown = !composing && x.equals(low) ? w : !composing && Character.isUpperCase(w.charAt(0)) ? Character.toUpperCase(x.charAt(0)) + x.substring(1) : x;
            TextView t = i < sug.getChildCount() ? (TextView) sug.getChildAt(i) : key(sug, "", 1f, v -> { });
            t.setBackground(null);
            t.setTextSize(18);
            t.setSingleLine(true);
            t.setText(shown);
            t.setVisibility(View.VISIBLE);
            t.setOnClickListener(v -> pick(shown));
        }
    }

    private void pick(String x) {
        InputConnection c = getCurrentInputConnection();
        if (c == null) return;
        final String roman = bangla && word.length() > 0 && !secret() ? word.toString() : null;
        String prev = wordBefore(word.length() > 0 ? Phonetic.convert(word.toString()).length() : lastWord().length());
        if (word.length() == 0) c.deleteSurroundingText(lastWord().length(), 0);
        c.commitText(x + " ", 1);
        learnPair(prev, x);                       // replaces the Bangla word being composed, if any
        if (roman != null) {                       // next time this typed word + space gives the same choice
            android.content.SharedPreferences pk = getSharedPreferences("ytp_kb_pick", MODE_PRIVATE);
            if (x.equals(Phonetic.convert(roman))) pk.edit().remove(roman).apply();
            else pk.edit().putString(roman, x).apply();
        }
        word.setLength(0);
        learn(x);
        suggest();
    }

    /** hold space: empty the text box; the Undo key brings the text back */
    private void clearAll() {
        ownEdit = System.currentTimeMillis();
        InputConnection c = getCurrentInputConnection();
        if (c == null) return;
        stopVoice();
        finishWord();
        CharSequence before = c.getTextBeforeCursor(100000, 0), sel = c.getSelectedText(0), after = c.getTextAfterCursor(100000, 0);
        String all = (before == null ? "" : before.toString()) + (sel == null ? "" : sel.toString()) + (after == null ? "" : after.toString());
        if (all.isEmpty()) return;
        c.beginBatchEdit();
        c.commitText("", 1);                        // removes a selection
        c.deleteSurroundingText(100000, 100000);
        c.endBatchEdit();
        if (!secret()) { lastAi = ""; lastOrig = all; }
        status.setText("সব মুছে গেছে");
        suggest();
    }

    /** slow drag on the space bar moves the cursor; a quick flick left or right swaps the language */
    private void slide(TextView space) {
        final float[] x = {0, 0};                 // x at the last step, x at touch down
        final long[] down = {0};
        final boolean[] moved = {false};
        space.setOnTouchListener((v, e) -> {
            int act = e.getAction();
            if (act == android.view.MotionEvent.ACTION_DOWN) { x[0] = x[1] = e.getX(); down[0] = e.getEventTime(); moved[0] = false; return false; }
            long age = e.getEventTime() - down[0];
            float dx = e.getX() - x[0];
            int step = Ui.dp(this, 14);
            if (act == android.view.MotionEvent.ACTION_MOVE && (moved[0] || age > 260) && Math.abs(dx) > (moved[0] ? step : Ui.dp(this, 42))) {
                moved[0] = true;
                v.cancelLongPress();
                finishWord();
                sendDownUpKeyEvents(dx > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
                x[0] = e.getX();
                return true;
            }
            if (act == android.view.MotionEvent.ACTION_UP) {
                if (moved[0]) { v.setPressed(false); v.cancelLongPress(); return true; }
                float total = e.getX() - x[1];
                if (age < 260 && Math.abs(total) > Ui.dp(this, 64)) {
                    v.setPressed(false);
                    v.cancelLongPress();
                    swapLang(total > 0 ? 1 : -1);
                    return true;
                }
                return false;
            }
            return moved[0];
        });
    }

    @Override
    public View onCreateInputView() {
        stopTalk();
        closeExtra();
        if (rootView != null) AiChatHost.leaveHome(rootView);
        FrameLayout root = new FrameLayout(this);
        rootView = root;
        LinearLayout board = new LinearLayout(this);
        board.setOrientation(LinearLayout.VERTICAL);
        board.setBackgroundColor(0xFF1F2022);      // opaque: hides the AI page working behind it
        board.setPadding(Ui.dp(this, 3), Ui.dp(this, 4), Ui.dp(this, 3), Ui.dp(this, 8));
        root.addView(board, new FrameLayout.LayoutParams(-1, -2));
        ai = AiChatHost.get(this);                               // the same AI pages as the chat screen: what you ask here shows there
        AiChatHost.setHome(root, Ui.dp(this, 250));

        imgBar = new LinearLayout(this);
        imgBar.setGravity(Gravity.CENTER_VERTICAL);
        imgBar.setVisibility(View.GONE);
        imgBar.setBackground(Ui.round(this, 0xFF38393C, 22));
        imgBar.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 16), 0);
        imgThumb = new android.widget.ImageView(this);
        imgThumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        imgThumb.setBackground(Ui.round(this, 0xFF1F2022, 17));
        imgThumb.setClipToOutline(true);
        imgBar.addView(imgThumb, new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));
        imgNote = new TextView(this);
        imgNote.setTextColor(0xFFE3E3E3);
        imgNote.setTextSize(15);
        imgNote.setSingleLine(true);
        imgNote.setEllipsize(android.text.TextUtils.TruncateAt.END);
        imgNote.setMaxWidth(Ui.dp(this, 170));
        imgNote.setPadding(Ui.dp(this, 10), 0, 0, 0);
        imgBar.addView(imgNote);
        imgBar.setOnClickListener(v -> {
            if (imgUri != null) pasteImage(imgUri, imgType); else if (clipText != null) commit(clipText);
            dropChip();
        });
        imgBar.setOnLongClickListener(v -> { dropChip(); return true; });

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView grid = key(bar, "", 1f, v -> { toolsOpen = !toolsOpen; toneOpen = false; status.setText(""); refreshBar(); });
        ((Key) grid).icon = 2;
        grid.setOnLongClickListener(v -> {                      // hold the four dots: pick a file for the AI
            if (secret()) return true;
            startActivity(new android.content.Intent(this, AttachActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        });
        grid.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 46), -1));
        grid.setBackground(null);
        grid.setTextSize(13);
        grid.setLineSpacing(0, 0.8f);
        TextView chat = key(bar, "💬", 1f, v -> openChatPage());   // always visible, right after the four dots
        chat.setOnLongClickListener(v -> { toggleFiles(); return true; });      // hold: the small chat panel inside the keyboard
        chat.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 42), -1));
        chat.setBackground(null);
        chat.setTextSize(20);
        TextView clip = key(bar, "📋", 1f, v -> { finishWord(); saveClip(); clips = !clips; emoji = false; draw(); });   // always visible, after the chat button
        clip.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 42), -1));
        clip.setBackground(null);
        clip.setTextSize(18);
        barBox = new FrameLayout(this);
        bar.addView(barBox, new LinearLayout.LayoutParams(0, -1, 1f));
        micKey = (Key) key(bar, "", 1f, v -> voice());          // tap: voice typing, hold: the AI site's own voice mode
        micKey.icon = 1;
        micKey.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 50), -1));
        micKey.setBackground(face(0xFF3A3D42, 25));
        micKey.setOnLongClickListener(v -> { if (talking) stopTalk(); else openVoiceMode(); return true; });
        refreshMic();
        tools = new LinearLayout(this);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        TextView reply = key(tools, "✨ Reply", 1.7f, v -> { toneOpen = !toneOpen; refreshBar(); });
        reply.setBackground(face(0xFF3C3D40, 7));
        reply.setTextColor(Color.WHITE);
        reply.setOnLongClickListener(v -> {
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        });
        reply.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 92), -1));
        aiTool("🪄 ঠিক করো", 1, 92);
        aiTool("EN", 2, 52);
        aiTool("অনু", 3, 52);
        aiTool("📝 সারাংশ", 4, 88);
        aiTool("➕ বড়", 5, 70);
        aiTool("➖ ছোট", 6, 70);
        aiTool("😊 ইমোজি", 7, 84);
        aiTool("✍ চালাও", 8, 80);
        aiTool("💡 উত্তর", 9, 80);
        aiTool("🧒 সহজ", 10, 74);
        aiTool("👔 প্রফেশনাল", 11, 104);
        aiTool("অ বাংলা", 12, 80);
        aiTool("📣 গুছাও", 13, 80);
        tool(tools, "🎤 BN/EN", v -> switchVoice());
        tool(tools, "🗣 Voice chat", v -> { if (talking) stopTalk(); else startTalk(); });
        aiTool("🌡 টোন", 14, 70);
        aiTool("🖼 ছবির উত্তর", 16, 100);
        tool(tools, "📎 ফাইল", v -> startActivity(new android.content.Intent(this, AttachActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)));
        TextView undo = tool(tools, "↩ Undo", v -> undoAi());
        undo.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 72), -1));
        TextView set = tool(tools, "⚙", v -> startActivity(new android.content.Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)));
        set.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 46), -1));
        set.setOnClickListener(v -> startActivity(new android.content.Intent(this, ReplySettingsActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)));
        set.setOnLongClickListener(v -> { startActivity(new android.content.Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); return true; });
        bossBtn = tool(tools, "👔 Boss", v -> run(0, "BOSS"));
        deepBtn = tool(tools, "📖 পড়ো", v -> deepRead());
        tools.removeView(bossBtn);
        tools.addView(bossBtn, 2);
        tools.removeView(deepBtn);
        tools.addView(deepBtn, 3);
        aiModeBtn = tool(tools, "🤖 AI", v -> toggleAiMode());
        postBtn = tool(tools, "📄 পোস্ট", v -> togglePost());
        TextView longBtn = tool(tools, "📝 বড় কমেন্ট", v -> run(0, "LONG"));
        tools.removeView(aiModeBtn);
        tools.addView(aiModeBtn, 0);
        tools.removeView(postBtn);
        tools.addView(postBtn, 1);
        tools.removeView(longBtn);
        tools.addView(longBtn, 2);
        TextView fightBtn = tool(tools, "🔥 ঝগড়া", v -> run(0, "FIGHT"));
        tools.removeView(fightBtn);
        tools.addView(fightBtn, 1);
        applySwitches();
        for (int i = 0; i < tools.getChildCount(); i++) {       // small, close together, no background
            TextView t = (TextView) tools.getChildAt(i);
            t.setBackground(null);
            t.setTextColor(Color.WHITE);
            t.setSingleLine(true);
            t.setTextSize(t == clip || t == set ? 18 : 14);
            t.setMinWidth(Ui.dp(this, 40));
            t.setPadding(Ui.dp(this, 7), 0, Ui.dp(this, 7), 0);
            t.setLayoutParams(new LinearLayout.LayoutParams(-2, -1));
        }
        refreshMyButtons();
        toolsBox = new android.widget.HorizontalScrollView(this);
        toolsBox.setHorizontalScrollBarEnabled(false);
        toolsBox.setOverScrollMode(View.OVER_SCROLL_NEVER);
        toolsBox.addView(tools, new FrameLayout.LayoutParams(-2, -1));
        barBox.addView(toolsBox, new FrameLayout.LayoutParams(-1, -1));
        sugRow = new LinearLayout(this);
        sug = new LinearLayout(this);
        android.graphics.drawable.GradientDrawable line = new android.graphics.drawable.GradientDrawable();
        line.setColor(0xFF55575B);
        line.setSize(Ui.dp(this, 1), 1);
        sug.setDividerDrawable(line);
        sug.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        sug.setDividerPadding(Ui.dp(this, 10));
        sugRow.addView(sug, new LinearLayout.LayoutParams(0, -1, 1f));
        barBox.addView(sugRow, new FrameLayout.LayoutParams(-1, -1));
        varRow = new LinearLayout(this);
        varRow.setGravity(Gravity.CENTER_VERTICAL);
        varRow.setVisibility(View.GONE);
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView t = key(varRow, "", 1f, v -> useVariant(k));
            t.setBackground(face(0xFF3C3D40, 7));
            t.setTextColor(Color.WHITE);
            t.setTextSize(11.5f);
            t.setSingleLine(false);
            t.setMaxLines(2);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            lp.setMargins(Ui.dp(this, 2), Ui.dp(this, 3), Ui.dp(this, 2), Ui.dp(this, 3));
            t.setLayoutParams(lp);
        }
        TextView closeVar = tool(varRow, "✕", v -> { variants = null; refreshBar(); });
        closeVar.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 34), -1));
        barBox.addView(varRow, new FrameLayout.LayoutParams(-1, -1));
        barBox.addView(imgBar, new FrameLayout.LayoutParams(-2, Ui.dp(this, 42), Gravity.CENTER));
        tones = new LinearLayout(this);
        tones.setGravity(Gravity.CENTER_VERTICAL);
        tones.setVisibility(View.GONE);
        tool(tones, "✕", v -> { toneOpen = false; refreshBar(); }).setLayoutParams(new LinearLayout.LayoutParams(0, -1, 0.7f));
        final String[][] kinds = {{"ফর্মাল", "formal, polite and respectful"}, {"ইনফর্মাল", "informal and casual, like talking to a friend"},
                {"জোকস", "funny, with a light joke"}, {"ছোট", "very short, one line"}, {"বন্ধুসুলভ", "warm and friendly"}};
        for (final String[] kd : kinds) {
            TextView ch = key(tones, kd[0], 1.3f, v -> { toneOpen = false; refreshBar(); run(0, kd[1]); });
            ch.setBackground(null);
            ch.setTextColor(Color.WHITE);
            ch.setTextSize(13);
        }
        barBox.addView(tones, new FrameLayout.LayoutParams(-1, -1));
        status = new TextView(this);
        status.setTextColor(0xFFE3E3E3);
        status.setBackground(Ui.round(this, 0xFF38393C, 22));
        status.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        status.setTextSize(13);
        status.setGravity(Gravity.CENTER);
        status.setSingleLine(true);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setVisibility(View.GONE);
        status.setOnClickListener(v -> status.setText(""));
        status.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence x, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                ui.removeCallbacks(clearStatus);
                if (e.length() > 0 && !busy && stt == null) ui.postDelayed(clearStatus, 2800);
                refreshBar();
            }
        });
        barBox.addView(status, new FrameLayout.LayoutParams(-2, Ui.dp(this, 42), Gravity.CENTER));
        extra = new FrameLayout(this);
        extra.setVisibility(View.GONE);
        board.addView(extra, new LinearLayout.LayoutParams(-1, 0));
        LinearLayout fb = new LinearLayout(this);
        fb.setOrientation(LinearLayout.VERTICAL);
        final android.content.SharedPreferences fp = getSharedPreferences("ytp_reply", MODE_PRIVATE);
        final TextView go = new TextView(this);
        final android.widget.HorizontalScrollView picks = new android.widget.HorizontalScrollView(this);
        LinearLayout row = new LinearLayout(this);
        picks.addView(row);
        picks.setVisibility(View.GONE);
        fbGo = go;
        go.setText(fbLabel());
        go.setTextColor(Color.WHITE);
        go.setTextSize(14);
        go.setTypeface(null, android.graphics.Typeface.BOLD);
        go.setGravity(android.view.Gravity.CENTER);
        go.setBackground(face(0xFF1877F2, 9));
        go.setOnClickListener(v -> { picks.setVisibility(View.GONE); fbComment(); });
        go.setOnLongClickListener(v -> { picks.setVisibility(picks.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE); return true; });
        for (int i = 0; i < FB_TONES.length; i++) {
            final int k = i;
            TextView t = new TextView(this);
            t.setText(FB_TONES[i][0]);
            t.setTextColor(Color.WHITE);
            t.setTextSize(14);
            t.setGravity(android.view.Gravity.CENTER);
            t.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
            t.setBackground(face(0xFF3C3D40, 9));
            t.setOnClickListener(v -> {                      // choosing a tone writes the comment right away
                fp.edit().putInt("fb_tone", k).apply();
                go.setText(fbLabel());
                picks.setVisibility(View.GONE);
                fbComment();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, Ui.dp(this, 36));
            p.rightMargin = Ui.dp(this, 5);
            row.addView(t, p);
        }
        fb.addView(go, new LinearLayout.LayoutParams(-1, Ui.dp(this, 40)));
        LinearLayout.LayoutParams pickLp = new LinearLayout.LayoutParams(-1, -2);
        pickLp.topMargin = Ui.dp(this, 4);
        fb.addView(picks, pickLp);
        fb.setVisibility(View.GONE);
        fbRow = fb;
        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(-1, -2);
        fbLp.setMargins(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), 0);
        board.addView(fb, fbLp);
        board.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 48)));
        keys = new LinearLayout(this);
        keys.setOrientation(LinearLayout.VERTICAL);
        board.addView(keys, new LinearLayout.LayoutParams(-1, -2));
        draw();
        rootV = root;
        pvText = new TextView(this);
        pvText.setTextColor(Color.WHITE);
        pvText.setTextSize(22);
        pvText.setGravity(Gravity.CENTER);
        pvText.setBackground(Ui.round(this, 0xFF55575B, 8));
        pvText.setElevation(Ui.dp(this, 8));
        pvText.setVisibility(View.GONE);
        root.addView(pvText, new FrameLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 70)));
        refreshBar();
        return root;
    }

    /** ONE bar: reply types while choosing, a message while the AI works, word suggestions while typing, otherwise the buttons */
    private void refreshBar() {
        if (barBox == null || status == null || sugRow == null || toolsBox == null) return;
        boolean msg = status.getText().length() > 0;
        boolean chip = (imgUri != null && imgThumb.getDrawable() != null) || clipText != null;
        // tool buttons show in an empty box or after the 4-dot button; while there is text the bar belongs to suggestions
        View show = toneOpen ? tones : variants != null ? varRow : msg ? status : toolsOpen ? toolsBox : chip ? imgBar : boxEmpty() ? toolsBox : sugRow;
        for (View v : new View[]{tones, status, toolsBox, sugRow, imgBar, varRow}) v.setVisibility(v == show ? View.VISIBLE : View.GONE);
    }

    private boolean boxEmpty() {
        if (word.length() > 0) return false;
        InputConnection c = getCurrentInputConnection();
        if (c == null) return true;
        // some apps keep an invisible character or their hint ("Ask ...") inside an empty box
        CharSequence before = c.getTextBeforeCursor(200, 0), after = c.getTextAfterCursor(200, 0);
        String all = ((before == null ? "" : before.toString()) + (after == null ? "" : after.toString()))
                .replaceAll("[\\s\\u200B-\\u200F\\u2060\\uFEFF\\uFFFC]", "");
        if (all.isEmpty()) return true;
        EditorInfo e = getCurrentInputEditorInfo();
        return e != null && e.hintText != null && (before == null || before.length() == 0)
                && all.equals(e.hintText.toString().replaceAll("\\s", ""));
    }

    /** one press: the keyboard steps aside, the post is read and pictured, then three comments are written */
    private void fbComment() {
        if (busy && System.currentTimeMillis() - busySince < 160000) return;
        if (!ChatReader.enabled()) { status.setText("✨ chepe dhore Chat-read on koro, tarpor abar chapo"); refreshBar(); return; }
        final int at = field;
        final boolean shoot = android.os.Build.VERSION.SDK_INT >= 30;
        if (shoot) requestHideSelf(0);                        // so the picture shows the post, not the keyboard
        ui.postDelayed(() -> ChatReader.readPost(fbChat, (text, shot) -> {
            if (shoot) requestShowSelf(0);
            ui.postDelayed(() -> {
                if (at != field) return;
                fbText = text;
                fbShot = shot;
                run(17, null);
            }, 500);
        }), shoot ? 600 : 0);
    }

    /** the person's own buttons, one per settings line: name = instruction */
    private void refreshMyButtons() {
        if (tools == null) return;
        for (int i = tools.getChildCount() - 1; i >= 0; i--) if ("mine".equals(tools.getChildAt(i).getTag())) tools.removeViewAt(i);
        int at = 0;
        for (String line : getSharedPreferences("ytp_reply", MODE_PRIVATE).getString("my_buttons", "").split("\n")) {
            int eq = line.indexOf('=');
            if (eq < 1 || at >= 6) continue;
            String name = line.substring(0, eq).trim();
            final String task = line.substring(eq + 1).trim();
            if (name.isEmpty() || task.isEmpty()) continue;
            TextView t = tool(tools, "⭐ " + name, v -> run(15, task));
            t.setTag("mine");
            t.setTextColor(Color.WHITE);
            t.setTextSize(14);
            t.setSingleLine(true);
            t.setPadding(Ui.dp(this, 7), 0, Ui.dp(this, 7), 0);
            tools.removeView(t);
            tools.addView(t, at++, new LinearLayout.LayoutParams(-2, -1));
        }
    }

    /** the copied picture as a base64 JPEG no larger than about 1600px, or null */
    private String clipImage() {
        try {
            ClipData d = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
            android.net.Uri u = d == null || d.getItemCount() == 0 ? null : d.getItemAt(0).getUri();
            String type = u == null ? null : getContentResolver().getType(u);
            if (type == null || !type.startsWith("image/")) return null;
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) { android.graphics.BitmapFactory.decodeStream(in, null, o); }
            o.inSampleSize = 1;
            while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 1600) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeStream(in, null, o);
                if (bm == null) return null;
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out);
                return android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP);
            }
        } catch (Exception e) { return null; }
    }

    /** an AI key in the scrolling tools row */
    private void aiTool(String label, final int act, int widthDp) {
        TextView t = key(tools, label, 1f, v -> run(act, null));
        t.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, widthDp), -1));
        t.setBackground(face(0xFF3C3D40, 7));
        t.setTextColor(Color.WHITE);
        t.setTextSize(13);
        t.setSingleLine(true);
    }

    /** put back the text the last AI action replaced */
    private void undoAi() {
        ownEdit = System.currentTimeMillis();
        InputConnection c = getCurrentInputConnection();
        if (c == null || lastAi == null) { status.setText("Undo korar kichu nei"); return; }
        CharSequence b = c.getTextBeforeCursor(lastAi.length(), 0);
        if (b == null || !b.toString().equals(lastAi)) { status.setText("Text bodle geche, undo hobe na"); return; }
        c.deleteSurroundingText(lastAi.length(), 0);
        if (lastOrig != null && !lastOrig.isEmpty()) c.commitText(lastOrig, 1);
        lastAi = null;
        status.setText("Undo hoyeche");
    }

    /** the instruction for the extra AI keys */
    private static String aiTask(int act) {
        switch (act) {
            case 4: return "Summarize my message in a few short lines, in the same language and script.";
            case 5: return "Rewrite my message longer and more detailed, keeping its meaning, language and script.";
            case 6: return "Rewrite my message much shorter, keeping its meaning, language and script.";
            case 7: return "Rewrite my message with fitting emojis added, keeping the same words, language and script.";
            case 8: return "Continue writing my message from where it stops. Give ONLY the new part that comes next, in the same language and script.";
            case 9: return "My message is a question or a task. Answer it briefly and clearly, in the same language and script.";
            case 10: return "Explain my message in very simple words anyone can understand, in the same language and script.";
            case 12: return "My message is Banglish or mixed text. Rewrite it in correct, natural Bangla script, keeping the meaning.";
            case 13: return "My message came from voice typing. Remove filler and repeated words, fix punctuation and mistakes, and make it a clear message, keeping its meaning, language and script.";
            case 14: return "Check the tone of my message. If it is polite enough to send, answer only OK. If it sounds angry or rude, answer only with a softer version in the same language and script.";
            default: return "Rewrite my message in a professional, polished tone, keeping its meaning, language and script.";
        }
    }

    /** flat grey icon button, like the top row of Gboard */
    private TextView tool(LinearLayout r, String label, View.OnClickListener l) {
        TextView t = key(r, label, 1f, l);
        t.setBackground(null);
        t.setTextColor(0xFFC4C7C5);
        t.setTextSize(label.length() > 1 ? 15 : 19);
        return t;
    }

    /** a key; the top letter row also shows its digit small in the corner, like Gboard */
    private static final class Key extends TextView {
        String hint;
        boolean middle;                  // hint centred above the label
        int arrow;                       // shift key icon: 0 none, 1 off (outline), 2 shift (filled), 3 caps lock (filled + bar)
        int icon;                        // drawn icon: 1 microphone, 2 four dots
        boolean active;                  // microphone is listening: icon turns blue
        private final android.graphics.Paint ip = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF ir = new android.graphics.RectF();
        private final android.graphics.Paint ap = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path arrowPath = new android.graphics.Path();
        private final android.graphics.Paint hp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float d;
        Key(android.content.Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            hp.setColor(0xFF9AA0A6);
            hp.setTextSize(10 * d);
        }
        @Override protected void onDraw(android.graphics.Canvas cv) {
            super.onDraw(cv);
            if (arrow > 0) {
                float cx = getWidth() / 2f, t = getHeight() / 2f - (arrow == 3 ? 11 : 9) * d;
                ap.setColor(arrow == 1 ? 0xFFE3E3E3 : 0xFF1F2022);
                ap.setStyle(arrow == 1 ? android.graphics.Paint.Style.STROKE : android.graphics.Paint.Style.FILL_AND_STROKE);
                ap.setStrokeWidth(2f * d);
                ap.setStrokeJoin(android.graphics.Paint.Join.ROUND);
                arrowPath.reset();
                arrowPath.moveTo(cx, t);
                arrowPath.lineTo(cx + 9 * d, t + 9 * d);
                arrowPath.lineTo(cx + 4 * d, t + 9 * d);
                arrowPath.lineTo(cx + 4 * d, t + 17 * d);
                arrowPath.lineTo(cx - 4 * d, t + 17 * d);
                arrowPath.lineTo(cx - 4 * d, t + 9 * d);
                arrowPath.lineTo(cx - 9 * d, t + 9 * d);
                arrowPath.close();
                cv.drawPath(arrowPath, ap);
                if (arrow == 3) cv.drawRect(cx - 4 * d, t + 20 * d, cx + 4 * d, t + 22 * d, ap);
            }
            if (icon > 0) {
                float cx = getWidth() / 2f, cy = getHeight() / 2f;
                ip.setColor(active ? 0xFF8AB4F8 : 0xFFE3E3E3);
                ip.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                if (icon == 1) {                                  // microphone: capsule, holder arc, stem, base
                    cy += 2 * d;
                    ip.setStyle(android.graphics.Paint.Style.FILL);
                    ir.set(cx - 4.5f * d, cy - 11 * d, cx + 4.5f * d, cy + 2 * d);
                    cv.drawRoundRect(ir, 4.5f * d, 4.5f * d, ip);
                    ip.setStyle(android.graphics.Paint.Style.STROKE);
                    ip.setStrokeWidth(2f * d);
                    ir.set(cx - 8 * d, cy - 8 * d, cx + 8 * d, cy + 7 * d);
                    cv.drawArc(ir, 0, 180, false, ip);
                    cv.drawLine(cx, cy + 7 * d, cx, cy + 11 * d, ip);
                    cv.drawLine(cx - 4 * d, cy + 11 * d, cx + 4 * d, cy + 11 * d, ip);
                } else {                                          // four dots
                    ip.setStyle(android.graphics.Paint.Style.FILL);
                    for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
                        cv.drawCircle(cx + (i == 0 ? -5f : 5f) * d, cy + (j == 0 ? -5f : 5f) * d, 3f * d, ip);
                    }
                }
            }
            if (hint != null) cv.drawText(hint, middle ? (getWidth() - hp.measureText(hint)) / 2 : getWidth() - hp.measureText(hint) - 7 * d, (middle ? 18 : 15) * d, hp);
        }
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        parent.addView(r, new LinearLayout.LayoutParams(-1, Ui.dp(this, 43)));      // flatter rows
        return r;
    }

    private TextView key(LinearLayout r, String label, float weight, View.OnClickListener l) {
        TextView t = new Key(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(label.length() > 1 ? 15 : 22);
        t.setGravity(Gravity.CENTER);
        t.setBackground(face(0xFF3C3D40, 7));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, weight);
                r.addView(t, p);
        t.setHapticFeedbackEnabled(true);
        t.setStateListAnimator(pressAnim());
        t.setOnClickListener(v -> { v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); l.onClick(v); });
        return t;
    }

    /** the key shrinks and lights down the moment it is touched, then springs back */
    private android.animation.StateListAnimator pressAnim() {
        android.animation.StateListAnimator a = new android.animation.StateListAnimator();
        a.addState(new int[]{android.R.attr.state_pressed}, scaleTo(0.82f, 0.55f, 40));
        a.addState(new int[0], scaleTo(1f, 1f, 180));
        return a;
    }

    private android.animation.Animator scaleTo(float size, float alpha, long ms) {
        return android.animation.ObjectAnimator.ofPropertyValuesHolder((Object) null,
                android.animation.PropertyValuesHolder.ofFloat("scaleX", size),
                android.animation.PropertyValuesHolder.ofFloat("scaleY", size),
                android.animation.PropertyValuesHolder.ofFloat("alpha", alpha)).setDuration(ms);
    }

    private android.graphics.drawable.Drawable face(int color, int radius) {
        return new android.graphics.drawable.InsetDrawable(Ui.round(this, color, radius), Ui.dp(this, 1), Ui.dp(this, 3), Ui.dp(this, 1), Ui.dp(this, 3));      // wider keys: a thinner gap on the sides
    }

    // 4. fast typing: when the next key goes down before the last one is lifted, type the last one first
    private View held;

    private void flush() {
        View v = held;
        if (v != null && v.isPressed()) { v.performClick(); v.setTag(Boolean.TRUE); }
        held = null;
    }

    private final View.OnTouchListener roll = (v, e) -> {
        int a = e.getAction();
        if (a == android.view.MotionEvent.ACTION_DOWN) { flush(); v.setTag(null); held = v; preview(v, true); }
        else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) ui.postDelayed(() -> preview(v, false), 70);
        return false;
    };

    private void draw() {
        keys.removeAllViews();
        if (clips) { drawClips(); return; }
        if (emoji) { drawEmoji(); return; }
        if (numeric()) { drawPad(); return; }
        String[] rows = !symbols ? new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm"}
                : symbols2 ? new String[]{"~`|•√π÷×¶∆", "£€$¢^°={}\\", "%©®™✓[]<>"}
                : new String[]{"1234567890", "@#৳_&-+()/", "*\"':;!?=%"};
        for (int i = 0; i < 3; i++) {
            LinearLayout r = row(keys);
            if (i == 1 && !symbols) r.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
            if (i == 2 && !symbols) styleShift(key(r, "", 1.5f, v -> shiftKey()));
            if (i == 2 && symbols) key(r, symbols2 ? "?১২৩" : "=\\<", 1.5f, v -> { symbols2 = !symbols2; draw(); });
            int n = 0;
            for (char c : rows[i].toCharArray()) {
                final String x = (shift || caps) && !symbols ? String.valueOf(Character.toUpperCase(c)) : String.valueOf(c);
                TextView t = key(r, x, 1f, v -> {
                    if (v.getTag() != null) { v.setTag(null); return; }        // already typed by flush()
                    held = null;
                    type(((TextView) v).getText().toString());
                    if (shift) { shift = false; autoShift = false; applyCase(); autoCap(); }
                });
                t.setOnTouchListener(roll);
                if (i == 0 && !symbols) ((Key) t).hint = String.valueOf((n + 1) % 10);
                if (i == 0 && !symbols) {                          // hold the top row for digits
                    final String d = String.valueOf((n + 1) % 10);
                    t.setOnLongClickListener(v -> { commit(d); return true; });
                }
                final char low = Character.toLowerCase(c);
                if (!symbols && "axcvz".indexOf(low) >= 0) t.setOnLongClickListener(v -> { shortcut(low); return true; });
                n++;
            }
            if (i == 2) repeat(key(r, "⌫", 1.5f, v -> { }));
        }
        LinearLayout r = row(keys);
        key(r, symbols ? "ABC" : "?১২৩", 1.5f, v -> { symbols = !symbols; symbols2 = false; draw(); }).setBackground(face(0xFF47484A, 24));
        Key comma = (Key) key(r, ",", 1f, v -> commit(","));          // tap: comma, hold: emoji
        comma.hint = "☺";
        comma.middle = true;
        comma.setPadding(0, Ui.dp(this, 10), 0, 0);
        comma.setBackground(face(0xFF47484A, 7));
        comma.setOnLongClickListener(v -> { finishWord(); emoji = true; draw(); return true; });
        TextView globe = key(r, "🌐", 1f, v -> toggleLang());          // tap: Bangla / English, hold: other keyboards
        globe.setOnLongClickListener(v -> { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker(); return true; });
        TextView space = key(r, bangla ? "বাংলা" : "English", 4.6f, v -> space());
        space.setBackground(face(0xFF47484A, 7));
        space.setOnLongClickListener(v -> { clearAll(); return true; });
        spaceKey = space;
        slide(space);
        TextView dot = key(r, bangla ? "।" : ".", 1f, v -> commit(bangla ? "।" : "."));
        dot.setBackground(face(0xFF47484A, 7));
        dot.setOnLongClickListener(v -> { punctuation(v); return true; });
        enterKey(r, 1.6f);
    }

    /** the enter key shows what it will do (search, send, next, done), like Gboard */
    private void enterKey(LinearLayout r, float weight) {
        EditorInfo e = getCurrentInputEditorInfo();
        int action = e == null || (e.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0 ? 0 : e.imeOptions & EditorInfo.IME_MASK_ACTION;
        String icon = action == EditorInfo.IME_ACTION_SEARCH ? "🔍" : action == EditorInfo.IME_ACTION_SEND ? "➤"
                : action == EditorInfo.IME_ACTION_GO ? "→" : action == EditorInfo.IME_ACTION_NEXT ? "⇥"
                : action == EditorInfo.IME_ACTION_DONE ? "✓" : "↵";
        TextView enter = key(r, icon, weight, v -> { finishWord(); if (aiPanel != null) { aiPanel.send(); return; } if (filesPanel != null) { filesPanel.input().performEditorAction(0); return; } if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER); });
        enter.setOnLongClickListener(v -> { if (aiPanel != null || filesPanel != null) return false; askBox(); return true; });
        enter.setBackground(face(0xFFA8C7FA, 26));
        enter.setTextSize(24);
        enter.setTextColor(0xFF1F2022);
    }

    /** hold the full stop for more punctuation */
    private void punctuation(View anchor) {
        LinearLayout box = new LinearLayout(this);
        box.setBackground(Ui.round(this, 0xFF55575B, 14));
        final android.widget.PopupWindow pop = new android.widget.PopupWindow(box, -2, Ui.dp(this, 48), false);
        pop.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        pop.setOutsideTouchable(true);
        for (final String m : new String[]{"?", "!", ",", ":", ";", "-", "@"}) {
            TextView t = new TextView(this);
            t.setText(m);
            t.setTextColor(Color.WHITE);
            t.setTextSize(20);
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> { commit(m); pop.dismiss(); });
            box.addView(t, new LinearLayout.LayoutParams(Ui.dp(this, 40), -1));
        }
        int[] at = new int[2];
        anchor.getLocationInWindow(at);
        pop.showAtLocation(anchor, Gravity.NO_GRAVITY, Math.max(0, at[0] - Ui.dp(this, 200)), at[1] - Ui.dp(this, 52));
    }

    private boolean numeric() {
        EditorInfo e = getCurrentInputEditorInfo();
        if (e == null) return false;
        int cls = e.inputType & InputType.TYPE_MASK_CLASS;
        return cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME;
    }

    /** big number pad for number, phone and date boxes */
    private void drawPad() {
        String[] rows = {"1 2 3 -", "4 5 6 /", "7 8 9 :", "+ * 0 # . ,"};
        for (int i = 0; i < rows.length; i++) {
            LinearLayout r = row(keys);
            for (final String x : rows[i].split(" ")) key(r, x, 1f, v -> commit(x)).setTextSize(22);
        }
        LinearLayout r = row(keys);
        key(r, "␣", 2f, v -> commit(" "));
        repeat(key(r, "⌫", 1f, v -> { }));
        enterKey(r, 1f);
    }

    /** hold A = select all, X = cut, C = copy, V = paste (text or image), Z = undo */
    private void shortcut(char k) {
        InputConnection c = getCurrentInputConnection();
        if (c == null) return;
        finishWord();
        if (k == 'v') { paste(); return; }
        c.performContextMenuAction(k == 'a' ? android.R.id.selectAll : k == 'x' ? android.R.id.cut : k == 'c' ? android.R.id.copy : android.R.id.undo);
        status.setText(k == 'a' ? "Sob select" : k == 'x' ? "Cut" : k == 'c' ? "Copy" : "Undo");
    }

    private void paste() {
        InputConnection c = getCurrentInputConnection();
        ClipData d = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
        if (c == null || d == null || d.getItemCount() == 0) { status.setText("Clipboard khali"); return; }
        android.net.Uri u = d.getItemAt(0).getUri();
        String type = u == null ? null : getContentResolver().getType(u);
        if (type != null && type.startsWith("image/")) { pasteImage(u, type); return; }
        if (u != null && "content".equals(u.getScheme()) && AttachActivity.hold(this, u)) { status.setText("📎 File juktto holo, Enter chepe dhorun"); return; }
        CharSequence t = d.getItemAt(0).coerceToText(this);
        if (t != null) commit(t.toString());
    }

    /** the image goes in only if the app's text box says it accepts images (chat apps usually do) */
    private void pasteImage(android.net.Uri from, String type) {
        if (android.os.Build.VERSION.SDK_INT < 25) { status.setText("Image paste er jonno Android 7.1+ lagbe"); return; }
        EditorInfo e = getCurrentInputEditorInfo();
        boolean ok = false;
        if (e != null && e.contentMimeTypes != null)
            for (String m : e.contentMimeTypes) if (android.content.ClipDescription.compareMimeTypes(type, m)) ok = true;
        boolean held = AttachActivity.hold(this, from);          // the next long press of Enter takes this picture to the AI
        if (!ok) { status.setText(held ? "📎 AI er jonno juktto holo, Enter chepe dhorun" : "Ei box image ney na"); return; }
        try (java.io.InputStream in = getContentResolver().openInputStream(from);
             java.io.OutputStream out = new java.io.FileOutputStream(new java.io.File(getCacheDir(), "kb_paste"))) {
            byte[] b = new byte[8192];
            int n, total = 0;
            while ((n = in.read(b)) > 0) {
                if ((total += n) > 20 * 1024 * 1024) throw new java.io.IOException("too big");
                out.write(b, 0, n);
            }
        } catch (Exception ex) { status.setText("Image porte parini"); return; }
        android.net.Uri u = android.net.Uri.parse("content://" + getPackageName() + ".kbimage/" + System.currentTimeMillis() + "?t=" + android.net.Uri.encode(type));
        android.view.inputmethod.InputContentInfo info = new android.view.inputmethod.InputContentInfo(u,
                new android.content.ClipDescription("image", new String[]{type}));
        boolean sent = getCurrentInputConnection().commitContent(info, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null);
        status.setText(sent ? "Image paste hoyeche" : "Image paste holo na");
    }

    /** two quick spaces make a full stop */
    private void space() {
        stopVoice();
        if (bangla && word.length() > 0 && !secret()) {                // a word whose choice was remembered (e.g. kept in English)
            String roman = word.toString();
            String mem = getSharedPreferences("ytp_kb_pick", MODE_PRIVATE).getString(roman, null);
            InputConnection pc = getCurrentInputConnection();
            if (mem != null && pc != null) {
                if (imgUri != null || clipText != null) dropChip();
                pc.setComposingText(mem, 1);
                finishWord();
                pc.commitText(" ", 1);
                lastSpace = System.currentTimeMillis();
                learn(mem.toLowerCase(java.util.Locale.ROOT));
                suggest();
                return;
            }
        }
        if (imgUri != null || clipText != null) dropChip();
        long now = System.currentTimeMillis();
        InputConnection c = getCurrentInputConnection();
        CharSequence b = c == null || word.length() > 0 ? null : c.getTextBeforeCursor(2, 0);
        if (now - lastSpace < 400 && b != null && b.length() == 2 && b.charAt(1) == ' ' && Character.isLetterOrDigit(b.charAt(0))) {
            c.deleteSurroundingText(1, 0);
            commit(bangla ? "। " : ". ");
            lastSpace = 0;
        } else {
            if (!fixOnSpace(c)) commit(" ");
            lastSpace = now;
        }
    }

    // ── auto-correct (on space): only a word that is not known, with one clear close match ──
    private String fixFrom, fixTo;
    private static final java.util.Map<String, String> SHORT = new java.util.HashMap<>();
    static {
        String[] t = {"dont:don't", "cant:can't", "wont:won't", "im:I'm", "ive:I've", "youre:you're", "thats:that's", "isnt:isn't",
            "didnt:didn't", "doesnt:doesn't", "wasnt:wasn't", "couldnt:couldn't", "shouldnt:shouldn't", "wouldnt:wouldn't",
            "arent:aren't", "havent:haven't", "hasnt:hasn't", "theyre:they're", "whats:what's", "lets:let's", "teh:the", "adn:and",
            "recieve:receive", "definately:definitely", "thier:their", "becuase:because", "wich:which", "tommorow:tomorrow", "freind:friend"};
        for (String x : t) { int i = x.indexOf(':'); SHORT.put(x.substring(0, i), x.substring(i + 1)); }
    }
    private static final String BN_DICT = "আমি আমরা তুমি তোমরা আপনি আপনারা সে তারা এই ওই এটা ওটা কেন কখন কোথায় কিভাবে কেমন কত কাকে কার কিছু সবাই অনেক একটু একটা একটি দুই তিন চার পাঁচ ছয় সাত আট নয় দশ আছি আছে আছেন আছো থাকবো থাকবে থাকি করি করে করেন করো করবো করবে করছি করছে করছো করেছি করেছে করেছেন হয় হয়ে হবে হবো হচ্ছে হয়েছে হয়েছি হলো যাই যাবো যাবে যাচ্ছি যাচ্ছে গিয়েছি গিয়েছে এসেছি আসি আসবো আসবে আসছি আসছে সকাল দুপুর বিকাল সন্ধ্যা আজকে আগামীকাল গতকাল এখন তখন পরে আগে আবার এবং কিন্তু তাই যদি যখন কারণ জন্য সাথে সঙ্গে থেকে পর্যন্ত মধ্যে ভিতরে বাইরে উপর নিচে কাছে দূরে ভালো ভাল খারাপ সুন্দর বড় ছোট নতুন পুরাতন সত্যি মিথ্যা ঠিক ঠিকাছে হ্যাঁ নাই নেই লাগবে লাগে দরকার চাই চাইলে বলো বলি বলে বলেন বলবো বলেছি বলছি বলেছে শুনো শুনি শুনছি দেখো দেখি দেখবো দেখছি দেখেছি খাই খাবো খেয়েছি খেয়েছো খাওয়া পানি ভাত টাকা কাজ বাড়ি বাসা স্কুল কলেজ অফিস মানুষ মানুষের বন্ধু ভাই বোন আম্মু আব্বু বাবা ভাইয়া আপু দোয়া ধন্যবাদ সালাম আসসালামু আলাইকুম ওয়ালাইকুম সুপ্রভাত শুভেচ্ছা অভিনন্দন মোবাইল নাম্বার নম্বর মেসেজ ভিডিও ছবি লিংক পোস্ট কমেন্ট পেজ গ্রুপ ফেসবুক হোয়াটসঅ্যাপ ইউটিউব চ্যানেল সাবস্ক্রাইব লাইক শেয়ার পাঠাও পাঠান পাঠাচ্ছি পাঠিয়েছি পারি পারো পারে পারেন পারবো পারবেন পারছি জানি জানো জানেন জানাবেন জানাবো জানতে বুঝি বুঝেছি বুঝতে বুঝলাম সমস্যা সমাধান সাহায্য প্রশ্ন উত্তর তথ্য খবর সময় বছর মাস সপ্তাহ ঘণ্টা মিনিট আল্লাহ ইনশাআল্লাহ আলহামদুলিল্লাহ মাশাআল্লাহ";

    private int bnCount(String w, java.util.Map<String, ?> mine) {
        Object n = mine.get(w);
        return n instanceof Integer ? (Integer) n : 0;
    }

    /** edit distance of at most 1: one letter changed, added, left out, or two neighbours swapped */
    private static boolean near(String a, String b) {
        int la = a.length(), lb = b.length();
        if (Math.abs(la - lb) > 1 || a.equals(b)) return false;
        int i = 0;
        while (i < la && i < lb && a.charAt(i) == b.charAt(i)) i++;
        if (la == lb) {
            if (a.substring(i + 1).equals(b.substring(i + 1))) return true;
            return i + 1 < la && a.charAt(i) == b.charAt(i + 1) && a.charAt(i + 1) == b.charAt(i) && a.substring(i + 2).equals(b.substring(i + 2));
        }
        return la > lb ? a.substring(i + 1).equals(b.substring(i)) : b.substring(i + 1).equals(a.substring(i));
    }

    /** a word the person chose as typed: it is never auto-corrected again */
    private void keepAsTyped(String w) {
        getSharedPreferences("ytp_kb_keep", MODE_PRIVATE).edit().putBoolean(w.toLowerCase(java.util.Locale.ROOT), true).apply();
    }

    /** one chip in the suggestion bar; bold = what space would type */
    private void chip(int i, String shown, boolean bold, Runnable tap) {
        TextView t = i < sug.getChildCount() ? (TextView) sug.getChildAt(i) : key(sug, "", 1f, v -> { });
        t.setBackground(null);
        t.setTextSize(18);
        t.setSingleLine(true);
        t.setTypeface(null, bold ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        t.setText(shown);
        t.setVisibility(View.VISIBLE);
        t.setOnClickListener(v -> tap.run());
    }

    /** after an auto-correction: take the typed word back */
    private void revertFix() {
        InputConnection c = getCurrentInputConnection();
        if (c == null || fixTo == null) return;
        CharSequence b = c.getTextBeforeCursor(fixTo.length() + 1, 0);
        if (b != null && b.toString().equals(fixTo + " ")) {
            c.deleteSurroundingText(fixTo.length() + 1, 0);
            c.commitText(fixFrom + " ", 1);
            keepAsTyped(fixFrom);
            learn(fixFrom);
        }
        fixTo = null;
        suggest();
    }

    /** the corrected word, or null to leave the word alone */
    private String autoFix(String typed, boolean bn) {
        if (typed.length() < 3 || typed.length() > 20) return null;
        for (int i = 0; i < typed.length(); i++) if (Character.isDigit(typed.charAt(i))) return null;
        if (getSharedPreferences("ytp_kb_keep", MODE_PRIVATE).contains(typed.toLowerCase(java.util.Locale.ROOT))) return null;
        final java.util.Map<String, ?> mine = getSharedPreferences("ytp_kb_words", MODE_PRIVATE).getAll();
        if (!bn) {
            if (Character.isUpperCase(typed.charAt(0))) { /* names and starts of sentences keep their capital */ }
            String low = typed.toLowerCase(java.util.Locale.ROOT), sh = SHORT.get(low);
            if (sh != null) return Character.isUpperCase(typed.charAt(0)) && !Character.isUpperCase(sh.charAt(0)) ? Character.toUpperCase(sh.charAt(0)) + sh.substring(1) : sh;
            if (typed.chars().skip(1).anyMatch(Character::isUpperCase)) return null;        // iPhone, WhatsApp ...
            if (java.util.Arrays.asList(SEED.split(" ")).contains(low) || bnCount(low, mine) >= 3) return null;
            String best = null; int bestN = -1; boolean tie = false;
            java.util.List<String> pool = new java.util.ArrayList<>(java.util.Arrays.asList(SEED.split(" ")));
            for (String k : mine.keySet()) if (bnCount(k, mine) >= 3 && k.charAt(0) < 0x0980) pool.add(k);
            for (String x : pool) {
                if (x.length() < 3 || x.charAt(0) != low.charAt(0) || !near(low, x)) continue;
                int n = bnCount(x, mine);
                if (n > bestN) { best = x; bestN = n; tie = false; } else if (n == bestN && !x.equals(best)) tie = true;
            }
            if (best == null || tie) return null;
            return Character.isUpperCase(typed.charAt(0)) ? Character.toUpperCase(best.charAt(0)) + best.substring(1) : best;
        }
        java.util.List<String> pool = new java.util.ArrayList<>(java.util.Arrays.asList(BN_DICT.split(" ")));
        if (pool.contains(typed) || bnCount(typed, mine) >= 3) return null;
        for (String k : mine.keySet()) if (bnCount(k, mine) >= 3 && k.charAt(0) >= 0x0980) pool.add(k);
        String best = null; int bestN = -1; boolean tie = false;
        for (String x : pool) {
            if (x.charAt(0) != typed.charAt(0) || !near(typed, x)) continue;
            int n = bnCount(x, mine);
            if (n > bestN) { best = x; bestN = n; tie = false; } else if (n == bestN && !x.equals(best)) tie = true;
        }
        return best == null || tie ? null : best;
    }

    /** returns true when it corrected a word and typed the space itself */
    private boolean fixOnSpace(InputConnection c) {
        if (c == null || symbols || secret()) return false;
        boolean composing = bangla && word.length() > 0;
        String typed = composing ? Phonetic.convert(word.toString()) : lastWord();
        if (typed.isEmpty()) return false;
        String fix = autoFix(typed, bangla && (composing || typed.charAt(0) >= 0x0980));
        if (fix == null || fix.equals(typed)) return false;
        if (composing) {
            c.setComposingText(fix, 1);
            finishWord();
        } else {
            c.deleteSurroundingText(typed.length(), 0);
            c.commitText(fix, 1);
        }
        c.commitText(" ", 1);
        fixFrom = typed;
        fixTo = fix;
        learn(fix);
        suggest();
        return true;
    }

    private static final String[] EMOJI_TABS = {"🕒", "😀", "👍", "❤", "🐶", "🍔", "⚽", "💡"};
    private static final String[] EMOJI = {
        "😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😙 😚 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 😐 😑 😶 😏 😒 🙄 😬 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😴 😤 😡 😠 🤬 😈 💀 🤡 👻 👽 🤖 😎 🤓 🧐 🥳 🤩",
        "👍 👎 👌 ✌ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝ ✋ 🤚 🖐 🖖 👋 🤝 🙏 👏 🙌 👐 🤲 💪 🦾 ✍ 🤳 💅 👀 👂 👃 👄 👅 🧠 🫶 🫡 🙋 🙆 🙅 🤦 🤷 💁 🙇 🚶 🏃 💃 🕺",
        "❤ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣ 💕 💞 💓 💗 💖 💘 💝 💟 ☮ ✝ ☪ 🕉 ✡ ☯ ♈ ⭐ 🌟 ✨ ⚡ 🔥 💥 🎉 🎊 🎁 🏆 🥇 ✅ ❌ ⭕ ❗ ❓ ‼ 💯 🔔 ♻ ⚠ 🚫 ➕ ➖ ➡ ⬅ ⬆ ⬇ 🔄",
        "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🐛 🦋 🐌 🐞 🐜 🐢 🐍 🦎 🐙 🦑 🦀 🐠 🐟 🐬 🐳 🐘 🐪 🌹 🌸 🌼 🌻 🌴 🌳 🌿 🍀 🌍 🌙 ☀ ⛅ ☁ 🌧 ⛈ ❄ 🌈",
        "🍎 🍊 🍋 🍌 🍉 🍇 🍓 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🥑 🍆 🥔 🥕 🌽 🌶 🥒 🥦 🍞 🧀 🍗 🍖 🍔 🍟 🍕 🌭 🌮 🌯 🍜 🍝 🍣 🍤 🍚 🍛 🍦 🍩 🍪 🎂 🍰 🍫 🍬 🍭 ☕ 🍵 🥤 🍺 🍷 🥛 💧",
        "⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🏸 🏏 🏑 🥊 🎯 ♟ 🎮 🎲 🎧 🎤 🎸 🎹 🥁 🎬 📚 ✈ 🚗 🚕 🚌 🚲 🏍 🚀 🚢 ⛵ 🏠 🏫 🏥 🕌 🌅 🗺 ⛺",
        "📱 💻 🖥 ⌨ 🖨 📷 📹 📺 📻 ⏰ ⌚ 💡 🔦 🔋 🔌 💰 💵 💳 🧾 📦 📝 ✏ 📌 📎 ✂ 🔒 🔑 🔨 🔧 ⚙ 🧰 💊 🩺 🧪 🔬 🔭 🎓 📖 📰 📧 📞 🛒 🎈 🪔 🕯"
    };

    private java.util.List<String> recentEmoji() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String x : store().getString("emoji_recent", "").split(" ")) if (!x.isEmpty()) out.add(x);
        return out;
    }

    private void rememberEmoji(String e) {
        java.util.List<String> l = recentEmoji();
        l.remove(e);
        l.add(0, e);
        store().edit().putString("emoji_recent", android.text.TextUtils.join(" ", l.subList(0, Math.min(24, l.size())))).apply();
    }

    /** Gboard-style emoji panel: scrolling grid, category tabs and recently used emoji */
    private void drawEmoji() {
        java.util.List<String> recent = recentEmoji();
        if (emojiCat == 0 && recent.isEmpty()) emojiCat = 1;
        String[] items = emojiCat == 0 ? recent.toArray(new String[0]) : EMOJI[emojiCat - 1].split(" ");
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        LinearLayout r = null;
        for (int i = 0; i < items.length; i++) {
            if (i % 8 == 0) r = row(list);
            final String e = items[i];
            TextView t = key(r, e, 1f, v -> { commit(e); rememberEmoji(e); });
            t.setBackground(null);
            t.setTextSize(24);
        }
        if (r != null) for (int i = items.length; i % 8 != 0; i++) r.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 1f));
        keys.addView(scroll, new LinearLayout.LayoutParams(-1, Ui.dp(this, 153)));
        LinearLayout bar = row(keys);
        key(bar, "ABC", 1.4f, v -> { emoji = false; draw(); }).setTextSize(14);
        for (int i = 0; i < EMOJI_TABS.length; i++) {
            final int cat = i;
            TextView t = key(bar, EMOJI_TABS[i], 1f, v -> { emojiCat = cat; draw(); });
            t.setTextSize(18);
            t.setBackground(i == emojiCat ? face(0xFF8AB4F8, 14) : null);
            if (i == emojiCat) t.setTextColor(0xFF1F2022);
        }
        repeat(key(bar, "⌫", 1.4f, v -> { }));
    }

    /** show the letter keys in the right case without rebuilding the keyboard (safe while a finger is down) */
    private void applyCase() {
        if (keys == null || symbols || emoji || clips || numeric() || keys.getChildCount() < 3) return;
        boolean up = shift || caps;
        for (int i = 0; i < 3; i++) {
            LinearLayout r = (LinearLayout) keys.getChildAt(i);
            for (int j = 0; j < r.getChildCount(); j++) {
                TextView t = (TextView) r.getChildAt(j);
                String x = t.getText().toString();
                if (x.length() == 1 && Character.isLetter(x.charAt(0)))
                    t.setText(up ? x.toUpperCase(java.util.Locale.ROOT) : x.toLowerCase(java.util.Locale.ROOT));
            }
        }
        styleShift((TextView) ((LinearLayout) keys.getChildAt(2)).getChildAt(0));
    }

    /** capital after . ? ! and at the start of a box, when the box asks for it */
    private void autoCap() {
        if (caps || (shift && !autoShift)) return;
        EditorInfo e = getCurrentInputEditorInfo();
        InputConnection c = getCurrentInputConnection();
        boolean up = !bangla && !symbols && e != null && c != null && e.inputType != 0 && c.getCursorCapsMode(e.inputType) != 0;
        autoShift = up;
        if (up != shift) { shift = up; applyCase(); }
    }

    /** Gboard shift key: outline arrow = off, light-blue key + filled arrow = shift, same with a bar = caps lock */
    private void styleShift(TextView t) {
        boolean on = shift || caps;
        ((Key) t).arrow = caps ? 3 : shift ? 2 : 1;
        t.setBackground(face(on ? 0xFF8AB4F8 : 0xFF55565A, 7));
        t.invalidate();
    }

    private void shiftKey() {
        long now = System.currentTimeMillis();
        if (caps) { caps = false; shift = false; }
        else if (shift && now - lastShift < 350) { caps = true; shift = false; }
        else shift = !shift;
        lastShift = now;
        autoShift = false;
        draw();
    }

    /** backspace: one delete on touch, keeps deleting while held; swipe left to delete whole words, back right to restore */
    private void repeat(final TextView t) {
        final int[] count = {0};
        final float[] startX = {0};
        final boolean[] swiping = {false};
        final java.util.ArrayList<CharSequence> gone = new java.util.ArrayList<>();   // what this swipe removed, newest last
        final CharSequence[] first = {null};                                          // the character removed on touch
        final Runnable again = new Runnable() { @Override public void run() {
            if (++count[0] > 20 && eraseWord()) ui.postDelayed(this, 160);
            else { erase(); ui.postDelayed(this, 60); }
        } };
        t.setOnTouchListener((v, e) -> {
            int act = e.getAction();
            if (act == android.view.MotionEvent.ACTION_DOWN) {
                count[0] = 0; startX[0] = e.getRawX(); swiping[0] = false; gone.clear();
                first[0] = lastChar();
                v.setPressed(true); erase(); ui.postDelayed(again, 400);
            } else if (act == android.view.MotionEvent.ACTION_MOVE) {
                float left = startX[0] - e.getRawX();
                if (!swiping[0] && count[0] == 0 && left > Ui.dp(this, 32)) {
                    swiping[0] = true;
                    ui.removeCallbacks(again);
                    finishWord();
                    if (first[0] != null) gone.add(first[0]);
                }
                if (swiping[0]) {
                    int extra = first[0] != null ? 1 : 0;
                    int want = extra + Math.max(0, (int) (left / Ui.dp(this, 32)));
                    InputConnection c = getCurrentInputConnection();
                    while (gone.size() < want) {                 // further left: one more word
                        CharSequence w = lastWordChunk();
                        if (c == null || w.length() == 0) break;
                        c.deleteSurroundingText(w.length(), 0);
                        gone.add(w);
                    }
                    while (gone.size() > want && c != null) c.commitText(gone.remove(gone.size() - 1), 1);   // back right: restore
                }
            } else if (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) {
                v.setPressed(false);
                ui.removeCallbacks(again);
                if (swiping[0]) suggest();
            }
            return true;
        });
    }

    /** the character the next backspace will remove (null when a selection or a Bangla word is being edited) */
    private CharSequence lastChar() {
        InputConnection c = getCurrentInputConnection();
        if (c == null || word.length() > 0 || fixTo != null || !android.text.TextUtils.isEmpty(c.getSelectedText(0))) return null;
        CharSequence b = c.getTextBeforeCursor(2, 0);
        if (b == null || b.length() == 0) return null;
        int n = b.length() == 2 && Character.isSurrogatePair(b.charAt(0), b.charAt(1)) ? 2 : 1;
        return b.subSequence(b.length() - n, b.length()).toString();
    }

    /** the last word before the cursor together with the spaces after it */
    private CharSequence lastWordChunk() {
        InputConnection c = getCurrentInputConnection();
        CharSequence b = c == null ? null : c.getTextBeforeCursor(50, 0);
        if (b == null) return "";
        int i = b.length();
        while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
        while (i > 0 && !Character.isWhitespace(b.charAt(i - 1))) i--;
        return b.subSequence(i, b.length()).toString();
    }

    private boolean eraseWord() {
        InputConnection c = getCurrentInputConnection();
        if (c == null || word.length() > 0 || !android.text.TextUtils.isEmpty(c.getSelectedText(0))) return false;
        CharSequence b = c.getTextBeforeCursor(50, 0);
        if (b == null || b.length() == 0) return false;
        int i = b.length();
        while (i > 0 && Character.isWhitespace(b.charAt(i - 1))) i--;
        while (i > 0 && !Character.isWhitespace(b.charAt(i - 1))) i--;
        c.deleteSurroundingText(b.length() - i, 0);
        return true;
    }

    private void erase() {
        InputConnection c = getCurrentInputConnection();
        if (fixTo != null && c != null && word.length() == 0) {
            CharSequence b = c.getTextBeforeCursor(fixTo.length() + 1, 0);
            if (b != null && b.toString().equals(fixTo + " ")) {
                c.deleteSurroundingText(fixTo.length() + 1, 0);
                c.commitText(fixFrom, 1);               // the original word, no more correcting
                keepAsTyped(fixFrom);
                fixTo = null;
                suggest();
                return;
            }
            fixTo = null;
        }
        if (word.length() > 0 && c != null) {
            word.setLength(word.length() - 1);
            c.setComposingText(Phonetic.convert(word.toString()), 1);
            if (word.length() == 0) c.finishComposingText();
            suggest();
        } else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
    }

    private void type(String x) {
        InputConnection c = getCurrentInputConnection();
        if (c == null) return;
        stopVoice();
        fixTo = null;
        if (variants != null) { variants = null; refreshBar(); }
        if (imgUri != null || clipText != null) dropChip();
        if (bangla && !symbols && !secret() && Character.isLetter(x.charAt(0))) {
            word.append(x);
            c.setComposingText(Phonetic.convert(word.toString()), 1);
            suggest();
        } else commit(x);
    }

    private void commit(String x) {
        boolean letter = x.length() == 1 && Character.isLetter(x.charAt(0));
        String done = letter ? "" : word.length() > 0 ? Phonetic.convert(word.toString()) : lastWord();
        if (!done.isEmpty()) learnPair(wordBefore(done.length()), done);
        finishWord();
        InputConnection c = getCurrentInputConnection();
        if (c != null) c.commitText(x, 1);
        learn(done);
        suggest();
    }

    private void finishWord() {
        InputConnection c = getCurrentInputConnection();
        if (word.length() > 0 && c != null) c.finishComposingText();
        word.setLength(0);
    }

    private void toggleLang() { stopVoice(); finishWord(); bangla = !bangla; voiceBn = null; refreshMic(); draw(); }

    /** quick flick on the space bar: swap Bangla / English, the label slides the way the finger went */
    private void swapLang(int dir) {
        toggleLang();
        if (spaceKey != null) {
            spaceKey.setTranslationX(dir * Ui.dp(this, 40));
            spaceKey.setAlpha(0.2f);
            spaceKey.animate().translationX(0).alpha(1f).setDuration(180).start();
        }
        status.setText(bangla ? "বাংলা" : "English");
    }

    private boolean voiceIsBn() { return voiceBn != null ? voiceBn : bangla; }

    private void refreshMic() {
        if (micKey == null) return;
        micKey.hint = voiceIsBn() ? "BN" : "EN";
        micKey.active = stt != null;
        micKey.invalidate();
    }

    /** hold the mic: talk in the other language without changing the keyboard */
    private void switchVoice() {
        boolean bn = !voiceIsBn(), listening = stt != null;
        voiceBn = bn;
        refreshMic();
        if (listening) stopVoice();
        status.setText(bn ? "ভয়েস: বাংলা" : "Voice: English");
        if (listening) voice();
    }

    /** mic tap: speech goes to Gemini live transcription and is typed while you talk; tap again to stop */
    private void voice() {
        if (talking) { stopTalk(); return; }
        if (stt != null) {
            if (stt.stopping()) stopVoice();
            else { status.setText("শেষ হচ্ছে…"); stt.finish(); }
            return;
        }
        finishWord();
        if (secret()) { status.setText("Password box e voice bondho"); return; }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            startActivity(new android.content.Intent(this, MicPermActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        String key = getSharedPreferences("ytp", MODE_PRIVATE).getString(GeminiKeyActivity.PREF, "");
        if (key.isEmpty()) key = getString(R.string.ytp_gemini_key);   // built into the app
        if (key.isEmpty()) { askGeminiKey(); return; }
        final int at = field;
        stt = new GeminiLive(key, voiceIsBn() ? new String[]{"bn-BD", "en-US"} : new String[]{"en-US"}, new GeminiLive.Listener() {
            @Override public void ready() { status.setText("🎙 বলুন… (থামাতে mic চাপুন)"); }
            @Override public void text(String commit, String composing) {
                InputConnection c = getCurrentInputConnection();
                if (c == null || at != field || secret()) { stopVoice(); return; }
                c.beginBatchEdit();
                if (commit != null) c.commitText(commit, 1);          // replaces the underlined words
                if (commit == null || !composing.isEmpty()) c.setComposingText(composing, 1);
                c.endBatchEdit();
                ownEdit = System.currentTimeMillis();
            }
            @Override public void closed(String error, boolean badKey) {
                stopVoice();
                if (error != null) {                    // the whole reason, long enough to read or screenshot
                    status.setText(error);
                    android.widget.Toast.makeText(AiKeyboard.this, error, android.widget.Toast.LENGTH_LONG).show();
                }
                if (badKey) {                           // forget a rejected key, the built-in one is tried next time
                    android.content.SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
                    boolean own = sp.contains(GeminiKeyActivity.PREF);
                    sp.edit().remove(GeminiKeyActivity.PREF).apply();
                    if (!own) askGeminiKey();
                }
            }
        });
        refreshMic();
        status.setText("Gemini তে যুক্ত হচ্ছে…");
        stt.start();
    }

    private GeminiLive stt;

    private void askGeminiKey() {
        status.setText("Gemini API key বসান");
        startActivity(new android.content.Intent(this, GeminiKeyActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void stopVoice() {
        if (stt == null) return;
        stt.close();
        stt = null;
        InputConnection c = getCurrentInputConnection();
        if (c != null) c.finishComposingText();       // keep what was already heard
        refreshMic();
        status.setText("");
    }

    // ---------- voice chat with the hidden AI page ----------

    private boolean talking;
    private android.speech.SpeechRecognizer ear;
    private android.speech.tts.TextToSpeech mouth;
    private boolean mouthReady;
    private int talkRound, silent;
    private final java.util.ArrayList<String> said = new java.util.ArrayList<>();   // the last few turns

    private boolean siteVoice;
    private String typed = "";          // what of the newest answer is already in the chat box
    private int replyNo, typedField;

    /** the AI site's voice mode in the hidden page: nothing opens, the answers are typed into the chat box */
    private void openVoiceMode() {
        if (secret()) { status.setText("Password box e voice bondho"); return; }
        stopVoice();
        micKey.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        final String id = AiProvider.id(getSharedPreferences("ytp", MODE_PRIVATE));
        if ("gemini".equals(id)) { startTalk(); return; }      // Gemini's web page has dictation only
        if (ai == null) return;
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            startActivity(new android.content.Intent(this, MicPermActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        if (busy && System.currentTimeMillis() - busySince < 160000) { status.setText("AI typing… ektu opekkha"); return; }
        talking = true;
        keepTalking();
        siteVoice = true;
        final int round = ++talkRound;
        final ChatGptWeb a = ai;
        status.setKeepScreenOn(true);
        status.setText("Voice mode চালু হচ্ছে… (থামাতে mic চাপুন)");
        micKey.active = true;
        micKey.invalidate();
        new Thread(() -> {
            final String fail = a.prepare(id, () -> a == ai && round == talkRound);
            ui.post(() -> {
                if (round != talkRound) return;
                if (fail != null) { stopTalk(); status.setText(fail); }
                else pressSiteVoice(round, id, 0);
            });
        }).start();
    }

    private void pressSiteVoice(final int round, final String id, final int tries) {
        if (round != talkRound || ai == null) return;
        ai.pressVoice(id, v -> {
            if (round != talkRound) return;
            if ("ok".equals(v)) {
                status.setText("🎙 বলুন… (থামাতে mic চাপুন)");
                typed = "";
                typedField = field;
                ai.replyState(id, (n, t) -> { replyNo = n; typed = t; followVoice(round, id); });
            } else if (tries < 12) {
                ui.postDelayed(() -> pressSiteVoice(round, id, tries + 1), 1000);
            } else {                                            // no voice button: talk through the phone's mic instead
                stopTalk();
                android.widget.Toast.makeText(this, "Voice বাটন পাইনি: " + v, android.widget.Toast.LENGTH_LONG).show();
                startTalk();
            }
        });
    }

    /** types the newest answer into the chat box while it grows */
    private void followVoice(final int round, final String id) {
        if (round != talkRound || ai == null) return;
        ai.replyState(id, (n, t) -> {
            if (round != talkRound) return;
            if (secret() || !isInputViewShown()) { typed = t; replyNo = n; return; }   // closed: hear it only
            if (n != replyNo) {                                 // a new answer
                if (!typed.isEmpty() && typedField == field) typeAi("\n");
                replyNo = n;
                typed = "";
            }
            if (typedField != field) { typedField = field; typed = t; return; }   // other box: only what comes next
            if (t.isEmpty() || t.equals(typed)) return;
            InputConnection c = AiKeyboard.super.getCurrentInputConnection();
            if (c == null) return;
            if (t.startsWith(typed)) typeAi(t.substring(typed.length()));
            else {                                              // the page rewrote it: replace only our own text
                CharSequence before = c.getTextBeforeCursor(typed.length(), 0);
                if (before == null || !typed.equals(before.toString())) return;
                c.deleteSurroundingText(typed.length(), 0);
                typeAi(t);
            }
            typed = t;
        });
        ui.postDelayed(() -> followVoice(round, id), 500);
    }

    private void typeAi(String text) {
        InputConnection c = super.getCurrentInputConnection();
        if (c == null || secret() || !isInputViewShown()) return;
        c.commitText(text, 1);
        ownEdit = System.currentTimeMillis();
    }

    static AiKeyboard talkHost;          // for the notification's stop button

    /** a foreground service, so Android leaves the microphone on while the keyboard is closed */
    private void keepTalking() {
        talkHost = this;
        try { startService(new android.content.Intent(this, TalkService.class)); }
        catch (Exception e) { status.setText("Background voice চালু হলো না"); }
    }

    void stopFromNotification() { ui.post(this::stopTalk); }

    private void startTalk() {
        if (secret() || ai == null) return;
        stopVoice();
        if (busy && System.currentTimeMillis() - busySince < 160000) { status.setText("AI typing… ektu opekkha"); return; }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            startActivity(new android.content.Intent(this, MicPermActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) { status.setText("Ei phone e speech engine paini"); return; }
        talking = true;
        keepTalking();
        silent = 0;
        said.clear();
        status.setKeepScreenOn(true);
        mouthReady = false;
        mouth = new android.speech.tts.TextToSpeech(this, code -> ui.post(() -> {
            if (!talking || mouth == null) return;
            mouthReady = code == android.speech.tts.TextToSpeech.SUCCESS;
            listen();
        }));
    }

    private void stopTalk() {
        if (!talking) return;
        talking = false;
        talkRound++;
        stopService(new android.content.Intent(this, TalkService.class));
        if (siteVoice) {
            siteVoice = false;
            if (ai != null) ai.endVoice(AiProvider.id(getSharedPreferences("ytp", MODE_PRIVATE)));
        }
        aiGen++;                                        // drop any answer still being written
        busy = false;
        if (ear != null) { ear.destroy(); ear = null; }
        if (mouth != null) { mouth.stop(); mouth.shutdown(); mouth = null; }
        status.setKeepScreenOn(false);
        status.setText("Voice chat বন্ধ");
        if (micKey != null) { micKey.active = false; micKey.invalidate(); }
    }

    private void listen() {
        if (!talking) return;
        if (ear != null) ear.destroy();
        final int round = ++talkRound;
        ear = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
        ear.setRecognitionListener(new android.speech.RecognitionListener() {
            @Override public void onReadyForSpeech(android.os.Bundle b) { if (round == talkRound) status.setText("🎙 বলুন… (থামাতে mic চাপুন)"); }
            @Override public void onPartialResults(android.os.Bundle b) { }
            @Override public void onResults(android.os.Bundle b) {
                if (round != talkRound) return;
                java.util.ArrayList<String> l = b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (l == null || l.isEmpty() || l.get(0).trim().isEmpty()) { listen(); return; }
                silent = 0;
                answer(l.get(0).trim());
            }
            @Override public void onError(int code) {
                if (round != talkRound) return;
                if (++silent < 6) ui.postDelayed(() -> { if (round == talkRound) listen(); }, 300);
                else stopTalk();                        // nobody is talking
            }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float v) { }
            @Override public void onBufferReceived(byte[] x) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onEvent(int t, android.os.Bundle b) { }
        });
        if (micKey != null) { micKey.active = true; micKey.invalidate(); }
        ear.startListening(new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, voiceIsBn() ? "bn-BD" : "en-US"));
    }

    private void answer(String heard) {
        final ChatGptWeb a = ai;
        final String id = AiProvider.id(getSharedPreferences("ytp", MODE_PRIVATE));
        final String name = AiProvider.name(getSharedPreferences("ytp", MODE_PRIVATE));
        final int gen = ++aiGen;
        final String prompt = "We are having a spoken conversation; your answer will be read aloud. Reply in the language I speak, in one to three short sentences, plain words, no lists, symbols or emoji."
                + (said.isEmpty() ? "" : "\n\nSo far:\n" + android.text.TextUtils.join("\n", said)) + "\n\nMe: " + heard;
        busy = true;
        busySince = System.currentTimeMillis();
        status.setText(name + " typing…");
        new Thread(() -> {
            ChatGptWeb.Alive alive = () -> a == ai && gen == aiGen;
            String[] err = {""};
            String pe = null, rr = null;
            try { pe = a.prepare(id, alive); if (pe == null) rr = a.ask(id, prompt, err, alive); }
            catch (Throwable x) { pe = "AI error (" + x.getClass().getSimpleName() + ")"; }
            final String fail = pe, r = rr;
            ui.post(() -> {
                if (!talking || gen != aiGen) return;
                busy = false;
                if (fail != null || r == null || r.trim().isEmpty()) {
                    String why = fail != null ? fail : err[0];
                    stopTalk();
                    status.setText(why);
                    return;
                }
                said.add("Me: " + heard);
                said.add("You: " + r.trim());
                while (said.size() > 8) said.remove(0);
                finishWord();
                typeAi(r.trim());
                siteSpeak(id, r.replaceAll("[*#`_>]", "").trim());
            });
        }).start();
    }

    /** the AI site's own voice; the phone's voice only when the site offers none */
    private void siteSpeak(final String id, final String text) {
        final int round = talkRound;
        status.setText("🔊 " + (text.length() > 60 ? text.substring(0, 60) + "…" : text));
        ui.postDelayed(() -> {                           // the buttons under a new answer appear a moment later
            if (round != talkRound || ai == null) return;
            ai.readAloud(id, ok -> {
                if (round != talkRound) return;
                if (ok) waitForSound(round, text, 0, false, 0);
                else speak(text);
            });
        }, 900);
    }

    /** listens again once the site's sound has started and then stopped */
    private void waitForSound(final int round, final String text, final int ticks, final boolean heard, final int quietTicks) {
        if (round != talkRound) return;
        android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        boolean on = am != null && am.isMusicActive();
        if (!heard && !on && ticks > 24) { speak(text); return; }               // 12 s and no sound
        if (heard && !on && quietTicks >= 4) { listen(); return; }              // 2 s of silence: it has finished
        ui.postDelayed(() -> waitForSound(round, text, ticks + 1, heard || on, on ? 0 : quietTicks + 1), 500);
    }

    private void speak(String text) {
        status.setText("🔊 " + (text.length() > 60 ? text.substring(0, 60) + "…" : text));
        final int round = talkRound;
        java.util.Locale want = text.matches("(?s).*[\\u0980-\\u09FF].*") ? new java.util.Locale("bn", "BD") : java.util.Locale.US;
        if (!mouthReady || mouth == null || mouth.setLanguage(want) < 0) {      // no voice for this language on the phone
            status.setText(text);
            ui.postDelayed(() -> { if (round == talkRound) listen(); }, Math.min(12000, 2000 + text.length() * 60L));
            return;
        }
        mouth.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
            private void next() { ui.post(() -> { if (round == talkRound) listen(); }); }
            @Override public void onStart(String u) { }
            @Override public void onDone(String u) { next(); }
            @Override public void onError(String u) { next(); }
        });
        mouth.speak(text.length() > 3500 ? text.substring(0, 3500) : text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "talk");
    }

    @Override
    public void onFinishInputView(boolean finishing) {
        // voice chat goes on with the keyboard closed or another app open; the mic key or the notification stops it
        stopVoice();
        preview(null, false);
        super.onFinishInputView(finishing);
    }

    @Override
    public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
        // the box was emptied (sent) or the cursor was moved by hand: what is remembered no longer fits
        if (own != null && System.currentTimeMillis() - own.wrote > 700 && (ne == 0 || Math.abs(ns - os) > 1)) own.forget();
        autoCap();
        watchSent();
        if (word.length() == 0) suggest();
        if (word.length() > 0 && ce >= 0 && (ns != ce || ne != ce)) finishWord();     // the cursor was moved away
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (keys != null) { clips = false; emoji = false; toneOpen = false; toolsOpen = false; draw(); refreshBar(); }
        variants = null;
        lastBox = "";
        if (secret()) closeExtra();
        applySwitches();
        refreshMyButtons();
        String pkg = info == null ? null : info.packageName;
        boolean posts = "com.facebook.katana".equals(pkg) || "com.facebook.lite".equals(pkg);
        fbChat = pkg != null && (pkg.startsWith("com.whatsapp") || pkg.startsWith("org.telegram") || pkg.equals("org.thunderdog.challegram")
                || pkg.equals("com.facebook.orca") || pkg.equals("com.facebook.mlite"));
        if (fbRow != null) {
            fbRow.setVisibility(!secret() && (posts || fbChat) ? View.VISIBLE : View.GONE);
            fbGo.setText(fbLabel());
        }
        if (ai != null && !warm && !busy && info != null && ChatReader.isChatApp(info.packageName) && getSharedPreferences("ytp_reply", MODE_PRIVATE).getBoolean("prewarm", true)) {
            warm = true;                                       // open the AI page in the background, so the first reply is not slow
            final ChatGptWeb a = ai;
            final String id = AiProvider.id(getSharedPreferences("ytp", MODE_PRIVATE));
            new Thread(() -> { try { a.prepare(id, () -> a == ai); } catch (Throwable ignored) { } }).start();
        }
        if (!AiChatHost.exists() && !secret() && getSharedPreferences("ytp_reply", MODE_PRIVATE).getBoolean("prewarm", true)) {
            ui.postDelayed(() -> {                             // load the chat page's AI in the background once, so 💬 opens ready
                if (!AiChatHost.exists()) AiChatHost.prewarm(this, AiProvider.id(getSharedPreferences("ytp", MODE_PRIVATE)));
            }, 3000);
        }
        watchShots();
        checkImageClip();
    }

    @Override
    public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        if (own != null && !restarting) own.forget();
        word.setLength(0);
        if (!restarting) field++;
        shift = !caps && !bangla && info != null && info.inputType != 0 && getCurrentInputConnection() != null
                && getCurrentInputConnection().getCursorCapsMode(info.inputType) != 0;
        autoShift = shift;
    }

    private boolean secret() {
        EditorInfo e = getCurrentInputEditorInfo();
        if (e == null) return false;
        int cls = e.inputType & InputType.TYPE_MASK_CLASS, v = e.inputType & InputType.TYPE_MASK_VARIATION;
        if (cls == InputType.TYPE_CLASS_NUMBER) return v == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        return v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
    }

    /** 0 reply to the copied message, 1 polish, 2 to English, 3 to Bangla, 4 summary, 5 longer, 6 shorter, 7 emojis, 8 continue, 9 answer, 10 simple, 11 professional */
    private void run(int act, String tone) {
        final InputConnection c = getCurrentInputConnection();
        if (c == null) return;
        if (busy) {
            if (System.currentTimeMillis() - busySince > 45000) { aiGen++; busy = false; }      // stuck: give up and start again
            else { status.setText(AiProvider.name(getSharedPreferences("ytp", MODE_PRIVATE)) + " typing… ektu opekkha"); return; }
        }
        finishWord();
        if (secret()) { status.setText("Password box e AI bondho"); return; }
        CharSequence before = c.getTextBeforeCursor(2000, 0), after = c.getTextAfterCursor(2000, 0);
        final CharSequence picked = c.getSelectedText(0);
        final boolean part = act != 0 && picked != null && picked.toString().trim().length() > 0;     // a selection: only that part is changed
        final String typed = act == 16 ? "" : part ? picked.toString().trim() : ((before == null ? "" : before.toString()) + (after == null ? "" : after.toString())).trim();
        String text = act == 17 ? fbText : typed;
        boolean chat = false;
        EditorInfo ei = getCurrentInputEditorInfo();
        if (act == 0) ChatReader.refresh();
        if (act == 0 && ei != null && ei.packageName != null && ei.packageName.equals(ChatReader.app()) && !ChatReader.chat().isEmpty()) {
            text = ChatReader.chat();                  // the conversation on screen in the native chat app
            chat = true;
        } else if (act == 0) {
            ClipData d = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
            CharSequence clip = d == null || d.getItemCount() == 0 ? null : d.getItemAt(0).coerceToText(this);
            text = clip == null ? "" : clip.toString().trim();
        }
        if (act == 15 && text.isEmpty()) {          // own button on an empty box: work on the copied text
            ClipData d = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
            CharSequence clip = d == null || d.getItemCount() == 0 || d.getItemAt(0).getUri() != null ? null : d.getItemAt(0).coerceToText(this);
            text = clip == null ? "" : clip.toString().trim();
        }
        if (text.isEmpty() && act < 15) { status.setText(act == 0 ? (ChatReader.enabled() ? "Chat pailam na, message ta copy koro" : "Message copy koro, ba ✨ chepe dhore Chat-read on koro") : "Age box e kichu likho"); return; }
        final boolean longC = act == 0 && "LONG".equals(tone);
        if (longC && chat && !ChatReader.post().isEmpty()) text = "[The post, before the comments were opened]\n" + ChatReader.post() + "\n\n[On screen now: comments]\n" + text;
        final String boxHint = ChatReader.hint();
        final String feed = "Below is the text on my phone screen in " + ChatReader.appName() + ", from top to bottom: usually the page or person, the post, then the comments"
                + (boxHint.isEmpty() ? "" : ". The box I am typing in says: \"" + boxHint + "\" (if it names a person, I am replying to that person's comment)")
                + ". Write ONE short comment or reply I can post, that fits the post and the comment I am answering, in the language and script the comments use, friendly like a real person, no hashtags unless the post uses them.";
        final android.content.SharedPreferences rp = getSharedPreferences("ytp_reply", MODE_PRIVATE);
        final boolean boss = act == 0 && "BOSS".equals(tone);
        final boolean fight = act == 0 && "FIGHT".equals(tone);
        final boolean three = act == 0 && !longC && rp.getBoolean("three", true);
        final String prompt = (longC ? "Below is text from my phone screen: a post and possibly its comments. First understand the post and analyse what the commenters are saying (ignore buttons, names and other posts). Then write ONE new, detailed comment of my own, 6 to 10 sentences, that adds a point the others have not made, in the language and script the comments use. Do not show the analysis." : boss ? bossTask(rp, chat) : fight ? fightTask(chat) : act == 0 && chat && ChatReader.social() ? feed : act == 0 && chat ? "Below is a chat in " + ChatReader.appName() + " on my phone. \"Me\" is me and \"Them\" is the other person. Write ONE short reply I can send next, answering the latest message at the very bottom with the earlier messages in mind (ignore any text that is not part of this one conversation), in the language and script the chat uses, like a real person."
                : act == 0 ? "Write ONE short reply I can send to this message, in the same language and script, like a real person."
                : act == 1 ? "Fix the grammar and spelling of my message, keep its meaning and language."
                : act == 2 ? "Translate my message into natural English." : act == 3 ? "Translate my message into natural Bangla (Bangla script)."
                : act == 15 ? "Follow this instruction of mine and write the message I should send: " + tone + ". Any text below is what to work on."
                : act == 16 ? "The attached screenshot shows a chat or post on my phone. Write ONE short reply I can send to the latest message, in the same language and script it uses."
                : act == 17 && fbChat ? "Below is the chat on my screen (\"Me\" is me, \"Them\" is the others), and the attached picture (if any) is a screenshot of it; trust the picture for who said what. Write ONE reply I can send now, answering the latest message with the earlier ones in mind, including any photo or sticker shown. It must read like a person typing on a phone, not an AI: short, everyday words, the same language, script and level of politeness as the chat, no dashes, quotation marks or lists, no restating their message. Never invent facts, plans or promises for me. Tone (where it mentions a poster, it means the person I am chatting with): " + FB_TONES[rp.getInt("fb_tone", 0) % FB_TONES.length][1] + "."
                : act == 17 ? "Below is the text on my Facebook screen, and the attached picture (if any) is a screenshot of it. Read the whole post, look at any photo, and understand the mood. Write ONE comment that I will post under my own name. It must read like an ordinary person typed it quickly on a phone, not like an AI. So: one or two short sentences. React to one specific thing with a feeling, opinion or question. Do not summarise or repeat the post. Do not open with praise such as \"great post\" or \"অসাধারণ উদ্যোগ\". No balanced both-sides statements, no moral lesson, no closing good wishes. Use everyday spoken words, not bookish ones. No dashes, semicolons, quotation marks, bullet points or hashtags; at most one emoji and usually none. Use the language and script of the post. Never invent facts or experiences. Tone: " + FB_TONES[rp.getInt("fb_tone", 0) % FB_TONES.length][1] + "."
                : aiTask(act))
                + (act == 0 && tone != null && !boss && !longC && !fight ? " Tone of the reply: " + tone + "." : "") + styleExtras(rp, act)
                + (longC ? " The comment must be long and detailed even if an instruction above asks for a short one." : "")
                + (three ? " Give me THREE different replies that differ in wording and length. Output ONLY the three replies, separated by a line that contains only ###, with no numbering and no labels." : " Reply with ONLY the message text.") + "\n\n" + text;
        final String shot = act == 16 ? clipImage() : act == 17 ? fbShot : null;
        fbShot = null;
        if (act == 17 && shot == null && fbText.isEmpty()) { status.setText("Porte parlam na, abar chapo"); refreshBar(); return; }
        if (act == 16 && shot == null) { status.setText("Age ekta screenshot ba chhobi copy koro"); return; }
        busy = true;
        busySince = System.currentTimeMillis();
        status.setText(AiProvider.name(getSharedPreferences("ytp", MODE_PRIVATE)) + " typing…");
        finishWord();
        live = "";
        liveAt = field;
        liveOk = !part && !three && act != 14;
        final ChatGptWeb a = ai;
        final int at = field;
        SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        final String id = AiProvider.id(sp);
        final int gen = ++aiGen;
        new Thread(() -> {
            ChatGptWeb.Alive alive = () -> a == ai && gen == aiGen;
            String[] err = {""};
            String pe = null, rr = null;
            try { pe = a.prepare(id, alive); if (pe == null && shot != null) { String up = a.attachImage(id, shot, "image/jpeg", alive); if (act != 17) pe = up; } if (pe == null) rr = a.ask(id, prompt, err, alive, p -> showLive(a, gen, p)); }
            catch (Throwable x) { pe = "AI error (" + x.getClass().getSimpleName() + "), abar chapo"; }
            final String r = rr;
            final String e = pe != null ? pe : err[0];
            ui.post(() -> {
                if (gen == aiGen) { busy = false; clearLive(); }
                if (a != ai || gen != aiGen) return;
                InputConnection now = getCurrentInputConnection();
                if (r == null || r.trim().isEmpty()) { status.setText(e); return; }
                if (at != field || now == null) { status.setText("Box bodle geche, abar chapo"); return; }
                if (act == 14) {                          // tone check: never replaces the text by itself
                    if (r.trim().replace(".", "").equalsIgnoreCase("OK")) status.setText("✅ টোন ঠিক আছে");
                    else showVariants(java.util.Collections.singletonList(r.trim()), typed, part, at);
                    return;
                }
                if (three) {
                    java.util.List<String> v = new java.util.ArrayList<>();
                    for (String x : r.split("#{3,}")) { String y = x.trim(); if (!y.isEmpty() && v.size() < 3) v.add(y); }
                    if (v.size() >= 2) {
                        showVariants(v, typed, part, at);
                        return;
                    }
                }
                insertReply(r, typed, part, act);
            });
        }).start();
    }

    // ── English words in Bangla letters (voice typing and suggestions) ──
    private static final java.util.Map<String, String> EN2BN = new java.util.HashMap<>();
    static {
        String[] t = {"button:বাটন", "office:অফিস", "meeting:মিটিং", "update:আপডেট", "deadline:ডেডলাইন", "report:রিপোর্ট", "client:ক্লায়েন্ট", "payment:পেমেন্ট",
            "mobile:মোবাইল", "phone:ফোন", "message:মেসেজ", "call:কল", "video:ভিডিও", "photo:ফটো", "picture:পিকচার", "link:লিংক", "post:পোস্ট", "comment:কমেন্ট",
            "page:পেজ", "group:গ্রুপ", "facebook:ফেসবুক", "whatsapp:হোয়াটসঅ্যাপ", "youtube:ইউটিউব", "channel:চ্যানেল", "subscribe:সাবস্ক্রাইব", "like:লাইক",
            "share:শেয়ার", "online:অনলাইন", "offline:অফলাইন", "internet:ইন্টারনেট", "wifi:ওয়াইফাই", "network:নেটওয়ার্ক", "app:অ্যাপ", "application:অ্যাপ্লিকেশন",
            "software:সফটওয়্যার", "computer:কম্পিউটার", "laptop:ল্যাপটপ", "keyboard:কীবোর্ড", "mouse:মাউস", "screen:স্ক্রিন", "screenshot:স্ক্রিনশট",
            "download:ডাউনলোড", "upload:আপলোড", "install:ইনস্টল", "setting:সেটিং", "settings:সেটিংস", "password:পাসওয়ার্ড", "account:অ্যাকাউন্ট", "login:লগইন",
            "email:ইমেইল", "number:নম্বর", "problem:প্রবলেম", "solution:সলিউশন", "support:সাপোর্ট", "service:সার্ভিস", "customer:কাস্টমার", "order:অর্ডার",
            "delivery:ডেলিভারি", "product:প্রোডাক্ট", "price:প্রাইস", "offer:অফার", "discount:ডিসকাউন্ট", "bill:বিল", "money:মানি", "cash:ক্যাশ", "bank:ব্যাংক",
            "bkash:বিকাশ", "nagad:নগদ", "business:বিজনেস", "company:কোম্পানি", "manager:ম্যানেজার", "boss:বস", "staff:স্টাফ", "team:টিম", "work:ওয়ার্ক", "job:জব",
            "salary:স্যালারি", "leave:লিভ", "time:টাইম", "date:ডেট", "schedule:শিডিউল", "plan:প্ল্যান", "project:প্রজেক্ট", "task:টাস্ক", "priority:প্রায়োরিটি",
            "confirm:কনফার্ম", "cancel:ক্যানসেল", "request:রিকোয়েস্ট", "reply:রিপ্লাই", "send:সেন্ড", "ok:ওকে", "okay:ওকে", "sorry:সরি", "thanks:থ্যাঙ্কস",
            "thank:থ্যাঙ্ক", "please:প্লিজ", "hello:হ্যালো", "hi:হাই", "bye:বাই", "good:গুড", "nice:নাইস", "great:গ্রেট", "super:সুপার", "school:স্কুল",
            "college:কলেজ", "university:ইউনিভার্সিটি", "class:ক্লাস", "exam:এক্সাম", "result:রেজাল্ট", "marks:মার্কস", "student:স্টুডেন্ট", "teacher:টিচার",
            "book:বুক", "pen:পেন", "paper:পেপার", "table:টেবিল", "chair:চেয়ার", "bus:বাস", "car:কার", "train:ট্রেন", "ticket:টিকেট", "hotel:হোটেল",
            "restaurant:রেস্টুরেন্ট", "bike:বাইক", "ride:রাইড", "location:লোকেশন", "map:ম্যাপ", "address:অ্যাড্রেস", "game:গেম", "live:লাইভ", "voice:ভয়েস",
            "audio:অডিও", "song:সং", "free:ফ্রি", "premium:প্রিমিয়াম", "pro:প্রো", "plus:প্লাস", "version:ভার্সন", "error:এরর", "bug:বাগ", "fix:ফিক্স", "test:টেস্ট",
            "system:সিস্টেম", "server:সার্ভার", "data:ডাটা", "file:ফাইল", "folder:ফোল্ডার", "copy:কপি", "paste:পেস্ট", "delete:ডিলিট", "save:সেভ", "edit:এডিট",
            "search:সার্চ", "open:ওপেন", "close:ক্লোজ", "start:স্টার্ট", "stop:স্টপ", "next:নেক্সট", "back:ব্যাক", "home:হোম", "menu:মেনু", "profile:প্রোফাইল",
            "status:স্ট্যাটাস", "notification:নোটিফিকেশন", "camera:ক্যামেরা", "battery:ব্যাটারি", "charger:চার্জার", "charge:চার্জ", "sim:সিম", "recharge:রিচার্জ",
            "package:প্যাকেজ", "balance:ব্যালেন্স", "presentation:প্রেজেন্টেশন", "email:ইমেইল", "contact:কন্টাক্ট", "feedback:ফিডব্যাক", "review:রিভিউ",
            "follow:ফলো", "followup:ফলোআপ", "approve:অ্যাপ্রুভ", "approval:অ্যাপ্রুভাল", "target:টার্গেট", "sales:সেলস", "marketing:মার্কেটিং", "design:ডিজাইন",
            "video call:ভিডিও কল", "tips:টিপস", "trick:ট্রিক", "tutorial:টিউটোরিয়াল", "course:কোর্স", "class:ক্লাস", "online class:অনলাইন ক্লাস"};
        for (String x : t) { int i = x.indexOf(':'); EN2BN.put(x.substring(0, i), x.substring(i + 1)); }
    }

    /** voice typing in Bangla: English words that came out in English letters are written in Bangla letters */
    private static String bnizeVoice(String t) {
        StringBuilder out = new StringBuilder();
        for (String tok : t.split("(?<=\\s)|(?=\\s)")) {
            int a = 0, b = tok.length();
            while (a < b && !Character.isLetter(tok.charAt(a))) a++;
            while (b > a && !Character.isLetter(tok.charAt(b - 1))) b--;
            String core = tok.substring(a, b), bn = core.matches("[A-Za-z']+") ? EN2BN.get(core.toLowerCase(java.util.Locale.ROOT)) : null;
            out.append(bn == null ? tok : tok.substring(0, a) + bn + tok.substring(b));
        }
        return out.toString();
    }

    // ── Reply helpers: boss mode, style, three replies, deep read, learning how the person writes ──
    private String bossTask(android.content.SharedPreferences rp, boolean chat) {
        String me = rp.getString("boss_profile", "").trim();
        return "I am the boss (owner) of an office. Below is " + (chat ? "the conversation or screen" : "a message") + " involving one of my staff. Staff sometimes argue back, twist what was said, or make excuses. "
                + "Write ONE reply as the boss that keeps control of the conversation: calmly point out what is wrong or contradictory in what the staff said, do not accept excuses, say clearly what I expect next and ask them to confirm. "
                + "Be firm, confident, respectful and professional: no insults, no threats, no swearing, no humiliating, and no talk of firing or salary cuts. Do not invent deadlines, numbers or facts that are not in the text."
                + (chat && !ChatReader.social() ? " In the chat, \"Me\" is me (the boss) and \"Them\" is the staff." : "")
                + (me.isEmpty() ? "" : " About me and the office: " + me);
    }

    private String fightTask(boolean chat) {
        return "Someone is quarrelling with me. Below is " + (chat ? "the conversation or screen" : "their message")
                + ". Write ONE comeback I can send: sharp, confident and witty, answering their actual points and showing where they are wrong. "
                + "No swearing, slurs, threats, or attacks on their family, religion, looks or gender. Do not invent facts. Keep it short, in the same language and script they use."
                + (chat && !ChatReader.social() ? " In the chat, \"Me\" is me and \"Them\" is the person I am arguing with." : "");
    }

    private String styleExtras(android.content.SharedPreferences rp, int act) {
        if (act != 0 && act != 8 && act != 9 && act != 15 && act != 16 && act != 17) return "";
        StringBuilder x = new StringBuilder();
        if (rp.getBoolean("human", true))
            x.append(" Write like a real, educated Bangladeshi person typing on a phone: natural and to the point, never robotic. No \"Sure!\", \"Certainly\" or \"I hope this helps\", no bullet points or headings, no quotation marks around the reply, at most one emoji and only if it fits.");
        if (rp.getBoolean("mixed", true))
            x.append(" Mix Bangla and English the way educated Bangladeshis really talk: English for office and business words (meeting, update, deadline, follow up, confirm, report, priority, client, payment) and Bangla for the rest. Use the same script as the other person: Bangla letters if they write in Bangla letters, Roman letters (Banglish) if they write in Roman letters. If everything is in English, reply in simple English.");
        String prof = rp.getString("profile", "").trim();
        if (rp.getBoolean("use_profile", true) && !prof.isEmpty())
            x.append(" About me and my page or business (use it only when it fits, never invent facts, prices or numbers that are not written here): ").append(prof);
        String sm = rp.getString("samples", "");
        if (rp.getBoolean("learn_style", true) && !sm.isEmpty()) {
            x.append(" Examples of how I usually write (copy the style, length, word choice and emoji habits, not the content):");
            for (String m : sm.split("\u0001")) if (!m.isEmpty()) x.append("\n- ").append(m.replace('\n', ' '));
            x.append("\n");
        }
        return x.toString();
    }

    private void insertReply(String r, String typed, boolean part, int act) {
        InputConnection now = getCurrentInputConnection();
        if (now == null) return;
        boolean add = act == 8 || act == 9;               // continue / answer: written after the text, nothing is removed
        String out = (add && !typed.isEmpty() ? (act == 9 ? "\n" : " ") : "") + r.trim();
        if (!add && !part && !typed.isEmpty()) now.deleteSurroundingText(2000, 2000);   // the draft replaces what is in the box
        now.commitText(out, 1);
        lastAi = out;
        lastOrig = add ? "" : typed;
        ownEdit = System.currentTimeMillis();
        status.setText("Hoye geche. Dekhe nijei Send koro");
    }

    private void showVariants(java.util.List<String> v, String typed, boolean part, int at) {
        variants = v;
        varTyped = typed;
        varPart = part;
        varField = at;
        varShown = null;
        status.setText("");
        for (int i = 0; i < 3; i++) {
            TextView t = (TextView) varRow.getChildAt(i);
            t.setVisibility(i < v.size() ? View.VISIBLE : View.GONE);
            if (i < v.size()) t.setText(v.get(i));
        }
        refreshBar();
    }

    /** a tap puts that reply in the box; tapping another one swaps it, so the three can be compared */
    private void useVariant(int i) {
        if (variants == null || i >= variants.size()) return;
        InputConnection c = getCurrentInputConnection();
        if (c == null || varField != field) { variants = null; status.setText("Box bodle geche, abar chapo"); refreshBar(); return; }
        String r = variants.get(i).trim();
        if (varShown == null) insertReply(r, varTyped, varPart, 0);
        else {
            CharSequence b = c.getTextBeforeCursor(varShown.length(), 0);
            if (b == null || !b.toString().equals(varShown)) { variants = null; status.setText("Text bodle geche"); refreshBar(); return; }
            c.deleteSurroundingText(varShown.length(), 0);
            c.commitText(r, 1);
            lastAi = r;
            ownEdit = System.currentTimeMillis();
        }
        varShown = r;
        for (int k = 0; k < 3; k++) varRow.getChildAt(k).setBackground(face(k == i ? 0xFF5B6A8F : 0xFF3C3D40, 7));
        refreshBar();
    }

    private void applySwitches() {
        android.content.SharedPreferences rp = getSharedPreferences("ytp_reply", MODE_PRIVATE);
        if (bossBtn != null) bossBtn.setVisibility(rp.getBoolean("boss_btn", true) ? View.VISIBLE : View.GONE);
        if (deepBtn != null) deepBtn.setVisibility(rp.getBoolean("deep", true) ? View.VISIBLE : View.GONE);
        if (aiModeBtn != null) aiModeBtn.setVisibility(rp.getBoolean("ai_mode", true) ? View.VISIBLE : View.GONE);
        if (postBtn != null) postBtn.setVisibility(rp.getBoolean("post_btn", true) ? View.VISIBLE : View.GONE);
        if (!rp.getBoolean("ai_mode", true) && aiPanel != null) closeExtra();
    }

    private void deepRead() {
        if (!ChatReader.enabled()) {
            status.setText("Accessibility e “Chat reader” on koro");
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        status.setText("📖 Poro-chi, ektu opekkha…");
        ChatReader.deepRead(n -> ui.post(() -> status.setText(n == 0 ? "Kichu pelam na" : "📖 " + n + " line pelam. Ebar ✨ Reply chapo")));
    }

    /** a message that vanished from the box in one step in a chat app was sent: keep it as an example of how the person writes */
    private void watchSent() {
        InputConnection c = getCurrentInputConnection();
        if (aiPanel != null || filesPanel != null || c == null || secret()) return;
        CharSequence b = c.getTextBeforeCursor(300, 0), a = c.getTextAfterCursor(300, 0);
        String now = ((b == null ? "" : b.toString()) + (a == null ? "" : a.toString())).trim();
        EditorInfo e = getCurrentInputEditorInfo();
        if (now.isEmpty() && lastBox.length() >= 6 && System.currentTimeMillis() - ownEdit > 2500 && e != null && ChatReader.isChatApp(e.packageName)
                && !lastBox.startsWith("..")) {
            android.content.SharedPreferences rp = getSharedPreferences("ytp_reply", MODE_PRIVATE);
            if (rp.getBoolean("learn_style", true)) {
                java.util.List<String> l = new java.util.ArrayList<>(java.util.Arrays.asList(rp.getString("samples", "").split("\u0001")));
                l.remove("");
                l.remove(lastBox);
                l.add(lastBox);
                while (l.size() > 15) l.remove(0);
                rp.edit().putString("samples", android.text.TextUtils.join("\u0001", l)).apply();
            }
        }
        lastBox = now;
    }

    private String live = "";                    // the unfinished answer now sitting in the box
    private boolean liveOk;
    private int liveAt;

    /** the answer is typed into the box while it is still being written */
    private void showLive(final ChatGptWeb a, final int gen, final String p) {
        ui.post(() -> {
            if (a != ai || gen != aiGen || !busy) return;
            InputConnection c = getCurrentInputConnection();
            String t = p.trim();
            if (!liveOk || c == null || liveAt != field || t.isEmpty()) return;
            if (!live.isEmpty()) {                               // the person typed or moved meanwhile: leave the box alone
                CharSequence b = c.getTextBeforeCursor(live.length(), 0);
                if (b == null || !b.toString().equals(live)) { c.finishComposingText(); liveOk = false; live = ""; return; }
            }
            ownEdit = System.currentTimeMillis();
            c.setComposingText(t, 1);
            live = t;
        });
    }

    /** takes the unfinished text out again, so the final answer goes in the usual way (or nothing stays after an error) */
    private void clearLive() {
        InputConnection c = getCurrentInputConnection();
        if (c != null && !live.isEmpty() && liveAt == field) {
            ownEdit = System.currentTimeMillis();
            CharSequence b = c.getTextBeforeCursor(live.length(), 0);
            if (b != null && b.toString().equals(live)) {
                c.setComposingText("", 1);
                c.finishComposingText();
                CharSequence left = c.getTextBeforeCursor(live.length(), 0);
                if (left != null && left.toString().equals(live)) c.deleteSurroundingText(live.length(), 0);
            }
        }
        live = "";
        liveOk = false;
    }

    /** hold Enter: what is typed in the box (with any attached picture or file) goes to the AI, and the answer takes its place */
    private void askBox() {
        finishWord();
        final InputConnection c = getCurrentInputConnection();
        if (c == null || secret()) return;
        CharSequence bc = c.getTextBeforeCursor(4000, 0), ac = c.getTextAfterCursor(4000, 0);
        final String before = bc == null ? "" : bc.toString(), after = ac == null ? "" : ac.toString();
        final String line = before + after;
        final String q = line.trim();
        if (q.isEmpty() && AttachActivity.held(this) == null) { status.setText("Age kichu likhun ba 📎 diye file din, tarpor Enter chepe dhorun"); refreshBar(); return; }
        if (busy) {
            if (System.currentTimeMillis() - busySince > 45000) { aiGen++; busy = false; }
            else { status.setText(AiProvider.name(getSharedPreferences("ytp", MODE_PRIVATE)) + " typing… ektu opekkha"); return; }
        }
        c.deleteSurroundingText(before.length(), after.length());          // the question is removed, the answer takes its place
        final String prompt = "Answer the question below directly and briefly, in the same language and script the question is written in. No greeting, no introduction, no markdown symbols - just the answer.\n\n" + (q.isEmpty() ? "Look at the attached file or picture and tell me what matters in it, in Bangla." : q);
        busy = true;
        busySince = System.currentTimeMillis();
        status.setText(AiProvider.name(getSharedPreferences("ytp", MODE_PRIVATE)) + " typing…");
        final ChatGptWeb a = ai;
        final int at = field;
        SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        final String id = AiProvider.id(sp);
        final int gen = ++aiGen;
        live = "";
        liveAt = field;
        liveOk = true;
        final String[] file = AttachActivity.held(this);
        new Thread(() -> {
            ChatGptWeb.Alive alive = () -> a == ai && gen == aiGen;
            String[] err = {""};
            String pe = null, rr = null;
            try { pe = a.prepare(id, alive); if (pe == null && file != null) pe = a.attachFile(id, file[0], file[1], file[2], alive); if (pe == null) rr = a.ask(id, prompt, err, alive, p -> showLive(a, gen, p)); }
            catch (Throwable x) { pe = "AI error (" + x.getClass().getSimpleName() + "), abar chapo"; }
            final String r = rr;
            final String e = pe != null ? pe : err[0];
            ui.post(() -> {
                if (gen == aiGen) { busy = false; clearLive(); }
                if (a != ai || gen != aiGen) return;
                InputConnection now = getCurrentInputConnection();
                if (now == null || at != field) { status.setText("Box bodle geche, abar chapo"); return; }
                if (r == null || r.trim().isEmpty()) { now.commitText(line, 1); status.setText(e); return; }   // failed: the typed line comes back
                if (file != null) AttachActivity.clear(this);
                String out = r.trim();
                now.commitText(out, 1);
                if (id.equals("gemini") && !GeminiApi.key(this).isEmpty()) { AiFiles.API.add(new String[]{"me", q}); AiFiles.API.add(new String[]{"ai", out}); }
                lastAi = out;
                lastOrig = "";
                status.setText("Uttor hoye geche");
            });
        }).start();
    }

    @Override
    public void onDestroy() {
        stopTalk();
        talkHost = null;
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).removePrimaryClipChangedListener(clipWatch);
        if (shots != null) getContentResolver().unregisterContentObserver(shots);
        closeExtra();
        if (rootView != null) AiChatHost.leaveHome(rootView);
        ai = null;
        super.onDestroy();
    }
}
