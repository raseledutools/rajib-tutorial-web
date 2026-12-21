package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.os.Bundle;

/** A keyboard cannot ask for a permission itself, so this empty screen asks for the microphone and closes. */
public class MicPermActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (android.os.Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 1);
        else finish();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) { finish(); }
}
