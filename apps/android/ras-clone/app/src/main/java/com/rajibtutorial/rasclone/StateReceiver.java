package com.rajibtutorial.rasclone;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The slot processes tell the main process how Claude was last used ("full" or "float"). */
public class StateReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String mode = i.getStringExtra("mode");
        int slot = i.getIntExtra("slot", 0);
        if (mode != null && slot > 0) AccountStore.setLast(c, mode, slot);
    }
}
