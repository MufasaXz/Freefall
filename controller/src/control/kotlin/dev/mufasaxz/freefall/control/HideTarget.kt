package dev.mufasaxz.freefall.control

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager

/** A visual drop target. It never takes a touch away from the floating handle or another app. */
internal class HideTarget(private val host: ControlService) : View(host) {
    private val windows = host.getSystemService(WindowManager::class.java)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var armed = false
    private val size
        get() = host.size

    private val xCenter
        get() = host.area.width() / 2

    private val yCenter
        get() = host.area.height() - size * 3 / 2

    fun track(dy: Int) {
        if (parent == null) {
            if (dy <= 0 || host.area.height() < size * 3) return
            val spec =
                host.layout(size * 2).apply {
                    flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    height = size * 2
                    x += xCenter - size
                    y += yCenter - size
                }
            contentDescription = host.getString(R.string.control_hide)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            if (runCatching { windows.addView(this, spec) }.isFailure) return
            if (ValueAnimator.areAnimatorsEnabled()) {
                translationY = size * .85f
                alpha = 0f
                animate().alpha(1f).translationY(0f).setDuration(165).start()
            }
        }
        val near =
            inside(host.anchorX + size / 2 - xCenter, host.anchorY + size / 2 - yCenter, size)
        if (near == armed) return
        armed = near
        if (armed) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
    }

    fun release(drop: Boolean): Boolean {
        val hide = drop && armed && parent != null
        armed = false
        animate().cancel()
        alpha = 1f
        translationY = 0f
        if (parent != null) windows.removeViewImmediate(this)
        return hide
    }

    override fun onDraw(canvas: Canvas) {
        val center = width * .5f
        val radius = size * (if (armed) .90f else .65f)
        canvas.translate(center, center)
        ink.style = Paint.Style.FILL
        ink.color = if (armed) 0xfebe355b.toInt() else 0xf528203e.toInt()
        canvas.drawCircle(0f, 0f, radius, ink)
        ink.color = if (armed) 0xffffcede.toInt() else 0xffd5bbff.toInt()
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = size * .043f
        canvas.drawCircle(0f, 0f, radius, ink)
        val d = size * (if (armed) .29f else .19f)
        ink.strokeWidth = size * .075f
        canvas.drawLine(-d, -d, d, d, ink)
        canvas.drawLine(d, -d, -d, d, ink)
    }

    companion object {
        fun inside(dx: Int, dy: Int, radius: Int) =
            dx.toLong() * dx + dy.toLong() * dy <= radius.toLong() * radius
    }
}
