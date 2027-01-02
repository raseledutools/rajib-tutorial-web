package com.rajibtutorial;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayDeque;

/**
 * Native (Java) version of the web app: same Firestore data, same rules,
 * same screens — home, course player, live class / exam, premium login and
 * the admin panel.
 */
public class NativeHomeActivity extends AppCompatActivity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static final String EXTRA_OPEN = "open";
    static final String EXTRA_SPLASH = "splash";
    AppUpdater updater;
    static final int V_HOME = 0, V_COURSE = 1, V_LIVE = 2, V_MANAGE = 3, V_MEMBERS = 4, V_NOTIFY = 5, V_DISCUSS = 6, V_INBOX = 7, V_RES = 8, V_OFFLINE = 9, V_QB = 10, V_FEEDBACK = 11, V_SETTINGS = 12, V_SERVER = 13, V_BOOKS = 14, V_MORE = 15, V_INFO = 16, V_SEARCH = 17, V_COURSES = 18, V_ADMIN = 19, V_PACKAGES = 20, V_EXAM = 21, V_SUBS = 22, V_PKGD = 23, V_EXAMD = 24, V_NOTICE = 25, V_LB = 26, V_RQB = 27, V_RQBD = 28, V_ELIST = 29;
    String resType = "";

    // state shared with screens / dialogs
    Store.Course curCourse = null;
    Store.Video curVideo = null;
    String pendingVid = null;
    boolean loading = true, loadFailed = false;
    String loadError = "";
    Dialogs dialogs;

    private boolean loadedOnce = false;
    private int currentView = V_HOME;
    private boolean liveExam = false;
    private Screen screen;
    private Screen homeScreen;
    private View homeView;
    private FrameLayout content;
    private TextView titleTv;
    private LinearLayout topBar;
    private LinearLayout navBar;
    private boolean booksE = false;
    private String infoKind = "";
    private View topLine;
    private LinearLayout userArea;
    private View bellDot;
    private long lastUnreadCheck = 0;
    private Dialog drawer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean polling = false;
    private String pushUserSynced = null;   // last mobile sent to PushManager
    private Toast toast;

    private final Runnable pollTask = new Runnable() {
        @Override public void run() {
            if (!polling || Store.sessionMobile == null) { polling = false; return; }
            Store.checkSession(false, (String msg, Exception e) -> {
                if (msg != null && !msg.isEmpty()) forceLogout(msg);
            });
            handler.postDelayed(this, 10000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        CrashLog.install(this);
        Store.init(this);
        // warm up the YouTube player in the background so the first lesson starts faster
        if (OfflineCache.online(this)) Media.warmUp(this);
        // Show the last saved data instantly (works with no internet); the fresh download below replaces it.
        if (OfflineCache.loadMain(this)) {
            if (Store.curMember() != null) {
                String vm = Store.validateSession();
                if (vm != null) Store.pendingToast = vm;
            }
            loading = false;
            loadedOnce = true;
        }
        dialogs = new Dialogs(this);
        // Push notifications: runtime permission (Android 13+) + channel/topic/token
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 501);
        }
        PushManager.init(this);
        setRequestedOrientationPortrait();
        styleSystemBars();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Glass.bar());                         // same green-blue as the status bar
        bar.setElevation(0);
                // No menu button: the sidebar opens with a swipe from the left edge (see dispatchTouchEvent)
        bar.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 10), 0);
        titleTv = Ui.ellipsized(this, "Rajib E-Face", 17f, Ui.WHITE, true, 1);
        bar.addView(titleTv, new LinearLayout.LayoutParams(0, WRAP, 1f));

        // Notification bell (top of the home bar): opens the list of all admin notifications
        FrameLayout bell = new FrameLayout(this);
        TextView bellIc = Ui.tv(this, "🔔", 15, Ui.WHITE, false);
        bellIc.setGravity(Gravity.CENTER);
        bellIc.setBackground(Ui.bg(this, 0x24FFFFFF, 9, 0x47FFFFFF));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32), Gravity.CENTER);
        bell.addView(bellIc, bl);
        bellDot = new View(this);
        bellDot.setBackground(Ui.circle(Ui.RED));
        bellDot.setVisibility(View.GONE);
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(Ui.dp(this, 10), Ui.dp(this, 10), Gravity.TOP | Gravity.END);
        dotLp.topMargin = Ui.dp(this, 9);
        dotLp.rightMargin = Ui.dp(this, 5);
        bell.addView(bellDot, dotLp);
        Ui.pressFx(bell);
        bell.setOnClickListener(v -> openInbox());
        bar.addView(bell, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 52)));
        userArea = new LinearLayout(this);
        userArea.setOrientation(LinearLayout.HORIZONTAL);
        userArea.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(userArea, new LinearLayout.LayoutParams(WRAP, WRAP));
        topBar = bar;
        root.addView(bar, new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 52)));

        View line = new View(this);
        line.setBackground(Glass.bar());
        topLine = line;
        root.addView(line, new LinearLayout.LayoutParams(MATCH, 1));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setVisibility(View.GONE);
        root.addView(navBar, new LinearLayout.LayoutParams(MATCH, Ui.dp(this, 66)));
        setContentView(root);
        if (b == null && getIntent().getBooleanExtra(EXTRA_SPLASH, false)) showSplash();

        updater = new AppUpdater(this);
        AppLock.ensureService(this);   // keep Apps Lock watching after app restart
        CrashLog.showIfAny(this);      // shows the stack trace if the app crashed last time
        updater.checkAtLaunch();

        renderUser();
        goHome();
        reload();
        handleOpenIntent(getIntent());
    }

    /** Full logo on a soft background for a moment after launch, then fades away. */
    private void showSplash() {
        final FrameLayout s = new FrameLayout(this);
        s.setBackgroundResource(R.drawable.splash_bg);
        s.setClickable(true);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.splash_logo);
        logo.setAdjustViewBounds(true);
        s.addView(logo, new FrameLayout.LayoutParams(
            Math.round(getResources().getDisplayMetrics().widthPixels * 0.72f), WRAP, Gravity.CENTER));
        final ViewGroup decor = (ViewGroup) getWindow().getDecorView();
        decor.addView(s, new ViewGroup.LayoutParams(MATCH, MATCH));
        s.postDelayed(() -> s.animate().alpha(0f).setDuration(250).withEndAction(() -> decor.removeView(s)), 1200);
    }

    private void handleOpenIntent(Intent i) {
        String apkUrl = i == null ? null : i.getStringExtra(UpdateChecker.EXTRA_APK_URL);
        if (apkUrl != null && !apkUrl.isEmpty()) {          // "update available" notification tapped
            String ver = i.getStringExtra(UpdateChecker.EXTRA_VERSION);
            i.removeExtra(UpdateChecker.EXTRA_APK_URL);
            updater.download(apkUrl, ver == null ? "" : ver);
        }
        if (i != null && "discussion".equals(i.getStringExtra(EXTRA_OPEN))) {
            i.removeExtra(EXTRA_OPEN);
            openDiscussion();
        } else if (i != null && "inbox".equals(i.getStringExtra(EXTRA_OPEN))) {
            i.removeExtra(EXTRA_OPEN);
            openInbox();
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleOpenIntent(i);
    }

    private void setRequestedOrientationPortrait() {
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }

    private void styleSystemBars() {
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setBackgroundDrawable(new Glass(this, false));
        Glass.navBar(w);
        if (Build.VERSION.SDK_INT >= 23) {
            int f = 0;                                         // white status-bar icons on the teal header
            if (Build.VERSION.SDK_INT >= 26) f &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            w.getDecorView().setSystemUiVisibility(f);
        }
    }

    /** New home draws its own white header + bottom bar: hide the teal app bar and use a white status bar. */
    void homeChrome(boolean on) {
        if (topBar != null) topBar.setVisibility(on ? View.GONE : View.VISIBLE);
        if (topLine != null) topLine.setVisibility(on ? View.GONE : View.VISIBLE);
        Window w = getWindow();
        boolean dk = on && PinkHomeScreen.isDark(this);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setBackgroundDrawable(new Glass(this, dk));
        Glass.navBar(w);
        if (Build.VERSION.SDK_INT >= 23) {
            int f = 0;
            if (Build.VERSION.SDK_INT >= 26 && !dk) f &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            w.getDecorView().setSystemUiVisibility(f);
        }
    }

    /** Discussion chat draws its own (WhatsApp-style) header: hide the app bar and go dark. */
    void setChatChrome(boolean on) {
        if (topBar != null) topBar.setVisibility(on ? View.GONE : View.VISIBLE);
        if (topLine != null) topLine.setVisibility(on ? View.GONE : View.VISIBLE);
        Window w = getWindow();
        w.setStatusBarColor(on ? 0xFF1F2C34 : Color.TRANSPARENT);
        if (on) w.setNavigationBarColor(0xFF000000); else Glass.navBar(w);
        if (Build.VERSION.SDK_INT >= 23) {
            int f = 0;
            if (!on) {
                if (Build.VERSION.SDK_INT >= 26) f &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            w.getDecorView().setSystemUiVisibility(f);
        }
    }

    // ── Public helpers used by screens/dialogs ──────────────
    void toast(String msg) {
        if (toast != null) toast.cancel();
        toast = Toast.makeText(this, msg, Toast.LENGTH_SHORT);
        toast.show();
    }

    void reload() { reload(null); }

    void reload(final Runnable after) {
        if (!loadedOnce) { loading = true; loadFailed = false; refreshAll(); }
        Store.loadAll((Boolean ok, Exception e) -> {
            if (isFinishing()) return;
            loading = false;
            if (ok != null && ok) {
                loadedOnce = true;
                loadFailed = false;
                syncCurrent();
                if (Store.pendingToast != null) { toast(Store.pendingToast); Store.pendingToast = null; }
                if (Store.sessionMobile != null) startPoll();
            } else if (!loadedOnce) {
                loadFailed = true;
                loadError = e != null && e.getMessage() != null ? e.getMessage() : "";
            } else {
                toast(OfflineCache.online(this) ? "Could not refresh. Please try again." : "You're offline — showing saved data");
            }
            refreshAll();
            if (after != null && ok != null && ok) after.run();
        });
    }

    private void syncCurrent() {
        if (curCourse != null) {
            Store.Course fresh = Store.findCourse(curCourse.id);
            if (fresh == null) { curCourse = null; curVideo = null; if (currentView == V_COURSE) goHome(); return; }
            curCourse = fresh;
            if (curVideo != null) {
                Store.Video nv = null;
                for (Store.Video v : fresh.videos) if (v.id.equals(curVideo.id)) nv = v;
                curVideo = nv;
            }
        }
    }

    /** Tells PushManager which member is logged in (same rule as the web: not admin, premium only). */
    private String discSynced = null;

    /** Premium members + admin receive Discussion pushes (FCM topic); everybody else is unsubscribed. */
    private void syncDiscussionTopic() {
        if (loading && Store.sessionMobile != null) return;
        boolean on = Store.adminIn || Store.isPremium();
        String me = Store.adminIn ? "admin" : (Store.sessionMobile == null ? "" : Store.sessionMobile);
        String key = on + ":" + me;
        if (key.equals(discSynced)) return;
        discSynced = key;
        try { PushManager.setDiscussion(getApplicationContext(), on, me); } catch (Throwable ignored) { }
    }

    private void syncPushUser() {
        syncDiscussionTopic();
        if (loading && Store.sessionMobile != null) return;   // members not loaded yet — wait
        String m = Store.sessionMobile != null ? Store.sessionMobile : "";   // admin phone logged in as member must register too
        if (m.equals(pushUserSynced)) return;
        pushUserSynced = m;
        try { PushManager.setUser(getApplicationContext(), m); } catch (Throwable ignored) { }
    }

    void refreshAll() {
        renderUser();
        syncPushUser();
        if (screen != null) screen.refresh();
    }

    void onAdminChanged() { refreshAll(); }

    void onSessionChanged() {
        if (Store.sessionMobile != null) startPoll();
        refreshAll();
    }

    void resumePending() {
        if (pendingVid != null && screen instanceof CourseDetailScreen) {
            String v = pendingVid;
            pendingVid = null;
            ((CourseDetailScreen) screen).play(v);
        }
    }

    void forceLogout(String msg) {
        stopPoll();
        Store.dropSession();
        if (screen instanceof CourseDetailScreen) ((CourseDetailScreen) screen).stopWithMessage(msg);
        curVideo = null;
        refreshAll();
        toast(msg);
    }

    void adminLogout() {
        Store.adminIn = false;
        PushManager.setAdmin(this, false);
        renderUser();
        syncPushUser();
        goHome();
        toast("Logged out");
    }

    void memberLogout() {
        stopPoll();
        Store.memberLogout();
        pendingVid = null;
        curVideo = null;
        renderUser();
        syncPushUser();
        if (currentView == V_COURSE && curCourse != null) openCourseNow(curCourse.id); else refreshAll();
        toast("Logged out");
    }

    // ── Navigation ──────────────────────────────────────────
    // ── Back stack: physical Back returns to the previous page (e.g. course list), not straight to Home ──
    private final ArrayDeque<Runnable> backStack = new ArrayDeque<>();
    private Runnable curReopen = null;      // re-opens the page that is on screen now
    private boolean navigatingBack = false;

    private static boolean isTopLevel(int v) {
        return v == V_HOME || v == V_COURSES || v == V_BOOKS || v == V_MORE || v == V_SEARCH || v == V_ADMIN;
    }

    private void show(Screen s, int view, String title) { show(s, view, title, null); }

    private void show(Screen s, int view, String title, Runnable reopen) {
        if (!navigatingBack && screen != null && curReopen != null && screen != homeScreen
                && (currentView != view || screen.getClass() != s.getClass())) {
            backStack.push(curReopen);
            while (backStack.size() > 20) backStack.removeLast();
        }
        if (isTopLevel(view)) backStack.clear();
        curReopen = reopen;
        if (screen != null && screen != homeScreen) screen.release();
        screen = s;
        currentView = view;
        content.removeAllViews();
        View v;
        if (s == homeScreen && homeView != null) {
            v = homeView;
            if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
            s.refresh();
        } else {
            v = s.build();
            if (s == homeScreen) homeView = v;
        }
        if (view != V_DISCUSS) Glass.clear(v, 3);
        content.addView(v, new FrameLayout.LayoutParams(MATCH, MATCH));
        titleTv.setText(title);
        homeChrome(view == V_HOME || view == V_COURSE || view == V_COURSES || view == V_SEARCH || view == V_PACKAGES || view == V_PKGD || view == V_EXAMD || view == V_NOTICE || view == V_LB || view == V_RQB || view == V_RQBD || view == V_ELIST || (view == V_LIVE && liveExam));
        updateNav(view);
        refreshSecureFlag(view);
        applySplitGuard();
    }

    /** Every screen (course + live included) follows Settings → Screenshot Protection. */
    void refreshSecureFlag(int view) {
        AppSettings.applySecureFlag(this, false);   // follows Settings → Screenshot Protection (course + live too)
    }
    void refreshSecureFlag() { refreshSecureFlag(currentView); }

    // ── Split-screen / floating-window guard (course + live views only) ──
    private TextView splitShield;

    private boolean inMultiWindow() {
        return Build.VERSION.SDK_INT >= 24 && (isInMultiWindowMode() || isInPictureInPictureMode());
    }

    private void applySplitGuard() {
        if (content == null) return;
        boolean guard = inMultiWindow() && (currentView == V_COURSE || currentView == V_LIVE);
        if (guard) {
            if (screen != null) screen.onPause();                 // stop any playing lesson video
            if (splitShield == null) {
                splitShield = new TextView(this);
                splitShield.setBackgroundColor(Color.BLACK);
                splitShield.setTextColor(Color.WHITE);
                splitShield.setTextSize(16);
                splitShield.setGravity(Gravity.CENTER);
                splitShield.setPadding(48, 48, 48, 48);
                splitShield.setText("🔒 Split-screen / floating window এ কোর্স ভিডিও দেখা যাবে না।\nপুরো screen এ ফিরে আসুন।");
                splitShield.setClickable(true);                   // swallow touches
            }
            if (splitShield.getParent() == null) content.addView(splitShield, new FrameLayout.LayoutParams(MATCH, MATCH));
            splitShield.bringToFront();
        } else if (splitShield != null && splitShield.getParent() instanceof ViewGroup) {
            ((ViewGroup) splitShield.getParent()).removeView(splitShield);
        }
    }

    @Override
    public void onMultiWindowModeChanged(boolean isInMultiWindowMode) {
        super.onMultiWindowModeChanged(isInMultiWindowMode);
        applySplitGuard();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        applySplitGuard();                                        // freeform / pop-up resize
    }

    void goHome() {
        curCourse = null;
        curVideo = null;
        pendingVid = null;
        if (homeScreen == null) homeScreen = new PinkHomeScreen(this);
        backStack.clear();
        show(homeScreen, V_HOME, "Rajib E-Face");
        closeDrawer();
    }

    /** true = "Play with Play Store" (official player, nothing can be saved); false = normal player. */
    boolean playStoreMode = false;

    /** Tapping a course asks how to play: Play Store mode (policy-safe) or Normal. */
    void openCourse(final String id) {
        final Store.Course c = Store.findCourse(id);
        if (c == null) return;
        closeDrawer();
        playStoreMode = false;          // no mode popup, one course page with the player inside
        openCourseDetail(c);
    }

    /** Plays one video lesson picked on the course page. */
    void openLesson(String courseId, String videoId) {
        if (!(screen instanceof CourseDetailScreen) || curCourse == null || !curCourse.id.equals(courseId)) openCourseNow(courseId);
        if (screen instanceof CourseDetailScreen) ((CourseDetailScreen) screen).play(videoId);
    }

    /** Course detail page (banner, price, About / Materials / Instructors / Routine, Buy now). */
    void openCourseDetail(Store.Course c) {
        curCourse = c;
        curVideo = null;
        pendingVid = null;
        show(new CourseDetailScreen(this, c), V_COURSE, c.title, () -> openCourseDetail(c));
    }

    /** Opens the course with the mode that is already chosen (also used to refresh after login / logout). */
    void openCourseNow(String id) {
        Store.Course c = Store.findCourse(id);
        if (c == null) return;
        openCourseDetail(c);
        closeDrawer();
    }

    void openPackages() { openSection(""); }

    /** Packages list. section: "" = normal packages | "dept" = Departmental Section | "nondept" = Non Departmental Section. */
    void openSection(final String section) {
        closeDrawer();
        show(new PackagesScreen(this, section), V_PACKAGES, Store.SEC_DEPT.equals(section) ? "Departmental Section" : Store.SEC_NONDEPT.equals(section) ? "Non Departmental Section" : Store.SEC_DAILY.equals(section) ? "Free Daily Model" : "Packages", () -> openSection(section));
    }

    /** Recent Held Question Bank: year == "" shows the year buttons, otherwise the papers of that year. */
    void openRecentQb(final String year) {
        closeDrawer();
        show(new RecentQbScreen(this, year), V_RQB, year.isEmpty() ? "Recent Held Question Bank" : year + " Questions", () -> openRecentQb(year));
    }

    /** One recent question paper: Practice / Exam / Read tabs. */
    void openRecentQbDetail(final String pkgId) {
        show(new RecentQbDetailScreen(this, pkgId), V_RQBD, "Question paper", () -> openRecentQbDetail(pkgId));
        closeDrawer();
    }

    void openLive(boolean exam) {
        liveExam = exam;
        show(exam ? new ExamScreen(this) : new LiveScreen(this, false), V_LIVE, exam ? "Live Exam" : "Live Class", () -> openLive(exam));
        closeDrawer();
    }

    /** Package page: price, exams inside, Buy now. */
    void openPackage(final String pkgId) {
        show(new PackageDetailScreen(this, pkgId), V_PKGD, "Package", () -> openPackage(pkgId));
        closeDrawer();
    }

    /** Exam page: stats, information, notice, leaderboard, Start exam. */
    void openExamDetail(final String pkgId, final String examId) {
        show(new ExamDetailScreen(this, pkgId, examId), V_EXAMD, "Live Exam", () -> openExamDetail(pkgId, examId));
        closeDrawer();
    }

    void openNotice(final String pkgId, final String examId) {
        show(new NoticeScreen(this, pkgId, examId), V_NOTICE, "Routine / notice", () -> openNotice(pkgId, examId));
    }

    /** "See all" of the Live Exam page: tabs Live / Upcoming / Archive / Free (0..3). */
    void openExamList(final int tab) {
        show(new ExamListScreen(this, tab), V_ELIST, "Live Exam", () -> openExamList(ExamListScreen.lastTab));
        closeDrawer();
    }

    /** Routine / notice button on the Live Exam page: every notice of every exam. */
    void openNoticeAll() {
        show(new NoticeScreen(this, "", ""), V_NOTICE, "Routine / notice", () -> openNoticeAll());
    }

    void openLeaderboard(final String pkgId, final String examId) {
        show(new LeaderboardScreen(this, pkgId, examId), V_LB, "Leaderboard", () -> openLeaderboard(pkgId, examId));
    }

    /** In-app exam (MCQ or written) from an exam package. */
    void openExam(final String pkgId, final String examId) {
        show(new ExamTakeScreen(this, pkgId, examId), V_EXAM, "Exam", () -> openExam(pkgId, examId));
        closeDrawer();
    }

    /** Admin: submissions of one exam. */
    void openSubmissions(final String pkgId, final String examId) {
        show(new SubmissionsScreen(this, pkgId, examId), V_SUBS, "Submissions", () -> openSubmissions(pkgId, examId));
        closeDrawer();
    }

    void openAdmin() {
        closeDrawer();
        if (!Store.adminIn) { dialogs.adminLogin(); return; }
        show(new AdminScreen(this), V_ADMIN, "Admin Panel");
    }

    void openManage() { openAdmin(); }

    // ── Bottom navigation (Home · Courses · Live Exam · Books · More) ──
    private ImageView navIcon(int res, float sizeDp, int tint) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_IN);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return v;
    }

    private void updateNav(int view) {
        if (navBar == null) return;
        boolean show = view == V_HOME || view == V_BOOKS || view == V_MORE || view == V_RES || view == V_INFO
            || view == V_SEARCH || view == V_INBOX || view == V_OFFLINE || view == V_SETTINGS || view == V_QB
            || view == V_COURSES || (view == V_LIVE && liveExam);
        navBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        boolean dk = PinkHomeScreen.isDark(this);
        int bg = dk ? 0xFF1E1620 : Color.WHITE, muted = dk ? 0xFFB9A4AC : 0xFF8A737B, soft = dk ? 0xFF2B1D25 : 0xFFFFF1F4;
        int accent = PinkHomeScreen.PINK;
        if (view == V_COURSES) { accent = Ui.GREEN; soft = dk ? 0xFF1F3A30 : 0xFFDDEFE6; }   // Courses tab uses the green theme
        int sel = view == V_HOME ? 0 : view == V_COURSES ? 1 : view == V_LIVE ? 2 : view == V_BOOKS ? 3
            : (view == V_MORE || view == V_RES || view == V_INFO || view == V_SETTINGS) ? 4 : -1;
        navBar.setBackgroundColor(dk ? 0xB31E1620 : 0xB3FFFFFF);      // frosted
        navBar.setElevation(0);
        Glass.navBar(getWindow());
        navBar.removeAllViews();
        int[] res = {R.drawable.ic_h_home_f, R.drawable.ic_h_cap, R.drawable.ic_h_exam, R.drawable.ic_h_book, R.drawable.ic_h_apps};
        String[] names = {"Home", "Courses", "Live Exam", "Books", "More"};
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            boolean on = i == sel;
            LinearLayout it = new LinearLayout(this);
            it.setOrientation(LinearLayout.VERTICAL);
            it.setGravity(Gravity.CENTER);
            FrameLayout pill = new FrameLayout(this);
            if (on) pill.setBackground(Ui.bg(this, soft, 16, 0));
            pill.addView(navIcon(res[i], 22, on ? accent : muted),
                new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER));
            it.addView(pill, new LinearLayout.LayoutParams(Ui.dp(this, 54), Ui.dp(this, 30)));
            it.addView(Ui.tv(this, names[i], 11, on ? accent : muted, on), Ui.lpm(this, WRAP, WRAP, 0, 2, 0, 0));
            Ui.pressFx(it);
            it.setOnClickListener(v -> {
                if (k == 0) goHome();
                else if (k == 1) openCoursesTab();
                else if (k == 2) openLive(true);
                else if (k == 3) openBooks(false);
                else openMore();
            });
            navBar.addView(it, new LinearLayout.LayoutParams(0, MATCH, 1f));
        }
    }

    void refreshNav() { updateNav(currentView); }

    void openCoursesTab() { openCourses("job"); }

    void openCourses(String category) {
        show(new CoursesScreen(this, category), V_COURSES, "Courses", () -> openCourses(category));
        closeDrawer();
    }

    void openBooks(boolean ebook) {
        booksE = ebook;
        show(new BooksScreen(this, ebook), V_BOOKS, ebook ? "E-Books" : "Book Store", () -> openBooks(ebook));
        closeDrawer();
    }

    void openMore() {
        show(new MoreScreen(this), V_MORE, "More", () -> openMore());
        closeDrawer();
    }

    void openInfo(String kind) {
        infoKind = kind;
        show(new InfoScreen(this, kind), V_INFO, InfoScreen.title(kind), () -> openInfo(kind));
        closeDrawer();
    }

    void openSearch() {
        show(new SearchScreen(this), V_SEARCH, "Search", () -> openSearch());
        closeDrawer();
    }

    /** More → Appearance: "system" | "light" | "dark". */
    void setThemeMode(String mode) {
        getSharedPreferences("rf_home", MODE_PRIVATE).edit().putString("mode", mode).putBoolean("dark", "dark".equals(mode)).apply();
        if (homeScreen instanceof PinkHomeScreen) ((PinkHomeScreen) homeScreen).rebuild();
        updateNav(currentView);
    }

    void openResources(String type) {
        resType = type;
        show(new ResourceScreen(this, type), V_RES, Dialogs.resTypeName(type), () -> openResources(type));
        closeDrawer();
    }

    void openDiscussion() {
        show(new DiscussionScreen(this), V_DISCUSS, "Discussion", () -> openDiscussion());
        closeDrawer();
    }

    // ── File picker (Discussion attachments) ────────────────
    interface PickCb { void onPicked(android.net.Uri uri); }
    private static final int REQ_PICK = 7301;
    private PickCb pickCb;

    void pickFile(String mime, PickCb cb) {
        pickCb = cb;
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType(mime);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "Select"), REQ_PICK);
        } catch (Exception e) {
            pickCb = null;
            toast("Could not open the file picker");
        }
    }

    // ── Camera (written-exam answer photos) ──
    private static final int REQ_CAM = 7302;
    private android.net.Uri camUri;
    private PickCb camCb;

    void capturePhoto(final PickCb cb) {
        askPermission(android.Manifest.permission.CAMERA, ok -> {
            if (!ok) { toast("Allow the camera to take a photo"); return; }
            try {
                java.io.File f = java.io.File.createTempFile("answer_", ".jpg", getCacheDir());
                camUri = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".provider", f);
                camCb = cb;
                Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
                i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, camUri);
                i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivityForResult(i, REQ_CAM);
            } catch (Exception e) {
                camCb = null;
                toast("Could not open the camera");
            }
        });
    }

    // ── Runtime permission helper (voice messages need the microphone) ──
    interface PermCb { void result(boolean granted); }
    private PermCb permCb;

    void askPermission(String perm, PermCb cb) {
        if (android.os.Build.VERSION.SDK_INT < 23
            || checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            cb.result(true);
            return;
        }
        permCb = cb;
        requestPermissions(new String[]{perm}, 502);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == 502) {
            PermCb cb = permCb;
            permCb = null;
            if (cb != null) cb.result(res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK) {
            PickCb cb = pickCb;
            pickCb = null;
            if (res == RESULT_OK && data != null && data.getData() != null && cb != null) cb.onPicked(data.getData());
        }
        if (req == REQ_CAM) {
            PickCb cb = camCb;
            android.net.Uri u = camUri;
            camCb = null;
            if (res == RESULT_OK && cb != null && u != null) cb.onPicked(u);
        }
    }

    void openMembers() {
        if (!Store.adminIn) return;
        show(new MembersScreen(this), V_MEMBERS, "Premium Members");
        closeDrawer();
    }

    void openServer() {
        if (!Store.adminIn) return;
        show(new ServerScreen(this), V_SERVER, "Server Control");
        closeDrawer();
    }

    void openQb() {
        show(new QbScreen(this), V_QB, "MCQ Practice", () -> openQb());
        closeDrawer();
    }

    void openOffline() {
        show(new OfflineScreen(this), V_OFFLINE, "Offline Lessons", () -> openOffline());
        closeDrawer();
    }

    void openFeedbackInbox() {
        if (!Store.adminIn) return;
        show(new FeedbackScreen(this), V_FEEDBACK, "Feedback");
        closeDrawer();
    }

    void openSettings() {
        show(new SettingsScreen(this), V_SETTINGS, "Settings", () -> openSettings());
        closeDrawer();
    }

    void openInbox() {
        if (bellDot != null) bellDot.setVisibility(View.GONE);
        show(new InboxScreen(this), V_INBOX, "Notifications");
        closeDrawer();
    }

    /** Shows / hides the red dot on the bell. {@code check} = ask the server whether something new arrived. */
    void updateBell(boolean check) {
        if (bellDot == null) return;
        if (!check) { bellDot.setVisibility(View.GONE); return; }
        long now = System.currentTimeMillis();
        if (now - lastUnreadCheck < 15000) return;
        lastUnreadCheck = now;
        try {
            Store.async(() -> Fs.query("push_messages", null, null, null, "at", true, 30),
                (java.util.List<Fs.Doc> docs, Exception err) -> {
                    if (err != null || docs == null || isFinishing() || bellDot == null) return;
                    long seen = PushManager.inboxSeen(this);
                    if (seen == 0) { PushManager.inboxMarkSeen(this, now); return; }   // first run: nothing is "new"
                    boolean fresh = false;
                    for (Fs.Doc d : docs) {
                        long at = Fs.num(d.data, "at");
                        if (at <= seen) continue;
                        if (Store.notifForMe(Fs.text(d.data, "target"), Fs.text(d.data, "mobile"), Fs.text(d.data, "batch"))) { fresh = true; break; }
                    }
                    bellDot.setVisibility(fresh && currentView != V_INBOX ? View.VISIBLE : View.GONE);
                });
        } catch (Throwable ignored) { }
    }

    void openNotify() {
        if (!Store.adminIn) return;
        show(new NotifyScreen(this), V_NOTIFY, "Notification Center");
        closeDrawer();
    }

    /** Opens an in-app WebView (YouTubeActivity) – no external browser/app is launched. */
    private void openWeb(String url, String title, boolean studio, boolean browser) {
        closeDrawer();
        Intent i = new Intent(this, YouTubeActivity.class);
        i.putExtra("url", url);
        i.putExtra("title", title);
        if (studio) i.putExtra("upload", true);     // desktop site + file picker for uploads
        if (browser) i.putExtra("browser", true);   // plain browser behaviour
        startActivity(i);
    }

    @Override
    public void onBackPressed() {
        if (screen != null && screen.onBack()) return;
        if (!backStack.isEmpty() && currentView != V_HOME) {
            Runnable r = backStack.pop();
            navigatingBack = true;
            try { r.run(); } finally { navigatingBack = false; }
            return;
        }
        if (Store.adminIn && (currentView == V_MANAGE || currentView == V_MEMBERS || currentView == V_NOTIFY
                || currentView == V_FEEDBACK || currentView == V_SERVER)) openAdmin();
        else if (currentView != V_HOME) goHome();
        else super.onBackPressed();
    }

    // ── Lifecycle ───────────────────────────────────────────
    @Override
    protected void onResume() {
        super.onResume();
        updater.onResume();
        applySplitGuard();
        if (screen != null && !(inMultiWindow() && (currentView == V_COURSE || currentView == V_LIVE))) screen.onResume();
        OfflineGuard.checkIfDue(this);       // daily internet check that keeps offline lessons unlocked
        if (Store.sessionMobile != null) startPoll();
        updateBell(true);
        if (PaymentActivity.pending) {      // back from the bKash page: refresh member / premium status
            PaymentActivity.pending = false;
            reload();
        }
    }

    @Override
    protected void onPause() {
        updater.onPause();
        if (screen != null) screen.onPause();
        stopPoll();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopPoll();
        if (screen != null) screen.release();
        super.onDestroy();
    }

    private void startPoll() {
        if (polling || Store.sessionMobile == null) return;
        polling = true;
        handler.removeCallbacks(pollTask);
        handler.post(pollTask);
    }

    private void stopPoll() {
        polling = false;
        handler.removeCallbacks(pollTask);
    }

    // ── Top-bar user area ───────────────────────────────────
    void renderUser() {
        if (userArea == null) return;
        userArea.removeAllViews();
        if (Store.adminIn) {
            userArea.addView(chip("Admin", "Administrator access", false));
            return;
        }
        if (Store.isPremium()) {
            Store.Member m = Store.curMember();
            String sub = "Premium · " + Store.accessLabel(m) + (m.expiry.isEmpty() ? "" : " · until " + m.expiry);
            userArea.addView(chip(m.name.isEmpty() ? "Member" : m.name, sub, true));
            return;
        }
        Store.Member free = Store.curMember();
        if (Store.sessionMobile != null && free != null) {
            userArea.addView(chip(free.name.isEmpty() ? "Member" : free.name, "Free account", true));
            return;
        }
        TextView login = Ui.btn(this, "Login", Ui.B_OUTLINE, v -> dialogs.memberLogin());
        login.setMinHeight(Ui.dp(this, 36));
        login.setTextSize(12.5f);
        login.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        login.setTextColor(Ui.WHITE);
        login.setBackground(Ui.bg(this, 0x24FFFFFF, 10, 0x59FFFFFF));
        TextView prem = Ui.btn(this, "★ Premium", Ui.B_PRIMARY, v -> dialogs.pay());
        prem.setMinHeight(Ui.dp(this, 36));
        prem.setTextSize(12.5f);
        prem.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        prem.setTextColor(Ui.TEAL2);
        prem.setBackground(Ui.bg(this, Ui.WHITE, 10, 0));
        userArea.addView(login, Ui.lpm(this, WRAP, WRAP, 0, 0, 6, 0));
        userArea.addView(prem);
    }

    private View chip(final String name, final String sub, final boolean canLogout) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(Ui.bg(this, 0x24FFFFFF, 20, 0x59FFFFFF));
        c.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
        TextView av = Ui.tv(this, name.trim().isEmpty() ? "U" : name.trim().substring(0, 1).toUpperCase(), 13, Ui.TEAL2, true);
        av.setGravity(Gravity.CENTER);
        av.setBackground(Ui.circle(Ui.WHITE));
        c.addView(av, Ui.lpm(this, Ui.dp(this, 28), Ui.dp(this, 28), 0, 0, 8, 0));
        TextView n = Ui.ellipsized(this, name, 13, Ui.WHITE, true, 1);
        n.setMaxWidth(Ui.dp(this, 110));
        c.addView(n);
        Ui.pressFx(c);
        c.setOnClickListener(v -> {
            final Ui.Modal m = new Ui.Modal(this, name, sub);
            if (canLogout) m.col("Logout", Ui.B_OUTLINE, x -> { m.dismiss(); memberLogout(); });
            m.col("Close", Ui.B_GHOST, x -> m.dismiss());
            m.show();
        });
        return c;
    }

    // ── Side drawer ─────────────────────────────────────────
    private void closeDrawer() {
        if (drawer != null) {
            try { drawer.dismiss(); } catch (Exception ignored) { }
            drawer = null;
        }
    }

    /** Admin Panel buttons: translucent white rounded buttons, like .btn-admin-action. */
    private View adminBtn(String text, boolean danger, final Runnable onClick) {
        TextView b = Ui.tv(this, text, 13, danger ? 0xFFFCA5A5 : Ui.WHITE, true);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(Ui.bg(this, 0x1FFFFFFF, 12, 0x2EFFFFFF));
        b.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        Ui.pressFx(b);
        b.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.setMargins(0, 0, 0, Ui.dp(this, 6));
        b.setLayoutParams(lp);
        return b;
    }

    // ── Edge-swipe gesture: swipe right from the left edge opens the sidebar ──
    private float swX, swY;
    private boolean swTracking, swDone;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        boolean barShown = topBar != null && topBar.getVisibility() == View.VISIBLE;
        if (android.os.Build.VERSION.SDK_INT >= 29 && ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            View dv = getWindow().getDecorView();         // keep the back gesture off part of the left edge
            int mid = dv.getHeight() / 2, half = Ui.dp(this, 100);
            dv.setSystemGestureExclusionRects(java.util.Collections.singletonList(
                new android.graphics.Rect(0, mid - half, Ui.dp(this, 40), mid + half)));
        }
        if ((barShown || currentView == V_HOME) && drawer == null) {
            switch (ev.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    swX = ev.getRawX(); swY = ev.getRawY();
                    // left half of the screen: the very edge belongs to the system back gesture
                    swTracking = swX <= getResources().getDisplayMetrics().widthPixels * 0.5f
                        && !ownsSwipe(getWindow().getDecorView(), Math.round(swX), Math.round(swY));
                    swDone = false;
                    break;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (swTracking && !swDone) {
                        float dx = ev.getRawX() - swX, dy = Math.abs(ev.getRawY() - swY);
                        if (dx > Ui.dp(this, 56) && dx > dy * 1.5f) {
                            swDone = true;
                            android.view.MotionEvent cancel = android.view.MotionEvent.obtain(ev);
                            cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                            super.dispatchTouchEvent(cancel);
                            cancel.recycle();
                            showDrawer();
                            return true;
                        }
                    }
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    swTracking = false;
                    break;
                default: break;
            }
            if (swDone) return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    /** True if the view under the finger needs a right swipe itself (sideways list or banner). */
    private boolean ownsSwipe(View v, int x, int y) {
        android.graphics.Rect r = new android.graphics.Rect();
        if (v.getVisibility() != View.VISIBLE || !v.getGlobalVisibleRect(r)) return false;
        int[] at = new int[2];
        getWindow().getDecorView().getLocationOnScreen(at);
        r.offset(at[0], at[1]);
        if (!r.contains(x, y)) return false;
        if (v instanceof android.widget.ViewFlipper || v.canScrollHorizontally(-1)) return true;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (ownsSwipe(g.getChildAt(i), x, y)) return true;
        }
        return false;
    }

    /** One sidebar row: icon, name, chevron. */
    private View menuRow(int icon, int color, String text, int ink, final Runnable go) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        row.addView(MenuIcon.box(this, icon, color), Ui.lpm(this, Ui.dp(this, 36), Ui.dp(this, 36), 0, 0, 12, 0));
        row.addView(Ui.tv(this, text, 14.5f, ink, true), new LinearLayout.LayoutParams(0, WRAP, 1f));
        row.addView(Ui.tv(this, "›", 20, ink, false));
        Ui.pressFx(row);
        row.setOnClickListener(v -> go.run());
        return row;
    }

    /** Round profile picture: the member's uploaded photo, or a person icon. */
    View profileAvatar(int sizeDp, boolean signed, final Runnable onTap) {
        FrameLayout box = new FrameLayout(this);
        FrameLayout inner = new FrameLayout(this);
        inner.setBackground(Ui.circle(0x33FFFFFF));
        inner.setClipToOutline(true);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_c_person);
        icon.setColorFilter(Color.WHITE);
        icon.setPadding(Ui.dp(this, sizeDp / 5), Ui.dp(this, sizeDp / 5), Ui.dp(this, sizeDp / 5), Ui.dp(this, sizeDp / 5));
        inner.addView(icon, new FrameLayout.LayoutParams(MATCH, MATCH));
        Store.Member m = Store.curMember();
        if (signed && m != null && !Store.safeUrl(m.photo).isEmpty()) {
            ImageView pic = new ImageView(this);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            inner.addView(pic, new FrameLayout.LayoutParams(MATCH, MATCH));
            HomeCards.load(pic, m.photo);
        }
        int ring = Ui.dp(this, 3);
        box.setBackground(ringDrawable());
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(MATCH, MATCH);
        ip.setMargins(ring, ring, ring, ring);
        box.addView(inner, ip);
        if (signed) {
            TextView cam = Ui.tv(this, "\uD83D\uDCF7", 10, Color.BLACK, false);
            cam.setGravity(Gravity.CENTER);
            cam.setBackground(Ui.circle(Color.WHITE));
            box.addView(cam, new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.BOTTOM | Gravity.END));
        }
        box.setOnClickListener(v -> { if (signed) onTap.run(); else { closeDrawer(); dialogs.memberLogin(); } });
        return box;
    }

    private android.graphics.drawable.GradientDrawable ringDrawable() {
        android.graphics.drawable.GradientDrawable g = Ui.circle(0x22000000);
        g.setStroke(Ui.dp(this, 2), 0xE6FFFFFF);
        return g;
    }

    /** Member picks a photo, it is uploaded, and saved on their account so it shows in the sidebar. */
    void changeProfilePhoto(final Runnable after) {
        final String mobile = Store.sessionMobile;
        final Store.Member me = Store.curMember();
        if (mobile == null || me == null) { toast("Sign in first"); return; }
        pickFile("image/*", uri -> {
            toast("Uploading photo…");
            final android.content.Context app = getApplicationContext();
            Store.async(() -> {
                Cloud.Meta meta = Cloud.meta(app, uri);
                if (meta.size > 10L * 1024 * 1024) throw new Exception("Photo is too large (max 10 MB)");
                Cloud.Result r = Cloud.upload(app, uri, meta, pct -> { });
                java.util.Map<String, Object> u = new java.util.LinkedHashMap<>();
                u.put("photo", r.url);
                Fs.update("_member_" + mobile, u);
                return r;
            }, (Cloud.Result r, Exception e) -> {
                if (e != null || r == null) { toast(e != null && e.getMessage() != null && e.getMessage().startsWith("Photo") ? e.getMessage() : "Could not upload the photo"); return; }
                me.photo = r.url;
                toast("Profile photo updated");
                if (after != null) after.run();
            });
        });
    }

    void showDrawer() {
        closeDrawer();
        final Dialog d = new Dialog(this) {
            private float x0, y0;
            // watch the swipe before rows and the scroll view take the touch
            @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); y0 = e.getRawY(); }
                else if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) {
                    float dx = e.getRawX() - x0, dy = Math.abs(e.getRawY() - y0);
                    if (dx < -Ui.dp(getContext(), 50) && -dx > dy * 1.5f) { dismiss(); return true; }
                }
                return super.dispatchTouchEvent(e);
            }
        };
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        drawer = d;
        boolean dk = PinkHomeScreen.isDark(this);
        final int ink = dk ? 0xFFF6EAEE : 0xFF2A1B20;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(dk ? 0xFF17121A : Color.WHITE);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setBackground(Ui.grad(this, PinkHomeScreen.PINK, PinkHomeScreen.CORAL, 0));
        top.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        ImageView sideLogo = new ImageView(this);
        sideLogo.setOnLongClickListener(v -> {                 // hidden entry for the admin
            if (!Store.adminIn) { closeDrawer(); dialogs.adminLogin(); }
            return true;
        });
        sideLogo.setImageResource(R.drawable.logo_word);
        sideLogo.setContentDescription("Rajib E-Face");
        sideLogo.setBackground(Ui.bg(this, Color.WHITE, 12, 0));
        sideLogo.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        top.addView(sideLogo, Ui.lpm(this, Ui.dp(this, 170), Ui.dp(this, 70), 0, 0, 0, 0));
        final Store.Member m = Store.curMember();
        final boolean signed = Store.sessionMobile != null && m != null;
        String who = signed && !m.name.trim().isEmpty() ? m.name.trim() : signed ? "Member" : "Sign in";
        LinearLayout prof = new LinearLayout(this);
        prof.setOrientation(LinearLayout.HORIZONTAL);
        prof.setGravity(Gravity.CENTER_VERTICAL);
        // avatar: uploaded photo if there is one, otherwise a person icon; tap it to change the photo
        prof.addView(profileAvatar(64, signed, () -> changeProfilePhoto(() -> { if (drawer != null) showDrawer(); })),
            new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));
        LinearLayout who2 = new LinearLayout(this);
        who2.setOrientation(LinearLayout.VERTICAL);
        who2.addView(Ui.ellipsized(this, who, 18, Ui.WHITE, true, 1));
        TextView sub = Ui.tv(this, signed ? Store.sessionMobile : "Tap to sign in", 13.5f, 0xE6FFFFFF, false);
        who2.addView(sub, Ui.lpm(this, WRAP, WRAP, 0, 2, 0, 0));
        Ui.pressFx(who2);
        who2.setOnClickListener(v -> { if (signed) openMore(); else { closeDrawer(); dialogs.memberLogin(); } });
        prof.addView(who2, Ui.lpm(this, 0, WRAP, 14, 0, 0, 0));
        ((LinearLayout.LayoutParams) who2.getLayoutParams()).weight = 1;
        top.addView(prof, Ui.lpm(this, MATCH, WRAP, 0, 16, 0, 0));
        col.addView(top, new LinearLayout.LayoutParams(MATCH, WRAP));

        ScrollView sv = new ScrollView(this);
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.VERTICAL);
        nav.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 16));
        sv.addView(nav, new ScrollView.LayoutParams(MATCH, WRAP));
        col.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        nav.addView(menuRow(R.drawable.ic_h_home, 0xFF17915A, "Home", ink, this::goHome));
        nav.addView(menuRow(R.drawable.ic_h_cap, 0xFF2563EB, "Courses", ink, this::openCoursesTab));
        nav.addView(menuRow(R.drawable.ic_h_exam, 0xFF7C3AED, "Live Exam", ink, () -> openLive(true)));
        nav.addView(menuRow(R.drawable.ic_h_bookopen, 0xFFEA7B2C, "Book Store", ink, () -> openBooks(false)));
        nav.addView(menuRow(R.drawable.ic_h_book, 0xFF0E9F8E, "E-Book", ink, () -> openBooks(true)));
        nav.addView(menuRow(R.drawable.ic_h_job, 0xFFDB2777, "Job Circular", ink, () -> openResources(Store.R_CIRCULAR)));
        nav.addView(menuRow(R.drawable.ic_h_learn, 0xFF0E8A55, "Study Tools", ink, () -> { closeDrawer(); startActivity(new Intent(this, StudyToolsActivity.class)); }));
        nav.addView(menuRow(R.drawable.ic_m_shield, 0xFF2563EB, "Focus Mode", ink, () -> { closeDrawer(); startActivity(new Intent(this, FocusActivity.class)); }));
        nav.addView(menuRow(R.drawable.ic_h_apps, 0xFF7C3AED, "Phone Mode", ink, () -> { closeDrawer(); PhoneMode.showSetup(this); }));
        nav.addView(menuRow(R.drawable.ic_m_shield, 0xFFDB2777, "Apps Lock", ink, () -> { closeDrawer(); startActivity(new Intent(this, AppsLockActivity.class)); }));
        nav.addView(menuRow(R.drawable.ic_m_phone, 0xFF0E9F8E, "Telephone", ink, () -> { closeDrawer(); startActivity(new Intent(this, MessengerActivity.class)); }));
        nav.addView(menuRow(R.drawable.ic_m_link, 0xFF17915A, "GitHub", ink, () -> { closeDrawer(); startActivity(new Intent(this, GitHubActivity.class)); }));
        nav.addView(menuRow(R.drawable.ic_m_blog, 0xFF17915A, "Blogs", ink, () -> openResources(Store.R_BLOG)));
        nav.addView(menuRow(R.drawable.ic_h_faq, 0xFF2563EB, "FAQ", ink, () -> openInfo("faq")));
        nav.addView(menuRow(R.drawable.ic_m_info, 0xFF7C3AED, "About Rajib E-Face", ink, () -> openInfo("about")));
        nav.addView(menuRow(R.drawable.ic_m_phone, 0xFFEA7B2C, "Contact us", ink, () -> openInfo("contact")));
        nav.addView(menuRow(R.drawable.ic_m_link, 0xFF0E9F8E, "Important links", ink, () -> openResources(Store.R_LINK)));
        View sep = new View(this);
        sep.setBackgroundColor(0x33888888);
        nav.addView(sep, Ui.lpm(this, MATCH, 2, 16, 8, 16, 8));
        nav.addView(menuRow(R.drawable.ic_m_shield, 0xFF7C3AED, "Privacy policy", ink, () -> openInfo("privacy")));
        nav.addView(menuRow(R.drawable.ic_m_terms, 0xFFDB2777, "Terms and conditions", ink, () -> openInfo("terms")));
        nav.addView(menuRow(R.drawable.ic_m_refund, 0xFFEA7B2C, "Refund policy", ink, () -> openInfo("refund")));

        nav.addView(Ui.tv(this, "Theme", 15, ink, true), Ui.lpm(this, WRAP, WRAP, 16, 12, 0, 8));
        LinearLayout themes = new LinearLayout(this);
        String cur = PinkHomeScreen.themeMode(this);
        for (final String[] o : new String[][]{{"system", "System"}, {"light", "Light"}, {"dark", "Dark"}}) {
            boolean on = o[0].equals(cur);
            TextView c = Ui.tv(this, o[1], 13, on ? Ui.WHITE : ink, true);
            c.setGravity(Gravity.CENTER);
            c.setBackground(Ui.bg(this, on ? PinkHomeScreen.PINK : 0x14888888, 10, 0));
            c.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            c.setOnClickListener(v -> {
                closeDrawer();
                setThemeMode(o[0]);
                if (currentView == V_HOME) homeChrome(true);
                else if (currentView == V_COURSES) openCoursesTab();
                else if (currentView == V_LIVE && liveExam) openLive(true);
                else if (currentView == V_MORE) openMore();
            });
            themes.addView(c, new LinearLayout.LayoutParams(0, WRAP, 1f));
        }
        nav.addView(themes, Ui.lpm(this, MATCH, WRAP, 16, 0, 16, 0));

        if (Store.adminIn) {
            LinearLayout bottom = new LinearLayout(this);
            bottom.setOrientation(LinearLayout.VERTICAL);
            bottom.setBackgroundColor(Ui.TEAL2);
            bottom.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            TextView al = Ui.tv(this, "ADMIN PANEL", 10, 0xFFFCD34D, true);
            al.setLetterSpacing(0.1f);
            al.setPadding(Ui.dp(this, 6), 0, 0, Ui.dp(this, 8));
            bottom.addView(al);
            // the admin list scrolls inside a bounded area so the course list above it keeps room on small phones
            LinearLayout adm = new LinearLayout(this);
            adm.setOrientation(LinearLayout.VERTICAL);
            adm.addView(adminBtn("🛠  Admin Panel", false, this::openAdmin));
                adm.addView(adminBtn("⭐  Premium Members", false, this::openMembers));
            adm.addView(adminBtn("🔔  Notification Center", false, this::openNotify));
            adm.addView(adminBtn("💬  Feedback Inbox", false, this::openFeedbackInbox));
            adm.addView(adminBtn("🌐  Safe Browser", false, () -> { closeDrawer(); startActivity(new Intent(this, SafeBrowserActivity.class)); }));
            adm.addView(adminBtn("▶️  YouTube", false, () -> openWeb("https://m.youtube.com/", "YouTube", false, false)));
            adm.addView(adminBtn("🔍  Google", false, () -> openWeb("https://www.google.com/", "Google", false, true)));
            adm.addView(adminBtn("🎬  YouTube Studio", false, () -> openWeb("https://studio.youtube.com/", "YouTube Studio", true, false)));
            adm.addView(adminBtn("⚙️  Live & Premium Settings", false, () -> { closeDrawer(); dialogs.liveSettings(); }));
            adm.addView(adminBtn("🖥  Server A / B Control", false, this::openServer));
            adm.addView(adminBtn("⎋  Logout", true, () -> { closeDrawer(); adminLogout(); }));
            ScrollView asv = new ScrollView(this);
            asv.addView(adm, new ScrollView.LayoutParams(MATCH, WRAP));
            bottom.addView(asv, new LinearLayout.LayoutParams(MATCH, Math.round(getResources().getDisplayMetrics().heightPixels * 0.34f)));
            col.addView(bottom, new LinearLayout.LayoutParams(MATCH, WRAP));
        }

        d.setContentView(col);
        Window w = d.getWindow();
        if (w != null) {
            int sw = getResources().getDisplayMetrics().widthPixels;
            int width = Math.min(Ui.dp(this, 280), Math.round(sw * 0.80f));
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.START | Gravity.TOP);
            w.setLayout(width, MATCH);
            w.setDimAmount(0.45f);
        }
        if (w != null) w.setWindowAnimations(R.style.DrawerAnim);
        d.setCanceledOnTouchOutside(true);
        d.setOnDismissListener(x -> { if (drawer == d) drawer = null; });
        d.show();
    }
}
