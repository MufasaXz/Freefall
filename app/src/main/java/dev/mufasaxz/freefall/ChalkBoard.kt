package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.widget.ScrollView
import dev.mufasaxz.freefall.control.BluInk
import java.util.Random
import kotlin.math.*

/** A wooden frame around slate. The writing scrolls inside it while the frame stays still. */
internal class BoardFrame(context: Context) : ScrollView(context) {
    private val density = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val slate = Path()
    private var dust: BitmapShader? = null
    val board = ChalkBoard(context)
    private var held = false

    init {
        setWillNotDraw(false)
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        clipToPadding = false
        val side = (15 * density).toInt()
        setPadding(side, side, side, (25 * density).toInt())
        addView(board, LayoutParams(-1, -2))
        board.follow = { bottom ->
            // Keep the line being written in view, unless someone is reading further up.
            val limit = bottom - (height - paddingTop - paddingBottom) + (34 * density).toInt()
            if (!held && limit > scrollY) scrollTo(0, limit)
        }
    }

    // The page itself can scroll, so claim only a little room until the real height is known.
    override fun onMeasure(w: Int, h: Int) {
        if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED)
            super.onMeasure(
                w,
                MeasureSpec.makeMeasureSpec((190 * density).toInt(), MeasureSpec.EXACTLY),
            )
        else super.onMeasure(w, h)
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        held =
            event.actionMasked != android.view.MotionEvent.ACTION_UP &&
                event.actionMasked != android.view.MotionEvent.ACTION_CANCEL
        return super.onTouchEvent(event)
    }

    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(0f, scrollY.toFloat())
        frame(canvas)
        canvas.restore()
        canvas.save()
        canvas.translate(0f, scrollY.toFloat())
        canvas.clipPath(slate)
        canvas.translate(0f, -scrollY.toFloat())
        super.draw(canvas)
        canvas.restore()
    }

    private fun frame(c: Canvas) {
        val u = density
        val w = width.toFloat()
        val h = height.toFloat()
        p.shader =
            LinearGradient(0f, 0f, w * .3f, h, 0xffa87447.toInt(), 0xff6e4427.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, w, h, 16 * u, 16 * u, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = u
        p.color = 0x22301506
        for (i in 1..3) {
            c.drawLine(12 * u, i * 2.4f * u, w - 12 * u, i * 2.4f * u + u, p)
            c.drawLine(12 * u, h - i * 4.6f * u, w - 12 * u, h - i * 4.6f * u - u, p)
        }
        p.style = Paint.Style.FILL
        p.color = 0x66ffe0b8
        c.drawRoundRect(17 * u, 1.2f * u, w - 17 * u, 2.4f * u, u, u, p)
        val edge = 9 * u
        p.color = Color.BLACK
        slate.rewind()
        slate.addRoundRect(edge, edge, w - edge, h - 19 * u, 7 * u, 7 * u, Path.Direction.CW)
        p.shader =
            RadialGradient(
                w * .4f,
                h * .3f,
                max(1f, max(w, h) * .8f),
                0xff25302f.toInt(),
                0xff131a1b.toInt(),
                Shader.TileMode.CLAMP,
            )
        c.drawPath(slate, p)
        // Old chalk that never quite wipes off.
        val shade = dust ?: smear().also { dust = it }
        p.shader = shade
        c.drawPath(slate, p)
        p.shader = null
        // Chalk and a duster rest on the ledge.
        val ledge = h - 13 * u
        for ((i, color) in intArrayOf(0xfff7f5ee.toInt(), 0xffffdf7e.toInt(), 0xffff9fae.toInt()).withIndex()) {
            p.color = color
            c.drawRoundRect((28 + i * 30) * u, ledge, (51 + i * 30) * u, ledge + 5 * u, 2.5f * u, 2.5f * u, p)
        }
        p.color = 0xff3b2a5d.toInt()
        c.drawRoundRect(w - 78 * u, ledge - 3 * u, w - 30 * u, ledge + 4 * u, 3 * u, 3 * u, p)
        p.color = 0xffcdbdf0.toInt()
        c.drawRoundRect(w - 78 * u, ledge + 2 * u, w - 30 * u, ledge + 7 * u, 2 * u, 2 * u, p)
    }

    private fun smear(): BitmapShader {
        val image = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(image)
        val brush = Paint(Paint.ANTI_ALIAS_FLAG)
        val random = Random(4)
        brush.maskFilter = BlurMaskFilter(16f, BlurMaskFilter.Blur.NORMAL)
        brush.strokeWidth = 26f
        for (i in 0 until 7) {
            brush.color = Color.argb(5 + random.nextInt(6), 255, 255, 255)
            val y = random.nextInt(256).toFloat()
            c.drawLine(random.nextInt(120).toFloat(), y, 130f + random.nextInt(126), y - 24f, brush)
        }
        brush.maskFilter = null
        for (i in 0 until 260) {
            brush.color = Color.argb(8 + random.nextInt(14), 255, 255, 255)
            c.drawCircle(random.nextInt(256).toFloat(), random.nextInt(256).toFloat(), .7f, brush)
        }
        return BitmapShader(image, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR)
    }
}

