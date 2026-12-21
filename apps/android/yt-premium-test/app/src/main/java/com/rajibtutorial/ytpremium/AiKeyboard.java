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
    private long lastShift;
    private int field;                       // changes when the person moves to another text box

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
        key(bar, "✨ Reply", 1.4f, v -> run(0)).setBackground(Ui.round(this, 0xFF5B3FD6, 20));
        key(bar, "🪄", 1f, v -> run(1));
        key(bar, "📋", 1f, v -> paste());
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
        t.setBackground(Ui.round(this, 0xFF3C3D40, 7));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, weight);
        p.setMargins(Ui.dp(this, 2), Ui.dp(this, 3), Ui.dp(this, 2), Ui.dp(this, 3));
        r.addView(t, p);
        t.setHapticFeedbackEnabled(true);
        t.setOnClickListener(v -> { v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); l.onClick(v); });
        return t;
    }

    private void draw() {
        keys.removeAllViews();
        if (emoji) { drawEmoji(); return; }
        String[] rows = symbols ? new String[]{"1234567890", "@#৳_&-+()/", "*\"':;!?=%"} : new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        for (int i = 0; i < 3; i++) {
            LinearLayout r = row(keys);
            if (i == 1 && !symbols) r.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
            if (i == 2) key(r, caps ? "⇪" : "⇧", 1.5f, v -> shiftKey()).setBackground(Ui.round(this, shift || caps ? 0xFF8AB4F8 : 0xFF55565A, 7));
            int n = 0;
            for (char c : rows[i].toCharArray()) {
                final String x = (shift || caps) && !symbols ? String.valueOf(Character.toUpperCase(c)) : String.valueOf(c);
                TextView t = key(r, x, 1f, v -> { type(x); if (shift) { shift = false; draw(); } });
                if (i == 0 && !symbols) {                          // hold the top row for digits
                    final String d = String.valueOf((n + 1) % 10);
                    t.setOnLongClickListener(v -> { commit(d); return true; });
                }
                n++;
            }
            if (i == 2) repeat(key(r, "⌫", 1.5f, v -> { }));
        }
        LinearLayout r = row(keys);
        key(r, symbols ? "ABC" : "?১২৩", 1.5f, v -> { symbols = !symbols; draw(); });
        key(r, "☺", 1f, v -> { finishWord(); emoji = true; draw(); });
        key(r, "🌐", 1f, v -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker());
        key(r, bangla ? "বাংলা" : "English", 4f, v -> commit(" ")).setOnLongClickListener(v -> { toggleLang(); return true; });
        key(r, bangla ? "EN" : "বাং", 1f, v -> toggleLang());
        key(r, bangla ? "।" : ".", 1f, v -> commit(bangla ? "।" : "."));
        key(r, "↵", 1.5f, v -> { finishWord(); if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER); })
                .setBackground(Ui.round(this, 0xFF5B7FD6, 20));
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
            if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) { erase(); ui.postDelayed(again, 400); }
            else if (e.getAction() == android.view.MotionEvent.ACTION_UP || e.getAction() == android.view.MotionEvent.ACTION_CANCEL) ui.removeCallbacks(again);
            return true;
        });
    }

    private void erase() {
        InputConnection c = getCurrentInputConnection();
        if (word.length() > 0 && c != null) {
            word.setLength(word.length() - 1);
            c.setComposingText(Phonetic.convert(word.toString()), 1);
            if (word.length() == 0) c.finishComposingText();
        } else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
    }

    private void type(String x) {
        InputConnection c = getCurrentInputConnection();
        if (c == null) return;
        if (bangla && !symbols && !secret() && Character.isLetter(x.charAt(0))) {
            word.append(x);
            c.setComposingText(Phonetic.convert(word.toString()), 1);
        } else commit(x);
    }

    private void commit(String x) {
        finishWord();
        InputConnection c = getCurrentInputConnection();
        if (c != null) c.commitText(x, 1);
    }

    private void finishWord() {
        InputConnection c = getCurrentInputConnection();
        if (word.length() > 0 && c != null) c.finishComposingText();
        word.setLength(0);
    }

    private void toggleLang() { finishWord(); bangla = !bangla; draw(); }

    private void paste() {
        ClipData d = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
        CharSequence t = d == null || d.getItemCount() == 0 ? null : d.getItemAt(0).coerceToText(this);
        if (t != null) commit(t.toString());
    }

    /** hands over to the phone's voice typing keyboard (Google), which switches back when done */
    private void voice() {
        finishWord();
        InputMethodManager m = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (android.os.Build.VERSION.SDK_INT >= 28)
            for (android.view.inputmethod.InputMethodInfo i : m.getEnabledInputMethodList())
                for (android.view.inputmethod.InputMethodSubtype t : m.getEnabledInputMethodSubtypeList(i, true))
                    if ("voice".equals(t.getMode())) { switchInputMethod(i.getId()); return; }
        status.setText("Voice typing paini. Google voice typing on koro");
    }

    @Override
    public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
        if (word.length() > 0 && (ns != ce || ne != ce)) finishWord();     // the cursor was moved away
    }

    @Override
    public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        word.setLength(0);
        if (!restarting) field++;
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
        if (ai != null) { ai.destroy(); ai = null; }
        super.onDestroy();
    }
}
