package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

/** The few things worth knowing on day one, in the order Blu shows them. */
internal enum class Tour(val title: String, val line: String, val voice: String) {
    ASK(
        "Just ask Blu",
        "Open apps, message people, play music or change settings. Talk or type.",
        "Hi! I’m Blu. Tell me what you need, or type it. I can open apps, send messages, play music and change settings for you.",
    ),
    CLICK(
        "I’ll do the tapping",
        "Say “Click on Library, then on Albums”. It works in apps and on websites.",
        "Want something pressed? Say, click on this, then on that. I turn into a pointer and do it for you, in apps and on websites.",
    ),
    FIND(
        "Half a name is enough",
        "Say “Find my budget and share it”. Blu checks every folder and asks if several match.",
        "Lost a file? Tell me any part of its name. I’ll look in every folder, then open it or share it where you say.",
    ),
    LEARN(
        "Stuck on a question?",
        "Type it or attach a photo. Blu solves it on the board and answers your doubts.",
        "Stuck on a question? Show it to me. I’ll work it out on my blackboard, and you can ask me anything that isn’t clear.",
    ),
    LINK(
        "Link up to three phones",
        "Open Phones on each one. Show the code on one and scan it with the other, on the same Wi-Fi or with Nearby.",
        "I can look after up to three phones. Open Phones on each one, show the code on the first, and scan it with the other. That’s it.",
    ),
    TOGETHER(
        "One voice, every phone",
        "Say “Find my notes on Phone 2 and send them to Phone 3”. Add “on Phone 2” to other requests too.",
        "Now add, on phone 2, to what you ask. I can open things there, find a file, and carry it to another phone. Ready? Let’s go!",
    );

    /** Long enough to read, for people who keep Blu quiet. */
    val millis
        get() = 2600L + line.length * 46L
}

