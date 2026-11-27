package com.fmyron.sudoku;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListPopupWindow;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

/** Standard 版使用系统窗口和控件，并应用当前应用色板。 */
final class Chrome {
    private Chrome() { }

    interface OnPick { void pick(int index); }

    static void dialog(MainActivity m, String title, View body, String neg, String pos, Runnable onPos) {
        AlertDialog.Builder builder = new AlertDialog.Builder(m);
        if (title != null) {
            SpannableString text = new SpannableString(title);
            text.setSpan(new ForegroundColorSpan(m.pal.onSurface), 0, text.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            builder.setTitle(text);
        }
        body.setPadding(m.dp(24), m.dp(title == null ? 16 : 8), m.dp(24), 0);
        builder.setView(body);
        if (neg != null) builder.setNegativeButton(neg, null);
        builder.setPositiveButton(pos, (dialog, which) -> { if (onPos != null) onPos.run(); });
        AlertDialog dialog = builder.create();
        Runnable dismiss = () -> { if (dialog.isShowing()) dialog.dismiss(); };
        dialog.setOnDismissListener(d -> m.untrackPopup(dismiss));
        m.trackPopup(dismiss);
        dialog.show();
        // 给系统窗口背景着色，保留其圆角和内边距。
        Drawable background = dialog.getWindow().getDecorView().getBackground();
        if (background != null) background.mutate().setTint(m.pal.floatingSurface);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(m.pal.primary);
        if (neg != null) dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(m.pal.primary);
    }

    static void menu(MainActivity m, View anchor, String[] items, OnPick callback) {
        ListPopupWindow popup = new ListPopupWindow(m);
        popup.setAnchorView(anchor);
        popup.setDropDownGravity(Gravity.END);
        popup.setWidth(m.dp(176));
        popup.setModal(true);
        popup.setBackgroundDrawable(m.shape(m.pal.floatingSurface, 0, 12));
        popup.setListSelector(m.ripple(0, 0, 0, (m.pal.onSurface & 0x00FFFFFF) | 0x1F000000));
        popup.setAdapter(new ArrayAdapter<String>(m, android.R.layout.simple_list_item_1, items) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                TextView row = (TextView) super.getView(position, recycled, parent);
                row.setTextColor(m.pal.onSurface);
                return row;
            }
        });
        Runnable dismiss = () -> { if (popup.isShowing()) popup.dismiss(); };
        popup.setOnDismissListener(() -> m.untrackPopup(dismiss));
        popup.setOnItemClickListener((parent, view, position, id) -> {
            popup.dismiss();
            callback.pick(position);
        });
        m.trackPopup(dismiss);
        popup.show();
        popup.getListView().setDivider(null);
    }

    /** 系统单选按钮组。sel[0] 保存当前下标。 */
    static View choice(MainActivity m, String[] names, final int[] sel) {
        RadioGroup group = new RadioGroup(m);
        group.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        ColorStateList tint = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{m.pal.primary, m.pal.outline});
        for (int i = 0; i < names.length; i++) {
            RadioButton button = new RadioButton(m);
            button.setText(names[i]);
            button.setId(100 + i);
            button.setTextColor(m.pal.onSurface);
            button.setButtonTintList(tint);
            group.addView(button);
        }
        group.check(100 + sel[0]);
        group.setOnCheckedChangeListener((g, id) -> sel[0] = id - 100);
        return group;
    }
}
