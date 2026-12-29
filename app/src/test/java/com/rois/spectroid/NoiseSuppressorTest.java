package com.rois.spectroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** 去杂音（时域中值滤波）单元测试。 */
public class NoiseSuppressorTest {

    @Test
    public void noiseSuppressor_removesTransientKeepsSteady() {
        int bins = 8;
        NoiseSuppressor ns = new NoiseSuppressor(5, bins);
        float[] in = new float[bins];
        float[] out = new float[bins];
        for (int f = 0; f < 4; f++) {
            java.util.Arrays.fill(in, -60f);
            in[2] = -40f; // steady tone bin
            ns.process(in, out);
        }
        // transient frame: huge spike across all bins for one frame only
        java.util.Arrays.fill(in, -10f);
        ns.process(in, out);
        // median of [-60,-60,-60,-60,-10] = -60 for noise bins, and [-40.., -10] = -40 for the tone
        assertEquals(-60f, out[0], 0.01f);
        assertEquals(-60f, out[5], 0.01f);
        assertEquals(-40f, out[2], 0.01f);

        // and after the transient passes, the steady tone is still there
        java.util.Arrays.fill(in, -60f);
        in[2] = -40f;
        for (int f = 0; f < 4; f++) ns.process(in, out);
        assertEquals(-40f, out[2], 0.01f);
        assertEquals(-60f, out[0], 0.01f);
    }

    @Test
    public void noiseSuppressor_depthMapping() {
        // single on/off mode: off for 0, otherwise a ~1 s window in frames
        assertEquals(0, NoiseSuppressor.depthForStrength(0, 48000, 2048, 1.0));
        assertEquals(23, NoiseSuppressor.depthForStrength(1, 48000, 2048, 1.0));
        assertEquals(22, NoiseSuppressor.depthForStrength(1, 44100, 2048, 1.0));
        assertEquals(47, NoiseSuppressor.depthForStrength(1, 48000, 1024, 1.0));
        assertEquals(12, NoiseSuppressor.depthForStrength(1, 48000, 4096, 1.0));
        // hop-based (目标变换间隔): 20 ms hop = 960 samples at 48 kHz -> 50 frames per second
        assertEquals(50, NoiseSuppressor.depthForStrength(1, 48000, 960, 1.0));
        assertEquals(100, NoiseSuppressor.depthForStrength(1, 48000, 960, 2.0));
        assertEquals(250, NoiseSuppressor.depthForStrength(1, 48000, 960, 5.0));
        assertEquals(10, NoiseSuppressor.depthForStrength(1, 48000, 960, 0.2));
        assertEquals(0, NoiseSuppressor.depthForStrength(1, 48000, 0, 1.0));
        // window length in seconds stays ~1 s whatever the FFT size
        int d = NoiseSuppressor.depthForStrength(1, 48000, 4096, 1.0);
        double seconds = d * 4096.0 / 48000.0;
        assertEquals(1.0, seconds, 0.05);

        // adjustable window duration: depth scales linearly with the seconds
        assertEquals(12, NoiseSuppressor.depthForStrength(1, 48000, 2048, 0.5));
        assertEquals(47, NoiseSuppressor.depthForStrength(1, 48000, 2048, 2.0));
        assertEquals(70, NoiseSuppressor.depthForStrength(1, 48000, 2048, 3.0));
        assertEquals(117, NoiseSuppressor.depthForStrength(1, 48000, 2048, 5.0));
        for (double sec : new double[]{0.2, 0.5, 1.0, 2.0, 3.0, 5.0}) {
            int depth = NoiseSuppressor.depthForStrength(1, 48000, 2048, sec);
            double actual = depth * 2048.0 / 48000.0;
            assertEquals(sec, actual, 0.5 * 2048.0 / 48000.0 + 1e-9);
        }
        // clamped to [0.2, 5] seconds, invalid falls back to the default
        assertEquals(NoiseSuppressor.depthForStrength(1, 48000, 2048, 0.2),
                NoiseSuppressor.depthForStrength(1, 48000, 2048, 0.01));
        assertEquals(NoiseSuppressor.depthForStrength(1, 48000, 2048, 5.0),
                NoiseSuppressor.depthForStrength(1, 48000, 2048, 60.0));
        assertEquals(NoiseSuppressor.depthForStrength(1, 48000, 2048, NoiseSuppressor.DEFAULT_WINDOW_SECONDS),
                NoiseSuppressor.depthForStrength(1, 48000, 2048, Double.NaN));
        // 0 seconds = filter off, whatever the on/off flag says
        assertEquals(0.0, NoiseSuppressor.clampWindow(0.0), 1e-9);
        assertEquals(0, NoiseSuppressor.depthForStrength(1, 48000, 2048, 0.0));
        assertEquals(0, NoiseSuppressor.depthForStrength(1, 48000, 4096, 0.0));
        // negative is invalid -> falls back to the default 1 s window
        assertEquals(NoiseSuppressor.depthForStrength(1, 48000, 2048, NoiseSuppressor.DEFAULT_WINDOW_SECONDS),
                NoiseSuppressor.depthForStrength(1, 48000, 2048, -2.0));
        // waterfall delay of the filtered rows = half the median window (its centre)
        assertEquals(0, NoiseSuppressor.displayDelayFrames(0));
        assertEquals(0, NoiseSuppressor.displayDelayFrames(-5));
        assertEquals(1, NoiseSuppressor.displayDelayFrames(3));
        assertEquals(1, NoiseSuppressor.displayDelayFrames(2));
        assertEquals(11, NoiseSuppressor.displayDelayFrames(23));
        assertEquals(35, NoiseSuppressor.displayDelayFrames(70));
    }

