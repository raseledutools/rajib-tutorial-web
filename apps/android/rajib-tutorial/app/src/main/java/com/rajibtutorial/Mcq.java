package com.rajibtutorial;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MCQ text format the admin pastes (blank line between questions is recommended):
 *
 *   1. Question text
 *   A) option   B) option   C) option   D) option     (one per line; A-F or ক-চ)
 *   Ans: B                                            (or উত্তর: খ)
 *   Exp: optional explanation                         (or ব্যাখ্যা:)
 */
final class Mcq {
    static final class Q {
        String q = "";
        List<String> opts = new ArrayList<>();
        int ans = -1;
        String exp = "";
    }

    static final class Result {
        final List<Q> ok = new ArrayList<>();
        final List<String> problems = new ArrayList<>();
    }

    static final String SAMPLE = "1. প্রশ্ন এখানে লিখুন\nA) অপশন ১\nB) অপশন ২\nC) অপশন ৩\nD) অপশন ৪\nAns: B\nExp: ব্যাখ্যা (ঐচ্ছিক)\n\n2. Next question…\nA) …\nB) …\nAns: A";

    private static final Pattern NUM = Pattern.compile("^\\s*(?:Q(?:uestion)?\\s*)?[0-9০-৯]+\\s*[.)।:\\-]\\s*(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern OPT = Pattern.compile("^\\s*\\(?([A-Fa-fক-চ])\\s*[.)\\]:]\\s*(.+)$");
    private static final Pattern ANS = Pattern.compile("^\\s*(?:Ans(?:wer)?|উত্তর|সঠিক(?:\\s*উত্তর)?)\\s*[:=\\-]\\s*\\(?\\s*([A-Fa-fক-চ1-6১-৬])\\s*\\)?.*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXP = Pattern.compile("^\\s*(?:Exp(?:lanation)?|ব্যাখ্যা)\\s*[:\\-]\\s*(.*)$", Pattern.CASE_INSENSITIVE);

    static int letterIndex(String s) {
        if (s == null || s.isEmpty()) return -1;
        char c = Character.toUpperCase(s.charAt(0));
        if (c >= 'A' && c <= 'F') return c - 'A';
        if (c >= 'ক' && c <= 'চ') return c - 'ক';
        if (c >= '1' && c <= '6') return c - '1';
        if (c >= '১' && c <= '৬') return c - '১';
        return -1;
    }

    static String letter(int i) { return String.valueOf((char) ('A' + i)); }

    static Result parse(String text) {
        Result r = new Result();
        Q cur = null;
        int n = 0;
        boolean blank = false;
        String[] lines = (text == null ? "" : text).replace("\r", "").split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) { blank = true; continue; }
            Matcher m;
            if (cur != null && (m = ANS.matcher(line)).matches()) { cur.ans = letterIndex(m.group(1)); blank = false; continue; }
            if (cur != null && (m = EXP.matcher(line)).matches()) { cur.exp = m.group(1).trim(); blank = false; continue; }
            if (cur != null && cur.ans < 0 && cur.opts.size() < 6 && (m = OPT.matcher(line)).matches()) {
                cur.opts.add(m.group(2).trim());
                blank = false;
                continue;
            }
            boolean isNum = NUM.matcher(line).matches();
            if (cur != null && cur.ans >= 0 && !cur.exp.isEmpty() && !blank && !isNum) { cur.exp += " " + line; continue; }
            boolean startNew = cur == null || (!cur.opts.isEmpty() && (isNum || blank || cur.ans >= 0));
            if (startNew) {
                if (cur != null) finish(r, cur, ++n);
                cur = new Q();
                Matcher nm = NUM.matcher(line);
                cur.q = nm.matches() ? nm.group(1).trim() : line;
            } else if (cur.opts.isEmpty()) {
                cur.q += "\n" + line;
            } else {
                int last = cur.opts.size() - 1;
                cur.opts.set(last, cur.opts.get(last) + " " + line);
            }
            blank = false;
        }
        if (cur != null) finish(r, cur, ++n);
        return r;
    }

    private static void finish(Result r, Q q, int n) {
        if (q.opts.size() < 2) r.problems.add("Question " + n + ": needs at least 2 options (A) …  B) …)");
        else if (q.ans < 0 || q.ans >= q.opts.size()) r.problems.add("Question " + n + ": correct answer missing — add a line like “Ans: B”");
        else r.ok.add(q);
    }
}
