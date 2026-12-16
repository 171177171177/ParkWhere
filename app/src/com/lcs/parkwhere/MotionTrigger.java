package com.lcs.parkwhere;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 「从支架上拿下手机」的动作采集与识别（v2）。
 *
 * v1 只看加速度模长的一条波形、阈值 0.80，误触偏多——走路、掏兜、骑车颠簸都能撞上。
 * v2 做了四件事：
 *
 *  1. 双通道：加速度活动量 + 陀螺仪角速度模长，两个通道的相关系数取平均；
 *  2. 静默前置：动作之前必须有 ≥0.7 秒静止，从支架取手机一定是从静止开始的；
 *  3. 峰值门槛：窗口内最大活动量需超过 0.8，没有明显动作直接忽略；
 *  4. 阈值提到 0.88，冷却延长到 45 秒。
 *
 * 即便如此，「拿起手机」本身就是常见动作，误触不可能为零。所以默认不直接记录，
 * 先弹确认（见 MainActivity 的 motionAction 设置）。
 */
public class MotionTrigger implements SensorEventListener {

    public interface Callback {
        /** 检测到一次下车动作（主线程）。 */
        void onMotion();

        /** 模板采集结束（主线程）。 */
        void onCollected(boolean ok);
    }

    private static final int N = 40;
    private static final long STEP_MS = 60L;
    private static final long COLLECT_MS = 3000L;
    private static final double THRESHOLD = 0.88;
    private static final long COOLDOWN_MS = 45000L;
    private static final double PEAK_MIN = 0.8;
    private static final double QUIET_MAX = 0.45;
    private static final int QUIET_FRAMES = 12;

    private final Context app;
    private final SensorManager sm;
    private final Sensor accel;
    private final Sensor gyro;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private boolean collecting;
    private long collectStart;
    private final List<Float> rawAcc = new ArrayList<>();
    private final List<Float> rawGyro = new ArrayList<>();

    private double[] tplAcc;
    private double[] tplGyro;
    private final double[] ringAcc = new double[N];
    private final double[] ringGyro = new double[N];
    private int ringPos;
    private int ringCount;
    private long lastSampleAt;
    private long lastTriggerAt;
    private int quietFrames;
    private float lastGyroMag;

    private Callback cb;

    public MotionTrigger(Context ctx) {
        app = ctx.getApplicationContext();
        sm = (SensorManager) app.getSystemService(Context.SENSOR_SERVICE);
        accel = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        gyro = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
    }

    public boolean available() {
        return accel != null;
    }

    /** 采集 3 秒动作模板；结果回调 onCollected。 */
    public void collect(Callback callback) {
        if (accel == null) {
            callback.onCollected(false);
            return;
        }
        cb = callback;
        collecting = true;
        rawAcc.clear();
        rawGyro.clear();
        collectStart = System.currentTimeMillis();
        sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME);
        if (gyro != null) {
            sm.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    /** 用已保存的模板开始检测。 */
    public void start(double[] accTpl, double[] gyroTpl, Callback callback) {
        if (accel == null || accTpl == null || accTpl.length < N) {
            return;
        }
        tplAcc = accTpl;
        tplGyro = gyroTpl;
        cb = callback;
        ringCount = 0;
        ringPos = 0;
        quietFrames = 0;
        lastSampleAt = 0;
        lastTriggerAt = 0;
        lastGyroMag = 0;
        sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_NORMAL);
        if (gyro != null) {
            sm.registerListener(this, gyro, SensorManager.SENSOR_DELAY_NORMAL);
        }
    }

