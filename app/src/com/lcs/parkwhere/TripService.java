package com.lcs.parkwhere;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Records a trip in the background.
 *
 * A foreground service (type=location) is the only construction Android allows to keep
 * receiving location while the user leaves the app — and leaving the app is exactly what
 * people do the moment the ride starts.
 *
 * Reliability notes, learned the hard way:
 *  - progress is checkpointed to storage every 15 s, so a process kill loses at most a
 *    few hundred meters instead of the whole ride;
 *  - an unfinished ride is restored on the next start instead of being silently dropped;
 *  - the service returns START_NOT_STICKY: letting the system restart it in the
 *    background would mean calling startForeground() from the background, which
 *    Android 12+ forbids — that throw used to be an invisible way to lose a trip.
 */
public class TripService extends Service implements Loc.Tracker.Cb {

    public static final String ACTION_START = "com.lcs.parkwhere.TRIP_START";
    public static final String ACTION_STOP = "com.lcs.parkwhere.TRIP_STOP";

    private static final String CHANNEL = "trip_record";
    private static final int NOTIF_ID = 2001;
    private static final long NOTIF_EVERY_MS = 4000L;
    private static final long CHECKPOINT_MS = 15_000L;
    /** A ride nobody stopped after four hours is a forgotten service, not a ride. */
    private static final long MAX_TRIP_MS = 4 * 60 * 60 * 1000L;

    private static TripService instance;
    /** Result of the most recent finish, for the UI to report. */
    private static String lastResult;

    private Loc.Tracker tracker;
    private Trip trip;
    private long lastNotifAt;
    private long lastCheckpointAt;
    private final Handler ui = new Handler(Looper.getMainLooper());

    public static boolean isRunning() {
        return instance != null && instance.trip != null;
    }

    public static double currentDistance() {
        return isRunning() ? instance.trip.distance : 0;
    }

    public static long currentDuration() {
        return isRunning() ? instance.trip.durationMs() : 0;
    }

    /** Human-readable outcome of the last stop, or null. */
    public static String takeLastResult() {
        String r = lastResult;
        lastResult = null;
        return r;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        ensureChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();

        if (ACTION_STOP.equals(action)) {
            finishTrip("手动结束");
            return START_NOT_STICKY;
        }

        if (trip == null) {
            trip = new Store(this).loadActiveTrip();
            boolean resumed = trip != null;
            if (trip == null) {
                trip = Trip.create();
            }
            try {
                goForeground();
            } catch (Throwable t) {
                // Background start refused (Android 12+). Do not leave a half-started
                // service behind; tell the UI why instead of failing silently.
                CrashLog.write(this, "TripService.goForeground", t);
                lastResult = "后台记录没能启动：" + t.getClass().getSimpleName();
                trip = null;
                stopSelf();
                return START_NOT_STICKY;
            }
            tracker = new Loc.Tracker();
            tracker.start(this, true, this);
            lastCheckpointAt = System.currentTimeMillis();
            scheduleGuard();
            if (resumed) {
                lastResult = "已恢复上次未结束的行程";
            }
        }
        return START_NOT_STICKY;
    }

    /** Hard stop so a forgotten ride cannot drain the battery for a whole day. */
    private void scheduleGuard() {
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (trip == null) {
                    return;
                }
                if (trip.durationMs() > MAX_TRIP_MS) {
                    finishTrip("超过 4 小时，已自动结束");
                } else {
                    scheduleGuard();
                }
            }
        }, 60_000L);
    }

    @Override
    public void onFix(Location smoothed, Location raw) {
        if (trip == null || smoothed == null) {
            return;
        }
        trip.addPoint(smoothed.getLatitude(), smoothed.getLongitude(), System.currentTimeMillis());
        long now = System.currentTimeMillis();

        if (now - lastCheckpointAt > CHECKPOINT_MS) {
            lastCheckpointAt = now;
            new Store(this).saveActiveTrip(trip);
        }
        if (now - lastNotifAt > NOTIF_EVERY_MS) {
            lastNotifAt = now;
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                try {
                    nm.notify(NOTIF_ID, buildNotification());
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void goForeground() {
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel ch = new NotificationChannel(CHANNEL, "行程记录",
                NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("记录行程时显示的常驻通知");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private int piFlags() {
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            f |= PendingIntent.FLAG_IMMUTABLE;
        }
        return f;
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 20, open, piFlags());

        Intent stop = new Intent(this, TripService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 21, stop, piFlags());

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("正在记录行程 · " + Geo.meters(currentDistance()))
                .setContentText(Geo.elapsed(currentDuration()) + " · 骑行中，点右侧按钮可结束")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel, "结束记录", stopPi).build());
        return b.build();
    }

    private void finishTrip(String reason) {
        Store store = new Store(this);
        if (trip != null) {
            trip.end = System.currentTimeMillis();
            // Lower bar than before: a 40 m ride still proves the feature works, and
            // "the app said it saved nothing" is far more confusing than a short entry.
            if (trip.distance >= 10 && trip.durationMs() > 15_000L) {
                store.addTrip(trip);
                lastResult = "已保存 " + Geo.meters(trip.distance)
                        + " · " + Geo.elapsed(trip.durationMs());
            } else {
                lastResult = String.format(java.util.Locale.US,
                        "行程太短没有保存（%s / %s）", Geo.meters(trip.distance),
                        Geo.elapsed(trip.durationMs()));
            }
            trip = null;
        }
        store.clearActiveTrip();
        if (tracker != null) {
            tracker.stop();
            tracker = null;
        }
        ui.removeCallbacksAndMessages(null);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
        stopSelf();
        if (reason != null) {
            lastResult = (lastResult == null ? reason : lastResult + " · " + reason);
        }
    }

    @Override
    public void onDestroy() {
        if (trip != null) {
            // Killed by the system: keep whatever we have so the ride can be resumed.
            trip.end = System.currentTimeMillis();
            new Store(this).saveActiveTrip(trip);
            trip = null;
        }
        if (tracker != null) {
            tracker.stop();
            tracker = null;
        }
        instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public static void start(Context c) {
        Intent i = new Intent(c, TripService.class).setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                c.startForegroundService(i);
            } else {
                c.startService(i);
            }
        } catch (Throwable t) {
            CrashLog.write(c, "TripService.start", t);
            lastResult = "无法启动记录：" + t.getClass().getSimpleName();
        }
    }

    public static void stop(Context c) {
        Intent i = new Intent(c, TripService.class).setAction(ACTION_STOP);
        try {
            c.startService(i);
        } catch (Throwable ignored) {
        }
    }
}
