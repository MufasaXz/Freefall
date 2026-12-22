package dev.mufasaxz.freefall

import android.os.SystemClock

/** Only fixed categories and elapsed durations can enter the local report. */
internal class ActionLog {
    enum class Kind(val title: String) {
        LAUNCH("Open app"),
        TAP("Tap"),
        INPUT("Type"),
        SCROLL("Scroll"),
        TABS("Browser tabs"),
    }

    enum class Outcome(val title: String) {
        CHANGED("Screen changed"),
        VERIFIED("Verified"),
        REQUESTED("Requested"),
        UNCHANGED("No change"),
        FAILED("Stopped"),
    }

    data class Item(val kind: Kind, val outcome: Outcome, val millis: Long)

    private val recent = ArrayDeque<Item>()

    fun record(kind: Kind, outcome: Outcome, since: Long) {
        if (recent.size == 20) recent.removeLast()
        recent.addFirst(
            Item(kind, outcome, (SystemClock.elapsedRealtime() - since).coerceAtLeast(0))
        )
    }

    fun items() = recent.toList()

    fun clear() = recent.clear()
}
