package com.rois.spectroid;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;

/**
 * Settings block for a preset choice that also allows a custom value: radio buttons for the
 * presets plus "自定义（下方输入）", and a numeric field below that shows the selected preset's
 * value and is editable only while 自定义 is checked. Replaces the hand-written copies of that
 * pattern in the settings dialog (动态范围, 去杂音强度, 峰谷增强, 峰值标注数量).
 */
final class PresetField {
    /** initialPreset value that checks the optional "关闭" option (see {@link #createWithOff}). */
    static final int PRESET_OFF = -2;

    private final RadioGroup group;
    private final RadioButton[] presetRbs;
    private final RadioButton rbOff;
    private final RadioButton rbCustom;
    private final EditText field;
    private final String[] presetValues;

    private PresetField(Context c, String offLabel, String[] presetLabels, String[] presetValues,
                        String paramLabel, String initialText, int initialPreset) {
        this.presetValues = presetValues;
        group = new RadioGroup(c);
        if (offLabel != null) {
            rbOff = new RadioButton(c);
            rbOff.setId(View.generateViewId());
            rbOff.setText(offLabel);
            group.addView(rbOff);
        } else {
            rbOff = null;
        }
        presetRbs = new RadioButton[presetLabels.length];
        for (int i = 0; i < presetLabels.length; i++) {
            RadioButton rb = new RadioButton(c);
            rb.setId(View.generateViewId());
            rb.setText(presetLabels[i]);
            group.addView(rb);
            presetRbs[i] = rb;
        }
        rbCustom = new RadioButton(c);
        rbCustom.setId(View.generateViewId());
        rbCustom.setText(Str.s("自定义（下方输入）"));
        group.addView(rbCustom);
        field = Ui.numField(c, initialText, false);

        int checked = rbCustom.getId();
        if (initialPreset >= 0 && initialPreset < presetRbs.length) checked = presetRbs[initialPreset].getId();
        else if (initialPreset == PRESET_OFF && rbOff != null) checked = rbOff.getId();
        group.check(checked);
        final Runnable sync = () -> {
            int id = group.getCheckedRadioButtonId();
            boolean custom = id == rbCustom.getId();
            for (int i = 0; i < presetRbs.length; i++) {
                if (id == presetRbs[i].getId()) field.setText(presetValues[i]);
            }
            field.setEnabled(custom);
            field.setAlpha(custom ? 1f : 0.45f);
        };
        group.setOnCheckedChangeListener((g, id) -> sync.run());
        sync.run();
    }

    /**
     * Builds the block and adds it to {@code box} as a radio group followed by one labelled
     * numeric field.
     *
     * @param presetLabels text of each preset radio button
     * @param presetValues text the field shows while the matching preset is selected
     * @param paramLabel   label of the numeric field row
     * @param initialText  value shown in the field initially
     * @param initialPreset index of the preset to check initially, or -1 for 自定义
     */
    static PresetField create(Context c, LinearLayout box, String[] presetLabels, String[] presetValues,
                              String paramLabel, String initialText, int initialPreset) {
        return build(c, box, null, presetLabels, presetValues, paramLabel, initialText, initialPreset);
    }

    /**
     * Like {@link #create}, but adds a "关闭" radio button before the presets. Pass
     * {@link #PRESET_OFF} as {@code initialPreset} to check it; use {@link #isOff()} to read it.
     */
    static PresetField createWithOff(Context c, LinearLayout box, String offLabel,
                                     String[] presetLabels, String[] presetValues,
                                     String paramLabel, String initialText, int initialPreset) {
        return build(c, box, offLabel, presetLabels, presetValues, paramLabel, initialText, initialPreset);
    }

    private static PresetField build(Context c, LinearLayout box, String offLabel,
                                     String[] presetLabels, String[] presetValues,
                                     String paramLabel, String initialText, int initialPreset) {
        PresetField pf = new PresetField(c, offLabel, presetLabels, presetValues,
                paramLabel, initialText, initialPreset);
        box.addView(pf.group);
        box.addView(Ui.paramRow(c, paramLabel, pf.field), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return pf;
    }

    /** True while the optional "关闭" option (createWithOff) is checked. */
    boolean isOff() {
        return rbOff != null && group.getCheckedRadioButtonId() == rbOff.getId();
    }

    boolean isCustom() {
        return group.getCheckedRadioButtonId() == rbCustom.getId();
    }

    /** Index of the checked preset, or -1 when 自定义 is checked. */
    int selectedPreset() {
        int id = group.getCheckedRadioButtonId();
        for (int i = 0; i < presetRbs.length; i++) {
            if (id == presetRbs[i].getId()) return i;
        }
        return -1;
    }

    /** Text currently in the numeric field (the custom value while 自定义 is checked). */
    String text() {
        return field.getText().toString();
    }

    /** Preset value text for index {@code i} (as shown in the field while the preset is checked). */
    String presetValue(int i) {
        return presetValues[i];
    }
}
