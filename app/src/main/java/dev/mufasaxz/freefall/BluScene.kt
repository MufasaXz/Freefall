package dev.mufasaxz.freefall

import android.content.Context
import android.graphics.*
import dev.mufasaxz.freefall.control.BluFigure
import kotlin.math.*

internal enum class ActivityArt {
    LOOK,
    SHOP,
    PAINT,
    SEND,
    RECEIVE,
    DOWNLOAD,
    VISIBLE,
    FOUND,
    PAIR,
    THINK,
    TEACH,
}

internal class BluScene(context: Context, private val blu: BluFigure) {
    private val colors = context.palette()
    private val p =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    private val others by lazy { Array(2) { BluFigure(context) } }
    private val coral = 0xfff87188.toInt()
    private val mint = 0xff52cfae.toInt()
    private val lavender = 0xffab8afe.toInt()
    private val gold = 0xffffbb60.toInt()
    private val deep = 0xff312350.toInt()
    private val path = Path()
    private val stroke = Path()
    private val arc = RectF()
    private val accent = colors.accent

    private fun tint(color: Int, alpha: Float = 1f) {
        p.color = color
        p.alpha = (255 * alpha.coerceIn(0f, 1f)).roundToInt()
        p.style = Paint.Style.FILL
    }

    private fun line(c: Canvas, x: Float, y: Float, u: Float, v: Float, w: Float, color: Int) {
        tint(color)
        p.strokeWidth = w
        c.drawLine(x, y, u, v, p)
    }

    private fun panel(c: Canvas, x: Float, y: Float, w: Float, h: Float, r: Float, color: Int) {
        tint(color)
        c.drawRoundRect(x, y, x + w, y + h, r, r, p)
    }

    private fun pose(f: BluFigure, t: Float, look: Float = 0f) {
        f.pose.apply {
            reset()
            gazeX = look
            gazeY = 2f + sin(t * 1.4f)
            roll = 1.75f * sin(t * 2)
            lift = 2.2f * sin(t * 2.7f)
            openLeft = 1f - 0.94f * exp(-((t % 4.2f - 3.3f) * 13).pow(2))
            openRight = openLeft
            grin = .29f + .16f * sin(t * 2f)
        }
    }

    fun draw(
        c: Canvas,
        art: ActivityArt,
        t: Float,
        w: Int,
        h: Int,
        copies: Int,
        percent: Int,
        sinceReady: Float,
    ) {
        val scale = min(w / 280f, h / 174f)
        if (scale <= 0f) return
        c.save()
        c.translate(w * .5f, h * .5f)
        c.scale(scale, scale)
        tint(accent, .07f)
        c.drawOval(-103f, 52f, 103f, 70f, p)
        when (art) {
            ActivityArt.LOOK -> browse(c, t)
            ActivityArt.SHOP -> shop(c, t)
            ActivityArt.PAINT -> paint(c, t)
            ActivityArt.THINK,
            ActivityArt.TEACH -> teach(c, t, art == ActivityArt.THINK)
            ActivityArt.SEND,
            ActivityArt.RECEIVE -> share(c, t, art == ActivityArt.RECEIVE, copies)
            ActivityArt.PAIR -> transfer(c, t, art, copies)
            ActivityArt.DOWNLOAD -> download(c, t, percent, sinceReady)
            ActivityArt.VISIBLE,
            ActivityArt.FOUND -> nearby(c, t, art == ActivityArt.FOUND)
        }
        c.restore()
    }

