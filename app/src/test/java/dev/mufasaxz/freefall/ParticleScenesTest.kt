package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class ParticleScenesTest {
    @Test
    fun allScenesStayInBounds() {
        val scenes = ParticleScenes()
        for (step in 0..470) {
            val frame = scenes.frame(step / 10f, 0f, 0f)
            assertEquals(ParticleScenes.COUNT * 3, frame.size)
            for (i in 0 until ParticleScenes.COUNT) {
                assertTrue(frame[3 * i] in -1.35f..1.35f)
                assertTrue(frame[3 * i + 1] in -1.2f..1.2f)
            }
        }
        val quiet = scenes.frame(3f, 1f, 0f).copyOf()
        val loud = scenes.frame(3f, 1f, 1f)
        assertTrue(quiet.indices.any { kotlin.math.abs(loud[it] - quiet[it]) > .2f })
    }
}
