package com.rajibtutorial.ytpremium;

import android.view.KeyEvent;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;

/**
 * For typing into this app's own pages. The keyboard and the page share one UI thread, so asking the page
 * what is in the box makes each wait for the other (the keyboard seems to hang). Nothing is asked here:
 * the text typed through the keyboard is remembered instead, and writes go to the page as usual.
 */
final class OwnAppConnection extends InputConnectionWrapper {
    final InputConnection base;
    private final StringBuilder typed = new StringBuilder();
    private int composing;                       // length of the still-changing word at the end of typed
    long wrote;

    OwnAppConnection(InputConnection base) {
        super(base, false);
        this.base = base;
    }

    void forget() { typed.setLength(0); composing = 0; }

    private void put(CharSequence t, boolean stillChanging) {
        typed.setLength(Math.max(0, typed.length() - composing));
        typed.append(t);
        composing = stillChanging ? t.length() : 0;
        if (typed.length() > 4000) typed.delete(0, typed.length() - 3000);
        wrote = System.currentTimeMillis();
    }

    @Override public boolean commitText(CharSequence t, int at) { put(t, false); return super.commitText(t, at); }

    @Override public boolean setComposingText(CharSequence t, int at) { put(t, true); return super.setComposingText(t, at); }

    @Override public boolean finishComposingText() { composing = 0; return super.finishComposingText(); }

    @Override public boolean deleteSurroundingText(int before, int after) {
        typed.setLength(Math.max(0, typed.length() - before));
        composing = Math.min(composing, typed.length());
        wrote = System.currentTimeMillis();
        return super.deleteSurroundingText(before, after);
    }

    @Override public boolean sendKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_DEL && typed.length() > 0) typed.setLength(typed.length() - 1);
            else if (e.getKeyCode() == KeyEvent.KEYCODE_ENTER) forget();
            wrote = System.currentTimeMillis();
        }
        return super.sendKeyEvent(e);
    }

    @Override public boolean performEditorAction(int a) { forget(); return super.performEditorAction(a); }

    // the questions, answered without the page
    @Override public CharSequence getTextBeforeCursor(int n, int flags) { return typed.substring(Math.max(0, typed.length() - n)); }
    @Override public CharSequence getTextAfterCursor(int n, int flags) { return ""; }
    @Override public CharSequence getSelectedText(int flags) { return null; }
    @Override public int getCursorCapsMode(int reqModes) { return 0; }
    @Override public ExtractedText getExtractedText(ExtractedTextRequest r, int flags) { return null; }
}
