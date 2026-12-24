package dev.mufasaxz.freefall.control

import android.os.SystemClock

/** Remembers which speech models have nothing left, so the next reply does not wait for a refusal. */
internal object SpeechAllowance {
    private val resting = mutableMapOf<Pair<Int, String>, Long>()

    @Synchronized
    fun empty(key: String, model: String) =
        (resting[key.hashCode() to model] ?: 0L) > SystemClock.elapsedRealtime()

    @Synchronized
    fun rest(key: String, model: String, pause: Long) {
        if (resting.size > 24) resting.clear()
        resting[key.hashCode() to model] = SystemClock.elapsedRealtime() + pause
    }

    @Synchronized fun clear() = resting.clear()
}
