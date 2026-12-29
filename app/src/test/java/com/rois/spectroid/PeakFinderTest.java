package com.rois.spectroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;
import java.util.Arrays;

/** 峰值检测单元测试。 */
public class PeakFinderTest {

    @Test
    public void peakFinder_findsTwoPeaks() {
        int bins = 100;
        double binHz = 10;
        float[] db = new float[bins];
        java.util.Arrays.fill(db, -100f);
        for (int k = -3; k <= 3; k++) {
            db[30 + k] = -40f - 3f * Math.abs(k);
            db[70 + k] = -50f - 3f * Math.abs(k);
        }
        List<PeakFinder.Peak> peaks = PeakFinder.find(db, binHz, null, -85f, 5);
        assertEquals(2, peaks.size());
        assertEquals(300f, peaks.get(0).freq, 1f);
        assertEquals(-40f, peaks.get(0).db, 0.1f);
        assertEquals(700f, peaks.get(1).freq, 1f);
    }

    @Test
    public void peakFinder_respectsMask() {
        int bins = 100;
        double binHz = 10;
        float[] db = new float[bins];
        java.util.Arrays.fill(db, -100f);
        for (int k = -3; k <= 3; k++) {
            db[30 + k] = -40f - 3f * Math.abs(k);
            db[70 + k] = -50f - 3f * Math.abs(k);
        }
        FrequencyMask mask = new FrequencyMask();
        mask.addBandAuto(300, 24000);
        List<PeakFinder.Peak> peaks = PeakFinder.find(db, binHz, mask, -85f, 5);
        assertEquals(1, peaks.size());
        assertEquals(700f, peaks.get(0).freq, 1f);

        FrequencyMask cut = new FrequencyMask();
        cut.lowCutHz = 500f;
        List<PeakFinder.Peak> peaks2 = PeakFinder.find(db, binHz, cut, -85f, 5);
        assertEquals(1, peaks2.size());
        assertEquals(700f, peaks2.get(0).freq, 1f);
    }

    @Test
    public void peakFinder_floorIsRelativeToTheDisplayRange() {
        int bins = 100;
        double binHz = 10;
        float[] db = new float[bins];
        Arrays.fill(db, -110f);
        for (int k = -3; k <= 3; k++) {
            db[20 + k] = -75f - 2f * Math.abs(k); // 200 Hz, -75 dBFS
            db[50 + k] = -90f - 2f * Math.abs(k); // 500 Hz, -90 dBFS (within 30 dB of the strongest)
            db[80 + k] = -65f - 2f * Math.abs(k); // 800 Hz, -65 dBFS (strongest)
        }
        // 动态 大 (floor -120): all three peaks are visible in the display -> all labelled
        assertEquals(3, PeakFinder.find(db, binHz, null, -120f, 5).size());
        // 动态 中 (floor -100): the -90 dBFS peak is above the floor -> still labelled
        assertEquals(3, PeakFinder.find(db, binHz, null, -100f, 5).size());
        // 动态 小 (floor -80): only peaks above the display floor are labelled (-90 dBFS is off-screen)
        List<PeakFinder.Peak> small = PeakFinder.find(db, binHz, null, -80f, 5);
        assertEquals(2, small.size());
        assertEquals(800f, small.get(0).freq, 1f);
        assertEquals(200f, small.get(1).freq, 1f);
        // relative to the strongest peak too: one more than 30 dB below it is dropped even when
        // the display floor would allow it (strongest -65, weak -97 -> threshold -95)
        for (int k = -3; k <= 3; k++) db[35 + k] = -97f - 2f * Math.abs(k);
        List<PeakFinder.Peak> big = PeakFinder.find(db, binHz, null, -130f, 5);
        assertEquals(3, big.size());
        for (PeakFinder.Peak p : big) {
            assertTrue(Math.abs(p.freq - 350f) > 15f);
            assertTrue(p.db > -95f);
        }
    }

