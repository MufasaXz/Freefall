package dev.mufasaxz.freefall

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Names here are arbitrary. No person, channel or file has its own rule in the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EverydayRequestTest {
    private val people = listOf("Zoya", "Uncle Raj", "মা", "José", "Team Alpha", "dr. okafor", "@night_owl7")

    private fun chat(words: String) = Requests.parse(Commands.request(words)) as? Request.Chat

    @Test
    fun messagesReachWhoeverIsNamed() {
        val apps =
            mapOf(
                "whatsapp" to Apps.WA,
                "telegram" to Apps.TG,
                "instagram" to Apps.INSTAGRAM,
                "snapchat" to "com.snapchat.android",
                "signal" to "org.thoughtcrime.securesms",
            )
        for (person in people) for ((app, pkg) in apps) {
            for (words in
                listOf("send hello to $person on $app", "message $person on $app: hello")) {
                val chat = chat(words)
                assertEquals(words, pkg, chat?.pkg)
                assertEquals(words, person.lowercase(), chat?.recipient?.lowercase())
                assertEquals(words, "hello", chat?.body)
                assertTrue(words, chat!!.send)
            }
        }
    }

    @Test
    fun searchingFirstThenSendingToThemKeepsTheBodyClean() {
        for (person in people) for (them in listOf("him", "her", "them", "this person")) {
            val words = "go to telegram and search $person and send good night to $them"
            val chat = chat(words)
            assertEquals(words, person.lowercase(), chat?.recipient?.lowercase())
            assertEquals(words, "good night", chat?.body)
        }
        assertEquals("@a_b", chat("open telegram and search this username @a_b and send hi to him")?.recipient)
        // The same words inside an ordinary message stay.
        assertEquals("give it to him", chat("send give it to him to Zoya on whatsapp")?.body)
    }

    @Test
    fun searchPromptsAreRecognisedByShape() {
        for (prompt in
            listOf(
                "Ask Meta AI or Search",
                "Search…",
                "Search or start a new chat",
                "Search chats, contacts and messages",
                "Search in Telegram",
                "Ask Copilot or search",
            ))
            assertTrue(prompt, SearchPrompt.matches(prompt, true))
        assertFalse(SearchPrompt.matches("Search", false))
        for (typed in listOf("Zoya", "research group", "ask mum", "Searchlight Films"))
            assertFalse(typed, SearchPrompt.matches(typed, false))
    }

    @Test
    fun nicknamesAndFirstNamesAreSuggestions() {
        assertTrue(Names.partOf("priya", "Priya Sharma Office"))
        assertTrue(Names.partOf("sharma", "Priya Sharma"))
        assertTrue(Names.partOf("moham", "Mohammed"))
        assertFalse(Names.partOf("an", "Anita"))
        assertFalse(Names.partOf("priya", "Priyanka's Mum".take(3)))
        assertFalse(Names.partOf("rahim", "Karim"))
    }

    private fun row(name: String, id: String = "contact_name") = Control(name, id, clickable = true)

    @Test
    fun aChatWinsOverAMessageThatRepeatsItsName() {
        val query = Control("omar", "search", editable = true, value = "omar", top = true)
        val page =
            Page(1, listOf(query, Control("Chats"), row("Omar"), Control("Messages"), row("Omar")))
        assertEquals(2, page.chatRow("omar"))
        assertEquals(2, page.chatChoices("omar", true).single().index)
        val two = Page(1, listOf(query, row("Omar Farooq"), row("Omar Aziz")))
        assertEquals(2, two.chatChoices("omar", true).size)
    }

    @Test
    fun oneOfSeveralCanBeSpoken() {
        val rows = listOf("Omar Farooq", "Omar Aziz", "Omar Office")
        assertEquals(1, Choice.spoken("the second one", rows))
        assertEquals(0, Choice.spoken("first", rows))
        assertEquals(2, Choice.spoken("office", rows))
        assertEquals(2, Choice.spoken("the last one", rows))
        assertEquals(-1, Choice.spoken("cancel", rows))
        assertNull(Choice.spoken("omar", rows))
        assertNull(Choice.spoken("fourth", rows))
    }

    @Test
    fun youtubePlaysOpensAndSearches() {
        fun yt(words: String) = Requests.parse(Commands.request(words)) as? Request.Youtube
        for (thing in listOf("rain sounds", "how to tie a tie", "Marques Brownlee")) {
            assertEquals(Request.Youtube(thing, play = true), yt("play $thing on youtube"))
            assertEquals(Request.Youtube(thing, play = true), yt("open youtube and play $thing"))
            assertEquals(Request.Youtube(thing), yt("search $thing on youtube"))
            assertEquals(Request.Youtube(thing, thing), yt("open $thing channel on youtube"))
            assertEquals(
                Request.Youtube(thing, thing, true, true),
                yt("open youtube and play the latest video of $thing"),
            )
        }
        assertEquals(
            Request.Youtube("rain sounds", play = true),
            yt("open youtube and search rain sounds and play the first video"),
        )
        assertNull(yt("play it on youtube"))
    }

    @Test
    fun newTabsAndSites() {
        for (words in
            listOf(
                "open a new tab in chrome",
                "open new tab",
                "open chrome and open a new tab",
                "new tab",
                "create another tab in chrome",
            ))
            assertEquals(words, listOf(BrowserTask.Site.GOOGLE), BrowserTask.parse(words)?.sites)
        assertEquals("https://example.org", BrowserTask.parse("open example.org in chrome")?.link)
        assertTrue(
            BrowserTask.parse("search train times in a new tab")!!.link!!.contains("q=train")
        )
        assertNull(BrowserTask.parse("open the tab bar"))
    }

    @Test
    fun levelsInOrdinaryWords() {
        fun up(words: String, kind: String) {
            val value = DeviceControls.parse(words) as? DeviceControls.Adjust
            assertNotNull(words, value)
            assertTrue(words, value!!.kind.endsWith(kind) && value.delta > 0)
        }
        fun down(words: String, kind: String) {
            val value = DeviceControls.parse(words) as? DeviceControls.Adjust
            assertNotNull(words, value)
            assertTrue(words, value!!.kind.endsWith(kind) && value.delta < 0)
        }
        up("turn the volume up a bit", "volume")
        up("volume thoda badhao", "volume")
        up("increase the brightness please", "brightness")
        down("turn the volume down a little", "volume")
        down("brightness kam karo", "brightness")
        down("volume kam kar do", "volume")
        assertEquals(100, (DeviceControls.parse("full brightness") as DeviceControls.Percent).value)
        assertEquals(0, (DeviceControls.parse("mute the sound") as DeviceControls.Percent).value)
    }

    @Test
    fun playbackWords() {
        fun key(words: String) = (DeviceControls.parse(words) as? DeviceControls.Playback)?.key
        for (words in listOf("pause the video", "pause youtube", "pause the music", "stop playing the song"))
            assertEquals(words, KeyEvent.KEYCODE_MEDIA_PAUSE, key(words))
        for (words in listOf("play the video", "resume", "resume the song", "continue playing the video", "play"))
            assertEquals(words, KeyEvent.KEYCODE_MEDIA_PLAY, key(words))
        assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, key("next video"))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PREVIOUS, key("previous song"))
        assertNull(key("stop it"))
        assertNull(key("play the crown"))
    }

    @Test
    fun questionsForBluAreNotMessages() {
        val installed = { name: String -> name.lowercase() in setOf("kettle mart", "sparkgram") }
        for (app in listOf("WhatsApp", "Telegram"))
            for (words in listOf(
                "tell me what is new on $app",
                "tell me who messaged me on $app",
                "tell me if I have messages on $app",
                "tell me how many messages I have on $app",
                "tell us what is new on $app",
                "ask me when I get a message on $app",
                "ask who is online on $app",
                "open $app and tell me what is new",
            )) assertNull(words, Requests.parse(words))
        for (words in listOf(
            "tell me what is new on Sparkgram",
            "tell me what is the price of a mug on Kettle Mart",
            "tell me how to sell on Kettle Mart",
            "ask you what is new on Sparkgram",
            "say hi to me on Sparkgram",
            "ask Blu what is new on Sparkgram",
        )) assertNull(words, Errand.parse(words, installed))
        for (words in listOf("tell Mira I am late on WhatsApp", "open WhatsApp and tell Mira I am late")) {
            val chat = Requests.parse(words) as Request.Chat
            assertEquals(words, "Mira" to "I am late", chat.recipient to chat.body)
            assertTrue(words, chat.send)
        }
        assertEquals(ClickTask.Search("Mira"), Errand.parse("tell Mira I am late on Sparkgram", installed)!!.steps[1])
    }
}
