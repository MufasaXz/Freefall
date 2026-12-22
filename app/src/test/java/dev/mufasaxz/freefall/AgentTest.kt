package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class AgentTest {
    @Test
    fun unrelatedAppsUseTheSameSteps() {
        assertEquals(
            Goal("Gallery", listOf(Goal.Seek("Library"), Goal.Seek("Landscapes"))),
            Goal.parse("In Gallery go to Library then choose Landscapes"),
        )
        assertEquals(
            Goal(
                "Field Book",
                listOf(
                    Goal.Seek("Projects"),
                    Goal.Fill("Title", "April draft"),
                    Goal.Fill("Location", "London"),
                ),
            ),
            Goal.parse(
                "Open Field Book and go to Projects then fill Title with April draft then enter London into the Location field"
            ),
        )
        assertEquals(
            Goal(
                null,
                listOf(
                    Goal.Seek("Catalog"),
                    Goal.Search("chairs"),
                    Goal.Scroll(true),
                    Goal.Seek("Oak"),
                ),
            ),
            Goal.parse("Select Catalog then search for chairs then scroll down then choose Oak"),
        )
        assertNull(Goal.parse("Open Field Book and remove all entries"))
        assertNull(Goal.parse("Select Add then enter password"))
        assertNull(Goal.parse("Select Catalog" + " then scroll down".repeat(10)))
    }

    @Test
    fun namesAreGroundedInVisibleUniqueControls() {
        val choices =
            Destination.options(
                listOf("Gallery", "Search", "My Library", "Pay", "PIN", "Log in", "Search").map {
                    Control(it, clickable = true)
                }
            )
        assertEquals(listOf("gallery", "my library"), choices)
        assertEquals("my library", Goal.match("the Library tab", choices))
        assertNull(Goal.match("library", choices + "library"))
        assertNull(Goal.related("old catalog", listOf("catalog pages", "catalog items")))
        assertEquals("catalog", Goal.related("old catalog", listOf("profile", "catalog")))
        val fields =
            listOf(
                Control("", editable = true, hint = "Title"),
                Control("", editable = true, hint = "Location"),
                Control("", editable = true, hint = "Password"),
                Control("", editable = true, hint = "Comment", value = "Existing"),
            )
        val page = Page(1, fields)
        assertNull(Goal.fieldIndex(page, null))
        assertEquals(1, Goal.fieldIndex(page, "Location"))
        assertNull(Goal.fieldIndex(page, "password"))
        assertNull(Goal.fieldIndex(page, "Comment"))
        assertNull(Goal.fieldIndex(Page(1, fields + fields.first()), "Title"))
    }

    @Test
    fun dictationAndSendAreDistinct() {
        assertEquals(
            Dictation("How are you?", true),
            Dictation.parse("Type How are you? and send it"),
        )
        assertEquals(Dictation("I will call", false), Dictation.parse("reply I will call"))
        assertEquals(
            "I'm on the way, see you tomorrow",
            Dictation.polish("im on teh way , see you tomorow"),
        )
        assertEquals("I am on my way", Dictation.polish("am on my way"))
        val one = "Type can we meet after class and send the message."
        assertEquals(
            Dictation("can we meet after class", true),
            Dictation.parse(
                Commands.refined(
                    "type can we meet after class and send the message",
                    "$one $one",
                    "Freefall",
                    false,
                )
            ),
        )
        assertFalse(
            Dictation.parse(
                    Commands.refined("type hello", "Type hello and send", "Freefall", false)
                )!!
                .send
        )
        assertTrue(Dictation.requiresReview("Hi", true, null))
        assertFalse(Dictation.requiresReview("Hi", false, "type hi and send"))
        assertTrue(Dictation.requiresReview("Hi", false, "type bye and send"))
        assertTrue(Dictation.requiresReview("Hi", false, "type hi"))
        assertTrue(Dictation.requiresReview("Code 445512", false, null))
        assertTrue(
            Dictation.requiresReview(
                "Hi",
                false,
                "Open WhatsApp and send a message to Pat saying Hi",
                "Sam",
            )
        )
    }

    @Test
    fun chatMustBeUnambiguousAndUnchanged() {
        val message = Request.Chat(Apps.WA, "Studio", "Hi", true)
        assertEquals(
            message,
            Requests.parse("Open WhatsApp and open Studio then type Hi and send it"),
        )
        val controls =
            listOf(
                Control("Studio", "conversation_contact_name", top = true),
                Control("Hi", "entry", editable = true, value = "Hi"),
                Control("Send message", "send", clickable = true),
            )
        val page = Page(5, controls)
        assertEquals("Studio", page.currentTitle())
        assertEquals(2, page.sendButton(message, 5))
        assertNull(page.sendButton(message, 8))
        assertNull(page.sendButton(message.copy(body = "Bye"), 5))
        assertNull(Page(5, controls + controls.last()).sendButton(message, 5))
        assertNull(Page(5, controls + controls.first()).currentTitle())
        assertNull(Page(5, controls.drop(1)).currentTitle())
    }

    @Test
    fun photoAndTouchMorph() {
        for (request in
            listOf(
                "click a picture",
                "click photo",
                "snap a photograph now",
                "open camera then click a picture",
            )) assertEquals(Capture(), Capture.parse(Commands.request(request)))
        val scenes = ParticleScenes()
        for (i in ParticleScenes.Scene.entries.indices) {
            val before = scenes.frame(3f, 0f, 0f, i + .9999f).copyOf()
            val after = scenes.frame(3f, 0f, 0f, i + 1f)
            assertTrue(before.indices.all { k -> kotlin.math.abs(before[k] - after[k]) < .002f })
        }
    }

    @Test
    fun composeRequestsFromUserSuppliedValues() {
        assertEquals(
            Goal(
                "Field Book",
                listOf(Goal.Seek("Projects"), Goal.Fill("Title", "April"), Goal.Seek("Grid", true)),
            ),
            Goal.parse(
                "Use Field Book to open Projects then fill Title with April then turn on Grid"
            ),
        )
        assertEquals(
            Goal(null, listOf(Goal.Seek("Sort"), Goal.Seek("Date"))),
            Goal.parse("Sort the results by Date"),
        )
        assertEquals(
            Goal(null, listOf(Goal.Seek("New folder"), Goal.Fill(null, "Drawings"))),
            Goal.parse("Create a folder named Drawings"),
        )
        assertEquals(
            Goal(null, listOf(Goal.Seek("Compact mode", false))),
            Goal.parse("Switch Compact mode off"),
        )
        assertNull(Goal.parse("Use Field Book to enable payments then enter a password"))
    }

    @Test
    fun uncertainSendAlwaysNeedsReview() {
        val spoken = "type hello and sent the message"
        val interpreted =
            Commands.refined(spoken, "Type hello and send the message.", "Freefall", false)
        assertEquals(Dictation("hello", true), Dictation.parse(interpreted))
        assertTrue(Dictation.requiresReview("Hello", false, spoken))
    }

    @Test
    fun modelCanOnlySelectBoundedVisibleActions() {
        val page =
            Page(
                2,
                listOf(
                    Control("", editable = true, hint = "City"),
                    Control("", editable = true, hint = "Password"),
                    Control("", editable = true, hint = "Message"),
                    Control("", editable = true, hint = "Name", value = "Filled"),
                ),
            )
        val proposals = Proposal.options(page, "Look for Paris", listOf("browse"), true, false)
        assertEquals(
            listOf(Proposal.Open("browse"), Proposal.More, Proposal.Write(0, "City", "Paris")),
            proposals,
        )
        assertEquals(proposals.last(), Proposal.parse("3", proposals))
        for (reply in listOf("0", "4", "-1", "2 3", "enter other value", "tap 1")) assertNull(
            Proposal.parse(reply, proposals)
        )
        assertTrue(Proposal.options(page, "Look for 123456", emptyList(), false, false).isEmpty())
    }
}
