package com.rois.spectroid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Stabilises detected peaks across frames (hysteresis): a new peak must be detected in
 * {@link #STABLE_FRAMES} consecutive frames before it is shown, and a shown peak must be missing
 * for that many frames before it disappears, so noise-driven peaks do not flicker (especially
 * with 去杂音 off). At most the configured number of confirmed peaks (设置 → 峰值标注数量,
 * default {@link #DEFAULT_PEAKS}, range {@link #MIN_PEAKS}–{@link #MAX_PEAKS}) are shown,
 * strongest first.
 */
public final class PeakStabilizer {
    /** Default and allowed range of how many peak labels are shown at once. */
    public static final int DEFAULT_PEAKS = 1;
    public static final int MIN_PEAKS = 1;
    public static final int MAX_PEAKS = 10;
    /** Consecutive frames a peak must persist to appear / stay gone to vanish. */
    public static final int STABLE_FRAMES = 3;

    /** Clamps a configured peak count: below 1 (missing / bad pref) falls back to the default. */
    public static int clampCount(int count) {
        if (count < MIN_PEAKS) return DEFAULT_PEAKS;
        return Math.min(count, MAX_PEAKS);
    }

    private static final class Track {
        PeakFinder.Peak peak;
        int hits;
        int misses;

        Track(PeakFinder.Peak peak, int hits, int misses) {
            this.peak = peak;
            this.hits = hits;
            this.misses = misses;
        }
    }

    private final List<Track> tracks = new ArrayList<>();

    public void clear() {
        tracks.clear();
    }

    /**
     * Feeds the peaks detected in the current frame ({@code cur}, strongest first) and returns
     * the peaks to show. {@code immediate} skips the hysteresis (used while paused or right
     * after a mask / display change): the current peaks are shown at once.
     */
    public List<PeakFinder.Peak> update(List<PeakFinder.Peak> cur, boolean immediate) {
        return update(cur, immediate, null, DEFAULT_PEAKS);
    }

    /**
     * Same as {@link #update(List, boolean)}, but a held (temporarily missing) peak is kept only
     * while the drawn curve {@code disp} still has a local maximum at its bin, and is re-levelled
     * to that curve — so a label never floats over a flat part of the curve.
     */
    public List<PeakFinder.Peak> update(List<PeakFinder.Peak> cur, boolean immediate, float[] disp) {
        return update(cur, immediate, disp, DEFAULT_PEAKS);
    }

    /** Same as above with an explicit limit {@code maxPeaks} ({@link #MIN_PEAKS}–{@link #MAX_PEAKS}). */
    public List<PeakFinder.Peak> update(List<PeakFinder.Peak> cur, boolean immediate, float[] disp,
                                        int maxPeaks) {
        int limit = clampCount(maxPeaks);
        List<Track> next = new ArrayList<>();
        if (immediate) {
            for (int i = 0; i < cur.size(); i++) {
                next.add(new Track(cur.get(i), STABLE_FRAMES, 0));
            }
        } else {
            boolean[] used = new boolean[cur.size()];
            for (int ti = 0; ti < tracks.size(); ti++) {
                Track t = tracks.get(ti);
                int match = -1;
                double bestD = Math.max(4.0, t.peak.freq * 0.015);
                for (int i = 0; i < cur.size(); i++) {
                    if (used[i]) continue;
                    double d = Math.abs(cur.get(i).freq - t.peak.freq);
                    if (d < bestD) {
                        bestD = d;
                        match = i;
                    }
                }
                if (match >= 0) {
                    used[match] = true;
                    t.peak = cur.get(match);
                    t.hits++;
                    t.misses = 0;
                    next.add(t);
                } else {
                    t.misses++;
                    // confirmed peaks linger for a couple of missing frames; pending ones are dropped at once
                    if (t.hits >= STABLE_FRAMES && t.misses < STABLE_FRAMES) {
                        if (disp == null) {
                            next.add(t);
                        } else {
                            PeakFinder.Peak on = PeakFinder.onCurve(t.peak, disp);
                            if (on != null) {
                                t.peak = on;
                                next.add(t);
                            }
                        }
                    }
                }
            }
            for (int i = 0; i < cur.size(); i++) {
                if (!used[i]) next.add(new Track(cur.get(i), 1, 0));
            }
        }
        List<Track> confirmed = new ArrayList<>();
        List<Track> pending = new ArrayList<>();
        for (int i = 0; i < next.size(); i++) {
            Track t = next.get(i);
            if (t.hits >= STABLE_FRAMES) confirmed.add(t);
            else pending.add(t);
        }
        Collections.sort(confirmed, (a, b) -> Float.compare(b.peak.db, a.peak.db));
        while (confirmed.size() > limit) confirmed.remove(confirmed.size() - 1);
        tracks.clear();
        tracks.addAll(confirmed);
        tracks.addAll(pending);
        List<PeakFinder.Peak> out = new ArrayList<>(confirmed.size());
        for (int i = 0; i < confirmed.size(); i++) out.add(confirmed.get(i).peak);
        return out;
    }
}
