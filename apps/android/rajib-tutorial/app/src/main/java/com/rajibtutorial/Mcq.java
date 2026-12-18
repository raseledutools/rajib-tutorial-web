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

    /** Sample of the .txt file the admin uploads (one question per line, answer = option number starting from 0). */
    static final String SAMPLE_FILE = "BWDB MCQ Questions\n১. প্রশ্ন এখানে|অপশন ১|অপশন ২|অপশন ৩|অপশন ৪|1\n২. পরের প্রশ্ন|অপশন ১|অপশন ২|অপশন ৩|অপশন ৪|0\n\nশেষের সংখ্যা = সঠিক উত্তর (0 = প্রথম অপশন, 1 = দ্বিতীয় …)";

    private static final Pattern DIGITS = Pattern.compile("^[0-9০-৯]+$");

    private static int num(String s) {
        int v = 0;
        for (char c : s.toCharArray()) v = v * 10 + (c >= '০' && c <= '৯' ? c - '০' : c - '0');
        return v;
    }

    /** True when the text is in the one-line "question|opt|opt|opt|opt|answer" file format. */
    static boolean isPipe(String text) {
        if (text == null) return false;
        for (String raw : text.replace("\r", "").split("\n")) {
            String[] p = raw.split("\\|", -1);
            if (p.length >= 4 && DIGITS.matcher(p[p.length - 1].trim()).matches()) return true;
        }
        return false;
    }

    /** question|option|option|option|option|answerIndex — header lines without “|” are ignored. */
    private static Result parsePipe(String text) {
        Result r = new Result();
        List<Q> all = new ArrayList<>();
        int maxOpts = 0, minAns = Integer.MAX_VALUE, n = 0, bad = 0;
        final List<Integer> optCounts = new ArrayList<>();
        String t = text.replace("\uFEFF", "").replace("\r", "");
        for (String raw : t.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.indexOf('|') < 0) continue;
            String[] p = line.split("\\|", -1);
            n++;
            if (p.length < 4 || !DIGITS.matcher(p[p.length - 1].trim()).matches()) {
                r.problems.add("Line " + n + ": use  question|option|option|…|answer-number");
                all.add(null); optCounts.add(0);
                continue;
            }
            Q q = new Q();
            Matcher nm = NUM.matcher(p[0].trim());
            q.q = nm.matches() ? nm.group(1).trim() : p[0].trim();
            for (int i = 1; i < p.length - 1; i++) if (!p[i].trim().isEmpty()) q.opts.add(p[i].trim());
            q.ans = num(p[p.length - 1].trim());
            all.add(q); optCounts.add(q.opts.size());
            maxOpts = Math.max(maxOpts, q.opts.size());
            minAns = Math.min(minAns, q.ans);
        }
        // answers numbered from 1 instead of 0? (no 0 anywhere and one equals the option count)
        boolean oneBased = false;
        if (minAns >= 1) for (Q q : all) if (q != null && q.ans == q.opts.size()) { oneBased = true; break; }
        int idx = 0;
        for (Q q : all) {
            idx++;
            if (q == null) continue;
            if (oneBased) q.ans -= 1;
            if (q.q.isEmpty()) r.problems.add("Question " + idx + ": the question text is empty");
            else if (q.opts.size() < 2) r.problems.add("Question " + idx + ": needs at least 2 options");
            else if (q.ans < 0 || q.ans >= q.opts.size()) r.problems.add("Question " + idx + ": answer number must be between 0 and " + (q.opts.size() - 1));
            else r.ok.add(q);
        }
        return r;
    }

    /** First non-empty line of a file without “|” (e.g. “BWDB MCQ Questions”) — used as a title suggestion. */
    static String header(String text) {
        if (text == null) return "";
        for (String raw : text.replace("\uFEFF", "").replace("\r", "").split("\n")) {
            String l = raw.trim();
            if (l.isEmpty()) continue;
            return l.indexOf('|') < 0 ? l : "";
        }
        return "";
    }

    static Result parse(String text) {
        if (isPipe(text)) return parsePipe(text);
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
