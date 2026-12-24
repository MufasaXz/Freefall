package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.ViewGroup
import kotlin.math.*

/**
 * The request box. It opens as a sheet at the foot of Home, tightens to one row for chat or typing,
 * and gives its space to the microphone while Blu listens. The same controls move between layouts.
 */
internal class Composer(context: Context) : ViewGroup(context) {
    enum class Mode {
        SHEET,
        ROW,
        LISTEN,
    }

    lateinit var plus: View
    lateinit var input: View
    lateinit var phones: View
    lateinit var mic: View
    lateinit var keyboard: View
    lateinit var finish: View

    /** How far the sheet reaches past the page margins. Zero keeps it a rounded card. */
    var bleed = 0

    var level: () -> Float = { 0f }

    private val colors = context.palette()
    private val density = resources.displayMetrics.density
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val bounds = RectF()
    private val turn = Matrix()
    private var rim: SweepGradient? = null
    private var surface: Shader? = null
    private var start = 0L
    private var pulse = 0f
    private var motion: ValueAnimator? = null
    private var sheet = 1f
    private var listen = 0f

    var mode = Mode.SHEET
        private set

    var active = false
        set(value) {
            if (field == value) return
            field = value
            start = frameTime()
            invalidate()
        }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    fun place(vararg views: View) {
        views.forEach(::addView)
        settleChildren()
    }

