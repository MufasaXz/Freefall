package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.ViewGroup
import java.util.Random
import kotlin.math.*

/** The moving set around Blu on each setup step. It answers touches and choices. */
internal class SetupStage(private val palette: Palette) {
    private val p =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
    private val box = RectF()
    private var kicked = -9f
    private var spin = 0f
    private var energy = 0f
    private var touchX = 0f
    private var last = -1f

    /** A choice was made or Blu was touched. The set speeds up, then settles. */
    fun kick(at: Float, side: Float = 0f) {
        kicked = at
        touchX = side
    }

    /** [unit] is one hundredth of Blu's size, and ([x], [y]) is Blu's middle. */
    fun draw(c: Canvas, step: Int, t: Float, x: Float, y: Float, unit: Float, front: Boolean, half: Float) {
        if (!front) {
            val dt = if (last < 0) 0f else (t - last).coerceIn(0f, .1f)
            last = t
            energy = exp(-(t - kicked).coerceAtLeast(0f) * 1.7f)
            spin += dt * (.32f + 5.2f * energy)
        }
        val enter = Arrival.ease((t - .12f) / .85f)
        if (enter <= 0f) return
        c.save()
        c.translate(x, y)
        c.scale(unit, unit)
        when (step) {
            1 -> globe(c, enter, front)
            2 -> voice(c, t, enter, front, half / unit)
            3 -> if (!front) windows(c, t, enter)
        }
        c.restore()
        p.alpha = 255
    }

