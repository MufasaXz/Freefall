package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.control.BluPose
import dev.mufasaxz.freefall.control.BluPose.Reaction
import kotlin.math.hypot
import org.junit.Assert.*
import org.junit.Test

class TickleTest {
    @Test
    fun threeTapsStartTheGameAndTheNextTapAfterAPoutMakesBluLaugh() {
        val game = Tickle()
        repeat(3) { assertFalse(game.tap(it * 2f, false)) }
        assertFalse(game.tap(4.2f, false))
        assertTrue(game.tap(4.4f, false))
        assertEquals(Reaction.GIGGLE, game.next()?.reaction)
        assertNull(game.next())
        repeat(2) { assertTrue(game.tap(4.5f + .2f * it, true)) }
        assertEquals(Reaction.PROTEST, game.next()?.reaction)
        repeat(2) { assertTrue(game.tap(5f + .2f * it, true)) }
        assertEquals(Reaction.POUT, game.next()?.reaction)
        game.finished(10.4f)
        assertTrue(game.tap(11.2f, false))
        assertEquals(Reaction.LAUGH, game.next()?.reaction)
        assertNull(game.next())
        assertFalse(game.tap(13.3f, false))
        assertFalse(game.tap(13.4f, false))
        assertTrue(game.tap(13.55f, false))
        assertNotEquals("Ha ha! That tickles!", game.next()?.words)
        game.reset()
        assertNull(game.next())
        assertFalse(game.tap(13.6f, false))
    }

    @Test
    fun aTapBurstQueuesOnlyOneCycleAndChangesVocalTone() {
        val game = Tickle()
        repeat(30) { game.tap(.01f * it, it >= 3) }
        val cycle = generateSequence { game.next() }.toList()
        assertEquals(Reaction.entries.toList(), cycle.map { it.reaction })
        assertEquals(ReplyTone.GIGGLE, ReplyTone.of(cycle.first().words))
        assertEquals(ReplyTone.POUT, ReplyTone.of(cycle[2].words))
        assertEquals(ReplyTone.GIGGLE, ReplyTone.of(cycle.last().words))
    }

    @Test
    fun bothHandsMoveContinuouslyAndSettleAfterEachGesture() {
        for (move in BluPose.Move.entries) {
            val pose = BluPose()
            var lx = 20f
            var ly = 118f
            var rx = 140f
            var ry = 118f
            val count = (move.seconds * 60).toInt()
            for (frame in 0..count) {
                pose.reset()
                pose.play(move, move.seconds * frame / count)
                val jump =
                    maxOf(
                        hypot(pose.leftX - lx, pose.leftY - ly),
                        hypot(pose.rightX - rx, pose.rightY - ry),
                    )
                assertTrue("$move frame $frame displacement $jump", jump < 9f)
                assertTrue(pose.leftX < pose.rightX)
                lx = pose.leftX
                ly = pose.leftY
                rx = pose.rightX
                ry = pose.rightY
            }
            assertEquals(20f, lx, .01f)
            assertEquals(118f, ly, .01f)
            assertEquals(140f, rx, .01f)
            assertEquals(118f, ry, .01f)
        }
    }

    /** Only Blu is ticklish. The machine threatens, and never says the same thing twice in a row. */
    @Test
    fun theMachineAnswersPokesWithThreats() {
        val game = Tickle(machine = true)
        val said = mutableListOf<String>()
        repeat(3) { round ->
            repeat(8) { game.tap(round * 100f + .2f * it, it >= 3) }
            said += generateSequence { game.next() }.map { it.words }
        }
        assertEquals(Tickle.threats.map { it.first }, said)
        assertTrue(said.none { Regex("(?i)tickl|ha ha|hee|giggl").containsMatchIn(it) })
        assertTrue(Tickle.threats.all { it.second in 3000L..7200L })
    }
}
