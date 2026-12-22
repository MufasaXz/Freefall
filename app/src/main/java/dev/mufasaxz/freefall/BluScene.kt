package dev.mufasaxz.freefall

import android.content.Context
import android.graphics.*
import dev.mufasaxz.freefall.control.BluFigure
import kotlin.math.*

internal enum class ActivityArt {
    LOOK,
    PAINT,
    SEND,
    RECEIVE,
    DOWNLOAD,
    VISIBLE,
    FOUND,
    PAIR,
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
            ActivityArt.PAINT -> paint(c, t)
            ActivityArt.SEND,
            ActivityArt.RECEIVE,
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

    private fun paint(c: Canvas, t: Float) {
        pose(blu, t, 6f)
        val cycle = (t / 4.8f) % 1f
        val progress = Arrival.ease((cycle / .75f).coerceIn(0f, 1f))
        val wave = progress * 2f * PI.toFloat()
        val tipX = 41f + 17f * sin(wave).pow(3)
        val tipY = 0f - (13 * cos(wave) - 5 * cos(2 * wave) - 2 * cos(3 * wave) - cos(4 * wave))
        val lift = sin(((cycle - .75f).coerceAtLeast(0f)) * 4f * PI.toFloat())
        val gripX = -8f + (tipX - 40f) * .54f - lift * 7
        val gripY = 29f + tipY * .65f - lift * 9
        blu.pose.apply {
            rightX = 144f + (gripX + 8f) * 1.44f
            rightY = 109f + (gripY - 29f) * 1.44f
            gazeY = tipY * .23f
            grin += lift * .43f
            leftY = 105f
            roll = 3 * sin(wave)
        }
        blu.draw(c, -55f, -4f, 133f)
        line(c, 55f, -61f, 22f, 62f, 6f, 0xffbd8655.toInt())
        line(c, 55f, -61f, 93f, 62f, 6f, 0xffbd8655.toInt())
        panel(c, 8f, -47f, 97f, 86f, 7f, deep)
        panel(c, 11f, -44f, 91f, 80f, 5f, 0xfffff6e4.toInt())
        tint(gold)
        c.drawCircle(78f, -24f, 9f, p)
        for (i in 0..1) {
            tint(if (i == 0) lavender else mint)
            path.rewind()
            path.moveTo(16f, 30f)
            path.quadTo(if (i == 0) 42f else 76f, if (i == 0) -49f else -22f, 96f, 30f)
            path.close()
            c.drawPath(path, p)
        }
        panel(c, 3f, 37f, 108f, 6f, 3f, 0xffdba567.toInt())
        // Keep the brush exactly on the curve as the little painter draws it.
        path.rewind()
        for (n in 0..(progress * 96).toInt()) {
            val angle = n * PI.toFloat() / 48f
            val u = 41f + 17f * sin(angle).pow(3)
            val v = -(13 * cos(angle) - 5 * cos(2 * angle) - 2 * cos(3 * angle) - cos(4 * angle))
            if (n == 0) path.moveTo(u, v) else path.lineTo(u, v)
        }
        path.lineTo(tipX, tipY)
        val fade = ((1f - cycle) * 9).coerceIn(0f, 1f)
        tint(coral, fade)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3.2f
        c.drawPath(path, p)
        if (progress >= .99f) {
            tint(coral, fade * ((cycle - .71f) * 10f).coerceIn(0f, 1f))
            c.drawPath(path, p)
            glint(c, 60f, -18f, lift * 6f, gold)
        }
        val tx = tipX - lift * 14f
        val ty = tipY - lift * 10f
        line(c, gripX - 5, gripY + 4, tx, ty, 4.3f, deep)
        line(c, tx - 10, ty + 6, tx - 3, ty + 1.8f, 5f, 0xfffaf1ff.toInt())
        tint(coral)
        c.drawCircle(tx, ty, 3.6f, p)
        tint(0xffffd293.toInt())
        c.drawOval(-121f, 6f, -76f, 32f, p)
        for (i in 0..2) {
            tint(
                when (i) {
                    0 -> mint
                    1 -> coral
                    else -> lavender
                }
            )
            c.drawCircle(-110f + i * 11, 17f, 4.2f, p)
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
}
