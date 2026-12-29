package com.rois.spectroid;

/**
 * 峰谷增强 (peak/valley enhancement): makes the peaks of the displayed spectrum stand out
 * without ever changing them. One dial — strength 0–120, {@code press = strength / 120} —
 * drives both effects continuously, so 低 → 中 → 高 (and any custom value in between) is a
 * single smooth progression: the valleys sink toward the display floor ({@code floorDb}, the
 * bottom of the 动态范围, i.e. the "0 baseline") while the peaks get progressively thinner.
 *
 * <p>A 波峰 is a local maximum of the spectrum: a bin higher than both of its neighbours
 * ({@link #isPeak}). Peaks keep their true level. For every other bin above the floor
 * ({@code x = v - floor}):</p>
 *
 * <ul>
 * <li><b>Bins next to a peak</b> (the peak's flanks) are pressed so that the straight segment
 * from the peak's bin (height {@code H = peakDb - floor}) to the flank crosses the floor
 * {@code w} of a bin from the peak on each side. {@code w} shrinks <em>geometrically</em> with
 * press, from {@code w0 = H / (peakDb - v)} at press 0 (the untouched curve: the segment at
 * {@code v}) down to {@code wk = needleHalfWidthBins(peakBin)} at press 1:
 * {@code w = w0^(1-press) * wk^press}, {@code out = floor + H * (1 - 1/w)}. At 低 / 中 the flank
 * is still above the floor and the peak is merely narrowed; at 高 it is far below the floor, the
 * view clips at the floor and the peak is drawn as a thin vertical needle. Because the closing
 * in of the flank is spread evenly in log width, every 档位 step narrows the peaks by the same
 * proportion.</li>
 * <li><b>All other bins</b> become
 * {@code floor + x * (1 - press) - press^FULL_PRESS_DROP_POWER * FULL_PRESS_DROP_DB}: pressed
 * linearly toward the floor, so at 低 (36, press 30 %) the valleys keep 70 % of their height;
 * at 中 (84, press 70 %) the drop term takes them below the floor, and at 高 (120, press 100 %)
 * everything except the peaks is hidden.</li>
 * </ul>
 *
 * <p>Nothing is ever raised and the peaks never move, no matter how close two peaks are; the
 * floor is the baseline, so a higher 档位 lowers every non-peak bin monotonically.</p>
 *
 * <p>At 高 each needle crosses the bottom edge {@link #NEEDLE_HALF_WIDTH} of the peak's
 * frequency away from the peak on each side ({@link #needleHalfWidthBins(int)}): on the log
 * frequency axis that is the same number of pixels at every frequency, so every peak is drawn
 * as a needle of the same, clearly visible width (not a triangle one bin wide, and not a barely
 * visible hairline), with straight sides.</p>
 *
 * <p>Presets: 低 (36, press 30 %) / 中 (84, press 70 %, default) / 高 (120, press 100 %, max
 * strength); any custom value in
 * [{@link #MIN_STRENGTH_DB}, {@link #MAX_STRENGTH_DB}] is allowed. The shaping works on one
 * spectrum at a time (no time window): when 去杂音 is on it is applied to the filtered spectrum
 * (after the 过滤区间), otherwise to the raw one.</p>
 */
public final class PeakValley {
    private PeakValley() {}

