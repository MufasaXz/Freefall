package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.*
import dev.mufasaxz.freefall.control.BluFigure
import kotlin.math.*

internal enum class ProviderChoice(val title: String, val logo: Int, val caption: String) {
    GEMINI("Gemini", R.drawable.brand_gemini, "Google AI key"),
    MUSE("Muse", R.drawable.brand_muse, "Pair a device"),
    ROUTER("AgentRouter", R.drawable.brand_agentrouter, "Router key"),
    CHATGPT("ChatGPT", R.drawable.brand_chatgpt, "OpenAI account");

    val displayName get() = if (this == ROUTER && dev.mufasaxz.freefall.control.BluControl.accountName == "OpenRouter") "OpenRouter" else title

    fun icon(context: Context) =
        ImageView(context).apply {
            setImageResource(logo)
            if (this@ProviderChoice == MUSE || this@ProviderChoice == CHATGPT)
                setColorFilter(context.palette().fg)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
}

/** Blu travels from the last selected card, including when another tap interrupts the jump. */
internal class ProviderBoard(
    context: Context,
    initial: ProviderChoice,
    private val connected: (ProviderChoice) -> Boolean,
    private val choose: (ProviderChoice, Boolean) -> Unit,
) : LinearLayout(context) {
    private val palette = context.palette()
    private val font = resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans)
    private val cards = mutableListOf<LinearLayout>()
    private val figure = BluFigure(context)
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG)
    private var target = initial.ordinal
    private var originX = -1f
    private var originY = -1f
    private var lastX = -1f
    private var lastY = -1f
    private var began = SystemClock.uptimeMillis()
    private val start = began

    private fun px(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()

    private fun label(words: String, size: Int, strong: Boolean) =
        TextView(context).apply {
            text = words
            textSize = size.toFloat()
            setTextColor(if (strong) palette.fg else palette.muted)
            typeface = Typeface.create(font, if (strong) 600 else 430, false)
            includeFontPadding = false
            if (strong) letterSpacing = -.021f
        }

    init {
        orientation = VERTICAL
        clipChildren = false
        ProviderChoice.entries.chunked(2).forEachIndexed { line, options ->
            val row = LinearLayout(context).apply { isBaselineAligned = false }
            addView(row, LayoutParams(-1, -2).apply { if (line > 0) topMargin = px(12) })
            options.forEachIndexed { column, item ->
                val card =
                    LinearLayout(context).apply {
                        orientation = VERTICAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(px(15), px(14), px(8), px(14))
                        isFocusable = true
                        isClickable = true
                        filterTouchesWhenObscured = true
                        val linked = connected(item)
                        val caption = if (linked) "Connected" else item.caption
                        contentDescription = "${item.displayName}, $caption"
                        accessibilityDelegate =
                            object : View.AccessibilityDelegate() {
                                override fun onInitializeAccessibilityNodeInfo(
                                    v: View,
                                    info: android.view.accessibility.AccessibilityNodeInfo,
                                ) {
                                    super.onInitializeAccessibilityNodeInfo(v, info)
                                    info.className = RadioButton::class.java.name
                                    info.isCheckable = true
                                    info.isChecked = v.isSelected
                                }
                            }
                        addView(item.icon(context), px(36), px(36))
                        addView(
                            label(item.displayName, 17, true),
                            LayoutParams(-1, -2).apply { topMargin = px(16) },
                        )
                        addView(
                            label(caption, 13, false).apply {
                                if (linked) setTextColor(palette.accent)
                            },
                            LayoutParams(-1, -2).apply { topMargin = px(4) },
                        )
                        setOnClickListener {
                            val repeat = target == item.ordinal
                            if (!repeat) {
                                originX = lastX
                                originY = lastY
                                target = item.ordinal
                                began = SystemClock.uptimeMillis()
                                decorate()
                            }
                            choose(item, repeat)
                        }
                    }
                cards.add(card)
                row.addView(
                    card,
                    LayoutParams(0, -1, 1f).apply { if (column > 0) marginStart = px(12) },
                )
            }
        }
        decorate()
    }

    private fun decorate() {
        cards.forEachIndexed { i, card ->
            val on = i == target
            card.isSelected = on
            val shape =
                GradientDrawable().apply {
                    setColor(if (on) palette.halo else palette.card)
                    cornerRadius = px(24).toFloat()
                    setStroke(
                        px(if (on) 2 else 1),
                        if (on) palette.accent else (palette.fg and 0xffffff) or 0x19000000,
                    )
                }
            card.background =
                RippleDrawable(
                    ColorStateList.valueOf((palette.accent and 0xffffff) or 0x24000000),
                    shape,
                    null,
                )
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        figure.resize(px(38).toFloat())
        originX = -1f
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val animated = ValueAnimator.areAnimatorsEnabled() && isShown && windowVisibility == VISIBLE
        val now = SystemClock.uptimeMillis()
        val t = if (animated) (now - start) / 1000f else 0f
        val move = if (animated && originX >= 0f) Arrival.ease((now - began) / 510f) else 1f
        val card = cards[target]
        val toX = card.right - px(31).toFloat()
        val toY = (card.parent as View).top + px(32).toFloat()
        val arc = 4f * move * (1f - move)
        lastX = originX + (toX - originX) * move
        lastY = originY + (toY - originY) * move - arc * px(20)
        if (move < 1f) {
            dots.color = palette.accent
            repeat(6) { index ->
                val f = (move - (index + 1) * .046f).coerceAtLeast(0f)
                dots.alpha = (arc * (205 - 28 * index)).toInt()
                canvas.drawCircle(
                    originX + (toX - originX) * f,
                    originY + (toY - originY) * f - px(80) * f * (1f - f),
                    px(3) * (1f - .12f * index),
                    dots,
                )
            }
        }
        val pose = figure.pose
        pose.reset()
        pose.openLeft = Arrival.blink(t)
        pose.openRight = pose.openLeft
        pose.roll = 3.5f * sin(2.3f * t) + 12 * arc * sign(toX - originX)
        pose.gazeX = -4 + 12 * arc * sign(toX - originX)
        pose.rightY -= 10 + 26 * arc + max(0f, sin(t * 1.14f)) * 9
        pose.leftY -= 17 * arc
        figure.draw(
            canvas,
            lastX + px(3) * sin(1.8f * t),
            lastY + px(3) * sin(t * 2.6f),
            px(38) * (1f + .12f * arc),
        )
        if (animated) postInvalidateOnAnimation()
    }
}
