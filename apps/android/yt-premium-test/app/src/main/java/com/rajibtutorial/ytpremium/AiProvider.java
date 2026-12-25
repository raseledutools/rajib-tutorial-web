package com.rajibtutorial.ytpremium;

import android.content.SharedPreferences;

/** Which AI the hidden WebView talks to: ChatGPT, Gemini or Claude. One setting shared by Facebook, WhatsApp and Telegram. */
final class AiProvider {
    static final String KEY = "aiProvider";
    static final String[][] ALL = {
        {"chatgpt", "ChatGPT"}, {"gemini", "Gemini"}, {"claude", "Claude"},
        {"chatgpt2", "ChatGPT ২"}, {"gemini2", "Gemini ২"}, {"claude2", "Claude ২"}      // a second login of the same AI, kept apart in its own WebView profile
    };

    /** the AI behind an id: "claude2" is Claude with another account */
    static String base(String id) { return id.endsWith("2") ? id.substring(0, id.length() - 1) : id; }

    /** can this phone's WebView keep two logins of one site apart? (needs a fairly recent Android System WebView) */
    static boolean multi() {
        try { return androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.MULTI_PROFILE); }
        catch (Throwable t) { return false; }
    }

    /** the choices to show: the second accounts only when the phone can really keep them apart */
    static java.util.List<String[]> list() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (String[] a : ALL) if (multi() || !a[0].endsWith("2")) out.add(a);
        return out;
    }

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
