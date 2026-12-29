package com.rois.spectroid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Standing-wave (room mode) calculation for a rectangular room with rigid walls:
 *
 *   f(nx,ny,nz) = (c/2) * sqrt((nx/L)^2 + (ny/W)^2 + (nz/H)^2)
 */
public final class RoomModes {
    public enum Type {
        AXIAL(Str.s("轴向")), TANGENTIAL(Str.s("切向")), OBLIQUE(Str.s("斜向"));

        public final String label;

        Type(String label) {
            this.label = label;
        }
    }

    public static final class Mode {
        public final double freq;
        public final int nx;
        public final int ny;
        public final int nz;
        public final Type type;
        public int cluster = 1;
        /** First (lowest) frequency of the cluster this mode belongs to. */
        public double clusterFreq;

        Mode(double freq, int nx, int ny, int nz, Type type) {
            this.freq = freq;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.type = type;
        }

        public String order() {
            return "(" + nx + "," + ny + "," + nz + ")";
        }
    }

    /** Default inputs used until the user has computed something. */
    public static final double DEFAULT_LENGTH = 4.0;
    public static final double DEFAULT_WIDTH = 3.0;
    public static final double DEFAULT_HEIGHT = 2.6;
    public static final double DEFAULT_TEMP_C = 20.0;
    public static final double DEFAULT_MAX_FREQ = 200.0;
    /** Upper bound on enumerated combinations before the calculation is refused. */
    public static final long MAX_ITERATIONS = 100_000L;
    /** Upper bound on generated modes: the result table creates many Views per mode. */
    public static final int MAX_MODES = 2000;

    private RoomModes() {
    }

    public static double speedOfSound(double tempC) {
        return 331.3 + 0.606 * tempC;
    }

    public static List<Mode> compute(double length, double width, double height,
                                     double tempC, double maxFreq) {
        double c = speedOfSound(tempC);
        int nxMax = (int) Math.floor(2.0 * maxFreq * length / c);
        int nyMax = (int) Math.floor(2.0 * maxFreq * width / c);
        int nzMax = (int) Math.floor(2.0 * maxFreq * height / c);
        List<Mode> modes = new ArrayList<>();
        double halfC = c / 2.0;
        for (int nx = 0; nx <= nxMax; nx++) {
            double fx = nx / length;
            for (int ny = 0; ny <= nyMax; ny++) {
                double fy = ny / width;
                for (int nz = 0; nz <= nzMax; nz++) {
                    if (nx == 0 && ny == 0 && nz == 0) continue;
                    double fz = nz / height;
                    double f = halfC * Math.sqrt(fx * fx + fy * fy + fz * fz);
                    if (f > maxFreq + 1e-6) continue;
                    int nonzero = (nx > 0 ? 1 : 0) + (ny > 0 ? 1 : 0) + (nz > 0 ? 1 : 0);
                    Type t = nonzero == 1 ? Type.AXIAL : (nonzero == 2 ? Type.TANGENTIAL : Type.OBLIQUE);
                    modes.add(new Mode(f, nx, ny, nz, t));
                }
            }
        }
        modes.sort(new Comparator<Mode>() {
            @Override
            public int compare(Mode a, Mode b) {
                int c1 = Double.compare(a.freq, b.freq);
                if (c1 != 0) return c1;
                if (a.type != b.type) return a.type.ordinal() - b.type.ordinal();
                if (a.nx != b.nx) return b.nx - a.nx;
                if (a.ny != b.ny) return b.ny - a.ny;
                return b.nz - a.nz;
            }
        });
        // cluster modes that lie within 1% of the lowest frequency of the cluster
        int i = 0;
        while (i < modes.size()) {
            int j = i + 1;
            double base = modes.get(i).freq;
            while (j < modes.size() && modes.get(j).freq <= base * 1.01) {
                j++;
            }
            int size = j - i;
            for (int k = i; k < j; k++) {
                modes.get(k).cluster = size;
                modes.get(k).clusterFreq = base;
            }
            i = j;
        }
        return modes;
    }

    /** Rough upper bound on the number of (nx,ny,nz) combinations enumerated. */
    public static long estimateIterations(double length, double width, double height,
                                          double tempC, double maxFreq) {
        double c = speedOfSound(tempC);
        long nx = (long) Math.floor(2.0 * maxFreq * length / c) + 1;
        long ny = (long) Math.floor(2.0 * maxFreq * width / c) + 1;
        long nz = (long) Math.floor(2.0 * maxFreq * height / c) + 1;
        long product = nx * ny;
        if (nx != 0 && product / nx != ny) return Long.MAX_VALUE; // overflow
        long total = product * nz;
        if (product != 0 && total / product != nz) return Long.MAX_VALUE;
        return total;
    }

