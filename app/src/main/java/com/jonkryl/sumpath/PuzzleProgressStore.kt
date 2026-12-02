package com.jonkryl.sumpath

import android.content.Context
import com.jonkryl.sumpath.core.Difficulty
import com.jonkryl.sumpath.core.GameSession
import com.jonkryl.sumpath.core.PracticePuzzles
import com.jonkryl.sumpath.core.SessionStatus
import com.jonkryl.sumpath.core.SnapshotCodec

/** Small local records. One commit persists route, selection and a win together. */
class PuzzleProgressStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    val selectedMode: String get() = preferences.getString("mode", "learn") ?: "learn"
    val selectedDifficulty: Difficulty get() = runCatching {
        Difficulty.valueOf(preferences.getString("difficulty", Difficulty.EASY.name)!!)
    }.getOrDefault(Difficulty.EASY)
    val solvedCount: Int get() = preferences.getStringSet("solved", emptySet())!!.size
    val tutorialComplete: Boolean get() = preferences.getBoolean("tutorial_complete", false)
    var sumPreviews: Boolean
        get() = preferences.getBoolean("sum_previews", false)
        set(value) { preferences.edit().putBoolean("sum_previews", value).apply() }
    val practiceNumber: Int get() = preferences.getInt("practice_number", 1)
        .coerceIn(1, PracticePuzzles.levels.size)
    val lastAvailablePractice: Int get() {
        val solved = preferences.getStringSet("solved", emptySet()).orEmpty()
        val next = PracticePuzzles.levels.indexOfFirst { it.id !in solved } + 1
        return if (next == 0) PracticePuzzles.levels.size else next
    }
    fun number(difficulty: Difficulty): Int = preferences.getInt("number_${difficulty.name}", 1).coerceAtLeast(1)
    fun saved(mode: String, difficulty: Difficulty, date: String, number: Int = 1): GameSession? {
        if (mode == "daily" && preferences.getString("daily_date", null) != date) return null
        val raw = preferences.getString(snapshotKey(mode, difficulty, number), null) ?: return null
        val session = SnapshotCodec.decode(raw)?.restore() ?: return null
        return session.takeIf { mode != "practice" || it.puzzle == PracticePuzzles.levels.getOrNull(number - 1) }
    }
    fun hasSaved(mode: String, difficulty: Difficulty, date: String, number: Int = 1): Boolean {
        if (mode == "daily" && preferences.getString("daily_date", null) != date) return false
        return preferences.contains(snapshotKey(mode, difficulty, number))
    }
    fun save(mode: String, session: GameSession, number: Int, date: String): Boolean {
        val editor = preferences.edit()
            .putString("mode", mode)
            .putString(snapshotKey(mode, session.puzzle.difficulty, number), SnapshotCodec.encode(session.snapshot()))
        if (mode == "practice") editor.putInt("practice_number", number)
        if (mode == "daily") editor.putString("daily_date", date)
        if (mode == "play") {
            editor.putInt("number_${session.puzzle.difficulty.name}", number)
            editor.putString("difficulty", session.puzzle.difficulty.name)
        }
        if (session.status == SessionStatus.WON) {
            if (mode == "learn") editor.putBoolean("tutorial_complete", true)
            else {
                val solved = preferences.getStringSet("solved", emptySet())!!.toMutableSet()
                solved.add(session.puzzle.id)
                editor.putStringSet("solved", solved)
            }
        }
        queuePuzzleEvents(editor, mode, session.status)
        return editor.commit()
    }

    private fun queuePuzzleEvents(editor: android.content.SharedPreferences.Editor, mode: String, status: SessionStatus) {
        val pending = preferences.getStringSet("puzzle_event_outbox", emptySet()).orEmpty().toMutableSet()
        val originalCount = pending.size
        fun enqueue(event: PuzzleEvent) {
            if (pending.add(event.eventName)) {
                editor.putString(eventVersionKey(event), BuildConfig.VERSION_NAME)
            }
        }
        val firstBoard = !preferences.contains("snapshot_daily") &&
            Difficulty.entries.none { preferences.contains("snapshot_play_${it.name}") } &&
            !preferences.contains("snapshot_practice_1")
        if (mode == "learn") {
            if (!preferences.contains("snapshot_learn") && !tutorialComplete) enqueue(PuzzleEvent.TUTORIAL_STARTED)
            if (status == SessionStatus.WON && !tutorialComplete) enqueue(PuzzleEvent.TUTORIAL_COMPLETED)
        } else {
            if (firstBoard) enqueue(PuzzleEvent.PUZZLE_STARTED)
            if (status == SessionStatus.WON && solvedCount == 0) enqueue(PuzzleEvent.PUZZLE_SOLVED)
        }
        if (pending.size != originalCount) editor.putStringSet("puzzle_event_outbox", pending)
    }

    internal fun pendingPuzzleEvents(): List<PuzzleEvent> {
        val pending = preferences.getStringSet("puzzle_event_outbox", emptySet()).orEmpty()
        return PuzzleEvent.entries.filter { it.eventName in pending }
    }

    internal fun acknowledgePuzzleEvents(events: List<PuzzleEvent>) {
        val pending = preferences.getStringSet("puzzle_event_outbox", emptySet()).orEmpty()
        val editor = preferences.edit().putStringSet("puzzle_event_outbox", pending - events.map(PuzzleEvent::eventName).toSet())
        events.forEach { editor.remove(eventVersionKey(it)) }
        editor.apply()
    }

    internal fun puzzleEventVersion(event: PuzzleEvent): String =
        preferences.getString(eventVersionKey(event), BuildConfig.VERSION_NAME) ?: BuildConfig.VERSION_NAME

    private fun eventVersionKey(event: PuzzleEvent) = "puzzle_event_version:${event.eventName}"

    private fun snapshotKey(mode: String, difficulty: Difficulty, number: Int) = when (mode) {
        "play" -> "snapshot_play_${difficulty.name}"
        "practice" -> "snapshot_practice_$number"
        else -> "snapshot_$mode"
    }
    companion object { const val PREFERENCES = "sum-path-progress" }
}
