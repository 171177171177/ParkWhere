package com.lcs.parkwhere;

import org.json.JSONObject;

import java.util.UUID;

/** One recorded parking event. Coordinates are always stored in WGS-84. */
public class Spot {

    public String id;
    public double lat;
    public double lng;
    public float accuracy;   // meters, as reported by the fix
    public String note;      // "B2 · A 区 137 号" and so on
    public long time;        // millis when recorded
    public boolean guard;    // send leave/return notifications for this spot
    public long remindAt;    // millis for the parking-meter reminder, 0 = off
    public boolean photo;    // a JPEG exists at photos/<id>.jpg
    /** True while the label is still the machine's guess, so it may be refined later. */
    public boolean noteAuto;

    public Spot() {
    }

    public static Spot create(double lat, double lng, float accuracy, String note) {
        Spot s = new Spot();
        s.id = UUID.randomUUID().toString();
        s.lat = lat;
        s.lng = lng;
        s.accuracy = accuracy;
        s.note = note == null ? "" : note;
        s.time = System.currentTimeMillis();
        s.guard = true;
        s.remindAt = 0L;
        s.photo = false;
        s.noteAuto = true;
        return s;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("lat", lat);
            o.put("lng", lng);
            o.put("acc", (double) accuracy);
            o.put("note", note);
            o.put("time", time);
            o.put("guard", guard);
            o.put("remindAt", remindAt);
            o.put("photo", photo);
            o.put("noteAuto", noteAuto);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static Spot fromJson(JSONObject o) {
        Spot s = new Spot();
        s.id = o.optString("id", UUID.randomUUID().toString());
        s.lat = o.optDouble("lat", 0);
        s.lng = o.optDouble("lng", 0);
        s.accuracy = (float) o.optDouble("acc", 0);
        s.note = o.optString("note", "");
        s.time = o.optLong("time", 0);
        s.guard = o.optBoolean("guard", true);
        s.remindAt = o.optLong("remindAt", 0L);
        s.photo = o.optBoolean("photo", false);
        s.noteAuto = o.optBoolean("noteAuto", false);
        return s;
    }

    public String title() {
        return note == null || note.length() == 0 ? "停车点" : note;
    }

    public boolean hasReminder() {
        return remindAt > System.currentTimeMillis();
    }
}
