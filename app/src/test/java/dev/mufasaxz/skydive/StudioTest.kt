package dev.mufasaxz.skydive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class StudioTest {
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
    fun strokeAndUndo() {
        var closed = false
        val studio =
            Studio(RuntimeEnvironment.getApplication(), true) { closed = true }
        val exact = View.MeasureSpec.EXACTLY
        studio.measure(
            View.MeasureSpec.makeMeasureSpec(720, exact),
            View.MeasureSpec.makeMeasureSpec(1280, exact),
        )
        studio.layout(0, 0, 720, 1280)
        val canvas = Canvas(Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888))
        for (tool in Tool.entries) {
            assertTrue(studio.voice(tool.title.lowercase() + " tool"))
            for ((i, action) in
                listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP)
                    .withIndex()) {
                val ev =
                    MotionEvent.obtain(0, i.toLong(), action, 200f + i * 120, 300f + i * 120, 0)
                assertTrue(studio.dispatchTouchEvent(ev))
                ev.recycle()
            }
            studio.draw(canvas)
            assertTrue(studio.voice("change color"))
            assertTrue(studio.voice("undo"))
        }
        assertTrue(studio.voice("close drawing"))
        assertTrue(closed)
    }
}
