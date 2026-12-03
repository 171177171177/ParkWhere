package com.lcs.parkwhere;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Tiny persistence layer: SharedPreferences + a JSON array. No SQLite ceremony needed. */
public class Store {

    private static final String PREF = "parkwhere";
    private static final String KEY_SPOTS = "spots";
    private static final String KEY_ACTIVE = "active_id";
    private static final String KEY_LAST_NOTIFY = "last_notify";
    private static final String KEY_TRIPS = "trips";
    private static final String KEY_ACTIVE_TRIP = "active_trip";
    private static final int MAX_SPOTS = 60;
    private static final int MAX_TRIPS = 120;

    private final SharedPreferences sp;
    private final Context appCtx;

    public Store(Context c) {
        appCtx = c.getApplicationContext();
        sp = appCtx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private void deletePhoto(String id) {
        if (id == null) {
            return;
        }
        try {
            java.io.File f = PhotoProvider.photoFile(appCtx, id);
            if (f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        } catch (Exception ignored) {
        }
    }

    public List<Spot> spots() {
        List<Spot> out = new ArrayList<>();
        String raw = sp.getString(KEY_SPOTS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                out.add(Spot.fromJson(arr.getJSONObject(i)));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void saveSpots(List<Spot> list) {
        JSONArray arr = new JSONArray();
        for (Spot s : list) {
            arr.put(s.toJson());
        }
        sp.edit().putString(KEY_SPOTS, arr.toString()).apply();
    }

    public Spot active() {
        String id = sp.getString(KEY_ACTIVE, null);
        if (id == null) {
            return null;
        }
        for (Spot s : spots()) {
            if (id.equals(s.id)) {
                return s;
            }
        }
        return null;
    }

    public void setActive(Spot s) {
        if (s == null) {
            sp.edit().remove(KEY_ACTIVE).apply();
        } else {
            sp.edit().putString(KEY_ACTIVE, s.id).apply();
        }
    }

    public void add(Spot s) {
        List<Spot> list = spots();
        list.add(0, s);
        while (list.size() > MAX_SPOTS) {
            Spot evicted = list.remove(list.size() - 1);
            deletePhoto(evicted.id);
        }
        saveSpots(list);
        setActive(s);
    }

    public void update(Spot s) {
        List<Spot> list = spots();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(s.id)) {
                list.set(i, s);
                break;
            }
        }
        saveSpots(list);
    }

    public void remove(String id) {
        List<Spot> list = spots();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(id)) {
                list.remove(i);
                break;
            }
        }
        saveSpots(list);
        deletePhoto(id);
        if (id.equals(sp.getString(KEY_ACTIVE, null))) {
            sp.edit().remove(KEY_ACTIVE).apply();
        }
    }

    public Spot byId(String id) {
        for (Spot s : spots()) {
            if (s.id.equals(id)) {
                return s;
            }
        }
        return null;
    }

    public long lastNotify() {
        return sp.getLong(KEY_LAST_NOTIFY, 0L);
    }

    public void setLastNotify(long t) {
        sp.edit().putLong(KEY_LAST_NOTIFY, t).apply();
    }

    /** Id of the spot that already produced a "parked too long" nudge (empty = none). */
    public String stayNotifiedId() {
        return sp.getString("stay_notified", "");
    }

    public void setStayNotified(String id) {
        sp.edit().putString("stay_notified", id == null ? "" : id).apply();
    }

    /** Wipes every record, orphaned photos, and the active pointer. */
    public void clearAll() {
        for (Spot s : spots()) {
            deletePhoto(s.id);
        }
        sp.edit().putString(KEY_SPOTS, "[]").putString(KEY_TRIPS, "[]").remove(KEY_ACTIVE)
                .remove(KEY_ACTIVE_TRIP)
                .remove(KEY_LAST_NOTIFY).remove("stay_notified").apply();
    }

    // ---------------------------------------------------------------- trips

    public List<Trip> trips() {
        List<Trip> out = new ArrayList<>();
        String raw = sp.getString(KEY_TRIPS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                out.add(Trip.fromJson(arr.getJSONObject(i)));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void saveTrips(List<Trip> list) {
        JSONArray arr = new JSONArray();
        for (Trip t : list) {
            arr.put(t.toJson());
        }
        sp.edit().putString(KEY_TRIPS, arr.toString()).apply();
    }

    public void addTrip(Trip t) {
        List<Trip> list = trips();
        list.add(0, t);
        while (list.size() > MAX_TRIPS) {
            list.remove(list.size() - 1);
        }
        saveTrips(list);
    }

    public void removeTrip(String id) {
        List<Trip> list = trips();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(id)) {
                list.remove(i);
                break;
            }
        }
        saveTrips(list);
    }

    public void updateTrip(Trip t) {
        List<Trip> list = trips();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(t.id)) {
                list.set(i, t);
                break;
            }
        }
        saveTrips(list);
    }

    /** Raw JSON for backup/restore; keeps unknown fields intact. */
    public String rawSpots() {
        return sp.getString(KEY_SPOTS, "[]");
    }

    public String rawTrips() {
        return sp.getString(KEY_TRIPS, "[]");
    }

    public void replaceSpots(String json) {
        sp.edit().putString(KEY_SPOTS, json == null ? "[]" : json).apply();
    }

    public void replaceTrips(String json) {
        sp.edit().putString(KEY_TRIPS, json == null ? "[]" : json).apply();
    }

    // ---------------------------------------------------------------- in-progress trip

    /** Checkpoint of the ride currently being recorded, so a process kill loses little. */
    public void saveActiveTrip(Trip t) {
        if (t == null) {
            return;
        }
        sp.edit().putString(KEY_ACTIVE_TRIP, t.toJson().toString()).apply();
    }

    public Trip loadActiveTrip() {
        String raw = sp.getString(KEY_ACTIVE_TRIP, null);
        if (raw == null) {
            return null;
        }
        try {
            Trip t = Trip.fromJson(new JSONObject(raw));
            return t.points.isEmpty() && t.distance <= 0 ? null : t;
        } catch (Exception e) {
            return null;
        }
    }

    public void clearActiveTrip() {
        sp.edit().remove(KEY_ACTIVE_TRIP).apply();
    }
}
