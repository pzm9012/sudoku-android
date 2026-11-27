package com.fmyron.sudoku;

import static org.junit.Assert.*;

import org.junit.Test;

/** GameSession 的纯 JVM 测试:不依赖 Android,覆盖落子、标记、提示、撤销与存档往返。 */
public class GameSessionTest {
    /** 用固定的合法终盘构造一局:第 0 列是给定数,其余为空。 */
    private static GameSession session() {
        GameSession s = new GameSession();
        int[] puzzle = new int[GameSession.CELLS];
        int[] solution = new int[GameSession.CELLS];
        for (int i = 0; i < GameSession.CELLS; i++) {
            int row = i / 9, col = i % 9;
            solution[i] = (row * 3 + row / 3 + col) % 9 + 1;
            puzzle[i] = col == 0 ? solution[i] : 0;
        }
        s.reset(0, puzzle, solution);
        return s;
    }

    private static int firstEmpty(GameSession s) {
        for (int i = 0; i < GameSession.CELLS; i++) if (s.givenAt(i) == 0) return i;
        return -1;
    }

    private static int differentDigit(int digit) {
        return digit == 9 ? 1 : digit + 1;
    }

    @Test public void correctFillClearsSameBoxNotesAndUndoRestoresGroupAsOneStep() {
        GameSession s = session();
        int cell = 1;                       // (0,1),非给定数
        int digit = s.solutionAt(cell);
        int bit = 1 << (digit - 1);
        int otherDigit = differentDigit(digit);
        int otherBit = 1 << (otherDigit - 1);
        int inBoxA = 2;                     // (0,2)
        int inBoxB = 10;                    // (1,1)
        int otherBox = 3;                   // (0,3),同行不同宫
        int filledInBox = 11;               // (1,2),同宫但已填,标记应被遮住

        assertTrue(s.toggleNote(inBoxA, digit));
        assertTrue(s.toggleNote(inBoxA, otherDigit));
        assertTrue(s.toggleNote(inBoxB, digit));
        assertTrue(s.toggleNote(otherBox, digit));
        assertTrue(s.toggleNote(filledInBox, digit));
        int filledValue = s.solutionAt(filledInBox) == 9 ? 1 : s.solutionAt(filledInBox) + 1;
        assertTrue(s.fill(filledInBox, filledValue));   // 错误值,标记保留但被遮住
        assertTrue(s.toggleNote(cell, digit));          // 落子格自身的残留标记

        int undoBefore = s.undoN;
        assertTrue(s.fill(cell, digit));
        assertEquals(digit, s.valueAt(cell));
        assertEquals("同宫空格里的该数字标记应被清掉", 0, s.noteAt(inBoxA) & bit);
        assertEquals(0, s.noteAt(inBoxB) & bit);
        assertNotEquals("其他数字的标记不受影响", 0, s.noteAt(inBoxA) & otherBit);
        assertEquals("同一行但不同宫不应被清", bit, s.noteAt(otherBox) & bit);
        assertEquals("已填格上的隐藏标记不动", bit, s.noteAt(filledInBox) & bit);
        assertEquals("落子格自身的残留标记保留", bit, s.noteAt(cell) & bit);
        assertEquals("2 条标记 + 1 条落子 + 1 条分组标记", undoBefore + 4, s.undoN);

        assertTrue(s.undo());
        assertEquals("整组撤销", undoBefore, s.undoN);
        assertEquals(0, s.valueAt(cell));
        assertEquals(bit | otherBit, s.noteAt(inBoxA));
        assertEquals(bit, s.noteAt(inBoxB));
        assertEquals(bit, s.noteAt(otherBox));
        assertEquals(cell, s.sel);
        assertFalse(s.solved);
    }

