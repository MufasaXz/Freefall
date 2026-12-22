package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class ConversationTest {
    @Test
    fun spokenCommandsSeparateTheAppFromTheAction() {
        val telegram = Request.Chat(Apps.TG, "Studio", "Hi", true)
        for (words in
            listOf(
                "Open Telegragm n send msg Hi to Studio channel",
                "Open Telegragm n ssnd msg Hi to Studio channel",
                "Open Telegram. Send a message to Studio channel saying Hi",
                "Open Telegram and send a message in Studio channel: Hi",
                "Open Telegram and send msg to Studio channel, Hi",
                "Open TG and send Hi in Studio",
                "Open Telegram and send a message saying Hi to Studio",
                "Open Telegram, and send Hi to Studio channel.",
                "Open Telegram and go to Studio channel send Hi",
            )) assertEquals(words, telegram, parse(words))
        val whatsapp = Request.Chat(Apps.WA, "Nita", "Meet at 8", true)
        for (words in
            listOf(
                "Open WP n send msg to Nita saying Meet at 8",
                "Open WhatsApp and send a message to Nita: Meet at 8",
                "Open WhatsApp, search for Nita, send Meet at 8",
                "Send a message to Nita on WhatsApp saying Meet at 8",
            )) assertEquals(words, whatsapp, parse(words))
        assertNull(MessageAddress.draft("send a message to Nita on WhatsApp saying Meet at 8"))
        assertEquals("Telegram", Requests.unfinishedChat("open telegragm n ssnd msg"))
        assertNull(Requests.unfinishedChat("open Telegram"))
        assertEquals(Apps.WA, FollowUp.parse("send this message to Nita on WP")?.app)
        assertEquals(
            Apps.WA,
            NamedDownload.parse("share College.pdf to Rani on WP")?.share?.destination?.app,
        )
        assertNull(parse("Open WhatsApp and send a message to Nita"))
        assertNull(parse("Open Telegram and don't send a message to Studio saying Hello"))
    }

    @Test
    fun punctuationAndRestartsInChatCommands() {
        for (phrase in
            listOf(
                "open telegram , open tides channel and send write hey and send iy",
                "open telegram and tides channel and type hey and send",
                "Telegram and tides channel and type hey and send",
                "Open Telegram, open tides channel, write hey, then send it",
                "Open Telegram, open tides channel and msg them hey and send iy.",
                "Open Telegram, open tides channel and send write hey and send iy!",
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

    @Test
    fun impliedChatDestinationNeverBecomesOneLongAppName() {
        val expected = Request.Chat(Apps.TG, "tides", "hello", true)
        assertEquals(expected, parse("open telegram and tides channel and type hello and send"))
        assertEquals(expected, parse("open Telegram then channel tides then type hello and send it"))
        assertEquals(
            Request.Chat(Apps.WA, "Study", "News"),
            parse("Open WhatsApp and Study group and draft News"),
        )
        assertEquals(
            Request.Chat(Apps.TG, "@tides_news", "News"),
            parse("Telegram and @tides_news and type News"),
        )
        assertNull(parse("open Telegram and Maps and type hello and send"))
        assertNull(parse("open Telegram and don't open Study channel and type hello and send"))
    }

    @Test
    fun telegramRowMetadataIsDistinctFromMessagesAndHeaderBadges() {
        val row =
            Control(
                "Channel. Tides. Verified. Muted. 2 new messages. Received today at 8:12. Check this",
                clickable = true,
            )
        assertTrue(row.result("Tides"))
        assertFalse(row.result("Check this"))
        assertTrue(
            row.copy(label = "Group. Study. Received yesterday at 7:00. Tides").result("Study")
        )
        assertFalse(row.copy(label = "Channel. Tides. Daily").result("Tides"))
        val head = Control("Tides, Verified\n5,400 subscribers", top = true)
        val edit = Control("Silent Broadcast", editable = true, hint = "Silent Broadcast")
        assertEquals("Tides", Page(9, listOf(head, edit)).currentTitle())
        assertFalse(head.copy(label = "Tides, Staff\n5,400 subscribers").title("Tides"))
        assertFalse(head.copy(label = "Tides, Verified\nShop now").title("Tides"))
        val field = Control("Tides", editable = true, value = "Tides", top = true)
        assertEquals(
            1,
            Page(9, listOf(field, Control("Tides, @tidesnews, 5,400 subscribers"))).chatRow("tides"),
        )
        assertNull(Page(9, listOf(field, Control("Tides, random content"))).chatRow("tides"))
    }

    @Test
    fun photoPreviewRequiresOneNamedSelectionAndNext() {
        for (command in
            listOf(
                "Open WhatsApp, send a picture to Family grp",
                "Open WhatsApp, then share an image with the Family group",
            )) {
            assertEquals(
                Commands.FileRequest(true, null, "WhatsApp", "Family"),
                Commands.fileRequest(command),
            )
        }
        val name = Control("Family", id = "selected_contact_name")
        val next = Control("Next", clickable = true)
        assertEquals(1, Page(1, listOf(name, next)).mediaNext("Family"))
        assertNull(Page(1, listOf(name, name, next)).mediaNext("Family"))
        assertNull(Page(1, listOf(name, name.copy(label = "Other"), next)).mediaNext("Family"))
        assertNull(Page(1, listOf(name.copy(id = "contact_name"), next)).mediaNext("Family"))
        assertNull(Page(1, listOf(name, next.copy(label = "Send"))).mediaNext("Family"))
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
