package com.lcs.parkwhere;

import android.location.Location;

/** Distance / bearing / human formatting helpers. */
public final class Geo {

    private Geo() {
    }

    /** Meters between two WGS-84 points (or any two consistent points). */
    public static double distance(double lat1, double lng1, double lat2, double lng2) {
        float[] out = new float[1];
        Location.distanceBetween(lat1, lng1, lat2, lng2, out);
        return out[0];
    }

    /** Bearing from point 1 to point 2, degrees clockwise from true north. */
    public static float bearing(double lat1, double lng1, double lat2, double lng2) {
        float[] out = new float[2];
        Location.distanceBetween(lat1, lng1, lat2, lng2, out);
        return out[1];
    }

    /** 16-way compass label for a bearing. */
    public static String compass(float bearing) {
        String[] dirs = {"北", "东北偏北", "东北", "东北偏东", "东", "东南偏东", "东南", "东南偏南",
                "南", "西南偏南", "西南", "西南偏西", "西", "西北偏西", "西北", "西北偏北"};
        int idx = Math.round(((bearing % 360) + 360) % 360 / 22.5f) % 16;
        return dirs[idx];
    }

    /** Signed shortest angle delta in [-180, 180] from phone heading to car bearing. */
    public static float relativeAngle(float bearing, float heading) {
        float diff = ((bearing - heading) % 360f + 540f) % 360f - 180f;
        return diff;
    }

    /** Human-friendly walking guidance relative to where the phone is pointing. */
    public static String relativeGuidance(float bearing, float heading) {
        float diff = relativeAngle(bearing, heading);
        float abs = Math.abs(diff);
        if (abs <= 15f) {
            return "就在正前方，直走";
        }
        if (abs <= 35f) {
            return diff > 0 ? "略偏右前方" : "略偏左前方";
        }
        if (abs <= 135f) {
            int deg = Math.round(abs / 5f) * 5;
            return (diff > 0 ? "向右转约 " : "向左转约 ") + deg + "°";
        }
        return "车在你身后，请转身";
    }

    public static String meters(double m) {
        if (m < 1000) {
            return Math.round(m) + " m";
        }
        return String.format(java.util.Locale.US, "%.2f km", m / 1000.0);
    }

    /** "3 小时 12 分" style elapsed label. */
    public static String elapsed(long millis) {
        long m = Math.max(0, millis) / 60000L;
        long d = m / (60 * 24);
        long h = (m % (60 * 24)) / 60;
        long mm = m % 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) {
            sb.append(d).append(" 天 ");
        }
        if (d > 0 || h > 0) {
            sb.append(h).append(" 小时 ");
        }
        sb.append(mm).append(" 分钟");
        return sb.toString();
    }
}
