package com.kenzoproject.jadwalsholat;

import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.ScaleAnimation;
import android.widget.Button;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;

public class AzanAlarmActivity extends AppCompatActivity {

    public static final String ACTION_CLOSE_UI = "com.kenzoproject.jadwalsholat.ACTION_CLOSE_AZAN_UI";
    private static final int NOTIFICATION_ID = 9201;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean receiverRegistered = false;

    private final BroadcastReceiver closeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            stopAndFinish();
        }
    };

    private final Runnable autoStopRunnable = this::stopAndFinish;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Tampilkan di atas layar kunci & nyalakan layar otomatis
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
        );

        setContentView(R.layout.activity_azan_alarm);

        bindData(getIntent());
        startGlowAnimation();

        final Button btnStop = findViewById(R.id.btnStopAzan);
        btnStop.setOnClickListener((v) -> stopAndFinish());

        final Button btnOpenApp = findViewById(R.id.btnOpenAppFromAzan);
        btnOpenApp.setOnClickListener((v) -> {
            AzanAudioHelper.stop(this);
            cancelNotification();

            final Intent launch = new Intent(this, MainActivity.class);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                final KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
                if (km != null && km.isKeyguardLocked()) {
                    km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
                        @Override
                        public void onDismissSucceeded() {
                            startActivity(launch);
                            finish();
                        }

                        @Override
                        public void onDismissCancelled() {
                            startActivity(launch);
                            finish();
                        }

                        @Override
                        public void onDismissError() {
                            startActivity(launch);
                            finish();
                        }
                    });
                    return;
                }
            }
            startActivity(launch);
            finish();
        });

        registerCloseReceiver();

        // Batasi agar otomatis berhenti setelah maksimal 6 menit
        handler.postDelayed(autoStopRunnable, 6 * 60 * 1000L);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        bindData(intent);
    }

    private void bindData(Intent intent) {
        final String prayerName = safeExtra(intent, AzanScheduler.EXTRA_PRAYER_NAME, "Waktu Sholat");
        final String prayerTime = safeExtra(intent, AzanScheduler.EXTRA_PRAYER_TIME, "--:--");
        final String prayerCity = safeExtra(intent, AzanScheduler.EXTRA_PRAYER_CITY, "Wilayah Indonesia");
        final String prayerBadge = safeExtra(intent, AzanScheduler.EXTRA_PRAYER_BADGE, "WAKTU SHOLAT");
        final boolean isSubuh = intent != null && intent.getBooleanExtra(AzanScheduler.EXTRA_IS_SUBUH, false);

        final TextView badgeTv = findViewById(R.id.azanBadge);
        final TextView nameTv = findViewById(R.id.azanPrayerName);
        final TextView timeTv = findViewById(R.id.azanPrayerTime);
        final TextView cityTv = findViewById(R.id.azanCityName);

        badgeTv.setText(prayerBadge);
        nameTv.setText(prayerName);
        timeTv.setText(prayerTime);
        cityTv.setText(prayerCity.isEmpty() ? "Wilayah Indonesia" : prayerCity);

        final boolean playAudioHere = intent == null || !intent.getBooleanExtra("skip_audio", false);
        if (playAudioHere) {
            AzanAudioHelper.play(this, isSubuh, () -> runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    cancelNotification();
                }
            }));
        }
    }

    private String safeExtra(Intent intent, String key, String fallback) {
        if (intent == null) return fallback;
        final String value = intent.getStringExtra(key);
        return value != null && !value.trim().isEmpty() ? value : fallback;
    }

    private void startGlowAnimation() {
        final View ring = findViewById(R.id.azanGlowRing);
        if (ring == null) return;

        final ScaleAnimation scale = new ScaleAnimation(
            0.96f, 1.06f, 0.96f, 1.06f,
            Animation.RELATIVE_TO_SELF, 0.5f,
            Animation.RELATIVE_TO_SELF, 0.5f
        );
        scale.setDuration(1400);
        scale.setRepeatMode(Animation.REVERSE);
        scale.setRepeatCount(Animation.INFINITE);

        final AlphaAnimation alpha = new AlphaAnimation(0.85f, 1.0f);
        alpha.setDuration(1400);
        alpha.setRepeatMode(Animation.REVERSE);
        alpha.setRepeatCount(Animation.INFINITE);

        final AnimationSet set = new AnimationSet(true);
        set.addAnimation(scale);
        set.addAnimation(alpha);
        ring.startAnimation(set);
    }

    private void registerCloseReceiver() {
        if (receiverRegistered) return;
        final IntentFilter filter = new IntentFilter(ACTION_CLOSE_UI);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(closeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(closeReceiver, filter);
        }
        receiverRegistered = true;
    }

    private void cancelNotification() {
        try {
            final NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIFICATION_ID);
        } catch (Exception ignored) {}
    }

    private void stopAndFinish() {
        handler.removeCallbacks(autoStopRunnable);
        AzanAudioHelper.stop(this);
        cancelNotification();
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(autoStopRunnable);
        if (receiverRegistered) {
            try {
                unregisterReceiver(closeReceiver);
            } catch (Exception ignored) {}
            receiverRegistered = false;
        }
        AzanAudioHelper.stop(this);
        super.onDestroy();
    }
}
