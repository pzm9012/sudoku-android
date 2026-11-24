package com.fmyron.sudoku;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Build;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

/** Black-box regression suite implemented with the Android platform instrumentation APIs only. */
public final class MainActivityUiTest extends Instrumentation {
    private static final long UI_TIMEOUT_MS = 10_000;
    private SharedPreferences settings;
    private SharedPreferences game;
    private java.util.Map<String, ?> originalGame;
    private int originalMode;
    private int originalPalette;
    private boolean originalDynamic;
    private volatile MainActivity latestActivity;

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override
    public void callActivityOnCreate(Activity activity, Bundle state) {
        super.callActivityOnCreate(activity, state);
        if (activity instanceof MainActivity) latestActivity = (MainActivity) activity;
    }

    @Override
    public void onStart() {
        super.onStart();
        Bundle result = new Bundle();
        int resultCode = Activity.RESULT_OK;
        try {
            settings = getTargetContext().getSharedPreferences("settings", Activity.MODE_PRIVATE);
            originalMode = settings.getInt("mode", 0);
            originalPalette = settings.getInt("pal", 0);
            originalDynamic = settings.getBoolean("dyn", false);
            game = getTargetContext().getSharedPreferences("game", Activity.MODE_PRIVATE);
            originalGame = new java.util.HashMap<>(game.getAll());
            check(game.edit().clear().commit(), "Isolate game storage");
            MainActivity activity = launchActivity();
            testActivityCreatesPlayableBoardAndControls(activity);
            waitForGameReady(activity);
            testBoardSelectionFillUndoNotesAndHint(activity);
            activity = testRestartRestoresProgressAndUndo(activity);
            testCorrectFillClearsSameBoxNotesAsOneUndoStep(activity);
            testNewGameCanBeCancelledWhileGenerating(activity);
            testSettingsSwitchHasAccessibleTouchTargetAndThemeChangeRecreatesActivity(activity);
            result.putString("stream", "\nAll MainActivity UI instrumentation checks passed.\n");
        } catch (Throwable failure) {
            result.putString("stream", "\nMainActivity UI instrumentation failure: " + failure + "\n");
            result.putString("shortMsg", failure.toString());
            resultCode = Activity.RESULT_CANCELED;
        } finally {
            if (latestActivity != null) {
                runOnMainSync(() -> latestActivity.finish());
                waitForIdleSync();
            }
            restoreGame();
            restoreSettings();
        }
        finish(resultCode, result);
    }

    private void restoreGame() {
        if (game == null || originalGame == null) return;
        SharedPreferences.Editor edit = game.edit().clear();
        for (java.util.Map.Entry<String, ?> entry : originalGame.entrySet()) {
            String key = entry.getKey(); Object value = entry.getValue();
            if (value instanceof String) edit.putString(key, (String) value);
            else if (value instanceof Integer) edit.putInt(key, (Integer) value);
            else if (value instanceof Long) edit.putLong(key, (Long) value);
            else if (value instanceof Float) edit.putFloat(key, (Float) value);
            else if (value instanceof Boolean) edit.putBoolean(key, (Boolean) value);
            else if (value instanceof java.util.Set) {
                @SuppressWarnings("unchecked") java.util.Set<String> set = (java.util.Set<String>) value;
                edit.putStringSet(key, set);
            }
        }
        edit.commit();
    }

    /**
     * 用 shell 拉起 Activity,而不是 Instrumentation.startActivitySync。
     *
     * 原因:被测进程在测试里可能处于后台(第一次启动前、以及 finish() 之后重启时),
     * Android 10+ 的后台启动限制会静默丢弃「应用自己拉起 Activity」的请求,
     * 而 startActivitySync 没有超时,于是永久阻塞、测试既不失败也无输出。
     * 国产 ROM(实测 HyperOS / Android 17)对这条限制更严。
     * shell 命令以 shell uid 执行,不受该限制;Activity 仍建在被测进程里,
     * 因此 callActivityOnCreate 照常回调,latestActivity 依然能拿到实例。
     */
    private MainActivity launchActivity() {
        MainActivity previous = latestActivity;
        getUiAutomation().executeShellCommand("am start -f 0x10000000 -n "
                + getTargetContext().getPackageName() + "/" + MainActivity.class.getName());
        long end = SystemClock.uptimeMillis() + UI_TIMEOUT_MS;
        while (SystemClock.uptimeMillis() < end) {
            waitForIdleSync();
            MainActivity observed = latestActivity;
            if (observed != null && observed != previous && !observed.isFinishing()) return observed;
            SystemClock.sleep(100);
        }
        throw new AssertionError("MainActivity did not come to the foreground within "
                + UI_TIMEOUT_MS + " ms");
    }

