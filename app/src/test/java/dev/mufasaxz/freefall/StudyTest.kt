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
            """{"title":"Area","board":[{"write":"Area = length × width","say":"Area is how much space it covers."},"3 × 4 = 12"],"answer":"12 cm²","diagram":[[2,3,2,2,2,70,60,70,60,2,2,2]]}"""
        assertEquals(1, Study.parse(valid)?.diagram?.size)
        assertNull(Study.parse(valid + "{}"))
        assertNull(Study.parse(valid.replace("60,70", "601,70")))
        assertNull(Study.parse(valid.replace("\"title\"", "\"action\":\"tap\",\"title\"")))
        assertNull(Study.parse(valid.replace("Area", "x".repeat(181))))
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
        val board = all(root).filterIsInstance<ChalkBoard>().single()
        assertTrue(ui.sketchAction("show all"))
        frame("solution")
        assertTrue(board.contentDescription.contains("x = 4"))
        val labels = all(root).filterIsInstance<TextView>().map { it.text.toString() }.toList()
        assertFalse(labels.any { it == "Ink only" || it == "In color" || it.contains("Step") })
        assertNotNull(all(root).firstOrNull { it.contentDescription == "Ask by voice" })
        tap("Replay")
        // Without an AI connection a doubt is explained, never silently dropped.
        assertFalse(ui.askDoubt("why did the sign change"))
        assertTrue(all(root).filterIsInstance<TextView>().any { it.text.contains("Connect AI") })
        board.answer(
            "Why did 3 become −3?",
            listOf(BoardLine("2x + 3 − 3 = 11 − 3", "Take 3 from both sides."), BoardLine("So the 3 leaves the left side")),
        )
        assertTrue(ui.sketchAction("show all"))
        frame("doubt")
        assertTrue(board.contentDescription.contains("11 − 3"))
        ui.onBackPressedDispatcher.onBackPressed()
        ui.submitVoice("Hey Blu, draw a water molecule")
        assertTrue(ui.sketchAction("show all"))
        frame("molecule")
        assertTrue(
            all(root).filterIsInstance<ChalkBoard>().single().contentDescription.contains("H₂O")
        )
        assertTrue(ui.sketchAction("replay solution"))
        assertNull(Shadows.shadowOf(ui).nextStartedActivity)
        host.pause().stop().destroy()
    }

    @Test
    fun doubtsAcceptOnlyBoardLines() {
        val lines = Study.parseDoubt("""{"board":[{"write":"−(−4) = +4","say":"Two minuses make a plus."}]}""")
        assertEquals("Two minuses make a plus.", lines!!.single().say)
        assertNull(Study.parseDoubt("""{"board":[]}"""))
        assertNull(Study.parseDoubt("""{"board":["x"],"action":"tap"}"""))
        assertNull(Study.parseDoubt("Sure! Here you go"))
    }

    @Test
    fun theBoardIsWrittenByHandOverTime() {
        val c = RuntimeEnvironment.getApplication()
        val frame = BoardFrame(c)
        var now = 0L
        frame.board.clock = { now }
        frame.board.solve(
            Lesson(
                "A train covers 180 km in 2 h 30 min. Find its average speed.",
                listOf(
                    BoardLine("speed = distance ÷ time", "Speed tells us how far it goes each hour."),
                    BoardLine("2 h 30 min = 2.5 h", "The minutes have to become part of an hour."),
                    BoardLine("Same units first, always!"),
                    BoardLine("v = 180 ÷ 2.5 = 72"),
                ),
                "72 km/h",
            )
        )
        frame.measure(
            View.MeasureSpec.makeMeasureSpec(656, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(860, View.MeasureSpec.EXACTLY),
        )
        frame.layout(0, 0, 656, 860)
        val sheet = Bitmap.createBitmap(656 * 4, 860, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        val ink = mutableListOf<Int>()
        for ((i, at) in listOf(1200L, 5200L, 10500L, 60000L).withIndex()) {
            now = at
            canvas.save()
            canvas.translate(656f * i, 0f)
            frame.draw(canvas)
            canvas.restore()
            var bright = 0
            for (y in 60 until 780 step 3) for (x in 60 until 600 step 3)
                if (Color.green(sheet.getPixel(656 * i + x, y)) > 150) bright++
            ink += bright
        }
        assertTrue(ink.toString(), ink[0] in 1 until ink[1] && ink[1] < ink[2] && ink[1] < ink[3])
        System.getenv("SKY_RENDER_DIR")?.let {
            File(it, "board.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) }
        }
    }

    @Test
    fun teacherAndDrawingFrames() {
        val c = RuntimeEnvironment.getApplication()
        val sheet = Bitmap.createBitmap(4 * 480, 2 * 300, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xff100e1d.toInt())
        for ((row, art) in listOf(ActivityArt.THINK, ActivityArt.TEACH).withIndex())
            for (i in 0..3) {
                val hero = BluIntro(c, false)
                hero.work(art)
                hero.timeline = { .7f + i * .95f }
                hero.layout(0, 0, 480, 300)
                canvas.save()
                canvas.translate(i * 480f, row * 300f)
                hero.draw(canvas)
                canvas.restore()
            }
        System.getenv("SKY_RENDER_DIR")?.let {
            File(it, "teacher.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) }
        }
        val art = kotlinx.coroutines.runBlocking { DrawingArt.trace(c.resources, R.drawable.art_pearl_earring) }
        val reveal = SketchReveal(art)
        val h = 520 * art.height / art.width
        val out = Bitmap.createBitmap(520 * 5, h, Bitmap.Config.ARGB_8888)
        val o = Canvas(out)
        o.drawColor(Color.BLACK)
        for ((i, at) in listOf(.25f to 0f, .7f to 0f, 1f to 0f, 1f to .5f, 1f to 1f).withIndex()) {
            o.save()
            o.translate(i * 520f, 0f)
            o.clipRect(0, 0, 520, h)
            o.scale(520f / art.width, 520f / art.width)
            reveal.draw(o, at.first, at.second, 2.3f, null, true)
            o.restore()
        }
        System.getenv("SKY_RENDER_DIR")?.let {
            File(it, "reveal.png").outputStream().use { s -> out.compress(Bitmap.CompressFormat.PNG, 100, s) }
        }
    }
}
