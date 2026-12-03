package com.lcs.parkwhere;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * Interactive car-finder compass, supporting both compact card mode and full-screen
 * AirTag-style finder mode, plus dark/light theme palettes and ±15° alignment glow.
 */
public class CompassView extends View {

    public interface OnAlignedListener {
        void onAlignedChanged(boolean aligned);
    }

    private static final float NO_VALUE = Float.NaN;
    private static final float ALIGN_DEG = 15f;

    private final Paint dialPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hubPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path needle = new Path();

    private float heading = NO_VALUE;
    private float carBearing = NO_VALUE;
    private float shownHeading = NO_VALUE;
    private boolean darkTheme = true;
    private boolean aligned = false;
    private OnAlignedListener alignedListener;

    public CompassView(Context c) {
        super(c);
        init();
    }

    public CompassView(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    public CompassView(Context c, AttributeSet a, int defStyle) {
        super(c, a, defStyle);
        init();
    }

    private void init() {
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
        ringPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStyle(Paint.Style.STROKE);
        needlePaint.setStyle(Paint.Style.FILL);
        hubPaint.setStyle(Paint.Style.FILL);
    }

    public void setDarkTheme(boolean dark) {
        if (darkTheme != dark) {
            darkTheme = dark;
            invalidate();
        }
    }

    public void setOnAlignedListener(OnAlignedListener l) {
        alignedListener = l;
    }

    public boolean isAligned() {
        return aligned;
    }

    /** Feed sensor azimuth; smooths across 0/360 and always invalidates on first fix. */
    public void setHeading(float deg) {
        if (Float.isNaN(deg)) {
            return;
        }
        float d = ((deg % 360f) + 360f) % 360f;
        boolean first = Float.isNaN(shownHeading);
        if (first) {
            shownHeading = d;
        } else {
            float delta = d - shownHeading;
            while (delta > 180f) {
                delta -= 360f;
            }
            while (delta < -180f) {
                delta += 360f;
            }
            float k = Math.min(0.38f, Math.max(0.08f, Math.abs(delta) / 55f));
            shownHeading = (shownHeading + delta * k + 360f) % 360f;
        }
        heading = shownHeading;
        updateAligned();
        if (first || Math.abs(Geo.relativeAngle(d, shownHeading)) > 0.25f) {
            invalidate();
        }
    }

    public void setCarBearing(float deg) {
        carBearing = deg;
        updateAligned();
        invalidate();
    }

    public void clearBearing() {
        carBearing = NO_VALUE;
        updateAligned();
        invalidate();
    }

    private void updateAligned() {
        boolean now = !Float.isNaN(carBearing) && !Float.isNaN(heading)
                && Math.abs(Geo.relativeAngle(carBearing, heading)) <= ALIGN_DEG;
        if (now != aligned) {
            aligned = now;
            if (alignedListener != null) {
                alignedListener.onAlignedChanged(aligned);
            }
            invalidate();
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) {
            return;
        }
        float cx = w / 2f, cy = h / 2f;
        float r = Math.min(w, h) / 2f - dp(2.5f);
        boolean large = r > dp(70f);

        int dialTop = darkTheme ? 0xFF222C38 : 0xFFFFFFFF;
        int dialBot = darkTheme ? 0xFF11161D : 0xFFE9EFF6;
        int accent = darkTheme ? 0xFF3DDC97 : 0xFF0FA968;
        int ringCol = aligned ? accent : (darkTheme ? 0x33FFFFFF : 0x260F172A);
        int tickCard = darkTheme ? 0xCCEAF3FF : 0xCC0F172A;
        int tickMaj = darkTheme ? 0x77EAF3FF : 0x660F172A;
        int tickMin = darkTheme ? 0x3DEAF3FF : 0x2E0F172A;
        int letterCol = darkTheme ? 0x99EAF3FF : 0xAA334155;

        // Alignment outer glow ring
        if (aligned) {
            glowPaint.setStrokeWidth(dp(large ? 6f : 3.5f));
            glowPaint.setColor(darkTheme ? 0x443DDC97 : 0x380FA968);
            c.drawCircle(cx, cy, r, glowPaint);
        }

        // Dial body
        dialPaint.setShader(new RadialGradient(cx, cy - r * 0.35f, r * 1.35f,
                dialTop, dialBot, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, dialPaint);
        dialPaint.setShader(null);

        ringPaint.setStrokeWidth(dp(aligned ? 2f : 1.1f));
        ringPaint.setColor(ringCol);
        c.drawCircle(cx, cy, r, ringPaint);

        float rot = Float.isNaN(heading) ? 0f : -heading;

        c.save();
        c.rotate(rot, cx, cy);

        float outer = r - dp(large ? 8f : 5f);
        for (int i = 0; i < 72; i++) {
            float deg = i * 5f;
            boolean major = i % 6 == 0;
            boolean cardinal = i % 18 == 0;
            tickPaint.setStrokeWidth(cardinal ? dp(large ? 2.4f : 2f) : (major ? dp(1.4f) : dp(1f)));
            tickPaint.setColor(cardinal ? tickCard : (major ? tickMaj : tickMin));
            float len = cardinal ? dp(large ? 12f : 8f) : (major ? dp(large ? 8f : 6f) : dp(3.5f));
            double rad = Math.toRadians(deg);
            float sx = cx + (float) Math.sin(rad) * outer;
            float sy = cy - (float) Math.cos(rad) * outer;
            float ex = cx + (float) Math.sin(rad) * (outer - len);
            float ey = cy - (float) Math.cos(rad) * (outer - len);
            c.drawLine(sx, sy, ex, ey, tickPaint);
        }

        textPaint.setTextSize(dp(large ? 14f : 9.5f));
        float labelR = r - dp(large ? 28f : 18f);
        drawCardinal(c, cx, cy, labelR, 0f, "N", accent);
        drawCardinal(c, cx, cy, labelR, 90f, "E", letterCol);
        drawCardinal(c, cx, cy, labelR, 180f, "S", letterCol);
        drawCardinal(c, cx, cy, labelR, 270f, "W", letterCol);

        c.restore();

        if (!Float.isNaN(carBearing)) {
            float ang = carBearing - (Float.isNaN(heading) ? 0f : heading);
            c.save();
            c.rotate(ang, cx, cy);

            float tipY = cy - r * (large ? 0.62f : 0.66f);
            float tailY = cy + dp(large ? 10f : 2f);
            float halfW = dp(large ? 16f : 6.5f);
            needle.reset();
            needle.moveTo(cx, tipY);
            needle.lineTo(cx + halfW, tailY);
            needle.lineTo(cx, tailY - dp(large ? 10f : 4f));
            needle.lineTo(cx - halfW, tailY);
            needle.close();

            int gradTop = aligned ? 0xFF8CFFCE : 0xFF7BF0BF;
            int gradBot = darkTheme ? 0xFF2BC98A : 0xFF0FA968;
            needlePaint.setShader(new LinearGradient(cx, tipY, cx, tailY,
                    gradTop, gradBot, Shader.TileMode.CLAMP));
            c.drawPath(needle, needlePaint);
            needlePaint.setShader(null);
            needlePaint.setStyle(Paint.Style.STROKE);
            needlePaint.setStrokeWidth(dp(large ? 1.5f : 1f));
            needlePaint.setColor(darkTheme ? 0xCC062018 : 0x88064E3B);
            c.drawPath(needle, needlePaint);
            needlePaint.setStyle(Paint.Style.FILL);

            c.restore();
        }

        hubPaint.setColor(darkTheme ? 0xFF0E141B : 0xFFFFFFFF);
        c.drawCircle(cx, cy, dp(large ? 9f : 5.5f), hubPaint);
        hubPaint.setColor(accent);
        c.drawCircle(cx, cy, dp(large ? 5f : 3.2f), hubPaint);

        if (Float.isNaN(heading) && Float.isNaN(carBearing)) {
            textPaint.setColor(darkTheme ? 0x66EAF3FF : 0x88475569);
            textPaint.setTextSize(dp(large ? 12f : 9f));
            c.drawText("无罗盘", cx, cy + r * 0.55f, textPaint);
        }
    }

    private void drawCardinal(Canvas c, float cx, float cy, float labelR, float deg, String label, int color) {
        double rad = Math.toRadians(deg);
        float x = cx + (float) Math.sin(rad) * labelR;
        float y = cy - (float) Math.cos(rad) * labelR + dp(3.4f);
        textPaint.setColor(color);
        c.drawText(label, x, y, textPaint);
    }
}