/** Writes a worked answer by hand, one letter after another, and keeps adding below it. */
internal class ChalkBoard(context: Context) : View(context) {
    private val font = resources.getFont(R.font.chalk)
    private val scale = resources.configuration.fontScale.coerceIn(.95f, 1.35f)
    private val hand = BluHand()
    private val grain = BitmapShader(speckle(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    private val chalk = Paint(Paint.ANTI_ALIAS_FLAG)
    private val p =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    private val filters = HashMap<Int, ColorFilter>()

    /** One letter or one stroke of a line. [lift] is the time the hand needs to get there, [cost] to draw it. */
    private class Mark(
        val text: String,
        val x: Float,
        val y: Float,
        val width: Float,
        val turn: Float,
        val size: Float,
        val lift: Float = 0f,
        val cost: Float = 1f,
        val line: Path? = null,
        val tint: Int = 0,
    ) {
        val measure = line?.let { PathMeasure(it, false) }
        var from = 0f
    }

    private val traces = HashMap<String, Trace?>()

    /** One line of handwriting, one hand-drawn stroke, or one diagram. */
    private class Item(
        val top: Float,
        val bottom: Float,
        val color: Int,
        val marks: List<Mark> = emptyList(),
        val stroke: Path? = null,
        val ink: InkPlayback? = null,
        val pause: Long = 180,
        val duration: Long,
        /** The teacher still talks about this line before going on. */
        val hold: Long = 0,
    ) {
        var start = 0L
        val total = marks.sumOf { (it.lift + it.cost).toDouble() }.toFloat()

        init {
            var at = 0f
            for (m in marks) {
                m.from = at
                at += m.lift + m.cost
            }
        }
        val measure = stroke?.let { PathMeasure(it, false) }
        val end
            get() = start + duration
    }

    private sealed interface Entry {
        class Solution(val lesson: Lesson) : Entry

        class Doubt(val question: String, val lines: List<BoardLine>) : Entry

        class Title(val text: String) : Entry
    }

    private val entries = mutableListOf<Entry>()
    private val items = mutableListOf<Item>()
    private var tall = 60f
    private var epoch = 0L
    private var complete = false
    internal var clock: () -> Long = ::frameTime

    var follow: (Int) -> Unit = {}
    var finished: () -> Unit = {}
    private var told = true
    private var placeholder = false

    val writing
        get() = !complete && ValueAnimator.areAnimatorsEnabled() && clock() - epoch < last()

    init {
        isFocusable = true
    }

    private fun last() = items.lastOrNull()?.end ?: 0L

    /** The question goes up first, while Blu is still thinking. */
    fun ask(question: String, known: Boolean = true) {
        placeholder = !known
        entries.clear()
        entries += Entry.Title(question)
        rebuild()
        restart()
    }

    fun solve(lesson: Lesson) {
        if (placeholder) entries.clear()
        placeholder = false
        val asked = (entries.firstOrNull() as? Entry.Title)?.text
        val before = if (entries.size == 1 && asked != null) items.size else 0
        entries.removeAll { it is Entry.Solution }
        entries += Entry.Solution(lesson)
        rebuild()
        if (before > 0) resume(before) else restart()
    }

    /** More lines of the solution that is already going up. What was written stays as it is. */
    fun grow(lesson: Lesson) {
        if (entries.none { it is Entry.Solution }) return solve(lesson)
        val before = items.size
        val i = entries.indexOfFirst { it is Entry.Solution }
        entries[i] = Entry.Solution(lesson)
        rebuild()
        if (items.size > before) resume(before)
    }

    /** Continues below the solution, the way a teacher answers a question from the class. */
    fun answer(doubt: String, lines: List<BoardLine>) {
        val before = items.size
        entries += Entry.Doubt(doubt, lines)
        rebuild()
        resume(before)
    }

    private fun resume(from: Int) {
        val next = items.getOrNull(from) ?: return
        complete = false
        told = false
        // Let anything still being written finish first.
        if (clock() - epoch > next.start || !ValueAnimator.areAnimatorsEnabled())
            epoch = clock() - next.start
        invalidate()
    }

    fun replay() {
        follow(-100000)
        restart()
    }

    private fun restart() {
        complete = false
        told = false
        epoch = clock()
        invalidate()
    }

    fun finish() {
        complete = true
        invalidate()
    }

    private val columns
        get() = if (width > 0) width / unit else 300f

    private val unit
        get() = resources.displayMetrics.density

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w != oldw && entries.isNotEmpty()) {
            rebuild()
            post(::requestLayout)
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), ceil(tall * unit).toInt())
    }

    private fun rebuild() {
        val maker = Writer(columns)
        for (entry in entries) maker.add(entry)
        items.clear()
        items += maker.items
        tall = maker.y + 26f
        contentDescription =
            entries.joinToString("\n") {
                when (it) {
                    is Entry.Title -> Formula.plain(it.text)
                    is Entry.Solution -> it.lesson.description
                    is Entry.Doubt -> it.question + "\n" + it.lines.joinToString("\n") { l -> Formula.plain(l.write) }
                }
            }
        requestLayout()
    }

    private inner class Writer(val wide: Float) {
        val items = mutableListOf<Item>()
        var y = 14f
        private var at = 150L
        private val random = Random(17)
        private val setter =
            Formula.Setter({ text, size ->
                chalk.typeface = font
                chalk.textSize = size
                chalk.measureText(text)
            }) { random.nextFloat() - .5f }

        private fun push(item: Item) {
            item.start = at + item.pause
            at = item.end + item.hold
            items += item
        }

        fun add(entry: Entry) {
            when (entry) {
                is Entry.Title -> write(entry.text, 23f, WHITE, speed = 30f)
                is Entry.Solution -> solution(entry.lesson)
                is Entry.Doubt -> {
                    y += 16f
                    rule()
                    write(entry.question, 19f, PINK, pause = 200)
                    y += 3f
                    entry.lines.forEach(::line)
                }
            }
        }

        private fun solution(lesson: Lesson) {
            val top = entries.firstOrNull() is Entry.Title
            if (!top) write(lesson.title, 23f, WHITE)
            underline()
            y += 7f
            if (lesson.diagram.isNotEmpty()) {
                val side = min(wide - 60f, 190f)
                val ink = InkPlayback(Palette.NIGHT).also { it.load(lesson.diagram, 0L) }
                push(Item(y, y + side, WHITE, ink = ink, duration = 2600))
                y += side + 8f
            }
            lesson.lines.forEach(::line)
            // The answer may still be on its way.
            if (lesson.answer.isEmpty()) return
            y += 12f
            val from = y
            val right = write(lesson.answer, 25f, YELLOW, x = 16f, pause = 420, inset = 32f)
            circle(6f, from - 7f, min(wide - 5f, right + 13f), y + 3f)
            y += 14f
        }

        private fun line(row: BoardLine) {
            // Working is written large. A remark in words is smaller, in a second chalk.
            val words = row.write.replace(command, "").count { it.isLetter() && it.isLowerCase() }
            val remark = row.write.none { it in "=→≈<>√∫\\" } && " – " !in row.write && words > 8
            write(
                row.write,
                if (remark) 19.5f else 23f,
                if (remark) AQUA else WHITE,
                x = if (remark) 4f else 10f,
                pause = 260,
                speech = (row.say.length * 52L).coerceAtMost(9000),
            )
            y += 5f
        }

        private val command = Regex("""\\[A-Za-z]+""")

        /** Lays out handwriting and returns its right edge. */
        private fun write(
            text: String,
            size: Float,
            color: Int,
            x: Float = 4f,
            pause: Long = 160,
            inset: Float = 8f,
            speed: Float = 46f,
            speech: Long = 0,
        ): Float {
            var big = size * scale
            val line = Formula.parse(text)
            var words = setter.words(line, big)
            // One long piece of maths is written smaller before it is broken.
            val most = wide - inset - x
            val widest = words.maxOfOrNull { it.width } ?: 0f
            if (widest > most) {
                big *= (most / widest).coerceIn(.62f, 1f)
                words = setter.words(line, big)
            }
            val gap = big * .3f
            val marks = mutableListOf<Mark>()
            val late = mutableListOf<Mark>()
            var right = x
            var row = mutableListOf<Pair<Formula.Box, Float>>()
            var cx = x
            // Nobody writes along a ruler. Each line drifts a little.
            fun end() {
                if (row.isEmpty()) return
                val up = max(big * .86f, row.maxOf { it.first.up })
                val down = max(big * .3f, row.maxOf { it.first.down })
                val base = y + up + big * .1f
                val drift = (random.nextFloat() - .5f) * .012f
                var before: Formula.Pen? = null
                for ((box, left) in row) {
                    for (pen in box.pens) {
                        val made = mark(pen, left, base + drift * left, big, before, color)
                        if (made.tint != 0) late += made else marks += made
                        before = pen
                    }
                    right = max(right, left + box.width)
                }
                y = base + down + big * .04f
                row = mutableListOf()
                cx = x + 3f * random.nextFloat()
            }
            val top = y
            for (word in words) {
                val pieces = if (word.width > most) letters(word) else listOf(word)
                for (piece in pieces) {
                    if (cx > x + 4f && cx + piece.width > wide - inset) end()
                    row += piece to cx
                    cx += piece.width
                }
                cx += gap
            }
            end()
            marks += late
            if (marks.isEmpty()) return x
            val cost = marks.sumOf { (it.lift + it.cost).toDouble() }.toFloat()
            // A teacher writes at one pace and then talks, and does not slow down to fill the time.
            val natural = (cost * speed + 120).toLong()
            val duration = if (speech > natural) min(speech, natural * 13 / 10) else min(natural, 6800L)
            push(Item(top, y, color, marks, pause = pause, duration = duration, hold = (speech - duration).coerceIn(0, 5200)))
            y += 2f
            return right
        }

        private fun mark(pen: Formula.Pen, dx: Float, dy: Float, big: Float, before: Formula.Pen?, color: Int): Mark {
            val same = before != null && before.right <= pen.left + big * .1f && pen.left - before.right < big * .25f
            val lift = if (before == null) 0f else if (same) .22f else .8f
            return when (pen) {
                is Formula.Glyph ->
                    Mark(
                        pen.text,
                        pen.x + dx,
                        pen.y + dy + (random.nextFloat() - .5f) * 1.3f,
                        pen.width,
                        (random.nextFloat() - .5f) * 4.2f,
                        pen.size * (.975f + random.nextFloat() * .06f),
                        lift,
                        if (pen.text.length > 1) pen.text.length * .9f else (.35f + .65f * pen.size / big) * if (pen.text[0] in ".,'·-−:") .5f else 1f,
                    )
                is Formula.Stroke -> {
                    val path = pen.path().apply { offset(dx, dy) }
                    val long = PathMeasure(path, false).length
                    Mark("", pen.left + dx, dy, pen.right - pen.left, 0f, big, lift, (long / big * .5f).coerceIn(.5f, 5f), path, if (pen.tinted && color != PINK) PINK else 0)
                }
            }
        }

        /** Very long words are broken between letters. */
        private fun letters(word: Formula.Box): List<Formula.Box> {
            val pens = word.pens
            if (pens.any { it !is Formula.Glyph } || pens.map { (it as Formula.Glyph).y }.distinct().size > 1) return listOf(word)
            return pens.map { p -> (p as Formula.Glyph).let { Formula.Box(listOf(it.copy(x = 0f)), it.width, word.up, word.down) } }
        }

        private fun underline() {
            val row = items.last().marks
            if (row.isEmpty()) return
            val base = row.maxOf { it.y }
            val end = row.filter { it.y > base - 14 }.maxOf { it.x + it.width }.coerceAtMost(wide - 8f)
            val path =
                Path().apply {
                    moveTo(5f, y + 1f)
                    quadTo(end * .5f, y - 2.4f, end + 3f, y + .8f)
                }
            push(Item(y - 3, y + 4, WHITE, stroke = path, pause = 60, duration = 330))
            y += 5f
        }

        private fun rule() {
            val path = Path().apply { moveTo(wide * .3f, y); quadTo(wide * .5f, y + 2, wide * .7f, y - 1) }
            push(Item(y, y + 3, DIM, stroke = path, pause = 60, duration = 240))
            y += 12f
        }

        /** The ring goes a little past its own start, as a quick one does. */
        private fun circle(l: Float, t: Float, r: Float, b: Float) {
            val path = Path()
            val cx = (l + r) / 2
            val cy = (t + b) / 2
            for (i in 0..52) {
                val a = -2.2f + i / 52f * 6.75f
                val k = 1 + .035f * sin(a * 1.7f) + .02f * i / 52f
                // A squarish ring stays clear of the corners of a long answer.
                val u = sign(cos(a)) * abs(cos(a)).pow(.55f)
                val v = sign(sin(a)) * abs(sin(a)).pow(.7f)
                val x = (cx + (r - l) / 2 * u * k).coerceIn(2f, wide - 2f)
                val y = cy + (b - t) / 2 * v * k
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            push(Item(t, b, YELLOW, stroke = path, pause = 120, duration = 620))
        }
    }

    override fun onDraw(canvas: Canvas) {
        val moving = !complete && ValueAnimator.areAnimatorsEnabled()
        val now = if (moving) clock() - epoch else Long.MAX_VALUE
        canvas.save()
        canvas.scale(unit, unit)
        var tip: Item? = null
        var past: Item? = null
        var next: Item? = null
        for (item in items) {
            if (now < item.start) {
                next = item
                break
            }
            past = item
            val t = if (moving) ((now - item.start).toFloat() / item.duration).coerceIn(0f, 1f) else 1f
            if (t < 1f) tip = item
            if (t < 1f || !moving || near(item)) draw(canvas, item, t, now - item.start)
        }
        if (moving && tip == null && past != null && next != null) between(canvas, past, next, now)
        canvas.restore()
        tip?.let { follow((it.bottom * unit).toInt()) }
        if (moving && now < last()) {
            if (isShown) postInvalidateOnAnimation()
        } else if (!told) {
            told = true
            post { finished() }
        }
    }

    private fun first(item: Item) = item.marks.firstOrNull()?.let { it.x to it.y - it.size * .4f } ?: item.measure?.let { it.getPosTan(0f, spot, null); spot[0] to spot[1] } ?: (columns * .5f to item.top)

    private fun last(item: Item) = item.marks.lastOrNull()?.let { it.x + it.width to it.y - it.size * .15f } ?: item.measure?.let { it.getPosTan(it.length, spot, null); spot[0] to spot[1] } ?: (columns * .6f to item.bottom)

    /** The hand rests beside the line while Blu talks about it, then goes over to the next one. */
    private fun between(c: Canvas, past: Item, next: Item, now: Long) {
        val (ax, ay) = last(past)
        val (bx, by) = first(next)
        val rest = smooth(((now - past.end) / 260f).coerceIn(0f, 1f))
        val go = smooth(1 - ((next.start - now) / 300f).coerceIn(0f, 1f))
        val hx = (ax + 16 * rest + sin(now / 430f) * 1.2f * rest).coerceAtMost(columns - 14f)
        val hy = ay + 13 * rest + cos(now / 510f) * 1.1f * rest
        hand.draw(c, hx + (bx - hx) * go, hy + (by - hy) * go, .92f, BluHand.Tool.CHALK, next.color, (.5f * rest + sin(go * PI.toFloat()) * .6f) * (1 - go * go))
    }

    private fun smooth(t: Float) = t * t * (3 - 2 * t)

    private fun near(item: Item): Boolean {
        val scroll = (parent as? View) ?: return true
        val top = scroll.scrollY / unit
        return item.bottom > top - 40 && item.top < top + scroll.height / unit + 40
    }

    private fun draw(c: Canvas, item: Item, t: Float, age: Long) {
        item.ink?.let { ink ->
            c.save()
            val side = item.bottom - item.top
            c.translate((columns - side) / 2, item.top)
            c.scale(side / 100, side / 100)
            ink.draw(c, age * 2, t < 1f)
            c.restore()
            return
        }
        chalk.shader = grain
        chalk.colorFilter = tint(item.color)
        val measure = item.measure
        if (measure != null) {
            p.color = Color.WHITE
            p.shader = grain
            p.colorFilter = chalk.colorFilter
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.1f
            segment.rewind()
            measure.getSegment(0f, measure.length * t, segment, true)
            c.drawPath(segment, p)
            if (t < 1f && measure.getPosTan(measure.length * t, spot, null))
                hand.draw(c, spot[0], spot[1], .92f, BluHand.Tool.CHALK, item.color)
            return
        }
        val marks = item.marks
        if (t >= 1f) {
            for (m in marks) mark(c, m, 1f, item.color)
            return
        }
        val at = t * item.total
        var x = 0f
        var y = 0f
        var up = 0f
        for ((n, m) in marks.withIndex()) {
            if (at < m.from) break
            val done = at - m.from - m.lift
            if (done >= m.cost) {
                mark(c, m, 1f, item.color)
                continue
            }
            if (done <= 0) {
                // On the way from the letter before.
                val old = marks[max(0, n - 1)]
                tip(old, 1f)
                x = spot[0]
                y = spot[1]
                tip(m, 0f)
                val f = smooth(1 + done / m.lift.coerceAtLeast(.01f))
                x += (spot[0] - x) * f
                y += (spot[1] - y) * f
                up = sin(f * PI.toFloat()) * (m.lift * .7f).coerceAtMost(.6f)
            } else {
                mark(c, m, done / m.cost, item.color)
                x = spot[0]
                y = spot[1]
                dust(c, x, m.y, n, item.color)
            }
        }
        hand.draw(c, x, y, .92f, BluHand.Tool.CHALK, item.color, up)
    }

    private fun trace(text: String): Trace? =
        traces.getOrPut(text) {
            chalk.typeface = font
            if (text.length > 1 && text.any { it.code in 0x590..0x1DFF }) null else Trace.of(text, chalk)
        }

    /** Where the chalk is when a part of [m] is drawn, left in [spot]. */
    private fun tip(m: Mark, t: Float) {
        val measure = m.measure
        val trace = if (measure == null) trace(m.text) else null
        if (measure != null) measure.getPosTan(measure.length * t, spot, null)
        else if (trace != null) {
            trace.cover(t.coerceAtLeast(.001f), spot) { _, _ -> }
            spot[0] = m.x + spot[0] * m.size / Trace.SIZE
            spot[1] = m.y + spot[1] * m.size / Trace.SIZE
        } else {
            spot[0] = m.x + m.width * t
            spot[1] = m.y - m.size * (.3f + .2f * sin(t * 7.2f))
        }
    }

    /** Draws the part of [m] that is there at [t] and leaves the tip of the chalk in [spot]. */
    private fun mark(c: Canvas, m: Mark, t: Float, color: Int) {
        val measure = m.measure
        if (measure != null) {
            p.color = Color.WHITE
            p.shader = grain
            p.colorFilter = tint(if (m.tint != 0) m.tint else color)
            p.style = Paint.Style.STROKE
            p.strokeWidth = (m.size * .085f).coerceIn(1.5f, 2.4f)
            if (t >= 1f) c.drawPath(requireNotNull(m.line), p)
            else {
                segment.rewind()
                measure.getSegment(0f, measure.length * t, segment, true)
                c.drawPath(segment, p)
                measure.getPosTan(measure.length * t, spot, null)
            }
            return
        }
        chalk.shader = grain
        chalk.colorFilter = tint(color)
        if (t >= 1f) return letter(c, m)
        val trace = trace(m.text)
        if (trace == null) {
            c.save()
            c.clipRect(m.x - 2, m.y - m.size * 1.6f, m.x + m.width * t, m.y + m.size)
            letter(c, m)
            c.restore()
            return tip(m, t)
        }
        // The letter shows only where the chalk has been.
        val r = m.size * .4f
        val layer = c.saveLayer(m.x - r, m.y - m.size * 1.3f, m.x + m.width + r, m.y + m.size * .7f, null)
        letter(c, m)
        c.saveLayer(m.x - r, m.y - m.size * 1.3f, m.x + m.width + r, m.y + m.size * .7f, keep)
        c.save()
        c.rotate(m.turn, m.x + m.width / 2, m.y)
        c.translate(m.x, m.y)
        c.scale(m.size / Trace.SIZE, m.size / Trace.SIZE)
        trace.cover(t, spot) { path, nib ->
            nibs.strokeWidth = nib
            c.drawPath(path, nibs)
        }
        c.restoreToCount(layer)
        spot[0] = m.x + spot[0] * m.size / Trace.SIZE
        spot[1] = m.y + spot[1] * m.size / Trace.SIZE
    }

    private val keep = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val nibs =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

    private fun tint(color: Int) = filters.getOrPut(color) { PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN) }

    private fun letter(c: Canvas, mark: Mark) {
        chalk.typeface = font
        chalk.textSize = mark.size
        c.save()
        c.rotate(mark.turn, mark.x + mark.width / 2, mark.y)
        c.drawText(mark.text, mark.x, mark.y, chalk)
        c.restore()
    }

    private fun dust(c: Canvas, x: Float, y: Float, n: Int, color: Int) {
        p.shader = null
        p.colorFilter = null
        p.style = Paint.Style.FILL
        p.color = color
        for (i in 0..4) {
            p.alpha = 90 - i * 15
            c.drawCircle(x - 3 + 9 * sin(n * 2.3f + i * 1.9f), y + 3 + i * 3.4f, .7f, p)
        }
    }

    private val segment = Path()
    private val spot = FloatArray(2)

    /** Slate under the finished writing, at a size that suits a photo. */
    fun export(): () -> Boolean {
        val w = columns + 40
        val h = tall + 40
        val factor = min(3f, 4000f / h)
        return exportPage(context, (w * factor).roundToInt(), ceil(h * factor).toInt()) {
            it.drawColor(0xff18201f.toInt())
            it.scale(factor, factor)
            it.translate(20f, 20f)
            val copy = items.toList()
            for (item in copy) draw(it, item, 1f, Long.MAX_VALUE / 4)
        }
    }

    private companion object {
        const val WHITE = 0xfff6f4ea.toInt()
        const val YELLOW = 0xffffe07a.toInt()
        const val AQUA = 0xff9fe3dd.toInt()
        const val PINK = 0xffffa9b8.toInt()
        const val DIM = 0x88f6f4ea.toInt()

        /** Chalk skips over the slate, so it never covers evenly. */
        fun speckle(): Bitmap {
            val side = 48
            val random = Random(8)
            val pixels =
                IntArray(side * side) {
                    val r = random.nextInt(100)
                    val a = if (r < 7) 110 else if (r < 24) 185 else 225 + random.nextInt(30)
                    Color.argb(a, 255, 255, 255)
                }
            return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
                .apply { density = Bitmap.DENSITY_NONE }
        }
    }
}
