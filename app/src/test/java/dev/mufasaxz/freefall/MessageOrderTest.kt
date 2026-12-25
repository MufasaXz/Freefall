package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MessageOrderTest {
    private fun check(to: String, body: String, vararg said: String) {
        for (s in said) {
            val chat = Requests.parse(Commands.request(s)) as? Request.Chat
            assertNotNull(s, chat)
            assertEquals(s, to.lowercase(), chat!!.recipient.lowercase())
            assertEquals(s, body.lowercase(), chat.body.lowercase())
            assertTrue(s, chat.send)
        }
    }

    @Test
    fun theSameMessageWorksInAnyOrder() =
        check(
            "Nova", "hi",
            "open telegram and say hi to Nova",
            "Open Telegram, say hi to Nova.",
            "telegram and say hi to Nova",
            "say hi to Nova on telegram",
            "say hi on telegram to Nova",
            "on telegram say hi to Nova",
            "open telegram and send hi to Nova",
            "open telegram and tell Nova hi",
            "tell Nova hi on telegram",
            "open telegram to Nova say hi",
            "open telegram find Nova and say hi",
            "open telegram and search Nova and say hi to him",
            "Nova ko telegram pe hi bolo",
            "telegram pe Nova ko hi bol do",
            "telegram pe hi bolo Nova ko",
        )

    @Test
    fun longerNamesAndMessagesStayWhole() {
        check("Nova Lane", "I will be late to the office", "open whatsapp and say I will be late to the office to Nova Lane")
        check("Nova Lane", "I'm on my way", "tell Nova Lane on whatsapp that I'm on my way", "open whatsapp and tell Nova Lane I'm on my way")
        check("Nova", "happy birthday", "wish Nova a happy birthday on whatsapp")
        check("Nova", "main nikal gaya", "whatsapp pe Nova ko main nikal gaya bol do")
    }

    @Test
    fun otherRequestsAreNotTurnedIntoMessages() {
        for (s in listOf(
            "open telegram", "open telegram and don't say hi to Nova", "say hi to Nova", "what does say hi mean",
            "open telegram and send a photo to Nova",
        )) assertFalse(s, (Requests.parse(Commands.request(s)) as? Request.Chat)?.send == true)
        val draft = Requests.parse("open telegram and open Nova and type hi") as Request.Chat
        assertFalse(draft.send)
    }

    @Test
    fun aModelMayOnlySortWordsThatWereSaid() {
        val said = "yaar telegram Nova usko bolna hai hi wala message"
        assertTrue(MessageOrder.likely(said))
        assertEquals(
            MessageOrder.Parts("telegram", "Nova", "hi"),
            MessageOrder.accept(said, "```json\n{\"app\":\"telegram\",\"to\":\"Nova\",\"text\":\"hi\"}\n```"),
        )
        for (bad in listOf(null, "{}", "KEEP", "{\"app\":\"telegram\",\"to\":\"Rex\",\"text\":\"hi\"}", "{\"app\":\"telegram\",\"to\":\"Nova\",\"text\":\"hi there\"}"))
            assertNull(bad, MessageOrder.accept(said, bad))
        assertFalse(MessageOrder.likely("open telegram"))
    }

    @Test
    fun aFastAndASlowLineEndUpAtTheSamePace() {
        val words = "I found the file and sent it to your other phone"
        fun line(seconds: Float) = FloatArray((24000 * seconds).toInt()) { .3f * kotlin.math.sin(it * .05f) }
        fun after(seconds: Float) = seconds / Pace.speed(words, line(seconds), 24000, Pace.BLU)
        assertEquals(after(1.6f), after(2.4f), .16f)
        assertTrue(Pace.speed(words, line(1.8f), 24000, Pace.BLU) < 1f)
        assertEquals(1f, Pace.speed("Hi", line(1f), 24000, Pace.BLU))
        assertEquals(1f, Pace.speed(words, FloatArray(24000), 24000, Pace.BLU))
        assertEquals(3, Pace.syllables("नमस्ते"))
    }
}
