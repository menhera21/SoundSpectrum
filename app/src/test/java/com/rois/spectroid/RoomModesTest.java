package com.rois.spectroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/** 房间驻波计算单元测试。 */
public class RoomModesTest {

    @Test
    public void roomModes_basicValues() {
        double c = RoomModes.speedOfSound(20); // 343.42
        assertEquals(343.42, c, 0.01);
        List<RoomModes.Mode> modes = RoomModes.compute(4.0, 3.0, 2.6, 20, 300);
        assertFalse(modes.isEmpty());
        // sorted ascending
        for (int i = 1; i < modes.size(); i++) {
            assertTrue(modes.get(i).freq >= modes.get(i - 1).freq);
        }
        // first three axial modes: L=4, W=3, H=2.6
        assertEquals(c / (2 * 4.0), modes.get(0).freq, 0.01);
        assertEquals(1, modes.get(0).nx);
        assertEquals(RoomModes.Type.AXIAL, modes.get(0).type);
        assertEquals(c / (2 * 3.0), modes.get(1).freq, 0.01);
        assertEquals(c / (2 * 2.6), modes.get(2).freq, 0.01);

        // tangential (1,1,0) = sqrt((c/2L)^2 + (c/2W)^2)
        double expectedTang = Math.sqrt(Math.pow(c / 8.0, 2) + Math.pow(c / 6.0, 2));
        RoomModes.Mode tang = findMode(modes, 1, 1, 0);
        assertNotNull(tang);
        assertEquals(expectedTang, tang.freq, 0.01);
        assertEquals(RoomModes.Type.TANGENTIAL, tang.type);

        // oblique (1,1,1)
        double expectedObl = Math.sqrt(Math.pow(c / 8.0, 2) + Math.pow(c / 6.0, 2) + Math.pow(c / 5.2, 2));
        RoomModes.Mode obl = findMode(modes, 1, 1, 1);
        assertNotNull(obl);
        assertEquals(expectedObl, obl.freq, 0.01);
        assertEquals(RoomModes.Type.OBLIQUE, obl.type);
    }

    @Test
    public void roomModes_clusterDetected() {
        // 4.0 x 3.0 room: 4th length mode and 3rd width mode coincide (171.7 Hz)
        List<RoomModes.Mode> modes = RoomModes.compute(4.0, 3.0, 2.6, 20, 300);
        RoomModes.Mode m1 = findMode(modes, 4, 0, 0);
        RoomModes.Mode m2 = findMode(modes, 0, 3, 0);
        assertNotNull(m1);
        assertNotNull(m2);
        assertEquals(m1.freq, m2.freq, 0.01);
        assertTrue(m1.cluster >= 2);
        assertTrue(m2.cluster >= 2);
        assertEquals(m1.clusterFreq, m2.clusterFreq, 1e-9);
    }

    @Test
    public void roomModes_noZeroModeAndCutoff() {
        List<RoomModes.Mode> modes = RoomModes.compute(4.0, 3.0, 2.6, 20, 100);
        for (RoomModes.Mode m : modes) {
            assertTrue(m.freq <= 100.001);
            assertTrue(m.nx + m.ny + m.nz > 0);
        }
    }

    @Test
    public void roomModes_importanceLevels() {
        // axial (one direction) > tangential > oblique; below the Schroeder frequency coincident
        // modes reinforce each other, above it the cluster bonus is ignored
        double fs = 200.0;
        RoomModes.Mode axial = new RoomModes.Mode(50, 1, 0, 0, RoomModes.Type.AXIAL);
        RoomModes.Mode tang = new RoomModes.Mode(70, 1, 1, 0, RoomModes.Type.TANGENTIAL);
        RoomModes.Mode obl = new RoomModes.Mode(90, 1, 1, 1, RoomModes.Type.OBLIQUE);
        assertEquals(RoomModes.IMPORTANCE_HIGH, RoomModes.importanceLevel(axial, fs));
        assertEquals(RoomModes.IMPORTANCE_MEDIUM, RoomModes.importanceLevel(tang, fs));
        assertEquals(RoomModes.IMPORTANCE_LOW, RoomModes.importanceLevel(obl, fs));
        // two coincident tangential modes below fs score like one axial mode -> 重要
        tang.cluster = 2;
        assertEquals(3.0, RoomModes.importanceScore(tang, fs), 1e-9);
        assertEquals(RoomModes.IMPORTANCE_HIGH, RoomModes.importanceLevel(tang, fs));
        // the same pair above fs stays 中等
        RoomModes.Mode tangHigh = new RoomModes.Mode(250, 1, 1, 0, RoomModes.Type.TANGENTIAL);
        tangHigh.cluster = 2;
        tangHigh.clusterFreq = 249;
        assertEquals(RoomModes.IMPORTANCE_MEDIUM, RoomModes.importanceLevel(tangHigh, fs));
        // oblique: a pair stays 次要; three coincident ones below fs become 中等
        obl.cluster = 2;
        assertEquals(RoomModes.IMPORTANCE_LOW, RoomModes.importanceLevel(obl, fs));
        obl.cluster = 3;
        assertEquals(RoomModes.IMPORTANCE_MEDIUM, RoomModes.importanceLevel(obl, fs));
        // the same triplet above fs: cluster bonus ignored -> oblique 1 -> 次要
        obl.cluster = 3;
        obl.clusterFreq = 250;
        assertEquals(1.0, RoomModes.importanceScore(obl, fs), 1e-9);
        assertEquals(RoomModes.IMPORTANCE_LOW, RoomModes.importanceLevel(obl, fs));
        // in the 4 x 3 x 2.6 m room the lowest modes are axial: 42.9 / 57.2 / 66.0 Hz
        double roomFs = RoomModes.schroeder(4.0, 3.0, 2.6, RoomModes.ASSUMED_RT60);
        List<RoomModes.Mode> modes = RoomModes.compute(4.0, 3.0, 2.6, 20, 300);
        assertEquals(RoomModes.IMPORTANCE_HIGH, RoomModes.importanceLevel(modes.get(0), roomFs));
        assertEquals(RoomModes.IMPORTANCE_HIGH, RoomModes.importanceLevel(modes.get(1), roomFs));
        assertEquals(RoomModes.IMPORTANCE_HIGH, RoomModes.importanceLevel(modes.get(2), roomFs));
    }

