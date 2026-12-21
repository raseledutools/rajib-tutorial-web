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
    private boolean shift, symbols, busy;
    private int field;                       // changes when the person moves to another text box

    @Override
    public View onCreateInputView() {
        if (ai != null) ai.destroy();
        FrameLayout root = new FrameLayout(this);
        FrameLayout web = new FrameLayout(this), popup = new FrameLayout(this);
        popup.setVisibility(View.GONE);
        LinearLayout board = new LinearLayout(this);
        board.setOrientation(LinearLayout.VERTICAL);
        board.setBackgroundColor(0xFF17132B);      // opaque: hides the AI page working behind it
        board.setPadding(Ui.dp(this, 3), Ui.dp(this, 4), Ui.dp(this, 3), Ui.dp(this, 8));
        root.addView(web, new FrameLayout.LayoutParams(-1, Ui.dp(this, 270)));
        root.addView(board, new FrameLayout.LayoutParams(-1, -2));
        ai = new ChatGptWeb(this, web, popup);

        LinearLayout bar = row(board);
        key(bar, "✨ Reply", 1.3f, v -> run(0));
        key(bar, "🪄 Polish", 1.3f, v -> run(1));
        key(bar, "🌐 English", 1.3f, v -> run(2));
        key(bar, "বাংলা", 1f, v -> run(3));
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

    private void key(LinearLayout r, String label, float weight, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(label.length() > 1 ? 14 : 20);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(this, 0xFF2F2853, 8));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, weight);
        p.setMargins(Ui.dp(this, 2), Ui.dp(this, 3), Ui.dp(this, 2), Ui.dp(this, 3));
        r.addView(t, p);
    }

    private void draw() {
        keys.removeAllViews();
        String[] rows = symbols ? new String[]{"1234567890", "@#৳_&-+()/", "*\"':;!?।"} : new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        for (int i = 0; i < 3; i++) {
            LinearLayout r = row(keys);
            if (i == 2) key(r, "⇧", 1.5f, v -> { shift = !shift; draw(); });
            for (char c : rows[i].toCharArray()) {
                final String s = shift && !symbols ? String.valueOf(Character.toUpperCase(c)) : String.valueOf(c);
                key(r, s, 1f, v -> { type(s); if (shift) { shift = false; draw(); } });
            }
            if (i == 2) key(r, "⌫", 1.5f, v -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL));
        }
        LinearLayout r = row(keys);
        key(r, symbols ? "ABC" : "?123", 1.5f, v -> { symbols = !symbols; draw(); });
        key(r, "⌨", 1f, v -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker());
        key(r, ",", 1f, v -> type(","));
        key(r, "space", 4f, v -> type(" "));
        key(r, ".", 1f, v -> type("."));
        key(r, "⏎", 1.5f, v -> { if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER); });
    }

    private void type(String s) {
        InputConnection c = getCurrentInputConnection();
        if (c != null) c.commitText(s, 1);
    }

    @Override
    public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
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
