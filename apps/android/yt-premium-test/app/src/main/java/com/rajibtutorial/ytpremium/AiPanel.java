package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.text.Editable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Keyboard AI mode: Claude and ChatGPT shown together above the keys; the keys type into the highlighted one. */
final class AiPanel extends LinearLayout {
    interface Host {
        void beforeSwitch();               // finish the word being composed
        void toChat(String text);          // put text into the app's own box
        void close();
        void note(String text);
    }

    private static final String[] IDS = {"claude", "chatgpt"};
    private static final String[] NAMES = {"Claude", "ChatGPT"};

    private final Host host;
    private final ChatGptWeb[] web = new ChatGptWeb[2];
    private final Box[] box = new Box[2];
    private final FrameLayout[] frame = new FrameLayout[2];
    private final TextView[] tab = new TextView[2];
    private int active;
    private boolean single;

    /** a text buffer that the keyboard edits like any text box; every change is copied into the page */
    private final class Box extends BaseInputConnection {
        private final int i;
        private int batch;

        Box(View v, int i) { super(v, true); this.i = i; }

        private boolean sync(boolean ok) {
            Editable e = getEditable();
            if (batch == 0 && e != null) web[i].mirror(IDS[i], e.toString());
            return ok;
        }

        @Override public boolean commitText(CharSequence t, int p) { return sync(super.commitText(t, p)); }
        @Override public boolean setComposingText(CharSequence t, int p) { return sync(super.setComposingText(t, p)); }
        @Override public boolean deleteSurroundingText(int a, int b) { return sync(super.deleteSurroundingText(a, b)); }
        @Override public boolean beginBatchEdit() { batch++; return true; }
        @Override public boolean endBatchEdit() { if (batch > 0) batch--; sync(true); return batch > 0; }
        @Override public boolean performEditorAction(int action) { send(); return true; }

        @Override public boolean sendKeyEvent(KeyEvent k) {
            if (k.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (k.getKeyCode() == KeyEvent.KEYCODE_ENTER) send();
            else if (k.getKeyCode() == KeyEvent.KEYCODE_DEL) {
                Editable e = getEditable();
                if (e == null || e.length() == 0) return true;
                int end = android.text.Selection.getSelectionEnd(e), start = android.text.Selection.getSelectionStart(e);
                if (end < 0) end = start = e.length();
                if (start != end) e.delete(Math.min(start, end), Math.max(start, end));
                else if (end > 0) e.delete(Character.offsetByCodePoints(e, end, -1), end);
                sync(true);
            }
            return true;
        }

        void clear() {
            Editable e = getEditable();
            if (e != null) e.clear();
        }
    }

    AiPanel(Context c, Host h) {
        super(c);
        host = h;
        setOrientation(VERTICAL);

        LinearLayout head = new LinearLayout(c);
        for (int i = 0; i < 2; i++) {
            final int k = i;
            tab[i] = button(head, NAMES[i], 1.6f, v -> select(k));
        }
        button(head, "⤢", 0.7f, v -> { single = !single; arrange(); });
        button(head, "➤", 0.8f, v -> send());
        button(head, "⧉", 0.8f, v -> web[active].lastReply(IDS[active], r -> {
            if (r.trim().isEmpty()) host.note("Ekhono kono uttor nei");
            else host.toChat(r.trim());
        }));
        button(head, "🔑", 0.8f, v -> c.startActivity(new Intent(c, AiLoginActivity.class)
                .putExtra("id", IDS[active]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        button(head, "✕", 0.7f, v -> host.close());
        addView(head, new LayoutParams(-1, Ui.dp(c, 34)));

        FrameLayout popup = new FrameLayout(c);
        popup.setVisibility(GONE);
        for (int i = 0; i < 2; i++) {
            frame[i] = new FrameLayout(c);
            frame[i].setPadding(Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2), Ui.dp(c, 2));
            FrameLayout layer = new FrameLayout(c);
            frame[i].addView(layer, new FrameLayout.LayoutParams(-1, -1));
            web[i] = new ChatGptWeb(c, layer, popup);
            web[i].ensureWeb(web[i].site(IDS[i]));
            box[i] = new Box(layer, i);
            addView(frame[i], new LayoutParams(-1, 0, 1f));
        }
        arrange();
    }

    private TextView button(LinearLayout r, String label, float weight, OnClickListener l) {
        TextView t = new TextView(getContext());
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(l);
        r.addView(t, new LayoutParams(0, -1, weight));
        return t;
    }

    private void select(int i) {
        if (i == active) return;
        host.beforeSwitch();
        active = i;
        arrange();
    }

    private void arrange() {
        for (int i = 0; i < 2; i++) {
            boolean on = i == active;
            tab[i].setBackground(Ui.round(getContext(), on ? 0xFF5B6A8F : 0xFF3C3D40, 8));
            frame[i].setBackgroundColor(on ? 0xFF8AB4F8 : 0xFF1F2022);
            frame[i].setVisibility(single && !on ? GONE : VISIBLE);
            LayoutParams p = (LayoutParams) frame[i].getLayoutParams();
            p.weight = on ? 1.7f : 1f;
            frame[i].setLayoutParams(p);
        }
    }

    InputConnection input() { return box[active]; }

    void send() {
        host.beforeSwitch();
        final int i = active;
        web[i].pressSend(IDS[i], ok -> {
            if (ok) box[i].clear();
            else host.note(NAMES[i] + " e login nei, 🔑 chapo");
        });
    }

    void release() {
        for (ChatGptWeb w : web) w.destroy();
    }
}
