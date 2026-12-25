package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.os.Build;

/** Open-licence fonts of the chat screen; Bengali uses the serif Bengali face where the phone allows chaining. */
final class ChatFonts {
    private ChatFonts() { }
    static Typeface serif, sans, mono;

    static void load(Context c) {
        if (serif != null) return;
        serif = make(c, "serif", "serif");
        sans = make(c, "sans", "sans-serif");
        mono = make(c, "mono", "monospace");
    }

    private static Typeface make(Context c, String name, String fallback) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                Font main = new Font.Builder(c.getAssets(), "fonts/" + name + ".ttf").build();
                Font bn = new Font.Builder(c.getAssets(), "fonts/bn.ttf").build();
                return new Typeface.CustomFallbackBuilder(new FontFamily.Builder(main).build())
                        .addCustomFallback(new FontFamily.Builder(bn).build())
                        .setSystemFallback(fallback).build();
            }
            return Typeface.createFromAsset(c.getAssets(), "fonts/" + name + ".ttf");
        } catch (Exception e) {
            return Typeface.create(fallback, Typeface.NORMAL);
        }
    }
}
