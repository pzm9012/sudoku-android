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
import android.text.TextUtils;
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

import java.util.ArrayList;
import java.util.List;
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
    private final GameSession game = new GameSession();
    final Pal pal = new Pal();
    private Runnable activePopupDismiss;
    private int generationLevel = 0, gen = 0;
    private boolean generating = false;
    /** 已有改动只经 apply() 落盘待写,由 flushGame() 在离开前台时同步提交。 */
    private boolean savePending = false;
    private String[] names;
    private BoardView board;
    private Button markBtn, cancelGenBtn, newGameBtn;
    private Button[] levelBtns;
    private final List<Button> gameBtns = new ArrayList<>(); // 难度 + 数字 + 操作键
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
        if (pal.eink) {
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
    private void pressAnim(View v) {
        if (pal.eink) return;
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

    /** 登记当前弹窗并在 onDestroy 时统一收尾；若已有上一个弹窗则会先将其关闭，避免窗口泄漏或叠加。 */
    void trackPopup(Runnable dismiss) {
        dismissActivePopup();
        activePopupDismiss = dismiss;
    }

    void untrackPopup(Runnable dismiss) {
        if (activePopupDismiss == dismiss) activePopupDismiss = null;
    }

    private void dismissActivePopup() {
        Runnable dismiss = activePopupDismiss;
        activePopupDismiss = null;
        if (dismiss != null) dismiss.run();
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

    /**
     * 难度名来自可翻译资源,条目数必须与 {@link Sudoku#CLUES} 一致。多一项时按钮数量
     * 会超出预期,少一项时高难度不可选;这里统一截断/补齐,记录错误而不是崩溃。
     */
    private String[] loadDifficultyNames() {
        String[] raw = getResources().getStringArray(R.array.difficulty_names);
        if (raw.length == Sudoku.CLUES.length) return raw;
        Log.e("Sudoku", "difficulty_names has " + raw.length + " items; expected " + Sudoku.CLUES.length);
        String[] fixed = new String[Sudoku.CLUES.length];
        for (int i = 0; i < fixed.length; i++) fixed[i] = i < raw.length ? raw[i] : String.valueOf(i + 1);
        return fixed;
    }

    private GameState loadGame() {
        try { return GameState.decode(getSharedPreferences("game", MODE_PRIVATE).getString("snapshot", null)); }
        catch (RuntimeException corrupt) { return null; }
    }

    /** 当前局面的编码快照;未就绪或数据不合法时返回 null。 */
    private String snapshot() {
        GameState state = game.toState();
        if (state == null) return null;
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
        names = loadDifficultyNames();
        pal.init(this,
                (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                        == Configuration.UI_MODE_NIGHT_YES,
                prefs().getBoolean("dyn", false), prefs().getInt("pal", 0));
        // 清单里统一锁竖屏,让手机一启动就是竖屏、不出现旋转闪烁;平板(最小宽度
        // >= 600dp)在这里解除锁定,允许横屏走侧栏布局。墨水屏清单已是 unspecified,
        // 这里一并显式解除。用 UNSPECIFIED 而不是锁某个方向,因此不会妨碍平板旋转。
        if (pal.eink || getResources().getConfiguration().smallestScreenWidthDp >= 600)
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        GameState saved = loadGame();
        boolean restored = saved != null;
        boolean resumeGeneration = s != null && s.getBoolean("generating", false)
                && s.getInt("generationEpoch", 0) != 0
                && s.getInt("generationEpoch", 0) == generationEpoch;
        generationLevel = s != null ? s.getInt("generationLevel", 0) : 0;
        if (generationLevel < 0 || generationLevel >= names.length) resumeGeneration = false;
        if (restored) game.restore(saved);
        board = new BoardView(this, game, pal);
        buildUi();
        // 必须在 setContentView 之后获取,否则 DecorView 为空
        applySystemBars();
        if (resumeGeneration) {
            startGame(generationLevel);
        } else if (!restored) {
            // 进程死亡会清空静态 generationEpoch,resumeGeneration 变 false;此时没有棋盘,
            // 但仍应沿用 Bundle 里用户最后选择的难度,而不是固定回到 0(简单)。
            startGame(generationLevel >= 0 && generationLevel < names.length ? generationLevel : 0);
        } else if (game.solved) {
            status.setText(R.string.status_solved);
        }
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
        dismissActivePopup();
        gen++;
        if (generationTask != null) generationTask.cancel(true);
        generationTask = null;
        super.onDestroy();
    }

    /** 状态栏/导航栏底色与图标明暗。30+ 用 WindowInsetsController,低版本用 systemUiVisibility。 */
    @SuppressWarnings("deprecation")
    private void applySystemBars() {
        getWindow().setStatusBarColor(pal.eink && Build.VERSION.SDK_INT < 23 ? Color.BLACK : pal.surface);
        getWindow().setNavigationBarColor(pal.eink && Build.VERSION.SDK_INT < 26 ? Color.BLACK : pal.surface);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController wic = getWindow().getInsetsController();
            if (wic != null) wic.setSystemBarsAppearance(
                    pal.night ? 0 : (WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS),
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        } else if (Build.VERSION.SDK_INT >= 23) {
            View dv = getWindow().getDecorView();
            int f = dv.getSystemUiVisibility();
            int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
            dv.setSystemUiVisibility(pal.night ? (f & ~light) : (f | light));
        }
    }

    // ---------- 界面 ----------

    private void buildUi() {
        Configuration cfg = getResources().getConfiguration();
        boolean landscape = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE;
        // 平板(最小宽度 >= 600dp)与墨水屏横屏时把键盘和操作键放到棋盘右侧;
        // 手机因为仍锁竖屏,不会走到这里。
        boolean tablet = cfg.smallestScreenWidthDp >= 600;
        boolean sideKeys = landscape && (pal.eink || tablet);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(pal.surface);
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
        title.setTextColor(pal.onSurface);
        title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button ng = btn(getString(R.string.action_new_game), pal.primary, 0, pal.onPrimary, 20, 14);
        ng.setPadding(dp(16), 0, dp(16), 0);
        ng.setMinWidth(dp(88)); ng.setMinimumWidth(dp(88));
        ng.setSingleLine(true);
        newGameBtn = ng;
        ng.setOnClickListener(v -> confirmThen(getString(R.string.confirm_new_game_title),
                getString(R.string.confirm_new_game_message), () -> startGame(game.level)));
        top.addView(ng, new LinearLayout.LayoutParams(-2, dp(40)));
        ImageButton more = new ImageButton(this);
        more.setImageResource(R.drawable.ic_more_vert);
        more.setImageTintList(ColorStateList.valueOf(pal.onSurface));
        more.setBackground(ripple(0, 0, 20, (pal.onSurface & 0x00FFFFFF) | 0x33000000));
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
            Button b = btn(names[i], 0, 0, pal.onSurface, 20, 14);
            gameBtns.add(b);
            b.setOnClickListener(v -> {
                if (lv == game.level) return;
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
        status.setGravity(Gravity.CENTER); status.setTextColor(pal.primary);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        LinearLayout progress = new LinearLayout(this);
        progress.setGravity(Gravity.CENTER);
        controls.addView(progress, new LinearLayout.LayoutParams(-1, dp(sideKeys ? 32 : 36)));
        progress.addView(status, new LinearLayout.LayoutParams(0, -1, 1));
        cancelGenBtn = btn(getString(R.string.action_cancel), 0, pal.outline, pal.primary, 18, 13);
        cancelGenBtn.setPadding(dp(12), 0, dp(12), 0);
        cancelGenBtn.setMinWidth(dp(64)); cancelGenBtn.setMinimumWidth(dp(64));
        cancelGenBtn.setSingleLine(true);
        cancelGenBtn.setOnClickListener(v -> cancelGeneration());
        progress.addView(cancelGenBtn, new LinearLayout.LayoutParams(-2, dp(30)));

        LinearLayout nums = null;
        for (int i = 1; i <= 9; i++) {
            if (i == 1 || (sideKeys && (i - 1) % 3 == 0)) {
                nums = new LinearLayout(this);
                LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-1, dp(48));
                if (i > 1) row.topMargin = dp(4);
                controls.addView(nums, row);
            }
            final int n = i;
            Button b = btn(String.valueOf(i), pal.container, 0, pal.onContainer, 12, 18);
            gameBtns.add(b);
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
            Button b = btn(getString(opLabels[i]), 0, pal.outline, pal.primary, 24, 16);
            gameBtns.add(b);
            if (i == 2) markBtn = b;
            b.setOnClickListener(v -> {
                if (k == 0) undo(); else if (k == 1) clear();
                else if (k == 2) { game.setNoteMode(!game.noteMode); refreshMark(); saveGame(); } else hint();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            lp.leftMargin = lp.rightMargin = dp(4);
            ops.addView(b, lp);
        }
        refreshMark();
        setContentView(root);
        root.requestApplyInsets();
        refreshGenerationUi();
    }

    /** 标记模式开启时按钮高亮(填充容器色),关闭时为描边按钮。 */
    private void refreshMark() {
        int tc = game.noteMode ? pal.onContainer : pal.primary;
        markBtn.setBackground(ripple(game.noteMode ? pal.container : 0, game.noteMode ? 0 : pal.outline, 24,
                (tc & 0x00FFFFFF) | 0x33000000));
        markBtn.setTextColor(tc);
        markBtn.setSelected(game.noteMode);
    }

    private void refreshLevels() {
        int selectedLevel = generating ? generationLevel : game.level;
        for (int i = 0; i < levelBtns.length; i++) {
            boolean on = i == selectedLevel;
            int tc = on ? pal.onContainer : pal.onSurface;
            levelBtns[i].setBackground(ripple(on ? pal.container : 0, on ? 0 : pal.outline, 20,
                    (tc & 0x00FFFFFF) | 0x33000000));
            levelBtns[i].setTextColor(tc);
            if (pal.eink) levelBtns[i].setSelected(on);
        }
    }

    // ---------- 设置 / 关于(外观由各 flavor 的 Chrome 提供) ----------

    private void showMenu(View anchor) {
        if (pal.eink) {
            Chrome.menu(this, anchor, new String[]{getString(R.string.about)}, i -> showAbout());
        } else {
            Chrome.menu(this, anchor, new String[]{getString(R.string.settings), getString(R.string.about)},
                    i -> { if (i == 0) showSettings(); else showAbout(); });
        }
    }

    private void showSettings() {
        final int[] mode = {prefs().getInt("mode", 0)};
        final boolean[] dyn = {prefs().getBoolean("dyn", false) && Pal.dynamicSupported()};
        // 色板名与 Pal.SEEDS 一一对应;翻译条目数不一致时只显示双方都有的部分,
        // 避免 paletteNames[i] 数组越界(旧实现按 Pal.SEEDS.length 遍历)。
        final String[] paletteNames = getResources().getStringArray(R.array.palette_names);
        if (paletteNames.length != Pal.SEEDS.length) {
            Log.e("Sudoku", "palette_names has " + paletteNames.length
                    + " items; expected " + Pal.SEEDS.length);
        }
        final int dotCount = Math.min(Pal.SEEDS.length, paletteNames.length);
        final int[] palIdx = {prefs().getInt("pal", 0)};
        if (dotCount == 0) palIdx[0] = 0;
        else if (palIdx[0] >= dotCount) palIdx[0] = dotCount - 1;
        if (palIdx[0] < 0) palIdx[0] = 0;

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
        st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16); st.setTextColor(pal.onSurface);
        M3Switch sw = new M3Switch(this, pal);
        sw.setContentDescription(st.getText());
        sw.setEnabled(Pal.dynamicSupported());
        swRow.setAlpha(Pal.dynamicSupported() ? 1f : 0.38f);
        sw.setChecked(dyn[0]);
        swRow.addView(st, new LinearLayout.LayoutParams(0, -2, 1));
        swRow.addView(sw);
        box.addView(swRow, new LinearLayout.LayoutParams(-1, dp(56)));

        final LinearLayout dots = new LinearLayout(this);
        final View[] dv = new View[dotCount];
        final Runnable paint = () -> {
            for (int i = 0; i < dv.length; i++) {
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(Pal.SEEDS[i][pal.night ? 3 : 0]);
                if (i == palIdx[0]) g.setStroke(dp(3), pal.onSurface);
                dv[i].setBackground(g);
                dv[i].setAlpha(dyn[0] ? 0.3f : 1f);
            }
        };
        for (int i = 0; i < dv.length; i++) {
            final int k = i;
            View v = new View(this);
            v.setContentDescription(paletteNames[i]);
            v.setOnClickListener(x -> { if (!dyn[0]) { palIdx[0] = k; paint.run(); } });
            pressAnim(v);
            dv[i] = v;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
            lp.rightMargin = dp(8);
            dots.addView(v, lp);
        }
        sw.setOnCheckedChangeListener((b, on) -> { dyn[0] = on; paint.run(); });
        paint.run();
        if (dotCount > 0) box.addView(dots, new LinearLayout.LayoutParams(-2, dp(48)));

        Chrome.dialog(this, getString(R.string.settings), box,
                getString(R.string.action_cancel), getString(R.string.action_ok), () -> {
            SharedPreferences p = prefs();
            boolean changed = p.getInt("mode", 0) != mode[0]
                    || p.getBoolean("dyn", false) != dyn[0] || p.getInt("pal", 0) != palIdx[0];
            if (!changed) return;
            p.edit().putInt("mode", mode[0]).putBoolean("dyn", dyn[0]).putInt("pal", palIdx[0]).apply();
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
        name.setTextColor(pal.onSurface);
        TextView v = new TextView(this);
        v.setText(getString(R.string.about_version, ver, code));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        v.setTextColor(pal.onSurface);
        col.addView(name); col.addView(v);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
        cp.leftMargin = dp(16);
        row.addView(col, cp);
        Chrome.dialog(this, null, row, null, getString(R.string.action_ok), null);
    }

    private TextView label(String t) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        v.setTextColor(pal.onSurface);
        v.setPadding(0, dp(12), 0, dp(4));
        return v;
    }

    // ---------- 游戏逻辑 ----------

    private void confirmThen(String title, String msg, Runnable go) {
        if (!game.isDirty()) { go.run(); return; }
        TextView mv = new TextView(this);
        mv.setText(msg); mv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        mv.setTextColor(pal.onSurface);
        Chrome.dialog(this, title, mv, getString(R.string.action_cancel), getString(R.string.action_ok), go);
    }

    private void startGame(int lv) {
        if (lv < 0 || lv >= Sudoku.CLUES.length) {
            Log.e("Sudoku", "Ignoring invalid difficulty level " + lv);
            return;
        }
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
                generating = false;
                if (myGenerationEpoch == generationEpoch) generationEpoch++;
                game.reset(lv, r[0], r[1]);
                refreshMark();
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
        if (game.hasBoard) status.setText(game.solved ? getString(R.string.status_solved) : "");
        else status.setText(failed ? R.string.status_generation_failed : R.string.status_no_board);
    }

    private void refreshGenerationUi() {
        if (status == null) return;
        if (generating) status.setText(R.string.status_generating);
        if (cancelGenBtn != null) cancelGenBtn.setVisibility(generating ? View.VISIBLE : View.GONE);
        if (newGameBtn != null) newGameBtn.setEnabled(!generating);
        for (Button b : gameBtns) b.setEnabled(!generating);
        board.setEnabled(!generating);
    }

    private void fill(int n) {
        if (game.noteMode) {
            if (!game.toggleNote(game.sel, n)) return;
        } else {
            if (!game.fill(game.sel, n)) return;
            updateSolvedStatus();
        }
        board.invalidate();
        saveGame();
    }

    private void clear() {
        if (!game.clear(game.sel)) return;
        status.setText("");
        board.invalidate();
        saveGame();
    }

    /** 撤销一步。若这一步是「落子 + 同宫清标记」的分组,整组一起回退。 */
    private void undo() {
        if (!game.undo()) return;
        status.setText("");
        board.invalidate();
        saveGame();
    }

    private void hint() {
        if (!game.hint()) return;
        updateSolvedStatus();
        board.invalidate();
        saveGame();
    }

    private void updateSolvedStatus() {
        if (game.solved) status.setText(R.string.status_solved);
        else status.setText("");
    }
}
