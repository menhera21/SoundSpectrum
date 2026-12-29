package com.rois.spectroid;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * 屏蔽列表 dialog: shows the masked bands and lets the user add or delete them.
 */
final class MaskDialog {

    interface Host {
        FrequencyMask mask();

        double sampleRate();

        /** Called after the mask changed (persist + refresh views). */
        void onChanged();
    }

    private MaskDialog() {}

    static void show(Activity act, Style.Palette pal, Host host) {
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(act, 18), Ui.dp(act, 8), Ui.dp(act, 18), Ui.dp(act, 4));
        buildRows(act, pal, host, list);
        ScrollView sv = new ScrollView(act);
        sv.addView(list);
        new AlertDialog.Builder(act)
                .setTitle(Str.s("屏蔽列表"))
                .setView(sv)
                .setNegativeButton(Str.s("关闭"), null)
                .show();
    }

    private static void buildRows(Activity act, Style.Palette pal, Host host, LinearLayout list) {
        list.removeAllViews();
        TextView head = Ui.label(act, Str.s("被屏蔽的频段在频谱上变灰、不参与峰值检测。"), 12f, pal.textDim);
        head.setPadding(0, 0, 0, Ui.dp(act, 8));
        list.addView(head);

        FrequencyMask mask = host.mask();
        if (mask.bands.isEmpty()) {
            TextView empty = Ui.label(act, Str.s("列表为空"), 13f, pal.textFaint);
            empty.setPadding(0, Ui.dp(act, 4), 0, Ui.dp(act, 8));
            list.addView(empty);
        }
        for (int i = 0; i < mask.bands.size(); i++) {
            final int idx = i;
            FrequencyMask.Band b = mask.bands.get(i);
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView tv = Ui.label(act, String.format(Locale.US, "%.1f Hz  ±%.1f Hz", b.center(), b.halfWidth()),
                    13.5f, pal.text);
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setPadding(0, Ui.dp(act, 4), 0, Ui.dp(act, 4));
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button del = Ui.button(act, Str.s("删除"), 11, 6);
            del.setOnClickListener(v -> {
                mask.remove(idx);
                host.onChanged();
                buildRows(act, pal, host, list);
            });
            row.addView(del);
            list.addView(row);
        }

        // 手动添加频段：中心频率 + 半宽
        list.addView(Ui.sectionLabel(act, Str.s("添加频段")));
        final EditText eCenter = Ui.numField(act, "", false);
        final EditText eHalf = Ui.numField(act, "", false);
        list.addView(Ui.paramRow(act, Str.s("中心频率 (Hz)"), eCenter));
        list.addView(Ui.paramRow(act, Str.s("半宽 (±Hz)"), eHalf));
        Button add = Ui.button(act, Str.s("添加"), 11, 6);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.topMargin = Ui.dp(act, 8);
        list.addView(add, addLp);
        add.setOnClickListener(v -> {
            double center = Ui.parseNumber(eCenter.getText().toString());
            double half = Ui.parseNumber(eHalf.getText().toString());
            double nyquist = host.sampleRate() > 0 ? host.sampleRate() / 2.0 : 24000.0;
            if (Double.isNaN(center) || Double.isNaN(half) || center <= 0 || half <= 0
                    || center + half > nyquist) {
                Toast.makeText(act, Str.s("请输入有效的中心频率和半宽（0–") + Ui.num(nyquist) + Str.s(" Hz 内）"),
                        Toast.LENGTH_LONG).show();
                return;
            }
            if (mask.addBand(center, half) == null) {
                Toast.makeText(act, Str.s("该频率已在屏蔽列表中"), Toast.LENGTH_SHORT).show();
                return;
            }
            host.onChanged();
            buildRows(act, pal, host, list);
        });
    }
}
