package com.rajibtutorial;

import android.content.Intent;
import android.net.Uri;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

/** All modal dialogs of the native section (ported from the web modals). */
final class Dialogs {
    private final NativeHomeActivity a;
    private String pendingDeviceMobile = null;

    Dialogs(NativeHomeActivity host) { a = host; }

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private void run(Callable<Boolean> job, final Runnable onOk) {
        Store.async(job, (Boolean r, Exception e) -> {
            if (e != null) a.toast("Error: " + e.getMessage());
            else onOk.run();
        });
    }

    private void openUrl(String url) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            a.toast("Could not open the link");
        }
    }

    private TextView link(String text, final String url) {
        TextView t = Ui.tv(a, text, 12.5f, Ui.ACCENT2, true);
        t.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
        t.setOnClickListener(v -> openUrl(url));
        return t;
    }

    // ── Notice / confirm ────────────────────────────────────
    void notice(String title, String msg) {
        final Ui.Modal m = new Ui.Modal(a, title, msg);
        m.col("Got it", Ui.B_PRIMARY, v -> m.dismiss());
        m.show();
    }

    void confirm(String title, String msg, final Runnable onYes) {
        final Ui.Modal m = new Ui.Modal(a, title, msg);
        m.actions("Cancel", "Delete", Ui.B_RED, () -> { m.dismiss(); onYes.run(); });
        m.show();
    }

    /** Right after admin login: pushes sent while no admin was signed in are not delivered, so show what is waiting. */
    void checkPendingPayments() {
        Store.async(() -> PayRequests.latest(60), (java.util.List<PayRequests.Req> list, Exception e) -> {
            if (e != null || list == null) return;
            int n = 0;
            for (PayRequests.Req r : list) if (PayRequests.PENDING.equals(r.status)) n++;
            if (n == 0) return;
            final Ui.Modal pm = new Ui.Modal(a, "💳 " + n + " payment request" + (n > 1 ? "s" : "") + " waiting",
                "Customers have submitted TrxIDs while you were away. Match them with your bKash SMS and Accept.");
            pm.actions("Later", "Open", Ui.B_PRIMARY, () -> { pm.dismiss(); a.openNotify(); });
            pm.show();
        });
    }

    // ── Admin login ─────────────────────────────────────────
    void adminLogin() {
        if (Store.adminIn) { a.openAdmin(); return; }
        final Ui.Modal m = new Ui.Modal(a, "Admin Login", "Enter the admin password to manage courses and live sessions.");
        final Ui.Field pw = Ui.field(a, "Password", "Enter password", Ui.IN_PASS);
        final TextView err = m.errorView();
        m.add(pw.root).add(err);
        m.actions("Cancel", "Login", Ui.B_PRIMARY, () -> {
            if (pw.et.getText().toString().equals(Store.ADMIN_PW)) {
                Store.adminIn = true;
                PushManager.setAdmin(a, true);
                m.dismiss();
                a.onAdminChanged();
                a.openAdmin();
                a.toast("Welcome to the admin panel");
                checkPendingPayments();
            } else {
                Ui.setErr(err, "Incorrect password. Please try again.");
                pw.et.setText("");
            }
        });
        m.show();
    }

    // ── Premium gate / pay / member login ───────────────────
    void premiumGate(String reason) { premiumGate(reason, null); }

    /** {@code course} (optional): when it has a price, a "Buy this course" button is offered. */
    void premiumGate(String reason, final Store.Course course) {
        final boolean na = "noaccess".equals(reason);
        final Ui.Modal m = new Ui.Modal(a,
            na ? "Course not included" : "Premium required",
            na ? "Your Premium access does not include this course. Upgrade to unlock all courses, or contact the admin."
               : Store.sessionMobile != null
               ? "Your account is free. Buy a course or package to watch this lesson."
               : "Video lessons are available to Premium members only. Become Premium, or log in if your number already has access.");
        String info = Store.live.premiumInfo == null ? "" : Store.live.premiumInfo.trim();
        if (!info.isEmpty()) {
            TextView t = Ui.tv(a, info, 13, Ui.TEXT, false);
            t.setLineSpacing(0, 1.2f);
            t.setBackground(Ui.bg(a, Ui.BG, 12, Ui.BORDER));
            t.setPadding(Ui.dp(a, 13), Ui.dp(a, 11), Ui.dp(a, 13), Ui.dp(a, 11));
            m.add(t);
        }
        if (course != null && course.price > 0) {
            m.col("Buy this course · " + Store.priceLabel(course.price), Ui.B_PRIMARY, v -> { m.dismiss(); payCourse(course); });
            m.col("See all courses & prices", Ui.B_OUTLINE, v -> { m.dismiss(); pay(); });
        } else {
            m.col("See courses & prices", Ui.B_PRIMARY, v -> { m.dismiss(); pay(); });
        }
        if (!na && Store.sessionMobile == null) m.col("Already a Premium member? Log in", Ui.B_OUTLINE, v -> { m.dismiss(); memberLogin(); });
        m.col("Maybe later", Ui.B_GHOST, v -> m.dismiss());
        m.show();
    }

    void contactAdmin() {
        final Ui.Modal m = new Ui.Modal(a, "Contact Admin", "To get Premium access, contact the admin on WhatsApp:");
        m.col("WhatsApp: " + Store.WHATSAPP_NUM, Ui.B_GREEN, v -> openUrl(Store.WHATSAPP));
        m.col("Close", Ui.B_GHOST, v -> m.dismiss());
        m.show();
    }

    /** Buy one course with bKash — the price is the one the admin set on the course. */
    void payCourse(final Store.Course c) {
        final Ui.Modal m = new Ui.Modal(a, "Buy this course",
            "Pay securely with bKash. The course is unlocked automatically right after payment.");
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(Ui.bg(a, Ui.BG, 12, Ui.BORDER));
        box.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(Ui.ellipsized(a, c.title, 14, Ui.TEXT, true, 2));
        if (!c.courseName.isEmpty()) left.addView(Ui.tv(a, c.courseName, 11.5f, Ui.SUB, false));
        box.addView(left, new LinearLayout.LayoutParams(0, WRAP, 1f));
        box.addView(Ui.tv(a, Store.priceLabel(c.price), 18, Ui.ACCENT, true));
        m.add(box);

        final Ui.Field name = Ui.field(a, "Your Name *", "Full name", Ui.IN_TEXT);
        final Ui.Field mobile = Ui.field(a, "Mobile Number *", "01XXXXXXXXX", Ui.IN_PHONE);
        final TextView err = m.errorView();
        m.addSpaced(name.root, 10).add(mobile.root).add(err);

        final TextView payBtn = Ui.btn(a, "Pay " + Store.priceLabel(c.price) + " with bKash", Ui.B_PRIMARY, null);
        payBtn.setBackground(Ui.bg(a, 0xFFE2136E, 11, 0));
        payBtn.setOnClickListener(v -> {
            String n = name.text();
            String mob = Store.normMobile(mobile.text());
            Ui.setErr(err, "");
            if (n.length() < 2) { Ui.setErr(err, "Please enter your name."); return; }
            if (!mob.matches("^01\\d{9}$")) { Ui.setErr(err, "Enter a valid 11-digit mobile number (01XXXXXXXXX)."); return; }
            payBtn.setEnabled(false);
            payBtn.setAlpha(0.65f);
            payBtn.setText("Connecting to bKash… (may take up to 30 seconds)");
            final String fn = n, fm = mob;
            Store.async(() -> Store.createPayment(fn, fm, "course", c.id), (String url, Exception e) -> {
                payBtn.setEnabled(true);
                payBtn.setAlpha(1f);
                payBtn.setText("Pay " + Store.priceLabel(c.price) + " with bKash");
                if (e == null && url != null) {
                    m.dismiss();
                    PaymentActivity.start(a, url);
                } else if (e instanceof java.io.IOException) {
                    Ui.setErr(err, "Server is waking up or unreachable. Please wait 30 seconds and try again.");
                } else {
                    Ui.setErr(err, e != null && e.getMessage() != null ? e.getMessage() : "Could not start the payment. Please try again.");
                }
            });
        });
        m.addSpaced(payBtn, 6);

        final TextView cardBtn = Ui.btn(a, "Pay " + Store.priceLabel(c.price) + " by Card / Mobile banking", Ui.B_OUTLINE, null);
        cardBtn.setOnClickListener(v -> {
            String n = name.text();
            String mob = Store.normMobile(mobile.text());
            Ui.setErr(err, "");
            if (n.length() < 2) { Ui.setErr(err, "Please enter your name."); return; }
            if (!mob.matches("^01\\d{9}$")) { Ui.setErr(err, "Enter a valid 11-digit mobile number (01XXXXXXXXX)."); return; }
            cardBtn.setEnabled(false);
            cardBtn.setAlpha(0.65f);
            cardBtn.setText("Connecting… (may take up to 30 seconds)");
            final String fn = n, fm = mob;
            Store.async(() -> Store.createCardPayment(fn, fm, c.id), (String url, Exception e) -> {
                cardBtn.setEnabled(true);
                cardBtn.setAlpha(1f);
                cardBtn.setText("Pay " + Store.priceLabel(c.price) + " by Card / Mobile banking");
                if (e == null && url != null) {
                    m.dismiss();
                    PaymentActivity.start(a, url);
                } else if (e instanceof java.io.IOException) {
                    Ui.setErr(err, "Server is waking up or unreachable. Please wait 30 seconds and try again.");
                } else {
                    Ui.setErr(err, e != null && e.getMessage() != null ? e.getMessage() : "Could not start the payment. Please try again.");
                }
            });
        });
        m.addSpaced(cardBtn, 8);

        // ── Manual payment: pay by bKash yourself, then send the TrxID for the admin to approve ──
        View sep = new View(a);
        sep.setBackgroundColor(Ui.BORDER);
        m.addSpaced(sep, 14);
        m.addSpaced(Ui.tv(a, "Paid by bKash / Nagad / Rocket? Enter the TrxID", 13.5f, Ui.TEXT, true), 10);
        String how = Store.live.premiumInfo == null ? "" : Store.live.premiumInfo.trim();
        StringBuilder nums = new StringBuilder();
        if (!Store.live.payBkash.trim().isEmpty()) nums.append("bKash: ").append(Store.live.payBkash.trim()).append("\n");
        if (!Store.live.payNagad.trim().isEmpty()) nums.append("Nagad: ").append(Store.live.payNagad.trim()).append("\n");
        if (!Store.live.payRocket.trim().isEmpty()) nums.append("Rocket: ").append(Store.live.payRocket.trim()).append("\n");
        if (nums.length() > 0) {
            how = "Send " + Store.priceLabel(c.price) + " (Send Money) to one of these numbers:\n" + nums.toString().trim()
                + "\n\nThen type the TrxID from the confirmation SMS below." + (how.isEmpty() ? "" : "\n\n" + how);
        } else if (how.isEmpty()) {
            how = "Send " + Store.priceLabel(c.price) + " to the number the admin gave you "
                + "(ask on WhatsApp " + Store.WHATSAPP_NUM + "), then type the TrxID from the SMS below.";
        }
        m.addSpaced(Ui.tv(a, how, 12, Ui.SUB, false), 4);
        final Ui.Field trx = Ui.field(a, "TrxID (bKash / Nagad / Rocket) *", "e.g. 8N7A6D5EE1", Ui.IN_TEXT);
        m.addSpaced(trx.root, 10);
        final TextView trxBtn = Ui.btn(a, "Submit TrxID for approval", Ui.B_OUTLINE, null);
        trxBtn.setOnClickListener(v -> {
            String n = name.text();
            String mob = Store.normMobile(mobile.text());
            String t = PayRequests.cleanTrx(trx.text());
            Ui.setErr(err, "");
            if (n.length() < 2) { Ui.setErr(err, "Please enter your name."); return; }
            if (!mob.matches("^01\\d{9}$")) { Ui.setErr(err, "Enter a valid 11-digit mobile number (01XXXXXXXXX)."); return; }
            if (!PayRequests.validTrx(t)) { Ui.setErr(err, "Enter the TrxID exactly as shown in the bKash SMS."); return; }
            trxBtn.setEnabled(false);
            trxBtn.setAlpha(0.65f);
            trxBtn.setText("Submitting…");
            final String fn = n, fm = mob, ft = t;
            Store.async(() -> { PayRequests.submit(a, fn, fm, c, ft); return Boolean.TRUE; }, (Boolean ok, Exception e) -> {
                trxBtn.setEnabled(true);
                trxBtn.setAlpha(1f);
                trxBtn.setText("Submit TrxID for approval");
                if (e == null) {
                    m.dismiss();
                    a.toast("✅ TrxID sent. You will get a notification as soon as the admin approves it.");
                } else if (e instanceof java.io.IOException) {
                    Ui.setErr(err, "Network problem. Please check your connection and try again.");
                } else {
                    Ui.setErr(err, e.getMessage() != null ? e.getMessage() : "Could not submit the TrxID. Please try again.");
                }
            });
        });
        m.addSpaced(trxBtn, 8);
        m.col("Cancel", Ui.B_GHOST, v -> m.dismiss());
        m.show();
    }

    /** Courses & prices: every course the admin has priced, tap one to buy it with bKash. */
    /** Buy an exam package: pay by bKash / Nagad / Rocket yourself, send the TrxID, the admin approves it and the package opens. */
    void payPackage(final Store.Resource pkg) {
        if (pkg == null) return;
        final int price = Store.parsePrice(pkg.price);
        final Store.Course pc = new Store.Course();
        pc.id = pkg.id;
        pc.title = pkg.title;
        pc.price = price;
        final Ui.Modal m = new Ui.Modal(a, "Buy this package", "Pay by bKash / Nagad / Rocket, then send the TrxID. The package opens as soon as the admin approves it.");
        LinearLayout box = new LinearLayout(a);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(Ui.bg(a, Ui.BG, 12, Ui.BORDER));
        box.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
        box.addView(Ui.ellipsized(a, pkg.title, 14, Ui.TEXT, true, 2), new LinearLayout.LayoutParams(0, WRAP, 1f));
        box.addView(Ui.tv(a, Store.priceLabel(price), 18, Ui.ACCENT, true));
        m.add(box);

        Store.Member me = Store.curMember();
        final Ui.Field name = Ui.field(a, "Your Name *", "Full name", Ui.IN_TEXT);
        final Ui.Field mobile = Ui.field(a, "Mobile Number *", "01XXXXXXXXX", Ui.IN_PHONE);
        if (me != null) { name.et.setText(me.name); mobile.et.setText(me.mobile); }
        else if (Store.sessionMobile != null) mobile.et.setText(Store.sessionMobile);
        final TextView err = m.errorView();
        m.addSpaced(name.root, 10).add(mobile.root).add(err);

        String how = Store.live.premiumInfo == null ? "" : Store.live.premiumInfo.trim();
        StringBuilder nums = new StringBuilder();
        if (!Store.live.payBkash.trim().isEmpty()) nums.append("bKash: ").append(Store.live.payBkash.trim()).append("\n");
        if (!Store.live.payNagad.trim().isEmpty()) nums.append("Nagad: ").append(Store.live.payNagad.trim()).append("\n");
        if (!Store.live.payRocket.trim().isEmpty()) nums.append("Rocket: ").append(Store.live.payRocket.trim()).append("\n");
        if (nums.length() > 0) {
            how = "Send " + Store.priceLabel(price) + " (Send Money) to one of these numbers:\n" + nums.toString().trim()
                + "\n\nThen type the TrxID from the confirmation SMS below." + (how.isEmpty() ? "" : "\n\n" + how);
        } else if (how.isEmpty()) {
            how = "Send " + Store.priceLabel(price) + " to the number the admin gave you (ask on WhatsApp " + Store.WHATSAPP_NUM + "), then type the TrxID from the SMS below.";
        }
        m.addSpaced(Ui.tv(a, how, 12.5f, Ui.SUB, false), 4);
        final Ui.Field trx = Ui.field(a, "TrxID (bKash / Nagad / Rocket) *", "e.g. 8N7A6D5EE1", Ui.IN_TEXT);
        m.addSpaced(trx.root, 10);
        final TextView send = Ui.btn(a, "Submit TrxID for approval", Ui.B_PRIMARY, null);
        send.setOnClickListener(v -> {
            String n = name.text();
            String mob = Store.normMobile(mobile.text());
            String t = PayRequests.cleanTrx(trx.text());
            Ui.setErr(err, "");
            if (n.length() < 2) { Ui.setErr(err, "Please enter your name."); return; }
            if (!mob.matches("^01\\d{9}$")) { Ui.setErr(err, "Enter a valid 11-digit mobile number (01XXXXXXXXX)."); return; }
            if (!PayRequests.validTrx(t)) { Ui.setErr(err, "Enter the TrxID exactly as shown in the SMS."); return; }
            send.setEnabled(false);
            send.setAlpha(0.65f);
            send.setText("Submitting…");
            final String fn = n, fm = mob, ft = t;
            Store.async(() -> { PayRequests.submit(a, fn, fm, pc, ft); return Boolean.TRUE; }, (Boolean ok, Exception e) -> {
                send.setEnabled(true);
                send.setAlpha(1f);
                send.setText("Submit TrxID for approval");
                if (e == null) {
                    m.dismiss();
                    a.toast("✅ TrxID sent. You will get a notification as soon as the admin approves it.");
                } else if (e instanceof java.io.IOException) {
                    Ui.setErr(err, "Network problem. Please check your connection and try again.");
                } else {
                    Ui.setErr(err, e.getMessage() == null ? "Could not send the TrxID." : e.getMessage());
                }
            });
        });
        m.addSpaced(send, 4);
        m.col("💬  Payment problem? WhatsApp us", Ui.B_GREEN, v -> openUrl(Store.WHATSAPP));
        m.col("Close", Ui.B_GHOST, v -> m.dismiss());
        m.show();
    }

    void pay() {
        final Ui.Modal m = new Ui.Modal(a, "Courses & prices",
            "Choose a course and pay securely with bKash. The course is unlocked automatically right after payment.");
        int shown = 0;
        for (final Store.Course c : Store.courses) {
            if (c.price <= 0 || Store.courseAllowed(c)) continue;
            shown++;
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.bg(a, Ui.BG, 14, Ui.BORDER));
            row.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
            LinearLayout left = new LinearLayout(a);
            left.setOrientation(LinearLayout.VERTICAL);
            left.addView(Ui.ellipsized(a, c.title, 14, Ui.TEXT, true, 2));
            String sub = Store.lessonsLabel(c.videos.size());
            if (!c.className.isEmpty()) sub = c.className + "  ·  " + sub;
            left.addView(Ui.tv(a, sub, 11.5f, Ui.SUB, false));
            row.addView(left, new LinearLayout.LayoutParams(0, WRAP, 1f));
            row.addView(Ui.tv(a, Store.priceLabel(c.price), 16, Ui.ACCENT, true), Ui.lpm(a, WRAP, WRAP, 10, 0, 0, 0));
            Ui.pressFx(row);
            row.setOnClickListener(v -> { m.dismiss(); payCourse(c); });
            m.box.addView(row, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        }
        if (shown == 0) {
            TextView none = Ui.tv(a, Store.isPremium()
                ? "You already have access to every priced course."
                : "Course prices have not been set yet. Please contact the admin.", 13.5f, Ui.SUB, false);
            none.setGravity(Gravity.CENTER);
            m.addSpaced(none, 12);
        }
        m.col("Close", Ui.B_GHOST, v -> m.dismiss());

        TextView note = Ui.tv(a, "Payment is processed securely by bKash. Already have access? ", 12, Ui.SUB, false);
        note.setGravity(Gravity.CENTER);
        m.addSpaced(note, 12);
        LinearLayout links = new LinearLayout(a);
        links.setGravity(Gravity.CENTER);
        TextView login = Ui.tv(a, "Login", 12.5f, Ui.ACCENT2, true);
        login.setOnClickListener(v -> { m.dismiss(); memberLogin(); });
        links.addView(login);
        String help = Store.safeUrl(Store.live.premiumUrl);
        if (!help.isEmpty()) {
            links.addView(Ui.tv(a, "  ·  ", 12, Ui.SUB, false));
            links.addView(link("Need help?", help));
        }
        m.add(links);
        LinearLayout wa = new LinearLayout(a);
        wa.setGravity(Gravity.CENTER);
        wa.addView(Ui.tv(a, "Contact: ", 12, Ui.SUB, false));
        wa.addView(link("WhatsApp " + Store.WHATSAPP_NUM, Store.WHATSAPP));
        m.addSpaced(wa, 8);
        m.show();
    }

    /** Full-screen login page. Access is checked by mobile number only. */
    void memberLogin() { authPage(false); }
    void memberRegister() { authPage(true); }

    private void authPage(final boolean reg) {
        final android.app.Dialog d = new android.app.Dialog(a, android.R.style.Theme_Material_Light_NoActionBar);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(Ui.dp(a, 20), Ui.dp(a, 14), Ui.dp(a, 20), Ui.dp(a, 20));
        sv.addView(page);
        TextView back = Ui.tv(a, reg ? "←     Register" : "←     Login", 19, Ui.TEXT, true);
        back.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 34));
        back.setOnClickListener(v -> d.dismiss());
        page.addView(back);
        page.addView(Ui.tv(a, reg ? "Create account" : "Welcome back", 27, Ui.TEXT, true));
        page.addView(Ui.tv(a, reg ? "Create your account with your phone number." : "Sign in with your registered phone number.", 14, Ui.SUB, false),
            Ui.lpm(a, -1, -2, 0, 8, 0, 30));
        final Ui.Field name = Ui.field(a, "Your name", "Write your name here", Ui.IN_TEXT);
        if (reg) page.addView(name.root);
        final Ui.Field mob = Ui.field(a, "Phone number", "01XXXXXXXXX", Ui.IN_PHONE);
        page.addView(mob.root);
        final Ui.Field pass = Ui.field(a, "Password", reg ? "At least 6 characters" : "Enter password",
            android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        page.addView(pass.root);
        final TextView eye = Ui.tv(a, "Show password", 13, Ui.SUB, true);
        eye.setOnClickListener(v -> {
            boolean hidden = pass.et.getTransformationMethod() != null;
            pass.et.setTransformationMethod(hidden ? null : android.text.method.PasswordTransformationMethod.getInstance());
            pass.et.setSelection(pass.et.length());
            eye.setText(hidden ? "Hide password" : "Show password");
        });
        LinearLayout opts = new LinearLayout(a);
        opts.addView(eye, new LinearLayout.LayoutParams(0, -2, 1f));
        if (!reg) {
            TextView forgot = Ui.tv(a, "Forgot password?", 13.5f, Ui.TEXT, true);
            forgot.setOnClickListener(v -> contactAdmin());
            opts.addView(forgot);
        }
        page.addView(opts, Ui.lpm(a, -1, -2, 0, 0, 0, 14));
        final TextView err = Ui.tv(a, "", 13, Ui.RED, false);
        err.setVisibility(android.view.View.GONE);
        page.addView(err, Ui.lpm(a, -1, -2, 0, 0, 0, 8));
        final String label = reg ? "Create account" : "Sign in";
        final TextView ok = Ui.tv(a, label, 16, Ui.WHITE, true);
        ok.setGravity(android.view.Gravity.CENTER);
        ok.setBackground(Ui.bg(a, 0xFF0B4D33, 30, 0));
        Ui.pressFx(ok);
        final Runnable idle = () -> { ok.setEnabled(true); ok.setText(label); };
        ok.setOnClickListener(v -> {
            final String mobile = Store.normMobile(mob.text());
            final String pw = pass.et.getText().toString();
            if (reg && name.text().isEmpty()) { Ui.setErr(err, "Write your name."); return; }
            if (!mobile.matches("^01\\d{9}$")) { Ui.setErr(err, "Enter a valid 11-digit mobile number (01XXXXXXXXX)."); return; }
            if (pw.length() < (reg ? 6 : 1)) { Ui.setErr(err, reg ? "Password needs at least 6 characters." : "Enter your password."); return; }
            ok.setEnabled(false);
            ok.setText("Please wait…");
            Store.Cb<String> done = (String msg, Exception e) -> {
                if (msg == null) { idle.run(); Ui.setErr(err, "Network problem. Please try again."); return; }
                if (!msg.isEmpty()) { idle.run(); Ui.setErr(err, msg); return; }
                if (reg) a.toast("Account created");
                Store.memberAuth(mobile, false, (Store.AuthResult r, Exception x) -> {
                    idle.run();
                    if (r == null) return;
                    if (r.noAccess) { d.dismiss(); contactAdmin(); return; }
                    if (r.deviceConflict) { pendingDeviceMobile = mobile; d.dismiss(); deviceConflict(r.otherDevice); return; }
                    if (r.err != null) { Ui.setErr(err, r.err); return; }
                    d.dismiss();
                    a.onSessionChanged();
                    a.toast("Welcome, " + r.name);
                    a.resumePending();
                });
            };
            if (reg) Store.register(name.text(), mobile, pw, done);
            else Store.checkPassword(mobile, pw, done);
        });
        page.addView(ok, Ui.lpm(a, -1, Ui.dp(a, 52), 0, 8, 0, 0));
        TextView other = Ui.tv(a, reg ? "Already have an account? Sign in" : "Create an account", 14.5f, Ui.TEXT, true);
        other.setGravity(android.view.Gravity.CENTER);
        other.setPadding(0, Ui.dp(a, 22), 0, Ui.dp(a, 10));
        other.setOnClickListener(v -> { d.dismiss(); authPage(!reg); });
        page.addView(other, Ui.lpm(a, -1, -2, 0, 0, 0, 0));
        d.setContentView(sv);
        d.getWindow().setBackgroundDrawable(new Glass(a, false));
        d.getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        Glass.navBar(d.getWindow());
        d.show();
    }

    private void deviceConflict(String other) {
        final Ui.Modal m = new Ui.Modal(a, "Already logged in on another device",
            "This number is currently active on " + other + ".\nDo you want to log out of that device and continue on this one?");
        m.col("Yes, log in on this device", Ui.B_PRIMARY, v -> {
            if (pendingDeviceMobile == null) return;
            final String mobile = pendingDeviceMobile;
            m.dismiss();
            Store.memberAuth(mobile, true, (Store.AuthResult r, Exception e) -> {
                if (r == null) return;
                if (r.err != null) { a.toast(r.err); return; }
                if (r.noAccess) { contactAdmin(); return; }
                pendingDeviceMobile = null;
                a.onSessionChanged();
                a.toast("Welcome, " + r.name);
                a.resumePending();
            });
        });
        m.col("No, cancel", Ui.B_GHOST, v -> m.dismiss());
        m.show();
    }

    // ── Course / video CRUD (admin) ─────────────────────────
    private List<String> semItems(String extra) {
        List<String> set = new ArrayList<>();
        for (String s : Store.SEMESTERS) set.add(s);
        for (Store.Course c : Store.courses) if (!c.className.isEmpty() && !set.contains(c.className)) set.add(c.className);
        if (extra != null && !extra.isEmpty() && !set.contains(extra)) set.add(extra);
        return set;
    }

    void course(final String editId) {
        final Store.Course ec = editId == null ? null : Store.findCourse(editId);
        final Ui.Modal m = new Ui.Modal(a, ec == null ? "New Course" : "Edit Course", "Enter the course details below.");
        final Ui.Field name = Ui.field(a, "Course Name *", "e.g. EEE Foundation Course", Ui.IN_TEXT);
        final Ui.Field title = Ui.field(a, "Title *", "e.g. Basic Electricity & Circuit Analysis", Ui.IN_TEXT);
        final Ui.Field desc = Ui.field(a, "Description", "Short description of the course…", Ui.IN_MULTI);
        final List<String> cats = new ArrayList<>();
        for (String[] k : Store.CATS) cats.add(k[1]);
        final Spinner catSp = Ui.spinner(a, cats, Store.catOf(ec == null ? "diploma" : ec.category)[1]);
        final List<String> sems = new ArrayList<>();
        sems.add("Select semester");
        sems.addAll(semItems(ec == null ? "" : ec.className));
        final Spinner semSp = Ui.spinner(a, sems, ec == null || ec.className.isEmpty() ? "Select semester" : ec.className);
        final List<String> subs = new ArrayList<>();
        subs.add("Select subject");
        for (String s : Store.SUBJECTS) if (!subs.contains(s)) subs.add(s);
        for (String k : new String[]{"job", "duet", "diploma"}) for (String s : Store.menuFor(k)) if (!subs.contains(s)) subs.add(s);
        if (ec != null && !ec.subject.isEmpty() && !subs.contains(ec.subject)) subs.add(ec.subject);
        final Spinner subSp = Ui.spinner(a, subs, ec == null || ec.subject.isEmpty() ? "Select subject" : ec.subject);
        final Ui.Field price = Ui.field(a, "Price (৳) — shown to students when buying", "e.g. 500 (leave empty = no price)", Ui.IN_PHONE);
        if (ec != null) { name.et.setText(ec.courseName); title.et.setText(ec.title); desc.et.setText(ec.description); if (ec.price > 0) price.et.setText(String.valueOf(ec.price)); }
        m.add(name.root).add(title.root).add(Ui.labeled(a, "Category", catSp)).add(Ui.labeled(a, "Semester", semSp)).add(Ui.labeled(a, "Subject", subSp)).add(price.root).add(desc.root);
        final Ui.Field oldPrice = Ui.field(a, "Old price (shown struck through)", "e.g. 3000", Ui.IN_PHONE);
        final Ui.Field image = Ui.field(a, "Cover photo link (optional)", "https://…", Ui.IN_PLAIN);
        if (ec != null) {
            if (ec.oldPrice > 0) oldPrice.et.setText(String.valueOf(ec.oldPrice));
            image.et.setText(ec.image);
        }
        m.add(oldPrice.root).add(image.root);
        m.add(photoButton(image));
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            final String n = name.text(), t = title.text();
            if (n.isEmpty() || t.isEmpty()) { a.toast("Please enter Course Name and Title"); return; }
            String cls = semSp.getSelectedItemPosition() == 0 ? "" : String.valueOf(semSp.getSelectedItem());
            String sub = subSp.getSelectedItemPosition() == 0 ? "" : String.valueOf(subSp.getSelectedItem());
            final Map<String, Object> data = new LinkedHashMap<>();
            data.put("courseName", n);
            data.put("title", t);
            data.put("className", cls);
            data.put("category", Store.CATS[Math.max(0, catSp.getSelectedItemPosition())][0]);
            data.put("subject", sub);
            data.put("description", desc.text());
            data.put("price", Long.valueOf(Store.parsePrice(price.text())));
            data.put("oldPrice", Long.valueOf(Store.parsePrice(oldPrice.text())));
            data.put("image", Store.safeUrl(image.text()));
            if (ec == null) {
                for (Store.Course c : Store.courses) {
                    if (c.title.trim().equalsIgnoreCase(t) && c.courseName.trim().equalsIgnoreCase(n)) {
                        a.toast("A course with this name already exists");
                        return;
                    }
                }
            }
            final boolean isEdit = ec != null;
            run(() -> {
                if (isEdit) {
                    Fs.update(editId, data);
                } else {
                    data.put("videos", new ArrayList<Object>());
                    Fs.set("course_" + Long.toString(System.currentTimeMillis(), 36), data);
                }
                return Boolean.TRUE;
            }, () -> {
                a.toast(isEdit ? "Course updated" : "Course created");
                m.dismiss();
                a.reload();
            });
        });
        m.show();
    }

    /** "Upload photo" button that puts the uploaded picture's link into the field. */
    private TextView photoButton(final Ui.Field target) {
        final TextView b = Ui.smallBtn(a, "🖼  Upload photo from phone", Ui.ACCENT, null);
        b.setOnClickListener(v -> a.pickFile("image/*", uri -> {
            b.setEnabled(false);
            b.setText("Uploading…");
            final android.content.Context app = a.getApplicationContext();
            Store.async(() -> {
                Cloud.Meta meta = Cloud.meta(app, uri);
                if (meta.size > Cloud.MAX_BYTES) throw new Exception("File is too large");
                return Cloud.upload(app, uri, meta, pct -> { });
            }, (Cloud.Result r, Exception e) -> {
                b.setEnabled(true);
                if (e != null || r == null) { b.setText("🖼  Upload photo from phone"); a.toast("Upload failed"); return; }
                target.et.setText(r.url);
                b.setText("✓ Photo uploaded");
            });
        }));
        return b;
    }

    static String resTypeName(String type) {
        if (Store.R_BOOK.equals(type)) return "Book";
        if (Store.R_TEACHER.equals(type)) return "Teacher";
        if (Store.R_EBOOK.equals(type)) return "E-Book";
        if (Store.R_BLOG.equals(type)) return "Blog";
        if (Store.R_LINK.equals(type)) return "Important Links";
        return Store.R_CIRCULAR.equals(type) ? "Circular" : Store.R_RECENT.equals(type) ? "Recent Question Bank" : "Question Bank";
    }

    /** Admin: add / edit a circular or a question-bank link. */
    void resource(final String type, final String editId, String presetCat) {
        final Store.Resource er = editId == null ? null : Store.findResource(editId);
        if (Store.R_BOOK.equals(type) || Store.R_EBOOK.equals(type) || Store.R_TEACHER.equals(type)) { cardForm(type, er); return; }
        final boolean hasCat = Store.R_QBANK.equals(type);
        final Ui.Modal m = new Ui.Modal(a, (er == null ? "Add " : "Edit ") + resTypeName(type),
            "Upload a PDF or image from your phone, or paste a link (Google Drive / web page).");
        final Ui.Field title = Ui.field(a, "Title *", Store.R_CIRCULAR.equals(type) ? "e.g. Bangladesh Railway Sub-Assistant Engineer circular" : (Store.R_BOOK.equals(type) || Store.R_EBOOK.equals(type)) ? "e.g. EEE MCQ Guide" : Store.R_BLOG.equals(type) ? "e.g. How to prepare for SAE jobs" : "e.g. BUET Diploma Admission Test 2025", Ui.IN_TEXT);
        final Ui.Field url = Ui.field(a, "File link (filled automatically after upload) *", "https://…", Ui.IN_PLAIN);
        final Ui.Field note = Ui.field(a, "Note (optional)", (Store.R_BOOK.equals(type) || Store.R_EBOOK.equals(type)) ? "e.g. ৳750 · Author name" : "e.g. Last date 30 Nov · 25 posts", Ui.IN_TEXT);
        final List<String> cats = new ArrayList<>();
        for (String c : Store.QB_CATS) cats.add(c);
        String sel = er != null && !er.category.isEmpty() ? er.category : (presetCat != null && !presetCat.isEmpty() ? presetCat : Store.QB_CATS[0]);
        if (!cats.contains(sel)) cats.add(sel);
        final Spinner catSp = Ui.spinner(a, cats, sel);
        if (er != null) { title.et.setText(er.title); url.et.setText(er.url); note.et.setText(er.note); }
        m.add(title.root);
        if (hasCat) m.add(Ui.labeled(a, "Category", catSp));

        // upload a PDF / image from the phone — or paste a link instead
        final boolean[] uploading = {false};
        final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
        final TextView upBtn = Ui.smallBtn(a, "📎  Upload PDF / image from phone", Ui.ACCENT, null);
        upBtn.setOnClickListener(v -> {
            if (uploading[0]) return;
            a.pickFile("*/*", uri -> {
                uploading[0] = true;
                upBtn.setText("Uploading… 0%");
                final android.content.Context app = a.getApplicationContext();
                Store.async(() -> {
                    final Cloud.Meta meta = Cloud.meta(app, uri);
                    if (meta.size > Cloud.MAX_BYTES) throw new Exception("File is too large (max 100 MB)");
                    return new Object[]{meta, Cloud.upload(app, uri, meta, pct -> ui.post(() -> upBtn.setText("Uploading… " + pct + "%")))};
                }, (Object[] out, Exception e) -> {
                    uploading[0] = false;
                    if (e != null || out == null) {
                        upBtn.setText("📎  Upload PDF / image from phone");
                        a.toast("Upload failed: " + (e != null && e.getMessage() != null ? e.getMessage() : "try again"));
                        return;
                    }
                    Cloud.Meta meta = (Cloud.Meta) out[0];
                    Cloud.Result r = (Cloud.Result) out[1];
                    url.et.setText(r.url);
                    if (title.text().isEmpty()) title.et.setText(meta.name.replaceAll("\\.[A-Za-z0-9]{1,5}$", ""));
                    upBtn.setText("✓ Uploaded: " + meta.name);
                });
            });
        });
        m.add(upBtn);
        m.add(url.root).add(note.root);
        final boolean hasImage = Store.R_BOOK.equals(type) || Store.R_EBOOK.equals(type);
        final Ui.Field image = Ui.field(a, "Cover photo link (optional)", "https://…", Ui.IN_PLAIN);
        if (er != null) image.et.setText(er.image);
        if (hasImage) { m.add(image.root); m.add(photoButton(image)); }
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            if (uploading[0]) { a.toast("Please wait — the file is still uploading"); return; }
            final String t = title.text();
            final String u = Store.safeUrl(url.text());
            if (t.isEmpty()) { a.toast("Please enter a title"); return; }
            if (u.isEmpty()) { a.toast("Link must start with http:// or https://"); return; }
            final Map<String, Object> d = new LinkedHashMap<>();
            d.put("type", type);
            d.put("title", t);
            d.put("url", u);
            d.put("note", note.text());
            if (hasImage) d.put("image", Store.safeUrl(image.text()));
            d.put("category", hasCat ? String.valueOf(catSp.getSelectedItem()) : "");
            final boolean isEdit = er != null;
            run(() -> {
                if (isEdit) {
                    Fs.update(editId, d);
                } else {
                    d.put("at", Long.valueOf(System.currentTimeMillis()));
                    Fs.set("_res_" + Long.toString(System.currentTimeMillis(), 36), d);
                }
                return Boolean.TRUE;
            }, () -> {
                a.toast(isEdit ? "Updated" : "Added");
                m.dismiss();
                a.reload();
            });
        });
        m.show();
    }

    /** Upload button for one kind of file; the link goes into the (hidden) target field, never the file name. */
    private TextView fileButton(final String label, final String mime, final Ui.Field target, final int[] busy) {
        final TextView b = Ui.smallBtn(a, target.text().isEmpty() ? label : "✓ Uploaded — tap to change", Ui.ACCENT, null);
        final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
        b.setOnClickListener(v -> a.pickFile(mime, uri -> {
            b.setEnabled(false);
            b.setText("Uploading… 0%");
            busy[0]++;
            final android.content.Context app = a.getApplicationContext();
            Store.async(() -> {
                Cloud.Meta meta = Cloud.meta(app, uri);
                if (meta.size > Cloud.MAX_BYTES) throw new Exception("File is too large");
                return Cloud.upload(app, uri, meta, pct -> ui.post(() -> b.setText("Uploading… " + pct + "%")));
            }, (Cloud.Result r, Exception e) -> {
                busy[0]--;
                b.setEnabled(true);
                if (e != null || r == null) { b.setText(label); a.toast("Upload failed"); return; }
                target.et.setText(r.url);
                b.setText("✓ Uploaded — tap to change");
            });
        }));
        return b;
    }

    /** Admin form for the home cards: Book Store, E-Book and Teacher Panel. */
    private void cardForm(final String type, final Store.Resource er) {
        final boolean teacher = Store.R_TEACHER.equals(type), ebook = Store.R_EBOOK.equals(type);
        final Ui.Modal m = new Ui.Modal(a, (er == null ? "Add " : "Edit ") + resTypeName(type),
            teacher ? "Photo, name and designation shown on the home page." : "Cover, PDF, book name, author and price.");
        final Ui.Field title = Ui.field(a, teacher ? "Teacher name *" : "Book name *", teacher ? "e.g. Monowar Hossain" : "e.g. EEE MCQ Guide", Ui.IN_TEXT);
        final Ui.Field note = Ui.field(a, "Designation", "e.g. EEE-DUET, Subject Teacher", Ui.IN_TEXT);
        final Ui.Field author = Ui.field(a, "Author name", "e.g. Monowar Hossain", Ui.IN_TEXT);
        final Ui.Field price = Ui.field(a, "Price (৳)", "e.g. 750", Ui.IN_NUM);
        final Ui.Field image = Ui.field(a, "", "", Ui.IN_PLAIN);   // holders for uploaded links
        final Ui.Field url = Ui.field(a, "", "", Ui.IN_PLAIN);
        if (er != null) {
            title.et.setText(er.title); note.et.setText(er.note); author.et.setText(er.author);
            price.et.setText(er.price); image.et.setText(er.image); url.et.setText(er.url);
        }
        final int[] busy = {0};
        m.add(title.root);
        if (teacher) {
            m.add(note.root);
            m.add(fileButton("🖼  Upload teacher photo *", "image/*", url, busy));
        } else {
            m.add(author.root).add(price.root);
            m.add(fileButton("🖼  Upload cover photo", "image/*", image, busy));
            m.add(fileButton(ebook ? "📎  Upload PDF *" : "📎  Upload PDF (optional)", "application/pdf", url, busy));
        }
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            if (busy[0] > 0) { a.toast("Please wait — still uploading"); return; }
            if (title.text().isEmpty()) { a.toast(teacher ? "Enter the teacher name" : "Enter the book name"); return; }
            final String u = Store.safeUrl(url.text());
            if (u.isEmpty() && (teacher || ebook)) { a.toast(teacher ? "Upload the photo" : "Upload the PDF"); return; }
            final Map<String, Object> d = new LinkedHashMap<>();
            d.put("type", type);
            d.put("title", title.text());
            d.put("url", u);
            d.put("note", teacher || er == null ? (teacher ? note.text() : "") : er.note);
            d.put("image", Store.safeUrl(image.text()));
            d.put("author", teacher ? "" : author.text());
            d.put("price", teacher ? "" : price.text());
            d.put("category", "");
            run(() -> {
                if (er != null) {
                    Fs.update(er.id, d);
                } else {
                    d.put("at", Long.valueOf(System.currentTimeMillis()));
                    Fs.set("_res_" + Long.toString(System.currentTimeMillis(), 36), d);
                }
                return Boolean.TRUE;
            }, () -> {
                a.toast(er != null ? "Updated" : "Added");
                m.dismiss();
                a.reload();
            });
        });
        m.show();
    }

    void confirmDelResource(final String id) {
        Store.Resource r = Store.findResource(id);
        confirm("Delete this item?", "“" + (r == null ? id : r.title) + "” will be removed for everyone.", () ->
            run(() -> { Fs.delete(id); return Boolean.TRUE; }, () -> { a.toast("Deleted"); a.reload(); }));
    }

    // ── Exam packages (admin) ───────────────────────────────
    /** Create / edit an exam package (title, price, cover, description). Exams are added inside it afterwards. */
    void examPackage(final String editId) {
        final Store.Resource ep = editId == null ? null : Store.findResource(editId);
        final Ui.Modal m = new Ui.Modal(a, ep == null ? "New Exam Package" : "Edit Exam Package", "Enter the package details below. You can add exams inside it next.");
        final Ui.Field title = Ui.field(a, "Package Name *", "e.g. EEE Model Test Package", Ui.IN_TEXT);
        final Ui.Field price = Ui.field(a, "Price (৳)", "e.g. 300 (leave empty = free)", Ui.IN_PHONE);
        final Ui.Field orig = Ui.field(a, "Original price (৳) — shown struck through", "e.g. 1000 (optional)", Ui.IN_PHONE);
        final Ui.Field desc = Ui.field(a, "Description", "Short description of the package…", Ui.IN_MULTI);
        final Ui.Field image = Ui.field(a, "Cover photo link (optional)", "https://…", Ui.IN_PLAIN);
        final List<String> secs = new ArrayList<>();
        secs.add("Normal package (Packages page)");
        secs.add("Departmental Section — MCQ + Written exams");
        secs.add("Non Departmental Section — MCQ exams only");
        secs.add("Free Daily Model — free daily model tests (MCQ + Written)");
        final Spinner secSp = Ui.spinner(a, secs, secs.get(ep == null ? 0 : Store.SEC_DEPT.equals(ep.section) ? 1 : Store.SEC_NONDEPT.equals(ep.section) ? 2 : Store.SEC_DAILY.equals(ep.section) ? 3 : Store.SEC_RECENT.equals(ep.section) ? 4 : 0));
        final Ui.Field org = Ui.field(a, "Organization (Recent Question Bank only)", "e.g. Bangladesh Power Development Board", Ui.IN_TEXT);
        final Ui.Field year = Ui.field(a, "Year held (Recent Question Bank only)", "e.g. 2026", Ui.IN_NUM);
        final Ui.Field dept = Ui.field(a, "Department name (Departmental Section only)", "e.g. EEE, CSE, Pharmacy", Ui.IN_TEXT);
        if (ep != null) {
            dept.et.setText(ep.dept);
            org.et.setText(ep.author);
            year.et.setText(ep.year);
            if (Store.parsePrice(ep.orig) > 0) orig.et.setText(String.valueOf(Store.parsePrice(ep.orig)));
            title.et.setText(ep.title);
            if (Store.parsePrice(ep.price) > 0) price.et.setText(String.valueOf(Store.parsePrice(ep.price)));
            desc.et.setText(ep.note);
            image.et.setText(ep.image);
        }
        m.add(Ui.labeled(a, "Where to show this package", secSp)).add(dept.root).add(org.root).add(year.root);
        m.add(title.root).add(price.root).add(orig.root).add(desc.root).add(image.root);
        m.add(photoButton(image));
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            final String t = title.text();
            if (t.isEmpty()) { a.toast("Please enter the package name"); return; }
            final int sp0 = secSp.getSelectedItemPosition();   // 3 = Free Daily Model, 4 = Recent Question Bank -> always free
            final Map<String, Object> d = new LinkedHashMap<>();
            d.put("type", Store.R_XPKG);
            d.put("title", t);
            d.put("price", sp0 >= 3 ? "0" : String.valueOf(Store.parsePrice(price.text())));
            d.put("orig", sp0 >= 3 ? "0" : String.valueOf(Store.parsePrice(orig.text())));
            d.put("note", desc.text());
            d.put("image", Store.safeUrl(image.text()));
            int sp = secSp.getSelectedItemPosition();
            d.put("section", sp == 1 ? Store.SEC_DEPT : sp == 2 ? Store.SEC_NONDEPT : sp == 3 ? Store.SEC_DAILY : sp == 4 ? Store.SEC_RECENT : "");
            d.put("author", sp == 4 ? org.text() : "");
            String yr = year.text().trim();
            if (sp == 4 && !yr.matches("(19|20)[0-9]{2}")) { a.toast("Enter the year held, e.g. 2026"); return; }
            d.put("year", sp == 4 ? yr : "");
            d.put("dept", sp == 1 ? dept.text() : "");
            final boolean isEdit = ep != null;
            if (!isEdit) {
                for (Store.Resource r : Store.xpkgs()) {
                    if (r.title.trim().equalsIgnoreCase(t)) { a.toast("A package with this name already exists"); return; }
                }
            }
            final String newId = "_res_" + Long.toString(System.currentTimeMillis(), 36);
            run(() -> {
                if (isEdit) {
                    Fs.update(editId, d);
                } else {
                    d.put("category", "");
                    d.put("url", "");
                    d.put("at", Long.valueOf(System.currentTimeMillis()));
                    d.put("exams", new ArrayList<Object>());
                    Fs.set(newId, d);
                }
                return Boolean.TRUE;
            }, () -> {
                a.toast(isEdit ? "Package updated" : "Package created");
                m.dismiss();
                if (!isEdit) AdminScreen.pkgId = newId;
                a.reload();
            });
        });
        m.show();
    }

    /** Save one admin-edited info page (items == null puts the built-in text back). */
    void saveInfoPage(final String kind, final List<String[]> items) {
        final Map<String, List<String[]>> all = new java.util.HashMap<>(Store.infoPages);
        if (items == null) all.remove(kind); else all.put(kind, items);
        final Map<String, Object> d = new LinkedHashMap<>();
        d.put("isSettings", Boolean.TRUE);
        for (Map.Entry<String, List<String[]>> e : all.entrySet()) {
            List<Object> out = new ArrayList<>();
            for (String[] s : e.getValue()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("h", s[0]);
                m.put("b", s[1]);
                out.add(m);
            }
            d.put(e.getKey(), out);
        }
        run(() -> { Fs.set(Store.INFO_DOC, d); return Boolean.TRUE; }, () -> {
            Store.infoPages = all;
            a.toast("Page saved");
            a.reload();
        });
    }

    /** Admin: save the ☰ menu entries of one Courses category (null = back to the built-in list). */
    void saveCourseMenu(final String cat, final List<String> items, final Runnable after) {
        final Map<String, List<String>> all = new java.util.HashMap<>(Store.courseMenu);
        if (items == null) all.remove(cat); else all.put(cat, items);
        final Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("isSettings", Boolean.TRUE);
        for (Map.Entry<String, List<String>> e : all.entrySet()) doc.put(e.getKey(), new ArrayList<Object>(e.getValue()));
        run(() -> { Fs.set(Store.MENU_DOC, doc); return Boolean.TRUE; }, () -> {
            Store.courseMenu = all;
            a.toast("Menu saved");
            if (after != null) after.run();
        });
    }

    /** Admin: create (idx < 0) or rename one ☰ menu entry of a Courses category. */
    void courseMenuItem(final String cat, final List<String> items, final int idx, final Runnable after) {
        final Ui.Modal m = new Ui.Modal(a, idx < 0 ? "Add menu option" : "Edit menu option", "Shown in the ☰ menu of this Courses tab.");
        final Ui.Field f = Ui.field(a, "Name *", "e.g. Non Department", Ui.IN_TEXT);
        if (idx >= 0) f.et.setText(items.get(idx));
        m.add(f.root);
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            String n = f.text().trim();
            if (n.isEmpty()) { a.toast("Please enter a name"); return; }
            List<String> next = new ArrayList<>(items);
            for (int i = 0; i < next.size(); i++) if (i != idx && next.get(i).equalsIgnoreCase(n)) { a.toast("This option already exists"); return; }
            if (idx < 0) next.add(n); else next.set(idx, n);
            m.dismiss();
            saveCourseMenu(cat, next, after);
        });
        m.show();
    }

    /** Add (idx < 0) or edit one section of an info page (a question + answer for the FAQ). */
    void infoSection(final String kind, final List<String[]> items, final int idx, boolean faq) {
        final Ui.Modal m = new Ui.Modal(a, idx < 0 ? (faq ? "Add question" : "Add section") : (faq ? "Edit question" : "Edit section"), "Use • and new lines for lists.");
        final Ui.Field h = Ui.field(a, faq ? "Question *" : "Heading *", faq ? "e.g. How do I buy a course?" : "e.g. ১. সাধারণ নিয়মাবলী", Ui.IN_TEXT);
        final Ui.Field b = Ui.field(a, faq ? "Answer" : "Text", "", Ui.IN_MULTI);
        if (idx >= 0) { h.et.setText(items.get(idx)[0]); b.et.setText(items.get(idx)[1]); }
        m.add(h.root).add(b.root);
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            if (h.text().isEmpty()) { a.toast("Please fill in the heading"); return; }
            List<String[]> next = new ArrayList<>(items);
            String[] row = {h.text(), b.text()};
            if (idx < 0) next.add(row); else next.set(idx, row);
            m.dismiss();
            saveInfoPage(kind, next);
        });
        m.show();
    }

    /** One-step form for a Recent Held Question Bank paper (stored as a package of section "recent" holding one MCQ exam). */
    void recentPaper(final String editId) {
        final Store.Resource ep = editId == null ? null : Store.findResource(editId);
        final Store.XExam old = ep == null ? null : RecentQbScreen.examOf(ep);
        final Ui.Modal m = new Ui.Modal(a, ep == null ? "New Question Paper" : "Edit Question Paper", "Recent Held Question Bank — fill in the paper details and upload its MCQ file.");
        final Ui.Field title = Ui.field(a, "Post name *", "e.g. Assistant Engineer (Electrical)", Ui.IN_TEXT);
        final Ui.Field org = Ui.field(a, "Organization *", "e.g. Bangladesh Power Development Board", Ui.IN_TEXT);
        final Ui.Field total = Ui.field(a, "Total marks", "e.g. 100 (empty = number of questions)", Ui.IN_NUM);
        final Ui.Field mins = Ui.field(a, "Duration (minutes) for the Exam tab", "e.g. 60 (empty = no time limit)", Ui.IN_NUM);
        final Ui.Field neg = Ui.field(a, "Negative marking per wrong answer (optional)", "e.g. 0.5", Ui.IN_PLAIN);
        final long[] held = {old == null ? 0 : old.startAt};
        final TextView heldBtn = dateTimeBtn(held, "Held on");
        if (ep != null) {
            title.et.setText(ep.title);
            org.et.setText(ep.author);
        }
        if (old != null) {
            if (old.total > 0) total.et.setText(String.valueOf(old.total));
            if (old.minutes > 0) mins.et.setText(String.valueOf(old.minutes));
            if (old.neg > 0) neg.et.setText(String.valueOf(old.neg));
        }
        final String[] mcqText = {old == null ? "" : old.mcq};
        final String[] mcqName = {old == null || old.mcq.isEmpty() ? "" : "Saved questions"};
        final TextView status = Ui.tv(a, "", 13.5f, Ui.SUB, true);
        final TextView upBtn = Ui.smallBtn(a, "📄  Upload questions (.txt)", Ui.ACCENT, null);
        final Runnable showFile = () -> {
            boolean has = !mcqText[0].trim().isEmpty();
            Mcq.Result r = Mcq.parse(mcqText[0]);
            if (!has) { status.setText("No question file yet"); status.setTextColor(Ui.SUB); }
            else {
                boolean ok = r.problems.isEmpty() && !r.ok.isEmpty();
                status.setText("📄  " + (mcqName[0].isEmpty() ? "Questions" : mcqName[0]) + " — " + r.ok.size() + " questions"
                    + (ok ? "  ✓" : r.problems.isEmpty() ? "" : "\n" + r.problems.size() + " problem(s): " + r.problems.get(0)));
                status.setTextColor(ok ? Ui.GREEN : Ui.RED);
            }
            upBtn.setText(has ? "🔄  Replace file" : "📄  Upload questions (.txt)");
        };
        upBtn.setOnClickListener(v -> a.pickFile("text/*", uri -> {
            upBtn.setEnabled(false);
            upBtn.setText("Reading…");
            final android.content.Context app = a.getApplicationContext();
            Store.async(() -> {
                Cloud.Meta meta = Cloud.meta(app, uri);
                if (meta.size > 2_000_000) throw new Exception("File is too large");
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                try (java.io.InputStream in = app.getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new Exception("Cannot open the file");
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                }
                return new String[]{new String(bo.toByteArray(), "UTF-8").replace("\uFEFF", ""), meta.name};
            }, (String[] res, Exception e) -> {
                upBtn.setEnabled(true);
                if (e != null || res == null) { a.toast("Could not read the file"); showFile.run(); return; }
                mcqText[0] = res[0]; mcqName[0] = res[1];
                Mcq.Result r = Mcq.parse(res[0]);
                if (r.ok.isEmpty() && r.problems.isEmpty()) a.toast("No questions found in this file");
                String h = Mcq.header(res[0]);
                if (title.text().isEmpty() && !h.isEmpty()) title.et.setText(h);
                showFile.run();
            });
        }));
        showFile.run();

        TextView fmtNote = Ui.tv(a, "File format (.txt, UTF-8) — one question per line, parts separated by “|”. The last number is the correct option, counting from 0:\n\n" + Mcq.SAMPLE_FILE, 12, Ui.SUB, false);
        fmtNote.setTypeface(android.graphics.Typeface.MONOSPACE);
        fmtNote.setBackground(Ui.bg(a, Ui.CARD2, 10, 0));
        fmtNote.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));

        m.add(title.root).add(org.root);
        m.addSpaced(heldBtn, 0).add(Ui.tv(a, "The year section (2026 / 2025 …) is taken from this date. Long-press clears it.", 11.5f, Ui.SUB, false));
        m.addSpaced(total.root, 10).add(mins.root).add(neg.root);
        m.add(Ui.tv(a, "Questions file *", 12.5f, Ui.SUB, true));
        m.addSpaced(status, 4).addSpaced(upBtn, 8).addSpaced(fmtNote, 10);
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            final String t = title.text();
            if (t.isEmpty()) { a.toast("Please enter the post name"); return; }
            if (org.text().isEmpty()) { a.toast("Please enter the organization"); return; }
            if (held[0] <= 0) { a.toast("Pick the date this exam was held"); return; }
            Mcq.Result r = Mcq.parse(mcqText[0]);
            if (!r.problems.isEmpty()) { a.toast(r.problems.get(0)); return; }
            if (r.ok.isEmpty()) { a.toast("Upload a .txt file with at least one question"); return; }
            double ng = 0;
            try { ng = neg.text().isEmpty() ? 0 : Math.max(0, Double.parseDouble(neg.text())); }
            catch (Exception e) { a.toast("Negative marking must be a number, e.g. 0.5"); return; }
            Store.XExam x = new Store.XExam();
            x.id = old != null ? old.id : "x" + Long.toString(System.currentTimeMillis(), 36);
            x.title = t; x.subtitle = org.text(); x.type = "mcq"; x.mcq = mcqText[0]; x.questions = r.ok.size();
            x.minutes = Store.parsePrice(mins.text()); x.total = Store.parsePrice(total.text()); x.neg = ng;
            x.startAt = held[0]; x.endAt = 0; x.free = true; x.status = 2;
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.setTimeInMillis(held[0]);
            final Map<String, Object> d = new LinkedHashMap<>();
            d.put("type", Store.R_XPKG);
            d.put("title", t);
            d.put("author", org.text());
            d.put("price", "0");
            d.put("orig", "0");
            d.put("section", Store.SEC_RECENT);
            d.put("dept", "");
            d.put("year", String.valueOf(cal.get(java.util.Calendar.YEAR)));
            List<Store.XExam> one = new ArrayList<>();
            one.add(x);
            d.put("exams", Store.examMaps(one));
            final boolean isEdit = ep != null;
            final String newId = "_res_" + Long.toString(System.currentTimeMillis(), 36);
            run(() -> {
                if (isEdit) {
                    Fs.update(editId, d);
                } else {
                    d.put("category", "");
                    d.put("url", "");
                    d.put("note", "");
                    d.put("image", "");
                    d.put("at", Long.valueOf(System.currentTimeMillis()));
                    Fs.set(newId, d);
                }
                return Boolean.TRUE;
            }, () -> {
                a.toast(isEdit ? "Question paper updated" : "Question paper added");
                m.dismiss();
                a.reload();
            });
        });
        m.show();
    }

    /** Add (idx &lt; 0) or edit one exam inside a package: MCQ (.txt file), written (photos) or an external link. */
    void exam(final String pkgId, final int idx) {
        final Store.Resource p = Store.findResource(pkgId);
        if (p == null) return;
        final Store.XExam ex = idx >= 0 && idx < p.exams.size() ? p.exams.get(idx) : null;
        final Ui.Modal m = new Ui.Modal(a, ex == null ? "Add Exam" : "Edit Exam", "Choose how students take this exam.");
        final Ui.Field title = Ui.field(a, "Exam Title *", "e.g. Weekly Model Test 05", Ui.IN_TEXT);
        final Ui.Field sub = Ui.field(a, "Subtitle (optional)", "e.g. Chapter 1–3", Ui.IN_TEXT);
        final Ui.Field time = Ui.field(a, "Schedule", "e.g. Saturday, 9:00 PM", Ui.IN_TEXT);
        final Ui.Field subj = Ui.field(a, "Subject (for the Live Exam filter)", "e.g. Circuit Theory", Ui.IN_TEXT);
        final Ui.Field topc = Ui.field(a, "Topic (for the Live Exam filter)", "e.g. Kirchhoff's laws", Ui.IN_TEXT);
        final Ui.Field mins = Ui.field(a, "Duration (minutes) — MCQ auto-submits when time ends", "e.g. 30", Ui.IN_NUM);
        final Ui.Field total = Ui.field(a, "Total marks", "e.g. 40", Ui.IN_NUM);
        final Ui.Field pass = Ui.field(a, "Pass marks", "e.g. 20", Ui.IN_NUM);
        final Ui.Field notice = Ui.field(a, "Routine / notice (optional)", "First line = title, the next lines = details", Ui.IN_MULTI);
        notice.et.setMinLines(5);
        final long[] startH = {ex == null ? 0 : ex.startAt}, endH = {ex == null ? 0 : ex.endAt};
        final TextView startBtn = dateTimeBtn(startH, "Starts");
        final TextView endBtn = dateTimeBtn(endH, "Ends");
        final List<String> st = new ArrayList<>();
        st.add("Live"); st.add("Upcoming"); st.add("Previous");
        final Spinner stSp = Ui.spinner(a, st, st.get(ex == null ? 0 : ex.status));
        final List<String> types = new ArrayList<>();
        types.add("MCQ — upload a .txt question file");
        if (!Store.SEC_NONDEPT.equals(p.section) && !Store.SEC_RECENT.equals(p.section)) types.add("Written — question photos, students upload answer photos");   // Non Departmental = MCQ only
        if (p.section.isEmpty()) types.add("External link (Google Form etc.)");                                        // Departmental = MCQ + Written only
        int ti = ex == null ? 0 : "written".equals(ex.type) ? 1 : "link".equals(ex.type) ? 2 : 0;
        ti = Math.min(ti, types.size() - 1);
        final Spinner tySp = Ui.spinner(a, types, types.get(ti));
        final CheckBox free = new CheckBox(a);
        free.setText("Free exam (open without buying the package)");
        free.setTextColor(Ui.TEXT);
        free.setChecked(ex == null || ex.free);
        if (Store.SEC_DAILY.equals(p.section) || Store.SEC_RECENT.equals(p.section)) { free.setChecked(true); free.setEnabled(false); free.setText("Free exam (this section is always free)"); }

        // MCQ part
        final LinearLayout boxMcq = new LinearLayout(a);
        boxMcq.setOrientation(LinearLayout.VERTICAL);
        final String[] mcqText = {ex == null ? "" : ex.mcq};
        final String[] mcqName = {ex == null || ex.mcq.isEmpty() ? "" : "Saved questions"};
        final Ui.Field neg = Ui.field(a, "Negative marking per wrong answer (optional)", "e.g. 0.25", Ui.IN_PLAIN);

        final LinearLayout fileCard = new LinearLayout(a);
        fileCard.setOrientation(LinearLayout.VERTICAL);
        fileCard.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14));
        final TextView upBtn = Ui.smallBtn(a, "📄  Upload questions (.txt)", Ui.ACCENT, null);
        final TextView rmBtn = Ui.smallBtn(a, "Remove file", Ui.RED, null);
        final Runnable showFile = () -> {
            fileCard.removeAllViews();
            Mcq.Result r = Mcq.parse(mcqText[0]);
            boolean has = !mcqText[0].trim().isEmpty();
            fileCard.setBackground(Ui.bg(a, has ? (r.problems.isEmpty() && !r.ok.isEmpty() ? 0xFFEAF7F0 : 0xFFFDECEA) : Ui.CARD2, 14, has ? (r.problems.isEmpty() && !r.ok.isEmpty() ? 0xFFBFE3CF : 0xFFF3C4BE) : 0x22000000));
            if (!has) {
                fileCard.addView(Ui.tv(a, "No question file yet", 14.5f, Ui.TEXT, true));
                fileCard.addView(Ui.tv(a, "Upload a .txt file — one question per line:\nquestion|option|option|option|option|answer-number", 12, Ui.SUB, false), Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 10));
            } else {
                String nm = mcqName[0].isEmpty() ? "Questions" : mcqName[0];
                fileCard.addView(Ui.tv(a, "📄  " + nm, 14.5f, Ui.TEXT, true));
                boolean okAll = r.problems.isEmpty() && !r.ok.isEmpty();
                fileCard.addView(Ui.tv(a, okAll ? "✓  " + r.ok.size() + " questions ready" : r.ok.size() + " ready · " + r.problems.size() + " problem" + (r.problems.size() == 1 ? "" : "s"), 13, okAll ? Ui.GREEN : Ui.RED, true), Ui.lpm(a, MATCH, WRAP, 0, 3, 0, 0));
                if (!r.problems.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < Math.min(3, r.problems.size()); i++) sb.append("• ").append(r.problems.get(i)).append("\n");
                    if (r.problems.size() > 3) sb.append("• +").append(r.problems.size() - 3).append(" more");
                    fileCard.addView(Ui.tv(a, sb.toString().trim(), 12, Ui.RED, false), Ui.lpm(a, MATCH, WRAP, 0, 4, 0, 0));
                }
                if (!r.ok.isEmpty()) {
                    Mcq.Q q0 = r.ok.get(0);
                    StringBuilder pv = new StringBuilder("Preview — Q1: " + q0.q);
                    for (int i = 0; i < q0.opts.size(); i++) pv.append("\n   ").append(Mcq.letter(i)).append(")  ").append(q0.opts.get(i)).append(i == q0.ans ? "   ✓" : "");
                    TextView pt = Ui.tv(a, pv.toString(), 12.5f, Ui.SUB, false);
                    pt.setBackground(Ui.bg(a, Ui.WHITE, 10, 0x14000000));
                    pt.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8));
                    fileCard.addView(pt, Ui.lpm(a, MATCH, WRAP, 0, 8, 0, 0));
                }
            }
            upBtn.setText(has ? "🔄  Replace file" : "📄  Upload questions (.txt)");
            if (upBtn.getParent() != null) ((ViewGroup) upBtn.getParent()).removeView(upBtn);
            if (rmBtn.getParent() != null) ((ViewGroup) rmBtn.getParent()).removeView(rmBtn);
            LinearLayout row = new LinearLayout(a);
            row.addView(upBtn);
            if (has) row.addView(rmBtn, Ui.lpm(a, WRAP, WRAP, 10, 0, 0, 0));
            fileCard.addView(row);
        };
        upBtn.setOnClickListener(v -> a.pickFile("text/*", uri -> {
            upBtn.setEnabled(false);
            upBtn.setText("Reading…");
            final android.content.Context app = a.getApplicationContext();
            Store.async(() -> {
                Cloud.Meta meta = Cloud.meta(app, uri);
                if (meta.size > 2_000_000) throw new Exception("File is too large");
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                try (java.io.InputStream in = app.getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new Exception("Cannot open the file");
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                }
                return new String[]{new String(bo.toByteArray(), "UTF-8").replace("\uFEFF", ""), meta.name};
            }, (String[] res, Exception e) -> {
                upBtn.setEnabled(true);
                if (e != null || res == null) { a.toast("Could not read the file"); showFile.run(); return; }
                mcqText[0] = res[0]; mcqName[0] = res[1];
                Mcq.Result r = Mcq.parse(res[0]);
                if (r.ok.isEmpty() && r.problems.isEmpty()) a.toast("No questions found in this file");
                String h = Mcq.header(res[0]);
                if (title.text().isEmpty() && !h.isEmpty()) title.et.setText(h);
                showFile.run();
            });
        }));
        rmBtn.setOnClickListener(v -> { mcqText[0] = ""; mcqName[0] = ""; showFile.run(); });
        showFile.run();

        TextView fmtNote = Ui.tv(a, "File format (.txt, UTF-8) — one question per line, parts separated by “|”. The last number is the correct option, counting from 0:\n\n" + Mcq.SAMPLE_FILE, 12, Ui.SUB, false);
        fmtNote.setTypeface(android.graphics.Typeface.MONOSPACE);
        fmtNote.setBackground(Ui.bg(a, Ui.CARD2, 10, 0));
        fmtNote.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
        boxMcq.addView(Ui.tv(a, "Questions file *", 12.5f, Ui.SUB, true), Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 5));
        boxMcq.addView(fileCard, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 12));
        boxMcq.addView(neg.root);
        boxMcq.addView(fmtNote, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 6));

        // written part
        final LinearLayout boxWr = new LinearLayout(a);
        boxWr.setOrientation(LinearLayout.VERTICAL);
        final List<String> imgs = new ArrayList<>(ex == null ? new ArrayList<String>() : ex.imgList());
        final TextView imgLabel = Ui.tv(a, "", 13.5f, Ui.TEXT, true);
        final Runnable upd = () -> imgLabel.setText(imgs.size() + " question photo" + (imgs.size() == 1 ? "" : "s") + " added");
        upd.run();
        final TextView addImg = Ui.smallBtn(a, "📷  Add question photo", Ui.ACCENT, null);
        addImg.setOnClickListener(v -> a.pickFile("image/*", uri -> {
            addImg.setEnabled(false);
            addImg.setText("Uploading…");
            final android.content.Context app = a.getApplicationContext();
            Store.async(() -> {
                Cloud.Meta meta = Cloud.meta(app, uri);
                if (meta.size > Cloud.MAX_BYTES) throw new Exception("File is too large");
                return Cloud.upload(app, uri, meta, pct -> { });
            }, (Cloud.Result r, Exception e) -> {
                addImg.setEnabled(true);
                addImg.setText("📷  Add question photo");
                if (e != null || r == null) { a.toast("Upload failed"); return; }
                imgs.add(r.url);
                upd.run();
            });
        }));
        TextView rmImg = Ui.smallBtn(a, "Remove last photo", Ui.RED, v -> { if (!imgs.isEmpty()) { imgs.remove(imgs.size() - 1); upd.run(); } });
        final Ui.Field wq = Ui.field(a, "Written questions (typed)", "Write each question. Separate questions with a line containing only ---\nTo show a circuit/diagram, add a line:  img:https://…", Ui.IN_MULTI);
        wq.et.setMinLines(8);
        final TextView addWqImg = Ui.smallBtn(a, "📷  Upload a photo and add its link to the questions", Ui.ACCENT, null);
        addWqImg.setOnClickListener(v -> a.pickFile("image/*", uri -> {
            addWqImg.setEnabled(false);
            addWqImg.setText("Uploading…");
            final android.content.Context app = a.getApplicationContext();
            Store.async(() -> {
                Cloud.Meta meta = Cloud.meta(app, uri);
                if (meta.size > Cloud.MAX_BYTES) throw new Exception("File is too large");
                return Cloud.upload(app, uri, meta, pct -> { });
            }, (Cloud.Result r, Exception e) -> {
                addWqImg.setEnabled(true);
                addWqImg.setText("📷  Upload a photo and add its link to the questions");
                if (e != null || r == null) { a.toast("Upload failed"); return; }
                String cur = wq.et.getText().toString();
                wq.et.setText(cur + (cur.isEmpty() || cur.endsWith("\n") ? "" : "\n") + "img:" + r.url + "\n");
                wq.et.setSelection(wq.et.getText().length());
            });
        }));
        boxWr.addView(wq.root);
        boxWr.addView(addWqImg, Ui.lpm(a, WRAP, WRAP, 0, 0, 0, 12));
        boxWr.addView(imgLabel, Ui.lpm(a, MATCH, WRAP, 0, 0, 0, 8));
        boxWr.addView(addImg, Ui.lpm(a, WRAP, WRAP, 0, 0, 0, 8));
        boxWr.addView(rmImg, Ui.lpm(a, WRAP, WRAP, 0, 0, 0, 10));
        boxWr.addView(Ui.tv(a, "Students see these photos in order, then upload photos of their written answer. You check them from the 📥 button on the exam.", 12, Ui.SUB, false));

        // link part
        final LinearLayout boxLink = new LinearLayout(a);
        boxLink.setOrientation(LinearLayout.VERTICAL);
        final Ui.Field url = Ui.field(a, "Exam Link *", "https://…", Ui.IN_URL);
        final Ui.Field qs = Ui.field(a, "Number of questions (optional)", "e.g. 40", Ui.IN_NUM);
        boxLink.addView(url.root);
        boxLink.addView(qs.root);

        if (ex != null) {
            title.et.setText(ex.title); sub.et.setText(ex.subtitle); time.et.setText(ex.time);
            subj.et.setText(ex.subject); topc.et.setText(ex.topic);
            if (ex.minutes > 0) mins.et.setText(String.valueOf(ex.minutes));
            url.et.setText(ex.url);
            if (ex.questions > 0) qs.et.setText(String.valueOf(ex.questions));
            if (ex.neg > 0) neg.et.setText(String.valueOf(ex.neg));
            if (ex.total > 0) total.et.setText(String.valueOf(ex.total));
            if (ex.pass > 0) pass.et.setText(String.valueOf(ex.pass));
            notice.et.setText(ex.notice);
            wq.et.setText(ex.wq);
        }
        final Runnable showType = () -> {
            int t = tySp.getSelectedItemPosition();
            boxMcq.setVisibility(t == 0 ? View.VISIBLE : View.GONE);
            boxWr.setVisibility(t == 1 ? View.VISIBLE : View.GONE);
            boxLink.setVisibility(t == 2 ? View.VISIBLE : View.GONE);
        };
        tySp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) { showType.run(); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        showType.run();

        m.add(title.root).add(sub.root).add(subj.root).add(topc.root).add(Ui.labeled(a, "Exam type", tySp));
        m.addSpaced(startBtn, 8).addSpaced(endBtn, 4);
        m.add(Ui.tv(a, "Pick start & end time → status becomes Live / Upcoming / Previous automatically. Long-press a button to clear it.", 11.5f, Ui.SUB, false));
        m.addSpaced(Ui.labeled(a, "Status (used only when start & end time are not set)", stSp), 10).add(time.root).add(mins.root).add(total.root).add(pass.root).add(notice.root);
        m.add(boxMcq).add(boxWr).add(boxLink).add(free);
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            String t = title.text();
            if (t.isEmpty()) { a.toast("Please enter the exam title"); return; }
            Store.XExam x = new Store.XExam();
            x.id = ex != null ? ex.id : "x" + Long.toString(System.currentTimeMillis(), 36);
            x.title = t; x.subtitle = sub.text(); x.time = time.text();
            x.subject = subj.text(); x.topic = topc.text();
            x.minutes = Store.parsePrice(mins.text());
            x.status = Math.max(0, stSp.getSelectedItemPosition());
            x.free = free.isChecked();
            x.total = Store.parsePrice(total.text()); x.pass = Store.parsePrice(pass.text());
            if (startH[0] > 0 && endH[0] > 0 && endH[0] <= startH[0]) { a.toast("End time must be after the start time"); return; }
            x.startAt = startH[0]; x.endAt = endH[0];
            x.notice = notice.text();
            int ty = tySp.getSelectedItemPosition();
            if (ty == 0) {
                Mcq.Result r = Mcq.parse(mcqText[0]);
                if (!r.problems.isEmpty()) { a.toast(r.problems.get(0)); return; }
                if (r.ok.isEmpty()) { a.toast("Upload a .txt file with at least one question"); return; }
                x.type = "mcq"; x.mcq = mcqText[0]; x.questions = r.ok.size();
                try { x.neg = neg.text().isEmpty() ? 0 : Math.max(0, Double.parseDouble(neg.text())); } catch (Exception e) { a.toast("Negative marking must be a number, e.g. 0.25"); return; }
            } else if (ty == 1) {
                if (imgs.isEmpty() && wq.text().isEmpty()) { a.toast("Type the questions or add at least one question photo"); return; }
                x.type = "written"; x.imgs = ExamTakeScreen.join(imgs); x.wq = wq.text();
                x.questions = x.wqList().size();
            } else {
                String u = Store.safeUrl(url.text());
                if (u.isEmpty()) { a.toast("Link must start with http:// or https://"); return; }
                x.type = "link"; x.url = u; x.questions = Store.parsePrice(qs.text());
            }
            List<Store.XExam> l = new ArrayList<>(p.exams);
            if (ex == null) l.add(x); else l.set(idx, x);
            final Map<String, Object> d = new LinkedHashMap<>();
            d.put("exams", Store.examMaps(l));
            run(() -> { Fs.update(pkgId, d); return Boolean.TRUE; }, () -> {
                a.toast(ex == null ? "Exam added" : "Exam updated");
                m.dismiss();
                a.reload();
            });
        });
        m.show();
    }

    /** Button that shows a date-time and lets the admin pick it (date, then time). h[0] = ms, 0 = not set; long-press clears. */
    private TextView dateTimeBtn(final long[] h, final String label) {
        final TextView b = Ui.btn(a, "", Ui.B_OUTLINE, null);
        final Runnable showTxt = () -> b.setText("🗓  " + label + ": " + (h[0] > 0 ? Store.fmtTime(h[0]) : "not set — tap to pick"));
        showTxt.run();
        b.setOnClickListener(v -> {
            final java.util.Calendar c = java.util.Calendar.getInstance();
            if (h[0] > 0) c.setTimeInMillis(h[0]);
            new android.app.DatePickerDialog(a, (dpk, y, mo, d) ->
                new android.app.TimePickerDialog(a, (tpk, hh, mm) -> {
                    java.util.Calendar r = java.util.Calendar.getInstance();
                    r.clear();
                    r.set(y, mo, d, hh, mm, 0);
                    h[0] = r.getTimeInMillis();
                    showTxt.run();
                }, c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), false).show(),
                c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH)).show();
        });
        b.setOnLongClickListener(v -> { h[0] = 0; showTxt.run(); return true; });
        return b;
    }

    /** Copies an exam inside its package (same questions & settings, "(copy)" title, start/end time cleared). */
    void duplicateExam(final String pkgId, final int idx) {
        final Store.Resource p = Store.findResource(pkgId);
        if (p == null || idx < 0 || idx >= p.exams.size()) return;
        Store.XExam o = p.exams.get(idx);
        Store.XExam x = new Store.XExam();
        x.id = "x" + Long.toString(System.currentTimeMillis(), 36);
        x.title = o.title + " (copy)"; x.subtitle = o.subtitle; x.time = o.time; x.url = o.url;
        x.minutes = o.minutes; x.questions = o.questions; x.status = 1; x.free = o.free;
        x.type = o.type; x.mcq = o.mcq; x.imgs = o.imgs; x.neg = o.neg;
        x.total = o.total; x.pass = o.pass; x.notice = o.notice; x.wq = o.wq;
        List<Store.XExam> l = new ArrayList<>(p.exams);
        l.add(idx + 1, x);
        final Map<String, Object> d = new LinkedHashMap<>();
        d.put("exams", Store.examMaps(l));
        run(() -> { Fs.update(pkgId, d); return Boolean.TRUE; }, () -> { a.toast("Copied — edit it to set the new title and time"); a.reload(); });
    }

    void confirmDelExam(final String pkgId, final int idx) {
        final Store.Resource p = Store.findResource(pkgId);
        if (p == null || idx < 0 || idx >= p.exams.size()) return;
        confirm("Delete exam?", "“" + p.exams.get(idx).title + "” will be removed from this package.", () -> {
            List<Store.XExam> l = new ArrayList<>(p.exams);
            l.remove(idx);
            final Map<String, Object> d = new LinkedHashMap<>();
            d.put("exams", Store.examMaps(l));
            run(() -> { Fs.update(pkgId, d); return Boolean.TRUE; }, () -> { a.toast("Deleted"); a.reload(); });
        });
    }

    void confirmDelPackage(final String id) {
        Store.Resource r = Store.findResource(id);
        confirm("Delete package?", "“" + (r == null ? id : r.title) + "” and all its exams will be permanently deleted.", () ->
            run(() -> { Fs.delete(id); return Boolean.TRUE; }, () -> { AdminScreen.pkgId = null; a.toast("Deleted"); a.reload(); }));
    }

    /** Student view: the exams inside one package; tap an exam to open it. */
    void packageExams(final Store.Resource p) {
        if (p != null && p.id != null && !p.id.isEmpty()) { a.openPackage(p.id); return; }
        packageExamsPopup(p);
    }

    private void packageExamsPopup(final Store.Resource p) {
        final Ui.Modal m = new Ui.Modal(a, p.title, p.note.isEmpty() ? "Tap an exam to open it." : p.note);
        if (p.exams.isEmpty()) m.add(Ui.tv(a, "No exams in this package yet.", 13.5f, Ui.SUB, false));
        for (final Store.XExam x : p.exams) {
            String meta = (x.st() == 0 ? "● LIVE" : x.st() == 1 ? "UPCOMING" : "ENDED")
                + (x.when().isEmpty() ? "" : " · " + x.when())
                + (x.minutes > 0 ? " · " + x.minutes + " min" : "")
                + (x.questions > 0 ? " · " + x.questions + " Q" : "")
                + (x.free ? " · Free" : "");
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
            row.setBackground(Ui.bg(a, Ui.BG, 14, 0x1A000000));
            row.addView(Ui.tv(a, x.title, 15, Ui.TEXT, true));
            row.addView(Ui.tv(a, meta, 12, Ui.SUB, false));
            row.setOnClickListener(v -> {
                m.dismiss(); a.openExamDetail(p.id, x.id);
                if (x.url.isEmpty()) { a.toast("Exam link not set yet"); return; }
                openUrl(x.url);
            });
            m.addSpaced(row, 8);
        }
        m.col("Close", Ui.B_GHOST, v -> m.dismiss());
        m.show();
    }

    void confirmDelCourse(final String cid) {
        Store.Course c = Store.findCourse(cid);
        confirm("Delete course?", "“" + (c == null ? cid : c.title) + "” and all its videos will be permanently deleted.", () ->
            run(() -> { Fs.delete(cid); return Boolean.TRUE; }, () -> { a.toast("Deleted"); a.reload(); }));
    }

    void video(final String cid, final String editVid) {
        final Store.Course course = Store.findCourse(cid);
        if (course == null) return;
        Store.Video ev = null;
        if (editVid != null) for (Store.Video v : course.videos) if (v.id.equals(editVid)) ev = v;
        final Store.Video editing = ev;
        final Ui.Modal m = new Ui.Modal(a, editing == null ? "Add Video" : "Edit Video", "Paste a YouTube link for this lesson.");
        final Ui.Field title = Ui.field(a, "Video Title *", "e.g. Lesson 1: Ohm's Law", Ui.IN_TEXT);
        final Ui.Field url = Ui.field(a, "YouTube Link *", "https://youtube.com/watch?v=… or youtu.be/…", Ui.IN_URL);
        final Ui.Field dur = Ui.field(a, "Duration (minutes, optional)", "e.g. 18", Ui.IN_NUM);
        if (editing != null) {
            title.et.setText(editing.title);
            url.et.setText(editing.url);
            if (editing.durationMinutes > 0) dur.et.setText(String.valueOf(editing.durationMinutes));
        }
        final Ui.Field sec = Ui.field(a, "Section title (folder)", "e.g. Chapter 1: DC Circuit", Ui.IN_TEXT);
        if (editing != null) sec.et.setText(editing.section);
        m.add(sec.root).add(title.root).add(url.root).add(dur.root);
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            final String t = title.text(), u = url.text();
            if (t.isEmpty() || u.isEmpty()) { a.toast("Please enter a title and a video link"); return; }
            int d = 0;
            try { d = Integer.parseInt(dur.text()); } catch (Exception ignored) { }
            final int fd = d;
            final List<Store.Video> vids = new ArrayList<>(course.videos);
            if (editing != null) {
                for (int i = 0; i < vids.size(); i++) {
                    if (vids.get(i).id.equals(editing.id)) {
                        Store.Video nv = new Store.Video();
                        nv.id = editing.id; nv.section = sec.text(); nv.title = t; nv.url = u; nv.durationMinutes = fd; nv.previewMin = editing.previewMin;
                        vids.set(i, nv);
                    }
                }
            } else {
                Store.Video nv = new Store.Video();
                nv.id = "vid_" + Long.toString(System.currentTimeMillis(), 36);
                nv.section = sec.text(); nv.title = t; nv.url = u; nv.durationMinutes = fd;
                vids.add(nv);
            }
            final boolean isEdit = editing != null;
            run(() -> {
                Map<String, Object> upd = new LinkedHashMap<>();
                upd.put("videos", Store.videoMaps(vids));
                Fs.update(cid, upd);
                return Boolean.TRUE;
            }, () -> { a.toast(isEdit ? "Video updated" : "Video added"); m.dismiss(); a.reload(); });
        });
        m.show();
    }

    void confirmDelVideo(final String cid, final String vid) {
        final Store.Course c = Store.findCourse(cid);
        if (c == null) return;
        String vt = vid;
        for (Store.Video v : c.videos) if (v.id.equals(vid)) vt = v.title;
        confirm("Delete video?", "“" + vt + "” will be permanently deleted.", () -> {
            final List<Store.Video> vids = new ArrayList<>();
            for (Store.Video v : c.videos) if (!v.id.equals(vid)) vids.add(v);
            run(() -> {
                Map<String, Object> upd = new LinkedHashMap<>();
                upd.put("videos", Store.videoMaps(vids));
                Fs.update(cid, upd);
                return Boolean.TRUE;
            }, () -> { a.toast("Deleted"); a.reload(); });
        });
    }

    // ── Live & premium settings (admin) ─────────────────────
    void liveSettings() {
        final Store.Live l = Store.live;
        final Ui.Modal m = new Ui.Modal(a, "Live & Premium Settings",
            "Set the links shown on the home page buttons. Leave a link empty when nothing is scheduled.");
        final Ui.Field lcT = Ui.field(a, "Live Class · Title", "e.g. Circuit Analysis: Thevenin's Theorem", Ui.IN_TEXT);
        final Ui.Field lcS = Ui.field(a, "Live Class · Schedule", "e.g. Every Friday, 8:00 PM", Ui.IN_TEXT);
        final Ui.Field lcU = Ui.field(a, "Live Class · Link", "https://meet.google.com/… or YouTube live link", Ui.IN_URL);
        final Ui.Field leT = Ui.field(a, "Live Exam · Title", "e.g. Weekly Model Test 05", Ui.IN_TEXT);
        final Ui.Field leS = Ui.field(a, "Live Exam · Schedule", "e.g. Saturday, 9:00 PM", Ui.IN_TEXT);
        final Ui.Field leU = Ui.field(a, "Live Exam · Link", "https://…", Ui.IN_URL);
        final Ui.Field pmU = Ui.field(a, "Support / Help Link (optional)", "WhatsApp or Facebook link shown as “Need help?”", Ui.IN_URL);
        final Ui.Field pmI = Ui.field(a, "Premium Info (shown in the Premium popup, optional)", "e.g. Unlock every lesson, live class and exam with Premium.", Ui.IN_MULTI);
        final Ui.Field pbk = Ui.field(a, "Manual payment · bKash number", "01XXXXXXXXX (Send Money / Personal)", Ui.IN_TEXT);
        final Ui.Field pnd = Ui.field(a, "Manual payment · Nagad number", "01XXXXXXXXX", Ui.IN_TEXT);
        final Ui.Field prk = Ui.field(a, "Manual payment · Rocket number", "01XXXXXXXXX-X", Ui.IN_TEXT);
        pbk.et.setText(l.payBkash); pnd.et.setText(l.payNagad); prk.et.setText(l.payRocket);
        lcT.et.setText(l.classTitle); lcS.et.setText(l.classTime); lcU.et.setText(l.classUrl);
        leT.et.setText(l.examTitle); leS.et.setText(l.examTime); leU.et.setText(l.examUrl);
        pmU.et.setText(l.premiumUrl); pmI.et.setText(l.premiumInfo);
        m.add(lcT.root).add(lcS.root).add(lcU.root).add(leT.root).add(leS.root).add(leU.root).add(pmU.root).add(pmI.root)
            .add(Ui.tv(a, "Numbers customers send money to when paying manually by TrxID (leave empty to hide):", 12, Ui.SUB, false))
            .add(pbk.root).add(pnd.root).add(prk.root);
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            String cu = lcU.text(), eu = leU.text(), pu = pmU.text();
            if ((!cu.isEmpty() && Store.safeUrl(cu).isEmpty()) || (!eu.isEmpty() && Store.safeUrl(eu).isEmpty())
                || (!pu.isEmpty() && Store.safeUrl(pu).isEmpty())) {
                a.toast("Links must start with http:// or https://");
                return;
            }
            final Store.Live next = new Store.Live();
            next.classTitle = lcT.text(); next.classTime = lcS.text(); next.classUrl = cu;
            next.examTitle = leT.text(); next.examTime = leS.text(); next.examUrl = eu;
            next.premiumUrl = pu; next.premiumInfo = pmI.text();
            next.payBkash = pbk.text(); next.payNagad = pnd.text(); next.payRocket = prk.text();
            next.ads = Store.live.ads;
            run(() -> {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("live", Store.liveMap(next));
                d.put("isSettings", Boolean.TRUE);
                Fs.set(Store.LIVE_DOC, d);
                return Boolean.TRUE;
            }, () -> { Store.live = next; a.refreshAll(); m.dismiss(); a.toast("Live settings saved"); });
        });
        m.show();
    }

    // ── Home banners (admin) ────────────────────────────────
    static java.util.List<Map<String, Object>> banners() {
        java.util.List<Map<String, Object>> out = new java.util.ArrayList<>();
        if (Store.live.ads instanceof java.util.List)
            for (Object o : (java.util.List<?>) Store.live.ads) {
                if (!(o instanceof Map)) continue;
                Map<String, Object> c = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) c.put(String.valueOf(e.getKey()), e.getValue());
                out.add(c);
            }
        return out;
    }

    void banner(final int idx) {
        final java.util.List<Map<String, Object>> list = banners();
        if (idx < 0 && list.size() >= 6) { a.toast("Only 6 banners are allowed. Delete one first."); return; }
        final Map<String, Object> old = idx < 0 ? new LinkedHashMap<String, Object>() : list.get(idx);
        final Ui.Modal m = new Ui.Modal(a, idx < 0 ? "Add Banner" : "Edit Banner",
            "Shown on the home page. Upload the banner photo (best size 1100 x 400 px) — only the photo is shown inside the frame. Headline is optional and is used only if no photo is uploaded.");
        final String[] keys = {"t", "d", "b", "u"};
        final String[] names = {"Headline (optional with photo)", "Details (no photo only)", "Button text (no photo only)", "Link (optional)"};
        final Ui.Field[] f = new Ui.Field[keys.length];
        for (int k = 0; k < keys.length; k++) {
            f[k] = Ui.field(a, names[k], k == 3 ? "https://…" : "", k == 3 ? Ui.IN_URL : Ui.IN_TEXT);
            Object v = old.get(keys[k]);
            if (v != null) f[k].et.setText(String.valueOf(v));
            m.add(f[k].root);
        }
        final Ui.Field image = Ui.field(a, "", "", Ui.IN_PLAIN);   // holds the uploaded photo link (not shown)
        Object iv = old.get("i");
        if (iv != null) image.et.setText(String.valueOf(iv));
        final int[] busy = {0};
        m.add(fileButton("🖼  Upload banner photo", "image/*", image, busy));
        if (!image.text().isEmpty())
            m.col("Remove photo", Ui.B_GHOST, v -> { image.et.setText(""); a.toast("Photo removed — tap Save"); });
        final android.widget.CheckBox show = new android.widget.CheckBox(a);
        show.setText("Show on home page");
        show.setChecked(!Boolean.FALSE.equals(old.get("on")));
        m.add(show);
        if (idx >= 0) m.col("Delete banner", Ui.B_GHOST, v -> { list.remove(idx); saveBanners(list, m); });
        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            if (busy[0] > 0) { a.toast("Please wait — photo is still uploading"); return; }
            if (f[0].text().isEmpty() && image.text().isEmpty()) { a.toast("Upload a banner photo (or enter a headline)"); return; }
            if (!f[3].text().isEmpty() && Store.safeUrl(f[3].text()).isEmpty()) { a.toast("Link must start with http:// or https://"); return; }
            for (int k = 0; k < keys.length; k++) old.put(keys[k], f[k].text());
            old.put("i", Store.safeUrl(image.text()));
            old.put("on", show.isChecked());
            if (idx < 0) { old.put("c", list.size()); list.add(old); }
            saveBanners(list, m);
        });
        m.show();
    }

    private void saveBanners(final java.util.List<Map<String, Object>> list, final Ui.Modal m) {
        run(() -> {
            Map<String, Object> lm = Store.liveMap(Store.live);
            lm.put("ads", list);
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("live", lm);
            d.put("isSettings", Boolean.TRUE);
            Fs.set(Store.LIVE_DOC, d);
            return Boolean.TRUE;
        }, () -> { Store.live.ads = list; a.refreshAll(); m.dismiss(); a.toast("Banners saved"); });
    }

    // ── Members (admin) ─────────────────────────────────────
    private Store.Member findMember(String id) {
        for (Store.Member m : Store.members) if (m.id.equals(id)) return m;
        return null;
    }

    void member(final String editId) {
        final Store.Member em = editId == null ? null : findMember(editId);
        if (editId != null && em == null) return;
        final Ui.Modal m = new Ui.Modal(a, em == null ? "Add Premium Member" : em.isMember ? "Edit Premium Member" : "Give Package",
            "This mobile number will be able to log in. Choose which courses the member can watch.");
        final Ui.Field name = Ui.field(a, "Name *", "Student name", Ui.IN_TEXT);
        final Ui.Field mob = Ui.field(a, "Mobile Number *", "01XXXXXXXXX", Ui.IN_PHONE);
        final Ui.Field exp = Ui.field(a, "Valid Until (optional, YYYY-MM-DD)", "e.g. 2026-12-31", Ui.IN_PLAIN);
        final Ui.Field batch = Ui.field(a, "Batch (optional)", "e.g. Batch 1", Ui.IN_TEXT);
        if (em != null) {
            name.et.setText(em.name);
            mob.et.setText(em.mobile);
            mob.et.setEnabled(false);
            exp.et.setText(em.expiry);
            batch.et.setText(em.batch);
        }
        m.add(name.root).add(mob.root).add(batch.root);
        if (!Store.batchNames().isEmpty()) {
            m.add(Ui.smallBtn(a, "📋 Choose existing batch", Ui.ACCENT, v -> {
                final Ui.Modal pm = new Ui.Modal(a, "Select a batch", null);
                for (final String bn : Store.batchNames()) {
                    pm.col(bn + " · " + Store.batchCount(bn) + " members", Ui.B_GHOST, x -> { batch.et.setText(bn); pm.dismiss(); });
                }
                pm.col("Close", Ui.B_OUTLINE, x -> pm.dismiss());
                pm.show();
            }));
        }
        m.add(exp.root);

        final boolean allInit = em == null || Store.hasAll(em);
        final CheckBox all = new CheckBox(a);
        all.setText("All courses (including new ones)");
        all.setChecked(allInit);
        all.setTextColor(Ui.TEXT);
        final List<CheckBox> boxes = new ArrayList<>();
        final List<String> ids = new ArrayList<>();
        LinearLayout ca = new LinearLayout(a);
        ca.setOrientation(LinearLayout.VERTICAL);
        ca.setBackground(Ui.bg(a, Ui.BG, 12, Ui.BORDER));
        ca.setPadding(Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 8), Ui.dp(a, 4));
        ca.addView(all);
        for (Store.Course c : Store.courses) {
            CheckBox cb = new CheckBox(a);
            cb.setText(c.title);
            cb.setTextColor(Ui.TEXT);
            boolean on = !allInit && em != null && em.courseIds != null && em.courseIds.contains(c.id);
            cb.setChecked(on);
            cb.setEnabled(!allInit);
            boxes.add(cb);
            ids.add(c.id);
            ca.addView(cb);
        }
        all.setOnCheckedChangeListener((btn, checked) -> {
            for (CheckBox cb : boxes) { cb.setEnabled(!checked); if (checked) cb.setChecked(false); }
        });
        if (Store.courses.isEmpty()) ca.addView(Ui.tv(a, "No courses yet.", 12, Ui.SUB, false));
        m.add(Ui.labeled(a, "Course Access", ca));
        final CheckBox resetPw = new CheckBox(a);
        resetPw.setText("Reset password");
        resetPw.setTextColor(Ui.TEXT);
        if (em != null && !em.passHash.isEmpty()) m.add(resetPw);

        m.actions("Cancel", "Save", Ui.B_PRIMARY, () -> {
            final String n = name.text();
            final String mobile = Store.normMobile(mob.text());
            final String expiry = exp.text();
            final String batchName = batch.text().trim();
            final boolean allC = all.isChecked();
            final List<Object> sel = new ArrayList<>();
            for (int i = 0; i < boxes.size(); i++) if (boxes.get(i).isChecked()) sel.add(ids.get(i));
            if (n.isEmpty()) { a.toast("Please enter the member name"); return; }
            if (!mobile.matches("^01\\d{9}$")) { a.toast("Enter a valid 11-digit mobile number"); return; }
            if (!expiry.isEmpty() && !expiry.matches("^\\d{4}-\\d{2}-\\d{2}$")) { a.toast("Date format must be YYYY-MM-DD"); return; }
            if (!allC && sel.isEmpty()) { a.toast("Select at least one course, or choose All courses"); return; }
            final boolean isEdit = em != null;
            if (!isEdit) {
                for (Store.Member x : Store.members) {
                    if (x.id.equals("_member_" + mobile) && x.isMember) { a.toast("This mobile number is already a member"); return; }
                }
            }
            run(() -> {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("name", n);
                d.put("expiry", expiry);
                d.put("batch", batchName);
                d.put("allCourses", Boolean.valueOf(allC));
                d.put("courseIds", sel);
                boolean registered = false;
                for (Store.Member x : Store.members) if (x.id.equals("_member_" + mobile) && !x.isMember) registered = true;
                if (isEdit) {
                    d.put("isMember", Boolean.TRUE);
                    if (resetPw.isChecked()) d.put("passHash", "");
                    Fs.update(editId, d);
                } else if (registered) {
                    d.put("isMember", Boolean.TRUE);
                    Fs.update("_member_" + mobile, d);
                } else {
                    d.put("isMember", Boolean.TRUE);
                    d.put("mobile", mobile);
                    d.put("created", Long.valueOf(System.currentTimeMillis()));
                    Fs.set("_member_" + mobile, d);
                }
                return Boolean.TRUE;
            }, () -> { a.toast(isEdit ? "Member updated" : "Member added"); m.dismiss(); a.reload(); });
        });
        m.show();
    }

    void confirmRemovePackage(final String id) {
        Store.Member mm = findMember(id);
        final Ui.Modal c = new Ui.Modal(a, "Remove package?", "“" + (mm == null ? id : mm.name) + "” will keep the account but lose paid access.");
        c.actions("Cancel", "Remove", Ui.B_RED, () -> { c.dismiss();
            run(() -> {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("isMember", Boolean.FALSE);
                d.put("allCourses", Boolean.FALSE);
                d.put("courseIds", new ArrayList<Object>());
                d.put("expiry", "");
                Fs.update(id, d);
                return Boolean.TRUE;
            }, () -> { a.toast("Package removed"); a.reload(); });
        });
        c.show();
    }

    void confirmDelMember(final String id) {
        Store.Member mm = findMember(id);
        confirm("Remove member?", "“" + (mm == null ? id : mm.name) + "” will lose Premium access immediately.", () ->
            run(() -> { Fs.delete(id); return Boolean.TRUE; }, () -> { a.toast("Member removed"); a.reload(); }));
    }

    void deviceSettings(final String id) {
        final Store.Member mm = findMember(id);
        if (mm == null) return;
        final Ui.Modal m = new Ui.Modal(a, "Device Settings", mm.name + " — " + mm.mobile);
        Object lbl = mm.activeDevice == null ? null : mm.activeDevice.get("label");
        Object did = mm.activeDevice == null ? null : mm.activeDevice.get("deviceId");
        TextView cur = Ui.tv(a, mm.activeDevice != null
            ? "Currently logged in:\n" + (lbl instanceof String ? lbl : "Unknown device") + "\nDevice ID: " + (did instanceof String ? did : "")
            : "This member is not logged in on any device.", 13, Ui.TEXT, false);
        cur.setBackground(Ui.bg(a, Ui.BG2, 10, 0));
        cur.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        m.add(cur);
        m.addSpaced(Ui.tv(a, "ALLOWED DEVICES", 11.5f, Ui.SUB, true), 14);
        m.add(Ui.tv(a, "Only these devices can log in. Leave the list empty to allow any device (one active device at a time).", 12, Ui.SUB, false));
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        if (mm.allowedDevices.isEmpty()) {
            list.addView(Ui.tv(a, "No device restrictions are set.", 12.5f, Ui.SUB, false));
        }
        for (int i = 0; i < mm.allowedDevices.size(); i++) {
            final String dv = mm.allowedDevices.get(i);
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));
            String shown = dv.length() > 12 ? dv.substring(dv.length() - 12) : dv;
            row.addView(Ui.tv(a, "Device " + (i + 1) + ": " + shown, 12.5f, Ui.TEXT, false), new LinearLayout.LayoutParams(0, WRAP, 1f));
            row.addView(Ui.smallBtn(a, "Remove", Ui.RED, v -> {
                final List<Object> next = new ArrayList<>();
                for (String x : mm.allowedDevices) if (!x.equals(dv)) next.add(x);
                run(() -> {
                    Map<String, Object> u = new LinkedHashMap<>();
                    u.put("allowedDevices", next);
                    Fs.update(id, u);
                    return Boolean.TRUE;
                }, () -> { m.dismiss(); a.toast("Device removed"); a.reload(deviceTask(id)); });
            }));
            list.addView(row);
        }
        m.add(list);
        if (did instanceof String && !mm.allowedDevices.contains(did)) {
            final String fid = (String) did;
            m.col("+ Allow the current device", Ui.B_OUTLINE, v -> {
                final List<Object> next = new ArrayList<>(mm.allowedDevices);
                next.add(fid);
                run(() -> {
                    Map<String, Object> u = new LinkedHashMap<>();
                    u.put("allowedDevices", next);
                    Fs.update(id, u);
                    return Boolean.TRUE;
                }, () -> { m.dismiss(); a.toast("Device allowed"); a.reload(deviceTask(id)); });
            });
        }
        m.col("Log out device", Ui.B_RED, v -> run(() -> {
            Map<String, Object> u = new LinkedHashMap<>();
            u.put("activeDevice", null);
            u.put("sessionToken", null);
            u.put("sessionDevice", null);
            Fs.update(id, u);
            return Boolean.TRUE;
        }, () -> { m.dismiss(); a.toast("Device logged out"); a.reload(); }));
        m.col("Close", Ui.B_GHOST, v -> m.dismiss());
        m.show();
    }

    private Runnable deviceTask(final String id) {
        return () -> deviceSettings(id);
    }
}
