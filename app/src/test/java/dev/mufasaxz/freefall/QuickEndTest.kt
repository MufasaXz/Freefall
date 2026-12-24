package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuickEndTest {
    @Test
    fun finishedCommandsStartSoonerAndUnfinishedOnesAreLeftAlone() {
        for (s in listOf("increase volume", "turn on the flashlight", "go home", "scroll down",
            "type lo-fi beats and search", "open message and type hi and send", "follow this user"))
            assertEquals(s, QuickEnd.SHORT, QuickEnd.wait(s))
        for (s in listOf("open YouTube", "click on Library then click on Albums"))
            assertEquals(s, QuickEnd.LONG, QuickEnd.wait(s))
        for (s in listOf("", "open", "open YouTube and", "click on", "send a message to Maya saying I am",
            "message Maya hello", "type see you at", "click on Compose then type hello", "why is the sky blue",
            "find my budget on phone")) assertNull(s, QuickEnd.wait(s))
    }

    @Test
    fun understandingARequestTakesNoVisibleTime() {
        val requests = listOf("click on Library then click on Albums", "increase volume",
            "send a message to Maya on WhatsApp saying I am on my way", "find my budget and share it",
            "search Nova Lane on Instagram and follow this user", "why is the sky blue")
        fun pass() = requests.forEach {
            ClickTask.parse(it); DeviceControls.parse(it); Requests.parse(it); PhoneTask.allowed(it); QuickEnd.wait(it)
        }
        repeat(3) { pass() }
        val start = System.nanoTime()
        repeat(20) { pass() }
        val each = (System.nanoTime() - start) / 1e6 / 20 / requests.size
        println("parse ms per request: $each")
        assertTrue("$each ms", each < 25)
    }
}
