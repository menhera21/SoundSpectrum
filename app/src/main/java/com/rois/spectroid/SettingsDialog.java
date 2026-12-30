package com.rois.spectroid;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * The 设置 dialog: one scrollable page collecting every setting (style, frequency axis, range,
 * dynamic range, 去杂音强度, 峰谷增强, 屏蔽低频, FFT size, 目标变换间隔, 窗函数, 指数平滑, 去除直流,
 * display switches, 瀑布图高度, tools, 关于). It only collects and validates the input; the caller
 * applies the returned {@link State} and decides what has to be rebuilt (recreate / restart the
 * engine / clear the waterfall).
 */
final class SettingsDialog {
    /** All settings shown in the dialog: the starting state and the validated result use this. */
    static final class State {
        int styleIndex;
        boolean log;
        int logTickMode;
        boolean logSubdivide12;
        float rangeLo, rangeHi;
        double nyquist;
        float dbBottom;
        boolean noiseOn;
        float noiseWindowSec;
        boolean enhanceOn;
        float enhSuppressDb;
        int fftSize;
        int windowType;
        float transformMs;
        float smoothAlpha;
        boolean subtractDc;
        int waterfallPct;
        boolean showPeaks, peakUnit, peakDb;
        int peakCount;
        boolean compassOn;
        boolean compassAngle;
        float lowCutHz;
        int lang; // 0 = 中文, 1 = English
        // 自定义风格的细节配置
        boolean curveFill;
        int curveStroke;
        int bgRgb;
        int curveRgb;
        int peakRgb;
        int waterfallRgb;
        int buttonRgb;
        int textRgb;
        int compassCenterRgb;
        int gridLevel;
        int axisLevel;
    }

    interface Listener {
        /** Called with the validated values after 确定 (the dialog has closed by then). */
        void onSettingsApplied(State values);

        /** Called after the 打开屏蔽列表 button closed the dialog (unapplied edits are dropped). */
        default void onOpenMaskList() {}

        /** Called after the 录制记录 button closed the dialog (unapplied edits are dropped). */
        default void onOpenRecords() {}

        /** Called after the 语言 button toggled the UI language (dialog closed). */
        default void onSwitchLanguage() {}
    }

    private static final int[] FFT_SIZES = {2048, 4096, 8192};
    static final int MIN_FFT = 256, MAX_FFT = 32768;
    private static final float[] LOW_CUTS = {0f, 30f, 50f, 80f, 100f};
    private static final String[] LOW_CUT_LABELS = {"关闭（默认）", "30 Hz", "50 Hz", "80 Hz", "100 Hz"};

    private final Activity act;
    private final Style.Palette pal;
    private final State cur;
    private final Listener listener;

    private SettingsDialog(Activity act, State cur, Listener listener) {
        this.act = act;
        this.pal = Style.get();
        this.cur = cur;
        this.listener = listener;
    }

    static void show(Activity act, State cur, Listener listener) {
        new SettingsDialog(act, cur, listener).show();
    }

    private int dp(float v) {
        return Ui.dp(act, v);
    }

    private TextView label(String text, float sizeSp, int color) {
        return Ui.label(act, text, sizeSp, color);
    }

    private TextView sectionLabel(String text) {
        return Ui.sectionLabel(act, text);
    }

    private void show() {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(4), dp(20), dp(4));

        // ---- 风格（黑白 / 经典 / 自定义）----
        box.addView(sectionLabel(Str.s("风格")));
        final String[] styleNames = new String[Style.NAMES.length];
        for (int i = 0; i < styleNames.length; i++) styleNames[i] = Str.s(Style.NAMES[i]);
        final RadioGroup rgStyle = radioIntGroup(styleNames,
                new int[]{Style.MONO, Style.CLASSIC, Style.CUSTOM}, cur.styleIndex);
        box.addView(rgStyle);

