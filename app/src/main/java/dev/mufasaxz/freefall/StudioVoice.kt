package dev.mufasaxz.freefall

import android.content.Context
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/**
 * Gives a generated voice the sound it has in the launch film. Blu stays clean and loses only the
 * rumble. Ultron speaks in a large room with a second voice right behind him.
 */
internal object StudioVoice {
    const val RATE = 48000
    private const val DELAY = 300
    private const val TAIL = RATE * 6 / 10
    private var room: FloatArray? = null

    /** How the room answers a single clap. */
    @Synchronized
    fun room(context: Context): FloatArray =
        room ?: context.assets.open("voice/room.pcm").use { it.readBytes() }.let { bytes ->
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val answer = FloatArray(data.remaining()) { data.get(it) / 32767f }
            val energy = sqrt(answer.fold(0.0) { sum, v -> sum + v * v }).toFloat()
            FloatArray(answer.size) { answer[it] / energy }
        }.also { room = it }

    /** [answer] is the room for Ultron and null for Blu. The result has [RATE] samples a second. */
    fun apply(voice: FloatArray, rate: Int, answer: FloatArray?): FloatArray {
        if (voice.isEmpty() || rate <= 0) return FloatArray(0)
        val dry = FloatArray((voice.size.toLong() * RATE / rate).toInt()) { i ->
            val at = i.toDouble() * rate / RATE
            val n = at.toInt().coerceAtMost(voice.lastIndex)
            val next = voice[min(n + 1, voice.lastIndex)]
            (voice[n] + (next - voice[n]) * (at - n)).toFloat()
        }
        val edge = min(RATE * 12 / 1000, dry.size / 2)
        for (i in 0 until edge) {
            dry[i] *= i / edge.toFloat()
            dry[dry.lastIndex - i] *= i / edge.toFloat()
        }
        // Every line gets the same loudness, measured where somebody speaks.
        var sum = 0.0
        var count = 0
        for (v in dry) if (abs(v) > .02f) {
            sum += v * v
            count++
        }
        if (count == 0) return dry
        val gain = (if (answer == null) .145 else .15) / sqrt(sum / count)
        for (i in dry.indices) dry[i] = (dry[i] * gain).toFloat()
        val out = if (answer == null) clean(dry) else inRoom(dry, answer)
        for (i in out.indices) out[i] = (tanh(out[i] * 1.35f) / 1.12f).coerceIn(-1f, 1f) * (32000f / 32767f)
        return out
    }

    /** Second-order Butterworth high-pass at 140 Hz. */
    private fun clean(voice: FloatArray): FloatArray {
        val k = tan(PI * 140 / RATE)
        val norm = 1 / (1 + sqrt(2.0) * k + k * k)
        val a1 = 2 * (k * k - 1) * norm
        val a2 = (1 - sqrt(2.0) * k + k * k) * norm
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        return FloatArray(voice.size) {
            val x = voice[it].toDouble()
            val y = norm * (x - 2 * x1 + x2) - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            y.toFloat()
        }
    }

    private fun inRoom(voice: FloatArray, answer: FloatArray): FloatArray {
        val out = convolve(voice, answer, voice.size + TAIL)
        for (i in out.indices)
            out[i] = (if (i < voice.size) voice[i] else 0f) + .35f * out[i] + (if (i in DELAY until voice.size + DELAY) .25f * voice[i - DELAY] else 0f)
        // The last echo fades away, so listening can start again soon.
        val fade = TAIL / 2
        for (i in 0 until fade) out[out.lastIndex - i] *= i / fade.toFloat()
        return out
    }

    /** The first [length] samples of [voice] heard through [answer], in blocks so a long line stays quick. */
    internal fun convolve(voice: FloatArray, answer: FloatArray, length: Int): FloatArray {
        var size = 2
        while (size < answer.size * 2) size *= 2
        val step = size - answer.size + 1
        val hr = DoubleArray(size) { if (it < answer.size) answer[it].toDouble() else 0.0 }
        val hi = DoubleArray(size)
        val cos = DoubleArray(size / 2) { cos(2 * PI * it / size) }
        val sin = DoubleArray(size / 2) { sin(2 * PI * it / size) }
        fft(hr, hi, cos, sin)
        val out = FloatArray(length)
        val re = DoubleArray(size)
        val im = DoubleArray(size)
        for (start in voice.indices step step) {
            for (i in 0 until size) {
                re[i] = if (i < step && start + i < voice.size) voice[start + i].toDouble() else 0.0
                im[i] = 0.0
            }
            fft(re, im, cos, sin)
            // The inverse is the same transform of the conjugate.
            for (i in 0 until size) {
                val r = re[i] * hr[i] - im[i] * hi[i]
                im[i] = -(re[i] * hi[i] + im[i] * hr[i])
                re[i] = r
            }
            fft(re, im, cos, sin)
            for (i in 0 until min(size, length - start)) out[start + i] += (re[i] / size).toFloat()
        }
        return out
    }

    private fun fft(re: DoubleArray, im: DoubleArray, cos: DoubleArray, sin: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                re[i] = re[j].also { re[j] = re[i] }
                im[i] = im[j].also { im[j] = im[i] }
            }
        }
        var half = 1
        while (half < n) {
            val stride = n / (half * 2)
            for (i in 0 until n step half * 2) for (k in 0 until half) {
                val wr = cos[k * stride]
                val wi = -sin[k * stride]
                val a = i + k
                val b = a + half
                val xr = re[b] * wr - im[b] * wi
                val xi = re[b] * wi + im[b] * wr
                re[b] = re[a] - xr
                im[b] = im[a] - xi
                re[a] += xr
                im[a] += xi
            }
            half *= 2
        }
    }
}
