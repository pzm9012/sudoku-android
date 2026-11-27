package com.fmyron.sudoku;

import java.util.Arrays;
import java.util.Random;

/**
 * 纯 Java 的棋局状态与规则,不依赖 Android,可直接在 JVM 单测里驱动。
 *
 * <p>棋盘数组、撤销栈、选中格和标记模式都由本对象持有,Activity 只负责界面、
 * 后台生成与落盘,{@link BoardView} 直接读取这里的数组。撤销条目的编码统一走
 * {@link GameState} 的静态方法,避免「创建端」和「校验端」各写一套格式。</p>
 */
final class GameSession {
    static final int CELLS = 81;

    private final int[] given = new int[CELLS];
    private final int[] cur = new int[CELLS];
    private final int[] sol = new int[CELLS];
    private final int[] notes = new int[CELLS]; // notes[i]:第 d 位为 1 表示标记了数字 d+1
    private final int[] undo = new int[GameState.UNDO_CAPACITY];

    int undoN;
    int level;
    int sel = -1;
    int hint = -1;
    boolean noteMode;
    boolean solved;
    boolean hasBoard;

    private final Random rnd = new Random();

    // 只读访问器:BoardView 与测试不再直接拿到可变数组。
    int givenAt(int cell) { return given[cell]; }
    int valueAt(int cell) { return cur[cell]; }
    int solutionAt(int cell) { return sol[cell]; }
    int noteAt(int cell) { return notes[cell]; }

    /** 换一局:重置盘面、标记、撤销栈和选中格。 */
    void reset(int level, int[] puzzle, int[] solution) {
        System.arraycopy(puzzle, 0, given, 0, CELLS);
        System.arraycopy(puzzle, 0, cur, 0, CELLS);
        System.arraycopy(solution, 0, sol, 0, CELLS);
        Arrays.fill(notes, 0);
        Arrays.fill(undo, 0);
        undoN = 0;
        this.level = level;
        noteMode = false;
        solved = false;
        sel = -1;
        hint = -1;
        hasBoard = true;
    }

    /** 从磁盘快照恢复。调用方保证 state 已通过 GameState.decode 的校验。 */
    void restore(GameState state) {
        System.arraycopy(state.given, 0, given, 0, CELLS);
        System.arraycopy(state.cur, 0, cur, 0, CELLS);
        System.arraycopy(state.sol, 0, sol, 0, CELLS);
        System.arraycopy(state.notes, 0, notes, 0, CELLS);
        System.arraycopy(state.undo, 0, undo, 0, GameState.UNDO_CAPACITY);
        undoN = state.undoN;
        level = state.level;
        noteMode = state.noteMode;
        sel = state.sel;
        hint = state.hint;
        solved = Arrays.equals(cur, sol);
        hasBoard = true;
    }

    /** 当前局面的快照;还没加载棋局时返回 null。 */
    GameState toState() {
        if (!hasBoard) return null;
        GameState state = new GameState();
        System.arraycopy(given, 0, state.given, 0, CELLS);
        System.arraycopy(cur, 0, state.cur, 0, CELLS);
        System.arraycopy(sol, 0, state.sol, 0, CELLS);
        System.arraycopy(notes, 0, state.notes, 0, CELLS);
        System.arraycopy(undo, 0, state.undo, 0, GameState.UNDO_CAPACITY);
        state.undoN = undoN;
        state.level = level;
        state.noteMode = noteMode;
        state.sel = sel;
        state.hint = hint;
        return state;
    }

    boolean isEditable(int cell) {
        return cell >= 0 && cell < CELLS && given[cell] == 0;
    }

    /** 玩家是否已填过数字(含提示)。 */
    boolean isDirty() {
        if (!hasBoard || solved) return false;
        for (int i = 0; i < CELLS; i++) {
            if (cur[i] != given[i] || notes[i] != 0) return true;
        }
        return false;
    }

    /** 落子;返回是否真的改变了局面。 */
    boolean fill(int cell, int value) {
        if (!hasBoard || solved || !isEditable(cell) || value < 1 || value > 9 || cur[cell] == value)
            return false;
        set(cell, value);
        checkSolved();
        return true;
    }

    /** 标记位取反;只能标空格。 */
    boolean toggleNote(int cell, int digit) {
        if (!hasBoard || solved || !isEditable(cell) || cur[cell] != 0 || digit < 1 || digit > 9)
            return false;
        setNotes(cell, notes[cell] ^ (1 << (digit - 1)));
        return true;
    }

