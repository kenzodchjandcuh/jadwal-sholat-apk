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
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;

public class AzanAlarmReceiver extends BroadcastReceiver {

    public static final String CHANNEL_FULLSCREEN = "channel_azan_fullscreen_v1";
    public static final String CHANNEL_FALLBACK_SUBUH = "channel_azan_subuh";
    public static final String CHANNEL_FALLBACK_UTAMA = "channel_azan_utama";
    private static final int NOTIFICATION_ID = 9201;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        final String action = intent.getAction();

        if (AzanScheduler.ACTION_STOP_AZAN.equals(action)) {
            AzanAudioHelper.stop(context);
            cancelNotification(context);
            final Intent closeUi = new Intent(AzanAlarmActivity.ACTION_CLOSE_UI);
            closeUi.setPackage(context.getPackageName());
            context.sendBroadcast(closeUi);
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

    private void handleAzanAlarm(Context context, Intent intent) {
        final String prayerName = getExtra(intent, AzanScheduler.EXTRA_PRAYER_NAME, "Waktu Sholat");
        final String prayerTime = getExtra(intent, AzanScheduler.EXTRA_PRAYER_TIME, "--:--");
        final String prayerCity = getExtra(intent, AzanScheduler.EXTRA_PRAYER_CITY, "Wilayah Indonesia");
        final String prayerBadge = getExtra(intent, AzanScheduler.EXTRA_PRAYER_BADGE, "WAKTU SHOLAT");
        final boolean isSubuh = intent.getBooleanExtra(AzanScheduler.EXTRA_IS_SUBUH, false);

        // Nyalakan wake lock singkat agar layar kunci & notifikasi sempat muncul
        PowerManager.WakeLock wakeLock = null;
        try {
            final PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "kenzoproject:azan_wakelock"
                );
                wakeLock.acquire(10_000L);
            }
        } catch (Exception ignored) {}

        try {
            ensureChannels(context);

            final NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;

            final boolean canFullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                || nm.canUseFullScreenIntent();

            // Jika full-screen diizinkan, suara diputar langsung oleh AzanAlarmActivity via MediaPlayer (USAGE_ALARM)
            // sehingga channel notifikasi silent agar tidak berbunyi ganda.
            final String channelId = canFullScreen
                ? CHANNEL_FULLSCREEN
                : (isSubuh ? CHANNEL_FALLBACK_SUBUH : CHANNEL_FALLBACK_UTAMA);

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
            uiIntent.putExtra("skip_audio", !canFullScreen);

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

            final NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_azan_moon)
                .setContentTitle("Waktunya " + prayerName + "!")
                .setContentText(bodyText)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(bodyText))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setOngoing(true)
                .setContentIntent(fullScreenPi)
                .setDeleteIntent(stopPi)
                .addAction(0, "Matikan Azan", stopPi);

            if (canFullScreen) {
                builder.setFullScreenIntent(fullScreenPi, true);
                builder.setSilent(true);
            }

            final Notification notification = builder.build();
            nm.notify(NOTIFICATION_ID, notification);

            // Jika layar sedang aktif & full-screen diizinkan, buka UI alarm langsung
            if (canFullScreen) {
                try {
                    context.startActivity(uiIntent);
                } catch (Exception ignored) {}
            }
        } finally {
            // Segera perbarui widget & jadwalkan waktu sholat berikutnya
            PrayerWidgetProvider.updateAllWidgets(context);
            AzanScheduler.rescheduleAll(context);
            if (wakeLock != null && wakeLock.isHeld()) {
                try {
                    wakeLock.release();
                } catch (Exception ignored) {}
            }
        }
    }

    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        final NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        // Channel khusus tampilan layar kunci (suara dimainkan oleh AzanAlarmActivity via MediaPlayer)
        final NotificationChannel fullScreenCh = new NotificationChannel(
            CHANNEL_FULLSCREEN,
            "Alarm Azan Layar Kunci",
            NotificationManager.IMPORTANCE_HIGH
        );
        fullScreenCh.setDescription("Menampilkan layar alarm azan penuh saat HP terkunci");
        fullScreenCh.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        fullScreenCh.setSound(null, null);
        fullScreenCh.enableVibration(true);
        fullScreenCh.setBypassDnd(true);
        nm.createNotificationChannel(fullScreenCh);

        // Channel cadangan bersuara jika izin full-screen dimatikan pengguna di Android 14+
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
