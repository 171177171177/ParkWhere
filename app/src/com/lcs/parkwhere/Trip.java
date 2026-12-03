package com.lcs.parkwhere;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * One recorded trip (walking, cycling, whatever). The track is stored as flat
 * [lat, lng, millis] triples to keep the JSON small: a two-hour ride is a few hundred
 * kilobytes, not a few megabytes.
 */
public class Trip {

    public String id;
    public long start;
    public long end;
    public double distance;              // meters
    public String note;
    public List<double[]> points = new ArrayList<>();   // {lat, lng, timeMillis}

    public static Trip create() {
        Trip t = new Trip();
        t.id = UUID.randomUUID().toString();
        t.start = System.currentTimeMillis();
        t.end = 0L;
        t.distance = 0;
        t.note = "";
        return t;
    }

    public long durationMs() {
        return Math.max(0, (end > 0 ? end : System.currentTimeMillis()) - start);
    }

    public double avgSpeedKmh() {
        long d = durationMs();
        if (d < 30_000L || distance <= 0) {
            return 0;
        }
        return (distance / 1000.0) / (d / 3600_000.0);
    }

    public String title() {
        if (note != null && note.length() > 0) {
            return note;
        }
        return Geo.meters(distance) + " · " + Geo.elapsed(durationMs());
    }

    /** Appends a point unless it is a duplicate or a GPS artefact. */
    public void addPoint(double lat, double lng, long time) {
        double[] lastP = points.isEmpty() ? null : points.get(points.size() - 1);
        if (lastP != null) {
            double d = Geo.distance(lastP[0], lastP[1], lat, lng);
            long dt = time - (long) lastP[2];
            // Drop only when the fix is both very close AND very recent. The old rule
            // (3 m / 12 s) threw away most of a slow walk, leaving a 15 m gap between
            // points — the polyline then looked like a few long straight chords instead
            // of a track.
            if (d < 1.5 && dt < 3_000L) {
                return;
            }
            if (dt > 0 && d / (dt / 1000.0) > 40) {
                return;
            }
            distance += d;
        }
        points.add(new double[]{lat, lng, time});
        if (points.size() > 4000) {
            // Thin in place instead of dropping the oldest: losing the first half of a
            // ride is worse than halving the resolution of the whole thing.
            List<double[]> thinned = new ArrayList<>(points.size() / 2 + 1);
            for (int i = 0; i < points.size(); i += 2) {
                thinned.add(points.get(i));
            }
            points.clear();
            points.addAll(thinned);
        }
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("start", start);
            o.put("end", end);
            o.put("distance", distance);
            o.put("note", note);
            JSONArray arr = new JSONArray();
            for (double[] p : points) {
                arr.put(p[0]);
                arr.put(p[1]);
                arr.put((long) p[2]);
            }
            o.put("pts", arr);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static Trip fromJson(JSONObject o) {
        Trip t = new Trip();
        t.id = o.optString("id", UUID.randomUUID().toString());
        t.start = o.optLong("start", 0);
        t.end = o.optLong("end", 0);
        t.distance = o.optDouble("distance", 0);
        t.note = o.optString("note", "");
        JSONArray arr = o.optJSONArray("pts");
        if (arr != null) {
            for (int i = 0; i + 2 < arr.length(); i += 3) {
                t.points.add(new double[]{arr.optDouble(i), arr.optDouble(i + 1), arr.optLong(i + 2)});
            }
        }
        return t;
    }

    /** "10-2 14:20 · 3.4 km · 18 分钟" */
    public String summary() {
        String when = android.text.format.DateFormat.format("MM-dd HH:mm", start).toString();
        return String.format(Locale.US, "%s  ·  %s  ·  %s",
                when, Geo.meters(distance), Geo.elapsed(durationMs()));
    }
}
