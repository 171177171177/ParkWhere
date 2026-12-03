package com.lcs.parkwhere;

/**
 * Datum conversions. Android's LocationManager reports WGS-84, but every Chinese
 * map provider (Amap / Tencent / Baidu tile servers) works in GCJ-02, and Baidu
 * additionally offsets to BD-09. Skipping this step puts the pin hundreds of
 * meters away from the real kerb, which is exactly the bug that makes a
 * "where did I park" app useless.
 */
public final class CoordUtil {

    private static final double PI = Math.PI;
    private static final double A = 6378245.0;              // Krasovsky 1940 semi-major axis
    private static final double EE = 0.00669342162296594323; // and its eccentricity squared

    private CoordUtil() {
    }

    /** Rough "is this inside China" gate: the offset only exists inside the boundary. */
    public static boolean outOfChina(double lat, double lng) {
        return lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271;
    }

    private static double transformLat(double x, double y) {
        double ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x));
        ret += (20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0 / 3.0;
        ret += (20.0 * Math.sin(y * PI) + 40.0 * Math.sin(y / 3.0 * PI)) * 2.0 / 3.0;
        ret += (160.0 * Math.sin(y / 12.0 * PI) + 320.0 * Math.sin(y * PI / 30.0)) * 2.0 / 3.0;
        return ret;
    }

    private static double transformLng(double x, double y) {
        double ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x));
        ret += (20.0 * Math.sin(6.0 * x * PI) + 20.0 * Math.sin(2.0 * x * PI)) * 2.0 / 3.0;
        ret += (20.0 * Math.sin(x * PI) + 40.0 * Math.sin(x / 3.0 * PI)) * 2.0 / 3.0;
        ret += (150.0 * Math.sin(x / 12.0 * PI) + 300.0 * Math.sin(x / 30.0 * PI)) * 2.0 / 3.0;
        return ret;
    }

    /** WGS-84 -> GCJ-02. Result is {lat, lng}. */
    public static double[] wgs2gcj(double lat, double lng) {
        if (outOfChina(lat, lng)) {
            return new double[]{lat, lng};
        }
        double dLat = transformLat(lng - 105.0, lat - 35.0);
        double dLng = transformLng(lng - 105.0, lat - 35.0);
        double radLat = lat / 180.0 * PI;
        double magic = Math.sin(radLat);
        magic = 1 - EE * magic * magic;
        double sqrtMagic = Math.sqrt(magic);
        dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI);
        dLng = (dLng * 180.0) / (A / sqrtMagic * Math.cos(radLat) * PI);
        return new double[]{lat + dLat, lng + dLng};
    }

    /** GCJ-02 -> BD-09, for the Baidu Maps hand-off. Result is {lat, lng}. */
    public static double[] gcj2bd(double lat, double lng) {
        double x = lng, y = lat;
        double z = Math.sqrt(x * x + y * y) + 0.00002 * Math.sin(y * PI * 3000.0 / 180.0);
        double theta = Math.atan2(y, x) + 0.000003 * Math.cos(x * PI * 3000.0 / 180.0);
        return new double[]{z * Math.sin(theta) + 0.006, z * Math.cos(theta) + 0.0065};
    }

    /**
     * GCJ-02 -> WGS-84 by fixed-point iteration. Needed when the user drops the pin by
     * hand on a GCJ-projected map and we must store the true WGS-84 coordinate.
     */
    public static double[] gcj2wgs(double lat, double lng) {
        if (outOfChina(lat, lng)) {
            return new double[]{lat, lng};
        }
        double wLat = lat, wLng = lng;
        for (int i = 0; i < 4; i++) {
            double[] fwd = wgs2gcj(wLat, wLng);
            wLat -= fwd[0] - lat;
            wLng -= fwd[1] - lng;
        }
        return new double[]{wLat, wLng};
    }

    public static String fmt(double v) {
        return String.format(java.util.Locale.US, "%.6f", v);
    }

    /** Five decimals ≈ 1 m: plenty for the readout strip, and it fits on one line. */
    public static String fmtShort(double v) {
        return String.format(java.util.Locale.US, "%.5f", v);
    }
}
