package com.rajibtutorial.ytpremium;

import android.content.Context;

import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

/**
 * Instant "update available" push: CI sends an FCM data message to topic ytp_update right after a new build is
 * published, so the phone is told immediately, even with the app closed (the 15-min poll stays as a backup).
 */
public class YtpPushService extends FirebaseMessagingService {
    static final String TOPIC = "ytp_update";

    /** Safe to call anywhere: does nothing when Firebase is not configured in this build. */
    static void subscribe(Context c) {
        try { FirebaseMessaging.getInstance().subscribeToTopic(TOPIC); } catch (Throwable ignored) { }
    }

    @Override
    public void onNewToken(String token) { subscribe(this); }

    @Override
    public void onMessageReceived(RemoteMessage m) {
        if (!"app_update".equals(m.getData().get("type"))) return;
        Context app = getApplicationContext();
        int want = 0;
        try { want = Integer.parseInt(m.getData().get("code")); } catch (Exception ignored) { }
        // GitHub's release CDN can lag a few seconds behind the push: wait (max ~16 s) until the new version is visible
        for (int i = 0; i < 5; i++) {
            try {
                Updater.Latest l = Updater.latest();
                if (l.code >= want) break;
            } catch (Exception ignored) { }
            try { Thread.sleep(4000); } catch (InterruptedException e) { break; }
        }
        Updater.checkAndNotify(app);
    }
}
