package com.rois.spectroid;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

/** 风格与自定义风格细节单元测试：配色、渐变填充、纵轴参考线等细节只在 CUSTOM 风格下生效。 */
public class StyleTest {

    @After
    public void reset() {
        Style.setIndex(Style.MONO);
        Style.setCurveFill(false);
        Style.setCurveStroke(Style.STROKE_NORMAL);
        Style.setBgRgb(Style.DEFAULT_BG_RGB);
        Style.setCurveRgb(Style.DEFAULT_CURVE_RGB);
        Style.setButtonRgb(Style.DEFAULT_BUTTON_RGB);
        Style.setTextRgb(Style.DEFAULT_TEXT_RGB);
        Style.setPeakRgb(Style.DEFAULT_PEAK_RGB);
        Style.setWaterfallRgb(Style.DEFAULT_WATERFALL_RGB);
        Style.setCompassCenterRgb(Style.DEFAULT_COMPASS_CENTER_RGB);
        Style.setGridLevel(Style.GRID_STANDARD);
        Style.setAxisLevel(Style.AXIS_STANDARD);
    }

    @Test
    public void presetsIgnoreCustomDetails() {
        assertEquals(3, Style.NAMES.length);
        Style.setIndex(Style.CLASSIC);
        Style.setCurveFill(false);
        Style.setCurveStroke(Style.STROKE_THICK);
        Style.setPeakRgb(0x123456);
        Style.setWaterfallRgb(0xFF0000);
        Style.setGridLevel(Style.GRID_OFF);
        Style.setCurveFill(true);
        Style.setAxisLevel(Style.AXIS_DIM);
        assertFalse(Style.curveFill());
        assertEquals(1.0f, Style.curveStrokeDp(), 1e-6f);
        assertEquals(Style.get().peak, Style.peakColor());
        assertEquals(Style.get().waterfallMap(), Style.waterfallMap());
        assertEquals(Style.GRID_STANDARD, Style.gridLevel());
        // presets always use the standard 纵轴参考线 brightness (ignores the custom setting)
        assertEquals(Style.AXIS_STANDARD, Style.axisLevel());
    }

    @Test
    public void customDefaultsMatchClassicPalette() {
        Style.setIndex(Style.CLASSIC);
        Style.Palette classic = Style.get();
        // snapshot the classic values before switching
        int bg = classic.bg, accent = classic.accent, buttonBg = classic.buttonBg;
        int text = classic.text, peak = classic.peak, fillTop = classic.fillTop;
        int panel = classic.panel, grid = classic.grid, soloCurve = classic.soloCurve;
        int compassCenter = classic.compassCenter;
        Style.setIndex(Style.CUSTOM);
        Style.Palette custom = Style.get();
        assertEquals(bg, custom.bg);
        assertEquals(accent, custom.accent);
        assertEquals(buttonBg, custom.buttonBg);
        assertEquals(text, custom.text);
        assertEquals(peak, custom.peak);
        assertEquals(peak, Style.peakColor());
        assertEquals(fillTop, custom.fillTop);
        assertEquals(panel, custom.panel);
        assertEquals(grid, custom.grid);
        assertEquals(soloCurve, custom.soloCurve);
        assertEquals(compassCenter, custom.compassCenter);
        // every visual detail matches 经典 with the default custom values
        assertEquals(classic.textDim, custom.textDim);
        assertEquals(classic.textFaint, custom.textFaint);
        assertEquals(classic.warn, custom.warn);
        assertEquals(classic.peakSelected, custom.peakSelected);
        assertEquals(classic.grid, custom.grid);
        assertEquals(classic.gridMinor, custom.gridMinor);
        assertEquals(classic.axisText, custom.axisText);
        assertEquals(classic.maskFill, custom.maskFill);
        assertEquals(classic.maskHatch, custom.maskHatch);
        assertEquals(classic.maskBorder, custom.maskBorder);
        assertEquals(classic.maskText, custom.maskText);
        assertEquals(classic.selLine, custom.selLine);
        assertEquals(classic.peakBg, custom.peakBg);
        assertEquals(classic.waterfallMasked, custom.waterfallMasked);
        assertEquals(classic.compassTick, custom.compassTick);
        assertEquals(classic.compassMinor, custom.compassMinor);
        assertEquals(classic.compassLabel, custom.compassLabel);
        assertEquals(classic.compassLabelDim, custom.compassLabelDim);
        assertEquals(classic.fillTop, custom.fillTop);
        assertEquals(classic.fillBottom, custom.fillBottom);
        assertEquals(classic.soloFillTop, custom.soloFillTop);
        assertEquals(classic.soloFillBottom, custom.soloFillBottom);
        assertEquals(classic.soloCurve, custom.soloCurve);
        assertEquals(classic.inputBg, custom.inputBg);
        assertEquals(classic.inputBorder, custom.inputBorder);
        assertEquals(classic.outputBg, custom.outputBg);
        assertEquals(classic.outputBorder, custom.outputBorder);
        assertArrayEquals(classic.waterfallMap(), custom.waterfallMap());
        Style.setIndex(Style.CLASSIC);
        int[] classicMap = Style.waterfallMap();
        Style.setIndex(Style.CUSTOM);
        assertArrayEquals(classicMap, Style.waterfallMap());
        assertFalse(Style.curveFill());
        assertEquals(1.0f, Style.curveStrokeDp(), 1e-6f);
        assertEquals(Style.GRID_STANDARD, Style.gridLevel());
        assertEquals(Style.AXIS_STANDARD, Style.axisLevel());
    }

