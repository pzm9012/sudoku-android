package com.fmyron.sudoku;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.CompoundButton;

/**
 * Material 3 开关,自绘 52x32dp 轨道,至少 52x48dp 触控区域,各 flavor 共用。
 * 关:描边轨道 + 16dp 圆点(左);开:主色轨道 + 24dp 圆点(右);按下:28dp 圆点。
 * 不使用系统 Switch 的轨道/滑块图形,避免系统按图形内边距重算轨道范围而错位。
 */
@SuppressLint("ViewConstructor") // 只由代码创建并注入已初始化的 Pal,不存在从 XML 膨胀的路径
final class M3Switch extends CompoundButton {
    private final Pal pal;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float d;
    private float t;               // 0 = 关,1 = 开
    private ValueAnimator anim;

    M3Switch(Context c, Pal pal) {
        super(c);
        pal.requireInitialized();
        this.pal = pal;
        d = c.getResources().getDisplayMetrics().density;
        setClickable(true);
        setBackground(null);
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(Math.round(52 * d), w),
                resolveSize(Math.round(48 * d), h));
    }

    @Override public CharSequence getAccessibilityClassName() {
        return android.widget.Switch.class.getName();
    }

    @Override public void setChecked(boolean on) {
        boolean was = isChecked();
        super.setChecked(on);
        if (was == on) return;
        if (!isAttachedToWindow()) { t = on ? 1f : 0f; invalidate(); return; }
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(t, on ? 1f : 0f);
        anim.setDuration(150);
        anim.addUpdateListener(a -> { t = (Float) a.getAnimatedValue(); invalidate(); });
        anim.start();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        t = isChecked() ? 1f : 0f;
    }

    @Override protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float w = 52 * d, h = 32 * d;
        float ox = (getWidth() - w) / 2f, oy = (getHeight() - h) / 2f;

        // 轨道:填充色随 t 从浅容器色过渡到主色;关闭时多一圈描边
        p.setStyle(Paint.Style.FILL);
        p.setColor(Pal.mix(Pal.mix(pal.container, pal.surface, 0.5f), pal.primary, t));
        r.set(ox, oy, ox + w, oy + h);
        c.drawRoundRect(r, h / 2f, h / 2f, p);
        if (t < 1f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * d);
            p.setColor(pal.outline);
            p.setAlpha(Math.round(255 * (1f - t)));
            r.set(ox + d, oy + d, ox + w - d, oy + h - d);
            c.drawRoundRect(r, h / 2f - d, h / 2f - d, p);
        }

        // 圆点:直径 16→24dp,圆心 16→36dp(从左到右)
        float rad = isPressed() ? 14 * d : (8 + 4 * t) * d;
        p.setStyle(Paint.Style.FILL);
        p.setColor(Pal.mix(pal.outline, pal.onPrimary, t));
        c.drawCircle(ox + (16 + 20 * t) * d, oy + h / 2f, rad, p);
    }
}