    public static final float MIN_STRENGTH_DB = 0f;
    public static final float MAX_STRENGTH_DB = 120f;
    public static final float DEFAULT_STRENGTH_DB = 84f;
    /**
     * Where a non-peak bin that is not right next to a peak goes at 高 (strength 120): far below
     * the display floor, so it is never visible (the view clips at the floor). It is reached
     * through the {@code press^FULL_PRESS_DROP_POWER} term, so the valleys stay above the floor
     * at 低, only sink below it close to 中, and are far below it at 高.
     */
    public static final float FULL_PRESS_DROP_DB = 1000f;
    public static final float FULL_PRESS_DROP_POWER = 10f;
    /**
     * Visible half-width of a peak's needle at 高, on each side, as a fraction of the peak's
     * frequency (measured where the line crosses the display floor). Because frequency is a
     * constant fraction per side, the log frequency axis draws every needle the same number of
     * pixels wide: 0.048 is about 21 px each side (≈ 42 px base, i.e. ~14 dp) at 1044 px per
     * decade (the 20–200 Hz view on the 1200 px phone) — a clearly visible thin line.
     */
    public static final float NEEDLE_HALF_WIDTH = 0.048f;
    /**
     * Upper bound on the needle half-width as a fraction of one bin spacing: the crossing has
     * to stay inside the segment from the peak's bin to the neighbouring bin centre (&lt; 1),
     * otherwise the neighbour's interpolation would not cross the floor at all.
     */
    public static final float MAX_NEEDLE_BIN_FRACTION = 0.9f;
    /** Needle half-width at 高 for a peak in bin {@code peakBin}, as a fraction of one bin. */
    public static float needleHalfWidthBins(int peakBin) {
        if (peakBin <= 0) return MAX_NEEDLE_BIN_FRACTION;
        float w = NEEDLE_HALF_WIDTH * peakBin;
        return w > MAX_NEEDLE_BIN_FRACTION ? MAX_NEEDLE_BIN_FRACTION : w;
    }

    public static final int PRESET_LOW = 0;
    public static final int PRESET_MEDIUM = 1;
    public static final int PRESET_HIGH = 2;
    public static final String[] PRESET_NAMES = {"低", "中", "高"};
    // press fraction = strength / 120: 低 30 %, 中 70 %, 高 100 %
    public static final float[] PRESET_STRENGTH_DB = {36f, DEFAULT_STRENGTH_DB, MAX_STRENGTH_DB};

    /** Index of the preset this strength matches, or -1 when it is a custom value. */
    public static int presetFor(float strengthDb) {
        for (int i = 0; i < PRESET_STRENGTH_DB.length; i++) {
            if (Math.abs(strengthDb - PRESET_STRENGTH_DB[i]) < 1e-3f) return i;
        }
        return -1;
    }

    /** Preset name ("低"/"中"/"高") for a preset value, or null for a custom value. */
    public static String presetName(float strengthDb) {
        int i = presetFor(strengthDb);
        return i >= 0 ? Str.s(PRESET_NAMES[i]) : null;
    }

    public static float clamp(float strengthDb) {
        if (Float.isNaN(strengthDb)) return DEFAULT_STRENGTH_DB;
        if (strengthDb < MIN_STRENGTH_DB) return MIN_STRENGTH_DB;
        if (strengthDb > MAX_STRENGTH_DB) return MAX_STRENGTH_DB;
        return strengthDb;
    }

    /**
     * How far a non-peak bin is pushed down: 0 = unchanged (strength 0), 1 = the 高 limit
     * (strength 120); press = strength / 120.
     */
    public static float pressFor(float strengthDb) {
        return clamp(strengthDb) / MAX_STRENGTH_DB;
    }

    /** True when bin {@code i} is a 波峰: higher than both of its neighbours (edges are not peaks). */
    public static boolean isPeak(float[] db, int i, int n) {
        if (i <= 0 || i >= n - 1) return false;
        float v = db[i];
        if (Float.isNaN(v)) return false;
        return v > db[i - 1] && v > db[i + 1];
    }

    /**
     * Shapes one non-peak value {@code v} whose adjacent peak is {@code peakDb} (NaN when there
     * is none). Values at or above the peak, values when there is no strength, and bins at or
     * below the floor are returned unchanged. With an adjacent peak (and {@code peakDb} above
     * the floor) the value is the peak's flank:
     * {@code floorDb + H * (1 - 1 / w)} with {@code H = peakDb - floorDb} and
     * {@code w = w0^(1 - press) * wk^press}, {@code w0 = H / (peakDb - v)},
     * {@code wk = needleHalfWidthBins(peakBin)} (0.45 of a bin when the peak's bin is unknown):
     * {@code v} at press 0, the needle depth {@code floorDb - H * (1 - wk) / wk} at press 1,
     * lower at every step in between. Any other bin becomes
     * {@code floorDb + (v - floorDb) * (1 - press) - press^FULL_PRESS_DROP_POWER * FULL_PRESS_DROP_DB}:
     * the linear press toward the floor, dropping far below it only at 高. Never raises a value.
     */
    public static float shape(float v, float peakDb, float strengthDb, float floorDb) {
        return shape(v, peakDb, -1, strengthDb, floorDb);
    }

