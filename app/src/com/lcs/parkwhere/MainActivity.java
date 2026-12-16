package com.lcs.parkwhere;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.text.TextUtils;
import android.transition.AutoTransition;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Single screen: the map is the stage, the bottom card answers "where did I leave it",
 * and tapping the compass opens an AirTag-style full-screen directional finder.
 */
public class MainActivity extends Activity {

    private static final int REQ_FG = 1001;
    private static final int REQ_BG = 1002;
    private static final int REQ_PHOTO = 2001;
    private static final long SAMPLE_MS = 1800L;

    private ViewGroup rootContainer;
    private ViewGroup bottomPanel;
    private MotionTrigger motionTrigger;
    private WebView map;
    private TextView tvNote;
    private TextView tvDistance;
    private TextView tvDistanceSub;
    private TextView tvElapsed;
    private TextView tvCoord;
    private TextView tvChip;
    private TextView tvSubtitle;
    private ImageView ivNoteToggle;
    private TextView tvSummary;
    private View cardBody;
    private View btnPark;
    private ImageView ivPark;
    private TextView tvPark;
    private View btnNav;
    private ImageView ivNav;
    private TextView tvNav;
    private View btnHistory;
    private View btnGuard;
    private ImageView ivGuard;
    private TextView tvGuard;
    private View btnPhoto;
    private TextView tvPhoto;
    private View btnTimer;
    private TextView tvTimer;
    private View btnShare;
    private View btnUpdate;
    private View cardInfo;
    private View btnSettings;
    private View compassWrap;
    private CompassView compass;
    private Heading headingSensor;

    // AirTag-style full-screen compass finder overlay
    private View finderOverlay;
    private TextView finderTitle;
    private CompassView finderCompass;
    private TextView finderDistance;
    private TextView finderGuidance;
    private TextView finderSub;
    private ImageView finderPhoto;

    private Store store;
    private Settings settings;
    private boolean appliedDark;

    private Spot active;
    private Loc.Tracker tracker;
    private Location me;

    private boolean mapReady;
    private boolean sampling;
    private Sample sample;

