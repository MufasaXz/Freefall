package dev.mufasaxz.freefall

import android.graphics.*
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import dev.mufasaxz.freefall.control.BluInk
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudyTest {
    @Test
    fun typedOrPhotographedQuestionsStaySeparateFromAppCommands() {
        for (text in
            listOf(
                "solve this",
                "solve 2x + 3 = 11",
                "work out the derivative of sin(x)",
                "draw the molecule of water",
                "explain the formation of sodium chloride",
            )) assertTrue(text, Study.requested(text))
        for (text in
            listOf(
                "what is mitochondria",
                "open camera",
                "draw a kitten",
                "don't solve this",
                "send this question to Mona",
            )) assertFalse(text, Study.requested(text))
        assertEquals(
            ImagePrompt.Action.SKETCH,
            ImagePrompt.attached("please draw her face with colors"),
        )
        assertEquals(ImagePrompt.Action.LESSON, ImagePrompt.attached("solve this question"))
        assertEquals(ImagePrompt.Action.LESSON, ImagePrompt.attached("find the answer"))
        assertEquals(ImagePrompt.Action.COMPARE, ImagePrompt.attached("find a similar shirt"))
    }

    @Test
    fun rejectInvalidOrMixedModelReplies() {
        val valid =
            """{"title":"Area","steps":["Multiply length by width.","3 × 4 = 12"],"answer":"12 cm²","diagram":[[2,3,2,2,2,70,60,70,60,2,2,2]]}"""
        assertEquals(1, Study.parse(valid)?.diagram?.size)
        assertNull(Study.parse(valid + "{}"))
        assertNull(Study.parse(valid.replace("60,70", "601,70")))
        assertNull(Study.parse(valid.replace("\"title\"", "\"action\":\"tap\",\"title\"")))
        assertNull(Study.parse(valid.replace("Area", "x".repeat(81))))
        assertNull(BluInk.decode("[[0,2,0,0,10,10]] trailing"))
        assertNull(BluInk.decode("[[0,2,0,0,10.5,10]]"))
        assertNull(BluInk.decode("[[0,2,0,0,10,10],[0,2,4,4]]"))
        val strokes = BluInk.decode("[[0,2,0,0,10,10],[5,4,1,1,50,50]]")!!
        assertNotEquals(strokes.first().width, strokes.last().width)
        assertNotEquals(strokes.first().color, strokes.last().color)
    }

    @Test
    fun localAnswersDoNotGuessInvalidEquations() {
        assertEquals("x = 4", Study.local("solve 2x + 3 = 11")?.answer)
        assertEquals("x = -1", Study.local("solve 2x - 2 = -4")?.answer)
        assertNull(Study.local("solve 0x - 1 = 15"))
        assertNull(Study.local("solve 9x - 2 = -4 then open my email"))
        assertEquals("C + O₂ → CO₂", Study.local("draw a CO2 molecule")?.answer)
    }

    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    @Test
    fun sketchShareFreezesTheFinalArtworkWithoutCapturingScreenControls() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        val pad = DotSketch(sky)
        pad.loadInk(SketchExamples.kitten())
        sky.recent.drawing(pad.snapshot())
        pad.load(null)
        val hold = sky.recent.get(FollowUp.Kind.IMAGE) as RecentOutput.Result.Paper
        val png = hold.png()
        val read = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(png, 0, png.size, read)
        assertEquals(1536, read.outWidth)
        assertEquals(1536, read.outHeight)
        assertEquals("image/png", read.outMimeType)
        sky.recent.drawing(pad.snapshot())
        assertNull(sky.recent.get(FollowUp.Kind.LAST))
    }

    @Test
    fun solutionBoardReplaysAndCanSkipToTheAnswer() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .apply()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val ui = host.get()
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        fun frame(name: String) {
            Shadows.shadowOf(ui.mainLooper).idleFor(java.time.Duration.ofMillis(620))
            root.measure(
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1536, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, 720, 1536)
            val bmp = Bitmap.createBitmap(720, 1536, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bmp))
            System.getenv("SKY_RENDER_DIR")?.let {
                File(it, "$name.png").outputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
            bmp.recycle()
        }
        fun tap(label: String) =
            all(root).filterIsInstance<TextView>().first { it.text == label }.performClick()
        sky.engine.run("solve 2x + 3 = 11")
        frame("working")
        tap("Show all")
        frame("solution")
        assertTrue(
            all(root).filterIsInstance<LessonBoard>().single().contentDescription.contains("x = 4")
        )
        tap("Replay")
        ui.onBackPressedDispatcher.onBackPressed()
        ui.submitVoice("Hey Blu, draw a water molecule")
        tap("Show all")
        frame("molecule")
        val board = all(root).filterIsInstance<LessonBoard>().single()
        assertTrue(board.contentDescription.contains("H₂O"))
        tap("Ink only")
        assertTrue(board.monochrome)
        assertTrue(ui.sketchAction("replay solution"))
        assertNull(Shadows.shadowOf(ui).nextStartedActivity)
        host.pause().stop().destroy()
    }
}
