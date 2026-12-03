package com.lcs.parkwhere;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;

/**
 * Device heading in degrees clockwise from true north.
 *
 * Uses the rotation vector when present (it fuses accelerometer + gyro + magnetometer
 * and is far steadier than raw magnetometer maths), falls back to the classic
 * accelerometer + magnetic-field combination, and compensates for the display
 * rotation so "up" on screen really means "forward".
 */
public class Heading implements SensorEventListener {

    public interface Listener {
        void onHeading(float degrees);
    }

    private final Context ctx;
    private final SensorManager sm;
    private Listener listener;

    private Sensor rotationSensor;
    private Sensor accel;
    private Sensor magnet;

    private final float[] rv = new float[4];
    private final float[] accelVals = new float[3];
    private final float[] magVals = new float[3];
    private final float[] rotMatrix = new float[9];
    private final float[] orientation = new float[3];
    private final float[] fbR = new float[9];
    private final float[] fbI = new float[9];

    private boolean useRotation;
    private float last = Float.NaN;

    public Heading(Context c) {
        ctx = c.getApplicationContext();
        sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        if (sm != null) {
            rotationSensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            magnet = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        }
    }

    public boolean available() {
        return rotationSensor != null || (accel != null && magnet != null);
    }

    public void start(Listener l) {
        listener = l;
        if (sm == null) {
            return;
        }
        useRotation = rotationSensor != null;
        try {
            if (useRotation) {
                sm.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_GAME);
            } else if (accel != null && magnet != null) {
                sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME);
                sm.registerListener(this, magnet, SensorManager.SENSOR_DELAY_GAME);
            }
        } catch (Exception ignored) {
        }
    }

    public void stop() {
        listener = null;
        if (sm != null) {
            try {
                sm.unregisterListener(this);
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float deg = Float.NaN;
        if (useRotation && e.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            System.arraycopy(e.values, 0, rv, 0, Math.min(4, e.values.length));
            try {
                SensorManager.getRotationMatrixFromVector(rotMatrix, rv);
                SensorManager.getOrientation(rotMatrix, orientation);
                deg = (float) Math.toDegrees(orientation[0]);
            } catch (Exception ignored) {
            }
        } else if (!useRotation) {
            int type = e.sensor.getType();
            if (type == Sensor.TYPE_ACCELEROMETER) {
                System.arraycopy(e.values, 0, accelVals, 0, 3);
            } else if (type == Sensor.TYPE_MAGNETIC_FIELD) {
                System.arraycopy(e.values, 0, magVals, 0, 3);
            }
            float[] r = fbR;
            float[] i = fbI;
            if (SensorManager.getRotationMatrix(r, i, accelVals, magVals)) {
                SensorManager.getOrientation(r, orientation);
                deg = (float) Math.toDegrees(orientation[0]);
            }
        }

        if (Float.isNaN(deg)) {
            return;
        }
        deg = (deg + screenOffset() + 360f) % 360f;
        // skip micro jitter so the needle stays readable
        if (!Float.isNaN(last)) {
            float d = Math.abs(((deg - last + 540f) % 360f) - 180f);
            if (d < 0.4f) {
                return;
            }
        }
        last = deg;
        if (listener != null) {
            listener.onHeading(deg);
        }
    }

    /** Screen rotation compensation: the sensor frame is tied to the natural device axes. */
    private float screenOffset() {
        try {
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) {
                return 0f;
            }
            Display d = wm.getDefaultDisplay();
            switch (d.getRotation()) {
                case Surface.ROTATION_90:
                    return -90f;
                case Surface.ROTATION_180:
                    return 180f;
                case Surface.ROTATION_270:
                    return 90f;
                default:
                    return 0f;
            }
        } catch (Exception e) {
            return 0f;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
