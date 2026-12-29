package com.rois.spectroid;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Small factory helpers for the programmatic UI (there is no XML layout): dp conversion, the
 * standard flat button, labels, numeric input fields and number formatting. Shared by all
 * screens so they look the same and the padding/size rules live in one place.
 */
final class Ui {
    private Ui() {
    }

    /** Horizontal padding (dp) of the plot areas: left leaves room for the dB axis labels. */
    static final float PLOT_PAD_LEFT_DP = 42f;
    /** Right padding (dp) of the plot areas. */
    static final float PLOT_PAD_RIGHT_DP = 10f;

    static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** Standard compact button in the active palette. */
    static Button button(Context c, String text, int padH, int padV) {
        Style.Palette pal = Style.get();
        Button b = new Button(c);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        b.setTextColor(pal.text);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(pal.buttonBg);
        bg.setCornerRadius(dp(c, 4));
        bg.setStroke(dp(c, 1), pal.buttonBorder);
        b.setBackground(bg);
        b.setStateListAnimator(null);
        return b;
    }

    static Button button(Context c, String text) {
        return button(c, text, 11, 6);
    }

    static TextView label(Context c, String text, float sizeSp, int color) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setTextColor(color);
        return tv;
    }

    /** Small dim heading above a group of settings rows. */
    static TextView sectionLabel(Context c, String text) {
        TextView tv = label(c, text, 11.5f, Style.get().textDim);
        tv.setPadding(0, dp(c, 12), 0, dp(c, 2));
        return tv;
    }

    /** Single-line numeric field prefilled with {@code text}; {@code signed} allows a minus sign. */
    static EditText numField(Context c, String text, boolean signed) {
        EditText e = new EditText(c);
        int type = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        if (signed) type |= InputType.TYPE_NUMBER_FLAG_SIGNED;
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        e.setText(text);
        return e;
    }

    /** Label on the left (weight 1) + numeric field on the right, for compact settings rows. */
    static LinearLayout paramRow(Context c, String labelText, EditText field) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = label(c, labelText, 13f, Style.get().text);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(field, new LinearLayout.LayoutParams(dp(c, 96), ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** Horizontal row with vertically centered children. */
    static LinearLayout hRow(Context c) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    /** Formats a number without a trailing ".0": 100.0 -> "100", 0.5 -> "0.5". */
    static String num(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6) return String.valueOf((long) Math.rint(v));
        return String.format(Locale.US, "%.1f", v);
    }

    /** Parses a user-entered number; NaN when empty or invalid. */
    static double parseNumber(String s) {
        if (s == null) return Double.NaN;
        s = s.trim();
        if (s.isEmpty()) return Double.NaN;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }
}
