package com.rois.spectroid;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.view.View;

/**
 * Spectrogram (waterfall): each frame's spectrum becomes one pixel row, newest at the top,
 * older rows scroll down. Uses the same frequency axis and mask as the spectrum plot.
 *
 * <p>When noise suppression is on, the newest rows (the "过滤区间" band, whose height equals the
 * filter window in frames) show the raw spectrum, and everything below the band's bottom line
 * shows the median-filtered result, time-aligned: the filtered rows are written half a band
 * later ({@link NoiseSuppressor#displayDelayFrames}) because the median of the window is
 * centred half a window back. The raw rows are always the untouched raw spectrum: no effect
 * (峰谷增强 etc.) is ever applied to them, only the colour scale (显示动态范围) maps them to
 * colours like any other row.</p>
 */
public class WaterfallView extends View {
    /** Waterfall height share of the spectrum + waterfall area, in percent (设置 → 瀑布图高度). */
    public static final int DEFAULT_HEIGHT_PCT = 42;
    public static final int MIN_HEIGHT_PCT = 10;
    public static final int MAX_HEIGHT_PCT = 80;

    /** Clamps a height percentage to [{@link #MIN_HEIGHT_PCT}, {@link #MAX_HEIGHT_PCT}]. */
    public static int clampHeightPct(int pct) {
        if (pct < MIN_HEIGHT_PCT) return MIN_HEIGHT_PCT;
        return Math.min(pct, MAX_HEIGHT_PCT);
    }

    private FreqAxis axis;
    private FrequencyMask mask;
    private float dbTop = -10f;
    private float dbBottom = DbFloor.DEFAULT_DB;

    private final Style.Palette pal = Style.get();
    private final int[] cmap;
    private final int bg;
    private final int maskedColor;
    private int[] rawRows; // flat rowH * rowW pixels: raw spectrum per row (coloured when recorded)
    private int[] fltRows; // flat rowH * rowW pixels: filtered spectrum per row
    private int rowW, rowH;
    private int head;    // index of the newest row; the next write goes to head - 1 (wrapping)
    private int filled;
    private int zoneRows; // height of the filter band in rows; 0 = filter off
    private int recStartAge = -1; // age (in rows) of the row marked as recording start; -1 = none
    private int recEndAge = -1;   // age (in rows) of the row marked as recording end; -1 = none
    private final Paint pDivider = new Paint();
    private final Paint pZoneLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pRecStart = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pRecEnd = new Paint(Paint.ANTI_ALIAS_FLAG);

    public WaterfallView(Context context) {
        super(context);
        cmap = Style.waterfallMap(); // palette default or the chosen fixed map (风格细节)
        bg = pal.bg;
        maskedColor = pal.waterfallMasked;
        float density = context.getResources().getDisplayMetrics().density;
        pDivider.setColor(pal.grid);
        pDivider.setStrokeWidth(1f);
        pZoneLine.setColor(pal.maskBorder);
        pZoneLine.setStrokeWidth(1f * density);
        pZoneLine.setPathEffect(new DashPathEffect(new float[]{3f * density, 3f * density}, 0));
        pRecStart.setColor(0xFF9E9E9E);
        pRecStart.setAlpha(130);
        pRecStart.setStrokeWidth(1f * density);
        pRecEnd.setColor(0xFF9E9E9E);
        pRecEnd.setAlpha(130);
        pRecEnd.setStrokeWidth(1f * density);
    }

    public void setAxis(FreqAxis axis) {
        this.axis = axis;
    }

    public void setMask(FrequencyMask mask) {
        this.mask = mask;
    }

    /**
     * Sets the colour scale used for rows recorded from now on. Rows already in the waterfall
     * keep the colours they were recorded with (history is never repainted).
     */
    public void setDbRange(float top, float bottom) {
        this.dbTop = top;
        this.dbBottom = bottom;
    }

    /** Height (in rows = frames) of the newest-rows filter band; 0 turns the band off. */
    public void setFilterZone(int rows) {
        int z = Math.max(0, Math.min(rows, rowH));
        if (z != zoneRows) {
            zoneRows = z;
            invalidate();
        }
    }

    /** Marks the newest row as the recording start (the line scrolls down with the rows). */
    public void markRecordStart() {
        recStartAge = 0;
        recEndAge = -1;
        invalidate();
    }

    /** Marks the newest row as the recording end (the line scrolls down with the rows). */
    public void markRecordEnd() {
        recEndAge = 0;
        invalidate();
    }

