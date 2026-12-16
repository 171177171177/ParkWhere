package com.lcs.parkwhere;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;

/**
 * Global preferences. Every tunable that used to be a constant now lives here, so the
 * guard, the map and the UI all read one source of truth.
 */
public class Settings {

    private static final String PREF = "parkwhere_settings";

    public static final int DIST_MIN = 100;
    public static final int DIST_MAX = 1500;
    public static final int DIST_STEP = 25;

    public static final int RETURN_MIN = 20;
    public static final int RETURN_MAX = 200;
    public static final int RETURN_STEP = 5;

    public static final int REPEAT_MIN = 1;
    public static final int REPEAT_MAX = 60;

    public static final int STAY_MAX_HOURS = 12;

    private final SharedPreferences sp;

    public Settings(Context c) {
        sp = c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- guard fence

    /** Distance in meters before we decide you walked away from the car. */
    public int alarmDistance() {
        return clamp(sp.getInt("alarm_distance", 300), DIST_MIN, DIST_MAX);
    }

    public void setAlarmDistance(int m) {
        sp.edit().putInt("alarm_distance", clamp(m, DIST_MIN, DIST_MAX)).apply();
    }

    /** Distance in meters before we decide you are back at the car. */
    public int returnDistance() {
        return clamp(sp.getInt("return_distance", 45), RETURN_MIN, RETURN_MAX);
    }

    public void setReturnDistance(int m) {
        sp.edit().putInt("return_distance", clamp(m, RETURN_MIN, RETURN_MAX)).apply();
    }

    /** Minutes between two "you left the car" notifications. */
    public int repeatMinutes() {
        return clamp(sp.getInt("repeat_minutes", 10), REPEAT_MIN, REPEAT_MAX);
    }

    public void setRepeatMinutes(int m) {
        sp.edit().putInt("repeat_minutes", clamp(m, REPEAT_MIN, REPEAT_MAX)).apply();
    }

    /** Minutes after midnight, or -1 when the window is disabled. */
    public int guardStart() {
        return sp.getInt("guard_start", -1);
    }

    public int guardEnd() {
        return sp.getInt("guard_end", -1);
    }

    public void setGuardWindow(int startMinuteOfDay, int endMinuteOfDay) {
        sp.edit().putInt("guard_start", startMinuteOfDay).putInt("guard_end", endMinuteOfDay).apply();
    }

    public void clearGuardWindow() {
        sp.edit().putInt("guard_start", -1).putInt("guard_end", -1).apply();
    }

    public boolean hasGuardWindow() {
        return guardStart() >= 0 && guardEnd() >= 0 && guardStart() != guardEnd();
    }

    /** Handles windows that wrap past midnight (e.g. 22:00 -> 07:00). */
    public boolean inGuardWindow(long nowMillis) {
        if (!hasGuardWindow()) {
            return true;
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(nowMillis);
        int now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        int s = guardStart();
        int e = guardEnd();
        if (s <= e) {
            return now >= s && now < e;
        }
        return now >= s || now < e;
    }

    /** Notify when the car has been parked longer than this (0 = off). */
    public int stayAlertHours() {
        return clamp(sp.getInt("stay_hours", 0), 0, STAY_MAX_HOURS);
    }

    public void setStayAlertHours(int h) {
        sp.edit().putInt("stay_hours", clamp(h, 0, STAY_MAX_HOURS)).apply();
    }

    // ---------------------------------------------------------------- behaviour

    public boolean autoLabel() {
        return sp.getBoolean("auto_label", true);
    }

    public void setAutoLabel(boolean v) {
        sp.edit().putBoolean("auto_label", v).apply();
    }

    public boolean vibrate() {
        return sp.getBoolean("vibrate", true);
    }

    public void setVibrate(boolean v) {
        sp.edit().putBoolean("vibrate", v).apply();
    }

    public boolean showTrack() {
        return sp.getBoolean("show_track", true);
    }

    public void setShowTrack(boolean v) {
        sp.edit().putBoolean("show_track", v).apply();
    }

    /** Auto-expand the info card back after finishing a map drag/pinch gesture. */
    public boolean autoExpandAfterMap() {
        return sp.getBoolean("auto_expand_after_map", true);
    }

    public void setAutoExpandAfterMap(boolean v) {
        sp.edit().putBoolean("auto_expand_after_map", v).apply();
    }

    /** true = GPS-first high accuracy, false = network-first battery saver. */
    public boolean highAccuracy() {
        return sp.getBoolean("high_accuracy", true);
    }

    public void setHighAccuracy(boolean v) {
        sp.edit().putBoolean("high_accuracy", v).apply();
    }

    // ---------------------------------------------------------------- map & appearance

    public String mapSource() {
        String s = sp.getString("map_source", "amap");
        return "osm".equals(s) ? "osm" : "amap";
    }

    public void setMapSource(String id) {
        sp.edit().putString("map_source", "osm".equals(id) ? "osm" : "amap").apply();
    }

    /** "system" | "dark" | "light". Default follows system appearance. */
    public String themeMode() {
        String m = sp.getString("theme_mode", "system");
        if ("dark".equals(m) || "light".equals(m)) {
            return m;
        }
        return "system";
    }

    public void setThemeMode(String mode) {
        String clean = ("dark".equals(mode) || "light".equals(mode)) ? mode : "system";
        sp.edit().putString("theme_mode", clean).apply();
    }

    /** Persistent parking status notification (with live chronometer). Off by default. */
    public boolean persistentNotif() {
        return sp.getBoolean("persistent_notif", false);
    }

    public void setPersistentNotif(boolean v) {
        sp.edit().putBoolean("persistent_notif", v).apply();
    }

    public int mapZoom() {
        return clamp(sp.getInt("map_zoom", 16), 12, 19);
    }

    public void setMapZoom(int z) {
        sp.edit().putInt("map_zoom", clamp(z, 12, 19)).apply();
    }

    /** Whether the main card is collapsed to its header row (a display preference). */
    public boolean cardCollapsed() {
        return sp.getBoolean("card_collapsed", false);
    }

    public void setCardCollapsed(boolean v) {
        sp.edit().putBoolean("card_collapsed", v).apply();
    }

    // ---------------------------------------------------------------- 下车动作 / 云备份

    public boolean motionTrigger() {
        return sp.getBoolean("motion_trigger", false);
    }

    public void setMotionTrigger(boolean v) {
        sp.edit().putBoolean("motion_trigger", v).apply();
    }

    /** 检测到动作后：ask = 先弹确认（默认），record = 直接记录。 */
    public String motionAction() {
        return sp.getString("motion_action", "ask");
    }

    public void setMotionAction(String v) {
        sp.edit().putString("motion_action", "record".equals(v) ? "record" : "ask").apply();
    }

    public String motionTemplate() {
        return sp.getString("motion_template", "");
    }

    public void setMotionTemplate(String v) {
        sp.edit().putString("motion_template", v == null ? "" : v).apply();
    }

    public String cloudUrl() {
        return sp.getString("cloud_url", "");
    }

    public void setCloudUrl(String v) {
        sp.edit().putString("cloud_url", v == null ? "" : v.trim()).apply();
    }

    public String cloudKey() {
        return sp.getString("cloud_key", "");
    }

    public void setCloudKey(String v) {
        sp.edit().putString("cloud_key", v == null ? "" : v.trim()).apply();
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
