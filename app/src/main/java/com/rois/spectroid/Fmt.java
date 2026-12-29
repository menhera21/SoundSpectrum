package com.rois.spectroid;

import java.util.Locale;

/** Number formatting helpers shared by the UI. */
public final class Fmt {
    private Fmt() {
    }

    /** Compact frequency: 42.9 / 171.5 / 1.23k / 12.0k */
    public static String hz(double f) {
        if (f >= 10000) return String.format(Locale.US, "%.1fk", f / 1000.0);
        if (f >= 1000) return String.format(Locale.US, "%.2fk", f / 1000.0);
        if (f >= 100) return String.format(Locale.US, "%.1f", f);
        return String.format(Locale.US, "%.1f", f);
    }

    public static String hzUnit(double f) {
        return hz(f) + " Hz";
    }

    /** Frequency without decimals: 43 / 115 / 1234 (whole Hz). */
    public static String hzInt(double f) {
        return String.valueOf(Math.round(f));
    }

    /** Level without decimals: -92. */
    public static String dbInt(float db) {
        return String.valueOf(Math.round(db));
    }

    /**
     * Text of a peak label: whole Hz, optional " Hz" unit and optional whole-dB level
     * (e.g. "115", "115 Hz", "115 -92 dB", "115 Hz -92 dB"). Never shows decimals.
     */
    public static String peakLabel(double freq, float db, boolean withHzUnit, boolean withDb) {
        StringBuilder sb = new StringBuilder(hzInt(freq));
        if (withHzUnit) sb.append(" Hz");
        if (withDb) sb.append(' ').append(dbInt(db)).append(" dB");
        return sb.toString();
    }

    public static String db(float db) {
        if (db <= SpectrumCore.MIN_DB + 1) return "--";
        return String.format(Locale.US, "%.1f dB", db);
    }

    public static String dirName(double azimuthDeg) {
        double a = ((azimuthDeg % 360) + 360) % 360;
        int idx = (int) Math.floor((a + 22.5) / 45.0) % 8;
        String[] names = {Str.s("北"), Str.s("东北"), Str.s("东"), Str.s("东南"), Str.s("南"), Str.s("西南"), Str.s("西"), Str.s("西北")};
        return names[idx];
    }
}
