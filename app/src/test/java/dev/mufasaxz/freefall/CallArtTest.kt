package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class CallArtTest {
    @Test
    fun countOnlyOneLossPerStableThrow() {
        val score = CallScore()
        repeat(5) { score.update(0, 2) }
        assertEquals(1, score.two)
        repeat(2) { score.update(null, null) }
        repeat(3) { score.update(0, 1) }
        assertEquals(1, score.one)
        repeat(2) { score.update(null, null) }
        repeat(3) { score.update(1, 1) }
        assertEquals(1, score.one)
        assertEquals(1, score.two)
        assertEquals(CallArtMode.GAME, CallArtMode.parse("play rock paper scissors"))
        assertEquals(
            CallArtMode.CLOWN,
            CallArtMode.parse("draw joker face on their face on screen"),
        )
        assertNull(CallArtMode.parse("how do you play rock paper scissors"))
    }
}
