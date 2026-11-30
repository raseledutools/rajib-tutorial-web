package com.rajibtutorial.ytpremium;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home-screen widget: Search / Library / Home buttons. */
public class WidgetProvider extends AppWidgetProvider {

    private static PendingIntent open(Context c, int code, Class<?> cls) {
        Intent i = new Intent(c, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) {
            RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_ytp);
            rv.setOnClickPendingIntent(R.id.w_search, open(c, 1, SearchActivity.class));
            rv.setOnClickPendingIntent(R.id.w_library, open(c, 2, SavedActivity.class));
            rv.setOnClickPendingIntent(R.id.w_home, open(c, 3, MainActivity.class));
            rv.setOnClickPendingIntent(R.id.w_title, open(c, 3, MainActivity.class));
            m.updateAppWidget(id, rv);
        }
    }
}
