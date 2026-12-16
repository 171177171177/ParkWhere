package com.lcs.parkwhere;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import java.util.Locale;

/** All the knobs, in one scroll. Writes straight through to {@link Settings}. */
public class SettingsActivity extends Activity {

    private Settings settings;
    private Store store;

    private TextView tvAlarm;
    private TextView tvReturn;
    private TextView tvRepeat;
    private TextView tvStay;
    private TextView tvZoom;
    private TextView tvWindow;
    private TextView segAmap;
    private TextView segOsm;
    private TextView segThemeSys;
    private TextView segThemeDark;
    private TextView segThemeLight;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeUtil.apply(this);
        super.onCreate(savedInstanceState);
        try {
        setContentView(R.layout.activity_settings);

        settings = new Settings(this);
        store = new Store(this);

        tvAlarm = (TextView) findViewById(R.id.tv_alarm_value);
        tvReturn = (TextView) findViewById(R.id.tv_return_value);
        tvRepeat = (TextView) findViewById(R.id.tv_repeat_value);
        tvStay = (TextView) findViewById(R.id.tv_stay_value);
        tvZoom = (TextView) findViewById(R.id.tv_zoom_value);
        tvWindow = (TextView) findViewById(R.id.tv_window_value);
        segAmap = (TextView) findViewById(R.id.seg_amap);
        segOsm = (TextView) findViewById(R.id.seg_osm);
        segThemeSys = (TextView) findViewById(R.id.seg_theme_sys);
        segThemeDark = (TextView) findViewById(R.id.seg_theme_dark);
        segThemeLight = (TextView) findViewById(R.id.seg_theme_light);

        View.OnClickListener themeClick = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String mode = v == segThemeDark ? "dark" : (v == segThemeLight ? "light" : "system");
                if (!mode.equals(settings.themeMode())) {
                    settings.setThemeMode(mode);
                    recreate();
                }
            }
        };
        segThemeSys.setOnClickListener(themeClick);
        segThemeDark.setOnClickListener(themeClick);
        segThemeLight.setOnClickListener(themeClick);
        refreshTheme();

        bindSeek(R.id.seek_alarm, distanceToProgress(settings.alarmDistance()));
        bindSeek(R.id.seek_return, returnToProgress(settings.returnDistance()));
        bindSeek(R.id.seek_repeat, settings.repeatMinutes() - Settings.REPEAT_MIN);
        bindSeek(R.id.seek_stay, settings.stayAlertHours());
        bindSeek(R.id.seek_zoom, settings.mapZoom() - 12);

        refreshDistance();
        refreshReturn();
        refreshRepeat();
        refreshStay();
        refreshZoom();
        refreshWindow();

        findSeek(R.id.seek_alarm).setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                settings.setAlarmDistance(progressToDistance(p));
                refreshDistance();
            }
        });
        findSeek(R.id.seek_return).setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                settings.setReturnDistance(progressToReturn(p));
                refreshReturn();
            }
        });
        findSeek(R.id.seek_repeat).setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                settings.setRepeatMinutes(Settings.REPEAT_MIN + p);
                refreshRepeat();
            }
        });
        findSeek(R.id.seek_stay).setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                settings.setStayAlertHours(p);
                refreshStay();
            }
        });
        findSeek(R.id.seek_zoom).setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                settings.setMapZoom(12 + p);
                refreshZoom();
            }
        });

        Switch swHigh = (Switch) findViewById(R.id.sw_high_acc);
        swHigh.setChecked(settings.highAccuracy());
        swHigh.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                settings.setHighAccuracy(checked);
            }
        });

        Switch swTrack = (Switch) findViewById(R.id.sw_track);
        swTrack.setChecked(settings.showTrack());
        swTrack.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                settings.setShowTrack(checked);
            }
        });

        Switch swAutoExpand = (Switch) findViewById(R.id.sw_auto_expand);
        swAutoExpand.setChecked(settings.autoExpandAfterMap());
        swAutoExpand.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                settings.setAutoExpandAfterMap(checked);
            }
        });

        Switch swOngoing = (Switch) findViewById(R.id.sw_ongoing);
        swOngoing.setChecked(settings.persistentNotif());
        swOngoing.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                settings.setPersistentNotif(checked);
                Spot cur = store.active();
                if (checked && cur != null && cur.guard) {
                    Notifier.updateOngoing(SettingsActivity.this, cur, -1);
                } else if (!checked) {
                    Notifier.cancelOngoing(SettingsActivity.this);
                }
            }
        });

        Switch swVib = (Switch) findViewById(R.id.sw_vibrate);
        swVib.setChecked(settings.vibrate());
        swVib.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                settings.setVibrate(checked);
            }
        });

        Switch swLabel = (Switch) findViewById(R.id.sw_autolabel);
        swLabel.setChecked(settings.autoLabel());
        swLabel.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                settings.setAutoLabel(checked);
            }
        });

        segAmap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                settings.setMapSource("amap");
                refreshSource();
            }
        });
        segOsm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                settings.setMapSource("osm");
                refreshSource();
            }
        });
        refreshSource();

        findViewById(R.id.btn_window_set).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickWindow();
            }
        });
        findViewById(R.id.btn_window_clear).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                settings.clearGuardWindow();
                refreshWindow();
            }
        });

        findViewById(R.id.btn_clear_history).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmClear();
            }
        });

        findViewById(R.id.btn_export).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doExport();
            }
        });

        findViewById(R.id.btn_import).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doImport();
            }
        });

        final Switch swMotion = (Switch) findViewById(R.id.sw_motion);
        if (swMotion != null) {
            swMotion.setChecked(settings.motionTrigger());
            swMotion.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                    settings.setMotionTrigger(checked);
                    if (checked && MotionTrigger.loadTemplate(SettingsActivity.this) == null) {
                        Toast.makeText(SettingsActivity.this, "先点「采集动作」学一次",
                                Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
        final Switch swMotionAuto = (Switch) findViewById(R.id.sw_motion_auto);
        if (swMotionAuto != null) {
            swMotionAuto.setChecked("record".equals(settings.motionAction()));
            swMotionAuto.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                    settings.setMotionAction(checked ? "record" : "ask");
                }
            });
        }
        findViewById(R.id.btn_motion_collect).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startMotionCollect();
            }
        });

        findViewById(R.id.btn_nfc_write).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new android.content.Intent(SettingsActivity.this, NfcWriteActivity.class));
            }
        });
        findViewById(R.id.btn_cloud_upload).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cloudDialog(true);
            }
        });
        findViewById(R.id.btn_cloud_restore).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cloudDialog(false);
            }
        });

        findViewById(R.id.btn_done).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        } catch (Throwable t) {
            // Never let a settings-screen failure look like "the app crashed": record the
            // real stack and say so, the main screen can show it afterwards.
            CrashLog.write(this, "SettingsActivity.onCreate", t);
            Toast.makeText(this, "设置页打不开：" + t.getClass().getSimpleName()
                    + "，已记录，回主界面可查看", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    // ---------------------------------------------------------------- 下车动作 / 云备份

    private void startMotionCollect() {
        final MotionTrigger mt = new MotionTrigger(this);
        if (!mt.available()) {
            Toast.makeText(this, "这台设备没有加速度传感器", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "3 秒内做一次「从支架上拿下手机」", Toast.LENGTH_LONG).show();
        mt.collect(new MotionTrigger.Callback() {
            @Override
            public void onMotion() {
            }

            @Override
            public void onCollected(boolean ok) {
                Toast.makeText(SettingsActivity.this,
                        ok ? "动作已学会" : "没采到明显动作，再试一次",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void cloudDialog(final boolean upload) {
        final android.widget.EditText urlIn = new android.widget.EditText(this);
        final android.widget.EditText keyIn = new android.widget.EditText(this);
        urlIn.setHint("https://xxxx.supabase.co");
        urlIn.setText(settings.cloudUrl());
        keyIn.setHint("anon key");
        keyIn.setText(settings.cloudKey());
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(48, 16, 48, 0);
        box.addView(urlIn);
        box.addView(keyIn);
        new AlertDialog.Builder(this)
                .setTitle(upload ? "上传到云端" : "从云端恢复")
                .setView(box)
                .setPositiveButton(upload ? "上传" : "恢复", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        settings.setCloudUrl(urlIn.getText().toString());
                        settings.setCloudKey(keyIn.getText().toString());
                        doCloud(upload);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void doCloud(final boolean upload) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                try {
                    if (upload) {
                        CloudSync.push(SettingsActivity.this, settings.cloudUrl(), settings.cloudKey());
                        msg = "已上传到云端";
                    } else {
                        CloudSync.pull(SettingsActivity.this, settings.cloudUrl(), settings.cloudKey());
                        msg = "已从云端恢复";
                    }
                } catch (Exception e) {
                    msg = "失败：" + e.getMessage();
                }
                final String m = msg;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(SettingsActivity.this, m, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    // ---------------------------------------------------------------- seek plumbing

    private SeekBar findSeek(int id) {
        return (SeekBar) findViewById(id);
    }

    private void bindSeek(int id, int progress) {
        SeekBar sb = findSeek(id);
        sb.setProgress(Math.max(0, Math.min(sb.getMax(), progress)));
    }

    private abstract class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
    }

    private int distanceToProgress(int meters) {
        return Math.round((meters - Settings.DIST_MIN) / (float) Settings.DIST_STEP);
    }

    private int progressToDistance(int p) {
        return Settings.DIST_MIN + p * Settings.DIST_STEP;
    }

    private int returnToProgress(int meters) {
        return Math.round((meters - Settings.RETURN_MIN) / (float) Settings.RETURN_STEP);
    }

    private int progressToReturn(int p) {
        return Settings.RETURN_MIN + p * Settings.RETURN_STEP;
    }

    // ---------------------------------------------------------------- labels

    private void refreshDistance() {
        tvAlarm.setText(settings.alarmDistance() + " m");
    }

    private void refreshReturn() {
        tvReturn.setText(settings.returnDistance() + " m");
    }

    private void refreshRepeat() {
        tvRepeat.setText(settings.repeatMinutes() + " 分钟");
    }

    private void refreshStay() {
        int h = settings.stayAlertHours();
        tvStay.setText(h == 0 ? "关" : h + " 小时");
    }

    private void refreshZoom() {
        tvZoom.setText(settings.mapZoom() + " 级");
    }

    private void refreshWindow() {
        if (!settings.hasGuardWindow()) {
            tvWindow.setText("全天");
            return;
        }
        tvWindow.setText(hhmm(settings.guardStart()) + " – " + hhmm(settings.guardEnd()));
    }

    private void refreshSource() {
        boolean amap = "amap".equals(settings.mapSource());
        int onBg = ThemeUtil.attrRes(this, R.attr.pwBgSegOn);
        int offBg = ThemeUtil.attrRes(this, R.attr.pwBgSegOff);
        int accent = ThemeUtil.attrColor(this, R.attr.pwAccent);
        int primary = ThemeUtil.attrColor(this, R.attr.pwTextPrimary);
        segAmap.setBackgroundResource(amap ? onBg : offBg);
        segAmap.setTextColor(amap ? accent : primary);
        segOsm.setBackgroundResource(amap ? offBg : onBg);
        segOsm.setTextColor(amap ? primary : accent);
    }

    private void refreshTheme() {
        String mode = settings.themeMode();
        int onBg = ThemeUtil.attrRes(this, R.attr.pwBgSegOn);
        int offBg = ThemeUtil.attrRes(this, R.attr.pwBgSegOff);
        int accent = ThemeUtil.attrColor(this, R.attr.pwAccent);
        int primary = ThemeUtil.attrColor(this, R.attr.pwTextPrimary);
        boolean isSys = "system".equals(mode);
        boolean isDark = "dark".equals(mode);
        boolean isLight = "light".equals(mode);
        segThemeSys.setBackgroundResource(isSys ? onBg : offBg);
        segThemeSys.setTextColor(isSys ? accent : primary);
        segThemeDark.setBackgroundResource(isDark ? onBg : offBg);
        segThemeDark.setTextColor(isDark ? accent : primary);
        segThemeLight.setBackgroundResource(isLight ? onBg : offBg);
        segThemeLight.setTextColor(isLight ? accent : primary);
    }

    private static String hhmm(int minuteOfDay) {
        return String.format(Locale.US, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60);
    }

    // ---------------------------------------------------------------- window picker

    private void pickWindow() {
        int startMin = settings.hasGuardWindow() ? settings.guardStart() : 7 * 60;
        new TimePickerDialog(this, new TimePickerDialog.OnTimeSetListener() {
            @Override
            public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
                final int s = hourOfDay * 60 + minute;
                int endMin = settings.hasGuardWindow() ? settings.guardEnd() : ((s + 16 * 60) % 1440);
                new TimePickerDialog(SettingsActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override
                    public void onTimeSet(TimePicker view2, int h2, int m2) {
                        settings.setGuardWindow(s, h2 * 60 + m2);
                        refreshWindow();
                    }
                }, endMin / 60, endMin % 60, true).show();
            }
        }, startMin / 60, startMin % 60, true).show();
    }

    // ---------------------------------------------------------------- backup

    private static final int REQ_EXPORT = 3001;
    private static final int REQ_IMPORT = 3002;

    private void doExport() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "parkwhere-"
                + android.text.format.DateFormat.format("yyyyMMdd-HHmm", System.currentTimeMillis())
                + ".json");
        try {
            startActivityForResult(i, REQ_EXPORT);
        } catch (Exception e) {
            Toast.makeText(this, "这台设备没有可用的文件保存器", Toast.LENGTH_LONG).show();
        }
    }

    private void doImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_IMPORT);
        } catch (Exception e) {
            Toast.makeText(this, "这台设备没有可用的文件选择器", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        final boolean exporting = requestCode == REQ_EXPORT;
        if (!exporting && requestCode != REQ_IMPORT) {
            return;
        }

        // File IO never on the main thread.
        new Thread(new Runnable() {
            @Override
            public void run() {
                String message;
                try {
                    if (exporting) {
                        String json = Backup.exportJson(SettingsActivity.this);
                        java.io.OutputStream os = getContentResolver().openOutputStream(uri);
                        if (os == null) {
                            throw new Exception("打不开目标文件");
                        }
                        try {
                            os.write(json.getBytes("UTF-8"));
                        } finally {
                            os.close();
                        }
                        message = "备份已导出（" + (json.getBytes("UTF-8").length / 1024) + " KB）";
                    } else {
                        java.io.InputStream is = getContentResolver().openInputStream(uri);
                        if (is == null) {
                            throw new Exception("打不开这个文件");
                        }
                        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                        try {
                            byte[] buf = new byte[8192];
                            int n;
                            int total = 0;
                            while ((n = is.read(buf)) > 0) {
                                total += n;
                                if (total > 10 * 1024 * 1024) {
                                    throw new Exception("文件过大（超过 10 MB）");
                                }
                                bos.write(buf, 0, n);
                            }
                        } finally {
                            is.close();
                        }
                        int[] added = Backup.importJson(SettingsActivity.this,
                                new String(bos.toByteArray(), "UTF-8"));
                        message = "导入完成：新增 " + added[0] + " 个车位、" + added[1] + " 段行程";
                    }
                } catch (Exception e) {
                    message = (exporting ? "导出失败：" : "导入失败：")
                            + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                }
                final String msg = message;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(SettingsActivity.this, msg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "backup").start();
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle("清空全部停车记录？")
                .setMessage("所有车位历史会被删除，当前守护也会关闭。")
                .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        store.clearAll();
                        ParkCheckReceiver.disarm(SettingsActivity.this);
                        RemindReceiver.cancel(SettingsActivity.this);
                        store.setLastNotify(0L);
                        Notifier.cancelAll(SettingsActivity.this);
                        Toast.makeText(SettingsActivity.this, "已清空", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }
}
