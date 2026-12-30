package dev.mufasaxz.freefall

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/** Speech services change speed from line to line. This finds how much to stretch a line to sound steady. */
internal object Pace {
    const val BLU = 5.6f
    const val ULTRON = 5f

    /** How fast both speak in the launch film. */
    const val BLU_FILM = 4.4f
    const val ULTRON_FILM = 3.1f

    fun syllables(words: String): Int {
        var count = 0
        for (word in words.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}']+"))) {
            if (word.isEmpty()) continue
            if (word.any(Char::isDigit)) {
                count += 2 * word.count(Char::isDigit) - 1
                continue
            }
            if (word.any { it in '\u0900'..'\u097f' }) {
                // Each consonant or standalone vowel is a beat unless a halant joins it to the next.
                count += maxOf(1, word.count { it in '\u0904'..'\u0939' || it in '\u0958'..'\u0961' } - word.count { it == '\u094d' })
                continue
            }
            var n = Regex("[aeiouy]+").findAll(word).count()
            if (n > 1 && word.endsWith("e") && !word.endsWith("le")) n--
            count += maxOf(1, n)
        }
        return count
    }

    /** Seconds with sound in them. Pauses should not make a line count as slow. */
    fun voiced(samples: FloatArray, rate: Int): Float {
        val size = maxOf(1, rate / 50)
        val levels =
            (0 until samples.size / size).map { i ->
                var sum = 0f
                for (j in i * size until (i + 1) * size) sum += samples[j] * samples[j]
                sqrt(sum / size)
            }
        val floor = (levels.maxOrNull() ?: 0f) * .06f
        return levels.count { it > floor && abs(it) > 0f } / 50f
    }

    fun speed(words: String, samples: FloatArray, rate: Int, target: Float): Float {
        val beats = syllables(words)
        val seconds = voiced(samples, rate)
        if (beats < 3 || seconds < .3f) return 1f
        // The syllable count is an estimate, so correct most of the difference, not all of it.
        return (target / (beats / seconds)).pow(.9f).coerceIn(.66f, 1.3f)
    }

    /** Leaves a natural line alone and only corrects one that is plainly rushed or dragging. */
    fun steady(words: String, samples: FloatArray, rate: Int, target: Float): Float =
        speed(words, samples, rate, target).let { if (it in .78f..1.28f) 1f else it }
}
