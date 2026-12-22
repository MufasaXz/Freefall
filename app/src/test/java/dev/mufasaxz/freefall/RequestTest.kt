package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class RequestTest {
    private fun parse(s: String) = Requests.parse(Commands.request(s))

    @Test
    fun appsAndLauncherAliases() {
        val names =
            listOf(
                "Termius",
                "BitChord",
                "FocusForge",
                "PhonePe",
                "Instagram",
                "WhatsApp",
                "WhatsApp Business",
                "YouTube",
                "Payback 3",
            )
        val apps = names.map { Launcher(it, it) } + Launcher("Termius", "Termius", "other")
        val spoken =
            listOf(
                "terminus",
                "bit cord",
                "focus forge",
                "phone pay",
                "insta",
                "what’s app",
                "whats app business",
                "Y T",
                "payback three",
            )
        spoken.zip(names).forEach { (name, label) ->
            assertEquals(name, label, Apps.matches(name, apps).single().label)
        }
        assertEquals("Instagram", Apps.matches("Instagrm", apps).single().label)
        assertTrue(Apps.matches("Instagrm", apps, false).isEmpty())
        assertTrue(Apps.matches("Whats", apps).size == 2)
        assertTrue(Apps.matches("TG", apps).isEmpty())
        assertTrue(Apps.matches("Instagram and delete everything", apps).isEmpty())
    }

    @Test
    fun searchAndVideos() {
        assertEquals(
            Request.Youtube("PW lecture", "PW lecture", true),
            parse("please open YT and search for PW lecture and open this channel videos"),
        )
        assertEquals(
            Request.Youtube("Physics Wallah", "Physics Wallah", true),
            parse("Open Physics Wallah channel videos on YouTube"),
        )
        assertEquals(Request.Youtube("piano"), parse("search for piano on YouTube"))
        assertEquals(Request.Youtube("gardening"), parse("Open you tube then search gardening"))
    }

    @Test
    fun chatRoutes() {
        assertEquals(
            Request.Chat(Apps.TG, "Physics"),
            parse("open telegram and find the Physics channel"),
        )
        assertEquals(
            Request.Chat(Apps.WA, "Family", "Dinner at eight", true),
            parse("open WhatsApp and send a message to the Family group saying Dinner at eight"),
        )
        assertEquals(
            Request.Chat(Apps.BUSINESS, "Class", "Hello"),
            parse("open WhatsApp Business then open Class group and type Hello"),
        )
        assertEquals(
            Request.Chat(Apps.TG, "Study", "Hi there", true),
            parse("send Hi there to Study on telegram"),
        )
        assertEquals(
            Request.Chat(Apps.WA, "Team", "Hello", true),
            parse("send a message to Team on WhatsApp saying Hello"),
        )
        assertEquals(
            Request.Chat(Apps.WA, "Family", "Hello", true),
            parse("open WhatsApp and search for Family and open it then type Hello and send it"),
        )
        assertNull(parse("open Telegram then delete all"))
        assertNull(parse("open WhatsApp and send"))
        assertNull(parse("open WhatsApp and tap send"))
    }

    @Test
    fun media() {
        assertEquals(
            Request.Photo(true),
            parse(
                "open camera and click a picture and go to files and share this file by Quick Share"
            ),
        )
        assertEquals(Request.Photo(false), parse("take a picture"))
        assertEquals(Request.QuickFile, parse("go to files and share this file via Quick Share"))
        assertNull(parse("take a picture and upload it to the internet"))
    }

    @Test
    fun voice() {
        assertTrue(Commands.verifyWake("guide i've opened term yes", "Freefall", "free fall [unk]"))
        assertFalse(Commands.verifyWake("free falling is fun", "Freefall", "free fall [unk]"))
        assertFalse(Commands.verifyWake("guide i've opened term yes", "Nova", "free fall [unk]"))
        assertEquals(
            "open termius",
            Commands.refined("open time yes", "Freefal, open Termius.", "Freefall", true),
        )
        assertEquals(
            "open telegram and find the physics channel",
            Commands.refined(
                "open tell a gram and find physic",
                "Hey Freefall, open Telegram and find the physics channel.",
                "Freefall",
                true,
            ),
        )
        assertEquals(
            "open maps",
            Commands.refined(
                "open maps",
                "Freefall open WhatsApp and send a message to Joe saying hello",
                "Freefall",
                true,
            ),
        )
    }

    @Test
    fun revalidateDraftAndRecipient() {
        val command = Request.Chat(Apps.WA, "Study", "Hello", true)
        val title = Control("Study", "conversation_contact_name", top = true)
        val field = Control("Hello", "entry", editable = true, value = "Hello")
        val button = Control("Send", "send", clickable = true)
        fun check(vararg controls: Control) = Page(42, controls.toList()).sendButton(command, 42)
        assertEquals(2, check(title, field, button))
        assertNull(check(title.copy(label = "Study Partners"), field, button))
        assertNull(check(title.copy(top = false), field, button))
        assertNull(check(title, field.copy(value = "Hi"), button))
        assertNull(check(title, field, button, button))
        assertNull(check(title, field, button.copy(id = "send_money")))
        assertNull(check(title, field, button, Control("Search", "search", editable = true)))
        assertNull(Page(43, listOf(title, field, button)).sendButton(command, 42))
        assertNull(
            Page(42, listOf(title, field, button)).sendButton(command.copy(send = false), 42)
        )
    }
}
