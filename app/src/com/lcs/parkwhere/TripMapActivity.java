package com.lcs.parkwhere;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/**
 * Full-screen map of one saved trip.
 *
 * The polyline is converted from the stored WGS-84 track to the basemap datum (GCJ-02)
 * before it crosses the bridge — feeding raw GPS coordinates to an Amap tile would draw
 * the whole ride a few hundred meters off to the side, which is exactly the bug the rest
 * of the app spends effort avoiding.
 */
public class TripMapActivity extends Activity {

    public static final String EXTRA_TRIP_ID = "trip_id";

    /** Points handed to the map; beyond this the polyline is thinned uniformly. */
    private static final int MAX_POINTS = 1200;

    private WebView map;
    private boolean mapReady;
    private Trip trip;
    private Settings settings;
    private boolean appliedDark;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedDark = ThemeUtil.apply(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_trip_map);
        settings = new Settings(this);

        String id = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_TRIP_ID);
        for (Trip t : new Store(this).trips()) {
            if (t.id.equals(id)) {
                trip = t;
                break;
            }
        }
        if (trip == null) {
            finish();
            return;
        }

        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        findViewById(R.id.btn_fit).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // After zooming in, get the whole ride back in frame.
                pushTrip();
            }
        });

        findViewById(R.id.btn_share).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareTrip();
            }
        });

        TextView when = (TextView) findViewById(R.id.tv_when);
        TextView distance = (TextView) findViewById(R.id.tv_distance);
        TextView meta = (TextView) findViewById(R.id.tv_meta);

        when.setText(android.text.format.DateFormat.format("MM-dd HH:mm", trip.start)
                + " — " + android.text.format.DateFormat.format("HH:mm", trip.end));
        distance.setText(Geo.meters(trip.distance));
        // Showing the sampling interval makes the track's fidelity legible: 1 s between
        // points is a fine polyline, 15 s is a coarse one, and that is a GPS fact, not a
        // drawing bug.
        long gapSec = trip.points.isEmpty() ? 0
                : Math.max(1, Math.round(trip.durationMs() / 1000.0 / trip.points.size()));
        if (trip.points.isEmpty()) {
            meta.setText("这段行程没有记录到轨迹点——开始记录后可能一直没有拿到定位");
        } else {
            meta.setText(String.format(Locale.US, "用时 %s · 均速 %.1f km/h · %d 个轨迹点（约 %d 秒一个）",
                    Geo.elapsed(trip.durationMs()), trip.avgSpeedKmh(), trip.points.size(), gapSec));
        }

        map = (WebView) findViewById(R.id.map);
        WebSettings ws = map.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);
        ws.setLoadWithOverviewMode(false);
        ws.setUseWideViewPort(false);
        map.setBackgroundColor(ThemeUtil.attrColor(this, R.attr.pwBgRoot));
        map.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        map.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                mapReady = true;
                js("PW.setTheme('" + (appliedDark ? "dark" : "light") + "')");
                js("PW.setSource('" + settings.mapSource() + "')");
                pushTrip();
            }
        });
        map.loadUrl("file:///android_asset/map.html");
    }

    private void pushTrip() {
        if (!mapReady || trip == null) {
            return;
        }
        List<double[]> pts = trip.points;
        if (pts.isEmpty()) {
            return;
        }
        int step = pts.size() > MAX_POINTS ? (int) Math.ceil(pts.size() / (double) MAX_POINTS) : 1;

        boolean useGcj = "amap".equals(settings.mapSource());
        StringBuilder sb = new StringBuilder(pts.size() * 18);
        sb.append('[');
        boolean first = true;
        for (int i = 0; i < pts.size(); i += step) {
            double[] p = pts.get(i);
            double[] c = useGcj ? CoordUtil.wgs2gcj(p[0], p[1]) : p;
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('[').append(CoordUtil.fmt(c[0])).append(',').append(CoordUtil.fmt(c[1])).append(']');
        }
        // the last point matters: it is where the ride ended
        double[] lastP = pts.get(pts.size() - 1);
        if ((pts.size() - 1) % step != 0) {
            double[] c = useGcj ? CoordUtil.wgs2gcj(lastP[0], lastP[1]) : lastP;
            sb.append(",[").append(CoordUtil.fmt(c[0])).append(',').append(CoordUtil.fmt(c[1])).append(']');
        }
        sb.append(']');

        js("PW.showTrip(" + sb + ", true)");
    }

    @Override
    protected void onDestroy() {
        if (map != null) {
            try {
                map.loadUrl("about:blank");
                map.destroy();
            } catch (Exception ignored) {
            }
            map = null;
        }
        super.onDestroy();
    }

    /** 分享这段行程：统计 + 起终点坐标，交给系统分享面板。 */
    private void shareTrip() {
        if (trip == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("我的骑行 · ")
                .append(android.text.format.DateFormat.format("MM-dd HH:mm", trip.start))
                .append(" — ")
                .append(android.text.format.DateFormat.format("HH:mm", trip.end))
                .append("\n");
        sb.append(String.format(Locale.US, "距离 %s · 用时 %s · 均速 %.1f km/h\n",
                Geo.meters(trip.distance), Geo.elapsed(trip.durationMs()), trip.avgSpeedKmh()));
        if (!trip.points.isEmpty()) {
            double[] a = trip.points.get(0);
            double[] b = trip.points.get(trip.points.size() - 1);
            sb.append(String.format(Locale.US, "起点 %.6f, %.6f\n", a[0], a[1]));
            sb.append(String.format(Locale.US, "终点 %.6f, %.6f\n", b[0], b[1]));
        }
        sb.append("—— 泊位 ParkWhere");
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, sb.toString());
        startActivity(Intent.createChooser(i, "分享行程"));
    }

    private void js(String code) {
        try {
            if (Build.VERSION.SDK_INT >= 19) {
                map.evaluateJavascript(code, null);
            } else {
                map.loadUrl("javascript:" + code);
            }
        } catch (Exception ignored) {
        }
    }
}
