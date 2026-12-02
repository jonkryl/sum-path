package com.jonkryl.sumpath

import android.os.SystemClock
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isChecked
import androidx.test.espresso.matcher.ViewMatchers.isNotChecked
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import com.jonkryl.sumpath.core.Cell
import com.jonkryl.sumpath.core.Difficulty
import com.jonkryl.sumpath.core.GameSession
import com.jonkryl.sumpath.core.PracticePuzzles
import com.jonkryl.sumpath.core.Puzzle
import com.jonkryl.sumpath.core.Tutorial
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class BacklogJourneysTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val store get() = PuzzleProgressStore(context)
    private val preferences get() = context.getSharedPreferences(PuzzleProgressStore.PREFERENCES, 0)

    @Before
    fun resetDebugFixtures() {
        assertTrue(BuildConfig.DEBUG)
        assertEquals("com.jonkryl.sumpath", context.packageName)
        assertTrue(preferences.edit().clear().commit())
        assertTrue(context.getSharedPreferences("ad_privacy", 0).edit().clear()
            .putBoolean("personalized", false).commit())
    }

    @Test
    fun freshTutorialAndStarterPuzzleQueueFourEventsAndKeepProgressOnRecreation() {
        val expected = listOf("tutorial_started", "tutorial_completed", "first_puzzle_started", "first_puzzle_solved")
        val observed = mutableListOf<List<String>>()
        fun verifyCount(count: Int) {
            val saved = store
            val events = saved.pendingPuzzleEvents()
            val names = events.map { it.eventName }
            assertEquals(expected.take(count), names)
            events.forEach { assertEquals(BuildConfig.VERSION_NAME, saved.puzzleEventVersion(it)) }
            observed.add(names)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val tutorial = awaitPuzzle(scenario)
            assertEquals(Tutorial.puzzle, tutorial.puzzle)
            assertEquals(listOf(Tutorial.puzzle.start), tutorial.path)
            verifyCount(1)

            Tutorial.solution.drop(1).forEach(::tapCell)
            assertWon(scenario)
            assertTrue(store.tutorialComplete)
            assertEquals(0, store.solvedCount)
            assertEquals(1, store.lastAvailablePractice)
            verifyCount(2)

            tapNextPuzzle()
            val starter = awaitPuzzle(scenario)
            assertMode(scenario, "practice")
            assertEquals(PracticePuzzles.levels.first(), starter.puzzle)
            assertEquals(listOf(starter.puzzle.start), starter.path)
            verifyCount(3)

            listOf(1, 5).forEach(::tapCell)
            assertWon(scenario)
            assertEquals(1, store.solvedCount)
            assertEquals(2, store.lastAvailablePractice)
            verifyCount(4)
            val solved = awaitPuzzle(scenario)
            scenario.recreate()
            assertMode(scenario, "practice")
            assertEquals(solved, awaitPuzzle(scenario))
            verifyCount(4)

            tapNextPuzzle()
            assertEquals(PracticePuzzles.levels[1], awaitPuzzle(scenario).puzzle)
            tapCell(1)
            val second = awaitPuzzle(scenario)
            scenario.recreate()
            assertMode(scenario, "practice")
            assertEquals(second, awaitPuzzle(scenario))
            assertEquals(listOf(0, 1), second.path)
            assertEquals(2, store.practiceNumber)
            assertEquals(1, store.solvedCount)
            verifyCount(4)
        }
        recordLocalAnalytics(expected, observed)
    }

    @Test
    fun neighbouringSumsFinishRecoveryAndHintsRespectTheCurrentRoute() {
        val values = listOf(1, 2, 3, 20, 3, 3, 4, 20, 20, 5, 20, 20, 20, 20, 20, 20)
        val puzzle = Puzzle(4, 1092L, Difficulty.EASY, values.mapIndexed { i, value -> Cell(value, i == 2) },
            start = 0, finish = 6, targetSum = 10)
        val prefix = listOf(0, 1, 5)
        assertTrue(preferences.edit().putBoolean("tutorial_complete", true).commit())
        assertTrue(store.save("play", GameSession(puzzle, prefix), 1, ""))

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertMode(scenario, "play")
            assertEquals(prefix, awaitPuzzle(scenario).path)
            onView(withId(R.id.sum_previews)).check(matches(isNotChecked()))
            tap(R.id.sum_previews)
            val outcomes = mapOf(4 to R.string.cell_preview_below, 6 to R.string.cell_preview_exact,
                9 to R.string.cell_preview_above)
            val previewStrings = outcomes.values.toSet()
            scenario.onActivity { activity ->
                puzzle.cells.forEachIndexed { index, cell ->
                    val description = activity.findViewById<View>(PuzzleBoard.cellIds[index]).contentDescription.toString()
                    val effect = outcomes[index]
                    if (effect == null) {
                        assertTrue("No preview on unreachable or visited square $index", previewStrings.none {
                            description.contains(context.getString(it, 6 + cell.value).trim())
                        })
                    } else {
                        assertTrue("Expected projected sum for square $index",
                            description.contains(" " + context.getString(effect, 6 + cell.value).trim()))
                    }
                }
            }

            tapCell(6)
            assertEquals(prefix + 6, awaitPuzzle(scenario).path)
            assertFinishMessage(context.getString(R.string.finish_exact_sum), 1)
            assertEquals(0, store.solvedCount)
            tap(R.id.undo_finish)
            assertEquals(prefix, awaitPuzzle(scenario).path)

            tap(R.id.route_hint)
            awaitMessage(scenario, context.getString(R.string.hint_backtrack, 1))
            assertEquals(prefix, awaitPuzzle(scenario).path)
            tap(R.id.undo_button)
            tap(R.id.route_hint)
            awaitMessage(scenario, context.getString(R.string.hint_next, 1, 3))
            scenario.onActivity { activity ->
                val hint = " " + context.getString(R.string.cell_hint).trim()
                for (index in puzzle.cells.indices) {
                    val description = activity.findViewById<View>(PuzzleBoard.cellIds[index]).contentDescription.toString()
                    assertEquals("Only the chosen next cell is suggested", index == 2, description.contains(hint))
                }
            }
            assertEquals(listOf(0, 1), awaitPuzzle(scenario).path)

            tap(R.id.undo_button)
            listOf(4, 5, 6).forEach(::tapCell)
            assertFinishMessage(context.getString(R.string.over_target, 1), 1)
            assertEquals(0, store.solvedCount)
            tap(R.id.undo_finish)
            scenario.recreate()
            assertEquals(listOf(0, 4, 5), awaitPuzzle(scenario).path)
            onView(withId(R.id.sum_previews)).check(matches(isChecked()))
        }
    }

    private fun assertFinishMessage(sumDifference: String, missingKeys: Int) {
        onView(withId(R.id.message)).check(matches(withText(
            context.getString(R.string.finish_diagnostic, sumDifference, missingKeys))))
    }

    private fun awaitMessage(scenario: ActivityScenario<MainActivity>, expected: String) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        var observed: String? = null
        while (SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity { observed = it.findViewById<TextView>(R.id.message).text.toString() }
            if (observed == expected) return
            SystemClock.sleep(50)
        }
        assertEquals(expected, observed)
    }

    private fun assertMode(scenario: ActivityScenario<MainActivity>, mode: String) {
        scenario.onActivity { assertEquals(mode, it.currentMode()) }
    }

    @Suppress("DEPRECATION")
    private fun recordLocalAnalytics(expected: List<String>, observed: List<List<String>>) {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        assertEquals(BuildConfig.VERSION_NAME, version)
        val directory = requireNotNull(context.getExternalFilesDir(null))
        val saved = store
        File(directory, "local-puzzle-event-proof.json").writeText(JSONObject()
            .put("app_version", version)
            .put("observation", "local_event_outbox")
            .put("events", JSONArray(expected))
            .put("records", JSONArray(saved.pendingPuzzleEvents().map { event ->
                JSONObject().put("event", event.eventName).put("app_version", saved.puzzleEventVersion(event))
            }))
            .put("checkpoints", JSONArray(observed.map { JSONArray(it) }))
            .toString(2))
    }

    private fun tapNextPuzzle() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val scroller = UiScrollable(UiSelector().className(ScrollView::class.java.name).scrollable(true))
        scroller.setAsVerticalList()
        scroller.scrollToEnd(5)
        val name = context.resources.getResourceName(R.id.next_button)
        val next = device.findObject(UiSelector().resourceId(name))
        assertTrue("Next puzzle is reachable after a real scroll", next.exists() && next.isEnabled && next.click())
    }

    private fun tap(id: Int) {
        onView(withId(id)).perform(scrollTo(), click())
    }
}
