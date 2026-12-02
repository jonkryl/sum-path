package com.jonkryl.sumpath.core

/** Fixed lesson order and puzzle identities are used by the offline progress store. */
object PracticePuzzles {
    val levels: List<Puzzle> = listOf(
        // Both opening sums are below the target, but only one branch reaches it.
        level(1, start = 0, finish = 5, target = 7, keys = emptySet(), values = listOf(
            1, 2, 6, 5,
            4, 4, 5, 3,
            6, 6, 5, 4,
            5, 5, 6, 5
        )),
        // Turning right twice looks cheap and can be undone to get back to the key.
        level(2, start = 0, finish = 10, target = 8, keys = setOf(5), values = listOf(
            1, 2, 1, 5,
            4, 2, 1, 5,
            7, 5, 2, 6,
            6, 6, 6, 5
        )),
        // The lower key must be collected before the upper key to hit the target.
        level(3, start = 12, finish = 3, target = 13, keys = setOf(8, 5), values = listOf(
            7, 2, 1, 2,
            6, 3, 5, 4,
            1, 2, 7, 5,
            2, 6, 4, 4
        )),
        // A detour collects the key and reaches the finish, but takes the sum over the target.
        level(4, start = 4, finish = 14, target = 9, keys = setOf(9), values = listOf(
            5, 4, 5, 6,
            1, 2, 1, 4,
            4, 1, 1, 4,
            4, 2, 3, 6
        )),
        // Either opening move has a solution. The two routes share the final segment.
        level(5, start = 0, finish = 15, target = 14, keys = setOf(10), values = listOf(
            1, 2, 6, 7,
            1, 2, 2, 6,
            1, 4, 3, 2,
            6, 6, 7, 2
        ))
    )

    private fun level(number: Int, start: Int, finish: Int, target: Int, keys: Set<Int>, values: List<Int>): Puzzle =
        Puzzle(
            size = 4,
            seed = Long.MIN_VALUE + number,
            difficulty = if (keys.size == 2) Difficulty.MEDIUM else Difficulty.EASY,
            cells = values.mapIndexed { index, value -> Cell(value, index in keys) },
            start = start,
            finish = finish,
            targetSum = target
        )
}