    private double lastPushLat = 999;
    private double lastPushLng = 999;
    private boolean appliedHighAccuracy;
    private String appliedMapSource;
    private boolean appliedTrack;
    private float lastMapHeading = Float.NaN;
    private long lastHeadingPushAt;
    private long lastOngoingPushAt;
    private double lastDistance = -1;
    private boolean focusedOnce;
    private boolean pendingPark, pendingFind;
    private boolean cardCollapsed;
    private boolean collapsedByMapGesture;
    private String lastPaintedSpotId;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable autoExpandCard = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (collapsedByMapGesture && cardCollapsed) {
                collapsedByMapGesture = false;
                setCardCollapsed(false, true);
            }
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            render();
            ui.postDelayed(this, 1000L);
        }
    };

    /** Background refinement after an instant save; never makes the pin jump. */
    private final Runnable refineSample = new Runnable() {
        @Override
        public void run() {
            sampling = false;
            double[] p = sample == null ? null : sample.result();
            sample = null;
            if (p == null || active == null || isFinishing() || isDestroyed()) {
                return;
            }
            double moved = Geo.distance(p[0], p[1], active.lat, active.lng);
            float newAcc = (float) p[2];
            if (moved < 25 && active.accuracy > 0 && newAcc < active.accuracy) {
                active.lat = p[0];
                active.lng = p[1];
                active.accuracy = newAcc;
                store.update(active);
                render();
                pushCar(false);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedDark = ThemeUtil.apply(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        store = new Store(this);
        settings = new Settings(this);
        Notifier.ensureChannels(this);
        CrashLog.install(this);

        rootContainer = (ViewGroup) findViewById(R.id.root_container);
        bottomPanel = (ViewGroup) findViewById(R.id.bottom_panel);
        map = (WebView) findViewById(R.id.map);
        tvNote = (TextView) findViewById(R.id.tv_note);
        tvDistance = (TextView) findViewById(R.id.tv_distance);
        tvDistanceSub = (TextView) findViewById(R.id.tv_distance_sub);
        tvElapsed = (TextView) findViewById(R.id.tv_elapsed);
        tvCoord = (TextView) findViewById(R.id.tv_coord);
        tvChip = (TextView) findViewById(R.id.tv_chip);
        tvSubtitle = (TextView) findViewById(R.id.tv_subtitle);
        btnPark = findViewById(R.id.btn_park);
        ivPark = (ImageView) findViewById(R.id.iv_park);
        tvPark = (TextView) findViewById(R.id.tv_park);
        btnNav = findViewById(R.id.btn_nav);
        ivNav = (ImageView) findViewById(R.id.iv_nav);
        tvNav = (TextView) findViewById(R.id.tv_nav);
        btnHistory = findViewById(R.id.btn_history);
        btnGuard = findViewById(R.id.btn_guard);
        ivGuard = (ImageView) findViewById(R.id.iv_guard);
        tvGuard = (TextView) findViewById(R.id.tv_guard);
        btnSettings = findViewById(R.id.btn_settings);
        cardInfo = findViewById(R.id.card_info);
        compassWrap = findViewById(R.id.compass_wrap);
        compass = (CompassView) findViewById(R.id.compass);
        btnPhoto = findViewById(R.id.btn_photo);
        tvPhoto = (TextView) findViewById(R.id.tv_photo);
        btnTimer = findViewById(R.id.btn_timer);
        tvTimer = (TextView) findViewById(R.id.tv_timer);
        btnShare = findViewById(R.id.btn_share);
        btnUpdate = findViewById(R.id.btn_update);
        ivNoteToggle = (ImageView) findViewById(R.id.iv_note_toggle);
        tvSummary = (TextView) findViewById(R.id.tv_summary);
        cardBody = findViewById(R.id.card_body);

        finderOverlay = findViewById(R.id.finder_overlay);
        finderTitle = (TextView) findViewById(R.id.finder_title);
        finderCompass = (CompassView) findViewById(R.id.finder_compass);
        finderDistance = (TextView) findViewById(R.id.finder_distance);
        finderGuidance = (TextView) findViewById(R.id.finder_guidance);
        finderSub = (TextView) findViewById(R.id.finder_sub);
        finderPhoto = (ImageView) findViewById(R.id.finder_photo);

        compass.setDarkTheme(appliedDark);
        finderCompass.setDarkTheme(appliedDark);
        CompassView.OnAlignedListener alignedCb = new CompassView.OnAlignedListener() {
            @Override
            public void onAlignedChanged(boolean aligned) {
                if (aligned && active != null && finderOverlay.getVisibility() == View.VISIBLE) {
                    finderCompass.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
            }
        };
        compass.setOnAlignedListener(alignedCb);
        finderCompass.setOnAlignedListener(alignedCb);

        active = store.active();
        lastPaintedSpotId = active == null ? null : active.id;
        cardCollapsed = active != null && settings.cardCollapsed();
        applyNoteLines(false);

        View.OnClickListener toggleCard = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (active == null) {
                    return;
                }
                collapsedByMapGesture = false;
                ui.removeCallbacks(autoExpandCard);
                setCardCollapsed(!cardCollapsed, true);
            }
        };
        findViewById(R.id.note_row).setOnClickListener(toggleCard);
        findViewById(R.id.card_handle).setOnClickListener(toggleCard);

        headingSensor = new Heading(this);
        if (!headingSensor.available()) {
            compass.setAlpha(0.45f);
        }

        setupMap();
        wireButtons();

        if (active != null && active.guard) {
            ParkCheckReceiver.arm(this);
            if (settings.persistentNotif()) {
                Notifier.updateOngoing(this, active, -1);
            }
        }
        ensurePermissions();
        showLastCrashIfAny();
        readShortcut(getIntent());
        handleNfcIntent(getIntent());
    }

    // ---------------------------------------------------------------- launcher shortcuts

    private void readShortcut(Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String a = intent.getAction();
        if ("com.lcs.parkwhere.PARK_NOW".equals(a)) {
            pendingPark = true;
        } else if ("com.lcs.parkwhere.FIND_CAR".equals(a)) {
            pendingFind = true;
        }
    }

    private void runPendingShortcut() {
        if (pendingFind) {
            pendingFind = false;
            if (active != null) {
                Nav.openChooser(this, active);
            } else {
                toast("还没有车位记录，先点「停车在此」");
            }
        }
        if (pendingPark && me != null) {
            pendingPark = false;
            recordHere();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readShortcut(intent);
        runPendingShortcut();
        handleNfcIntent(intent);
    }

    private void showLastCrashIfAny() {
        final String text = CrashLog.take(this);
        if (text == null) {
            return;
        }
        TextView body = new TextView(this);
        body.setText(text.length() > 6000 ? text.substring(0, 6000) : text);
        body.setTextSize(10);
        body.setTextColor(ThemeUtil.attrColor(this, R.attr.pwTextSecondary));
        body.setPadding(dp(16), dp(8), dp(16), dp(4));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(body);
        new AlertDialog.Builder(this)
                .setTitle("上次崩溃记录")
                .setMessage("把这堆文字发给开发者，就能定位到底哪一步出了问题")
                .setView(sv)
                .setPositiveButton("复制", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("crash", text));
                            toast("已复制崩溃记录");
                        }
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    // ---------------------------------------------------------------- map

    private void setupMap() {
        WebSettings ws = map.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);
        ws.setLoadWithOverviewMode(false);
        ws.setUseWideViewPort(false);
        map.setBackgroundColor(ThemeUtil.attrColor(this, R.attr.pwBgRoot));
        map.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        map.addJavascriptInterface(new MapBridge(), "PWAndroid");
        map.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (isFinishing() || isDestroyed() || map == null) {
                    return;
                }
                mapReady = true;
                js("PW.setTheme('" + (appliedDark ? "dark" : "light") + "')");
                applyMapPreferences();
                pushCar(true);
                pushMe(true);
                pushTrack();
                pushHeading(true);
            }
        });
        map.loadUrl("file:///android_asset/map.html");
    }

    private void applyMapPreferences() {
        if (!mapReady) {
            return;
        }
        String src = settings.mapSource();
        if (!src.equals(appliedMapSource)) {
            appliedMapSource = src;
            js("PW.setSource('" + src + "')");
        }
        if (appliedTrack != settings.showTrack()) {
            appliedTrack = settings.showTrack();
            js("PW.setTrack(" + appliedTrack + ")");
        }
    }

    private void pushCar(boolean refocus) {
        if (!mapReady) {
            return;
        }
        if (active == null) {
            js("PW.clearCar()");
            if (refocus) {
                js("PW.focusMe(" + settings.mapZoom() + ")");
            }
            return;
        }
        double[] g = CoordUtil.wgs2gcj(active.lat, active.lng);
        // 地图上 P 点上方显示经纬度：车位名可能是旧标签，坐标永远是当前位置的真实值
        String pinLabel = CoordUtil.fmt(active.lat) + "," + CoordUtil.fmt(active.lng);
        js(String.format(Locale.US, "PW.setCar(%s,%s,%s,%s,%s)",
                CoordUtil.fmt(g[0]), CoordUtil.fmt(g[1]),
                CoordUtil.fmt(active.lat), CoordUtil.fmt(active.lng), jsStr(pinLabel)));
        if (refocus) {
            js("PW.focusCar(" + settings.mapZoom() + ")");
        }
    }

    private void pushMe(boolean force) {
        if (!mapReady || me == null) {
            return;
        }
        double dLat = Math.abs(me.getLatitude() - lastPushLat);
        double dLng = Math.abs(me.getLongitude() - lastPushLng);
        if (!force && dLat < 0.00002 && dLng < 0.00002) {
            return;
        }
        lastPushLat = me.getLatitude();
        lastPushLng = me.getLongitude();
        double[] g = CoordUtil.wgs2gcj(me.getLatitude(), me.getLongitude());
        js(String.format(Locale.US, "PW.setMe(%s,%s,%s,%s,%s)",
                CoordUtil.fmt(g[0]), CoordUtil.fmt(g[1]),
                CoordUtil.fmt(me.getLatitude()), CoordUtil.fmt(me.getLongitude()),
                String.valueOf(me.getAccuracy())));
    }

    private void pushTrack() {
        if (!mapReady) {
            return;
        }
        js("PW.setTrack(" + settings.showTrack() + ")");
    }

    private void pushHeading(boolean force) {
        if (!mapReady || Float.isNaN(lastMapHeading)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && now - lastHeadingPushAt < 220L) {
            return;
        }
        lastHeadingPushAt = now;
        js(String.format(Locale.US, "PW.setHeading(%.1f)", lastMapHeading));
    }

    private void startCompass() {
        if (headingSensor == null) {
            return;
        }
        headingSensor.start(new Heading.Listener() {
            @Override
            public void onHeading(float degrees) {
                lastMapHeading = degrees;
                compass.setHeading(degrees);
                finderCompass.setHeading(degrees);
                pushHeading(false);
                updateDirectionTexts();
            }
        });
    }

    private void stopCompass() {
        if (headingSensor != null) {
            headingSensor.stop();
        }
    }

    private static String jsStr(String s) {
        if (s == null) {
            return "''";
        }
        String esc = s.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", " ")
                .replace("\n", " ")
                .replace("\u2028", " ")
                .replace("\u2029", " ");
        return "'" + esc + "'";
    }

    private void js(String code) {
        if (map == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 19) {
                map.evaluateJavascript(code, null);
            } else {
                map.loadUrl("javascript:" + code);
            }
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- buttons & finder

    private boolean isNavPrimaryMode() {
        return active != null && active.guard && !(lastDistance >= 0 && lastDistance < 40);
    }

    private boolean isFoundPrimaryMode() {
        return active != null && active.guard && lastDistance >= 0 && lastDistance < 40;
    }

    private void wireButtons() {
        btnPark.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isFoundPrimaryMode()) {
                    foundIt();
                } else if (isNavPrimaryMode()) {
                    Nav.openChooser(MainActivity.this, active);
                } else {
                    recordHere();
                }
            }
        });
        btnNav.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isNavPrimaryMode()) {
                    recordHere();
                } else {
                    if (active == null) {
                        toast("还没有停车记录");
                        return;
                    }
                    Nav.openChooser(MainActivity.this, active);
                }
            }
        });
        btnHistory.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, TripsActivity.class));
            }
        });
        btnGuard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleGuard();
            }
        });
        btnSettings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        cardInfo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (cardCollapsed) {
                    setCardCollapsed(false, true);
                } else {
                    spotActions();
                }
            }
        });
        compassWrap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openFinderOverlay();
            }
        });
        btnPhoto.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                photoAction();
            }
        });
        btnTimer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickTimer();
            }
        });
        btnShare.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareSpot();
            }
        });
        btnUpdate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                updateToHere();
            }
        });

        findViewById(R.id.btn_finder_close).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeFinderOverlay();
            }
        });
        findViewById(R.id.btn_finder_nav).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (active != null) {
                    Nav.openChooser(MainActivity.this, active);
                }
            }
        });
        findViewById(R.id.btn_finder_found).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeFinderOverlay();
                foundIt();
            }
        });
        finderPhoto.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                photoAction();
            }
        });
    }

    private void openFinderOverlay() {
        if (active == null) {
            toast("先记录一个车位，才能开启罗盘找车");
            return;
        }
        finderTitle.setText(active.title());
        File pf = PhotoProvider.photoFile(this, active.id);
        if (active.photo && pf.exists() && pf.length() > 0) {
            Bitmap bmp = decodeScaled(pf, 360);
            if (bmp != null) {
                finderPhoto.setImageBitmap(bmp);
                finderPhoto.setVisibility(View.VISIBLE);
            } else {
                finderPhoto.setVisibility(View.GONE);
            }
        } else {
            finderPhoto.setVisibility(View.GONE);
        }
        TransitionManager.beginDelayedTransition(rootContainer, new Fade().setDuration(200));
        finderOverlay.setVisibility(View.VISIBLE);
        render();
    }

    private void closeFinderOverlay() {
        if (finderOverlay.getVisibility() != View.VISIBLE) {
            return;
        }
        TransitionManager.beginDelayedTransition(rootContainer, new Fade().setDuration(180));
        finderOverlay.setVisibility(View.GONE);
    }

    private void updateToHere() {
        if (active == null) {
            toast("还没有停车记录");
            return;
        }
        if (me == null) {
            toast("还没拿到定位，走到空一点的地方再点一次");
            return;
        }
        double moved = Geo.distance(me.getLatitude(), me.getLongitude(), active.lat, active.lng);
        if (moved < 3) {
            toast("位置已经很准了（偏差 " + Geo.meters(moved) + "）");
            return;
        }
        active.lat = me.getLatitude();
        active.lng = me.getLongitude();
        active.accuracy = me.getAccuracy();
        active.time = System.currentTimeMillis();
        active.guard = true;
        store.update(active);
        store.setLastNotify(0L);
        store.setStayNotified("");
        ParkCheckReceiver.arm(this);
        if (settings.persistentNotif()) {
            Notifier.updateOngoing(this, active, 0);
        }
        render();
        pushCar(true);
        toast("车位已更新到当前位置（修正了 " + Geo.meters(moved) + "）");
    }

    // ---------------------------------------------------------------- permissions

    private void ensurePermissions() {
        if (Build.VERSION.SDK_INT < 23) {
            return;
        }
        List<String> need = new ArrayList<>();
        if (!Loc.hasPermission(this)) {
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
            need.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!need.isEmpty()) {
            requestPermissions(need.toArray(new String[0]), REQ_FG);
        }
    }

    private void askBackgroundLocation() {
        if (Build.VERSION.SDK_INT < 29 || isFinishing() || isDestroyed()) {
            return;
        }
        if (!Loc.hasPermission(this) || Loc.hasBackgroundPermission(this)) {
            return;
        }
        try {
            requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_BG);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_FG) {
            if (Loc.hasPermission(this)) {
                startTracker();
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        askBackgroundLocation();
                    }
                }, 600L);
            } else {
                toast("没有定位权限就只能在地图上长按手动标记");
            }
        } else if (requestCode == REQ_BG) {
            render();
        }
    }

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onResume() {
        super.onResume();
        if (appliedDark != ThemeUtil.isDark(this)) {
            recreate();
            return;
        }
        active = store.active();
        if (active != null && active.guard) {
            ParkCheckReceiver.arm(this);
            if (settings.persistentNotif()) {
                Notifier.updateOngoing(this, active, lastDistance);
            }
        } else if (!settings.persistentNotif()) {
            Notifier.cancelOngoing(this);
        }
        startTracker();
        startCompass();
        startMotionWatch();
        applyMapPreferences();
        ui.removeCallbacks(tick);
        ui.post(tick);
        pushCar(true);
        pushMe(true);
        pushTrack();
        pushHeading(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tick);
        stopTracker();
        stopCompass();
        stopMotionWatch();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (map != null) {
            try {
                map.removeJavascriptInterface("PWAndroid");
                map.loadUrl("about:blank");
                map.destroy();
            } catch (Exception ignored) {
            }
            map = null;
        }
        super.onDestroy();
    }

    private void startTracker() {
        boolean high = settings.highAccuracy();
        if (tracker != null && tracker.isRunning() && appliedHighAccuracy == high) {
            return;
        }
        stopTracker();
        appliedHighAccuracy = high;
        tracker = new Loc.Tracker();
        tracker.start(this, high, new Loc.Tracker.Cb() {
            @Override
            public void onFix(Location smoothed, Location raw) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                me = smoothed;
                if (sampling && sample != null && raw != null) {
                    sample.add(raw);
                }
                pushMe(false);
                if (!focusedOnce && active == null && smoothed != null) {
                    focusedOnce = true;
                    js("PW.focusMe(" + settings.mapZoom() + ")");
                }
                render();
                runPendingShortcut();
            }
        });
    }

    private void stopTracker() {
        if (tracker != null) {
            tracker.stop();
            tracker = null;
        }
    }

    // ---------------------------------------------------------------- rendering

    private void render() {
        if (me == null) {
            tvChip.setText("定位中…");
        } else {
            int a = Math.round(me.getAccuracy());
            tvChip.setText(a <= 50 ? "± " + a + " m" : "弱 ± " + a + " m");
        }

        if (TripService.isRunning()) {
            tvSubtitle.setText(String.format(Locale.US, "正在记录行程 · %s · %s",
                    Geo.meters(TripService.currentDistance()),
                    Geo.elapsed(TripService.currentDuration())));
        } else if (active == null) {
            tvSubtitle.setText("停车时点一下，回头一键找回");
        } else if (active.guard) {
            tvSubtitle.setText("守护中 · 走开 " + settings.alarmDistance() + " 米提醒");
        } else {
            tvSubtitle.setText("守护已关闭 · 点信息卡可编辑");
        }

        if (active == null) {
            lastPaintedSpotId = null;
            tvNote.setText("还没有停车记录");
            if (cardCollapsed) {
                setCardCollapsed(false, false);
            }
            ivNoteToggle.setVisibility(View.GONE);
            tvDistance.setText("—");
            tvDistanceSub.setText("车停好后点下面绿色按钮，位置会自动记住");
            tvElapsed.setText("");
            tvCoord.setText(me == null ? "等待定位…"
                    : coordLine(me.getLatitude(), me.getLongitude(), me.getAccuracy()));
            tvGuard.setText("守护 · 关");
            btnGuard.setAlpha(0.55f);
            ivGuard.setColorFilter(ThemeUtil.attrColor(this, R.attr.pwTextSecondary));
            ivPark.setImageResource(R.drawable.ic_park);
            tvPark.setText("停车在此 · 记住车位");
            ivNav.setImageResource(R.drawable.ic_nav);
            tvNav.setText("找车导航");
            btnNav.setAlpha(0.55f);
            compass.clearBearing();
            finderCompass.clearBearing();
            btnPhoto.setAlpha(0.5f);
            btnTimer.setAlpha(0.5f);
            btnShare.setAlpha(0.5f);
            btnUpdate.setAlpha(0.5f);
            tvTimer.setText("计时");
            tvSummary.setText("");
            return;
        }

        ivNoteToggle.setVisibility(View.VISIBLE);
        tvGuard.setText(active.guard ? "守护 · 开" : "守护 · 关");
        btnGuard.setAlpha(active.guard ? 1f : 0.55f);
        ivGuard.setColorFilter(ThemeUtil.attrColor(this,
                active.guard ? R.attr.pwAccent : R.attr.pwTextSecondary));
        btnNav.setAlpha(1f);

        // Only auto-expand when switching to a brand new spot (never on cold start).
        if (!TextUtils.equals(lastPaintedSpotId, active.id)) {
            lastPaintedSpotId = active.id;
            if (cardCollapsed) {
                setCardCollapsed(false, true);
            }
        }
        tvNote.setText(active.title());

        long parked = System.currentTimeMillis() - active.time;
        tvElapsed.setText("已停 " + Geo.elapsed(parked) + " · "
                + android.text.format.DateFormat.format("MM-dd HH:mm", active.time));
        tvCoord.setText(coordLine(active.lat, active.lng, active.accuracy));

        if (me != null) {
            double d = Geo.distance(me.getLatitude(), me.getLongitude(), active.lat, active.lng);
            float b = Geo.bearing(me.getLatitude(), me.getLongitude(), active.lat, active.lng);
            lastDistance = d;
            String dStr = Geo.meters(d);
            tvDistance.setText(dStr);
            finderDistance.setText(dStr);
            compass.setCarBearing(b);
            finderCompass.setCarBearing(b);
            tvSummary.setText(dStr + " · " + Geo.compass(b));
            updateDirectionTexts();

            long now = System.currentTimeMillis();
            if (active.guard && settings.persistentNotif() && now - lastOngoingPushAt > 15_000L) {
                lastOngoingPushAt = now;
                Notifier.updateOngoing(this, active, d);
            }
        } else {
            lastDistance = -1;
            tvDistance.setText("—");
            finderDistance.setText("—");
            tvSummary.setText("—");
            tvDistanceSub.setText("正在定位，拿到坐标后显示距离和方向");
            finderGuidance.setText("正在等待定位…");
            finderSub.setText("");
            compass.clearBearing();
            finderCompass.clearBearing();
        }

        btnPhoto.setAlpha(1f);
        btnShare.setAlpha(1f);
        btnTimer.setAlpha(1f);
        btnUpdate.setAlpha(1f);
        tvPhoto.setText(active.photo ? "车照" : "拍照");
        long leftMs = active.remindAt - System.currentTimeMillis();
        if (leftMs > 0) {
            long mins = Math.max(1L, leftMs / 60000L);
            tvTimer.setText(mins >= 60
                    ? String.format(Locale.US, "%d:%02d", mins / 60, mins % 60)
                    : mins + "分");
        } else {
            tvTimer.setText("计时");
        }

        if (!sampling) {
            if (!active.guard) {
                ivPark.setImageResource(R.drawable.ic_park);
                tvPark.setText("停车在此 · 记住车位");
                ivNav.setImageResource(R.drawable.ic_nav);
                tvNav.setText("找车导航");
            } else if (lastDistance >= 0 && lastDistance < 40) {
                ivPark.setImageResource(R.drawable.ic_check);
                tvPark.setText("我找到车了 · 结束守护");
                ivNav.setImageResource(R.drawable.ic_nav);
                tvNav.setText("找车导航");
            } else {
                ivPark.setImageResource(R.drawable.ic_nav);
                tvPark.setText("找车导航");
                ivNav.setImageResource(R.drawable.ic_park);
                tvNav.setText("重新停车");
            }
        }
    }

    /** Updates relative walking guidance in both the card and full-screen finder overlay. */
    private void updateDirectionTexts() {
        if (active == null || me == null) {
            return;
        }
        float b = Geo.bearing(me.getLatitude(), me.getLongitude(), active.lat, active.lng);
        String dir = Geo.compass(b);
        if (!Float.isNaN(lastMapHeading)) {
            String rel = Geo.relativeGuidance(b, lastMapHeading);
            tvDistanceSub.setText(rel + " · 车在" + dir + "方向");
            finderGuidance.setText(rel);
            finderSub.setText("车在你的" + dir + "方向 · 精度 ±" + Math.round(me.getAccuracy()) + " m");
        } else {
            tvDistanceSub.setText("车在你的" + dir + "方向 · 点罗盘大屏找车");
            finderGuidance.setText("车在你的" + dir + "方向");
            finderSub.setText("当前设备未提供方向传感器");
        }
    }

    private void setCardCollapsed(boolean collapsed, boolean animate) {
        if (cardCollapsed == collapsed && animate) {
            return;
        }
        cardCollapsed = collapsed;
        applyNoteLines(animate);
    }

    private void applyNoteLines(boolean animate) {
        if (cardBody == null) {
            return;
        }
        if (animate && bottomPanel != null) {
            AutoTransition tr = new AutoTransition();
            tr.setDuration(120);
            tr.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
            TransitionManager.beginDelayedTransition(bottomPanel, tr);
        }
        cardBody.setVisibility(cardCollapsed ? View.GONE : View.VISIBLE);
        tvNote.setMaxLines(1);
        ivNoteToggle.setImageResource(cardCollapsed ? R.drawable.ic_chevron_up : R.drawable.ic_chevron_down);
        tvSummary.setVisibility(cardCollapsed ? View.VISIBLE : View.GONE);
        settings.setCardCollapsed(cardCollapsed);
    }

    private String coordLine(double lat, double lng, float acc) {
        String accPart = acc > 0 ? String.format(Locale.US, " ±%dm", Math.round(acc)) : "";
        return CoordUtil.fmtShort(lat) + ", " + CoordUtil.fmtShort(lng) + accPart;
    }

    // ---------------------------------------------------------------- recording

    private void recordHere() {
        if (sampling) {
            return;
        }
        if (!Loc.hasPermission(this)) {
            toast("需要定位权限，去设置里开一下");
            ensurePermissions();
            return;
        }
        if (me == null) {
            toast("还没拿到定位，等两秒再点一次");
            return;
        }
        afterSample(me.getLatitude(), me.getLongitude(), me.getAccuracy());

        sampling = true;
        sample = new Sample();
        sample.add(me);
        long refine = me.getAccuracy() > 30f ? 6000L : SAMPLE_MS;
        ui.postDelayed(refineSample, refine);
    }

    private void afterSample(final double lat, final double lng, final float acc) {
        // 每次停车都用当前坐标重新解析标签：不再沿用上一次的名称
        String initial = GeoLabel.coordinateLabel(lat, lng);
        saveSpot(lat, lng, acc, initial);
        if (active != null) {
            active.noteAuto = true;
            store.update(active);
        }
        if (!settings.autoLabel() || active == null) {
            return;
        }
        final String spotId = active.id;
        GeoLabel.resolve(this, lat, lng, spotId, new GeoLabel.Cb() {
            @Override
            public void onLabel(String label, String source) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (active == null || !TextUtils.equals(active.id, spotId) || !active.noteAuto) {
                    return;
                }
                active.note = label;
                store.update(active);
                render();
                pushCar(false);
                if (active.guard && settings.persistentNotif()) {
                    Notifier.updateOngoing(MainActivity.this, active, lastDistance);
                }
            }
        });
        if (acc > 30f) {
            toast("已记住 · 定位偏差可能较大，点「校准」可修正");
        } else {
            toast("已记住这里 · 正在识别位置");
        }
    }

    private EditText buildNoteInput(String initial) {
        EditText input = new EditText(this);
        input.setHint("例如：B2 · A 区 137 号 / 路边第 3 棵树");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        if (!TextUtils.isEmpty(initial)) {
            input.setText(initial);
            input.setSelection(initial.length());
        }
        return input;
    }

    private void saveSpot(double lat, double lng, float acc, String note) {
        boolean merged = false;
        if (active != null && Geo.distance(lat, lng, active.lat, active.lng) < 30) {
            active.lat = lat;
            active.lng = lng;
            active.accuracy = acc;
            active.note = note;
            active.time = System.currentTimeMillis();
            active.guard = true;
            active.remindAt = 0L;
            store.update(active);
            merged = true;
        } else {
            Spot s = Spot.create(lat, lng, acc, note);
            store.add(s);
            active = s;
        }
        store.setLastNotify(0L);
        store.setStayNotified("");
        Notifier.cancelAll(this);
        RemindReceiver.cancel(this);
        ParkCheckReceiver.arm(this);
        if (settings.persistentNotif()) {
            Notifier.updateOngoing(this, active, 0);
        }

        render();
        pushCar(true);
        pushMe(true);
        toast(merged ? "车位已更新" : "已记住车位 · 走开 " + settings.alarmDistance() + " 米后会提醒你");
    }

    // ---------------------------------------------------------------- NFC

    /** 碰一下贴有 parkwhere://park 的 NFC 标签 → 记住当前车位。 */
    private void handleNfcIntent(android.content.Intent intent) {
        if (intent == null) {
            return;
        }
        android.net.Uri d = intent.getData();
        if (d == null || !"parkwhere".equals(d.getScheme())) {
            return;
        }
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (me == null) {
                    toast("还没拿到定位，稍后再碰一次");
                    return;
                }
                toast("NFC · 记住这个车位");
                recordHere();
            }
        }, 800L);
    }

    // ---------------------------------------------------------------- 下车动作

    private void startMotionWatch() {
        stopMotionWatch();
        if (!settings.motionTrigger()) {
            return;
        }
        double[][] tpl = MotionTrigger.loadTemplate(this);
        if (tpl == null) {
            return;
        }
        motionTrigger = new MotionTrigger(this);
        if (!motionTrigger.available()) {
            motionTrigger = null;
            return;
        }
        motionTrigger.start(tpl[0], tpl[1], new MotionTrigger.Callback() {
            @Override
            public void onMotion() {
                if (sampling || TripService.isRunning()) {
                    return;
                }
                if ("record".equals(settings.motionAction())) {
                    toast("检测到下车动作 · 正在记住车位");
                    recordHere();
                    return;
                }
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("检测到下车动作")
                        .setMessage("要把这里记为车位吗？")
                        .setPositiveButton("记住车位", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                recordHere();
                            }
                        })
                        .setNegativeButton("不用", null)
                        .show();
            }

            @Override
            public void onCollected(boolean ok) {
            }
        });
    }

    private void stopMotionWatch() {
        if (motionTrigger != null) {
            motionTrigger.stop();
            motionTrigger = null;
        }
    }

    // ---------------------------------------------------------------- photo

    private void photoAction() {
        if (active == null) {
            toast("先记录一个车位");
            return;
        }
        File f = PhotoProvider.photoFile(this, active.id);
        if (active.photo && f.exists() && f.length() > 0) {
            showPhoto(f);
        } else {
            takePhoto();
        }
    }

    private void takePhoto() {
        if (active == null) {
            toast("先记录一个车位");
            return;
        }
        File f = PhotoProvider.photoFile(this, active.id);
        if (f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
        Uri out = PhotoProvider.uriFor(this, active.id);
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        i.putExtra(MediaStore.EXTRA_OUTPUT, out);
        i.setClipData(ClipData.newRawUri("", out));
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(i, REQ_PHOTO);
        } catch (Exception e) {
            toast("打不开相机应用，请确认已安装系统相机");
        }
    }

    private void showPhoto(final File f) {
        Bitmap bmp = decodeScaled(f, 1400);
        if (bmp == null) {
            toast("照片读不出来，重拍一张");
            takePhoto();
            return;
        }
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = dp(10);
        iv.setPadding(pad, pad, pad, pad);
        new AlertDialog.Builder(this)
                .setTitle("车位照片")
                .setView(iv)
                .setPositiveButton("重拍", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        takePhoto();
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private Bitmap decodeScaled(File f, int maxSide) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int scale = 1;
        while (o.outWidth / scale > maxSide || o.outHeight / scale > maxSide) {
            scale *= 2;
        }
        o.inJustDecodeBounds = false;
        o.inSampleSize = scale;
        try {
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PHOTO || active == null) {
            return;
        }
        File f = PhotoProvider.photoFile(this, active.id);
        if (resultCode == RESULT_OK && f.exists() && f.length() > 0) {
            active.photo = true;
            store.update(active);
            render();
            toast("车位照片已保存，找车时可以对照");
        } else if (f.exists() && f.length() == 0) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            toast("没拿到照片，再试一次");
        }
    }

    // ---------------------------------------------------------------- timer

    private void pickTimer() {
        if (active == null) {
            toast("先记录一个车位");
            return;
        }
        final int[] mins = {30, 60, 90, 120, 180};
        String[] items = {"30 分钟后", "1 小时后", "1 小时 30 分后", "2 小时后", "3 小时后", "关闭计时提醒"};
        new AlertDialog.Builder(this)
                .setTitle("到点提醒我")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which >= mins.length) {
                            active.remindAt = 0L;
                            RemindReceiver.cancel(MainActivity.this);
                            store.update(active);
                            render();
                            toast("计时提醒已关闭");
                            return;
                        }
                        active.remindAt = System.currentTimeMillis() + mins[which] * 60_000L;
                        store.update(active);
                        RemindReceiver.schedule(MainActivity.this, active);
                        render();
                        toast(mins[which] + " 分钟后提醒你");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------------------------------------------------------------- guard

    private void foundIt() {
        if (active == null) {
            return;
        }
        active.guard = false;
        active.remindAt = 0L;
        store.update(active);
        ParkCheckReceiver.disarm(this);
        RemindReceiver.cancel(this);
        store.setLastNotify(0L);
        Notifier.cancelAll(this);
        toast("找到车了 · 守护已关闭");
        render();
    }

    private void toggleGuard() {
        if (active == null) {
            toast("先记录一个车位");
            return;
        }
        active.guard = !active.guard;
        store.update(active);
        if (active.guard) {
            ParkCheckReceiver.arm(this);
            if (settings.persistentNotif()) {
                Notifier.updateOngoing(this, active, lastDistance);
            }
            toast(Loc.hasBackgroundPermission(this)
                    ? "守护已开启 · 走开 " + settings.alarmDistance() + " 米提醒"
                    : "守护已开启（未授予「始终允许位置」，只在应用运行时检查）");
        } else {
            ParkCheckReceiver.disarm(this);
            store.setLastNotify(0L);
            Notifier.cancelAll(this);
            toast("守护已关闭");
        }
        render();
    }

    // ---------------------------------------------------------------- card actions

    private void spotActions() {
        if (active == null) {
            toast("还没有车位记录，先点绿色按钮");
            return;
        }
        String[] ops = {"用当前位置更新车位", "改一下标签", "复制坐标", "把车位发给朋友", "删除这个车位"};
        new AlertDialog.Builder(this)
                .setTitle(active.title())
                .setItems(ops, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            updateToHere();
                        } else if (which == 1) {
                            editLabel();
                        } else if (which == 2) {
                            copyCoord();
                        } else if (which == 3) {
                            shareSpot();
                        } else {
                            deleteActive();
                        }
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void editLabel() {
        if (active == null) {
            return;
        }
        final EditText input = buildNoteInput(active.title());
        int pad = dp(20);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(pad, dp(8), pad, 0);
        wrap.addView(input, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("车位标签")
                .setView(wrap)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String note = input.getText().toString().trim();
                        if (note.length() == 0) {
                            return;
                        }
                        active.note = note;
                        active.noteAuto = false;
                        store.update(active);
                        render();
                        pushCar(false);
                        if (active.guard && settings.persistentNotif()) {
                            Notifier.updateOngoing(MainActivity.this, active, lastDistance);
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void copyCoord() {
        if (active == null) {
            return;
        }
        String txt = CoordUtil.fmt(active.lat) + "," + CoordUtil.fmt(active.lng);
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("parking", txt));
            toast("坐标已复制 " + txt);
        }
    }

    private void shareSpot() {
        if (active == null) {
            return;
        }
        double[] gcj = CoordUtil.wgs2gcj(active.lat, active.lng);
        String url = "https://uri.amap.com/marker?position=" + CoordUtil.fmt(gcj[1]) + ","
                + CoordUtil.fmt(gcj[0]) + "&name=" + android.net.Uri.encode(active.title());
        StringBuilder sb = new StringBuilder();
        sb.append("我的车停在「").append(active.title()).append("」\n");
        sb.append("坐标 ").append(CoordUtil.fmt(active.lat)).append(", ")
                .append(CoordUtil.fmt(active.lng)).append("\n");
        sb.append("地图打开：").append(url).append("\n");
        if (me != null) {
            double d = Geo.distance(me.getLatitude(), me.getLongitude(), active.lat, active.lng);
            float b = Geo.bearing(me.getLatitude(), me.getLongitude(), active.lat, active.lng);
            sb.append("我现在离车约 ").append(Geo.meters(d)).append("，车在").append(Geo.compass(b)).append("方向\n");
        }
        sb.append("（由「泊位」发送）");

        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "我的车位：" + active.title());
        send.putExtra(Intent.EXTRA_TEXT, sb.toString());
        try {
            startActivity(Intent.createChooser(send, "把车位发给谁"));
        } catch (Exception ignored) {
        }
    }

    private void deleteActive() {
        if (active == null) {
            return;
        }
        final Spot s = active;
        new AlertDialog.Builder(this)
                .setTitle("删除这个车位？")
                .setMessage(s.title())
                .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        store.remove(s.id);
                        if (active != null && active.id.equals(s.id)) {
                            active = null;
                            ParkCheckReceiver.disarm(MainActivity.this);
                            store.setLastNotify(0L);
                            Notifier.cancelAll(MainActivity.this);
                            RemindReceiver.cancel(MainActivity.this);
                        }
                        render();
                        pushCar(true);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------------------------------------------------------------- map long press

    private void onMapLongPress(double lat, double lng, boolean isGcj) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        final double[] wgs = isGcj ? CoordUtil.gcj2wgs(lat, lng) : new double[]{lat, lng};
        new AlertDialog.Builder(this)
                .setTitle(active == null ? "把车位记在这里？" : "把车位移到这里？")
                .setMessage(CoordUtil.fmt(wgs[0]) + ", " + CoordUtil.fmt(wgs[1]))
                .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (active != null) {
                            active.lat = wgs[0];
                            active.lng = wgs[1];
                            active.accuracy = 0f;
                            active.time = System.currentTimeMillis();
                            active.guard = true;
                            store.update(active);
                            toast("车位已移动");
                        } else {
                            active = Spot.create(wgs[0], wgs[1], 0f, "手动标记的车位");
                            store.add(active);
                            toast("已记录车位");
                        }
                        store.setLastNotify(0L);
                        store.setStayNotified("");
                        ParkCheckReceiver.arm(MainActivity.this);
                        if (settings.persistentNotif()) {
                            Notifier.updateOngoing(MainActivity.this, active, -1);
                        }
                        render();
                        pushCar(true);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------------------------------------------------------------- misc

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onBackPressed() {
        if (finderOverlay != null && finderOverlay.getVisibility() == View.VISIBLE) {
            closeFinderOverlay();
            return;
        }
        if (map != null && map.canGoBack()) {
            map.goBack();
            return;
        }
        super.onBackPressed();
    }

    /** Accuracy-weighted average of a short burst of fixes. */
    private static class Sample {
        private double latSum;
        private double lngSum;
        private double wSum;
        private float best = 9999f;

        void add(Location l) {
            if (l == null) {
                return;
            }
            float a = l.getAccuracy() > 0 ? l.getAccuracy() : 9999f;
            if (a > 80f) {
                return;
            }
            double w = 1.0 / (a * a);
            latSum += l.getLatitude() * w;
            lngSum += l.getLongitude() * w;
            wSum += w;
            if (a < best) {
                best = a;
            }
        }

        double[] result() {
            if (wSum <= 0) {
                return null;
            }
            return new double[]{latSum / wSum, lngSum / wSum, Math.max(best, 3f)};
        }
    }

    /** JS -> native channel. Everything is bounced onto the UI thread. */
    private class MapBridge {
        @JavascriptInterface
        public void onLongPress(final double lat, final double lng, final boolean isGcj) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    onMapLongPress(lat, lng, isGcj);
                }
            });
        }

        @JavascriptInterface
        public void onMapInteract(final String action) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing() || isDestroyed() || active == null) {
                        return;
                    }
                    if ("touch".equals(action)) {
                        ui.removeCallbacks(autoExpandCard);
                    } else if ("collapse".equals(action)) {
                        ui.removeCallbacks(autoExpandCard);
                        if (!cardCollapsed) {
                            collapsedByMapGesture = true;
                            setCardCollapsed(true, true);
                        }
                    } else if ("release".equals(action)) {
                        if (collapsedByMapGesture && settings.autoExpandAfterMap()) {
                            ui.removeCallbacks(autoExpandCard);
                            ui.postDelayed(autoExpandCard, 280L);
                        }
                    } else if ("toggle".equals(action)) {
                        collapsedByMapGesture = false;
                        ui.removeCallbacks(autoExpandCard);
                        setCardCollapsed(!cardCollapsed, true);
                    }
                }
            });
        }

        @JavascriptInterface
        public void onTileError(final String url) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    // Silent by design; the map keeps the last good tiles on screen.
                }
            });
        }
    }
}
