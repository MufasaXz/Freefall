package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

/** Shows each folder being checked in turn, then marks the ones that held a match. */
internal class FolderSweep(context: Context) : View(context) {
    private val colors = context.palette()
    private val ink = if (colors.dark) Color.WHITE else 0xff19162b.toInt()
    private val density = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 14 * resources.displayMetrics.scaledDensity
            typeface = resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans)
        }
    private val sections = FileFinder.Section.entries
    private val box = RectF()
    private var started = 0L

    var searching = true
        set(value) {
            field = value
            invalidate()
        }

    var hits: Map<FileFinder.Section, Int> = emptyMap()
        set(value) {
            field = value
            invalidate()
        }

    internal var clock: () -> Long = ::frameTime

    private val rows
        get() = (sections.size + 1) / 2

    override fun onMeasure(w: Int, h: Int) =
        setMeasuredDimension(MeasureSpec.getSize(w), (rows * 54 * density).toInt())

    override fun onDraw(canvas: Canvas) {
        if (started == 0L) started = clock()
        val moving = searching && ValueAnimator.areAnimatorsEnabled()
        val t = (clock() - started) / 1000f
        val gap = 8 * density
        val wide = (width - gap) / 2
        for ((i, section) in sections.withIndex()) {
            val last = i == sections.lastIndex && i % 2 == 0
            val x = (i % 2) * (wide + gap)
            val y = (i / 2) * 54 * density
            box.set(x, y + density, x + if (last) width.toFloat() else wide, y + 46 * density)
            // The light passes over every folder about once a second.
            var d = abs((t * 7.5f) % (sections.size + 2) - i)
            d = min(d, sections.size + 2 - d)
            val glow = if (moving) exp(-d * d * 1.6f) else 0f
            val n = hits[section] ?: 0
            p.style = Paint.Style.FILL
            p.color = colors.card
            canvas.drawRoundRect(box, 23 * density, 23 * density, p)
            p.color = colors.accent
            p.alpha = ((if (n > 0) 46 else 0) + 74 * glow).toInt().coerceAtMost(110)
            canvas.drawRoundRect(box, 23 * density, 23 * density, p)
            val cx = box.left + 25 * density
            val cy = box.centerY()
            folder(canvas, cx, cy, if (n > 0 || glow > .4f) colors.accent else colors.muted)
            words.color = if (n > 0 || glow > .4f) ink else colors.muted
            canvas.drawText(section.label, cx + 18 * density, cy + words.textSize * .35f, words)
            if (n > 0) {
                val s = n.toString()
                words.color = colors.accent
                canvas.drawText(
                    s,
                    box.right - 18 * density - words.measureText(s),
                    cy + words.textSize * .35f,
                    words,
                )
            }
        }
        if (moving && isShown) postInvalidateOnAnimation()
    }

    private val shape = Path()

    private fun folder(canvas: Canvas, x: Float, y: Float, color: Int) {
        val u = density
        shape.reset()
        shape.moveTo(x - 9 * u, y - 6 * u)
        shape.lineTo(x - 2.5f * u, y - 6 * u)
        shape.lineTo(x - .5f * u, y - 3.6f * u)
        shape.lineTo(x + 9 * u, y - 3.6f * u)
        shape.lineTo(x + 9 * u, y + 7 * u)
        shape.lineTo(x - 9 * u, y + 7 * u)
        shape.close()
        p.style = Paint.Style.STROKE
        p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = 1.7f * u
        p.color = color
        canvas.drawPath(shape, p)
    }
}
