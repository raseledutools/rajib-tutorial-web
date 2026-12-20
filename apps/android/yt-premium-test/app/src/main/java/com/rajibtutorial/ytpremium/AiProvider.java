package com.rajibtutorial.ytpremium;

import android.content.SharedPreferences;

/** Which AI the hidden WebView talks to: ChatGPT, Gemini or Claude. One setting shared by Facebook, WhatsApp and Telegram. */
final class AiProvider {
    static final String KEY = "aiProvider";
    static final String[][] ALL = {
        {"chatgpt", "ChatGPT"}, {"gemini", "Gemini"}, {"claude", "Claude"}
    };

    private AiProvider() { }

    static String id(SharedPreferences sp) {
        String v = sp.getString(KEY, "chatgpt");
        for (String[] a : ALL) if (a[0].equals(v)) return v;
        return "chatgpt";
    }

    static String name(SharedPreferences sp) {
        String v = id(sp);
        for (String[] a : ALL) if (a[0].equals(v)) return a[1];
        return "ChatGPT";
    }
}
