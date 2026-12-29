package com.rois.spectroid;

/**
 * Frequency axis mapping between frequency (Hz) and screen x, supporting log/linear scale and
 * zoom/pan of the visible frequency range.
 */
public final class FreqAxis {
    private boolean log = true;
    private double nyquist = 24000;
    private double fullMin = 20;
    private double wantLo = 0; // configured left end of the full view; 0 = default minimum
    private double wantHi = 0; // configured right end of the full view; 0 = nyquist
    private double ulo;
    private double uhi;

    public boolean isLog() {
        return log;
    }

    public double getNyquist() {
        return nyquist;
    }

    public double getFullMin() {
        return fullMin;
    }

    public double getLowFreq() {
        return uToFreq(ulo);
    }

    public double getHighFreq() {
        return uToFreq(uhi);
    }

    public boolean isZoomed() {
        return ulo > fToU(rangeLo()) + 1e-9 || uhi < fToU(rangeHi()) - 1e-9;
    }

    /**
     * Sets the frequency range shown by {@link #reset()} (and by double-tap), i.e. the span the
     * user considers "the whole axis". A value of 0 means "use the default end" (lowest frequency
     * allowed / nyquist). Invalid ranges fall back to the full default range.
     */
    public void setRange(double lo, double hi) {
        wantLo = lo > 0 ? lo : 0;
        wantHi = hi > 0 ? hi : 0;
        normalize();
        reset();
    }

    /** Left end of the configured full view in Hz. */
    public double getRangeLo() {
        return rangeLo();
    }

    /** Right end of the configured full view in Hz. */
    public double getRangeHi() {
        return rangeHi();
    }

    private double rangeLo() {
        double lo = wantLo > 0 ? wantLo : fullMin;
        return Math.max(lo, fullMin);
    }

    private double rangeHi() {
        double hi = wantHi > 0 ? wantHi : nyquist;
        return Math.min(hi, nyquist);
    }

    private void normalize() {
        double lo = rangeLo();
        double hi = rangeHi();
        if (!(hi > lo) || (log ? hi / lo < 1.05 : hi - lo < 20.0)) {
            wantLo = 0;
            wantHi = 0;
        }
    }

    public void setNyquist(double nyq) {
        if (nyq > 100) {
            nyquist = nyq;
        }
        fullMin = log ? 20 : 0;
        normalize();
        reset();
    }

    public void setLog(boolean logAxis) {
        log = logAxis;
        fullMin = log ? 20 : 0;
        normalize();
        reset();
    }

    private double fToU(double f) {
        if (log) {
            double v = Math.max(f, 1.0);
            return Math.log(v / fullMin);
        }
        return f - fullMin;
    }

    private double uToFreq(double u) {
        if (log) return fullMin * Math.exp(u);
        return fullMin + u;
    }

    private double minSpanU() {
        return log ? Math.log(1.05) : 20.0;
    }

    public void reset() {
        ulo = fToU(rangeLo());
        uhi = fToU(rangeHi());
    }

    public float freqToX(double f, float left, float right) {
        return (float) (left + (fToU(f) - ulo) / (uhi - ulo) * (right - left));
    }

    public double xToFreq(float x, float left, float right) {
        double t = (x - left) / (right - left);
        if (t < 0) t = 0;
        if (t > 1) t = 1;
        return uToFreq(ulo + t * (uhi - ulo));
    }

    /** factor &lt; 1 zooms in, keeping pivotFreq at its screen position. */
    public void zoomBy(double factor, double pivotFreq) {
        double uMin = fToU(rangeLo());
        double uMax = fToU(rangeHi());
        double total = uMax - uMin;
        double span = uhi - ulo;
        double newSpan = clamp(span * factor, minSpanU(), total);
        double up = fToU(clamp(pivotFreq, fullMin, nyquist));
        up = clamp(up, ulo, uhi);
        double t = span > 0 ? (up - ulo) / span : 0.5;
        double nuLo = up - t * newSpan;
        double nuHi = nuLo + newSpan;
        if (nuLo < uMin) {
            nuLo = uMin;
            nuHi = uMin + newSpan;
        }
        if (nuHi > uMax) {
            nuHi = uMax;
            nuLo = uMax - newSpan;
        }
        ulo = nuLo;
        uhi = nuHi;
    }

    /** Pans by a delta in u-space (positive moves the view toward higher frequencies). */
    public void panByU(double du) {
        double uMin = fToU(rangeLo());
        double uMax = fToU(rangeHi());
        double span = uhi - ulo;
        double total = uMax - uMin;
        if (span >= total - 1e-9) return;
        double nuLo = ulo + du;
        if (nuLo < uMin) nuLo = uMin;
        if (nuLo + span > uMax) nuLo = uMax - span;
        ulo = nuLo;
        uhi = nuLo + span;
    }

    public double spanU() {
        return uhi - ulo;
    }

    /** Zooms the view to the given frequency range (clamped to the configured full range). */
    public void setRangeFreq(double lo, double hi) {
        if (hi <= lo) return;
        double uMin = fToU(rangeLo());
        double uMax = fToU(rangeHi());
        double total = uMax - uMin;
        double ul = fToU(clamp(lo, rangeLo(), rangeHi()));
        double uh = fToU(clamp(hi, rangeLo(), rangeHi()));
        double span = Math.max(uh - ul, minSpanU());
        if (span > total) span = total;
        if (ul < uMin) ul = uMin;
        if (ul + span > uMax) ul = uMax - span;
        ulo = ul;
        uhi = ul + span;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
