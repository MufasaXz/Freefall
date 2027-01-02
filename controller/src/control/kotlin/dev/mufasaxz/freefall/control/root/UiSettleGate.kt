package dev.mufasaxz.freefall.control.root

import android.os.SystemClock
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Adaptive quiet-window profiles ported from Eta-1's UiSettleGate.
 * Fast screen transitions return as soon as UI events settle instead of using fixed sleeps,
 * while noisy screens (video/timers) are capped by [maxWaitMs].
 */
data class UiSettleProfile(
    val minWaitMs: Long,
    val firstEventWaitMs: Long,
    val quietWindowMs: Long,
    val maxWaitMs: Long,
) {
    companion object {
        val TAP = UiSettleProfile(minWaitMs = 60L, firstEventWaitMs = 180L, quietWindowMs = 110L, maxWaitMs = 480L)
        val SWIPE = UiSettleProfile(minWaitMs = 140L, firstEventWaitMs = 260L, quietWindowMs = 140L, maxWaitMs = 650L)
        val INPUT = UiSettleProfile(minWaitMs = 60L, firstEventWaitMs = 200L, quietWindowMs = 100L, maxWaitMs = 420L)
        val DEFAULT = UiSettleProfile(minWaitMs = 60L, firstEventWaitMs = 160L, quietWindowMs = 90L, maxWaitMs = 300L)

        fun forTool(tool: String): UiSettleProfile = when (tool.lowercase()) {
            "tap", "hold", "long_press", "key" -> TAP
            "swipe", "scroll", "drag" -> SWIPE
            "type", "input_text" -> INPUT
            else -> DEFAULT
        }
    }
}

/** Tracks UI change event sequence numbers and waits for the screen to settle after an action. */
class UiSettleGate(
    private val clockMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var sequence = 0L
    private var lastEventAtMs = 0L

    fun currentSequence(): Long = lock.withLock { sequence }

    fun recordActivity(nowMs: Long = clockMs()) {
        lock.withLock {
            sequence++
            lastEventAtMs = nowMs
            changed.signalAll()
        }
    }

    /**
     * Waits until the UI changes after [sinceSequence] and then stays quiet for
     * [UiSettleProfile.quietWindowMs], bounded by [UiSettleProfile.maxWaitMs].
     * Returns true if at least one new UI event was observed.
     */
    fun awaitSettled(sinceSequence: Long, profile: UiSettleProfile = UiSettleProfile.DEFAULT): Boolean {
        val startMs = clockMs()
        val deadlineMs = startMs + profile.maxWaitMs.coerceAtLeast(profile.minWaitMs)
        val firstEventDeadlineMs = (startMs + profile.firstEventWaitMs).coerceAtMost(deadlineMs)
        lock.withLock {
            while (true) {
                val nowMs = clockMs()
                val elapsedMs = nowMs - startMs
                val sawChange = sequence > sinceSequence
                if (nowMs >= deadlineMs) return sawChange
                if (!sawChange && nowMs >= firstEventDeadlineMs && elapsedMs >= profile.minWaitMs) {
                    return false
                }
                if (sawChange && elapsedMs >= profile.minWaitMs && (nowMs - lastEventAtMs) >= profile.quietWindowMs) {
                    return true
                }
                val nextWakeMs = when {
                    !sawChange -> firstEventDeadlineMs
                    elapsedMs < profile.minWaitMs -> startMs + profile.minWaitMs
                    else -> (lastEventAtMs + profile.quietWindowMs).coerceAtMost(deadlineMs)
                }
                val waitMs = (nextWakeMs - nowMs).coerceAtLeast(1L)
                changed.await(waitMs, TimeUnit.MILLISECONDS)
            }
        }
    }
}
