package dev.mufasaxz.freefall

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
            System.loadLibrary("freefall_audio")
            handle = load(file.absolutePath)
        }
        if (handle == 0L) return null
        val clip = SpeechClip.prepare(pcm)
        return try {
            decode(handle, clip)?.decodeToString()?.trim()?.take(1500)
        } finally {
            if (clip !== pcm) clip.fill(0)
        }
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

/** Local utterance buffer. Only a separately bounded, confirmed command may leave the phone. */
class UtteranceBuffer {
    private val data = ShortArray(16000 * 16)
    private var cursor = 0
    private var used = 0
    val size
        get() = used

    fun add(frame: ShortArray, n: Int) {
        val first = minOf(n, data.size - cursor)
        frame.copyInto(data, cursor, 0, first)
        if (n > first) frame.copyInto(data, 0, first, n)
        used = minOf(data.size, used + n)
        cursor = (cursor + n) % data.size
    }

    // Only recover an empty first pass during an already confirmed listening window.
    fun hasSpeech(): Boolean {
        if (used < 4800) return false
        var loud = 0
        var low = Long.MAX_VALUE
        var high = 0L
        for (start in 0..used - 320 step 320) {
            var energy = 0L
            for (i in start until start + 320) energy += data[i] * data[i]
            if (energy > 320L * 115 * 115) loud++
            low = minOf(low, energy)
            high = maxOf(high, energy)
        }
        return loud >= 9 && high > low * 6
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

/** 20 ms energy windows at 16 kHz. Keep a short margin for quiet consonants. */
internal object SpeechClip {
    private const val WINDOW = 320

    fun prepare(pcm: ShortArray): ShortArray {
        if (pcm.size < 4800) return pcm
        var peak = 0
        var first = pcm.size
        var last = 0
        for (start in pcm.indices step WINDOW) {
            val end = minOf(start + WINDOW, pcm.size)
            var energy = 0L
            for (i in start until end) {
                val v = pcm[i].toInt()
                peak = maxOf(peak, kotlin.math.abs(v))
                energy += v * v
            }
            if (energy > (end - start) * 75L * 75) {
                first = minOf(first, start)
                last = end
            }
        }
        if (first >= last || peak < 240) return pcm
        val from = (first - 4800).coerceAtLeast(0)
        val end = (last + 7200).coerceAtMost(pcm.size)
        val data =
            if (end - from >= 4800 && end - from < pcm.size - 8000) pcm.copyOfRange(from, end)
            else pcm
        if (peak < 6200) {
            val gain = minOf(4f, 9500f / peak)
            for (i in data.indices) data[i] = (data[i] * gain).toInt().toShort()
        }
        return data
    }
}
