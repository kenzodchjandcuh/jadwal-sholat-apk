package com.kenzoproject.jadwalsholat;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.app.NotificationManagerCompat;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "PrayerNative")
public class PrayerNativePlugin extends Plugin {

    // Naikkan angka ini setiap kali ada perubahan kode native Android (Java/XML/Manifest)
    // v1 = APK rilis awal PrayerNative (tanpa getAppInfo)
    // v2 = Foreground Service azan otomatis + widget overlay Bismillah + fix nama kota terpotong + keystore tetap
    // v3 = File azan Subuh & Maghrib MP3 asli (ID3) + fallback nada alarm & cegah notifikasi hilang saat error audio
    // v4 = Ikon aplikasi baru & perbaikan framing adaptive icon
    public static final int NATIVE_VERSION = 4;

    @PluginMethod
    public void getAppInfo(PluginCall call) {
        final Context ctx = getContext();
        int versionCode = 1;
        String versionName = "";
        try {
            final PackageManager pm = ctx.getPackageManager();
            final PackageInfo info = pm.getPackageInfo(ctx.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                versionCode = (int) info.getLongVersionCode();
            } else {
                versionCode = info.versionCode;
            }
            if (info.versionName != null) {
                versionName = info.versionName;
            }
        } catch (Exception ignored) {}

        final JSObject ret = new JSObject();
        ret.put("nativeVersion", NATIVE_VERSION);
        ret.put("versionCode", versionCode);
        ret.put("versionName", versionName);
        call.resolve(ret);
    }

    @PluginMethod
    public void syncSchedule(PluginCall call) {
        final Context ctx = getContext();
        final String city = call.getString("city", "");
        final String province = call.getString("province", "");
        final boolean alarmEnabled = call.getBoolean("alarmEnabled", false);
        final boolean isRamadhan = call.getBoolean("isRamadhan", false);
        final JSArray scheduleArr = call.getArray("schedule");
        final String scheduleJson = scheduleArr != null ? scheduleArr.toString() : "[]";

        PrayerStore.saveAll(ctx, city, province, alarmEnabled, isRamadhan, scheduleJson);
        AzanAlarmReceiver.ensureChannels(ctx);
        AzanScheduler.rescheduleAll(ctx);
        PrayerWidgetProvider.updateAllWidgets(ctx);

        final JSObject ret = new JSObject();
        ret.put("synced", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void setAlarmEnabled(PluginCall call) {
        final Context ctx = getContext();
        final boolean enabled = call.getBoolean("enabled", false);
        PrayerStore.setAlarmEnabled(ctx, enabled);

        if (!enabled) {
            AzanAlarmReceiver.stopAll(ctx);
        }

        AzanScheduler.rescheduleAll(ctx);
        PrayerWidgetProvider.updateAllWidgets(ctx);

        final JSObject ret = new JSObject();
        ret.put("enabled", enabled);
        call.resolve(ret);
    }

    @PluginMethod
    public void stopAzan(PluginCall call) {
        final Context ctx = getContext();
        final Intent stopIntent = new Intent(ctx, AzanAlarmReceiver.class);
        stopIntent.setAction(AzanScheduler.ACTION_STOP_AZAN);
        ctx.sendBroadcast(stopIntent);
        call.resolve();
    }

    @PluginMethod
    public void checkAlarmPermissions(PluginCall call) {
        final Context ctx = getContext();
        final boolean notifGranted = NotificationManagerCompat.from(ctx).areNotificationsEnabled();

        boolean exactGranted = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            final AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            exactGranted = am != null && am.canScheduleExactAlarms();
        }

        boolean fullScreenGranted = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            final NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            fullScreenGranted = nm != null && nm.canUseFullScreenIntent();
        }

        final JSObject ret = new JSObject();
        ret.put("notificationsGranted", notifGranted);
        ret.put("exactAlarmGranted", exactGranted);
        ret.put("fullScreenIntentGranted", fullScreenGranted);
        call.resolve(ret);
    }

    @PluginMethod
    public void requestFullScreenIntentSettings(PluginCall call) {
        final Context ctx = getContext();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                final Intent intent = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT);
                intent.setData(Uri.parse("package:" + ctx.getPackageName()));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(intent);
            } catch (Exception ignored) {}
        }
        call.resolve();
    }
}
