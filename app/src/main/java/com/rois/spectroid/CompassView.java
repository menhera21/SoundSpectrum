package com.rois.spectroid;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * Horizontal compass strip (120° wide): the scale scrolls with the device heading. The current
 * heading is the center of the screen; there is no degree readout or special pointer — the
 * center is marked by a tick the same size as the shortest (minor) scale tick, in its own color
 * (white by default, configurable in the custom style; warning color when accuracy is low).
 */
public class CompassView extends View {
    private static final String[] NAMES = {"北", "东北", "东", "东南", "南", "西南", "西", "西北"};

    private final Paint pTick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pMinor = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pMarker = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pMessage = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Style.Palette pal = Style.get();
    private float azimuth;
    private boolean lowAccuracy;
    private String message; // non-null: draw this centered instead of the strip (e.g. 无方位传感器)
    private float density;
    private float scaleDensity;
    private boolean angleLabels; // false = 方位（北、东北…），true = 角度（0°、45°…）

    public CompassView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        scaleDensity = context.getResources().getDisplayMetrics().scaledDensity;
        pTick.setColor(pal.compassTick);
        pTick.setStrokeWidth(1.2f * density);
        pMinor.setColor(pal.compassMinor);
        pMinor.setStrokeWidth(1f * density);
        pLabel.setColor(pal.compassLabel);
        pLabel.setTextAlign(Paint.Align.CENTER);
        pLabel.setTextSize(10.5f * scaleDensity);
        pMarker.setStrokeWidth(1f * density);
        pMessage.setColor(pal.textFaint);
        pMessage.setTextAlign(Paint.Align.CENTER);
        pMessage.setTextSize(11.5f * scaleDensity);
    }

    public void setAzimuth(float deg) {
        azimuth = ((deg % 360f) + 360f) % 360f;
        invalidate();
    }

    /** True = label the major ticks with degrees (0°、45°…) instead of 方位 (北、东北…). */
    public void setAngleLabels(boolean angle) {
        angleLabels = angle;
        invalidate();
    }

    /** True = sensor accuracy is low: the center tick switches to the warning color. */
    public void setLowAccuracy(boolean low) {
        lowAccuracy = low;
        invalidate();
    }

    /** Replaces the strip with a centered message (null = draw the strip). */
    public void setMessage(String text) {
        message = text;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        canvas.drawColor(pal.panel);
        if (message != null) {
            float baseline = h / 2f - (pMessage.ascent() + pMessage.descent()) / 2f;
            canvas.drawText(message, cx, baseline, pMessage);
            return;
        }

        float spanDeg = 120f;
        float pxPerDeg = w / spanDeg;
        float tickTop = 2f * density;
        float majorLen = 8f * density;
        float minorLen = 4.5f * density;

        for (int deg = 0; deg < 360; deg += 15) {
            float delta = ((deg - azimuth + 540f) % 360f) - 180f;
            if (Math.abs(delta) > spanDeg / 2f + 2f) continue;
            float x = cx + delta * pxPerDeg;
            boolean major = deg % 45 == 0;
            float len = major ? majorLen : minorLen;
            canvas.drawLine(x, tickTop, x, tickTop + len, major ? pTick : pMinor);
            if (major) {
                String text;
                if (angleLabels) {
                    text = deg + "°";
                    pLabel.setColor(pal.compassLabel);
                } else {
                    // cardinals slightly brighter than intercardinals
                    boolean cardinal = deg % 90 == 0;
                    pLabel.setColor(cardinal ? pal.compassLabel : pal.compassLabelDim);
                    text = Str.s(NAMES[deg / 45]);
                }
                pLabel.setFakeBoldText(deg == 0);
                canvas.drawText(text, x, tickTop + majorLen + 14f * scaleDensity, pLabel);
            }
        }

        // center marker: same shape as the shortest ticks, own color (warn color when accuracy is low)
        pMarker.setColor(lowAccuracy ? pal.warn : pal.compassCenter);
        canvas.drawLine(cx, tickTop, cx, tickTop + minorLen, pMarker);
    }
}
