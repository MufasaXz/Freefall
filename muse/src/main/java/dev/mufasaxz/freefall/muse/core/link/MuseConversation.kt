package dev.mufasaxz.freefall.muse.core.link

import java.util.UUID
import kotlinx.coroutines.*

/** One submitted note. A local task may start as soon as Muse returns the final user row. */
class MuseConversation(
    private val session: GadgetSession,
    private val node: String,
    private val chat: UUID,
    private val scope: CoroutineScope,
    private val quota: () -> Unit = {},
) {
    class Speech internal constructor(val transcript: String, val answer: Deferred<String?>)

    suspend fun hear(audio: ShortArray): Speech? {
        require(audio.size in 4800..256000)
        if (!session.isRegistered) return null
        val words = CompletableDeferred<String?>()
        val copy = audio.copyOf()
        val reply = scope.async {
            try {
                request({ text ->
                    if (text.length in 1..512 && text.any(Char::isLetterOrDigit) &&
                        text.none { it.isISOControl() || it.category == CharCategory.FORMAT } &&
                        !text.startsWith("[") && !text.startsWith("(")) words.complete(text.trim())
                }) { it.run(chat, node, copy) }
            } finally {
                copy.fill(0)
                words.complete(null)
            }
        }
        reply.invokeOnCompletion { words.complete(null) }
        var delivered = false
        try {
            val text = withTimeoutOrNull(6500L) { words.await() } ?: return null
            currentCoroutineContext().ensureActive()
            delivered = true
            return Speech(text, reply)
        } finally {
            if (!delivered) reply.cancelAndJoin()
        }
    }

    suspend fun ask(text: String): String? =
        if (!session.isRegistered) null else request({}) { it.text(chat, node, text) }

    private suspend fun request(heard: (String) -> Unit, run: suspend (VoiceTurn) -> VoiceTurn.Outcome): String? =
        withTimeoutOrNull(18_000L) {
            coroutineScope {
                val first = CompletableDeferred<String?>()
                val job = launch {
                    try {
                        val result = run(VoiceTurn(session, heard, {
                            if (it.isNotBlank() && it.length <= 16000) first.complete(it.trim())
                        }))
                        if (result is VoiceTurn.Outcome.Failed && result.httpStatus == 429) quota()
                    } catch (e: Exception) {
                        ensureActive()
                    } finally {
                        first.complete(null)
                    }
                }
                try { first.await() } finally { job.cancelAndJoin() }
            }
        }
}
