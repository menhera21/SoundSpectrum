package com.rois.spectroid;

import android.content.SharedPreferences;

/**
 * Color palettes for the whole app. The active style is chosen in Settings and persisted in
 * SharedPreferences ("style" key); views read {@link #get()} when they are created, so changing
 * the style recreates the activity.
 *
 * <p>Styles: 黑白 ({@link #MONO}), 经典 ({@link #CLASSIC}) and 自定义 ({@link #CUSTOM}). The
 * custom style uses the 经典 palette as its base and additionally applies the visual details
 * ({@link #setCurveFill curve fill}, {@link #setCurveStroke curve stroke width},
 * {@link #setPeakRgb peak label color RGB}, {@link #setWaterfallRgb waterfall color RGB},
 * {@link #setGridLevel grid brightness} and {@link #setAxisLevel 纵轴参考线 brightness}); with
 * 黑白 or 经典 those details are stored but ignored, so the presets always look exactly like
 * their palette (no curve fill, labelled vertical axis lines drawn slightly brighter).</p>
 */
public final class Style {
    public static final int MONO = 0;
    public static final int CLASSIC = 1;
    public static final int CUSTOM = 2;
    public static final String[] NAMES = {"黑白", "经典", "自定义"};

    // ---- 自定义风格的细节配置（只在 CUSTOM 风格下生效）----
    /** Curve stroke width options (dp). */
    public static final int STROKE_THIN = 0;
    public static final int STROKE_NORMAL = 1;
    public static final int STROKE_THICK = 2;
    public static final float[] STROKE_DP = {0.7f, 1.0f, 1.4f};
    /** Default RGB of the custom style colors (= the 经典 palette, so 自定义 starts identical to 经典). */
    public static final int DEFAULT_BG_RGB = 0x05080C;
    public static final int DEFAULT_CURVE_RGB = 0x00E5A8;
    public static final int DEFAULT_BUTTON_RGB = 0x1A2532;
    public static final int DEFAULT_TEXT_RGB = 0xC8D6E5;
    public static final int DEFAULT_PEAK_RGB = 0xFFD54F;
    /** 经典 waterfall ramp midpoint: with this default 自定义 uses the 经典 waterfall map as-is. */
    public static final int DEFAULT_WATERFALL_RGB = 0x8F2491;
    public static final int DEFAULT_COMPASS_CENTER_RGB = 0xFFFFFF;
    /** Grid brightness options. */
    public static final int GRID_OFF = 0;
    public static final int GRID_DIM = 1;
    public static final int GRID_STANDARD = 2;
    /** 纵轴参考线 (labelled vertical axis lines) brightness options. */
    public static final int AXIS_OFF = 0;
    public static final int AXIS_DIM = 1;
    public static final int AXIS_STANDARD = 2;

    private static boolean curveFill = false;
    private static int curveStroke = STROKE_NORMAL;
    private static int bgRgb = DEFAULT_BG_RGB;
    private static int curveRgb = DEFAULT_CURVE_RGB;
    private static int buttonRgb = DEFAULT_BUTTON_RGB;
    private static int textRgb = DEFAULT_TEXT_RGB;
    private static int peakRgb = DEFAULT_PEAK_RGB;
    private static int waterfallRgb = DEFAULT_WATERFALL_RGB;
    private static int compassCenterRgb = DEFAULT_COMPASS_CENTER_RGB;
    private static int gridLevel = GRID_STANDARD;
    private static int axisLevel = AXIS_STANDARD; // 纵轴参考线 brightness (labelled vertical lines)
    private static Palette customPalette; // custom style palette, invalidated by every RGB setter

    private static final double[] RAMP_STOPS = {0.00, 0.22, 0.48, 0.70, 0.87, 1.00};
    private static int rampRgb = -1;
    private static int[] rampMap;

