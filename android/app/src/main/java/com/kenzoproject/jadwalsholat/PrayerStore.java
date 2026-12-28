package com.kenzoproject.jadwalsholat;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public final class PrayerStore {

    private static final String PREFS_NAME = "kenzo_prayer_native";
    private static final String KEY_CITY = "city";
    private static final String KEY_PROVINCE = "province";
    private static final String KEY_ALARM_ENABLED = "alarm_enabled";
    private static final String KEY_IS_RAMADHAN = "is_ramadhan";
    private static final String KEY_SCHEDULE_JSON = "schedule_json";

    private PrayerStore() {}

    public static final class PrayerTarget {
        public final String label;
        public final String timeStr;
        public final long targetMillis;
        public final boolean isSubuh;
        public final String city;
        public final String badge;

        public PrayerTarget(String label, String timeStr, long targetMillis, boolean isSubuh, String city, String badge) {
            this.label = label;
            this.timeStr = timeStr;
            this.targetMillis = targetMillis;
            this.isSubuh = isSubuh;
            this.city = city;
            this.badge = badge;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static void saveAll(Context context, String city, String province, boolean alarmEnabled, boolean isRamadhan, String scheduleJson) {
        prefs(context)
            .edit()
            .putString(KEY_CITY, city != null ? city : "")
            .putString(KEY_PROVINCE, province != null ? province : "")
            .putBoolean(KEY_ALARM_ENABLED, alarmEnabled)
            .putBoolean(KEY_IS_RAMADHAN, isRamadhan)
            .putString(KEY_SCHEDULE_JSON, scheduleJson != null ? scheduleJson : "[]")
            .apply();
    }

    public static void setAlarmEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ALARM_ENABLED, enabled).apply();
    }

    public static boolean isAlarmEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ALARM_ENABLED, false);
    }

    public static boolean isRamadhan(Context context) {
        return prefs(context).getBoolean(KEY_IS_RAMADHAN, false);
    }

    public static String getCity(Context context) {
        return prefs(context).getString(KEY_CITY, "");
    }

    public static String getProvince(Context context) {
        return prefs(context).getString(KEY_PROVINCE, "");
    }

    public static String getScheduleJson(Context context) {
        return prefs(context).getString(KEY_SCHEDULE_JSON, "[]");
    }

    public static PrayerTarget findNextPrayer(Context context) {
        return findNextPrayer(context, System.currentTimeMillis());
    }

    public static PrayerTarget findNextPrayer(Context context, long nowMillis) {
        final String raw = getScheduleJson(context);
        final String city = getCity(context);
        final boolean ramadhan = isRamadhan(context);

        try {
            final JSONArray arr = new JSONArray(raw);
            if (arr.length() == 0) return null;

            final SimpleDateFormat dayFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            final String[][] slots = ramadhan
                ? new String[][] {
                    { "imsak", "Imsak", "WAKTU IMSAK", "0" },
                    { "subuh", "Sholat Subuh", "WAKTU SHOLAT", "1" },
                    { "dzuhur", "Sholat Dzuhur", "WAKTU SHOLAT", "0" },
                    { "ashar", "Sholat Ashar", "WAKTU SHOLAT", "0" },
                    { "maghrib", "Buka Puasa (Maghrib)", "WAKTU BERBUKA", "0" },
                    { "isya", "Sholat Isya", "WAKTU SHOLAT", "0" }
                }
                : new String[][] {
                    { "subuh", "Sholat Subuh", "WAKTU SHOLAT", "1" },
                    { "dzuhur", "Sholat Dzuhur", "WAKTU SHOLAT", "0" },
                    { "ashar", "Sholat Ashar", "WAKTU SHOLAT", "0" },
                    { "maghrib", "Sholat Maghrib", "WAKTU SHOLAT", "0" },
                    { "isya", "Sholat Isya", "WAKTU SHOLAT", "0" }
                };

            PrayerTarget earliest = null;

            for (int i = 0; i < arr.length(); i++) {
                final JSONObject dayObj = arr.optJSONObject(i);
                if (dayObj == null) continue;

                final String dateStr = dayObj.optString("date", "").trim();
                if (dateStr.length() < 10) continue;

                final Date parsedDate;
                try {
                    parsedDate = dayFmt.parse(dateStr.substring(0, 10));
                } catch (Exception ignored) {
                    continue;
                }
                if (parsedDate == null) continue;

                for (String[] slot : slots) {
                    final String rawTime = dayObj.optString(slot[0], "").trim();
                    if (rawTime.length() < 5) continue;
                    final String hhmm = rawTime.substring(0, 5);
                    if (!hhmm.matches("\\d{2}:\\d{2}")) continue;

                    final int hh = Integer.parseInt(hhmm.substring(0, 2));
                    final int mm = Integer.parseInt(hhmm.substring(3, 5));

                    final Calendar cal = Calendar.getInstance();
                    cal.setTime(parsedDate);
                    cal.set(Calendar.HOUR_OF_DAY, hh);
                    cal.set(Calendar.MINUTE, mm);
                    cal.set(Calendar.SECOND, 0);
                    cal.set(Calendar.MILLISECOND, 0);

                    final long targetMs = cal.getTimeInMillis();
                    if (targetMs <= nowMillis) continue;

                    if (earliest == null || targetMs < earliest.targetMillis) {
                        earliest = new PrayerTarget(
                            slot[1],
                            hhmm,
                            targetMs,
                            "1".equals(slot[3]),
                            city,
                            slot[2]
                        );
                    }
                }
            }

            return earliest;
        } catch (Exception ignored) {
            return null;
        }
    }
}
