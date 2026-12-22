package dev.mufasaxz.skydive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import kotlin.math.*

/** One layout for the animated board and the full-resolution answer saved to Pictures. */
internal class LessonBoard(context: Context, private val lesson: Lesson) : View(context) {
    private val style = context.palette()
    private val font = resources.getFont(dev.freedive.R.font.pip_sans)
    private val typeScale = resources.configuration.fontScale.coerceIn(.95f, 1.45f)
    private var page = Paper(lesson, style, font, typeScale, false)
    private var began = SystemClock.uptimeMillis()
    private var complete = false
    var monochrome = false
        set(value) {
            if (value == field) return
            field = value
            page = Paper(lesson, style, font, typeScale, value)
            invalidate()
        }

    init {
        contentDescription = lesson.description
        isFocusable = true
    }

    fun replay() {
        complete = false
        began = SystemClock.uptimeMillis()
        invalidate()
    }

    fun finish() {
        complete = true
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        setMeasuredDimension(width, ceil(width * page.height / 360f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val animate = !complete && ValueAnimator.areAnimatorsEnabled()
        canvas.save()
        canvas.scale(width / 360f, width / 360f)
        val active = page.draw(canvas, SystemClock.uptimeMillis() - began, animate)
        canvas.restore()
        if (active && isShown) postInvalidateOnAnimation()
    }

    fun export(): () -> Boolean {
        val copy = Paper(lesson, style, font, 1f, monochrome)
        val factor = min(3f, 4000f / copy.height)
        return exportPage(
            context,
            (360 * factor).roundToInt(),
            ceil(copy.height * factor).toInt(),
        ) {
            it.scale(factor, factor)
            copy.draw(it, 0, false)
        }
    }

    private class Paper(
        lesson: Lesson,
        val theme: Palette,
        val font: Typeface,
        val scale: Float,
        plain: Boolean,
    ) {
        val accent = if (plain) theme.fg else theme.accent
        val brush = Paint(Paint.ANTI_ALIAS_FLAG)
        val numerals =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(font, 640, false)
                textSize = 14f
                textAlign = Paint.Align.CENTER
                color = accent
            }

        fun lines(
            text: String,
            width: Int,
            size: Float,
            heavy: Boolean = false,
            hue: Int = theme.fg,
        ): StaticLayout {
            val paint =
                TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(font, if (heavy) 630 else 450, false)
                    textSize = size * scale
                    color = hue
                }
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setIncludePad(false)
                .setLineSpacing(2f, 1.03f)
                .build()
        }

        val heading = lines(lesson.title, 316, 24f, true)
        val steps = lesson.steps.map { lines(it, 270, 17f) }
        val answer = lines(lesson.answer, 284, 21f, true, accent)
        val hasDrawing = lesson.diagram.isNotEmpty()
        val ink =
            InkPlayback(theme).also {
                it.monochrome = plain
                it.load(lesson.diagram, 0L)
            }
        val top = heading.height + 50f + if (hasDrawing) 156f else 0f
        val height = top + steps.sumOf { max(26, it.height) + 21 } + answer.height + 58f

        fun draw(c: Canvas, elapsed: Long, animate: Boolean): Boolean {
            brush.color=theme.card
            c.drawRoundRect(0f,0f,360f,height,24f,24f,brush)
            brush.color = theme.fg
            brush.alpha = 15
            for (x in 10..350 step 20) for (y in 10..height.toInt() step 20) c.drawCircle(
                x.toFloat(),
                y.toFloat(),
                .72f,
                brush,
            )
            fun show(layout: StaticLayout, x: Float, y: Float, progress: Float) {
                if (progress <= 0f) return
                c.save()
                c.translate(x, y)
                if (progress >= 1) layout.draw(c)
                else {
                    val position = progress * layout.lineCount
                    val index = position.toInt().coerceAtMost(layout.lineCount - 1)
                    val next = layout.getLineTop(index).toFloat()
                    val width =
                        (position - index) *
                            (layout.getLineRight(index) - layout.getLineLeft(index))
                    c.save()
                    c.clipRect(0f, 0f, layout.width.toFloat(), next)
                    layout.draw(c)
                    c.restore()
                    val right = layout.getLineRight(index)
                    val left = layout.getLineLeft(index)
                    if (layout.getParagraphDirection(index) > 0)
                        c.clipRect(left, next, left + width, layout.getLineBottom(index).toFloat())
                    else
                        c.clipRect(
                            right - width,
                            next,
                            right,
                            layout.getLineBottom(index).toFloat(),
                        )
                    layout.draw(c)
                }
                c.restore()
            }
            show(heading, 22f, 22f, 1f)
            var active = false
            if (hasDrawing) {
                c.save()
                c.translate(90f, heading.height + 17f)
                c.scale(1.8f, 1.8f)
                active = ink.draw(c, elapsed * 2, animate)
                c.restore()
            }
            var y = top
            var start = if (hasDrawing) 620L else 130L
            for ((index, step) in steps.withIndex()) {
                val duration = (step.text.length * 19L).coerceIn(490L, 1550L)
                val amount =
                    if (animate) ((elapsed - start).toFloat() / duration).coerceIn(0f, 1f) else 1f
                if (amount > 0f) {
                    brush.color = accent
                    brush.alpha = 38
                    c.drawCircle(36f, y + 13, 13f, brush)
                    c.drawText((index + 1).toString(), 36f, y + 18, numerals)
                    show(step, 60f, y, amount)
                }
                y += max(26, step.height) + 21
                start += duration + 220L
            }
            if (!animate || elapsed >= start) {
                brush.color = accent
                brush.alpha = 31
                c.drawRoundRect(20f, y, 340f, y + answer.height + 32, 18f, 18f, brush)
                show(
                    answer,
                    38f,
                    y + 16,
                    if (animate) ((elapsed - start) / 540f).coerceIn(0f, 1f) else 1f,
                )
            }
            return animate && (active || elapsed < start + 540)
        }
    }
}
