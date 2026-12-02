package com.jonkryl.sumpath

import io.appmetrica.analytics.AppMetrica

internal enum class PuzzleEvent(val eventName: String) {
    TUTORIAL_STARTED("tutorial_started"),
    TUTORIAL_COMPLETED("tutorial_completed"),
    PUZZLE_STARTED("first_puzzle_started"),
    PUZZLE_SOLVED("first_puzzle_solved"),
}

internal object PuzzleAnalytics {
    fun flush(store: PuzzleProgressStore) {
        if (BuildConfig.APPMETRICA_API_KEY.isBlank()) return
        val handedOff = store.pendingPuzzleEvents().takeWhile { event ->
            runCatching {
                AppMetrica.reportEvent(event.eventName, mapOf("app_version" to store.puzzleEventVersion(event)))
            }.isSuccess
        }
        if (handedOff.isNotEmpty()) {
            store.acknowledgePuzzleEvents(handedOff)
            runCatching { AppMetrica.sendEventsBuffer() }
        }
    }
}