    /**
     * Same as {@link #shape(float, float, float, float)} with the bin index {@code peakBin} of
     * the adjacent peak, which fixes the needle's visible width at 高.
     */
    public static float shape(float v, float peakDb, int peakBin, float strengthDb, float floorDb) {
        if (Float.isNaN(v) || Float.isNaN(floorDb) || !(strengthDb > 0f)) return v;
        if (!Float.isNaN(peakDb) && v >= peakDb) return v; // the peak itself (or above it)
        if (v <= floorDb) return v;
        float press = pressFor(strengthDb);
        if (!Float.isNaN(peakDb) && peakDb > floorDb) {
            // the flank: the floor crossing of the segment from the peak's bin is w bins from
            // the peak, w closing in geometrically from its raw width w0 to the needle wk
            float h = peakDb - floorDb;
            float w0 = h / (peakDb - v);
            float wk = needleHalfWidthBins(peakBin);
            float w = (float) Math.exp(press * Math.log(wk) + (1f - press) * Math.log(w0));
            return floorDb + h * (1f - 1f / w);
        }
        float keep = 1f - press;
        float drop = FULL_PRESS_DROP_DB * (float) Math.pow(press, FULL_PRESS_DROP_POWER);
        return floorDb + (v - floorDb) * keep - drop;
    }

    /**
     * Shapes {@code db[0..n)} into {@code out} (may be the same array; must hold at least n
     * values) relative to the floor {@link SpectrumCore#MIN_DB}. Peaks ({@link #isPeak}) keep
     * their value; every other bin is lowered by
     * {@link #shape(float, float, int, float, float)} with the peak in the neighbouring bin
     * (if any) and its bin index.
     */
    public static void shapeSpectrum(float[] db, int n, float[] out, double binHz, float strengthDb) {
        shapeSpectrum(db, n, out, binHz, strengthDb, SpectrumCore.MIN_DB);
    }

    /**
     * Same as {@link #shapeSpectrum(float[], int, float[], double, float)} with an explicit
     * display floor {@code floorDb} (the bottom of the display, i.e. the "0 baseline" the
     * non-peak bins are pressed onto; NaN falls back to {@link SpectrumCore#MIN_DB}).
     */
    public static void shapeSpectrum(float[] db, int n, float[] out, double binHz, float strengthDb,
                                     float floorDb) {
        float floor = Float.isNaN(floorDb) ? SpectrumCore.MIN_DB : floorDb;
        float[] src = db;
        if (out == db) {
            src = new float[n]; // in place: read from a snapshot so peaks are found on the input
            System.arraycopy(db, 0, src, 0, n);
        } else {
            System.arraycopy(db, 0, out, 0, n);
        }
        if (!(strengthDb > 0f)) return;
        for (int i = 0; i < n; i++) {
            float v = src[i];
            if (Float.isNaN(v) || isPeak(src, i, n)) continue;
            float adjPeak = Float.NaN;
            int adjPeakBin = -1;
            boolean left = i > 0 && isPeak(src, i - 1, n);
            boolean right = i + 1 < n && isPeak(src, i + 1, n);
            if (left && right) { // between two peaks: the higher one sets the flank
                if (src[i - 1] >= src[i + 1]) {
                    adjPeak = src[i - 1];
                    adjPeakBin = i - 1;
                } else {
                    adjPeak = src[i + 1];
                    adjPeakBin = i + 1;
                }
            } else if (left) {
                adjPeak = src[i - 1];
                adjPeakBin = i - 1;
            } else if (right) {
                adjPeak = src[i + 1];
                adjPeakBin = i + 1;
            }
            out[i] = shape(v, adjPeak, adjPeakBin, strengthDb, floor);
        }
    }
}
