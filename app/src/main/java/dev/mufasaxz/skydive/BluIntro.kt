package dev.mufasaxz.skydive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.*

/** Elapsed time, in seconds, keeps the same beats on 60, 90 and 120 Hz displays. */
internal object Arrival {
    fun ease(t: Float): Float {
        val f = t.coerceIn(0f, 1f)
        return f * f * (3f - 2f * f)
    }

    fun rise(t: Float): Float {
        val u = (t - .46f).coerceAtLeast(0f)
        return 1 - exp(-5.25f * u) * (cos(7.7f * u) + .682f * sin(7.7f * u))
    }

    fun blink(t: Float): Float {
        val offset = abs((t + 1.88f) % 3.18f - 3.04f)
        return .10f + .90f * ease((offset - .028f) / .09f)
    }
}

class BluIntro(c: Context) : View(c) {
    private val shell = requireNotNull(c.getDrawable(dev.freedive.R.drawable.blu_shell))
    private val face = requireNotNull(c.getDrawable(dev.freedive.R.drawable.blu_eyes))
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val messages =
        arrayOf("Hi, I’m Blu!", "Let’s draw together.", "Need a hand?", "Try “Click a photo”")
    private val font =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            color = Color.WHITE
        }
    private var started = -1L
    private var hop = -10f
    private var offset = 0
    private val density = resources.displayMetrics.density
    private val halo = RadialGradient(0f, 0f, 1f, 0x78488eff, 0x004580ff, Shader.TileMode.CLAMP)

    init {
        contentDescription = "Blu, the Skydive robot. Tap to say hello."
        isFocusable = true
        setOnClickListener {
            hop = seconds()
            offset++
            invalidate()
        }
    }

    private fun seconds() = (SystemClock.uptimeMillis() - started) / 1000f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Render at display resolution even when the body is momentarily stretched.
        val side = min(w, h).coerceAtLeast(2) / 2
        shell.setBounds(-side, -side, side, side)
        face.bounds = shell.bounds
        font.textSize = min(resources.displayMetrics.scaledDensity * 14f, w * .069f)
    }

    override fun onDraw(canvas: Canvas) {
        if (started < 0) started = SystemClock.uptimeMillis()
        val animate = ValueAnimator.areAnimatorsEnabled()
        val t = if (animate) seconds() else 1.96f
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 1 || h < 1) return
        val r = min(w * .294f, h * .275f)
        val cx = w / 2
        val pop = Arrival.rise(t)
        val lift = if (animate) sin(PI.toFloat() * ((t - hop) / .56f).coerceIn(0f, 1f)) else 0f
        val cy = h * .56f + (1 - pop) * h * .42f + r * (.046f * sin(t * 2.35f) - lift * .20f)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.save()
        canvas.scale(r * 1.86f, r * 1.65f)
        brush.shader = halo
        brush.alpha = (248 * Arrival.ease(t / .92f)).toInt()
        canvas.drawCircle(0f, 0f, 1f, brush)
        brush.shader = null
        canvas.restore()

        // Start with a single light. Its satellites rise, then fall into a tilted orbit.
        val unfold = Arrival.ease((t - .50f) / .48f)
        val seed = Arrival.ease(t / .46f) * (1 - unfold)
        brush.color = 0xffc5faff.toInt()
        canvas.drawCircle(0f, 0f, r * .25f * seed, brush)
        val gather = Arrival.ease((t - .17f) / .95f)
        val angle = t * .37f
        for (i in 0 until 92) {
            val a = i * 2.39996f + angle
            val radius = r * gather * (1.16f + .24f * sin(i * 72.32f) + lift * .33f)
            val x = radius * cos(a)
            val depth = sin(a)
            val y = radius * (.55f * depth - .32f * cos(a))
            if (depth > 0) continue
            satellite(canvas, i, x, y, r, gather)
        }

        canvas.save()
        val size = r * (.21f + pop * .81f) / shell.bounds.right
        val squash = .1f * sin((t - .46f) * 14) * (1 - Arrival.ease((t - .46f) / 1.1f))
        canvas.scale(size * (1 - squash), size * (1 + squash))
        canvas.rotate((pop - 1) * 19 + 3.8f * sin(t * 1.7f) + lift * 8)
        val opacity = (unfold * 255).roundToInt()
        shell.alpha = opacity
        shell.draw(canvas)
        val side = shell.bounds.right.toFloat()
        canvas.translate(side * .048f * sin(t * 1.8f), side * .025f * cos(t * 2.3f))
        canvas.scale(1f, Arrival.blink(t), 0f, .09f * side)
        face.alpha = opacity
        face.draw(canvas)
        canvas.restore()

        for (i in 0 until 92) {
            val a = i * 2.39996f + angle
            val depth = sin(a)
            if (depth <= 0f) continue
            val radius = r * gather * (1.16f + .24f * sin(i * 72.32f) + lift * .33f)
            val x = radius * cos(a)
            val y = radius * (.55f * depth - .32f * cos(a))
            if (abs(x) > .88f * r || y > .75f * r || unfold < .85f)
                satellite(canvas, i, x, y, r, gather)
        }
        canvas.restore()
        val elapsed = (t - 1.56f).coerceAtLeast(0f)
        val cycle = elapsed % 2.65f
        val f = Arrival.ease(cycle / .27f) * Arrival.ease((2.65f - cycle) / .22f)
        if (f > 0) {
            val msg = messages[((elapsed / 2.65f).toInt() + offset) % messages.size]
            val pad = min(16 * density, .12f * r)
            val half = min(w * .48f, font.measureText(msg) / 2 + pad)
            val tall = font.textSize * 1.24f
            val x = max(half + 2, cx - r * .59f)
            val y = max(tall + 2, h * .56f - r * 1.28f - tall + (1 - f) * 8 * density)
            canvas.save()
            canvas.scale(.85f + .15f * f, .85f + .15f * f, x, y + tall)
            brush.color = Color.argb((53 * f).toInt(), 177, 211, 255)
            canvas.drawRoundRect(x - half, y - tall, x + half, y + tall, tall, tall, brush)
            canvas.drawCircle(x + half * .45f, y + tall * 1.34f, tall * .19f, brush)
            canvas.drawCircle(x + half * .52f, y + tall * 1.72f, tall * .10f, brush)
            font.alpha = (255 * f).toInt()
            canvas.drawText(msg, x, y - (font.ascent() + font.descent()) * .5f, font)
            canvas.restore()
        }
        if (animate && isShown) postInvalidateOnAnimation()
    }

    private fun satellite(c: Canvas, i: Int, x: Float, y: Float, r: Float, f: Float) {
        brush.color = if (i % 3 == 0) 0xffaffaff.toInt() else 0xff91b6ff.toInt()
        brush.alpha = ((.5f + .45f * cos(i * 4.7f)) * f * 230).toInt()
        c.drawCircle(x, y, r * (.011f + (i % 6) * .0034f), brush)
    }
}