    private fun browse(c: Canvas, t: Float) {
        pose(blu, t, 2f * sin(t * 3f))
        blu.pose.apply {
            rightY = 123f + 5 * sin(t * 7)
            leftY = 121f - 4 * sin(t * 7)
            gazeY = 6f
        }
        blu.draw(c, 0f, -14f, 143f)
        c.save()
        c.translate(0f, 3f)
        c.rotate(sin(t * 2f))
        panel(c, -51f, 0f, 105f, 62f, 9f, deep)
        panel(c, -48f, 3f, 99f, 56f, 7f, 0xfff4f0ff.toInt())
        c.save()
        c.clipRect(-47f, 14f, 49f, 56f)
        val y = 18f - 20 * Arrival.ease((t % 1.45f - 0.56f) / .53f)
        for (i in 0..3) {
            val top = y + 20 * i
            panel(
                c,
                -42f,
                top,
                14f,
                14f,
                4f,
                when ((i + (t / 1.45f).toInt()) % 3) {
                    0 -> lavender
                    1 -> mint
                    else -> gold
                },
            )
            line(c, -22f, top + 3, 30f, top + 3, 3f, deep)
            line(c, -22f, top + 10, 13f, top + 10, 2.4f, lavender)
        }
        c.restore()
        panel(c, -43f, 6f, 88f, 7f, 3.5f, 0xffdcd0fb.toInt())
        for (i in 0..2) {
            tint(deep, .5f + .45f * sin(t * 5 - i))
            c.drawCircle(i * 5f - 37, 9.5f, 1.3f, p)
        }
        panel(c, -62f, 58f, 127f, 6f, 3f, 0xff8272b7.toInt())
        val x = 28f + 9 * sin(t * 3)
        val a = 30f + 7 * sin(t * 2)
        tint(lavender, .43f)
        c.drawCircle(x, a, 11f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f
        p.color = deep
        c.drawCircle(x, a, 10f, p)
        line(c, x + 7, a + 7, x + 16, a + 16, 4f, deep)
        c.restore()
    }

    /** A smooth rise from [from], held until [leave], then a release that ends at [to]. */
    private fun hold(t: Float, from: Float, top: Float, leave: Float, to: Float) =
        Arrival.ease((t - from) / (top - from)) * Arrival.ease((to - t) / (to - leave))

    /** Puts a palm on a point in the scene, whatever the body is doing. */
    private fun touch(f: BluFigure, right: Boolean, x: Float, y: Float, cx: Float, cy: Float, size: Float, amount: Float = 1f) {
        val pose = f.pose
        val k = 160f / size
        val a = -pose.roll * PI.toFloat() / 180f
        val dx = (x - cx) * k - pose.lean
        val dy = (y - cy) * k + pose.lift
        val u = 80f + (dx * cos(a) - dy * sin(a)) / (1 - pose.stretch * .65f)
        val v = 80f + (dx * sin(a) + dy * cos(a)) / (1 + pose.stretch)
        if (right) {
            pose.rightX += (u - pose.rightX) * amount
            pose.rightY += (v - pose.rightY) * amount
        } else {
            pose.leftX += (u - pose.leftX) * amount
            pose.leftY += (v - pose.leftY) * amount
        }
    }

    private fun product(c: Canvas, kind: Int) {
        when (kind) {
            0 -> {
                // A shirt.
                tint(lavender)
                path.rewind()
                path.moveTo(-4f, -8f)
                path.lineTo(-11f, -4f)
                path.lineTo(-8f, 1f)
                path.lineTo(-6f, 0f)
                path.lineTo(-6f, 9f)
                path.lineTo(6f, 9f)
                path.lineTo(6f, 0f)
                path.lineTo(8f, 1f)
                path.lineTo(11f, -4f)
                path.lineTo(4f, -8f)
                path.quadTo(0f, -4f, -4f, -8f)
                path.close()
                c.drawPath(path, p)
            }
            1 -> {
                // Headphones.
                p.style = Paint.Style.STROKE
                p.color = coral
                p.alpha = 255
                p.strokeWidth = 3f
                arc.set(-8f, -8f, 8f, 9f)
                c.drawArc(arc, 180f, 180f, false, p)
                panel(c, -10.5f, -1f, 6f, 10f, 3f, coral)
                panel(c, 4.5f, -1f, 6f, 10f, 3f, coral)
            }
            else -> {
                // A mug.
                p.style = Paint.Style.STROKE
                p.color = mint
                p.alpha = 255
                p.strokeWidth = 2.6f
                c.drawCircle(6f, 1f, 4.5f, p)
                panel(c, -8f, -7f, 14f, 16f, 4f, mint)
            }
        }
    }

    /** Blu checks three price tags in turn, picks the best and drops it into the basket. */
    private fun shop(c: Canvas, t: Float) {
        val beat = t % SHOP_LOOP
        val row = (beat / .78f).toInt().coerceAtMost(2)
        val picking = beat >= 2.34f
        val pick = ((beat - 2.45f) / .95f).coerceIn(0f, 1f)
        val glide = Arrival.ease(pick)
        val drop = hold(beat, 3.3f, 3.45f, 3.6f, 4.1f)
        val restock = Arrival.ease((beat - 4.2f) / .5f)
        val rows = floatArrayOf(-47f, -7f, 33f)
        val best = 1
        val cx = -52f
        val cy = -8f
        val size = 124f
        pose(blu, t, 7f)
        blu.pose.apply {
            roll *= .4f
            lift += 9f * drop
            grin += .45f * drop
            stretch = -.05f * hold(beat, 3.18f, 3.28f, 3.32f, 3.46f)
        }
        // The pointing hand slides between tags, then carries the winner down.
        val previous = if (row == 0) rows[0] else rows[row - 1]
        val finger =
            if (picking) rows[2] + (rows[best] - rows[2]) * Arrival.ease((beat - 2.34f) / .24f)
            else previous + (rows[row] - previous) * Arrival.ease((beat % .78f) / .26f)
        val bx = -2f
        val by = 44f
        val itemX = 34f + (bx - 34f) * glide
        val itemY = rows[best] + (by - 12f - rows[best]) * glide - 26f * sin(PI.toFloat() * pick)
        val release = Arrival.ease((beat - 3.42f) / .4f)
        val tap = 2f * abs(sin(t * 8f))
        blu.pose.gazeY = finger * .13f + 3
        touch(blu, true, if (pick > 0f) itemX - 15 else 13f - tap, if (pick > 0f) itemY + 7 else finger + 4, cx, cy, size, 1 - release)
        touch(blu, false, -30f, 42f, cx, cy, size)
        // Three shop cards with a picture, a name and a price.
        for (i in 0..2) {
            val chosen = i == best && picking
            val near = if (!picking && row == i) hold(beat % .78f, 0f, .2f, .6f, .78f) else 0f
            c.save()
            c.translate(63f - 4 * near, rows[i])
            val grow = 1f + .06f * near + .05f * (if (chosen) hold(beat, 2.34f, 2.6f, 4.1f, 4.5f) else 0f)
            c.scale(grow, grow)
            panel(c, -45f, -17f, 90f, 34f, 9f, deep)
            panel(c, -43f, -15f, 86f, 30f, 7f, 0xfff8f4ff.toInt())
            panel(c, -40f, -12f, 26f, 24f, 6f, 0xffe9defd.toInt())
            val shelf = if (i == best) 1f - (if (pick > 0f) 1f else 0f) + restock else 1f
            if (shelf > .02f) {
                c.save()
                c.translate(-27f, 0f)
                c.scale(shelf.coerceAtMost(1f), shelf.coerceAtMost(1f))
                product(c, i)
                c.restore()
            }
            line(c, -8f, -6f, if (i == 1) 12f else 20f, -6f, 3f, 0xffb9a4dd.toInt())
            val green = chosen && beat < 4.5f
            panel(c, -10f, 0f, 27f, 11f, 5.5f, if (green) mint else gold)
            tint(deep)
            p.textSize = 8.5f
            c.drawText(if (i == 0) "42" else if (i == 1) "29" else "35", 3.5f, 8.6f, p)
            if (green) {
                val mark = Arrival.ease((beat - 2.36f) / .22f)
                tint(mint)
                c.drawCircle(32f, 0f, 8f * mark, p)
                line(c, 28.5f, .3f, 28.5f + 2.6f * mark, .3f + 2.8f * mark, 2.2f, Color.WHITE)
                line(c, 31f, 3f, 31f + 4.6f * mark, 3f - 6f * mark, 2.2f, Color.WHITE)
            }
            c.restore()
        }
        blu.draw(c, cx, cy, size) {
            if (pick > 0f) {
                it.save()
                it.translate(itemX, itemY + 8f * release)
                it.rotate(-16f * sin(PI.toFloat() * pick))
                it.scale(1f - .15f * glide, 1f - .15f * glide)
                if (restock < .9f) product(it, best)
                it.restore()
            }
            basket(it, bx - 13f, by + 3f * drop)
        }
        glint(c, bx - 30f, by - 26f, 7f * drop, gold)
        glint(c, bx + 9f, by - 31f, 5f * drop, mint)
    }

    /** Blu in glasses. Thinking weighs the question up. Teaching taps along the board and talks. */
    private fun teach(c: Canvas, t: Float, thinking: Boolean) {
        val cx = if (thinking) -34f else -52f
        val size = 134f
        val talk = max(0f, sin(t * 8.4f)) * (.5f + .5f * sin(t * 1.7f))
        pose(blu, t, if (thinking) 5f else 4f)
        blu.pose.apply {
            if (thinking) {
                val ponder = t % 3.6f / 3.6f
                gazeX = 7f * sin(ponder * 2 * PI.toFloat())
                gazeY = -6f + 2 * sin(t * 1.3f)
                roll = 4f * sin(t * 1.25f)
                grin = .1f
            } else {
                gazeX = 7f + 2 * sin(t * 1.1f)
                gazeY = 1f + 3 * sin(t * .9f)
                roll = 1.6f * sin(t * 1.7f)
                grin = .22f + .6f * talk
            }
        }
        val pointX = 50f + 26f * sin(t * 1.15f)
        val pointY = -12f + 16f * sin(t * 1.9f)
        if (thinking) {
            // A mitten taps the chin while ideas float past.
            touch(blu, true, cx + 15f, 21f + 2.4f * max(0f, sin(t * 6f)), cx, 2f, size)
            touch(blu, false, cx - 31f, 41f, cx, 2f, size)
        } else {
            touch(blu, true, 2f, 14f + 4 * sin(t * 1.9f), cx, 2f, size)
            touch(blu, false, cx - 34f, 38f - 9f * talk, cx, 2f, size)
        }
        if (!thinking) {
            panel(c, 14f, -52f, 92f, 86f, 8f, 0xff96673f.toInt())
            panel(c, 19f, -47f, 82f, 72f, 4f, 0xff1d2625.toInt())
            c.save()
            c.clipRect(21f, -45f, 99f, 23f)
            for (i in 0..3) {
                val begin = i * .8f
                val u = Arrival.ease(((t % 5.2f) - begin) / .7f)
                val out = 1 - Arrival.ease(((t % 5.2f) - 4.7f) / .4f)
                val y = -33f + i * 14.5f
                val end = 28f + (if (i == 3) 34f else if (i % 2 == 0) 58f else 46f) * u
                if (u > 0f) {
                    line(c, 28f, y, end, y, 3f, if (i == 3) gold else 0xfff3f1e7.toInt())
                    p.alpha = (255 * out).toInt()
                }
            }
            c.restore()
        }
        blu.draw(c, cx, 2f, size) {
            glasses(it, cx, 2f, size)
            if (!thinking) {
                line(it, 4f, 13f + 4 * sin(t * 1.9f), pointX, pointY, 3f, 0xffd9a062.toInt())
                tint(0xffffffff.toInt())
                it.drawCircle(pointX, pointY, 2.6f, p)
            }
        }
        if (!thinking) return
        val symbols = arrayOf("x²", "√", "÷", "π", "Δ")
        for (i in symbols.indices) {
            val u = (t * .24f + i / 5f) % 1f
            val x = 38f + 52f * u + (if (i % 2 == 0) -11f else 17f)
            val y = 34f - 96f * u
            val show = hold(u, 0f, .2f, .7f, 1f)
            tint(if (i % 2 == 0) lavender else gold, show)
            c.drawCircle(x, y, 12.5f * (.7f + .3f * show), p)
            tint(deep, show)
            p.textSize = 13f
            c.drawText(symbols[i], x, y + 4.6f, p)
        }
        // Every so often, the idea lands.
        val idea = hold(t % 3.6f, 2.5f, 2.75f, 3.2f, 3.55f)
        if (idea > 0f) {
            tint(gold, idea)
            c.drawCircle(cx + 50f, -66f, 9f * idea, p)
            panel(c, cx + 46f, -57f, 8f, 5f * idea, 2f, 0xffcfd3e4.toInt())
            glint(c, cx + 34f, -72f, 5f * idea, gold)
            glint(c, cx + 66f, -74f, 6f * idea, gold)
        }
    }

    /** Drawn in Blu's own space, so the lenses stay on the eyes however Blu leans. */
    private fun glasses(c: Canvas, cx: Float, cy: Float, size: Float) {
        val pose = blu.pose
        c.save()
        c.translate(cx, cy)
        c.scale(size / 160, size / 160)
        c.translate(pose.lean, -pose.lift)
        c.rotate(pose.roll)
        c.translate(pose.gazeX * .92f, pose.gazeY - 19f)
        tint(Color.WHITE, .13f)
        c.drawCircle(-24f, 0f, 17f, p)
        c.drawCircle(24f, 0f, 17f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3.2f
        p.color = deep
        p.alpha = 255
        c.drawCircle(-24f, 0f, 17f, p)
        c.drawCircle(24f, 0f, 17f, p)
        c.drawLine(-7.5f, -2f, 7.5f, -2f, p)
        c.restore()
    }

    private fun basket(c: Canvas, x: Float, y: Float) {
        c.save()
        c.translate(x, y)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f
        p.color = deep
        p.alpha = 255
        arc.set(-17f, -19f, 17f, 13f)
        c.drawArc(arc, 180f, 180f, false, p)
        tint(coral)
        path.rewind()
        path.moveTo(-23f, -4f)
        path.lineTo(23f, -4f)
        path.lineTo(18f, 17f)
        path.quadTo(17f, 20f, 13f, 20f)
        path.lineTo(-13f, 20f)
        path.quadTo(-17f, 20f, -18f, 17f)
        path.close()
        c.drawPath(path, p)
        for (i in -1..1) line(c, i * 10f, 3f, i * 8.5f, 14f, 2.2f, 0xffffd5dd.toInt())
        panel(c, -25f, -7f, 50f, 6f, 3f, 0xffe35775.toInt())
        c.restore()
    }

    private val measure = PathMeasure()
    private val zigzag = Path()
    private val spot = FloatArray(2)

    /** The part of the picture each colour fills, in painting order. */
    private fun shape(stage: Int) {
        path.rewind()
        when (stage) {
            0 -> path.addCircle(80f, -26f, 9.5f, Path.Direction.CW)
            1 -> {
                path.moveTo(12f, 35f)
                path.quadTo(40f, -44f, 82f, 35f)
                path.close()
            }
            2 -> {
                path.moveTo(38f, 35f)
                path.quadTo(76f, -18f, 101f, 26f)
                path.lineTo(101f, 35f)
                path.close()
            }
            else -> {
                path.moveTo(44f, -13f)
                path.cubicTo(26f, -26f, 36f, -39f, 44f, -30f)
                path.cubicTo(52f, -39f, 62f, -26f, 44f, -13f)
                path.close()
            }
        }
    }

    /** Overlapping brush sweeps that cover a shape from top to bottom. */
    private fun sweeps() {
        path.computeBounds(arc, true)
        zigzag.rewind()
        val gap = 6.5f
        var y = arc.top + 2
        var right = true
        zigzag.moveTo(arc.left + 2, y)
        while (y < arc.bottom + 2) {
            zigzag.lineTo(if (right) arc.right - 2 else arc.left + 2, y + gap * .5f)
            y += gap
            right = !right
        }
    }

    /** Dip, sweep the colour on, repeat, then step back and admire the picture. */
    private fun paint(c: Canvas, t: Float) {
        val hues = intArrayOf(gold, lavender, mint, coral)
        val beat = t % PAINT_LOOP
        val stage = (beat / STROKE).toInt()
        val painting = stage < hues.size
        val local = beat - stage * STROKE
        val brushOn = Arrival.ease((local - .52f) / .16f) * Arrival.ease((STROKE - local) / .14f)
        val done = ((local - .66f) / (STROKE - .82f)).coerceIn(0f, 1f)
        val proud = if (painting) 0f else hold(beat - hues.size * STROKE, 0f, .3f, 1.35f, 1.8f)
        val fade = 1f - Arrival.ease((beat - PAINT_LOOP + .4f) / .36f)
        val cx = -60f
        val cy = -2f
        val size = 128f

        // The easel and everything painted so far.
        line(c, 57f, -66f, 24f, 63f, 6f, 0xffbd8655.toInt())
        line(c, 57f, -66f, 92f, 63f, 6f, 0xffbd8655.toInt())
        panel(c, 8f, -50f, 97f, 89f, 7f, deep)
        panel(c, 11f, -47f, 91f, 83f, 5f, 0xfffff6e4.toInt())
        c.save()
        c.clipRect(11f, -47f, 102f, 36f)
        for (i in 0 until min(stage, hues.size)) {
            shape(i)
            tint(hues[i], fade)
            c.drawPath(path, p)
        }
        // Between strokes the brush waits in the paint jar on the easel, on the right arm's own side.
        var tipX = JAR_X
        var tipY = JAR_Y
        if (painting) {
            shape(stage)
            sweeps()
            measure.setPath(zigzag, false)
            measure.getPosTan(measure.length * done, spot, null)
            tipX += (spot[0] - tipX) * brushOn
            tipY += (min(spot[1], 31f) - tipY) * brushOn
            if (done > 0f) {
                stroke.rewind()
                measure.getSegment(0f, measure.length * done, stroke, true)
                c.save()
                c.clipPath(path)
                tint(hues[stage])
                p.style = Paint.Style.STROKE
                p.strokeWidth = 9f
                c.drawPath(stroke, p)
                c.restore()
            }
        }
        c.restore()
        panel(c, 3f, 38f, 108f, 6f, 3f, 0xffdba567.toInt())

        // Two small swirls while the brush is in the paint.
        val dip = if (painting) hold(local, .06f, .16f, .38f, .5f) else 0f
        if (!painting) {
            tipX += (6f - tipX) * proud
            tipY += (-46f - tipY) * proud
        }
        tipX += 2.2f * dip * sin(local * 26f)
        tipY += 1.4f * dip * cos(local * 26f)
        // Hold the brush further back for the far side of the canvas.
        // The hand comes down on the jar from above and holds lower while it paints.
        val gripX = tipX - 21f - (tipX - 22f).coerceAtLeast(0f) * .6f + 3f * proud
        val gripY = tipY - 17f + 27f * brushOn + 40f * proud
        pose(blu, t, 5f)
        blu.pose.apply {
            roll = 2.4f * brushOn * sin(local * 9f) - 3f * proud
            lean = (4f + (tipX - 22f).coerceIn(0f, 70f) * .13f) * brushOn
            gazeX = (tipX * .12f).coerceIn(-6f, 9f)
            gazeY = (tipY * .2f).coerceIn(-7f, 9f)
            lift += 8f * proud * abs(sin(beat * 7f))
            grin += .5f * proud
            if (proud > 0f) openRight = min(openRight, 1f - proud)
        }
        touch(blu, false, -101f, 38f, cx, cy, size)
        touch(blu, true, gripX, gripY, cx, cy, size)
        fun jar() {
            panel(c, JAR_X - 7.5f, JAR_Y - 2f, 15f, 12f, 3.5f, 0xffe9defd.toInt())
            panel(c, JAR_X - 7.5f, JAR_Y - 2f, 15f, 4.2f, 2.1f, hues[min(stage, hues.lastIndex)])
        }
        // In front of the bristles while they are in the paint, behind the arm while it reaches over.
        if (brushOn >= .2f) jar()
        blu.draw(c, cx, cy, size) {
            // The left arm hugs the palette to Blu's side.
            tint(0xffffd293.toInt())
            it.drawOval(-104f, 29f, -54f, 54f, p)
            tint(0xffd9a765.toInt())
            it.drawCircle(-80f, 47f, 3f, p)
            for (i in hues.indices) {
                tint(hues[i])
                it.drawCircle(-84f + i * 7.4f, 36f + 2.5f * sin(i * 1.4f), 3.6f, p)
            }
            // One straight brush through the palm, whichever way the hand holds it.
            val dx = tipX - gripX
            val dy = tipY - gripY
            val tail = min(.4f, 9f / hypot(dx, dy).coerceAtLeast(1f))
            line(it, gripX - dx * tail, gripY - dy * tail, tipX - dx * .24f, tipY - dy * .24f, 4.2f, deep)
            line(it, tipX - dx * .4f, tipY - dy * .4f, tipX - dx * .16f, tipY - dy * .16f, 5f, 0xfffaf1ff.toInt())
            tint(hues[min(stage, hues.lastIndex)])
            it.drawCircle(tipX - 1, tipY + .6f, 4.2f, p)
        }
        if (brushOn < .2f) jar()
        glint(c, 26f, -58f, 7f * proud, gold)
        glint(c, 108f, -45f, 5.5f * proud, lavender)
        glint(c, 98f, 48f, 4.5f * proud, mint)
    }

    private fun file(c: Canvas, x: Float, y: Float, turn: Float, scale: Float) {
        if (scale <= .02f) return
        c.save()
        c.translate(x, y)
        c.rotate(turn)
        c.scale(scale, scale)
        panel(c, -13f, -16f, 26f, 32f, 5.5f, deep)
        panel(c, -11.3f, -14.3f, 22.6f, 28.6f, 4.3f, 0xfffaf6ff.toInt())
        panel(c, -8f, -11f, 16f, 12f, 2.5f, lavender)
        tint(gold)
        c.drawCircle(3.5f, -7f, 2.3f, p)
        line(c, -7f, 5f, 7f, 5f, 1.9f, deep)
        line(c, -7f, 9.5f, 2f, 9.5f, 1.8f, deep)
        c.restore()
    }

    /** Blu lifts a file out of a phone, throws it, and the other Blu catches it in both hands. */
    private fun share(c: Canvas, t: Float, receiving: Boolean, copies: Int) {
        if (receiving) c.scale(-1f, 1f)
        val n = if (copies >= 2) 2 else 1
        val beat = t % SHARE_LOOP
        val lift = Arrival.ease((beat - .1f) / .55f)
        val crouch = hold(beat, .68f, .88f, .92f, 1.04f)
        val throwing = hold(beat, .92f, 1.06f, 1.2f, 1.6f)
        val air = beat >= 1.02f
        val cx = -84f
        val cy = 0f
        val size = 108f
        val fileX = cx
        val fileY = 45f - 24f * lift + 5f * crouch
        pose(blu, t, 3f)
        blu.pose.apply {
            stretch = -.07f * crouch + .06f * throwing
            roll = -5f * crouch + 6f * throwing
            lean = 7f * throwing
            grin += .3f * throwing
            gazeX = 2f + 5f * Arrival.ease((beat - .6f) / .3f)
            gazeY = if (air) -3f else 9f - 7f * lift
        }
        val grip = hold(beat, 0f, .16f, .98f, 1.1f)
        touch(blu, false, fileX - 14f, fileY + 3, cx, cy, size, grip)
        touch(blu, true, fileX + 14f, fileY + 3, cx, cy, size, grip)
        // Both arms follow through towards the other phone.
        touch(blu, false, cx + 16f, 17f, cx, cy, size, throwing)
        touch(blu, true, cx + 53f, -9f, cx, cy, size, throwing)
        blu.draw(c, cx, cy, size) {
            if (!air) file(it, fileX, fileY, -7f * crouch, .55f + .45f * lift)
            phone(it, cx, 52f, .92f)
        }
        for (i in 0 until n) {
            val other = others[i]
            val small = if (n == 1) 108f else 76f
            val k = small / 108f
            val ox = 84f
            val oy = if (n == 1) 0f else -42f + i * 80f
            val start = 1.02f + i * .1f
            val fly = ((beat - start) / .72f).coerceIn(0f, 1f)
            val caught = beat - start - .72f
            val ready = hold(beat, start + .1f, start + .45f, start + .72f, start + .9f)
            val hug = hold(caught, -.06f, .1f, .8f, 1.0f)
            val tuck = Arrival.ease((caught - .75f) / .4f)
            val hop = hold(caught, .05f, .2f, .3f, .55f)
            val holdY = oy + (19f - 3f * hop + 24f * tuck) * k
            pose(other, t + .55f + i, -4f)
            other.pose.apply {
                this.lift += 11f * hop
                grin += .55f * hug
                stretch = -.06f * hold(caught, -.02f, .05f, .08f, .2f)
                roll *= .4f
                gazeX = -7f + 5f * hug
                gazeY = if (caught > 0f) 7f else -5f + 6 * fly
            }
            touch(other, false, ox - 52f * k, oy + 1f * k, ox, oy, small, ready * (1 - hug))
            touch(other, true, ox - 12f * k, oy + 20f * k, ox, oy, small, ready * (1 - hug))
            touch(other, false, ox - 14f * k, holdY + 3 * k, ox, oy, small, hug)
            touch(other, true, ox + 14f * k, holdY + 3 * k, ox, oy, small, hug)
            other.draw(c, ox, oy, small) {
                if (caught >= 0f) file(it, ox, holdY, 5f * hug * sin(t * 6f), k * (1f - tuck))
                phone(it, ox, oy + 52f * k, .92f * k)
            }
            if (fly > 0f && fly < 1f) {
                val endY = oy + 19f * k
                val arch = if (i == 0) 58f else 24f
                fun at(u: Float) {
                    spot[0] = cx + 47f + (ox - cx - 47f) * u
                    spot[1] = -12f + (endY + 12f) * u - arch * sin(PI.toFloat() * u)
                }
                // A short trail shows the direction without covering the file.
                for (j in 1..6) {
                    val u = fly - j * .045f
                    if (u <= 0f) continue
                    at(u)
                    tint(accent, .6f - j * .09f)
                    c.drawCircle(spot[0], spot[1], 4.2f - j * .5f, p)
                }
                at(fly)
                file(c, spot[0], spot[1], -14f + 374f * Arrival.ease(fly), 1f + (k - 1f) * fly)
            }
            glint(c, ox - 34f * k, oy - 26f * k, 8f * hop * k, gold)
            glint(c, ox + 35f * k, oy - 31f * k, 6f * hop * k, mint)
        }
    }

    private fun phone(c: Canvas, x: Float, y: Float, scale: Float) {
        c.save()
        c.translate(x, y)
        c.scale(scale, scale)
        panel(c, -12f, -21f, 24f, 42f, 5f, deep)
        panel(c, -10f, -19f, 20f, 38f, 4f, 0xffe7ddff.toInt())
        panel(c, -5f, -19f, 10f, 3f, 1f, deep)
        panel(c, -7f, -8f, 14f, 15f, 3f, lavender)
        tint(Color.WHITE)
        c.drawCircle(3f, -4f, 1.8f, p)
        line(c, -4f, 2f, 3f, 2f, 1.5f, Color.WHITE)
        c.restore()
    }

    private fun glint(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        if (r <= .1f) return
        tint(color)
        path.rewind()
        path.moveTo(x, y - r)
        path.quadTo(x, y, x + r * .85f, y)
        path.quadTo(x, y, x, y + r)
        path.quadTo(x, y, x - r * .85f, y)
        path.quadTo(x, y, x, y - r)
        c.drawPath(path, p)
    }

    private fun transfer(c: Canvas, t: Float, art: ActivityArt, copies: Int) {
        val n = if (copies >= 2) 2 else 1
        val pairing = art == ActivityArt.PAIR
        val hue = if (pairing) mint else accent
        if (art == ActivityArt.RECEIVE) c.scale(-1f, 1f)
        pose(blu, t, 5f)
        val beat = sin(PI.toFloat() * 2 * t / 2.65f)
        blu.pose.rightY = 108f + 6 * beat
        blu.pose.gazeY = -beat * 3
        blu.draw(c, -82f, 1f, 108f)
        phone(c, -51f, 27f + beat * 2, 1f)
        for (i in 0 until n) {
            val other = others[i]
            val y = if (n == 1) 0f else -40f + i * 81f
            val phase = (t / 2.65f + 1f - i * .23f) % 1f
            val f = Arrival.ease((phase / .77f).coerceIn(0f, 1f))
            val landing = sin(((phase - .7f) / .3f).coerceIn(0f, 1f) * PI.toFloat())
            pose(other, t + .55f + i, -5f)
            other.pose.leftY = 107f - 10 * landing
            other.pose.grin += landing * .46f
            other.pose.lift += landing * 7
            val size = if (n == 1) 108f else 74f
            other.draw(c, 83f, y, size)
            val x = 83f - size * .3f
            val bottom = y + size * .25f - 4f * landing
            phone(c, x, bottom, size / 108f)
            val origin = 24f + beat * 2f
            val arch = if (i == 0) 43f else 16f
            for (k in 1..16) {
                val u = k / 17f
                val tail = (1f - abs(u - f) * 4).coerceAtLeast(0f)
                tint(hue, .22f + tail * .68f)
                c.drawCircle(
                    -44f + (x + 39f) * u,
                    origin + (bottom - origin) * u - sin(PI.toFloat() * u) * arch,
                    1.1f + tail,
                    p,
                )
            }
            val lift = sin(f * PI.toFloat()).coerceAtLeast(0f)
            if (lift > .01f) {
                val scale = min(1f, lift * 2.7f)
                c.save()
                c.translate(-44f + (x + 39f) * f, origin + (bottom - origin) * f - lift * arch)
                c.rotate(-14f + f * 28)
                c.scale(scale, scale)
                tint(hue, .12f)
                c.drawCircle(0f, 0f, 21f, p)
                panel(c, -11f, -14f, 22f, 28f, 5f, deep)
                panel(c, -9.5f, -12.5f, 19f, 25f, 4f, 0xfffaf6ff.toInt())
                if (pairing) {
                    line(c, -5f, 0f, -1f, 4f, 2.5f, deep)
                    line(c, -1f, 4f, 5f, -4f, 2.5f, deep)
                } else {
                    panel(c, -6f, -8f, 12f, 10f, 2f, lavender)
                    tint(gold)
                    c.drawCircle(2f, -5f, 2f, p)
                    line(c, -5f, 5f, 5f, 5f, 1.6f, deep)
                    line(c, -5f, 8f, 1f, 8f, 1.5f, deep)
                }
                c.restore()
            }
            glint(c, x - 18, bottom - 19, landing * 7f, gold)
            glint(c, x + 15, bottom - 22, landing * 4f, mint)
        }
    }

    private fun download(c: Canvas, t: Float, percent: Int, sinceReady: Float) {
        pose(blu, t)
        blu.pose.apply {
            leftY = 110 + 9 * sin(t * 3)
            rightY = 110 - 9 * sin(t * 3)
        }
        val complete = percent == 100
        if (complete) blu.pose.play(dev.mufasaxz.freefall.control.BluPose.Move.CHEER, sinceReady * 1.35f, .65f)
        tint(accent, .16f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 4.3f
        arc.set(-74f, -82f, 74f, 66f)
        c.drawArc(arc, 0f, 360f, false, p)
        p.color = if (complete) mint else accent
        c.drawArc(
            arc,
            if (percent < 0) t * 92f else -90f,
            if (percent < 0) 85f else percent * 3.6f,
            false,
            p,
        )
        blu.draw(c, 0f, -11f, 130f)
        if (complete) {
            val f = ((sinceReady - .12f) / .94f).coerceIn(0f, 1f)
            val rise = 1f - (1 - f) * (1 - f)
            for (i in 0..7) {
                val side = if (i % 2 == 0) -1f else 1f
                val index = (i / 2).toFloat()
                val x = side * (64f + (17f + 11 * index) * rise)
                val y = -12f - (76f - 22 * index) * rise + 38 * f * f
                val r = (if (i % 3 == 1) 5f else 3.4f) * sin(PI.toFloat() * f)
                tint(if (i % 3 == 1) gold else if (i % 2 == 0) lavender else mint)
                c.drawOval(x - r, y - r * .29f, x + r, y + r * .29f, p)
                c.drawOval(x - r * .29f, y - r, x + r * .29f, y + r, p)
            }
        }
        for (i in 0..5) {
            val u = (t * .82f + i / 6f) % 1f
            val opacity = if (complete) 1f - Arrival.ease(sinceReady / .34f) else 1f
            tint(if (i % 2 == 0) lavender else mint, sin(u * PI.toFloat()) * opacity)
            c.drawCircle(
                (if (i % 2 == 0) -1 else 1) * (90f + 4 * sin(i + t * 3)),
                50 - u * 103f,
                2.8f,
                p,
            )
        }
        panel(c, -31f, 42f, 62f, 28f, 14f, deep)
        tint(Color.WHITE)
        p.textSize = 14f
        c.drawText(if (percent < 0) "•••" else "$percent%", 0f, 61f, p)
    }

    private fun nearby(c: Canvas, t: Float, found: Boolean) {
        pose(blu, t, if (found) 6f else 0f)
        if (found) {
            blu.pose.rightX = 164f
            blu.pose.rightY = 70 + 5 * sin(t * 3)
            blu.draw(c, -42f, 0f, 128f)
            phone(c, 72f, 3 * sin(t * 2), 2.25f)
            for (i in 0..2) {
                tint(accent, .56f + .38f * sin(t * 4 - i))
                c.drawCircle(78f + 10 * i, -55f + i * 5, 2.5f, p)
            }
        } else {
            for (i in 0..3) {
                val f = (t * .48f + i / 4f) % 1f
                tint(accent, 1 - f)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.6f
                val r = 56f + f * 72
                arc.set(-r, -r, r, r)
                c.drawArc(arc, -29f, 58f, false, p)
                c.drawArc(arc, 151f, 58f, false, p)
            }
            blu.draw(c, 0f, -5f, 119f)
            phone(c, 0f, 37f, 1.23f)
        }
    }

    internal companion object {
        const val SHOP_LOOP = 4.8f
        const val STROKE = 1.75f
        private const val JAR_X = 19f
        private const val JAR_Y = 29f
        const val PAINT_LOOP = STROKE * 4 + 2.2f
        const val SHARE_LOOP = 3.3f
    }
}
