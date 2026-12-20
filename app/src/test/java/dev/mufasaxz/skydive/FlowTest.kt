package dev.mufasaxz.skydive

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
    fun setupAndControls() {
        val controller = Robolectric.buildActivity(Main::class.java).setup()
        val ui = controller.get()
        val sky = ui.application as Sky
        fun find(label: String) =
            views(ui.window.decorView).filterIsInstance<TextView>().first {
                it.text.startsWith(label)
            }
        find("Get started").performClick()
        (find("Skydive") as EditText).setText("Nova")
        (find("Main Phone") as EditText).setText("Studio")
        find("Continue").performClick()
        find("Continue without").performClick()
        assertEquals("Nova", sky.wake)
        assertEquals("Studio", sky.name)
        assertTrue(views(ui.window.decorView).any { it is Particles })
        val labels =
            views(ui.window.decorView)
                .filterIsInstance<TextView>()
                .map { it.text.toString() }
                .toList()
        assertFalse(
            labels.any { it in setOf("Guide", "Act", "Ask", "Sketch studio", "Start listening") }
        )
        sky.engine.run("Who is connected?")
        assertEquals("No phones connected", sky.status)
        views(ui.window.decorView)
            .filterIsInstance<TextView>()
            .last { it.text.startsWith("No phones") }
            .let { (it.parent as View).performClick() }
        assertNotNull(find("Scan a code"))
        assertNull(sky.session)
        controller.pause().stop().destroy()
    }
}
