package com.rajibtutorial.rasclone;

import android.app.Application;
import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.FileReader;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.configuration.ClientConfiguration;

/** Starts the virtual engine. Runs in the host process and in every clone process. */
public class App extends Application {

    /** Name of this process, e.g. "com.rajibtutorial.rasclone:c3". */
    private static String processName() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/cmdline"))) {
            String s = r.readLine();
            if (s != null) {
                int z = s.indexOf('\0');
                return z >= 0 ? s.substring(0, z) : s.trim();
            }
        } catch (Throwable ignored) {
            // unreadable: treat as the host process
        }
        return "";
    }

    /** True in the AI group chat process (":grp"). */
    static boolean isGroupProcess() {
        return processName().endsWith(":grp");
    }

    /** 1..5 when this is one of the Claude slot processes (":c1" .. ":c5"), else 0. */
    static int slotOfProcess() {
        String n = processName();
        int i = n.lastIndexOf(":c");
        if (i >= 0 && n.length() == i + 3 && Character.isDigit(n.charAt(i + 2))) return n.charAt(i + 2) - '0';
        return 0;
    }

    /** Saves a crash stack trace to files/crash.txt so the cause can be read later. */
    static void saveCrash(Context c, Throwable t) {
        try {
            java.io.StringWriter sw = new java.io.StringWriter();
            t.printStackTrace(new java.io.PrintWriter(sw));
            java.io.File dir = c.getExternalFilesDir(null);
            if (dir == null) dir = c.getFilesDir();
            try (java.io.FileWriter w = new java.io.FileWriter(new java.io.File(dir, "crash.txt"), true)) {
                w.write(new java.util.Date() + " [" + processName() + "]\n" + sw + "\n\n");
            }
        } catch (Throwable ignored) {
            // logging is best-effort
        }
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        if (isGroupProcess()) {
            // AI group chat: its own web data (own Claude / Gemini / ChatGPT logins), no clone engine
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                try {
                    android.webkit.WebView.setDataDirectorySuffix("grp");
                } catch (Throwable t) {
                    Log.e("RasClone", "grp data suffix failed", t);
                }
            }
            return;
        }
        int slot = slotOfProcess();
        if (slot > 0) {
            // a Claude slot: its own web data (own login), and no clone engine
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                try {
                    android.webkit.WebView.setDataDirectorySuffix("claude" + slot);
                } catch (Throwable t) {
                    Log.e("RasClone", "data suffix failed", t);
                }
            }
            return;
        }
        // the engine's :black service process must not share the host's WebView data directory
        // (Chromium allows one process per directory; sharing made every site crash)
        if (android.os.Build.VERSION.SDK_INT >= 28 && processName().endsWith(":black")) {
            try {
                android.webkit.WebView.setDataDirectorySuffix("black");
            } catch (Throwable t) {
                Log.e("RasClone", "black data suffix failed", t);
            }
        }
        try {
            BlackBoxCore.get().closeCodeInit();
            BlackBoxCore.get().onBeforeMainApplicationAttach(this, base);
            BlackBoxCore.get().doAttachBaseContext(base, new ClientConfiguration() {
                @Override
                public String getHostPackageName() {
                    return base.getPackageName();
                }
            });
            BlackBoxCore.get().onAfterMainApplicationAttach(this, base);
        } catch (Throwable t) {
            Log.e("RasClone", "engine attach failed", t);
        }
    }

    /** If the main thread is stuck for 3+ seconds (the "isn't responding" dialog), its stack is written to files/crash.txt. */
    private void startFreezeWatch() {
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        final Thread mainThread = android.os.Looper.getMainLooper().getThread();
        Thread t = new Thread(() -> {
            final long[] lastTick = {System.currentTimeMillis()};
            boolean logged = false;
            while (true) {
                try {
                    main.post(() -> lastTick[0] = System.currentTimeMillis());
                    Thread.sleep(1000);
                    long stuck = System.currentTimeMillis() - lastTick[0];
                    if (stuck >= 3000 && !logged) {
                        logged = true;
                        StringBuilder sb = new StringBuilder("MAIN THREAD FROZEN " + stuck + "ms\n");
                        for (StackTraceElement e : mainThread.getStackTrace()) sb.append("  at ").append(e).append('\n');
                        saveCrash(this, new Throwable(sb.toString()));
                    } else if (stuck < 1500) {
                        logged = false;
                    }
                } catch (Throwable ignored) {
                    return;
                }
            }
        }, "rc-freeze-watch");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((th, ex) -> {
            saveCrash(this, ex);
            if (prev != null) prev.uncaughtException(th, ex);
        });
        startFreezeWatch();
        if (slotOfProcess() > 0 || isGroupProcess()) return;
        try {
            BlackBoxCore.get().doCreate();
            ControlOverlay.install();
            // warm up the Chromium engine while the app is idle, so the first site opens faster
            if (getPackageName().equals(processName())) android.os.Looper.myQueue().addIdleHandler(() -> {
                try {
                    new android.webkit.WebView(this).destroy();
                } catch (Throwable ignored) {
                    // prewarm is best-effort
                }
                return false;
            });
        } catch (Throwable t) {
            Log.e("RasClone", "engine start failed", t);
        }
    }
}