    @Test
    public void peakFinder_boundsRestrictPeaksAndRelativeThreshold() {
        int bins = 100;
        double binHz = 10;
        float[] db = new float[bins];
        Arrays.fill(db, -110f);
        for (int k = -3; k <= 3; k++) {
            db[10 + k] = -40f - 2f * Math.abs(k); // 100 Hz, very strong but out of view
            db[30 + k] = -75f - 2f * Math.abs(k); // 300 Hz, in view
            db[60 + k] = -80f - 2f * Math.abs(k); // 600 Hz, in view
        }
        // full spectrum: the 100 Hz peak is found; the in-view peaks are >30 dB below it -> dropped
        List<PeakFinder.Peak> all = PeakFinder.find(db, binHz, null, -120f, 5);
        assertEquals(1, all.size());
        assertEquals(100f, all.get(0).freq, 1f);
        // view 200-800 Hz: only in-view peaks are searched, and the -30 dB threshold is relative
        // to the strongest point in view (-75 dB) -> both 300 Hz and 600 Hz are labelled
        List<PeakFinder.Peak> view = PeakFinder.find(db, binHz, null, -120f, 200, 800, 5);
        assertEquals(2, view.size());
        assertEquals(300f, view.get(0).freq, 1f);
        assertEquals(600f, view.get(1).freq, 1f);
        // view 400-800 Hz: 300 Hz is outside; 600 Hz stays
        List<PeakFinder.Peak> narrow = PeakFinder.find(db, binHz, null, -120f, 400, 800, 5);
        assertEquals(1, narrow.size());
        assertEquals(600f, narrow.get(0).freq, 1f);
    }

    @Test
    public void peakFinder_onShapedCurveFindsNeedleThatIsOnlyAShoulderOnTheRawSpectrum() {
        // raw: strong rumble rising toward low frequencies, with a narrow tone at bin 5 that is
        // only ~1.7 dB above its left valley -> prominence on the raw spectrum is far below 6 dB
        double binHz = 10;
        float[] db = new float[40];
        Arrays.fill(db, -110f);
        db[1] = -70f;
        db[2] = -74f;
        db[3] = -80f;
        db[4] = -86.2f;
        db[5] = -84.5f;
        db[6] = -88.6f;
        db[7] = -92f;
        assertEquals(0, PeakFinder.find(db, binHz, null, -120f, 0, 400, 5).size());
        // with 峰谷增强 at 高 the same spectrum is drawn as a needle at bin 5
        float[] shaped = new float[db.length];
        PeakValley.shapeSpectrum(db, db.length, shaped, binHz, PeakValley.MAX_STRENGTH_DB, -120f);
        List<PeakFinder.Peak> found = PeakFinder.find(shaped, binHz, null, -120f, 0, 400, 5);
        assertEquals(1, found.size());
        assertEquals(50f, found.get(0).freq, 1f);
        // refining on the unshaped spectrum restores the sub-bin estimate (peak bin is 5)
        PeakFinder.Peak raw = PeakFinder.onCurve(found.get(0), db);
        assertTrue(raw != null);
        assertEquals(5, raw.bin);
        assertEquals(-84.5f, raw.db, 0.5f);
        // with binHz the sub-bin interpolation also refines the frequency
        PeakFinder.Peak refined = PeakFinder.onCurve(found.get(0), db, binHz);
        assertTrue(refined != null);
        assertEquals(5, refined.bin);
        assertEquals(47.931f, refined.freq, 0.1f);
    }

    @Test
    public void peakFinder_visibleOnCurveDropsSwallowedPeaksAndRelevels() {
        int bins = 60;
        double binHz = 10;
        float[] db = new float[bins];
        Arrays.fill(db, -100f);
        for (int k = -3; k <= 3; k++) {
            db[20 + k] = -60f - 2f * Math.abs(k); // strong peak at 200 Hz
            db[30 + k] = -66f - 2f * Math.abs(k); // weaker peak at 300 Hz
        }
        List<PeakFinder.Peak> found = PeakFinder.find(db, binHz, null, -105f, 8);
        assertEquals(2, found.size());
        assertEquals(200f, found.get(0).freq, 1f);
        assertEquals(300f, found.get(1).freq, 1f);
        // curve where 峰谷增强 pressed the weaker peak flat into the floor at -120 dB
        float[] shaped = db.clone();
        for (int i = 29; i < bins; i++) shaped[i] = -120f; // weaker peak and everything around it is flat
        List<PeakFinder.Peak> visible = PeakFinder.visibleOnCurve(found, shaped, 3);
        assertEquals(1, visible.size());
        assertEquals(200f, visible.get(0).freq, 1f);
        assertEquals(-60f, visible.get(0).db, 0.2f);

        // curve that keeps both peaks but lowers the weaker one: both stay, re-levelled to the curve
        float[] lowered = db.clone();
        lowered[30] = -74f;
        lowered[29] = -80f;
        lowered[31] = -80f;
        List<PeakFinder.Peak> both = PeakFinder.visibleOnCurve(found, lowered, 3);
        assertEquals(2, both.size());
        assertEquals(-60f, both.get(0).db, 0.2f);
        assertEquals(-74f, both.get(1).db, 0.2f);
        assertEquals(300f, both.get(1).freq, 1f);
    }
}