    /** Schroeder frequency estimate: fs = 2000 * sqrt(RT60 / V). */
    public static double schroeder(double length, double width, double height, double rt60) {
        double v = length * width * height;
        return 2000.0 * Math.sqrt(rt60 / v);
    }

    // ---- 重要程度（按模态类型、重合数和频率分级）----
    // 轴向（只沿一个方向）的驻波最强，切向次之，斜向最弱；在 Schroeder 频率以下（离散驻波主导的
    // 低频区），频率重合（1% 内）的模态会互相加强，重合数越多越重要。Schroeder 频率按常见居室
    // 混响时间 RT60 = 0.4 s 估算，只用于分级，不在结果里显示。
    // 评分 = 类型分（轴向 3 / 切向 2 / 斜向 1）×（低频区再乘 1 + 0.5 × 多出来的重合模态数）；
    // ≥ 3 重要，≥ 2 中等，其余次要。
    public static final double ASSUMED_RT60 = 0.4;
    public static final int IMPORTANCE_HIGH = 0;
    public static final int IMPORTANCE_MEDIUM = 1;
    public static final int IMPORTANCE_LOW = 2;
    public static final String[] IMPORTANCE_NAMES = {"重要", "中等", "次要"};
    public static final String[] IMPORTANCE_HINTS = {
            "轴向 / 低频重合", "切向 / 低频斜向重合", "斜向"};

    /**
     * Importance score of a mode below the Schroeder frequency (low-frequency region where
     * discrete room modes dominate): axial 3, tangential 2, oblique 1; +50 % for every extra
     * coincident mode of its cluster. Above the Schroeder frequency the cluster bonus is ignored.
     */
    public static double importanceScore(Mode m, double schroederFreq) {
        double base = m.type == Type.AXIAL ? 3.0 : (m.type == Type.TANGENTIAL ? 2.0 : 1.0);
        double clusterBase = m.clusterFreq > 0 ? m.clusterFreq : m.freq;
        if (clusterBase <= schroederFreq) {
            base *= 1.0 + 0.5 * Math.max(0, m.cluster - 1);
        }
        return base;
    }

    /** Importance tier: {@link #IMPORTANCE_HIGH}, {@link #IMPORTANCE_MEDIUM} or {@link #IMPORTANCE_LOW}. */
    public static int importanceLevel(Mode m, double schroederFreq) {
        double s = importanceScore(m, schroederFreq);
        if (s >= 3.0) return IMPORTANCE_HIGH;
        if (s >= 2.0) return IMPORTANCE_MEDIUM;
        return IMPORTANCE_LOW;
    }

    /** Sub-groups by the dimensions a mode depends on, in display order. */
    public static final String[] DIMENSION_GROUPS = {
            "长", "宽", "高", "长+宽", "长+高", "宽+高", "长+宽+高"};

    /** Index into {@link #DIMENSION_GROUPS} for the dimensions a mode depends on. */
    public static int dimensionGroup(Mode m) {
        int mask = (m.nx > 0 ? 1 : 0) | (m.ny > 0 ? 2 : 0) | (m.nz > 0 ? 4 : 0);
        switch (mask) {
            case 1: return 0; // 长
            case 2: return 1; // 宽
            case 4: return 2; // 高
            case 3: return 3; // 长+宽
            case 5: return 4; // 长+高
            case 6: return 5; // 宽+高
            default: return 6; // 长+宽+高
        }
    }

    /**
     * Modes that belong to the given dimension group (index into {@link #DIMENSION_GROUPS}),
     * in ascending frequency order.
     */
    public static List<Mode> modesInDimension(List<Mode> modes, int dimGroup) {
        List<Mode> out = new ArrayList<>();
        for (int i = 0; i < modes.size(); i++) {
            Mode m = modes.get(i);
            if (dimensionGroup(m) == dimGroup) out.add(m);
        }
        return out;
    }

    /**
     * Order label of a mode inside its dimension group. A single-axis mode is just its harmonic
     * number ("2 倍" = 2nd harmonic along that axis); a multi-axis mode lists the harmonic of
     * every axis it involves, e.g. "长2 宽1" or "长1 宽1 高1".
     */
    public static String orderLabel(Mode m) {
        int axes = (m.nx > 0 ? 1 : 0) + (m.ny > 0 ? 1 : 0) + (m.nz > 0 ? 1 : 0);
        if (axes == 1) {
            int n = m.nx > 0 ? m.nx : (m.ny > 0 ? m.ny : m.nz);
            return n + Str.s(" 倍");
        }
        StringBuilder sb = new StringBuilder();
        if (m.nx > 0) sb.append('长').append(m.nx);
        if (m.ny > 0) {
            if (sb.length() > 0) sb.append(' ');
            sb.append('宽').append(m.ny);
        }
        if (m.nz > 0) {
            if (sb.length() > 0) sb.append(' ');
            sb.append('高').append(m.nz);
        }
        return sb.toString();
    }
}
