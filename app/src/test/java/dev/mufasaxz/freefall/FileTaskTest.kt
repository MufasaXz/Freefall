package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.FileTask.Action.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FileTaskTest {
    private val names = listOf("trailnotes", "tax return", "wedding card", "invoice_44", "Ünal cv")

    private fun parse(words: String) = FileTask.parse(words) { it.equals("Kitchen Tablet", true) }

    private fun check(words: String, name: String, action: FileTask.Action, from: String?, route: String?) {
        val task = parse(words)
        assertNotNull(words, task)
        assertEquals(words, name, task!!.name)
        assertEquals(words, action, task.action)
        assertEquals(words, from, task.from?.lowercase())
        assertEquals(words, route, task.route)
        assertTrue(words, task.sure)
    }

    @Test
    fun aPartialNameIsEnough() {
        for (n in names) {
            check("go to files and share $n", n, SHARE, null, null)
            check("find this file $n", n, FIND, null, null)
            check("find the file named $n", n, FIND, null, null)
            check("search for $n in my downloads", n, FIND, null, null)
            check("search my documents for $n", n, FIND, null, null)
            check("open the file $n", n, OPEN, null, null)
            check("find the $n file and open it", n, OPEN, null, null)
            check("go to file and share this file $n to Sam on whatsapp", n, SHARE, null, "to Sam on whatsapp")
            check("open files, find $n and send it to Sam on telegram", n, SHARE, null, "to Sam on telegram")
            check("share $n to phone 2", n, SHARE, null, "to phone 2")
        }
        check("share Road to Delhi.pdf to Sam on signal", "Road to Delhi.pdf", SHARE, null, "to Sam on signal")
    }

    @Test
    fun filesOnAnotherPhone() {
        for (n in names) {
            check("find $n on phone 2 and share it on main phone", n, SHARE, "phone 2", "on main phone")
            check("find this file $n on phone 2 and send it to phone 3", n, SHARE, "phone 2", "to phone 3")
            check("find file $n on phone 2 and share it to main phone and phone 3", n, SHARE, "phone 2", "to main phone and phone 3")
            check("get $n from phone 2", n, FIND, "phone 2", null)
            check("send $n from phone 2 to phone 3", n, SHARE, "phone 2", "to phone 3")
            check("get $n from Kitchen Tablet", n, FIND, "kitchen tablet", null)
        }
    }

    @Test
    fun otherRequestsAreLeftAlone() {
        for (words in
            listOf(
                "send hi to Sam on whatsapp",
                "send this message to Sam on telegram",
                "find Sam on instagram",
                "search lofi on youtube",
                "open youtube",
                "open camera",
                "share my location with Sam",
                "find Sam and send hi to him",
                "share a photo to Sam",
                "send this file to phone 2",
                "get me a taxi",
                "show me the news",
                "open youtube on phone 2",
                "find settings on phone 2",
                "find ../secret and share it",
            )) assertFalse(words, parse(words)?.sure == true)
    }

    private fun places(route: String?, source: String?) =
        FilePlaces.parse(
            route,
            source,
            listOf("Phone 2", "Phone 3"),
            { it.equals("main phone", true) },
            { name -> listOf("Phone 2", "Phone 3").firstOrNull { it.equals(name, true) } },
        )

    @Test
    fun destinations() {
        assertEquals(FilePlaces(here = true), places("on main phone", "Phone 2"))
        assertEquals(FilePlaces(setOf("Phone 3")), places("to phone 3", "Phone 2"))
        assertEquals(FilePlaces(setOf("Phone 3"), true), places("to main phone and phone 3", "Phone 2"))
        assertEquals(FilePlaces(setOf("Phone 3"), true), places("to both", "Phone 2"))
        assertEquals(FilePlaces(setOf("Phone 2", "Phone 3")), places("to both phones", null))
        assertEquals(FilePlaces(here = true), places(null, "Phone 2"))
        assertEquals("to Sam on whatsapp", places("to Sam on whatsapp", null).app)
        assertEquals("other phone", places("to the other phone", null).missing)
    }

    private fun file(name: String, folder: String = "Download/", at: Long = 1) =
        FileFinder.Found(name, folder, 10 + at, at, null, null)

    private fun find(words: String, vararg files: String) =
        FileFinder.rank(FileTask(words, FIND), files.mapIndexed { i, n -> file(n, at = i + 1L) }.asSequence())
            .map { it.name }

    @Test
    fun namesMatchTheWaySomeoneSaysThem() {
        val noise = arrayOf("holiday.jpg", "notes.txt", "WhatsApp Image 2026-01-02.jpg")
        assertEquals(listOf("TrailNotes-v2.4.0_arm64-v8a.apk"), find("trailnotes", "TrailNotes-v2.4.0_arm64-v8a.apk", *noise))
        assertEquals(listOf("TrailNotes-v2.4.0_arm64-v8a.apk"), find("trail notes", "TrailNotes-v2.4.0_arm64-v8a.apk", *noise))
        assertEquals(listOf("MyTaxReturn_2025.pdf"), find("tax return", "MyTaxReturn_2025.pdf", *noise))
        assertEquals(listOf("Sam_Resume_Final.docx"), find("resume", "Sam_Resume_Final.docx", *noise))
        assertEquals(listOf("Budget.xlsx"), find("budget", "Budget.xlsx", "Budget 2024.xlsx", *noise))
        assertEquals(2, find("report", "Report A.pdf", "Report B.pdf", *noise).size)
        assertEquals(emptyList<String>(), find("report.pdf", "report.apk", *noise))
        assertEquals(emptyList<String>(), find("passport", *noise))
        val typo = FileFinder.rank(FileTask("semseter", FIND), sequenceOf(file("Semester Plan.pdf")))
        assertEquals(1, typo.size)
        assertNull("A guess is shown first", FileFinder.certain(FileTask("semseter", FIND), typo))
        val pdf = FileTask("report", FIND, kind = FileTask.Kind.PDF)
        assertEquals(
            listOf("report.pdf"),
            FileFinder.rank(pdf, sequenceOf(file("report.pdf"), file("report.docx"))).map { it.name },
        )
    }

    @Test
    fun similarPhotoRequests() {
        fun similar(words: String) = SimilarPhotos.parse(words)
        assertEquals(
            SimilarPhotos(null, "to Sam on whatsapp"),
            similar("send similar pics from gallery to Sam on whatsapp"),
        )
        assertEquals(
            SimilarPhotos(5, "to Asha on telegram"),
            similar("find 5 similar photos from my gallery and send them to Asha on telegram"),
        )
        assertEquals(
            SimilarPhotos(null, "to phone 2"),
            similar("share photos like this from my gallery to phone 2"),
        )
        assertEquals(SimilarPhotos(null, null), similar("find similar pictures in my gallery"))
        assertEquals(
            SimilarPhotos(null, "to Sam on instagram"),
            similar("go to gallery and send matching pictures to Sam on instagram"),
        )
        for (words in listOf("find similar products", "find similar photos", "send this photo to Sam on whatsapp", "show me similar shoes"))
            assertNull(words, similar(words))
        assertEquals(1f, PhotoMatcher.similarity(floatArrayOf(1f, 2f), floatArrayOf(2f, 4f)), .001f)
        assertEquals(0f, PhotoMatcher.similarity(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)), .001f)
    }

    @Test
    fun mailAndFollowUpActionsAreNotFileSearches() {
        for (text in
            listOf(
                "Find emails from Ravi and delete them",
                "find the invoice and archive it",
                "find my notes and reply to Anna",
            )) assertNull(text, FileTask.parse(text))
        assertEquals(FileTask.Action.SHARE, FileTask.parse("find my invoice and share it")?.action)
    }
}
