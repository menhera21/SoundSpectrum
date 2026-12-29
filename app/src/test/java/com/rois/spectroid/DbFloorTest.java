package com.rois.spectroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 显示动态范围单元测试。 */
public class DbFloorTest {

    @Test
    public void dbFloor_presetsLargeMediumSmallAndCustomRange() {
        assertEquals(3, DbFloor.PRESET_NAMES.length);
        // dynamic range = -10 dBFS (top) - floor; 大 shows faint signals, 小 only strong ones
        assertTrue(DbFloor.rangeDb(DbFloor.PRESET_DB[DbFloor.PRESET_LARGE])
                > DbFloor.rangeDb(DbFloor.PRESET_DB[DbFloor.PRESET_MEDIUM]));
        assertTrue(DbFloor.rangeDb(DbFloor.PRESET_DB[DbFloor.PRESET_MEDIUM])
                > DbFloor.rangeDb(DbFloor.PRESET_DB[DbFloor.PRESET_SMALL]));
        assertEquals(-120f, DbFloor.PRESET_DB[DbFloor.PRESET_LARGE], 1e-3f);
        // the default 动态 range is 大 (110 dB, -120 dBFS)
        assertEquals(-120f, DbFloor.DEFAULT_DB, 1e-3f);
        assertEquals(DbFloor.DEFAULT_DB, DbFloor.PRESET_DB[DbFloor.PRESET_LARGE], 1e-3f);
        assertEquals(DbFloor.PRESET_LARGE, DbFloor.presetFor(DbFloor.DEFAULT_DB));
        assertEquals(-100f, DbFloor.PRESET_DB[DbFloor.PRESET_MEDIUM], 1e-3f);
        assertEquals(-80f, DbFloor.PRESET_DB[DbFloor.PRESET_SMALL], 1e-3f);
        assertEquals(110f, DbFloor.rangeDb(-120f), 1e-3f);
        assertEquals(90f, DbFloor.rangeDb(-100f), 1e-3f);
        assertEquals(70f, DbFloor.rangeDb(-80f), 1e-3f);
        assertEquals(-10f, DbFloor.TOP_DB, 1e-3f);
        for (float v : DbFloor.PRESET_DB) {
            assertTrue(v >= DbFloor.MIN_DB && v <= DbFloor.MAX_DB);
            float dr = DbFloor.rangeDb(v);
            assertTrue(dr >= DbFloor.MIN_RANGE_DB && dr <= DbFloor.MAX_RANGE_DB);
            assertEquals(v, DbFloor.floorForRange(dr), 1e-3f);
        }
        // recognition / naming
        assertEquals("大", DbFloor.PRESET_NAMES[DbFloor.PRESET_LARGE]);
        assertEquals("中", DbFloor.PRESET_NAMES[DbFloor.PRESET_MEDIUM]);
        assertEquals("小", DbFloor.PRESET_NAMES[DbFloor.PRESET_SMALL]);
        for (int i = 0; i < DbFloor.PRESET_DB.length; i++) {
            assertEquals(i, DbFloor.presetFor(DbFloor.PRESET_DB[i]));
            assertEquals(DbFloor.PRESET_NAMES[i], DbFloor.presetName(DbFloor.PRESET_DB[i]));
        }
        assertEquals(-1, DbFloor.presetFor(-85f));
        assertNull(DbFloor.presetName(-85f));
        // toolbar cycle starts from the default and steps down: 大 → 中 → 小 → 大, custom → 大
        assertEquals(-100f, DbFloor.next(-120f), 1e-3f);
        assertEquals(-80f, DbFloor.next(-100f), 1e-3f);
        assertEquals(-120f, DbFloor.next(-80f), 1e-3f);
        assertEquals(-120f, DbFloor.next(-85f), 1e-3f);
        // custom range clamped
        assertEquals(DbFloor.MIN_DB, DbFloor.clamp(-200f), 1e-3f);
        assertEquals(DbFloor.MAX_DB, DbFloor.clamp(0f), 1e-3f);
        assertEquals(-85f, DbFloor.clamp(-85f), 1e-3f);
        assertEquals(DbFloor.DEFAULT_DB, DbFloor.clamp(Float.NaN), 1e-3f);
    }
}
