package dev.mufasaxz.freefall

import android.content.Intent
import android.provider.Settings
import dev.mufasaxz.freefall.control.phoneAnswer
import dev.mufasaxz.freefall.control.phoneShortcut
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HouseRequestTest {
    @Test
    fun settingsRowsBecameRequests() {
        for (s in listOf("take the tour", "show me the tour", "show the guide again", "how do i use this app"))
            assertEquals(s, HouseRequest.TOUR, HouseRequest.parse(s))
        for (s in listOf("open phone tools", "show connected phones", "which devices are connected"))
            assertEquals(s, HouseRequest.DEVICES, HouseRequest.parse(s))
        for (s in listOf("test your voice", "test spoken replies"))
            assertEquals(s, HouseRequest.TEST, HouseRequest.parse(s))
        for (s in listOf("guide mode", "guide", "open maps", "find a tour guide", "play the tour song", "test"))
            assertNull(s, HouseRequest.parse(s))
        for (s in listOf("switch to ultron", "become ultron", "ultron mode", "use the ultron voice", "use a deep voice"))
            assertEquals(s, Persona.ULTRON, HouseRequest.persona(s))
        for (s in listOf("switch back to blu", "bring back blu", "switch to the cute voice"))
            assertEquals(s, Persona.BLU, HouseRequest.persona(s))
        for (s in listOf("use gemini for voice", "play the ultron trailer", "open ultron", "switch to phone 2"))
            assertNull(s, HouseRequest.persona(s))
    }

    @Test
    fun circleToSearchWorksFromWords() {
        for (s in listOf("cts", "circle to search", "circle to search the shirt", "circle this", "search my screen", "identify this", "search what’s on my screen"))
            assertTrue(s, Shopping.parse(s)?.visual == true)
    }

    @Test
    fun deviceShortcutsAnswerDirectly() {
        val app = RuntimeEnvironment.getApplication()
        assertNotNull(phoneAnswer(app, "how much storage is left"))
        assertNotNull(phoneAnswer(app, "android version"))
        assertNull(phoneAnswer(app, "send hello to Sam"))
        val screen = android.content.ComponentName("com.android.settings", "Storage")
        val filter = android.content.IntentFilter(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        filter.addCategory(Intent.CATEGORY_DEFAULT)
        shadowOf(app.packageManager).addActivityIfNotPresent(screen)
        shadowOf(app.packageManager).addIntentFilterForActivity(screen, filter)
        assertEquals(Settings.ACTION_INTERNAL_STORAGE_SETTINGS, phoneShortcut(app, "open storage settings")?.second?.action)
        assertNull(phoneShortcut(app, "play some jazz"))
    }
}
