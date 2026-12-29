package com.rois.spectroid;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/** Room-mode (standing wave) calculator page. */
public class RoomModeActivity extends Activity {
    private static final String PREFS = "spectroid_prefs";
    private static final String KEY_L = "roomLength";
    private static final String KEY_W = "roomWidth";
    private static final String KEY_H = "roomHeight";
    private static final String KEY_T = "roomTemp";
    private static final String KEY_MAX = "roomMaxFreq";

    private EditText eL, eW, eH, eT, eMax;
    private LinearLayout resultHost;
    private float density;
    private Style.Palette pal;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Str.load(getSharedPreferences("spectroid_prefs", MODE_PRIVATE));
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        Style.load(prefs);
        pal = Style.get();
        getWindow().setStatusBarColor(pal.bg);
        getWindow().setNavigationBarColor(pal.panel);
        density = getResources().getDisplayMetrics().density;
        setContentView(buildUi());
        calculate();
    }

    private GradientDrawable rounded(int color, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(Ui.dp(this, 4));
        g.setStroke(Ui.dp(this, 1), stroke);
        return g;
    }

    private ViewGroup buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(pal.bg);
        root.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 12));

        // header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = new Button(this);
        back.setText(Str.s("← 返回"));
        back.setAllCaps(false);
        back.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        back.setTextColor(pal.text);
        back.setMinWidth(0);
        back.setMinimumWidth(0);
        back.setMinHeight(0);
        back.setMinimumHeight(0);
        back.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        back.setBackground(rounded(pal.buttonBg, pal.buttonBorder));
        back.setStateListAnimator(null);
        back.setOnClickListener(v -> finish());
        header.addView(back);
        TextView title = Ui.label(this, Str.s("房间驻波计算"), 18f, pal.text);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = Ui.dp(this, 12);
        header.addView(title, tlp);
        root.addView(header);

        // input rows（上次计算过的值会保留）: two aligned columns, label + field
        LinearLayout row1 = inputRow();
        eL = addField(inputColumn(row1, false), Str.s("长(m)"), last(KEY_L, RoomModes.DEFAULT_LENGTH));
        eW = addField(inputColumn(row1, true), Str.s("宽(m)"), last(KEY_W, RoomModes.DEFAULT_WIDTH));
        root.addView(row1);

        LinearLayout row2 = inputRow();
        eH = addField(inputColumn(row2, false), Str.s("高(m)"), last(KEY_H, RoomModes.DEFAULT_HEIGHT));
        eT = addField(inputColumn(row2, true), Str.s("室温(°C)"), last(KEY_T, RoomModes.DEFAULT_TEMP_C));
        root.addView(row2);

        LinearLayout row3 = inputRow();
        eMax = addField(inputColumn(row3, false), Str.s("上限(Hz)"), last(KEY_MAX, RoomModes.DEFAULT_MAX_FREQ));
        Button calc = new Button(this);
        calc.setText(Str.s("计算"));
        calc.setAllCaps(false);
        calc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        calc.setTextColor(pal.accent);
        calc.setMinWidth(0);
        calc.setMinimumWidth(0);
        calc.setMinHeight(0);
        calc.setMinimumHeight(0);
        calc.setPadding(Ui.dp(this, 18), Ui.dp(this, 9), Ui.dp(this, 18), Ui.dp(this, 9));
        calc.setBackground(rounded(pal.buttonBg, (pal.accent & 0x00FFFFFF) | 0x80000000));
        calc.setStateListAnimator(null);
        calc.setOnClickListener(v -> calculate());
        // right column: empty label-width gap, then the button aligned with the right fields
        LinearLayout calcCol = inputColumn(row3, true);
        calcCol.addView(new View(this), new LinearLayout.LayoutParams(labelWidth(), 1));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = Ui.dp(this, 6);
        calcCol.addView(calc, clp);
        root.addView(row3);

        // result
        ScrollView sv = new ScrollView(this);
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        svlp.topMargin = Ui.dp(this, 10);
        root.addView(sv, svlp);
        resultHost = new LinearLayout(this);
        resultHost.setOrientation(LinearLayout.VERTICAL);
        sv.addView(resultHost, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    private LinearLayout inputRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 6);
        row.setLayoutParams(lp);
        return row;
    }

    private int labelWidth() {
        return Ui.dp(this, 60);
    }

    /** One of the two equal-width input columns (left / right half of a row). */
    private LinearLayout inputColumn(LinearLayout row, boolean right) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.HORIZONTAL);
        col.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (right) lp.leftMargin = Ui.dp(this, 12);
        row.addView(col, lp);
        return col;
    }

    /** Label with a fixed width (so fields line up in a column) followed by the input field. */
    private EditText addField(LinearLayout col, String labelText, String def) {
        col.addView(Ui.label(this, labelText, 12.5f, pal.textDim),
                new LinearLayout.LayoutParams(labelWidth(), ViewGroup.LayoutParams.WRAP_CONTENT));

        EditText et = new EditText(this);
        et.setText(def);
        et.setTextColor(pal.text);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED);
        et.setSingleLine(true);
        et.setSelectAllOnFocus(true);
        et.setBackground(rounded(pal.inputBg, pal.inputBorder));
        et.setPadding(Ui.dp(this, 8), Ui.dp(this, 7), Ui.dp(this, 8), Ui.dp(this, 7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = Ui.dp(this, 6);
        col.addView(et, lp);
        return et;
    }

    /** Previously computed input text, or the default if nothing was saved yet. */
    private String last(String key, double fallback) {
        String v = prefs.getString(key, null);
        if (v == null || v.trim().isEmpty()) {
            return fallback == Math.rint(fallback)
                    ? String.format(Locale.US, "%.0f", fallback)
                    : String.format(Locale.US, "%.1f", fallback);
        }
        return v;
    }

    private void saveLast() {
        prefs.edit()
                .putString(KEY_L, eL.getText().toString().trim())
                .putString(KEY_W, eW.getText().toString().trim())
                .putString(KEY_H, eH.getText().toString().trim())
                .putString(KEY_T, eT.getText().toString().trim())
                .putString(KEY_MAX, eMax.getText().toString().trim())
                .apply();
    }

    private static double parse(EditText et, double fallback) {
        try {
            return Double.parseDouble(et.getText().toString().trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private void calculate() {
        if (resultHost == null) return;
        double L = parse(eL, -1), W = parse(eW, -1), H = parse(eH, -1);
        double T = parse(eT, RoomModes.DEFAULT_TEMP_C), maxF = parse(eMax, RoomModes.DEFAULT_MAX_FREQ);
        String err = null;
        if (L < 1 || L > 30 || W < 1 || W > 30 || H < 1 || H > 30) {
            err = Str.s("长、宽、高需要在 1 ~ 30 米之间");
        } else if (T < -10 || T > 40) {
            err = Str.s("室温需要在 -10 ~ 40 °C 之间");
        } else if (maxF < 50 || maxF > 1000) {
            err = Str.s("上限频率需要在 50 ~ 1000 Hz 之间");
        }
        if (err != null) {
            showError("⚠ " + err);
            return;
        }
        if (RoomModes.estimateIterations(L, W, H, T, maxF) > RoomModes.MAX_ITERATIONS) {
            showError(Str.s("⚠ 计算范围过大，请降低上限频率"));
            return;
        }
        try {
            List<RoomModes.Mode> modes = RoomModes.compute(L, W, H, T, maxF);
            if (modes.size() > RoomModes.MAX_MODES) {
                showError(Str.s("⚠ 计算范围过大，请降低上限频率"));
                return;
            }
            showTable(modes, L, W, H);
            saveLast();
        } catch (Exception e) {
            showError(String.format(Locale.US, Str.s("⚠ 计算出错：%s"), e.getMessage()));
            Toast.makeText(this, Str.s("计算出错"), Toast.LENGTH_SHORT).show();
        }
    }

    private void showError(String msg) {
        resultHost.removeAllViews();
        TextView tv = new TextView(this);
        tv.setText(msg);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTextColor(pal.text);
        tv.setLineSpacing(Ui.dp(this, 3), 1.12f);
        tv.setBackground(rounded(pal.outputBg, pal.outputBorder));
        tv.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 12));
        tv.setTextIsSelectable(true);
        resultHost.addView(tv, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /**
     * Result table: one section per dimension group (长 / 宽 / 高 / 长+宽 / …), one row per
     * harmonic combination inside it. The frequency sits in the column of its importance tier.
     */
    private static String[] translated(String[] names) {
        String[] out = new String[names.length];
        for (int i = 0; i < names.length; i++) out[i] = Str.s(names[i]);
        return out;
    }

    private void showTable(List<RoomModes.Mode> modes, double L, double W, double H) {
        double fs = RoomModes.schroeder(L, W, H, RoomModes.ASSUMED_RT60);
        resultHost.removeAllViews();

        LinearLayout table = new LinearLayout(this);
        table.setOrientation(LinearLayout.VERTICAL);
        table.setBackground(rounded(pal.outputBg, pal.outputBorder));

        addTableRow(table, Str.s("尺寸"), translated(RoomModes.IMPORTANCE_NAMES), true);
        for (int dg = 0; dg < RoomModes.DIMENSION_GROUPS.length; dg++) {
            List<RoomModes.Mode> list = RoomModes.modesInDimension(modes, dg);
            if (list.isEmpty()) continue;
            addTableDivider(table, false);
            addTableSection(table, Str.s(RoomModes.DIMENSION_GROUPS[dg]));
            for (int i = 0; i < list.size(); i++) {
                RoomModes.Mode m = list.get(i);
                int level = RoomModes.importanceLevel(m, fs);
                String[] cells = {"", "", ""};
                cells[level] = String.valueOf(Math.round(m.freq));
                addTableDivider(table, false);
                addTableRow(table, RoomModes.orderLabel(m), cells, false);
            }
        }
        resultHost.addView(table, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addTableDivider(LinearLayout table, boolean vertical) {
        View line = new View(this);
        line.setBackgroundColor(pal.outputBorder);
        table.addView(line, vertical
                ? new LinearLayout.LayoutParams(Ui.dp(this, 1), ViewGroup.LayoutParams.MATCH_PARENT)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
    }

    /** Section header row naming a dimension group (长 / 长+宽 / …). */
    private void addTableSection(LinearLayout table, String label) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(pal.text);
        tv.setBackgroundColor(pal.buttonBg);
        tv.setPadding(Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5));
        table.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** One table row: fixed-width label cell followed by three frequency cells. */
    private void addTableRow(LinearLayout table, String label, String[] cells, boolean header) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);

        TextView labelTv = new TextView(this);
        labelTv.setText(label);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        labelTv.setTextColor(header ? pal.text : pal.textDim);
        labelTv.setTypeface(header ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        labelTv.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        labelTv.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(labelTv, new LinearLayout.LayoutParams(
                Ui.dp(this, 86), ViewGroup.LayoutParams.WRAP_CONTENT));

        for (int i = 0; i < cells.length; i++) {
            addTableDivider(row, true);
            TextView tv = new TextView(this);
            tv.setText(cells[i]);
            if (header) {
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            } else {
                tv.setTypeface(Typeface.MONOSPACE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            }
            tv.setTextColor(pal.text);
            tv.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
            tv.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(tv, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        table.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
}
