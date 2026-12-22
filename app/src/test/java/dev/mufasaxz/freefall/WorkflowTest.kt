package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class WorkflowTest {
    @Test
    fun deviceControls() {
        assertEquals(
            DeviceControls.Percent("volume", 50),
            DeviceControls.parse("set media volume to fifty percent"),
        )
        assertEquals(
            DeviceControls.Percent("brightness", 46),
            DeviceControls.parse("set the brightness to forty-six percent"),
        )
        assertEquals(
            DeviceControls.Timer(180),
            DeviceControls.parse("set a timer for three minutes"),
        )
        assertEquals("off", (DeviceControls.parse("Turnoff Wi-Fi") as DeviceControls.Panel).desired)
        assertEquals(DeviceControls.Torch(true), DeviceControls.parse("turn on the flashlight"))
        assertEquals(DeviceControls.Torch(false), DeviceControls.parse("switch torch off"))
        assertEquals(
            DeviceControls.Percent("brightness", 42),
            DeviceControls.parse("Set brightness to 42 percent"),
        )
        assertEquals(
            DeviceControls.Percent("volume", 52),
            DeviceControls.parse("set media volume to 52%"),
        )
        assertEquals(DeviceControls.Timer(300), DeviceControls.parse("set a timer for 5 minutes"))
        assertNull(DeviceControls.parse("set brightness to 102"))
        assertNull(DeviceControls.parse("turn on the flashlight then buy something"))
        assertNull(DeviceControls.parse("open Instagram"))
        assertEquals(
            "off",
            (DeviceControls.parse("turn Wi-Fi off") as DeviceControls.Panel).desired,
        )
        assertEquals(
            "on",
            (DeviceControls.parse("turn on Bluetooth") as DeviceControls.Panel).desired,
        )
        assertEquals(
            "wifi",
            (DeviceControls.parse("open wi fi settings") as DeviceControls.Panel).key,
        )
        assertTrue(Commands.remoteAllowed("turn on flashlight"))
        assertFalse(Commands.remoteAllowed("send my password"))
    }

    @Test
    fun appSequences() {
        val flow =
            Workflow.parse("open Photos then tap Albums and scroll down then highlight Summer")!!
        assertEquals("Photos", flow.app)
        assertEquals(
            listOf(Workflow.Tap("Albums"), Workflow.Scroll(true), Workflow.Point("Summer")),
            flow.actions,
        )
        assertEquals(
            listOf(Workflow.Tap("Title"), Workflow.Type("Bread and milk")),
            Workflow.parse("tap Title then type Bread and milk")!!.actions,
        )
        assertNull(Workflow.parse("open Notes then type hello then tap Send"))
        assertNull(Workflow.parse("open app then tap next then pay now"))
        assertNull(Workflow.parse("open Notes" + " then scroll up".repeat(9)))
        assertNull(Workflow.parse("open Notes"))
    }

    @Test
    fun musicAndExplicitAppSwitches() {
        assertEquals(
            "Calculator",
            BackgroundMusic.destination("Keep the music playing and open Calculator."),
        )
        assertEquals(
            "Calendar",
            BackgroundMusic.destination("Open Calendar without pausing my song"),
        )
        assertNull(
            BackgroundMusic.destination("Keep the music playing and open Notes then send it")
        )
        assertNull(BackgroundMusic.destination("Don't keep the music playing and open Calculator"))
        val library = Goal.parse("Open Spotify and go to Your Library")!!
        assertEquals(Goal("Spotify", listOf(Goal.Seek("Your Library"))), library)
        assertEquals("library", Goal.match("Your Library", listOf("home", "library")))
        val plan =
            AppSequence.parse("Open Calculator and tap seven then launch Photos then tap Albums")!!
        assertEquals(
            listOf(
                Workflow("Calculator", listOf(Workflow.Tap("7"))),
                Workflow("Photos", listOf(Workflow.Tap("Albums"))),
            ),
            plan,
        )
        assertEquals(
            Workflow.Tap("seven"),
            Workflow.parse("Open Notes and tap seven")!!.actions.single(),
        )
        assertNull(AppSequence.parse("open Notes then type hello then launch Photos"))
    }

    @Test
    fun suggestOnlyDisplayedNavigation() {
        val goal = Destination.parse("open Maps and go to my saved places")
        assertEquals(Destination("Maps", "my saved places"), goal)
        val controls =
            listOf("Albums", "Menu", "Menu", "Send", "Save", "Next", "Password", "Sign in", "Allow")
                .map { Control(it, clickable = true) }
        val options = Destination.options(controls)
        assertEquals(listOf("albums", "next"), options)
        assertEquals("albums", Destination.exact("Albums tab", options))
        assertEquals("next", Destination.suggestion("2", options))
        listOf("tap 2", "4", "0", "1 and 2", "-1", "allow").forEach {
            assertNull(Destination.suggestion(it, options))
        }
        assertNull(Destination.parse("open Maps and go to delete account"))
    }

    @Test
    fun pairedCamera() {
        assertEquals(
            Capture("Telegram", "my TG"),
            Capture.parse("open camera click pic and send from Telegram that pic to my TG"),
        )
        assertEquals(
            "Second Phone" to "take a picture",
            Commands.route("On my Second Phone, take a picture", listOf("Second Phone")),
        )
        val devices = listOf("Phone", "Second Phone")
        listOf(
                "take a photo from second phone and send it via Telegram to Family",
                "on Second Phone open camera then click a picture and share it via Telegram to Family",
                "take a picture on my second phone then send that pic to Family on Telegram",
            )
            .forEach {
                val (device, request) = Commands.route(Commands.request(it), devices)
                assertEquals("Second Phone", device)
                assertTrue(Commands.remoteAllowed(request))
                assertEquals(Capture("Telegram", "Family"), Capture.parse(request))
            }
        val (peer, photo) = Commands.route("take a photo on Second Phone and send it back", devices)
        assertEquals("Second Phone", peer)
        assertEquals(Capture(returnToPeer = true), Capture.parse(photo))
        assertEquals(
            Capture("Telegram", "my Telegram"),
            Capture.parse("take a photo and send it to my TG"),
        )
        assertNull(Capture.parse("take a photo and send to a stranger"))
        assertFalse(Commands.remoteAllowed("take a photo and publish it"))
        assertEquals(
            "Phone" to "turn off Bluetooth",
            Commands.route("turn off Bluetooth on Phone", devices),
        )
    }
}
