package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

/** Violet dusk falls into black behind Blu. Ultron has a low fire instead. A chat dims it. */
class Backdrop(c: Context) : View(c) {
    internal enum class Stage(val light: Float) {
        HOME(1f),
        LISTEN(1f),
        CHAT(.52f),
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val colors = c.palette()
    private var fill: Shader? = null
    private var glow: Shader? = null
    private var plain: Shader? = null
    private var dawn: Shader? = null
    private var lit = false
    private var light = Stage.HOME.light
    private var stage = Stage.HOME
    private var motion: ValueAnimator? = null

    var home = false
        set(value) {
            field = value
            if (!value) show(Stage.HOME, false)
            invalidate()
        }

    var intro = false
        set(value) {
            field = value
            restart()
        }

    internal var clock: () -> Long = ::frameTime
        set(value) {
            field = value
            restart()
        }

    private var timer = FrameClock { clock() }

    internal fun restart() {
        timer.reset()
        dawn = null
        lit = false
        invalidate()
    }

    internal fun seconds(): Float =
        if (ValueAnimator.areAnimatorsEnabled()) timer.seconds() else 4f

    internal fun show(next: Stage, animate: Boolean = true) {
        if (stage == next) return
        stage = next
        motion?.cancel()
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) {
            light = next.light
            invalidate()
            return
        }
        motion =
            ValueAnimator.ofFloat(light, next.light).apply {
                duration = 640L
                interpolator = settle
                addUpdateListener {
                    light = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val width = w.coerceAtLeast(1).toFloat()
        val height = h.coerceAtLeast(1).toFloat()
        fill =
            LinearGradient(
                0f,
                0f,
                0f,
                height,
                if (colors == Palette.ULTRON)
                    // Dark above, with a low fire along the bottom.
                    intArrayOf(
                        0xff120304.toInt(),
                        0xff0b0203.toInt(),
                        0xff080102.toInt(),
                        0xff1d0506.toInt(),
                        0xff5c130d.toInt(),
                    )
                else if (colors.dark)
                    intArrayOf(
                        0xff504096.toInt(),
                        0xff5645ab.toInt(),
                        0xff342359.toInt(),
                        0xff120f21.toInt(),
                        0xff07070c.toInt(),
                    )
                else
                    intArrayOf(
                        0xffc7c0ff.toInt(),
                        0xffd7cdff.toInt(),
                        0xffffe8fb.toInt(),
                        0xfff8f7fc.toInt(),
                        0xfff8f7fc.toInt(),
                    ),
                if (colors == Palette.ULTRON) floatArrayOf(0f, .2f, .5f, .78f, 1f) else floatArrayOf(0f, .18f, .4f, .6f, .79f),
                Shader.TileMode.CLAMP,
            )
        glow =
            RadialGradient(
                width * .46f,
                height * .27f,
                max(1f, max(width * .77f, height * .32f)),
                if (colors == Palette.ULTRON) 0x3cff2a1a else if (colors.dark) 0xccb58bff.toInt() else 0xaafff7ff.toInt(),
                if (colors == Palette.ULTRON) 0x00ff2a1a else if (colors.dark) 0x00b58bff else 0x00fff7ff,
                Shader.TileMode.CLAMP,
            )
        plain =
            RadialGradient(
                width * .5f,
                height * .34f,
                max(1f, min(width * .81f, height * .51f)),
                colors.halo,
                colors.base,
                Shader.TileMode.CLAMP,
            )
        dawn = null
        lit = false
    }

    override fun onDraw(c: Canvas) {
        p.alpha = 255
        when {
            home -> home(c)
            intro -> dawn(c)
            else -> {
                p.shader = plain
                c.drawPaint(p)
            }
        }
        p.shader = null
    }

    private fun home(c: Canvas) {
        c.drawColor(colors.base)
        p.shader = fill
        p.alpha = (255 * light).toInt()
        c.drawPaint(p)
        p.shader = glow
        c.drawPaint(p)
        p.shader = null
        p.alpha = 255
    }

    /** A wide band of light climbs the window, then settles around Blu. */
    private fun dawn(c: Canvas) {
        val t = seconds() + Arrival.LEAD
        val done = t >= Arrival.LIGHT_ENDS
        if (!lit) {
            // Frames can jump past the end, so the last picture is always drawn from its own time.
            lit = done
            val span = height * 1.35f
            for (i in LEVELS.indices) {
                // Stops run outward from below the window, so the first one is the lowest.
                val at = LEVELS.lastIndex - i
                val light = (LEVELS[at].at(t) / 68f).coerceIn(0f, 1f)
                val high = 1 - HEIGHTS[at]
                shades[i] = colors.tone(
                    Color.rgb(
                        ((92 - 28 * high) * light).toInt(),
                        ((68 - 8 * high) * light).toInt(),
                        ((172 - 12 * high) * light).toInt(),
                    ))
                stops[i] = (1.35f - HEIGHTS[at]) / 1.35f
            }
            dawn =
                RadialGradient(
                    width * .5f,
                    span,
                    max(1f, span),
                    shades,
                    stops,
                    Shader.TileMode.CLAMP,
                )
        }
        p.shader = dawn
        c.drawPaint(p)
        if (!done) postInvalidateOnAnimation()
    }

    private val shades = IntArray(LEVELS.size)
    private val stops = FloatArray(LEVELS.size)

    private companion object {
        val HEIGHTS = floatArrayOf(0f, .1f, .3f, .5f, .7f, .85f, 1f)

        // Brightness over time at each height.
        val LEVELS =
            arrayOf(
                Track(1.2f, 0f, 1.3f, 12f, 1.4f, 34f, 1.5f, 46f, 1.7f, 55f, 2.3f, 53f, 2.7f, 32f, 3.2f, 29f),
                Track(1.13f, 0f, 1.2f, 2f, 1.27f, 22f, 1.4f, 43f, 1.7f, 57f, 2f, 60f, 2.27f, 59f, 2.6f, 39f, 3.2f, 35f),
                Track(1.07f, 0f, 1.13f, 2f, 1.2f, 27f, 1.27f, 43f, 1.6f, 52f, 1.88f, 65f, 2.25f, 66f, 2.63f, 50f, 3.2f, 47f),
                Track(1f, 0f, 1.07f, 11f, 1.2f, 44f, 1.5f, 47f, 1.7f, 55f, 1.95f, 68f, 2.3f, 63f, 2.6f, 53f, 3.2f, 50f),
                Track(.93f, 0f, 1f, 17f, 1.13f, 43f, 1.3f, 45f, 1.47f, 35f, 1.8f, 35f, 2.1f, 25f, 2.5f, 18f, 3.2f, 16f),
                Track(.85f, 0f, .93f, 15f, 1.07f, 37f, 1.2f, 44f, 1.33f, 32f, 1.5f, 19f, 1.85f, 13f, 2.1f, 2f, 2.3f, 0f),
                Track(.78f, 0f, .9f, 17f, 1.05f, 40f, 1.2f, 40f, 1.4f, 22f, 1.6f, 9f, 1.95f, 2f, 2.1f, 0f),
            )
    }
}
