package com.lcs.parkwhere;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

/**
 * Notification surfaces. Two channels exist so the vibrate preference can change at
 * runtime — a channel's vibration pattern is immutable once created.
 */
public final class Notifier {

    public static final String CH_ALERT = "park_guard_alert";
    public static final String CH_SOFT = "park_guard_soft";
    public static final String CH_ONGOING = "park_guard_ongoing";

    private static final int ID_REMIND = 1001;
    private static final int ID_BACK = 1002;
    private static final int ID_STAY = 1003;
    private static final int ID_ONGOING = 1004;

    private Notifier() {
    }

    public static void ensureChannels(Context c) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel alert = new NotificationChannel(CH_ALERT, "离车提醒",
                NotificationManager.IMPORTANCE_HIGH);
        alert.setDescription("走远后提醒你车停在哪");
        alert.enableVibration(true);
        alert.setVibrationPattern(new long[]{0, 180, 90, 180});

        NotificationChannel soft = new NotificationChannel(CH_SOFT, "离车提醒（静音）",
                NotificationManager.IMPORTANCE_DEFAULT);
        soft.setDescription("走远后提醒你车停在哪，不震动");
        soft.enableVibration(false);

        NotificationChannel ongoing = new NotificationChannel(CH_ONGOING, "常驻停车状态",
                NotificationManager.IMPORTANCE_LOW);
        ongoing.setDescription("在通知栏常驻显示当前车位、实时计时与距离");
        ongoing.setShowBadge(false);
        ongoing.enableVibration(false);

        nm.createNotificationChannel(alert);
        nm.createNotificationChannel(soft);
        nm.createNotificationChannel(ongoing);
    }

    private static String channel(boolean vibrate) {
        return vibrate ? CH_ALERT : CH_SOFT;
    }

    private static int flags() {
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            f |= PendingIntent.FLAG_IMMUTABLE;
        }
        return f;
    }

    private static PendingIntent openApp(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, 10, i, flags());
    }

    private static PendingIntent navigateTo(Context c, Spot s, int base) {
        double[] gcj = CoordUtil.wgs2gcj(s.lat, s.lng);
        Uri uri = Uri.parse("geo:" + CoordUtil.fmt(gcj[0]) + "," + CoordUtil.fmt(gcj[1])
                + "?q=" + CoordUtil.fmt(gcj[0]) + "," + CoordUtil.fmt(gcj[1])
                + "(" + Uri.encode(s.title()) + ")");
        Intent i = new Intent(Intent.ACTION_VIEW, uri);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(c, base, i, flags());
    }

    /** Broadcast that clears the guard — the watch-style "I found it" button. */
    private static PendingIntent foundIt(Context c) {
        Intent i = new Intent(c, ParkCheckReceiver.class);
        i.setAction(ParkCheckReceiver.ACTION_FOUND);
        return PendingIntent.getBroadcast(c, 12, i, flags());
    }

    /** "You left the car — it is 480 m behind you." */
    public static void remind(Context c, Spot s, double distance, long parkedMs, boolean vibrate) {
        ensureChannels(c);
        Notification.Builder b = builder(c, vibrate);
        b.setContentTitle("车停在「" + s.title() + "」")
                .setContentText("你已走开 " + Geo.meters(distance) + " · 已停 "
                        + Geo.elapsed(parkedMs))
                .setStyle(new Notification.BigTextStyle().bigText(
                        "车停在「" + s.title() + "」\n你已走开 " + Geo.meters(distance)
                                + "，已停放 " + Geo.elapsed(parkedMs)
                                + "\n点通知打开地图，或直接点下面两个按钮"))
                .setSmallIcon(R.drawable.ic_notify)
                .setContentIntent(openApp(c))
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_directions, "导航过去",
                        navigateTo(c, s, 11)).build())
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.checkbox_on_background, "我找到了",
                        foundIt(c)).build());
        notify(c, ID_REMIND, b);
    }

    /** Soft ping when the phone is back within a few dozen meters of the car. */
    public static void returned(Context c, Spot s, boolean vibrate) {
        ensureChannels(c);
        Notification.Builder b = builder(c, vibrate);
        b.setContentTitle("已回到车旁")
                .setContentText("车就在「" + s.title() + "」附近，守护继续待命")
                .setSmallIcon(R.drawable.ic_notify)
                .setContentIntent(openApp(c))
                .setAutoCancel(true);
        notify(c, ID_BACK, b);
    }

    /** Metered parking / time-limited bay: nudge after the configured stay. */
    public static void stayTooLong(Context c, Spot s, long parkedMs, boolean vibrate) {
        ensureChannels(c);
        Notification.Builder b = builder(c, vibrate);
        b.setContentTitle("车已经停了 " + Geo.elapsed(parkedMs))
                .setContentText("「" + s.title() + "」—— 注意停车时限或计费")
                .setSmallIcon(R.drawable.ic_notify)
                .setContentIntent(openApp(c))
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_directions, "看看在哪",
                        navigateTo(c, s, 13)).build());
        notify(c, ID_STAY, b);
    }

    /**
     * Silent persistent parking status notification with native live chronometer and
     * reflection-based Android 16 Live Updates promotion (ignored safely on older APIs).
     */
    public static void updateOngoing(Context c, Spot s, double distanceMeters) {
        if (s == null || !new Settings(c).persistentNotif()) {
            cancelOngoing(c);
            return;
        }
        ensureChannels(c);
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(c, CH_ONGOING)
                : new Notification.Builder(c);
        String distText = distanceMeters >= 0 ? Geo.meters(distanceMeters) : "已记录";
        b.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("车停在「" + s.title() + "」")
                .setContentText(distanceMeters >= 0
                        ? "直线距离 " + distText + " · 点按钮直接导航或结束"
                        : "守护中 · 点通知查看地图与罗盘")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setWhen(s.time)
                .setUsesChronometer(true)
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .setContentIntent(openApp(c))
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_directions, "导航过去",
                        navigateTo(c, s, 14)).build())
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.checkbox_on_background, "我找到了",
                        foundIt(c)).build());

        // Android 16 (API 36) Live Updates status-bar pill promotion via safe reflection.
        try {
            Notification.Builder.class
                    .getMethod("setRequestPromotedOngoing", boolean.class)
                    .invoke(b, Boolean.TRUE);
            Notification.Builder.class
                    .getMethod("setShortCriticalText", String.class)
                    .invoke(b, distanceMeters >= 0 ? distText : "泊位");
        } catch (Throwable ignored) {
        }

        notify(c, ID_ONGOING, b);
    }

    public static void cancelOngoing(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(ID_ONGOING);
        }
    }

    public static void cancelAll(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(ID_REMIND);
            nm.cancel(ID_BACK);
            nm.cancel(ID_STAY);
            nm.cancel(ID_ONGOING);
        }
    }

    private static Notification.Builder builder(Context c, boolean vibrate) {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(c, channel(vibrate));
        } else {
            b = new Notification.Builder(c);
            if (vibrate) {
                b.setDefaults(Notification.DEFAULT_VIBRATE);
            }
        }
        return b;
    }

    private static void notify(Context c, int id, Notification.Builder b) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(id, b.build());
        }
    }
}
