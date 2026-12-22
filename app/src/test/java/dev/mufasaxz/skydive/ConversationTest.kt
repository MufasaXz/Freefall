package dev.mufasaxz.skydive

import org.junit.Assert.*
import org.junit.Test

class ConversationTest {
    @Test
    fun punctuationAndRestartsInChatCommands() {
        for (phrase in
            listOf(
                "open telegram , open tides channel and send write hey and send iy",
                "Open Telegram, open tides channel, write hey, then send it",
                "Open telegram,open tides channel and write hey and send",
                "open tg then open tides channel and send write hey and send it",
                "open telegram and open tides channel and type hey and send it",
            )) assertEquals(phrase, Request.Chat(Apps.TG, "tides", "hey", true), parse(phrase))
        assertEquals(
            Request.Chat(Apps.TG, "tides", "write tomorrow", true),
            parse("open telegram and open tides channel and send write tomorrow"),
        )
        assertEquals(
            Request.Chat(Apps.TG, "tides", "Hey, I'm here", false),
            parse("open telegram , open tides channel and write Hey, I'm here"),
        )
    }

    private fun parse(text: String) = Requests.parse(Commands.request(text))

    @Test
    fun bothRecordedCommandsUseTheChatWorkflow() {
        assertEquals(
            Request.Chat(Apps.WA, "dani", "hello"),
            parse("open whatsapp app and write hello to dani"),
        )
        assertEquals(
            Request.Chat(Apps.TG, "Tides", "hello", true),
            parse("open telegram and send hello message in Tides channel"),
        )
        assertEquals(
            Request.Chat(Apps.TG, "Tides", "Hello", true),
            parse("opne telegrma and send Hello msg in Tides channel"),
        )
        assertEquals(
            Request.Chat(Apps.WA, "Mira", "Call me", true),
            parse("Open WhatSapp and write Call me to Mira then send it"),
        )
        assertEquals(
            Request.Chat(Apps.WA, "Mira", "Hello", true),
            parse("WhatsApp msg Mira saying Hello"),
        )
        assertEquals(
            Request.Chat(Apps.WA, "Mira", "Hi", true),
            parse("Open WhatsApp and open Mira and msg them Hi"),
        )
        assertEquals(Dictation("Meet at 7", true), Requests.replyToCurrent("msg them Meet at 7"))
        assertNull(Requests.replyToCurrent("send them a photo"))
        assertNull(parse("open WhatsApp and send a message to Mira"))
        assertNull(parse("open Telegram and send hello message in Tides channel then delete all"))
    }

    @Test
    fun exactFirstAndSimilarTitlesAreOnlySuggestions() {
        val near = Control("Daniel", id = "contact_name", clickable = true)
        val message = Control("Dani", id = "message_text", clickable = true)
        val exact = Control("DANI", id = "contact_name", clickable = true)
        assertFalse(Page(1, listOf(near, message)).suggestChat("dani", false)!!.exact)
        assertTrue(Page(1, listOf(near, message, exact)).suggestChat("dani", false)!!.exact)
        assertNull(Page(1, listOf(near, near.copy(label = "Danielle"))).suggestChat("dani", false))
        assertNull(Page(1, listOf(message)).suggestChat("dani", false))
        assertNull(Page(1, listOf(near.copy(label = "Group 2"))).suggestChat("Group 3", false))
        assertFalse(
            Page(1, listOf(near.copy(label = "Cricket"))).suggestChat("crikcet", false)!!.exact
        )
    }

    @Test
    fun similarLaunchesPreferExactAndHandleTranspositions() {
        val names = listOf(Launcher("one", "Spotify"), Launcher("two", "Calendar"))
        assertEquals("one", Apps.matches("SPOTFIY", names).single().pkg)
        assertEquals("two", Apps.matches("Xalendar", names).single().pkg)
        assertEquals(2, Apps.matches("calenddr", names + Launcher("three", "Calendxr")).size)
        assertTrue(Apps.matches("cala", names).isEmpty())
    }
}
