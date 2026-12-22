package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class NamedDownloadTest {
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
