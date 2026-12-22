package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.*
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.*

internal fun Context.sketchButton(
    label: String,
    icon: Int,
    primary: Boolean,
    run: () -> Unit,
): TextView =
    TextView(this).apply {
        text = label
        contentDescription = label.ifEmpty { "Back" }
        typeface = Typeface.create(resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans), 570, false)
        textSize = 15f
        gravity = Gravity.CENTER
        isFocusable = true
        val tint = if (primary) 0xff191026.toInt() else Color.WHITE
        setTextColor(tint)
        val glyph = context.getDrawable(icon)!!.mutate().apply { setTint(tint) }
        setCompoundDrawablesRelativeWithIntrinsicBounds(glyph, null, null, null)
        compoundDrawablePadding = dp(7)
        val padding = dp(if (primary) 17 else 12)
        setPadding(padding, 0, padding, 0)
        background =
            RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x32ffffff),
                GradientDrawable().apply {
                    setColor(if (primary) Palette.NIGHT.accent else 0xff18181b.toInt())
                    cornerRadius = dp(26).toFloat()
                    if (!primary) setStroke(dp(1), 0x24ffffff)
                },
                null,
            )
        setOnClickListener { run() }
    }

/** The active thumb moves between the two existing plates, without requesting a new drawing. */
internal class SketchModes(
    c: Context,
    initialInk: Boolean,
    private val changed: (Boolean) -> Unit,
) : LinearLayout(c) {
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff3a3841.toInt() }
    private var position = if (initialInk) 0f else 1f
    private var motion: ValueAnimator? = null
    private val inset = c.dp(4).toFloat()

    init {
        orientation = HORIZONTAL
        isBaselineAligned = false
        setWillNotDraw(false)
        background =
            GradientDrawable().apply {
                setColor(0xff161619.toInt())
                cornerRadius = c.dp(32).toFloat()
                setStroke(c.dp(1), 0x27ffffff)
            }
        for ((i, name) in listOf("Ink", "Color").withIndex()) {
            val swatch =
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setSize(c.dp(18), c.dp(18))
                    if (i == 1) {
                        orientation = GradientDrawable.Orientation.TL_BR
                        colors = SketchLayers.spectrum
                    } else {
                        setColor(Color.BLACK)
                        setStroke(c.dp(2), 0xffe7e3ef.toInt())
                    }
                }
            addView(
                TextView(c).apply {
                    text = name
                    typeface =
                        Typeface.create(resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans), 560, false)
                    textSize = 15f
                    gravity = Gravity.CENTER
                    setCompoundDrawablesRelativeWithIntrinsicBounds(swatch, null, null, null)
                    compoundDrawablePadding = c.dp(7)
                    setPadding(c.dp(20), 0, c.dp(14), 0)
                    isFocusable = true
                    setOnClickListener { select(i == 0, true) }
                },
                LayoutParams(0, -1, 1f),
            )
        }
        select(initialInk, false)
    }

    fun select(plain: Boolean, animate: Boolean = true) {
        for (i in 0..1) (getChildAt(i) as TextView).apply {
            isSelected = plain == (i == 0)
            setTextColor(if (isSelected) Color.WHITE else 0xffb7b4bf.toInt())
        }
        motion?.cancel()
        val goal = if (plain) 0f else 1f
        if (animate && position != goal && ValueAnimator.areAnimatorsEnabled()) {
            motion =
                ValueAnimator.ofFloat(position, goal).apply {
                    duration = 290
                    interpolator = PathInterpolator(.22f, .8f, .19f, 1f)
                    addUpdateListener {
                        position = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
        } else {
            position = goal
            invalidate()
        }
        if (animate) changed(plain)
    }

    override fun onDraw(canvas: Canvas) {
        val p = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) 1f - position else position
        val left = (width * .5f - inset) * p + inset
        canvas.drawRoundRect(
            left,
            inset,
            left + width * .5f - inset,
            height - inset,
            height * .5f,
            height * .5f,
            thumb,
        )
    }

    override fun onDetachedFromWindow() {
        motion?.cancel()
        super.onDetachedFromWindow()
    }
}