    /** 清除:有数字先清数字,否则清标记。 */
    boolean clear(int cell) {
        if (!hasBoard || solved || !isEditable(cell)) return false;
        if (cur[cell] != 0) {
            set(cell, 0);
            return true;
        }
        if (notes[cell] != 0) {
            setNotes(cell, 0);
            return true;
        }
        return false;
    }

    boolean setNoteMode(boolean on) {
        if (noteMode == on) return false;
        noteMode = on;
        return true;
    }

    /** 撤销一步;返回是否有内容被撤销。分组的一步会整组回退。 */
    boolean undo() {
        if (!hasBoard || undoN == 0) return false;
        // 分组标记压在该组条目之上,先取出条目数;栈被截断时按剩余条数兜底。
        int top = undo[undoN - 1], steps;
        if (GameState.isGroupEntry(top)) {
            undoN--;
            steps = Math.min(GameState.groupCount(top), undoN);
            if (steps == 0) return false;
        } else {
            steps = 1;
        }
        int cell = -1;
        for (int s = 0; s < steps && undoN > 0; s++) {
            int e = undo[--undoN];
            if (GameState.isGroupEntry(e)) break; // 防御:组内不可能再出现分组标记
            if (GameState.isNoteEntry(e)) {
                int i = GameState.noteCell(e);
                notes[i] = GameState.noteMask(e);
                if (cell < 0) cell = i;
            } else {
                int i = GameState.valueCell(e);
                cur[i] = GameState.valueDigit(e);
                if (cell < 0) cell = i;
            }
        }
        // 组内最后压入的是落子,所以先弹到的是被填的格,选中它。
        if (cell >= 0) sel = cell;
        hint = -1;
        solved = false;
        return true;
    }

    /** 提示:优先选中的空格,否则随机一个空格;没有空格时纠正一个错误格。 */
    boolean hint() {
        if (!hasBoard || solved) return false;
        int target = -1;
        if (sel >= 0 && cur[sel] == 0) target = sel;
        if (target < 0) target = pick(true);
        if (target < 0) target = pick(false);
        if (target < 0) return false;
        set(target, sol[target]);
        sel = target;
        hint = target;
        checkSolved();
        return true;
    }

    /** 水库采样,避免每次提示都分配一个 81 格候选数组。 */
    private int pick(boolean empty) {
        int chosen = -1, seen = 0;
        for (int i = 0; i < CELLS; i++) {
            if (empty ? cur[i] == 0 : (given[i] == 0 && cur[i] != sol[i])) {
                seen++;
                if (rnd.nextInt(seen) == 0) chosen = i;
            }
        }
        return chosen;
    }

    /**
     * 落子。填入正确数字时,同宫(3×3)其他空格里该数字的标记自动消除;填错则一个标记都不动。
     * 清标记与落子合成一组,撤销时整组一起回退。
     */
    private void set(int cell, int value) {
        int[] cleared = null;
        int clearedN = 0;
        if (value != 0 && value == sol[cell]) {
            int bit = 1 << (value - 1), r0 = cell / 27 * 3, c0 = cell % 9 / 3 * 3;
            for (int r = r0; r < r0 + 3; r++) {
                for (int c = c0; c < c0 + 3; c++) {
                    int k = r * 9 + c;
                    // 已填格上的残留标记是被遮住的,不必动(清空该格后标记仍会回来)。
                    if (k != cell && cur[k] == 0 && (notes[k] & bit) != 0) {
                        if (cleared == null) cleared = new int[9];
                        cleared[clearedN++] = k;
                    }
                }
            }
        }
        for (int t = 0; t < clearedN; t++)
            push(GameState.noteEntry(cleared[t], notes[cleared[t]]));
        for (int t = 0; t < clearedN; t++) notes[cleared[t]] &= ~(1 << (value - 1));
        push(GameState.valueEntry(cell, cur[cell]));
        if (clearedN > 0) push(GameState.groupEntry(clearedN + 1));
        cur[cell] = value;
        hint = -1;
    }

    private void setNotes(int cell, int mask) {
        push(GameState.noteEntry(cell, notes[cell]));
        notes[cell] = mask;
        hint = -1;
    }

    private void checkSolved() {
        solved = Arrays.equals(cur, sol);
    }

    private void push(int entry) {
        if (undoN == undo.length) {
            int drop = 1;
            // 若丢掉栈底条目后紧接着暴露出孤立的分组标记,一并清理,避免撤销到底时触发空撤销。
            while (drop < undoN && GameState.isGroupEntry(undo[drop])) drop++;
            System.arraycopy(undo, drop, undo, 0, undoN - drop);
            undoN -= drop;
        }
        undo[undoN++] = entry;
    }
}