    @Test public void wrongFillLeavesEveryNoteUntouchedAndUndoesAsSingleStep() {
        GameSession s = session();
        int cell = 1, digit = s.solutionAt(cell);
        int wrong = digit == 1 ? 2 : 1;
        int bit = 1 << (digit - 1);
        assertTrue(s.toggleNote(2, digit));
        assertTrue(s.toggleNote(10, digit));
        int undoBefore = s.undoN;

        assertTrue(s.fill(cell, wrong));
        assertEquals(wrong, s.valueAt(cell));
        assertEquals(bit, s.noteAt(2));
        assertEquals(bit, s.noteAt(10));
        assertEquals(undoBefore + 1, s.undoN);

        assertTrue(s.undo());
        assertEquals(undoBefore, s.undoN);
        assertEquals(0, s.valueAt(cell));
        assertEquals(bit, s.noteAt(2));
        assertEquals(bit, s.noteAt(10));
    }

    @Test public void clearKeepsHiddenNotesAndUndoOnlyRestoresTheValue() {
        GameSession s = session();
        int cell = firstEmpty(s);
        assertTrue(s.toggleNote(cell, 1));      // 空格上的标记,填数字后仍隐藏保留
        int notesBefore = s.noteAt(cell);
        assertTrue(s.fill(cell, s.solutionAt(cell)));
        assertEquals("填数字不清空本格标记", notesBefore, s.noteAt(cell));

        assertTrue(s.clear(cell));
        assertEquals(0, s.valueAt(cell));
        assertEquals("清数字不会丢标记", notesBefore, s.noteAt(cell));

        assertTrue(s.undo());
        assertEquals(s.solutionAt(cell), s.valueAt(cell));
        assertEquals(notesBefore, s.noteAt(cell));
    }

    @Test public void noteToggleOnlyWorksOnEmptyCellsAndUndoRestoresOldMask() {
        GameSession s = session();
        int cell = firstEmpty(s);
        assertTrue(s.toggleNote(cell, 4));
        assertEquals(1 << 3, s.noteAt(cell));
        assertTrue(s.toggleNote(cell, 4));
        assertEquals(0, s.noteAt(cell));
        assertTrue(s.undo());
        assertEquals(1 << 3, s.noteAt(cell));
        assertTrue(s.undo());
        assertEquals(0, s.noteAt(cell));

        int given = 0; // 第 0 列是给定数
        assertFalse(s.toggleNote(given, 4));
        assertTrue(s.fill(cell, 2));
        assertFalse("已填格不能加标记", s.toggleNote(cell, 4));
    }

    @Test public void fillRejectsGivenCellsInvalidDigitsAndNoOps() {
        GameSession s = session();
        assertFalse(s.fill(0, s.solutionAt(0)));    // 给定格
        int cell = firstEmpty(s);
        assertFalse(s.fill(cell, 0));
        assertFalse(s.fill(cell, 10));
        assertEquals(0, s.undoN);
        assertTrue(s.fill(cell, 3));
        int after = s.undoN;
        assertFalse("重复填同一个数字不产生撤销条目", s.fill(cell, 3));
        assertEquals(after, s.undoN);
    }

    @Test public void hintFillsSelectedEmptyCellAndUndoRevertsIt() {
        GameSession s = session();
        int cell = 7;
        s.sel = cell;
        assertTrue(s.hint());
        assertEquals(s.solutionAt(cell), s.valueAt(cell));
        assertEquals(cell, s.sel);
        assertEquals(cell, s.hint);
        assertTrue(s.undo());
        assertEquals(0, s.valueAt(cell));
        assertEquals(-1, s.hint);
    }

    @Test public void hintWithoutSelectionFillsOneEmptyCell() {
        GameSession s = session();
        s.sel = -1;
        int undoBefore = s.undoN;
        assertTrue(s.hint());

        int filled = 0, cell = -1;
        for (int i = 0; i < GameSession.CELLS; i++) {
            if (s.givenAt(i) == 0 && s.valueAt(i) != 0) {
                filled++;
                cell = i;
            }
        }
        assertEquals(1, filled);
        assertEquals(s.solutionAt(cell), s.valueAt(cell));
        assertTrue(s.undo());
        assertEquals(undoBefore, s.undoN);
        assertEquals(0, s.valueAt(cell));
    }

