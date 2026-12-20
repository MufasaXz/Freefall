package dev.mufasaxz.skydive

import java.io.File
import kotlinx.coroutines.*

/** Lazily loaded only when a session needs a second pass. Calls serialize with shutdown. */
class CommandModel(private val file: File) : AutoCloseable {
    private var handle = 0L
    private var closed = false

    private external fun load(path: String): Long

    private external fun decode(pointer: Long, pcm: ShortArray): ByteArray?

    private external fun free(pointer: Long)

    @Synchronized
    private fun recognize(pcm: ShortArray): String? {
        if (closed || pcm.size < 4800) return null
        if (handle == 0L) {
            System.loadLibrary("skydive_audio")
            handle = load(file.absolutePath)
        }
        if (handle == 0L) return null
        return decode(handle, pcm)?.decodeToString()?.trim()?.take(1500)
    }

    suspend fun transcribe(pcm: ShortArray): String? =
        withContext(Dispatchers.Default) {
            try {
                recognize(pcm)
            } catch (_: LinkageError) {
                null
            } catch (_: Exception) {
                null
            } finally {
                pcm.fill(0)
            }
        }

    @Synchronized
    override fun close() {
        closed = true
        if (handle != 0L) free(handle)
        handle = 0
    }
}

/** Bounded in-memory audio for the current utterance. Never persisted or uploaded. */
class UtteranceBuffer {
    private val data = ShortArray(16000 * 16)
    private var cursor = 0
    private var used = 0

    fun add(frame: ShortArray, n: Int) {
        val first = minOf(n, data.size - cursor)
        frame.copyInto(data, cursor, 0, first)
        if (n > first) frame.copyInto(data, 0, first, n)
        used = minOf(data.size, used + n)
        cursor = (cursor + n) % data.size
    }

    fun copy(): ShortArray {
        val result = ShortArray(used)
        if (used == data.size) data.copyInto(result, 0, cursor)
        data.copyInto(result, used - cursor, 0, cursor)
        return result
    }

    fun clear() {
        data.fill(0, 0, used)
        cursor = 0
        used = 0
    }
}
