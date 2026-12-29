package com.rois.spectroid;

/**
 * Temporal median across the frames of the filter window. Steady tones survive, clicks/coughs/
 * door slams (shorter than about half the window) do not. The window is drawn on the waterfall
 * as the "过滤区间" band at the top: inside the band the newest raw frames are shown, below it the
 * filtered result.
 */
public final class NoiseSuppressor {
    private final int depth;
    private final float[][] ring;
    private final float[] tmp;
    private int head;   // next write position
    private int count;  // number of valid frames (<= depth)

    public NoiseSuppressor(int depth, int bins) {
        if (depth < 1) {
            throw new IllegalArgumentException("depth must be >= 1");
        }
        this.depth = depth;
        ring = new float[depth][bins];
        tmp = new float[depth];
        reset();
    }

    /** Default length of the filter window (the "过滤区间" band at the top of the waterfall). */
    public static final double DEFAULT_WINDOW_SECONDS = 1.0;
    /** Allowed range for the user-adjustable window length, in seconds (0 = off). */
    public static final double MIN_WINDOW_SECONDS = 0.2;
    public static final double MAX_WINDOW_SECONDS = 5.0;

    // presets (强度): 弱 (0.5 s) / 中 (1 s, default) / 强 (3 s, the max: removes the most).
    public static final int PRESET_WEAK = 0;
    public static final int PRESET_MEDIUM = 1;
    public static final int PRESET_STRONG = 2;
    public static final String[] PRESET_NAMES = {"弱", "中", "强"};
    public static final double[] PRESET_WINDOW_SECONDS = {0.5, DEFAULT_WINDOW_SECONDS, 3.0};

    /** Preset window lengths of the previous version (one notch stronger: 1 / 2 / 5 s). */
    private static final double[] RAISED_PRESET_WINDOW_SECONDS = {1.0, 2.0, 5.0};

    /**
     * One-time migration for a window saved by the previous version: the raised preset lengths
     * (1 / 2 / 5 s) map down onto the current presets (0.5 / 1 / 3 s); any other (custom) value
     * is returned unchanged.
     */
    public static double migrateRaisedWindow(double windowSeconds) {
        for (int i = 0; i < RAISED_PRESET_WINDOW_SECONDS.length; i++) {
            if (Math.abs(windowSeconds - RAISED_PRESET_WINDOW_SECONDS[i]) < 1e-4) {
                return PRESET_WINDOW_SECONDS[i];
            }
        }
        return windowSeconds;
    }

    /** Index of the preset this window length matches, or -1 when it is a custom value. */
    public static int presetFor(double windowSeconds) {
        for (int i = 0; i < PRESET_WINDOW_SECONDS.length; i++) {
            if (Math.abs(windowSeconds - PRESET_WINDOW_SECONDS[i]) < 1e-4) return i;
        }
        return -1;
    }

    /** Preset name ("弱"/"中"/"强") for a preset window, or null for a custom value. */
    public static String presetName(double windowSeconds) {
        int i = presetFor(windowSeconds);
        return i >= 0 ? Str.s(PRESET_NAMES[i]) : null;
    }

    /**
     * Frame count for the filter: 0 = off. Off means either {@code strength <= 0} or a window of
     * 0 seconds. Otherwise the window spans {@code windowSeconds} seconds (clamped to
     * [{@link #MIN_WINDOW_SECONDS}, {@link #MAX_WINDOW_SECONDS}]), so the depth depends on the
     * frame period {@code hopSamples / sampleRate} (the transform hop from 设置 → 目标变换间隔):
     * e.g. 50 frames at 48 kHz / 20 ms hop / 1 s, 23 at a 4096 FFT with half-size hop.
     */
    public static int depthForStrength(int strength, int sampleRate, int hopSamples, double windowSeconds) {
        if (strength <= 0 || sampleRate <= 0 || hopSamples <= 0) return 0;
        double sec = clampWindow(windowSeconds);
        if (sec <= 0) return 0;
        int d = (int) Math.round(sec * sampleRate / hopSamples);
        return Math.max(3, d);
    }

    /**
     * Clamps a window length to the allowed range: 0 stays 0 (filter off), tiny positive values
     * are raised to {@link #MIN_WINDOW_SECONDS}, values above {@link #MAX_WINDOW_SECONDS} are
     * capped, and invalid (NaN / negative) values fall back to the default.
     */
    public static double clampWindow(double windowSeconds) {
        if (Double.isNaN(windowSeconds) || windowSeconds < 0) return DEFAULT_WINDOW_SECONDS;
        if (windowSeconds == 0) return 0;
        if (windowSeconds < MIN_WINDOW_SECONDS) return MIN_WINDOW_SECONDS;
        if (windowSeconds > MAX_WINDOW_SECONDS) return MAX_WINDOW_SECONDS;
        return windowSeconds;
    }

    public int depth() {
        return depth;
    }

    /**
     * How many frames the median-filtered output lags behind the newest raw frame: the median
     * of {@code depth} frames is centred about {@code depth / 2} frames back, so the waterfall
     * writes the filtered rows that many rows later — they stay hidden inside the filter band
     * and come out below its line exactly when the raw frame they belong to leaves the band.
     */
    public static int displayDelayFrames(int depth) {
        return Math.max(0, depth) / 2;
    }

    public void reset() {
        head = 0;
        count = 0;
    }

    /** Feeds one frame; writes the median-filtered frame into {@code out}. */
    public void process(float[] in, float[] out) {
        int bins = in.length;
        System.arraycopy(in, 0, ring[head], 0, bins);
        head = (head + 1) % depth;
        if (count < depth) count++;
        int n = count;
        for (int b = 0; b < bins; b++) {
            for (int i = 0; i < n; i++) {
                int idx = head - 1 - i;
                if (idx < 0) idx += depth;
                tmp[i] = ring[idx][b];
            }
            // quickselect: O(n) on average, keeps long windows (up to 5 s) cheap
            if ((n & 1) == 1) {
                out[b] = kth(tmp, n, n / 2);
            } else {
                float hi = kth(tmp, n, n / 2);
                float lo = kth(tmp, n, n / 2 - 1);
                out[b] = 0.5f * (lo + hi);
            }
        }
    }

    /** Returns the k-th smallest of a[0..n-1] (0-based), reordering the array in place. */
    private static float kth(float[] a, int n, int k) {
        int lo = 0, hi = n - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            // median-of-three: after this a[lo] <= a[mid] <= a[hi]
            if (a[mid] < a[lo]) swap(a, lo, mid);
            if (a[hi] < a[lo]) swap(a, lo, hi);
            if (a[hi] < a[mid]) swap(a, mid, hi);
            float pivot = a[mid];
            int i = lo, j = hi;
            while (i <= j) {
                while (a[i] < pivot) i++;
                while (a[j] > pivot) j--;
                if (i <= j) {
                    swap(a, i, j);
                    i++;
                    j--;
                }
            }
            // a[lo..j] <= pivot <= a[i..hi]; a[j+1..i-1] all equal pivot
            if (k <= j) {
                hi = j;
            } else if (k >= i) {
                lo = i;
            } else {
                return pivot;
            }
        }
        return a[k];
    }

    private static void swap(float[] a, int i, int j) {
        float t = a[i];
        a[i] = a[j];
        a[j] = t;
    }
}
