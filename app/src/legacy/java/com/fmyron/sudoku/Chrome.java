package com.fmyron.sudoku;

import android.app.Dialog;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

/** legacy 版(minSdk 21):全部自绘 Material 3 风格的对话框、菜单、分段按钮和开关。 */
final class Chrome {
    private Chrome() { }

    interface OnPick { void pick(int index); }

    private static Button textBtn(MainActivity m, String t) {
        Button b = m.btn(t, 0, 0, m.pal.primary, 20, 14);
        b.setPadding(m.dp(16), 0, m.dp(16), 0);
        return b;
    }

    /** 28dp 圆角容器、24sp 标题、右对齐文字按钮。title、neg 可为 null。 */
    static void dialog(MainActivity m, String title, View body, String neg, String pos, Runnable onPos) {
        final Dialog dlg = new Dialog(m);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(m);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(m.dp(24), m.dp(24), m.dp(24), m.dp(16));
        card.setBackground(m.shape(m.pal.floatingSurface, m.pal.eink ? Color.BLACK : 0, 28));
        if (title != null) {
            TextView t = new TextView(m);
            t.setText(title); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            t.setTextColor(m.pal.onSurface);
            card.addView(t);
        }
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        if (title != null) bp.topMargin = m.dp(16);
        card.addView(body, bp);
        LinearLayout acts = new LinearLayout(m);
        acts.setGravity(Gravity.END);
        if (neg != null) {
            Button n = textBtn(m, neg);
            n.setOnClickListener(v -> dlg.dismiss());
            acts.addView(n, new LinearLayout.LayoutParams(-2, m.dp(40)));
        }
        Button p = textBtn(m, pos);
        p.setOnClickListener(v -> { dlg.dismiss(); if (onPos != null) onPos.run(); });
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, m.dp(40));
        pp.leftMargin = m.dp(8);
        acts.addView(p, pp);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = m.dp(24);
        card.addView(acts, ap);
        dlg.setContentView(card);
        Window w = dlg.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        int sw = m.getResources().getDisplayMetrics().widthPixels;
        w.setLayout(Math.min(sw - m.dp(48), m.dp(560)), ViewGroup.LayoutParams.WRAP_CONTENT);
        if (m.pal.eink) {
            w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setWindowAnimations(0);
        }
        Runnable dismiss = () -> { if (dlg.isShowing()) dlg.dismiss(); };
        dlg.setOnDismissListener(d -> m.untrackPopup(dismiss));
        m.trackPopup(dismiss);
        dlg.show();
    }

    /** 12dp 圆角容器、48dp 行高、带水波纹的弹出菜单。 */
    static void menu(MainActivity m, View anchor, String[] items, OnPick cb) {
        final PopupWindow pw = new PopupWindow(m);
        LinearLayout col = new LinearLayout(m);
        col.setOrientation(LinearLayout.VERTICAL);
        // eink 下菜单行背景不透明(白/黑),紧贴左右边缘铺满会把弹层背景的左右描边盖住,
        // 只剩上下两端各 8dp 的描边露出来,看起来像左右边框消失了。
        // 横向留出与圆角半径(12dp)等宽的内边距,行背景便不再压到描边和圆角上;
        // 纵向维持原有 8dp,上下边框本来就可见,不做改动。
        int padH = m.pal.eink ? m.dp(12) : 0;
        col.setPadding(padH, m.dp(8), padH, m.dp(8));
        for (int i = 0; i < items.length; i++) {
            final int k = i;
            TextView it = new TextView(m);
            it.setText(items[i]); it.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            it.setTextColor(m.pal.onSurface); it.setGravity(Gravity.CENTER_VERTICAL);
            it.setPadding(m.dp(16), 0, m.dp(16), 0);
            if (m.pal.eink) {
                // 菜单行不描边；按下或键盘聚焦时反白，保持黑白反馈和可操作性。
                int[][] states = {{android.R.attr.state_pressed}, {android.R.attr.state_focused}, {}};
                it.setTextColor(new ColorStateList(states, new int[]{Color.WHITE, Color.WHITE, Color.BLACK}));
                StateListDrawable background = new StateListDrawable();
                background.addState(states[0], new ColorDrawable(Color.BLACK));
                background.addState(states[1], new ColorDrawable(Color.BLACK));
                background.addState(states[2], new ColorDrawable(Color.WHITE));
                it.setBackground(background);
                it.setFocusable(true);
            } else {
                it.setBackground(m.ripple(0, 0, 0, (m.pal.onSurface & 0x00FFFFFF) | 0x1F000000));
            }
            it.setOnClickListener(v -> { pw.dismiss(); cb.pick(k); });
            col.addView(it, new LinearLayout.LayoutParams(-1, m.dp(48)));
        }
        pw.setContentView(col);
        pw.setWidth(m.dp(176)); pw.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
        pw.setBackgroundDrawable(m.shape(m.pal.floatingSurface, m.pal.eink ? Color.BLACK : 0, 12));
        pw.setElevation(m.pal.eink ? 0 : m.dp(6));
        if (m.pal.eink) pw.setAnimationStyle(0);
        pw.setOutsideTouchable(true); pw.setFocusable(true);
        Runnable dismiss = () -> { if (pw.isShowing()) pw.dismiss(); };
        pw.setOnDismissListener(() -> m.untrackPopup(dismiss));
        m.trackPopup(dismiss);
        pw.showAsDropDown(anchor, anchor.getWidth() - m.dp(176), 0);
    }

    /** 单选分段按钮:选中=容器色填充,未选中=描边。sel[0] 保存当前下标。 */
    static View choice(MainActivity m, String[] names, final int[] sel) {
        LinearLayout row = new LinearLayout(m);
        row.setLayoutParams(new LinearLayout.LayoutParams(-1, m.dp(40)));
        final Button[] bs = new Button[names.length];
        final Runnable paint = () -> {
            for (int i = 0; i < bs.length; i++) {
                boolean on = i == sel[0];
                int tc = on ? m.pal.onContainer : m.pal.onSurface;
                bs[i].setBackground(m.ripple(on ? m.pal.container : 0, on ? 0 : m.pal.outline, 20,
                        (tc & 0x00FFFFFF) | 0x33000000));
                bs[i].setTextColor(tc);
            }
        };
        for (int i = 0; i < bs.length; i++) {
            final int k = i;
            Button b = m.btn(names[i], 0, 0, m.pal.onSurface, 20, 14);
            b.setOnClickListener(v -> { sel[0] = k; paint.run(); });
            bs[i] = b;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            if (i > 0) lp.leftMargin = m.dp(8);
            row.addView(b, lp);
        }
        paint.run();
        return row;
    }
}
