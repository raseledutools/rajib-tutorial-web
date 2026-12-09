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

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((th, ex) -> {
            saveCrash(this, ex);
            if (prev != null) prev.uncaughtException(th, ex);
        });
        if (slotOfProcess() > 0) return;
        try {
            BlackBoxCore.get().doCreate();
            ControlOverlay.install();
            // warm up the Chromium engine while the app is idle, so the first site opens faster
            android.os.Looper.myQueue().addIdleHandler(() -> {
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
