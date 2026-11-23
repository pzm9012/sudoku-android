package com.fmyron.sudoku;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class MainActivity extends Activity {
    private static final ExecutorService GENERATOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sudoku-generator");
        t.setDaemon(true);
        return t;
    });
    // Process-local epoch prevents a stale instance-state bundle restarting a completed or
    // cancelled generation after process death; configuration recreation still resumes it.
    private static int generationEpoch;
    private int myGenerationEpoch;
    private final int[] given = new int[81], cur = new int[81], sol = new int[81];
    private final int[] notes = new int[81];
    // 撤销栈:值修改 = 格*10+旧值;标记修改 = UNDO_NOTE + 格*512 + 旧标记位;
    // 分组标记 = UNDO_GROUP + 条目数(见 GameState)。
    private final int[] undo = new int[200];
    private final Random rnd = new Random();
    private int undoN = 0, level = 0, generationLevel = 0, gen = 0;
    private boolean solved = false, ready = false, noteMode = false, generating = false;
    /** 已有改动只经 apply() 落盘待写,由 flushGame() 在离开前台时同步提交。 */
    private boolean savePending = false;
    private String[] names;
    private BoardView board;
    private Button markBtn, cancelGenBtn, newGameBtn;
    private Button[] levelBtns;
    private final Button[] gameBtns = new Button[17]; // 4 个难度 + 9 个数字 + 4 个操作
    private int gameBtnN;
    private TextView status;
    private Future<?> generationTask;
    private float d;

    int dp(float v) { return (int) (v * d + 0.5f); }

    // ---------- 控件样式 ----------

    GradientDrawable shape(int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }

    /** 带水波纹的圆角背景。 */
    android.graphics.drawable.Drawable ripple(int fill, int stroke, float radiusDp, int rippleColor) {
        if (Pal.eink) {
            StateListDrawable states = new StateListDrawable();
            states.addState(new int[]{android.R.attr.state_pressed}, einkButton(radiusDp, true));
            states.addState(new int[]{android.R.attr.state_selected}, einkButton(radiusDp, true));
            states.addState(new int[]{android.R.attr.state_focused}, einkButton(radiusDp, true));
            states.addState(new int[]{}, einkButton(radiusDp, false));
            return states;
        }
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.BLACK); mask.setCornerRadius(dp(radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), shape(fill, stroke, radiusDp), mask);
    }

    private GradientDrawable einkButton(float radiusDp, boolean emphasized) {
        GradientDrawable g = shape(Color.WHITE, Color.BLACK, Math.min(radiusDp, 8));
        g.setStroke(dp(emphasized ? 3 : 1.5f), Color.BLACK);
        return g;
    }

    /** 按下缩小、松开回弹;不拦截点击。 */
    private static void pressAnim(View v) {
        if (Pal.eink) return;
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.94f).scaleY(0.94f).setDuration(80).start(); break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(120).start(); break;
                default: break;
            }
            return false;
        });
    }

    Button btn(String t, int fill, int stroke, int textColor, float radius, int textSp) {
        Button b = new Button(this);
        b.setText(t); b.setAllCaps(false); b.setTextColor(textColor);
        b.setStateListAnimator(null);
        b.setBackground(ripple(fill, stroke, radius, (textColor & 0x00FFFFFF) | 0x33000000));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
        b.setPadding(0, 0, 0, 0); b.setMinWidth(0); b.setMinHeight(0);
        b.setMinimumWidth(0); b.setMinimumHeight(0);
        pressAnim(b);
        return b;
    }

    // ---------- 生命周期 ----------

    /** 深浅模式偏好:0 跟随系统,1 浅色,2 深色;通过覆盖 uiMode 让主题与对话框一并生效。 */
    @Override protected void attachBaseContext(Context base) {
        int mode = base.getSharedPreferences("settings", MODE_PRIVATE).getInt("mode", 0);
        if (mode != 0) {
            Configuration c = new Configuration(base.getResources().getConfiguration());
            c.uiMode = (c.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                    | (mode == 2 ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
            base = base.createConfigurationContext(c);
        }
        super.attachBaseContext(base);
    }

    private SharedPreferences prefs() { return getSharedPreferences("settings", MODE_PRIVATE); }

    private GameState loadGame() {
        try { return GameState.decode(getSharedPreferences("game", MODE_PRIVATE).getString("snapshot", null)); }
        catch (RuntimeException corrupt) { return null; }
    }

    /** 当前局面的编码快照;未就绪或数据不合法时返回 null。 */
    private String snapshot() {
        if (!ready) return null;
        GameState state = new GameState();
        System.arraycopy(given, 0, state.given, 0, 81);
        System.arraycopy(cur, 0, state.cur, 0, 81);
        System.arraycopy(sol, 0, state.sol, 0, 81);
        System.arraycopy(notes, 0, state.notes, 0, 81);
        System.arraycopy(undo, 0, state.undo, 0, undo.length);
        state.undoN = undoN; state.level = level; state.noteMode = noteMode;
        state.sel = board.sel; state.hint = board.hint;
        try { return state.encode(); }
        catch (IllegalArgumentException invalid) {
            Log.e("Sudoku", "Refusing to persist an invalid game state", invalid);
            return null;
        }
    }

    /**
     * 落盘一次已提交的改动。走 apply() 避免在每次落子、撤销时同步刷盘;
     * 进程被回收前由 flushGame() 在 onPause 里补一次同步提交。
     */
    private void saveGame() {
        String text = snapshot();
        if (text == null) return;
        savePending = true;
        getSharedPreferences("game", MODE_PRIVATE).edit().putString("snapshot", text).apply();
    }

    /** 离开前台时把挂起的改动同步写入,保证进程被回收后仍能恢复。 */
    private void flushGame() {
        if (!savePending) return;
        savePending = false;
        String text = snapshot();
        if (text == null) return;
        if (!getSharedPreferences("game", MODE_PRIVATE).edit().putString("snapshot", text).commit())
            Log.e("Sudoku", "Failed to persist game");
    }

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        d = getResources().getDisplayMetrics().density;
        names = getResources().getStringArray(R.array.difficulty_names);
        Pal.init(this,
                (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                        == Configuration.UI_MODE_NIGHT_YES,
                prefs().getBoolean("dyn", false), prefs().getInt("pal", 0));
        // 清单里统一锁竖屏,让手机一启动就是竖屏、不出现旋转闪烁;平板(最小宽度
        // >= 600dp)在这里解除锁定,允许横屏走侧栏布局。墨水屏清单已是 unspecified,
        // 这里一并显式解除。用 UNSPECIFIED 而不是锁某个方向,因此不会妨碍平板旋转。
        if (Pal.eink || getResources().getConfiguration().smallestScreenWidthDp >= 600)
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        GameState saved = loadGame();
        boolean restored = saved != null;
        boolean resumeGeneration = s != null && s.getBoolean("generating", false)
                && s.getInt("generationEpoch", 0) != 0
                && s.getInt("generationEpoch", 0) == generationEpoch;
        generationLevel = s != null ? s.getInt("generationLevel", 0) : 0;
        if (generationLevel < 0 || generationLevel >= names.length) resumeGeneration = false;
        if (restored) {
            System.arraycopy(saved.given, 0, given, 0, 81);
            System.arraycopy(saved.cur, 0, cur, 0, 81);
            System.arraycopy(saved.sol, 0, sol, 0, 81);
            System.arraycopy(saved.notes, 0, notes, 0, 81);
            System.arraycopy(saved.undo, 0, undo, 0, undo.length);
            undoN = saved.undoN; level = saved.level; noteMode = saved.noteMode;
            solved = java.util.Arrays.equals(cur, sol);
            ready = true;
        }
        board = new BoardView(this, given, cur, sol, notes);
        if (restored) { board.sel = saved.sel; board.hint = saved.hint; }
        buildUi();
        // 必须在 setContentView 之后获取,否则 DecorView 为空
        applySystemBars();
        if (resumeGeneration || !restored) startGame(resumeGeneration ? generationLevel : level);
        else if (solved) status.setText(R.string.status_solved);
    }

    /**
     * 只保存生成令牌:棋局本身在每次改动时已写入 SharedPreferences,且恢复时也从那里读,
     * 再往 Bundle 里塞一份 both 冗余且从未被读回。
     */
    @Override protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        o.putInt("generationLevel", generationLevel);
        o.putBoolean("generating", generating);
        if (generating) o.putInt("generationEpoch", myGenerationEpoch);
    }

    @Override protected void onPause() {
        flushGame();
        super.onPause();
    }

    @Override protected void onDestroy() {
        gen++;
        if (generationTask != null) generationTask.cancel(true);
        generationTask = null;
        super.onDestroy();
    }

    /** 状态栏/导航栏底色与图标明暗。30+ 用 WindowInsetsController,低版本用 systemUiVisibility。 */
    @SuppressWarnings("deprecation")
    private void applySystemBars() {
        getWindow().setStatusBarColor(Pal.eink && Build.VERSION.SDK_INT < 23 ? Color.BLACK : Pal.surface);
        getWindow().setNavigationBarColor(Pal.eink && Build.VERSION.SDK_INT < 26 ? Color.BLACK : Pal.surface);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController wic = getWindow().getInsetsController();
            if (wic != null) wic.setSystemBarsAppearance(
                    Pal.night ? 0 : (WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS),
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        } else if (Build.VERSION.SDK_INT >= 23) {
            View dv = getWindow().getDecorView();
            int f = dv.getSystemUiVisibility();
            int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
            dv.setSystemUiVisibility(Pal.night ? (f & ~light) : (f | light));
        }
    }

    // ---------- 界面 ----------

    private void buildUi() {
        Configuration cfg = getResources().getConfiguration();
        boolean landscape = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE;
        // 平板(最小宽度 >= 600dp)与墨水屏横屏时把键盘和操作键放到棋盘右侧;
        // 手机因为仍锁竖屏,不会走到这里。
        boolean tablet = cfg.smallestScreenWidthDp >= 600;
        boolean sideKeys = landscape && (Pal.eink || tablet);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Pal.surface);
        // 配色切换会重建 Activity；即使窗口 inset 尚未派发，也要保留基础间距。
        root.setPadding(dp(16), dp(8), dp(16), dp(16));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets x = in.getInsets(WindowInsets.Type.systemBars());
                l = x.left; t = x.top; r = x.right; b = x.bottom;
            } else {
                l = in.getSystemWindowInsetLeft(); t = in.getSystemWindowInsetTop();
                r = in.getSystemWindowInsetRight(); b = in.getSystemWindowInsetBottom();
            }
            v.setPadding(dp(16) + l, dp(8) + t, dp(16) + r, dp(16) + b);
            return Build.VERSION.SDK_INT >= 30 ? WindowInsets.CONSUMED : in.consumeSystemWindowInsets();
        });

        // 顶栏:标题 + 右上角新游戏
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(top, new LinearLayout.LayoutParams(-1, dp(48)));
        TextView title = new TextView(this);
        title.setText(R.string.app_name); title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        title.setTextColor(Pal.onSurface);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button ng = btn(getString(R.string.action_new_game), Pal.primary, 0, Pal.onPrimary, 20, 14);
        newGameBtn = ng;
        ng.setOnClickListener(v -> confirmThen(getString(R.string.confirm_new_game_title),
                getString(R.string.confirm_new_game_message), () -> startGame(level)));
        top.addView(ng, new LinearLayout.LayoutParams(dp(88), dp(40)));
        ImageButton more = new ImageButton(this);
        more.setImageResource(R.drawable.ic_more_vert);
        more.setImageTintList(ColorStateList.valueOf(Pal.onSurface));
        more.setBackground(ripple(0, 0, 20, (Pal.onSurface & 0x00FFFFFF) | 0x33000000));
        more.setContentDescription(getString(R.string.menu));
        pressAnim(more);
        more.setOnClickListener(v -> showMenu(v));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(40), dp(40));
        mp.leftMargin = dp(4);
        top.addView(more, mp);

        // 难度分段:四个独立圆角按钮,间距 8dp。竖屏时占满顶部一行;
        // 侧栏布局时移到左列、棋盘上方(见下面的 sideKeys 分支)。
        LinearLayout seg = new LinearLayout(this);
        levelBtns = new Button[names.length];
        for (int i = 0; i < names.length; i++) {
            final int lv = i;
            Button b = btn(names[i], 0, 0, Pal.onSurface, 20, 14);
            gameBtns[gameBtnN++] = b;
            b.setOnClickListener(v -> {
                if (lv == level) return;
                confirmThen(getString(R.string.confirm_level_title),
                        getString(R.string.confirm_level_message, names[lv]), () -> startGame(lv));
            });
            levelBtns[i] = b;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            if (i > 0) lp.leftMargin = dp(8);
            seg.addView(b, lp);
        }
        refreshLevels();

        LinearLayout controls = root;
        if (sideKeys) {
            int panelDp = tablet ? 264 : Math.min(216, Math.max(136, cfg.screenWidthDp / 3));
            LinearLayout play = new LinearLayout(this);
            root.addView(play, new LinearLayout.LayoutParams(-1, 0, 1));

            // 左右各占半屏:棋盘在左半屏居中,数字九宫格与操作键在右半屏居中。
            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            left.setGravity(Gravity.CENTER_HORIZONTAL);
            play.addView(left, new LinearLayout.LayoutParams(0, -1, 1));
            int halfDp = Math.max(240, (cfg.screenWidthDp - 32) / 2); // 减去根容器左右内边距
            // 平板横屏分辨率高,棋盘若按可用高度撑满会比右侧键盘大出一截,两半屏看起来
            // 头重脚轻;这里给它一个边长上限收小,难度分段同步收窄以保持与棋盘左右对齐。
            // 墨水屏屏幕更小、且棋盘本来就受高度限制,不做上限(0 = 不限)。
            int boardCapDp = tablet ? Math.min(halfDp, 480) : 0;
            board.setMaxSize(boardCapDp == 0 ? 0 : dp(boardCapDp));
            int segDp = boardCapDp > 0 ? boardCapDp : Math.min(halfDp, 560);
            LinearLayout.LayoutParams ssp = new LinearLayout.LayoutParams(dp(segDp), dp(40));
            ssp.bottomMargin = dp(12);
            left.addView(seg, ssp);
            left.addView(board, new LinearLayout.LayoutParams(-1, 0, 1));

            controls = new LinearLayout(this);
            controls.setOrientation(LinearLayout.VERTICAL);
            controls.setGravity(Gravity.CENTER_VERTICAL);
            // 侧栏内容约需 300dp(状态行 + 九宫格数字键 + 两行操作键)。窗口高度不够时
            // (例如手机横屏)多余部分会被父容器裁掉、按钮直接消失,所以套一层可滚动容器:
            // 放得下时 fillViewport 让内容仍按原样铺满,放不下时至少能滚动到。
            ScrollView scroller = new ScrollView(this);
            scroller.setFillViewport(true);
            scroller.addView(controls, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            FrameLayout right = new FrameLayout(this);
            play.addView(right, new LinearLayout.LayoutParams(0, -1, 1));
            right.addView(scroller, new FrameLayout.LayoutParams(
                    dp(panelDp), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        } else {
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(40));
            sp.topMargin = dp(12); sp.bottomMargin = dp(16);
            root.addView(seg, sp);
            // 平板竖屏同样限一个边长上限:否则棋盘会按屏宽铺满(800dp 级平板上接近整屏宽),
            // 和下面的数字键、操作键比起来明显过大。手机屏窄,上限不生效。
            board.setMaxSize(tablet ? dp(480) : 0);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, 0, 1);
            bp.gravity = Gravity.CENTER_HORIZONTAL;
            root.addView(board, bp);
        }

        status = new TextView(this);
        status.setGravity(Gravity.CENTER); status.setTextColor(Pal.primary);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        LinearLayout progress = new LinearLayout(this);
        progress.setGravity(Gravity.CENTER);
        controls.addView(progress, new LinearLayout.LayoutParams(-1, dp(sideKeys ? 32 : 36)));
        progress.addView(status, new LinearLayout.LayoutParams(0, -1, 1));
        cancelGenBtn = btn(getString(R.string.action_cancel), 0, Pal.outline, Pal.primary, 18, 13);
        cancelGenBtn.setOnClickListener(v -> cancelGeneration());
        progress.addView(cancelGenBtn, new LinearLayout.LayoutParams(dp(64), dp(30)));

        LinearLayout nums = null;
        for (int i = 1; i <= 9; i++) {
            if (i == 1 || (sideKeys && (i - 1) % 3 == 0)) {
                nums = new LinearLayout(this);
                LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-1, dp(48));
                if (i > 1) row.topMargin = dp(4);
                controls.addView(nums, row);
            }
            final int n = i;
            Button b = btn(String.valueOf(i), Pal.container, 0, Pal.onContainer, 12, 18);
            gameBtns[gameBtnN++] = b;
            b.setOnClickListener(v -> fill(n));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            lp.leftMargin = lp.rightMargin = dp(2);
            nums.addView(b, lp);
        }

        LinearLayout ops = null;
        int[] opLabels = {R.string.action_undo, R.string.action_clear, R.string.action_mark, R.string.action_hint};
        for (int i = 0; i < opLabels.length; i++) {
            if (i == 0 || (sideKeys && i == 2)) {
                ops = new LinearLayout(this);
                LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-1, dp(48));
                row.topMargin = dp(i == 0 ? 12 : 4);
                controls.addView(ops, row);
            }
            final int k = i;
            Button b = btn(getString(opLabels[i]), 0, Pal.outline, Pal.primary, 24, 16);
            gameBtns[gameBtnN++] = b;
            if (i == 2) markBtn = b;
            b.setOnClickListener(v -> {
                if (k == 0) undo(); else if (k == 1) clear();
                else if (k == 2) { noteMode = !noteMode; refreshMark(); saveGame(); } else hint();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            lp.leftMargin = lp.rightMargin = dp(4);
            ops.addView(b, lp);
        }
        refreshMark();
        board.setOnTouchListener((v, event) -> generating);
        setContentView(root);
        root.requestApplyInsets();
        refreshGenerationUi();
    }

    /** 标记模式开启时按钮高亮(填充容器色),关闭时为描边按钮。 */
    private void refreshMark() {
        int tc = noteMode ? Pal.onContainer : Pal.primary;
        markBtn.setBackground(ripple(noteMode ? Pal.container : 0, noteMode ? 0 : Pal.outline, 24,
                (tc & 0x00FFFFFF) | 0x33000000));
        markBtn.setTextColor(tc);
        markBtn.setSelected(noteMode);
    }

    private void refreshLevels() {
        int selectedLevel = generating ? generationLevel : level;
        for (int i = 0; i < levelBtns.length; i++) {
            boolean on = i == selectedLevel;
            int tc = on ? Pal.onContainer : Pal.onSurface;
            levelBtns[i].setBackground(ripple(on ? Pal.container : 0, on ? 0 : Pal.outline, 20,
                    (tc & 0x00FFFFFF) | 0x33000000));
            levelBtns[i].setTextColor(tc);
            if (Pal.eink) levelBtns[i].setSelected(on);
        }
    }

    // ---------- 设置 / 关于(外观由各 flavor 的 Chrome 提供) ----------

    private void showMenu(View anchor) {
        if (Pal.eink) {
            Chrome.menu(this, anchor, new String[]{getString(R.string.about)}, i -> showAbout());
        } else {
            Chrome.menu(this, anchor, new String[]{getString(R.string.settings), getString(R.string.about)},
                    i -> { if (i == 0) showSettings(); else showAbout(); });
        }
    }

    private void showSettings() {
        final int[] mode = {prefs().getInt("mode", 0)};
        final boolean[] dyn = {prefs().getBoolean("dyn", false) && Pal.dynamicSupported()};
        final int[] pal = {prefs().getInt("pal", 0)};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        box.addView(label(getString(R.string.appearance_dark_mode)));
        box.addView(Chrome.choice(this, new String[]{getString(R.string.label_follow_system),
                getString(R.string.label_light), getString(R.string.label_dark)}, mode));

        box.addView(label(getString(R.string.appearance_palette)));
        LinearLayout swRow = new LinearLayout(this);
        swRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView st = new TextView(this);
        st.setText(Pal.dynamicSupported() ? R.string.dynamic_color : R.string.dynamic_color_requires_12);
        st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16); st.setTextColor(Pal.onSurface);
        M3Switch sw = new M3Switch(this);
        sw.setContentDescription(st.getText());
        sw.setEnabled(Pal.dynamicSupported());
        swRow.setAlpha(Pal.dynamicSupported() ? 1f : 0.38f);
        sw.setChecked(dyn[0]);
        swRow.addView(st, new LinearLayout.LayoutParams(0, -2, 1));
        swRow.addView(sw);
        box.addView(swRow, new LinearLayout.LayoutParams(-1, dp(56)));

        final String[] paletteNames = getResources().getStringArray(R.array.palette_names);
        final LinearLayout dots = new LinearLayout(this);
        final View[] dv = new View[Pal.SEEDS.length];
        final Runnable paint = () -> {
            for (int i = 0; i < dv.length; i++) {
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(Pal.SEEDS[i][Pal.night ? 3 : 0]);
                if (i == pal[0]) g.setStroke(dp(3), Pal.onSurface);
                dv[i].setBackground(g);
                dv[i].setAlpha(dyn[0] ? 0.3f : 1f);
            }
        };
        for (int i = 0; i < dv.length; i++) {
            final int k = i;
            View v = new View(this);
            v.setContentDescription(paletteNames[i]);
            v.setOnClickListener(x -> { if (!dyn[0]) { pal[0] = k; paint.run(); } });
            pressAnim(v);
            dv[i] = v;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
            lp.rightMargin = dp(8);
            dots.addView(v, lp);
        }
        sw.setOnCheckedChangeListener((b, on) -> { dyn[0] = on; paint.run(); });
        paint.run();
        box.addView(dots, new LinearLayout.LayoutParams(-2, dp(48)));

        Chrome.dialog(this, getString(R.string.settings), box,
                getString(R.string.action_cancel), getString(R.string.action_ok), () -> {
            SharedPreferences p = prefs();
            boolean changed = p.getInt("mode", 0) != mode[0]
                    || p.getBoolean("dyn", false) != dyn[0] || p.getInt("pal", 0) != pal[0];
            if (!changed) return;
            p.edit().putInt("mode", mode[0]).putBoolean("dyn", dyn[0]).putInt("pal", pal[0]).apply();
            recreate();
        });
    }

    private void showAbout() {
        // 读不到包信息时显示 —,而不是硬编码一个会随版本演进而过时的数字。
        String ver = "—", code = "—";
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            ver = pi.versionName;
            code = String.valueOf(Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode);
        } catch (Exception ignored) { }
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_about_logo);
        logo.setContentDescription(getString(R.string.app_name));
        row.addView(logo, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(R.string.app_name); name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        name.setTextColor(Pal.onSurface);
        TextView v = new TextView(this);
        v.setText(getString(R.string.about_version, ver, code));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        v.setTextColor(Pal.onSurface);
        col.addView(name); col.addView(v);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
        cp.leftMargin = dp(16);
        row.addView(col, cp);
        Chrome.dialog(this, null, row, null, getString(R.string.action_ok), null);
    }

    private TextView label(String t) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        v.setTextColor(Pal.onSurface);
        v.setPadding(0, dp(12), 0, dp(4));
        return v;
    }

    // ---------- 游戏逻辑 ----------

    /** 玩家是否已填过数字(含提示)。 */
    private boolean isDirty() {
        if (!ready || solved) return false;
        for (int i = 0; i < 81; i++) if (cur[i] != given[i] || notes[i] != 0) return true;
        return false;
    }

    private void confirmThen(String title, String msg, Runnable go) {
        if (!isDirty()) { go.run(); return; }
        TextView mv = new TextView(this);
        mv.setText(msg); mv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        mv.setTextColor(Pal.onSurface);
        Chrome.dialog(this, title, mv, getString(R.string.action_cancel), getString(R.string.action_ok), go);
    }

    private void startGame(int lv) {
        if (generationTask != null) generationTask.cancel(true);
        generationLevel = lv;
        myGenerationEpoch = ++generationEpoch;
        final int epoch = myGenerationEpoch;
        final int my = ++gen;
        generating = true;
        refreshLevels();
        refreshGenerationUi();
        generationTask = GENERATOR.submit(() -> {
            final int[][] r;
            try {
                r = new Sudoku().generate(lv);
            } catch (RuntimeException e) {
                runOnUiThread(() -> {
                    if (my != gen || epoch != generationEpoch || isFinishing() || isDestroyed()) return;
                    generationTask = null;
                    generating = false;
                    if (myGenerationEpoch == generationEpoch) generationEpoch++;
                    refreshLevels();
                    showIdleGameStatus(true);
                    refreshGenerationUi();
                });
                return;
            }
            runOnUiThread(() -> {
                if (my != gen || epoch != generationEpoch || isFinishing() || isDestroyed()) return;
                generationTask = null;
                level = lv;
                generating = false;
                if (myGenerationEpoch == generationEpoch) generationEpoch++;
                System.arraycopy(r[0], 0, given, 0, 81);
                System.arraycopy(r[0], 0, cur, 0, 81);
                System.arraycopy(r[1], 0, sol, 0, 81);
                java.util.Arrays.fill(notes, 0);
                noteMode = false; refreshMark();
                board.sel = -1; board.hint = -1; undoN = 0; solved = false; ready = true;
                saveGame();
                status.setText("");
                board.invalidate();
                refreshGenerationUi();
            });
        });
    }

    private void cancelGeneration() {
        if (!generating) return;
        gen++;
        if (myGenerationEpoch == generationEpoch) generationEpoch++;
        if (generationTask != null) generationTask.cancel(true);
        generationTask = null;
        generating = false;
        refreshLevels();
        showIdleGameStatus(false);
        refreshGenerationUi();
    }

    private void showIdleGameStatus(boolean failed) {
        if (ready) status.setText(solved ? getString(R.string.status_solved) : "");
        else status.setText(failed ? R.string.status_generation_failed : R.string.status_no_board);
    }

    private void refreshGenerationUi() {
        if (status == null) return;
        if (generating) status.setText(R.string.status_generating);
        if (cancelGenBtn != null) cancelGenBtn.setVisibility(generating ? View.VISIBLE : View.GONE);
        if (newGameBtn != null) newGameBtn.setEnabled(!generating);
        for (Button b : levelBtns) if (b != null) b.setEnabled(!generating);
        for (int i = 0; i < gameBtnN; i++) gameBtns[i].setEnabled(!generating);
        board.setEnabled(!generating);
    }

    /**
     * 落子。填入正确数字时,同宫(3×3)其他空格里该数字的标记自动消除;填错则一个标记都不动。
     * 清标记与落子合成一组,撤销时整组一起回退。
     */
    private void set(int i, int v) {
        int[] cleared = null;
        int clearedN = 0;
        if (v != 0 && v == sol[i]) {
            int bit = 1 << (v - 1), r0 = i / 27 * 3, c0 = i % 9 / 3 * 3;
            for (int r = r0; r < r0 + 3; r++) {
                for (int c = c0; c < c0 + 3; c++) {
                    int k = r * 9 + c;
                    // 已填格上的残留标记是被遮住的,不必动(清空该格后标记仍会回来)。
                    if (k != i && cur[k] == 0 && (notes[k] & bit) != 0) {
                        if (cleared == null) cleared = new int[9];
                        cleared[clearedN++] = k;
                    }
                }
            }
        }
        for (int t = 0; t < clearedN; t++)
            push(GameState.UNDO_NOTE + cleared[t] * 512 + notes[cleared[t]]);
        for (int t = 0; t < clearedN; t++) notes[cleared[t]] &= ~(1 << (v - 1));
        push(i * 10 + cur[i]);
        if (clearedN > 0) push(GameState.UNDO_GROUP + clearedN + 1);
        cur[i] = v;
        board.hint = -1;
        board.invalidate();
    }

    private void checkSolved() {
        for (int k = 0; k < 81; k++) if (cur[k] != sol[k]) { solved = false; status.setText(""); return; }
        solved = true;
        status.setText(R.string.status_solved);
    }

    private void push(int e) {
        if (undoN == undo.length) { System.arraycopy(undo, 1, undo, 0, undoN - 1); undoN--; }
        undo[undoN++] = e;
    }

    private void setNotes(int i, int mask) {
        push(GameState.UNDO_NOTE + i * 512 + notes[i]);
        notes[i] = mask;
        board.hint = -1;
        board.invalidate();
        saveGame();
    }

    private void fill(int n) {
        int i = board.sel;
        if (!ready || solved || i < 0 || given[i] != 0) return;
        if (noteMode) {
            if (cur[i] != 0) return; // 标记只能加在空格里
            setNotes(i, notes[i] ^ (1 << (n - 1)));
            return;
        }
        if (cur[i] == n) return;
        set(i, n);
        checkSolved();
        saveGame();
    }

    private void clear() {
        int i = board.sel;
        if (!ready || solved || i < 0 || given[i] != 0) return;
        if (cur[i] != 0) { set(i, 0); status.setText(""); saveGame(); }
        else if (notes[i] != 0) setNotes(i, 0);
    }

    /** 撤销一步。若这一步是「落子 + 同宫清标记」的分组,整组一起回退。 */
    private void undo() {
        if (!ready || undoN == 0) return;
        // 分组标记压在该组条目之上,先取出条目数;栈被截断时按剩余条数兜底。
        int top = undo[undoN - 1], steps;
        if (top >= GameState.UNDO_GROUP) { undoN--; steps = Math.min(top - GameState.UNDO_GROUP, undoN); }
        else steps = 1;
        int cell = -1;
        for (int s = 0; s < steps && undoN > 0; s++) {
            int e = undo[--undoN];
            if (e >= GameState.UNDO_GROUP) break; // 防御:叠在一起的标记不可能是本组条目
            if (e >= GameState.UNDO_NOTE) {
                int i = (e - GameState.UNDO_NOTE) / 512;
                notes[i] = (e - GameState.UNDO_NOTE) % 512;
                if (cell < 0) cell = i;
            } else {
                cur[e / 10] = e % 10;
                if (cell < 0) cell = e / 10;
            }
        }
        // 组内最后压入的是落子,所以先弹到的是被填的格,选中它。
        if (cell >= 0) board.sel = cell;
        board.hint = -1;
        solved = false; status.setText("");
        board.invalidate();
        saveGame();
    }

    /** 提示:优先选中的空格,否则随机一个空格;没有空格时纠正一个错误格。 */
    private void hint() {
        if (!ready || solved) return;
        int target = -1;
        int s = board.sel;
        if (s >= 0 && cur[s] == 0) target = s;
        if (target < 0) target = pick(true);
        if (target < 0) target = pick(false);
        if (target < 0) return;
        set(target, sol[target]);
        board.sel = target; board.hint = target;
        board.invalidate();
        checkSolved();
        saveGame();
    }

    private int pick(boolean empty) {
        int[] c = new int[81]; int n = 0;
        for (int i = 0; i < 81; i++) if (empty ? cur[i] == 0 : (given[i] == 0 && cur[i] != sol[i])) c[n++] = i;
        return n == 0 ? -1 : c[rnd.nextInt(n)];
    }
}
