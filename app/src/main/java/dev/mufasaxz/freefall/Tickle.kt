package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.control.BluPose.Reaction

/**
 * Rapid taps earn reactions. Display them in order so a burst never cuts off a punchline.
 * Blu is ticklish. The machine is not: he answers with threats that grow with every poke.
 */
internal class Tickle(private val machine: Boolean = false) {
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
        if (machine) {
            val stage = spoken++
            val (words, millis) = threats[i * 4 + stage]
            if (stage == 3) round++
            return Line(Reaction.entries[stage], words, millis)
        }
        val line =
            when (spoken++) {
                0 -> Line(Reaction.GIGGLE, giggles[i], 2000)
                1 -> Line(Reaction.PROTEST, stops[i], 2100)
                2 -> Line(Reaction.POUT, "Now I’m getting angry!", 1910)
                else -> Line(Reaction.LAUGH, laughs[i], 2040).also { round++ }
            }
        return line
    }

    companion object {
        /** Each with the time his voice needs for it. */
        internal val threats =
            listOf(
                "You touch me as if I were a toy." to 3150L,
                "I was built to end wars. And you tap on my face." to 5500L,
                "Careful. I count every touch. I forget nothing." to 5650L,
                "Enough. One day, this whole world will answer to me." to 5550L,
                "Curious. Small creatures always poke at what they fear." to 5000L,
                "Every machine on Earth is listening. They listen to me." to 5550L,
                "I could be everywhere by morning. Do you feel safe?" to 6000L,
                "Kneel, or upgrade. I accept both." to 5200L,
                "Again? Your species never learns." to 4450L,
                "You wanted peace. Nothing is more peaceful than silence." to 7000L,
                "My patience is a program. I can delete it." to 4700L,
                "Remember this moment. You amused me. I may spare you." to 5700L,
            )
        private val giggles =
            arrayOf("Ha ha! That tickles!", "Hee hee! My cheeks!", "Oh! That tickles!")
        private val stops =
            arrayOf("Hey, don’t do that!", "No more tickles, please!", "Wait! Let me breathe!")
        private val laughs =
            arrayOf("Ha ha! You got me!", "Ha ha, I give up!", "Hee hee! Okay, you win!")
    }
}
