package dev.mufasaxz.skydive

import org.junit.Assert.*
import org.junit.Test

class ConversationTest {
    @Test
    fun punctuationAndRestartsInChatCommands() {
        for (phrase in
            listOf(
                "open telegram , open repo channel and send write hey and send iy",
                "Open Telegram, open repo channel, write hey, then send it",
                "Open telegram,open repo channel and write hey and send",
                "open tg then open repo channel and send write hey and send it",
                "open telegram and open repo channel and type hey and send it",
            )) assertEquals(phrase, Request.Chat(Apps.TG, "repo", "hey", true), parse(phrase))
        assertEquals(
            Request.Chat(Apps.TG, "repo", "write tomorrow", true),
            parse("open telegram and open repo channel and send write tomorrow"),
        )
        assertEquals(
            Request.Chat(Apps.TG, "repo", "Hey, I'm here", false),
            parse("open telegram , open repo channel and write Hey, I'm here"),
        )
    }

    private fun parse(text: String) = Requests.parse(Commands.request(text))

    @Test
    fun bothRecordedCommandsUseTheChatWorkflow() {
        assertEquals(
            Request.Chat(Apps.WA, "bhai", "hello"),
            parse("open whatsapp app and write hello to bhai"),
        )
        assertEquals(
            Request.Chat(Apps.TG, "Repo", "hello", true),
            parse("open telegram and send hello message in Repo channel"),
        )
        assertEquals(
            Request.Chat(Apps.TG, "Repo", "Hello", true),
            parse("opne telegrma and send Hello msg in Repo channel"),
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
        assertNull(parse("open Telegram and send hello message in Repo channel then delete all"))
    }

    @Test
    fun exactFirstAndSimilarTitlesAreOnlySuggestions() {
        val near = Control("Bhaiya", id = "contact_name", clickable = true)
        val message = Control("Bhai", id = "message_text", clickable = true)
        val exact = Control("BHAI", id = "contact_name", clickable = true)
        assertFalse(Page(1, listOf(near, message)).suggestChat("bhai", false)!!.exact)
        assertTrue(Page(1, listOf(near, message, exact)).suggestChat("bhai", false)!!.exact)
        assertNull(Page(1, listOf(near, near.copy(label = "Bhaiyya"))).suggestChat("bhai", false))
        assertNull(Page(1, listOf(message)).suggestChat("bhai", false))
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
