package dev.mufasaxz.freefall

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class FlowTest {
    private fun views(root: View): Sequence<View> = sequence {
        yield(root)
        if (root is ViewGroup)
            for (i in 0 until root.childCount) yieldAll(views(root.getChildAt(i)))
    }

    @Test
    fun screenOffDropsTypedTaskWithoutAnActiveMicrophoneSession() {
        val controller = Robolectric.buildActivity(Main::class.java).setup()
        val sky = controller.get().application as Sky
        sky.engine.run("who is connected")
        assertNotNull(sky.engine.task)
        assertNull(sky.session)
        sky.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF))
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNull(sky.engine.task)
        controller.pause().stop().destroy()
    }

    @Test
    fun setupAndControls() {
        val controller = Robolectric.buildActivity(Main::class.java).setup()
        val ui = controller.get()
        val sky = ui.application as Sky
        fun find(label: String) =
            views(ui.window.decorView).filterIsInstance<TextView>().first {
                it.text.startsWith(label)
            }
        find("Continue").performClick()
        assertNotNull(find("Step 1 of 5"))
        assertEquals(2, views(ui.window.decorView).filterIsInstance<CharacterPicker>().single().childCount)
        find("Mute").performClick()
        assertFalse(sky.prefs.getBoolean("setupSpeech", true))
        find("Continue").performClick()
        assertNotNull(find("Step 2 of 5"))
        val countries = views(ui.window.decorView).filterIsInstance<android.widget.ListView>().single()
        countries.performItemClick(countries, Regions.codes.indexOf("IN"), 0L)
        assertTrue(sky.indianEnglish)
        find("Continue").performClick()
        assertNotNull(find("Step 3 of 5"))
        assertTrue(sky.prefs.getString("country", null) in Regions.codes)
        assertNotNull(find("Hear Blu"))
        find("Continue without").performClick()
        assertNotNull(find("Step 4 of 5"))
        assertFalse(sky.prefs.getBoolean("setup", false))
        find("Open Accessibility settings").performClick()
        val guide = org.robolectric.Shadows.shadowOf(ui).nextStartedActivity
        assertEquals(AccessGuide::class.java.name, guide.component!!.className)
        val host = Robolectric.buildActivity(AccessGuide::class.java, guide).setup()
        val tutorial = host.get()
        assertNull(org.robolectric.Shadows.shadowOf(tutorial).nextStartedActivity)
        val content = views(tutorial.window.decorView)
        assertTrue(content.any { it is android.widget.VideoView })
        content.filterIsInstance<TextView>().first { it.text == "Continue" }.performClick()
        assertEquals(
            android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS,
            org.robolectric.Shadows.shadowOf(tutorial).nextStartedActivity.action,
        )
        host.pause().stop().destroy()
        ui.onBackPressedDispatcher.onBackPressed()
        find("Continue without").performClick()
        find("Continue").performClick()
        assertNotNull(find("Step 5 of 5"))
        for (name in ProviderChoice.entries) assertNotNull(find(name.title))
        assertFalse(sky.prefs.getBoolean("setup", false))
        (find("Muse").parent as View).performClick()
        find("Connect Muse").performClick()
        assertNotNull(find("Scan Muse Pair QR"))
        assertTrue(
            ui.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0
        )
        ui.onBackPressedDispatcher.onBackPressed()
        dev.mufasaxz.freefall.control.CloudVoice().connect("offline-test-credential", "gemini-4-hydrogen", false)
        ui.onBackPressedDispatcher.onBackPressed()
        find("Continue").performClick()
        find("Finish setup").performClick()
        find("Skip").performClick()
        dev.mufasaxz.freefall.control.CloudVoice.disconnect()
        assertTrue(sky.prefs.getBoolean("setup", false))
        assertFalse(sky.prefs.getBoolean("handsFree", true))
        views(ui.window.decorView).first { it.contentDescription == "Settings" }.performClick()
        (find("Voice & listening").parent.parent as View).performClick()
        (find("Wake name & phone name").parent.parent as View).performClick()
        (find("Freefall") as EditText).setText("Nova")
        (find("Main Phone") as EditText).setText("Studio")
        find("Save changes").performClick()
        ui.onBackPressedDispatcher.onBackPressed()
        assertEquals("Nova", sky.wake)
        assertEquals("Studio", sky.name)
        assertTrue(views(ui.window.decorView).any { it is BluIntro })
        val labels =
            views(ui.window.decorView)
                .filterIsInstance<TextView>()
                .map { it.text.toString() }
                .toList()
        assertFalse(
            labels.any { it in setOf("Drive", "Act", "Ask", "Sketch studio", "Start listening") }
        )
        assertTrue("Guide" in labels)
        find("Guide").performClick()
        assertNotNull(find(Tour.ASK.title))
        find("Skip").performClick()
        Main::class.java.getDeclaredMethod("chooseMode").apply { isAccessible = true }.invoke(ui)
        assertNotNull(find("Guide me"))
        assertNotNull(find("Do it for me"))
        ui.onBackPressedDispatcher.onBackPressed()
        assertFalse(sky.resources.getBoolean(dev.mufasaxz.freefall.control.R.bool.blu_controls))
        assertFalse("Blu Control" in labels)
        assertFalse("Draw" in labels)
        assertTrue("Phones" in labels)
        sky.engine.run("open blu control")
        assertEquals("Blu Control needs Android 12 or later.", sky.status)
        sky.engine.run("18 × 4")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(1200))
        assertTrue(
            views(ui.window.decorView).filterIsInstance<TextView>().any { it.text.contains("72") }
        )
        if (ui.chatting) ui.onBackPressedDispatcher.onBackPressed()
        val ask =
            views(ui.window.decorView).filterIsInstance<EditText>().first {
                it.hint == "Ask Blu anything"
            }
        ask.setText("Who is connected?")
        ask.dispatchKeyEvent(
            android.view.KeyEvent(
                android.view.KeyEvent.ACTION_DOWN,
                android.view.KeyEvent.KEYCODE_ENTER,
            )
        )
        assertEquals("No phones connected", sky.status)
        assertTrue(ask.text.isEmpty())
        assertFalse(sky.reviews)
        ui.submitVoice("Hey Nova, what is 18 × 4?")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(1200))
        assertTrue(
            views(ui.window.decorView).filterIsInstance<TextView>().any { it.text.contains("72") }
        )
        if (ui.chatting) ui.onBackPressedDispatcher.onBackPressed()
        ask.setText("keep this draft")
        ui.submitVoice("Open camera")
        assertEquals("keep this draft", ask.text.toString())
        assertNull(org.robolectric.Shadows.shadowOf(sky).nextStartedActivity)
        ask.text.clear()
        sky.engine.run("open Bluetooth settings")
        assertEquals(
            android.provider.Settings.ACTION_BLUETOOTH_SETTINGS,
            org.robolectric.Shadows.shadowOf(sky).nextStartedActivity.action,
        )
        sky.engine.run("Who is connected?")
        views(ui.window.decorView)
            .filterIsInstance<TextView>()
            .last { it.text == "Phones" }
            .performClick()
        assertNotNull(find("Scan a code"))
        assertNull(sky.session)
        controller.pause().stop().destroy()
    }

    @Test
    fun listeningLeavesTheScreenEdgesClear() {
        val controller = Robolectric.buildActivity(Main::class.java).setup()
        val ui = controller.get()
        val sky = ui.application as Sky
        val before = (ui.findViewById<View>(android.R.id.content) as android.view.ViewGroup).childCount
        sky.active = true
        sky.syncStatus()
        assertEquals(before, (ui.findViewById<View>(android.R.id.content) as android.view.ViewGroup).childCount)
        sky.active = false
        sky.syncStatus()
        sky.stopListening()
        assertTrue(sky.prefs.getBoolean("voiceStopped", false))
        controller.pause().stop().destroy()
    }

    @Test
    fun appearanceAndYouTubeLinks() {
        val controller = Robolectric.buildActivity(Main::class.java).setup()
        val ui = controller.get()
        val sky = ui.application as Sky
        for (option in listOf("Day", "Night")) {
            sky.prefs.edit().putString("theme", option).commit()
            val colors = ui.palette()
            assertEquals(option.uppercase(), colors.name)
            assertEquals(6, colors.dots.toSet().size)
            assertTrue(
                androidx.core.graphics.ColorUtils.calculateContrast(colors.fg, colors.base) > 7
            )
            assertTrue(
                androidx.core.graphics.ColorUtils.calculateContrast(
                    colors.onAccent,
                    colors.accent,
                ) > 4.5
            )
        }
        sky.engine.run("Open YT and search for PW lecture and open this channel videos")
        assertEquals(
            "PW lecture",
            org.robolectric.Shadows.shadowOf(sky)
                .nextStartedActivity
                .data
                ?.getQueryParameter("search_query"),
        )
        sky.engine.run("Search for science & maths on YouTube")
        assertEquals(
            "science & maths",
            org.robolectric.Shadows.shadowOf(sky)
                .nextStartedActivity
                .data
                ?.getQueryParameter("search_query"),
        )
        controller.pause().stop().destroy()
    }
}
