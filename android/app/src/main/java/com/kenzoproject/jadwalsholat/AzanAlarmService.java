package com.kenzoproject.jadwalsholat;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

public class AzanAlarmService extends Service {

    public static final int NOTIFICATION_ID = 9201;
    private static final long MAX_ALARM_DURATION_MS = 6 * 60 * 1000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;
    private final Runnable autoStopRunnable = this::stopAlarmAndService;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopAlarmAndService();
            return START_NOT_STICKY;
        }

        final String action = intent.getAction();
        if (AzanScheduler.ACTION_STOP_AZAN.equals(action)) {
            stopAlarmAndService();
            return START_NOT_STICKY;
        }

        isStopping = false;

        final String prayerName = safeExtra(intent, AzanScheduler.EXTRA_PRAYER_NAME, "Waktu Sholat");
        final String prayerTime = safeExtra(intent, AzanScheduler.EXTRA_PRAYER_TIME, "--:--");
        final String prayerCity = safeExtra(intent, AzanScheduler.EXTRA_PRAYER_CITY, "Wilayah Indonesia");
        final String prayerBadge = safeExtra(intent, AzanScheduler.EXTRA_PRAYER_BADGE, "WAKTU SHOLAT");
        final boolean isSubuh = intent.getBooleanExtra(AzanScheduler.EXTRA_IS_SUBUH, false);

        AzanAlarmReceiver.ensureChannels(this);

        final Notification notification = buildAlarmNotification(
            prayerName,
            prayerTime,
            prayerCity,
            prayerBadge,
            isSubuh
        );

        // Jalankan sebagai Foreground Service agar audio & notifikasi langsung hidup
        // baik saat layar terkunci, layar menyala, maupun aplikasi ditutup.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                );
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } catch (Exception e) {
            // Jika sistem menolak startForeground, kirim notifikasi lewat channel bersuara
            // (bukan CHANNEL_ALARM_SERVICE yang sunyi).
            AzanAlarmReceiver.showFallbackSoundNotification(
                this,
                prayerName,
                prayerTime,
                prayerCity,
                prayerBadge,
                isSubuh
            );
            releaseWakeLock();
            stopSelf();
            return START_NOT_STICKY;
        }

        acquireWakeLock();

        // Putar audio azan langsung dari service (tidak menunggu user mengklik notifikasi)
        handler.removeCallbacks(autoStopRunnable);
        handler.postDelayed(autoStopRunnable, MAX_ALARM_DURATION_MS);

        AzanAudioHelper.play(this, isSubuh, () -> handler.post(this::stopAlarmAndService));

        return START_NOT_STICKY;
    }

    private Notification buildAlarmNotification(
        String prayerName,
        String prayerTime,
        String prayerCity,
        String prayerBadge,
        boolean isSubuh
    ) {
        final Intent uiIntent = new Intent(this, AzanAlarmActivity.class);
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
            this,
            9202,
            uiIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        final Intent stopIntent = new Intent(this, AzanAlarmReceiver.class);
        stopIntent.setAction(AzanScheduler.ACTION_STOP_AZAN);
        final PendingIntent stopPi = PendingIntent.getBroadcast(
            this,
            9203,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        final String bodyText = "Telah masuk waktu " + prayerName + " pukul " + prayerTime
            + (prayerCity.isEmpty() ? "" : " untuk wilayah " + prayerCity + ".");

        // Jangan panggil setSilent(true) agar heads-up banner tetap muncul saat layar menyala.
        // Suara azan diputar oleh AzanAudioHelper (USAGE_ALARM), sedangkan channel ini tanpa nada bawaan.
        return new NotificationCompat.Builder(this, AzanAlarmReceiver.CHANNEL_ALARM_SERVICE)
            .setSmallIcon(R.drawable.ic_azan_moon)
            .setContentTitle("Waktunya " + prayerName + "!")
            .setContentText(bodyText)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(bodyText))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPi)
            .setFullScreenIntent(fullScreenPi, true)
            .setDeleteIntent(stopPi)
            .addAction(0, "Matikan Azan", stopPi)
            .build();
    }

    private void acquireWakeLock() {
        releaseWakeLock();
        try {
            final PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kenzoproject:azan_service_wl");
                wakeLock.acquire(MAX_ALARM_DURATION_MS + 10_000L);
            }
        } catch (Exception ignored) {}
    }

    private void releaseWakeLock() {
        if (wakeLock != null) {
            try {
                if (wakeLock.isHeld()) wakeLock.release();
            } catch (Exception ignored) {}
            wakeLock = null;
        }
    }

    private boolean isStopping = false;

    private void stopAlarmAndService() {
        if (isStopping) return;
        isStopping = true;
        handler.removeCallbacks(autoStopRunnable);
        AzanAudioHelper.stop(this);

        final Intent closeUi = new Intent(AzanAlarmActivity.ACTION_CLOSE_UI);
        closeUi.setPackage(getPackageName());
        sendBroadcast(closeUi);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
        } catch (Exception ignored) {}

        try {
            final NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIFICATION_ID);
        } catch (Exception ignored) {}

        releaseWakeLock();
        stopSelf();
    }

    private String safeExtra(Intent intent, String key, String fallback) {
        final String v = intent.getStringExtra(key);
        return v != null && !v.trim().isEmpty() ? v : fallback;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(autoStopRunnable);
        AzanAudioHelper.stop(this);
        releaseWakeLock();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
