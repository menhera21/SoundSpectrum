package com.rois.spectroid;

/**
 * Turns a block of 16-bit PCM samples into a dBFS amplitude spectrum with a selectable window
 * function (设置 → 窗函数), coherent-gain normalized so a full-scale sine reads 0 dBFS. Can also
 * subtract the block's mean before windowing (去除直流).
 */
public final class SpectrumCore {
    public static final float MIN_DB = -140f;

    /** Window functions (设置 → 窗函数). */
    public static final int WIN_HANN = 0;      // Hann (default)
    public static final int WIN_RECT = 1;      // Rectangular (no window)
    public static final int WIN_FLAT_TOP = 2;  // Flat Top
    public static final int WIN_BLACKMAN = 3;  // Blackman
    public static final int WIN_BLACKMAN_HARRIS = 4;  // Blackman-Harris (4-term)
    public static final int WINDOW_COUNT = 5;

    private final int n;
    private final int windowType;
    private final Fft fft;
    private final float[] window;
    private final float windowSum;
    private final float[] re;
    private final float[] im;

    public SpectrumCore(int n) {
        this(n, WIN_HANN);
    }

    public SpectrumCore(int n, int windowType) {
        this.n = n;
        this.windowType = clampWindowType(windowType);
        fft = new Fft(n);
        window = buildWindow(n, this.windowType);
        double sum = 0;
        for (int i = 0; i < n; i++) sum += window[i];
        windowSum = (float) sum;
        re = new float[n];
        im = new float[n];
    }

    /** Unknown values fall back to Hann. */
    public static int clampWindowType(int type) {
        return type < WIN_HANN || type > WIN_BLACKMAN_HARRIS ? WIN_HANN : type;
    }

    /** Window coefficients for sample index i of an n-point transform. */
    private static float[] buildWindow(int n, int type) {
        float[] w = new float[n];
        for (int i = 0; i < n; i++) {
            double x = 2.0 * Math.PI * i / n;
            double v;
            switch (type) {
                case WIN_RECT:
                    v = 1.0;
                    break;
                case WIN_FLAT_TOP:
                    v = 0.21557895 - 0.41663158 * Math.cos(x) + 0.277263158 * Math.cos(2.0 * x)
                            - 0.083578947 * Math.cos(3.0 * x) + 0.006947368 * Math.cos(4.0 * x);
                    break;
                case WIN_BLACKMAN:
                    v = 0.42 - 0.5 * Math.cos(x) + 0.08 * Math.cos(2.0 * x);
                    break;
                case WIN_BLACKMAN_HARRIS:
                    v = 0.35875 - 0.48829 * Math.cos(x) + 0.14128 * Math.cos(2.0 * x)
                            - 0.01168 * Math.cos(3.0 * x);
                    break;
                case WIN_HANN:
                default:
                    v = 0.5 - 0.5 * Math.cos(x);
                    break;
            }
            w[i] = (float) v;
        }
        return w;
    }

    public int bins() {
        return n / 2 + 1;
    }

    public int windowType() {
        return windowType;
    }

    /** Computes the amplitude spectrum of {@code samples[offset .. offset+n)} into outDb[0..n/2]. */
    public void compute(short[] samples, int offset, float[] outDb) {
        compute(samples, offset, outDb, false);
    }

    /**
     * Computes the amplitude spectrum of {@code samples[offset .. offset+n)} into outDb[0..n/2].
     *
     * @param subtractDc true = subtract the mean of the block (去除直流) before windowing
     */
    public void compute(short[] samples, int offset, float[] outDb, boolean subtractDc) {
        float mean = 0f;
        if (subtractDc) {
            double sum = 0;
            for (int i = 0; i < n; i++) sum += samples[offset + i];
            mean = (float) (sum / n);
        }
        for (int i = 0; i < n; i++) {
            re[i] = (samples[offset + i] - mean) * window[i]; // short -> float, full scale is 32768
            im[i] = 0f;
        }
        fft.transform(re, im);
        float scale = 2f / (windowSum * 32768f);
        outDb[0] = MIN_DB;
        for (int k = 1; k <= n / 2; k++) {
            float mag = (float) Math.sqrt(re[k] * re[k] + im[k] * im[k]) * scale;
            float db = 20f * (float) Math.log10(mag + 1e-9f);
            if (db < MIN_DB) {
                db = MIN_DB;
            }
            outDb[k] = db;
        }
    }

    /**
     * dB value of one waterfall/spectrum pixel column covering {@code [fm0, fm1]} Hz: the
     * strongest bin inside the column, or an interpolated value when the column is narrower than
     * one bin (zoomed in). Returns NaN when the column lies outside the data.
     */
    public static float columnValue(float[] db, double binHz, double fm0, double fm1) {
        int b0 = (int) Math.ceil(fm0 / binHz);
        int b1 = (int) Math.floor(fm1 / binHz);
        int last = db.length - 1;
        if (b1 < b0) {
            // zoomed in beyond one bin per pixel: interpolate
            double k = ((fm0 + fm1) * 0.5) / binHz;
            int k0 = (int) Math.floor(k);
            if (k0 < 1 || k0 + 1 > last) return Float.NaN;
            float t = (float) (k - k0);
            return db[k0] * (1f - t) + db[k0 + 1] * t;
        }
        if (b1 < 1 || b0 > last) return Float.NaN;
        if (b0 < 1) b0 = 1;
        if (b1 > last) b1 = last;
        float best = -1e9f;
        for (int k = b0; k <= b1; k++) {
            if (db[k] > best) best = db[k];
        }
        return best;
    }
}
