package com.rois.spectroid;

/**
 * Display dynamic range (显示动态范围): the span in dB between the fixed colour-scale top
 * (level 0 of the palette, {@link #TOP_DB}) and the lowest level that gets colour.
 * A bigger range shows weaker signals; a smaller range only shows strong ones.
 * Internally this is stored as the bottom of the scale in dBFS ({@code dbBottom}).
 * Presets in toolbar cycle order 大 (110 dB, default: faint signals get colour too) →
 * 中 (90 dB) → 小 (70 dB, only strong signals); a custom range in
 * [{@link #MIN_RANGE_DB}, {@link #MAX_RANGE_DB}] dB is also allowed.
 */
public final class DbFloor {
    private DbFloor() {}

    /** Top of the colour scale in dBFS (fixed: 0 dBFS maps to -10 on the scale). */
    public static final float TOP_DB = -10.0f;
    /** Allowed floor (bottom of the scale) in dBFS. */
    public static final float MIN_DB = -140.0f;   // SpectrumCore.MIN_DB
    public static final float MAX_DB = -30.0f;    // must stay below the top of the scale
    /** Default floor: 大 (110 dB, -120 dBFS). */
    public static final float DEFAULT_DB = -120.0f;
    /** Allowed dynamic range in dB (= TOP_DB - floor). */
    public static final float MIN_RANGE_DB = TOP_DB - MAX_DB;   // 20 dB
    public static final float MAX_RANGE_DB = TOP_DB - MIN_DB;   // 130 dB

    // ordered from the smallest range (weakest effect) to the largest, same as the other
    // toolbar cycles (去杂音 弱→中→强, 峰谷 低→中→高)
    public static final int PRESET_SMALL = 0;
    public static final int PRESET_MEDIUM = 1;
    public static final int PRESET_LARGE = 2;
    public static final String[] PRESET_NAMES = {"小", "中", "大"};
    public static final float[] PRESET_DB = {-80.0f, -100.0f, DEFAULT_DB}; // 70 / 90 / 110 dB

    /** Dynamic range in dB for a floor: -10 dBFS - floor. */
    public static float rangeDb(float floorDb) {
        return TOP_DB - floorDb;
    }

    /** Floor in dBFS for a dynamic range: -10 dBFS - range. */
    public static float floorForRange(float rangeDb) {
        return TOP_DB - rangeDb;
    }

    /** Index of the preset this floor matches, or -1 when it is a custom value. */
    public static int presetFor(float db) {
        for (int i = 0; i < PRESET_DB.length; i++) {
            if (Math.abs(db - PRESET_DB[i]) < 1e-3f) return i;
        }
        return -1;
    }

    /** Preset name ("大"/"中"/"小") for a preset floor, or null for a custom value. */
    public static String presetName(float db) {
        int i = presetFor(db);
        return i >= 0 ? Str.s(PRESET_NAMES[i]) : null;
    }

    public static float clamp(float db) {
        if (Float.isNaN(db)) return DEFAULT_DB;
        if (db < MIN_DB) return MIN_DB;
        if (db > MAX_DB) return MAX_DB;
        return db;
    }

    /**
     * Next preset in the toolbar cycle, starting from the default: 大 → 中 → 小 → 大; a custom
     * value goes to 大 first.
     */
    public static float next(float db) {
        int i = presetFor(db);
        if (i < 0) return PRESET_DB[PRESET_LARGE];
        return PRESET_DB[(i + PRESET_DB.length - 1) % PRESET_DB.length];
    }
}
