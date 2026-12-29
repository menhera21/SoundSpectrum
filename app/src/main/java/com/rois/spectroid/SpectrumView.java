package com.rois.spectroid;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Real-time amplitude spectrum plot with dB grid, log/linear frequency axis, pinch zoom, drag pan,
 * masked bands, peak labels, cursor/selection and tap-to-select.
 */
public class SpectrumView extends View {
    private final float density;
    private final float scaleDensity;
    private final Style.Palette pal = Style.get();

    private float padL, padR, padT, padB; // plot rectangle

    private FreqAxis axis;
    private FrequencyMask mask;

    private float[] db;          // reference to the UI-owned spectrum buffer
    private double binHz = 1;
    private List<PeakFinder.Peak> peaks = Collections.emptyList();
    private boolean showPeaks = true;
    private boolean peakUnit = false; // show " Hz" after the frequency in peak labels
    private boolean peakDb = false;   // also show the peak's level in dB: "115 Hz -92 dB"
    /** Log-axis tick schemes (设置 → 对数轴刻度). */
    public static final int LOG_TICKS_125 = 0;    // classic 1-2-5 (20, 50, 100, 200, 500 ...)
    public static final int LOG_TICKS_RENARD = 1; // ISO 3 / ISO 266 preferred numbers R20 / R10
    private int logTickMode = LOG_TICKS_125;
    /** Split the 1-2 band of every decade (100-200, 1k-2k ...) into 10 grid steps. */
    private boolean logSubdivide12 = true;
    private float dbTop = -10f;
    private float dbBottom = DbFloor.DEFAULT_DB;

    private final Paint pBg = new Paint();
    private final Paint pGrid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGridMinor = new Paint();
    private final Paint pGridAxis = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int axisLevel = Style.axisLevel();
    private final Paint pAxisText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pMaskFill = new Paint();
    private final Paint pHatch = new Paint();
    private final Paint pMaskBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pMaskText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pPeakLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pPeakBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pHint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pCenter = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path linePath = new Path();
    private final Path fillPath = new Path();
    private final RectF tmpRect = new RectF();

    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;

    public SpectrumView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        scaleDensity = context.getResources().getDisplayMetrics().scaledDensity;
        setBackgroundColor(pal.bg);

        // 网格亮度：暗 = 网格线朝背景色减淡；隐藏 = 不画整条网格线（刻度短线和标签仍在）
        boolean dimGrid = Style.gridLevel() == Style.GRID_DIM;
        int gridColor = dimGrid ? mix(pal.bg, pal.grid, 0.45f) : pal.grid;
        pGrid.setColor(gridColor);
        pGrid.setStrokeWidth(1f);
        pGridMinor.setColor(dimGrid ? mix(pal.bg, pal.gridMinor, 0.45f) : pal.gridMinor);
        pGridMinor.setStrokeWidth(1f);
        // 有数值的纵轴参考线（频率主刻度）：亮度独立于网格亮度配置（自定义风格可选 标准 / 暗 / 关闭）
        float axisMix = axisLevel == Style.AXIS_DIM ? 0.12f : 0.25f;
        pGridAxis.setColor(mix(pal.grid, pal.axisText, axisMix));
        pGridAxis.setStrokeWidth(0.5f * density);
        pAxisText.setColor(pal.axisText);
        pAxisText.setTextSize(9.5f * scaleDensity);
        pLine.setColor(pal.accent);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeWidth(Style.curveStrokeDp() * density);
        pLine.setStrokeJoin(Paint.Join.ROUND);
        pFill.setStyle(Paint.Style.FILL);
        pMaskFill.setColor(pal.maskFill);
        pHatch.setColor(pal.maskHatch);
        pHatch.setStrokeWidth(1f);
        pMaskBorder.setColor(pal.maskBorder);
        pMaskBorder.setStyle(Paint.Style.STROKE);
        pMaskBorder.setStrokeWidth(1f * density);
        pMaskBorder.setPathEffect(new DashPathEffect(new float[]{4f * density, 4f * density}, 0));
        pMaskText.setColor(pal.maskText);
        pMaskText.setTextSize(9f * scaleDensity);
        pPeakLabel.setColor(Style.peakColor());
        pPeakLabel.setTextSize(9.5f * scaleDensity);
        pPeakBg.setColor(pal.peakBg);
        pPeakBg.setStyle(Paint.Style.FILL);
        pHint.setColor(pal.axisText);
        pHint.setTextSize(9f * scaleDensity);
        pHint.setTextAlign(Paint.Align.RIGHT);
        pCenter.setColor(pal.axisText);
        pCenter.setTextSize(13f * scaleDensity);
        pCenter.setTextAlign(Paint.Align.CENTER);

        scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        if (db == null || axis == null) return false;
                        double pivot = axis.xToFreq(detector.getFocusX(), padL, padR);
                        axis.zoomBy(1.0 / detector.getScaleFactor(), pivot);
                        invalidate();
                        return true;
                    }
                });

        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
                if (db == null || axis == null) return false;
                if (e2.getPointerCount() > 1 || scaleDetector.isInProgress()) return false;
                float plotW = padR - padL;
                if (plotW <= 0) return false;
                // distanceX > 0 means the finger moved left -> view should move to higher frequencies
                axis.panByU(distanceX * axis.spanU() / plotW);
                invalidate();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (axis == null) return false;
                axis.reset();
                invalidate();
                return true;
            }
        });
    }

    public void setAxis(FreqAxis axis) {
        this.axis = axis;
    }

    public void setMask(FrequencyMask mask) {
        this.mask = mask;
    }

    public void setData(float[] db, double binHz) {
        this.db = db;
        this.binHz = binHz;
    }

    public void clearData() {
        this.db = null;
        this.peaks = Collections.emptyList();
        invalidate();
    }

    public void setPeaks(List<PeakFinder.Peak> peaks) {
        this.peaks = peaks != null ? peaks : Collections.emptyList();
    }

    public void setShowPeaks(boolean show) {
        this.showPeaks = show;
    }

    public void setShowPeakUnit(boolean show) {
        this.peakUnit = show;
    }

    public void setShowPeakDb(boolean show) {
        this.peakDb = show;
    }

    /** Selects how the log frequency axis picks its tick values ({@link #LOG_TICKS_125} or {@link #LOG_TICKS_RENARD}). */
    public void setLogTickMode(int mode) {
        if (mode != LOG_TICKS_125 && mode != LOG_TICKS_RENARD) mode = LOG_TICKS_125;
        if (mode == logTickMode) return;
        logTickMode = mode;
        invalidate();
    }

    /** 10-step subdivision of the 1-2 band of each decade (100-200, 1k-2k ...) on the log axis. */
    public void setLogSubdivide12(boolean on) {
        if (on == logSubdivide12) return;
        logSubdivide12 = on;
        invalidate();
    }

    public void setDbRange(float top, float bottom) {
        this.dbTop = top;
        this.dbBottom = bottom;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        padL = Ui.PLOT_PAD_LEFT_DP * density;
        padR = w - Ui.PLOT_PAD_RIGHT_DP * density;
        padT = 8f * density;
        padB = h - 20f * density;
        pFill.setShader(new LinearGradient(0, padT, 0, padB, pal.fillTop, pal.fillBottom, Shader.TileMode.CLAMP));
    }

    private float freqToX(double f) {
        return axis.freqToX(f, padL, padR);
    }

    private float dbToY(float v) {
        // values below the floor are not clamped to it: the path is clipped at padB when drawn, so
        // a bin pushed far below the floor (峰谷增强 高) makes the curve cross the bottom edge
        // right next to its peak — the peak is drawn as a thin vertical line instead of a triangle
        if (v > dbTop) v = dbTop;
        return padT + (dbTop - v) / (dbTop - dbBottom) * (padB - padT);
    }

    @SuppressLint("DrawAllocation")
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(pal.bg);
        if (db == null || axis == null || padR <= padL) {
            canvas.drawText(Str.s("等待音频…"), getWidth() / 2f, getHeight() / 2f, pCenter);
            return;
        }
        drawGrid(canvas);
        drawSpectrum(canvas);
        drawMasks(canvas);
        if (showPeaks) drawPeaks(canvas);
        if (axis.isZoomed()) {
            canvas.drawText(Str.s("已放大 · 双指缩放 · 双击还原"), padR - 4f * density, padT + 11f * density, pHint);
        }
    }

    private void drawGrid(Canvas canvas) {
        boolean lines = Style.gridLevel() != Style.GRID_OFF;
        // horizontal dB lines every 10 dB, labelled with their true value (the top line is dbTop)
        for (float v = dbTop; v >= dbBottom - 0.01f; v -= 10f) {
            float y = dbToY(v);
            if (lines) canvas.drawLine(padL, y, padR, y, pGrid);
            pAxisText.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(String.valueOf(Math.round(v)), padL - 4f * density, y + 3.5f * density, pAxisText);
        }
        if (lines) canvas.drawLine(padL, padB, padR, padB, pGrid);

        double lo = axis.getLowFreq();
        double hi = axis.getHighFreq();
        pAxisText.setTextAlign(Paint.Align.CENTER);
        if (axis.isLog()) {
            drawLogTicks(canvas, lo, hi);
        } else {
            drawLinearTicks(canvas, lo, hi);
        }
        pAxisText.setTextAlign(Paint.Align.RIGHT);
    }

    /** Minimum distance (dp) between ticks of the fine uniform-step grid (zoomed-in views). */
    private static final double MIN_TICK_GAP_DP = 22.0;
    /** Clearance (dp) kept between the measured edges of two neighbouring tick labels. */
    private static final double LABEL_GAP_DP = 3.0;
    /** Fine log-axis steps in mantissa units, finest first (used once zoomed in). */
    private static final double[] LOG_FINE_STEPS = {0.002, 0.005, 0.01, 0.02, 0.05, 0.1, 0.2, 0.5, 1.0};
    /**
     * Preferred-number (Renard) series of ISO 3, used for the frequency axis of multi-decade
     * views: every neighbouring pair has the same ratio (10^(1/20) for R20 ≈ 1/6 octave,
     * 10^(1/10) for R10 ≈ 1/3 octave — R10 is also the ISO 266 1/3-octave band-centre series).
     * The classic decimal 1-2-5 series is the coarsest fallback.
     */
    private static final double[] RENARD_R20 = {1.0, 1.12, 1.25, 1.4, 1.6, 1.8, 2.0, 2.24, 2.5,
            2.8, 3.15, 3.55, 4.0, 4.5, 5.0, 5.6, 6.3, 7.1, 8.0, 9.0};
    private static final double[] RENARD_R10 = {1.0, 1.25, 1.6, 2.0, 2.5, 3.15, 4.0, 5.0, 6.3, 8.0};
    private static final double[] DEC_125 = {1.0, 2.0, 5.0};
    private static final double[] DEC_1 = {1.0};
    private static final double[][] SERIES_RENARD = {RENARD_R20, RENARD_R10, DEC_125, DEC_1};
    private static final double[][] SERIES_125 = {DEC_125, DEC_1};

    private void drawLogTicks(Canvas canvas, double lo, double hi) {
        double plotW = padR - padL;
        if (plotW <= 0 || hi <= lo * 1.0001) return;
        boolean only125 = logTickMode == LOG_TICKS_125;
        // Zoomed-in views: pick the finest uniform "nice" step whose ticks stay
        // MIN_TICK_GAP_DP apart (e.g. every 1 Hz or every 5 Hz). In 1-2-5 mode only ticks that
        // are multiples of 5 Hz are kept (20, 25, 30 ... or 100, 105, 110 ...).
        double dpPerDec = plotW / density / Math.log10(hi / lo);
        double fineStep = 0;
        List<Double> fine = null;
        for (double s : LOG_FINE_STEPS) {
            // even the widest possible gap between neighbours of this step is too narrow
            if (dpPerDec * Math.log10(1.0 + s) < MIN_TICK_GAP_DP) continue;
            List<Double> tv = logTicks(lo, hi, s);
            if (only125) tv = multiplesOf5(tv);
            boolean ok = only125
                    ? (tv.size() >= 2 && minGapDp(tv) >= MIN_TICK_GAP_DP)
                    : (tv.size() < 2 || minGapDp(tv) >= MIN_TICK_GAP_DP);
            if (ok) {
                fineStep = s;
                fine = tv;
                break;
            }
        }
        if (fine != null) {
            double step125 = 0;
            if (only125) {
                // after filtering the ticks are no longer at the raw fine step: label by their own spacing
                step125 = Double.MAX_VALUE;
                for (int i = 1; i < fine.size(); i++) {
                    double d = fine.get(i) - fine.get(i - 1);
                    if (d > 1e-9 && d < step125) step125 = d;
                }
            }
            for (int i = 0; i < fine.size(); i++) {
                double v = fine.get(i);
                double decade = Math.pow(10.0, Math.floor(Math.log10(v) + 1e-9));
                drawFreqTick(canvas, v, tickLabel(v, only125 ? step125 : fineStep * decade), true);
            }
            return;
        }
        // Multi-decade views: equal-ratio series, finest first (R20 -> R10 -> 1-2-5 -> decades,
        // or just 1-2-5 -> decades in 1-2-5 mode); take the first whose labels all fit side by side.
        double[][] series = only125 ? SERIES_125 : SERIES_RENARD;
        int k0 = (int) Math.floor(Math.log10(lo));
        int k1 = (int) Math.floor(Math.log10(hi));
        // Full log-paper grid: every integer multiple 1..9 of each decade gets a faint vertical
        // line, independent of which ticks get labels (the labelled ticks are drawn on top).
        boolean sub12 = logSubdivide12 && dpPerDec * Math.log10(2.0) >= 40.0;
        for (int k = k0; k <= k1; k++) {
            double base = Math.pow(10.0, k);
            for (int m = 1; m <= 9; m++) {
                double v = m * base;
                if (v < lo * 0.999 || v > hi * 1.001) continue;
                drawFreqTick(canvas, v, null, false);
            }
            if (sub12) {
                // the 1-2 band (100-200, 1k-2k ...) is the widest cell of the decade: split it
                // into 10 equal steps (110, 120 ... 190) so it is as dense as the lower decades
                // (skipped on very wide views where the bands are too narrow for it)
                for (int i = 1; i <= 9; i++) {
                    double v = base * (1.0 + i * 0.1);
                    if (v < lo * 0.999 || v > hi * 1.001) continue;
                    drawFreqTick(canvas, v, null, false);
                }
            }
        }
        for (int si = 0; si < series.length; si++) {
            double[] mantissas = series[si];
            List<Double> vals = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            for (int k = k0; k <= k1; k++) {
                for (int i = 0; i < mantissas.length; i++) {
                    double m = mantissas[i];
                    double v = m * Math.pow(10.0, k);
                    if (v < 1000.0) {
                        // below 1 kHz use whole Hz only (31.5 -> 32), no decimal labels
                        v = Math.rint(v);
                        if (v < lo * 0.999 || v > hi * 1.001) continue;
                        vals.add(v);
                        labels.add(String.format(Locale.US, "%.0f", v));
                        continue;
                    }
                    if (v < lo * 0.999 || v > hi * 1.001) continue;
                    vals.add(v);
                    labels.add(renardLabel(m, k));
                }
            }
            if (vals.size() >= 2 && labelsFit(vals, labels)) {
                if (sub12) {
                    // also label the middle of the subdivided 1-2 band (150, 1.5k ...) when it
                    // still fits between the other labels
                    List<Double> v2 = new ArrayList<>(vals);
                    List<String> l2 = new ArrayList<>(labels);
                    for (int k = k0; k <= k1; k++) {
                        double v = 1.5 * Math.pow(10.0, k);
                        if (v < lo * 0.999 || v > hi * 1.001) continue;
                        int pos = 0;
                        while (pos < v2.size() && v2.get(pos) < v) pos++;
                        if (pos > 0 && Math.abs(v2.get(pos - 1) - v) < 1e-6) continue;
                        String lab = v < 1000.0 ? String.format(Locale.US, "%.0f", v)
                                : renardLabel(1.5, k);
                        v2.add(pos, v);
                        l2.add(pos, lab);
                    }
                    if (labelsFit(v2, l2)) {
                        vals = v2;
                        labels = l2;
                    }
                }
                for (int i = 0; i < vals.size(); i++) {
                    drawFreqTick(canvas, vals.get(i), labels.get(i), true);
                }
                return;
            }
        }
    }

    /** Keeps only the ticks that are whole multiples of 5 Hz. */
    private static List<Double> multiplesOf5(List<Double> vals) {
        List<Double> out = new ArrayList<>();
        for (int i = 0; i < vals.size(); i++) {
            double v = vals.get(i);
            if (Math.abs(v / 5.0 - Math.rint(v / 5.0)) < 1e-6) out.add(v);
        }
        return out;
    }

    /** True when no two neighbouring labels overlap (measured text widths + LABEL_GAP_DP). */
    private boolean labelsFit(List<Double> vals, List<String> labels) {
        float pad = (float) (LABEL_GAP_DP * density);
        for (int i = 1; i < vals.size(); i++) {
            float gap = freqToX(vals.get(i)) - freqToX(vals.get(i - 1));
            float half = (pAxisText.measureText(labels.get(i - 1))
                    + pAxisText.measureText(labels.get(i))) * 0.5f;
            if (gap < half + pad) return false;
        }
        return true;
    }

    /** Label for a Renard mantissa m × 10^k: 1.25 × 100 -> "125", 1.6 × 1000 -> "1.6k". */
    private static String renardLabel(double m, int k) {
        int dec = mantissaDecimals(m);
        if (k >= 3) {
            int d = Math.max(0, dec - (k - 3));
            return trimZeros(String.format(Locale.US, "%." + d + "f",
                    m * Math.pow(10.0, k - 3))) + "k";
        }
        int d = Math.max(0, dec - k);
        return trimZeros(String.format(Locale.US, "%." + d + "f", m * Math.pow(10.0, k)));
    }

    private static int mantissaDecimals(double m) {
        if (Math.abs(m - Math.rint(m)) < 1e-6) return 0;
        if (Math.abs(m * 10.0 - Math.rint(m * 10.0)) < 1e-6) return 1;
        return 2;
    }

    private static String trimZeros(String s) {
        if (s.indexOf('.') >= 0) {
            int end = s.length();
            while (end > 0 && s.charAt(end - 1) == '0') end--;
            if (end > 0 && s.charAt(end - 1) == '.') end--;
            s = s.substring(0, end);
        }
        return s;
    }

    /** Tick values in [lo, hi] at the given mantissa step (e.g. 0.5 -> 1.0, 1.5, ... 9.5 per decade). */
    private static List<Double> logTicks(double lo, double hi, double step) {
        List<Double> out = new ArrayList<>();
        int k0 = (int) Math.floor(Math.log10(lo));
        int k1 = (int) Math.floor(Math.log10(hi));
        int mStart = (int) Math.ceil(1.0 / step - 1e-9);
        int mEnd = (int) Math.floor(9.999999 / step);
        for (int k = k0; k <= k1; k++) {
            double stepHz = step * Math.pow(10.0, k);
            for (int m = mStart; m <= mEnd; m++) {
                double v = m * stepHz;
                if (v < lo * 0.999 || v > hi * 1.001) continue;
                out.add(v);
            }
        }
        return out;
    }

    private double minGapDp(List<Double> vals) {
        double min = Double.MAX_VALUE;
        for (int i = 1; i < vals.size(); i++) {
            double gap = Math.abs(freqToX(vals.get(i)) - freqToX(vals.get(i - 1))) / density;
            if (gap < min) min = gap;
        }
        return min;
    }

    private void drawLinearTicks(Canvas canvas, double lo, double hi) {
        double span = hi - lo;
        if (span <= 0) return;
        double[] steps = {1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000};
        double step = steps[steps.length - 1];
        for (double s : steps) {
            if (span / s <= 7) {
                step = s;
                break;
            }
        }
        double start = Math.ceil(lo / step - 1e-9) * step;
        for (double t = start; t <= hi + 1e-6; t += step) {
            drawFreqTick(canvas, t, tickLabel(t, step), true);
        }
    }

    private void drawFreqTick(Canvas canvas, double freq, String label, boolean major) {
        float x = freqToX(freq);
        boolean lines = Style.gridLevel() != Style.GRID_OFF;
        if (major) {
            // 纵轴参考线单独受自己的亮度配置控制，网格隐藏时仍按配置显示；
            // 最左 / 最右两条（绘图区边界）保持普通网格线
            boolean edge = x - padL < 1f || padR - x < 1f;
            boolean strong = axisLevel != Style.AXIS_OFF && !edge;
            if (strong) {
                canvas.drawLine(x, padT, x, padB, pGridAxis);
            } else if (lines) {
                canvas.drawLine(x, padT, x, padB, pGrid);
            }
            canvas.drawLine(x, padB, x, padB + 4f * density, pGrid);
            canvas.drawText(label, x, padB + 14f * density, pAxisText);
        } else {
            // unlabelled ticks get a faint grid line and a short tick mark
            if (lines) canvas.drawLine(x, padT, x, padB, pGridMinor);
            canvas.drawLine(x, padB, x, padB + 2.5f * density, pGridMinor);
        }
    }

    /** Compact axis label: 20 / 150 / 205 / 20.5 / 1k / 1.5k / 20k. */
    private static String tickLabel(double v, double stepHz) {
        double scale = v >= 999.5 ? 1000.0 : 1.0;
        double vv = v / scale;
        double ss = stepHz / scale;
        String s;
        if (ss >= 0.999) {
            s = String.format(Locale.US, "%.0f", vv);
        } else {
            int dec = (int) Math.ceil(-Math.log10(ss) - 1e-9);
            if (dec < 0) dec = 0;
            if (dec > 3) dec = 3;
            s = String.format(Locale.US, "%." + dec + "f", vv);
            if (s.indexOf('.') >= 0) {
                int end = s.length();
                while (end > 0 && s.charAt(end - 1) == '0') end--;
                if (end > 0 && s.charAt(end - 1) == '.') end--;
                s = s.substring(0, end);
            }
        }
        return scale > 1.0 ? s + "k" : s;
    }

    /**
     * Draws the spectrum curve from {@link #db} (which is already shaped in 峰谷增强 mode: the
     * shaping is done on the spectrum data before it is handed to the view).
     */
    private void drawSpectrum(Canvas canvas) {
        int plotW = (int) (padR - padL);
        if (plotW <= 0) return;
        linePath.reset();
        fillPath.reset();
        boolean inSeg = false;
        float lastX = 0, lastY = 0;
        for (int px = 0; px < plotW; px++) {
            float x = padL + px;
            double fm0 = axis.xToFreq(x, padL, padR);
            double fm1 = axis.xToFreq(x + 1f, padL, padR);
            double fmid = (fm0 + fm1) * 0.5;
            boolean masked = mask != null && mask.isMasked(fmid);
            float v = masked ? Float.NaN : SpectrumCore.columnValue(db, binHz, fm0, fm1);
            if (Float.isNaN(v)) {
                if (inSeg) {
                    fillPath.lineTo(lastX, padB);
                    fillPath.close();
                    inSeg = false;
                }
                continue;
            }
            float y = dbToY(v);
            if (!inSeg) {
                fillPath.moveTo(x, padB);
                fillPath.lineTo(x, y);
                linePath.moveTo(x, y);
                inSeg = true;
            } else {
                fillPath.lineTo(x, y);
                linePath.lineTo(x, y);
            }
            lastX = x;
            lastY = y;
        }
        if (inSeg) {
            fillPath.lineTo(lastX, padB);
            fillPath.close();
        }
        canvas.save();
        canvas.clipRect(padL, padT - 2f * density, padR, padB);
        if (Style.curveFill()) canvas.drawPath(fillPath, pFill);
        canvas.drawPath(linePath, pLine);
        canvas.restore();
    }

    private void drawMasks(Canvas canvas) {
        if (mask == null) return;
        // The low cut is not drawn as a placeholder block: below the cutoff the curve simply
        // stops and the area keeps the plain plot background, as if the mic had no response there.
        for (int i = 0; i < mask.bands.size(); i++) {
            FrequencyMask.Band b = mask.bands.get(i);
            float xa = freqToX(b.lo);
            float xb = freqToX(b.hi);
            if (xb < padL || xa > padR) continue;
            float x0 = Math.max(padL, xa);
            float x1 = Math.min(padR, xb);
            if (x1 - x0 < 0.5f) x1 = x0 + 0.5f;
            drawMaskRect(canvas, x0, x1);
            if (xa >= padL - 1f) canvas.drawLine(Math.max(padL, xa), padT, Math.max(padL, xa), padB, pMaskBorder);
            if (xb <= padR + 1f) canvas.drawLine(Math.min(padR, xb), padT, Math.min(padR, xb), padB, pMaskBorder);
            if (x1 - x0 > 62f * density) {
                pMaskText.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(Str.s("屏蔽 ") + Fmt.hz(b.center()),
                        (x0 + x1) / 2f, padT + 12f * density, pMaskText);
                pMaskText.setTextAlign(Paint.Align.LEFT);
            }
        }
    }

    private void drawMaskRect(Canvas canvas, float x0, float x1) {
        canvas.save();
        canvas.clipRect(x0, padT, x1, padB);
        canvas.drawRect(x0, padT, x1, padB, pMaskFill);
        float h = padB - padT;
        float step = 9f * density;
        for (float hx = x0 - h; hx < x1; hx += step) {
            canvas.drawLine(hx, padB, hx + h, padT, pHatch);
        }
        canvas.restore();
    }

    private void drawPeaks(Canvas canvas) {
        double lo = axis.getLowFreq();
        double hi = axis.getHighFreq();
        ArrayList<RectF> placed = new java.util.ArrayList<>();
        for (int i = 0; i < peaks.size(); i++) {
            PeakFinder.Peak p = peaks.get(i);
            if (p.freq < lo || p.freq > hi) continue;
            if (mask != null && mask.isMasked(p.freq)) continue;
            float x = freqToX(p.freq);
            float y = dbToY(p.db);

            // 峰值标注：整数 Hz（不显示小数），单位和 dB 数值可在设置里打开；没有单独的三角标记
            String label = Fmt.peakLabel(p.freq, p.db, peakUnit, peakDb);
            float tw = pPeakLabel.measureText(label);
            float tx = x - tw / 2f;
            if (tx < padL + 2f * density) tx = padL + 2f * density;
            if (tx + tw > padR - 2f * density) tx = padR - 2f * density - tw;

            // try just above the peak (stacking upward), then below it; skip if no room
            float topBase = y - 9f * density;
            float ty = Float.NaN;
            tmpRect.set(tx - 3f * density, topBase - 10f * density, tx + tw + 3f * density, topBase + 3f * density);
            float step = (tmpRect.height()) + 1f * density;
            for (int k = 0; k < 8 && Float.isNaN(ty); k++) {
                tmpRect.offsetTo(tmpRect.left, topBase - 10f * density - k * step);
                if (tmpRect.top < padT + 1f * density) break;
                if (!collides(placed, tmpRect)) ty = topBase - k * step;
            }
            if (Float.isNaN(ty)) {
                for (int k = 0; k < 8 && Float.isNaN(ty); k++) {
                    float top = y + 8f * density + k * step;
                    tmpRect.offsetTo(tmpRect.left, top);
                    if (tmpRect.bottom > padB - 1f * density) break;
                    if (!collides(placed, tmpRect)) ty = top + 10f * density;
                }
            }
            if (Float.isNaN(ty)) continue; // no room without overlapping; drop this label
            placed.add(new RectF(tmpRect));
            canvas.drawRoundRect(tmpRect, 3f * density, 3f * density, pPeakBg);
            canvas.drawText(label, tx, ty, pPeakLabel);
        }
    }

    /** Linear RGB mix of two opaque colors (f = 0 -> from, f = 1 -> to). */
    private static int mix(int from, int to, float f) {
        int r = Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * f);
        int g = Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * f);
        int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static boolean collides(List<RectF> placed, RectF r) {
        for (int i = 0; i < placed.size(); i++) {
            RectF o = placed.get(i);
            if (r.left < o.right && r.right > o.left && r.top < o.bottom && r.bottom > o.top) {
                return true;
            }
        }
        return false;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (axis == null) return super.onTouchEvent(event);
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        return true;
    }
}
