package com.fmyron.sudoku;

import java.io.*;
import java.util.zip.CRC32;

/** Versioned, checksummed snapshot. Parsing never exposes a partial state. */
final class GameState {
    private static final int MAGIC = 0x53444b31;
    static final int UNDO_CAPACITY = 200;
    /**
     * 撤销条目编码:值修改 = 格*10+旧值;标记修改 = UNDO_NOTE + 格*512 + 旧标记位;
     * 分组标记 = UNDO_GROUP + 组内条目数,压在一次操作的最后,表示「下面 n 条同属一步」。
     * 三个区间的取值不重叠(值修改 < 1000,标记修改 < 141472)。
     */
    static final int UNDO_NOTE = 100000, UNDO_GROUP = 200000;
    private static final int VALUE_STRIDE = 10;
    private static final int NOTE_STRIDE = 512;

    // 撤销条目的唯一编码/解码入口。快照校验与 GameSession 都走这里,避免格式漂移。
    static int valueEntry(int cell, int oldValue) { return cell * VALUE_STRIDE + oldValue; }
    static int noteEntry(int cell, int oldMask) { return UNDO_NOTE + cell * NOTE_STRIDE + oldMask; }
    static int groupEntry(int entries) { return UNDO_GROUP + entries; }
    static boolean isNoteEntry(int entry) { return entry >= UNDO_NOTE && entry < UNDO_GROUP; }
    static boolean isGroupEntry(int entry) { return entry >= UNDO_GROUP; }
    static int noteCell(int entry) { return (entry - UNDO_NOTE) / NOTE_STRIDE; }
    static int noteMask(int entry) { return (entry - UNDO_NOTE) % NOTE_STRIDE; }
    static int valueCell(int entry) { return entry / VALUE_STRIDE; }
    static int valueDigit(int entry) { return entry % VALUE_STRIDE; }
    static int groupCount(int entry) { return entry - UNDO_GROUP; }

    /** 编码字节数 = 头部 + 三个 81 格盘面 + 81 个标记位 + 撤销栈 + CRC。 */
    private static final int HEADER_BYTES = 4 /*magic*/ + 1 /*level*/ + 1 /*noteMode*/
            + 1 /*sel*/ + 1 /*hint*/ + 2 /*undoN*/;
    private static final int BOARD_BYTES = 81 * 3 + 81 * 2;
    private static final int CRC_BYTES = 4;
    private static final int MIN_HEX = (HEADER_BYTES + BOARD_BYTES + CRC_BYTES) * 2;
    private static final int MAX_HEX = MIN_HEX + UNDO_CAPACITY * 4 * 2;

    final int[] given = new int[81], cur = new int[81], sol = new int[81], notes = new int[81];
    final int[] undo = new int[UNDO_CAPACITY];
    int undoN, level, sel = -1, hint = -1;
    boolean noteMode;

    String encode() {
        if (!valid()) throw new IllegalArgumentException("Invalid game state");
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeInt(MAGIC); out.writeByte(level); out.writeBoolean(noteMode);
            out.writeByte(sel + 1); out.writeByte(hint + 1); out.writeShort(undoN);
            for (int[] a : new int[][] {given, cur, sol}) for (int v : a) out.writeByte(v);
            for (int v : notes) out.writeShort(v);
            for (int i = 0; i < undoN; i++) out.writeInt(undo[i]);
            out.flush();
            byte[] data = bytes.toByteArray();
            CRC32 crc = new CRC32(); crc.update(data); out.writeInt((int) crc.getValue()); out.flush();
            StringBuilder hex = new StringBuilder(bytes.size() * 2);
            for (byte b : bytes.toByteArray()) {
                hex.append(Character.forDigit((b & 255) >>> 4, 16));
                hex.append(Character.forDigit(b & 15, 16));
            }
            return hex.toString();
        } catch (IOException impossible) { throw new AssertionError(impossible); }
    }

    static GameState decode(String text) {
        if (text == null || text.length() < MIN_HEX || text.length() > MAX_HEX
                || (text.length() & 1) != 0) return null;
        try {
            byte[] data = new byte[text.length() / 2];
            for (int i = 0; i < data.length; i++) {
                int a = Character.digit(text.charAt(i * 2), 16), b = Character.digit(text.charAt(i * 2 + 1), 16);
                if (a < 0 || b < 0) return null;
                data[i] = (byte) ((a << 4) | b);
            }
            CRC32 crc = new CRC32(); crc.update(data, 0, data.length - 4);
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            if (in.readInt() != MAGIC) return null;
            GameState s = new GameState();
            s.level = in.readUnsignedByte(); int mode = in.readUnsignedByte();
            if (mode > 1) return null;
            s.noteMode = mode == 1; s.sel = in.readUnsignedByte() - 1; s.hint = in.readUnsignedByte() - 1;
            s.undoN = in.readUnsignedShort();
            if (s.undoN > s.undo.length) return null;
            for (int[] a : new int[][] {s.given, s.cur, s.sol}) for (int i = 0; i < a.length; i++) a[i] = in.readUnsignedByte();
            for (int i = 0; i < 81; i++) s.notes[i] = in.readUnsignedShort();
            for (int i = 0; i < s.undoN; i++) s.undo[i] = in.readInt();
            if (in.available() != 4 || in.readInt() != (int) crc.getValue() || !s.valid()) return null;
            return s;
        } catch (IOException | RuntimeException bad) { return null; }
    }

    private boolean valid() {
        if (level < 0 || level >= Sudoku.CLUES.length || undoN < 0 || undoN > undo.length
                || sel < -1 || sel >= 81 || hint < -1 || hint >= 81) return false;
        // 注意:只校验 here-and-now 一定成立的约束。cur 允许冲突(玩家填错时会与同行/列/宫
        // 重复),notes 也允许残留在已填格上(填数字只是隐藏标记,清空后仍会恢复),
        // 因此这两项不能作为拒绝条件,否则会把正常对局判为损坏。
        int[] rows = new int[9], cols = new int[9], boxes = new int[9];
        for (int i = 0; i < 81; i++) {
            int v = sol[i];
            if (v < 1 || v > 9 || given[i] < 0 || given[i] > 9 || cur[i] < 0 || cur[i] > 9
                    || notes[i] < 0 || notes[i] > 511 || (given[i] != 0 && (given[i] != v || cur[i] != v))) return false;
            int bit = 1 << (v - 1), row = i / 9, col = i % 9, box = i / 27 * 3 + col / 3;
            if ((rows[row] & bit) != 0 || (cols[col] & bit) != 0 || (boxes[box] & bit) != 0) return false;
            rows[row] |= bit; cols[col] |= bit; boxes[box] |= bit;
        }
        for (int i = 0; i < undoN; i++) {
            int e = undo[i], cell;
            if (isGroupEntry(e)) {
                // 分组标记不指向具体格,只带一个组内条目数;超出容量的分组说明数据已损坏。
                int n = groupCount(e);
                if (n < 1 || n > UNDO_CAPACITY) return false;
                continue;
            }
            if (isNoteEntry(e)) cell = noteCell(e);
            else { if (e < 0) return false; cell = valueCell(e); }
            if (cell < 0 || cell >= given.length || given[cell] != 0) return false;
        }
        return true;
    }
}