    private void testActivityCreatesPlayableBoardAndControls(MainActivity activity) {
        check(activity.getWindow().getDecorView().isShown(), "Activity content should be visible");
        check(findText(activity, str(activity, R.string.app_name)) != null, "Title should be visible");
        check(findText(activity, str(activity, R.string.action_new_game)) != null, "New game action should be visible");
        check(findText(activity, str(activity, R.string.action_mark)) != null, "Mark action should be visible");
        check(activity.getResources().getStringArray(R.array.difficulty_names).length == Sudoku.CLUES.length,
                "difficulty_names must match Sudoku.CLUES");
        check(activity.getResources().getStringArray(R.array.palette_names).length == Pal.SEEDS.length,
                "palette_names must match Pal.SEEDS");
        for (int n = 1; n <= 9; n++) check(findText(activity, String.valueOf(n)) != null,
                "Missing number control " + n);
    }

    /** Resolve a UI string from resources so the suite is independent of the device language. */
    private static String str(Activity activity, int id) {
        return activity.getString(id);
    }

    /** Wait for the asynchronous initial puzzle without assuming a fixed generation duration. */
    private void waitForGameReady(MainActivity activity) {
        BoardView board = findBoard(activity.getWindow().getDecorView());
        check(board != null, "Sudoku board should exist");
        long end = SystemClock.uptimeMillis() + 60_000;
        while (SystemClock.uptimeMillis() < end) {
            waitForIdleSync();
            if (countFilled(board) > 0) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Initial puzzle generation did not finish within 60 seconds");
    }

    /** Real screen touch selects an empty cell; visible controls then mutate, undo, note, and hint it. */
    private void testBoardSelectionFillUndoNotesAndHint(MainActivity activity) {
        BoardView board = findBoard(activity.getWindow().getDecorView());
        check(board != null, "Sudoku board should be present");
        int cell = firstEmptyCell(board);
        check(cell >= 0, "Generated puzzle should contain an empty cell");
        int before = board.game.valueAt(cell);
        tapCell(board, cell);
        waitForIdleSync();
        check(board.game.sel == cell, "Touching a board cell should select that cell");

        clickText(activity, "9");
        check(board.game.valueAt(cell) == 9, "Number control should fill the selected empty cell");
        clickText(activity, str(activity, R.string.action_undo));
        check(board.game.valueAt(cell) == before, "Undo should restore the selected cell");

        clickText(activity, str(activity, R.string.action_mark));
        clickText(activity, "1");
        check((board.game.noteAt(cell) & 1) != 0, "Mark mode should add a note to the selected empty cell");
        clickText(activity, str(activity, R.string.action_undo));
        check(board.game.noteAt(cell) == 0, "Undo should remove the just-added note");

        clickText(activity, str(activity, R.string.action_hint));
        check(board.game.valueAt(cell) == board.game.solutionAt(cell) && board.game.valueAt(cell) != 0,
                "Hint should fill the selected empty cell with its solution");
        clickText(activity, str(activity, R.string.action_undo));
        check(board.game.valueAt(cell) == 0, "Undo after hint should leave the board clean for the next test");
    }

    private MainActivity testRestartRestoresProgressAndUndo(MainActivity activity) {
        BoardView board = findBoard(activity.getWindow().getDecorView());
        int cell = firstEmptyCell(board), noteCell = -1;
        for (int i = cell + 1; i < 81; i++) if (board.game.givenAt(i) == 0) { noteCell = i; break; }
        check(noteCell >= 0, "Need two editable cells");
        GameState beforeRestart = board.game.toState();
        int[] given = beforeRestart.given.clone(), sol = beforeRestart.sol.clone();
        // The preceding test leaves mark mode enabled.
        clickText(activity, str(activity, R.string.action_mark));
        tapCell(board, cell); waitForIdleSync(); clickText(activity, "2");
        tapCell(board, noteCell); waitForIdleSync();
        clickText(activity, str(activity, R.string.action_mark)); clickText(activity, "3");
        runOnMainSync(activity::finish); waitForIdleSync();
        MainActivity restored = launchActivity();
        BoardView restoredBoard = findBoard(restored.getWindow().getDecorView());
        GameState afterRestart = restoredBoard.game.toState();
        check(java.util.Arrays.equals(given, afterRestart.given), "Puzzle survives restart");
        check(java.util.Arrays.equals(sol, afterRestart.sol), "Solution survives restart");
        check(restoredBoard.game.valueAt(cell) == 2, "Filled value survives restart");
        check(restoredBoard.game.noteAt(noteCell) == 4, "Notes survive restart");
        clickText(restored, str(restored, R.string.action_undo));
        check(restoredBoard.game.noteAt(noteCell) == 0, "Note undo survives restart");
        clickText(restored, str(restored, R.string.action_undo));
        check(restoredBoard.game.valueAt(cell) == 0, "Value undo survives restart");
        clickText(restored, str(restored, R.string.action_mark));
        return restored;
    }

    /**
     * 真机路径:同宫候选标记在填对数字后消失,一次撤销整组还原;
     * 测试末尾清掉标记,给下一条「新游戏」测试留下干净盘面。
     */
    private void testCorrectFillClearsSameBoxNotesAsOneUndoStep(MainActivity activity) {
        BoardView board = findBoard(activity.getWindow().getDecorView());
        check(board != null, "Sudoku board should be present");
        check(!board.game.isDirty(), "Board should be clean before the auto-clear test");
        check(board.game.undoN == 0, "Undo stack should be empty before the auto-clear test");

        // 找一个空格,且它所在的 3x3 宫内至少还有两个空格,用来放候选标记。
        int target = -1, noteA = -1, noteB = -1;
        for (int i = 0; i < 81 && target < 0; i++) {
            if (board.game.givenAt(i) != 0 || board.game.valueAt(i) != 0) continue;
            int row0 = i / 27 * 3, col0 = i % 9 / 3 * 3;
            int first = -1, second = -1;
            for (int r = row0; r < row0 + 3; r++) {
                for (int c = col0; c < col0 + 3; c++) {
                    int k = r * 9 + c;
                    if (k == i || board.game.givenAt(k) != 0 || board.game.valueAt(k) != 0) continue;
                    if (first < 0) first = k;
                    else if (second < 0) second = k;
                }
            }
            if (first >= 0 && second >= 0) {
                target = i;
                noteA = first;
                noteB = second;
            }
        }
        check(target >= 0, "Need an empty cell with two empty peers in its box");

        int digit = board.game.solutionAt(target);
        int bit = 1 << (digit - 1);
        String digitText = String.valueOf(digit);

        if (!board.game.noteMode) clickText(activity, str(activity, R.string.action_mark));
        check(board.game.noteMode, "Mark mode should be enabled to add notes");
        tapCell(board, noteA); waitForIdleSync();
        clickText(activity, digitText);
        tapCell(board, noteB); waitForIdleSync();
        clickText(activity, digitText);
        if (board.game.noteMode) clickText(activity, str(activity, R.string.action_mark));
        check(!board.game.noteMode, "Mark mode should be disabled before filling a value");
        check((board.game.noteAt(noteA) & bit) != 0, "First same-box note should be set");
        check((board.game.noteAt(noteB) & bit) != 0, "Second same-box note should be set");
        int undoBefore = board.game.undoN;

        tapCell(board, target); waitForIdleSync();
        clickText(activity, digitText);
        check(board.game.valueAt(target) == digit, "Correct fill should set the value");
        check((board.game.noteAt(noteA) & bit) == 0, "Same-box note A should be cleared");
        check((board.game.noteAt(noteB) & bit) == 0, "Same-box note B should be cleared");

        clickText(activity, str(activity, R.string.action_undo));
        check(board.game.undoN == undoBefore, "One undo should revert the whole group");
        check(board.game.valueAt(target) == 0, "Undo should clear the filled value");
        check((board.game.noteAt(noteA) & bit) != 0, "Undo should restore note A");
        check((board.game.noteAt(noteB) & bit) != 0, "Undo should restore note B");

        // 清掉两条标记,避免下一条「新游戏」测试弹出放弃进度确认。
        clickText(activity, str(activity, R.string.action_undo));
        clickText(activity, str(activity, R.string.action_undo));
        check(board.game.noteAt(noteA) == 0, "Note A should be cleaned up");
        check(board.game.noteAt(noteB) == 0, "Note B should be cleaned up");
        check(board.game.undoN == 0, "Undo stack should be empty for the next test");
    }

    /** Start another game after returning the board to a clean state; assert and cancel in one UI turn. */
    private void testNewGameCanBeCancelledWhileGenerating(MainActivity activity) {
        final String newGame = str(activity, R.string.action_new_game);
        final String generating = str(activity, R.string.status_generating);
        final String cancelLabel = str(activity, R.string.action_cancel);
        runOnMainSync(() -> {
            View action = findText(activity, newGame);
            check(action != null && action.isEnabled(), "New game should be enabled after generation");
            action.performClick(); // Board is clean, so no discard confirmation is shown.
            View status = findText(activity, generating);
            check(status instanceof TextView, "Generation status should appear synchronously");
            check(!action.isEnabled(), "New game action should be disabled during generation");
            View cancel = findText(activity, cancelLabel);
            check(cancel != null && cancel.isShown() && cancel.isEnabled(),
                    "Cancel action should be available during generation");
            cancel.performClick();
        });
        waitForIdleSync();
        View action = findText(activity, newGame);
        View cancel = findText(activity, cancelLabel);
        check(action != null && action.isEnabled(), "New game should be enabled after cancellation");
        check(cancel != null && !cancel.isShown(), "Cancel action should disappear after cancellation");
    }

    private void clickText(MainActivity activity, String text) {
        final View[] target = new View[1];
        runOnMainSync(() -> {
            target[0] = findText(activity, text);
            check(target[0] != null && target[0].isEnabled(), "Visible enabled control: " + text);
            target[0].performClick();
        });
        waitForIdleSync();
    }

    private void tapCell(BoardView board, int index) {
        int[] location = new int[2];
        board.getLocationOnScreen(location);
        int x = location[0] + Math.round((index % 9 + 0.5f) * board.getWidth() / 9f);
        int y = location[1] + Math.round((index / 9 + 0.5f) * board.getHeight() / 9f);
        tapScreen(getUiAutomation(), x, y);
    }

    private static int countFilled(BoardView board) {
        int n = 0;
        for (int i = 0; i < 81; i++) if (board.game.givenAt(i) != 0) n++;
        return n;
    }

    private static int firstEmptyCell(BoardView board) {
        for (int i = 0; i < 81; i++) if (board.game.givenAt(i) == 0) return i;
        return -1;
    }

    private static BoardView findBoard(View view) {
        if (view instanceof BoardView) return (BoardView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                BoardView found = findBoard(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Exercise the real settings dialog, the actual switch touch target, and theme-driven Activity recreation. */
    private void testSettingsSwitchHasAccessibleTouchTargetAndThemeChangeRecreatesActivity(MainActivity first) throws Exception {
        if (first.getResources().getBoolean(R.bool.eink_mode)) return; // e-ink intentionally exposes About only.
        UiAutomation automation = getUiAutomation();
        tapAccessibilityText(automation, str(first, R.string.menu));
        AccessibilityNodeInfo settingsItem = waitForNodeText(automation, str(first, R.string.settings), UI_TIMEOUT_MS);
        check(settingsItem != null, "Settings menu item should appear");
        check(settingsItem.performAction(AccessibilityNodeInfo.ACTION_CLICK), "Settings item should be actionable");

        AccessibilityNodeInfo switchNode = waitForNodeClass(automation, "android.widget.Switch", UI_TIMEOUT_MS);
        check(switchNode != null, "Dynamic-color control should expose switch semantics");
        check(switchNode.isClickable(), "Switch should be clickable/accessibility actionable");
        Rect bounds = new Rect();
        switchNode.getBoundsInScreen(bounds);
        float density = first.getResources().getDisplayMetrics().density;
        check(bounds.height() >= Math.round(48f * density), "Switch touch target should be at least 48dp high: " + bounds);
        if (Build.VERSION.SDK_INT >= 31) {
            // 用无障碍 ACTION_CLICK 切换,而不是注入触摸。
            // 实测 HyperOS / Android 17 上 UiAutomation 注入的触摸能作用在 Activity 窗口
            // (棋盘选格那步是过的),但对设置对话框窗口不生效;同一位置用 `adb shell input tap`
            // 真实触摸可以正常切换,说明是注入通道的问题,不是应用缺陷。
            // 触控区尺寸由上一条断言保证,这里验证的是开关语义与可用性。
            boolean wasChecked = switchNode.isChecked();
            check(switchNode.performAction(AccessibilityNodeInfo.ACTION_CLICK), "Switch should toggle via accessibility");
            AccessibilityNodeInfo afterTap = waitForNodeClass(automation, "android.widget.Switch", UI_TIMEOUT_MS);
            check(afterTap != null && afterTap.isChecked() != wasChecked, "Accessibility click should toggle the switch");
        } else {
            check(!switchNode.isEnabled(), "Dynamic-color switch should be disabled below Android 12");
        }

        int oldNight = first.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean wasNight = oldNight == Configuration.UI_MODE_NIGHT_YES;
        String theme = str(first, wasNight ? R.string.label_light : R.string.label_dark);
        AccessibilityNodeInfo themeOption = waitForNodeText(automation, theme, UI_TIMEOUT_MS);
        check(themeOption != null && themeOption.performAction(AccessibilityNodeInfo.ACTION_CLICK),
                "Theme choice should be accessible: " + theme);
        AccessibilityNodeInfo confirm = waitForNodeText(automation, str(first, R.string.action_ok), UI_TIMEOUT_MS);
        check(confirm != null, "Settings confirmation button should appear");

        check(confirm.performAction(AccessibilityNodeInfo.ACTION_CLICK), "Confirm should accept settings");
        MainActivity replacement = waitForReplacement(first);
        check(replacement != null, "Theme change should recreate MainActivity");
        int expected = wasNight ? Configuration.UI_MODE_NIGHT_NO : Configuration.UI_MODE_NIGHT_YES;
        int actual = replacement.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        check(expected == actual, "Recreated activity should apply selected theme");

        ViewGroup content = replacement.findViewById(android.R.id.content);
        check(content != null && content.getChildCount() > 0, "Recreated content layout should exist");
        View root = content.getChildAt(0);
        float newDensity = replacement.getResources().getDisplayMetrics().density;
        check(root.getPaddingLeft() >= Math.round(16f * newDensity), "Root left spacing should retain >=16dp base padding");
        check(root.getPaddingTop() >= Math.round(8f * newDensity), "Root top spacing should retain >=8dp base padding");
    }

    private MainActivity waitForReplacement(MainActivity previous) {
        long end = SystemClock.uptimeMillis() + UI_TIMEOUT_MS;
        while (SystemClock.uptimeMillis() < end) {
            waitForIdleSync();
            MainActivity observed = latestActivity;
            if (observed != null && observed != previous && !observed.isFinishing()) return observed;
            SystemClock.sleep(100);
        }
        return null;
    }

    private static View findText(Activity activity, String text) {
        return findTextIn(activity.getWindow().getDecorView(), text);
    }

    private static View findTextIn(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findTextIn(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static AccessibilityNodeInfo waitForNodeText(UiAutomation automation, String text, long timeout) {
        long end = SystemClock.uptimeMillis() + timeout;
        while (SystemClock.uptimeMillis() < end) {
            AccessibilityNodeInfo root = automation.getRootInActiveWindow();
            AccessibilityNodeInfo result = root == null ? null : findNodeText(root, text);
            if (result != null) return result;
            SystemClock.sleep(100);
        }
        return null;
    }

    private static AccessibilityNodeInfo findNodeText(AccessibilityNodeInfo node, String text) {
        CharSequence label = node.getText();
        CharSequence description = node.getContentDescription();
        if ((label != null && text.contentEquals(label)) || (description != null && text.contentEquals(description))) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                AccessibilityNodeInfo result = findNodeText(child, text);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static AccessibilityNodeInfo waitForNodeClass(UiAutomation automation, String className, long timeout) {
        long end = SystemClock.uptimeMillis() + timeout;
        while (SystemClock.uptimeMillis() < end) {
            AccessibilityNodeInfo root = automation.getRootInActiveWindow();
            AccessibilityNodeInfo result = root == null ? null : findNodeClass(root, className);
            if (result != null) return result;
            SystemClock.sleep(100);
        }
        return null;
    }

    private static AccessibilityNodeInfo findNodeClass(AccessibilityNodeInfo node, String className) {
        if (className.contentEquals(node.getClassName())) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                AccessibilityNodeInfo result = findNodeClass(child, className);
                if (result != null) return result;
            }
        }
        return null;
    }

    private void tapAccessibilityText(UiAutomation automation, String text) {
        AccessibilityNodeInfo node = waitForNodeText(automation, text, UI_TIMEOUT_MS);
        check(node != null, "Accessible UI element should appear: " + text);
        check(node.performAction(AccessibilityNodeInfo.ACTION_CLICK), "Accessibility click should work: " + text);
    }

    private void tapScreen(UiAutomation automation, int x, int y) {
        long down = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        boolean downSent = automation.injectInputEvent(event, true);
        event.recycle();
        check(downSent, "Touch down injection should succeed");
        MotionEvent up = MotionEvent.obtain(down, SystemClock.uptimeMillis() + 40,
                MotionEvent.ACTION_UP, x, y, 0);
        up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        boolean upSent = automation.injectInputEvent(up, true);
        up.recycle();
        check(upSent, "Touch up injection should succeed");
    }

    private void restoreSettings() {
        if (settings != null) settings.edit().putInt("mode", originalMode).putInt("pal", originalPalette)
                .putBoolean("dyn", originalDynamic).commit();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
