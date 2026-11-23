package com.fmyron.sudoku;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;

/** 自绘 9x9 棋盘,无额外依赖。数组由 Activity 持有,界面重建时可复用。 */
final class BoardView extends View {
    final int[] given, cur, sol, notes; // notes[i]:第 d 位为 1 表示标记了数字 d+1
    int sel = -1, hint = -1;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect tb = new Rect();
    private final float thick, thin;
    private float cell;
    /** 边长上限(px),0 表示不限制。大屏横屏时用它把棋盘从「铺满可用高度」收小一些。 */
    private int maxSize;

    BoardView(Context c, int[] given, int[] cur, int[] sol, int[] notes) {
        super(c);
        this.given = given; this.cur = cur; this.sol = sol; this.notes = notes;
        float d = c.getResources().getDisplayMetrics().density;
        thick = Pal.eink ? Math.max(3, Math.round(2f * d)) : Math.max(2f, 1.5f * d);
        thin = Pal.eink ? Math.max(1, Math.round(d)) : Math.max(1f, 0.5f * d);
        p.setTextAlign(Paint.Align.CENTER);
    }

    /** 设置边长上限(px),传 0 取消限制。 */
    void setMaxSize(int px) { maxSize = px; }

    @Override protected void onMeasure(int w, int h) {
        int s = Math.min(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
        if (maxSize > 0 && s > maxSize) s = maxSize;
        setMeasuredDimension(s, s);
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth();
        cell = W / 9f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(Pal.surface); c.drawRect(0, 0, W, W, p);
        if (!Pal.eink && (sel >= 0 || hint >= 0)) {
            int sr = sel / 9, sc = sel % 9, sv = sel >= 0 ? cur[sel] : 0;
            for (int i = 0; i < 81; i++) {
                int r = i / 9, k = i % 9;
                if (i == hint) p.setColor(Pal.hintCell);
                else if (i == sel) p.setColor(Pal.selCell);
                else if (sel < 0) continue;
                else if (sv != 0 && cur[i] == sv) p.setColor(Pal.sameCell);
                else if (r == sr || k == sc || (r / 3 == sr / 3 && k / 3 == sc / 3)) p.setColor(Pal.peerCell);
                else continue;
                c.drawRect(k * cell, r * cell, (k + 1) * cell, (r + 1) * cell, p);
            }
        }
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i <= 9; i++) {
            boolean t = i % 3 == 0;
            p.setColor(t ? Pal.outline : Pal.variant);
            if (Pal.eink) {
                float width = t ? thick : thin;
                float edge = Math.max(0, Math.min(W - width, Math.round(i * cell - width / 2)));
                p.setStyle(Paint.Style.FILL);
                c.drawRect(edge, 0, edge + width, W, p);
                c.drawRect(0, edge, W, edge + width, p);
            } else {
                p.setStrokeWidth(t ? thick : thin);
                c.drawLine(i * cell, 0, i * cell, W, p);
                c.drawLine(0, i * cell, W, i * cell, p);
            }
        }
        if (Pal.eink) {
            if (sel >= 0) drawCellFrame(c, sel, thick);
            if (hint >= 0) {
                if (hint != sel) drawCellFrame(c, hint, thick);
                drawCellFrame(c, hint, thick * 2.5f);
            }
        }
        p.setStyle(Paint.Style.FILL);
        p.setTextSize(cell * 0.55f);
        for (int i = 0; i < 81; i++) {
            int v = cur[i];
            if (v == 0) continue;
            boolean g = given[i] != 0;
            p.setColor(g ? Pal.onSurface : (v == sol[i] ? Pal.primary : Pal.error));
            p.setFakeBoldText(g || i == hint);
            String s = String.valueOf(v);
            p.getTextBounds(s, 0, 1, tb);
            float x = (i % 9 + 0.5f) * cell, y = (i / 9 + 0.5f) * cell;
            float baseline = y + tb.height() / 2f;
            c.drawText(s, x, baseline, p);
            if (Pal.eink && !g && v != sol[i]) {
                c.drawRect(x - cell * 0.16f, baseline + thin * 2,
                        x + cell * 0.16f, baseline + thin * 3, p);
            }
        }
        p.setFakeBoldText(false);
        // 标记小数字:1 左上、2 上、3 右上、4 左、5 中、6 右、7 左下、8 下、9 右下
        p.setTextSize(cell * 0.24f);
        p.setColor(Pal.outline);
        Paint.FontMetrics fm = p.getFontMetrics();
        float off = -(fm.ascent + fm.descent) / 2f;
        for (int i = 0; i < 81; i++) {
            int m = notes[i];
            if (m == 0 || cur[i] != 0) continue;
            float x0 = (i % 9) * cell, y0 = (i / 9) * cell;
            for (int d = 0; d < 9; d++) {
                if ((m & (1 << d)) == 0) continue;
                c.drawText(String.valueOf(d + 1), x0 + cell * (0.2f + 0.3f * (d % 3)),
                        y0 + cell * (0.2f + 0.3f * (d / 3)) + off, p);
            }
        }
    }

    private void drawCellFrame(Canvas c, int index, float inset) {
        if (cell <= inset * 2) return;
        float x = (index % 9) * cell, y = (index / 9) * cell;
        p.setColor(Pal.onSurface);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(thin);
        c.drawRect(x + inset, y + inset, x + cell - inset, y + cell - inset, p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            int r = (int) (e.getY() / cell), k = (int) (e.getX() / cell);
            if (r >= 0 && r < 9 && k >= 0 && k < 9) { sel = r * 9 + k; hint = -1; invalidate(); }
            performClick();
            return true;
        }
        return super.onTouchEvent(e);
    }

    @Override public boolean performClick() { return super.performClick(); }
}
