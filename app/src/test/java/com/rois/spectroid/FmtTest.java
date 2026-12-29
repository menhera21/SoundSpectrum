package com.rois.spectroid;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** 峰值标注文本格式单元测试：整数 Hz、可选的 Hz 单位与 dB 数值。 */
public class FmtTest {

    @Test
    public void hzIntAndDbIntHaveNoDecimals() {
        assertEquals("115", Fmt.hzInt(114.8));
        assertEquals("1000", Fmt.hzInt(999.6));
        assertEquals("1234", Fmt.hzInt(1234.4));
        assertEquals("-92", Fmt.dbInt(-91.6f));
        assertEquals("-99", Fmt.dbInt(-99.5f)); // Math.round: half rounds toward +∞
    }

    @Test
    public void peakLabelCombinations() {
        assertEquals("115", Fmt.peakLabel(114.8f, -91.6f, false, false));
        assertEquals("115 Hz", Fmt.peakLabel(114.8f, -91.6f, true, false));
        assertEquals("115 -92 dB", Fmt.peakLabel(114.8f, -91.6f, false, true));
        assertEquals("115 Hz -92 dB", Fmt.peakLabel(114.8f, -91.6f, true, true));
        assertEquals("43 Hz -60 dB", Fmt.peakLabel(42.6f, -60.4f, true, true));
    }
}
