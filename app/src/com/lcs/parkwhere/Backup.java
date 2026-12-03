package com.lcs.parkwhere;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * Whole-dataset export/import as one JSON file.
 *
 * Spots and trips are copied as raw JSON so unknown fields survive a round trip, and
 * settings are written field by field (a backup should not carry internal bookkeeping
 * such as the "already notified" markers). Import merges by id instead of overwriting:
 * restoring an old backup must never silently delete spots recorded since then.
 */
public final class Backup {

    private static final int FORMAT = 1;

    private Backup() {
    }

    public static String exportJson(Context c) throws Exception {
        Store store = new Store(c);
        Settings s = new Settings(c);

        JSONObject root = new JSONObject();
        root.put("app", "parkwhere");
        root.put("format", FORMAT);
        root.put("exportedAt", System.currentTimeMillis());
        root.put("spots", new JSONArray(store.rawSpots()));
        root.put("trips", new JSONArray(store.rawTrips()));

        JSONObject set = new JSONObject();
        set.put("alarmDistance", s.alarmDistance());
        set.put("returnDistance", s.returnDistance());
        set.put("repeatMinutes", s.repeatMinutes());
        set.put("stayAlertHours", s.stayAlertHours());
        set.put("autoLabel", s.autoLabel());
        set.put("vibrate", s.vibrate());
        set.put("showTrack", s.showTrack());
        set.put("highAccuracy", s.highAccuracy());
        set.put("mapSource", s.mapSource());
        set.put("mapZoom", s.mapZoom());
        set.put("themeMode", s.themeMode());
        set.put("persistentNotif", s.persistentNotif());
        set.put("autoExpandAfterMap", s.autoExpandAfterMap());
        if (s.hasGuardWindow()) {
            set.put("guardStart", s.guardStart());
            set.put("guardEnd", s.guardEnd());
        }
        root.put("settings", set);

        return root.toString(2);
    }

    /** @return {spotsAdded, tripsAdded} */
    public static int[] importJson(Context c, String json) throws Exception {
        JSONObject root = new JSONObject(json);
        if (!"parkwhere".equals(root.optString("app"))) {
            throw new Exception("这不是「泊位」的备份文件");
        }

        Store store = new Store(c);
        int spotsAdded = 0, tripsAdded = 0;

        JSONArray incomingSpots = root.optJSONArray("spots");
        if (incomingSpots != null) {
            List<Spot> existing = store.spots();
            java.util.HashSet<String> ids = new java.util.HashSet<>();
            for (Spot s : existing) {
                ids.add(s.id);
            }
            JSONArray merged = new JSONArray();
            for (int i = 0; i < existing.size(); i++) {
                merged.put(existing.get(i).toJson());
            }
            for (int i = 0; i < incomingSpots.length(); i++) {
                JSONObject o = incomingSpots.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                Spot s = Spot.fromJson(o);
                if (ids.contains(s.id)) {
                    continue;
                }
                ids.add(s.id);
                merged.put(o);
                spotsAdded++;
            }
            store.replaceSpots(merged.toString());
        }

        JSONArray incomingTrips = root.optJSONArray("trips");
        if (incomingTrips != null) {
            List<Trip> existing = store.trips();
            java.util.HashSet<String> ids = new java.util.HashSet<>();
            for (Trip t : existing) {
                ids.add(t.id);
            }
            JSONArray merged = new JSONArray();
            for (int i = 0; i < existing.size(); i++) {
                merged.put(existing.get(i).toJson());
            }
            for (int i = 0; i < incomingTrips.length(); i++) {
                JSONObject o = incomingTrips.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                Trip t = Trip.fromJson(o);
                if (ids.contains(t.id)) {
                    continue;
                }
                ids.add(t.id);
                merged.put(o);
                tripsAdded++;
            }
            store.replaceTrips(merged.toString());
        }

        JSONObject set = root.optJSONObject("settings");
        if (set != null) {
            Settings s = new Settings(c);
            if (set.has("alarmDistance")) {
                s.setAlarmDistance(set.optInt("alarmDistance", s.alarmDistance()));
            }
            if (set.has("returnDistance")) {
                s.setReturnDistance(set.optInt("returnDistance", s.returnDistance()));
            }
            if (set.has("repeatMinutes")) {
                s.setRepeatMinutes(set.optInt("repeatMinutes", s.repeatMinutes()));
            }
            if (set.has("stayAlertHours")) {
                s.setStayAlertHours(set.optInt("stayAlertHours", s.stayAlertHours()));
            }
            if (set.has("autoLabel")) {
                s.setAutoLabel(set.optBoolean("autoLabel", s.autoLabel()));
            }
            if (set.has("vibrate")) {
                s.setVibrate(set.optBoolean("vibrate", s.vibrate()));
            }
            if (set.has("showTrack")) {
                s.setShowTrack(set.optBoolean("showTrack", s.showTrack()));
            }
            if (set.has("highAccuracy")) {
                s.setHighAccuracy(set.optBoolean("highAccuracy", s.highAccuracy()));
            }
            if (set.has("mapSource")) {
                s.setMapSource(set.optString("mapSource", s.mapSource()));
            }
            if (set.has("mapZoom")) {
                s.setMapZoom(set.optInt("mapZoom", s.mapZoom()));
            }
            if (set.has("themeMode")) {
                s.setThemeMode(set.optString("themeMode", s.themeMode()));
            }
            if (set.has("persistentNotif")) {
                s.setPersistentNotif(set.optBoolean("persistentNotif", s.persistentNotif()));
            }
            if (set.has("autoExpandAfterMap")) {
                s.setAutoExpandAfterMap(set.optBoolean("autoExpandAfterMap", s.autoExpandAfterMap()));
            }
            if (set.has("guardStart") && set.has("guardEnd")) {
                s.setGuardWindow(set.optInt("guardStart", 0), set.optInt("guardEnd", 0));
            }
        }

        return new int[]{spotsAdded, tripsAdded};
    }
}
