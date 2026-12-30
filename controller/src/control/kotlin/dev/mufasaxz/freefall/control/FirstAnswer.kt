package dev.mufasaxz.freefall.control

import java.util.concurrent.CancellationException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Asks one model and brings in the next one when it fails or stays silent. The first answer counts and
 * the others are hung up on.
 */
internal object FirstAnswer {
    /** One request that can be ended from outside. */
    class Attempt<T>(val run: () -> T, val cancel: () -> Unit)

    private class Reply<T>(val index: Int, val result: Result<T>)

    /**
     * [gap] is how long a silent model is waited for alone, in milliseconds. [passes] tells whether another
     * model can still help after an error. [late] hears about the models that were overtaken, with their time.
     */
    fun <T> of(
        models: List<String>,
        gap: Long,
        alive: () -> Boolean,
        passes: (Throwable) -> Boolean,
        late: (String, Long) -> Unit = { _, _ -> },
        make: (String) -> Attempt<T>,
    ): T {
        val replies = LinkedBlockingQueue<Reply<T>>()
        val running = linkedMapOf<Int, Pair<Attempt<T>, Long>>()
        var next = 0
        var asked = 0L
        fun now() = System.nanoTime() / 1_000_000
        fun ask() {
            val i = next++
            val attempt = make(models[i])
            asked = now()
            running[i] = attempt to asked
            thread(name = "Freefall answer", isDaemon = true) { replies.put(Reply(i, runCatching(attempt.run))) }
        }
        try {
            ask()
            while (true) {
                if (!alive()) throw CancellationException()
                val left = if (next < models.size) gap - (now() - asked) else 100L
                val reply = replies.poll(left.coerceIn(1L, 100L), TimeUnit.MILLISECONDS)
                if (reply == null) {
                    if (next < models.size && now() - asked >= gap) ask()
                    continue
                }
                running.remove(reply.index)
                reply.result.onSuccess { answer ->
                    for ((i, entry) in running) late(models[i], now() - entry.second)
                    return answer
                }
                val failure = requireNotNull(reply.result.exceptionOrNull())
                if (!alive()) throw CancellationException()
                if (!passes(failure)) throw failure
                if (next < models.size) ask() else if (running.isEmpty()) throw failure
            }
        } finally {
            running.values.forEach { it.first.cancel() }
        }
    }
}
