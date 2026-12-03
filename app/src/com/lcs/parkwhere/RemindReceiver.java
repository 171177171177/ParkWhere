package com.lcs.parkwhere;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Parking-meter style countdown: "you have been parked for two hours".
 *
 * Deliberately separate from ParkCheckReceiver — that one is a repeating guard, this
 * one is a single alarm that never re-arms. Exact alarms need a special permission on
 * Android 12+, so a failure here silently degrades to an inexact (but still
 * Doze-surviving) alarm; a few minutes of slack does not matter for parking fees.
 */
public class RemindReceiver extends BroadcastReceiver {

    private static final int REQ = 5000;
    public static final String ACTION = "com.lcs.parkwhere.TIMER";

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, RemindReceiver.class);
        i.setAction(ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(c, REQ, i, flags);
    }

    public static void schedule(Context c, Spot s) {
        if (s == null || s.remindAt <= System.currentTimeMillis()) {
            return;
        }
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.remindAt, pending(c));
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, s.remindAt, pending(c));
            }
        } catch (Exception exactDenied) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.remindAt, pending(c));
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, s.remindAt, pending(c));
                }
            } catch (Exception ignored) {
            }
        }
    }

    public static void cancel(Context c) {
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
        Spot s = store.active();
        if (s == null) {
            return;
        }
        long parked = System.currentTimeMillis() - s.time;
        Notifier.stayTooLong(c, s, parked, new Settings(c).vibrate());
        s.remindAt = 0L;
        store.update(s);
    }
}
