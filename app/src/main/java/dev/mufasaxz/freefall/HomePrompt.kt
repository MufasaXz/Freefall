package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import androidx.appcompat.widget.AppCompatTextView
import kotlin.math.ceil

/** Softens text in a few cached steps while it comes into focus. */
internal class SoftText(private val density: Float) {
    private val steps =
        Array(STEPS) { BlurMaskFilter((it + 1) * density * 1.3f, BlurMaskFilter.Blur.NORMAL) }

    fun filter(clarity: Float): BlurMaskFilter? {
        val i = ceil((1 - clarity.coerceIn(0f, 1f)) * STEPS).toInt()
        return if (i == 0) null else steps[i - 1]
    }

    private companion object {
        const val STEPS = 7
    }
}

/**
 * One accessible heading. Each new word sharpens into place, and words already on screen stay put
 * while speech is still arriving.
 */
internal class HomePrompt(context: Context) : AppCompatTextView(context) {
    private val words = Regex("""\S+""")
    private val soft = SoftText(resources.displayMetrics.density)
    private var shown = 0
    private var count = 0
    private var start = -1L
    private var settled = false
    private var first = true

    /** Live speech dims unfinished words and keeps the ones it has already shown. */
    fun say(value: String, live: Boolean = false) {
        if (text.toString() == value) return
        val before = words.findAll(text).map { it.value }.toList()
        val after = words.findAll(value).map { it.value }.toList()
        shown =
            if (live) before.zip(after).takeWhile { (a, b) -> a.equals(b, true) }.size else 0
        count = after.size
        start = -1L
        settled = false
        text = value
    }

    override fun onDraw(canvas: Canvas) {
        val body = layout ?: return
        if (settled || !ValueAnimator.areAnimatorsEnabled()) return super.onDraw(canvas)
        val now = frameTime()
        if (start < 0) start = now
        val time = (now - start) * .001f - if (first) .24f else 0f
        if (time > .5f + (count - shown) * PACE) {
            settled = true
            first = false
            return super.onDraw(canvas)
        }
        val brush = paint
        brush.color = currentTextColor
        val opacity = brush.alpha
        canvas.save()
        canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
        var i = 0
        for (line in 0 until body.lineCount) {
            val from = body.getLineStart(line)
            val run = text.subSequence(from, body.getLineEnd(line))
            for (word in words.findAll(run)) {
                val at = i++
                val u = if (at < shown) 1f else Arrival.ease((time - (at - shown) * PACE) / .46f)
                if (u <= 0f) continue
                brush.alpha = (u * opacity).toInt()
                brush.maskFilter = soft.filter(u)
                canvas.drawText(
                    word.value,
                    body.getPrimaryHorizontal(from + word.range.first),
                    body.getLineBaseline(line).toFloat(),
                    brush,
                )
            }
        }
        canvas.restore()
        brush.maskFilter = null
        brush.alpha = opacity
        postInvalidateOnAnimation()
    }

    private companion object {
        const val PACE = .08f
    }
}
