package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import dev.mufasaxz.freefall.control.BluFigure
import dev.mufasaxz.freefall.control.BluPose
import kotlin.math.*

/** The receipt describes dispatch, never whether an external app completed a task. */
internal enum class PhoneSignal {
    SENDING,
    WAITING,
    STARTED,
    STOPPED,
}

internal data class PhoneUpdate(
    val id: String,
    val name: String,
    val signal: PhoneSignal,
    val detail: String,
)

/** A single time base keeps Blu's hand, the light trail and the receiving phone in sync. */
internal class TaskMotion(private val colors: Palette) {
    private val ink =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    private val shape = Path()
    private val gleam = if (colors.dark) 0xfffff7ff.toInt() else 0xff7040c4.toInt()
    private val halo = RadialGradient(0f, 0f, 1f, gleam, gleam and 0xffffff, Shader.TileMode.CLAMP)
    private var phase: PhoneSignal? = null
    private var start = 0f
    private var response = Float.POSITIVE_INFINITY
    private var time = 0f
    private var answer = 0f
    private var weight = 0f
    private var working = 0f
    private var actionTime = 0f
    val visible
        get() = weight > .001f || working > .001f

    val shift
        get() = -.105f * weight

    val scale
        get() = 1f - .055f * weight

    fun signal(next: PhoneSignal?, age: Float) {
        if (next == phase && next != PhoneSignal.SENDING) return
        if (next == null) {
            phase = null
            weight = 0f
            return
        }
        if (phase == null || next == PhoneSignal.SENDING) {
            start = age
            response = Float.POSITIVE_INFINITY
        }
        // Draw the complete toss even if the paired phone replies inside one frame.
        if (next == PhoneSignal.STARTED || next == PhoneSignal.STOPPED)
            response = max(.84f, age - start)
        phase = next
    }

    fun frame(age: Float, dt: Float, busy: Boolean, animate: Boolean) {
        if (!animate) {
            working = 0f
            weight = 0f
            return
        }
        time = age - start
        answer = time - response
        weight =
            if (phase == null) 0f
            else Arrival.ease(time / .31f) * (1 - Arrival.ease((answer - .77f) / .42f))
        val active = busy && weight < .001f
        if (active && working < .001f) actionTime = age
        working += ((if (active) 1f else 0f) - working) * (1 - exp(-dt * 10f))
    }

    fun pose(p: BluPose, age: Float) {
        if (working > .001f) {
            val beat = (age - actionTime) * 4.15f
            p.gazeX += (9 * sin(beat) - p.gazeX) * working
            p.gazeY += (7f + 2 * cos(beat) - p.gazeY) * working
            p.roll += 3 * sin(beat - .35f) * working
            p.leftY -= (17f + 7 * sin(beat)) * working
            p.rightY -= (17f - 7 * sin(beat)) * working
            p.leftX += 12 * working
            p.rightX -= 12 * working
        }
        if (weight <= .001f) return
        val wind = sin(PI.toFloat() * (time / .32f).coerceIn(0f, 1f))
        val flick = Arrival.ease((time - .17f) / .26f) * (1 - Arrival.ease((time - .47f) / .5f))
        val lift = if (answer in 0f..0.64f) sin(PI.toFloat() * answer / .64f) else 0f
        val yes = if (phase == PhoneSignal.STARTED) lift else 0f
        val no = if (phase == PhoneSignal.STOPPED) lift else 0f
        p.gazeX += (11 - 5 * yes - p.gazeX) * weight
        p.gazeY += (-5 + 6 * wind - 4 * flick + 8 * yes - p.gazeY) * weight
        p.lean += (4 * flick - 5 * wind + no * sin(answer.coerceAtLeast(0f) * 17) * 4f) * weight
        p.roll += (-5 * wind + 6 * flick + 3 * no) * weight
        p.stretch += (.037f * flick - .038f * wind) * weight
        p.lift += (6 * flick - 4 * wind + 9 * yes) * weight
        p.rightY += (98 - 46 * flick + 18 * wind - 16 * yes - p.rightY) * weight
        p.rightX += (145 + 9 * flick - 18 * wind - p.rightX) * weight
        p.leftY -= (9 * wind + 22 * yes) * weight
        p.grin += (.86f * yes - p.grin) * weight
        p.openLeft *= 1 - .88f * yes
        p.openRight *= 1 - .88f * yes
    }

    private fun light(c: Canvas, x: Float, y: Float, r: Float, alpha: Float) {
        if (r < .001f) return
        c.save()
        c.translate(x, y)
        c.scale(r, r)
        ink.shader = halo
        ink.alpha = (alpha * 152).toInt()
        c.drawCircle(0f, 0f, 1f, ink)
        ink.shader = null
        c.restore()
    }

