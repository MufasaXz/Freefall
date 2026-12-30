package dev.mufasaxz.freefall

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardMathsTest {
    private val out = System.getenv("SKY_RENDER_DIR")

    private val sample =
        """
        T: Pivot force on a falling rod
        W: \frac{1}{2} I \omega^{2} = M g \frac{L}{2}
        S: The rod falls, so its lost height turns into spin.
        W: I = \frac{1}{3} M L^{2} \Rightarrow \omega^{2} = \frac{3g}{L}
        S: For a rod held at its end, the inertia is one third M L squared.
        W: F - Mg = M \omega^{2} \frac{L}{2}
        S: At the bottom the pivot must hold the weight and also turn the centre in a circle.
        W: F = Mg + \frac{3}{2} M g
        S: Put omega squared in, and the length cancels out.
        A: F = \frac{5}{2} M g
        """.trimIndent()

    private val hard =
        """
        T: Evaluate \int_{0}^{\pi} \frac{x \sin x}{1 + \cos^{2} x} dx
        W: I = \int_{0}^{\pi} \frac{(\pi - x) \sin x}{1 + \cos^{2} x} dx
        S: Swap x for pi minus x.
        W: 2I = \pi \int_{0}^{\pi} \frac{\sin x}{1 + \cos^{2} x} dx
        S: Add the two forms.
        W: u = \cos x, \quad \sqrt[3]{\frac{a}{b}} + \lim_{x \to 0} \frac{\sin x}{x} = \sum_{n=1}^{k} \frac{1}{n^{2}}
        S: A mixed line.
        W: \begin{pmatrix} \cos t & \sin t \\ -\sin t & \cos t \end{pmatrix} \begin{pmatrix} a \\ b \end{pmatrix}
        S: A matrix.
        W: \vec{F} = q \left( \vec{E} + \vec{v} \times \vec{B} \right), \frac{\cancel{M} g}{\cancel{M}}
        S: Crossing out.
        W: 2H_{2}O \rightleftharpoons H_{3}O^{+} + OH^{-}, x² + √(2) ≤ 10⁻³
        S: Signs of all kinds.
        W: Ek remark jo shabdon mein likha hai
        S: A remark.
        W: वेग = \frac{दूरी}{समय}
        S: Hindi words.
        A: \frac{\pi^{2}}{4}
        """.trimIndent()

    private fun lesson(text: String) = Study.parse(text)!!

    private fun frame(lesson: Lesson, times: List<Long>, name: String, tall: Int = 1240): List<Int> {
        val frame = BoardFrame(RuntimeEnvironment.getApplication())
        var now = 0L
        frame.board.clock = { now }
        frame.board.solve(lesson)
        frame.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(tall, View.MeasureSpec.EXACTLY))
        frame.layout(0, 0, 720, tall)
        val sheet = Bitmap.createBitmap(720 * times.size, tall, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        val ink = times.mapIndexed { i, at ->
            now = at
            canvas.save()
            canvas.translate(720f * i, 0f)
            frame.draw(canvas)
            canvas.restore()
            var bright = 0
            for (y in 60 until tall - 60 step 3) for (x in 60 until 660 step 3) if (Color.green(sheet.getPixel(720 * i + x, y)) > 150) bright++
            bright
        }
        out?.let { File(it, "$name.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        return ink
    }

    @Test
    fun mathsIsSetAsOnPaper() {
        val ink = frame(lesson(sample), listOf(1900L, 3300L, 7000L, 90_000L), "rod")
        assertTrue("$ink", ink[0] < ink[1] && ink[1] < ink[2] && ink[2] < ink[3])
        frame(lesson(hard), listOf(2600L, 90_000L), "hard", 1900)
    }

    @Test
    fun linesAreAddedWhileTheRestIsWorkedOut() {
        val frame = BoardFrame(RuntimeEnvironment.getApplication())
        var now = 0L
        frame.board.clock = { now }
        frame.board.ask("Find the force of the pivot")
        val notes = Study.Notes("")
        val lengths = mutableListOf<Int>()
        for (line in sample.lines()) {
            now += 300
            if (notes.add(line) && notes.lesson.lines.isNotEmpty()) {
                frame.board.grow(notes.lesson)
                lengths += frame.board.contentDescription.length
            }
        }
        assertEquals(lengths.sorted(), lengths)
        assertTrue(lengths.distinct().size >= 5)
        assertTrue(frame.board.writing)
        assertTrue(frame.board.contentDescription.toString(), frame.board.contentDescription.endsWith("F = 5/2 M g"))
    }

    @Test
    fun everyLetterIsDrawnWithStrokes() {
        val paint = android.graphics.Paint().apply { typeface = RuntimeEnvironment.getApplication().resources.getFont(R.font.chalk) }
        val letters = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789+=−()πωθ√∫→≤"
        val cell = 90
        val sheet = Bitmap.createBitmap(cell * 13, cell * 6, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet).apply { drawColor(0xff18201f.toInt()) }
        val line = android.graphics.Paint(1).apply { style = android.graphics.Paint.Style.STROKE; color = Color.WHITE; strokeWidth = 5f; strokeCap = android.graphics.Paint.Cap.ROUND }
        for ((i, c) in letters.withIndex()) {
            val trace = Trace.of(c.toString(), paint)
            assertNotNull("$c", trace)
            canvas.save()
            canvas.translate(cell * (i % 13) + 20f, cell * (i / 13) + 68f)
            canvas.scale(.62f, .62f)
            val tip = FloatArray(2)
            trace!!.cover(.62f, tip) { p, _ -> canvas.drawPath(p, line) }
            canvas.drawCircle(tip[0], tip[1], 5f, line)
            canvas.restore()
        }
        out?.let { File(it, "letters.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) } }
    }

    @Test
    fun formulasReadBackAsPlainWords() {
        for ((raw, plain) in listOf(
            """\frac{a+b}{c}""" to "(a+b)/c", "x^{2} + y^2" to "x² + y²", "x² + 3" to "x² + 3", """\sqrt{x+1}""" to "√(x+1)", "H_{2}SO_{4}" to "H₂SO₄",
            """\alpha \le \beta""" to "α ≤ β", """$\pi r^{2}$""" to "πr²", """\text{speed} = \frac{d}{t}""" to "speed = d/t", """\left(\frac{1}{2}\right)^{n}""" to "(1/2)ⁿ", "plain words & more" to "plain words & more",
            """5 \times 10^{-3}""" to "5 × 10⁻³", "|x| < 3" to "|x| < 3", "100% sure" to "100% sure",
        )) assertEquals(raw, plain, Formula.plain(raw))
        // Whatever a model writes, the board shows something and never fails.
        for (odd in listOf("\\", "\\frac", "\\frac{1", "{{{", "}}}", "x^", "_", "\\begin{pmatrix} 1 & 2", "\\sqrt[3", "\\left", "\\unknown{x}", "a & b \\\\ c", "^^^")) {
            Formula.plain(odd)
            Formula.Setter({ t, s -> t.length * s * .5f }).words(Formula.parse(odd), 20f)
        }
    }

    @Test
    fun solutionsAreReadLineByLine() {
        val data = lesson("```\n**T:** Speed\nW: v = \\frac{d}{t}\nS: Speed is distance\nover time.\n\nW: v = 72\nS: Divide.\nA: 72 km/h\n```")
        assertEquals("Speed", data.title)
        assertEquals("Speed is distance over time.", data.lines[0].say)
        assertEquals("72 km/h", data.answer)
        assertNull(Study.parse("Sure, here is the answer."))
        assertNull(Study.parse("W: x = 2\nS: no answer line"))
        assertEquals(2, Study.parseDoubt("W: a\nS: b\nW: c\nS: d")!!.size)
    }

    @Test
    fun problemsGoToTheBoardHoweverTheyAreAsked() {
        for (said in listOf(
            "A ball is thrown up at 20 m/s. Find the maximum height, g = 10 m/s²", "integrate x sin x dx", "Evaluate ∫ x² dx from 0 to 1", "isko solve karo x² − 5x + 6 = 0", "x^2 - 5x + 6 = 0 solve karo",
            "50 mL of 0.1 M acetic acid is mixed with 25 mL of 0.1 M NaOH, find the pH", "दो पासे फेंके जाते हैं। योग 9 आने की प्रायिकता ज्ञात कीजिए।", "prove that root 2 is irrational", "derive the lens maker formula",
            "balance the equation Fe + O2 gives Fe2O3", "What is the probability of getting two heads in three tosses, calculate it", "how many stereoisomers does 3-penten-2-ol have, determine the number", "teach me Newton's laws on the blackboard", "photosynthesis board pe samjhao",
            "ek ball ko 20 m/s se upar feka to max height kitni hogi, 2 kg ka mass hai", "find the eigenvalues of the matrix [[2,1],[1,2]]", "solve 2x + 3 = 11", "Find the determinant of a 3 by 3 identity matrix",
        )) assertTrue(said, Study.requested(said))
        for (said in listOf(
            "find doctors near me", "what is the weather in Delhi", "find a mug on Amazon", "how much battery is left", "what's 17 times 23", "find my photos", "open the notes app", "calculate 25 times 4", "how many people live in India", "tell me a joke",
            "set volume to 40%", "find the cheapest flight to Goa", "search for resistors on Amazon", "add 2 kg rice to cart", "send 5 photos to Noor", "how are you", "what is love", "find Noor's number", "navigate to 5 km away", "turn brightness to 50", "open board games",
        )) assertFalse(said, Study.requested(said))
    }
}
