package com.rajibtutorial;

import java.util.ArrayList;
import java.util.List;

/**
 * Data behind the Live Exam tab and the Packages page.
 * Today the app only knows ONE exam (Store.live.exam*); once the admin panel for exams / packages is built,
 * fill {@link #exams()} and {@link #packages()} from there and the screens need no change.
 */
final class ExamData {
    static final int LIVE = 0, UPCOMING = 1, PREVIOUS = 2;

    static final class Exam {
        String id = "", title = "", subtitle = "", category = "", time = "", url = "", pkgId = "", type = "link";
        String subject = "", topic = "", section = "", dept = "";
        long startAt = 0, endAt = 0;
        int total = 0;
        boolean free = true;
        int status = LIVE;
        int minutes = 0, questions = 0;
    }

    static final class Pkg {
        String id = "", title = "", url = "", section = "", dept = "";
        int price = 0, examCount = 0, mcqCount = 0, writtenCount = 0;
    }

    static List<Exam> exams() {
        List<Exam> out = new ArrayList<>();
        String url = Store.safeUrl(Store.live.examUrl);
        if (!url.isEmpty()) {
            Exam e = new Exam();
            e.id = "live_exam";
            e.title = Store.live.examTitle.isEmpty() ? "Live Exam" : Store.live.examTitle;
            e.time = Store.live.examTime;
            e.url = url;
            out.add(e);
        }
        for (Store.Resource p : Store.xpkgs()) {
            if (Store.SEC_RECENT.equals(p.section)) continue;      // Recent Held Question Bank has its own screens
            for (Store.XExam x : p.exams) {
                Exam e = new Exam();
                e.id = x.id;
                e.title = x.title;
                e.subtitle = !x.subtitle.isEmpty() ? x.subtitle : "mcq".equals(x.type) ? "MCQ exam · take it in the app" : "written".equals(x.type) ? "Written exam · upload your answer photos" : "";
                e.pkgId = p.id;
                e.type = x.type;
                e.category = p.title;
                e.section = p.section;
                e.dept = p.dept;
                e.startAt = x.startAt;
                e.endAt = x.endAt;
                e.total = x.total;
                e.subject = x.subject;
                e.topic = x.topic;
                e.time = x.when();
                e.url = Store.safeUrl(x.url);
                e.free = x.free;
                e.status = x.st();
                e.minutes = x.minutes;
                e.questions = x.questions;
                out.add(e);
            }
        }
        return out;
    }

    /** Normal packages (no section). */
    static List<Pkg> packages() { return packages(""); }

    /** Packages of one section: "" = normal, Store.SEC_DEPT, Store.SEC_NONDEPT. */
    static List<Pkg> packages(String section) {
        List<Pkg> out = new ArrayList<>();
        for (Store.Resource r : Store.xpkgs()) {
            if (!section.equals(r.section)) continue;
            Pkg p = new Pkg();
            p.section = r.section;
            p.dept = r.dept;
            for (Store.XExam x : r.exams) { if ("mcq".equals(x.type)) p.mcqCount++; else if ("written".equals(x.type)) p.writtenCount++; }
            p.id = r.id;
            p.title = r.title;
            p.price = Store.parsePrice(r.price);
            p.examCount = r.exams.size();
            out.add(p);
        }
        return out;
    }

    static int count(List<Exam> all, int status) {
        int n = 0;
        for (Exam e : all) if (e.status == status) n++;
        return n;
    }

    static int countFree(List<Exam> all) {
        int n = 0;
        for (Exam e : all) if (e.free) n++;
        return n;
    }
}
