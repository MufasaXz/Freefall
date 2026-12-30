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
        return shape(out)
    }

    /** Second-order Butterworth high-pass at 140 Hz. */
    private class Rumble {
        private val k = tan(PI * 140 / RATE)
        private val norm = 1 / (1 + sqrt(2.0) * k + k * k)
        private val a1 = 2 * (k * k - 1) * norm
        private val a2 = (1 - sqrt(2.0) * k + k * k) * norm
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        fun next(sample: Float): Float {
            val x = sample.toDouble()
            val y = norm * (x - 2 * x1 + x2) - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y.toFloat()
        }
    }

    private fun clean(voice: FloatArray): FloatArray {
        val filter = Rumble()
        return FloatArray(voice.size) { filter.next(voice[it]) }
    }

    /** The same sound for a voice that arrives in pieces, while it is still being spoken. */
    class Stream(private val rate: Int, private val answer: FloatArray?) {
        private val filter = Rumble()
        private var before = 0f
        private var sum = 0.0
        private var count = 0
        private var gain = 0.0
        private val echo = FloatArray(DELAY)
        private var tail = FloatArray(0)

        /** The pieces should be at least a tenth of a second long. */
        fun next(voice: FloatArray): FloatArray {
            if (voice.isEmpty()) return voice
            for (v in voice) if (abs(v) > .02f) {
                sum += v * v
                count++
            }
            val target = if (count == 0) 1.0 else (if (answer == null) .145 else .15) / sqrt(sum / count)
            val from = if (gain == 0.0) target else gain
            // Loudness settles over the first words instead of jumping between pieces.
            gain = if (gain == 0.0) target else gain + (target - gain) * .25
            val dry = FloatArray((voice.size.toLong() * RATE / rate).toInt())
            for (i in dry.indices) {
                val at = (i + 1).toDouble() * rate / RATE - 1
                val n = floor(at).toInt()
                val a = if (n < 0) before else voice[n]
                val b = voice[min(n + 1, voice.lastIndex)]
                dry[i] = ((a + (b - a) * (at - n)) * (from + (gain - from) * i / dry.size)).toFloat()
            }
            before = voice.last()
            val out = if (answer == null) FloatArray(dry.size) { filter.next(dry[it]) } else inRoom(dry, answer)
            return shape(out)
        }

        /** What still rings in the room after the last word. */
        fun rest(): FloatArray {
            val out = shape(FloatArray(min(tail.size, TAIL)) { tail[it] * (1 - it / min(tail.size, TAIL).toFloat()) })
            tail = FloatArray(0)
            echo.fill(0f)
            gain = 0.0
            sum = 0.0
            count = 0
            before = 0f
            return out
        }

        private fun inRoom(dry: FloatArray, answer: FloatArray): FloatArray {
            val wet = convolve(dry, answer, dry.size + answer.size)
            for (i in tail.indices) if (i < wet.size) wet[i] += tail[i] / .35f
            val out = FloatArray(dry.size) {
                dry[it] + .35f * wet[it] + .25f * if (it < DELAY) echo[it] else dry[it - DELAY]
            }
            tail = FloatArray(wet.size - dry.size) { .35f * wet[dry.size + it] }
            for (i in 0 until DELAY) echo[i] = dry.getOrElse(dry.size - DELAY + i) { 0f }
            return out
        }
    }

    private fun shape(voice: FloatArray): FloatArray {
        for (i in voice.indices) voice[i] = (tanh(voice[i] * 1.35f) / 1.12f).coerceIn(-1f, 1f) * (32000f / 32767f)
        return voice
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
