package com.lcs.parkwhere;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns coordinates into a human label so the user does not have to type one.
 *
 * Resolution order, cheapest first:
 *   1. a previous parking spot within 60 m — "you parked here before", instant and offline;
 *   2. the in-process label cache;
 *   3. the platform Geocoder (works offline on most Chinese ROMs);
 *   4. Nominatim, for devices where the platform geocoder has no backend;
 *   5. a coordinate string, so the flow never stalls.
 */
public final class GeoLabel {

    public interface Cb {
        void onLabel(String label, String source);
    }

    public static final String SRC_HISTORY = "history";
    public static final String SRC_CACHE = "cache";
    public static final String SRC_SYSTEM = "geocoder";
    public static final String SRC_NET = "network";
    public static final String SRC_FALLBACK = "coord";

    private static final long GEOCODER_TIMEOUT_MS = 5000L;
    private static final long TOTAL_TIMEOUT_MS = 9000L;
    private static final double HISTORY_RADIUS_M = 60.0;
    private static final int CACHE_LIMIT = 300;
    /**
     * Safety ceiling only. The card title now spans the full width over two lines, so a
     * real POI name reads complete — this just stops a pathological address from
     * swallowing the whole card.
     */
    private static final int LABEL_MAX = 30;

    private static final Map<String, String> CACHE = new HashMap<>();

    private GeoLabel() {
    }

    private static String key(double lat, double lng) {
        return String.format(Locale.US, "%.4f,%.4f", lat, lng);
    }

    /** Fills {@code out} with a cached label if one exists; returns true on hit. */
    public static synchronized boolean cached(double lat, double lng, String[] out) {
        String v = CACHE.get(key(lat, lng));
        if (v != null) {
            out[0] = v;
            return true;
        }
        return false;
    }

    /**
     * Never throws and never calls back twice. Callback arrives on the main thread.
     */
    public static void resolve(final Context ctx, final double lat, final double lng,
                              final String excludeSpotId, final Cb cb) {
        final Context c = ctx.getApplicationContext();
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] done = new boolean[]{false};

        // 1) history: the most useful and the most instant source
        String fromHistory = matchHistory(c, lat, lng, excludeSpotId);
        if (fromHistory != null) {
            h.post(new Runnable() {
                @Override
                public void run() {
                    if (!done[0]) {
                        done[0] = true;
                        cb.onLabel(fromHistory, SRC_HISTORY);
                    }
                }
            });
            return;
        }

        // 2) cache
        String[] hit = new String[1];
        if (cached(lat, lng, hit)) {
            final String label = hit[0];
            h.post(new Runnable() {
                @Override
                public void run() {
                    if (!done[0]) {
                        done[0] = true;
                        cb.onLabel(label, SRC_CACHE);
                    }
                }
            });
            return;
        }

        // 3) + 4) real lookups on a worker thread
        final Runnable timeout = new Runnable() {
            @Override
            public void run() {
                if (done[0]) {
                    return;
                }
                done[0] = true;
                cb.onLabel(coordinateLabel(lat, lng), SRC_FALLBACK);
            }
        };

        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                String label = null;
                String source = SRC_FALLBACK;

                String sys = fromSystemGeocoder(c, lat, lng);
                if (!TextUtils.isEmpty(sys)) {
                    label = sys;
                    source = SRC_SYSTEM;
                } else {
                    String net = fromNominatim(lat, lng);
                    if (!TextUtils.isEmpty(net)) {
                        label = net;
                        source = SRC_NET;
                    }
                }

