package dev.mufasaxz.skydive

import org.junit.Assert.*
import org.junit.Test

class BluTest {
    @Test
    fun followingTheGroupAcrossTurns() {
        val command = Request.Chat(Apps.TG, "Study Club", "Meet at six?", true)
        for (raw in
            listOf(
                "Kindly open Telegram then open the Study Club group then type Meet at six? and send it",
                "Open tell a gram app and find group called Study Club then write Meet at six? then tap send",
                "Open Telegram, open Study Club grp and type a message saying Meet at six? then send the msg",
            )) assertEquals(raw, command, Requests.parse(Commands.request(raw)))
        assertEquals(
            command,
            Requests.inMessenger("open Study Club group and type Meet at six? and send it", Apps.TG),
        )
        assertNull(Requests.inMessenger("open Maps", Apps.TG))
        assertNull(Requests.inMessenger("open the Study Club group", "com.example.unknown"))
        assertNull(Requests.parse("open telegram and send a message to Family"))
        assertNull(Requests.parse("open telegram then open Study Club then send"))
        assertEquals(
            Request.Chat(Apps.TG, "Study Club", "Meet at six?"),
            Requests.parse("Open Telegram and open Study Club group then write Meet at six?"),
        )
    }

    @Test
    fun chatGuards() {
        val header = Control("Study Club, 23 members, 2 online", "chat_title", top = true)
        val input = Control("Hi", editable = true, hint = "Write a message…", value = "Hi")
        val send = Control("Send", clickable = true)
        val msg = Request.Chat(Apps.TG, "Study Club", "Hi", true)
        val controls = listOf(header, input, send)
        assertTrue(Control("Group. Study Club, 23 members", clickable = true).result("Study Club"))
        assertFalse(
            Control("Group. Study Club B, 23 members", clickable = true).result("Study Club")
        )
        assertEquals(2, Page(91, controls).sendButton(msg, 91))
        assertNull(Page(91, controls + header).sendButton(msg, 91))
        assertNull(Page(92, controls).sendButton(msg, 91))
        assertNull(Page(91, controls).sendButton(msg.copy(body = "Bye"), 91))
        assertFalse(header.copy(label = "Study Club, Staff").title("Study Club"))
        assertTrue(Control("Search chats", clickable = true).searchButton)
        assertFalse(Control("Search chats").searchButton)
    }

    @Test
    fun captureInstructions() {
        for (command in
            listOf(
                "open camera app then click one picture",
                "open camera and click my pic please",
                "click a photograph",
                "take a photo now",
                "open camera and click a pic",
                "open the camera and click on the picture",
            )) assertEquals(command, Capture(), Capture.parse(Commands.request(command)))
        assertEquals(Capture(selfie = true), Capture.parse("open camera then click a selfie"))
        assertNull(Capture.parse("click a selfie and upload it"))
        assertEquals(Capture(previewOnly = true), Capture.parse("open camera"))
        assertNull(Capture.parse("click on the picture"))
    }

    @Test
    fun pairedDirections() {
        val devices = setOf("Studio", "Main Phone")
        assertEquals(
            "Studio" to "open telegram",
            Commands.route("ask Studio to launch telegram", devices),
        )
        assertEquals(
            "Studio" to "open camera",
            Commands.route("open camera on my other phone", setOf("Studio")),
        )
        assertEquals(
            "Studio" to "open camera",
            Commands.route("tell my other phone to open camera", setOf("Studio")),
        )
        assertNull(Commands.route("open Telegram on my other phone", devices).first)
        assertNull(Commands.route("open camera on my other phone", emptyList()).first)
        assertNull(Commands.route("ask Studio Pro to open camera", devices).first)
        assertFalse(Commands.remoteAllowed("use blu to send money"))
    }

    @Test
    fun wakeAndLocalTools() {
        assertEquals("open telegram", Commands.heard("hey blue open telegram", "Blu", false))
        assertNull(Commands.heard("blue open telegram", "Nova", false))
        assertEquals("open camera", Commands.heard("hey sky dive open camera", "Skydive", false))
        assertTrue(dev.freedive.localAnswer("18 × 4")!!.contains("72"))
        assertNotNull(dev.freedive.localAnswer("5 miles to km"))
        assertNull(dev.freedive.localAnswer("open camera then take a selfie"))
    }

