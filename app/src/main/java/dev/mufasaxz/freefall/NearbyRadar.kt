package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import dev.mufasaxz.freefall.control.BluFigure
import kotlin.math.*

/** Decorative scan sweep. Each marker represents an actual discovery, not distance or direction. */
internal class NearbyRadar(
    context: Context,
    private val scanning: Boolean,
    private val devices: List<String>,
) : View(context) {
    private val palette = context.palette()
    private val color = palette.accent
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val blu = BluFigure(context)
    private val sweep =
        SweepGradient(
            0f,
            0f,
            intArrayOf(color and 0xffffff, color and 0xffffff, (color and 0xffffff) or 0x42000000),
            floatArrayOf(0f, .72f, 1f),
        )
    private val glow =
        RadialGradient(
            0f,
            0f,
            99f,
            (color and 0xffffff) or 0x30000000,
            color and 0xffffff,
            Shader.TileMode.CLAMP,
        )
    internal var clock: () -> Long = SystemClock::uptimeMillis

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(c: Canvas) {
        val moving = scanning && ValueAnimator.areAnimatorsEnabled() && isShown
        val angle = if (moving) clock() % 3000L * .12f else 302f
        val scale = min(width, height) / 212f
        c.save()
        c.translate(width / 2f, height / 2f)
        c.scale(scale, scale)
        brush.style = Paint.Style.FILL
        brush.shader = glow
        brush.alpha = 255
        c.drawCircle(0f, 0f, 100f, brush)
        brush.shader = null
        brush.color = color
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = .85f
        for (n in 1..5) {
            brush.alpha = 48 + (5 - n) * 8
            c.drawCircle(0f, 0f, n * 20f, brush)
        }
        if (scanning) {
            c.save()
            c.rotate(angle)
            brush.style = Paint.Style.FILL
            brush.alpha = 255
            brush.shader = sweep
            c.drawCircle(0f, 0f, 100f, brush)
            brush.shader = null
            brush.strokeWidth = 1.45f
            brush.color = color
            c.drawLine(0f, 0f, 100f, 0f, brush)
            c.drawCircle(100f, 0f, 2.4f, brush)
            c.restore()
        }
        brush.style = Paint.Style.FILL
        devices.forEachIndexed { i, id ->
            val position = (i * 137 + Math.floorMod(id.hashCode(), 47) + 297) % 360
            val radius = 54f + (i % 3) * 17
            val pulse = 1 - ((angle - position + 360) % 360) / 360
            c.save()
            c.rotate(position.toFloat())
            brush.alpha = (40 + 60 * pulse).toInt()
            c.drawCircle(radius, 0f, 7 + 3 * pulse, brush)
            brush.alpha = 255
            c.drawCircle(radius, 0f, 4.2f, brush)
            c.restore()
        }
        blu.pose.reset()
        if (scanning) {
            blu.pose.gazeX = 10 * cos(angle * PI / 180).toFloat()
            blu.pose.gazeY = 6 * sin(angle * PI / 180).toFloat()
        }
        blu.draw(c, 0f, 0f, 49f)
        c.restore()
        if (moving) postInvalidateOnAnimation()
    }
}
