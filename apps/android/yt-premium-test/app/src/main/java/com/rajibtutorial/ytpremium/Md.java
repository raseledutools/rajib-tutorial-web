package com.rajibtutorial.ytpremium;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns the light markdown the page scanner produces (**bold**, *italic*, `code`, # headings, > quotes, lists, links) into styled text. */
final class Md {
    private Md() { }

    /** the AI sites draw some icons with private-use characters that no phone font has: they show as broken boxes */
    static String clean(String s) {
        return s == null ? "" : s.replaceAll("[\\uE000-\\uF8FF\\uFFFD\\u200B-\\u200F\\uFEFF]", "").replaceAll("[ \\t]{2,}", " ").trim();
    }

    private static final Pattern INLINE = Pattern.compile("\\*\\*(.+?)\\*\\*|`([^`\\n]+)`|~~(.+?)~~|\\[([^\\]]+)\\]\\((https?://[^)\\s]+)\\)|(?<![\\w*])\\*([^*\\n]+?)\\*(?![\\w*])");

    static CharSequence render(Context c, String md, int linkColor) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        String[] lines = clean0(md).split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            int start = out.length();
            int level = 0;
            while (level < l.length() && level < 6 && l.charAt(level) == '#') level++;
            if (level > 0 && l.length() > level && l.charAt(level) == ' ') {
                inline(out, l.substring(level + 1), linkColor);
                out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(level == 1 ? 1.4f : level == 2 ? 1.25f : 1.1f), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (l.startsWith("> ")) {
                inline(out, l.substring(2), linkColor);
                out.setSpan(new LeadingMarginSpan.Standard(Ui.dp(c, 14)), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(0xFFB7B5AD), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new StyleSpan(Typeface.ITALIC), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (l.equals("---")) {
                out.append("────────────");
                out.setSpan(new ForegroundColorSpan(0xFF5A5954), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                int indent = 0;
                while (indent < l.length() && l.charAt(indent) == ' ') indent++;
                String body = l.substring(indent);
                boolean item = body.startsWith("• ") || body.matches("^\\d+\\. .*");
                inline(out, body, linkColor);
                if (item) {
                    int first = Ui.dp(c, 6 + indent * 5), rest = Ui.dp(c, 22 + indent * 5);
                    out.setSpan(new LeadingMarginSpan.Standard(first, rest), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            if (i < lines.length - 1) out.append('\n');
        }
        return out;
    }

    private static String clean0(String s) {
        return s.replaceAll("[\\uE000-\\uF8FF\\uFFFD\\u200B-\\u200F\\uFEFF]", "");
    }

    private static void inline(SpannableStringBuilder out, String s, int linkColor) {
        Matcher m = INLINE.matcher(s);
        int at = 0;
        while (m.find()) {
            out.append(s, at, m.start());
            int from = out.length();
            if (m.group(1) != null) {
                out.append(m.group(1));
                out.setSpan(new StyleSpan(Typeface.BOLD), from, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(2) != null) {
                out.append(m.group(2));
                out.setSpan(new TypefaceSpan("monospace"), from, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new android.text.style.ForegroundColorSpan(0xFF6FA8EA), from, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new BackgroundColorSpan(0xFF2C2C2C), from, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(0xFFF2B8A2), from, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(0.92f), from, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(3) != null) {
                out.append(m.group(3));
                out.setSpan(new StrikethroughSpan(), from, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(4) != null) {
                out.append(m.group(4));
                out.setSpan(new URLSpan(m.group(5)), from, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(linkColor), from, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                out.append(m.group(6));
                out.setSpan(new StyleSpan(Typeface.ITALIC), from, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            at = m.end();
        }
        out.append(s, at, s.length());
    }
}