    public void stop() {
        sm.unregisterListener(this);
        collecting = false;
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        long now = System.currentTimeMillis();
        if (e.sensor.getType() == Sensor.TYPE_GYROSCOPE) {
            lastGyroMag = (float) Math.sqrt(e.values[0] * e.values[0]
                    + e.values[1] * e.values[1] + e.values[2] * e.values[2]);
            if (collecting) {
                rawGyro.add(lastGyroMag);
            }
            return;
        }

        float mag = (float) Math.sqrt(e.values[0] * e.values[0]
                + e.values[1] * e.values[1] + e.values[2] * e.values[2]);
        // 去掉重力：静止时接近 0，拿起手机时出现一段波形
        float act = Math.abs(mag - 9.81f);

        if (collecting) {
            rawAcc.add(act);
            if (now - collectStart >= COLLECT_MS) {
                collecting = false;
                finishCollect();
            }
            return;
        }

        if (tplAcc == null) {
            return;
        }
        if (now - lastSampleAt < STEP_MS) {
            return;
        }
        lastSampleAt = now;

        // 静默计数：手机从支架上取下来，动作之前一定是一段静止
        if (act < QUIET_MAX) {
            quietFrames++;
        } else {
            quietFrames = 0;
        }

        ringAcc[ringPos] = act;
        ringGyro[ringPos] = lastGyroMag;
        ringPos = (ringPos + 1) % N;
        if (ringCount < N) {
            ringCount++;
        }
        if (ringCount < N) {
            return;
        }
        if (now - lastTriggerAt < COOLDOWN_MS) {
            return;
        }
        if (quietFrames < QUIET_FRAMES) {
            return;
        }

        double[] winAcc = new double[N];
        double[] winGyro = new double[N];
        for (int i = 0; i < N; i++) {
            winAcc[i] = ringAcc[(ringPos + i) % N];
            winGyro[i] = ringGyro[(ringPos + i) % N];
        }

        double peak = 0;
        for (double v : winAcc) {
            if (v > peak) {
                peak = v;
            }
        }
        if (peak < PEAK_MIN) {
            return;
        }

        double cAcc = pearson(winAcc, tplAcc);
        double cGyro = 0;
        boolean hasGyroTpl = tplGyro != null && tplGyro.length == N;
        if (hasGyroTpl) {
            cGyro = pearson(winGyro, tplGyro);
        }
        // 有陀螺仪模板时两个通道都要像，避免只凭加速度误判
        double score = hasGyroTpl ? (cAcc + cGyro) / 2.0 : cAcc;

        if (score > THRESHOLD) {
            lastTriggerAt = now;
            ringCount = 0;
            quietFrames = 0;
            final Callback callback = cb;
            if (callback != null) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onMotion();
                    }
                });
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private void finishCollect() {
        sm.unregisterListener(this);
        double[] acc = downsample(rawAcc);
        double[] gy = downsample(rawGyro);
        rawAcc.clear();
        rawGyro.clear();
        final Callback callback = cb;
        if (acc == null) {
            if (callback != null) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onCollected(false);
                    }
                });
            }
            return;
        }
        tplAcc = acc;
        tplGyro = gy;
        saveTemplate(app, acc, gy);
        if (callback != null) {
            ui.post(new Runnable() {
                @Override
                public void run() {
                    callback.onCollected(true);
                }
            });
        }
    }

    /** 把不定长的原始采样等分到 N 个桶里取均值，然后做零均值单位方差归一化。 */
    private static double[] downsample(List<Float> src) {
        if (src == null || src.size() < N) {
            return null;
        }
        double max = -1;
        for (Float f : src) {
            if (f > max) {
                max = f;
            }
        }
        if (max < 0.6f) {
            return null;
        }
        double[] out = new double[N];
        int n = src.size();
        for (int i = 0; i < N; i++) {
            int from = (int) ((long) i * n / N);
            int to = Math.max(from + 1, (int) ((long) (i + 1) * n / N));
            double sum = 0;
            int c = 0;
            for (int j = from; j < to && j < n; j++) {
                sum += src.get(j);
                c++;
            }
            out[i] = c > 0 ? sum / c : 0;
        }
        normalize(out);
        return out;
    }

    private static void normalize(double[] v) {
        double mean = 0;
        for (double x : v) {
            mean += x;
        }
        mean /= v.length;
        double var = 0;
        for (double x : v) {
            double d = x - mean;
            var += d * d;
        }
        double sd = Math.sqrt(var / v.length);
        if (sd < 1e-6) {
            return;
        }
        for (int i = 0; i < v.length; i++) {
            v[i] = (v[i] - mean) / sd;
        }
    }

    /** Pearson 相关系数；两条都是归一化过的，直接均值点积即可。 */
    private static double pearson(double[] a, double[] b) {
        double n = Math.min(a.length, b.length);
        double sa = 0, sb = 0, sab = 0;
        for (int i = 0; i < n; i++) {
            sa += a[i] * a[i];
            sb += b[i] * b[i];
            sab += a[i] * b[i];
        }
        double den = Math.sqrt(sa * sb);
        return den < 1e-9 ? 0 : sab / den;
    }

    // ---------------------------------------------------------------- 模板存取

    private static String csv(double[] v) {
        if (v == null || v.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(String.format(Locale.US, "%.4f", v[i]));
        }
        return sb.toString();
    }

    public static void saveTemplate(Context c, double[] acc, double[] gyro) {
        new Settings(c).setMotionTemplate(csv(acc) + "|" + csv(gyro));
    }

    /** 读模板：返回 {acc, gyro}，兼容 v1 只有加速度的旧格式。 */
    public static double[][] loadTemplate(Context c) {
        String s = new Settings(c).motionTemplate();
        if (s == null || s.length() == 0) {
            return null;
        }
        String[] parts = s.split("\\|", -1);
        double[] acc = parse(parts[0]);
        if (acc == null) {
            return null;
        }
        double[] gyro = parts.length > 1 ? parse(parts[1]) : null;
        return new double[][]{acc, gyro};
    }

    private static double[] parse(String s) {
        if (s == null || s.length() == 0) {
            return null;
        }
        String[] parts = s.split(",");
        if (parts.length < N) {
            return null;
        }
        double[] out = new double[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) {
                out[i] = Double.parseDouble(parts[i]);
            }
        } catch (Exception e) {
            return null;
        }
        return out;
    }
}
