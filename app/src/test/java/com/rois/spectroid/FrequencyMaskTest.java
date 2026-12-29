package com.rois.spectroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 频率屏蔽（低频/频段排除）单元测试。 */
public class FrequencyMaskTest {

    @Test
    public void mask_lowCutAndBands() {
        FrequencyMask m = new FrequencyMask();
        m.lowCutHz = 50f;
        assertTrue(m.isMasked(30));
        assertTrue(m.isMasked(49.9));
        assertFalse(m.isMasked(50.0));
        assertFalse(m.isMasked(60));
        // the low cut is not a "band": it is hidden from data but not drawn as a band marker
        assertFalse(m.isBandMasked(30));

        m.lowCutHz = 0;
        assertFalse(m.isMasked(30));

        assertNotNull(m.addBandAuto(171.5, 24000));
        assertEquals(171.5, m.bands.get(0).center(), 0.01);
        assertEquals(3.43, m.bands.get(0).halfWidth(), 0.01);
        assertTrue(m.isMasked(171.5));
        assertTrue(m.isMasked(170));
        assertFalse(m.isMasked(180));
        assertTrue(m.isBandMasked(171.5));
        assertTrue(m.isBandMasked(170));
        assertFalse(m.isBandMasked(180));
        // duplicate is refused
        assertNull(m.addBandAuto(171.5, 24000));
        assertEquals(1, m.bands.size());

        // serialize / deserialize round trip
        String s = m.serialize();
        FrequencyMask m2 = new FrequencyMask();
        m2.deserialize(s);
        assertEquals(1, m2.bands.size());
        assertEquals(m.bands.get(0).lo, m2.bands.get(0).lo, 0.01f);
        assertEquals(m.bands.get(0).hi, m2.bands.get(0).hi, 0.01f);
    }
}
