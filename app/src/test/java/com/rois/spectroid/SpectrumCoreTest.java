package com.rois.spectroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** FFT 与 SpectrumCore（含瀑布图列取值）单元测试。 */
public class SpectrumCoreTest {

    @Test
    public void fft_sineToneAmplitude() {
        int n = 4096;
        int sr = 48000;
        // pick an exact FFT bin (k=85 -> 996.09 Hz) so there is no scalloping loss
        double freq = 85.0 * sr / n;
        short[] samples = new short[n];
        for (int i = 0; i < n; i++) {
            samples[i] = (short) Math.round(0.5 * 32767 * Math.sin(2 * Math.PI * freq * i / sr));
        }
        SpectrumCore core = new SpectrumCore(n);
        float[] db = new float[core.bins()];
        core.compute(samples, 0, db);
        int peakBin = 1;
        for (int k = 2; k < db.length; k++) {
            if (db[k] > db[peakBin]) peakBin = k;
        }
        double binHz = (double) sr / n;
        int expectedBin = (int) Math.round(freq / binHz); // 85.33 -> 85
        assertTrue(Math.abs(peakBin - expectedBin) <= 1);
        // full-scale 0.5 sine = -6.02 dBFS
        assertEquals(-6.02, db[peakBin], 0.6);
        // far away bins are deep
        assertTrue(db[400] < -80);
        assertEquals(SpectrumCore.MIN_DB, db[0], 1e-6);
    }

    @Test
    public void fft_impulseFlatSpectrum() {
        int n = 1024;
        Fft fft = new Fft(n);
        float[] re = new float[n];
        float[] im = new float[n];
        re[0] = 1f;
        fft.transform(re, im);
        for (int k = 0; k < n; k++) {
            assertEquals(1.0, Math.sqrt(re[k] * re[k] + im[k] * im[k]), 1e-4);
        }
    }

    @Test
    public void columnValue_maxOfBinsInterpolatesAndRejectsOutOfRange() {
        float[] db = {-100f, -60f, -80f, -50f, -45f, -90f};
        double binHz = 10;
        // column spanning bins 2..4 picks the strongest
        assertEquals(-45f, SpectrumCore.columnValue(db, binHz, 20, 45), 1e-6f);
        // column narrower than one bin interpolates between neighbours
        float mid = SpectrumCore.columnValue(db, binHz, 39, 41); // centre bin 4.0 exactly -> db[4]
        assertEquals(-45f, mid, 1e-6f);
        float interp = SpectrumCore.columnValue(db, binHz, 34, 36); // centre bin 3.5 -> avg(db[3], db[4])
        assertEquals(-47.5f, interp, 1e-6f);
        // out of range (DC bin / beyond Nyquist) returns NaN
        assertTrue(Float.isNaN(SpectrumCore.columnValue(db, binHz, 0, 5)));
        assertTrue(Float.isNaN(SpectrumCore.columnValue(db, binHz, 100, 110)));
        assertTrue(Float.isNaN(SpectrumCore.columnValue(db, binHz, 59, 61)));
    }

    private static short[] sine(int n, int sr, double freq, double amp, double dc) {
        short[] x = new short[n];
        for (int i = 0; i < n; i++) {
            double v = dc + amp * 32767 * Math.sin(2 * Math.PI * freq * i / sr);
            x[i] = (short) Math.round(v);
        }
        return x;
    }

