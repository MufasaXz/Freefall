package dev.mufasaxz.freefall

import android.os.SystemClock

/**
 * Checks for a result as soon as the screen changes, up to [limit] milliseconds. Apps that never
 * report a change are still checked at regular steps, and once more at the end.
 */
internal suspend fun settled(
    limit: Long,
    pause: suspend (Long) -> Unit,
    clock: () -> Long = SystemClock::elapsedRealtime,
    done: suspend () -> Boolean,
): Boolean {
    val end = clock() + limit
    while (true) {
        val left = end - clock()
        if (left <= 0) return done()
        // Wait first, so a result is read after the action and not beside it.
        pause(minOf(left, STEP))
        if (done()) return true
    }
}

private const val STEP = 90L