    fun draw(c: Canvas, age: Float, x: Float, y: Float, size: Float) {
        if (!visible) return
        c.save()
        c.translate(x, y)
        c.scale(size / 160f, size / 160f)
        ink.style = Paint.Style.FILL
        if (working > .001f) {
            val beat = (age - actionTime) * 4.15f
            for (i in -4..4) {
                val k = (1f + cos(beat - i * .59f)) * .5f
                ink.color = gleam
                ink.alpha = ((62 + 190 * k) * working).toInt()
                c.drawCircle(i * 8f, 50f - 5f * k, 1.55f + 1.8f * k, ink)
            }
        }
        if (weight > .001f) phone(c)
        c.restore()
    }

    private fun phone(c: Canvas) {
        val x = 119f
        val y = -37f + 2.3f * sin(time * 3.7f)
        val hit = if (answer in 0f..0.64f) sin(PI.toFloat() * answer / .64f) else 0f
        val bad = phase == PhoneSignal.STOPPED
        val pop = weight * (1 + .13f * hit)
        c.save()
        c.translate(x, y)
        c.rotate(8f - 6f * hit)
        c.scale(pop, pop)
        light(c, 0f, 0f, 39f, .27f)
        ink.color = colors.card
        ink.alpha = (216 * weight).toInt()
        c.drawRoundRect(-15f, -24f, 15f, 24f, 7f, 7f, ink)
        ink.style = Paint.Style.STROKE
        ink.color = colors.accent
        ink.alpha = (250 * weight).toInt()
        ink.strokeWidth = 1.65f
        c.drawRoundRect(-15f, -24f, 15f, 24f, 7f, 7f, ink)
        c.drawLine(-3f, -19.6f, 3f, -19.6f, ink)
        c.drawLine(-4f, 19.6f, 4f, 19.6f, ink)
        ink.style = Paint.Style.FILL
        if (answer < 0) {
            for (i in -1..1) c.drawCircle(6f * i, -2 * sin(7f * time - i), 1.9f, ink)
        } else if (bad) {
            ink.style = Paint.Style.STROKE
            ink.strokeWidth = 2.5f
            c.drawLine(-4.5f, -4.5f, 4.5f, 4.5f, ink)
            c.drawLine(-4.5f, 4.5f, 4.5f, -4.5f, ink)
            ink.style = Paint.Style.FILL
        } else {
            shape.rewind()
            shape.moveTo(-4f, -7f)
            shape.lineTo(7f, 0f)
            shape.lineTo(-4f, 7f)
            shape.close()
            c.drawPath(shape, ink)
        }
        c.restore()
        // A narrow trail leaves the raised hand once, then the phone alone pulses while waiting.
        for (i in 0..13) {
            val u = (time - .34f - i * .017f) / .51f
            if (u !in 0f..1f) continue
            val t = 1f - (1f - u) * (1f - u)
            val cx = 67f + (x - 67f) * t
            val cy = -19f + (y + 19f) * t - 94f * t * (1 - t)
            val alpha = weight * (1 - i / 14f) * (1 - Arrival.ease((u - .7f) / .3f))
            if (i == 0) light(c, cx, cy, 17f, alpha)
            ink.color = gleam
            ink.alpha = (alpha * 252).toInt()
            c.drawCircle(cx, cy, 1.1f + 2.7f * alpha, ink)
        }
        if (!bad && answer in 0f..0.72f) {
            val u = answer / .72f
            val radius = 16f + 29f * (1 - (1 - u).pow(3))
            ink.color = gleam
            ink.alpha = ((1 - u) * weight * 235).toInt()
            repeat(10) {
                val a = it * .6283f + .24f * u
                c.drawCircle(x + radius * cos(a), y + radius * sin(a), (2f + it % 2) * (1 - u), ink)
            }
        }
    }
}

/** Tiny live version of the same figure in the accessibility task strip. */
internal class TaskBlu(c: Context) : Motion(c) {
    private val figure = BluFigure(c)
    private val accent = c.palette().accent

    override fun pause() = 33L

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        figure.resize(min(w, h) * .72f)
    }

    override fun drawFrame(canvas: Canvas, w: Float, h: Float) {
        val animated = ValueAnimator.areAnimatorsEnabled()
        val pose = figure.pose
        val size = min(w, h)
        pose.reset()
        if (animated) {
            pose.openLeft = Arrival.blink(time)
            pose.openRight = pose.openLeft
            pose.gazeX = 7 * sin(time * 3)
            pose.roll = 3 * sin(time * 2.6f)
            pose.rightY -= 16 + 8 * sin(time * 3)
            pose.lift = 3 * sin(time * 3.1f)
        }
        paint.color = accent
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = size * .045f
        val inset = .064f * size
        canvas.drawArc(inset, inset, w - inset, h - inset, time * 130f, 82f, false, paint)
        paint.alpha = 110
        canvas.drawArc(inset, inset, w - inset, h - inset, time * 130f + 136f, 140f, false, paint)
        figure.draw(canvas, w * .5f, h * .5f, size * .72f)
    }
}
