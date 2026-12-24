package dev.mufasaxz.freefall

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** A short row of starting points above the request box. */
internal class PromptCards(
    context: Context,
    private val cards: List<Card>,
    margin: Int,
    open: (Card) -> Unit,
) : HorizontalScrollView(context) {
    /** A complete request runs. A partial one is placed in the box to finish. */
    data class Card(val icon: Int, val title: String, val request: String, val runs: Boolean)

    init {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        isFillViewport = true
        overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        setPadding(margin, 0, margin, 0)
        val colors = context.palette()
        val face = resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans)
        val row = LinearLayout(context)
        for ((i, card) in cards.withIndex()) {
            val tile =
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    val space = context.dp(13)
                    setPadding(space, space, space, space)
                    isFocusable = true
                    contentDescription = card.title.replace('\n', ' ')
                    background =
                        RippleDrawable(
                            android.content.res.ColorStateList.valueOf(0x33a88cff),
                            GradientDrawable(
                                    GradientDrawable.Orientation.TOP_BOTTOM,
                                    if (colors.dark)
                                        intArrayOf(0xc0251a45.toInt(), 0xc0130e20.toInt())
                                    else intArrayOf(0xe6ffffff.toInt(), 0xd9f6f0ff.toInt()),
                                )
                                .apply {
                                    cornerRadius = context.dp(20).toFloat()
                                    setStroke(
                                        context.dp(1),
                                        if (colors.dark) 0x14ffffff else 0x146a4bb0,
                                    )
                                },
                            null,
                        )
                    addView(
                        ImageView(context).apply {
                            setImageResource(card.icon)
                            setColorFilter(colors.accent)
                        },
                        LinearLayout.LayoutParams(context.dp(20), context.dp(20)),
                    )
                    addView(
                        TextView(context).apply {
                            text = card.title
                            typeface = Typeface.create(face, 520, false)
                            textSize = 14f
                            includeFontPadding = false
                            setLineSpacing(0f, 1.08f)
                            setTextColor(colors.fg)
                            gravity = Gravity.BOTTOM
                        },
                        LinearLayout.LayoutParams(-1, 0, 1f),
                    )
                    setOnClickListener {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        open(card)
                    }
                }
            row.addView(
                tile,
                LinearLayout.LayoutParams(context.dp(126), context.dp(100), 1f).apply {
                    if (i > 0) marginStart = context.dp(8)
                },
            )
        }
        addView(row)
    }

    /** Cards arrive one after another from the right. */
    fun arrive(delay: Long) {
        val row = getChildAt(0) as LinearLayout
        for (i in 0 until row.childCount) {
            val tile = row.getChildAt(i)
            tile.alpha = 0f
            tile.translationX = context.dp(26).toFloat()
            tile
                .animate()
                .alpha(1f)
                .translationX(0f)
                .setStartDelay(delay + i * 90L)
                .setDuration(560)
                .setInterpolator(settle)
                .start()
        }
    }
}
