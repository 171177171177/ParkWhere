package com.lcs.parkwhere;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.os.Build;

/**
 * The "don't forget where you left it" machinery — a geofence built on a chained
 * AlarmManager broadcast.
 *
 * Chosen over a foreground service because it needs no FGS type declaration, survives
 * Doze via setAndAllowWhileIdle(), and cannot be killed into a zombie state mid-walk.
 * Each wake-up evaluates the fence events (leave / return) plus the optional
 * "parked too long" nudge, then re-arms itself with an interval that depends on state:
 * tight while you are still nearby, relaxed once you are clearly away.
 */
public class ParkCheckReceiver extends BroadcastReceiver {

    public static final String ACTION_CHECK = "com.lcs.parkwhere.CHECK";
    public static final String ACTION_FOUND = "com.lcs.parkwhere.FOUND";

    /**
     * Wake-up cadence. Deliberately slow: every alarm drags the CPU out of Doze, and the
     * guard only needs to notice "walked away" within a couple of minutes. Halving the
     * wake-ups costs nothing in behaviour and is the biggest lever on background drain.
     */
    private static final long INTERVAL_NEAR_MS = 120 * 1000L;
    private static final long INTERVAL_AWAY_MS = 180 * 1000L;
    private static final long GRACE_MS = 3 * 60 * 1000L;

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, ParkCheckReceiver.class);
        i.setAction(ACTION_CHECK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(c, 4321, i, flags);
    }

    public static void arm(Context c) {
        arm(c, INTERVAL_NEAR_MS);
    }

    public static void arm(Context c, long delayMs) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        long at = System.currentTimeMillis() + Math.max(30_000L, delayMs);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c));
            } else {
                am.set(AlarmManager.RTC_WAKEUP, at, pending(c));
            }
        } catch (Exception ignored) {
        }
    }

    public static void disarm(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        try {
            am.cancel(pending(c));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        Context c = context.getApplicationContext();
        Store store = new Store(c);
        Settings settings = new Settings(c);

        // "我找到了": user dismisses the guard straight from the notification.
        if (intent != null && ACTION_FOUND.equals(intent.getAction())) {
            Spot s = store.active();
            if (s != null) {
                s.guard = false;
                s.remindAt = 0L;
                store.update(s);
            }
            store.setLastNotify(0L);
            disarm(c);
            RemindReceiver.cancel(c);
            Notifier.cancelAll(c);
            return;
        }

        Spot spot = store.active();
        if (spot == null || !spot.guard) {
            disarm(c);
            return;
        }

        long now = System.currentTimeMillis();
        long parked = now - spot.time;

        // Outside the allowed window: stay armed but do nothing, so the window opening
        // later still gets picked up.
        if (!settings.inGuardWindow(now)) {
            arm(c, INTERVAL_AWAY_MS);
            return;
        }

        // Parked-too-long nudge fires even without a position fix.
        int stayHours = settings.stayAlertHours();
        if (stayHours > 0 && parked > stayHours * 3600_000L
                && !spot.id.equals(store.stayNotifiedId())) {
            Notifier.stayTooLong(c, spot, parked, settings.vibrate());
            store.setStayNotified(spot.id);
        }

        Location me = Loc.lastKnown(c);
        if (me == null) {
            arm(c, INTERVAL_NEAR_MS);
            return;
        }

        double d = Geo.distance(me.getLatitude(), me.getLongitude(), spot.lat, spot.lng);
        if (settings.persistentNotif()) {
            Notifier.updateOngoing(c, spot, d);
        }
        int alarm = settings.alarmDistance();
        int back = settings.returnDistance();
        long repeatMs = settings.repeatMinutes() * 60_000L;

        boolean away = false;
        if (parked > GRACE_MS && d > alarm) {
            away = true;
            long last = store.lastNotify();
            if (last == 0 || now - last > repeatMs) {
                Notifier.remind(c, spot, d, parked, settings.vibrate());
                store.setLastNotify(now);
            }
        } else if (d < back && store.lastNotify() > 0) {
            Notifier.returned(c, spot, settings.vibrate());
            store.setLastNotify(0L);
        }

        arm(c, away ? INTERVAL_AWAY_MS : INTERVAL_NEAR_MS);
    }
}
