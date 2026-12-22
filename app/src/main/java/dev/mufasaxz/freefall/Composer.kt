package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.widget.LinearLayout

/** A small, cached light trail follows the rounded input, with no idle frame loop. */
internal class Composer(context: Context) : LinearLayout(context) {
    private val colors = context.palette()
    private val density = resources.displayMetrics.density
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private val turn = Matrix()
    private var rim: SweepGradient? = null
    private var start = 0L
    var active = false
        set(value) {
            if (field == value) return
            field = value
            start = SystemClock.uptimeMillis()
            invalidate()
        }

    init {
        setWillNotDraw(false)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val inset = 3 * density
        bounds.set(inset, inset, w - inset, h - inset)
        val violet = if (colors.dark) 0xff8163de.toInt() else 0xff9070f2.toInt()
        val light = if (colors.dark) 0xffffe9ff.toInt() else 0xffd69fff.toInt()
        rim =
            SweepGradient(
                w / 2f,
                h / 2f,
                intArrayOf(violet, colors.accent, light, violet, colors.accent, light, violet),
                floatArrayOf(0f, .18f, .25f, .5f, .68f, .75f, 1f),
            )
    }

    override fun onDraw(canvas: Canvas) {
        val r = bounds.height() / 2
        brush.shader = null
        brush.style = Paint.Style.FILL
        brush.color = colors.card
        canvas.drawRoundRect(bounds, r, r, brush)
        val animate = active && ValueAnimator.areAnimatorsEnabled() && isShown
        val phase = if (animate) (SystemClock.uptimeMillis() - start) % 3400L / 3400f else 0f
        turn.setRotate(360 * phase + 27f, width / 2f, height / 2f)
        rim?.setLocalMatrix(turn)
        brush.shader = rim
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = 5.5f * density
        brush.alpha = if (active) 48 else 20
        canvas.drawRoundRect(bounds, r, r, brush)
        brush.strokeWidth = (if (active) 1.8f else 1.1f) * density
        brush.alpha = if (active) 255 else 155
        canvas.drawRoundRect(bounds, r, r, brush)
        if (animate) postInvalidateOnAnimation()
    }
}
