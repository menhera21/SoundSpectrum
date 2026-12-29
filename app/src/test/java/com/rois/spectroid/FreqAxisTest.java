package com.rois.spectroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 频率轴映射与缩放单元测试。 */
public class FreqAxisTest {

    @Test
    public void axis_roundTripAndZoom() {
        FreqAxis axis = new FreqAxis();
        axis.setLog(true);
        axis.setNyquist(24000);
        float left = 10, right = 1010;
        double[] freqs = {20, 50, 440, 1000, 12345, 24000};
        for (double f : freqs) {
            float x = axis.freqToX(f, left, right);
            double back = axis.xToFreq(x, left, right);
            assertEquals(f, back, f * 1e-3);
        }
        float xBefore = axis.freqToX(1000, left, right);
        axis.zoomBy(0.5, 1000);
        assertTrue(axis.isZoomed());
        assertEquals(xBefore, axis.freqToX(1000, left, right), 0.5f);
        double spanAfterZoom = axis.getHighFreq() / axis.getLowFreq();
        axis.panByU(1000); // huge pan -> clamps at max
        assertEquals(24000, axis.getHighFreq(), 1);
        axis.reset();
        assertFalse(axis.isZoomed());
        assertEquals(20, axis.getLowFreq(), 1e-6);
        assertEquals(24000, axis.getHighFreq(), 1e-6);
        assertTrue(spanAfterZoom > 1);

        axis.setLog(false);
        assertEquals(0, axis.getLowFreq(), 1e-6);
        float x = axis.freqToX(12000, left, right);
        assertEquals(510f, x, 0.5f); // midpoint of [10, 1010] for 0..24000 linear
        axis.setRangeFreq(1000, 2000);
        assertTrue(axis.getLowFreq() >= 999 && axis.getHighFreq() <= 2001);
    }

    @Test
    public void axis_zoomClampsAtMinimumSpan() {
        FreqAxis axis = new FreqAxis();
        axis.setNyquist(24000);
        for (int i = 0; i < 200; i++) axis.zoomBy(0.5, 1000);
        double ratio = axis.getHighFreq() / axis.getLowFreq();
        assertEquals(1.05, ratio, 0.01);
    }

    @Test
    public void axis_customRange() {
        FreqAxis axis = new FreqAxis();
        axis.setLog(true);
        axis.setNyquist(24000);
        axis.setRange(20, 200);
        assertEquals(20, axis.getLowFreq(), 1e-6);
        assertEquals(200, axis.getHighFreq(), 1e-6);
        assertFalse(axis.isZoomed());
        // 200 Hz sits at the right edge of the plot
        float x200 = axis.freqToX(200, 0, 1000);
        assertEquals(1000f, x200, 0.01f);
        // zoom / pan stay inside the configured range
        axis.zoomBy(0.5, 100);
        assertTrue(axis.isZoomed());
        axis.panByU(1000);
        assertEquals(200, axis.getHighFreq(), 1e-6);
        assertTrue(axis.getLowFreq() >= 20 - 1e-6);
        axis.setRangeFreq(10, 500);
        assertEquals(20, axis.getLowFreq(), 1e-6);
        assertEquals(200, axis.getHighFreq(), 1e-6);
        axis.reset();
        assertFalse(axis.isZoomed());
        // linear mode keeps the same configured range
        axis.setLog(false);
        assertEquals(20, axis.getLowFreq(), 1e-6);
        assertEquals(200, axis.getHighFreq(), 1e-6);
        // (0, 0) restores the default full range
        axis.setRange(0, 0);
        assertEquals(0, axis.getLowFreq(), 1e-6);
        assertEquals(24000, axis.getHighFreq(), 1e-6);
        // invalid range falls back to the full default
        axis.setLog(true);
        axis.setRange(500, 100);
        assertEquals(20, axis.getLowFreq(), 1e-6);
        assertEquals(24000, axis.getHighFreq(), 1e-6);
        // hi above nyquist is clamped
        axis.setRange(20, 50000);
        assertEquals(24000, axis.getHighFreq(), 1e-6);
    }
}
