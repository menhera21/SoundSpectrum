package com.rois.spectroid;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * The 保存与记录 dialog: lists the saved records with 改名 / 删除 and tap-to-open. All storage
 * work is delegated to {@link SnapshotStore}; records are created by the main screen's 录制 button.
 */
final class RecordsDialog {
    interface Host {
        /** Opens the saved record in the viewer. */
        void onOpenSnapshot(String id);
    }

    private final Activity act;
    private final SnapshotStore store;
    private final Host host;
    private final Style.Palette pal = Style.get();
    private Runnable refresh; // rebuilds the list while the dialog is open; null when closed

    RecordsDialog(Activity act, SnapshotStore store, Host host) {
        this.act = act;
        this.store = store;
        this.host = host;
    }

    /** Rebuilds the record list if the dialog is currently open (a record may have changed in the viewer). */
    void refreshIfOpen() {
        if (refresh != null) refresh.run();
    }

    void show() {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(8), dp(18), dp(4));

        box.addView(Ui.sectionLabel(act, Str.s("已保存的记录（点名称查看）")));
        final LinearLayout listBox = new LinearLayout(act);
        listBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(listBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        refresh = () -> {
            listBox.removeAllViews();
            List<Snapshot> items = store.list();
            if (items.isEmpty()) {
                listBox.addView(Ui.label(act, Str.s("还没有保存的记录"), 12.5f, pal.textFaint));
                return;
            }
            for (int i = 0; i < items.size(); i++) {
                final Snapshot s = items.get(i);
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(7), 0, dp(7));

                LinearLayout info = new LinearLayout(act);
                info.setOrientation(LinearLayout.VERTICAL);
                info.setPadding(dp(4), dp(2), dp(8), dp(2));
                TextView tvName = Ui.label(act, s.name, 14f, pal.text);
                tvName.setSingleLine(true);
                tvName.setEllipsize(TextUtils.TruncateAt.END);
                TextView tvSub = Ui.label(act, Snapshot.defaultName(s.createdMs) + " · " + s.summary(), 11f, pal.textDim);
                tvSub.setSingleLine(true);
                tvSub.setEllipsize(TextUtils.TruncateAt.END);
                info.addView(tvName);
                info.addView(tvSub);
                info.setOnClickListener(v -> host.onOpenSnapshot(s.id));
                row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                Button bRen = Ui.button(act, Str.s("改名"));
                bRen.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                bRen.setPadding(dp(8), dp(4), dp(8), dp(4));
                bRen.setOnClickListener(v -> showRenameDialog(s.id, s.name, refresh));
                row.addView(bRen, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                Button bDel = Ui.button(act, Str.s("删除"));
                bDel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                bDel.setPadding(dp(8), dp(4), dp(8), dp(4));
                bDel.setOnClickListener(v -> confirmDelete(s.id, s.name, refresh));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.leftMargin = dp(6);
                row.addView(bDel, dlp);

                listBox.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        };

        ScrollView sv = new ScrollView(act);
        sv.addView(box);
        AlertDialog dlg = new AlertDialog.Builder(act)
                .setTitle(Str.s("保存与记录"))
                .setView(sv)
                .setPositiveButton(Str.s("关闭"), null)
                .create();
        dlg.setOnDismissListener(d -> refresh = null);
        dlg.show();
        refresh.run();
    }

    private int dp(float v) {
        return Ui.dp(act, v);
    }

    private void showRenameDialog(String id, String current, Runnable onDone) {
        final EditText e = new EditText(act);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setSingleLine(true);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        e.setText(current);
        e.setSelectAllOnFocus(true);
        FrameLayout wrap = new FrameLayout(act);
        wrap.setPadding(dp(18), dp(8), dp(18), 0);
        wrap.addView(e, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dlg = new AlertDialog.Builder(act)
                .setTitle(Str.s("编辑项目名"))
                .setView(wrap)
                .setPositiveButton(Str.s("确定"), (d, w) -> {
                    String name = Snapshot.cleanName(e.getText().toString(), System.currentTimeMillis());
                    if (store.rename(id, name) == null) {
                        Toast.makeText(act, Str.s("改名失败"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    onDone.run();
                })
                .setNegativeButton(Str.s("取消"), null)
                .create();
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
    }

    private void confirmDelete(String id, String name, Runnable onDone) {
        new AlertDialog.Builder(act)
                .setTitle(Str.s("删除记录"))
                .setMessage(Str.s("确定删除「") + name + Str.s("」吗？删除后无法恢复。"))
                .setPositiveButton(Str.s("删除"), (d, w) -> {
                    if (store.delete(id)) {
                        onDone.run();
                    } else {
                        Toast.makeText(act, Str.s("删除失败"), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(Str.s("取消"), null)
                .show();
    }
}
