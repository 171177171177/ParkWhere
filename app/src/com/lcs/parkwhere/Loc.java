package com.lcs.parkwhere;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * Location plumbing.
 *
 * {@link Tracker} is the live stream the UI binds to; {@link #request} is the one-shot
 * variant used when the app needs a single fix right now (e.g. from a receiver).
 */
public class Loc {

    public interface Callback {
        /** {@code location} is null when nothing usable arrived before the timeout. */
        void onFix(Location location, boolean stale);
    }

    private static final long FRESH_MS = 2 * 60 * 1000L;

    public static boolean hasPermission(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 23) {
            return true;
        }
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasBackgroundPermission(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 29) {
            return hasPermission(c);
        }
        return c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private static LocationManager lm(Context c) {
        return (LocationManager) c.getApplicationContext().getSystemService(Context.LOCATION_SERVICE);
    }

    public static boolean anyProviderEnabled(Context c) {
        LocationManager m = lm(c);
        if (m == null) {
            return false;
        }
        try {
            return m.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    || m.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch (Exception e) {
            return false;
        }
    }

    /** Best last-known fix across providers, or null. Cheap; safe to call from a receiver. */
    public static Location lastKnown(Context c) {
        LocationManager m = lm(c);
        if (m == null || !hasPermission(c)) {
            return null;
        }
        Location best = null;
        for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER}) {
            try {
                Location l = m.getLastKnownLocation(p);
                if (l == null) {
                    continue;
                }
                if (best == null || l.getTime() > best.getTime()) {
                    best = l;
                }
            } catch (Exception ignored) {
            }
        }
        return best;
    }

    private static boolean usable(Location l) {
        return l != null && (l.getLatitude() != 0.0 || l.getLongitude() != 0.0);
    }

    /**
     * One-shot fix for up to {@code timeoutMs}, then falls back to last-known.
     * The callback fires exactly once, on the main thread.
     */
    public static void request(final Context ctx, final long timeoutMs, final Callback cb) {
        final Context c = ctx.getApplicationContext();
        final LocationManager m = lm(c);
        final Handler h = new Handler(Looper.getMainLooper());
        final Location seed = lastKnown(c);

        if (m == null || !hasPermission(c) || !anyProviderEnabled(c)) {
            h.post(new Runnable() {
                @Override
                public void run() {
                    cb.onFix(usable(seed) ? seed : null, true);
                }
            });
            return;
        }

        if (usable(seed) && System.currentTimeMillis() - seed.getTime() < FRESH_MS) {
            h.post(new Runnable() {
                @Override
                public void run() {
                    cb.onFix(seed, false);
                }
            });
            return;
        }

        final boolean[] done = new boolean[]{false};
        final LocationListener[] holder = new LocationListener[1];
        final Runnable[] timeout = new Runnable[1];

        LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                if (done[0] || !usable(location)) {
                    return;
                }
                done[0] = true;
                h.removeCallbacks(timeout[0]);
                try {
                    m.removeUpdates(holder[0]);
                } catch (Exception ignored) {
                }
                cb.onFix(location, false);
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }
        };
        holder[0] = listener;

        timeout[0] = new Runnable() {
            @Override
            public void run() {
                if (done[0]) {
                    return;
                }
                done[0] = true;
                try {
                    m.removeUpdates(holder[0]);
                } catch (Exception ignored) {
                }
                Location fallback = lastKnown(c);
                cb.onFix(usable(fallback) ? fallback : (usable(seed) ? seed : null), true);
            }
        };

        try {
            if (m.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, listener, Looper.getMainLooper());
            }
            if (m.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                m.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 0L, 0f, listener, Looper.getMainLooper());
            }
            h.postDelayed(timeout[0], timeoutMs);
        } catch (SecurityException e) {
            h.post(new Runnable() {
                @Override
                public void run() {
                    cb.onFix(usable(seed) ? seed : null, true);
                }
            });
        }
    }

    // ------------------------------------------------------------------ live stream

    /**
     * Continuous, filtered location updates. This is what makes the distance readout and
     * the map dot move in real time instead of jumping every half minute.
     */
    public static class Tracker {

        public interface Cb {
            void onFix(Location smoothed, Location raw);
        }

        private LocationManager manager;
        private LocationListener listener;
        private LocFilter filter;
        private android.os.CancellationSignal quickCancel;
        private boolean running;

        public boolean isRunning() {
            return running;
        }

        public boolean isPrimed() {
            return filter != null && filter.isPrimed();
        }

        public Location current() {
            return filter == null ? null : filter.current();
        }

        public void start(Context ctx, boolean highAccuracy, Cb cb) {
            stop();
            Context c = ctx.getApplicationContext();
            if (!hasPermission(c)) {
                return;
            }
            LocationManager m = lm(c);
            if (m == null) {
                return;
            }
            manager = m;
            filter = new LocFilter(highAccuracy);
            final Cb callback = cb;

            listener = new LocationListener() {
                @Override
                public void onLocationChanged(Location location) {
                    Location s = filter.accept(location);
                    if (s != null) {
                        callback.onFix(s, location);
                    }
                }

                @Override
                public void onStatusChanged(String provider, int status, Bundle extras) {
                }

                @Override
                public void onProviderEnabled(String provider) {
                }

                @Override
                public void onProviderDisabled(String provider) {
                }
            };

            long minTime = highAccuracy ? 700L : 12000L;
            float minDist = highAccuracy ? 0f : 5f;
            try {
                if (m.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    m.requestLocationUpdates(LocationManager.GPS_PROVIDER, minTime, minDist,
                            listener, Looper.getMainLooper());
                }
                if (m.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    m.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, minTime, minDist,
                            listener, Looper.getMainLooper());
                }
                // Passive fixes are free: they only arrive while some other app is locating.
                m.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, minTime, minDist,
                        listener, Looper.getMainLooper());
                running = true;
            } catch (Exception e) {
                running = false;
            }

            // One-shot ask as well. requestLocationUpdates only delivers the *next* fix,
            // and a cold GPS start can take 20 s on a phone that was asleep in a pocket.
            // getCurrentLocation (API 30+) often answers from Wi-Fi/cell cache in under a
            // second, which is the difference between "opens and shows where I am" and
            // "opens, spins, and I give up and close it".
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                quickFix(m, c, listener);
            }

            // Seed immediately so the first frame is not empty. A half-hour-old fix is
            // still a far better first guess than an empty map.
            Location seed = lastKnown(c);
            if (seed != null && System.currentTimeMillis() - seed.getTime() < 30 * 60 * 1000L) {
                Location s = filter.accept(seed);
                if (s != null) {
                    callback.onFix(s, seed);
                }
            }
        }

        /** API 30+: ask for a cached/one-shot position instead of waiting for a new fix. */
        private void quickFix(LocationManager m, Context c, final LocationListener l) {
            quickCancel = new android.os.CancellationSignal();
            java.util.function.Consumer<Location> sink = new java.util.function.Consumer<Location>() {
                @Override
                public void accept(Location location) {
                    if (running && listener == l && location != null) {
                        l.onLocationChanged(location);
                    }
                }
            };
            try {
                if (m.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    m.getCurrentLocation(LocationManager.NETWORK_PROVIDER, quickCancel,
                            c.getMainExecutor(), sink);
                }
            } catch (Exception ignored) {
            }
            try {
                if (m.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    m.getCurrentLocation(LocationManager.GPS_PROVIDER, quickCancel,
                            c.getMainExecutor(), sink);
                }
            } catch (Exception ignored) {
            }
        }

        public void stop() {
            running = false;
            if (quickCancel != null) {
                try {
                    quickCancel.cancel();
                } catch (Exception ignored) {
                }
                quickCancel = null;
            }
            if (manager != null && listener != null) {
                try {
                    manager.removeUpdates(listener);
                } catch (Exception ignored) {
                }
            }
            listener = null;
        }
    }
}