    @Test
    public void roomModes_modesInDimension() {
        double fs = RoomModes.schroeder(4.0, 3.0, 2.6, RoomModes.ASSUMED_RT60);
        List<RoomModes.Mode> modes = RoomModes.compute(4.0, 3.0, 2.6, 20, 300);
        int[] counts = new int[3];
        for (RoomModes.Mode m : modes) counts[RoomModes.importanceLevel(m, fs)]++;
        // 4 x 3 x 2.6 m, 300 Hz: 128 modes split 37 / 42 / 49
        assertEquals(37, counts[RoomModes.IMPORTANCE_HIGH]);
        assertEquals(42, counts[RoomModes.IMPORTANCE_MEDIUM]);
        assertEquals(49, counts[RoomModes.IMPORTANCE_LOW]);
        int total = 0;
        for (int dg = 0; dg < RoomModes.DIMENSION_GROUPS.length; dg++) {
            List<RoomModes.Mode> list = RoomModes.modesInDimension(modes, dg);
            for (int i = 0; i < list.size(); i++) {
                assertEquals(dg, RoomModes.dimensionGroup(list.get(i)));
                if (i > 0) assertTrue("ascending inside a section", list.get(i).freq >= list.get(i - 1).freq);
            }
            total += list.size();
        }
        assertEquals("every mode is in exactly one dimension section", modes.size(), total);
        // 长 section: pure length axial modes, 1st..6th harmonic (42.9, 85.9 … 257.6 Hz)
        List<RoomModes.Mode> length = RoomModes.modesInDimension(modes, 0);
        assertEquals(6, length.size());
        assertEquals(RoomModes.Type.AXIAL, length.get(0).type);
        for (int i = 0; i < length.size(); i++) {
            assertEquals(i + 1, length.get(i).nx);
            assertEquals(0, length.get(i).ny);
            assertEquals(0, length.get(i).nz);
            assertEquals(Math.round(42.9275 * (i + 1)), Math.round(length.get(i).freq));
        }
        // 长+宽 section: tangential modes that depend only on length and width
        List<RoomModes.Mode> xy = RoomModes.modesInDimension(modes, 3);
        assertFalse(xy.isEmpty());
        for (RoomModes.Mode m : xy) {
            assertEquals(RoomModes.Type.TANGENTIAL, m.type);
            assertTrue(m.nx > 0 && m.ny > 0 && m.nz == 0);
        }
        // the 4th length harmonic and 3rd width harmonic coincide at 171.7 Hz (172 whole Hz)
        RoomModes.Mode x4 = findMode(length, 4, 0, 0);
        RoomModes.Mode y3 = findMode(RoomModes.modesInDimension(modes, 1), 0, 3, 0);
        assertNotNull(x4);
        assertNotNull(y3);
        assertEquals(172, Math.round(x4.freq));
        assertEquals(172, Math.round(y3.freq));
        assertTrue(x4.freq <= x4.clusterFreq * 1.01);
    }