    public void clear() {
        head = rowH;
        filled = 0;
        recStartAge = -1;
        recEndAge = -1;
        if (rawRows != null) {
            java.util.Arrays.fill(rawRows, bg);
            java.util.Arrays.fill(fltRows, bg);
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        rowW = w;
        rowH = h;
        rawRows = new int[rowH * rowW];
        fltRows = new int[rowH * rowW];
        java.util.Arrays.fill(rawRows, bg);
        java.util.Arrays.fill(fltRows, bg);
        head = rowH;
        filled = 0;
        zoneRows = Math.min(zoneRows, rowH);
        recStartAge = -1;
        recEndAge = -1;
    }

    private int colorFor(float db) {
        float t = (db - dbBottom) / (dbTop - dbBottom);
        if (t < 0) t = 0;
        if (t > 1) t = 1;
        return cmap[(int) (t * 255f)];
    }

    /** Paints one row of pixels using the dB floor in effect right now (the row is fixed after this). */
    private void renderRow(int[] px, int row, float[] db, double binHz, int padL, int padR) {
        int base = row * rowW;
        java.util.Arrays.fill(px, base, base + rowW, bg);
        if (padR <= padL) return;
        for (int x = padL; x < padR; x++) {
            double fm0 = axis.xToFreq(x, padL, padR);
            double fm1 = axis.xToFreq(x + 1f, padL, padR);
            double fmid = (fm0 + fm1) * 0.5;
            if (mask != null && mask.isMasked(fmid)) {
                // manual bands get the grey marker; below the low cut the row just stays blank
                if (mask.isBandMasked(fmid)) px[base + x] = maskedColor;
                continue;
            }
            float v = SpectrumCore.columnValue(db, binHz, fm0, fm1);
            if (Float.isNaN(v)) continue;
            px[base + x] = colorFor(v);
        }
    }

    /**
     * Feed one frame (call on the UI thread).
     *
     * @param rawDb spectrum shown inside the filter band: the raw spectrum, never shaped
     * @param fltDb spectrum after noise suppression, already shaped in 峰谷增强 mode (shown below
     *              the band); the shaping is done on the spectrum data before it gets here
     */
    public void onSpectrum(float[] rawDb, float[] fltDb, double binHz) {
        if (rawRows == null || axis == null || rawDb == null || rowW <= 0 || rowH <= 0) return;
        if (fltDb == null) fltDb = rawDb;
        if (filled > 0) { // existing rows move down by one row (a mark at age 0 on the first frame stays)
            if (recStartAge >= 0) recStartAge++;
            if (recEndAge >= 0) recEndAge++;
            if (recStartAge >= rowH) recStartAge = -1;
            if (recEndAge >= rowH) recEndAge = -1;
        }
        float density = getResources().getDisplayMetrics().density;
        int padL = (int) (Ui.PLOT_PAD_LEFT_DP * density);
        int padR = rowW - (int) (Ui.PLOT_PAD_RIGHT_DP * density);
        head = (head - 1 + rowH) % rowH; // newest row goes above the previous ones
        renderRow(rawRows, head, rawDb, binHz, padL, padR);
        // The median of the newest zoneRows frames sits about zoneRows/2 frames back in time, so
        // the filtered row is written into the slot of that older frame. It stays hidden inside
        // the band and comes out below the band's line in step with the raw frame it belongs to
        // (without this delay the filtered rows run half a band behind and a feature seems to
        // vanish at the line and reappear later).
        int delay = NoiseSuppressor.displayDelayFrames(Math.min(zoneRows, rowH));
        renderRow(fltRows, (head + delay) % rowH, fltDb, binHz, padL, padR);
        if (filled < rowH) filled++;
        invalidate();
    }

    /** Draws rows by age (0 = newest) from a ring buffer; age a is drawn at screen row dstY + a. */
    private void drawRows(Canvas canvas, int[] buf, int startAge, int count, int dstY) {
        if (count <= 0 || rowW <= 0) return;
        int startIdx = (head + startAge) % rowH;
        int first = Math.min(count, rowH - startIdx);
        canvas.drawBitmap(buf, startIdx * rowW, rowW, 0, dstY, rowW, first, true, null);
        int rest = count - first;
        if (rest > 0) {
            canvas.drawBitmap(buf, 0, rowW, 0, dstY + first, rowW, rest, true, null);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (rawRows == null) return;
        canvas.drawColor(bg);
        int n = filled;
        int z = Math.min(zoneRows, n);
        // newest rows inside the filter band: raw values
        if (z > 0) drawRows(canvas, rawRows, 0, z, 0);
        // everything below the band: filtered values
        if (n > z) drawRows(canvas, fltRows, z, n - z, z);
        if (zoneRows > 0 && zoneRows < rowH) {
            // dashed line marking the bottom of the filter band (no text label)
            canvas.drawLine(0, zoneRows, getWidth(), zoneRows, pZoneLine);
        }
        if (recStartAge >= 0 && recStartAge < filled && recStartAge < rowH) {
            float y = recStartAge + 0.5f;
            canvas.drawLine(0, y, getWidth(), y, pRecStart);
        }
        if (recEndAge >= 0 && recEndAge < filled && recEndAge < rowH) {
            float y = recEndAge + 0.5f;
            canvas.drawLine(0, y, getWidth(), y, pRecEnd);
        }
        canvas.drawLine(0, 0, getWidth(), 0, pDivider);
    }
}
