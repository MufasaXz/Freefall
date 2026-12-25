package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import dev.mufasaxz.freefall.control.BluFigure
import kotlin.math.*

/** Who the person talks to. The figure, colours and voice all follow this one choice. */
internal enum class Persona(val id: String, val title: String, val line: String, val palette: Palette) {
    BLU("cute", "Blu", "Small, sweet and playful", Palette.NIGHT),
    ULTRON("ultron", "Ultron", "Deep, calm and metallic", Palette.ULTRON);

    val hello
        get() =
            if (this == BLU) "Hi! I’m Blu. What are we doing first?"
            else "I am Ultron. Tell me what needs to be done."

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: BLU
    }
}

/** Two living portraits. Each keeps its own colours, so the choice is clear before it is made. */
internal class CharacterPicker(context: Context, chosen: Persona, pick: (Persona) -> Unit) : LinearLayout(context) {
    private fun px(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()

    init {
        val font = resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans)
        for (who in Persona.entries) {
            val on = who == chosen
            val tones = if (who == Persona.BLU && context.palette() == Palette.DAY) Palette.DAY else who.palette
            fun words(text: String, size: Float, color: Int, weight: Int) =
                TextView(context).apply {
                    this.text = text
                    textSize = size
                    setTextColor(color)
                    typeface = Typeface.create(font, weight, false)
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                }
            val card =
                LinearLayout(context).apply {
                    orientation = VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(px(8), px(10), px(8), px(18))
                    isClickable = true
                    isFocusable = true
                    isSelected = on
                    contentDescription = "${who.title}. ${who.line}"
                    background =
                        GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            if (who == Persona.ULTRON) intArrayOf(0xff120305.toInt(), 0xff2c090a.toInt())
                            else if (tones.dark) intArrayOf(0xff43357f.toInt(), 0xff1a1530.toInt())
                            else intArrayOf(0xffd7cdff.toInt(), 0xfffaf6ff.toInt()),
                        ).apply {
                            cornerRadius = px(28).toFloat()
                            setStroke(px(if (on) 3 else 1), if (on) tones.accent else (tones.fg and 0xffffff) or 0x24000000)
                        }
                    addView(Portrait(context, who == Persona.ULTRON), LayoutParams(-1, px(158)))
                    addView(words(who.title, 21f, tones.fg, 700))
                    addView(words(who.line, 14f, tones.muted, 450), LayoutParams(-1, -2).apply { topMargin = px(6) })
                    addView(
                        words(if (on) "✓  Chosen" else "Choose", 14f, tones.accent, 650),
                        LayoutParams(-1, -2).apply { topMargin = px(14) },
                    )
                    setOnClickListener { if (!on) pick(who) }
                    accessibilityDelegate =
                        object : View.AccessibilityDelegate() {
                            override fun onInitializeAccessibilityNodeInfo(
                                v: View,
                                info: android.view.accessibility.AccessibilityNodeInfo,
                            ) {
                                super.onInitializeAccessibilityNodeInfo(v, info)
                                info.className = RadioButton::class.java.name
                                info.isCheckable = true
                                info.isChecked = on
                            }
                        }
                }
            addView(card, LayoutParams(0, -2, 1f).apply { if (who != Persona.BLU) marginStart = px(12) })
        }
    }

    private class Portrait(context: Context, core: Boolean) : View(context) {
        private val figure = BluFigure(context).apply { this.core = core }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = figure.resize(min(w, h).toFloat())

        override fun onDraw(c: Canvas) {
            val moving = ValueAnimator.areAnimatorsEnabled() && isShown
            val t = if (moving) frameTime() % 600_000L / 1000f else 1f
            val pose = figure.pose
            pose.reset()
            pose.openLeft = Arrival.blink(t)
            pose.openRight = pose.openLeft
            pose.roll = 3 * sin(t * 1.6f)
            pose.lift = 2 * sin(t * 2.1f)
            pose.rightY -= 16 * max(0f, sin(t * 1.3f))
            figure.draw(c, width / 2f, height / 2f, min(width, height) * .9f)
            if (moving) postInvalidateOnAnimation()
        }
    }
}