    @Test
    public void roomModes_orderLabel() {
        assertEquals("1 倍", RoomModes.orderLabel(new RoomModes.Mode(43, 1, 0, 0, RoomModes.Type.AXIAL)));
        assertEquals("2 倍", RoomModes.orderLabel(new RoomModes.Mode(86, 2, 0, 0, RoomModes.Type.AXIAL)));
        assertEquals("3 倍", RoomModes.orderLabel(new RoomModes.Mode(244, 0, 3, 0, RoomModes.Type.AXIAL)));
        assertEquals("4 倍", RoomModes.orderLabel(new RoomModes.Mode(253, 0, 0, 4, RoomModes.Type.AXIAL)));
        assertEquals("长1 宽1", RoomModes.orderLabel(new RoomModes.Mode(96, 1, 1, 0, RoomModes.Type.TANGENTIAL)));
        assertEquals("长2 宽1", RoomModes.orderLabel(new RoomModes.Mode(132, 2, 1, 0, RoomModes.Type.TANGENTIAL)));
        assertEquals("宽2 高1", RoomModes.orderLabel(new RoomModes.Mode(175, 0, 2, 1, RoomModes.Type.TANGENTIAL)));
        assertEquals("长1 宽1 高1", RoomModes.orderLabel(new RoomModes.Mode(115, 1, 1, 1, RoomModes.Type.OBLIQUE)));
        assertEquals("长2 宽1 高2", RoomModes.orderLabel(new RoomModes.Mode(183, 2, 1, 2, RoomModes.Type.OBLIQUE)));
    }

    @Test
    public void roomModes_dimensionGroup() {
        RoomModes.Mode x = new RoomModes.Mode(50, 1, 0, 0, RoomModes.Type.AXIAL);
        RoomModes.Mode y = new RoomModes.Mode(60, 0, 1, 0, RoomModes.Type.AXIAL);
        RoomModes.Mode z = new RoomModes.Mode(70, 0, 0, 1, RoomModes.Type.AXIAL);
        RoomModes.Mode xy = new RoomModes.Mode(80, 1, 1, 0, RoomModes.Type.TANGENTIAL);
        RoomModes.Mode xz = new RoomModes.Mode(90, 1, 0, 1, RoomModes.Type.TANGENTIAL);
        RoomModes.Mode yz = new RoomModes.Mode(100, 0, 1, 1, RoomModes.Type.TANGENTIAL);
        RoomModes.Mode xyz = new RoomModes.Mode(110, 1, 1, 1, RoomModes.Type.OBLIQUE);
        assertEquals("长", RoomModes.DIMENSION_GROUPS[RoomModes.dimensionGroup(x)]);
        assertEquals("宽", RoomModes.DIMENSION_GROUPS[RoomModes.dimensionGroup(y)]);
        assertEquals("高", RoomModes.DIMENSION_GROUPS[RoomModes.dimensionGroup(z)]);
        assertEquals("长+宽", RoomModes.DIMENSION_GROUPS[RoomModes.dimensionGroup(xy)]);
        assertEquals("长+高", RoomModes.DIMENSION_GROUPS[RoomModes.dimensionGroup(xz)]);
        assertEquals("宽+高", RoomModes.DIMENSION_GROUPS[RoomModes.dimensionGroup(yz)]);
        assertEquals("长+宽+高", RoomModes.DIMENSION_GROUPS[RoomModes.dimensionGroup(xyz)]);
    }

    @Test
    public void roomModes_defaults() {
        assertEquals(4.0, RoomModes.DEFAULT_LENGTH, 1e-9);
        assertEquals(3.0, RoomModes.DEFAULT_WIDTH, 1e-9);
        assertEquals(2.6, RoomModes.DEFAULT_HEIGHT, 1e-9);
        assertEquals(20.0, RoomModes.DEFAULT_TEMP_C, 1e-9);
        assertEquals(200.0, RoomModes.DEFAULT_MAX_FREQ, 1e-9);
        List<RoomModes.Mode> modes = RoomModes.compute(RoomModes.DEFAULT_LENGTH,
                RoomModes.DEFAULT_WIDTH, RoomModes.DEFAULT_HEIGHT,
                RoomModes.DEFAULT_TEMP_C, RoomModes.DEFAULT_MAX_FREQ);
        assertEquals(44, modes.size());
        for (RoomModes.Mode m : modes) assertTrue(m.freq <= 200.001);
        // whole Hz only: the lowest mode 42.9 -> 43
        assertEquals(43, Math.round(modes.get(0).freq));
        assertEquals(42.9275, modes.get(0).freq, 0.001);
    }

    @Test
    public void roomModes_limitsRejectHugeResults() {
        // typical room at the default 200 Hz stays well under the mode limit
        assertTrue(RoomModes.compute(4.0, 3.0, 2.6, 20, 200).size() <= RoomModes.MAX_MODES);
        // 4x3x2.6 m up to 1000 Hz produces ~3600 modes -> over the table limit
        assertTrue(RoomModes.compute(4.0, 3.0, 2.6, 20, 1000).size() > RoomModes.MAX_MODES);
        // 10x10x10 m up to 1000 Hz is rejected before enumeration
        assertTrue(RoomModes.estimateIterations(10, 10, 10, 20, 1000) > RoomModes.MAX_ITERATIONS);
    }

    private static RoomModes.Mode findMode(List<RoomModes.Mode> modes, int nx, int ny, int nz) {
        for (RoomModes.Mode m : modes) {
            if (m.nx == nx && m.ny == ny && m.nz == nz) return m;
        }
        return null;
    }
}
