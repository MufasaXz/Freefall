package dev.mufasaxz.freefall

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class VoiceChoiceTest {
    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    @Test
    fun settingsOffersThreeVoicesAndRemembersTheChoice() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.prefs.edit().clear().putBoolean("metBlu9", true).putBoolean("setup", true).putBoolean("handsFree", false).commit()
        assertFalse(sky.butler)
        val ui = Robolectric.buildActivity(Main::class.java).setup().get()
        Main::class.java.getDeclaredMethod("showPage", String::class.java).apply { isAccessible = true }.invoke(ui, "listening")
        fun open() {
            var row: View = all(ui.window.decorView).filterIsInstance<TextView>().first { it.text.toString() == "Blu’s voice" }
            while (!row.hasOnClickListeners()) row = row.parent as View
            row.performClick()
        }
        open()
        val list = (ShadowAlertDialog.getLatestAlertDialog()).listView
        assertEquals(3, list.adapter.count)
        list.performItemClick(list.adapter.getView(2, null, list), 2, 2)
        assertTrue(sky.butler)
        assertTrue(all(ui.window.decorView).filterIsInstance<TextView>().any { it.text.toString() == "Butler" })
    }

    @Test
    fun everyFixedLineIsRecordedInEveryVoice() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        val lines = Tour.entries.map { it.voice } + "I didn’t get that. Can you say it another way?"
        for (voice in Recordings.voices) for (line in lines)
            assertTrue("$voice: $line", Recordings.has(sky, voice, line))
        assertFalse(Recordings.has(sky, "cute", "Something new"))
    }
}
