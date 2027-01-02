package com.rajibtutorial;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Static pages: About, Contact, FAQ, Terms, Privacy and Refund policy. */
final class InfoScreen extends Screen {
    /** Default FAQ shown until the control panel provides its own. */
    static final String[][] FAQ = {
        {"What is Rajib E-Face and who is it for?", "Rajib E-Face is built for Diploma in Electrical & Electronic Engineering (EEE) students. It brings video lessons for all 8 semesters, live classes and exams, a question bank and MCQ practice together in one place."},
        {"How do I get started?", "Choose a semester from the course catalog in the app, open a course and watch the video lessons in order. You can also use the search box to find a course quickly."},
        {"How do I join live classes and exams?", "When a session is live, the Live Class or Live Exam card shows a red LIVE badge. Tap the card to join the class or start the exam. Results and rankings appear at the scheduled time after the exam ends."},
        {"How does MCQ Practice work?", "MCQ Practice has three modes — Practice, Read and Exam. You can also bookmark questions, use night mode and set a timer."},
        {"Can I watch videos without internet?", "Yes. In the mobile app or desktop version you can save lessons for offline use, then watch them from Offline Lessons."}
    };


    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static String title(String kind) {
        switch (kind) {
            case "about": return "About Rajib E-Face";
            case "contact": return "Contact us";
            case "faq": return "FAQ";
            case "terms": return "Terms and Conditions";
            case "privacy": return "Privacy Policy";
            default: return "Refund Policy";
        }
    }

    // heading, body pairs (page title is shown in the top bar)
    private static final String[][] ABOUT = {
        {"Rajib E-Face কী?", "Rajib E-Face হলো Diploma in Electrical & Electronic Engineering (EEE) শিক্ষার্থীদের জন্য একটি ডিজিটাল লার্নিং প্ল্যাটফর্ম। এখানে ৮টি সেমিস্টারের ভিডিও লেসন, লাইভ ক্লাস, লাইভ পরীক্ষা, প্রশ্নব্যাংক ও MCQ প্র্যাকটিস এক জায়গায় পাওয়া যায়।"},
        {"আমরা কী দিই", "• কোর্স ভিডিও ও লেকচার\n• লাইভ ক্লাস ও লাইভ এক্সাম\n• Job Circular ও Question Bank\n• Book Store ও E-Book\n• অফলাইনে লেসন দেখার সুবিধা"},
        {"আমাদের লক্ষ্য", "প্রতিটি শিক্ষার্থীর কাছে মানসম্মত EEE শিক্ষা সহজ ও সাশ্রয়ীভাবে পৌঁছে দেওয়া।"}
    };
    private static final String[][] TERMS = {
        {"১. সাধারণ নিয়মাবলী", "• Rajib E-Face একটি শিক্ষা সহায়ক প্ল্যাটফর্ম।\n• সেবা গ্রহণের জন্য আপনাকে সঠিক তথ্য দিতে হবে।\n• কর্তৃপক্ষ যেকোনো সময় এই শর্তাবলী পরিবর্তন করার অধিকার রাখে।"},
        {"২. অ্যাকাউন্ট ও Premium", "• Premium অ্যাকাউন্ট শুধু অনুমোদিত মোবাইল নম্বরে চলবে এবং অন্যের সাথে শেয়ার করা যাবে না।\n• একই অ্যাকাউন্ট একাধিক ডিভাইসে ব্যবহারের চেষ্টা করলে অ্যাকাউন্ট সীমিত বা বন্ধ হতে পারে।"},
        {"৩. কনটেন্ট ব্যবহার", "• কোর্সের ভিডিও, নোট ও বই শুধু ব্যক্তিগত শিক্ষার জন্য।\n• স্ক্রিন রেকর্ড, ডাউনলোড বা অন্যত্র শেয়ার/বিক্রি করা সম্পূর্ণ নিষিদ্ধ।"},
        {"৪. বই ও অর্ডার", "বই বা অন্য কোনো পণ্যের অর্ডার নিশ্চিত করতে WhatsApp এ যোগাযোগ করুন। স্টক ও মূল্য পরিবর্তন হতে পারে।"}
    };
    private static final String[][] PRIVACY = {
        {"আমরা কী তথ্য সংগ্রহ করি?", "• ব্যক্তিগত তথ্য: নাম ও মোবাইল নম্বর।\n• ডিভাইস তথ্য: এক অ্যাকাউন্ট একাধিক ডিভাইসে ব্যবহার ঠেকাতে ডিভাইস শনাক্তকারী।\n• নোটিফিকেশন টোকেন: আপনাকে নোটিফিকেশন পাঠানোর জন্য।"},
        {"তথ্য কীভাবে ব্যবহার করি?", "শুধু সেবা দেওয়া, Premium যাচাই, নোটিফিকেশন পাঠানো এবং অ্যাপের নিরাপত্তা বজায় রাখার জন্য।"},
        {"তথ্যের নিরাপত্তা", "আপনার তথ্য নিরাপদ ক্লাউড ডাটাবেসে রাখা হয়। আমরা আপনার তথ্য তৃতীয় পক্ষের কাছে বিক্রি করি না।"},
        {"যোগাযোগ", "গোপনীয়তা সংক্রান্ত যেকোনো প্রশ্নে Contact us পেজ থেকে যোগাযোগ করুন।"}
    };
    private static final String[][] REFUND = {
        {"রিফান্ড নীতি", "Rajib E-Face এ কোনো কোর্স বা Premium অ্যাক্সেস নেওয়ার আগে অনুগ্রহ করে এই নীতি পড়ুন।"},
        {"Premium / কোর্স", "• পেমেন্টের পর ৩ দিনের (৭২ ঘণ্টা) মধ্যে আবেদন করতে হবে।\n• কোর্সের উল্লেখযোগ্য অংশ দেখা বা ব্যবহার করা হলে রিফান্ড প্রযোজ্য নয়।"},
        {"বই", "বই হাতে পাওয়ার পর ত্রুটি থাকলে ২৪ ঘণ্টার মধ্যে ছবিসহ WhatsApp এ জানান।"},
        {"কীভাবে আবেদন করবেন", "WhatsApp support এ আপনার নাম, মোবাইল নম্বর ও TrxID দিয়ে মেসেজ করুন।"}
    };

