package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class CommandsTest {
    @Test
    fun wake() {
        assertNull(Commands.heard("open camera", "nova", false))
        assertEquals("open camera", Commands.heard("hey NOVA open camera", "nova", false))
        assertNull(Commands.heard("novato", "nova", false))
        assertEquals("stop", Commands.heard("stop", "nova", false))
        assertEquals("read screen", Commands.heard("free fall read screen", "Freefall", false))
    }

    @Test
    fun device() {
        val names = listOf("Phone", "Second Phone")
        assertEquals(
            "Second Phone" to "open camera",
            Commands.route("open camera on second phone", names),
        )
        assertEquals(
            "Phone" to "type Mixed Case",
            Commands.route("on phone type Mixed Case", names),
        )
        assertEquals(null to "stop", Commands.route("stop", names))
    }

    @Test
    fun stepsAreBounded() {
        assertEquals("Maps" to "tap Search", Commands.twoSteps("Open Maps then tap Search"))
        assertNull(Commands.twoSteps("Open Photos then delete everything"))
        assertNull(Commands.twoSteps("Open Maps then tap search then tap send"))
        assertNull(Commands.twoSteps("Open mail then type yes"))
    }

    @Test
    fun transfersNeedExplicitPeerAndText() {
        val peers = listOf("Studio")
        assertEquals(
            Triple("Studio", "Trip", true),
            Commands.transfer("copy Trip to studio", peers),
        )
        assertEquals(
            Triple("Studio", "Hello", false),
            Commands.transfer("send text Hello to Studio", peers),
        )
        assertNull(Commands.transfer("send text hello to unknown", peers))
        assertNull(Commands.transfer("read screen to studio", peers))
        assertNull(Commands.transfer("copy to studio", peers))
    }

    @Test
    fun boundaries() {
        listOf("Pay now", "Send reply", "Delete account", "Grant access").forEach {
            assertTrue(Commands.sensitive(it))
            assertFalse(Commands.canAutoTap(it))
        }
        assertTrue(Commands.protectedPackage("com.android.permissioncontroller"))
        assertTrue(Commands.remoteAllowed("open camera"))
        listOf("read screen", "tap Send", "read messages", "copy", "swipe down", "confirm")
            .forEach {
                assertFalse(Commands.remoteAllowed(it))
            }
    }

    @Test
    fun localOnly() {
        listOf("127.0.0.1", "192.168.100.256", "8.8.8.8", "host.local", "172.32.0.2").forEach {
            assertFalse(Commands.validInviteHost(it))
        }
        assertTrue(Commands.validInviteHost("192.168.43.1"))
        assertTrue(Commands.validInviteHost("172.20.3.8"))
    }

    @Test
    fun intentIsInferred() {
        assertEquals("open Maps", Commands.request("Can you please launch Maps?"))
        assertEquals("highlight search", Commands.request("Show me where to tap the search"))
        assertEquals("tap Send", Commands.request("Press the Send"))
        assertEquals("connections", Commands.request("Who is connected?"))
        assertEquals("type Are you coming?", Commands.request("type Are you coming?"))
    }

    @Test
    fun connectedNamesWin() {
        assertEquals(
            "Second · Connected   /   Main · Offline",
            Commands.connections(listOf("Second"), listOf("Main", "Second")),
        )
        assertEquals("No phones connected", Commands.connections(emptyList(), emptyList()))
    }

    @Test
    fun shareRoutes() {
        assertEquals(
            Commands.FileRequest(true, "Spare Phone"),
            Commands.fileRequest("send a photo to Spare Phone"),
        )
        assertEquals(
            Commands.FileRequest(false, null),
            Commands.fileRequest("share a file via Quick Share"),
        )
        assertEquals(
            Commands.FileRequest(true, null, "Photos"),
            Commands.fileRequest("share a photo using Photos"),
        )
        assertNull(Commands.fileRequest("send text hello to Spare Phone"))
    }

    @Test
    fun appSearchIsScoped() {
        assertEquals(
            "YouTube" to "piano lessons",
            Commands.appSearch("open YouTube and search for piano lessons"),
        )
        assertEquals("Photos" to "mountains", Commands.appSearch("search for mountains in Photos"))
        assertNull(Commands.appSearch("open Photos then search for family then tap send"))
        assertEquals("type Are you free?", Commands.request("Please type Are you free?"))
    }

    @Test
    fun defaultWakeVariants() {
        for (phrase in
            listOf("hey free full", "free fall", "hey free fal", "freefall", "hey free four")) {
            assertEquals("", Commands.heard(phrase, "Freefall", false))
            assertEquals("open camera", Commands.heard("$phrase open camera", "Freefall", false))
        }
        assertEquals("", Commands.heard("di di", "Freefall", false, "free fall"))
        assertEquals("", Commands.heard("hey skidded", "Freefall", false, "hey free four"))
        assertEquals("", Commands.heard("free divide", "Freefall", false, "free fal eye"))
        assertEquals(
            "",
            Commands.heard("hey free that open camera", "Freefall", false, "hey free fall [unk]"),
        )
        assertEquals("", Commands.heard("hey skidded", "Freefall", false, "hey free fall"))
        assertEquals("", Commands.heard("wrong command", "Freefall", false, "free fall"))
        assertNull(Commands.heard("free falling", "Freefall", false, "free fall"))
        assertNull(Commands.heard("hey sky", "Freefall", false, "hey sky"))
        assertNull(Commands.heard("freefall", "Nova", false, "free fall"))
        assertNull(Commands.heard("hey google", "Freefall", false, "hey [unk]"))
        assertNull(Commands.heard("open camera", "Freefall", false, "[unk]"))
        assertEquals("open camera", Commands.heard("open camera", "Freefall", true))
    }

    @Test
    fun commandRefinement() {
        assertEquals(
            "open camera",
            Commands.refined("", "Hey Freefall, open camera.", "Freefall", true),
        )
        assertEquals(
            "open camera",
            Commands.refined("open camera", "Hey sky dove open camera.", "Freefall", true),
        )
        assertEquals(
            "type hello world",
            Commands.refined("type hello word", "Type hello world.", "Freefall", false),
        )
        assertEquals("tap inbox", Commands.refined("tap inbox", "Tap send.", "Freefall", false))
        assertEquals(
            "ask a question",
            Commands.refined("ask a question", "Ask online about cats.", "Freefall", false),
        )
        assertEquals("", Commands.refined("", "Open a file.", "Freefall", true))
        assertEquals("red dwarf", WebAnswer.topic("What is a red dwarf?"))
        assertEquals("Maps" to "tap search", Commands.twoSteps("open Maps and tap search"))
    }

    @Test
    fun audioBufferIsBoundedAndCleared() {
        val buffer = UtteranceBuffer()
        val chunk = ShortArray(1280)
        for (i in 0 until 203) {
            chunk.fill(i.toShort())
            buffer.add(chunk, chunk.size)
        }
        assertEquals(256000, buffer.copy().size)
        assertEquals(3, buffer.copy().first().toInt())
        assertEquals(202, buffer.copy().last().toInt())
        buffer.clear()
        assertTrue(buffer.copy().isEmpty())
    }
}