    @Test public void hintCorrectsAWrongCellWhenBoardIsFull() {
        GameSession s = session();
        for (int i = 0; i < GameSession.CELLS; i++) {
            if (s.valueAt(i) == 0) {
                int wrong = s.solutionAt(i) == 9 ? 1 : s.solutionAt(i) + 1;
                assertTrue(s.fill(i, wrong));
            }
        }
        int correctBefore = 0;
        for (int i = 0; i < GameSession.CELLS; i++) {
            if (s.valueAt(i) == s.solutionAt(i)) correctBefore++;
        }

        s.sel = -1;
        assertTrue(s.hint());
        int correctAfter = 0;
        for (int i = 0; i < GameSession.CELLS; i++) {
            if (s.valueAt(i) == s.solutionAt(i)) correctAfter++;
        }
        assertEquals("满盘且有空错时,提示应纠正一个错误格", correctBefore + 1, correctAfter);
        assertFalse(s.solved);

        assertTrue(s.undo());
        int correctUndone = 0;
        for (int i = 0; i < GameSession.CELLS; i++) {
            if (s.valueAt(i) == s.solutionAt(i)) correctUndone++;
        }
        assertEquals(correctBefore, correctUndone);
    }

    @Test public void isDirtyTracksValuesAndNotesButNotSolvedBoard() {
        GameSession empty = new GameSession();
        assertFalse("没有棋局时不算有改动", empty.isDirty());

        GameSession s = session();
        assertFalse(s.isDirty());
        int cell = firstEmpty(s);
        assertTrue(s.toggleNote(cell, 2));
        assertTrue(s.isDirty());
        assertTrue(s.undo());
        assertFalse(s.isDirty());
        assertTrue(s.fill(cell, s.solutionAt(cell)));
        assertTrue(s.isDirty());

        GameSession solved = session();
        for (int i = 0; i < GameSession.CELLS; i++) {
            if (solved.valueAt(i) == 0) assertTrue(solved.fill(i, solved.solutionAt(i)));
        }
        assertTrue(solved.solved);
        assertFalse("已解出后开始新游戏不再询问", solved.isDirty());
    }

    @Test public void snapshotRoundTripsAndRestoreRecomputesSolved() {
        GameSession s = session();
        int cell = firstEmpty(s);
        s.sel = cell;
        s.noteMode = true;
        assertTrue(s.toggleNote(2, 3));
        assertTrue(s.fill(cell, s.solutionAt(cell)));

        GameState snapshot = s.toState();
        GameState decoded = GameState.decode(snapshot.encode());
        assertNotNull(decoded);
        assertArrayEquals(snapshot.given, decoded.given);
        assertArrayEquals(snapshot.cur, decoded.cur);
        assertArrayEquals(snapshot.sol, decoded.sol);
        assertArrayEquals(snapshot.notes, decoded.notes);
        assertEquals(s.undoN, decoded.undoN);
        assertEquals(s.sel, decoded.sel);
        assertEquals(s.level, decoded.level);
        assertTrue(decoded.noteMode);

        GameSession restored = new GameSession();
        restored.restore(decoded);
        for (int i = 0; i < GameSession.CELLS; i++) {
            assertEquals(s.valueAt(i), restored.valueAt(i));
            assertEquals(s.noteAt(i), restored.noteAt(i));
        }
        assertEquals(s.sel, restored.sel);
        assertEquals(s.undoN, restored.undoN);
        assertFalse(restored.solved);

        // 填满整盘后再往返,恢复时应直接识别为已完成。
        GameSession done = session();
        for (int i = 0; i < GameSession.CELLS; i++) {
            if (done.valueAt(i) == 0) assertTrue(done.fill(i, done.solutionAt(i)));
        }
        GameState doneState = GameState.decode(done.toState().encode());
        assertNotNull(doneState);
        GameSession restoredDone = new GameSession();
        restoredDone.restore(doneState);
        assertTrue(restoredDone.solved);
    }

