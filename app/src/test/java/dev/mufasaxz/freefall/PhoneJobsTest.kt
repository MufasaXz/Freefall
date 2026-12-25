package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhoneJobsTest {
    private val two = listOf("Phone 2", "Phone 3")

    private fun jobs(text: String, phones: List<String> = two, names: Map<String, String> = emptyMap()) =
        PhoneJob.parse(text, phones, names)

    @Test
    fun eachPhoneGetsItsOwnJob() {
        val expected = listOf(PhoneJob("open Maps", listOf("Phone 2"), false), PhoneJob("open Clock", listOf("Phone 3"), false))
        assertEquals(expected, jobs("open Maps on Phone 2 and open Clock on Phone 3"))
        assertEquals(expected, jobs("open Maps on phone two, meanwhile open Clock on phone three."))
        assertEquals(expected, jobs("on Phone 2 open Maps and on Phone 3 open Clock"))
        assertEquals(expected, jobs("open Maps on Phone 2 and Clock on Phone 3"))
        assertEquals(
            listOf(PhoneJob("draw a lantern", listOf("Phone 2"), false), PhoneJob("draw a boat", emptyList(), true)),
            jobs("draw a lantern on Phone 2 and a boat here"),
        )
    }

    @Test
    fun oneJobCanRunEverywhere() {
        assertEquals(listOf(PhoneJob("open Clock", two, true)), jobs("open Clock on all phones"))
        assertEquals(listOf(PhoneJob("open Clock", two, true)), jobs("open Clock on all my screens"))
        assertEquals(listOf(PhoneJob("draw a lantern", two, true)), jobs("draw a lantern on all three phones"))
        assertEquals(listOf(PhoneJob("draw a lantern", two, false)), jobs("draw a lantern on both phones"))
        assertEquals(listOf(PhoneJob("draw a lantern", two, false)), jobs("draw a lantern on Phone 2 and Phone 3"))
        assertEquals(
            listOf(PhoneJob("open Clock", listOf("Phone 2"), true)),
            jobs("open Clock on both phones", listOf("Phone 2")),
        )
    }

    @Test
    fun writingReachesTheOtherScreen() {
        assertEquals(listOf(PhoneJob("write good evening on the screen", listOf("Phone 2"), false)), jobs("write good evening on Phone 2"))
        assertEquals(
            listOf(PhoneJob("write good evening on the screen", listOf("Kitchen"), false)),
            jobs("write good evening on Kitchen's screen", listOf("Kitchen")),
        )
        val sent = jobs("write good evening on all phones")!!.single().command
        assertTrue(DrawingRequest.parse(sent)!!.writing)
        assertEquals("good evening", DrawingRequest.parse(sent)!!.idea)
    }

    @Test
    fun messagesOrdinaryRequestsAndUnknownPhonesAreLeftAlone() {
        for (text in listOf(
            "open Maps on Phone 2",
            "open Maps",
            "write I am on Phone 2",
            "write call me on Phone 2",
            "message Orin saying the map is on Phone 2 and the clock is on Phone 3",
            "find the budget on Phone 2 and share it on Phone 3",
            "open Maps on Phone 2 and open Clock on Phone 2",
            "open Maps on Phone 2 and then zoom in",
            "open Maps on Phone 2 and delete everything on Phone 3",
        )) assertNull(text, jobs(text))
        assertNull(jobs("open Maps on Phone 2 and open Clock on Phone 3", listOf("Phone 2")))
        assertNull(jobs("open Clock on all phones", emptyList()))
    }
}
