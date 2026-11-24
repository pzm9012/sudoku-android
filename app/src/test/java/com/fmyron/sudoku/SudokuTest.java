package com.fmyron.sudoku;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.concurrent.CancellationException;
import org.junit.Test;

public class SudokuTest {
    @Test
    public void generateReturnsCompleteSolutionAndUniquePuzzle() {
        for (int level = 0; level < Sudoku.CLUES.length; level++) {
            Sudoku sudoku = new Sudoku();
            int[][] generated = sudoku.generate(level);
            int[] puzzle = generated[0];
            int[] solution = generated[1];

            assertEquals(81, puzzle.length);
            assertEquals(81, solution.length);
            for (int i = 0; i < 81; i++) {
                assertTrue("solution cell must be between 1 and 9", solution[i] >= 1 && solution[i] <= 9);
                assertTrue("clue must match solution", puzzle[i] == 0 || puzzle[i] == solution[i]);
            }
            for (int unit = 0; unit < 9; unit++) {
                int row = 0, column = 0, box = 0;
                for (int j = 0; j < 9; j++) {
                    row |= 1 << (solution[unit * 9 + j] - 1);
                    column |= 1 << (solution[j * 9 + unit] - 1);
                    int index = (unit / 3 * 3 + j / 3) * 9 + unit % 3 * 3 + j % 3;
                    box |= 1 << (solution[index] - 1);
                }
                assertEquals(0x1ff, row);
                assertEquals(0x1ff, column);
                assertEquals(0x1ff, box);
            }
            assertEquals(1, sudoku.countSolutions(puzzle, 2));
        }
    }

    @Test
    public void countSolutionsRecognizesUniquePuzzle() {
        int[] puzzle = {
                5,3,0,0,7,0,0,0,0,
                6,0,0,1,9,5,0,0,0,
                0,9,8,0,0,0,0,6,0,
                8,0,0,0,6,0,0,0,3,
                4,0,0,8,0,3,0,0,1,
                7,0,0,0,2,0,0,0,6,
                0,6,0,0,0,0,2,8,0,
                0,0,0,4,1,9,0,0,5,
                0,0,0,0,8,0,0,7,9
        };

        assertEquals(1, new Sudoku().countSolutions(puzzle, 2));
    }

    @Test
    public void generateThrowsWhenThreadIsInterrupted() {
        Thread.currentThread().interrupt();
        try {
            new Sudoku().generate(0);
            fail("expected cancellation");
        } catch (CancellationException expected) {
            assertTrue("cancellation should preserve the interrupt flag", Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    public void generateRejectsUnknownDifficultyLevel() {
        Sudoku sudoku = new Sudoku();
        for (int level : new int[]{-1, Sudoku.CLUES.length}) {
            try {
                sudoku.generate(level);
                fail("expected IllegalArgumentException for level " + level);
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().contains(String.valueOf(level)));
            }
        }
    }
}
