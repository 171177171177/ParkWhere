package com.lcs.parkwhere;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Records screen: parking spots and trips live here, behind two segments, instead of
 * being piled onto the map screen. The map stays about "where is my car right now";
 * history is a place you visit on purpose.
 */
public class TripsActivity extends Activity {

    private static final int MODE_SPOTS = 0;
    private static final int MODE_TRIPS = 1;

    private Store store;
    private Settings settings;
    private ListView list;
    private TextView segSpots, segTrips, btnToggle, emptyHint;
    private int mode = MODE_SPOTS;
    private boolean appliedDark;
    private boolean selectMode;
    private final Set<Integer> selected = new HashSet<>();
    private TextView btnManage, btnSelectAll, btnBatchPhotos, btnBatchDelete;
    private View batchBar;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private final List<Spot> spots = new ArrayList<>();
    private final List<Trip> trips = new ArrayList<>();
    private final RowAdapter adapter = new RowAdapter();

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refreshToggle();
            ui.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedDark = ThemeUtil.apply(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_trips);

        store = new Store(this);
        settings = new Settings(this);

        list = (ListView) findViewById(R.id.list);
        segSpots = (TextView) findViewById(R.id.seg_spots);
        segTrips = (TextView) findViewById(R.id.seg_trips);
        btnToggle = (TextView) findViewById(R.id.btn_trip_toggle);
        emptyHint = (TextView) findViewById(R.id.empty_hint);
        btnManage = (TextView) findViewById(R.id.btn_manage);
        btnSelectAll = (TextView) findViewById(R.id.btn_select_all);
        btnBatchPhotos = (TextView) findViewById(R.id.btn_batch_photos);
        btnBatchDelete = (TextView) findViewById(R.id.btn_batch_delete);
        batchBar = findViewById(R.id.batch_bar);

