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
    fun everyStepFitsForBothAssistants() {
        for (who in Persona.entries) flow(who)
    }

    private fun flow(who: Persona) {
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.prefs.edit().clear().putBoolean("metBlu9", true).putBoolean("setupSpeech", false).commit()
        sky.become(who)
        assertEquals(who == Persona.ULTRON, sky.palette() == Palette.ULTRON)
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val ui = host.get()
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        val sheet = Bitmap.createBitmap(720 * 6, 1536, Bitmap.Config.ARGB_8888)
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
        fun fits(label: String) {
            val go = all(root).filterIsInstance<TextView>().first { it.text.toString() == label }
            val spot = IntArray(2).also(go::getLocationInWindow)
            assertTrue("$label ends at ${spot[1] + go.height}", spot[1] + go.height <= 1536)
        }
        frame(0, 20)
        fun scene(tip: String) =
            assertEquals(tip, all(root).filterIsInstance<BluIntro>().single().contentDescription)
        tap("Continue")
        frame(1, 2500)
        scene("Where do you live?")
        val list = all(root).filterIsInstance<android.widget.ListView>().single()
        list.performItemClick(list, Regions.codes.indexOf("BR"), 0L)
        assertEquals("BR", sky.prefs.getString("country", null))
        assertFalse(sky.indianEnglish)
        frame(1, 500)
        fits("Continue")
        tap("Continue")
        frame(2, 3000)
        scene("Talk or type. You decide.")
        tap("Continue without hands-free")
        frame(3, 3000)
        scene("Want help in other apps?")
        tap("Continue")
        frame(4, 2500)
        assertTrue(all(root).filterIsInstance<TextView>().any { it.text.startsWith("Connect ") })
        sky.prefs.edit().putBoolean("setup", true).commit()
        Main::class.java.getDeclaredMethod("showPage", String::class.java).apply { isAccessible = true }.invoke(ui, "home")
        frame(5, 50)
        frame(5, 3000)
        frame(5, 50)
        System.getenv("SKY_RENDER_DIR")?.let {
            File(it, "setup-${who.id}.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) }
        }
        host.pause().stop().destroy()
        sky.become(Persona.BLU)
    }
}
