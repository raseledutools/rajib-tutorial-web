package com.rajibtutorial.rasclone;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

/** Asks for the phone's screen lock (PIN, pattern, fingerprint) before the floating button opens Claude. */
public class UnlockActivity extends Activity {

    private static final int REQ = 881;

    /** The phone's own unlock screen, or null when the phone has no screen lock. */
    static Intent credentialIntent(Context c) {
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null) return null;
        boolean secure = Build.VERSION.SDK_INT >= 23 ? km.isDeviceSecure() : km.isKeyguardSecure();
        return secure ? km.createConfirmDeviceCredentialIntent("Claude", "ফোনের লক দিয়ে আনলক করুন") : null;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent cred = credentialIntent(this);
        if (cred == null) {
            Toast.makeText(this, "ফোনে স্ক্রিন লক নেই, তাই লক কাজ করছে না", Toast.LENGTH_LONG).show();
            proceed();
            return;
        }
        startActivityForResult(cred, REQ);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ && res == RESULT_OK) {
            proceed();
        } else {
            finish();
        }
    }

    private void proceed() {
        AccountStore.markUnlocked(this);
        Intent i = new Intent(this, FloatingHubService.class).setAction("open")
                .putExtra("slot", getIntent().getIntExtra("slot", 1))
                .putExtra("full", getIntent().getBooleanExtra("full", false));
        startService(i);
        finish();
    }
}
