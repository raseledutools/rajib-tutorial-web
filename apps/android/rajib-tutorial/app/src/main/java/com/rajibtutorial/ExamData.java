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
        boolean free = true;
        int status = LIVE;
        int minutes = 0, questions = 0;
    }

    static final class Pkg {
        String id = "", title = "", url = "";
        int price = 0, examCount = 0;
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
            for (Store.XExam x : p.exams) {
                Exam e = new Exam();
                e.id = x.id;
                e.title = x.title;
                e.subtitle = !x.subtitle.isEmpty() ? x.subtitle : "mcq".equals(x.type) ? "MCQ exam · take it in the app" : "written".equals(x.type) ? "Written exam · upload your answer photos" : "";
                e.pkgId = p.id;
                e.type = x.type;
                e.category = p.title;
                e.time = x.time;
                e.url = Store.safeUrl(x.url);
                e.free = x.free;
                e.status = x.status;
                e.minutes = x.minutes;
                e.questions = x.questions;
                out.add(e);
            }
        }
        return out;
    }

    static List<Pkg> packages() {
        List<Pkg> out = new ArrayList<>();
        for (Store.Resource r : Store.xpkgs()) {
            Pkg p = new Pkg();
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
