package dev.mufasaxz.freefall.control

import android.os.SystemClock

/**
 * What was learnt about the models of a key while Freefall is open: which ones are used up, gone, busy
 * or too slow to wait for. Google counts every model on its own, so the next one can still answer.
 */
internal object ModelRest {
    /** Quick, able and open to every key. They step in when the chosen model can’t. */
    val ready = listOf("gemini-3.1-flash-lite", "gemini-3-flash-preview", "gemini-3.5-flash-lite")

    private val until = mutableMapOf<Pair<Int, String>, Long>()
    private val slow = mutableMapOf<Pair<Int, String>, Int>()

    @Synchronized
    fun resting(key: String, model: String) = (until[key.hashCode() to model] ?: 0L) > SystemClock.elapsedRealtime()

    /** Can another model of the same key take this over? A wrong key or a refusal is the same everywhere. */
    fun passes(status: Int) = status in setOf(400, 404, 408, 415, 422, 429) || status in 500..599

    @Synchronized
    fun failed(key: String, model: String, status: Int, empty: Boolean) {
        val id = key.hashCode() to model
        val minute = 60_000L
        val pause =
            when {
                empty -> 3 * 60 * minute
                status == 404 -> 12 * 60 * minute
                // A model that keeps people waiting is asked again after longer and longer breaks.
                status == 408 -> (20 * minute) shl (slow.merge(id, 1, Int::plus)!! - 1).coerceAtMost(4)
                status == 429 || status >= 500 -> minute
                else -> return
            }
        if (until.size > 60) until.clear()
        until[id] = SystemClock.elapsedRealtime() + pause
    }

    /** The models to try, in order. There is always one, even when all of them had trouble. */
    fun line(key: String, models: List<String?>): List<String> {
        val all = models.filterNotNull().distinct()
        return all.filterNot { resting(key, it) }.ifEmpty { all.take(1) }
    }

    @Synchronized
    fun clear() {
        until.clear()
        slow.clear()
    }
}
