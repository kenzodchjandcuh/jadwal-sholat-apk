package com.kenzoproject.jadwalsholat;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public final class AzanScheduler {

    public static final String ACTION_AZAN_ALARM = "com.kenzoproject.jadwalsholat.ACTION_AZAN_ALARM";
    public static final String ACTION_STOP_AZAN = "com.kenzoproject.jadwalsholat.ACTION_STOP_AZAN";
    public static final String ACTION_WIDGET_TICK = "com.kenzoproject.jadwalsholat.ACTION_WIDGET_TICK";

    public static final String EXTRA_PRAYER_NAME = "prayer_name";
    public static final String EXTRA_PRAYER_TIME = "prayer_time";
    public static final String EXTRA_PRAYER_CITY = "prayer_city";
    public static final String EXTRA_PRAYER_BADGE = "prayer_badge";
    public static final String EXTRA_IS_SUBUH = "is_subuh";

    private static final int REQ_CODE_AZAN = 7101;
    private static final int REQ_CODE_WIDGET = 7102;
    private static final int REQ_CODE_SHOW = 7103;

    private AzanScheduler() {}

    public static void rescheduleAll(Context context) {
        final Context appCtx = context.getApplicationContext();
        cancelAzanAlarm(appCtx);
        cancelWidgetTick(appCtx);

        final PrayerStore.PrayerTarget next = PrayerStore.findNextPrayer(appCtx);
        if (next == null) return;

        // Selalu jadwalkan pembaruan widget saat masuk waktu sholat berikutnya
        scheduleWidgetTick(appCtx, next.targetMillis + 1500L);

        // Jika alarm azan aktif, jadwalkan alarm layar kunci tepat waktu
        if (PrayerStore.isAlarmEnabled(appCtx)) {
            scheduleAzanAlarm(appCtx, next);
        }
    }

    public static void scheduleAzanAlarm(Context context, PrayerStore.PrayerTarget target) {
        final AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null || target == null) return;

        final Intent intent = new Intent(context, AzanAlarmReceiver.class);
        intent.setAction(ACTION_AZAN_ALARM);
        intent.putExtra(EXTRA_PRAYER_NAME, target.label);
        intent.putExtra(EXTRA_PRAYER_TIME, target.timeStr);
        intent.putExtra(EXTRA_PRAYER_CITY, target.city);
        intent.putExtra(EXTRA_PRAYER_BADGE, target.badge);
        intent.putExtra(EXTRA_IS_SUBUH, target.isSubuh);

        final PendingIntent pi = PendingIntent.getBroadcast(
            context,
            REQ_CODE_AZAN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        final Intent showIntent = new Intent(context, MainActivity.class);
        showIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        final PendingIntent showPi = PendingIntent.getActivity(
            context,
            REQ_CODE_SHOW,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.targetMillis, pi);
            } else {
                final AlarmManager.AlarmClockInfo info = new AlarmManager.AlarmClockInfo(target.targetMillis, showPi);
                am.setAlarmClock(info, pi);
            }
        } catch (SecurityException ignored) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.targetMillis, pi);
        }
    }

    public static void scheduleWidgetTick(Context context, long triggerMillis) {
        final AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        final Intent intent = new Intent(context, AzanAlarmReceiver.class);
        intent.setAction(ACTION_WIDGET_TICK);

        final PendingIntent pi = PendingIntent.getBroadcast(
            context,
            REQ_CODE_WIDGET,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi);
        } catch (Exception ignored) {}
    }

    public static void cancelAzanAlarm(Context context) {
        final AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        final Intent intent = new Intent(context, AzanAlarmReceiver.class);
        intent.setAction(ACTION_AZAN_ALARM);
        final PendingIntent pi = PendingIntent.getBroadcast(
            context,
            REQ_CODE_AZAN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        am.cancel(pi);
    }

    public static void cancelWidgetTick(Context context) {
        final AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        final Intent intent = new Intent(context, AzanAlarmReceiver.class);
        intent.setAction(ACTION_WIDGET_TICK);
        final PendingIntent pi = PendingIntent.getBroadcast(
            context,
            REQ_CODE_WIDGET,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        am.cancel(pi);
    }
}