    @Test public void groupedUndoSurvivesSnapshotRoundTrip() {
        GameSession s = session();
        int cell = 1, digit = s.solutionAt(cell), bit = 1 << (digit - 1);
        assertTrue(s.toggleNote(2, digit));
        assertTrue(s.toggleNote(10, digit));
        assertTrue(s.fill(cell, digit));
        assertEquals(6, s.undoN); // 2 条标记切换 + 2 条清标记 + 落子 + 分组标记

        GameState state = GameState.decode(s.toState().encode());
        assertNotNull(state);
        GameSession restored = new GameSession();
        restored.restore(state);
        assertEquals(6, restored.undoN);
        assertEquals(digit, restored.valueAt(cell));

        assertTrue(restored.undo());
        assertEquals(2, restored.undoN);
        assertEquals(0, restored.valueAt(cell));
        assertEquals(bit, restored.noteAt(2));
        assertEquals(bit, restored.noteAt(10));

        // 再撤掉两条标记切换,回到空盘。
        assertTrue(restored.undo());
        assertTrue(restored.undo());
        assertEquals(0, restored.undoN);
        assertEquals(0, restored.noteAt(2));
        assertEquals(0, restored.noteAt(10));
    }

    @Test public void trimmedUndoHistoryNeverThrowsAndEndsEmpty() {
        GameSession s = session();
        int cell = firstEmpty(s);
        for (int i = 0; i < GameState.UNDO_CAPACITY + 25; i++) {
            assertTrue(s.toggleNote(cell, i % 9 + 1));
        }
        assertTrue(s.undoN <= GameState.UNDO_CAPACITY);
        assertTrue(s.noteAt(cell) >= 0 && s.noteAt(cell) < 512);
        int guard = 0;
        while (s.undo()) {
            assertTrue("撤销次数明显超出容量,疑似死循环", guard++ < GameState.UNDO_CAPACITY + 100);
        }
        assertEquals(0, s.undoN);
    }

    @Test public void evictedGroupedUndoLeavesNoPhantomNoOpStep() {
        GameSession s = session();
        int cell = 1, digit = s.solutionAt(cell);
        // 在栈底制造一组 3 条的分组撤销(1 条清标记 + 1 条落子 + 1 条分组标记),占据 undo[0..2]。
        assertTrue(s.toggleNote(2, digit));
        assertTrue(s.fill(cell, digit));
        // 压入 199 条单步操作,把组内成员挤出栈底(原本会让孤立的 UNDO_GROUP 停在 undo[0])。
        int otherCell = 3;
        for (int i = 0; i < GameState.UNDO_CAPACITY - 1; i++) {
            assertTrue(s.toggleNote(otherCell, (i % 9) + 1));
        }
        // 每一次返回 true 的 undo 都必须真实改变盘面或标记,不能出现空撤销。
        while (true) {
            int[] prevCur = new int[GameSession.CELLS];
            int[] prevNotes = new int[GameSession.CELLS];
            for (int i = 0; i < GameSession.CELLS; i++) {
                prevCur[i] = s.valueAt(i);
                prevNotes[i] = s.noteAt(i);
            }
            if (!s.undo()) break;
            boolean changed = false;
            for (int i = 0; i < GameSession.CELLS; i++) {
                if (s.valueAt(i) != prevCur[i] || s.noteAt(i) != prevNotes[i]) {
                    changed = true;
                    break;
                }
            }
            assertTrue("undo 返回 true 时必须实际改变局面", changed);
        }
        assertEquals(0, s.undoN);
    }

    @Test public void emptySessionRejectsActions() {
        GameSession s = new GameSession();
        assertFalse(s.fill(0, 1));
        assertFalse(s.toggleNote(0, 1));
        assertFalse(s.clear(0));
        assertFalse(s.undo());
        assertFalse(s.hint());
        assertNull(s.toState());
    }
}
