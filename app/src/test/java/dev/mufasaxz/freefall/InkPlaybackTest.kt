package dev.mufasaxz.freefall

import android.graphics.*
import android.view.MotionEvent
import androidx.core.graphics.ColorUtils
import dev.mufasaxz.freefall.control.BluInk.Stroke
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InkPlaybackTest {
    private val app
        get() = RuntimeEnvironment.getApplication() as Sky

    private fun line(y: Float, color: Int, size: Float) =
        Stroke(
            Path().apply {
                moveTo(10f, y)
                lineTo(90f, y)
            },
            color,
            size,
        )

    private fun frame(ink: InkPlayback, at: Long, animate: Boolean = true): Bitmap =
        Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).also { image ->
            val canvas = Canvas(image)
            canvas.scale(6f, 6f)
            ink.draw(canvas, at, animate)
        }

    @Test
    fun partialRowsContinueWithoutReplayingOrConnectingPenLifts() {
        val first = line(20f, Color.RED, 1.5f)
        val second = line(80f, Color.BLUE, 2.2f)
        val strokes = listOf(first, second)
        val ink = InkPlayback(Palette.NIGHT)
        ink.load(strokes.take(1), 0L)
        val halfway = frame(ink, 200L)
        assertEquals(0, halfway.getPixel(440, 120))
        assertEquals(255, Color.alpha(halfway.getPixel(90, 120)))
        ink.update(strokes, 200L)
        assertTrue(halfway.sameAs(frame(ink, 200L)))
        ink.update(strokes, 340L)
        assertEquals(2, ink.count)
        val done = frame(ink, 2000L)
        assertEquals(255, Color.alpha(done.getPixel(440, 480)))
        assertEquals(0, done.getPixel(300, 300))
        assertTrue(done.sameAs(frame(ink, 0L, false)))
        assertFalse(ink.draw(Canvas(done), 2000L, true))
        ink.replay(2000L)
        assertTrue(halfway.sameAs(frame(ink, 2200L)))
    }

    @Test
    fun undoSurvivesNewRowsAndExportGeometryIsDetached() {
        val ink = InkPlayback(Palette.DAY)
        val first = line(20f, Color.RED, 1.5f)
        val second = line(80f, Color.BLUE, 2.2f)
        val third = line(60f, Color.BLACK, 3f)
        ink.load(listOf(first, second))
        ink.undo()
        ink.update(listOf(first, second, third))
        val saved = ink.snapshot()
        assertEquals(listOf(Color.RED, Color.BLACK), saved.map { it.color })
        assertEquals(listOf(1.5f, 3f), saved.map { it.width })
        first.path.rewind()
        saved.first().path.rewind()
        assertEquals(80f, PathMeasure(ink.snapshot().first().path, false).length, .001f)
        ink.update(listOf(third))
        assertEquals(1, ink.count)
        assertEquals(Color.BLACK, ink.snapshot().single().color)
    }

    @Test
    fun widthsAndContrastSurviveBothPalettes() {
        val strokes = listOf(line(20f, Color.BLACK, 1f), line(80f, Color.WHITE, 3f))
        for (palette in Palette.entries) {
            val ink = InkPlayback(palette)
            ink.load(strokes)
            val art = frame(ink, 0L, false)
            for (y in intArrayOf(120, 480)) {
                assertTrue(ColorUtils.calculateContrast(art.getPixel(300, y), palette.base) >= 3.0)
            }
            assertEquals(0, art.getPixel(300, 126))
            assertEquals(255, Color.alpha(art.getPixel(300, 486)))
        }
    }

    @Test
    fun switchingInkRestoresEveryOriginalStrokeWithoutClearingProgress() {
        val ink = InkPlayback(Palette.NIGHT)
        ink.load(listOf(line(20f, Color.GREEN, 2f)), 0L)
        val color = frame(ink, 2000L)
        ink.monochrome = true
        assertEquals(Palette.NIGHT.fg, frame(ink, 2000L).getPixel(100, 120))
        ink.monochrome = false
        assertTrue(color.sameAs(frame(ink, 2000L)))
        assertTrue(DrawingRequest.plainInk("Draw a kitten without colours")!!)
        assertFalse(DrawingRequest.plainInk("Draw a cat with colors")!!)
        assertEquals("kitten", DrawingRequest.parse("Draw a kitten in black and white")?.idea)
    }

    @Test
    fun offlineKittenIsReplayableAndEditable() {
        val rows = SketchExamples.kitten()
        assertTrue(rows.size in 10..64)
        assertTrue(rows.distinctBy { it.color }.size >= 4)
        for (row in rows) {
            val m = PathMeasure(row.path, false)
            assertTrue(m.length > 0f)
            assertFalse(m.nextContour())
        }
        val pad =
            DotSketch(app).apply {
                layout(0, 0, 600, 600)
                loadInk(rows)
            }
        assertNotNull(pad.export())
        val overlay = Edge(app).apply { loadInk(rows.take(1)) }
        assertFalse(overlay.isClickable)
        assertTrue(overlay.updateInk(rows))
        fun touch(action: Int, x: Float) {
            val event = MotionEvent.obtain(0L, 20L, action, x, 300f, 0)
            try {
                assertTrue(pad.onTouchEvent(event))
            } finally {
                event.recycle()
            }
        }
        touch(MotionEvent.ACTION_DOWN, 140f)
        touch(MotionEvent.ACTION_MOVE, 200f)
        touch(MotionEvent.ACTION_UP, 400f)
        repeat(rows.size) { pad.undo() }
        assertNotNull(pad.export())
        pad.undo()
        assertNull(pad.export())
        pad.load(Markings.illustration("star"))
        assertNotNull(pad.export())
        pad.undo()
        assertNull(pad.export())
        for (palette in Palette.entries) {
            val ink = InkPlayback(palette).apply { load(rows, 0L) }
            val art = frame(ink, 9000L)
            assertTrue(art.sameAs(frame(ink, 0L, false)))
            assertFalse(art.sameAs(frame(ink, 2000L)))
            System.getenv("SKY_RENDER_DIR")?.let { dir ->
                File(dir, "sleeping-kitten-${palette.name}.png").outputStream().use {
                    check(art.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            }
        }
    }
}