    fun change(next: Mode, animate: Boolean = true) {
        if (mode == next) return
        mode = next
        motion?.cancel()
        val sheetTo = if (next == Mode.ROW) 0f else 1f
        val listenTo = if (next == Mode.LISTEN) 1f else 0f
        if (!animate || !isLaidOut || !ValueAnimator.areAnimatorsEnabled()) {
            sheet = sheetTo
            listen = listenTo
            settleChildren()
            requestLayout()
            return
        }
        val a = sheet
        val b = listen
        motion =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 520L
                interpolator = settle
                addUpdateListener {
                    val u = it.animatedValue as Float
                    sheet = a + (sheetTo - a) * u
                    listen = b + (listenTo - b) * u
                    settleChildren()
                    requestLayout()
                    invalidate()
                }
                start()
            }
    }

    private fun show(view: View, amount: Float) {
        view.alpha = amount.coerceIn(0f, 1f)
        view.isEnabled = amount > .5f
        view.importantForAccessibility =
            if (amount > .5f) IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    private fun settleChildren() {
        if (childCount == 0) return
        val typing = 1 - 1.6f * listen
        show(plus, typing)
        show(input, typing)
        show(phones, typing)
        val talking = (listen - .4f) / .6f
        show(keyboard, talking)
        show(finish, talking)
        keyboard.visibility = if (talking > 0f) VISIBLE else INVISIBLE
        finish.visibility = if (talking > 0f) VISIBLE else INVISIBLE
        // Keep the editor attached to the keyboard while its layout changes.
        input.visibility = if (typing > 0f || input.hasFocus()) VISIBLE else INVISIBLE
        plus.visibility = if (typing > 0f) VISIBLE else INVISIBLE
        // Phones.visibility belongs to Home, which hides it during a chat or with a photo attached.
    }

    private fun px(v: Float) = (v * density).roundToInt()

    private fun mix(row: Float, open: Float) = row + (open - row) * sheet

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        setMeasuredDimension(w, px(mix(70f, 146f)))
        fun exact(v: Int) = MeasureSpec.makeMeasureSpec(v.coerceAtLeast(0), MeasureSpec.EXACTLY)
        val button = exact(px(48f))
        plus.measure(button, button)
        keyboard.measure(button, button)
        finish.measure(button, button)
        val dial = exact(px(48f + 16f * listen))
        mic.measure(dial, dial)
        phones.measure(MeasureSpec.makeMeasureSpec(w / 2, MeasureSpec.AT_MOST), button)
        input.measure(exact(w - left() - right()), exact(px(52f)))
    }

    /** A rounded card needs room inside its edge. A full-width sheet uses the page margin. */
    private fun edge() = if (bleed > 0) 0f else 12f

    private fun left() = px(mix(56f, 4f + edge()))

    private fun right() =
        px(mix(64f, 4f + edge())) +
            if (phones.visibility == VISIBLE) ((phones.measuredWidth + px(6f)) * (1 - sheet)).toInt()
            else 0

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        fun View.at(x: Float, y: Float) {
            val a = (x - measuredWidth / 2f).roundToInt()
            val c = (y - measuredHeight / 2f).roundToInt()
            layout(a, c, a + measuredWidth, c + measuredHeight)
        }
        val w = width.toFloat()
        val row = height - px(mix(35f, 32f + edge() / 2)).toFloat()
        val inset = px(mix(32f, 24f + edge())).toFloat()
        plus.at(inset, row)
        input.at(left() + input.measuredWidth / 2f, px(mix(35f, 38f)).toFloat())
        val micX = w - inset - px(2 * (1 - sheet))
        phones.at(
            (inset + px(32f) + phones.measuredWidth / 2f) * sheet +
                (micX - px(30f) - phones.measuredWidth / 2f) * (1 - sheet),
            row,
        )
        val center = height - px(52f).toFloat()
        mic.at(micX + (w / 2 - micX) * listen, row + (center - row) * listen)
        keyboard.at(w / 2 - px(92f), center)
        finish.at(w / 2 + px(92f), center)
        outline()
    }

    private fun outline() {
        val inset = 3 * density
        val side = bleed * sheet
        bounds.set(
            inset - (side + inset) * (if (bleed > 0) sheet else 0f),
            inset,
            width - inset + (side + inset) * (if (bleed > 0) sheet else 0f),
            // The lower edge continues past the window, behind the navigation bar.
            height - inset + if (bleed > 0) 140 * density * sheet else 0f,
        )
        val violet = if (colors.dark) 0xff8163de.toInt() else 0xff9070f2.toInt()
        val light = if (colors.dark) 0xffffe9ff.toInt() else 0xffd69fff.toInt()
        rim =
            SweepGradient(
                width / 2f,
                height / 2f,
                intArrayOf(violet, colors.accent, light, violet, colors.accent, light, violet),
                floatArrayOf(0f, .18f, .25f, .5f, .68f, .75f, 1f),
            )
        surface =
            LinearGradient(
                0f,
                0f,
                0f,
                170 * density,
                if (colors.dark) intArrayOf(0xf0211936.toInt(), 0xe60e0b18.toInt())
                else intArrayOf(0xfaffffff.toInt(), 0xf2f8f4ff.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
    }

    override fun onDraw(canvas: Canvas) {
        val visible = 1 - listen
        val r = min(bounds.height() / 2, (33 - 3 * sheet) * density)
        val animate = ValueAnimator.areAnimatorsEnabled() && isShown
        if (visible > .01f) {
            brush.style = Paint.Style.FILL
            brush.shader = surface
            brush.alpha = (255 * visible).toInt()
            canvas.drawRoundRect(bounds, r, r, brush)
            val moving = active && animate
            val phase = if (moving) (frameTime() - start) % 3400L / 3400f else 0f
            turn.setRotate(360 * phase + 27f, width / 2f, height / 2f)
            rim?.setLocalMatrix(turn)
            brush.shader = rim
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = 5.5f * density
            brush.alpha = ((if (active) 48 else 14) * visible).toInt()
            canvas.drawRoundRect(bounds, r, r, brush)
            brush.strokeWidth = (if (active) 1.8f else 1f) * density
            brush.alpha = ((if (active) 255 else 92) * visible).toInt()
            canvas.drawRoundRect(bounds, r, r, brush)
            if (moving) postInvalidateOnAnimation()
        }
        if (listen > .01f) {
            // Two rings follow the voice around the microphone.
            pulse += ((if (animate) level().coerceIn(0f, 1f) else 0f) - pulse) * .22f
            val x = (mic.left + mic.right) / 2f
            val y = (mic.top + mic.bottom) / 2f
            brush.shader = null
            brush.style = Paint.Style.STROKE
            brush.color = colors.accent
            brush.strokeWidth = 1.2f * density
            for (i in 0..1) {
                brush.alpha = ((if (i == 0) 105 else 48) * listen).toInt()
                canvas.drawCircle(x, y, (41 + i * 8 + pulse * (6 + 9 * i)) * density * listen, brush)
            }
            if (animate) postInvalidateOnAnimation()
        }
        brush.shader = null
        brush.alpha = 255
    }

    override fun checkLayoutParams(p: LayoutParams?) = p != null

    override fun generateDefaultLayoutParams() =
        LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
}
