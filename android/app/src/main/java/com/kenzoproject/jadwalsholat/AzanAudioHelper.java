package com.kenzoproject.jadwalsholat;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

public final class AzanAudioHelper {

    private static MediaPlayer mediaPlayer;
    private static Vibrator vibrator;
    private static final Object LOCK = new Object();

    private AzanAudioHelper() {}

    public static void play(Context context, boolean isSubuh, Runnable onComplete) {
        stop(context);
        final Context appCtx = context.getApplicationContext();

        synchronized (LOCK) {
            try {
                final String rawName = isSubuh ? "azan_subuh" : "azan_maghrib";
                final int resId = appCtx.getResources().getIdentifier(rawName, "raw", appCtx.getPackageName());
                if (resId == 0) {
                    if (onComplete != null) onComplete.run();
                    return;
                }

                final Uri uri = Uri.parse("android.resource://" + appCtx.getPackageName() + "/" + resId);
                final MediaPlayer mp = new MediaPlayer();
                mp.setAudioAttributes(
                    new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                );
                mp.setDataSource(appCtx, uri);
                mp.setLooping(false);
                mp.setOnCompletionListener((player) -> {
                    stop(appCtx);
                    if (onComplete != null) onComplete.run();
                });
                mp.setOnErrorListener((player, what, extra) -> {
                    stop(appCtx);
                    if (onComplete != null) onComplete.run();
                    return true;
                });
                mp.prepare();
                mp.start();
                mediaPlayer = mp;

                startVibration(appCtx);
            } catch (Exception e) {
                stop(appCtx);
                if (onComplete != null) onComplete.run();
            }
        }
    }

    public static void stop(Context context) {
        synchronized (LOCK) {
            if (mediaPlayer != null) {
                try {
                    if (mediaPlayer.isPlaying()) {
                        mediaPlayer.stop();
                    }
                } catch (Exception ignored) {}
                try {
                    mediaPlayer.release();
                } catch (Exception ignored) {}
                mediaPlayer = null;
            }
            if (vibrator != null) {
                try {
                    vibrator.cancel();
                } catch (Exception ignored) {}
                vibrator = null;
            }
        }
    }

    @SuppressWarnings("deprecation")
    private static void startVibration(Context appCtx) {
        try {
            final Vibrator v = (Vibrator) appCtx.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            vibrator = v;
            final long[] pattern = new long[] { 0, 500, 400, 500, 400, 500 };
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, -1));
            } else {
                v.vibrate(pattern, -1);
            }
        } catch (Exception ignored) {}
    }
}