        btnManage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleSelectMode();
            }
        });
        btnSelectAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectAll();
            }
        });
        btnBatchPhotos.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmDeletePhotos();
            }
        });
        btnBatchDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmBatchDelete();
            }
        });

        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        segSpots.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setMode(MODE_SPOTS);
            }
        });
        segTrips.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setMode(MODE_TRIPS);
            }
        });

        list.setAdapter(adapter);
        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (selectMode) {
                    toggleSelection(position);
                    return;
                }
                if (mode == MODE_SPOTS) {
                    spotMenu(position);
                } else {
                    tripMenu(position);
                }
            }
        });
        // Long-press a ride to delete it; tapping now opens its track on the map.
        list.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(android.widget.AdapterView<?> parent, View view,
                                           int position, long id) {
                if (selectMode) {
                    toggleSelection(position);
                    return true;
                }
                enterSelectMode(position);
                return true;
            }
        });

        btnToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleTrip();
            }
        });

        setMode(MODE_SPOTS);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (appliedDark != ThemeUtil.isDark(this)) {
            recreate();
            return;
        }
        ui.removeCallbacks(tick);
        ui.post(tick);
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tick);
    }

    private void setMode(int m) {
        mode = m;
        selectMode = false;
        selected.clear();
        boolean spotsTab = m == MODE_SPOTS;
        int onBg = ThemeUtil.attrRes(this, R.attr.pwBgSegOn);
        int offBg = ThemeUtil.attrRes(this, R.attr.pwBgSegOff);
        int accent = ThemeUtil.attrColor(this, R.attr.pwAccent);
        int primary = ThemeUtil.attrColor(this, R.attr.pwTextPrimary);
        segSpots.setBackgroundResource(spotsTab ? onBg : offBg);
        segSpots.setTextColor(spotsTab ? accent : primary);
        segTrips.setBackgroundResource(spotsTab ? offBg : onBg);
        segTrips.setTextColor(spotsTab ? primary : accent);
        // The record button is visible on both segments: "start a ride" is not something
        // you should have to discover behind a tab.
        btnToggle.setVisibility(View.VISIBLE);
        updateSelectUi();
        refresh();
    }

    private void refresh() {
        spots.clear();
        spots.addAll(store.spots());
        trips.clear();
        trips.addAll(store.trips());

        Spot activeSpot = store.active();
        String activeId = activeSpot == null ? null : activeSpot.id;

        adapter.clear();
        if (mode == MODE_SPOTS) {
            for (int i = 0; i < spots.size(); i++) {
                Spot s = spots.get(i);
                boolean isCur = activeId != null && activeId.equals(s.id);
                String sub = android.text.format.DateFormat.format("MM-dd HH:mm", s.time).toString();
                if (isCur) {
                    sub += " · 当前车位";
                }
                if (s.guard) {
                    sub += " · 守护中";
                }
                if (s.photo) {
                    sub += " · 有照片";
                }
                adapter.add(s.title(), sub, selectMode ? selected.contains(i) : isCur, false);
            }
            emptyHint.setText("还没有停车记录。\n在主界面停好车点一下绿色按钮即可。");
            emptyHint.setVisibility(spots.isEmpty() ? View.VISIBLE : View.GONE);
        } else {
            for (int i = 0; i < trips.size(); i++) {
                Trip t = trips.get(i);
                String sub = String.format(Locale.US, "均速 %.1f km/h · %d 个轨迹点",
                        t.avgSpeedKmh(), t.points.size());
                adapter.add(t.summary(), sub, selectMode && selected.contains(i), true);
            }
            emptyHint.setText("还没有骑行记录。\n点下面的按钮开始，途中可以退出应用，记录会继续。");
            emptyHint.setVisibility(trips.isEmpty() ? View.VISIBLE : View.GONE);
            refreshToggle();
        }
        adapter.notifyDataSetChanged();
    }

    private void refreshToggle() {
        if (TripService.isRunning()) {
            btnToggle.setBackgroundResource(R.drawable.bg_btn_danger);
            btnToggle.setTextColor(0xFFFFFFFF);
            btnToggle.setText(String.format(Locale.US, "结束记录 · %s · %s",
                    Geo.meters(TripService.currentDistance()),
                    Geo.elapsed(TripService.currentDuration())));
        } else {
            btnToggle.setBackgroundResource(R.drawable.bg_btn_primary);
            btnToggle.setTextColor(0xFF062018);
            btnToggle.setText("开始记录骑行");
        }
    }

    private void toggleTrip() {
        if (TripService.isRunning()) {
            TripService.stop(this);
            // The service reports what actually got saved; never claim success blindly.
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    String r = TripService.takeLastResult();
                    toast(r == null ? "已结束记录" : r);
                    refresh();
                }
            }, 900L);
            return;
        }
        if (!Loc.hasPermission(this)) {
            toast("需要定位权限才能记录行程");
            return;
        }
        TripService.start(this);
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (TripService.isRunning()) {
                    toast("开始记录 · 退出应用也会继续");
                } else {
                    String r = TripService.takeLastResult();
                    toast(r != null ? r : "记录没能启动：请在系统设置里允许「泊位」后台运行");
                }
                refresh();
            }
        }, 1200L);
    }

    private void spotMenu(final int index) {
        if (index < 0 || index >= spots.size()) {
            return;
        }
        final Spot s = spots.get(index);
        String[] ops = {"设为当前车位", "导航过去", "删除这条记录"};
        new AlertDialog.Builder(this)
                .setTitle(s.title())
                .setItems(ops, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            store.setActive(s);
                            store.setLastNotify(0L);
                            RemindReceiver.cancel(TripsActivity.this);
                            if (s.remindAt > System.currentTimeMillis()) {
                                RemindReceiver.schedule(TripsActivity.this, s);
                            }
                            if (s.guard) {
                                ParkCheckReceiver.arm(TripsActivity.this);
                                if (settings.persistentNotif()) {
                                    Notifier.updateOngoing(TripsActivity.this, s, -1);
                                }
                            } else {
                                ParkCheckReceiver.disarm(TripsActivity.this);
                                Notifier.cancelOngoing(TripsActivity.this);
                            }
                            toast("已设为当前车位");
                            refresh();
                        } else if (which == 1) {
                            Nav.openChooser(TripsActivity.this, s);
                        } else {
                            Spot cur = store.active();
                            boolean wasActive = cur != null && s.id.equals(cur.id);
                            store.remove(s.id);
                            if (wasActive) {
                                ParkCheckReceiver.disarm(TripsActivity.this);
                                RemindReceiver.cancel(TripsActivity.this);
                                store.setLastNotify(0L);
                                Notifier.cancelAll(TripsActivity.this);
                            }
                            refresh();
                        }
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void tripMenu(final int index) {
        if (index < 0 || index >= trips.size()) {
            return;
        }
        Trip t = trips.get(index);
        Intent i = new Intent(this, TripMapActivity.class);
        i.putExtra(TripMapActivity.EXTRA_TRIP_ID, t.id);
        startActivity(i);
    }

    private void confirmDeleteTrip(final int index) {
        if (index < 0 || index >= trips.size()) {
            return;
        }
        final Trip t = trips.get(index);
        new AlertDialog.Builder(this)
                .setTitle("删除这段行程？")
                .setMessage(t.summary())
                .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        store.removeTrip(t.id);
                        refresh();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------------------------------------------------------------- 批量管理

    private int itemCount() {
        return mode == MODE_SPOTS ? spots.size() : trips.size();
    }

    private void toggleSelectMode() {
        selectMode = !selectMode;
        selected.clear();
        updateSelectUi();
        refresh();
    }

    private void enterSelectMode(int position) {
        selectMode = true;
        selected.clear();
        if (position >= 0) {
            selected.add(position);
        }
        updateSelectUi();
        refresh();
    }

    private void toggleSelection(int position) {
        if (selected.contains(position)) {
            selected.remove(position);
        } else {
            selected.add(position);
        }
        adapter.notifyDataSetChanged();
        updateSelectUi();
    }

    private void selectAll() {
        int n = itemCount();
        if (selected.size() == n && n > 0) {
            selected.clear();
        } else {
            for (int i = 0; i < n; i++) {
                selected.add(i);
            }
        }
        adapter.notifyDataSetChanged();
        updateSelectUi();
    }

    private void updateSelectUi() {
        batchBar.setVisibility(selectMode ? View.VISIBLE : View.GONE);
        btnToggle.setVisibility(selectMode ? View.GONE : View.VISIBLE);
        btnManage.setText(selectMode ? "完成" : "管理");
        btnBatchPhotos.setVisibility(mode == MODE_SPOTS ? View.VISIBLE : View.GONE);
        if (selectMode) {
            btnBatchDelete.setText("删除 " + selected.size() + " 项");
            boolean all = selected.size() > 0 && selected.size() == itemCount();
            btnSelectAll.setText(all ? "取消全选" : "全选");
        }
    }

    private void confirmBatchDelete() {
        if (selected.isEmpty()) {
            toast("先点选要删除的项目");
            return;
        }
        final int n = selected.size();
        String what = mode == MODE_SPOTS ? "条停车记录（连同照片）" : "段骑行行程";
        new AlertDialog.Builder(this)
                .setTitle("删除选中的 " + n + " " + what + "？")
                .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        doBatchDelete();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void doBatchDelete() {
        int n = 0;
        if (mode == MODE_SPOTS) {
            Spot cur = store.active();
            boolean curDeleted = false;
            List<Spot> del = new ArrayList<>();
            for (int i : selected) {
                if (i >= 0 && i < spots.size()) {
                    del.add(spots.get(i));
                }
            }
            for (Spot s : del) {
                store.remove(s.id);
                File f = PhotoProvider.photoFile(this, s.id);
                if (f.exists()) {
                    f.delete();
                }
                if (cur != null && s.id.equals(cur.id)) {
                    curDeleted = true;
                }
            }
            if (curDeleted) {
                ParkCheckReceiver.disarm(this);
                RemindReceiver.cancel(this);
                store.setLastNotify(0L);
                Notifier.cancelAll(this);
            }
            n = del.size();
            toast("已删除 " + n + " 条停车记录");
        } else {
            List<Trip> del = new ArrayList<>();
            for (int i : selected) {
                if (i >= 0 && i < trips.size()) {
                    del.add(trips.get(i));
                }
            }
            for (Trip t : del) {
                store.removeTrip(t.id);
            }
            n = del.size();
            toast("已删除 " + n + " 段行程");
        }
        selected.clear();
        selectMode = false;
        updateSelectUi();
        refresh();
    }

    private void confirmDeletePhotos() {
        if (selected.isEmpty()) {
            toast("先点选要删照片的记录");
            return;
        }
        final int n = selected.size();
        new AlertDialog.Builder(this)
                .setTitle("删除选中 " + n + " 条记录的照片？")
                .setMessage("只删照片，停车记录保留。")
                .setPositiveButton("删除照片", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int c = 0;
                        for (int i : selected) {
                            if (i >= 0 && i < spots.size()) {
                                Spot s = spots.get(i);
                                File f = PhotoProvider.photoFile(TripsActivity.this, s.id);
                                if (f.exists() && f.delete()) {
                                    c++;
                                }
                                if (s.photo) {
                                    s.photo = false;
                                    store.update(s);
                                }
                            }
                        }
                        toast("已删除 " + c + " 张照片，记录保留");
                        selected.clear();
                        selectMode = false;
                        updateSelectUi();
                        refresh();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    /** Two-line rows with optional active dot and chevron without pulling in RecyclerView. */
    private class RowAdapter extends BaseAdapter {

        private final List<Object[]> rows = new ArrayList<>();

        void clear() {
            rows.clear();
        }

        void add(String title, String sub, boolean showDot, boolean showArrow) {
            rows.add(new Object[]{title, sub == null ? "" : sub, showDot, showArrow});
        }

        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int position) {
            return rows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) {
                v = getLayoutInflater().inflate(R.layout.item_row, parent, false);
            }
            View dot = v.findViewById(R.id.row_dot);
            TextView title = (TextView) v.findViewById(R.id.row_title);
            TextView sub = (TextView) v.findViewById(R.id.row_sub);
            View arrow = v.findViewById(R.id.row_arrow);
            Object[] row = rows.get(position);
            title.setText((String) row[0]);
            String s = (String) row[1];
            sub.setText(s);
            sub.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
            if (dot != null) {
                dot.setVisibility(Boolean.TRUE.equals(row[2]) ? View.VISIBLE : View.GONE);
            }
            if (arrow != null) {
                arrow.setVisibility(Boolean.TRUE.equals(row[3]) ? View.VISIBLE : View.GONE);
            }
            return v;
        }
    }
}
