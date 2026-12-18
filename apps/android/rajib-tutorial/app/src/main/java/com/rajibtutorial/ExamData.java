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
        String id = "", title = "", subtitle = "", category = "", time = "", url = "";
        boolean free = true;
        int status = LIVE;
        int minutes = 0, questions = 0;
    }

    static final class Pkg {
        String id = "", title = "", url = "";
        int price = 0;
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
        return out;
    }

    static List<Pkg> packages() { return new ArrayList<>(); }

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
