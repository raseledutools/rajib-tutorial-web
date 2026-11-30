package com.rajibtutorial.ytpremium;

import android.app.Application;

/** Applies the AMOLED / normal colours before any screen is built. */
public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Ui.applyTheme(this);
        PlayLog.init(this);
    }
}