        // ---- 自定义风格的细节（基于经典配色调整；只在选中“自定义”时显示）----
        final LinearLayout details = new LinearLayout(act);
        details.setOrientation(LinearLayout.VERTICAL);
        final Switch swCurveFill = new Switch(act);
        swCurveFill.setText(Str.s("频率曲线下方渐变填充"));
        swCurveFill.setTextColor(pal.text);
        swCurveFill.setChecked(cur.curveFill);
        details.addView(swCurveFill);
        details.addView(sectionLabel(Str.s("曲线线宽")));
        final RadioGroup rgStroke = radioIntGroup(
                new String[]{Str.s("细"), Str.s("标准（默认）"), Str.s("粗")},
                new int[]{Style.STROKE_THIN, Style.STROKE_NORMAL, Style.STROKE_THICK}, cur.curveStroke);
        details.addView(rgStroke);
        details.addView(sectionLabel(Str.s("背景色")));
        final RgbRow bgRgbRow = buildRgbRow(cur.bgRgb);
        details.addView(bgRgbRow.view);
        details.addView(sectionLabel(Str.s("频率曲线")));
        final RgbRow curveRgbRow = buildRgbRow(cur.curveRgb);
        details.addView(curveRgbRow.view);
        details.addView(sectionLabel(Str.s("峰值标识文字")));
        final RgbRow peakRgbRow = buildRgbRow(cur.peakRgb);
        details.addView(peakRgbRow.view);
        details.addView(sectionLabel(Str.s("瀑布图")));
        final RgbRow waterfallRgbRow = buildRgbRow(cur.waterfallRgb);
        details.addView(waterfallRgbRow.view);
        details.addView(sectionLabel(Str.s("主界面按钮")));
        final RgbRow buttonRgbRow = buildRgbRow(cur.buttonRgb);
        details.addView(buttonRgbRow.view);
        details.addView(sectionLabel(Str.s("文字颜色")));
        final RgbRow textRgbRow = buildRgbRow(cur.textRgb);
        details.addView(textRgbRow.view);
        details.addView(sectionLabel(Str.s("罗盘中心刻度")));
        final RgbRow compassCenterRgbRow = buildRgbRow(cur.compassCenterRgb);
        details.addView(compassCenterRgbRow.view);
        details.addView(sectionLabel(Str.s("网格亮度")));
        final RadioGroup rgGrid = radioIntGroup(
                new String[]{Str.s("标准"), Str.s("暗"), Str.s("隐藏")},
                new int[]{Style.GRID_STANDARD, Style.GRID_DIM, Style.GRID_OFF}, cur.gridLevel);
        details.addView(rgGrid);
        details.addView(sectionLabel(Str.s("纵轴参考线")));
        final RadioGroup rgAxisLevel = radioIntGroup(
                new String[]{Str.s("标准（默认）"), Str.s("暗"), Str.s("关闭")},
                new int[]{Style.AXIS_STANDARD, Style.AXIS_DIM, Style.AXIS_OFF}, cur.axisLevel);
        details.addView(rgAxisLevel);
        details.setVisibility(cur.styleIndex == Style.CUSTOM ? View.VISIBLE : View.GONE);
        box.addView(details);
        rgStyle.setOnCheckedChangeListener((group, checkedId) -> {
            View v = group.findViewById(checkedId);
            boolean custom = v != null && (Integer) v.getTag() == Style.CUSTOM;
            details.setVisibility(custom ? View.VISIBLE : View.GONE);
        });

        // ---- 频率轴 ----
        box.addView(sectionLabel(Str.s("频率轴")));
        final RadioGroup rgAxis = new RadioGroup(act);
        final RadioButton rbLog = new RadioButton(act);
        rbLog.setId(View.generateViewId());
        rbLog.setText(Str.s("对数（默认）"));
        final RadioButton rbLin = new RadioButton(act);
        rbLin.setId(View.generateViewId());
        rbLin.setText(Str.s("线性"));
        rgAxis.addView(rbLog);
        rgAxis.addView(rbLin);
        rgAxis.check(cur.log ? rbLog.getId() : rbLin.getId());
        box.addView(rgAxis);

        // ---- 对数轴刻度 ----
        box.addView(sectionLabel(Str.s("对数轴刻度")));
        final RadioGroup rgTick = new RadioGroup(act);
        final RadioButton rbTick125 = new RadioButton(act);
        rbTick125.setId(View.generateViewId());
        rbTick125.setText("1-2-5");
        final RadioButton rbTickRenard = new RadioButton(act);
        rbTickRenard.setId(View.generateViewId());
        rbTickRenard.setText(Str.s("标准数系 R20/R10"));
        rgTick.addView(rbTick125);
        rgTick.addView(rbTickRenard);
        rgTick.check(cur.logTickMode == SpectrumView.LOG_TICKS_RENARD ? rbTickRenard.getId() : rbTick125.getId());
        box.addView(rgTick);
        final Switch swSub12 = new Switch(act);
        swSub12.setText(Str.s("100–200 之间再分 10 格"));
        swSub12.setTextColor(pal.text);
        swSub12.setChecked(cur.logSubdivide12);
        box.addView(swSub12);

        // ---- 频率范围 ----
        box.addView(sectionLabel(Str.s("频率范围（Hz）")));
        final double nyqNow = cur.nyquist;
        final RadioGroup rgRange = new RadioGroup(act);
        final RadioButton rbFull = new RadioButton(act);
        rbFull.setId(View.generateViewId());
        rbFull.setText(Str.s("全范围"));
        final RadioButton rbLow = new RadioButton(act);
        rbLow.setId(View.generateViewId());
        rbLow.setText(Str.s("20 – 200（低频噪声）"));
        final RadioButton rbMidLow = new RadioButton(act);
        rbMidLow.setId(View.generateViewId());
        rbMidLow.setText(Str.s("200 – 500（中低频噪音）"));
        final RadioButton rbMid = new RadioButton(act);
        rbMid.setId(View.generateViewId());
        rbMid.setText("20 – 1000");
        final RadioButton rbCustom = new RadioButton(act);
        rbCustom.setId(View.generateViewId());
        rbCustom.setText(Str.s("自定义（在下方输入）"));
        rgRange.addView(rbFull);
        rgRange.addView(rbLow);
        rgRange.addView(rbMidLow);
        rgRange.addView(rbMid);
        rgRange.addView(rbCustom);
        box.addView(rgRange);

