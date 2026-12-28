package com.kenzoproject.jadwalsholat;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

public class PrayerWidgetProvider extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int widgetId : appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, widgetId);
        }
        AzanScheduler.rescheduleAll(context);
    }

    @Override
    public void onEnabled(Context context) {
        super.onEnabled(context);
        updateAllWidgets(context);
        AzanScheduler.rescheduleAll(context);
    }

    public static void updateAllWidgets(Context context) {
        try {
            final Context appCtx = context.getApplicationContext();
            final AppWidgetManager manager = AppWidgetManager.getInstance(appCtx);
            final ComponentName component = new ComponentName(appCtx, PrayerWidgetProvider.class);
            final int[] ids = manager.getAppWidgetIds(component);
            if (ids == null || ids.length == 0) return;
            for (int id : ids) {
                updateSingleWidget(appCtx, manager, id);
            }
        } catch (Exception ignored) {}
    }

    private static void updateSingleWidget(Context context, AppWidgetManager manager, int widgetId) {
        final RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_prayer);

        // Klik widget untuk membuka aplikasi utama
        final Intent launchIntent = new Intent(context, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        final PendingIntent pi = PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widgetRoot, pi);

        final PrayerStore.PrayerTarget next = PrayerStore.findNextPrayer(context);
        if (next != null) {
            final String shortLabel = next.label
                .replace("Sholat ", "")
                .replace("Buka Puasa (Maghrib)", "Maghrib");
            views.setTextViewText(R.id.widgetBadge, next.badge.equals("WAKTU IMSAK") ? "IMSAK" : (next.badge.equals("WAKTU BERBUKA") ? "BUKA PUASA" : "BERIKUTNYA"));
            views.setTextViewText(R.id.widgetPrayerName, shortLabel);
            views.setTextViewText(R.id.widgetPrayerTime, next.timeStr);
            views.setTextViewText(R.id.widgetCity, next.city.isEmpty() ? "Jadwal Sholat" : next.city);

            // Chronometer hitung mundur live tanpa memakan baterai
            final long remaining = next.targetMillis - System.currentTimeMillis();
            if (remaining > 0) {
                views.setChronometer(
                    R.id.widgetCountdown,
                    SystemClock.elapsedRealtime() + remaining,
                    "- %s",
                    true
                );
                views.setChronometerCountDown(R.id.widgetCountdown, true);
                views.setViewVisibility(R.id.widgetCountdown, View.VISIBLE);
            } else {
                views.setViewVisibility(R.id.widgetCountdown, View.GONE);
            }
        } else {
            final String city = PrayerStore.getCity(context);
            views.setTextViewText(R.id.widgetBadge, "JADWAL SHOLAT");
            views.setTextViewText(R.id.widgetPrayerName, "Belum Ada Jadwal");
            views.setTextViewText(R.id.widgetPrayerTime, "--:--");
            views.setTextViewText(R.id.widgetCity, city.isEmpty() ? "Ketuk untuk memuat jadwal" : city);
            views.setViewVisibility(R.id.widgetCountdown, View.GONE);
        }

        manager.updateAppWidget(widgetId, views);
    }
}
