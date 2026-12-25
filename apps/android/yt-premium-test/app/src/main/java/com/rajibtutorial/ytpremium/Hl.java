package com.rajibtutorial.ytpremium;

import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Light syntax colours for code blocks: comments, strings, numbers, keywords. */
final class Hl {
    private Hl() { }

    private static final int COMMENT = 0xFF8B949E, STRING = 0xFFA5D6A7, NUMBER = 0xFF79C0FF, KEYWORD = 0xFFFF8A7A, TAG = 0xFF7EE0C8;
    private static final String KW = "abstract|as|async|await|break|case|catch|class|const|continue|def|default|del|do|elif|else|enum|except|export|extends|false|final|finally|fn|for|from|function|"
            + "global|if|implements|import|in|instanceof|interface|is|lambda|let|match|new|nil|none|None|not|null|of|or|and|package|pass|private|protected|public|raise|return|self|static|struct|"
            + "super|switch|this|throw|throws|true|True|False|try|type|typeof|undefined|use|val|var|void|while|with|yield|echo|fi|then|done|SELECT|FROM|WHERE|INSERT|UPDATE|DELETE|CREATE|TABLE|JOIN|ORDER|GROUP|BY";
    private static final Pattern C_LIKE = build("//[^\\n]*|/\\*[\\s\\S]*?\\*/|<!--[\\s\\S]*?-->");
    private static final Pattern HASH_LIKE = build("#[^\\n]*");

    private static Pattern build(String comment) {
        return Pattern.compile("(" + comment + ")|(\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'|`(?:\\\\.|[^`\\\\])*`)|(\\b\\d+(?:\\.\\d+)?\\b)|(\\b(?:" + KW + ")\\b)|(</?[a-zA-Z][\\w-]*)");
    }

    static CharSequence color(String src, String lang) {
        SpannableString out = new SpannableString(src);
        if (src.length() > 20000) return out;
        String l = lang == null ? "" : lang.toLowerCase();
        boolean hash = l.equals("python") || l.equals("py") || l.equals("bash") || l.equals("sh") || l.equals("shell") || l.equals("yaml") || l.equals("yml")
                || l.equals("ruby") || l.equals("rb") || l.equals("r") || l.equals("toml") || l.equals("ini") || l.equals("dockerfile") || l.equals("perl");
        Matcher m = (hash ? HASH_LIKE : C_LIKE).matcher(src);
        while (m.find()) {
            int c = m.group(1) != null ? COMMENT : m.group(2) != null ? STRING : m.group(3) != null ? NUMBER : m.group(4) != null ? KEYWORD : TAG;
            out.setSpan(new ForegroundColorSpan(c), m.start(), m.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return out;
    }
}
