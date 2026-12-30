package dev.mufasaxz.freefall.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AgentProofTest {
    private fun screen(vararg rows: Pair<String, Boolean?>) = ControlScreen("dev.example", 4, rows.mapIndexed { i, (label, checked) ->
        ControlTarget(label, ControlNode("0.$i", i, "View", null, null), 5, 10 + 100 * i, 600, 100 + 100 * i)
            .copy(clickable = true, checked = checked)
    }).forAgent("Tests")

    @Test fun aSwitchThatReadsTheOtherWayIsNotDone() {
        for (goal in listOf("turn on dark theme", "enable the dark theme", "switch dark theme on", "dark theme on karo", "dark theme चालू करो")) {
            assertEquals(goal, "Dark theme is still off. The goal turns it on.", screen("Dark theme" to false, "Wi-Fi" to true).against(goal))
            assertNull(goal, screen("Dark theme" to true, "Wi-Fi" to false).against(goal))
        }
        for (goal in listOf("turn off Wi-Fi", "turn the wifi off", "wifi band karo", "disable wi-fi")) {
            assertNotNull(goal, screen("Wi-Fi" to true, "Bluetooth" to false).against(goal))
            assertNull(goal, screen("Wi-Fi" to false, "Bluetooth" to true).against(goal))
        }
    }

    @Test fun unclearSwitchesAreLeftAlone() {
        val rows = screen("Wi-Fi" to false, "Bluetooth" to true, "Show notifications on lock screen" to false)
        for (goal in listOf("turn on the lights", "check whether Wi-Fi is on", "turn off Wi-Fi and turn on Bluetooth", "open Bluetooth")) {
            assertNull(goal, rows.against(goal))
        }
        assertNull(screen("Email" to false, "Email" to true).against("turn on email"))
    }

    @Test fun aPlayerShowsWhetherItPlays() {
        assertNotNull(screen("Play video" to null).against("play the newest kettle video"))
        assertNull(screen("Pause video" to null).against("play the newest kettle video"))
        assertNotNull(screen("Pause" to null).against("pause the song"))
        assertNull(screen("Play" to null).against("pause the song"))
        for (goal in listOf("open Play Store and find a compass", "open my playlist", "tap play", "find a compass on Google Play")) {
            assertNull(goal, screen("Play" to null).against(goal))
        }
        // Rows of a list can offer Play while the bar at the bottom plays.
        assertNull(screen("Play" to null, "Pause" to null).against("play lo-fi"))
    }
}
