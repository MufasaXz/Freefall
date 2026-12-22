package dev.mufasaxz.freefall

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MarkingsTest {
    @Test
    fun voiceShapes() {
        assertEquals(Tool.OVAL to "send", shapeCommand("Draw a circle around the Send"))
        assertEquals(Tool.RECT to "search", shapeCommand("box the search"))
        assertEquals(Tool.ARROW to "library", shapeCommand("draw an arrow to library"))
        assertEquals(Tool.LIGHT to "inbox", shapeCommand("spotlight inbox"))
        assertNull(shapeCommand("circle"))
        assertNull(shapeCommand("open camera"))
    }

    @Test
    fun automaticDrawing() {
        val edge = Edge(RuntimeEnvironment.getApplication())
        edge.layout(0, 0, 720, 1280)
        val canvas = Canvas(Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888))
        for (shape in
            listOf(
                "a happy face",
                "cat",
                "heart",
                "flower",
                "star",
                "square",
                "mountains",
                "a triangle on the screen",
            )) {
            val path = Markings.illustration(shape)
            assertNotNull(shape, path)
            edge.illustration = path
            edge.draw(canvas)
        }
        assertNull(Markings.illustration("unlisted shape"))
    }

    @Test
    fun boundedCustomArt() {
        assertNotNull(Markings.strokes("1,2 3,4\n5,6 7,8"))
        for (input in
            listOf("1000 20 30 40", "1 2 3", "5 5 5 5\nopen camera", "1 2 ".repeat(5000))) {
            assertNull(Markings.strokes(input))
        }
    }
}
