package com.kenzoproject.jadwalsholat;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

public final class AzanAudioHelper {

    private static final String TAG = "AzanAudioHelper";
    private static MediaPlayer mediaPlayer;
    private static Vibrator vibrator;
    private static final Object LOCK = new Object();

    private AzanAudioHelper() {}

    public static void play(Context context, boolean isSubuh, Runnable onComplete) {
        stop(context);
        final Context appCtx = context.getApplicationContext();

        final String rawName = isSubuh ? "azan_subuh" : "azan_maghrib";
        final int resId = appCtx.getResources().getIdentifier(rawName, "raw", appCtx.getPackageName());

        boolean started = false;
        if (resId != 0) {
            started = playRawResource(appCtx, resId, onComplete);
        } else {
            Log.e(TAG, "File raw audio tidak ditemukan: " + rawName);
        }

        if (!started) {
            // Jangan tutup notifikasi saat audio azan gagal diputar — coba nada alarm bawaan HP.
            playSystemAlarmFallback(appCtx, onComplete);
        }

        startVibration(appCtx);
    }

    private static boolean playRawResource(Context appCtx, int resId, Runnable onComplete) {
        synchronized (LOCK) {
            MediaPlayer mp = null;
            AssetFileDescriptor afd = null;
            try {
                mp = new MediaPlayer();
                mp.setAudioAttributes(alarmAudioAttributes());

                afd = appCtx.getResources().openRawResourceFd(resId);
                if (afd != null) {
                    mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                } else {
                    final Uri uri = Uri.parse("android.resource://" + appCtx.getPackageName() + "/" + resId);
                    mp.setDataSource(appCtx, uri);
                }

                mp.setLooping(false);
                mp.setOnCompletionListener((player) -> {
                    stop(appCtx);
                    if (onComplete != null) onComplete.run();
                });
                mp.setOnErrorListener((player, what, extra) -> {
                    Log.e(TAG, "MediaPlayer error raw=" + resId + " what=" + what + " extra=" + extra);
                    releasePlayerOnly();
                    // Jatuhkan ke nada alarm bawaan agar notifikasi tetap berbunyi & tidak hilang.
                    playSystemAlarmFallback(appCtx, onComplete);
                    return true;
                });

                mp.prepare();
                mp.start();
                mediaPlayer = mp;
                return true;
            } catch (Exception e) {
                Log.e(TAG, "Gagal memutar raw audio resId=" + resId, e);
                if (mp != null) {
                    try {
                        mp.release();
                    } catch (Exception ignored) {}
                }
                return false;
            } finally {
                if (afd != null) {
                    try {
                        afd.close();
                    } catch (Exception ignored) {}
                }
            }
        }
    }

    private static void playSystemAlarmFallback(Context appCtx, Runnable onComplete) {
        synchronized (LOCK) {
            MediaPlayer mp = null;
            try {
                Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
                if (uri == null) {
                    uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
                }
                if (uri == null) return;

                mp = new MediaPlayer();
                mp.setAudioAttributes(alarmAudioAttributes());
                mp.setDataSource(appCtx, uri);
                mp.setLooping(false);
                mp.setOnCompletionListener((player) -> {
                    stop(appCtx);
                    if (onComplete != null) onComplete.run();
                });
                mp.setOnErrorListener((player, what, extra) -> {
                    Log.e(TAG, "Fallback MediaPlayer error what=" + what + " extra=" + extra);
                    releasePlayerOnly();
                    // Biarkan notifikasi tetap tampil sampai pengguna menekan "Matikan Azan" atau timeout.
                    return true;
                });
                mp.prepare();
                mp.start();
                mediaPlayer = mp;
            } catch (Exception e) {
                Log.e(TAG, "Gagal memutar nada alarm cadangan", e);
                if (mp != null) {
                    try {
                        mp.release();
                    } catch (Exception ignored) {}
                }
            }
        }
    }

    private static AudioAttributes alarmAudioAttributes() {
        return new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build();
    }

    private static void releasePlayerOnly() {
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
        }
    }

    public static void stop(Context context) {
        synchronized (LOCK) {
            releasePlayerOnly();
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
