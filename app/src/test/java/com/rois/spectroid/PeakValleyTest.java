package com.rois.spectroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 峰谷增强单元测试。 */
public class PeakValleyTest {

    /** Expected value of a non-peak bin that is not adjacent to a peak (the linear press). */
    private static float farExpect(float v, float strength, float floor) {
        float press = strength / PeakValley.MAX_STRENGTH_DB;
        return floor + (v - floor) * (1f - press)
                - PeakValley.FULL_PRESS_DROP_DB
                * (float) Math.pow(press, PeakValley.FULL_PRESS_DROP_POWER);
    }

    /** Expected value of a peak's flank bin (adjacent to a peak in {@code peakBin}). */
    private static float flankExpect(float v, float peak, int peakBin, float strength, float floor) {
        float press = strength / PeakValley.MAX_STRENGTH_DB;
        float h = peak - floor;
        float w0 = h / (peak - v);
        float wk = PeakValley.needleHalfWidthBins(peakBin);
        float w = (float) Math.exp(press * Math.log(wk) + (1f - press) * Math.log(w0));
        return floor + h * (1f - 1f / w);
    }

    @Test
    public void peakValley_presetsLowMediumHighAndCustom() {
        assertEquals(3, PeakValley.PRESET_NAMES.length);
        assertEquals("低", PeakValley.PRESET_NAMES[PeakValley.PRESET_LOW]);
        assertEquals("中", PeakValley.PRESET_NAMES[PeakValley.PRESET_MEDIUM]);
        assertEquals("高", PeakValley.PRESET_NAMES[PeakValley.PRESET_HIGH]);
        // the three 档位 on one dial: press 30 % / 70 % / 100 %
        assertEquals(36f, PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_LOW], 1e-6f);
        assertEquals(84f, PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_MEDIUM], 1e-6f);
        assertEquals(120f, PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_HIGH], 1e-6f);
        assertEquals(PeakValley.MAX_STRENGTH_DB, PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_HIGH], 1e-6f);
        assertEquals(PeakValley.DEFAULT_STRENGTH_DB,
                PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_MEDIUM], 1e-6f);
        assertEquals(84f, PeakValley.DEFAULT_STRENGTH_DB, 1e-6f);
        assertEquals(0.3f, PeakValley.pressFor(PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_LOW]), 1e-6f);
        assertEquals(0.7f, PeakValley.pressFor(PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_MEDIUM]), 1e-6f);
        assertEquals(1f, PeakValley.pressFor(PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_HIGH]), 1e-6f);
        for (int i = 0; i < PeakValley.PRESET_STRENGTH_DB.length; i++) {
            float v = PeakValley.PRESET_STRENGTH_DB[i];
            assertTrue(v >= PeakValley.MIN_STRENGTH_DB && v <= PeakValley.MAX_STRENGTH_DB);
            assertEquals(i, PeakValley.presetFor(v));
            assertEquals(PeakValley.PRESET_NAMES[i], PeakValley.presetName(v));
        }
        // the old preset values are no longer presets (MainActivity migrates them on load)
        assertEquals(-1, PeakValley.presetFor(20f));
        assertEquals(-1, PeakValley.presetFor(35f));
        assertEquals(-1, PeakValley.presetFor(45f));
        assertNull(PeakValley.presetName(45f));
        assertEquals(PeakValley.MIN_STRENGTH_DB, PeakValley.clamp(-5f), 1e-6f);
        assertEquals(PeakValley.MAX_STRENGTH_DB, PeakValley.clamp(150f), 1e-6f);
        assertEquals(45f, PeakValley.clamp(45f), 1e-6f);
        assertEquals(PeakValley.DEFAULT_STRENGTH_DB, PeakValley.clamp(Float.NaN), 1e-6f);
        assertEquals(0f, PeakValley.pressFor(0f), 1e-6f);
        assertEquals(1f, PeakValley.pressFor(500f), 1e-6f);
    }

    @Test
    public void peakValley_farBinsPressTowardFloorAndStayAboveItAtLowAndMedium() {
        float floor = -120f;
        // no adjacent peak (peakDb NaN): the plain press toward the floor
        // no strength / NaN -> unchanged
        assertEquals(-80f, PeakValley.shape(-80f, Float.NaN, 0f, floor), 0f);
        assertEquals(Float.NaN, PeakValley.shape(Float.NaN, Float.NaN, 60f, floor), 0f);
        assertEquals(-80f, PeakValley.shape(-80f, Float.NaN, 60f, Float.NaN), 0f);
        // bins at or below the floor (already off the display) are left alone
        assertEquals(-125f, PeakValley.shape(-125f, Float.NaN, 120f, floor), 0f);
        assertEquals(floor, PeakValley.shape(floor, Float.NaN, 120f, floor), 0f);

        float low = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_LOW];
        float med = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_MEDIUM];
        float high = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_HIGH];
        // 低 (36): linear press 30 %, only a tiny drop term -> keeps 70 % of the background
        // and stays above the floor
        assertEquals(farExpect(-100f, low, floor), PeakValley.shape(-100f, Float.NaN, low, floor), 1e-3f);
        assertTrue(PeakValley.shape(-100f, Float.NaN, low, floor) > floor);
        // 中 (84): press 70 %, the drop term takes the background below the floor
        assertTrue(PeakValley.shape(-100f, Float.NaN, med, floor) < floor);
        // 高 (120): far below the floor, never visible
        assertEquals(floor - PeakValley.FULL_PRESS_DROP_DB,
                PeakValley.shape(-100f, Float.NaN, high, floor), 1e-3f);

        // closed form, continuity and monotonicity over the whole dial
        for (float v = -118f; v <= -11f; v += 2.5f) {
            float prev = v;
            for (float s = 0f; s <= 120f; s += 5f) {
                float out = PeakValley.shape(v, Float.NaN, s, floor);
                assertEquals(farExpect(v, s, floor), out, 1e-3f);
                assertTrue(out <= prev + 1e-4f); // never raised, lower at every step
                assertTrue(out <= v + 1e-4f);
                if (s <= low) assertTrue(out >= floor - 1e-3f); // 低 stays above the floor
                prev = out;
            }
            // at 高 every non-peak bin is far below the floor
            assertTrue(PeakValley.shape(v, Float.NaN, high, floor) < floor - 900f);
        }
    }

    @Test
    public void peakValley_flankNarrowsSmoothlyFromRawShapeToNeedle() {
        float floor = -120f;
        float peak = -50f;
        int peakBin = 12;
        float h = peak - floor;
        float wk = PeakValley.needleHalfWidthBins(peakBin);
        // a peak is never touched, whatever the strength
        for (float s : new float[]{30f, 60f, 120f}) {
            assertEquals(peak, PeakValley.shape(peak, peak, peakBin, s, floor), 0f);
            assertEquals(-130f, PeakValley.shape(-130f, -130f, s, floor), 0f);
        }
        // at strength 0 the flank is the raw value
        for (float v : new float[]{-51f, -55f, -65f, -70f}) {
            assertEquals(v, PeakValley.shape(v, peak, peakBin, 0f, floor), 0f);
        }
        // closed form + monotone in strength for realistic flanks (a few to ~20 dB below the peak)
        for (float v : new float[]{-51f, -55f, -65f, -70f}) {
            float prev = v;
            for (float s = 5f; s <= 120f; s += 5f) {
                float out = PeakValley.shape(v, peak, peakBin, s, floor);
                assertEquals(flankExpect(v, peak, peakBin, s, floor), out, 1e-2f);
                assertTrue(out < prev);
                prev = out;
            }
            // at 高 the flank is the needle depth: the segment from the peak crosses the floor
            // exactly wk of a bin from the peak's bin
            float needle = floor - h * (1f - wk) / wk;
            assertEquals(needle, PeakValley.shape(v, peak, peakBin, 120f, floor), 1e-2f);
            assertEquals(wk, h / (peak - needle), 1e-5f);
        }
        // the closing-in is geometric in w: w = w0^(1-press) * wk^press, so a press step of p
        // narrows the peak by (w0/wk)^p in log width
        float v = -55f;
        float w0 = h / (peak - v);
        float wLow = (float) (Math.pow(w0, 0.7) * Math.pow(wk, 0.3));
        float wMed = (float) (Math.pow(w0, 0.3) * Math.pow(wk, 0.7));
        assertEquals(wLow, wOf(PeakValley.shape(v, peak, peakBin, 36f, floor), peak, floor), 1e-3f);
        assertEquals(wMed, wOf(PeakValley.shape(v, peak, peakBin, 84f, floor), peak, floor), 1e-3f);
        // 低→中 is a 0.4 press step, 中→高 a 0.3 press step
        assertEquals((float) Math.pow(w0 / wk, 0.4f), wLow / wMed, 1e-2f);
        assertEquals((float) Math.pow(w0 / wk, 0.3f), wMed / wk, 1e-2f);
        assertTrue(w0 > wLow && wLow > wMed && wMed > wk);
        // 低 and 中 keep the flank above the floor (narrowed, not yet a needle); 高 sinks
        // below it; the further strength goes the lower the flank sinks: 低 > 中 > 高
        float lowOut = PeakValley.shape(v, peak, peakBin, 36f, floor);
        float medOut = PeakValley.shape(v, peak, peakBin, 84f, floor);
        float highOut = PeakValley.shape(v, peak, peakBin, 120f, floor);
        assertTrue(lowOut > medOut && medOut > floor && highOut < floor);
        // 低 already lowers the flank clearly below the raw 5 dB shoulder, 中 more
        assertTrue(peak - lowOut > (peak - v) * 1.5f);
        assertTrue(peak - medOut > (peak - lowOut) * 1.5f);
    }

    /** Width {@code w} (fraction of a bin from the peak) that {@code out} implies. */
    private static float wOf(float out, float peak, float floor) {
        float h = peak - floor;
        return 1f / (1f - (out - floor) / h);
    }

    @Test
    public void peakValley_isPeakIsLocalMaximumOverItsTwoNeighbours() {
        float[] db = {-100f, -90f, -80f, -80f, -85f, -70f, -90f, -60f};
        assertFalse(PeakValley.isPeak(db, 0, db.length)); // edges are not peaks
        assertFalse(PeakValley.isPeak(db, db.length - 1, db.length));
        assertFalse(PeakValley.isPeak(db, 1, db.length)); // rising
        assertFalse(PeakValley.isPeak(db, 2, db.length)); // plateau: equal to the right neighbour
        assertFalse(PeakValley.isPeak(db, 3, db.length)); // equal to the left neighbour
        assertFalse(PeakValley.isPeak(db, 4, db.length)); // valley
        assertTrue(PeakValley.isPeak(db, 5, db.length));  // -70 above both -85 and -90
        // two peaks right next to each other (one bin apart) are both peaks
        float[] close = {-100f, -60f, -80f, -65f, -100f};
        assertTrue(PeakValley.isPeak(close, 1, close.length));
        assertTrue(PeakValley.isPeak(close, 3, close.length));
        assertFalse(PeakValley.isPeak(close, 2, close.length));
        // NaN is never a peak
        float[] nan = {-100f, Float.NaN, -100f};
        assertFalse(PeakValley.isPeak(nan, 1, nan.length));
    }

    @Test
    public void peakValley_needleWidthIsAFixedFractionOfTheFrequency() {
        // w = NEEDLE_HALF_WIDTH * peakBin of a bin, capped at MAX_NEEDLE_BIN_FRACTION. Since
        // bin = peakBin * binHz, the crossing frequency is (1 ± NEEDLE_HALF_WIDTH) * f_peak on
        // the uncapped bins: the same relative width at every frequency, i.e. the same pixel
        // width on the log axis (a 23 Hz peak is a thin needle, not a triangle as wide as its
        // bin, and it is exactly as wide as a 186 Hz peak)
        int firstCapped = (int) Math.ceil(PeakValley.MAX_NEEDLE_BIN_FRACTION / PeakValley.NEEDLE_HALF_WIDTH);
        for (int p : new int[]{2, 5, 10, firstCapped - 1}) {
            float w = PeakValley.needleHalfWidthBins(p);
            assertEquals(PeakValley.NEEDLE_HALF_WIDTH * p, w, 1e-6f);
            assertEquals(1f + PeakValley.NEEDLE_HALF_WIDTH, (p + w) / p, 1e-5f);
            assertEquals(1f / (1f - PeakValley.NEEDLE_HALF_WIDTH), p / (p - w), 1e-5f);
        }
        assertEquals(PeakValley.MAX_NEEDLE_BIN_FRACTION, PeakValley.needleHalfWidthBins(firstCapped), 1e-6f);
        assertEquals(PeakValley.MAX_NEEDLE_BIN_FRACTION, PeakValley.needleHalfWidthBins(200), 1e-6f);
        assertTrue(PeakValley.needleHalfWidthBins(1) > 0f);
        assertTrue(PeakValley.needleHalfWidthBins(1000) < 1f); // always inside the peak-to-neighbour segment
        // a clearly visible line: ~42 px base at 1044 px/decade on the 20–200 Hz view
        float pxHalf = 1044f * (float) Math.log10(1.0 + PeakValley.NEEDLE_HALF_WIDTH);
        assertTrue(pxHalf > 18f && pxHalf < 26f);
    }

    @Test
    public void peakValley_shapeSpectrumIsOneContinuousDialFromLowToNeedles() {
        int n = 48;
        float[] db = new float[n];
        java.util.Arrays.fill(db, -100f);
        db[0] = Float.NaN;  // missing bins pass through untouched
        // main peak at 20 with flanks 5 dB below
        db[20] = -40f;
        db[19] = -45f;
        db[21] = -45f;
        // a second, weaker local peak at 30 (needle width capped at 0.45 of a bin)
        db[30] = -70f;
        db[29] = -75f;
        db[31] = -75f;
        // a low-frequency weak peak in bin 8 (w = 0.192 of a bin: a thin needle)
        db[8] = -70f;
        db[7] = -75f;
        db[9] = -75f;
        // a rising slope (no local maximum) leading up to the main peak: every bin sits between
        // a lower left neighbour and a higher right neighbour, so none of them is a peak
        db[13] = -98f;
        db[14] = -96f;
        db[15] = -94f;
        db[16] = -92f;
        db[17] = -90f;
        db[18] = -88f;

        float floor = -120f;
        float low = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_LOW];
        float med = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_MEDIUM];
        float high = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_HIGH];
        float[] outLow = new float[n], outMed = new float[n], outHigh = new float[n];
        PeakValley.shapeSpectrum(db, n, outLow, 48000.0 / 4096, low, floor);
        PeakValley.shapeSpectrum(db, n, outMed, 48000.0 / 4096, med, floor);
        PeakValley.shapeSpectrum(db, n, outHigh, 48000.0 / 4096, high, floor);

        // the flank of each peak is the bin adjacent to it (the higher peak when between two)
        int[] peakOf = new int[n];
        java.util.Arrays.fill(peakOf, -1);
        peakOf[7] = 8;
        peakOf[9] = 8;
        peakOf[19] = 20;
        peakOf[21] = 20;
        peakOf[29] = 30;
        peakOf[31] = 30;
        // every bin matches the closed form at every 档位: peaks unchanged, flanks narrowed by
        // the geometric width rule, all other bins pressed linearly toward the floor
        for (int i = 1; i < n; i++) {
            if (i == 8 || i == 20 || i == 30) {
                for (float[] res : new float[][]{outLow, outMed, outHigh}) {
                    assertEquals(db[i], res[i], 0f);
                }
                continue;
            }
            for (float s : new float[]{low, med, high}) {
                float[] res = s == low ? outLow : s == med ? outMed : outHigh;
                float expect = peakOf[i] >= 0
                        ? flankExpect(db[i], db[peakOf[i]], peakOf[i], s, floor)
                        : farExpect(db[i], s, floor);
                assertEquals(expect, res[i], 1e-2f);
                assertTrue(res[i] <= db[i] + 1e-4f); // nothing is ever raised
            }
            assertTrue(outLow[i] > outMed[i] && outMed[i] > outHigh[i]);
        }
        // 低: valleys and flanks stay above the floor (no clipping yet); peaks are already
        // narrowed: the flanks sink clearly below their raw level
        for (int i = 1; i < n; i++) {
            if (i == 8 || i == 20 || i == 30) continue;
            assertTrue(outLow[i] >= floor);
        }
        assertTrue(outLow[19] < -45f - 5f && outMed[19] < outLow[19] - 5f);
        // 低 keeps just under half the background height; 中 presses the far background
        // far below the floor (clipped away), only flanks next to strong peaks stay above it
        assertTrue(outLow[5] > floor + 5f && outLow[5] < floor + 15f);
        assertTrue(outMed[5] < floor);
        assertTrue(outMed[19] > floor);
        // at 高(120) every non-peak bin is below the floor: only the peak bins remain visible,
        // the flanks form the needles with width needleHalfWidthBins(peakBin) of a bin
        float wMain = PeakValley.needleHalfWidthBins(20);
        float wLow = PeakValley.needleHalfWidthBins(8);
        float wWeak = PeakValley.needleHalfWidthBins(30);
        assertTrue(wLow < wMain);
        assertEquals(PeakValley.MAX_NEEDLE_BIN_FRACTION, wMain, 1e-6f);
        assertEquals(PeakValley.MAX_NEEDLE_BIN_FRACTION, wWeak, 1e-6f);
        float needleMain = floor - (-40f - floor) * (1f - wMain) / wMain;
        float needleLow = floor - (-70f - floor) * (1f - wLow) / wLow;
        float needleWeak = floor - (-70f - floor) * (1f - wWeak) / wWeak;
        float farBelow = floor - PeakValley.FULL_PRESS_DROP_DB;
        for (int i = 1; i < n; i++) {
            if (i == 8 || i == 20 || i == 30) {
                assertEquals(db[i], outHigh[i], 0f);
            } else if (i == 19 || i == 21) {
                assertEquals(needleMain, outHigh[i], 1e-2f);
            } else if (i == 7 || i == 9) {
                assertEquals(needleLow, outHigh[i], 1e-2f);
            } else if (i == 29 || i == 31) {
                assertEquals(needleWeak, outHigh[i], 1e-2f);
            } else {
                assertEquals(farBelow, outHigh[i], 1e-3f);
                assertTrue(outHigh[i] < floor - 100f);
            }
            if (i != 8 && i != 20 && i != 30) assertTrue(outHigh[i] < floor);
        }
        // every needle's geometric half-width at the floor is its w of a bin:
        // frac = H / (H + drop) = w (depends on the peak's bin, not on the peak's height)
        for (int i : new int[]{19, 21}) assertEquals(wMain, (-40f - floor) / (-40f - outHigh[i]), 1e-4f);
        for (int i : new int[]{7, 9}) assertEquals(wLow, (-70f - floor) / (-70f - outHigh[i]), 1e-4f);
        for (int i : new int[]{29, 31}) assertEquals(wWeak, (-70f - floor) / (-70f - outHigh[i]), 1e-4f);
        // on the log axis an uncapped low-frequency needle spans the same relative frequency as
        // any other uncapped one: 1 + NEEDLE_HALF_WIDTH on the right side
        assertEquals(1f + PeakValley.NEEDLE_HALF_WIDTH, (8 + wLow) / 8f, 1e-5f);
        // the capped needles are narrower than that (their bins are tiny on the log axis)
        assertTrue((20 + wMain) / 20f < 1f + PeakValley.NEEDLE_HALF_WIDTH);
        assertTrue((30 + wWeak) / 30f < 1f + PeakValley.NEEDLE_HALF_WIDTH);

        // strength 0 (off) leaves everything exactly as it was
        float[] same = new float[n];
        PeakValley.shapeSpectrum(db, n, same, 48000.0 / 4096, 0f, floor);
        for (int i = 0; i < n; i++) assertEquals(db[i], same[i], 0f);

        // in-place shaping gives the same result as shaping into a separate array
        float[] inPlace = db.clone();
        PeakValley.shapeSpectrum(inPlace, n, inPlace, 48000.0 / 4096, med, floor);
        for (int i = 0; i < n; i++) assertEquals(outMed[i], inPlace[i], 1e-4f);

        // the whole dial 0 → 120 is continuous and monotone: no step raises any bin, peaks stay
        float[] prev = db.clone();
        float[] cur = new float[n];
        for (float s = 5f; s <= 120f; s += 5f) {
            PeakValley.shapeSpectrum(db, n, cur, 48000.0 / 4096, s, floor);
            for (int i = 1; i < n; i++) {
                if (Float.isNaN(prev[i])) continue;
                assertTrue(cur[i] <= prev[i] + 1e-3f);
            }
            System.arraycopy(cur, 0, prev, 0, n);
        }
        // the same shaping with the default floor (SpectrumCore.MIN_DB) uses -140 as baseline
        float[] deep = new float[n];
        PeakValley.shapeSpectrum(db, n, deep, 48000.0 / 4096, low);
        assertEquals(-40f, deep[20], 0f);
        assertEquals(farExpect(db[15], low, SpectrumCore.MIN_DB), deep[15], 1e-2f);
        assertTrue(deep[15] >= SpectrumCore.MIN_DB);
    }
}
