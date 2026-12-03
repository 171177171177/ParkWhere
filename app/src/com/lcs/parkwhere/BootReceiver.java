package com.lcs.parkwhere;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Re-arms the guard, parking timer, and optional ongoing notification after a reboot. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Context c = context.getApplicationContext();
        Store store = new Store(c);
        Spot s = store.active();
        if (s == null) {
            return;
        }
        if (s.guard) {
            ParkCheckReceiver.arm(c);
            if (new Settings(c).persistentNotif()) {
                Notifier.updateOngoing(c, s, -1);
            }
        }
        if (s.remindAt > System.currentTimeMillis()) {
            RemindReceiver.schedule(c, s);
        }
    }
}
