package com.rois.spectroid;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * One saved measurement: the spectrum that was on screen when the user pressed 保存, together
 * with the display settings it was shown with (frequency axis, dB floor, masks, 峰谷增强 档位, ...)
 * so the record can be redrawn exactly the same way in {@link SnapshotActivity}.
 *
 * <p>Plain data holder; reading/writing to disk lives in {@link SnapshotStore}.</p>
 */
public final class Snapshot {
    /** File id (base name of the record file), assigned by {@link SnapshotStore#save}. */
    public String id;
    /** Project name, editable by the user; defaults to the save time. */
    public String name = "";
    public long createdMs;

    // ---- acquisition / display settings at save time ----
    public int sampleRate;
    public int fftSize;
    public int bins;
    public float dbTop = -10f;
    public float dbBottom = DbFloor.DEFAULT_DB;
    public boolean log = true;
    public float rangeLo;
    public float rangeHi;
    public double nyquist;
    public boolean zoomed;      // user had zoomed / panned the axis
    public double visLo;        // visible axis range at save time (Hz)
    public double visHi;
    public float lowCutHz;
    public String bands = "";   // FrequencyMask.serialize() of the manually masked bands
    public boolean enhance;
    /** 峰谷增强档位: contrast strength 0–120 (see {@link PeakValley}); re-applied when viewing. */
    public float enhSuppressDb = PeakValley.DEFAULT_STRENGTH_DB;
    public boolean showPeaks;
    /** Whether peak labels were shown with the " Hz" unit. */
    public boolean peakUnit;
    /** Whether peak labels also showed their dB level. */
    public boolean peakDb;
    public boolean noiseOn;
    public float noiseWindowSec;

    // ---- data ----
    /**
     * Filtered (de-noised) spectrum in dB per bin, unshaped; when {@link #enhance} is set the
     * 峰谷增强 shaping at {@link #enhSuppressDb} is applied on top when the record is viewed.
     */
    public float[] spec = new float[0];
    /** Peak labels shown at save time. */
    public List<PeakFinder.Peak> peaks = new ArrayList<>();
    /**
     * Recorded process (empty for single-moment snapshots): one unshaped spectrum per captured
     * frame, same length/order as {@link #spec}.
     */
    public float[][] frames = new float[0][];
    /** Frame timestamps in milliseconds relative to the first frame (same length as frames). */
    public int[] frameTimesMs = new int[0];
    /** Duration of the recorded process in milliseconds (0 for single-moment snapshots). */
    public int recordMs;
    /** Legacy (older file format): kept so existing records still load; always empty now. */
    public float[] toneFreq = new float[0];
    public float[] toneDb = new float[0];

    public double binHz() {
        return fftSize > 0 ? (double) sampleRate / fftSize : 1.0;
    }

    public int toneCount() {
        return Math.min(toneFreq.length, toneDb.length);
    }

    /** True when this record holds a multi-frame recorded process (playback available). */
    public boolean hasFrames() {
        return frames != null && frames.length > 1;
    }

    /** Short one-line description for the record list, e.g. "FFT 4096 · 20–1000 Hz · 动态范围 90dB · 峰谷 中". */
    public String summary() {
        StringBuilder sb = new StringBuilder();
        if (recordMs > 0) {
            sb.append(Str.s("录制 ")).append(String.format(Locale.US, "%.1f", recordMs / 1000.0)).append(Str.s(" 秒 · "));
        }
        sb.append("FFT ").append(fftSize);
        if (rangeHi > 0f) {
            sb.append(" · ").append(num(rangeLo)).append("–").append(num(rangeHi)).append(" Hz");
        } else {
            sb.append(Str.s(" · 全范围"));
        }
        sb.append(Str.s(" · 动态范围 ")).append(Math.round(DbFloor.rangeDb(dbBottom))).append("dB");
        if (enhance) {
            String preset = PeakValley.presetName(enhSuppressDb);
            sb.append(Str.s(" · 峰谷 ")).append(preset != null ? preset : Str.s("自定义"));
        } else if (noiseOn) {
            sb.append(Str.s(" · 去杂音"));
        }
        return sb.toString();
    }

    /** Compacts a whole-valued float to an integer string, otherwise one decimal. */
    public static String num(float v) {
        if (Math.abs(v - Math.rint(v)) < 1e-4) return String.valueOf(Math.round(v));
        return String.format(Locale.US, "%.1f", v);
    }

    /** Default project name: the local date and time, "2026-12-27 14:35:10". */
    public static String defaultName(long timeMs) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(timeMs));
    }

    /** Trims the user's input; an empty name falls back to the time, overly long names are cut. */
    public static String cleanName(String raw, long nowMs) {
        String n = raw == null ? "" : raw.trim();
        if (n.isEmpty()) n = defaultName(nowMs);
        if (n.length() > 60) n = n.substring(0, 60);
        return n;
    }
}