    @Test
    public void compassCenterTickIsBlackByDefaultAndCustomizable() {
        // white center tick in every preset and in the default custom style
        Style.setIndex(Style.MONO);
        assertEquals(0xFFFFFFFF, Style.get().compassCenter);
        Style.setIndex(Style.CLASSIC);
        assertEquals(0xFFFFFFFF, Style.get().compassCenter);
        Style.setCompassCenterRgb(0xFF0000); // ignored while a preset is active
        assertEquals(0xFFFFFFFF, Style.get().compassCenter);
        // configurable in the custom style via RGB
        Style.setIndex(Style.CUSTOM);
        assertEquals(0xFFFF0000, Style.get().compassCenter);
        Style.setCompassCenterRgb(Style.DEFAULT_COMPASS_CENTER_RGB);
        Style.Palette p = Style.get();
        assertEquals(0xFFFFFFFF, p.compassCenter);
        Style.setCompassCenterRgb(0x123456);
        assertNotSame(p, Style.get());
        assertEquals(0xFF123456, Style.get().compassCenter);
        Style.setCompassCenterRgb(0xAAFFFFFF);
        assertEquals(0xFFFFFF, Style.customCompassCenterRgb());
    }

    @Test
    public void customStyleUsesRgbColors() {
        Style.setIndex(Style.CUSTOM);
        Style.setBgRgb(0x101010);
        Style.setCurveRgb(0xFF0000);
        Style.setButtonRgb(0x334455);
        Style.setTextRgb(0xEEEEEE);
        Style.setPeakRgb(0x123456);
        Style.Palette p = Style.get();
        assertEquals(0xFF101010, p.bg);
        assertEquals(0xFFFF0000, p.accent);
        assertEquals(0x66FF0000, p.fillTop);
        assertEquals(0x00FF0000, p.fillBottom);
        assertEquals(0xFF334455, p.buttonBg);
        assertEquals(0xFFEEEEEE, p.text);
        assertEquals(0xFFEEEEEE, p.compassLabel);
        assertEquals(0xFF123456, p.peak);
        assertEquals(0xFF123456, Style.peakColor());
        // dependent colors keep dark-on-dark contrast: panel/grid are lighter than bg
        assertTrue(red(p.panel) > red(p.bg));
        assertTrue(red(p.grid) > red(p.bg));
        // changing a color invalidates the cached palette
        Style.Palette before = Style.get();
        Style.setCurveRgb(0x00FF00);
        assertNotSame(before, Style.get());
        assertEquals(0xFF00FF00, Style.get().accent);
        Style.setPeakRgb(0xAA010203);
        assertEquals(0x010203, Style.customPeakRgb());
        assertEquals(0xFF010203, Style.get().peak);
    }

    private static int red(int argb) {
        return (argb >> 16) & 0xFF;
    }

    @Test
    public void customWaterfallIsRampFromRgb() {
        Style.setIndex(Style.CUSTOM);
        assertEquals(256, Style.waterfallMap().length);
        Style.setWaterfallRgb(0xFF0000);
        int[] red = Style.waterfallMap();
        assertEquals(256, red.length);
        // black at the bottom, the RGB color in the upper middle, near-white at the top
        assertTrue(((red[0] >> 16) & 0xFF) < 10 && ((red[0] >> 8) & 0xFF) < 10 && (red[0] & 0xFF) < 10);
        int mid = red[150]; // t ≈ 0.59: mostly the configured red
        assertTrue(((mid >> 16) & 0xFF) > 150);
        assertTrue(((mid >> 8) & 0xFF) < 20);
        assertTrue((mid & 0xFF) < 20);
        int top = red[255];
        assertTrue(((top >> 16) & 0xFF) > 240 && ((top >> 8) & 0xFF) > 200 && (top & 0xFF) > 200);
        // changing the RGB produces a different map
        Style.setWaterfallRgb(0x0000FF);
        assertNotSame(red, Style.waterfallMap());
        int blueMid = Style.waterfallMap()[150];
        assertTrue((blueMid & 0xFF) > 150);
        assertTrue(((blueMid >> 16) & 0xFF) < 20);
        Style.setWaterfallRgb(0x1ABCDEF);
        assertEquals(0xABCDEF, Style.customWaterfallRgb());
    }

    @Test
    public void strokeFillAndGridClamps() {
        Style.setIndex(Style.CUSTOM);
        assertEquals(1.0f, Style.curveStrokeDp(), 1e-6f);
        Style.setCurveStroke(Style.STROKE_THICK);
        assertEquals(1.4f, Style.curveStrokeDp(), 1e-6f);
        Style.setCurveStroke(42);
        assertEquals(Style.STROKE_NORMAL, Style.customCurveStroke());
        Style.setCurveFill(false);
        assertFalse(Style.curveFill());
        Style.setCurveFill(true);
        assertTrue(Style.curveFill());
        assertEquals(Style.AXIS_STANDARD, Style.axisLevel());
        Style.setAxisLevel(Style.AXIS_DIM);
        assertEquals(Style.AXIS_DIM, Style.axisLevel());
        Style.setAxisLevel(Style.AXIS_OFF);
        assertEquals(Style.AXIS_OFF, Style.axisLevel());
        Style.setAxisLevel(9);
        assertEquals(Style.AXIS_STANDARD, Style.customAxisLevel());
        Style.setGridLevel(Style.GRID_OFF);
        assertEquals(Style.GRID_OFF, Style.gridLevel());
        Style.setGridLevel(9);
        assertEquals(Style.GRID_STANDARD, Style.customGridLevel());
        Style.setIndex(9);
        assertEquals(Style.MONO, Style.index());
    }
}
