package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class WhatsAppCallTest {
    @Test
    fun conversationalCallsAndPronouns() {
        for (text in
            listOf(
                "go to my WhatsApp search Ashwini and just video call her",
                "Open WhatsApp, find Ashwini then video call her",
                "video call Ashwini on WhatsApp",
                "can you start a video call with Ashwini on WhatsApp",
                "WhatsApp video call Ashwini",
            )) {
            assertEquals(text, WhatsAppCall("ashwini", true), WhatsAppCall.parse(text))
        }
        assertEquals(WhatsAppCall("", true), WhatsAppCall.parse("video call her"))
        assertEquals(
            WhatsAppCall("mira shah", false),
            WhatsAppCall.parse("call Mira Shah on WhatsApp"),
        )
        assertTrue(WhatsAppCall.parse("cut the video call")!!.end)
        assertTrue(WhatsAppCall.parse("hang up")!!.end)
        for (text in
            listOf(
                "do not video call Ali on WhatsApp",
                "why did you call Mira",
                "call Ashwini and Suman on WhatsApp",
                "send a message saying hang up",
                "end the meeting",
            )) assertNull(text, WhatsAppCall.parse(text))
    }

    @Test
    fun exactlyOneButtonOnTheVerifiedChat() {
        val request = WhatsAppCall("Mira", true)
        val title = Control("Mira", "conversation_contact_name", true)
        val entry = Control("", "entry", editable = true)
        val video = Control("Video call", "menuitem_videocall", true, clickable = true)
        val audio = video.copy(label = "Voice call")
        val page = Page(9, listOf(title, entry, audio, video))
        assertEquals(3, request.button(page))
        assertEquals(2, request.copy(video = false).button(page))
        assertNull(request.copy(name = "Meera").button(page))
        assertNull(request.button(Page(9, page.controls + video)))
        assertNull(request.button(Page(9, listOf(video))))
        val finish = WhatsAppCall.parse("hang up")!!
        val end = Control("End call", clickable = true)
        assertNull(finish.button(Page(9, listOf(end))))
        assertEquals(0, finish.button(Page(9, listOf(end, Control("Mute", clickable = true)))))
        assertNull(finish.button(Page(9, page.controls + end)))
    }
}
