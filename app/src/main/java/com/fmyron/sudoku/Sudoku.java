package com.fmyron.sudoku;

import java.util.Arrays;
import java.util.Random;

/** 数独生成与求解:位掩码 + MRV 回溯。生成后独立校验唯一解。 */
final class Sudoku {
    static final int[] CLUES = {40, 32, 28, 24}; // 简单/中等/困难/极限
    private static final int ALL = 0x1FF;
    private final int[] g = new int[81];
    private final int[] row = new int[9], col = new int[9], box = new int[9];
    private final Random rnd = new Random();
    private int count, limit;

    private static int box(int i) { return (i / 27) * 3 + (i % 9) / 3; }

    private void put(int i, int v) { int b = 1 << (v - 1); g[i] = v; row[i / 9] |= b; col[i % 9] |= b; box[box(i)] |= b; }
    private void del(int i) { int b = ~(1 << (g[i] - 1)); row[i / 9] &= b; col[i % 9] &= b; box[box(i)] &= b; g[i] = 0; }
    private int cand(int i) { return ALL & ~(row[i / 9] | col[i % 9] | box[box(i)]); }

    private void load(int[] src) {
        Arrays.fill(g, 0); Arrays.fill(row, 0); Arrays.fill(col, 0); Arrays.fill(box, 0);
        for (int i = 0; i < 81; i++) if (src[i] != 0) put(i, src[i]);
    }

    private static void checkCancelled() {
        if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException("Sudoku generation cancelled");
    }

    /** 回溯;random 为真时随机顺序取第一个解,否则数解直到 limit。 */
    private boolean solve(boolean random, int[] firstSolution) {
        checkCancelled();
        int best = -1, bc = 10, bm = 0;
        for (int i = 0; i < 81; i++) if (g[i] == 0) {
            int m = cand(i), c = Integer.bitCount(m);
            if (c < bc) { bc = c; best = i; bm = m; if (c <= 1) break; }
        }
        if (best < 0) {
            if (count == 0 && firstSolution != null) {
                System.arraycopy(g, 0, firstSolution, 0, g.length);
            }
            count++;
            return random || count >= limit;
        }
        if (bc == 0) return false;
        if (random) {
            int[] vs = new int[bc]; int n = 0;
            for (int v = 1; v <= 9; v++) if ((bm & (1 << (v - 1))) != 0) vs[n++] = v;
            for (int k = n - 1; k > 0; k--) { int j = rnd.nextInt(k + 1); int t = vs[k]; vs[k] = vs[j]; vs[j] = t; }
            for (int k = 0; k < n; k++) {
                checkCancelled();
                put(best, vs[k]);
                if (solve(true, null)) { return true; }
                del(best);
            }
        } else {
            for (int candidates = bm; candidates != 0; candidates &= candidates - 1) {
                checkCancelled();
                int bit = candidates & -candidates;
                put(best, Integer.numberOfTrailingZeros(bit) + 1);
                if (solve(false, firstSolution)) { del(best); return true; }
                del(best);
            }
        }
        return false;
    }

    /** 数出题目的解的个数,最多数到 max。 */
    int countSolutions(int[] puzzle, int max) {
        return countSolutions(puzzle, max, null);
    }

    private int countSolutions(int[] puzzle, int max, int[] firstSolution) {
        load(puzzle); count = 0; limit = max;
        solve(false, firstSolution);
        return count;
    }

    /** 在完整解上随机挖空,保证每一步仍是唯一解,直到剩余 target 个提示数或无法再挖。 */
    private int[] dig(int[] sol, int target) {
        load(sol);
        int[] order = new int[81];
        for (int i = 0; i < 81; i++) order[i] = i;
        for (int k = 80; k > 0; k--) { int j = rnd.nextInt(k + 1); int t = order[k]; order[k] = order[j]; order[j] = t; }
        int left = 81;
        for (int idx : order) {
            checkCancelled();
            if (left <= target) break;
            int v = g[idx];
            del(idx);
            count = 0; limit = 2;
            solve(false, null);
            if (count != 1) put(idx, v); else left--;
        }
        return g.clone();
    }

    private static int clues(int[] p) { int n = 0; for (int v : p) if (v != 0) n++; return n; }

    /**
     * 外层最多尝试次数。每轮 = 求一个完整解 + 若干次挖空 + 独立唯一性校验。
     * 实测 140 次生成全部在第一轮成功;设上限只是让极端运气退化成一次可上报的失败
     * (调用方已捕获 RuntimeException),而不是让后台线程无限重试。
     */
    private static final int MAX_ATTEMPTS = 32;

    /** 返回 {题目[81], 答案[81]}。题目经独立校验确认仅有唯一解。 */
    int[][] generate(int level) {
        if (level < 0 || level >= CLUES.length) {
            throw new IllegalArgumentException("Unknown difficulty level: " + level);
        }
        checkCancelled();
        int target = CLUES[level];
        int tries = level == 3 ? 40 : 8;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            checkCancelled();
            load(new int[81]); count = 0;
            solve(true, null);
            int[] sol = g.clone();
            int[] best = null; int bestN = 82;
            for (int t = 0; t < tries; t++) {
                int[] p = dig(sol, target);
                int n = clues(p);
                if (n < bestN) { best = p; bestN = n; }
                if (n <= target) break;
            }
            // 独立校验:用全新的求解过程确认恰好 1 个解,且该解就是 sol。
            // 不通过就整轮重来——绝不返回一个存在多解的题目给玩家。
            int[] firstSolution = new int[g.length];
            if (countSolutions(best, 2, firstSolution) != 1) continue;
            if (!Arrays.equals(firstSolution, sol)) continue;
            return new int[][]{best, sol};
        }
        throw new IllegalStateException(
                "Sudoku generation did not converge after " + MAX_ATTEMPTS + " attempts");
    }
}
