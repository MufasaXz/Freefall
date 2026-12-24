package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.animation.AnimationUtils
import android.view.animation.PathInterpolator

/**
 * The display's frame time. Every view in one frame reads the same value, so motion stays even when
 * a draw starts late.
 */
internal fun frameTime(): Long = AnimationUtils.currentAnimationTimeMillis()

/** Counts drawn time. A stalled frame during launch pauses the scene instead of skipping it. */
internal class FrameClock(private val now: () -> Long) {
    private var last = -1L
    private var total = 0L

    fun reset() {
        last = -1L
        total = 0L
    }

    fun seconds(): Float {
        val time = now()
        if (last >= 0) {
            val step = time - last
            total += if (step in STALL..LONGEST_STALL) FRAME else step
        }
        last = time
        return total / 1000f
    }

    private companion object {
        const val FRAME = 17L
        const val STALL = 50L
        // Longer gaps mean the window was hidden, so the scene should already be over.
        const val LONGEST_STALL = 900L
    }
}

/** Piecewise curve through measured keyframes, with matched slopes and no overshoot between them. */
internal class Track(private vararg val keys: Float) {
    private val count = keys.size / 2
    private val slope = FloatArray(count)

    init {
        require(keys.size >= 4 && keys.size % 2 == 0)
        fun rise(i: Int) = (value(i + 1) - value(i)) / (time(i + 1) - time(i))
        for (i in 1 until count - 1) {
            val a = rise(i - 1)
            val b = rise(i)
            slope[i] = if (a * b <= 0f) 0f else 2 * a * b / (a + b)
        }
    }

    private fun time(i: Int) = keys[2 * i]

    private fun value(i: Int) = keys[2 * i + 1]

    fun at(t: Float): Float {
        if (t <= time(0)) return value(0)
        if (t >= time(count - 1)) return value(count - 1)
        var i = 0
        while (t > time(i + 1)) i++
        val span = time(i + 1) - time(i)
        val u = (t - time(i)) / span
        val u2 = u * u
        val u3 = u2 * u
        return (2 * u3 - 3 * u2 + 1) * value(i) +
            (u3 - 2 * u2 + u) * span * slope[i] +
            (3 * u2 - 2 * u3) * value(i + 1) +
            (u3 - u2) * span * slope[i + 1]
    }
}

internal val settle = PathInterpolator(.16f, 1f, .3f, 1f)

/** Brings a view into focus. Android 11 and earlier fade without the blur. */
internal fun View.focus(amount: Float, blur: Float = 11f) {
    val u = amount.coerceIn(0f, 1f)
    alpha = u
    if (Build.VERSION.SDK_INT < 31) return
    val radius = (1 - u) * blur * resources.displayMetrics.density
    setRenderEffect(
        if (radius < .4f) null
        else RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL)
    )
}

/** Dissolves a view in place. Its space stays reserved, so nothing around it moves. */
internal fun View.dissolve(show: Boolean, delay: Long = 0L) {
    if (getTag(R.id.dissolve) == show) return
    val first = getTag(R.id.dissolve) == null
    setTag(R.id.dissolve, show)
    (getTag(R.id.dissolve_motion) as? ValueAnimator)?.cancel()
    if (first && show) return
    animate().cancel()
    if (!ValueAnimator.areAnimatorsEnabled()) {
        focus(1f)
        visibility = if (show) View.VISIBLE else View.INVISIBLE
        return
    }
    val from = if (visibility == View.VISIBLE) alpha else 0f
    visibility = View.VISIBLE
    val motion =
        ValueAnimator.ofFloat(from, if (show) 1f else 0f).apply {
            duration = if (show) 420L else 240L
            startDelay = delay
            interpolator = if (show) settle else PathInterpolator(.4f, 0f, .7f, 1f)
            addUpdateListener { focus(it.animatedValue as Float) }
            addListener(
                object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (getTag(R.id.dissolve) == false) visibility = View.INVISIBLE
                    }
                }
            )
        }
    setTag(R.id.dissolve_motion, motion)
    if (show) focus(from)
    motion.start()
}
