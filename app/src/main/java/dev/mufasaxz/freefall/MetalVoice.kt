/*
 * The effect's delays, filter and mix are adapted from Open Ultron's voice
 * (https://github.com/codeWithNitish01/OpenUltron), Copyright 2026 Nitish, Apache License 2.0.
 * Changed for Freefall: rewritten in Kotlin.
 */
package dev.mufasaxz.freefall

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Puts a voice inside a metal shell: a hollow ring, a second voice just behind, more depth and a faint buzz. */
internal object MetalVoice {
    fun apply(voice: FloatArray, rate: Int): FloatArray {
        if (voice.isEmpty() || rate <= 0) return voice
        val ring = max(1, (rate * .0085f).toInt())
        val late = (rate * .021f).toInt()
        // Second-order Butterworth low-pass at 260 Hz.
        val k = tan(PI * 260 / rate)
        val norm = 1 / (1 + sqrt(2.0) * k + k * k)
        val b = k * k * norm
        val a1 = 2 * (k * k - 1) * norm
        val a2 = (1 - sqrt(2.0) * k + k * k) * norm
        val shell = FloatArray(voice.size)
        val out = FloatArray(voice.size)
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        var peak = 1e-6f
        for (i in voice.indices) {
            val x = voice[i]
            shell[i] = x + if (i >= ring) .5f * shell[i - ring] else 0f
            val low = b * (x + 2 * x1 + x2) - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x.toDouble()
            y2 = y1
            y1 = low
            val behind = if (i >= late) voice[i - late] else 0f
            val buzz = x * sin(2 * PI * 46 * i / rate).toFloat()
            out[i] = x + .32f * shell[i] + .28f * behind + .55f * low.toFloat() + .12f * buzz
            peak = max(peak, abs(out[i]))
        }
        // Silence stays silent instead of being raised to full volume.
        if (peak > .02f) for (i in out.indices) out[i] *= .9f / peak
        return out
    }

    /** Mono samples and their rate from the 16-bit file Android's speech engine writes. */
    fun read(file: File): Pair<FloatArray, Int> {
        require(file.length() in 45..40_000_000)
        val data = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        require(data.getInt(0) == 0x46464952)
        var at = 12
        var rate = 0
        var channels = 1
        while (at + 8 <= data.limit()) {
            val name = data.getInt(at)
            val size = data.getInt(at + 4)
            if (name == 0x20746d66) {
                require(data.getShort(at + 8).toInt() == 1 && data.getShort(at + 22).toInt() == 16)
                channels = data.getShort(at + 10).toInt().coerceAtLeast(1)
                rate = data.getInt(at + 12)
            } else if (name == 0x61746164) {
                require(rate in 4000..96000)
                val start = at + 8
                val length = if (size <= 0) data.limit() - start else min(size, data.limit() - start)
                return FloatArray(length / 2 / channels) { data.getShort(start + it * 2 * channels) / 32768f } to rate
            }
            if (size < 0) break
            at += 8 + size + (size and 1)
        }
        error("No sound in the file")
    }
}
