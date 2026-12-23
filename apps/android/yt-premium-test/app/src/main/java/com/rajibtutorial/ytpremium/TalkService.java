package com.rajibtutorial.ytpremium;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** Runs while the keyboard's AI voice chat is on, so the microphone keeps working in the background. */
public class TalkService extends Service {
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        if (i == null || "stop".equals(i.getAction())) {
            if (AiKeyboard.talkHost != null) AiKeyboard.talkHost.stopFromNotification();
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                getSystemService(NotificationManager.class).createNotificationChannel(
                        new NotificationChannel("talk", "AI voice chat", NotificationManager.IMPORTANCE_LOW));
                b = new Notification.Builder(this, "talk");
            } else b = new Notification.Builder(this);
            PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, TalkService.class).setAction("stop"),
                    Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            Notification n = b.setSmallIcon(android.R.drawable.ic_btn_speak_now)
                    .setContentTitle("AI voice chat চলছে")
                    .setContentText("থামাতে এখানে চাপুন")
                    .setContentIntent(stop)
                    .setOngoing(true)
                    .build();
            if (Build.VERSION.SDK_INT >= 30) startForeground(7411, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(7411, n);
        } catch (Exception e) {
            android.widget.Toast.makeText(this, "Background voice চালু হলো না: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
            stopSelf();
        }
        return START_NOT_STICKY;
    }
}
