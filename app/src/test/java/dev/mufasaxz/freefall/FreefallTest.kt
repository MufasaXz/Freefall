package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class FreefallTest {
    @Test
    fun chatsKeepTheirIdentityWhenSearchHintDisappears() {
        val search = Control("Study Club", editable = true, top = true, value = "Study Club")
        val row = Control("\u200EGroup. Study Club, 1,214 members", clickable = true, row = 1)
        val child = Control("Study Club", clickable = true, row = 1, top = true)
        val list = listOf(search, row, child)
        assertEquals(1, Page(1, list).resultIndex("Study Club"))
        assertFalse(Page(1, list).inChat("Study Club"))
        assertNull(Page(1, list + row.copy(row = 4)).resultIndex("Study Club"))
        assertNull(Page(1, list).resultIndex("Study"))
        assertNull(Page(1, list.drop(1)).resultIndex("Study Club"))
        assertTrue(Control("Ask Meta AI or Search", clickable = true).searchButton)
        assertTrue(Control("Channel. News · 1.2M subscribers", top = true).title("News"))
        assertTrue(Control("Channel. News, @daily_news", clickable = true).result("@daily_news"))
        assertFalse(Control("News Team", clickable = true).result("News"))
    }

    @Test
    fun shareImageWordOrderAndRecipientChecks() {
        for (raw in
            listOf(
                "send a picture to Rahul on WhatsApp",
                "share an image on WhatsApp to Rahul",
                "open WhatsApp and share a photo with Rahul",
                "send an image from my gallery to Rahul via WhatsApp",
            )) {
            assertEquals(
                raw,
                Commands.FileRequest(true, null, "WhatsApp", "Rahul"),
                Commands.fileRequest(raw),
            )
        }
        assertEquals(
            Commands.FileRequest(true, "Second Phone"),
            Commands.fileRequest("send a photo to Second Phone"),
        )
        val search = Control("Rahul", editable = true, value = "Rahul")
        val row = Control("Rahul", clickable = true)
        assertEquals(1, Page(2, listOf(search, row)).recipientIndex("Rahul"))
        assertNull(Page(2, listOf(search, row, row)).recipientIndex("Rahul"))
        assertNull(
            Page(2, listOf(search, row, row.copy(label = "Rohit", checked = true)))
                .recipientIndex("Rahul")
        )
        assertNull(Page(2, listOf(search, row, Control("Send"))).recipientIndex("Rahul"))
        val preview =
            listOf(
                Control("Rahul", "recipient_name"),
                Control("Add a caption", "caption", editable = true),
                Control("Send", clickable = true),
            )
        assertEquals(2, Page(2, preview).mediaSend("Rahul"))
        assertNull(Page(2, preview).mediaSend("Rahul B"))
        assertNull(Page(2, preview + search).mediaSend("Rahul"))
        assertNull(Page(2, preview.drop(1)).mediaSend("Rahul"))
        assertEquals(
            1,
            Page(2, listOf(search, Control("Channel. Rahul, 23 subscribers"))).chatRow("Rahul"),
        )
        assertEquals(
            Capture("WhatsApp", "Rahul"),
            Capture.parse("take a photo from the back camera and send it to Rahul on WhatsApp"),
        )
        assertEquals(
            Capture("WhatsApp", "Rahul", selfie = true),
            Capture.parse("take a photo using the front camera then share it on WhatsApp to Rahul"),
        )
    }

    @Test
    fun explicitReadAndSocialWorkflows() {
        assertEquals(
            Request.Chat(Apps.TG, "Study", readLatest = true),
            Requests.parse("Open Telegram, search for Study, open it, and read the latest post"),
        )
        assertEquals(
            Request.Chat(Apps.TG, "@daily_news"),
            Requests.parse("open telegram t.me/daily_news"),
        )
        assertEquals(
            Request.Chat(Apps.INSTAGRAM, "rahul", "Hi", true),
            Requests.parse("Open Instagram, find @rahul and send them a message saying Hi"),
        )
        assertEquals(
            Request.Chat(Apps.INSTAGRAM, "rahul"),
            Requests.parse("Open Instagram and find @rahul"),
        )
        assertNull(
            Requests.parse(
                "Open Telegram, search for Study, open it, and read the latest post and send it"
            )
        )
    }

    @Test
    fun gesturesHaveBoundsAndChainingHasExplicitAppBoundaries() {
        assertEquals("double tap", Touch.parse("double tap at 50 240")?.kind)
        assertEquals(670L, Touch.parse("long press 21, 54 for 670 ms")?.ms)
        assertEquals(listOf(10, 450, 10, 50), Touch.parse("swipe from 10 450 to 10 50")?.points)
        assertNotNull(Touch.parse("pinch out at 210 450"))
        assertNull(Touch.parse("tap -12 0"))
        assertNull(Touch.parse("long press 50 123 for 80 ms"))
        assertEquals(
            listOf("Files", "Photos"),
            AppSequence.parse("open Files then tap Downloads then switch to Photos then tap Albums")
                ?.map { it.app },
        )
        assertNull(AppSequence.parse("open Telegram then type hello then switch to Maps"))
        assertNull(AppSequence.parse("open Maps then switch to Files then delete everything"))
    }

    @Test
    fun webNavigationRequiresQueryAndUniqueTitle() {
        val query = Control("Lonavala", editable = true, value = "Lonavala")
        val row = Control("Hill station", clickable = true, link = true)
        val ad = row.copy(label = "Sponsored")
        val plan =
            GoogleRoute.parse("Open Google and search for Lonavala then open the first result")!!
        assertEquals(GoogleRoute("Lonavala", null), plan)
        assertEquals(2, plan.result(Page(5, listOf(query, ad, row))))
        assertNull(plan.result(Page(5, listOf(ad, row))))
        assertNull(plan.copy(title = "Hill station").result(Page(5, listOf(query, row, row))))
        assertNull(GoogleRoute.parse("Open Google and search for Lonavala"))
        assertNull(GoogleRoute.parse("Open Google and search Delhi then open pay now"))
    }

    @Test
    fun localeAndDrawingDestinations() {
        assertEquals("open Telegram", Commands.request("Telegram kholo"))
        assertEquals(
            "open WhatsApp then open Family",
            Commands.request("WhatsApp pe Family open karo"),
        )
        assertEquals("take a photo", Commands.request("camera se ek photo lo"))
        assertFalse(Commands.request("Telegram mat kholo").startsWith("open "))
        assertEquals(
            DrawingRequest("heart", true, destination = "home"),
            DrawingRequest.parse(Commands.request("home screen pe ek heart banao")),
        )
        assertEquals("Telegram", DrawingRequest.parse("draw a smiley on Telegram")?.destination)
        assertNull(DrawingRequest.parse("draw a house on this screen")?.destination)
        assertEquals(
            "open telegram",
            Commands.heard("Hey Free Fall open Telegram", "Freefall", false),
        )
        assertEquals(
            "open telegram",
            Commands.heard("Hey Freefall open Telegram", "Freefall", false),
        )
        assertNull(Commands.heard("Hey Freefall open Telegram", "Nova", false))
        assertEquals(
            "Hey Freefall. Draw a cat.",
            Commands.verifiedPrefix("Day Freefall. Draw a cat.", "Freefall", "hey free fall [unk]"),
        )
        assertEquals(
            "A free fall, open Files.",
            Commands.verifiedPrefix("A free fall, open Files.", "Nova", "hey free fall [unk]"),
        )
    }

    @Test
    fun compoundHinglishAndSplitAppNames() {
        assertEquals("open WhatsApp", Commands.request("open whats app"))
        assertEquals("open WhatsApp", Commands.request("open my what's app"))
        assertEquals("type open whats app", Commands.request("type open whats app"))
        assertEquals(
            Capture("WhatsApp", "Rahul"),
            Capture.parse(
                Commands.request("Camera se ek photo kheecho aur WhatsApp pe Rahul ko bhej do")
            ),
        )
        assertEquals(
            Capture("WhatsApp", "Diya", selfie = true),
            Capture.parse(Commands.request("ek selfie lo aur WhatsApp par Diya ko bhejo")),
        )
        assertNull(Capture.parse(Commands.request("Camera se ek photo mat lo")))
        assertNull(
            Capture.parse(Commands.request("ek photo lo aur WhatsApp pe Rahul ko mat bhejo"))
        )
        assertEquals(
            Request.Chat(Apps.TG, "Study Club", readLatest = true),
            Requests.parse(
                Commands.request("Telegram pe Study Club group kholo aur latest post padho")
            ),
        )
        assertEquals(
            GoogleRoute("Lonavala", null),
            GoogleRoute.parse(
                Commands.request("Google par Lonavala search karo aur pehla result kholo")
            ),
        )
    }

    @Test
    fun shortPickersRequireRecipientEvidenceAndRejectSecondRecipients() {
        val search = Control("Rahul", editable = true, value = "Rahul", top = true)
        val name = Control("Rahul", "contactpicker_row_name", clickable = true, top = true)
        assertEquals(1, Page(2, listOf(search, name)).recipientIndex("Rahul"))
        assertNull(Page(2, listOf(search, name.copy(id = "title"))).recipientIndex("Rahul"))
        val preview =
            listOf(
                Control("Rahul", "recipient_name"),
                Control("Priya", "recipient_name"),
                Control("Add a caption", "caption", editable = true),
                Control("Send", clickable = true),
            )
        assertNull(Page(2, preview).mediaSend("Rahul"))
        assertTrue(Control("Channel. Tech. 62K subscribers", top = true).title("Tech"))
        assertFalse(Control("Channel. Tech. News", top = true).title("Tech"))
    }

    @Test
    fun pairedCameraAndWorkingMemory() {
        val pair =
            Commands.route("click a photo on Phone 2 and share it to Phone 1", listOf("Phone 2"))
        assertEquals("Phone 2", pair.first)
        assertEquals(
            Capture(returnToPeer = true),
            Capture.parse(Commands.returnPhoto(pair.second, "Phone 1")),
        )
        assertFalse(shareable("Your OTP is 123456"))
        assertTrue(shareable("Call at six"))
        val raw = "Copy text from Phone 2 and paste it into Chrome on Phone 1"
        assertEquals(
            "Phone 2" to "Chrome",
            Commands.pullText(raw, "Phone 1", listOf("Phone 2", "Phone 3")),
        )
        assertNull(Commands.pullText(raw, "Phone 3", listOf("Phone 2")))
        assertNull(Commands.pullText(raw.replace("text", "OTP"), "Phone 1", listOf("Phone 2")))
        val state = TaskState.plan("take a photo and share it on WhatsApp to Mum", null)
        assertEquals(4, state.subGoals.size)
        repeat(12) { state.remember("tap $it", "accepted", false) }
        assertEquals(8, state.history.size)
        assertEquals("tap 4", state.history.first().action)
        assertEquals(TaskState.Phase.RECOVER, state.phase)
    }
}
