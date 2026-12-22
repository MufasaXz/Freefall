package dev.mufasaxz.freefall

import android.graphics.*
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.io.File
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SketchRevealTest {
    private val sky
        get() = RuntimeEnvironment.getApplication() as Sky

    private fun views(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(views(v.getChildAt(i)))
    }

    private fun fixture(): Bitmap {
        val picture = Bitmap.createBitmap(480, 600, Bitmap.Config.ARGB_8888)
        val c = Canvas(picture)
        c.drawColor(Color.WHITE)
        c.translate(6f, 66f)
        c.scale(.45f, .45f)
        c.drawBitmap(SketchLayers.vector(null, SketchExamples.kitten(), 1024).color, 0f, 0f, null)
        return picture
    }

    @Test
    fun photoRequestStaysLocalAndDoesNotReplaceEditsOrSolutions() {
        assertTrue(PhotoSketch.direct("Please draw this image with all details"))
        assertTrue(PhotoSketch.direct("draw this picture in color"))
        assertFalse(PhotoSketch.direct("draw this cat as a sailor"))
        assertEquals(ImagePrompt.Action.SKETCH, ImagePrompt.attached("trace this image"))
        assertEquals(ImagePrompt.Action.LESSON, ImagePrompt.attached("solve this"))
        val activity = Robolectric.buildActivity(Main::class.java)
        sky.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .commit()
        val ui = activity.setup().get()
        try {
            val input =
                System.getenv("FREEFALL_PHOTO_FIXTURE")?.let { BitmapFactory.decodeFile(it) }
                    ?: fixture()
            ui.attachImage(android.net.Uri.parse("content://test/picture"), input)
            assertTrue(ui.handleAttachment("draw this image with all details"))
            val root = ui.findViewById<ViewGroup>(android.R.id.content)
            val clock = shadowOf(Looper.getMainLooper())
            val until = System.nanoTime() + 8_000_000_000L
            while (views(root).none { it is DotSketch } && System.nanoTime() < until) {
                clock.idle()
                Thread.sleep(5)
            }
            assertNull(shadowOf(ui).nextStartedActivity)
            val pad = views(root).filterIsInstance<DotSketch>().single()
            assertEquals(
                setOf("Ink", "Color", "Save PNG"),
                views(root)
                    .filterIsInstance<TextView>()
                    .map { it.text.toString() }
                    .filter { it.isNotBlank() }
                    .toSet(),
            )
            val directory = System.getenv("FREEFALL_DRAW_DIR")
            val image = Bitmap.createBitmap(720, 1536, Bitmap.Config.ARGB_8888)
            val c = Canvas(image)
            val samples = setOf(0, 70, 197, 395, 482, 555, 656)
            val states = mutableListOf<Bitmap>()
            val save = requireNotNull(pad.snapshot())
            for (i in 0 until 680) {
                ShadowSystemClock.advanceBy(Duration.ofNanos(1_000_000_000L / 60))
                if (directory == null && i !in samples) continue
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1536, View.MeasureSpec.EXACTLY),
                )
                root.layout(0, 0, 720, 1536)
                views(root).forEach {
                    it.animate().cancel()
                    it.alpha = 1f
                    it.translationY = 0f
                }
                root.draw(c)
                if (i in samples) {
                    assertTrue(pad.height > 1100)
                    assertEquals(Color.BLACK, image.getPixel(4, 720))
                    assertTrue(states.none { it.sameAs(image) })
                    states.add(image.copy(Bitmap.Config.ARGB_8888, false))
                    System.getenv("SKY_RENDER_DIR")?.let { dir ->
                        File(dir, "trace-$i.png").outputStream().use {
                            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                    }
                }
                if (directory != null)
                    File(directory, "%04d.jpg".format(java.util.Locale.ROOT, i))
                        .outputStream()
                        .use { check(image.compress(Bitmap.CompressFormat.JPEG, 96, it)) }
            }
            val result = Bitmap.createBitmap(1536, 1536, Bitmap.Config.ARGB_8888)
            save(Canvas(result))
            assertEquals(Color.BLACK, result.getPixel(0, 0))
            assertTrue((150..1380 step 5).count { result.getPixel(it, 768) != Color.BLACK } > 30)
            assertTrue(ui.sketchAction("ink"))
            assertTrue(pad.monochrome)
            assertTrue(ui.sketchAction("color"))
            assertFalse(pad.monochrome)
            views(root).first { it.contentDescription == "Back" }.performClick()
            assertTrue(views(root).none { it is DotSketch })
        } finally {
            activity.pause().stop().destroy()
        }
    }

    @Test
    fun exactPaintingsOnlyUseBundledReferences() {
        fun source(words: String) =
            DrawingArt.reference(requireNotNull(DrawingRequest.parse(words) { false }).idea)
        assertEquals(R.drawable.art_mona_lisa, source("draw the Mona Lisa in colour"))
        assertEquals(R.drawable.art_mona_lisa, source("paint Monalisa"))
        assertEquals(
            R.drawable.art_mona_lisa,
            source("sketch a detailed portrait of the Mona Lisa in black and white"),
        )
        assertEquals(R.drawable.art_starry_night, source("draw The Starry Night"))
        assertEquals(R.drawable.art_pearl_earring, source("paint Girl with a Pearl Earring"))
        assertNull(source("draw Mona Lisa in space"))
        assertNull(source("draw a cartoon of Mona Lisa"))
        assertNull(source("sketch the Mona Lisa with a cat"))
        assertNull(source("paint a starry night over Delhi"))
    }

    @Test
    fun drawMonaLisaOfflineProducesDetailedPortraitInBothModes() {
        sky.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .putBoolean("plainInk", false)
            .commit()
        val controller = Robolectric.buildActivity(Main::class.java).setup()
        val ui = controller.get()
        try {
            val root = ui.findViewById<ViewGroup>(android.R.id.content)
            val clock = shadowOf(Looper.getMainLooper())
            ui.submitVoice("draw Mona Lisa")
            val until = System.nanoTime() + 10_000_000_000L
            while (views(root).none { it is DotSketch } && System.nanoTime() < until) {
                clock.idle()
                Thread.sleep(5)
            }
            assertNull(shadowOf(ui).nextStartedActivity)
            val pad = views(root).filterIsInstance<DotSketch>().single()
            val image = Bitmap.createBitmap(1536, 1536, Bitmap.Config.ARGB_8888)
            for (mode in listOf("color", "ink")) {
                assertTrue(ui.sketchAction(mode))
                requireNotNull(pad.snapshot())(Canvas(image))
                // Preserve the portrait aspect ratio and detail across the face,
                // surrounding scenery and folded hands. Flat fills fail here.
                assertEquals(Color.BLACK, image.getPixel(115, 740))
                for (y in listOf(350, 500, 1160)) {
                    val samples = (445..1090 step 2).map { image.getPixel(it, y) }
                    assertTrue("$mode at $y", samples.map(Color::green).distinct().size > 35)
                    assertEquals(mode == "ink", samples.all { Color.red(it) == Color.blue(it) })
                }
                System.getenv("SKY_RENDER_DIR")?.let { dir ->
                    File(dir, "mona-lisa-$mode.png").outputStream().use {
                        check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                }
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun shortSubjectsNeedDetailAndSparseResultsCannotPassAsPortraits() {
        for (subject in
            listOf(
                "mona lisa",
                "taj mahal",
                "red panda",
                "eiffel tower",
                "mona lisa in space",
                "detailed cat",
            )) {
            assertTrue(subject, DrawingArt.needsDetail(subject))
        }
        for (subject in listOf("star", "whale", "heart", "sleeping kitten")) {
            assertFalse(subject, DrawingArt.needsDetail(subject))
        }
        val mark =
            Path().apply {
                moveTo(31f, 35f)
                quadTo(36f, 30f, 46f, 31f)
            }
        val blob = Path().apply { addRoundRect(5f, 5f, 95f, 95f, 24f, 24f, Path.Direction.CW) }
        assertFalse(DrawingArt.hasDetail(listOf(blob, mark)))
        assertFalse(DrawingArt.hasDetail(List(25) { Path(blob) } + mark))
        assertFalse(
            DrawingArt.hasDetail(
                List(19) { x ->
                    Path().apply {
                        moveTo(x.toFloat(), 0f)
                        lineTo(x.toFloat(), 5f)
                    }
                }
            )
        )
        assertTrue(DrawingArt.detailed(SketchExamples.kitten()))
        assertTrue(
            DrawingArt.hasDetail(
                listOf(dev.mufasaxz.freefall.control.BluInk.path(SketchExamples.kitten()))
            )
        )
    }

    @Test
    fun detailedIllustrationsRespectStrokeLimitsAndKeepDistinctFeatures() {
        for (name in listOf("butterfly", "blue whale", "cat")) {
            val rows = requireNotNull(Illustrations.detailed(name))
            assertTrue(rows.size in 36..124)
            val page = SketchLayers.vector(null, rows, 720)
            assertTrue(page.points.size > 500)
            val bitmap = Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888)
            val c = Canvas(bitmap)
            c.drawColor(Color.BLACK)
            c.drawBitmap(page.color, 0f, 0f, null)
            System.getenv("SKY_RENDER_DIR")?.let { dir ->
                File(dir, "detail-$name.png").outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            }
        }
    }

    @Test
    fun blackPaperPreservesFinePhotoDetailAndReplayRestartsTheFronts() = runBlocking {
        val source = fixture()
        val layers = PhotoSketch.create(source, false)
        assertTrue(layers.points.size > 150)
        assertEquals(0, layers.color.getPixel(0, 0))
        assertFalse(source.isRecycled)
        val pad = DotSketch(sky)
        pad.layout(0, 0, 512, 720)
        pad.loadInk(SketchExamples.kitten())
        fun frame() =
            Bitmap.createBitmap(512, 720, Bitmap.Config.ARGB_8888).also { pad.draw(Canvas(it)) }
        val first = frame()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        val middle = frame()
        assertFalse(first.sameAs(middle))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(7))
        val last = frame()
        assertFalse(last.sameAs(middle))
        pad.replay()
        assertTrue(first.sameAs(frame()))
    }
}