    @Test
    public void windowFunctionsKeepAmplitudeAndShapeSidelobes() {
        int n = 4096;
        int sr = 48000;
        float[] db = new float[n / 2 + 1];
        // every window is coherent-gain normalized: an exact-bin 0.5 sine reads about -6.02 dBFS
        double freq = 85.0 * sr / n;
        short[] exact = sine(n, sr, freq, 0.5, 0);
        for (int type = SpectrumCore.WIN_HANN; type <= SpectrumCore.WIN_BLACKMAN_HARRIS; type++) {
            SpectrumCore core = new SpectrumCore(n, type);
            assertEquals(type, core.windowType());
            core.compute(exact, 0, db);
            assertEquals(-6.02, db[85], 0.6);
        }
        // invalid type falls back to Hann
        assertEquals(SpectrumCore.WIN_HANN, new SpectrumCore(n, 99).windowType());
        assertEquals(SpectrumCore.WIN_HANN, SpectrumCore.clampWindowType(-1));
        // a tone between two bins: Blackman has much lower far sidelobes than Hann
        double offBin = 100.5 * sr / n;
        short[] off = sine(n, sr, offBin, 0.5, 0);
        float[] hann = new float[db.length];
        float[] blackman = new float[db.length];
        new SpectrumCore(n, SpectrumCore.WIN_HANN).compute(off, 0, hann);
        new SpectrumCore(n, SpectrumCore.WIN_BLACKMAN).compute(off, 0, blackman);
        int far = 108; // 7.5 bins above the tone: outside the main lobe of every window
        assertTrue("hann sidelobe " + hann[far], hann[far] > -80f);
        assertTrue("blackman sidelobe " + blackman[far], blackman[far] < hann[far] - 5f);
        assertTrue("blackman sidelobe " + blackman[far], blackman[far] < -70f);
        float[] bh = new float[db.length];
        new SpectrumCore(n, SpectrumCore.WIN_BLACKMAN_HARRIS).compute(off, 0, bh);
        assertTrue("blackman-harris sidelobe " + bh[far], bh[far] < blackman[far] - 10f);
        assertTrue("blackman-harris sidelobe " + bh[far], bh[far] < -90f);
    }

    @Test
    public void subtractDcRemovesOffsetLeakage() {
        int n = 4096;
        int sr = 48000;
        float[] offDb = new float[n / 2 + 1];
        float[] onDb = new float[n / 2 + 1];
        SpectrumCore core = new SpectrumCore(n);
        // constant offset only
        short[] flat = new short[n];
        java.util.Arrays.fill(flat, (short) 1000);
        core.compute(flat, 0, offDb, false);
        core.compute(flat, 0, onDb, true);
        assertTrue(offDb[1] > -40f); // DC leaks into the low bins through the Hann window
        assertEquals(SpectrumCore.MIN_DB, onDb[1], 1e-6f);
        assertEquals(SpectrumCore.MIN_DB, onDb[2], 1e-6f);
        // offset + tone: the tone level is unchanged, the offset leakage at bin 1 is gone
        short[] tone = sine(n, sr, 85.0 * sr / n, 0.5, 1000);
        core.compute(tone, 0, offDb, false);
        core.compute(tone, 0, onDb, true);
        assertEquals(-6.02, offDb[85], 0.6);
        assertEquals(-6.02, onDb[85], 0.6);
        assertTrue(offDb[1] > -40f);
        assertTrue(onDb[1] < -100f);
    }

    @Test
    public void transformIntervalAndSmoothingHelpers() {
        // 目标变换间隔 -> hop in samples, independent of the FFT size
        assertEquals(960, SpectrumEngine.hopSamples(20f, 48000));
        assertEquals(441, SpectrumEngine.hopSamples(10f, 44100));
        assertEquals(2400, SpectrumEngine.hopSamples(50f, 48000));
        assertEquals(SpectrumEngine.hopSamples(SpectrumEngine.MIN_TRANSFORM_MS, 48000),
                SpectrumEngine.hopSamples(1f, 48000));
        assertEquals(SpectrumEngine.hopSamples(SpectrumEngine.MAX_TRANSFORM_MS, 48000),
                SpectrumEngine.hopSamples(9999f, 48000));
        assertEquals(SpectrumEngine.hopSamples(SpectrumEngine.DEFAULT_TRANSFORM_MS, 48000),
                SpectrumEngine.hopSamples(Float.NaN, 48000));
        // 指数平滑系数: α = 1 passes the frame through, α = 0.3 moves 30 % toward it
        assertEquals(-10f, SpectrumEngine.smoothStep(-40f, -10f, 1f), 1e-5f);
        assertEquals(-31f, SpectrumEngine.smoothStep(-40f, -10f, 0.3f), 1e-4f);
        assertEquals(SpectrumEngine.DEFAULT_SMOOTH_ALPHA, SpectrumEngine.clampSmoothAlpha(Float.NaN), 0f);
        assertEquals(SpectrumEngine.MIN_SMOOTH_ALPHA, SpectrumEngine.clampSmoothAlpha(0f), 0f);
        assertEquals(SpectrumEngine.MAX_SMOOTH_ALPHA, SpectrumEngine.clampSmoothAlpha(2f), 0f);
    }
}
