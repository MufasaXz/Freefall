package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.control.BluPose.Reaction

/** Rapid taps earn reactions. Display them in order so a burst never cuts off a punchline. */
internal class Tickle {
    data class Line(val reaction: Reaction, val words: String, val millis: Long)

    private var last = -10f
    private var taps = 0
    private var spoken = 0
    private var round = 0
    private val earned
        get() =
            when {
                taps >= 8 -> 4
                taps >= 7 -> 3
                taps >= 5 -> 2
                taps >= 3 -> 1
                else -> 0
            }

    fun reset() {
        taps = 0
        spoken = 0
        last = -10f
    }

    fun finished(now: Float) {
        last = now
    }

    fun tap(now: Float, playing: Boolean): Boolean {
        if (!playing && (now - last > (if (taps < 3) .76f else 4.6f) || spoken == 4)) reset()
        last = now
        taps = (taps + 1).coerceAtMost(8)
        return taps >= 3
    }

    fun next(): Line? {
        if (spoken >= earned) return null
        val i = round % 3
        val line =
            when (spoken++) {
                0 -> Line(Reaction.GIGGLE, giggles[i], 1690)
                1 -> Line(Reaction.PROTEST, stops[i], 1660)
                2 -> Line(Reaction.POUT, "Now I’m getting angry!", 1910)
                else -> Line(Reaction.LAUGH, laughs[i], 2040).also { round++ }
            }
        return line
    }

    companion object {
        private val giggles =
            arrayOf("Ha ha! That tickles!", "Hee hee! My cheeks!", "Oh! That tickles!")
        private val stops =
            arrayOf("Hey, don’t do that!", "No more tickles, please!", "Wait! Let me breathe!")
        private val laughs =
            arrayOf("Ha ha! You got me!", "Ha ha, I give up!", "Hee hee! Okay, you win!")
    }
}
