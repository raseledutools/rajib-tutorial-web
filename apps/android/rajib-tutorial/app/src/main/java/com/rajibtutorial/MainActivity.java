package com.rajibtutorial;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Launcher entry: opens the native app directly. The class name is kept so that home-screen
 * shortcuts and the update / notification intents that point here keep working.
 */
public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent in = getIntent();
        boolean update = in != null && in.hasExtra(UpdateChecker.EXTRA_APK_URL);
        // icon tapped while the app is already open: just return to the page that is on screen
        if (isTaskRoot() || update || in == null || !Intent.ACTION_MAIN.equals(in.getAction())) {
            Intent go = new Intent(this, NativeHomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            if (in != null && in.getExtras() != null) go.putExtras(in.getExtras());
            if (savedInstanceState == null && isTaskRoot()) go.putExtra(NativeHomeActivity.EXTRA_SPLASH, true);
            startActivity(go);
        }
        finish();
    }
}
