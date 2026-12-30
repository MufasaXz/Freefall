package dev.mufasaxz.freefall.control

import java.util.Collections
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class FirstAnswerTest {
    private val asked = Collections.synchronizedList(mutableListOf<String>())
    private val ended = Collections.synchronizedList(mutableListOf<String>())

    /** A model that answers after [millis], or fails when [error] is set. */
    private fun model(name: String, millis: Long, error: Exception? = null): FirstAnswer.Attempt<String> {
        asked += name
        val hung = CountDownLatch(1)
        return FirstAnswer.Attempt({
            if (hung.await(millis, TimeUnit.MILLISECONDS)) throw java.io.IOException("Canceled")
            error?.let { throw it }
            "from $name"
        }, { ended += name; hung.countDown() })
    }

    private fun ask(models: Map<String, () -> FirstAnswer.Attempt<String>>, gap: Long = 150, late: (String, Long) -> Unit = { _, _ -> }, alive: () -> Boolean = { true }) =
        FirstAnswer.of(models.keys.toList(), gap, alive, { it is java.io.IOException }, late) { models.getValue(it)() }

    @Test
    fun aQuickModelIsNotDisturbed() {
        assertEquals("from a", ask(mapOf("a" to { model("a", 20) }, "b" to { model("b", 20) })))
        assertEquals(listOf("a"), asked)
        assertTrue(ended.isEmpty())
    }

    @Test
    fun aSilentModelGetsCompanyAndTheFirstAnswerCounts() {
        val began = System.nanoTime()
        val overtaken = mutableListOf<String>()
        assertEquals("from b", ask(mapOf("a" to { model("a", 8000) }, "b" to { model("b", 30) }), late = { name, spent -> if (spent >= 150) overtaken += name }))
        assertTrue((System.nanoTime() - began) / 1_000_000 < 1500)
        assertEquals(listOf("a"), ended)
        assertEquals(listOf("a"), overtaken)
    }

    @Test
    fun aFailureBringsTheNextModelAtOnce() {
        val began = System.nanoTime()
        assertEquals("from c", ask(mapOf("a" to { model("a", 5, java.io.IOException()) }, "b" to { model("b", 5, java.io.IOException()) }, "c" to { model("c", 5) }), gap = 5000))
        assertTrue((System.nanoTime() - began) / 1_000_000 < 1500)
    }

    @Test
    fun aWrongKeyIsNotTriedElsewhere() {
        val wrong = IllegalArgumentException("key")
        assertSame(wrong, assertThrows(IllegalArgumentException::class.java) { ask(mapOf("a" to { model("a", 5, wrong) }, "b" to { model("b", 5) })) })
        assertEquals(listOf("a"), asked)
    }

    @Test
    fun stoppingHangsUpOnEveryModel() {
        val until = System.nanoTime() + 400_000_000
        assertThrows(CancellationException::class.java) { ask(mapOf("a" to { model("a", 8000) }, "b" to { model("b", 8000) }), alive = { System.nanoTime() < until }) }
        assertEquals(listOf("a", "b"), ended.sorted())
    }

    @Test
    fun smallTalkIsBriefAndRealWorkIsNot() {
        for (said in listOf("hello", "tell me a joke", "who won the match yesterday", "what should I cook today")) assertTrue(said, ChatRequest.brief(said))
        for (said in listOf("solve x^2 = 4", "explain how lightning forms", "write a poem about rain", "derive the lens formula", "compare these two phones")) assertFalse(said, ChatRequest.brief(said))
    }
}
