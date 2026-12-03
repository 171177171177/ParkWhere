package com.lcs.parkwhere;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

/**
 * Hand-off to whatever map app is installed, with each provider receiving coordinates in
 * ITS OWN datum. This is the part people get wrong: feeding WGS-84 into an amap:// URI
 * lands the destination a few hundred metres off.
 */
public final class Nav {

    private Nav() {
    }

    public static void openChooser(Activity a, Spot s) {
        double[] gcj = CoordUtil.wgs2gcj(s.lat, s.lng);
        double[] bd = CoordUtil.gcj2bd(gcj[0], gcj[1]);
        String name = Uri.encode(s.title());

        Uri generic = Uri.parse("geo:" + CoordUtil.fmt(gcj[0]) + "," + CoordUtil.fmt(gcj[1])
                + "?q=" + CoordUtil.fmt(gcj[0]) + "," + CoordUtil.fmt(gcj[1]) + "(" + name + ")");
        Intent main = new Intent(Intent.ACTION_VIEW, generic);
        main.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        Intent amap = new Intent(Intent.ACTION_VIEW, Uri.parse(
                "amapuri://route/plan/?dlat=" + CoordUtil.fmt(gcj[0])
                        + "&dlon=" + CoordUtil.fmt(gcj[1])
                        + "&dname=" + name + "&dev=0&t=0"));
        amap.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        Intent baidu = new Intent(Intent.ACTION_VIEW, Uri.parse(
                "baidumap://map/direction?destination=latlng:" + CoordUtil.fmt(bd[0]) + ","
                        + CoordUtil.fmt(bd[1]) + "|name:" + name
                        + "&coord_type=bd09ll&mode=driving&src=android.parkwhere"));
        baidu.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        Intent qq = new Intent(Intent.ACTION_VIEW, Uri.parse(
                "qqmap://map/routeplan?type=drive&to=" + name
                        + "&tocoord=" + CoordUtil.fmt(gcj[0]) + "," + CoordUtil.fmt(gcj[1])
                        + "&referer=parkwhere"));
        qq.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        Intent gmaps = new Intent(Intent.ACTION_VIEW, Uri.parse(
                "https://www.google.com/maps/dir/?api=1&destination="
                        + CoordUtil.fmt(s.lat) + "," + CoordUtil.fmt(s.lng)));
        gmaps.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        Intent chooser = Intent.createChooser(main, "用地图找回车");
        chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{amap, baidu, qq, gmaps});
        try {
            a.startActivity(chooser);
        } catch (Exception ignored) {
        }
    }

    /** Direct geo: open, used by the notification body and long-press shortcuts. */
    public static void openGeo(Activity a, Spot s) {
        double[] gcj = CoordUtil.wgs2gcj(s.lat, s.lng);
        Uri uri = Uri.parse("geo:" + CoordUtil.fmt(gcj[0]) + "," + CoordUtil.fmt(gcj[1])
                + "?q=" + CoordUtil.fmt(gcj[0]) + "," + CoordUtil.fmt(gcj[1]));
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception ignored) {
        }
    }
}
