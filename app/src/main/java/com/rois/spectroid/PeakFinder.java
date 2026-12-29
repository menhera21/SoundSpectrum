package com.rois.spectroid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Finds spectral peaks (local maxima with enough prominence), refines their frequency with
 * parabolic interpolation, and returns the strongest few, well separated from each other.
 */
public final class PeakFinder {
    public static final class Peak {
        public final float freq;
        public final float db;
        public final int bin;

        public Peak(float freq, float db, int bin) {
            this.freq = freq;
            this.db = db;
            this.bin = bin;
        }
    }

    private PeakFinder() {
    }

    /**
     * Finds up to {@code maxCount} peaks over the whole spectrum, strongest first. Equivalent to
     * {@link #find(float[], double, FrequencyMask, float, double, double, int)} with no frequency
     * bounds.
     */
    public static List<Peak> find(float[] db, double binHz, FrequencyMask mask, float floorDb, int maxCount) {
        return find(db, binHz, mask, floorDb, 0, Double.POSITIVE_INFINITY, maxCount);
    }

    /**
     * Finds up to {@code maxCount} peaks within {@code [loHz, hiHz]}, strongest first.
     * {@code db} should be the curve actually drawn (the 峰谷-enhanced curve when that effect is
     * on, the plain spectrum otherwise), so peaks that only look like peaks on screen are found
     * and peaks pressed flat into the floor are not. Only bins inside the frequency range are
     * searched, and the strongest point used for the relative threshold is taken inside the range
     * too, so peaks outside the current view never hide or take slots from the visible ones.
     * {@code floorDb} is the display floor (the bottom of the current 动态范围): a peak must be
     * above it, i.e. visible on screen, and at most 30 dB below the strongest point in view —
     * both thresholds are relative (no fixed absolute dBFS floor), so the labels follow the
     * dynamic range and the loudest peak.
     */
    public static List<Peak> find(float[] db, double binHz, FrequencyMask mask, float floorDb,
                                  double loHz, double hiHz, int maxCount) {
        int n = db.length;
        List<Peak> none = Collections.emptyList();
        if (n < 5 || binHz <= 0) return none;
        int kLo = Math.max(2, (int) Math.ceil(loHz / binHz));
        int kHi = Double.isInfinite(hiHz) ? n - 3 : Math.min(n - 3, (int) Math.floor(hiHz / binHz));
        if (kLo > kHi) return none;

        float maxDb = -1000f;
        int maxBin = -1;
        for (int k = kLo; k <= kHi; k++) {
            if (mask != null && mask.isMasked(k * binHz)) continue;
            if (db[k] > maxDb) {
                maxDb = db[k];
                maxBin = k;
            }
        }
        if (maxBin < 0) return none;

        float thresh = Math.max(floorDb, maxDb - 30f);
        int span = 4;
        List<Peak> cands = new ArrayList<>();
        for (int k = kLo; k <= kHi; k++) {
            double f = k * binHz;
            if (mask != null && (mask.isMasked(f)
                    || mask.isMasked((k - 1) * binHz) || mask.isMasked((k + 1) * binHz))) {
                continue;
            }
            float y0 = db[k - 1];
            float y1 = db[k];
            float y2 = db[k + 1];
            if (!(y1 > y0 && y1 >= y2 && y1 > thresh)) continue;

            // prominence: the peak must stand at least PROM_DB above the higher of the two valleys
            float leftMin = y1;
            for (int j = k - 1; j >= Math.max(1, k - span); j--) {
                if (db[j] < leftMin) leftMin = db[j];
            }
            float rightMin = y1;
            for (int j = k + 1; j <= Math.min(n - 2, k + span); j++) {
                if (db[j] < rightMin) rightMin = db[j];
            }
            float prominence = y1 - Math.max(leftMin, rightMin);
            if (prominence < 6f) continue;

            double denom = y0 - 2.0 * y1 + y2;
            double delta = denom != 0 ? 0.5 * (y0 - y2) / denom : 0;
            if (delta < -0.5) delta = -0.5;
            if (delta > 0.5) delta = 0.5;
            float fInt = (float) ((k + delta) * binHz);
            float dbInt = (float) (y1 - 0.25 * (y0 - y2) * delta);
            cands.add(new Peak(fInt, dbInt, k));
        }

        cands.sort(new Comparator<Peak>() {
            @Override
            public int compare(Peak a, Peak b) {
                return Float.compare(b.db, a.db);
            }
        });

        List<Peak> out = new ArrayList<>();
        for (Peak p : cands) {
            boolean ok = true;
            for (int i = 0; i < out.size(); i++) {
                Peak q = out.get(i);
                double sep = Math.max(8.0, Math.max(p.freq, q.freq) * 0.03);
                if (Math.abs(p.freq - q.freq) < sep) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                out.add(p);
                if (out.size() >= maxCount) break;
            }
        }
        // present strongest first
        return out;
    }

    /**
     * Keeps only the peaks that are still a local maximum on {@code disp} — the curve actually
     * drawn (e.g. shaped by 峰谷增强, which presses weak peaks next to a stronger one flat into
     * the valley or display floor) — and re-levels each to the displayed curve's height by
     * parabolic interpolation. {@code found} must be sorted strongest first; at most {@code max}
     * peaks are returned.
     */
    public static List<Peak> visibleOnCurve(List<Peak> found, float[] disp, int max) {
        List<Peak> out = new ArrayList<>();
        if (disp == null) return out;
        for (int i = 0; i < found.size() && out.size() < max; i++) {
            Peak on = onCurve(found.get(i), disp);
            if (on != null) out.add(on);
        }
        return out;
    }

    /**
     * Returns {@code p} with its frequency and level re-estimated on the curve {@code disp} at
     * its bin (parabolic interpolation) when {@code disp} has a local maximum there, or
     * {@code null} when {@code disp} is flat/lower at that spot. Used both to keep only peaks
     * still visible on the drawn curve and to refine a peak found on the 峰谷-shaped curve back
     * on the unshaped spectrum (where the flanks are not flattened, so sub-bin interpolation
     * works).
     */
    public static Peak onCurve(Peak p, float[] disp) {
        return onCurve(p, disp, Double.NaN);
    }

    /**
     * Like {@link #onCurve(Peak, float[])}, and when {@code binHz} is a finite positive bin
     * spacing also returns the frequency re-interpolated from the refined sub-bin offset.
     */
    public static Peak onCurve(Peak p, float[] disp, double binHz) {
        if (disp == null) return null;
        int k = p.bin;
        if (k < 1 || k + 1 >= disp.length) return null;
        float y0 = disp[k - 1];
        float y1 = disp[k];
        float y2 = disp[k + 1];
        if (!(y1 > y0 && y1 >= y2)) return null;
        double denom = y0 - 2.0 * y1 + y2;
        double delta = denom != 0 ? 0.5 * (y0 - y2) / denom : 0;
        if (delta < -0.5) delta = -0.5;
        if (delta > 0.5) delta = 0.5;
        float db = (float) (y1 - 0.25 * (y0 - y2) * delta);
        float freq = binHz > 0 && !Double.isInfinite(binHz)
                ? (float) ((k + delta) * binHz) : p.freq;
        return new Peak(freq, db, p.bin);
    }
}