    public static final class Palette {
        public String name;
        public int bg, panel, buttonBg, buttonBorder;
        public int text, textDim, textFaint, accent;
        public int peak, peakSelected, warn;
        public int grid, gridMinor, axisText;
        public int maskFill, maskHatch, maskBorder, maskText;
        public int selLine, peakBg, waterfallMasked;
        public int compassTick, compassMinor, compassLabel, compassLabelDim, compassCenter;
        public int fillTop, fillBottom, soloFillTop, soloFillBottom, soloCurve;
        public int inputBg, inputBorder, outputBg, outputBorder;
        private double[] stops;
        private int[] stopColors;
        private int[] map;

        public int[] waterfallMap() {
            if (map == null) map = Style.buildMap(stops, stopColors);
            return map;
        }
    }

    /** Builds a 256-entry ARGB color map from gradient stops (positions 0..1, opaque RGB colors). */
    private static int[] buildMap(double[] stops, int[] stopColors) {
        int[] map = new int[256];
        for (int i = 0; i < 256; i++) {
            double t = i / 255.0;
            int seg = 0;
            while (seg < stops.length - 2 && t > stops[seg + 1]) seg++;
            double f = (t - stops[seg]) / (stops[seg + 1] - stops[seg]);
            if (f < 0) f = 0;
            if (f > 1) f = 1;
            int c0 = stopColors[seg];
            int c1 = stopColors[seg + 1];
            int r = lerp((c0 >> 16) & 0xFF, (c1 >> 16) & 0xFF, f);
            int g = lerp((c0 >> 8) & 0xFF, (c1 >> 8) & 0xFF, f);
            int b = lerp(c0 & 0xFF, c1 & 0xFF, f);
            map[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        return map;
    }

    private static int lerp(int a, int b, double f) {
        return (int) Math.round(a + (b - a) * f);
    }

    // ---- 自定义风格的配色细节 + 独立的曲线线宽/网格亮度：setter / 存取原始配置 ----

    public static void setCurveFill(boolean fill) {
        curveFill = fill;
    }

    public static void setCurveStroke(int stroke) {
        curveStroke = stroke < STROKE_THIN || stroke > STROKE_THICK ? STROKE_NORMAL : stroke;
    }

    /** Background color as 0xRRGGBB (only the low 24 bits are used). */
    public static void setBgRgb(int rgb) {
        bgRgb = rgb & 0xFFFFFF;
        customPalette = null;
    }

    /** Frequency curve color as 0xRRGGBB (also used for active buttons, compass marker and the curve fill). */
    public static void setCurveRgb(int rgb) {
        curveRgb = rgb & 0xFFFFFF;
        customPalette = null;
    }

    /** Main screen button background color as 0xRRGGBB. */
    public static void setButtonRgb(int rgb) {
        buttonRgb = rgb & 0xFFFFFF;
        customPalette = null;
    }

    /** Text color (buttons and labels) as 0xRRGGBB. */
    public static void setTextRgb(int rgb) {
        textRgb = rgb & 0xFFFFFF;
        customPalette = null;
    }

    /** Peak label text color as 0xRRGGBB (only the low 24 bits are used). */
    public static void setPeakRgb(int rgb) {
        peakRgb = rgb & 0xFFFFFF;
        customPalette = null;
    }

    /** Waterfall base color as 0xRRGGBB (only the low 24 bits are used). */
    public static void setWaterfallRgb(int rgb) {
        waterfallRgb = rgb & 0xFFFFFF;
    }

    /** Compass center tick color as 0xRRGGBB (white by default: brighter than the scale ticks). */
    public static void setCompassCenterRgb(int rgb) {
        compassCenterRgb = rgb & 0xFFFFFF;
        customPalette = null;
    }

    public static void setGridLevel(int level) {
        gridLevel = level < GRID_OFF || level > GRID_STANDARD ? GRID_STANDARD : level;
    }

    public static void setAxisLevel(int level) {
        axisLevel = level < AXIS_OFF || level > AXIS_STANDARD ? AXIS_STANDARD : level;
    }

    /** Stored custom value of the curve fill switch (used for persistence, ignores the active style). */
    public static boolean customCurveFill() {
        return curveFill;
    }

    /** Stored curve stroke option ({@link #STROKE_THIN} .. {@link #STROKE_THICK}). */
    public static int customCurveStroke() {
        return curveStroke;
    }

    /** Stored custom background color (0xRRGGBB). */
    public static int customBgRgb() {
        return bgRgb;
    }

    /** Stored custom frequency curve color (0xRRGGBB). */
    public static int customCurveRgb() {
        return curveRgb;
    }

    /** Stored custom button background color (0xRRGGBB). */
    public static int customButtonRgb() {
        return buttonRgb;
    }

    /** Stored custom text color (0xRRGGBB). */
    public static int customTextRgb() {
        return textRgb;
    }

    /** Stored custom peak label color (0xRRGGBB). */
    public static int customPeakRgb() {
        return peakRgb;
    }

    /** Stored custom waterfall base color (0xRRGGBB). */
    public static int customWaterfallRgb() {
        return waterfallRgb;
    }

    /** Stored custom compass center tick color (0xRRGGBB). */
    public static int customCompassCenterRgb() {
        return compassCenterRgb;
    }

    /** Stored custom grid brightness: {@link #GRID_STANDARD}, {@link #GRID_DIM} or {@link #GRID_OFF}. */
    public static int customGridLevel() {
        return gridLevel;
    }

    /** Stored custom 纵轴参考线 brightness: {@link #AXIS_STANDARD}, {@link #AXIS_DIM} or {@link #AXIS_OFF}. */
    public static int customAxisLevel() {
        return axisLevel;
    }

    // ---- 生效值（视图读取；自定义细节只在 CUSTOM 风格生效）----

    /** True = draw the gradient fill under the spectrum curve (custom style only, off by default). */
    public static boolean curveFill() {
        return current == CUSTOM && curveFill;
    }

    /** Stroke width of the spectrum curve in dp (custom style only). */
    public static float curveStrokeDp() {
        return STROKE_DP[current == CUSTOM ? curveStroke : STROKE_NORMAL];
    }

    /** Text color of the peak labels. */
    public static int peakColor() {
        return get().peak;
    }

    /**
     * Color map of the waterfall: the palette's own map, or in the custom style a ramp built
     * from the configured RGB (black -> that color -> white).
     */
    public static int[] waterfallMap() {
        if (current != CUSTOM) return get().waterfallMap();
        // 自定义默认瀑布图配色与经典完全一致，改动颜色后才使用该颜色生成的渐变
        if (waterfallRgb == DEFAULT_WATERFALL_RGB) return PALETTES[1].waterfallMap();
        if (rampMap == null || rampRgb != waterfallRgb) {
            int c = waterfallRgb;
            int[] colors = {
                    0x000000,
                    mixRgb(c, 0x000000, 0.78f),
                    mixRgb(c, 0x000000, 0.30f),
                    c,
                    mixRgb(c, 0xFFFFFF, 0.50f),
                    mixRgb(c, 0xFFFFFF, 0.88f),
            };
            rampMap = buildMap(RAMP_STOPS, colors);
            rampRgb = waterfallRgb;
        }
        return rampMap;
    }

    /** Mixes {@code rgb} toward {@code target} by {@code f} (0 = rgb, 1 = target), opaque RGB. */
    private static int mixRgb(int rgb, int target, float f) {
        int r = Math.round(((rgb >> 16) & 0xFF) + (((target >> 16) & 0xFF) - ((rgb >> 16) & 0xFF)) * f);
        int g = Math.round(((rgb >> 8) & 0xFF) + (((target >> 8) & 0xFF) - ((rgb >> 8) & 0xFF)) * f);
        int b = Math.round((rgb & 0xFF) + ((target & 0xFF) - (rgb & 0xFF)) * f);
        return (r << 16) | (g << 8) | b;
    }

    /** Grid brightness (custom style only): {@link #GRID_STANDARD}, {@link #GRID_DIM} or {@link #GRID_OFF}. */
    public static int gridLevel() {
        return current == CUSTOM ? gridLevel : GRID_STANDARD;
    }

    /**
     * 纵轴参考线 brightness (custom style only): {@link #AXIS_STANDARD}, {@link #AXIS_DIM} or
     * {@link #AXIS_OFF} (drawn like ordinary grid lines). Presets always use AXIS_STANDARD.
     */
    public static int axisLevel() {
        return current == CUSTOM ? axisLevel : AXIS_STANDARD;
    }

    /**
     * Loads the style and the custom details from SharedPreferences. Migrates the old preset
     * numbering once: was 0 黑白 / 1 钢青 / 2 经典, now 0 黑白 / 1 经典 / 2 自定义 (钢青 removed,
     * old 钢青 and 经典 both become 经典).
     */
    public static void load(SharedPreferences prefs) {
        int raw = prefs.getInt("style", CLASSIC);
        if (!prefs.getBoolean("styleV2", false)) {
            raw = raw == 0 ? MONO : CLASSIC;
            prefs.edit().putBoolean("styleV2", true).putInt("style", raw).apply();
        }
        setIndex(raw);
        // 一次性把自定义风格的已保存数值重置为经典默认值（旧版默认/测试留下的细线宽等）
        if (!prefs.getBoolean("styleCustomDefaultsV1", false)) {
            prefs.edit()
                    .putBoolean("styleCurveFill", false)
                    .putInt("styleCurveStroke", STROKE_NORMAL)
                    .putInt("styleBgRgb", DEFAULT_BG_RGB)
                    .putInt("styleCurveRgb", DEFAULT_CURVE_RGB)
                    .putInt("styleButtonRgb", DEFAULT_BUTTON_RGB)
                    .putInt("styleTextRgb", DEFAULT_TEXT_RGB)
                    .putInt("stylePeakRgb", DEFAULT_PEAK_RGB)
                    .putInt("styleWaterfallRgb", DEFAULT_WATERFALL_RGB)
                    .putInt("styleCompassCenterRgb", DEFAULT_COMPASS_CENTER_RGB)
                    .putInt("styleGridLevel", GRID_STANDARD)
                    .putInt("styleAxisLevel", AXIS_STANDARD)
                    .putBoolean("styleCustomDefaultsV1", true)
                    .apply();
        }
        setCurveFill(prefs.getBoolean("styleCurveFill", false));
        setCurveStroke(prefs.getInt("styleCurveStroke", STROKE_NORMAL));
        setBgRgb(prefs.getInt("styleBgRgb", DEFAULT_BG_RGB));
        setCurveRgb(prefs.getInt("styleCurveRgb", DEFAULT_CURVE_RGB));
        setButtonRgb(prefs.getInt("styleButtonRgb", DEFAULT_BUTTON_RGB));
        setTextRgb(prefs.getInt("styleTextRgb", DEFAULT_TEXT_RGB));
        setPeakRgb(prefs.getInt("stylePeakRgb", DEFAULT_PEAK_RGB));
        setWaterfallRgb(prefs.getInt("styleWaterfallRgb", DEFAULT_WATERFALL_RGB));
        setCompassCenterRgb(prefs.getInt("styleCompassCenterRgb", DEFAULT_COMPASS_CENTER_RGB));
        setGridLevel(prefs.getInt("styleGridLevel", GRID_STANDARD));
        setAxisLevel(prefs.getInt("styleAxisLevel", AXIS_STANDARD));
    }

    private static final Palette[] PALETTES = {mono(), classic()};
    private static int current = MONO;

    private Style() {
    }

    public static void setIndex(int i) {
        if (i < MONO || i > CUSTOM) i = MONO;
        current = i;
    }

    public static int index() {
        return current;
    }

    /** Active palette: 黑白, 经典, or (for 自定义) the 经典 palette with the RGB overrides applied. */
    public static Palette get() {
        if (current == CUSTOM) {
            if (customPalette == null) customPalette = buildCustom();
            return customPalette;
        }
        return PALETTES[current == MONO ? 0 : 1];
    }

    /**
     * Builds the 自定义 palette: the 经典 palette with the configured RGB colors swapped in.
     * Dependent colors (bars, grid, secondary text, borders, mask overlays, curve fill) follow
     * their source color by the same per-channel offset they have in 经典, so with the default
     * RGB values this returns exactly the 经典 palette.
     */
    private static Palette buildCustom() {
        Palette c = PALETTES[1];
        Palette p = new Palette();
        p.name = NAMES[CUSTOM];
        p.bg = 0xFF000000 | bgRgb;
        p.panel = shift(c.panel, bgRgb, c.bg);
        p.buttonBg = 0xFF000000 | buttonRgb;
        p.buttonBorder = shift(c.buttonBorder, buttonRgb, c.buttonBg);
        p.text = 0xFF000000 | textRgb;
        p.textDim = shift(c.textDim, textRgb, c.text);
        p.textFaint = shift(c.textFaint, textRgb, c.text);
        p.accent = 0xFF000000 | curveRgb;
        p.peak = 0xFF000000 | peakRgb;
        p.peakSelected = c.peakSelected;
        p.warn = c.warn;
        p.grid = shift(c.grid, bgRgb, c.bg);
        p.gridMinor = shift(c.gridMinor, bgRgb, c.bg);
        p.axisText = shift(c.axisText, textRgb, c.text);
        p.maskFill = shift(c.maskFill, bgRgb, c.bg);
        p.maskHatch = shift(c.maskHatch, bgRgb, c.bg);
        p.maskBorder = shift(c.maskBorder, bgRgb, c.bg);
        p.maskText = shift(c.maskText, bgRgb, c.bg);
        p.selLine = c.selLine;
        p.peakBg = c.peakBg;
        p.waterfallMasked = shift(c.waterfallMasked, bgRgb, c.bg);
        p.compassTick = shift(c.compassTick, bgRgb, c.bg);
        p.compassMinor = shift(c.compassMinor, bgRgb, c.bg);
        p.compassLabel = p.text;
        p.compassLabelDim = p.textDim;
        p.compassCenter = 0xFF000000 | compassCenterRgb;
        p.fillTop = 0x66000000 | curveRgb;
        p.fillBottom = 0x00000000 | curveRgb;
        p.soloFillTop = 0x55000000 | peakRgb;
        p.soloFillBottom = 0x00000000 | peakRgb;
        p.soloCurve = 0xFF000000 | peakRgb;
        p.inputBg = shift(c.inputBg, bgRgb, c.bg);
        p.inputBorder = shift(c.inputBorder, bgRgb, c.bg);
        p.outputBg = shift(c.outputBg, bgRgb, c.bg);
        p.outputBorder = shift(c.outputBorder, bgRgb, c.bg);
        p.stops = c.stops;
        p.stopColors = c.stopColors;
        return p;
    }

    /**
     * Shifts the RGB channels of {@code field} by the same offset that separates {@code classicBase}
     * (经典) from {@code rgb} (the overridden source color); alpha is kept.
     */
    private static int shift(int field, int rgb, int classicBase) {
        int r = clampCh(((rgb >> 16) & 0xFF) + (((field >> 16) & 0xFF) - ((classicBase >> 16) & 0xFF)));
        int g = clampCh(((rgb >> 8) & 0xFF) + (((field >> 8) & 0xFF) - ((classicBase >> 8) & 0xFF)));
        int b = clampCh((rgb & 0xFF) + ((field & 0xFF) - (classicBase & 0xFF)));
        return (field & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static int clampCh(int v) {
        return v < 0 ? 0 : Math.min(v, 255);
    }

    private static Palette mono() {
        Palette p = new Palette();
        p.name = NAMES[MONO];
        p.bg = 0xFF000000;
        p.panel = 0xFF0B0B0B;
        p.buttonBg = 0xFF121212;
        p.buttonBorder = 0xFF2C2C2C;
        p.text = 0xFFEDEDED;
        p.textDim = 0xFF9C9C9C;
        p.textFaint = 0xFF6B6B6B;
        p.accent = 0xFFDADADA;
        p.peak = 0xFFC4C4C4;
        p.peakSelected = 0xFFFFFFFF;
        p.warn = 0xFFF2F2F2;
        p.grid = 0xFF282828;
        p.gridMinor = 0xFF1B1B1B;
        p.axisText = 0xFF7E7E7E;
        p.maskFill = 0xE6080808;
        p.maskHatch = 0xFF272727;
        p.maskBorder = 0xFF5A5A5A;
        p.maskText = 0xFF858585;
        p.selLine = 0x99FFFFFF;
        p.peakBg = 0xCC000000;
        p.waterfallMasked = 0xFF161616;
        p.compassTick = 0xFF666666;
        p.compassMinor = 0xFF333333;
        p.compassLabel = 0xFFEDEDED;
        p.compassLabelDim = 0xFF8C8C8C;
        p.compassCenter = 0xFFFFFFFF;
        p.fillTop = 0x1FFFFFFF;
        p.fillBottom = 0x00FFFFFF;
        p.soloFillTop = 0x24FFFFFF;
        p.soloFillBottom = 0x00FFFFFF;
        p.soloCurve = 0xFFDADADA;
        p.inputBg = 0xFF0E0E0E;
        p.inputBorder = 0xFF2C2C2C;
        p.outputBg = 0xFF090909;
        p.outputBorder = 0xFF1F1F1F;
        p.stops = new double[]{0.00, 0.22, 0.42, 0.60, 0.75, 0.87, 0.95, 1.00};
        p.stopColors = new int[]{
                0x000000, 0x1A1A1A, 0x363636, 0x585858,
                0x7C7C7C, 0xA4A4A4, 0xCFCFCF, 0xF2F2F2
        };
        return p;
    }

    private static Palette classic() {
        Palette p = new Palette();
        p.name = NAMES[CLASSIC];
        p.bg = 0xFF05080C;
        p.panel = 0xFF0E141B;
        p.buttonBg = 0xFF1A2532;
        p.buttonBorder = 0xFF2A3A4D;
        p.text = 0xFFC8D6E5;
        p.textDim = 0xFF8FA2B5;
        p.textFaint = 0xFF6B7C8E;
        p.accent = 0xFF00E5A8;
        p.peak = 0xFFFFD54F;
        p.peakSelected = 0xFFFFFFFF;
        p.warn = 0xFFFF8A65;
        p.grid = 0xFF1F2E3E;
        p.gridMinor = 0xFF182330;
        p.axisText = 0xFF6B7C8E;
        p.maskFill = 0xD90C1117;
        p.maskHatch = 0xFF1D2836;
        p.maskBorder = 0xFF44566A;
        p.maskText = 0xFF7C8EA3;
        p.selLine = 0x99FFFFFF;
        p.peakBg = 0xB3000000;
        p.waterfallMasked = 0xFF0B1016;
        p.compassTick = 0xFF4E6075;
        p.compassMinor = 0xFF2E3C4C;
        p.compassLabel = 0xFFC8D6E5;
        p.compassLabelDim = 0xFF8FA2B5;
        p.compassCenter = 0xFFFFFFFF;
        p.fillTop = 0x6600E5A8;
        p.fillBottom = 0x0000E5A8;
        p.soloFillTop = 0x55FFD54F;
        p.soloFillBottom = 0x00FFD54F;
        p.soloCurve = 0xFFFFD54F;
        p.inputBg = 0xFF141C26;
        p.inputBorder = 0xFF2A3A4D;
        p.outputBg = 0xFF0B1017;
        p.outputBorder = 0xFF1B2633;
        p.stops = new double[]{0.00, 0.12, 0.25, 0.38, 0.50, 0.62, 0.72, 0.82, 0.91, 1.00};
        p.stopColors = new int[]{
                0x000004, 0x0D0B3B, 0x2E0F6E, 0x5B1A8A, 0x8F2491,
                0xC23B7C, 0xE85D62, 0xF98E54, 0xFDCA6B, 0xFFFFF0
        };
        return p;
    }
}
