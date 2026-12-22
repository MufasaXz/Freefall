package dev.mufasaxz.freefall

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.*

/** Local answer card. The result of a lookup is data, never an executable instruction. */
internal class PriceCard(
    context: Context,
    val result: PriceList,
    choose: (position: Int, bag: Boolean) -> Unit,
    switch: (Shop) -> Unit,
    close: () -> Unit,
) : LinearLayout(context) {
    private val tones = context.palette()
    private val font = context.resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans)

    private fun dp(amount: Int) = context.dp(amount)

    private fun fill(color: Int, radius: Int) =
        GradientDrawable().apply {
            cornerRadius = dp(radius).toFloat()
            setColor(color)
        }

    private fun label(value: String, size: Int, color: Int, bold: Boolean = false) =
        TextView(context).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            typeface = if (bold) Typeface.create(font, 650, false) else font
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

    private fun View.action(next: () -> Unit) {
        isFocusable = true
        filterTouchesWhenObscured = true
        setOnClickListener { next() }
    }

    init {
        orientation = VERTICAL
        background =
            fill(tones.card, 24).apply {
                setStroke(dp(1), (tones.accent and 0xFFFFFF) or 0x50000000)
            }
        elevation = dp(8).toFloat()
        setPadding(dp(12), dp(4), dp(12), dp(12))
        val top = LinearLayout(context)
        top.addView(
            label("Lowest visible prices", 17, tones.fg, true).apply { setPadding(dp(6), 0, 0, 0) },
            LayoutParams(0, -1, 1f),
        )
        top.addView(
            label("×", 25, tones.muted).apply {
                gravity = Gravity.CENTER
                contentDescription = "Close prices"
                action(close)
            },
            dp(48),
            -1,
        )
        addView(top, -1, dp(48))

        for ((i, item) in result.items.withIndex()) {
            val row =
                LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(6), dp(10), dp(6))
                    minimumHeight = dp(50)
                    if (i == 0) background = fill(tones.halo, 14)
                    contentDescription = "Item ${i+1}, ${item.title}, ${item.display}. Show item."
                    action { choose(i + 1, false) }
                }
            row.addView(label("${i+1}", 13, tones.muted), dp(21), -2)
            row.addView(
                label(item.title, 14, tones.fg).apply {
                    maxLines = 2
                    setPadding(0, 0, dp(8), 0)
                },
                LayoutParams(0, -2, 1f),
            )
            row.addView(label(item.display, 16, tones.accent, true).apply { maxWidth = dp(108) })
            addView(row, -1, -2)
        }

        val bar = LinearLayout(context)
        fun chip(title: String, primary: Boolean, run: () -> Unit) {
            val text =
                label(title, 14, if (primary) tones.onAccent else tones.accent, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(16), 0, dp(16), 0)
                    background = fill(if (primary) tones.accent else tones.halo, 24)
                    action(run)
                }
            bar.addView(text, LayoutParams(-2, dp(48)).apply { marginEnd = dp(6) })
        }
        if (result.store != null) chip("Review for bag", true) { choose(1, true) }
        if (result.query.isNotBlank()) {
            for (shop in Shop.entries.filter { it != result.store && it != Shop.GOOGLE }) chip(
                shop.title,
                false,
            ) {
                switch(shop)
            }
        }
        if (bar.childCount > 0) {
            addView(
                label(
                        if (result.query.isBlank()) "Use the lowest price"
                        else "Try the same search",
                        13,
                        tones.muted,
                    )
                    .apply { setPadding(dp(6), dp(8), 0, dp(8)) }
            )
            addView(
                HorizontalScrollView(context).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(bar)
                },
                -1,
                -2,
            )
        }
    }
}