    /** Blu stands in front of a turning globe while currencies circle it. */
    private fun globe(c: Canvas, enter: Float, front: Boolean) {
        val r = 60f * (.72f + .28f * enter)
        if (!front) {
            p.style = Paint.Style.FILL
            p.color = palette.accent
            p.alpha = (24 * enter).toInt()
            c.drawCircle(0f, 0f, r, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = .9f
            p.alpha = (105 * enter).toInt()
            c.drawCircle(0f, 0f, r, p)
            for (i in 0 until 6) {
                val k = cos(spin * .8f + i * PI.toFloat() / 6)
                box.set(-r * abs(k), -r, r * abs(k), r)
                p.alpha = (enter * (28 + 60 * abs(k))).toInt()
                c.drawArc(box, if (k > 0) -90f else 90f, 180f * enter, false, p)
            }
            for (lat in -2..2) {
                val v = lat * .32f
                val w = r * sqrt(1 - v * v)
                box.set(-w, r * v - w * .13f, w, r * v + w * .13f)
                p.alpha = (enter * 50).toInt()
                c.drawArc(box, 0f, 180f, false, p)
            }
        }
        val signs = arrayOf("₹", "$", "€", "£", "¥", "₩")
        for (i in signs.indices) {
            val a = spin + i * 2 * PI.toFloat() / signs.size
            val depth = sin(a)
            if ((depth > 0) != front) continue
            val x = cos(a) * r * 1.42f
            val y = depth * r * .28f - cos(a) * 12f
            val s = enter * (.78f + .27f * depth)
            coin(c, x, y, 11.5f * s, signs[i], i, (enter * (170 + 85 * depth)).toInt().coerceIn(0, 255))
        }
    }

    private fun coin(c: Canvas, x: Float, y: Float, r: Float, text: String, i: Int, alpha: Int) {
        p.style = Paint.Style.FILL
        p.color = TINTS[i % TINTS.size]
        p.alpha = alpha
        c.drawCircle(x, y, r, p)
        p.color = 0xff231640.toInt()
        p.alpha = alpha
        p.textSize = r * 1.15f
        c.drawText(text, x, y + r * .41f, p)
    }

    /** A ring of sound around Blu. A touch sends a louder wave from that side. */
    private fun voice(c: Canvas, t: Float, enter: Float, front: Boolean, edge: Float) {
        if (front) {
            // Two phrases rise and pop, one after another.
            val lines = arrayOf("Hey Blu", "Play music", "Send a message", "Draw a cat")
            for (k in 0..1) {
                val at = t * .36f + k * .5f
                val u = at % 1f
                val text = lines[(at.toInt() * 2 + k) % lines.size]
                val show = Arrival.ease(u / .16f) * Arrival.ease((1f - u) / .2f) * enter
                if (show <= .02f) continue
                p.textSize = 10.5f
                val w = p.measureText(text) + 17
                val x = min(96f, edge - w / 2 - 1) * (if (k == 0) -1 else 1)
                val y = 30f - 52f * u
                c.save()
                c.translate(x, y)
                c.scale(.8f + .2f * show, .8f + .2f * show)
                p.style = Paint.Style.FILL
                p.color = if (k == 0) palette.accent else TINTS[2]
                p.alpha = (show * 255).toInt()
                c.drawRoundRect(-w / 2, -10f, w / 2, 10f, 10f, 10f, p)
                p.color = 0xff231640.toInt()
                p.alpha = (show * 255).toInt()
                c.drawText(text, 0f, 3.7f, p)
                c.restore()
            }
            return
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.5f
        for (i in 0 until 72) {
            val a = i * 2 * PI.toFloat() / 72
            val talk = .5f + .5f * sin(t * 2.1f)
            val wave = abs(sin(a * 3 + t * 3.4f) * sin(a * 5 - t * 2.3f))
            val near = max(0f, cos(a) * touchX)
            val high = (3f + 13f * wave * talk + energy * (9f + 17f * near)) * enter
            val r = 53f
            p.color = TINTS[i / 18 % TINTS.size]
            p.alpha = (enter * (95 + 130 * wave)).toInt()
            c.drawLine(cos(a) * r, sin(a) * r, cos(a) * (r + high), sin(a) * (r + high), p)
        }
    }

    /** Small app windows. A finger visits each one and finishes a little job in it. */
    private fun windows(c: Canvas, t: Float, enter: Float) {
        val loop = 6.6f
        val beat = (t + 9f * energy * .06f) % loop
        val spots = arrayOf(-96f to -25f, 96f to -30f, -93f to 34f)
        val last = 84f to 33f
        for (i in 0..3) {
            val (x, y) = if (i < 3) spots[i] else last
            val rise = Arrival.ease((t - .15f - i * .11f) / .5f)
            val on = Arrival.ease((beat - .55f - i * 1.5f) / .22f) * (1 - Arrival.ease((beat - 6.1f) / .4f))
            val press = exp(-((beat - .5f - i * 1.5f) * 8).pow(2))
            c.save()
            c.translate(x * (.7f + .3f * rise), y + 14f * (1 - rise) + 2.2f * sin(t * 1.4f + i))
            val s = (1 - .09f * press + .05f * energy) * (.8f + .2f * rise)
            c.scale(s, s)
            p.style = Paint.Style.FILL
            p.color = if (palette.dark) palette.tone(0xff2a2344.toInt()) else palette.tone(0xffffffff.toInt())
            p.alpha = (245 * rise * enter).toInt()
            c.drawRoundRect(-27f, -22f, 27f, 22f, 7f, 7f, p)
            p.color = TINTS[i]
            p.alpha = (255 * rise * enter).toInt()
            c.drawRoundRect(-22f, -17f, -8f, -3f, 4f, 4f, p)
            p.alpha = (90 * rise * enter).toInt()
            c.drawRoundRect(-3f, -15f, 21f, -11f, 2f, 2f, p)
            c.drawRoundRect(-3f, -8f, 12f, -4f, 2f, 2f, p)
            c.drawRoundRect(-22f, 5f, 22f, 15f, 5f, 5f, p)
            p.alpha = (255 * on * enter).toInt()
            c.drawRoundRect(-22f, 5f, -22f + 44f * on, 15f, 5f, 5f, p)
            if (on > .1f) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2f
                p.color = 0xff231640.toInt()
                p.alpha = (255 * on * enter).toInt()
                c.drawLine(-3.5f, 10f, -1f, 12.5f, p)
                c.drawLine(-1f, 12.5f, 4f, 7.5f, p)
            }
            c.restore()
        }
        // The finger glides between windows and taps.
        val at = (beat / 1.5f).toInt().coerceIn(0, 3)
        val from = if (at == 0) last else spots[at - 1]
        val to = if (at < 3) spots[at] else last
        val go = Arrival.ease((beat - at * 1.5f) / .44f)
        val fx = from.first + (to.first - from.first) * go
        val fy = from.second + (to.second - from.second) * go - 26f * sin(PI.toFloat() * go) + 10f
        val press = exp(-((beat - .5f - at * 1.5f) * 8).pow(2))
        p.style = Paint.Style.FILL
        p.color = palette.accent
        p.alpha = (80 * enter * press).toInt()
        c.drawCircle(fx, fy, 9f + 10f * press, p)
        p.color = Color.WHITE
        p.alpha = (225 * enter).toInt()
        c.drawCircle(fx, fy, 6.4f - 1.3f * press, p)
    }

    companion object {
        val TINTS =
            intArrayOf(0xffb69bff.toInt(), 0xffffc870.toInt(), 0xff6fdcc0.toInt(), 0xffff9db0.toInt())
    }
}

/** One burst of paper when setup finishes. It removes itself and never takes a touch. */
internal class Celebration(context: Context) : View(context) {
    private class Bit(val x: Float, val push: Float, val up: Float, val turn: Float, val color: Int, val size: Float)

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val start = frameTime()
    private val bits =
        Random(6).let { r ->
            List(84) {
                Bit(
                    if (it % 2 == 0) 0f else 1f,
                    .12f + .62f * r.nextFloat(),
                    .62f + .75f * r.nextFloat(),
                    (r.nextFloat() - .5f) * 900,
                    SetupStage.TINTS[it % 4],
                    4f + 5f * r.nextFloat(),
                )
            }
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(c: Canvas) {
        val t = (frameTime() - start) / 1000f
        if (t > 2.6f) {
            post { (parent as? ViewGroup)?.removeView(this) }
            return
        }
        val d = resources.displayMetrics.density
        for (b in bits) {
            val drag = (1 - exp(-t * 2.1f)) / 2.1f
            val x = b.x * width + (if (b.x == 0f) 1 else -1) * b.push * width * 1.9f * drag
            val y = height * (.72f - b.up * 1.75f * drag + .3f * t * t)
            p.color = b.color
            p.alpha = (255 * (1 - Arrival.ease((t - 1.8f) / .7f))).toInt()
            c.save()
            c.translate(x, y)
            c.rotate(b.turn * t)
            c.scale(1f, cos(t * 7 + b.turn))
            c.drawRoundRect(-b.size * d, -b.size * .5f * d, b.size * d, b.size * .5f * d, d, d, p)
            c.restore()
        }
        postInvalidateOnAnimation()
    }

    companion object {
        fun over(root: ViewGroup) {
            if (ValueAnimator.areAnimatorsEnabled())
                root.addView(Celebration(root.context), ViewGroup.LayoutParams(-1, -1))
        }
    }
}