    @Test
    public void noiseSuppressor_medianMatchesSortedForLargeWindow() {
        // wide window (like a 2 s setting) plus random values, odd and even depth:
        // median must match a sorted copy
        for (int depth : new int[]{94, 95}) {
            int bins = 4;
            NoiseSuppressor ns = new NoiseSuppressor(depth, bins);
            java.util.Random rnd = new java.util.Random(42);
            float[] in = new float[bins];
            float[] out = new float[bins];
            float[][] hist = new float[bins][depth];
            for (int f = 0; f < depth + 10; f++) {
                for (int b = 0; b < bins; b++) in[b] = rnd.nextFloat() * 100f - 100f;
                ns.process(in, out);
                for (int b = 0; b < bins; b++) {
                    System.arraycopy(hist[b], 0, hist[b], 1, depth - 1);
                    hist[b][0] = in[b];
                }
                if (f >= depth - 1) {
                    for (int b = 0; b < bins; b++) {
                        float[] sorted = hist[b].clone();
                        java.util.Arrays.sort(sorted);
                        float expect = (depth & 1) == 1 ? sorted[depth / 2]
                                : 0.5f * (sorted[depth / 2 - 1] + sorted[depth / 2]);
                        assertEquals(expect, out[b], 1e-4f);
                    }
                }
            }
        }
    }

    @Test
    public void noiseSuppressor_presetsWeakMediumStrong() {
        int n = NoiseSuppressor.PRESET_NAMES.length;
        assertEquals(3, n);
        assertEquals("弱", NoiseSuppressor.PRESET_NAMES[NoiseSuppressor.PRESET_WEAK]);
        assertEquals("中", NoiseSuppressor.PRESET_NAMES[NoiseSuppressor.PRESET_MEDIUM]);
        assertEquals("强", NoiseSuppressor.PRESET_NAMES[NoiseSuppressor.PRESET_STRONG]);
        // longer window = stronger suppression: 弱 < 中 < 强
        for (int i = 1; i < n; i++) {
            assertTrue(NoiseSuppressor.PRESET_WINDOW_SECONDS[i] > NoiseSuppressor.PRESET_WINDOW_SECONDS[i - 1]);
        }
        for (double w : NoiseSuppressor.PRESET_WINDOW_SECONDS) {
            assertTrue(w >= NoiseSuppressor.MIN_WINDOW_SECONDS && w <= NoiseSuppressor.MAX_WINDOW_SECONDS);
        }
        // 中 = the original default window
        assertEquals(NoiseSuppressor.DEFAULT_WINDOW_SECONDS,
                NoiseSuppressor.PRESET_WINDOW_SECONDS[NoiseSuppressor.PRESET_MEDIUM], 1e-9);
        for (int i = 0; i < n; i++) {
            float w = (float) NoiseSuppressor.PRESET_WINDOW_SECONDS[i];
            assertEquals(i, NoiseSuppressor.presetFor(w));
            assertEquals(NoiseSuppressor.PRESET_NAMES[i], NoiseSuppressor.presetName(w));
        }
        // presets lowered one notch: 弱 0.5 s / 中 1 s / 强 3 s
        assertEquals(0.5, NoiseSuppressor.PRESET_WINDOW_SECONDS[NoiseSuppressor.PRESET_WEAK], 1e-9);
        assertEquals(1.0, NoiseSuppressor.PRESET_WINDOW_SECONDS[NoiseSuppressor.PRESET_MEDIUM], 1e-9);
        assertEquals(3.0, NoiseSuppressor.PRESET_WINDOW_SECONDS[NoiseSuppressor.PRESET_STRONG], 1e-9);
        assertEquals(-1, NoiseSuppressor.presetFor(3.5));
        assertNull(NoiseSuppressor.presetName(3.5));
        // previous raised preset windows (1 / 2 / 5 s) move down; custom values are untouched
        assertEquals(0.5, NoiseSuppressor.migrateRaisedWindow(1.0), 1e-9);
        assertEquals(1.0, NoiseSuppressor.migrateRaisedWindow(2.0), 1e-9);
        assertEquals(3.0, NoiseSuppressor.migrateRaisedWindow(5.0), 1e-9);
        assertEquals(0.8, NoiseSuppressor.migrateRaisedWindow(0.8), 1e-9);
        assertEquals(0.2, NoiseSuppressor.migrateRaisedWindow(0.2), 1e-9);
        // stronger preset -> larger filter depth (more frames)
        int dWeak = NoiseSuppressor.depthForStrength(1, 48000, 2048, NoiseSuppressor.PRESET_WINDOW_SECONDS[0]);
        int dMed = NoiseSuppressor.depthForStrength(1, 48000, 2048, NoiseSuppressor.PRESET_WINDOW_SECONDS[1]);
        int dStrong = NoiseSuppressor.depthForStrength(1, 48000, 2048, NoiseSuppressor.PRESET_WINDOW_SECONDS[2]);
        assertTrue(dWeak < dMed && dMed < dStrong);
    }
}