    private final NativeHomeActivity a;
    private final String kind;

    InfoScreen(NativeHomeActivity host, String kind) { a = host; this.kind = kind; }

    @Override
    View build() {
        ScrollView sv = new ScrollView(a);
        sv.setBackgroundColor(Ui.BG2);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 28));
        sv.addView(root, new ScrollView.LayoutParams(MATCH, WRAP));

        if (kind.equals("contact")) { contact(root); return sv; }
        if (kind.equals("faq")) { faq(root); return wrapWithWhatsApp(sv); }
        String[][] def = kind.equals("about") ? ABOUT : kind.equals("terms") ? TERMS : kind.equals("privacy") ? PRIVACY : REFUND;
        final List<String[]> cur = new ArrayList<>(Arrays.asList(Store.pageItems(kind, def)));
        root.addView(Ui.tv(a, title(kind), 20, Ui.ACCENT2, true), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        View ab = adminBar(kind, cur, false);
        if (ab != null) root.addView(ab, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        for (int i = 0; i < cur.size(); i++) {
            final int idx = i;
            String[] s = cur.get(i);
            LinearLayout c = Ui.card(a);
            c.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
            c.addView(Ui.tv(a, s[0], 15.5f, Ui.TEXT, true));
            TextView b = Ui.tv(a, s[1], 14, Ui.SUB, false);
            b.setLineSpacing(0, 1.3f);
            c.addView(b, Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 0));
            root.addView(AdminEdit.wrap(a, c, () -> a.dialogs.infoSection(kind, cur, idx, false), () -> delSection(kind, cur, idx)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 10));
        }
        return sv;
    }

    /** Admin: add a section, or put the built-in text back. */
    private View adminBar(final String kind, final List<String[]> cur, final boolean faq) {
        if (!Store.adminIn) return null;
        final String add = faq ? "+ Add question" : "+ Add section";
        if (Store.infoPages.containsKey(kind)) {
            return AdminEdit.toolbar(a, "edit this page", new String[]{add, "↺ Reset to default"}, new Runnable[]{
                () -> a.dialogs.infoSection(kind, cur, -1, faq),
                () -> a.dialogs.confirm("Reset page?", "Your edits to this page will be removed and the original text comes back.", () -> a.dialogs.saveInfoPage(kind, null))});
        }
        return AdminEdit.toolbar(a, "edit this page", new String[]{add}, new Runnable[]{() -> a.dialogs.infoSection(kind, cur, -1, faq)});
    }

    private void delSection(final String kind, final List<String[]> cur, final int idx) {
        a.dialogs.confirm("Delete?", "Remove this entry from the page?", () -> {
            List<String[]> next = new ArrayList<>(cur);
            next.remove(idx);
            a.dialogs.saveInfoPage(kind, next);
        });
    }

    private void contact(LinearLayout root) {
        LinearLayout c = Ui.card(a);
        c.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16));
        c.addView(Ui.tv(a, "📞  " + Store.WHATSAPP_NUM, 16, Ui.TEXT, true));
        c.addView(Ui.tv(a, "WhatsApp এ সরাসরি মেসেজ করুন — আমরা যত দ্রুত সম্ভব উত্তর দেব।", 13.5f, Ui.SUB, false), Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 12));
        c.addView(Ui.btn(a, "💬  Chat on WhatsApp", Ui.B_GREEN, v -> { if (!Links.open(a, Store.WHATSAPP)) a.toast("Could not open WhatsApp"); }));
        root.addView(c, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));

        LinearLayout f = Ui.card(a);
        f.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16));
        f.addView(Ui.tv(a, "✉️  Send us a message", 16, Ui.TEXT, true));
        f.addView(Ui.tv(a, "আপনার সমস্যা বা মতামত লিখে সরাসরি অ্যাডমিনকে পাঠান।", 13.5f, Ui.SUB, false), Ui.lpm(a, MATCH, WRAP, 0, 6, 0, 12));
        f.addView(Ui.btn(a, "Send message", Ui.B_PRIMARY, v -> FeedbackScreen.showSendDialog(a)));
        root.addView(f);
    }

    private void faq(LinearLayout root) {
        root.addView(Ui.tv(a, "Common questions", 20, Ui.ACCENT2, true), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 4));
        root.addView(Ui.tv(a, "Find the answer to any of your questions here.", 13, Ui.SUB, false), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        final List<String[]> cur = new ArrayList<>(Arrays.asList(Store.pageItems("faq", FAQ)));
        View ab = adminBar("faq", cur, true);
        if (ab != null) root.addView(ab, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        for (int i = 0; i < cur.size(); i++) {
            final int idx = i;
            root.addView(AdminEdit.wrap(a, faqItem(cur.get(i)[0], cur.get(i)[1]), () -> a.dialogs.infoSection("faq", cur, idx, true), () -> delSection("faq", cur, idx)), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        }
        root.addView(new View(a), new LinearLayout.LayoutParams(MATCH, Ui.dp(a, 70)));
    }

    private View faqItem(String q, String ans) {
        final LinearLayout c = Ui.card(a);
        c.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
        LinearLayout h = new LinearLayout(a);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        TextView qi = Ui.tv(a, "?", 14, Ui.WHITE, true);
        qi.setGravity(Gravity.CENTER);
        qi.setBackground(Ui.grad(a, Ui.TEAL2, Ui.TEAL3, 10));
        h.addView(qi, Ui.lpm(a, Ui.dp(a, 30), Ui.dp(a, 30), 0, 0, 10, 0));
        h.addView(Ui.tv(a, q, 14, Ui.TEXT, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        final TextView sign = Ui.tv(a, "＋", 18, Ui.ACCENT2, true);
        h.addView(sign);
        final TextView body = Ui.tv(a, ans, 13.5f, Ui.SUB, false);
        body.setLineSpacing(0, 1.25f);
        body.setVisibility(View.GONE);
        c.addView(h);
        c.addView(body, Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
        Ui.pressFx(c);
        c.setOnClickListener(v -> {
            boolean open = body.getVisibility() == View.VISIBLE;
            body.setVisibility(open ? View.GONE : View.VISIBLE);
            sign.setText(open ? "＋" : "－");
        });
        return c;
    }

    /** FAQ page keeps a "Chat on WhatsApp" pill floating at the bottom. */
    private View wrapWithWhatsApp(View content) {
        FrameLayout f = new FrameLayout(a);
        f.addView(content, new FrameLayout.LayoutParams(MATCH, MATCH));
        TextView pill = Ui.tv(a, "💬   Chat on WhatsApp   ›", 14.5f, Ui.WHITE, true);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(Ui.bg(a, 0xFF1F2C34, 28, 0));
        pill.setElevation(Ui.dp(a, 6));
        pill.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 14));
        Ui.pressFx(pill);
        pill.setOnClickListener(v -> { if (!Links.open(a, Store.WHATSAPP)) a.toast("Could not open WhatsApp"); });
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM);
        p.setMargins(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 14));
        f.addView(pill, p);
        return f;
    }
}
