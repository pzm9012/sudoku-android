package com.fmyron.sudoku;

import android.content.Context;
import android.graphics.Color;
import android.os.Build;

/**
 * Material 3 配色:固定色板(浅/深)或系统动态取色(Android 12+)。
 *
 * <p>每个 Activity 持有一份 {@code Pal} 实例,必须先调用 {@link #init} 再读取颜色字段
 * (未初始化时所有颜色默认值为 0)。预设色板 {@link #SEEDS} 与无状态工具方法
 * ({@link #dynamicSupported()}、{@link #mix}) 刻意保持静态,仅将当前主题解析后的色值
 * 存在实例字段中。</p>
 */
final class Pal {
    // 每个色板:{浅 primary, 浅 container, 浅 onContainer, 深 primary, 深 container, 深 onContainer}
    static final int[][] SEEDS = {
        {0xFF4D67B4, 0xFFD9E0FF, 0xFF001E57, 0xFF97B1F0, 0xFF32466F, 0xFFDBE2F9}, // 默认
        {0xFF246185, 0xFFCCE6FD, 0xFF00243F, 0xFF8BB9D7, 0xFF294A5E, 0xFFD6E5EF},
        {0xFF6750A4, 0xFFEADDFF, 0xFF21005D, 0xFFD0BCFF, 0xFF4F378B, 0xFFEADDFF},
        {0xFF1B6EF3, 0xFFD8E2FF, 0xFF001A41, 0xFFADC6FF, 0xFF00429B, 0xFFD8E2FF},
        {0xFF2E7D32, 0xFFB7F0B3, 0xFF002105, 0xFF9CD799, 0xFF1B5E20, 0xFFB7F0B3},
        {0xFFB45309, 0xFFFFDCC2, 0xFF2E1500, 0xFFFFB77C, 0xFF7A3A00, 0xFFFFDCC2},
    };

    private boolean initialized;
    boolean night, eink;
    int surface, onSurface, primary, onPrimary, container, onContainer,
            outline, variant, error, selCell, sameCell, peerCell, hintCell, floatingSurface;

    static boolean dynamicSupported() { return Build.VERSION.SDK_INT >= 31; }

    static int mix(int a, int b, float t) {
        return Color.rgb((int) (Color.red(a) * (1 - t) + Color.red(b) * t),
                (int) (Color.green(a) * (1 - t) + Color.green(b) * t),
                (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t));
    }

    void requireInitialized() {
        if (!initialized) throw new IllegalStateException("Pal.init() must be called before use");
    }

    void init(Context c, boolean dark, boolean dynamic, int palette) {
        eink = c.getResources().getBoolean(R.bool.eink_mode);
        night = dark && !eink;
        if (eink) {
            surface = container = floatingSurface = selCell = sameCell = peerCell = hintCell = Color.WHITE;
            onSurface = primary = onPrimary = onContainer = outline = variant = error = Color.BLACK;
            initialized = true;
            return;
        }
        if (dark) {
            surface = 0xFF141218; onSurface = 0xFFE6E0E9;
            outline = 0xFF938F99; variant = 0xFF49454F; error = 0xFFF2B8B5;
            hintCell = 0xFF633B48;
        } else {
            surface = 0xFFFEF7FF; onSurface = 0xFF1D1B20;
            outline = 0xFF79747E; variant = 0xFFCAC4D0; error = 0xFFB3261E;
            hintCell = 0xFFFFD8E4;
        }
        if (dynamic && dynamicSupported()) {
            if (dark) {
                primary = c.getColor(android.R.color.system_accent1_200);
                onPrimary = c.getColor(android.R.color.system_accent1_800);
                container = c.getColor(android.R.color.system_accent1_700);
                onContainer = c.getColor(android.R.color.system_accent1_100);
                surface = c.getColor(android.R.color.system_neutral1_900);
                onSurface = c.getColor(android.R.color.system_neutral1_100);
                outline = c.getColor(android.R.color.system_neutral2_400);
                variant = c.getColor(android.R.color.system_neutral2_700);
                hintCell = c.getColor(android.R.color.system_accent3_700);
            } else {
                primary = c.getColor(android.R.color.system_accent1_600);
                onPrimary = c.getColor(android.R.color.system_accent1_0);
                container = c.getColor(android.R.color.system_accent1_100);
                onContainer = c.getColor(android.R.color.system_accent1_900);
                surface = c.getColor(android.R.color.system_neutral1_10);
                onSurface = c.getColor(android.R.color.system_neutral1_900);
                outline = c.getColor(android.R.color.system_neutral2_500);
                variant = c.getColor(android.R.color.system_neutral2_200);
                hintCell = c.getColor(android.R.color.system_accent3_100);
            }
        } else {
            int[] s = SEEDS[Math.max(0, Math.min(palette, SEEDS.length - 1))];
            int o = dark ? 3 : 0;
            primary = s[o]; container = s[o + 1]; onContainer = s[o + 2];
            onPrimary = dark ? 0xFF1D1B20 : 0xFFFFFFFF;
        }
        floatingSurface = mix(surface, container, 0.3f);
        selCell = container;
        sameCell = mix(container, surface, 0.5f);
        peerCell = mix(container, surface, 0.8f);
        initialized = true;
    }
}
