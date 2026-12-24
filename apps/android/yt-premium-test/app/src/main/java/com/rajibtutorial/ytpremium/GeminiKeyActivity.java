package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;

/** Asks for the person's own Gemini API key; it stays on this phone. */
public class GeminiKeyActivity extends Activity {
    static final String PREF = "gemKey";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final EditText in = new EditText(this);
        in.setHint("API key paste করুন");
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
                .setTitle("Gemini API key")
                .setMessage("aistudio.google.com/apikey থেকে নিন। Key শুধু এই ফোনে থাকবে।")
                .setView(in)
                .setPositiveButton("Save", (d, w) -> getSharedPreferences("ytp", MODE_PRIVATE).edit()
                        .putString(PREF, in.getText().toString().trim()).apply())
                .setNegativeButton("Cancel", null)
                .setOnDismissListener(d -> finish())
                .show();
    }
}