        final EditText eLo = new EditText(act);
        eLo.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        eLo.setSingleLine(true);
        eLo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        eLo.setHint(Str.s("起始"));
        final EditText eHi = new EditText(act);
        eHi.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        eHi.setSingleLine(true);
        eHi.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        eHi.setHint(Str.s("结束"));
        LinearLayout rangeRow = new LinearLayout(act);
        rangeRow.setOrientation(LinearLayout.HORIZONTAL);
        rangeRow.setGravity(Gravity.CENTER_VERTICAL);
        rangeRow.addView(eLo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView dash = label("–", 13f, pal.textDim);
        dash.setPadding(dp(6), 0, dp(6), 0);
        rangeRow.addView(dash);
        rangeRow.addView(eHi, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(rangeRow);

        // a linear custom range starting at 0 (e.g. 0–200) is not the 20–200 preset
        final boolean loAt20 = cur.rangeLo > 0f && Math.abs(cur.rangeLo - 20f) < 0.01f;
        final boolean loAt200 = cur.rangeLo > 0f && Math.abs(cur.rangeLo - 200f) < 0.01f;
        final boolean curLow = cur.rangeHi > 0f && Math.abs(cur.rangeHi - 200f) < 0.01f && loAt20;
        final boolean curMidLow = cur.rangeHi > 0f && Math.abs(cur.rangeHi - 500f) < 0.01f && loAt200;
        final boolean curMid = cur.rangeHi > 0f && Math.abs(cur.rangeHi - 1000f) < 0.01f && loAt20;
        if (cur.rangeHi <= 0f) rgRange.check(rbFull.getId());
        else if (curLow) rgRange.check(rbLow.getId());
        else if (curMidLow) rgRange.check(rbMidLow.getId());
        else if (curMid) rgRange.check(rbMid.getId());
        else rgRange.check(rbCustom.getId());

        final String loFull = cur.log ? "20" : "0";
        eLo.setText(cur.rangeHi > 0f ? Ui.num(cur.rangeLo > 0f ? cur.rangeLo : (cur.log ? 20f : 0f)) : loFull);
        eHi.setText(cur.rangeHi > 0f ? Ui.num(cur.rangeHi) : Ui.num(nyqNow));
        final Runnable syncRangeFields = new Runnable() {
            @Override
            public void run() {
                int id = rgRange.getCheckedRadioButtonId();
                boolean custom = id == rbCustom.getId();
                if (id == rbLow.getId()) {
                    eLo.setText("20");
                    eHi.setText("200");
                } else if (id == rbMidLow.getId()) {
                    eLo.setText("200");
                    eHi.setText("500");
                } else if (id == rbMid.getId()) {
                    eLo.setText("20");
                    eHi.setText("1000");
                } else if (id == rbFull.getId()) {
                    eLo.setText(loFull);
                    eHi.setText(Ui.num(nyqNow));
                }
                eLo.setEnabled(custom);
                eHi.setEnabled(custom);
                eLo.setAlpha(custom ? 1f : 0.45f);
                eHi.setAlpha(custom ? 1f : 0.45f);
            }
        };
        rgRange.setOnCheckedChangeListener((g, id) -> syncRangeFields.run());
        syncRangeFields.run();

        // ---- 屏蔽低频 ----
        box.addView(sectionLabel(Str.s("手机底噪屏蔽")));
        final RadioGroup rgLowCut = new RadioGroup(act);
        for (int i = 0; i < LOW_CUTS.length; i++) {
            RadioButton rb = new RadioButton(act);
            rb.setId(View.generateViewId());
            rb.setText(Str.s(LOW_CUT_LABELS[i]));
            rb.setTag(LOW_CUTS[i]);
            rgLowCut.addView(rb);
            if (Math.abs(LOW_CUTS[i] - cur.lowCutHz) < 0.01f) rgLowCut.check(rb.getId());
        }
        box.addView(rgLowCut);

        // ---- 去杂音强度 ----
        box.addView(sectionLabel(Str.s("去除杂音")));
        final String[] winLabels = new String[NoiseSuppressor.PRESET_NAMES.length];
        final String[] winValues = new String[NoiseSuppressor.PRESET_NAMES.length];
        for (int i = 0; i < winLabels.length; i++) {
            winValues[i] = Ui.num(NoiseSuppressor.PRESET_WINDOW_SECONDS[i]);
            winLabels[i] = Str.s(NoiseSuppressor.PRESET_NAMES[i]) + "（" + winValues[i] + Str.s(" 秒") + "）";
        }
        final PresetField pfWin = PresetField.createWithOff(act, box, Str.s("关闭（默认）"),
                winLabels, winValues,
                Str.s("过滤区间时长（秒，0.2–5）"), Ui.num(cur.noiseWindowSec),
                cur.noiseOn ? NoiseSuppressor.presetFor(cur.noiseWindowSec) : PresetField.PRESET_OFF);

        // ---- 峰谷增强 ----
        box.addView(sectionLabel(Str.s("峰谷增强")));
        String[] enhLabels = {Str.s("低（36）"), Str.s("中（84）"), Str.s("高（120）")};
        String[] enhValues = new String[PeakValley.PRESET_STRENGTH_DB.length];
        for (int i = 0; i < enhValues.length; i++) {
            enhValues[i] = Ui.num(PeakValley.PRESET_STRENGTH_DB[i]);
        }
        final PresetField pfEnh = PresetField.createWithOff(act, box, Str.s("关闭（默认）"),
                enhLabels, enhValues,
                Str.s("增强强度（0–120）"), Ui.num(cur.enhSuppressDb),
                cur.enhanceOn ? PeakValley.presetFor(cur.enhSuppressDb) : PresetField.PRESET_OFF);

        // ---- 显示动态范围 ----
        box.addView(sectionLabel(Str.s("动态范围（数值越大越能显示弱信号）")));
        String[] dbFloorLabels = {Str.s("小（70 dB）"), Str.s("中（90 dB）"),
                Str.s("大（110 dB，默认）")};
        String[] dbFloorValues = new String[DbFloor.PRESET_DB.length];
        for (int i = 0; i < dbFloorValues.length; i++) {
            dbFloorValues[i] = Ui.num(DbFloor.rangeDb(DbFloor.PRESET_DB[i]));
        }
        final PresetField pfDbFloor = PresetField.create(act, box, dbFloorLabels, dbFloorValues,
                Str.s("动态范围（dB，20–130）"), Ui.num(DbFloor.rangeDb(cur.dbBottom)),
                DbFloor.presetFor(cur.dbBottom));

        // ---- FFT 大小 ----
        box.addView(sectionLabel("FFT"));
        final String[] fftLabels = {"2048", Str.s("4096（默认）"), "8192"};
        final String[] fftValues = {"2048", "4096", "8192"};
        int fftPreset = -1;
        for (int i = 0; i < FFT_SIZES.length; i++) {
            if (FFT_SIZES[i] == cur.fftSize) fftPreset = i;
        }
        final PresetField pfFft = PresetField.create(act, box, fftLabels, fftValues,
                Str.s("自定义大小（") + MIN_FFT + "–" + MAX_FFT + Str.s("，2 的幂）"),
                String.valueOf(cur.fftSize), fftPreset);

        // ---- 目标变换间隔（与 FFT 大小无关）----
        box.addView(sectionLabel(Str.s("变换间隔")));
        final String[] trLabels = {"10 ms", Str.s("20 ms（默认）"), "50 ms", "100 ms"};
        final String[] trValues = {"10", "20", "50", "100"};
        int trPreset = -1;
        for (int i = 0; i < trValues.length; i++) {
            if (Math.abs(Float.parseFloat(trValues[i]) - cur.transformMs) < 0.01f) trPreset = i;
        }
        final PresetField pfTransform = PresetField.create(act, box, trLabels, trValues,
                Str.s("自定义间隔（毫秒，") + Ui.num(SpectrumEngine.MIN_TRANSFORM_MS) + "–"
                        + Ui.num(SpectrumEngine.MAX_TRANSFORM_MS) + "）",
                Ui.num(cur.transformMs), trPreset);

        // ---- 窗函数 ----
        box.addView(sectionLabel(Str.s("窗函数")));
        final RadioGroup rgWindow = radioIntGroup(
                new String[]{"Rectangular", Str.s("Hann（默认）"), "Flat Top", "Blackman", "Blackman-Harris"},
                new int[]{SpectrumCore.WIN_RECT, SpectrumCore.WIN_HANN,
                        SpectrumCore.WIN_FLAT_TOP, SpectrumCore.WIN_BLACKMAN,
                        SpectrumCore.WIN_BLACKMAN_HARRIS}, cur.windowType);
        box.addView(rgWindow);

        // ---- 指数平滑系数 ----
        box.addView(sectionLabel(Str.s("指数平滑系数")));
        final String[] smLabels = {"0.10", Str.s("0.30（默认）"), "0.60"};
        final String[] smValues = {"0.10", "0.30", "0.60"};
        int smPreset = -1;
        for (int i = 0; i < smValues.length; i++) {
            if (Math.abs(Float.parseFloat(smValues[i]) - cur.smoothAlpha) < 0.005f) smPreset = i;
        }
        final PresetField pfSmooth = PresetField.create(act, box, smLabels, smValues,
                Str.s("自定义系数（0.05–1.00）"),
                String.format(Locale.US, "%.2f", cur.smoothAlpha), smPreset);

        // ---- 去除直流 ----
        final Switch swDc = new Switch(act);
        swDc.setText(Str.s("去除直流"));
        swDc.setTextColor(pal.text);
        swDc.setChecked(cur.subtractDc);
        box.addView(swDc);

        // ---- 瀑布图比例 ----
        box.addView(sectionLabel(Str.s("瀑布图比例")));
        final String[] wfLabels = {Str.s("默认（42%）"), Str.s("1/4 屏幕（25%）"), Str.s("1/3 屏幕（33%）"), Str.s("1/2 屏幕（50%）"), Str.s("2/3 屏幕（67%）")};
        final String[] wfValues = {"42", "25", "33", "50", "67"};
        int wfPreset = -1;
        for (int i = 0; i < wfValues.length; i++) {
            if (Integer.parseInt(wfValues[i]) == cur.waterfallPct) wfPreset = i;
        }
        final PresetField pfWaterfall = PresetField.create(act, box, wfLabels, wfValues,
                Str.s("瀑布图比例（%，") + WaterfallView.MIN_HEIGHT_PCT + "–" + WaterfallView.MAX_HEIGHT_PCT
                        + "）", String.valueOf(cur.waterfallPct), wfPreset);
        // ---- 显示 ----
        box.addView(sectionLabel(Str.s("显示")));
        final Switch swPeaks = new Switch(act);
        swPeaks.setText(Str.s("峰值标注"));
        swPeaks.setTextColor(pal.text);
        swPeaks.setChecked(cur.showPeaks);
        box.addView(swPeaks);
        final Switch swPeakUnit = new Switch(act);
        swPeakUnit.setText(Str.s("Hz 单位"));
        swPeakUnit.setTextColor(pal.text);
        swPeakUnit.setChecked(cur.peakUnit);
        box.addView(swPeakUnit);
        final Switch swPeakDb = new Switch(act);
        swPeakDb.setText(Str.s("dB 数值（如 115 Hz -92 dB）"));
        swPeakDb.setTextColor(pal.text);
        swPeakDb.setChecked(cur.peakDb);
        box.addView(swPeakDb);
        box.addView(sectionLabel(Str.s("峰值标注数量")));
        final String[] pcLabels = {Str.s("1 个（默认）"), Str.s("2 个"), Str.s("3 个")};
        final String[] pcValues = {"1", "2", "3"};
        int pcPreset = cur.peakCount >= 1 && cur.peakCount <= pcLabels.length ? cur.peakCount - 1 : -1;
        final PresetField pfPeakCount = PresetField.create(act, box, pcLabels, pcValues,
                Str.s("自定义数量（") + PeakStabilizer.MIN_PEAKS + "–" + PeakStabilizer.MAX_PEAKS + "）",
                String.valueOf(cur.peakCount), pcPreset);
        box.addView(sectionLabel(Str.s("罗盘")));
        final Switch swCompass = new Switch(act);
        swCompass.setText(Str.s("显示罗盘"));
        swCompass.setTextColor(pal.text);
        swCompass.setChecked(cur.compassOn);
        box.addView(swCompass);
        final RadioGroup rgCompass = radioIntGroup(
                new String[]{Str.s("方位"), Str.s("角度")},
                new int[]{0, 1}, cur.compassAngle ? 1 : 0);
        box.addView(rgCompass);

        // ---- 工具 ----
        box.addView(sectionLabel(Str.s("工具")));
        final AlertDialog[] dlgHolder = new AlertDialog[1];
        final Button btnOpenMask = Ui.button(act, Str.s("屏蔽列表"));
        box.addView(btnOpenMask, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        btnOpenMask.setOnClickListener(v -> {
            if (dlgHolder[0] != null) dlgHolder[0].dismiss();
            listener.onOpenMaskList();
        });
        final Button btnOpenRecords = Ui.button(act, Str.s("录制记录"));
        LinearLayout.LayoutParams recLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        recLp.topMargin = dp(8);
        box.addView(btnOpenRecords, recLp);
        btnOpenRecords.setOnClickListener(v -> {
            if (dlgHolder[0] != null) dlgHolder[0].dismiss();
            listener.onOpenRecords();
        });
        final Button btnOpenRooms = Ui.button(act, Str.s("驻波计算器"));
        LinearLayout.LayoutParams roomsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        roomsLp.topMargin = dp(8);
        box.addView(btnOpenRooms, roomsLp);
        btnOpenRooms.setOnClickListener(v -> {
            if (dlgHolder[0] != null) dlgHolder[0].dismiss();
            act.startActivity(new Intent(act, RoomModeActivity.class));
        });

        // ---- 语言（与工具按钮同样的按钮格式；点一下切换 中文 / English）----
        final Button btnLang = Ui.button(act, Str.s("语言") + "：" + (cur.lang == 1 ? "English" : "中文"));
        LinearLayout.LayoutParams langLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        langLp.topMargin = dp(8);
        box.addView(btnLang, langLp);
        btnLang.setOnClickListener(v -> {
            if (dlgHolder[0] != null) dlgHolder[0].dismiss();
            listener.onSwitchLanguage();
        });

        // ---- 关于（弹窗正文固定中文，其余界面文字随语言切换）----
        box.addView(sectionLabel(Str.s("关于")));
        final Button btnAbout = Ui.button(act, Str.s("关于声谱仪 / 开源许可"));
        box.addView(btnAbout, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        btnAbout.setOnClickListener(v -> showAbout());

        ScrollView sv = new ScrollView(act);
        sv.addView(box);

        AlertDialog dlg = new AlertDialog.Builder(act)
                .setTitle(Str.s("设置"))
                .setView(sv)
                .setPositiveButton(Str.s("确定"), (d, w) -> apply(pfDbFloor, pfWin, pfEnh, swPeaks, swPeakUnit,
                        swPeakDb, pfPeakCount, swCompass, rgCompass, rgStyle, rgAxis, rbLog, rgTick, rbTickRenard, swSub12,
                        rgRange, rbFull, rbLow, rbMidLow, rbMid, eLo, eHi, rgLowCut, pfFft,
                        pfTransform, rgWindow, pfSmooth, swDc, pfWaterfall,
                        swCurveFill, rgStroke, bgRgbRow, curveRgbRow, peakRgbRow, waterfallRgbRow,
                        buttonRgbRow, textRgbRow, compassCenterRgbRow, rgGrid, rgAxisLevel))
                .setNegativeButton(Str.s("取消"), null)
                .create();
        dlgHolder[0] = dlg;
        dlg.show();
    }

    /** 关于: app name / version / credits / open-source licenses. */
    private void showAbout() {
        String version = "";
        try {
            version = act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        String title = "声谱仪" + (version != null && version.length() > 0 ? " " + version : "");
        String msg = title + "\n\n"
                + "参考 Carl Reinke 的 Spectroid 的功能与界面设计，在此致谢。\n\n"
                + "相比 Spectroid 额外提供：\n"
                + "· 中文界面\n"
                + "· 去除杂音、峰谷增强、动态范围\n"
                + "· 手机底噪屏蔽和自定义屏蔽频段\n"
                + "· 自定义UI配置\n"
                + "· 频率范围切换、峰值标注数量\n"
                + "· 罗盘、驻波计算器、录制\n\n"
                + "作者：https://github.com/menhera21\n"
                + "邮箱：wen_184@163.com";
        new AlertDialog.Builder(act)
                .setTitle(Str.s("关于"))
                .setMessage(msg)
                .setPositiveButton(Str.s("确定"), null)
                .show();
    }

    /** Builds a radio group whose buttons carry the int values as tags, checking {@code checked}. */
    private RadioGroup radioIntGroup(String[] labels, int[] values, int checked) {
        RadioGroup rg = new RadioGroup(act);
        for (int i = 0; i < labels.length; i++) {
            RadioButton rb = new RadioButton(act);
            rb.setId(View.generateViewId());
            rb.setText(labels[i]);
            rb.setTag(values[i]);
            rg.addView(rb);
            if (values[i] == checked) rg.check(rb.getId());
        }
        return rg;
    }

    /** Tag (Integer) of the checked radio button, or {@code fallback} when none is checked. */
    private static int checkedInt(RadioGroup rg, int fallback) {
        View v = rg.findViewById(rg.getCheckedRadioButtonId());
        return v != null ? (Integer) v.getTag() : fallback;
    }

    /** R / G / B input fields (each 0 – 255) plus a small live color preview swatch. */
    private static final class RgbRow {
        EditText r, g, b;
        LinearLayout view;

        /** 0xRRGGBB, or -1 when any field is not an integer in 0 – 255. */
        int rgb() {
            return parseRgb(r.getText().toString(), g.getText().toString(), b.getText().toString());
        }
    }

    private static int parseRgb(String rs, String gs, String bs) {
        try {
            int r = Integer.parseInt(rs.trim());
            int g = Integer.parseInt(gs.trim());
            int b = Integer.parseInt(bs.trim());
            if (r < 0 || r > 255 || g < 0 || g > 255 || b < 0 || b > 255) return -1;
            return (r << 16) | (g << 8) | b;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private EditText rgbField(int value) {
        EditText e = new EditText(act);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setSingleLine(true);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        e.setText(String.valueOf(value));
        return e;
    }

    private RgbRow buildRgbRow(int rgb) {
        final RgbRow row = new RgbRow();
        row.r = rgbField((rgb >> 16) & 0xFF);
        row.g = rgbField((rgb >> 8) & 0xFF);
        row.b = rgbField(rgb & 0xFF);
        row.view = Ui.hRow(act);
        final View swatch = new View(act);
        final GradientDrawable swatchBg = new GradientDrawable();
        swatchBg.setCornerRadius(dp(4));
        swatchBg.setStroke(dp(1), pal.buttonBorder);
        swatch.setBackground(swatchBg);
        final Runnable refresh = () -> {
            int c = row.rgb();
            if (c >= 0) {
                swatchBg.setColor(0xFF000000 | c);
                swatch.setAlpha(1f);
            } else {
                swatchBg.setColor(pal.buttonBg);
                swatch.setAlpha(0.4f);
            }
        };
        TextWatcher tw = new SimpleTextWatcher(refresh);
        row.r.addTextChangedListener(tw);
        row.g.addTextChangedListener(tw);
        row.b.addTextChangedListener(tw);
        refresh.run();
        row.view.addView(label("R", 13f, pal.textDim));
        row.view.addView(row.r, rgbFieldLp());
        row.view.addView(label("G", 13f, pal.textDim));
        row.view.addView(row.g, rgbFieldLp());
        row.view.addView(label("B", 13f, pal.textDim));
        row.view.addView(row.b, rgbFieldLp());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(30), dp(30));
        slp.leftMargin = dp(12);
        row.view.addView(swatch, slp);
        return row;
    }

    private LinearLayout.LayoutParams rgbFieldLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(4);
        return lp;
    }

    /** Calls {@code after} after every edit; other callbacks are unused. */
    private static final class SimpleTextWatcher implements TextWatcher {
        private final Runnable after;

        SimpleTextWatcher(Runnable after) {
            this.after = after;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }

        @Override
        public void afterTextChanged(Editable s) {
            after.run();
        }
    }

    /** Validates every field; on success hands the new values to the listener, otherwise toasts. */
    private void apply(PresetField pfDbFloor, PresetField pfWin, PresetField pfEnh,
                       Switch swPeaks, Switch swPeakUnit, Switch swPeakDb, PresetField pfPeakCount,
                       Switch swCompass, RadioGroup rgCompass, RadioGroup rgStyle, RadioGroup rgAxis,
                       RadioButton rbLog, RadioGroup rgTick, RadioButton rbTickRenard, Switch swSub12,
                       RadioGroup rgRange, RadioButton rbFull, RadioButton rbLow,
                       RadioButton rbMidLow, RadioButton rbMid, EditText eLo, EditText eHi,
                       RadioGroup rgLowCut, PresetField pfFft,
                       PresetField pfTransform, RadioGroup rgWindow, PresetField pfSmooth, Switch swDc,
                       PresetField pfWaterfall,
                       Switch swCurveFill, RadioGroup rgStroke, RgbRow bgRgbRow, RgbRow curveRgbRow,
                       RgbRow peakRgbRow, RgbRow waterfallRgbRow, RgbRow buttonRgbRow,
                       RgbRow textRgbRow, RgbRow compassCenterRgbRow, RadioGroup rgGrid,
                       RadioGroup rgAxisLevel) {
        State next = new State();
        next.styleIndex = cur.styleIndex;
        next.curveFill = swCurveFill.isChecked();
        next.curveStroke = checkedInt(rgStroke, Style.STROKE_NORMAL);
        next.gridLevel = checkedInt(rgGrid, Style.GRID_STANDARD);
        next.axisLevel = checkedInt(rgAxisLevel, Style.AXIS_STANDARD);
        int bgRgb = bgRgbRow.rgb();
        int curveRgb = curveRgbRow.rgb();
        int peakRgb = peakRgbRow.rgb();
        int waterfallRgb = waterfallRgbRow.rgb();
        int buttonRgb = buttonRgbRow.rgb();
        int textRgb = textRgbRow.rgb();
        int compassCenterRgb = compassCenterRgbRow.rgb();
        if (bgRgb < 0 || curveRgb < 0 || peakRgb < 0 || waterfallRgb < 0 || buttonRgb < 0
                || textRgb < 0 || compassCenterRgb < 0) {
            Toast.makeText(act, Str.s("RGB 颜色需为 0 – 255 的整数"), Toast.LENGTH_LONG).show();
            return;
        }
        next.bgRgb = bgRgb;
        next.curveRgb = curveRgb;
        next.peakRgb = peakRgb;
        next.waterfallRgb = waterfallRgb;
        next.buttonRgb = buttonRgb;
        next.textRgb = textRgb;
        next.compassCenterRgb = compassCenterRgb;
        View styleView = rgStyle.findViewById(rgStyle.getCheckedRadioButtonId());
        if (styleView != null) next.styleIndex = (Integer) styleView.getTag();
        next.log = rgAxis.getCheckedRadioButtonId() == rbLog.getId();
        next.logTickMode = rgTick.getCheckedRadioButtonId() == rbTickRenard.getId()
                ? SpectrumView.LOG_TICKS_RENARD : SpectrumView.LOG_TICKS_125;
        next.logSubdivide12 = swSub12.isChecked();

        int rangeId = rgRange.getCheckedRadioButtonId();
        next.rangeLo = cur.rangeLo;
        next.rangeHi = cur.rangeHi;
        if (rangeId == rbFull.getId()) {
            next.rangeLo = 0f;
            next.rangeHi = 0f;
        } else if (rangeId == rbLow.getId()) {
            next.rangeLo = 20f;
            next.rangeHi = 200f;
        } else if (rangeId == rbMidLow.getId()) {
            next.rangeLo = 200f;
            next.rangeHi = 500f;
        } else if (rangeId == rbMid.getId()) {
            next.rangeLo = 20f;
            next.rangeHi = 1000f;
        } else {
            double l = Ui.parseNumber(eLo.getText().toString());
            double h = Ui.parseNumber(eHi.getText().toString());
            String err = null;
            if (Double.isNaN(l) || Double.isNaN(h)) {
                err = Str.s("请输入起始和结束频率（Hz）");
            } else if (l < 0 || h <= 0) {
                err = Str.s("频率需为正数");
            } else if (h > cur.nyquist + 0.5) {
                err = Str.s("结束频率不能超过 ") + Ui.num(cur.nyquist) + " Hz";
            } else if (next.log && l < 20) {
                err = Str.s("对数轴的起始频率不能低于 20 Hz");
            } else if (next.log ? h / l < 1.05 : h - l < 20.0) {
                err = Str.s("范围太窄，结束频率需要明显大于起始频率");
            }
            if (err != null) {
                Toast.makeText(act, err, Toast.LENGTH_LONG).show();
                return;
            }
            next.rangeLo = (float) l;
            next.rangeHi = (float) h;
        }

        next.nyquist = cur.nyquist;

        if (pfDbFloor.isCustom()) {
            double dr = Ui.parseNumber(pfDbFloor.text());
            if (Double.isNaN(dr) || dr < DbFloor.MIN_RANGE_DB || dr > DbFloor.MAX_RANGE_DB) {
                Toast.makeText(act, Str.s("动态范围需在 ") + Ui.num(DbFloor.MIN_RANGE_DB) + " – "
                        + Ui.num(DbFloor.MAX_RANGE_DB) + Str.s(" dB 之间"), Toast.LENGTH_LONG).show();
                return;
            }
            next.dbBottom = DbFloor.floorForRange((float) dr);
        } else {
            next.dbBottom = DbFloor.PRESET_DB[pfDbFloor.selectedPreset()];
        }

        if (pfWin.isOff()) {
            next.noiseOn = false;
            next.noiseWindowSec = cur.noiseWindowSec;
        } else {
            next.noiseOn = true;
            if (pfWin.isCustom()) {
                double winSec = Ui.parseNumber(pfWin.text());
                if (Double.isNaN(winSec) || winSec < NoiseSuppressor.MIN_WINDOW_SECONDS
                        || winSec > NoiseSuppressor.MAX_WINDOW_SECONDS) {
                    Toast.makeText(act, Str.s("过滤区间时长需在 ") + Ui.num(NoiseSuppressor.MIN_WINDOW_SECONDS) + " – "
                            + Ui.num(NoiseSuppressor.MAX_WINDOW_SECONDS) + Str.s(" 秒之间"), Toast.LENGTH_LONG).show();
                    return;
                }
                next.noiseWindowSec = (float) winSec;
            } else {
                next.noiseWindowSec = (float) NoiseSuppressor.PRESET_WINDOW_SECONDS[pfWin.selectedPreset()];
            }
        }

        if (pfFft.isCustom()) {
            double f = Ui.parseNumber(pfFft.text());
            if (Double.isNaN(f) || f != Math.rint(f) || f < MIN_FFT || f > MAX_FFT
                    || (((long) f) & (((long) f) - 1)) != 0) {
                Toast.makeText(act, Str.s("FFT 大小需为 ") + MIN_FFT + " – " + MAX_FFT + Str.s(" 之间的 2 的幂"),
                        Toast.LENGTH_LONG).show();
                return;
            }
            next.fftSize = (int) f;
        } else {
            next.fftSize = Integer.parseInt(pfFft.presetValue(pfFft.selectedPreset()));
        }

        next.windowType = checkedInt(rgWindow, SpectrumCore.WIN_HANN);
        next.subtractDc = swDc.isChecked();
        if (pfTransform.isCustom()) {
            double ms = Ui.parseNumber(pfTransform.text());
            if (Double.isNaN(ms) || ms < SpectrumEngine.MIN_TRANSFORM_MS || ms > SpectrumEngine.MAX_TRANSFORM_MS) {
                Toast.makeText(act, Str.s("变换间隔需在 ") + Ui.num(SpectrumEngine.MIN_TRANSFORM_MS) + " – "
                        + Ui.num(SpectrumEngine.MAX_TRANSFORM_MS) + Str.s(" 毫秒之间"), Toast.LENGTH_LONG).show();
                return;
            }
            next.transformMs = (float) ms;
        } else {
            next.transformMs = Float.parseFloat(pfTransform.presetValue(pfTransform.selectedPreset()));
        }
        if (pfSmooth.isCustom()) {
            double a = Ui.parseNumber(pfSmooth.text());
            if (Double.isNaN(a) || a < SpectrumEngine.MIN_SMOOTH_ALPHA || a > SpectrumEngine.MAX_SMOOTH_ALPHA) {
                Toast.makeText(act, Str.s("指数平滑系数需在 0.05 – 1.00 之间"), Toast.LENGTH_LONG).show();
                return;
            }
            next.smoothAlpha = (float) a;
        } else {
            next.smoothAlpha = Float.parseFloat(pfSmooth.presetValue(pfSmooth.selectedPreset()));
        }
        if (pfWaterfall.isCustom()) {
            double pct = Ui.parseNumber(pfWaterfall.text());
            if (Double.isNaN(pct) || pct != Math.rint(pct)
                    || pct < WaterfallView.MIN_HEIGHT_PCT || pct > WaterfallView.MAX_HEIGHT_PCT) {
                Toast.makeText(act, Str.s("瀑布高度需为 ") + WaterfallView.MIN_HEIGHT_PCT + " – "
                        + WaterfallView.MAX_HEIGHT_PCT + Str.s(" 的整数"), Toast.LENGTH_LONG).show();
                return;
            }
            next.waterfallPct = (int) pct;
        } else {
            next.waterfallPct = Integer.parseInt(pfWaterfall.presetValue(pfWaterfall.selectedPreset()));
        }

        if (pfEnh.isOff()) {
            next.enhanceOn = false;
            next.enhSuppressDb = cur.enhSuppressDb;
        } else {
            next.enhanceOn = true;
            if (pfEnh.isCustom()) {
                double v = Ui.parseNumber(pfEnh.text());
                if (Double.isNaN(v) || v < PeakValley.MIN_STRENGTH_DB || v > PeakValley.MAX_STRENGTH_DB) {
                    Toast.makeText(act, Str.s("增强强度需在 ") + Ui.num(PeakValley.MIN_STRENGTH_DB) + " – "
                            + Ui.num(PeakValley.MAX_STRENGTH_DB) + Str.s(" 之间"), Toast.LENGTH_LONG).show();
                    return;
                }
                next.enhSuppressDb = (float) v;
            } else {
                next.enhSuppressDb = PeakValley.PRESET_STRENGTH_DB[pfEnh.selectedPreset()];
            }
        }

        next.compassOn = swCompass.isChecked();
        next.compassAngle = checkedInt(rgCompass, 0) == 1;
        next.showPeaks = swPeaks.isChecked();
        next.peakUnit = swPeakUnit.isChecked();
        next.peakDb = swPeakDb.isChecked();
        if (pfPeakCount.isCustom()) {
            double pc = Ui.parseNumber(pfPeakCount.text());
            if (Double.isNaN(pc) || pc != Math.rint(pc)
                    || pc < PeakStabilizer.MIN_PEAKS || pc > PeakStabilizer.MAX_PEAKS) {
                Toast.makeText(act, Str.s("峰值标注数量需为 ") + PeakStabilizer.MIN_PEAKS + " – "
                        + PeakStabilizer.MAX_PEAKS + Str.s(" 的整数"), Toast.LENGTH_LONG).show();
                return;
            }
            next.peakCount = (int) pc;
        } else {
            next.peakCount = Integer.parseInt(pfPeakCount.presetValue(pfPeakCount.selectedPreset()));
        }
        next.lowCutHz = cur.lowCutHz;
        View lcView = rgLowCut.findViewById(rgLowCut.getCheckedRadioButtonId());
        if (lcView != null) next.lowCutHz = (Float) lcView.getTag();

        listener.onSettingsApplied(next);
    }
}
