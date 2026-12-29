package com.rois.spectroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** 峰值标注帧间稳定（滞回）单元测试。 */
public class PeakStabilizerTest {

    private static PeakFinder.Peak p(float freq, float db) {
        return new PeakFinder.Peak(freq, db, Math.round(freq / 10f));
    }

    @Test
    public void stabilizer_newPeakNeedsThreeFramesAndLingersTwoFrames() {
        PeakStabilizer st = new PeakStabilizer();
        List<PeakFinder.Peak> one = Collections.singletonList(p(200f, -60f));
        assertTrue(st.update(one, false).isEmpty()); // frame 1: pending
        assertTrue(st.update(one, false).isEmpty()); // frame 2: pending
        List<PeakFinder.Peak> shown = st.update(one, false); // frame 3: confirmed
        assertEquals(1, shown.size());
        assertEquals(200f, shown.get(0).freq, 1e-3f);
        assertEquals(1, st.update(one, false).size()); // stays while detected

        List<PeakFinder.Peak> none = Collections.emptyList();
        assertEquals(1, st.update(none, false).size()); // miss 1: still held
        assertEquals(1, st.update(none, false).size()); // miss 2: still held
        assertTrue(st.update(none, false).isEmpty());   // miss 3: gone
    }

    @Test
    public void stabilizer_heldPeakDroppedWhenCurveIsFlatAndRelevelledOnCurve() {
        PeakStabilizer st = new PeakStabilizer();
        List<PeakFinder.Peak> one = Collections.singletonList(p(200f, -60f));
        st.update(one, false);
        st.update(one, false);
        st.update(one, false); // confirmed

        float[] flat = new float[80];
        Arrays.fill(flat, -120f);
        assertTrue(st.update(Collections.<PeakFinder.Peak>emptyList(), false, flat).isEmpty());

        // confirm again, then hold while the curve still shows the peak a bit lower
        st.update(one, true);
        float[] curve = new float[80];
        Arrays.fill(curve, -120f);
        curve[19] = -80f;
        curve[20] = -70f;
        curve[21] = -80f;
        List<PeakFinder.Peak> held = st.update(Collections.<PeakFinder.Peak>emptyList(), false, curve);
        assertEquals(1, held.size());
        assertEquals(200f, held.get(0).freq, 1e-3f);
        assertEquals(-70f, held.get(0).db, 1e-3f);
    }

    @Test
    public void stabilizer_shortGlitchIsIgnored() {
        PeakStabilizer st = new PeakStabilizer();
        List<PeakFinder.Peak> one = Collections.singletonList(p(200f, -60f));
        st.update(one, false);
        st.update(one, false);
        assertTrue(st.update(Collections.<PeakFinder.Peak>emptyList(), false).isEmpty());
        // after the glitch it has to start counting again
        assertTrue(st.update(one, false).isEmpty());
        assertTrue(st.update(one, false).isEmpty());
        assertEquals(1, st.update(one, false).size());
    }

    @Test
    public void stabilizer_immediateAndMaxThreeStrongest() {
        PeakStabilizer st = new PeakStabilizer();
        List<PeakFinder.Peak> four = Arrays.asList(
                p(100f, -70f), p(200f, -50f), p(300f, -80f), p(400f, -60f));
        List<PeakFinder.Peak> shown = st.update(four, true, null, 3);
        assertEquals(3, shown.size());
        assertEquals(200f, shown.get(0).freq, 1e-3f);
        assertEquals(400f, shown.get(1).freq, 1e-3f);
        assertEquals(100f, shown.get(2).freq, 1e-3f);
        // a weaker new peak cannot displace a confirmed stronger one after confirming
        List<PeakFinder.Peak> next = Arrays.asList(
                p(100f, -70f), p(200f, -50f), p(300f, -80f), p(400f, -60f), p(500f, -90f));
        for (int i = 0; i < 5; i++) shown = st.update(next, false, null, 3);
        assertEquals(3, shown.size());
        assertEquals(200f, shown.get(0).freq, 1e-3f);
        assertEquals(400f, shown.get(1).freq, 1e-3f);
        assertEquals(100f, shown.get(2).freq, 1e-3f);
    }

    @Test
    public void stabilizer_configurableCountAndClamp() {
        List<PeakFinder.Peak> five = Arrays.asList(
                p(100f, -70f), p(200f, -50f), p(300f, -80f), p(400f, -60f), p(500f, -90f));
        assertEquals(5, new PeakStabilizer().update(five, true, null, 5).size());
        assertEquals(2, new PeakStabilizer().update(five, true, null, 2).size());
        assertEquals(1, new PeakStabilizer().update(five, true, null, 1).size());
        assertEquals(5, new PeakStabilizer().update(five, true, null, 99).size());
        assertEquals(PeakStabilizer.DEFAULT_PEAKS,
                new PeakStabilizer().update(five, true, null, 0).size());
        assertEquals(PeakStabilizer.MAX_PEAKS, PeakStabilizer.clampCount(99));
        assertEquals(10, PeakStabilizer.MAX_PEAKS);
        assertEquals(7, PeakStabilizer.clampCount(7)); // custom value above the presets
        assertEquals(PeakStabilizer.DEFAULT_PEAKS, PeakStabilizer.clampCount(-3));
        assertEquals(1, PeakStabilizer.DEFAULT_PEAKS);

        // lowering the limit drops the weakest confirmed peaks on the next frame
        PeakStabilizer st = new PeakStabilizer();
        st.update(five, true, null, 5);
        List<PeakFinder.Peak> two = st.update(five, false, null, 2);
        assertEquals(2, two.size());
        assertEquals(200f, two.get(0).freq, 1e-3f);
        assertEquals(400f, two.get(1).freq, 1e-3f);
    }
}
