package dev.mufasaxz.freefall

import android.graphics.PathMeasure
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawingTest {
    private fun views(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(views(v.getChildAt(i)))
    }

    @Test
    fun galleryHasRealStrokesAndVoiceVariants() {
        for (shape in Markings.gallery) {
            val path = Markings.illustration(shape)
            assertNotNull(shape, path)
            assertTrue(shape, PathMeasure(path, false).length > 0)
        }
        for ((text, expected) in
            mapOf(
                "draw on screen" to "blu",
                "draw something on my screen" to "landscape",
                "Please draw me a picture of a dog on the screen" to "dog",
                "Can you please draw a cat on my phone screen?" to "cat",
                "on my screen, sketch a bird" to "bird",
                "draw a tree and a sun using dots on screen" to "tree and a sun",
                "draw a smiley on this screen" to "smiley",
                "make a sketch of a whale on the screen please" to "whale",
            )) {
            val request = DrawingRequest.parse(Commands.request(text))
            assertEquals(text, DrawingRequest(expected, true), request)
            assertNotNull(text, Markings.illustration(expected))
        }
        for (text in
            listOf(
                "draw a circle around send",
                "draw an arrow to the inbox",
                "circle inbox",
                "write a message to Mum",
                "don't draw a cat",
                "open telegram and type draw me a cat",
                "never sketch a dog",
                "draw the line then stop",
            )) assertNull(text, DrawingRequest.parse(text))
        assertNull(Markings.illustration("a house and something unknown"))
        assertEquals(
            DrawingRequest("Hi Blu", true, true),
            DrawingRequest.parse("write Hi Blu on my screen"),
        )
    }

    @Test
    fun firstRunCanDrawFromTheKeyboardWithoutOptionalPermissions() {
        val controller = Robolectric.buildActivity(Main::class.java).setup()
        val ui = controller.get()
        val sky = ui.application as Sky
        fun buttons() = views(ui.window.decorView).filterIsInstance<android.widget.TextView>()
        fun click(label: String) = buttons().first { it.text.startsWith(label) }.performClick()
        click("Continue")
        click("Continue")
        click("Continue")
        click("Continue without")
        dev.mufasaxz.freefall.control.CloudVoice().connect("offline-test-credential", "gemini-4-hydrogen", false)
        click("Continue")
        click("Finish setup")
        click("Skip")
        dev.mufasaxz.freefall.control.CloudVoice.disconnect()
        val editor = buttons().filterIsInstance<EditText>().single()
        editor.requestFocus()
        editor.setText("Draw a cat on my screen")
        editor.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEND)
        assertTrue(editor.text.isEmpty())
        assertNull(sky.session)
        assertNull(sky.screen)
        val cat = views(ui.window.decorView).filterIsInstance<Edge>().single()
        assertNotNull(cat.illustration)
        assertEquals(
            PathMeasure(Markings.illustration("cat"), false).length,
            PathMeasure(cat.illustration, false).length,
            0.01f,
        )
        editor.setText("Clear")
        editor.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEND)
        assertFalse(views(ui.window.decorView).any { it is Edge })
        editor.setText("Draw a whale")
        views(ui.window.decorView).first { it.contentDescription == "Send request" }.performClick()
        assertTrue(views(ui.window.decorView).any { it is DotSketch })
        controller.pause().stop().destroy()
    }

    @Test
    fun aSceneIsNotMistakenForAnAppAndTheKittenWorksOnBothSurfaces() {
        val request = DrawingRequest.parse("draw a kitten on a windowsill") { false }
        assertEquals("kitten on a windowsill", request?.idea)
        assertNull(request?.destination)
        assertEquals(
            "Telegram",
            DrawingRequest.parse("draw a sleepy kitten on Telegram") { it == "Telegram" }
                ?.destination,
        )
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val ui = host.get()
        val sky = ui.application as Sky
        sky.prefs.edit().putBoolean("setup", true).apply()
        host.newIntent(android.content.Intent().putExtra("page", "home"))
        ui.submitVoice("draw a sleeping kitten with a pink heart")
        val page = views(ui.window.decorView).filterIsInstance<DotSketch>().single()
        assertTrue(page.contentDescription.contains("strokes"))
        assertNotNull(page.export())
        ui.onBackPressedDispatcher.onBackPressed()
        sky.engine.run("draw a kitten on the screen")
        assertTrue(sky.drawing.visible)
        assertTrue(views(ui.window.decorView).any { it is Edge })
        sky.engine.run("clear")
        assertFalse(sky.drawing.visible)
        val rows = SketchExamples.kitten()
        ui.sketch("kitten", strokes = rows.take(2), streaming = true)
        fun save() =
            views(ui.window.decorView).filterIsInstance<android.widget.TextView>().single {
                it.text == "Save PNG"
            }
        assertFalse(save().isEnabled)
        ui.updateSketch(rows, true)
        assertTrue(save().isEnabled)
        host.pause().stop().destroy()
    }

    @Test
    fun externalDrawingSurvivesActivityPauseAndStopsOnClear() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val ui = host.get()
        val sky = ui.application as Sky
        sky.engine.run("draw a heart on my home screen")
        val intent = Shadows.shadowOf(sky).nextStartedActivity
        assertTrue(intent.hasCategory(android.content.Intent.CATEGORY_HOME))
        host.pause()
        Shadows.shadowOf(ui.mainLooper).idleFor(Duration.ofMillis(800))
        assertTrue(sky.drawing.visible)
        assertFalse(views(ui.window.decorView).any { it is Edge })
        sky.engine.run("clear")
        assertFalse(sky.drawing.visible)
        host.stop().destroy()
    }

    @Test
    fun voiceAndKeyboardGoToCanvasOrTouchThroughOverlay() {
        val controller = Robolectric.buildActivity(Main::class.java).setup()
        val ui = controller.get()
        val sky = ui.application as Sky
        sky.prefs.edit().putBoolean("setup", true).apply()
        controller.newIntent(android.content.Intent().putExtra("page", "home"))
        fun edges() = views(ui.window.decorView).filterIsInstance<Edge>().toList()
        val query = "Please draw a cat on my screen"
        sky.engine.run(query, voiceFirst = query)
        assertNotNull(edges().single().illustration)
        assertFalse(edges().single().isClickable)
        sky.engine.run("clear")
        assertTrue(edges().isEmpty())
        sky.engine.run("write on screen Welcome")
        assertEquals("Welcome", edges().single().ink)
        Shadows.shadowOf(ui.mainLooper).idleFor(Duration.ofSeconds(15))
        assertTrue(edges().isEmpty())
        sky.engine.run("draw something on screen")
        assertNotNull(edges().single().illustration)
        sky.engine.run("stop")
        assertTrue(edges().isEmpty())
        sky.engine.run("Use Blu to draw a rainbow on my screen")
        assertNotNull(edges().single().illustration)
        sky.engine.run("clear drawing")
        val panel = requireNotNull(dev.mufasaxz.freefall.control.BluControl.localRequest)
        assertTrue(panel("draw on screen", true))
        assertNotNull(edges().single().illustration)
        assertTrue(panel("clear", false))
        assertTrue(edges().isEmpty())
        assertFalse(panel("type draw me a sun", false))
        sky.engine.run("sketch a dog")
        val pad = views(ui.window.decorView).filterIsInstance<DotSketch>().single()
        assertNotNull(pad.export())
        sky.engine.run("undo last stroke")
        assertNull(pad.export())
        ui.onBackPressedDispatcher.onBackPressed()
        val input = views(ui.window.decorView).filterIsInstance<EditText>().single()
        val bad = "Draw a whale on my screen"
        sky.engine.run(bad, voiceFirst = bad)
        views(ui.window.decorView)
            .filterIsInstance<android.widget.TextView>()
            .single { it.text.toString().equals(bad, true) }
            .performClick()
        assertEquals(bad.lowercase(), input.text.toString().lowercase())
        controller.pause().stop().destroy()
        assertTrue(edges().isEmpty())
    }
}
