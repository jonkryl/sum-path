package com.jonkryl.sumpath.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeAndHintsTest {
    @Test fun previewsShowOnlyUnvisitedNeighborsAndCompareTheirSums() {
        val values = mapOf(0 to 1, 1 to 2, 4 to 1, 5 to 4, 6 to 3, 9 to 4)
        val puzzle = Puzzle(4, 27L, Difficulty.EASY, List(16) { Cell(values[it] ?: 2, key = it == 9) },
            start = 0, finish = 6, targetSum = 10)
        val session = GameSession(puzzle, listOf(0, 1, 5))

        assertEquals(listOf(
            MovePreview(4, 1, 8, RelativeToTarget.BELOW),
            MovePreview(6, 3, 10, RelativeToTarget.EXACT),
            MovePreview(9, 4, 11, RelativeToTarget.ABOVE)
        ), session.movePreviews())
        assertEquals(listOf(0, 1, 5), session.path)
        assertEquals(MoveResult.FINISHED_INCORRECT, session.attemptMove(6))
        assertTrue(session.movePreviews().isEmpty())
        assertTrue(session.undo())
        assertEquals(setOf(4, 6, 9), session.movePreviews().map { it.cell }.toSet())
    }

    @Test fun incorrectFinishReportsBothReasonsAndRestoresPrefixInOneUndo() {
        val puzzle = PracticePuzzles.levels[1]
        val prefix = listOf(0, 1, 2, 6)
        val session = GameSession(puzzle, prefix)
        assertNull(session.finishDiagnostic)
        assertEquals(MoveResult.FINISHED_INCORRECT, session.attemptMove(10))
        assertEquals(FinishDiagnostic(1, 1), session.finishDiagnostic)

        val restored = requireNotNull(SnapshotCodec.decode(SnapshotCodec.encode(session.snapshot()))).restore()
        assertEquals(FinishDiagnostic(1, 1), restored.finishDiagnostic)
        assertTrue(restored.undo())
        assertNull(restored.finishDiagnostic)
        assertEquals(prefix, restored.path)

        val rightSumButMissingKey = GameSession(puzzle.copy(targetSum = 7), prefix + 10)
        assertEquals(FinishDiagnostic(0, 1), rightSumButMissingKey.finishDiagnostic)

        val detour = GameSession(PracticePuzzles.levels[3], listOf(4, 5, 6, 10, 9, 13, 14))
        assertEquals(FinishDiagnostic(-2, 0), detour.finishDiagnostic)
        assertNull(GameSession(puzzle, listOf(0, 1, 5, 6, 10)).finishDiagnostic)
    }

    @Test fun hintsRespectBothBranchesAndCanIdentifyTheClosestRecoveryPoint() {
        val twoRoutes = PracticePuzzles.levels[4]
        assertEquals(RouteHint(RouteHintStatus.MOVE, 5), PuzzleSolver.nextHint(twoRoutes, listOf(0, 1)))
        assertEquals(RouteHint(RouteHintStatus.MOVE, 8), PuzzleSolver.nextHint(twoRoutes, listOf(0, 4)))
        assertEquals(RouteHint(RouteHintStatus.FINISHED),
            PuzzleSolver.nextHint(twoRoutes, listOf(0, 1, 5, 6, 10, 11, 15)))

        val deadEnd = PracticePuzzles.levels[1]
        assertEquals(RouteHint(RouteHintStatus.BACKTRACK, stepsToUndo = 1),
            PuzzleSolver.nextHint(deadEnd, listOf(0, 1, 2)))
        assertEquals(RouteHint(RouteHintStatus.BACKTRACK, stepsToUndo = 3),
            PuzzleSolver.nextHint(deadEnd, listOf(0, 1, 2, 6, 10)))
        assertEquals(RouteHint(RouteHintStatus.MOVE, 5), PuzzleSolver.nextHint(deadEnd, listOf(0, 1)))
    }

    @Test fun hintUsesOneSearchBudgetAndDistinguishesLimitsFromKnownDeadEnds() {
        val deadEnd = PracticePuzzles.levels[1]
        val path = listOf(0, 1, 2, 6, 10)
        assertEquals(RouteHint(RouteHintStatus.LIMIT_REACHED),
            PuzzleSolver.nextHint(deadEnd, path, budget = SearchBudget(maxNodes = 1)))
        assertEquals(RouteHint(RouteHintStatus.CANCELLED), PuzzleSolver.nextHint(deadEnd, path, cancelled = { true }))

        val impossible = Puzzle(4, 0L, Difficulty.EASY, List(16) { Cell(1) }, 0, 5, 4)
        assertEquals(RouteHint(RouteHintStatus.NO_SOLUTION), PuzzleSolver.nextHint(impossible, listOf(0)))
    }

    @Test fun fixedPracticeFieldsMeetTheLessonConstraintsAndRoundTripTheirRoutes() {
        val levels = PracticePuzzles.levels
        val expected = listOf(
            setOf(listOf(0, 1, 5)),
            setOf(listOf(0, 1, 5, 6, 10)),
            setOf(listOf(12, 8, 9, 5, 1, 2, 3)),
            setOf(listOf(4, 5, 9, 13, 14)),
            setOf(listOf(0, 1, 5, 6, 10, 11, 15), listOf(0, 4, 8, 9, 10, 11, 15))
        )
        assertEquals(5, levels.size)
        assertEquals(5, levels.map { it.id }.toSet().size)
        assertFalse(levels.any { it.id == Tutorial.puzzle.id })
        levels.forEachIndexed { index, puzzle ->
            assertEquals(4, puzzle.size)
            assertEquals(expected[index], allSolutions(puzzle))
            val solution = requireNotNull(PuzzleSolver.solve(puzzle).solution)
            assertTrue(solution in expected[index])
            val partial = GameSession(puzzle, solution.take(2)).snapshot()
            assertEquals(partial, SnapshotCodec.decode(SnapshotCodec.encode(partial)))
        }
        val keysInOrder = expected[2].single().filter { levels[2].cells[it].key }
        assertEquals(listOf(8, 5), keysInOrder)
    }

    /** Independent exhaustive check of every path that stays within the target sum. */
    private fun allSolutions(puzzle: Puzzle): Set<List<Int>> = buildSet {
        fun walk(path: List<Int>, sum: Int) {
            if (sum > puzzle.targetSum) return
            val current = path.last()
            if (current == puzzle.finish) {
                if (sum == puzzle.targetSum && puzzle.cells.indices.all { !puzzle.cells[it].key || it in path }) {
                    add(path)
                }
                return
            }
            for (cell in puzzle.cells.indices) {
                val distance = kotlin.math.abs(current / puzzle.size - cell / puzzle.size) +
                    kotlin.math.abs(current % puzzle.size - cell % puzzle.size)
                if (distance == 1 && cell !in path) walk(path + cell, sum + puzzle.cells[cell].value)
            }
        }
        walk(listOf(puzzle.start), puzzle.cells[puzzle.start].value)
    }
}
