package com.rois.spectroid;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Frequencies that are hidden from the display and excluded from analysis: a global low cut plus
 * a list of manually excluded bands. Purely a display/analysis mask; audio is never altered.
 */
public final class FrequencyMask {
    public static final class Band {
        public float lo;
        public float hi;

        public Band(float lo, float hi) {
            this.lo = lo;
            this.hi = hi;
        }

        public float center() {
            return (lo + hi) / 2f;
        }

        public float halfWidth() {
            return (hi - lo) / 2f;
        }
    }

    /** 0 = off. Everything below this frequency is masked. */
    public float lowCutHz = 0f;
    public final ArrayList<Band> bands = new ArrayList<>();

    public boolean isMasked(double f) {
        if (lowCutHz > 0f && f < lowCutHz) return true;
        return isBandMasked(f);
    }

    /** True only when f falls in one of the manually masked bands (not the low cut). */
    public boolean isBandMasked(double f) {
        for (int i = 0; i < bands.size(); i++) {
            Band b = bands.get(i);
            if (f >= b.lo && f <= b.hi) return true;
        }
        return false;
    }

    public boolean containsCenter(double center) {
        for (int i = 0; i < bands.size(); i++) {
            Band b = bands.get(i);
            if (center >= b.lo && center <= b.hi) return true;
        }
        return false;
    }

    /** Adds a band around center; returns null if already covered. */
    public Band addBand(double center, double halfWidth) {
        if (containsCenter(center)) return null;
        Band b = new Band((float) Math.max(0, center - halfWidth), (float) (center + halfWidth));
        bands.add(b);
        return b;
    }

    /** Adds a band with default width max(3 Hz, 2% of center). */
    public Band addBandAuto(double center, double nyquist) {
        if (center <= 0 || center >= nyquist) return null;
        double hw = Math.max(3.0, center * 0.02);
        double lo = Math.max(0, center - hw);
        double hi = Math.min(nyquist, center + hw);
        if (containsCenter(center)) return null;
        Band b = new Band((float) lo, (float) hi);
        bands.add(b);
        return b;
    }

    public void remove(int index) {
        if (index >= 0 && index < bands.size()) bands.remove(index);
    }

    public String serialize() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < bands.size(); i++) {
            Band b = bands.get(i);
            if (sb.length() > 0) sb.append(';');
            sb.append(String.format(Locale.US, "%.2f,%.2f", b.lo, b.hi));
        }
        return sb.toString();
    }

    public void deserialize(String s) {
        bands.clear();
        if (s == null || s.isEmpty()) return;
        String[] parts = s.split(";");
        for (String p : parts) {
            String[] lr = p.split(",");
            if (lr.length != 2) continue;
            try {
                float lo = Float.parseFloat(lr[0]);
                float hi = Float.parseFloat(lr[1]);
                if (hi > lo) bands.add(new Band(lo, hi));
            } catch (NumberFormatException ignored) {
            }
        }
    }
}
