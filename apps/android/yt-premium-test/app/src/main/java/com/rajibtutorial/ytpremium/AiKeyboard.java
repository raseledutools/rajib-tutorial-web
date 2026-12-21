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
    private LinearLayout keys;
    private TextView status;
    private boolean shift, caps, symbols, emoji, bangla, busy;
    private final StringBuilder word = new StringBuilder();   // roman letters of the Bangla word being typed
    private long lastShift, lastSpace;
    private boolean clips;                    // clipboard panel open
    private LinearLayout sug;
    private ClipboardManager.OnPrimaryClipChangedListener clipWatch;
    private static final String SEP = "\u0001";
    private static final String SEED = "the to and you that is for it of in on are with this have be not but what all can will just ok okay yes no please thank thanks hello good morning night how where when why today tomorrow bhai ami tumi apni kemon achi ache bhalo kothay korbo hobe jabo asbo ekhon pore "
        + "আমি তুমি আপনি ভাই কেমন আছি আছেন ভালো কোথায় করবো হবে যাবো আসবো এখন পরে ধন্যবাদ ঠিক আচ্ছা না হ্যাঁ আজ কাল আমার তোমার আপনার";
    private int field;                       // changes when the person moves to another text box

    @Override
    public void onCreate() {
        super.onCreate();
        clipWatch = this::saveClip;
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).addPrimaryClipChangedListener(clipWatch);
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
        if (d == null || d.getItemCount() == 0 || secret()) return;
        android.os.PersistableBundle ex = d.getDescription() == null ? null : d.getDescription().getExtras();
        if (ex != null && ex.getBoolean("android.content.extra.IS_SENSITIVE")) return;
        CharSequence t = d.getItemAt(0).coerceToText(this);
        if (t == null || t.toString().trim().isEmpty() || t.length() > 2000) return;
        java.util.List<String> h = history();
        h.remove(t.toString());
        h.add(0, t.toString());
        store().edit().putString("clips", android.text.TextUtils.join(SEP, h.subList(0, Math.min(10, h.size())))).apply();
    }

    private void drawClips() {
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        final java.util.List<String> pins = pinned();
        java.util.List<String> h = new java.util.ArrayList<>(pins);
        for (String x : history()) if (!pins.contains(x)) h.add(x);
        if (h.isEmpty()) key(row(list), "Ekhono kichu copy koroni", 1f, v -> { });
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
        keys.addView(scroll, new LinearLayout.LayoutParams(-1, Ui.dp(this, 138)));
        LinearLayout r = row(keys);
        key(r, "ABC", 1f, v -> { clips = false; draw(); });
        key(r, "🗑 Muche dao (pin thakbe)", 2f, v -> { store().edit().remove("clips").apply(); draw(); });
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

    private final Runnable later = this::showSuggestions;

    private void suggest() {
        ui.removeCallbacks(later);
        ui.postDelayed(later, 120);
    }

    private void showSuggestions() {
        if (sug == null) return;
        for (int i = 0; i < sug.getChildCount(); i++) sug.getChildAt(i).setVisibility(View.INVISIBLE);
        final String w = word.length() > 0 ? Phonetic.convert(word.toString()) : lastWord();
        if (w.isEmpty() || secret()) return;
        final String low = w.toLowerCase(java.util.Locale.ROOT);
        final java.util.Map<String, ?> mine = getSharedPreferences("ytp_kb_words", MODE_PRIVATE).getAll();
        java.util.List<String> found = new java.util.ArrayList<>();
        for (String x : mine.keySet()) if (x.startsWith(low) && !x.equals(low)) found.add(x);
        java.util.Collections.sort(found, (a, b) -> (Integer) mine.get(b) - (Integer) mine.get(a));
        for (String x : SEED.split(" ")) if (x.startsWith(low) && !x.equals(low) && !found.contains(x)) found.add(x);
        for (int i = 0; i < Math.min(3, found.size()); i++) {
            String x = found.get(i);
            final String shown = Character.isUpperCase(w.charAt(0)) ? Character.toUpperCase(x.charAt(0)) + x.substring(1) : x;
            TextView t = i < sug.getChildCount() ? (TextView) sug.getChildAt(i) : key(sug, "", 1f, v -> { });
            t.setText(shown);
            t.setVisibility(View.VISIBLE);
            t.setOnClickListener(v -> pick(shown));
        }
    }

    private void pick(String x) {
        InputConnection c = getCurrentInputConnection();
        if (c == null) return;
        if (word.length() == 0) c.deleteSurroundingText(lastWord().length(), 0);
        c.commitText(x + " ", 1);                       // replaces the Bangla word being composed, if any
        word.setLength(0);
        learn(x);
        suggest();
    }

    /** slide on the space bar to move the cursor */
    private void slide(TextView space) {
        final float[] x = {0};
        final boolean[] moved = {false};
        space.setOnTouchListener((v, e) -> {
            if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) { x[0] = e.getX(); moved[0] = false; return false; }
            float dx = e.getX() - x[0];
            int step = Ui.dp(this, 14);
            if (e.getAction() == android.view.MotionEvent.ACTION_MOVE && Math.abs(dx) > (moved[0] ? step : Ui.dp(this, 42))) {
                moved[0] = true;
                v.cancelLongPress();
                finishWord();
                sendDownUpKeyEvents(dx > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
                x[0] = e.getX();
                return true;
            }
            if (e.getAction() == android.view.MotionEvent.ACTION_UP && moved[0]) { v.setPressed(false); v.cancelLongPress(); return true; }
            return moved[0];
        });
    }

    @Override
    public View onCreateInputView() {
        if (ai != null) ai.destroy();
        FrameLayout root = new FrameLayout(this);
        FrameLayout web = new FrameLayout(this), popup = new FrameLayout(this);
        popup.setVisibility(View.GONE);
        LinearLayout board = new LinearLayout(this);
        board.setOrientation(LinearLayout.VERTICAL);
        board.setBackgroundColor(0xFF1F2022);      // opaque: hides the AI page working behind it
        board.setPadding(Ui.dp(this, 3), Ui.dp(this, 4), Ui.dp(this, 3), Ui.dp(this, 8));
        root.addView(web, new FrameLayout.LayoutParams(-1, Ui.dp(this, 270)));
        root.addView(board, new FrameLayout.LayoutParams(-1, -2));
        ai = new ChatGptWeb(this, web, popup);

        LinearLayout bar = row(board);
        key(bar, "✨ Reply", 1.4f, v -> run(0)).setBackground(face(0xFF5B3FD6, 20));
        key(bar, "🪄", 1f, v -> run(1));
        key(bar, "📋", 1f, v -> { finishWord(); saveClip(); clips = !clips; emoji = false; draw(); });
        key(bar, "EN", 1f, v -> run(2));
        key(bar, "অনু", 1f, v -> run(3));
        key(bar, "⚙", 1f, v -> startActivity(new android.content.Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)));
        key(bar, "🎤", 1f, v -> voice());
        status = new TextView(this);
        status.setTextColor(0xFFB9B3E6);
        status.setTextSize(12);
        status.setGravity(Gravity.CENTER);
        status.setText("Reply: age message ta copy koro");
        board.addView(status, new LinearLayout.LayoutParams(-1, -2));
        sug = new LinearLayout(this);
        board.addView(sug, new LinearLayout.LayoutParams(-1, Ui.dp(this, 36)));
        keys = new LinearLayout(this);
        keys.setOrientation(LinearLayout.VERTICAL);
        board.addView(keys, new LinearLayout.LayoutParams(-1, -2));
        draw();
        return root;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        parent.addView(r, new LinearLayout.LayoutParams(-1, Ui.dp(this, 46)));
        return r;
    }

    private TextView key(LinearLayout r, String label, float weight, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(label.length() > 1 ? 14 : 20);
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
        return new android.graphics.drawable.InsetDrawable(Ui.round(this, color, radius), Ui.dp(this, 2), Ui.dp(this, 3), Ui.dp(this, 2), Ui.dp(this, 3));
    }

    // 4. fast typing: when the next key goes down before the last one is lifted, type the last one first
    private View held;

    private void flush() {
        View v = held;
        if (v != null && v.isPressed()) { v.performClick(); v.setTag(Boolean.TRUE); }
        held = null;
    }

    private final View.OnTouchListener roll = (v, e) -> {
        if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) { flush(); v.setTag(null); held = v; }
        return false;
    };

    private void draw() {
        keys.removeAllViews();
        if (clips) { drawClips(); return; }
        if (emoji) { drawEmoji(); return; }
        String[] rows = symbols ? new String[]{"1234567890", "@#৳_&-+()/", "*\"':;!?=%"} : new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        for (int i = 0; i < 3; i++) {
            LinearLayout r = row(keys);
            if (i == 1 && !symbols) r.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
            if (i == 2) key(r, caps ? "⇪" : "⇧", 1.5f, v -> shiftKey()).setBackground(face(shift || caps ? 0xFF8AB4F8 : 0xFF55565A, 7));
            int n = 0;
            for (char c : rows[i].toCharArray()) {
                final String x = (shift || caps) && !symbols ? String.valueOf(Character.toUpperCase(c)) : String.valueOf(c);
                TextView t = key(r, x, 1f, v -> {
                    if (v.getTag() != null) { v.setTag(null); return; }        // already typed by flush()
                    held = null;
                    type(((TextView) v).getText().toString());
                    if (shift) { shift = false; lower(); }
                });
                t.setOnTouchListener(roll);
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
        key(r, symbols ? "ABC" : "?১২৩", 1.5f, v -> { symbols = !symbols; draw(); });
        key(r, "☺", 1f, v -> { finishWord(); emoji = true; draw(); });
        key(r, "🌐", 1f, v -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker());
        TextView space = key(r, bangla ? "বাংলা" : "English", 4f, v -> space());
        space.setOnLongClickListener(v -> { toggleLang(); return true; });
        slide(space);
        key(r, bangla ? "EN" : "বাং", 1f, v -> toggleLang());
        key(r, bangla ? "।" : ".", 1f, v -> commit(bangla ? "।" : "."));
        key(r, "↵", 1.5f, v -> { finishWord(); if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER); })
                .setBackground(face(0xFF5B7FD6, 20));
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
        if (!ok) { status.setText("Ei box image ney na"); return; }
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
        long now = System.currentTimeMillis();
        InputConnection c = getCurrentInputConnection();
        CharSequence b = c == null || word.length() > 0 ? null : c.getTextBeforeCursor(2, 0);
        if (now - lastSpace < 400 && b != null && b.length() == 2 && b.charAt(1) == ' ' && Character.isLetterOrDigit(b.charAt(0))) {
            c.deleteSurroundingText(1, 0);
            commit(bangla ? "। " : ". ");
            lastSpace = 0;
        } else {
            commit(" ");
            lastSpace = now;
        }
    }

    private void drawEmoji() {
        String[] rows = {"😀 😂 🤣 😊 😍 🥰 😘 😎", "🤔 😅 😭 😢 😡 🥺 😴 🤗", "👍 👎 🙏 👏 💪 🤝 👌 ✌", "❤ 💔 🔥 ✨ 🎉 🌹 ☕ ✅"};
        for (String line : rows) {
            LinearLayout r = row(keys);
            for (final String e : line.split(" ")) key(r, e, 1f, v -> commit(e));
        }
        LinearLayout r = row(keys);
        key(r, "ABC", 1f, v -> { emoji = false; draw(); });
        repeat(key(r, "⌫", 1f, v -> { }));
    }

    private void lower() {
        for (int i = 0; i < 3 && i < keys.getChildCount(); i++) {
            LinearLayout r = (LinearLayout) keys.getChildAt(i);
            for (int j = 0; j < r.getChildCount(); j++) {
                TextView t = (TextView) r.getChildAt(j);
                String x = t.getText().toString();
                if (x.length() == 1 && Character.isUpperCase(x.charAt(0))) t.setText(x.toLowerCase(java.util.Locale.ROOT));
            }
        }
        if (keys.getChildCount() > 2) ((LinearLayout) keys.getChildAt(2)).getChildAt(0).setBackground(face(0xFF55565A, 7));
    }

    private void shiftKey() {
        long now = System.currentTimeMillis();
        if (caps) { caps = false; shift = false; }
        else if (shift && now - lastShift < 350) { caps = true; shift = false; }
        else shift = !shift;
        lastShift = now;
        draw();
    }

    /** backspace: one delete on touch, keeps deleting while held */
    private void repeat(final TextView t) {
        final Runnable again = new Runnable() { @Override public void run() { erase(); ui.postDelayed(this, 60); } };
        t.setOnTouchListener((v, e) -> {
            if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) { v.setPressed(true); erase(); ui.postDelayed(again, 400); }
            else if (e.getAction() == android.view.MotionEvent.ACTION_UP || e.getAction() == android.view.MotionEvent.ACTION_CANCEL) { v.setPressed(false); ui.removeCallbacks(again); }
            return true;
        });
    }

    private void erase() {
        InputConnection c = getCurrentInputConnection();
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
        if (bangla && !symbols && !secret() && Character.isLetter(x.charAt(0))) {
            word.append(x);
            c.setComposingText(Phonetic.convert(word.toString()), 1);
            suggest();
        } else commit(x);
    }

    private void commit(String x) {
        boolean letter = x.length() == 1 && Character.isLetter(x.charAt(0));
        String done = letter ? "" : word.length() > 0 ? Phonetic.convert(word.toString()) : lastWord();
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

    private void toggleLang() { stopVoice(); finishWord(); bangla = !bangla; draw(); }

    private android.speech.SpeechRecognizer mic;

    /** listens inside the keyboard (the phone's speech engine does the recognising), Bangla or English like the keyboard */
    private void voice() {
        finishWord();
        if (mic != null) { stopVoice(); status.setText("Voice bondho"); return; }
        if (secret()) { status.setText("Password box e voice bondho"); return; }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            startActivity(new android.content.Intent(this, MicPermActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) { status.setText("Ei phone e speech engine paini"); return; }
        final String lang = bangla ? "bn-BD" : "en-US";
        final int at = field;
        mic = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
        mic.setRecognitionListener(new android.speech.RecognitionListener() {
            private String first(android.os.Bundle b) {
                java.util.ArrayList<String> l = b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                return l == null || l.isEmpty() ? "" : l.get(0);
            }
            @Override public void onReadyForSpeech(android.os.Bundle b) { status.setText(bangla ? "🎙 বলুন… (থামাতে আবার চাপুন)" : "🎙 Speak… (tap again to stop)"); }
            @Override public void onPartialResults(android.os.Bundle b) {
                InputConnection c = getCurrentInputConnection();
                String t = first(b);
                if (c != null && at == field && !t.isEmpty()) c.setComposingText(t, 1);
            }
            @Override public void onResults(android.os.Bundle b) {
                InputConnection c = getCurrentInputConnection();
                String t = first(b);
                if (c != null && at == field && !t.isEmpty()) c.commitText(t + " ", 1);
                stopVoice();
                status.setText("");
            }
            @Override public void onError(int code) { stopVoice(); status.setText("Voice dhorte pareni (" + code + "), abar chapo"); }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float v) { }
            @Override public void onBufferReceived(byte[] x) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onEvent(int t, android.os.Bundle b) { }
        });
        mic.startListening(new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, lang)
                .putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true));
    }

    private void stopVoice() {
        if (mic == null) return;
        InputConnection c = getCurrentInputConnection();
        if (c != null) c.finishComposingText();       // keep what was already heard
        mic.destroy();
        mic = null;
    }

    @Override
    public void onFinishInputView(boolean finishing) {
        stopVoice();
        super.onFinishInputView(finishing);
    }

    @Override
    public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
        if (word.length() == 0) suggest();
        if (word.length() > 0 && ce >= 0 && (ns != ce || ne != ce)) finishWord();     // the cursor was moved away
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (keys != null) { clips = false; emoji = false; draw(); }
    }

    @Override
    public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        word.setLength(0);
        if (!restarting) field++;
        shift = !caps && !bangla && info != null && info.inputType != 0 && getCurrentInputConnection() != null
                && getCurrentInputConnection().getCursorCapsMode(info.inputType) != 0;
    }

    private boolean secret() {
        EditorInfo e = getCurrentInputEditorInfo();
        if (e == null) return false;
        int cls = e.inputType & InputType.TYPE_MASK_CLASS, v = e.inputType & InputType.TYPE_MASK_VARIATION;
        if (cls == InputType.TYPE_CLASS_NUMBER) return v == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        return v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
    }

    /** 0 reply to the copied message, 1 polish, 2 to English, 3 to Bangla */
    private void run(int act) {
        final InputConnection c = getCurrentInputConnection();
        if (c == null || busy) return;
        finishWord();
        if (secret()) { status.setText("Password box e AI bondho"); return; }
        CharSequence before = c.getTextBeforeCursor(2000, 0), after = c.getTextAfterCursor(2000, 0);
        final String typed = ((before == null ? "" : before.toString()) + (after == null ? "" : after.toString())).trim();
        String text = typed;
        if (act == 0) {
            ClipData d = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
            CharSequence clip = d == null || d.getItemCount() == 0 ? null : d.getItemAt(0).coerceToText(this);
            text = clip == null ? "" : clip.toString().trim();
        }
        if (text.isEmpty()) { status.setText(act == 0 ? "Age message ta copy koro" : "Age box e kichu likho"); return; }
        final String prompt = (act == 0 ? "Write ONE short reply I can send to this message, in the same language and script, like a real person."
                : act == 1 ? "Fix the grammar and spelling of my message, keep its meaning and language."
                : act == 2 ? "Translate my message into natural English." : "Translate my message into natural Bangla (Bangla script).")
                + " Reply with ONLY the message text.\n\n" + text;
        busy = true;
        status.setText("AI bhabche…");
        final ChatGptWeb a = ai;
        final int at = field;
        SharedPreferences sp = getSharedPreferences("ytp", MODE_PRIVATE);
        final String id = AiProvider.id(sp);
        new Thread(() -> {
            ChatGptWeb.Alive alive = () -> a == ai;
            String[] err = {""};
            String pe = a.prepare(id, alive);
            final String r = pe == null ? a.ask(id, prompt, err, alive) : null;
            final String e = pe != null ? pe : err[0];
            ui.post(() -> {
                busy = false;
                if (a != ai) return;
                InputConnection now = getCurrentInputConnection();
                if (r == null || r.trim().isEmpty()) { status.setText(e); return; }
                if (at != field || now == null) { status.setText("Box bodle geche, abar chapo"); return; }
                if (!typed.isEmpty()) now.deleteSurroundingText(2000, 2000);   // the draft replaces what is in the box
                now.commitText(r.trim(), 1);
                status.setText("Hoye geche. Dekhe nijei Send koro");
            });
        }).start();
    }

    @Override
    public void onDestroy() {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).removePrimaryClipChangedListener(clipWatch);
        if (ai != null) { ai.destroy(); ai = null; }
        super.onDestroy();
    }
}
