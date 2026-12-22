package dev.mufasaxz.skydive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/** All keyframes use elapsed seconds. The display supplies the frame cadence. */
internal object Arrival {
    fun ease(t: Float): Float {
        val f = t.coerceIn(0f, 1f)
        return f * f * (3 - 2 * f)
    }

    fun rise(t: Float): Float {
        val u = ((t - 1.16f) / .77f).coerceIn(0f, 1f)
        return (1 - (1 - u) * (1 - u)) * 1.12f - .15f * ease((t - 2f) / .32f) +
            .03f * ease((t - 2.32f) / .25f)
    }

    fun blink(t: Float): Float {
        val offset = min(abs(t - 2.33f), abs((t + 1.01f) % 2.74f - 1.48f))
        return .065f + .935f * ease((offset - .02f) / .092f)
    }
}

class BluIntro @JvmOverloads constructor(c: Context, private val greeting: Boolean = true) :
    View(c) {
    private fun part(id: Int) = requireNotNull(context.getDrawable(id)).mutate()

    private val shell = part(dev.freedive.R.drawable.blu_body)
    private val wink = part(dev.freedive.R.drawable.blu_wink)
    private val eyes = part(dev.freedive.R.drawable.blu_eyes)
    private val smile = part(dev.freedive.R.drawable.blu_smile)
    private val left = part(dev.freedive.R.drawable.blu_arm)
    private val right = part(dev.freedive.R.drawable.blu_arm_right)
    private val badge = part(dev.freedive.R.drawable.blu_badge)
    private val parts = listOf(shell, eyes, wink, smile, left, right, badge)
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = c.resources.getFont(dev.freedive.R.font.pip_sans)
        }
    private val orb =
        RadialGradient(
            -.13f,
            -.2f,
            .73f,
            0xfffff9ff.toInt(),
            0xffb29bdf.toInt(),
            Shader.TileMode.CLAMP,
        )
    private val sky = c.applicationContext as Sky
    private val density = resources.displayMetrics.density
    internal var timeline: (() -> Float)? = null
    private var start = -1L
    private var tapped = -20f
    private var look = 0f
    private var pressed = -2f
    private var size = 0f
    var live = false
        set(value) {
            field = value
            invalidate()
        }

    var typing = false
        set(value) {
            field = value
            invalidate()
        }

    private val captions =
        arrayOf(
            "Hey there!",
            "What can I do for you?",
            "I can open a chat",
            "Draw on your screen",
            "Or help on another phone",
        )

    init {
        contentDescription = "Make Blu hop"
        isFocusable = true
        isClickable = true
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        size =
            min(w * (if (greeting) .555f else .51f), h * (if (greeting) .53f else .81f))
                .coerceAtLeast(1f)
        val r = (size / 2).roundToInt()
        for (part in parts) part.setBounds(-r, -r, r, r)
    }

    private fun elapsed() = timeline?.invoke() ?: ((SystemClock.uptimeMillis() - start) / 1000f)

    override fun performClick(): Boolean {
        super.performClick()
        tapped = elapsed()
        invalidate()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (
            event.actionMasked == MotionEvent.ACTION_DOWN ||
                event.actionMasked == MotionEvent.ACTION_MOVE
        ) {
            pressed = elapsed()
            look = (event.x / width.coerceAtLeast(1) * 2 - 1).coerceIn(-1f, 1f)
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        if (start < 0) start = SystemClock.uptimeMillis()
        val animate = ValueAnimator.areAnimatorsEnabled()
        val age = if (animate) elapsed() else 3.7f
        val t = age + if (greeting) 0f else 3.66f
        if (animate && isShown) postInvalidateOnAnimation()
        if (t < 1.16f) return
        val travel = Arrival.rise(t)
        val flight = Arrival.ease((t - 1.31f) / .41f)
        val pulse = if (live) sky.level.coerceIn(0f, 1f) else 0f
        val dip = exp(-((t - 2.33f) * 10).pow(2))
        val hop =
            (age - tapped).let {
                if (animate && it in 0f..0.62f) sin(it / .62f * PI.toFloat()) else 0f
            }
        val head = if (age - pressed < 1.2f) look else sin(t * 1.65f) * .48f + cos(t * .73f) * .35f
        val turn =
            (1 - Arrival.ease((t - 1.75f) / .65f)) * .95f + head * Arrival.ease((t - 1.75f) / .65f)
        val x = width * .5f + size * .022f * sin(t * 1.54f)
        val y =
            height * (if (greeting) .682f else .504f) +
                (1 - travel) * (height * .72f + size * 1.05f) +
                size * (.022f * sin(t * 2.55f) - hop * .15f)
        val scale = .43f + .57f * flight + pulse * .054f
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(scale * (1 + .078f * dip), scale * (1 - .112f * dip))
        canvas.rotate(-turn * 4.6f + 2f * sin(t * 2.7f) + hop * 6f)
        if (flight < 1) {
            canvas.save()
            canvas.scale(size, size)
            paint.shader = orb
            paint.alpha = ((1 - flight) * 255).toInt()
            canvas.drawCircle(0f, 0f, .46f, paint)
            paint.shader = null
            canvas.restore()
        }
        if (flight > 0f) {
            val alpha = (flight * 255).toInt()
            for (p in parts) if (p.alpha != alpha) p.alpha = alpha
            shell.draw(canvas)
            canvas.save()
            canvas.translate(
                turn * size * .102f,
                size * (if (typing) .043f else sin(t * 2.1f) * .012f),
            )
            canvas.scale(1 - abs(turn) * .07f, 1f)
            canvas.save()
            val openness = if (animate) Arrival.blink(t) else 1f
            if (openness < .3f) wink.draw(canvas)
            else {
                canvas.scale(1f, openness, 0f, -size * .119f)
                eyes.draw(canvas)
            }
            canvas.restore()
            smile.draw(canvas)
            canvas.restore()
            canvas.translate(turn * size * .043f, -size * (.008f * sin(t * 2.1f) + hop * .043f))
            canvas.save()
            val beat = 1 + (.025f * sin(t * 3.5f) + pulse * .07f)
            canvas.scale(beat, beat, 0f, size * .21f)
            badge.draw(canvas)
            canvas.restore()
            canvas.save()
            canvas.rotate(hop * -9f, -size * .33f, size * .15f)
            left.draw(canvas)
            canvas.restore()
            canvas.rotate(hop * 9f, size * .33f, size * .15f)
            right.draw(canvas)
        }
        canvas.restore()
        if (greeting && t >= 2.88f) bubble(canvas, t, x, y - size * .57f)
    }

    private fun bubble(c: Canvas, t: Float, x: Float, y: Float) {
        val beat = (t - 2.88f) % 7.15f
        val i =
            when {
                beat < 2f -> 0
                beat < 3.08f -> 1
                beat < 3.86f -> 2
                beat < 4.59f -> 3
                else -> 4
            }
        val begin =
            when (i) {
                0 -> 0f
                1 -> 2f
                2 -> 3.08f
                3 -> 3.86f
                else -> 4.59f
            }
        val a = Arrival.ease((beat - begin) / .22f)
        paint.textSize = 12.6f * density
        val w = paint.measureText(captions[i]) + density * 27
        val h = 33 * density
        val cx = (x - size * .33f).coerceAtLeast(w / 2 + 2 * density)
        c.save()
        c.translate(cx, y - h * .65f)
        c.scale(.66f + .34f * a, .66f + .34f * a)
        paint.color = 0xff808edb.toInt()
        paint.alpha = (a * 60).toInt()
        c.drawCircle(0f, h * .68f, density * 3.5f, paint)
        c.drawRoundRect(-w / 2, -h / 2, w / 2, h / 2, h * .47f, h * .47f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * .9f
        paint.color = 0xffdbdbff.toInt()
        paint.alpha = (a * 46).toInt()
        c.drawRoundRect(-w / 2, -h / 2, w / 2, h / 2, h * .47f, h * .47f, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.alpha = (a * 255).toInt()
        c.drawText(captions[i], 0f, -(paint.ascent() + paint.descent()) * .5f, paint)
        c.restore()
    }
}
