package dev.mufasaxz.freefall

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SettleTest {
    private var now = 0L

    private fun run(limit: Long, done: () -> Boolean) = runBlocking {
        settled(limit, { now += it }, { now }, done)
    }

    @Test
    fun returnsAsSoonAsTheResultAppears() {
        assertTrue(run(740) { now >= 100 })
        assertTrue(now < 200)
    }

    @Test
    fun keepsTheWholeAllowanceForSlowApps() {
        assertTrue(run(740) { now >= 740 })
        assertEquals(740, now)
    }

    @Test
    fun givesUpAtTheLimit() {
        assertFalse(run(600) { false })
        assertEquals(600, now)
    }
}
