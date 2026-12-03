package com.lcs.parkwhere;

import android.location.Location;

/**
 * Smoothing for a live GPS stream.
 *
 * Raw fixes jitter by 5-30 m even when standing still, which makes a "distance to car"
 * readout useless and makes the map dot dance. This filter does three things:
 *   1. drops fixes whose reported accuracy is far worse than the running best;
 *   2. rate-limits teleporting fixes (impossible jumps are rejected);
 *   3. applies an accuracy-weighted exponential smoothing, and snaps instead of
 *      smoothing when the user has genuinely moved a long way.
 */
public class LocFilter {

    private double lat;
    private double lng;
    private double acc;
    private long time;
    private boolean primed;

    private final boolean highAccuracy;

    public LocFilter(boolean highAccuracy) {
        this.highAccuracy = highAccuracy;
    }

    /** Worst accuracy we will accept at all, in meters. */
    private float rejectAbove() {
        return highAccuracy ? 80f : 300f;
    }

    /** Smoothed value, or null before the first accepted fix. */
    public Location current() {
        if (!primed) {
            return null;
        }
        Location l = new Location("parkwhere.filter");
        l.setLatitude(lat);
        l.setLongitude(lng);
        l.setAccuracy((float) acc);
        l.setTime(time);
        return l;
    }

    public boolean isPrimed() {
        return primed;
    }

    public Location accept(Location raw) {
        if (raw == null) {
            return current();
        }
        double d = Geo.distance(raw.getLatitude(), raw.getLongitude(),
                primed ? lat : raw.getLatitude(), primed ? lng : raw.getLongitude());
        float ra = raw.getAccuracy() > 0 ? raw.getAccuracy() : 9999f;

        if (!primed) {
            // Be generous on the very first fix: a rough position beats an empty screen,
            // and the UI labels poor accuracy explicitly.
            if (ra > Math.max(200f, rejectAbove())) {
                return null;
            }
            lat = raw.getLatitude();
            lng = raw.getLongitude();
            acc = ra;
            time = raw.getTime();
            primed = true;
            return current();
        }

        // Ignore out-of-order stale fixes (common when mixing GPS + network + passive)
        // so an old cached fix never pulls the estimate backwards in space or time.
        if (raw.getTime() > 0 && time > 0 && raw.getTime() < time - 1000L) {
            return current();
        }

        // Reject a fix that is much less accurate than what we already hold, unless it
        // also implies a large move (then trust it, a bad fix is better than a frozen one).
        if (ra > rejectAbove() && d < 120) {
            return current();
        }

        // Reject teleports: 200 m in under a second is not a person walking.
        long dt = Math.max(1L, raw.getTime() - time);
        double impliedSpeed = d / (dt / 1000.0);
        if (d > 200 && impliedSpeed > 60) {
            return current();
        }

        double weight = accuracyWeight(ra);
        if (d > 60) {
            // Real movement: follow quickly so the readout never lags behind reality.
            weight = Math.max(weight, 0.65);
        } else if (d > 15) {
            weight = Math.max(weight, 0.4);
        }

        lat = lat + (raw.getLatitude() - lat) * weight;
        lng = lng + (raw.getLongitude() - lng) * weight;
        acc = acc + (ra - acc) * 0.35;
        time = raw.getTime();
        return current();
    }

    /** Good fixes move the estimate more than vague ones. */
    private double accuracyWeight(float rawAccuracy) {
        double w = 0.22;
        if (rawAccuracy <= 10) {
            w = 0.42;
        } else if (rawAccuracy <= 25) {
            w = 0.32;
        } else if (rawAccuracy > 100) {
            w = 0.15;
        }
        return w;
    }
}
