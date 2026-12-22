package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import androidx.appcompat.widget.AppCompatTextView

/** Keep one accessible heading. Its measured word runs rise into place on first appearance. */
internal class HomePrompt(context: Context) : AppCompatTextView(context) {
    private val words = Regex("""\S+\s*""")
    private var start = -1L
    private var done = false

    override fun onDraw(canvas: Canvas) {
        val layout = layout ?: return
        val now = SystemClock.uptimeMillis()
        if (start < 0) start = now
        val time = (now - start) * .001f
        if (
            time > 1.1f ||
                !ValueAnimator.areAnimatorsEnabled() ||
                text.toString() != "What can I\nhelp with?"
        )
            done = true
        if (done) return super.onDraw(canvas)
        var i = 0
        paint.color = currentTextColor
        for (line in 0 until layout.lineCount) {
            val first = layout.getLineStart(line)
            val content = text.subSequence(first, layout.getLineEnd(line)).toString().trimEnd()
            for (word in words.findAll(content)) {
                val u = Arrival.ease((time - .24f - i++ * .075f) / .44f)
                val x = layout.getPrimaryHorizontal(first + word.range.first)
                paint.alpha = (u * 255).toInt()
                canvas.drawText(
                    word.value.trimEnd(),
                    x,
                    layout.getLineBaseline(line) + (1 - u) * textSize * .47f,
                    paint,
                )
            }
        }
        paint.alpha = 255
        postInvalidateOnAnimation()
    }
}
