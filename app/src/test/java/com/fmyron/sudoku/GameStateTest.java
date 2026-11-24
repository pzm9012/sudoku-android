package com.fmyron.sudoku;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.zip.CRC32;

public class GameStateTest {
    private GameState sample() {
        GameState s = new GameState();
        for (int i = 0; i < 81; i++) {
            int row = i / 9, col = i % 9;
            s.sol[i] = (row * 3 + row / 3 + col) % 9 + 1;
            s.given[i] = col == 0 ? s.sol[i] : 0;
            s.cur[i] = s.given[i];
        }
        s.level = 3; s.cur[1] = 9; s.notes[2] = 257;
        s.undo[0] = 10; s.undo[1] = 100000 + 2 * 512; s.undoN = 2;
        s.sel = 2; s.hint = 1; s.noteMode = true;
        return s;
    }

    @Test public void roundTripRetainsAllFieldsAndUndoOrder() {
        GameState a = sample(), b = GameState.decode(a.encode());
        assertNotNull(b);
        assertArrayEquals(a.given, b.given); assertArrayEquals(a.cur, b.cur);
        assertArrayEquals(a.sol, b.sol); assertArrayEquals(a.notes, b.notes);
        assertArrayEquals(a.undo, b.undo); assertEquals(a.undoN, b.undoN);
        assertEquals(a.level, b.level); assertEquals(a.sel, b.sel); assertEquals(a.hint, b.hint);
        assertTrue(b.noteMode);
    }

    private String replaceByteWithValidCrc(String encoded, int offset, int value) {
        byte[] bytes = new byte[encoded.length() / 2];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) Integer.parseInt(encoded.substring(i * 2, i * 2 + 2), 16);
        bytes[offset] = (byte) value;
        CRC32 crc = new CRC32(); crc.update(bytes, 0, bytes.length - 4);
        long c = crc.getValue();
        for (int i = 0; i < 4; i++) bytes[bytes.length - 4 + i] = (byte) (c >>> (24 - 8 * i));
        StringBuilder result = new StringBuilder();
        for (byte b : bytes) result.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return result.toString();
    }

    @Test public void rejectsTruncatedCorruptAndUnsupportedSnapshots() {
        String text = sample().encode();
        assertNull(GameState.decode(null)); assertNull(GameState.decode("bad"));
        assertNull(GameState.decode(text.substring(0, text.length() - 2)));
        assertNull(GameState.decode(text.substring(0, 20) + "ff" + text.substring(22)));
        assertNull(GameState.decode(replaceByteWithValidCrc(text, 0, 0)));
        assertNull(GameState.decode(replaceByteWithValidCrc(text, 4, 4)));
        assertNull(GameState.decode(replaceByteWithValidCrc(text, 8, 255)));
        assertNull(GameState.decode(replaceByteWithValidCrc(text, 10, 10)));
        // Break the completed solution while retaining a valid checksum.
        assertNull(GameState.decode(replaceByteWithValidCrc(text, 10 + 162, 0)));
    }

    @Test public void rejectsInvalidUndoAndClues() {
        GameState s = sample(); s.undo[0] = 810;
        try { s.encode(); fail("invalid undo accepted"); } catch (IllegalArgumentException expected) { }
        s = sample(); s.cur[0] = 0;
        try { s.encode(); fail("changed clue accepted"); } catch (IllegalArgumentException expected) { }
    }

    /**
     * 玩家填错时同一单元出现重复数字是正常对局,残留在已填格上的标记同样是正常状态
     * (填数字只是遮住标记,清空后标记会回来)。快照校验不能把这两种局面判为损坏。
     */
    @Test public void acceptsLegalPlayStateWithConflictsAndLeftoverNotes() {
        GameState s = sample();
        // cur[1]、cur[2] 在 sample() 里都是空格(非给定数),填成同一个 9 即同行冲突。
        s.cur[1] = 9;
        s.cur[2] = 9;
        s.notes[1] = 4;                     // 已填格上仍保留标记
        assertNotNull("conflicting play state must round-trip", GameState.decode(s.encode()));
    }

    /**
     * 「落子 + 同宫清标记」合成的一组撤销条目要能通过快照校验:分组标记带的是组内条目数,
     * 本身不指向任何格;条目数超出撤销容量说明数据损坏。
     */
    @Test public void acceptsGroupedUndoMarker() {
        GameState s = sample();
        s.undo[0] = GameState.UNDO_NOTE + 512 + 1;   // 空格 1 的旧标记
        s.undo[1] = 10;                              // 空格 1 的旧值
        s.undo[2] = GameState.UNDO_GROUP + 2;        // 上面两条同属一步
        s.undoN = 3;
        assertNotNull(GameState.decode(s.encode()));

        s.undo[2] = GameState.UNDO_GROUP + GameState.UNDO_CAPACITY + 1;
        try { s.encode(); fail("oversized undo group accepted"); } catch (IllegalArgumentException expected) { }
    }

    @Test public void encodedLengthStaysWithinAcceptedBounds() {
        GameState empty = sample();
        empty.undoN = 0;
        assertEquals("smallest legal snapshot", 838, empty.encode().length());

        GameState full = sample();
        for (int i = 0; i < full.undo.length; i++) full.undo[i] = 100000 + 512; // 指向空格 1
        full.undoN = full.undo.length;
        assertEquals("largest legal snapshot", 2438, full.encode().length());
        assertNotNull(GameState.decode(full.encode()));
    }

    /** 撤销条目是存档格式的一部分,锁定编码值,改 stride 时必须同时升 MAGIC 并迁移。 */
    @Test public void undoEntryEncodingIsStable() {
        int value = GameState.valueEntry(40, 7);
        assertEquals(407, value);
        assertEquals(40, GameState.valueCell(value));
        assertEquals(7, GameState.valueDigit(value));
        assertFalse(GameState.isNoteEntry(value));
        assertFalse(GameState.isGroupEntry(value));

        int note = GameState.noteEntry(40, 7);
        assertEquals(GameState.UNDO_NOTE + 40 * 512 + 7, note);
        assertTrue(GameState.isNoteEntry(note));
        assertFalse(GameState.isGroupEntry(note));
        assertEquals(40, GameState.noteCell(note));
        assertEquals(7, GameState.noteMask(note));

        int group = GameState.groupEntry(7);
        assertEquals(GameState.UNDO_GROUP + 7, group);
        assertTrue(GameState.isGroupEntry(group));
        assertEquals(7, GameState.groupCount(group));
    }
}
