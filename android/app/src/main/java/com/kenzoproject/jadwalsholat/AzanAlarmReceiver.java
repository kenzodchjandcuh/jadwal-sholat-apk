package com.kenzoproject.jadwalsholat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

public class AzanAlarmReceiver extends BroadcastReceiver {

    public static final String CHANNEL_ALARM_SERVICE = "channel_azan_alarm_v2";
    public static final String CHANNEL_FALLBACK_SUBUH = "channel_azan_subuh";
    public static final String CHANNEL_FALLBACK_UTAMA = "channel_azan_utama";
    private static final int NOTIFICATION_ID = AzanAlarmService.NOTIFICATION_ID;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        final String action = intent.getAction();

        if (AzanScheduler.ACTION_STOP_AZAN.equals(action)) {
            stopAll(context);
            return;
        }

        if (AzanScheduler.ACTION_WIDGET_TICK.equals(action)) {
            PrayerWidgetProvider.updateAllWidgets(context);
            AzanScheduler.rescheduleAll(context);
            return;
        }

        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
            || Intent.ACTION_TIME_CHANGED.equals(action)
            || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
            || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            PrayerWidgetProvider.updateAllWidgets(context);
            AzanScheduler.rescheduleAll(context);
            return;
        }

        if (AzanScheduler.ACTION_AZAN_ALARM.equals(action)) {
            handleAzanAlarm(context, intent);
        }
    }

    public static void stopAll(Context context) {
        try {
            context.stopService(new Intent(context, AzanAlarmService.class));
        } catch (Exception ignored) {}
        AzanAudioHelper.stop(context);
        cancelNotification(context);
        final Intent closeUi = new Intent(AzanAlarmActivity.ACTION_CLOSE_UI);
        closeUi.setPackage(context.getPackageName());
        context.sendBroadcast(closeUi);
    }

    private void handleAzanAlarm(Context context, Intent intent) {
        final String prayerName = getExtra(intent, AzanScheduler.EXTRA_PRAYER_NAME, "Waktu Sholat");
        final String prayerTime = getExtra(intent, AzanScheduler.EXTRA_PRAYER_TIME, "--:--");
        final String prayerCity = getExtra(intent, AzanScheduler.EXTRA_PRAYER_CITY, "Wilayah Indonesia");
        final String prayerBadge = getExtra(intent, AzanScheduler.EXTRA_PRAYER_BADGE, "WAKTU SHOLAT");
        final boolean isSubuh = intent.getBooleanExtra(AzanScheduler.EXTRA_IS_SUBUH, false);

        try {
            ensureChannels(context);

            final Intent serviceIntent = new Intent(context, AzanAlarmService.class);
            serviceIntent.setAction(AzanScheduler.ACTION_AZAN_ALARM);
            serviceIntent.putExtra(AzanScheduler.EXTRA_PRAYER_NAME, prayerName);
            serviceIntent.putExtra(AzanScheduler.EXTRA_PRAYER_TIME, prayerTime);
            serviceIntent.putExtra(AzanScheduler.EXTRA_PRAYER_CITY, prayerCity);
            serviceIntent.putExtra(AzanScheduler.EXTRA_PRAYER_BADGE, prayerBadge);
            serviceIntent.putExtra(AzanScheduler.EXTRA_IS_SUBUH, isSubuh);

            try {
                // Mulai Foreground Service agar azan langsung berbunyi otomatis
                // tanpa harus diklik dulu di bilah notifikasi.
                ContextCompat.startForegroundService(context, serviceIntent);
            } catch (Exception serviceError) {
                // Cadangan jika sistem menolak foreground service:
                // kirim notifikasi pada channel yang membawa suara azan langsung.
                showFallbackSoundNotification(context, prayerName, prayerTime, prayerCity, prayerBadge, isSubuh);
            }
        } finally {
            // Segera perbarui widget & jadwalkan waktu sholat berikutnya
            PrayerWidgetProvider.updateAllWidgets(context);
            AzanScheduler.rescheduleAll(context);
        }
    }

    public static void showFallbackSoundNotification(
        Context context,
        String prayerName,
        String prayerTime,
        String prayerCity,
        String prayerBadge,
        boolean isSubuh
    ) {
        final NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        final String channelId = isSubuh ? CHANNEL_FALLBACK_SUBUH : CHANNEL_FALLBACK_UTAMA;

        final Intent uiIntent = new Intent(context, AzanAlarmActivity.class);
        uiIntent.setFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
        );
        uiIntent.putExtra(AzanScheduler.EXTRA_PRAYER_NAME, prayerName);
        uiIntent.putExtra(AzanScheduler.EXTRA_PRAYER_TIME, prayerTime);
        uiIntent.putExtra(AzanScheduler.EXTRA_PRAYER_CITY, prayerCity);
        uiIntent.putExtra(AzanScheduler.EXTRA_PRAYER_BADGE, prayerBadge);
        uiIntent.putExtra(AzanScheduler.EXTRA_IS_SUBUH, isSubuh);

        final PendingIntent fullScreenPi = PendingIntent.getActivity(
            context,
            9202,
            uiIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        final Intent stopIntent = new Intent(context, AzanAlarmReceiver.class);
        stopIntent.setAction(AzanScheduler.ACTION_STOP_AZAN);
        final PendingIntent stopPi = PendingIntent.getBroadcast(
            context,
            9203,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        final String bodyText = "Telah masuk waktu " + prayerName + " pukul " + prayerTime
            + (prayerCity.isEmpty() ? "" : " untuk wilayah " + prayerCity + ".");

        final Notification notification = new NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_azan_moon)
            .setContentTitle("Waktunya " + prayerName + "!")
            .setContentText(bodyText)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(bodyText))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(fullScreenPi)
            .setFullScreenIntent(fullScreenPi, true)
            .setDeleteIntent(stopPi)
            .addAction(0, "Matikan Azan", stopPi)
            .build();

        nm.notify(NOTIFICATION_ID, notification);
    }

    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        final NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        // Channel khusus Foreground Service alarm azan:
        // IMPORTANCE_HIGH agar heads-up & full-screen tetap muncul,
        // suara dikelola langsung oleh AzanAudioHelper (USAGE_ALARM) agar tidak dobel.
        final NotificationChannel serviceCh = new NotificationChannel(
            CHANNEL_ALARM_SERVICE,
            "Alarm Azan Otomatis",
            NotificationManager.IMPORTANCE_HIGH
        );
        serviceCh.setDescription("Menampilkan notifikasi & layar alarm azan otomatis saat waktu sholat masuk");
        serviceCh.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        serviceCh.setSound(null, null);
        serviceCh.enableVibration(true);
        serviceCh.setBypassDnd(true);
        nm.createNotificationChannel(serviceCh);

        // Channel cadangan bersuara jika Foreground Service ditolak sistem
        ensureSoundChannel(context, nm, CHANNEL_FALLBACK_SUBUH, "Azan Subuh", "azan_subuh");
        ensureSoundChannel(context, nm, CHANNEL_FALLBACK_UTAMA, "Azan Sholat & Imsak", "azan_maghrib");
    }

    private static void ensureSoundChannel(Context context, NotificationManager nm, String id, String name, String rawName) {
        final NotificationChannel ch = new NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        ch.enableVibration(true);
        final int resId = context.getResources().getIdentifier(rawName, "raw", context.getPackageName());
        if (resId != 0) {
            final Uri uri = Uri.parse("android.resource://" + context.getPackageName() + "/" + resId);
            final AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
            ch.setSound(uri, attrs);
        }
        nm.createNotificationChannel(ch);
    }

    private static void cancelNotification(Context context) {
        try {
            final NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIFICATION_ID);
        } catch (Exception ignored) {}
    }

    private static String getExtra(Intent intent, String key, String fallback) {
        final String v = intent.getStringExtra(key);
        return v != null && !v.trim().isEmpty() ? v : fallback;
    }
}