/** One continuous scene. Blu travels between ideas while each set of props comes and goes. */
internal class TourStage(context: Context) : View(context) {
    private val palette = context.palette()
    private val figure = dev.mufasaxz.freefall.control.BluFigure(context)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hand = resources.getFont(R.font.chalk)
    private val text = resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans)
    private val path = Path()
    private val measure = PathMeasure()
    private val spot = FloatArray(2)
    private var now = Tour.ASK
    private var before: Tour? = null
    private var changed = -1L
    private var born = -1L
    private var touched = -9f
    private var from = Seat(0f, 60f, 20f)
    private var seat = Seat(0f, 60f, 20f)
    internal var clock: () -> Long = ::frameTime

    private class Seat(val x: Float, val y: Float, val size: Float)

    init {
        isClickable = true
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setOnClickListener {
            touched = age()
            invalidate()
        }
    }

    private fun age() = if (born < 0) 0f else (clock() - born) / 1000f

    fun show(next: Tour) {
        if (born < 0) born = clock()
        else before = now
        from = seat
        now = next
        changed = clock()
        invalidate()
    }

    private fun rest(scene: Tour, t: Float) =
        when (scene) {
            Tour.ASK -> Seat(0f, 22f, 150f)
            Tour.CLICK -> Seat(0f, 0f, 0f)
            Tour.FIND -> Seat(-92f, 62f, 104f)
            Tour.LEARN -> Seat(-104f, 66f, 104f)
            Tour.LINK -> Seat(0f, -88f + 3 * sin(t * 2.6f), 66f)
            Tour.TOGETHER -> {
                // Blu rides along with the file.
                val u = Arrival.ease(((t % 4.6f) - 1.5f) / 1.5f)
                Seat(-104f + 208f * u, -36f - 74f * sin(PI.toFloat() * u), 62f)
            }
        }

    override fun onDraw(c: Canvas) {
        if (born < 0) show(now)
        val moving = ValueAnimator.areAnimatorsEnabled()
        val t = if (moving) (clock() - changed) / 1000f else 3.4f
        val unit = min(width / 312f, height / 312f)
        c.save()
        c.translate(width / 2f, height / 2f)
        c.scale(unit, unit)
        figure.resize(150 * unit)
        val out = if (moving) Arrival.ease(t / .34f) else 1f
        before?.let { old ->
            if (out < 1f) {
                val w = 330
                c.saveLayerAlpha(-w.toFloat(), -190f, w.toFloat(), 190f, (255 * (1 - out)).toInt())
                c.translate(-70f * out, 0f)
                c.scale(1 - .08f * out, 1 - .08f * out)
                props(c, old, 9f + t, false)
                c.restore()
            }
        }
        val local = max(0f, t - .16f)
        c.save()
        val enter = Arrival.ease(local / .5f)
        c.translate(60f * (1 - enter), 0f)
        if (enter > 0f) props(c, now, local, false)
        c.restore()
        blu(c, t)
        if (enter > 0f) props(c, now, local, true)
        c.restore()
        if (moving && isShown) postInvalidateOnAnimation()
    }

    private fun blu(c: Canvas, t: Float) {
        val goal = rest(now, t)
        val u = Arrival.ease(t / .72f)
        val hop = sin(PI.toFloat() * u) * (if (before == null) 0f else 1f)
        seat =
            Seat(
                from.x + (goal.x - from.x) * u,
                from.y + (goal.y - from.y) * u - 34f * hop,
                from.size + (goal.size - from.size) * u,
            )
        if (seat.size < 4f) return
        val life = age()
        val pose = figure.pose
        pose.reset()
        pose.gazeX = 3 * sin(life * 1.1f) + (goal.x - seat.x).coerceIn(-9f, 9f)
        pose.gazeY = 2 * sin(life * 1.4f)
        pose.roll = 1.8f * sin(life * 2f) + (goal.x - from.x) * .06f * hop
        pose.lift = 2.4f * sin(life * 2.7f)
        pose.stretch = .1f * hop - .07f * exp(-((t - .8f) * 9).pow(2))
        pose.openLeft = 1f - .94f * exp(-((life % 3.7f - 3f) * 13).pow(2))
        pose.openRight = pose.openLeft
        pose.grin = .3f + .3f * max(0f, sin(life * 7.5f))
        val since = life - touched
        if (since in 0f..1.1f) {
            // A poke gets a happy bounce.
            pose.stretch += .13f * exp(-since * 4) * sin(since * 22)
            pose.openLeft = .05f
            pose.openRight = .05f
            pose.grin = 1f
        }
        when (now) {
            Tour.ASK -> {
                pose.rightY = 78f + 13 * sin(life * 8f) * Arrival.ease((2.6f - t) / .5f) + 40 * Arrival.ease((t - 2.4f) / .6f)
                pose.rightX = 148f - 12 * Arrival.ease((t - 2.4f) / .6f)
            }
            Tour.FIND -> pose.rightY = 92f + 5 * sin(life * 5f)
            Tour.LEARN -> {
                pose.rightX = 146f
                pose.rightY = 88f + 9 * sin(life * 3.4f)
            }
            Tour.TOGETHER -> {
                pose.leftY = 84f
                pose.rightY = 84f
            }
            else -> {}
        }
        figure.draw(c, seat.x, seat.y, seat.size)
        if (now == Tour.LEARN) {
            val s = seat.size / 160f * Arrival.ease((t - .5f) / .3f)
            if (s <= 0f) return
            c.save()
            c.translate(seat.x, seat.y)
            c.scale(s, s)
            c.translate(pose.lean, -pose.lift)
            c.rotate(pose.roll)
            c.translate(pose.gazeX * .92f, pose.gazeY - 19f)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3.4f
            p.color = INK
            c.drawCircle(-24f, 0f, 17f, p)
            c.drawCircle(24f, 0f, 17f, p)
            c.drawLine(-7.5f, -2f, 7.5f, -2f, p)
            c.restore()
        }
    }

    private fun fill(color: Int, alpha: Float = 1f) {
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = color
        p.alpha = (Color.alpha(color) * alpha.coerceIn(0f, 1f)).toInt()
    }

    private fun box(c: Canvas, x: Float, y: Float, w: Float, h: Float, r: Float, color: Int, a: Float = 1f) {
        fill(color, a)
        c.drawRoundRect(x, y, x + w, y + h, r, r, p)
    }

    private fun words(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, a: Float = 1f, chalk: Boolean = false, centre: Boolean = true) {
        fill(color, a)
        p.typeface = if (chalk) hand else text
        p.textSize = size
        p.textAlign = if (centre) Paint.Align.CENTER else Paint.Align.LEFT
        c.drawText(s, x, y, p)
    }

    private fun tick(c: Canvas, x: Float, y: Float, r: Float, u: Float) {
        if (u <= 0f) return
        fill(MINT)
        c.drawCircle(x, y, r * back(u), p)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = r * .24f
        p.color = INK
        val k = Arrival.ease((u - .4f) / .6f)
        if (k > 0f) {
            c.drawLine(x - r * .4f, y, x - r * .1f, y + r * .32f, p)
            c.drawLine(x - r * .1f, y + r * .32f, x - r * .1f + r * .55f * k, y + r * .32f - r * .62f * k, p)
        }
    }

    /** Overshoots a little, the way something light lands. */
    private fun back(u: Float): Float {
        val v = u.coerceIn(0f, 1f) - 1
        return 1 + 2.7f * v * v * v + 1.7f * v * v
    }

    private val card
        get() = if (palette.dark) palette.tone(0xff2a2344.toInt()) else palette.tone(0xffffffff.toInt())

    private val faint
        get() = if (palette.dark) palette.tone(0xff554a7c.toInt()) else palette.tone(0xffd9d0f3.toInt())

    private fun props(c: Canvas, scene: Tour, t: Float, front: Boolean) {
        when (scene) {
            Tour.ASK -> ask(c, t, front)
            Tour.CLICK -> if (front) click(c, t)
            Tour.FIND -> find(c, t, front)
            Tour.LEARN -> if (!front) learn(c, t)
            Tour.LINK -> if (!front) link(c, t)
            Tour.TOGETHER -> together(c, t, front)
        }
    }

    private fun ask(c: Canvas, t: Float, front: Boolean) {
        if (!front) {
            for (i in 0..2) {
                val u = (t * .42f + i / 3f) % 1f
                p.shader = null
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.2f
                p.color = palette.accent
                p.alpha = (95 * (1 - u) * Arrival.ease(t / .6f)).toInt()
                c.drawCircle(0f, 20f, 62f + 66f * u, p)
            }
            for (i in 0..5) {
                val u = back((t - .3f - i * .12f) / .5f)
                if (t < .3f + i * .12f) continue
                val a = -2.75f + i * .47f + (if (i > 2) .33f else 0f) + .05f * sin(t * 1.3f + i)
                val x = cos(a) * 128f
                val y = 24f + sin(a) * 104f
                fill(TINTS[i % 4])
                c.drawRoundRect(x - 17 * u, y - 17 * u, x + 17 * u, y + 17 * u, 11 * u, 11 * u, p)
                glyph(c, i, x, y, u)
            }
            return
        }
        val lines = arrayOf("Play some jazz", "Message Sam hello", "Turn the volume up")
        val beat = max(0f, t - .9f)
        val n = (beat / 2.3f).toInt() % lines.size
        val u = beat % 2.3f
        val typed = lines[n].take(((u - .1f) * 22).toInt().coerceIn(0, lines[n].length))
        val show = Arrival.ease(u / .2f) * Arrival.ease((2.3f - u) / .2f) * Arrival.ease((t - .9f) / .3f)
        box(c, -92f, 108f, 184f, 34f, 17f, card, show)
        words(c, typed, -74f, 130f, 14.5f, palette.fg, show, centre = false)
        if (show > .5f) tick(c, 74f, 125f, 9f, (u - 1.25f) / .3f)
    }

    private fun glyph(c: Canvas, i: Int, x: Float, y: Float, u: Float) {
        c.save()
        c.translate(x, y)
        c.scale(u, u)
        fill(INK)
        when (i) {
            0 -> {
                c.drawRoundRect(-8f, -7f, 8f, 4f, 4f, 4f, p)
                path.rewind()
                path.moveTo(-4f, 3f)
                path.lineTo(-5f, 9f)
                path.lineTo(2f, 3f)
                c.drawPath(path, p)
            }
            1 -> {
                path.rewind()
                path.moveTo(-5f, -7.5f)
                path.lineTo(8f, 0f)
                path.lineTo(-5f, 7.5f)
                path.close()
                c.drawPath(path, p)
            }
            2 -> {
                c.drawRoundRect(-9f, -5f, 9f, 7f, 3f, 3f, p)
                c.drawRoundRect(-3.5f, -8f, 3.5f, -4f, 1.5f, 1.5f, p)
                fill(TINTS[2])
                c.drawCircle(0f, 1f, 3.4f, p)
            }
            else -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.6f
                p.strokeCap = Paint.Cap.ROUND
                when (i) {
                    3 -> {
                        c.drawCircle(0f, 0f, 8f, p)
                        c.drawLine(0f, 0f, 0f, -4.5f, p)
                        c.drawLine(0f, 0f, 3.5f, 1.5f, p)
                    }
                    4 -> {
                        for ((k, r) in floatArrayOf(4f, 8f, 5.5f).withIndex())
                            c.drawLine(-6f + k * 6, -r, -6f + k * 6, r, p)
                    }
                    else -> {
                        c.drawCircle(-1.5f, -1.5f, 5.5f, p)
                        c.drawLine(3f, 3f, 8f, 8f, p)
                    }
                }
            }
        }
        c.restore()
    }

    private fun click(c: Canvas, t: Float) {
        val u = Arrival.ease(t / .45f)
        box(c, -100f, -126f, 200f, 252f, 24f, card, u)
        box(c, -84f, -110f, 90f, 13f, 6f, faint, u)
        val loop = 4.4f
        val beat = max(0f, t - .5f) % loop
        val names = arrayOf("Library", "Albums", "Play")
        for (i in 0..2) {
            val at = .75f + i * 1.05f
            val done = Arrival.ease((beat - at) / .2f) * Arrival.ease((loop - beat) / .25f)
            val y = -78f + i * 64f
            val rise = back((t - .2f - i * .09f) / .45f).coerceAtLeast(0f)
            val press = 1 - .05f * exp(-((beat - at) * 9).pow(2))
            c.save()
            c.translate(0f, y + 25f)
            c.scale(rise * press, rise * press)
            box(c, -84f, -25f, 168f, 50f, 15f, if (palette.dark) palette.tone(0xff3a3160.toInt()) else palette.tone(0xfff1ebff.toInt()))
            box(c, -84f, -25f, 168f, 50f, 15f, TINTS[i], done)
            words(c, names[i], -62f, 6f, 16.5f, if (done > .5f) INK else palette.fg, centre = false)
            c.restore()
            if (rise > .9f) tick(c, 62f, y + 25f, 10f, done)
        }
        // Blu arrives as a pointer and visits the rows in order.
        val step = ((beat - .1f) / 1.05f).toInt().coerceIn(0, 2)
        val fromY = if (step == 0) 104f else -53f + (step - 1) * 64f + 6
        val toY = -53f + step * 64f + 6
        val go = Arrival.ease((beat - .1f - step * 1.05f) / .5f)
        val x = 34f + 26f * sin(PI.toFloat() * go)
        val y = fromY + (toY - fromY) * go
        val hit = beat - .72f - step * 1.05f
        if (hit in 0f..0.5f) {
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3.2f * (1 - hit * 2)
            p.color = Color.WHITE
            c.drawCircle(x, y, 6f + 42f * hit, p)
        }
        c.save()
        c.translate(x, y)
        val s = 1.5f * back((t - .3f) / .5f).coerceAtLeast(0f) * (1 - .15f * exp(-((hit - .05f) * 12).pow(2)))
        c.scale(s, s)
        PointerArt.draw(c, p, if (t % 2.4f > 2.28f) .15f else 1f)
        c.restore()
    }

    private fun find(c: Canvas, t: Float, front: Boolean) {
        val loop = 4.8f
        val beat = max(0f, t - .4f) % loop
        val labels = arrayOf("Downloads", "Documents", "Pictures")
        val found = Arrival.ease((beat - 1.9f) / .4f) * Arrival.ease((loop - beat) / .3f)
        if (!front) {
            for (i in 0..2) {
                val u = back((t - .15f - i * .12f) / .5f).coerceAtLeast(0f)
                val y = -118f + i * 66f
                val here = exp(-((beat - .35f - i * .5f) * 4).pow(2))
                val hit = i == 1
                c.save()
                c.translate(58f, y + 24f)
                c.scale(u * (1 + .06f * here), u * (1 + .06f * here))
                fill(if (hit && found > .5f) TINTS[1] else TINTS[0])
                c.drawRoundRect(-72f, -24f, -36f, -6f, 6f, 6f, p)
                c.drawRoundRect(-72f, -18f, 72f, 27f, 10f, 10f, p)
                words(c, labels[i], -56f, 10f, 15f, INK, centre = false)
                c.restore()
            }
            return
        }
        // The lens slides down the folders until the name turns up.
        val scan = (beat / 1.6f).coerceIn(0f, 1f)
        val y = -94f + 132f * Arrival.ease(scan) - 66f * Arrival.ease((beat - 1.5f) / .3f)
        val seen = Arrival.ease((t - .5f) / .3f) * (1 - found)
        if (seen > 0f) {
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = 6f
            p.color = palette.fg
            p.alpha = (255 * seen).toInt()
            c.drawLine(118f, y + 14f, 134f, y + 32f, p)
            c.drawCircle(104f, y, 20f, p)
            fill(Color.WHITE, .25f * seen)
            c.drawCircle(104f, y, 18f, p)
        }
        if (found > 0f) {
            val lift = Arrival.ease((beat - 2f) / .6f)
            c.save()
            c.translate(58f, -28f + 118f * lift)
            c.scale(back(found), back(found))
            box(c, -76f, -21f, 152f, 42f, 13f, Color.WHITE)
            box(c, -66f, -13f, 21f, 26f, 5f, TINTS[3])
            words(c, "budget 2026", -36f, 5.5f, 15f, INK, centre = false)
            c.restore()
            tick(c, 126f, -46f + 118f * lift, 11f, (beat - 2.7f) / .35f * found)
        }
    }

    private fun learn(c: Canvas, t: Float) {
        val u = back(t / .55f).coerceAtLeast(0f)
        c.save()
        c.translate(36f, -34f)
        c.scale(u, u)
        box(c, -112f, -92f, 224f, 176f, 11f, 0xff96673f.toInt())
        box(c, -104f, -84f, 208f, 158f, 6f, 0xff1c2524.toInt())
        val lines = arrayOf("2x + 3 = 11", "2x = 11 − 3", "2x = 8", "x = 4")
        val beat = max(0f, t - .55f) % 7.4f
        val gone = Arrival.ease((7.4f - beat) / .3f)
        for (i in lines.indices) {
            val f = ((beat - i * 1.15f) / .95f).coerceIn(0f, 1f)
            if (f <= 0f) continue
            val y = -48f + i * 37f
            val color = if (i == 3) 0xffffe07a.toInt() else 0xfff6f4ea.toInt()
            words(c, "", 0f, 0f, 27f, color, gone, true, false)
            val w = p.measureText(lines[i])
            c.save()
            c.clipRect(-88f, y - 34f, -86f + (w + 6) * f, y + 14f)
            c.drawText(lines[i], -86f, y, p)
            c.restore()
            if (f < 1f) {
                fill(color)
                c.save()
                c.rotate(38f, -86f + w * f, y - 8)
                c.drawRoundRect(-86f + w * f, y - 11f, -64f + w * f, y - 5f, 3f, 3f, p)
                c.restore()
            }
            if (i == 3 && f >= 1f) {
                path.rewind()
                path.addOval(-98f, y - 30f, -76f + w, y + 13f, Path.Direction.CW)
                measure.setPath(path, false)
                val ring = Path()
                measure.getSegment(0f, measure.length * Arrival.ease((beat - 4.5f) / .5f), ring, true)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.4f
                p.color = color
                p.alpha = (255 * gone).toInt()
                c.drawPath(ring, p)
            }
        }
        c.restore()
    }

    private fun phone(c: Canvas, x: Float, y: Float, s: Float, title: String, tint: Int, inside: () -> Unit) {
        if (s <= 0f) return
        c.save()
        c.translate(x, y)
        c.scale(s, s)
        box(c, -38f, -72f, 76f, 144f, 16f, tint)
        box(c, -34.5f, -68.5f, 69f, 137f, 13f, 0xff17122a.toInt())
        fill(tint)
        c.drawCircle(0f, -61f, 2.4f, p)
        inside()
        words(c, title, 0f, 58f, 11.5f, 0xffece4ff.toInt())
        c.restore()
    }

    private fun link(c: Canvas, t: Float) {
        val loop = 5.4f
        val beat = max(0f, t - .5f) % loop
        val on = Arrival.ease((beat - 2f) / .4f) * Arrival.ease((loop - beat) / .3f)
        for (side in intArrayOf(-1, 1)) {
            // Signals travel out from the first phone once the code is read.
            for (i in 0..5) {
                val u = ((t * .8f + i / 6f) % 1f)
                fill(TINTS[if (side < 0) 1 else 2], on * sin(PI.toFloat() * u))
                c.drawCircle(side * (40f + 46f * u), 50f - 9f * sin(PI.toFloat() * u), 3.4f, p)
            }
        }
        for (i in 0..2) {
            val u = back((t - .1f - i * .13f) / .55f).coerceAtLeast(0f)
            val side = if (i == 0) 0 else if (i == 1) -1 else 1
            val title = if (i == 0) "Main phone" else "Phone ${i + 1}"
            phone(c, side * 118f, 52f, u * (if (i == 0) 1f else .9f), title, TINTS[i]) {
                if (i == 0) code(c, 1 - on)
                else {
                    // A scan line sweeps over the same code.
                    code(c, .5f * (1 - on) * Arrival.ease((beat - .3f) / .4f))
                    val y = -28f + 26f * (1 - cos(beat * 4.2f))
                    p.shader = null
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 2.5f
                    p.color = MINT
                    p.alpha = (255 * (1 - on)).toInt()
                    c.drawLine(-25f, y, 25f, y, p)
                }
                tick(c, 0f, -4f, 19f, (beat - 2f - i * .14f) / .4f * on)
            }
        }
    }

    private fun code(c: Canvas, a: Float) {
        if (a <= 0f) return
        box(c, -25f, -29f, 50f, 50f, 5f, Color.WHITE, a)
        fill(INK, a)
        for (i in 0..8) for (j in 0..8) {
            val corner = (i < 3 || i > 5) && j < 3 || i < 3 && j > 5
            val dot = if (corner) !(i % 6 == 1 && j % 6 == 1) else (i * 7 + j * 13 + i * j) % 3 == 0
            if (dot) c.drawRect(-22.5f + i * 5, -26.5f + j * 5, -17.7f + i * 5, -21.7f + j * 5, p)
        }
    }

    private fun together(c: Canvas, t: Float, front: Boolean) {
        val beat = t % 4.6f
        val u = Arrival.ease((beat - 1.34f) / 1.5f)
        if (!front) {
            val rise = back(t / .5f).coerceAtLeast(0f)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = 3f
            p.color = palette.accent
            for (i in 0..15) {
                val k = i / 15f
                p.alpha = (if (k <= u) 200 else 55).coerceAtMost((255 * rise).toInt().coerceIn(0, 255))
                c.drawPoint(-104f + 208f * k, 4f - 74f * sin(PI.toFloat() * k), p)
            }
            phone(c, -104f, 74f, rise, "Phone 2", TINTS[1]) {
                for (i in 0..2) box(c, -25f, -44f + i * 25f, 50f, 19f, 6f, if (i == 1) TINTS[1] else 0xff352b57.toInt(), if (i == 1) 1 - .6f * u else 1f)
            }
            phone(c, 104f, 74f, rise, "Phone 3", TINTS[2]) {
                box(c, -25f, -19f, 50f, 19f, 6f, TINTS[1], Arrival.ease((beat - 2.8f) / .3f))
                tick(c, 0f, 26f, 13f, (beat - 3f) / .4f)
            }
            val s = Arrival.ease((beat - .1f) / .25f) * Arrival.ease((4.6f - beat) / .2f)
            box(c, -132f, -146f, 264f, 32f, 16f, card, s)
            words(c, "Send my notes from Phone 2 to Phone 3", 0f, -125.5f, 13f, palette.fg, s)
            return
        }
        if (beat in 1.1f..3f) {
            val x = -104f + 208f * u
            val y = -4f - 74f * sin(PI.toFloat() * u)
            c.save()
            c.translate(x, y)
            c.rotate(9f * sin(beat * 6))
            box(c, -17f, -9f, 34f, 27f, 6f, Color.WHITE)
            box(c, -11f, -2f, 22f, 3f, 1.5f, TINTS[3])
            box(c, -11f, 5f, 15f, 3f, 1.5f, faint)
            c.restore()
        }
    }

    private companion object {
        const val INK = 0xff231640.toInt()
        const val MINT = 0xff6fdcc0.toInt()
        val TINTS = SetupStage.TINTS
    }
}
