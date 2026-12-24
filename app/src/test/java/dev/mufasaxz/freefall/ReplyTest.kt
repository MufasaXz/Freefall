package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReplyTest {
    @Test
    fun answersAreToldApartFromNewRequests() {
        for ((said, name) in mapOf("Albums" to "Albums", "no, I said Albums." to "Albums",
            "it's called Nova Lane" to "Nova Lane", "click on Open settings" to "Open settings",
            "try Maya Rao instead" to "Maya Rao"))
            assertEquals(said, Reply.Kind.NAME to name, Reply.read(said))
        assertEquals(Reply.Kind.RETRY, Reply.read("try again").first)
        assertEquals(Reply.Kind.SKIP, Reply.read("skip it").first)
        for (s in listOf("stop", "cancel", "open Maps", "call Maya", "what time is it", "click on Library then click on Albums"))
            assertEquals(s, Reply.Kind.OTHER, Reply.read(s).first)
    }

    @Test
    fun onlyTheMissingNameChanges() {
        assertEquals("send hi to Maya Rao on Telegram", Reply.amend("send hi to Maia on Telegram", "maia", "Maya Rao"))
        assertNull(Reply.amend("send Sam to Sam", "Sam", "Samir"))
        assertNull(Reply.amend("open the notes", "Maps", "Mail"))
    }

    @Test
    fun aMisheardAppIsAskedForAndTheNextWordsOpenIt() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.engine.run("open Zorblax")
        assertTrue(sky.status, sky.status.contains("Which app should I open?"))
        sky.engine.run("it's called Quuxly")
        assertTrue(sky.status, sky.status.contains("Quuxly") && sky.status.contains("Which app"))
        // A new request is never mistaken for the answer.
        sky.engine.run("18 × 4")
        assertFalse(sky.status, sky.status.contains("Which app"))
    }
}
