package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class NamedDownloadTest {
    @Test
    fun namesPeopleAndAppsRemainIndependent() {
        fun check(words: String, file: String, recipient: String, pkg: String) {
            val action = requireNotNull(NamedDownload.parse(words)) { words }
            assertEquals(words, file, action.name)
            assertEquals(words, file, action.share.filename)
            assertEquals(words, recipient, action.share.destination.to)
            assertEquals(words, pkg, action.share.destination.app)
        }
        check(
            "open files and go to download section and share trailnotes file to daniel on WhatsApp",
            "trailnotes",
            "daniel",
            Apps.WA,
        )
        check(
            "Open My Files, then go to the Downloads folder and send Project Final.pdf to Kiran on Telegram.",
            "Project Final.pdf",
            "Kiran",
            Apps.TG,
        )
        check(
            "Open File Manager and go to downloads, select Budget 2026.xlsx and share it via Signal to Asha",
            "Budget 2026.xlsx",
            "Asha",
            "org.thoughtcrime.securesms",
        )
        check(
            "share the file named Field Notes.docx with Neha via Slack",
            "Field Notes.docx",
            "Neha",
            "com.Slack",
        )
        check(
            "send Demo.mp4 from my download section to Maya via WhatsApp Business",
            "Demo.mp4",
            "Maya",
            Apps.BUSINESS,
        )
        check(
            "go to downloads and share Report.pdf on telegram to Team group",
            "Report.pdf",
            "Team",
            Apps.TG,
        )
        check(
            "open files and share Summer Trip.jpg through Messenger to Hamid",
            "Summer Trip.jpg",
            "Hamid",
            "com.facebook.orca",
        )
        check(
            "Share Road to Delhi.pdf with Arun on Signal",
            "Road to Delhi.pdf",
            "Arun",
            "org.thoughtcrime.securesms",
        )
    }

    @Test
    fun partialFileNamesDoNotGuessBetweenMultipleVersions() {
        val versions =
            listOf("TrailNotes-v2.4.0_arm64-v8a.apk" to 1, "TrailNotes-v2.4.1_arm64-v8a.apk" to 2)
        assertEquals(1, NamedDownload.choose("trail notes", versions.take(1)))
        assertEquals(1, NamedDownload.choose("trail nodes", versions.take(1)))
        assertNull(NamedDownload.choose("trail notes", versions))
        assertEquals(
            1,
            NamedDownload.choose("Annual Summary", listOf("Annual Summary (3).pdf" to 1)),
        )
        assertNull(NamedDownload.choose("budget 2025", listOf("budget 2026.pdf" to 1)))
        assertNull(NamedDownload.parse("send hello to Maya on Telegram"))
        assertNull(
            NamedDownload.parse("open files and do not send this invoice.pdf to Amit on WhatsApp")
        )
    }

    @Test
    fun installedSharingAppsNeedOneExactLabel() {
        val command = requireNotNull(NamedDownload.parse("share Report.pdf to Sam on Work Chat"))
        val choice = Launcher("example.work", "Work Chat")
        assertEquals("Sam", command.share.destination.to)
        assertEquals("example.work", command.resolve(listOf(choice))?.destination?.app)
        assertNull(command.resolve(listOf(choice.copy(label = "Work Chat Pro"))))
        assertNull(command.resolve(listOf(choice, choice.copy(pkg = "other.work"))))
    }

    @Test
    fun filteredPickerFindsTheExactNameAmongLongerNames() {
        val query =
            Control(
                "daniel",
                "search_src_text",
                top = true,
                editable = true,
                value = "daniel",
                selected = true,
            )
        val exact = Control("\u200eDaniel", "contactpicker_row_name")
        val rows =
            listOf(
                query,
                Control("Frequently contacted"),
                exact,
                Control("Other contacts"),
                exact.copy(label = "Lena Daniel"),
                exact.copy(label = "Omar Daniel"),
                exact.copy(label = "Daniel Roy"),
                Control("Daniel", "status", clickable = true),
            )
        val picker = Page(4, rows)
        assertTrue(picker.recipientPicker())
        assertEquals(2, picker.recipientIndex("Daniel"))
        val chip = Control("Daniel", "selected_contacts")
        val button = Control("Next", clickable = true)
        assertEquals(rows.size + 1, Page(4, rows + chip + button).mediaNext("Daniel"))
        assertNull(Page(4, rows + chip + button).mediaNext("Daniel Roy"))
        assertNull(Page(4, rows + chip + button + chip.copy(label = "Ravi")).mediaNext("Daniel"))
        assertNull(Page(4, rows + exact).recipientIndex("Daniel"))
        assertNull(Page(4, rows - exact).recipientIndex("Daniel"))
        assertNull(
            Page(4, rows + Control("Omar", "selected_contact_name")).recipientIndex("Daniel")
        )
        assertNull(picker.recipientIndex("Omar"))
    }

    @Test
    fun recipientPickerCanStartBelowTheStatusBarOrInsideASheet() {
        val rows =
            listOf(
                Control(""),
                Control("Back", clickable = true),
                Control("Send to"),
                Control("Ravi", "contact_name", clickable = true),
                Control("Sana", "contact_name", clickable = true),
            )
        val picker = Page(3, rows)
        assertTrue(picker.recipientPicker())
        assertNull(picker.visibleRecipient("Sam"))
        assertNull(Page(3, rows + Control("Ravi", selected = true)).visibleRecipient("Sana"))
        assertNull(Page(3, rows.drop(3)).visibleRecipient("Sana"))
        assertEquals(4, picker.visibleRecipient("Sana"))
        assertTrue(Page(3, listOf(Control("", "contact_picker_toolbar"))).recipientPicker())
        assertTrue(Page(3, listOf(Control("Choose recipient…", "toolbar_title"))).recipientPicker())
        val plain = Control("Nina Lee", clickable = true)
        val sheet = Page(3, rows + plain)
        assertNull(sheet.suggestChat("Nina Lee", false))
        assertEquals(5, sheet.visibleRecipient("Nina Lee"))
        assertNull(Page(3, rows + plain + plain).visibleRecipient("Nina Lee"))
    }

    @Test
    fun pickerCannotBeInferredFromMessageTextOrAButton() {
        val composer = Control("Message", "entry", editable = true)
        assertFalse(Page(3, listOf(Control("Send to", top = true), composer)).recipientPicker())
        assertFalse(
            Page(3, listOf(Control("Send to", "message_text", top = true))).recipientPicker()
        )
        assertFalse(Page(3, listOf(Control("Send to", clickable = true))).recipientPicker())
        assertFalse(Page(3, listOf(Control("Messages"), Control("Send to"))).recipientPicker())
        assertFalse(Page(3, listOf(Control("Send to", editable = true))).recipientPicker())
    }

    @Test
    fun documentPreviewsWithoutCaptionsNeedBothNameAndRecipient() {
        val rows =
            listOf(
                Control("Mira", "recipient_name"),
                Control("Budget.pdf", "document_name"),
                Control("Send file", clickable = true),
            )
        val page = Page(42, rows)
        assertEquals(2, page.mediaSend("Mira", "Budget.pdf"))
        assertNull(page.mediaSend("Mira", "Other.pdf"))
        assertNull(page.mediaSend("John", "Budget.pdf"))
        assertNull(page.mediaSend("Mira"))
        assertNull(Page(42, rows + Control("Two.pdf", "file_name")).mediaSend("Mira", "Budget.pdf"))
    }

    @Test
    fun recordedRequest() {
        val name = "TrailNotes-v2.4.0_arm64-v8a.apk"
        val request =
            requireNotNull(
                NamedDownload.parse(
                    "open files and go to downloads and send $name this file to phone 2"
                )
            )
        assertEquals(name, request.name)
        assertEquals("phone 2", request.share.destination.to)
        assertEquals(name, request.share.filename)
        assertEquals(
            1,
            NamedDownload.choose(
                name,
                listOf(
                    "TrailNotes-v2.4.1_arm64-v8a.apk" to 2,
                    "trail notes v1.11.1 arm64 v8a.apk" to 1,
                ),
            ),
        )
        assertNull(NamedDownload.choose(name, listOf("TrailNotes-v2.4.1_arm64-v8a.apk" to 2)))
    }

    @Test
    fun mistakesAndAmbiguity() {
        assertEquals("Report", NamedDownload.parse("share the file named Report to phone 3")?.name)
        assertEquals(
            1,
            NamedDownload.choose("semseter project.pdf", listOf("Semester Project.pdf" to 1)),
        )
        assertNull(NamedDownload.choose("report.pdf", listOf("report.pdf" to 1, "Report.pdf" to 2)))
        assertNull(NamedDownload.choose("report.pdf", listOf("report.apk" to 1)))
        assertNull(NamedDownload.parse("share ../private.pdf to phone 2"))
        assertNull(NamedDownload.parse("send this file to phone 2"))
        assertNull(NamedDownload.parse("send hi message to daniel"))
    }
}
