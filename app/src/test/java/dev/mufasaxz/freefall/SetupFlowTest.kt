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
class SetupFlowTest {
    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    @Test
    fun everyStepFitsAndChoosingAnAccentKeepsTheScene() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.prefs.edit().clear().putBoolean("metBlu9", true).putBoolean("setupSpeech", false).commit()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val ui = host.get()
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        val sheet = Bitmap.createBitmap(720 * 4, 1536, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        fun frame(i: Int, millis: Long) {
            Shadows.shadowOf(ui.mainLooper).idleFor(Duration.ofMillis(millis))
            root.measure(
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1536, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, 720, 1536)
            canvas.save()
            canvas.translate(720f * i, 0f)
            canvas.clipRect(0, 0, 720, 1536)
            root.draw(canvas)
            canvas.restore()
        }
        fun tap(label: String) {
            var view: View = all(root).filterIsInstance<TextView>().first { it.text.toString() == label }
            while (!view.hasOnClickListeners()) view = view.parent as View
            view.performClick()
        }
        frame(0, 20)
        if (all(root).filterIsInstance<TextView>().any { it.text == "Meet Blu" }) tap("Continue")
        frame(0, 2000)
        val was = sky.indianEnglish
        tap(if (was) "United States" else "India")
        assertNotEquals(was, sky.indianEnglish)
        // The page keeps its place instead of arriving again.
        val rows = all(root).filterIsInstance<TextView>().first { it.text.toString() == "Another country" }
        assertEquals(1f, (rows.parent.parent as View).alpha)
        frame(0, 2500)
        val go = all(root).filterIsInstance<TextView>().first { it.text.toString() == "Continue" }
        val spot = IntArray(2).also(go::getLocationInWindow)
        assertTrue("Continue ends at ${spot[1] + go.height}", spot[1] + go.height <= 1536)
        tap("Continue")
        frame(1, 20)
        frame(1, 3000)
        tap("Continue without hands-free")
        frame(2, 20)
        frame(2, 3000)
        tap("Continue")
        frame(3, 20)
        frame(3, 2500)
        assertTrue(all(root).filterIsInstance<TextView>().any { it.text.startsWith("Connect ") })
        System.getenv("SKY_RENDER_DIR")?.let {
            File(it, "setup.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) }
        }
        host.pause().stop().destroy()
    }
}