    @Test
    fun bluWakeIsBoundToTheChosenName() {
        assertEquals("", Commands.heard("hey blu", "Skydive", false))
        assertEquals("open telegram", Commands.heard("hey blue open telegram", "Skydive", false))
        assertNull(Commands.heard("blue open telegram", "Skydive", false))
        assertNull(Commands.heard("hey blew open telegram", "Blu", false))
        assertNull(Commands.heard("hey blue", "Nova", false))
        assertTrue(Commands.verifyWake("hey blew open telegram", "Blu", ""))
        assertTrue(Commands.verifyWake("hey blew", "Skydive", ""))
        assertTrue(Commands.verifyWake("you open maps", "Skydive", "hey blue [unk]"))
        assertFalse(Commands.verifyWake("the sky is blue", "Skydive", "sky blue [unk]"))
        assertFalse(Commands.verifyWake("you open maps", "Nova", "hey blue [unk]"))
        assertEquals(
            "Hey blue open Maps",
            Commands.verifiedPrefix("A blue open Maps", "Blu", "hey blue [unk]"),
        )
        assertEquals("A blue shirt", Commands.verifiedPrefix("A blue shirt", "Blu", "[unk] blue"))
        assertEquals(
            "Hey Skydive, open Maps",
            Commands.verifiedPrefix("A Skydive, open Maps", "Skydive", "hey sky dive [unk]"),
        )
        assertFalse(Commands.verifyWake("hey blew open telegram", "Nova", ""))
        assertTrue(Commands.verifiedBluGreeting("hey blew", "Hey Blue!", "Skydive"))
        assertFalse(Commands.verifiedBluGreeting("hey blew", "I'm blue.", "Skydive"))
        assertFalse(Commands.verifiedBluGreeting("hey blew", "Hey Blu", "Nova"))
        assertEquals(
            "open telegram",
            Commands.refined("", "Hey Blue, OpenTelegram.", "Skydive", true),
        )
        assertEquals("", Commands.refined("", "Open Telegram.", "Blu", true))
        assertEquals("open maps", Commands.heard("open maps", "Skydive", true))
    }

    @Test
    fun uncertainCaptureRequiresReviewAndNeverAddsSharing() {
        val corrected = "Hey Skydive, take a selfie."
        fun proposal(first: String) = Commands.cameraSuggestion(first, corrected, "Skydive", true)
        assertEquals("take a selfie", proposal("take a selfish"))
        assertEquals("take a selfie", proposal("texas chelsea"))
        for (first in
            listOf(
                "take a photo",
                "cancel",
                "don't take a selfie",
                "no picture",
                "tap search",
                "open camera",
                "type a selfie",
                "set an alarm",
                "call Sam",
                "send a photo",
            )) assertNull(first, proposal(first))
        assertNull(Commands.cameraSuggestion("take a selfish", corrected, "Nova", true))
        assertNull(Commands.cameraSuggestion("take a selfish", corrected, "Skydive", false))
        assertNull(
            Commands.cameraSuggestion(
                "take a selfish",
                "Hey Blu, take a picture and send it back.",
                "Skydive",
                true,
            )
        )
        assertEquals("take a photo", Commands.refined("take a photo", corrected, "Skydive", true))
        assertEquals(
            "take a photo",
            Commands.refined(
                "take a photo",
                "Hey Skydive, take a photo and share it via Telegram.",
                "Skydive",
                true,
            ),
        )
    }

    @Test
    fun entranceOvershootsAndSettles() {
        assertEquals(0f, Arrival.rise(.25f), .001f)
        assertTrue(Arrival.rise(1.93f) > 1.07f)
        assertEquals(1f, Arrival.rise(2.7f), .002f)
        assertTrue(Arrival.blink(2.33f) < .2f)
        assertEquals(1f, Arrival.blink(1.5f), .001f)
    }
}
