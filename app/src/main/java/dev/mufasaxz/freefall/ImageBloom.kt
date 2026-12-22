package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.*

/** A rotating cloud of dots drawn inside the image frame. No bitmaps or timers per frame. */
internal class ImageBloom(context: Context) : View(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val palette = context.palette()
    private val ink = if (palette.dark) 0xffc2a3ff.toInt() else 0xff7742ca.toInt()
    private val glow =
        RadialGradient(
            0f,
            0f,
            1f,
            if (palette.dark) 0x60783ddf else 0x33a361ef,
            0x009156ee,
            Shader.TileMode.CLAMP,
        )
    private val count = 196
    private val latitude = FloatArray(count) { (it + .5f) * 2 / count - 1 }
    private val radius = FloatArray(count) { sqrt(1 - latitude[it] * latitude[it]) }
    private val x = FloatArray(count) { cos(it * 2.3999632f) * radius[it] }
    private val z = FloatArray(count) { sin(it * 2.3999632f) * radius[it] }
    private var start = 0L
    var working = false
        set(value) {
            if (field == value) return
            field = value
            start = SystemClock.uptimeMillis()
            invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val animate =
            working && isShown && windowVisibility == VISIBLE && ValueAnimator.areAnimatorsEnabled()
        val t = if (animate) (SystemClock.uptimeMillis() - start) / 1000f else 0f
        render(canvas, t)
        if (animate) postInvalidateOnAnimation()
    }

    internal fun render(canvas: Canvas, seconds: Float) {
        val r = min(width, height) * .294f
        if (r <= 0) return
        val yaw = seconds * .88f
        val roll = .18f * sin(seconds * 1.26f)
        val c = cos(yaw)
        val s = sin(yaw)
        val tilt = cos(roll)
        val lift = sin(roll)
        canvas.save()
        canvas.translate(width * .5f, height * .5f)
        val diameter = 1.62f * r
        canvas.save()
        canvas.scale(diameter, diameter)
        brush.shader = glow
        brush.alpha = 255
        canvas.drawCircle(0f, 0f, 1f, brush)
        canvas.restore()
        brush.shader = null
        for (i in 0 until count) {
            val u = x[i] * c - z[i] * s
            val depth = x[i] * s + z[i] * c
            val v = latitude[i]
            val wave = sin(v * 6f + seconds * 2.3f)
            val scale =
                r * (.93f + .085f * wave + .045f * cos(3 * u + seconds * 1.7f)) /
                    (1f - .22f * depth)
            val near = (depth + 1f) * .5f
            brush.color = if (i % 5 == 0) palette.accent else ink
            brush.alpha = (40f + 200f * near).toInt().coerceIn(0, 255)
            canvas.drawCircle(
                (u * tilt - v * lift) * scale,
                (u * lift + v * tilt) * scale,
                r * (.011f + .024f * near + .005f * wave),
                brush,
            )
        }
        canvas.restore()
    }
}
