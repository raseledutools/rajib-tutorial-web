package com.rajibtutorial.ytpremium;

import android.app.*;
import android.content.*;
import android.os.Build;
import java.util.Calendar;

/** হালখাতা: a water reminder every hour from 8 AM to 10 PM. */
public class WaterReminder extends BroadcastReceiver {
    static final String TICK = "halkhata.WATER";

    static boolean isOn(Context c) { return c.getSharedPreferences("halkhata", 0).getBoolean("water_on", false); }

    static void set(Context c, boolean on) {
        c.getSharedPreferences("halkhata", 0).edit().putBoolean("water_on", on).apply();
        schedule(c);
    }

    static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 7301, new Intent(c, WaterReminder.class).setAction(TICK),
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        am.cancel(pi);
        if (!isOn(c)) return;
        Calendar t = Calendar.getInstance();
        t.add(Calendar.HOUR_OF_DAY, 1);
        t.set(Calendar.MINUTE, 0);
        t.set(Calendar.SECOND, 0);
        int h = t.get(Calendar.HOUR_OF_DAY);
        if (h > 22) { t.add(Calendar.DATE, 1); t.set(Calendar.HOUR_OF_DAY, 8); }
        else if (h < 8) t.set(Calendar.HOUR_OF_DAY, 8);
        if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), pi);
        else am.set(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), pi);
    }

    @Override public void onReceive(Context c, Intent i) {
        if (!isOn(c)) return;
        if (TICK.equals(i.getAction())) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel("water", "পানির রিমাইন্ডার", NotificationManager.IMPORTANCE_HIGH));
                b = new Notification.Builder(c, "water");
            } else b = new Notification.Builder(c).setDefaults(Notification.DEFAULT_ALL);
            PendingIntent open = PendingIntent.getActivity(c, 7302, new Intent(c, HalkhataActivity.class),
                    Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            nm.notify(7301, b.setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("পানি খাওয়ার সময়")
                    .setContentText("এক গ্লাস পানি খেয়ে নিন।").setContentIntent(open).setAutoCancel(true).build());
        }
        schedule(c);
    }
}
