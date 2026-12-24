package dev.mufasaxz.freefall

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.io.File
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TourTest {
    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    private lateinit var ui: Main
    private val root
        get() = ui.findViewById<ViewGroup>(android.R.id.content)

    private fun texts() =
        all(root).filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }.toList()

    private fun tap(label: String) =
        all(root).filterIsInstance<TextView>().first { it.text.toString() == label }.performClick()

    private fun idle(millis: Long) =
        Shadows.shadowOf(ui.mainLooper).idleFor(Duration.ofMillis(millis))

    private fun open() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.prefs.edit().clear().putBoolean("metBlu9", true).putBoolean("setup", true)
            .putBoolean("handsFree", false).putBoolean("setupSpeech", false).commit()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        ui = host.get()
        Main::class.java.getDeclaredMethod("showPage", String::class.java)
            .apply { isAccessible = true }.invoke(ui, "tour")
        host.windowFocusChanged(true)
    }

    @Test
    fun nextMovesOnAndTheLastIdeaOpensHome() {
        open()
        for ((i, step) in Tour.entries.withIndex()) {
            assertTrue(step.name, step.title in texts() && step.line in texts())
            tap(if (i == Tour.entries.lastIndex) "Start using Freefall" else "Next")
            idle(20)
        }
        assertFalse("Skip" in texts())
        // Watched to the end, so Home no longer offers it.
        assertFalse("Guide" in texts())
        assertTrue(texts().none { "whale" in it })
    }

    @Test
    fun skipLeavesAndBackReturnsToTheLastIdea() {
        open()
        tap("Next")
        ui.onBackPressedDispatcher.onBackPressed()
        assertTrue(Tour.ASK.title in texts())
        tap("Skip")
        assertFalse(Tour.ASK.title in texts())
        tap("Guide")
        assertTrue(Tour.ASK.title in texts())
    }

    @Test
    fun bluMovesOnWithoutATapThenWaitsAtTheEnd() {
        open()
        idle(Tour.ASK.millis - 1500)
        assertTrue(Tour.ASK.title in texts())
        idle(2500)
        assertTrue(Tour.CLICK.title in texts())
        idle(90_000)
        assertTrue(Tour.TOGETHER.title in texts())
        assertTrue("Start using Freefall" in texts())
    }

    @Test
    fun scenesFitTheScreen() {
        open()
        val sheet = Bitmap.createBitmap(720 * 6, 1536, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        for (i in 0..5) {
            idle(2000)
            root.measure(
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1536, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, 720, 1536)
            root.draw(Canvas(Bitmap.createBitmap(720, 1536, Bitmap.Config.ARGB_8888)))
            idle(1200)
            canvas.save()
            canvas.translate(720f * i, 0f)
            canvas.clipRect(0, 0, 720, 1536)
            root.draw(canvas)
            canvas.restore()
            val next = all(root).filterIsInstance<TextView>().first { it.text.toString() in setOf("Next", "Start using Freefall") }
            val spot = IntArray(2).also(next::getLocationInWindow)
            assertTrue(spot[1] + next.height <= 1536)
            if (i < 5) tap("Next")
        }
        System.getenv("SKY_RENDER_DIR")?.let {
            File(it, "tour.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) }
        }
    }
}