                final String fLabel = TextUtils.isEmpty(label) ? coordinateLabel(lat, lng) : label;
                final String fSource = source;
                if (!TextUtils.isEmpty(label)) {
                    remember(lat, lng, fLabel);
                }
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        h.removeCallbacks(timeout);
                        if (!done[0]) {
                            done[0] = true;
                            cb.onLabel(fLabel, fSource);
                        }
                    }
                });
            }
        }, "geolabel");
        worker.setDaemon(true);

        h.postDelayed(timeout, TOTAL_TIMEOUT_MS);
        worker.start();
    }

    private static synchronized void remember(double lat, double lng, String label) {
        if (CACHE.size() > CACHE_LIMIT) {
            CACHE.clear();
        }
        CACHE.put(key(lat, lng), label);
    }

    /** Reuses the note of any past spot within 60 m; that is almost always right. */
    private static String matchHistory(Context c, double lat, double lng, String excludeId) {
        Spot best = null;
        double bestD = HISTORY_RADIUS_M;
        for (Spot s : new Store(c).spots()) {
            if (excludeId != null && excludeId.equals(s.id)) {
                continue;
            }
            if (TextUtils.isEmpty(s.note)) {
                continue;
            }
            double d = Geo.distance(lat, lng, s.lat, s.lng);
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        return best == null ? null : best.note;
    }

    private static String fromSystemGeocoder(Context c, double lat, double lng) {
        if (!Geocoder.isPresent()) {
            return null;
        }
        try {
            Geocoder g = new Geocoder(c, Locale.CHINA);
            List<Address> list = g.getFromLocation(lat, lng, 3);
            if (list == null || list.isEmpty()) {
                return null;
            }
            for (Address a : list) {
                String s = format(a);
                if (!TextUtils.isEmpty(s)) {
                    return s;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String format(Address a) {
        if (a == null) {
            return null;
        }
        String feature = a.getFeatureName();
        String thoroughfare = a.getThoroughfare();
        String sub = a.getSubLocality();
        String locality = a.getLocality();

        // Android sometimes reports a bare house number or a country name as featureName.
        if (feature != null && feature.trim().matches("[0-9\\-号]+")) {
            feature = null;
        }
        if (feature != null && (feature.equals(a.getCountryName()) || feature.equals(locality))) {
            feature = null;
        }

        StringBuilder sb = new StringBuilder();
        if (feature != null && feature.length() > 0) {
            sb.append(feature);
            // only append the street when the POI name is short; otherwise the result is
            // an unreadable "big-place · street" chain that gets ellipsised anyway
            if (feature.length() <= 8 && thoroughfare != null && !thoroughfare.equals(feature)) {
                sb.append(" · ").append(thoroughfare);
            }
        } else if (thoroughfare != null && thoroughfare.length() > 0) {
            sb.append(thoroughfare);
            String hn = a.getSubThoroughfare();
            if (hn != null && hn.length() > 0) {
                sb.append(hn);
            }
            if (sub != null && sub.length() > 0 && !sub.equals(thoroughfare)) {
                sb.append(" · ").append(sub);
            }
        } else if (sub != null && sub.length() > 0) {
            sb.append(sub);
        } else if (locality != null && locality.length() > 0) {
            sb.append(locality);
        }
        return fit(sb.toString(), LABEL_MAX);
    }

    /**
     * Keeps the name intact. The only edit is stripping a leading province/city/district
     * chain, which is always safe: 「云南省昆明市呈贡区聚贤街」 → 「聚贤街」.
     *
     * An earlier version also cut at 「校区」 and split on 「 · 」 to make labels shorter.
     * That destroyed real names — 「昆明理工大学呈贡校区（北区）」 became 「（北区）」, and
     * 「…校区艺术与设计学院」 lost its subject. Shortening by mangling is worse than a
     * two-line title, so the layout now carries the full name instead.
     */
    private static String fit(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.length() == 0) {
            return null;
        }

        String noAdmin = t
                .replaceFirst("^[\\u4e00-\\u9fa5A-Za-z0-9]{2,8}?(?:省|自治区|特别行政区)", "")
                .replaceFirst("^[\\u4e00-\\u9fa5A-Za-z0-9]{2,8}?(?:市|地区|自治州)", "")
                .replaceFirst("^[\\u4e00-\\u9fa5A-Za-z0-9]{2,8}?(?:区|县|旗)", "");
        if (noAdmin.length() >= 2 && noAdmin.length() < t.length()) {
            t = noAdmin.trim();
        }

        if (t.length() <= max) {
            return t;
        }
        return t.substring(0, Math.max(1, max - 1)) + "…";
    }

    /** Only used when nothing else answers; Nominatim is often unreachable in CN. */
    private static String fromNominatim(double lat, double lng) {
        HttpURLConnection conn = null;
        try {
            String url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2"
                    + "&lat=" + CoordUtil.fmt(lat) + "&lon=" + CoordUtil.fmt(lng)
                    + "&accept-language=zh-CN&zoom=18";
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(3500);
            conn.setReadTimeout(4000);
            conn.setRequestProperty("User-Agent", "ParkWhere/1.0 (android; local build)");
            if (conn.getResponseCode() != 200) {
                return null;
            }
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                sb.append(line);
            }
            r.close();
            JSONObject o = new JSONObject(sb.toString());
            // Nominatim puts the actual place name at the top level; "address" is the
            // administrative chain. A name like 怡园/食堂 is what a person recognises.
            String poi = o.optString("name", null);
            if (!TextUtils.isEmpty(poi) && poi.length() >= 2) {
                return fit(poi, LABEL_MAX);
            }
            JSONObject addr = o.optJSONObject("address");
            if (addr == null) {
                return null;
            }
            String amenity = first(addr, "amenity", "shop", "leisure", "tourism", "building", "office");
            if (amenity != null) {
                return fit(amenity, LABEL_MAX);
            }
            String road = first(addr, "road", "pedestrian", "footway", "neighbourhood");
            String suburb = first(addr, "suburb", "city_district", "town", "village");
            String city = first(addr, "city", "municipality");
            StringBuilder out = new StringBuilder();
            if (road != null) {
                out.append(road);
            }
            if (suburb != null && !suburb.equals(road)) {
                if (out.length() > 0) {
                    out.append(" · ");
                }
                out.append(suburb);
            }
            if (out.length() == 0 && city != null) {
                out.append(city);
            }
            String s = out.toString().trim();
            return s.length() == 0 ? null : fit(s, LABEL_MAX);
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String first(JSONObject o, String... keys) {
        for (String k : keys) {
            String v = o.optString(k, null);
            if (!TextUtils.isEmpty(v)) {
                return v;
            }
        }
        return null;
    }

    public static String coordinateLabel(double lat, double lng) {
        return String.format(Locale.US, "%.5f, %.5f 附近", lat, lng);
    }
}
